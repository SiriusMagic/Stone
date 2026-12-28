//! El reproductor de un invitado: carga la copia de la canción que toca, prepara la siguiente y se pega a la marcha del
//! anfitrión. No decide nada: solo sigue.
use std::collections::HashMap;
use std::sync::Arc;

use super::mensaje::{Clave, Marcha};
use crate::pegado::{Linea, ADELANTO_US};
use crate::player::{Engine, Pcm};

/// Un aviso puede tardar esto: cerca del cambio de canción se deja correr el sonido en vez de saltar.
const GRACIA_US: i64 = 1_500_000;
const CADA_US: i64 = 200_000;

pub struct Seguidor {
    pub motor: Arc<Engine>,
    actual: Option<(i64, Clave)>,
    siguiente: Option<(i64, Clave)>,
    cuenta: i64,
    /// Canciones cuya copia no se pudo abrir en este teléfono.
    pub mudas: HashMap<Clave, String>,
    ultima: Option<Marcha>,
    proximo: i64,
    pub suena: bool,
}

impl Seguidor {
    pub fn nuevo(motor: Arc<Engine>) -> Self {
        Seguidor { motor, actual: None, siguiente: None, cuenta: 0, mudas: HashMap::new(), ultima: None, proximo: 0, suena: false }
    }

    /// `marcha` en la hora del anfitrión, `desfase` para pasar de la de aquí a la suya. `abre` da el sonido de una copia,
    /// o None si todavía no está. Devuelve si tiene que estar sonando.
    pub fn sigue(&mut self, marcha: Option<Marcha>, desfase: Option<i64>, luego: Option<Clave>, ahora: i64,
        mut abre: impl FnMut(&Clave) -> Option<Result<Box<dyn Pcm>, String>>) -> bool {
        let (Some(m), Some(d)) = (marcha.filter(|m| m.sonando), desfase) else {
            if self.suena { self.motor.pause(); self.suena = false; }
            self.ultima = None;
            return false;
        };
        let foto = self.motor.snapshot();
        if self.siguiente.is_some_and(|s| s.0 == foto.track) { self.actual = self.siguiente.take(); }
        let aqui = m.at_us.saturating_sub(d);
        let debe = Linea { track: 0, pos_us: m.pos_us, at_us: aqui }.debe(ahora);
        let dura = foto.duration_ms as i64 * 1000;
        let sonando = self.actual.map(|a| a.1);
        // La canción se acaba aquí un instante antes que allí, o ya empezó la siguiente y el aviso viene en camino.
        let cambiando = self.suena && sonando != Some(m.clave) && luego.is_some() && sonando == luego && foto.position_ms < GRACIA_US as u64 / 1000;
        if cambiando { self.motor.sigue(None, ahora); return true }
        if sonando != Some(m.clave) || (foto.ended && debe < dura - ADELANTO_US) {
            if self.mudas.contains_key(&m.clave) { return self.calla() }
            // La que viene ya está preparada y a la actual le queda un suspiro: entra sola, sin corte.
            if self.suena && !foto.ended && self.siguiente.is_some_and(|s| s.1 == m.clave) && dura > 0 && dura - foto.position_ms as i64 * 1000 < GRACIA_US / 3 {
                self.motor.sigue(None, ahora);
                return true;
            }
            let desde = debe.saturating_add(ADELANTO_US).max(0) as u64 / 1000;
            match abre(&m.clave) {
                None => return self.calla(),
                Some(Err(e)) => { self.mudas.insert(m.clave, e); return self.calla() }
                Some(Ok(pcm)) => {
                    self.cuenta += 1;
                    self.motor.clear_next();
                    self.motor.load(self.cuenta, pcm, desde);
                    (self.actual, self.siguiente, self.ultima) = (Some((self.cuenta, m.clave)), None, None);
                }
            }
        }
        if self.siguiente.map(|s| s.1) != luego {
            self.motor.clear_next();
            self.siguiente = None;
            match luego.filter(|l| !self.mudas.contains_key(l)).and_then(|l| Some((l, abre(&l)?))) {
                Some((l, Ok(pcm))) => {
                    self.cuenta += 1;
                    self.motor.set_next(self.cuenta, pcm);
                    self.siguiente = Some((self.cuenta, l));
                }
                Some((l, Err(e))) => { self.mudas.insert(l, e); }
                None => {}
            }
        }
        if self.ultima != Some(m) || ahora >= self.proximo {
            self.ultima = Some(m);
            self.proximo = ahora + CADA_US;
            let track = self.actual.map_or(-1, |a| a.0);
            self.motor.sigue(Some(Linea { track, pos_us: m.pos_us, at_us: aqui }), ahora);
        }
        if !self.suena || !foto.playing && !foto.ended { self.motor.play(); self.suena = true; }
        true
    }

    fn calla(&mut self) -> bool {
        if self.suena { self.motor.pause(); self.suena = false; }
        self.ultima = None;
        false
    }
}
