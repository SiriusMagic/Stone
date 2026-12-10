//! Cancelación de ruido activa propia (ANC): filtro FxLMS normalizado (NLMS filtrado).
//!
//! Principio: un micrófono de referencia oye el ruido de fuera; el filtro calcula una
//! onda opuesta y la sale por el altavoz. Un micrófono de error (en el oído) mide lo que
//! queda y el filtro se corrige con ese error.
//!
//! Modelo, por muestra `n`:
//! - `x[n]`  referencia (ruido que llega al micrófono de referencia).
//! - `y[n]`  antirruido que se envía al altavoz: `y = Σ w[k]·x[n-k]`.
//! - `e[n]`  error medido en el oído (ruido primario + lo que aportó el altavoz).
//! - `ŝ`     estimación de la trayectoria secundaria (altavoz → oído). Se usa para
//!           filtrar `x` antes de adaptar (eso es lo que hace «filtrado»).
//!
//! Límite físico que muestran las pruebas: el antirruido solo cancela si llega al oído
//! antes o a la vez que el ruido. Si el retardo del altavoz (p. ej. Bluetooth) supera al del
//! ruido, no puede cancelar nada. Por eso el ANC propio se diseña para audífonos cableados.
//!
//! Sin dependencias ni asignaciones en `process`: apto para el camino de audio en tiempo real.

/// Historial circular de muestras; `get(0)` es la más reciente.
struct History {
    buf: Vec<f32>,
    pos: usize,
}

impl History {
    fn new(len: usize) -> Self {
        Self { buf: vec![0.0; len.max(1)], pos: 0 }
    }

    fn push(&mut self, v: f32) {
        self.buf[self.pos] = v;
        self.pos = (self.pos + 1) % self.buf.len();
    }

    /// Muestra de hace `k` pasos (`k = 0` es la última empujada). `k` fuera de rango da 0.
    fn get(&self, k: usize) -> f32 {
        let n = self.buf.len();
        if k >= n {
            return 0.0;
        }
        self.buf[(self.pos + n - 1 - k) % n]
    }

    fn clear(&mut self) {
        self.buf.iter_mut().for_each(|v| *v = 0.0);
        self.pos = 0;
    }
}

/// Cancelador de ruido de un canal (un altavoz, un micrófono de error).
pub struct Canceller {
    /// Pesos del filtro de control, `taps` coeficientes.
    w: Vec<f32>,
    /// Estimación de la trayectoria secundaria.
    s_hat: Vec<f32>,
    /// Historial de la referencia `x`.
    x: History,
    /// Historial de la referencia filtrada por `ŝ` (`fx`), longitud `taps`.
    fx: History,
    /// Paso de adaptación (NLMS, entre 0 y 2; prácticamente 0.1–0.5).
    mu: f32,
}

/// Valor mínimo del denominador NLMS: evita dividir por casi cero en silencio.
const EPS: f32 = 1e-6;

impl Canceller {
    /// `taps`: longitud del filtro de control. `secondary`: estimación de la trayectoria
    /// secundaria (respuesta al impulso). `mu`: paso de adaptación.
    pub fn new(taps: usize, secondary: &[f32], mu: f32) -> Self {
        assert!(taps > 0, "el filtro necesita al menos un coeficiente");
        assert!(mu > 0.0 && mu < 2.0, "mu debe estar entre 0 y 2");
        let s_hat = if secondary.is_empty() { vec![1.0] } else { secondary.to_vec() };
        let x_len = taps.max(s_hat.len());
        Self {
            w: vec![0.0; taps],
            s_hat,
            x: History::new(x_len),
            fx: History::new(taps),
            mu,
        }
    }

    /// Procesa una muestra: recibe la referencia y el error del oído, devuelve el antirruido
    /// que se envía al altavoz.
    pub fn process(&mut self, reference: f32, error: f32) -> f32 {
        self.x.push(reference);

        // fx[n] = Σ ŝ[j]·x[n-j]: la referencia tal como la oirá el oído.
        let mut filtered = 0.0;
        for (j, &s) in self.s_hat.iter().enumerate() {
            filtered += s * self.x.get(j);
        }
        self.fx.push(filtered);

        // Antirruido: y[n] = Σ w[k]·x[n-k].
        let mut anti = 0.0;
        for (k, &w) in self.w.iter().enumerate() {
            anti += w * self.x.get(k);
        }

        // Adaptación NLMS con la referencia filtrada.
        let mut norm = EPS;
        for k in 0..self.w.len() {
            let f = self.fx.get(k);
            norm += f * f;
        }
        // Descenso de gradiente sobre e²: w ← w − μ·e·fx / ‖fx‖².
        let step = self.mu * error / norm;
        for k in 0..self.w.len() {
            self.w[k] -= step * self.fx.get(k);
        }

        anti
    }

    /// Borra pesos e historial (p. ej. al cambiar de pista o de ruta de audio).
    pub fn reset(&mut self) {
        self.w.iter_mut().for_each(|w| *w = 0.0);
        self.x.clear();
        self.fx.clear();
    }

    /// Pesos actuales (para diagnóstico y pruebas).
    pub fn weights(&self) -> &[f32] {
        &self.w
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    /// Simulación: primario `p` (ruido → oído), secundario `s` (altavoz → oído), `s_hat` lo
    /// que cree el filtro. Devuelve (potencia del ruido, potencia residual) de la última mitad.
    fn simulate(
        noise: &dyn Fn(usize) -> f32,
        n: usize,
        p: &[f32],
        s: &[f32],
        s_hat: &[f32],
        taps: usize,
        mu: f32,
    ) -> (f64, f64) {
        let mut c = Canceller::new(taps, s_hat, mu);
        let mut x_hist = vec![0.0f32; n];
        let mut y_hist = vec![0.0f32; n];
        let mut d_pow = 0.0f64;
        let mut e_pow = 0.0f64;
        let half = n / 2;
        for i in 0..n {
            let x = noise(i);
            x_hist[i] = x;
            // Ruido primario en el oído: d[i] = Σ p[j]·x[i-j].
            let mut d = 0.0f32;
            for (j, &pj) in p.iter().enumerate() {
                if i >= j {
                    d += pj * x_hist[i - j];
                }
            }
            // Lo que aporta el altavoz al oído: Σ s[j]·y[i-j].
            let mut sy = 0.0f32;
            for (j, &sj) in s.iter().enumerate() {
                if i >= j {
                    sy += sj * y_hist[i - j];
                }
            }
            let e = d + sy;
            let y = c.process(x, e);
            y_hist[i] = y;
            if i >= half {
                d_pow += (d as f64) * (d as f64);
                e_pow += (e as f64) * (e as f64);
            }
        }
        (d_pow, e_pow)
    }

    fn db(ratio: f64) -> f64 {
        10.0 * ratio.log10()
    }

    /// Ruido de baja frecuencia: tres tonos de motor (60, 120, 180 Hz a 16 kHz).
    fn engine_hum(i: usize) -> f32 {
        let t = i as f32 / 16_000.0;
        let tau = std::f32::consts::TAU;
        0.5 * (tau * 60.0 * t).sin() + 0.3 * (tau * 120.0 * t + 1.0).sin() + 0.2 * (tau * 180.0 * t + 2.0).sin()
    }

    /// Camino primario: retardo de 20 muestras y una pequeña reverberación.
    fn primary() -> Vec<f32> {
        let mut p = vec![0.0f32; 24];
        p[20] = 0.6;
        p[21] = 0.3;
        p[23] = 0.1;
        p
    }

    /// Camino secundario (altavoz → oído): retardo de 8 muestras.
    fn secondary(delay: usize) -> Vec<f32> {
        let mut s = vec![0.0f32; delay + 3];
        s[delay] = 0.8;
        s[delay + 1] = 0.2;
        s
    }

    #[test]
    fn cancels_steady_low_frequency_hum_when_sound_arrives_in_time() {
        let s = secondary(8);
        let (d, e) = simulate(&engine_hum, 32_000, &primary(), &s, &s, 64, 0.05);
        let reduction = -db(e / d);
        assert!(reduction > 15.0, "reducción {reduction:.1} dB, se esperaban más de 15 dB");
    }

    #[test]
    fn still_cancels_with_an_imperfect_model_of_the_speaker_path() {
        // El filtro cree una trayectoria algo distinta de la real (ganancia y retardo cambiados).
        let real = secondary(8);
        let mut model = secondary(8);
        model[8] = 0.6;
        model[9] = 0.3;
        let (d, e) = simulate(&engine_hum, 32_000, &primary(), &real, &model, 64, 0.05);
        let reduction = -db(e / d);
        assert!(reduction > 8.0, "reducción {reduction:.1} dB con modelo imperfecto");
    }

    /// Ruido blanco determinista (no predecible): la prueba que separa lo que el filtro
    /// puede hacer de lo que la física le impide.
    fn white(n: usize) -> Vec<f32> {
        let mut seed = 987_654_321u32;
        (0..n)
            .map(|_| {
                seed = seed.wrapping_mul(1_664_525).wrapping_add(1_013_904_223);
                (seed >> 8) as f32 / (1u32 << 24) as f32 * 2.0 - 1.0
            })
            .collect()
    }

    #[test]
    fn cancels_unpredictable_noise_when_the_speaker_is_faster_than_the_primary_path() {
        // Altavoz con retardo 8 y ruido por un camino de 20: el antirruido llega a tiempo.
        let noise = white(32_000);
        let f = |i: usize| noise[i];
        let s = secondary(8);
        let (d, e) = simulate(&f, 32_000, &primary(), &s, &s, 64, 0.05);
        let reduction = -db(e / d);
        assert!(reduction > 10.0, "reducción {reduction:.1} dB, se esperaban más de 10 dB");
    }

    #[test]
    fn cannot_cancel_unpredictable_noise_when_the_speaker_is_slower_than_the_primary_path() {
        // Altavoz con retardo 30 (más que el camino de 24 del ruido): el antirruido llega tarde
        // y el ruido blanco no se puede predecir. Es el límite físico del ANC inalámbrico.
        let noise = white(32_000);
        let f = |i: usize| noise[i];
        let s = secondary(30);
        let (d, e) = simulate(&f, 32_000, &primary(), &s, &s, 64, 0.05);
        let reduction = -db(e / d);
        assert!(reduction < 3.0, "reducción {reduction:.1} dB, debería ser casi nula con retardo mayor");
    }

    #[test]
    fn stays_finite_and_bounded_under_broadband_noise() {
        // Ruido blanco determinista: el filtro no debe divergir ni producir NaN.
        let mut seed = 12345u32;
        let mut white = move || {
            seed = seed.wrapping_mul(1_664_525).wrapping_add(1_013_904_223);
            (seed >> 8) as f32 / (1u32 << 24) as f32 * 2.0 - 1.0
        };
        let mut c = Canceller::new(64, &secondary(8), 0.05);
        let mut peak = 0.0f32;
        for _ in 0..160_000 {
            let x = white();
            let y = c.process(x, 0.1 * x);
            assert!(y.is_finite());
            peak = peak.max(y.abs());
        }
        assert!(peak < 1e3, "antirruido desbocado: pico {peak}");
    }

    #[test]
    fn silence_keeps_the_filter_at_rest() {
        let mut c = Canceller::new(16, &[1.0], 0.5);
        for _ in 0..1000 {
            assert_eq!(c.process(0.0, 0.0), 0.0);
        }
        assert!(c.weights().iter().all(|&w| w == 0.0));
    }

    #[test]
    fn reset_clears_weights_and_history() {
        let mut c = Canceller::new(8, &[1.0], 0.5);
        for i in 0..200 {
            c.process(engine_hum(i), engine_hum(i));
        }
        assert!(c.weights().iter().any(|&w| w != 0.0));
        c.reset();
        assert!(c.weights().iter().all(|&w| w == 0.0));
    }

    #[test]
    #[should_panic(expected = "al menos un coeficiente")]
    fn rejects_an_empty_filter() {
        let _ = Canceller::new(0, &[1.0], 0.5);
    }

    #[test]
    #[should_panic(expected = "mu debe estar")]
    fn rejects_an_unstable_step() {
        let _ = Canceller::new(8, &[1.0], 2.5);
    }
}
