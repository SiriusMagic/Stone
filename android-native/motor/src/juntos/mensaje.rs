//! Lo que se dicen los teléfonos. Formato propio, pequeño y estricto: un mensaje que no cuadra byte a byte se tira.

pub const VERSION: u8 = 1;
/// Con el anfitrión.
pub const TELEFONOS_MAX: usize = 8;
pub const NOMBRE_MAX: usize = 48; // bytes
pub const TITULO_MAX: usize = 160;
/// La que suena y las que siguen.
pub const COLA_MAX: usize = 12;
/// Ningún mensaje bueno pasa de aquí (Nearby admite 32 KB).
pub const TAMANO_MAX: usize = 8 * 1024;
/// Lo más grande que se copia a otro teléfono.
pub const CANCION_MAX: u64 = 200 * 1024 * 1024;

/// Huella del archivo: el mismo archivo tiene la misma clave en cualquier teléfono.
pub type Clave = [u8; 16];

pub fn en_texto(c: &Clave) -> String { c.iter().map(|b| format!("{b:02x}")).collect() }
pub fn de_texto(s: &str) -> Option<Clave> {
    if s.len() != 32 || !s.bytes().all(|b| b.is_ascii_hexdigit()) { return None }
    let mut c = [0; 16];
    for (i, b) in c.iter_mut().enumerate() { *b = u8::from_str_radix(&s[i * 2..i * 2 + 2], 16).ok()?; }
    Some(c)
}

#[derive(Clone, Debug, PartialEq)]
pub struct Telefono { pub id: u8, pub nombre: String }

#[derive(Clone, Debug, PartialEq, Default)]
pub struct Cancion { pub clave: Clave, pub titulo: String, pub artista: String, pub dura_ms: u32, pub tamano: u64, /** Quién la puso. */ pub quien: u8 }

/// Por dónde va la canción: «`clave` está en `pos_us` cuando en el anfitrión son `at_us`».
#[derive(Clone, Copy, Debug, PartialEq, Default)]
pub struct Marcha { pub serie: u32, pub clave: Clave, pub sonando: bool, pub pos_us: i64, pub at_us: i64 }

#[derive(Clone, Debug, PartialEq, Default)]
pub struct Cola { pub serie: u32, /** Los invitados pueden poner canciones. */ pub abierta: bool, pub telefonos: Vec<Telefono>, pub canciones: Vec<Cancion> }

#[derive(Clone, Debug, PartialEq)]
pub enum Mensaje {
    Hola { nombre: String },
    Bienvenida { id: u8 },
    Ping { t1: i64 },
    Pong { t1: i64, t2: i64, t3: i64 },
    Marcha(Marcha),
    Cola(Cola),
    /// «Mándame esa canción».
    Quiero(Clave),
    /// Lo que llega por el canal de datos `envio` es esa canción.
    Va { clave: Clave, envio: i64, tamano: u64 },
    /// Un invitado ofrece una canción suya para la cola.
    Pone(Cancion),
    /// «Esa no» (no se admiten canciones, hay demasiadas o es muy grande).
    No(Clave),
}

/// Quita controles y recorta: el texto viene de otro teléfono y acaba en la pantalla.
pub fn limpia(s: &str, tope: usize) -> String {
    let mut out = String::new();
    for c in s.trim().chars().filter(|c| !c.is_control() && !matches!(*c, '\u{200b}'..='\u{200f}' | '\u{202a}'..='\u{202e}' | '\u{2066}'..='\u{2069}')) {
        if out.len() + c.len_utf8() > tope { break }
        out.push(c);
    }
    out
}
pub fn limpia_nombre(s: &str) -> String { let n = limpia(s, NOMBRE_MAX); if n.is_empty() { "?".into() } else { n } }

struct Lee<'a>(&'a [u8]);
impl Lee<'_> {
    fn trozo<const N: usize>(&mut self) -> Option<[u8; N]> {
        let (a, b) = self.0.split_at_checked(N)?;
        self.0 = b;
        a.try_into().ok()
    }
    fn u8(&mut self) -> Option<u8> { self.trozo::<1>().map(|b| b[0]) }
    fn u32(&mut self) -> Option<u32> { self.trozo().map(u32::from_le_bytes) }
    fn u64(&mut self) -> Option<u64> { self.trozo().map(u64::from_le_bytes) }
    fn i64(&mut self) -> Option<i64> { self.trozo().map(i64::from_le_bytes) }
    fn si_no(&mut self) -> Option<bool> { match self.u8()? { 0 => Some(false), 1 => Some(true), _ => None } }
    fn texto(&mut self, tope: usize) -> Option<String> {
        let n = self.u8()? as usize;
        if n > tope { return None }
        let (a, b) = self.0.split_at_checked(n)?;
        self.0 = b;
        std::str::from_utf8(a).ok().map(|s| limpia(s, tope))
    }
    fn nombre(&mut self) -> Option<String> { self.texto(NOMBRE_MAX).map(|s| limpia_nombre(&s)) }
    fn cancion(&mut self) -> Option<Cancion> {
        let c = Cancion { clave: self.trozo()?, titulo: self.texto(TITULO_MAX)?, artista: self.texto(TITULO_MAX)?, dura_ms: self.u32()?, tamano: self.u64()?, quien: self.u8()? };
        (1..=CANCION_MAX).contains(&c.tamano).then_some(c)
    }
}

fn texto(o: &mut Vec<u8>, s: &str, tope: usize) { let s = limpia(s, tope); o.push(s.len() as u8); o.extend(s.as_bytes()); }
fn cancion(o: &mut Vec<u8>, c: &Cancion) {
    o.extend(c.clave);
    texto(o, &c.titulo, TITULO_MAX);
    texto(o, &c.artista, TITULO_MAX);
    o.extend(c.dura_ms.to_le_bytes());
    o.extend(c.tamano.to_le_bytes());
    o.push(c.quien);
}

impl Mensaje {
    pub fn escribe(&self) -> Vec<u8> {
        let mut o = vec![b'J', VERSION];
        match self {
            Mensaje::Hola { nombre } => { o.push(1); texto(&mut o, &limpia_nombre(nombre), NOMBRE_MAX); }
            Mensaje::Bienvenida { id } => o.extend([2, *id]),
            Mensaje::Ping { t1 } => { o.push(3); o.extend(t1.to_le_bytes()); }
            Mensaje::Pong { t1, t2, t3 } => { o.push(4); for t in [t1, t2, t3] { o.extend(t.to_le_bytes()); } }
            Mensaje::Marcha(m) => {
                o.push(5);
                o.extend(m.serie.to_le_bytes());
                o.extend(m.clave);
                o.push(m.sonando as u8);
                o.extend(m.pos_us.to_le_bytes());
                o.extend(m.at_us.to_le_bytes());
            }
            Mensaje::Cola(c) => {
                o.push(6);
                o.extend(c.serie.to_le_bytes());
                o.push(c.abierta as u8);
                o.push(c.telefonos.len() as u8);
                for t in &c.telefonos { o.push(t.id); texto(&mut o, &t.nombre, NOMBRE_MAX); }
                o.push(c.canciones.len() as u8);
                for s in &c.canciones { cancion(&mut o, s); }
            }
            Mensaje::Quiero(c) => { o.push(7); o.extend(c); }
            Mensaje::Va { clave, envio, tamano } => { o.push(8); o.extend(clave); o.extend(envio.to_le_bytes()); o.extend(tamano.to_le_bytes()); }
            Mensaje::Pone(c) => { o.push(9); cancion(&mut o, c); }
            Mensaje::No(c) => { o.push(10); o.extend(c); }
        }
        o
    }

    pub fn lee(b: &[u8]) -> Option<Mensaje> {
        if b.len() > TAMANO_MAX { return None }
        let mut l = Lee(b);
        if l.u8()? != b'J' || l.u8()? != VERSION { return None }
        let m = match l.u8()? {
            1 => Mensaje::Hola { nombre: l.nombre()? },
            2 => Mensaje::Bienvenida { id: l.u8()? },
            3 => Mensaje::Ping { t1: l.i64()? },
            4 => Mensaje::Pong { t1: l.i64()?, t2: l.i64()?, t3: l.i64()? },
            5 => Mensaje::Marcha(Marcha { serie: l.u32()?, clave: l.trozo()?, sonando: l.si_no()?, pos_us: l.i64().filter(|p| *p >= 0)?, at_us: l.i64()? }),
            6 => {
                let mut c = Cola { serie: l.u32()?, abierta: l.si_no()?, ..Default::default() };
                let n = l.u8()? as usize;
                if n == 0 || n > TELEFONOS_MAX { return None }
                for _ in 0..n {
                    let t = Telefono { id: l.u8()?, nombre: l.nombre()? };
                    if c.telefonos.iter().any(|o| o.id == t.id) { return None }
                    c.telefonos.push(t);
                }
                let n = l.u8()? as usize;
                if n > COLA_MAX { return None }
                for _ in 0..n { c.canciones.push(l.cancion()?); }
                Mensaje::Cola(c)
            }
            7 => Mensaje::Quiero(l.trozo()?),
            8 => Mensaje::Va { clave: l.trozo()?, envio: l.i64()?, tamano: l.u64()? },
            9 => Mensaje::Pone(l.cancion()?),
            10 => Mensaje::No(l.trozo()?),
            _ => return None,
        };
        l.0.is_empty().then_some(m)
    }
}
