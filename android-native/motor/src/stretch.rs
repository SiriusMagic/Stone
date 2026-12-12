//! Cambio de velocidad sin cambiar el tono (WSOLA): el audio se estira o encoge en el tiempo y la
//! altura de las voces y los instrumentos se conserva.
//!
//! Cada salto escribe [`HOP`] fotogramas. Cada ventana (de [`WINDOW`] fotogramas, con Hann) busca en la
//! entrada el punto que mejor enlaza con lo anterior, y así no suena «metálico» ni con saltos.

use std::collections::VecDeque;
use std::f32::consts::TAU;

/// Fotogramas de salida por salto.
pub const HOP: usize = 256;
/// Ventana de análisis: 4 saltos, así que las ventanas de Hann suman 2 y se normaliza con 0,5.
pub const WINDOW: usize = 4 * HOP;
/// Lo que la ventana siguiente tiene en común con la anterior.
const OVERLAP: usize = WINDOW - HOP;
/// Cuánto se busca a cada lado del punto natural (fotogramas de entrada).
const SEARCH: usize = 32;
/// Peso del sesgo hacia el punto natural (0 = sin sesgo).
const BIAS: f32 = 0.05;
pub const MIN_TEMPO: f32 = 0.5;
pub const MAX_TEMPO: f32 = 2.0;

pub struct Stretch {
    tempo: f32,
    hann: Vec<f32>,
    /// Lo que queda por entregar de las ventanas ya sumadas (`WINDOW` fotogramas intercalados).
    acc: Vec<f32>,
    /// Suma de las ventanas que han llegado a cada posición: al arrancar (o tras un salto) aún no suman 2,
    /// y dividir por ella mantiene el volumen desde el primer fotograma.
    wsum: Vec<f32>,
    /// Saltos hechos desde el último reinicio, y fotogramas de entrada consumidos desde entonces.
    hops: u64,
    consumed: u64,
}

impl Stretch {
    pub fn new() -> Stretch {
        let hann = (0..WINDOW).map(|t| 0.5 - 0.5 * (TAU * t as f32 / WINDOW as f32).cos()).collect();
        Stretch { tempo: 1.0, hann, acc: Vec::new(), wsum: Vec::new(), hops: 0, consumed: 0 }
    }

    pub fn tempo(&self) -> f32 {
        self.tempo
    }

    /// Cambia la velocidad (0,5 a 2) y olvida lo que quedaba a medias.
    pub fn set_tempo(&mut self, tempo: f32) {
        self.tempo = tempo.clamp(MIN_TEMPO, MAX_TEMPO);
        self.reset();
    }

    /// Olvida la ventana a medias (salto, carga o parada).
    pub fn reset(&mut self) {
        self.acc.clear();
        self.wsum.clear();
        self.hops = 0;
        self.consumed = 0;
    }

    /// Fotogramas de entrada que hacen falta por delante para un salto (con la búsqueda).
    pub fn needs(&self) -> usize {
        self.advance() + 2 * SEARCH + WINDOW
    }

    /// Fotogramas de entrada que avanza un salto en el tiempo natural.
    fn advance(&self) -> usize {
        (HOP as f32 * self.tempo).round() as usize
    }

    /// Un salto. `input(t, c)` lee el fotograma `t` (0 = el primero sin consumir) del canal `c`.
    /// Añade [`HOP`] fotogramas intercalados a `out` y devuelve cuántos fotogramas de entrada hay que
    /// consumir antes del siguiente salto.
    pub fn hop(&mut self, ch: usize, input: impl Fn(usize, usize) -> f32, out: &mut VecDeque<f32>) -> usize {
        if self.acc.len() != WINDOW * ch {
            self.acc = vec![0.0; WINDOW * ch];
            self.wsum = vec![0.0; WINDOW];
        }
        for t in 0..WINDOW {
            let w = self.hann[t];
            self.wsum[t] += w;
            for c in 0..ch {
                self.acc[t * ch + c] += w * input(t, c);
            }
        }
        for t in 0..HOP {
            let norm = self.wsum[t];
            for c in 0..ch {
                let v = self.acc[t * ch + c];
                out.push_back(if norm > 1e-3 { v / norm } else { 0.0 });
            }
        }
        self.acc.copy_within(HOP * ch.., 0);
        let len = self.acc.len();
        self.acc[len - HOP * ch..].fill(0.0);
        self.wsum.copy_within(HOP.., 0);
        self.wsum[WINDOW - HOP..].fill(0.0);

        // Dónde debería empezar el siguiente salto (medido desde el inicio, no desde el último punto elegido,
        // para que los pequeños desvíos no se acumulen) y el mejor vecino: el que mejor continúa lo que suena.
        let ideal = (self.hops + 1) as f64 * HOP as f64 * self.tempo as f64;
        let natural = (ideal - self.consumed as f64).round().max(SEARCH as f64 + 1.0) as usize;
        let mut target_energy = 1e-9f32;
        for t in 0..OVERLAP {
            for c in 0..ch {
                let y = input(HOP + t, c);
                target_energy += y * y;
            }
        }
        let mut best = natural;
        let mut best_score = f32::MIN;
        for k in 0..=2 * SEARCH {
            let cand = natural + k - SEARCH;
            let (mut dot, mut energy) = (0.0f32, 1e-9f32);
            for t in 0..OVERLAP {
                for c in 0..ch {
                    let x = input(cand + t, c);
                    dot += input(HOP + t, c) * x;
                    energy += x * x;
                }
            }
            // Correlación normalizada, con un sesgo pequeño hacia el punto natural: un tono periódico
            // se parece a sí mismo cada periodo y, sin sesgo, la búsqueda se iría siempre a un extremo.
            let offset = (k as f32 - SEARCH as f32).abs() / SEARCH as f32;
            let score = dot / (energy.sqrt() * target_energy.sqrt()) - BIAS * offset;
            if score > best_score {
                best_score = score;
                best = cand;
            }
        }
        self.hops += 1;
        self.consumed += best as u64;
        best
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::f32::consts::PI;

    /// Tono puro a 440 Hz, estéreo, a 44,1 kHz; cada canal igual.
    fn tone(frames: usize) -> Vec<f32> {
        (0..frames * 2).map(|i| (2.0 * PI * 440.0 * (i / 2) as f32 / 44_100.0).sin() * 8000.0).collect()
    }

    /// Estira `src` con la velocidad dada; devuelve la salida intercalada.
    fn run(src: &[f32], tempo: f32) -> Vec<f32> {
        let mut s = Stretch::new();
        s.set_tempo(tempo);
        let ch = 2;
        let mut pos = 0usize;
        let mut out = VecDeque::new();
        while pos + s.needs() < src.len() / ch {
            let base = pos;
            let consumed = s.hop(ch, |t, c| src.get((base + t) * ch + c).copied().unwrap_or(0.0), &mut out);
            pos += consumed;
        }
        out.into_iter().collect()
    }

    /// Frecuencia aproximada por cruces por cero (estéreo, se mira el canal izquierdo).
    fn frequency(samples: &[f32]) -> f32 {
        let left: Vec<f32> = samples.iter().step_by(2).copied().collect();
        let mut crossings = 0usize;
        for w in left.windows(2) {
            if (w[0] < 0.0) != (w[1] < 0.0) {
                crossings += 1;
            }
        }
        crossings as f32 / 2.0 / (left.len() as f32 / 44_100.0)
    }

    #[test]
    fn duration_follows_the_tempo() {
        let src = tone(44_100);
        let fast = run(&src, 2.0).len() / 2;
        let slow = run(&src, 0.5).len() / 2;
        // Un segundo a doble velocidad dura ~0,5 s; a media velocidad, ~2 s.
        assert!((fast as f32 - 22_050.0).abs() < 4_000.0, "fast={fast}");
        assert!((slow as f32 - 88_200.0).abs() < 8_000.0, "slow={slow}");
    }

    #[test]
    fn pitch_is_kept_when_the_speed_changes() {
        let src = tone(44_100 * 2);
        for tempo in [0.75f32, 1.25, 1.5] {
            let out = run(&src, tempo);
            let f = frequency(&out[..out.len().min(44_100 * 2 * 2)]);
            assert!((f - 440.0).abs() < 25.0, "tempo {tempo}: {f} Hz (debería seguir en 440)");
        }
    }

    #[test]
    fn steady_tone_keeps_its_level() {
        let src = tone(44_100);
        let out = run(&src, 1.25);
        let mid = &out[out.len() / 4..out.len() * 3 / 4];
        let peak = mid.iter().fold(0.0f32, |m, v| m.max(v.abs()));
        assert!(peak > 6_000.0 && peak < 9_500.0, "peak={peak}");
    }

    #[test]
    fn tempo_is_clamped_and_reset_forgets_the_window() {
        let mut s = Stretch::new();
        s.set_tempo(9.0);
        assert_eq!(s.tempo(), MAX_TEMPO);
        s.set_tempo(0.01);
        assert_eq!(s.tempo(), MIN_TEMPO);
        let mut out = VecDeque::new();
        s.hop(1, |_, _| 1.0, &mut out);
        s.reset();
        assert!(s.acc.is_empty());
    }
}
