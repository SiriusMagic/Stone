//! Las reglas de «Escuchar juntos», sin red ni Android. Uno es el anfitrión: su reloj es la hora de todos y su
//! reproductor manda. Los invitados lo siguen y, si él quiere, ponen canciones en la cola.
use std::collections::{HashSet, VecDeque};

use super::mensaje::*;
use super::reloj::Reloj;

const REPITE_MARCHA_US: i64 = 1_000_000;
const PING_RAPIDO_US: i64 = 60_000;
const PING_US: i64 = 400_000;
const RAPIDOS: usize = 24;
/// Un cambio más pequeño que esto es el temblor de la medida: no se anuncia otra marcha.
const TEMBLOR_US: i64 = 1_500;
/// Cuántas de la cola tiene copiadas un invitado: la que suena y las dos siguientes.
const POR_DELANTE: usize = 3;
/// Canciones de un mismo invitado esperando a entrar.
pub const PUESTAS_MAX: usize = 10;
const INTENTOS: u8 = 3;
/// Si una copia no avanza en este tiempo se da por perdida.
const ESPERA_US: i64 = 30_000_000;

/// Lo que tiene que hacer Kotlin (los archivos y la cola son suyos).
#[derive(Clone, Debug, PartialEq)]
pub enum Accion {
    /// Enviar a `a` el archivo de `clave`.
    Envia { a: String, clave: Clave },
    /// Lo que llegue de `de` por `envio` es `clave` y mide `tamano`; con otro envío o tamaño no se admite.
    Recibe { de: String, clave: Clave, envio: i64, tamano: u64 },
    /// Ya no hace falta esa copia: dejar de recibirla.
    Corta { clave: Clave },
    /// (Anfitrión) añadir a la cola esta canción de un invitado, ya copiada.
    Entra(Cancion),
    /// (Invitado) el anfitrión no aceptó esa canción.
    Rechazada(Clave),
}

struct Bajada { de: String, clave: Clave, tamano: u64, avisada: bool, movida: i64, intentos: u8 }
struct Miembro { conexion: String, id: u8, presentado: bool, pone: VecDeque<Cancion> }

pub struct Grupo {
    anfitrion: bool,
    nombre: String,
    yo: u8,
    miembros: Vec<Miembro>,
    pub cola: Cola,
    pub marcha: Marcha,
    reloj: Reloj,
    arriba: Option<String>,
    perdido: bool,
    /// Archivos que ya están en este teléfono (propios o copiados).
    tengo: HashSet<Clave>,
    /// Los que no hubo manera de copiar: no se insiste.
    imposibles: HashSet<Clave>,
    /// (Invitado) lo que ofreció y el anfitrión puede pedir.
    ofrecidas: HashSet<Clave>,
    bajadas: Vec<Bajada>,
    proximo_ping: i64,
    proxima_marcha: i64,
    salida: Vec<(String, Vec<u8>)>,
    acciones: Vec<Accion>,
}

impl Grupo {
    pub fn nuevo(anfitrion: bool, nombre: &str) -> Self {
        let nombre = limpia_nombre(nombre);
        let telefonos = if anfitrion { vec![Telefono { id: 0, nombre: nombre.clone() }] } else { vec![] };
        Grupo { anfitrion, nombre, yo: if anfitrion { 0 } else { u8::MAX }, miembros: vec![], cola: Cola { abierta: true, telefonos, ..Default::default() },
            marcha: Marcha::default(), reloj: Reloj::default(), arriba: None, perdido: false, tengo: HashSet::new(), imposibles: HashSet::new(),
            ofrecidas: HashSet::new(), bajadas: vec![], proximo_ping: i64::MIN, proxima_marcha: 0, salida: vec![], acciones: vec![] }
    }

    pub fn es_anfitrion(&self) -> bool { self.anfitrion }
    /// (Invitado) el anfitrión se fue: se acabó.
    pub fn perdido(&self) -> bool { self.perdido }
    pub fn yo(&self) -> u8 { self.yo }
    pub fn saca(&mut self) -> Vec<(String, Vec<u8>)> { std::mem::take(&mut self.salida) }
    pub fn que_hacer(&mut self) -> Vec<Accion> { std::mem::take(&mut self.acciones) }
    fn manda(&mut self, a: &str, m: &Mensaje) { self.salida.push((a.to_string(), m.escribe())); }

    /// (lo que hay que sumar a la hora de aquí para tener la del anfitrión, lo que puede fallar), en µs.
    pub fn desfase(&self) -> Option<(i64, i64)> {
        if self.anfitrion { return Some((0, 0)) }
        self.reloj.desfase().map(|(d, v)| (d, v / 2))
    }
    pub fn tiene(&self, c: &Clave) -> bool { self.tengo.contains(c) }
    /// Qué canción se está copiando a este teléfono.
    pub fn bajando(&self) -> Option<Clave> { self.bajadas.first().map(|b| b.clave) }

    // ---- Conexiones ----

    pub fn conectado(&mut self, conexion: &str) {
        if self.anfitrion {
            if self.miembros.iter().any(|m| m.conexion == conexion) { return }
            let Some(id) = (1..u8::MAX).find(|i| self.miembros.iter().all(|m| m.id != *i)) else { return };
            self.miembros.push(Miembro { conexion: conexion.into(), id, presentado: false, pone: VecDeque::new() });
        } else if self.arriba.is_none() && !self.perdido {
            self.arriba = Some(conexion.into());
            let hola = Mensaje::Hola { nombre: self.nombre.clone() };
            self.manda(conexion, &hola);
        }
    }

    pub fn desconectado(&mut self, conexion: &str) {
        let (fuera, quedan): (Vec<_>, Vec<_>) = std::mem::take(&mut self.bajadas).into_iter().partition(|b| b.de == conexion);
        self.bajadas = quedan;
        self.acciones.extend(fuera.into_iter().map(|b| Accion::Corta { clave: b.clave }));
        if self.anfitrion {
            let Some(i) = self.miembros.iter().position(|m| m.conexion == conexion) else { return };
            let id = self.miembros.remove(i).id;
            self.cola.telefonos.retain(|t| t.id != id);
            self.reparte_cola();
        } else if self.arriba.as_deref() == Some(conexion) {
            self.arriba = None;
            self.perdido = true;
            self.marcha.sonando = false;
        }
    }

    pub fn llega(&mut self, conexion: &str, bytes: &[u8], ahora: i64) {
        let Some(m) = Mensaje::lee(bytes) else { return };
        if self.anfitrion { self.llega_al_anfitrion(conexion, m, ahora) } else if self.arriba.as_deref() == Some(conexion) { self.llega_del_anfitrion(conexion, m, ahora) }
    }

    fn llega_al_anfitrion(&mut self, conexion: &str, m: Mensaje, ahora: i64) {
        let Some(i) = self.miembros.iter().position(|m| m.conexion == conexion) else { return };
        if let Mensaje::Ping { t1 } = m { return self.manda(conexion, &Mensaje::Pong { t1, t2: ahora, t3: ahora }) }
        if !self.miembros[i].presentado {
            let Mensaje::Hola { nombre } = m else { return };
            if self.cola.telefonos.len() >= TELEFONOS_MAX { return }
            let id = self.miembros[i].id;
            self.miembros[i].presentado = true;
            self.cola.telefonos.push(Telefono { id, nombre });
            self.manda(conexion, &Mensaje::Bienvenida { id });
            self.reparte_cola();
            let marcha = Mensaje::Marcha(self.marcha);
            return self.manda(conexion, &marcha);
        }
        match m {
            // Solo lo que está en la cola: un invitado no puede pedir otra cosa.
            Mensaje::Quiero(clave) if self.cola.canciones.iter().any(|c| c.clave == clave) => self.acciones.push(Accion::Envia { a: conexion.into(), clave }),
            Mensaje::Pone(mut c) => {
                c.quien = self.miembros[i].id;
                let espera = self.miembros[i].pone.len();
                if !self.cola.abierta || espera >= PUESTAS_MAX || self.imposibles.contains(&c.clave) { return self.manda(conexion, &Mensaje::No(c.clave)) }
                if self.miembros[i].pone.iter().any(|p| p.clave == c.clave) { return }
                if self.tengo.contains(&c.clave) { return self.acciones.push(Accion::Entra(c)) }
                self.miembros[i].pone.push_back(c);
                self.pide(ahora);
            }
            Mensaje::Va { clave, envio, tamano } => self.empieza(conexion, clave, envio, tamano, ahora),
            Mensaje::No(clave) => self.no_pudo(clave, true, ahora),
            _ => {}
        }
    }

    fn llega_del_anfitrion(&mut self, conexion: &str, m: Mensaje, ahora: i64) {
        match m {
            Mensaje::Bienvenida { id } => self.yo = id,
            Mensaje::Pong { t1, t2, t3 } => { self.reloj.anade(t1, t2, t3, ahora); }
            // Las series evitan que algo viejo que llega tarde deshaga lo nuevo.
            Mensaje::Marcha(m) if m.serie >= self.marcha.serie => self.marcha = m,
            Mensaje::Cola(c) if c.serie >= self.cola.serie => { self.cola = c; self.pide(ahora); }
            Mensaje::Quiero(clave) if self.ofrecidas.contains(&clave) => self.acciones.push(Accion::Envia { a: conexion.into(), clave }),
            Mensaje::Va { clave, envio, tamano } => self.empieza(conexion, clave, envio, tamano, ahora),
            Mensaje::No(clave) => {
                if self.ofrecidas.remove(&clave) { self.acciones.push(Accion::Rechazada(clave)) } else { self.no_pudo(clave, true, ahora) }
            }
            _ => {}
        }
    }

    // ---- Copias ----

    /// Pide lo que falta, de una en una por conexión, y deja lo que ya no hace falta.
    fn pide(&mut self, ahora: i64) {
        if self.anfitrion {
            for i in 0..self.miembros.len() {
                let Some(c) = self.miembros[i].pone.front().cloned() else { continue };
                let de = self.miembros[i].conexion.clone();
                if !self.bajadas.iter().any(|b| b.de == de || b.clave == c.clave) { self.pide_una(de, &c, 0, ahora) }
            }
            return;
        }
        let Some(de) = self.arriba.clone() else { return };
        let cerca: Vec<Cancion> = self.cola.canciones.iter().take(POR_DELANTE).cloned().collect();
        if let Some(b) = self.bajadas.first() {
            // La que suena manda: si se está copiando otra, se deja para después.
            let urge = cerca.first().filter(|c| !self.tengo.contains(&c.clave) && !self.imposibles.contains(&c.clave)).is_some_and(|c| c.clave != b.clave);
            if cerca.iter().any(|c| c.clave == b.clave) && !urge { return }
            let clave = self.bajadas.remove(0).clave;
            self.acciones.push(Accion::Corta { clave });
        }
        if let Some(c) = cerca.iter().find(|c| !self.tengo.contains(&c.clave) && !self.imposibles.contains(&c.clave)) { self.pide_una(de, c, 0, ahora) }
    }

    fn pide_una(&mut self, de: String, c: &Cancion, intentos: u8, ahora: i64) {
        self.manda(&de, &Mensaje::Quiero(c.clave));
        self.bajadas.push(Bajada { de, clave: c.clave, tamano: c.tamano, avisada: false, movida: ahora, intentos });
    }

    fn empieza(&mut self, de: &str, clave: Clave, envio: i64, tamano: u64, ahora: i64) {
        let Some(b) = self.bajadas.iter_mut().find(|b| b.de == de && b.clave == clave && !b.avisada) else { return };
        if tamano != b.tamano { return }
        (b.avisada, b.movida) = (true, ahora);
        self.acciones.push(Accion::Recibe { de: de.into(), clave, envio, tamano });
    }

    /// Llegaron más bytes de esa canción.
    pub fn avanza(&mut self, clave: &Clave, ahora: i64) { if let Some(b) = self.bajadas.iter_mut().find(|b| b.clave == *clave) { b.movida = ahora } }

    /// El archivo ya está aquí, copiado y comprobado (o ya lo tenía la persona).
    pub fn listo(&mut self, clave: Clave, ahora: i64) {
        self.tengo.insert(clave);
        self.bajadas.retain(|b| b.clave != clave);
        for m in &mut self.miembros {
            while let Some(i) = m.pone.iter().position(|c| c.clave == clave) { self.acciones.extend(m.pone.remove(i).map(Accion::Entra)); }
        }
        self.pide(ahora);
    }

    /// La copia se cortó o llegó mal. Se vuelve a pedir unas pocas veces.
    pub fn fallo(&mut self, clave: Clave, ahora: i64) { self.no_pudo(clave, false, ahora) }

    fn no_pudo(&mut self, clave: Clave, del_todo: bool, ahora: i64) {
        let Some(i) = self.bajadas.iter().position(|b| b.clave == clave) else { return };
        let b = self.bajadas.remove(i);
        if !del_todo && b.intentos + 1 < INTENTOS {
            return self.pide_una(b.de, &Cancion { clave, tamano: b.tamano, ..Default::default() }, b.intentos + 1, ahora);
        }
        self.imposibles.insert(clave);
        let mut avisa = vec![];
        for m in &mut self.miembros {
            if m.pone.iter().any(|c| c.clave == clave) { m.pone.retain(|c| c.clave != clave); avisa.push(m.conexion.clone()); }
        }
        for a in avisa { self.manda(&a, &Mensaje::No(clave)); }
        self.pide(ahora);
    }

    /// El archivo ya no está (se borró al salir de la cola).
    pub fn olvida(&mut self, clave: &Clave) { self.tengo.remove(clave); }

    /// Kotlin abrió el canal de datos: se avisa de qué lleva antes de que llegue.
    pub fn envio(&mut self, a: &str, clave: Clave, envio: i64, tamano: u64) { self.manda(a, &Mensaje::Va { clave, envio, tamano }); }
    /// Kotlin no pudo abrir ese archivo.
    pub fn no_hay(&mut self, a: &str, clave: Clave) { self.manda(a, &Mensaje::No(clave)); }

    /// Llamar unas 20 veces por segundo.
    pub fn late(&mut self, ahora: i64) {
        if let Some(clave) = self.bajadas.iter().find(|b| ahora.saturating_sub(b.movida) > ESPERA_US).map(|b| b.clave) {
            self.acciones.push(Accion::Corta { clave });
            self.fallo(clave, ahora);
        }
        if self.anfitrion {
            if ahora >= self.proxima_marcha { self.reparte_marcha(ahora); }
        } else if let Some(c) = self.arriba.clone() {
            if ahora >= self.proximo_ping {
                self.proximo_ping = ahora + if self.reloj.cuantas() < RAPIDOS { PING_RAPIDO_US } else { PING_US };
                self.manda(&c, &Mensaje::Ping { t1: ahora });
                // Sin sitio todavía (estaba lleno): se vuelve a presentar por si alguien se fue.
                if self.yo == u8::MAX && self.reloj.cuantas() >= RAPIDOS {
                    let hola = Mensaje::Hola { nombre: self.nombre.clone() };
                    self.manda(&c, &hola);
                }
            }
        }
    }

    /// La que viene detrás de la que suena.
    pub fn luego(&self) -> Option<Clave> {
        let i = self.cola.canciones.iter().position(|c| c.clave == self.marcha.clave)?;
        self.cola.canciones.get(i + 1).map(|c| c.clave)
    }

    // ---- Lo que cuenta el anfitrión ----

    fn todos(&self) -> Vec<String> { self.miembros.iter().filter(|m| m.presentado).map(|m| m.conexion.clone()).collect() }
    fn reparte_cola(&mut self) {
        self.cola.serie = self.cola.serie.wrapping_add(1);
        let m = Mensaje::Cola(self.cola.clone());
        for c in self.todos() { self.manda(&c, &m); }
    }
    fn reparte_marcha(&mut self, ahora: i64) {
        self.proxima_marcha = ahora + REPITE_MARCHA_US;
        let m = Mensaje::Marcha(self.marcha);
        for c in self.todos() { self.manda(&c, &m); }
    }

    /// Lo que suena aquí: `clave` va por `pos_us` y se oye a las `at_us` de este teléfono. Sin sonar, dónde quedó.
    pub fn suena(&mut self, clave: Clave, sonando: bool, pos_us: i64, at_us: i64, ahora: i64) {
        if !self.anfitrion { return }
        let m = &self.marcha;
        let igual = m.clave == clave && m.sonando == sonando && if sonando {
            (m.pos_us.saturating_add(at_us.saturating_sub(m.at_us)) - pos_us).abs() <= TEMBLOR_US
        } else { m.pos_us == pos_us };
        if igual { return }
        self.marcha = Marcha { serie: m.serie.wrapping_add(1), clave, sonando, pos_us: pos_us.max(0), at_us };
        self.reparte_marcha(ahora);
    }

    /// La que suena y las siguientes.
    pub fn pon_cola(&mut self, mut canciones: Vec<Cancion>) {
        canciones.retain(|c| (1..=CANCION_MAX).contains(&c.tamano));
        canciones.truncate(COLA_MAX);
        for c in &mut canciones { (c.titulo, c.artista) = (limpia(&c.titulo, TITULO_MAX), limpia(&c.artista, TITULO_MAX)); }
        if !self.anfitrion || canciones == self.cola.canciones { return }
        self.cola.canciones = canciones;
        self.reparte_cola();
    }

    pub fn abre(&mut self, si: bool) {
        if self.anfitrion && si != self.cola.abierta { self.cola.abierta = si; self.reparte_cola(); }
    }

    // ---- Lo que pide el invitado ----

    /// Ofrece una canción de este teléfono (Kotlin ya guardó qué archivo es `clave`).
    pub fn pone(&mut self, c: Cancion) -> bool {
        let Some(a) = self.arriba.clone().filter(|_| self.cola.abierta && self.yo != u8::MAX) else { return false };
        if !(1..=CANCION_MAX).contains(&c.tamano) { return false }
        self.ofrecidas.insert(c.clave);
        self.tengo.insert(c.clave);
        self.manda(&a, &Mensaje::Pone(c));
        true
    }
}
