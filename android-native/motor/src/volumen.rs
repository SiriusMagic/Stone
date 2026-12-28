//! Igualar el volumen: medir lo fuerte que suena una canción (LUFS, norma ITU-R BS.1770, con `ebur128`) y con cuánta
//! ganancia queda como las demás. Solo cambia el volumen de la canción entera: dentro de ella nada se comprime.

use ebur128::{EbuR128, Mode};

use crate::player::Pcm;

/// Lo fuerte que debe sonar todo, en LUFS.
pub const OBJETIVO: f32 = -14.0;
/// Hasta dónde puede llegar un pico al subir una canción floja (−1 dB).
pub const TECHO: f32 = 0.891;
/// Lo más que se sube una canción: más, y lo que suena es el ruido de la grabación.
const SUBIDA: f32 = 2.0;
/// Se escuchan tres trozos de estos segundos (al 20, 50 y 80 %): basta para saber cómo suena y cuesta poco.
const TROZO_S: u64 = 10;

#[derive(Clone, Copy, Debug, PartialEq)]
pub struct Medida { pub lufs: f32, pub pico: f32 }

/// Escucha tres trozos (o toda, si es corta). `None` si es silencio o no se pudo.
pub fn mide(pcm: &mut dyn Pcm) -> Option<Medida> {
    let (canales, hz, dura) = (pcm.channels() as usize, pcm.sample_rate() as usize, pcm.duration_ms());
    if canales == 0 || hz == 0 { return None }
    let mut m = EbuR128::new(canales as u32, hz as u32, Mode::I | Mode::SAMPLE_PEAK).ok()?;
    let entera = dura <= TROZO_S * 4_000;
    let sitios = if entera { vec![0] } else { [20, 50, 80].map(|p| dura * p / 100).to_vec() };
    let tope = if entera { usize::MAX } else { TROZO_S as usize * hz * canales };
    for ms in sitios {
        if ms > 0 { pcm.seek(ms); }
        let mut van = 0;
        while van < tope {
            let Some(t) = pcm.next() else { break };
            let t = &t[..t.len() / canales * canales];
            m.add_frames_i16(t).ok()?;
            van += t.len().max(1);
        }
    }
    let lufs = m.loudness_global().ok()? as f32;
    let pico = (0..canales as u32).filter_map(|c| m.sample_peak(c).ok()).fold(0.0, f64::max) as f32;
    (lufs.is_finite() && lufs > -70.0).then_some(Medida { lufs, pico })
}

/// Por cuánto se multiplica la canción. Subir está limitado: por el pico conocido y por [`SUBIDA`].
pub fn ganancia(m: Medida) -> f32 {
    let g = 10f32.powf((OBJETIVO - m.lufs) / 20.0);
    if g <= 1.0 { g } else { g.min(TECHO / m.pico.max(0.001)).clamp(1.0, SUBIDA) }
}

/// La ganancia de una canción mientras se decodifica.
pub struct Nivel { objetivo: f32, actual: f32, empezada: bool }

impl Nivel {
    pub fn nuevo() -> Self { Nivel { objetivo: 1.0, actual: 1.0, empezada: false } }

    /// Antes de empezar entra directa; si ya suena, llega poco a poco.
    pub fn pon(&mut self, g: f32) {
        self.objetivo = if g.is_finite() { g.clamp(0.01, SUBIDA) } else { 1.0 };
        if !self.empezada { self.actual = self.objetivo }
    }

    /// Aplica la ganancia al trozo. Con 1 no lo toca: sale bit a bit como entró.
    pub fn aplica(&mut self, trozo: &mut [i16], canales: usize, hz: u32) {
        self.empezada = true;
        if self.objetivo == 1.0 && self.actual == 1.0 { return }
        // Un pico que no se oyó al medir: se baja ya lo que queda de canción, en vez de recortarlo.
        if self.objetivo > 1.0 {
            let pico = trozo.iter().map(|s| s.unsigned_abs()).max().unwrap_or(0) as f32 / 32768.0;
            if pico * self.objetivo > TECHO {
                self.objetivo = (TECHO / pico).max(1.0);
                self.actual = self.actual.min(self.objetivo);
            }
        }
        // De una ganancia a otra, a 20 dB por segundo.
        let paso = 10f32.powf(1.0 / hz.max(1) as f32);
        for f in trozo.chunks_mut(canales.max(1)) {
            if self.actual < self.objetivo { self.actual = (self.actual * paso).min(self.objetivo) }
            else if self.actual > self.objetivo { self.actual = (self.actual / paso).max(self.objetivo) }
            for s in f { *s = (*s as f32 * self.actual).round() as i16 }
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    /// Un tono de 1 kHz a 48 kHz, en estéreo.
    struct Tono { nivel: f32, total: usize, va: usize }
    impl Pcm for Tono {
        fn sample_rate(&self) -> u32 { 48_000 }
        fn channels(&self) -> u8 { 2 }
        fn duration_ms(&self) -> u64 { self.total as u64 / 48 }
        fn next(&mut self) -> Option<Vec<i16>> {
            let n = (self.total - self.va).min(4_096);
            if n == 0 { return None }
            let v = (self.va..self.va + n).flat_map(|i| { let s = (i as f32 * std::f32::consts::TAU / 48.0).sin() * self.nivel * 32767.0; [s as i16; 2] }).collect();
            self.va += n;
            Some(v)
        }
        fn seek(&mut self, ms: u64) -> u64 { self.va = ms as usize * 48; ms }
    }
    fn tono(db: f32, s: usize) -> Tono { Tono { nivel: 10f32.powf(db / 20.0), total: s * 48_000, va: 0 } }

    #[test]
    fn mide_como_la_norma() {
        // BS.1770: un tono de 1 kHz a −23 dBFS en los dos canales son −23 LUFS (más 3 por ser dos, menos 3 por ser seno).
        for (db, s) in [(-23.0, 5), (-23.0, 300), (-9.0, 100)] {
            let m = mide(&mut tono(db, s)).unwrap();
            assert!((m.lufs - db).abs() < 0.1, "{db} dBFS, {s} s: {} LUFS", m.lufs);
            assert!((20.0 * m.pico.log10() - db).abs() < 0.1);
        }
        assert_eq!(mide(&mut tono(-120.0, 5)), None, "silencio");
        assert_eq!(mide(&mut tono(-20.0, 0)), None, "vacía");
    }

    #[test]
    fn todas_acaban_sonando_igual_y_ninguna_se_recorta() {
        for db in [-5.0, -12.0, -17.0, -19.0] {
            let mut n = Nivel::nuevo();
            n.pon(ganancia(mide(&mut tono(db, 60)).unwrap()));
            let mut t = tono(db, 60);
            struct Listo(Vec<Vec<i16>>);
            impl Pcm for Listo {
                fn sample_rate(&self) -> u32 { 48_000 }
                fn channels(&self) -> u8 { 2 }
                fn duration_ms(&self) -> u64 { 5_000 }
                fn next(&mut self) -> Option<Vec<i16>> { (!self.0.is_empty()).then(|| self.0.remove(0)) }
                fn seek(&mut self, ms: u64) -> u64 { ms }
            }
            let v = std::iter::from_fn(|| t.next()).take(60).map(|mut c| { n.aplica(&mut c, 2, 48_000); c }).collect();
            let m = mide(&mut Listo(v)).unwrap();
            assert!((m.lufs - OBJETIVO).abs() < 0.2, "{db}: {}", m.lufs);
        }
        // Muy floja: se sube como mucho al doble.
        assert_eq!(ganancia(Medida { lufs: -40.0, pico: 0.05 }), 2.0);
        // Floja pero con picos altos (clásica): se deja como está.
        assert_eq!(ganancia(Medida { lufs: -24.0, pico: 0.95 }), 1.0);
    }

    #[test]
    fn sin_ganancia_no_toca_nada_y_un_pico_inesperado_no_se_recorta() {
        let v: Vec<i16> = (0..2_000).map(|i| (i * 37 % 65_536) as i16).collect();
        let mut igual = v.clone();
        Nivel::nuevo().aplica(&mut igual, 2, 48_000);
        assert_eq!(igual, v);
        let mut n = Nivel::nuevo();
        n.pon(2.0);
        let mut flojo = vec![1_000i16; 200];
        n.aplica(&mut flojo, 2, 48_000);
        assert!(flojo.iter().all(|&s| s == 2_000));
        let mut fuerte = vec![30_000i16; 200];
        n.aplica(&mut fuerte, 2, 48_000);
        assert!(fuerte.iter().all(|&s| s == 30_000), "{}", fuerte[0]);
        // Ya sonando, el cambio llega poco a poco.
        let mut n = Nivel::nuevo();
        n.aplica(&mut [10_000; 200], 2, 48_000);
        n.pon(0.5);
        let mut t = vec![10_000i16; 96_000];
        n.aplica(&mut t, 2, 48_000);
        assert!(t[0] > 9_990 && t[95_999] == 5_000 && t.windows(4).all(|w| w[0] - w[3] <= 2));
    }
}
