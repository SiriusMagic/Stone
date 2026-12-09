//! Efectos del motor, aplicados al sonido antes de salir: ecualizador de 10 bandas, refuerzo de volumen por encima
//! del 100 % y un limitador suave para que nada sature. Sustituyen a los efectos de Android (`Equalizer`,
//! `LoudnessEnhancer`, `DynamicsProcessing`) que necesitaban la sesión de audio de ExoPlayer.

/// Frecuencias centrales de las 10 bandas (las mismas que la pantalla del ecualizador).
pub const BANDS_HZ: [f32; 10] = [31.0, 62.0, 125.0, 250.0, 500.0, 1000.0, 2000.0, 4000.0, 8000.0, 16000.0];
/// Decibelios de un valor ±10 en la pantalla.
const MAX_DB: f32 = 12.0;
const Q: f32 = 1.41;
const MAX_CHANNELS: usize = 8;

/// Filtro de pico (RBJ Audio EQ Cookbook).
#[derive(Clone, Copy, Default)]
struct Biquad {
    b0: f32, b1: f32, b2: f32, a1: f32, a2: f32,
}

impl Biquad {
    fn peaking(rate: u32, freq: f32, db: f32) -> Biquad {
        let nyquist = rate as f32 / 2.0;
        if db == 0.0 || freq >= nyquist * 0.95 {
            return Biquad { b0: 1.0, ..Default::default() };
        }
        let a = 10f32.powf(db / 40.0);
        let w = std::f32::consts::TAU * freq / rate as f32;
        let alpha = w.sin() / (2.0 * Q);
        let a0 = 1.0 + alpha / a;
        Biquad {
            b0: (1.0 + alpha * a) / a0,
            b1: (-2.0 * w.cos()) / a0,
            b2: (1.0 - alpha * a) / a0,
            a1: (-2.0 * w.cos()) / a0,
            a2: (1.0 - alpha / a) / a0,
        }
    }
}

/// Memoria de un filtro para un canal.
#[derive(Clone, Copy, Default)]
struct State {
    x1: f32, x2: f32, y1: f32, y2: f32,
}

pub struct Effects {
    rate: u32,
    eq_on: bool,
    values: [i8; 10],
    filters: [Biquad; 10],
    states: [[State; 10]; MAX_CHANNELS],
    /// Ganancia lineal del refuerzo (1.0 = 100 %).
    boost: f32,
}

impl Default for Effects {
    fn default() -> Self {
        Effects { rate: 44_100, eq_on: false, values: [0; 10], filters: [Biquad { b0: 1.0, ..Default::default() }; 10],
            states: [[State::default(); 10]; MAX_CHANNELS], boost: 1.0 }
    }
}

impl Effects {
    /// Valores de −10 a +10 por banda, como en la pantalla.
    pub fn set_equalizer(&mut self, enabled: bool, values: &[i32]) {
        self.eq_on = enabled;
        for (i, v) in self.values.iter_mut().enumerate() {
            *v = values.get(i).copied().unwrap_or(0).clamp(-10, 10) as i8;
        }
        self.rebuild();
    }

    /// Volumen en porcentaje: por encima de 100 sube en decibelios (como antes con `LoudnessEnhancer`), hasta 300.
    pub fn set_boost_percent(&mut self, percent: i32) {
        self.boost = (percent.clamp(100, 300) as f32) / 100.0;
    }

    pub fn set_rate(&mut self, rate: u32) {
        if rate != self.rate {
            self.rate = rate.max(8000);
            self.rebuild();
        }
    }

    fn rebuild(&mut self) {
        for (i, f) in self.filters.iter_mut().enumerate() {
            *f = Biquad::peaking(self.rate, BANDS_HZ[i], self.values[i] as f32 / 10.0 * MAX_DB);
        }
        self.states = [[State::default(); 10]; MAX_CHANNELS];
    }

    /// ¿Hay algo que hacer? Sin ecualizador ni refuerzo, el sonido sale intacto (bit a bit).
    pub fn active(&self) -> bool {
        (self.eq_on && self.values.iter().any(|&v| v != 0)) || self.boost > 1.0
    }

    /// Procesa sonido intercalado en el sitio.
    pub fn process(&mut self, pcm: &mut [i16], channels: usize) {
        if !self.active() || channels == 0 {
            return;
        }
        let eq = self.eq_on;
        for frame in pcm.chunks_exact_mut(channels) {
            for (c, sample) in frame.iter_mut().enumerate().take(MAX_CHANNELS) {
                let mut x = *sample as f32 / 32768.0;
                if eq {
                    for (band, f) in self.filters.iter().enumerate() {
                        let s = &mut self.states[c][band];
                        let y = f.b0 * x + f.b1 * s.x1 + f.b2 * s.x2 - f.a1 * s.y1 - f.a2 * s.y2;
                        s.x2 = s.x1; s.x1 = x; s.y2 = s.y1; s.y1 = y;
                        x = y;
                    }
                }
                *sample = (limit(x * self.boost) * 32767.0) as i16;
            }
        }
    }
}

/// Limitador suave: deja pasar intacto lo que está por debajo de −3 dBFS y curva lo de arriba sin pasar de 1.
fn limit(x: f32) -> f32 {
    const KNEE: f32 = 0.707;
    let a = x.abs();
    if a <= KNEE {
        x
    } else {
        let over = (a - KNEE) / (1.0 - KNEE);
        x.signum() * (KNEE + (1.0 - KNEE) * over.tanh())
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn tone(freq: f32, frames: usize, amp: f32) -> Vec<i16> {
        (0..frames).flat_map(|i| {
            let v = ((i as f32 / 44_100.0) * freq * std::f32::consts::TAU).sin() * amp * 32767.0;
            [v as i16, v as i16]
        }).collect()
    }

    fn peak(pcm: &[i16]) -> i32 {
        pcm[pcm.len() / 2..].iter().map(|s| (*s as i32).abs()).max().unwrap()
    }

    #[test]
    fn off_leaves_sound_untouched() {
        let mut fx = Effects::default();
        fx.set_equalizer(true, &[0; 10]);
        let original = tone(1000.0, 4410, 0.5);
        let mut pcm = original.clone();
        fx.process(&mut pcm, 2);
        assert_eq!(pcm, original);
    }

    #[test]
    fn a_band_lifts_only_its_frequency() {
        let mut fx = Effects::default();
        let mut values = [0; 10];
        values[5] = 10; // +12 dB a 1 kHz
        fx.set_equalizer(true, &values);
        let mut at_1k = tone(1000.0, 8820, 0.1);
        let mut at_62 = tone(62.0, 8820, 0.1);
        let before = peak(&at_1k);
        fx.process(&mut at_1k, 2);
        let mut fx2 = Effects::default();
        fx2.set_equalizer(true, &values);
        let before_low = peak(&at_62);
        fx2.process(&mut at_62, 2);
        let gain = peak(&at_1k) as f32 / before as f32;
        assert!(gain > 3.0 && gain < 4.5, "+12 dB ≈ ×4: {gain}");
        let low = peak(&at_62) as f32 / before_low as f32;
        assert!((low - 1.0).abs() < 0.1, "62 Hz casi igual: {low}");
    }

    #[test]
    fn boost_raises_quiet_sound_and_never_clips() {
        let mut fx = Effects::default();
        fx.set_boost_percent(200);
        let mut quiet = tone(440.0, 4410, 0.1);
        let before = peak(&quiet);
        fx.process(&mut quiet, 2);
        assert!((peak(&quiet) as f32 / before as f32 - 2.0).abs() < 0.05);
        let mut loud = tone(440.0, 4410, 0.99);
        fx.set_boost_percent(300);
        fx.process(&mut loud, 2);
        assert!(peak(&loud) <= 32767);
        // Sin saltos de signo (lo que sonaría como un chasquido al saturar).
        assert!(loud.windows(2).all(|w| (w[0] as i32 - w[1] as i32).abs() < 20_000));
        fx.set_boost_percent(50);
        assert!(!fx.active(), "por debajo de 100 % lo hace el volumen, no el refuerzo");
    }
}
