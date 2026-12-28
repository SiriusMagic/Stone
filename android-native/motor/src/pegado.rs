//! «Escuchar juntos»: mantiene lo que suena en este teléfono pegado a una hora fijada desde fuera.
//!
//! Android dice cuándo saldrá por el altavoz cada fotograma ([`HoraDeSalida`]); la [`Linea`] dice por dónde tiene que ir
//! la canción a esa hora. Una diferencia pequeña se corrige yendo un pelo más rápido o más lento (no se oye); una
//! grande, esperando en silencio o saltando lo que sobra.

/// Más separado que esto no se arrastra: se calla o se salta (µs).
pub const SALTO_US: i64 = 25_000;
/// Con el sonido apagado se afina hasta aquí (µs).
pub const JUSTO_US: i64 = 50;
/// Más lejos que esto conviene saltar en el archivo en vez de tirar sonido ya decodificado.
pub const LEJOS_US: i64 = 2_500_000;
/// Lo que se adelanta un salto, para que dé tiempo a decodificar.
pub const ADELANTO_US: i64 = 500_000;
/// Se empieza a corregir por encima de una y se deja al bajar de la otra: así casi siempre suena el original intacto.
const EMPIEZA_US: i64 = 3_000;
const TERMINA_US: i64 = 400;
/// Como mucho un 0,4 %: unas 7 centésimas de semitono, y solo un momento.
const TIRA_MAX: f64 = 0.004;

/// «La canción `track` está en `pos_us` cuando aquí son `at_us`», y avanza sola a velocidad normal.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub struct Linea { pub track: i64, pub pos_us: i64, pub at_us: i64 }

impl Linea {
    pub fn debe(&self, ahora_us: i64) -> i64 { self.pos_us.saturating_add(ahora_us.saturating_sub(self.at_us)) }
}

/// Decide cuánto acelerar (1 = nada) para un error pequeño.
#[derive(Default)]
pub struct Tirador { tirando: bool }
impl Tirador {
    pub fn paso(&mut self, error_us: i64) -> f64 {
        let e = error_us.abs();
        self.tirando = if self.tirando { e > TERMINA_US } else { e > EMPIEZA_US };
        if self.tirando { 1.0 + (error_us as f64 / 1e6).clamp(-TIRA_MAX, TIRA_MAX) } else { 1.0 }
    }
}

/// Cuándo saldrá por el altavoz cada fotograma. Una lectura suelta baila: se suavizan, y solo salta si cambió algo.
pub struct HoraDeSalida { cero_ns: f64, leido: i64 }
impl Default for HoraDeSalida { fn default() -> Self { HoraDeSalida { cero_ns: f64::NAN, leido: 0 } } }
impl HoraDeSalida {
    pub fn olvida(&mut self) { *self = Self::default(); }
    /// ¿Toca preguntar otra vez a Android? Cada décima de segundo, o siempre mientras no se sepa.
    pub fn toca(&self, escritos: i64, ritmo: i64) -> bool { self.cero_ns.is_nan() || (escritos - self.leido).abs() * 10 >= ritmo }
    pub fn lee(&mut self, fotograma: i64, ns: i64, escritos: i64, ritmo: i64) {
        let c = ns as f64 - fotograma as f64 * 1e9 / ritmo as f64;
        self.cero_ns = if self.cero_ns.is_nan() || (c - self.cero_ns).abs() > 20e6 { c } else { self.cero_ns + (c - self.cero_ns) * 0.1 };
        self.leido = escritos;
    }
    /// Hora (µs) a la que saldrá el fotograma `n`.
    pub fn de(&self, n: i64, ritmo: i64) -> Option<i64> {
        (!self.cero_ns.is_nan()).then(|| ((self.cero_ns + n as f64 * 1e9 / ritmo as f64) / 1000.0) as i64)
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn la_hora_de_salida_se_suaviza_y_salta_si_cambia_el_altavoz() {
        let mut h = HoraDeSalida::default();
        assert_eq!(h.de(0, 48_000), None);
        h.lee(0, 1_000_000_000, 0, 48_000);
        assert_eq!(h.de(48_000, 48_000), Some(2_000_000));
        h.lee(48_000, 2_004_000_000, 48_000, 48_000);
        let uno = h.de(48_000, 48_000).unwrap();
        assert!((2_000_300..2_000_500).contains(&uno), "una lectura suelta apenas mueve: {uno}");
        h.lee(96_000, 3_200_000_000, 96_000, 48_000);
        assert_eq!(h.de(96_000, 48_000), Some(3_200_000), "un auricular Bluetooth: se cree enseguida");
        assert!(!h.toca(97_000, 48_000) && h.toca(101_000, 48_000));
    }

    #[test]
    fn solo_se_toca_el_sonido_si_hace_falta() {
        let mut t = Tirador::default();
        assert_eq!(t.paso(2_500), 1.0);
        assert!(t.paso(8_000) > 1.0 && t.paso(1_000) > 1.0, "ya corrigiendo, llega hasta el final");
        assert_eq!(t.paso(300), 1.0);
        assert!(t.paso(-20_000) >= 1.0 - 0.004 && t.paso(-20_000) < 1.0);
    }
}
