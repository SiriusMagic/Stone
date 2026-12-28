//! Etiquetas, portada y letra de los formatos corrientes (MP3, AAC/M4A/MP4, Ogg Vorbis/Opus, FLAC, WAV). Lectores propios y
//! pequeños: solo leen los datos de texto y la imagen, nunca el sonido (eso es trabajo de Android).
//!
//! - MP3 y AAC: ID3v2.2, 2.3 y 2.4 (título, artista, álbum, género, fecha, pista, letra, portada) e ID3v1 de reserva.
//! - M4A/MP4: átomos `ilst`, con el lector de [`crate::mp4meta`].
//! - Ogg (Vorbis, Opus) y FLAC: comentarios Vorbis e imagen (`METADATA_BLOCK_PICTURE` o bloque `PICTURE`).
//! - WAV: su bloque ID3 y la ficha `LIST INFO`.
//!
//! Se lee desde el archivo a saltos, sin cargarlo entero. Lo dañado se ignora: nunca falla ni entra en pánico.

use std::io::{Read, Seek, SeekFrom};

use mmpt_core::meta::lyrc::{Line, Lyrics};
use mmpt_core::meta::pict::{Picture, ROL_PORTADA};

/// Portada más grande que esto no se guarda (una portada normal pesa entre 50 KB y 2 MB).
pub const MAX_PORTADA: usize = 8 * 1024 * 1024;
/// Letras más largas que esto se cortan.
const MAX_LINEAS: usize = 4000;
/// Texto máximo de una línea de letra (el bloque LYRC admite 65 535 bytes por línea).
const MAX_LINEA: usize = 2000;
/// Etiqueta que dice «las etiquetas de la fuente ya se leyeron» (para no volver a hacerlo).
pub const MARCA_FUENTE: &str = "FUENTE_LEIDA";

/// Lo que se saca de la fuente. Todo es opcional.
#[derive(Debug, Default, Clone, PartialEq)]
pub struct Extras {
    pub titulo: Option<String>,
    pub artista: Option<String>,
    pub album: Option<String>,
    /// Año (de la fecha de grabación o publicación), 0 si no hay.
    pub anio: u16,
    /// Etiquetas normalizadas (`TITLE`, `ARTIST`, `ALBUM`, `ALBUMARTIST`, `GENRE`, `DATE`, `TRACKNUMBER`,
    /// `DISCNUMBER`, `COMPOSER`, `COMMENT`, `LANGUAGE`), sin repetir clave.
    pub etiquetas: Vec<(String, String)>,
    pub portada: Option<Picture>,
    pub letras: Option<String>,
}

impl Extras {
    /// Guarda una etiqueta normalizada si aún no está y no viene vacía.
    fn pon(&mut self, clave: &str, valor: &str) {
        let valor = valor.trim();
        if valor.is_empty() || self.etiquetas.iter().any(|(k, _)| k == clave) {
            return;
        }
        let valor = recorta(valor, 4000);
        match clave {
            "TITLE" if self.titulo.is_none() => self.titulo = Some(valor.clone()),
            "ARTIST" if self.artista.is_none() => self.artista = Some(valor.clone()),
            "ALBUM" if self.album.is_none() => self.album = Some(valor.clone()),
            "DATE" if self.anio == 0 => self.anio = anio_de(&valor),
            _ => {}
        }
        self.etiquetas.push((clave.to_owned(), valor));
    }

    fn pon_letras(&mut self, texto: &str) {
        if self.letras.is_none() && !texto.trim().is_empty() {
            self.letras = Some(texto.to_owned());
        }
    }

    fn pon_portada(&mut self, mime: Option<&str>, datos: &[u8], frontal: bool) {
        if datos.is_empty() || datos.len() > MAX_PORTADA {
            return;
        }
        // Una portada frontal sustituye a cualquier otra imagen; la primera imagen sirve si no hay frontal.
        if self.portada.is_some() && !frontal {
            return;
        }
        let Some(mime) = mime.filter(|m| m.starts_with("image/")).map(str::to_owned).or_else(|| mime_de(datos)) else {
            return;
        };
        if mime.len() > 255 {
            return;
        }
        if frontal || self.portada.is_none() {
            self.portada = Some(Picture { role: ROL_PORTADA, mime, data: datos.to_vec() });
        }
    }

    /// true si no trae nada que guardar.
    pub fn vacio(&self) -> bool {
        self.etiquetas.is_empty() && self.portada.is_none() && self.letras.is_none()
    }
}

/// Tope de una etiqueta ID3 que hay que cargar entera (solo las «desincronizadas») y de un paquete de comentarios.
const MAX_BLOQUE: usize = 24 * 1024 * 1024;
/// Tope de un texto suelto (una letra larga cabe de sobra).
const MAX_TEXTO: usize = 1024 * 1024;

/// Lee etiquetas, portada y letra, reconociendo el formato por el contenido. Nunca falla.
pub fn leer<R: Read + Seek>(entrada: &mut R) -> Extras {
    leer_con(entrada, true)
}

/// Igual que [`leer`] sin tocar la portada: mucho más barato para buscar letras en toda la biblioteca.
pub fn leer_textos<R: Read + Seek>(entrada: &mut R) -> Extras {
    leer_con(entrada, false)
}

fn leer_con<R: Read + Seek>(entrada: &mut R, portada: bool) -> Extras {
    let mut extras = Extras::default();
    let mut inicio = 0u64;
    let Some(mut cabeza) = trozo(entrada, 0, 12) else { return extras };
    // Una etiqueta ID3 puede ir delante de MP3, AAC y hasta FLAC.
    if cabeza.starts_with(b"ID3") {
        inicio = id3v2(entrada, &cabeza, portada, &mut extras);
        cabeza = trozo(entrada, inicio, 12).unwrap_or_default();
    }
    if cabeza.starts_with(b"fLaC") {
        flac(entrada, inicio + 4, portada, &mut extras);
    } else if cabeza.starts_with(b"OggS") {
        ogg(entrada, inicio, portada, &mut extras);
    } else if cabeza.get(4..8) == Some(&b"ftyp"[..]) {
        mp4(entrada, portada, &mut extras);
    } else if cabeza.starts_with(b"RIFF") {
        wav(entrada, inicio + 12, portada, &mut extras);
    } else {
        id3v1(entrada, &mut extras);
    }
    extras
}

/// `n` bytes desde `pos` (menos si el archivo acaba antes); `None` si no se pudo leer nada.
fn trozo<R: Read + Seek>(e: &mut R, pos: u64, n: usize) -> Option<Vec<u8>> {
    e.seek(SeekFrom::Start(pos)).ok()?;
    let mut v = Vec::with_capacity(n.min(1 << 16));
    e.by_ref().take(n as u64).read_to_end(&mut v).ok()?;
    (!v.is_empty()).then_some(v)
}

fn exacto<R: Read + Seek>(e: &mut R, pos: u64, n: usize) -> Option<Vec<u8>> {
    trozo(e, pos, n).filter(|v| v.len() == n)
}

// ── ID3 ──

/// Entero de 7 bits por byte.
fn synchsafe(b: &[u8]) -> usize {
    b.iter().take(4).fold(0, |n, &x| n << 7 | (x & 0x7F) as usize)
}

fn be(b: &[u8]) -> usize {
    b.iter().take(4).fold(0, |n, &x| n << 8 | x as usize)
}

/// Lee la etiqueta y devuelve dónde acaba.
fn id3v2<R: Read + Seek>(e: &mut R, cab: &[u8], portada: bool, extras: &mut Extras) -> u64 {
    if cab.len() < 10 {
        return 0;
    }
    let (version, marcas, tam) = (cab[3], cab[5], synchsafe(&cab[6..10]));
    let fin = 10 + tam as u64 + if marcas & 0x10 != 0 { 10 } else { 0 };
    if !(2..=4).contains(&version) {
        return fin;
    }
    // «Desincronizada» (2.2 y 2.3): se carga y se deshace el relleno 0xFF 0x00 antes de leer los marcos.
    if marcas & 0x80 != 0 && version < 4 {
        if tam <= MAX_BLOQUE {
            if let Some(datos) = trozo(e, 10, tam) {
                let limpio = sin_relleno(&datos);
                let largo = limpio.len() as u64;
                marcos_id3(&mut std::io::Cursor::new(limpio), 0, largo, (version, marcas), portada, extras);
            }
        }
    } else {
        marcos_id3(e, 10, 10 + tam as u64, (version, marcas), portada, extras);
    }
    fin
}

fn sin_relleno(b: &[u8]) -> Vec<u8> {
    let mut out = Vec::with_capacity(b.len());
    let mut previo = 0;
    for &x in b {
        if !(previo == 0xFF && x == 0) {
            out.push(x);
        }
        previo = x;
    }
    out
}

fn marcos_id3<R: Read + Seek>(e: &mut R, desde: u64, hasta: u64, (version, marcas): (u8, u8), portada: bool, extras: &mut Extras) {
    let mut pos = desde;
    if marcas & 0x40 != 0 && version > 2 {
        let Some(t) = exacto(e, pos, 4) else { return };
        pos += if version == 4 { synchsafe(&t) as u64 } else { be(&t) as u64 + 4 };
    }
    let largo_cab = if version == 2 { 6 } else { 10 };
    while pos + largo_cab < hasta {
        let Some(c) = exacto(e, pos, largo_cab as usize) else { return };
        if c[0] == 0 {
            return; // relleno: no hay más marcos
        }
        let (id, tam, marca) = match version {
            2 => (nombre_v22(&c[..3]), be(&c[3..6]), 0),
            3 => (c[..4].to_vec(), be(&c[4..8]), c[9]),
            _ => (c[..4].to_vec(), synchsafe(&c[4..8]), c[9]),
        };
        let cuerpo = pos + largo_cab;
        pos = cuerpo + tam as u64;
        if tam == 0 || pos > hasta {
            if tam == 0 { continue } else { return }
        }
        // Comprimidos o cifrados: no se leen.
        let raro = if version == 3 { marca & 0xC0 != 0 } else { marca & 0x0C != 0 };
        let imagen = id == b"APIC";
        let interesa = imagen && portada || matches!(id.as_slice(), b"USLT" | b"COMM" | b"TXXX") || id[0] == b'T';
        if raro || !interesa || tam > if imagen { MAX_PORTADA + 4096 } else { MAX_TEXTO } {
            continue;
        }
        let Some(mut datos) = exacto(e, cuerpo, tam) else { return };
        if version == 4 {
            if marca & 0x01 != 0 && datos.len() > 4 {
                datos.drain(..4); // longitud de los datos
            }
            if marca & 0x02 != 0 {
                datos = sin_relleno(&datos);
            }
        }
        marco_id3(&id, &datos, version == 2, extras);
    }
}

/// Nombres de tres letras de ID3v2.2 con su nombre de hoy.
fn nombre_v22(id: &[u8]) -> Vec<u8> {
    match id {
        b"TT2" => &b"TIT2"[..],
        b"TP1" => b"TPE1",
        b"TAL" => b"TALB",
        b"TP2" => b"TPE2",
        b"TCO" => b"TCON",
        b"TYE" => b"TYER",
        b"TRK" => b"TRCK",
        b"TPA" => b"TPOS",
        b"TCM" => b"TCOM",
        b"TLA" => b"TLAN",
        b"COM" => b"COMM",
        b"ULT" => b"USLT",
        b"TXX" => b"TXXX",
        b"PIC" => b"APIC",
        _ => b"----",
    }
    .to_vec()
}

fn marco_id3(id: &[u8], d: &[u8], v22: bool, extras: &mut Extras) {
    let Some((&cod, resto)) = d.split_first() else { return };
    match id {
        b"APIC" => {
            // MIME (o tres letras en 2.2), tipo de imagen, descripción y los datos.
            let (mime, resto) = if v22 {
                if resto.len() < 3 { return }
                (String::new(), &resto[3..])
            } else {
                let Some(n) = resto.iter().position(|&b| b == 0) else { return };
                (String::from_utf8_lossy(&resto[..n]).into_owned(), &resto[n + 1..])
            };
            let Some((&tipo, resto)) = resto.split_first() else { return };
            let (_, datos) = parte(cod, resto);
            extras.pon_portada(Some(mime.as_str()), datos, tipo == 3);
        }
        b"USLT" | b"COMM" => {
            if resto.len() < 3 {
                return;
            }
            let (desc, cuerpo) = parte(cod, &resto[3..]);
            let t = descifra(cod, cuerpo);
            if id == b"USLT" {
                extras.pon_letras(&t);
            } else if !descifra(cod, desc).starts_with("iTun") {
                extras.pon("COMMENT", &t);
            }
        }
        b"TXXX" => {
            let (desc, cuerpo) = parte(cod, resto);
            let t = descifra(cod, cuerpo);
            if matches!(descifra(cod, desc).to_ascii_uppercase().as_str(), "USLT" | "LYRICS" | "UNSYNCEDLYRICS") {
                extras.pon_letras(&t);
            }
        }
        _ => {
            let clave = match id {
                b"TIT2" => "TITLE",
                b"TPE1" => "ARTIST",
                b"TALB" => "ALBUM",
                b"TPE2" => "ALBUMARTIST",
                b"TCON" => "GENRE",
                b"TDRC" | b"TYER" => "DATE",
                b"TRCK" => "TRACKNUMBER",
                b"TPOS" => "DISCNUMBER",
                b"TCOM" => "COMPOSER",
                b"TLAN" => "LANGUAGE",
                _ => return,
            };
            // Varios valores van separados por un cero (2.4).
            let t = descifra(cod, resto);
            let t = t.split('\0').map(str::trim).filter(|v| !v.is_empty()).collect::<Vec<_>>().join("; ");
            match clave {
                "GENRE" => extras.pon(clave, &genero_id3(&t)),
                "TRACKNUMBER" | "DISCNUMBER" => extras.pon(clave, t.split('/').next().unwrap_or_default()),
                _ => extras.pon(clave, &t),
            }
        }
    }
}

/// Separa un texto acabado en cero (dos en UTF-16) de lo que sigue.
fn parte(cod: u8, d: &[u8]) -> (&[u8], &[u8]) {
    if cod == 1 || cod == 2 {
        for i in (0..d.len().saturating_sub(1)).step_by(2) {
            if d[i] == 0 && d[i + 1] == 0 {
                return (&d[..i], &d[i + 2..]);
            }
        }
    } else if let Some(i) = d.iter().position(|&b| b == 0) {
        return (&d[..i], &d[i + 1..]);
    }
    (&[], d)
}

/// Texto ID3 según su codificación: Latin-1, UTF-16 con marca, UTF-16BE o UTF-8.
fn descifra(cod: u8, d: &[u8]) -> String {
    let t = match cod {
        0 => match std::str::from_utf8(d) {
            Ok(t) => t.to_owned(), // muchos programas escriben UTF-8 y lo llaman Latin-1
            Err(_) => d.iter().map(|&b| b as char).collect(),
        },
        1 | 2 => {
            let (grande, d) = match d {
                [0xFE, 0xFF, r @ ..] => (true, r),
                [0xFF, 0xFE, r @ ..] => (false, r),
                _ => (cod == 2, d),
            };
            let u: Vec<u16> = d
                .chunks_exact(2)
                .map(|p| if grande { u16::from_be_bytes([p[0], p[1]]) } else { u16::from_le_bytes([p[0], p[1]]) })
                .filter(|&c| c != 0xFEFF && c != 0xFFFE)
                .collect();
            String::from_utf16_lossy(&u)
        }
        _ => String::from_utf8_lossy(d).into_owned(),
    };
    t.trim_end_matches('\0').to_owned()
}

/// WAV: una etiqueta ID3 en su propio bloque y, de reserva, la ficha `LIST INFO` de siempre.
fn wav<R: Read + Seek>(e: &mut R, mut pos: u64, portada: bool, extras: &mut Extras) {
    let mut info = Vec::new();
    // Un WAV tiene un puñado de bloques; el tope evita dar vueltas en uno dañado.
    for _ in 0..200 {
        let Some(c) = exacto(e, pos, 8) else { break };
        let tam = u32::from_le_bytes([c[4], c[5], c[6], c[7]]) as usize;
        let cuerpo = pos + 8;
        match &c[..4] {
            b"id3 " | b"ID3 " if tam <= MAX_BLOQUE => if let Some(d) = trozo(e, cuerpo, tam) {
                let cab = d[..d.len().min(12)].to_vec();
                if cab.starts_with(b"ID3") { id3v2(&mut std::io::Cursor::new(d), &cab, portada, extras); }
            },
            b"LIST" if tam <= MAX_TEXTO => if let Some(d) = trozo(e, cuerpo, tam) { if d.starts_with(b"INFO") { info = d } },
            _ => {}
        }
        pos = cuerpo + (tam + tam % 2) as u64;
    }
    let mut d = info.get(4..).unwrap_or_default();
    while d.len() >= 8 {
        let tam = u32::from_le_bytes([d[4], d[5], d[6], d[7]]) as usize;
        let Some(texto) = d.get(8..8 + tam) else { break };
        let clave = match &d[..4] {
            b"INAM" => "TITLE", b"IART" => "ARTIST", b"IPRD" => "ALBUM", b"IGNR" => "GENRE", b"ICRD" => "DATE",
            b"ITRK" | b"IPRT" => "TRACKNUMBER", b"ICMT" => "COMMENT", b"ILNG" => "LANGUAGE", _ => "",
        };
        if !clave.is_empty() { extras.pon(clave, &descifra(0, texto)) }
        d = d.get(8 + tam + tam % 2..).unwrap_or_default();
    }
}

/// Géneros de ID3v1, por número.
const GENEROS: [&str; 80] = [
    "Blues", "Classic Rock", "Country", "Dance", "Disco", "Funk", "Grunge", "Hip-Hop", "Jazz", "Metal", "New Age",
    "Oldies", "Other", "Pop", "R&B", "Rap", "Reggae", "Rock", "Techno", "Industrial", "Alternative", "Ska",
    "Death Metal", "Pranks", "Soundtrack", "Euro-Techno", "Ambient", "Trip-Hop", "Vocal", "Jazz+Funk", "Fusion",
    "Trance", "Classical", "Instrumental", "Acid", "House", "Game", "Sound Clip", "Gospel", "Noise", "AlternRock",
    "Bass", "Soul", "Punk", "Space", "Meditative", "Instrumental Pop", "Instrumental Rock", "Ethnic", "Gothic",
    "Darkwave", "Techno-Industrial", "Electronic", "Pop-Folk", "Eurodance", "Dream", "Southern Rock", "Comedy", "Cult",
    "Gangsta", "Top 40", "Christian Rap", "Pop/Funk", "Jungle", "Native American", "Cabaret", "New Wave",
    "Psychadelic", "Rave", "Showtunes", "Trailer", "Lo-Fi", "Tribal", "Acid Punk", "Acid Jazz", "Polka", "Retro",
    "Musical", "Rock & Roll", "Hard Rock",
];

/// «17», «(17)» o «(17)Rock» → «Rock»; un nombre se queda como está.
fn genero_id3(t: &str) -> String {
    let (numero, resto) = match t.strip_prefix('(').and_then(|r| r.split_once(')')) {
        Some((n, resto)) => (n, resto.trim()),
        None => (t, ""),
    };
    match numero.parse::<usize>() {
        Ok(_) if !resto.is_empty() => resto.to_owned(),
        Ok(n) => GENEROS.get(n).map(|g| (*g).to_owned()).unwrap_or_default(),
        Err(_) => t.to_owned(),
    }
}

/// ID3v1: los 128 últimos bytes. Solo rellena lo que falte.
fn id3v1<R: Read + Seek>(e: &mut R, extras: &mut Extras) {
    let Ok(fin) = e.seek(SeekFrom::End(0)) else { return };
    let Some(b) = fin.checked_sub(128).and_then(|p| exacto(e, p, 128)) else { return };
    if !b.starts_with(b"TAG") {
        return;
    }
    let t = |r: std::ops::Range<usize>| {
        let campo = &b[r];
        descifra(0, campo.split(|&x| x == 0).next().unwrap_or_default())
    };
    extras.pon("TITLE", &t(3..33));
    extras.pon("ARTIST", &t(33..63));
    extras.pon("ALBUM", &t(63..93));
    extras.pon("DATE", &t(93..97));
    if b[125] == 0 && b[126] != 0 {
        extras.pon("TRACKNUMBER", &b[126].to_string());
    }
    if let Some(g) = GENEROS.get(b[127] as usize) {
        extras.pon("GENRE", g);
    }
}

// ── Comentarios Vorbis (FLAC y Ogg) ──

fn flac<R: Read + Seek>(e: &mut R, mut pos: u64, portada: bool, extras: &mut Extras) {
    while let Some(c) = exacto(e, pos, 4) {
        let (tipo, largo) = (c[0] & 0x7F, be(&c[1..4]));
        if tipo == 4 || tipo == 6 && portada {
            let Some(cuerpo) = exacto(e, pos + 4, largo) else { return };
            if tipo == 4 {
                comentarios(&cuerpo, portada, extras);
            } else {
                imagen_flac(&cuerpo, extras);
            }
        }
        pos += 4 + largo as u64;
        if c[0] & 0x80 != 0 {
            return;
        }
    }
}

/// Bits por muestra de un FLAC (`STREAMINFO`) o de un WAV (`fmt `); `None` si no es ninguno (o no se entiende).
pub fn bits_sin_perdida<R: Read + Seek>(e: &mut R) -> Option<u8> {
    let c = exacto(e, 0, 12)?;
    let flac = if c.starts_with(b"ID3") { 10 + synchsafe(&c[6..10]) as u64 } else { 0 };
    if let Some(b) = exacto(e, flac, 4 + 4 + 14).filter(|b| b.starts_with(b"fLaC")) {
        // 20 bits de frecuencia, 3 de canales y 5 de profundidad (menos uno), desde el byte 10 del bloque.
        return Some((((b[20] & 1) << 4) | (b[21] >> 4)) + 1);
    }
    if !(c.starts_with(b"RIFF") && &c[8..12] == b"WAVE") {
        return None;
    }
    let mut pos = 12u64;
    for _ in 0..64 {
        let h = exacto(e, pos, 8)?;
        if h.starts_with(b"fmt ") {
            return exacto(e, pos + 8, 16).map(|f| f[14]);
        }
        let largo = u32::from_le_bytes([h[4], h[5], h[6], h[7]]) as u64;
        pos += 8 + largo + largo % 2;
    }
    None
}

/// Ogg: los dos primeros paquetes (identificación y comentarios) de Vorbis, Opus o FLAC dentro de Ogg.
fn ogg<R: Read + Seek>(e: &mut R, inicio: u64, portada: bool, extras: &mut Extras) {
    let mut pos = inicio;
    let mut serie = None;
    let mut paquetes = 0;
    let mut actual: Vec<u8> = Vec::new();
    // Un archivo sano trae los comentarios en las primeras páginas; con portada grande, en unas cuantas más.
    for _ in 0..4096 {
        let Some(c) = exacto(e, pos, 27) else { return };
        if !c.starts_with(b"OggS") {
            return;
        }
        let Some(segmentos) = exacto(e, pos + 27, c[26] as usize) else { return };
        let cuerpo = pos + 27 + segmentos.len() as u64;
        let largo: usize = segmentos.iter().map(|&s| s as usize).sum();
        pos = cuerpo + largo as u64;
        if *serie.get_or_insert([c[14], c[15], c[16], c[17]]) != [c[14], c[15], c[16], c[17]] {
            continue; // otra pista
        }
        let Some(datos) = (if largo == 0 { Some(Vec::new()) } else { exacto(e, cuerpo, largo) }) else { return };
        let mut at = 0;
        for &s in &segmentos {
            actual.extend_from_slice(&datos[at..at + s as usize]);
            at += s as usize;
            if s < 255 {
                paquetes += 1;
                if paquetes == 2 {
                    if let Some(c) = actual.strip_prefix(b"\x03vorbis").or_else(|| actual.strip_prefix(b"OpusTags")) {
                        comentarios(c, portada, extras);
                    } else if actual.first().is_some_and(|b| b & 0x7F == 4) {
                        comentarios(actual.get(4..).unwrap_or_default(), portada, extras);
                    }
                    return;
                }
                actual.clear();
            }
        }
        if actual.len() > MAX_BLOQUE {
            return;
        }
    }
}

fn le32(d: &[u8], at: usize) -> Option<usize> {
    let b = d.get(at..at.checked_add(4)?)?;
    Some(u32::from_le_bytes([b[0], b[1], b[2], b[3]]) as usize)
}

/// Proveedor (longitud y texto) y la lista «CLAVE=valor». Lo dañado corta la lista; lo anterior vale.
fn comentarios(d: &[u8], portada: bool, extras: &mut Extras) {
    let Some(mut pos) = le32(d, 0).and_then(|n| n.checked_add(4)) else { return };
    let Some(n) = le32(d, pos) else { return };
    pos += 4;
    for _ in 0..n {
        let Some(largo) = le32(d, pos) else { return };
        pos += 4;
        let Some(crudo) = d.get(pos..pos.saturating_add(largo)) else { return };
        pos += largo;
        let Some(igual) = crudo.iter().position(|&b| b == b'=') else { continue };
        let clave = String::from_utf8_lossy(&crudo[..igual]).to_ascii_uppercase();
        let valor = &crudo[igual + 1..];
        if clave == "METADATA_BLOCK_PICTURE" {
            if portada {
                if let Some(b) = base64(valor) {
                    imagen_flac(&b, extras);
                }
            }
            continue;
        }
        let Ok(valor) = std::str::from_utf8(valor) else { continue };
        match clave.as_str() {
            "LYRICS" | "UNSYNCEDLYRICS" => extras.pon_letras(valor),
            "TITLE" | "ARTIST" | "ALBUM" | "ALBUMARTIST" | "GENRE" | "DATE" | "TRACKNUMBER" | "DISCNUMBER" | "COMPOSER"
            | "COMMENT" | "LANGUAGE" => extras.pon(&clave, valor),
            "YEAR" => extras.pon("DATE", valor),
            _ => {}
        }
    }
}

/// Bloque `PICTURE`: tipo · MIME · descripción · ancho, alto, bits, colores · datos.
fn imagen_flac(b: &[u8], extras: &mut Extras) {
    let u32_en = |at: usize| b.get(at..at.checked_add(4)?).map(be);
    let _ = (|| {
        let tipo = u32_en(0)?;
        let fin_mime = 8usize.checked_add(u32_en(4)?)?;
        let mime = std::str::from_utf8(b.get(8..fin_mime)?).ok()?;
        let at = fin_mime.checked_add(4)?.checked_add(u32_en(fin_mime)?)?.checked_add(16)?;
        let datos = b.get(at.checked_add(4)?..at.checked_add(4)?.checked_add(u32_en(at)?)?)?;
        extras.pon_portada(Some(mime), datos, tipo == 3);
        Some(())
    })();
}

fn base64(t: &[u8]) -> Option<Vec<u8>> {
    let mut out = Vec::with_capacity(t.len() / 4 * 3);
    let (mut acum, mut bits) = (0u32, 0);
    for &c in t {
        let v = match c {
            b'A'..=b'Z' => c - b'A',
            b'a'..=b'z' => c - b'a' + 26,
            b'0'..=b'9' => c - b'0' + 52,
            b'+' => 62,
            b'/' => 63,
            b'=' => break,
            b'\r' | b'\n' | b' ' => continue,
            _ => return None,
        };
        acum = acum << 6 | v as u32;
        bits += 6;
        if bits >= 8 {
            bits -= 8;
            out.push((acum >> bits) as u8);
        }
    }
    Some(out)
}

// ── MP4 ──

fn mp4<R: Read + Seek>(e: &mut R, portada: bool, extras: &mut Extras) {
    let m = crate::mp4meta::leer_ficha(e);
    let n = |v: Option<u16>| v.filter(|&n| n > 0).map(|n| n.to_string());
    let pares = [("TITLE", m.titulo), ("ARTIST", m.artista), ("ALBUM", m.album), ("ALBUMARTIST", m.artista_album),
        ("GENRE", m.genero.or_else(|| m.genero_id3.and_then(|g| GENEROS.get(g as usize)).map(|g| (*g).to_owned()))),
        ("DATE", m.fecha), ("COMPOSER", m.compositor), ("COMMENT", m.comentario),
        ("TRACKNUMBER", n(m.pista)), ("DISCNUMBER", n(m.disco))];
    for (clave, valor) in pares {
        if let Some(v) = valor {
            extras.pon(clave, &v);
        }
    }
    if let Some(l) = m.letra {
        extras.pon_letras(&l);
    }
    if portada {
        if let Some(p) = m.portada {
            extras.pon_portada(Some(&p.mime), &p.data, true);
        }
    }
}

/// Letras a bloque `LYRC`. Con marcas `[mm:ss.cc]` (LRC) cada línea lleva su instante; sin marcas, todas las líneas
/// van a 0 ms (letra sin tiempos). Las líneas de datos LRC (`[ar:…]`, `[ti:…]`) se descartan.
pub fn letras_lyrc(texto: &str) -> Option<Lyrics> {
    let mut con_tiempo: Vec<Line> = Vec::new();
    let mut sin_tiempo: Vec<Line> = Vec::new();
    for linea in texto.lines() {
        let mut resto = linea.trim();
        let mut marcas = Vec::new();
        while let Some(cuerpo) = resto.strip_prefix('[') {
            let Some(fin) = cuerpo.find(']') else { break };
            match marca_ms(&cuerpo[..fin]) {
                Some(ms) => marcas.push(ms),
                None if marcas.is_empty() && cuerpo[..fin].contains(':') => {
                    resto = "";
                    break;
                }
                None => break,
            }
            resto = cuerpo[fin + 1..].trim_start();
        }
        let texto = recorta(resto.trim(), MAX_LINEA);
        if marcas.is_empty() {
            if !(texto.is_empty() && sin_tiempo.is_empty()) {
                sin_tiempo.push(Line { start_ms: 0, text: texto, words: Vec::new() });
            }
        } else {
            for ms in marcas {
                con_tiempo.push(Line { start_ms: ms, text: texto.clone(), words: Vec::new() });
            }
        }
    }
    let mut lines = if con_tiempo.is_empty() {
        while sin_tiempo.last().is_some_and(|l| l.text.is_empty()) {
            sin_tiempo.pop();
        }
        sin_tiempo
    } else {
        con_tiempo.sort_by_key(|l| l.start_ms);
        con_tiempo
    };
    lines.truncate(MAX_LINEAS);
    if lines.iter().all(|l| l.text.is_empty()) {
        return None;
    }
    Some(Lyrics { lang: *b"und", lines })
}

/// `mm:ss`, `mm:ss.c`, `mm:ss.cc` o `mm:ss.ccc` a milisegundos.
fn marca_ms(s: &str) -> Option<u32> {
    let (min, resto) = s.split_once(':')?;
    let (seg, frac) = resto.split_once('.').unwrap_or((resto, ""));
    let min: u32 = min.trim().parse().ok()?;
    let seg: u32 = seg.trim().parse().ok()?;
    if seg >= 60 || frac.len() > 3 || !frac.chars().all(|c| c.is_ascii_digit()) {
        return None;
    }
    let frac_ms = match frac.len() {
        0 => 0,
        1 => frac.parse::<u32>().ok()? * 100,
        2 => frac.parse::<u32>().ok()? * 10,
        _ => frac.parse::<u32>().ok()?,
    };
    min.checked_mul(60_000)?.checked_add(seg * 1000 + frac_ms)
}

/// Año de una fecha («2019», «2019-05-03», «2019/05»). 0 si no se entiende.
pub fn anio_de(fecha: &str) -> u16 {
    let digitos: String = fecha.trim().chars().take(4).collect();
    match digitos.parse::<u16>() {
        Ok(y) if (1000..=9999).contains(&y) && digitos.len() == 4 => y,
        _ => 0,
    }
}

/// Tipo de imagen por sus primeros bytes (JPEG, PNG, WebP, GIF).
pub(crate) fn mime_de(datos: &[u8]) -> Option<String> {
    let m = if datos.starts_with(&[0xFF, 0xD8, 0xFF]) {
        "image/jpeg"
    } else if datos.starts_with(b"\x89PNG") {
        "image/png"
    } else if datos.len() >= 12 && &datos[..4] == b"RIFF" && &datos[8..12] == b"WEBP" {
        "image/webp"
    } else if datos.starts_with(b"GIF8") {
        "image/gif"
    } else {
        return None;
    };
    Some(m.to_owned())
}

/// Recorta a `max` bytes sin partir ningún carácter.
fn recorta(s: &str, max: usize) -> String {
    if s.len() <= max {
        return s.to_owned();
    }
    let mut fin = max;
    while !s.is_char_boundary(fin) {
        fin -= 1;
    }
    s[..fin].to_owned()
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::io::Cursor;

    fn de(b: &[u8]) -> Extras {
        leer(&mut Cursor::new(b))
    }

    fn valor<'a>(e: &'a Extras, clave: &str) -> Option<&'a str> {
        e.etiquetas.iter().find(|(k, _)| k == clave).map(|(_, v)| v.as_str())
    }

    #[test]
    fn lrc_con_tiempos_se_ordena_y_descarta_datos() {
        let l = letras_lyrc("[ar:Alguien]\n[00:12.50]Hola\n[00:05.00][01:00.1]Coro\nsin marca").unwrap();
        let v: Vec<_> = l.lines.iter().map(|x| (x.start_ms, x.text.as_str())).collect();
        assert_eq!(v, vec![(5000, "Coro"), (12500, "Hola"), (60100, "Coro")]);
    }

    #[test]
    fn letra_sin_tiempos_va_a_cero_y_conserva_estrofas() {
        let l = letras_lyrc("\nUno\n\nDos\n\n").unwrap();
        let v: Vec<_> = l.lines.iter().map(|x| (x.start_ms, x.text.as_str())).collect();
        assert_eq!(v, vec![(0, "Uno"), (0, ""), (0, "Dos")]);
        assert!(letras_lyrc("  \n \n").is_none());
    }

    #[test]
    fn anio_y_tipo_de_imagen() {
        assert_eq!(anio_de("2019-05-03"), 2019);
        assert_eq!(anio_de("19"), 0);
        assert_eq!(anio_de("abcd"), 0);
        assert_eq!(mime_de(&[0xFF, 0xD8, 0xFF, 0xE0]).as_deref(), Some("image/jpeg"));
        assert_eq!(mime_de(b"\x89PNG\r\n"), Some("image/png".into()));
        assert_eq!(mime_de(b"basura"), None);
    }

    #[test]
    fn la_portada_frontal_gana_y_las_enormes_se_ignoran() {
        let mut e = Extras::default();
        e.pon_portada(None, b"\x89PNGotra", false);
        e.pon_portada(None, &[0xFF, 0xD8, 0xFF, 1], true);
        assert_eq!(e.portada.as_ref().unwrap().mime, "image/jpeg");
        e.pon_portada(None, b"\x89PNGdespues", false);
        assert_eq!(e.portada.as_ref().unwrap().mime, "image/jpeg");
        let mut g = Extras::default();
        g.pon_portada(Some("image/png"), &vec![0u8; MAX_PORTADA + 1], true);
        assert!(g.portada.is_none());
    }

    #[test]
    fn basura_no_hace_panico() {
        assert!(de(b"").vacio());
        assert!(de(&[0u8; 300]).vacio());
        assert!(de(b"fLaC\x86\x00\x00\x05abc").vacio());
        assert!(de(b"ID3\x04\x00\x00\x7f\x7f\x7f\x7fTIT2").vacio());
        assert!(de(b"OggS").vacio());
        assert!(de(b"\x00\x00\x00\x18ftypM4A ").vacio());
    }

    fn marco(id: &[u8; 4], cuerpo: &[u8]) -> Vec<u8> {
        let mut m = id.to_vec();
        m.extend_from_slice(&(cuerpo.len() as u32).to_be_bytes());
        m.extend_from_slice(&[0, 0]);
        m.extend_from_slice(cuerpo);
        m
    }

    fn id3(version: u8, marcas: u8, cuerpo: &[u8]) -> Vec<u8> {
        let n = cuerpo.len();
        let mut v = b"ID3".to_vec();
        v.extend_from_slice(&[version, 0, marcas]);
        v.extend([21, 14, 7, 0].map(|s| (n >> s) as u8 & 0x7F));
        v.extend_from_slice(cuerpo);
        v
    }

    #[test]
    fn id3_con_utf16_generos_numericos_y_letra() {
        let mut titulo = vec![1u8, 0xFF, 0xFE];
        titulo.extend("Canción ñ".encode_utf16().flat_map(u16::to_le_bytes));
        let mut cuerpo = marco(b"TIT2", &titulo);
        cuerpo.extend(marco(b"TPE1", b"\x00Caf\xe9")); // Latin-1
        cuerpo.extend(marco(b"TCON", b"\x00(17)"));
        cuerpo.extend(marco(b"TRCK", b"\x003/12"));
        cuerpo.extend(marco(b"COMM", b"\x00engiTunNORM\x00 0000"));
        cuerpo.extend(marco(b"USLT", b"\x03spa\x00[00:01.00]Uno"));
        cuerpo.extend(marco(b"APIC", b"\x00image/png\x00\x03\x00\x89PNGabc"));
        cuerpo.extend([0; 20]);
        let mut archivo = id3(3, 0, &cuerpo);
        archivo.extend([0xFF, 0xFB, 0x90, 0]);
        let e = de(&archivo);
        assert_eq!(e.titulo.as_deref(), Some("Canción ñ"));
        assert_eq!(e.artista.as_deref(), Some("Café"));
        assert_eq!(valor(&e, "GENRE"), Some("Rock"));
        assert_eq!(valor(&e, "TRACKNUMBER"), Some("3"));
        assert_eq!(valor(&e, "COMMENT"), None, "los datos internos de iTunes no son un comentario");
        assert_eq!(e.letras.as_deref(), Some("[00:01.00]Uno"));
        assert_eq!(e.portada.as_ref().unwrap().data, b"\x89PNGabc");
        let sin = leer_textos(&mut Cursor::new(&archivo));
        assert!(sin.portada.is_none() && sin.letras.is_some());
    }

    #[test]
    fn id3_desincronizado_y_v22() {
        // 0xFF 0x00 0xD8 dentro de la imagen: el cero sobra y se quita.
        let relleno = id3(3, 0x80, &marco(b"APIC", b"\x00image/jpeg\x00\x03\x00\xff\xd8\xff\xe0"));
        let mut con = relleno.clone();
        let at = con.windows(2).position(|w| w == [0xFF, 0xD8]).unwrap();
        con.insert(at + 1, 0);
        con[9] += 1;
        assert_eq!(de(&con).portada.unwrap().data, [0xFF, 0xD8, 0xFF, 0xE0]);
        let mut v22 = b"TT2".to_vec();
        v22.extend([0, 0, 5]);
        v22.extend(b"\x00Hola");
        assert_eq!(de(&id3(2, 0, &v22)).titulo.as_deref(), Some("Hola"));
    }

    #[test]
    fn id3v1_solo_rellena_lo_que_falta() {
        let mut t = b"TAG".to_vec();
        for (texto, n) in [("Viejo", 30), ("Alguien", 30), ("Disco", 30), ("1999", 4), ("", 30)] {
            let mut c = texto.as_bytes().to_vec();
            c.resize(n, 0);
            t.extend(c);
        }
        t.push(9);
        t[126] = 4;
        let mut archivo = id3(3, 0, &marco(b"TIT2", b"\x03Nuevo"));
        archivo.extend([0xFF, 0xFB, 0x90, 0]);
        archivo.extend(t);
        let e = de(&archivo);
        assert_eq!((e.titulo.as_deref(), e.artista.as_deref(), e.anio), (Some("Nuevo"), Some("Alguien"), 1999));
        assert_eq!((valor(&e, "GENRE"), valor(&e, "TRACKNUMBER")), (Some("Metal"), Some("4")));
    }

    #[test]
    fn base64_de_ida() {
        assert_eq!(base64(b"SG9sYQ==").unwrap(), b"Hola");
        assert_eq!(base64(b"SG9s\nYXM").unwrap(), b"Holas");
        assert!(base64(b"*").is_none());
    }

    #[test]
    fn generos() {
        for (de, a) in [("17", "Rock"), ("(17)", "Rock"), ("(17)Hard", "Hard"), ("Cumbia", "Cumbia"), ("(999)", "")] {
            assert_eq!(genero_id3(de), a);
        }
    }
}
