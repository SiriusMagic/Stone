//! Las reglas del enjambre, sin red ni Android: entran conexiones, mensajes y toques; salen mensajes por enviar.
//! Uno es el capitán: su reloj es la hora de todos y su escena manda. Los demás la siguen y, si él se va, siguen solos
//! un rato con la última escena y la hora que ya tenían.
use crate::mensaje::{limpia_nombre, Escena, Mensaje, Telefono, Toque, TELEFONOS_MAX, TOQUES_MAX};
use crate::musica::{self, CANCIONES};
use crate::pez;
use crate::reloj::Reloj;

/// Entre pulsar «Tocar» y la primera nota, para que la orden llegue a todos antes.
pub const AVISO_US: i64 = 900_000;
const REPITE_ESCENA_US: i64 = 1_000_000;
const PING_RAPIDO_US: i64 = 60_000;
const PING_US: i64 = 400_000;
const RAPIDOS: usize = 24;
/// Sin capitán la hora ya no se corrige: pasado esto los relojes podrían notarse separados y el enjambre se despide.
pub const HUERFANO_US: i64 = 180_000_000;
const TOQUE_CADA_US: i64 = 250_000;

struct Miembro { conexion: String, id: u8, presentado: bool, ultimo_toque: i64 }

pub struct Grupo {
    capitan: bool,
    nombre: String,
    yo: u8,
    miembros: Vec<Miembro>,
    pub escena: Escena,
    reloj: Reloj,
    /// Conexión con el capitán (solo si no lo soy).
    arriba: Option<String>,
    huerfano: Option<i64>,
    proximo_ping: i64,
    proxima_escena: i64,
    salida: Vec<(String, Vec<u8>)>,
}

impl Grupo {
    pub fn nuevo(capitan: bool, nombre: &str) -> Self {
        let nombre = limpia_nombre(nombre);
        let telefonos = if capitan { vec![Telefono { id: 0, nombre: nombre.clone() }] } else { vec![] };
        Grupo { capitan, nombre, yo: if capitan { 0 } else { u8::MAX }, miembros: vec![], escena: Escena { telefonos, ..Default::default() },
            reloj: Reloj::default(), arriba: None, huerfano: None, proximo_ping: i64::MIN, proxima_escena: 0, salida: vec![] }
    }

    pub fn es_capitan(&self) -> bool { self.capitan }
    pub fn sin_capitan(&self) -> bool { self.huerfano.is_some() }
    pub fn saca(&mut self) -> Vec<(String, Vec<u8>)> { std::mem::take(&mut self.salida) }
    fn manda(&mut self, a: &str, m: &Mensaje) { self.salida.push((a.to_string(), m.escribe())); }

    /// La hora común (µs) cuando aquí son `ahora`.
    pub fn hora(&self, ahora: i64) -> Option<i64> {
        if self.capitan { return Some(ahora) }
        self.reloj.desfase().map(|(d, _)| ahora.saturating_add(d))
    }
    /// Cuánto podría equivocarse la hora común aquí, como mucho (µs): media vuelta.
    pub fn margen(&self) -> Option<i64> { if self.capitan { Some(0) } else { self.reloj.desfase().map(|(_, v)| v / 2) } }

    pub fn mi_lugar(&self) -> Option<usize> { self.escena.telefonos.iter().position(|t| t.id == self.yo) }
    pub fn cuantos(&self) -> usize { self.escena.telefonos.len() }
    pub fn mis_partes(&self) -> u8 { self.mi_lugar().map_or(0, |i| musica::partes_de(i, self.cuantos())) }

    /// Segundos de canción a la hora común `hora`; None si no suena nada.
    pub fn segundo(&self, hora: i64) -> Option<f64> {
        (self.escena.sonando || self.escena.afinando).then(|| hora.saturating_sub(self.escena.inicio) as f64 / 1e6)
    }

    // ---- Conexiones ----

    pub fn conectado(&mut self, conexion: &str) {
        if self.capitan {
            if self.miembros.iter().any(|m| m.conexion == conexion) { return }
            let Some(id) = (1..=u8::MAX - 1).find(|i| self.miembros.iter().all(|m| m.id != *i)) else { return };
            self.miembros.push(Miembro { conexion: conexion.into(), id, presentado: false, ultimo_toque: i64::MIN });
        } else {
            self.arriba = Some(conexion.into());
            self.huerfano = None;
            self.reloj = Reloj::default();
            self.proximo_ping = i64::MIN;
            let hola = Mensaje::Hola { nombre: self.nombre.clone() };
            self.manda(conexion, &hola);
        }
    }

    pub fn desconectado(&mut self, conexion: &str, ahora: i64) {
        if self.capitan {
            let Some(i) = self.miembros.iter().position(|m| m.conexion == conexion) else { return };
            let id = self.miembros.remove(i).id;
            self.escena.telefonos.retain(|t| t.id != id);
            self.cambia(ahora);
        } else if self.arriba.as_deref() == Some(conexion) {
            self.arriba = None;
            self.huerfano = Some(ahora);
            // El que se fue es el capitán (id 0): los demás se reparten lo suyo igual, cada uno por su cuenta.
            self.escena.telefonos.retain(|t| t.id != 0);
            self.escena.afinando = false;
        }
    }

    pub fn llega(&mut self, conexion: &str, bytes: &[u8], ahora: i64) {
        let Some(m) = Mensaje::lee(bytes) else { return };
        if self.capitan { self.llega_al_capitan(conexion, m, ahora) } else if self.arriba.as_deref() == Some(conexion) { self.llega_del_capitan(m, ahora) }
    }

    fn llega_al_capitan(&mut self, conexion: &str, m: Mensaje, ahora: i64) {
        let Some(i) = self.miembros.iter().position(|m| m.conexion == conexion) else { return };
        let id = self.miembros[i].id;
        match m {
            Mensaje::Ping { t1 } => self.manda(conexion, &Mensaje::Pong { t1, t2: ahora, t3: ahora }),
            Mensaje::Hola { nombre } if !self.miembros[i].presentado && self.cuantos() < TELEFONOS_MAX => {
                self.miembros[i].presentado = true;
                self.escena.telefonos.push(Telefono { id, nombre });
                self.manda(conexion, &Mensaje::Bienvenida { id });
                self.cambia(ahora);
            }
            Mensaje::Toque { x, y } if ahora.saturating_sub(self.miembros[i].ultimo_toque) >= TOQUE_CADA_US => {
                self.miembros[i].ultimo_toque = ahora;
                self.comida(id, x, y, ahora);
            }
            _ => {}
        }
    }

    fn llega_del_capitan(&mut self, m: Mensaje, ahora: i64) {
        match m {
            Mensaje::Bienvenida { id } => self.yo = id,
            Mensaje::Pong { t1, t2, t3 } => { self.reloj.anade(t1, t2, t3, ahora); }
            // La serie evita que una escena vieja que llega tarde deshaga una nueva.
            Mensaje::Escena(e) if self.escena.telefonos.is_empty() || e.serie >= self.escena.serie => self.escena = e,
            _ => {}
        }
    }

    /// Llamar unas 20 veces por segundo.
    pub fn late(&mut self, ahora: i64) {
        if self.capitan {
            if ahora >= self.proxima_escena { self.reparte(ahora); }
        } else if let Some(c) = self.arriba.clone() {
            if ahora >= self.proximo_ping {
                self.proximo_ping = ahora + if self.reloj.cuantas() < RAPIDOS { PING_RAPIDO_US } else { PING_US };
                self.manda(&c, &Mensaje::Ping { t1: ahora });
                // Sin sitio todavía (el enjambre estaba lleno): se vuelve a presentar por si alguien se fue.
                if self.yo == u8::MAX && self.reloj.cuantas() >= RAPIDOS {
                    let hola = Mensaje::Hola { nombre: self.nombre.clone() };
                    self.manda(&c, &hola);
                }
            }
        } else if self.huerfano.is_some_and(|h| ahora.saturating_sub(h) > HUERFANO_US) {
            self.escena.sonando = false;
        }
    }

    // ---- Órdenes del capitán ----

    fn cambia(&mut self, ahora: i64) { self.escena.serie = self.escena.serie.wrapping_add(1); self.reparte(ahora); }

    fn reparte(&mut self, ahora: i64) {
        self.proxima_escena = ahora + REPITE_ESCENA_US;
        self.escena.toques.retain(|t| ahora.saturating_sub(t.cuando) < pez::TOQUE_VIVE_US);
        let m = Mensaje::Escena(self.escena.clone());
        let a: Vec<String> = self.miembros.iter().filter(|m| m.presentado).map(|m| m.conexion.clone()).collect();
        for c in a { self.manda(&c, &m); }
    }

    pub fn sonar(&mut self, si: bool, ahora: i64) {
        if !self.capitan || si == self.escena.sonando { return }
        self.escena.sonando = si;
        self.escena.afinando = false;
        self.escena.inicio = ahora + AVISO_US;
        self.cambia(ahora);
    }

    pub fn afinar(&mut self, si: bool, ahora: i64) {
        if !self.capitan || si == self.escena.afinando { return }
        self.escena.afinando = si;
        self.escena.sonando = false;
        self.escena.inicio = ahora + AVISO_US;
        self.cambia(ahora);
    }

    pub fn cancion(&mut self, cual: u8, ahora: i64) {
        if !self.capitan || cual as usize >= CANCIONES || cual == self.escena.cancion { return }
        self.escena.cancion = cual;
        self.escena.inicio = ahora + AVISO_US;
        self.cambia(ahora);
    }

    /// Cambia el sitio de un teléfono en la mesa: `pasos` negativos hacia la izquierda.
    pub fn mover(&mut self, id: u8, pasos: i32, ahora: i64) {
        if !self.capitan { return }
        let Some(i) = self.escena.telefonos.iter().position(|t| t.id == id) else { return };
        let j = (i as i64 + pasos as i64).clamp(0, self.cuantos() as i64 - 1) as usize;
        if i == j { return }
        let t = self.escena.telefonos.remove(i);
        self.escena.telefonos.insert(j, t);
        self.cambia(ahora);
    }

    /// Toque en esta pantalla (0 a 1).
    pub fn tocar(&mut self, x: f32, y: f32, ahora: i64) {
        let (x, y) = (x.clamp(0.0, 1.0), y.clamp(0.0, 1.0));
        if !x.is_finite() || !y.is_finite() { return }
        if self.capitan { return self.comida(0, x, y, ahora) }
        match self.arriba.clone() {
            Some(c) => self.manda(&c, &Mensaje::Toque { x, y }),
            None => if let Some(h) = self.hora(ahora) { self.comida(self.yo, x, y, h) },
        }
    }

    fn comida(&mut self, id: u8, x: f32, y: f32, hora: i64) {
        let Some(i) = self.escena.telefonos.iter().position(|t| t.id == id) else { return };
        // Un momento después, para que todos los teléfonos lo sepan antes de que el pez reaccione.
        self.escena.toques.push(Toque { cuando: hora + 120_000, x: i as f32 * pez::PASO + x, y });
        while self.escena.toques.len() > TOQUES_MAX { self.escena.toques.remove(0); }
        if self.capitan { self.cambia(hora); }
    }
}
