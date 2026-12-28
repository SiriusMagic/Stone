//! Lo que se dicen los teléfonos. Formato propio, pequeño y estricto: un mensaje que no cuadra byte a byte se tira.
use crate::musica::CANCIONES;

pub const VERSION: u8 = 1;
pub const TELEFONOS_MAX: usize = 8;
pub const NOMBRE_MAX: usize = 48; // bytes
pub const TOQUES_MAX: usize = 4;
/// Ningún mensaje bueno pasa de aquí.
pub const TAMANO_MAX: usize = 1024;

#[derive(Clone, Debug, PartialEq)]
pub struct Telefono { pub id: u8, pub nombre: String }

/// Comida para el pez: cuándo cayó (hora del capitán, µs) y dónde (x en el mundo entero, y de 0 a 1).
#[derive(Clone, Copy, Debug, PartialEq)]
pub struct Toque { pub cuando: i64, pub x: f32, pub y: f32 }

/// Todo lo que hace falta para tocar y pintar. `telefonos` va en el orden de la mesa, de izquierda a derecha.
#[derive(Clone, Debug, PartialEq, Default)]
pub struct Escena {
    pub serie: u32,
    pub sonando: bool,
    pub afinando: bool,
    pub cancion: u8,
    /// Hora del capitán (µs) en la que empezó la canción (o el clic de afinar).
    pub inicio: i64,
    pub telefonos: Vec<Telefono>,
    pub toques: Vec<Toque>,
}

#[derive(Clone, Debug, PartialEq)]
pub enum Mensaje {
    Hola { nombre: String },
    Bienvenida { id: u8 },
    Ping { t1: i64 },
    Pong { t1: i64, t2: i64, t3: i64 },
    Escena(Escena),
    /// Alguien tocó su pantalla (0 a 1 en los dos ejes); el capitán sabe qué teléfono es por la conexión.
    Toque { x: f32, y: f32 },
}

/// Quita controles y recorta: el nombre viene de otro teléfono y acaba en la pantalla.
pub fn limpia_nombre(s: &str) -> String {
    let mut out = String::new();
    for c in s.trim().chars().filter(|c| !c.is_control() && !matches!(*c, '\u{200b}'..='\u{200f}' | '\u{202a}'..='\u{202e}' | '\u{2066}'..='\u{2069}')) {
        if out.len() + c.len_utf8() > NOMBRE_MAX { break }
        out.push(c);
    }
    if out.is_empty() { "?".into() } else { out }
}

struct Lee<'a>(&'a [u8]);
impl Lee<'_> {
    fn trozo<const N: usize>(&mut self) -> Option<[u8; N]> {
        let (a, b) = self.0.split_at_checked(N)?;
        self.0 = b;
        a.try_into().ok()
    }
    fn u8(&mut self) -> Option<u8> { self.trozo::<1>().map(|b| b[0]) }
    fn u32(&mut self) -> Option<u32> { self.trozo().map(u32::from_le_bytes) }
    fn i64(&mut self) -> Option<i64> { self.trozo().map(i64::from_le_bytes) }
    fn si_no(&mut self) -> Option<bool> { match self.u8()? { 0 => Some(false), 1 => Some(true), _ => None } }
    /// Un número entre 0 y `tope`: ni infinitos ni NaN pasan de aquí.
    fn entre(&mut self, tope: f32) -> Option<f32> { self.trozo().map(f32::from_le_bytes).filter(|v| (0.0..=tope).contains(v)) }
    fn nombre(&mut self) -> Option<String> {
        let n = self.u8()? as usize;
        if n > NOMBRE_MAX { return None }
        let (a, b) = self.0.split_at_checked(n)?;
        self.0 = b;
        std::str::from_utf8(a).ok().map(limpia_nombre)
    }
}

fn nombre(o: &mut Vec<u8>, s: &str) { let s = limpia_nombre(s); o.push(s.len() as u8); o.extend(s.as_bytes()); }

impl Mensaje {
    pub fn escribe(&self) -> Vec<u8> {
        let mut o = vec![b'E', VERSION];
        match self {
            Mensaje::Hola { nombre: n } => { o.push(1); nombre(&mut o, n); }
            Mensaje::Bienvenida { id } => o.extend([2, *id]),
            Mensaje::Ping { t1 } => { o.push(3); o.extend(t1.to_le_bytes()); }
            Mensaje::Pong { t1, t2, t3 } => { o.push(4); for t in [t1, t2, t3] { o.extend(t.to_le_bytes()); } }
            Mensaje::Escena(e) => {
                o.push(5);
                o.extend(e.serie.to_le_bytes());
                o.extend([e.sonando as u8, e.afinando as u8, e.cancion]);
                o.extend(e.inicio.to_le_bytes());
                o.push(e.telefonos.len() as u8);
                for t in &e.telefonos { o.push(t.id); nombre(&mut o, &t.nombre); }
                o.push(e.toques.len() as u8);
                for t in &e.toques { o.extend(t.cuando.to_le_bytes()); o.extend(t.x.to_le_bytes()); o.extend(t.y.to_le_bytes()); }
            }
            Mensaje::Toque { x, y } => { o.push(6); o.extend(x.to_le_bytes()); o.extend(y.to_le_bytes()); }
        }
        o
    }

    pub fn lee(b: &[u8]) -> Option<Mensaje> {
        if b.len() > TAMANO_MAX { return None }
        let mut l = Lee(b);
        if l.u8()? != b'E' || l.u8()? != VERSION { return None }
        let m = match l.u8()? {
            1 => Mensaje::Hola { nombre: l.nombre()? },
            2 => Mensaje::Bienvenida { id: l.u8()? },
            3 => Mensaje::Ping { t1: l.i64()? },
            4 => Mensaje::Pong { t1: l.i64()?, t2: l.i64()?, t3: l.i64()? },
            5 => {
                let mut e = Escena { serie: l.u32()?, sonando: l.si_no()?, afinando: l.si_no()?, cancion: l.u8()?, inicio: l.i64()?, ..Default::default() };
                if e.cancion as usize >= CANCIONES { return None }
                let n = l.u8()? as usize;
                if n == 0 || n > TELEFONOS_MAX { return None }
                for _ in 0..n {
                    let t = Telefono { id: l.u8()?, nombre: l.nombre()? };
                    if e.telefonos.iter().any(|o| o.id == t.id) { return None }
                    e.telefonos.push(t);
                }
                let n = l.u8()? as usize;
                if n > TOQUES_MAX { return None }
                for _ in 0..n { e.toques.push(Toque { cuando: l.i64()?, x: l.entre(2.0 * TELEFONOS_MAX as f32)?, y: l.entre(1.0)? }); }
                Mensaje::Escena(e)
            }
            6 => Mensaje::Toque { x: l.entre(1.0)?, y: l.entre(1.0)? },
            _ => return None,
        };
        l.0.is_empty().then_some(m)
    }
}
