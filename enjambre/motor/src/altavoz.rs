//! Mantiene el sonido de este teléfono pegado a la hora común. Android dice cuándo saldrá por el altavoz el próximo
//! trozo; aquí se compara con por dónde va la canción y se corrige: un poco más rápido o más lento si la diferencia es
//! pequeña (no se oye), o un salto con fundido si es grande.
use crate::musica::{self, PARTES};

/// Más separado que esto no se arrastra: se salta.
const SALTO_S: f64 = 0.03;
/// Corrección de velocidad como mucho: 0,4 %, unas 7 centésimas de semitono y solo un instante.
const TIRA_MAX: f64 = 0.004;

/// Qué debe sonar ahora.
#[derive(Clone, Copy, Debug, PartialEq)]
pub enum Suena { Nada, Clic, Cancion(usize) }

#[derive(Default)]
pub struct Altavoz {
    /// Segundo de la canción de la próxima muestra, si ya está en marcha.
    va: Option<f64>,
    ganancia: [f32; PARTES],
    clic: bool,
    cual: usize,
    mezcla: Vec<f32>,
    /// Última diferencia medida (s), para enseñarla.
    pub error: f64,
}

impl Altavoz {
    /// Rellena `out` (mono, `ritmo` muestras por segundo). `debe` es el segundo de canción en el que saldrá la primera.
    pub fn llena(&mut self, que: Suena, debe: f64, partes: u8, ritmo: f64, out: &mut [i16]) {
        let mut mezcla = std::mem::take(&mut self.mezcla);
        mezcla.clear();
        mezcla.resize(out.len(), 0.0);
        let dt = 1.0 / ritmo;
        let debe = if debe.is_finite() { debe } else { 0.0 };
        let cambia = match que { Suena::Nada => true, Suena::Clic => !self.clic, Suena::Cancion(c) => self.clic || c != self.cual };
        let lejos = self.va.is_some_and(|va| (debe - va).abs() > SALTO_S);
        if self.va.is_some() && (cambia || lejos) {
            // Este trozo se apaga donde iba; el siguiente empieza ya en su sitio.
            self.pinta(dt, 0, true, &mut mezcla);
            self.va = None;
            self.ganancia = [0.0; PARTES];
        } else if que != Suena::Nada {
            if self.va.is_none() {
                self.va = Some(debe);
                self.clic = que == Suena::Clic;
                if let Suena::Cancion(c) = que { self.cual = c; }
            }
            self.error = debe - self.va.unwrap_or(debe);
            let paso = dt * (1.0 + (self.error * 0.5).clamp(-TIRA_MAX, TIRA_MAX));
            self.pinta(paso, partes, false, &mut mezcla);
        }
        for (o, m) in out.iter_mut().zip(&mezcla) { *o = ((m * 0.62).tanh() * 32_000.0) as i16; }
        self.mezcla = mezcla;
    }

    fn pinta(&mut self, dt: f64, partes: u8, apaga: bool, mezcla: &mut [f32]) {
        let Some(va) = self.va else { return };
        if self.clic {
            if !apaga { musica::clic(va, dt, mezcla); }
        } else {
            // Las partes entran y salen en unos 40 ms: al irse un teléfono, los demás recogen lo suyo sin chasquidos.
            let sube = mezcla.len() as f32 * dt as f32 / 0.04;
            let g: [(f32, f32); PARTES] = std::array::from_fn(|p| {
                let (de, a) = (self.ganancia[p], if partes >> p & 1 == 1 { 1.0 } else { 0.0 });
                (de, if apaga { 0.0 } else { de + (a - de).clamp(-sube, sube) })
            });
            musica::toca(self.cual, va, dt, &g, mezcla);
            for p in 0..PARTES { self.ganancia[p] = g[p].1; }
        }
        self.va = Some(va + dt * mezcla.len() as f64);
    }
}
