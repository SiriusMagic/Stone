//! Lo que trae un MP4 además de la imagen y el sonido: título, artista, álbum, fecha, género, portada, idioma y
//! subtítulos. Se lee por cajas (`moov`), sin decodificar nada. Lo que no esté queda vacío y nunca hace fallar la
//! conversión: un archivo raro da [`Metadatos::default`].
//!
//! Lo lee Stone (no el convertidor) porque el lector del convertidor solo saca la imagen y el sonido.

use std::io::{Read, Seek, SeekFrom};

use mmpt_core::meta::lyrc::Line;
use mmpt_core::meta::pict::{Picture, ROL_PORTADA};

/// Tamaño máximo del `moov` que se carga entero (los de vídeos normales pesan kilobytes).
const MAX_MOOV: u64 = 64 << 20;
/// Tamaño máximo de una portada.
const MAX_PORTADA: usize = 8 << 20;
/// Tope de líneas de subtítulos y de caracteres por línea (los del escritor de `.mmpt5`).
const MAX_LINEAS: usize = 4000;
const MAX_LINEA: usize = 2000;
/// Tamaño máximo de una muestra de texto (un subtítulo cabe de sobra).
const MAX_MUESTRA: u32 = 16 << 10;
/// Muestras de una pista de texto que se leen como mucho.
const MAX_MUESTRAS: usize = 100_000;

/// Código de idioma cuando la fuente no lo declara (ISO 639-2).
pub const IDIOMA_NINGUNO: &str = "und";

/// Lo que se saca de un MP4. Todo es opcional.
#[derive(Debug, Default, Clone, PartialEq)]
pub struct Metadatos {
    pub titulo: Option<String>,
    pub artista: Option<String>,
    pub album: Option<String>,
    /// Fecha tal como la escribió la fuente (p. ej. «2021-05-03» o «2021»).
    pub fecha: Option<String>,
    pub genero: Option<String>,
    /// Portada del propio archivo (`covr`), JPEG o PNG.
    pub portada: Option<Picture>,
    /// Idioma del video (código ISO 639-2 de tres letras; sin declarar, «und»).
    pub idioma: Option<String>,
    /// Subtítulos: líneas con su instante. Vacío si el video no trae pista de texto.
    pub subtitulos: Vec<Line>,
    /// Idioma de los subtítulos (de su pista), si la pista lo declara.
    pub idioma_subtitulos: Option<String>,
}

/// Lee lo que haya en [entrada]. Nunca falla.
pub fn leer<R: Read + Seek>(entrada: &mut R) -> Metadatos {
    let mut out = Metadatos::default();
    let Some(moov) = leer_moov(entrada) else { return out };
    if let Some(ilst) = hijo(&moov, b"udta").and_then(meta_ilst) {
        for (clave, item) in cajas(ilst) {
            match &clave {
                b"\xa9nam" => out.titulo = texto(item),
                b"\xa9ART" => out.artista = texto(item),
                b"\xa9alb" => out.album = texto(item),
                b"\xa9day" => out.fecha = texto(item),
                b"\xa9gen" => out.genero = texto(item),
                b"covr" => out.portada = imagen(item),
                _ => {}
            }
        }
    }
    // Pistas: el idioma del video (o, si no hay, de la primera pista con idioma) y la primera pista de texto.
    let mut idioma_video = None;
    let mut idioma_otra = None;
    let mut texto_pista = None;
    for (kind, trak) in cajas(&moov) {
        if &kind != b"trak" {
            continue;
        }
        let Some(mdia) = hijo(trak, b"mdia") else { continue };
        let manejador = hijo(mdia, b"hdlr").and_then(|h| h.get(8..12)).unwrap_or_default();
        let idioma = idioma_de(mdia);
        match manejador {
            b"vide" if idioma_video.is_none() => idioma_video = idioma.clone(),
            b"text" | b"sbtl" if texto_pista.is_none() => texto_pista = Some((mdia, idioma.clone())),
            _ => {}
        }
        if idioma_otra.is_none() {
            idioma_otra = idioma;
        }
    }
    out.idioma = Some(idioma_video.or(idioma_otra).unwrap_or_else(|| IDIOMA_NINGUNO.into()));
    if let Some((mdia, idioma)) = texto_pista {
        out.subtitulos = subtitulos(entrada, mdia);
        out.idioma_subtitulos = idioma;
    }
    out
}

/// El `moov` entero, leído desde el archivo sin cargar lo demás.
fn leer_moov<R: Read + Seek>(e: &mut R) -> Option<Vec<u8>> {
    let fin = e.seek(SeekFrom::End(0)).ok()?;
    let mut pos = 0u64;
    while pos.checked_add(8)? <= fin {
        e.seek(SeekFrom::Start(pos)).ok()?;
        let mut cab = [0u8; 16];
        e.read_exact(&mut cab[..8]).ok()?;
        let mut tam = u32::from_be_bytes([cab[0], cab[1], cab[2], cab[3]]) as u64;
        let kind = [cab[4], cab[5], cab[6], cab[7]];
        let mut largo_cab = 8u64;
        if tam == 1 {
            e.read_exact(&mut cab[8..16]).ok()?;
            tam = u64::from_be_bytes(cab[8..16].try_into().ok()?);
            largo_cab = 16;
        } else if tam == 0 {
            tam = fin - pos;
        }
        if tam < largo_cab || pos.checked_add(tam)? > fin {
            return None;
        }
        if &kind == b"moov" {
            let cuerpo = tam - largo_cab;
            if cuerpo > MAX_MOOV {
                return None;
            }
            e.seek(SeekFrom::Start(pos + largo_cab)).ok()?;
            let mut datos = vec![0u8; cuerpo as usize];
            e.read_exact(&mut datos).ok()?;
            return Some(datos);
        }
        pos += tam;
    }
    None
}

/// Cajas hijas de [datos], una tras otra. Una caja rota corta la lista (lo anterior sigue valiendo).
fn cajas(datos: &[u8]) -> impl Iterator<Item = ([u8; 4], &[u8])> {
    let mut pos = 0usize;
    std::iter::from_fn(move || {
        if pos.checked_add(8)? > datos.len() {
            return None;
        }
        let tam32 = u32::from_be_bytes(datos[pos..pos + 4].try_into().ok()?) as usize;
        let kind: [u8; 4] = datos[pos + 4..pos + 8].try_into().ok()?;
        let (largo_cab, tam) = match tam32 {
            1 => {
                if pos.checked_add(16)? > datos.len() {
                    return None;
                }
                (16usize, usize::try_from(u64::from_be_bytes(datos[pos + 8..pos + 16].try_into().ok()?)).ok()?)
            }
            0 => (8, datos.len() - pos),
            t => (8, t),
        };
        if tam < largo_cab || pos.checked_add(tam)? > datos.len() {
            return None;
        }
        let cuerpo = &datos[pos + largo_cab..pos + tam];
        pos += tam;
        Some((kind, cuerpo))
    })
}

fn hijo<'a>(datos: &'a [u8], kind: &[u8; 4]) -> Option<&'a [u8]> {
    cajas(datos).find(|(k, _)| k == kind).map(|(_, c)| c)
}

/// La lista `ilst` dentro de `udta/meta`. `meta` es una caja «completa» (4 bytes de versión y marcas) salvo en el
/// estilo QuickTime, donde va directa.
fn meta_ilst(udta: &[u8]) -> Option<&[u8]> {
    let meta = hijo(udta, b"meta")?;
    let cuerpo = if meta.get(4..8) == Some(&b"hdlr"[..]) { meta } else { meta.get(4..)? };
    hijo(cuerpo, b"ilst")
}

/// Texto de un elemento de `ilst` (`data` tipo 1, UTF-8). Vacío = None.
fn texto(item: &[u8]) -> Option<String> {
    let valor = hijo(item, b"data")?.get(8..)?;
    let t = String::from_utf8_lossy(valor).trim().to_owned();
    (!t.is_empty()).then_some(t)
}

/// Portada de un elemento `covr`: JPEG (tipo 13) o PNG (tipo 14). Otro tipo o un tamaño raro = None.
fn imagen(item: &[u8]) -> Option<Picture> {
    let data = hijo(item, b"data")?;
    let mime = match data.get(0..4)? {
        [0, 0, 0, 13] => "image/jpeg",
        [0, 0, 0, 14] => "image/png",
        _ => return None,
    };
    let bytes = data.get(8..)?;
    if bytes.is_empty() || bytes.len() > MAX_PORTADA {
        return None;
    }
    Some(Picture { role: ROL_PORTADA, mime: mime.to_owned(), data: bytes.to_vec() })
}

/// Escala de tiempo y código de idioma de una pista (`mdhd`). El código va en tres letras de 5 bits (+0x60).
fn mdhd(mdia: &[u8]) -> Option<(u32, Option<String>)> {
    let caja = hijo(mdia, b"mdhd")?;
    let v1 = *caja.first()? == 1;
    let (esc_at, idi_at) = if v1 { (4 + 16, 4 + 28) } else { (4 + 8, 4 + 16) };
    let escala = u32::from_be_bytes(caja.get(esc_at..esc_at + 4)?.try_into().ok()?).max(1);
    let codigo = u16::from_be_bytes(caja.get(idi_at..idi_at + 2)?.try_into().ok()?);
    let letras: Option<Vec<u8>> = [(codigo >> 10) & 0x1f, (codigo >> 5) & 0x1f, codigo & 0x1f]
        .iter()
        .map(|&c| u8::try_from(c + 0x60).ok().filter(|b| b.is_ascii_lowercase()))
        .collect();
    let idioma = letras.and_then(|l| String::from_utf8(l).ok()).filter(|s| s != "und");
    Some((escala, idioma))
}

fn idioma_de(mdia: &[u8]) -> Option<String> {
    mdhd(mdia).and_then(|(_, idioma)| idioma)
}

/// Líneas de la pista de texto: cada muestra es un texto precedido de su longitud (2 bytes, big-endian), como
/// `tx3g` y `mov_text`. Solo se leen las muestras con texto; el instante es el de inicio de la muestra.
fn subtitulos<R: Read + Seek>(e: &mut R, mdia: &[u8]) -> Vec<Line> {
    let Some((escala, _)) = mdhd(mdia) else { return Vec::new() };
    let Some(stbl) = hijo(mdia, b"minf").and_then(|m| hijo(m, b"stbl")) else { return Vec::new() };
    let Some(tamanos) = tamanos_muestras(stbl) else { return Vec::new() };
    let Some(desfases) = desfases_muestras(stbl) else { return Vec::new() };
    let tiempos = instantes(stbl, tamanos.len());
    let mut out = Vec::new();
    let mut j = 0usize;
    for (chunk_i, &inicio) in desfases.iter().enumerate() {
        let spc = muestras_por_trozo(stbl, chunk_i as u32 + 1);
        let mut pos = inicio;
        for _ in 0..spc {
            if j >= tamanos.len() || j >= tiempos.len() || out.len() >= MAX_LINEAS {
                return out;
            }
            let tam = tamanos[j];
            j += 1;
            if tam > MAX_MUESTRA || tam < 2 {
                pos += tam as u64;
                continue;
            }
            let mut buf = vec![0u8; tam as usize];
            if e.seek(SeekFrom::Start(pos)).is_err() || e.read_exact(&mut buf).is_err() {
                return out;
            }
            pos += tam as u64;
            let largo = u16::from_be_bytes([buf[0], buf[1]]) as usize;
            let Some(bytes) = buf.get(2..2 + largo) else { continue };
            let texto: String = String::from_utf8_lossy(bytes).trim().chars().take(MAX_LINEA).collect();
            if texto.is_empty() {
                continue;
            }
            let ms = tiempos[j - 1].saturating_mul(1000) / escala as u64;
            out.push(Line { start_ms: ms.min(u32::MAX as u64) as u32, text: texto, words: Vec::new() });
        }
    }
    out
}

/// Tamaño de cada muestra (`stsz`): fijo o uno por muestra.
fn tamanos_muestras(stbl: &[u8]) -> Option<Vec<u32>> {
    let caja = hijo(stbl, b"stsz")?;
    let fijo = u32_at(caja, 4)?;
    let n = u32_at(caja, 8)? as usize;
    if n > MAX_MUESTRAS {
        return None;
    }
    if fijo != 0 {
        return Some(vec![fijo; n]);
    }
    (0..n).map(|i| u32_at(caja, 12 + 4 * i)).collect()
}

/// Posición en el archivo de cada trozo (`stco` o `co64`).
fn desfases_muestras(stbl: &[u8]) -> Option<Vec<u64>> {
    if let Some(caja) = hijo(stbl, b"stco") {
        let n = u32_at(caja, 4)? as usize;
        (0..n).map(|i| u32_at(caja, 8 + 4 * i).map(u64::from)).collect()
    } else {
        let caja = hijo(stbl, b"co64")?;
        let n = u32_at(caja, 4)? as usize;
        (0..n).map(|i| Some(u64::from_be_bytes(caja.get(8 + 8 * i..16 + 8 * i)?.try_into().ok()?))).collect()
    }
}

/// Cuántas muestras tiene el trozo [chunk] (1 = el primero), según `stsc`.
fn muestras_por_trozo(stbl: &[u8], chunk: u32) -> u32 {
    let Some(caja) = hijo(stbl, b"stsc") else { return 0 };
    let n = u32_at(caja, 4).unwrap_or(0) as usize;
    let mut spc = 0;
    for i in 0..n {
        let (Some(primero), Some(por)) = (u32_at(caja, 8 + 12 * i), u32_at(caja, 12 + 12 * i)) else { break };
        if primero <= chunk {
            spc = por;
        } else {
            break;
        }
    }
    spc
}

/// Instante de inicio de cada muestra, en unidades de la escala (`stts`).
fn instantes(stbl: &[u8], n: usize) -> Vec<u64> {
    let Some(caja) = hijo(stbl, b"stts") else { return Vec::new() };
    let entradas = u32_at(caja, 4).unwrap_or(0) as usize;
    let mut out = Vec::with_capacity(n);
    let mut t = 0u64;
    for i in 0..entradas {
        let (Some(cuenta), Some(delta)) = (u32_at(caja, 8 + 8 * i), u32_at(caja, 12 + 8 * i)) else { break };
        for _ in 0..cuenta {
            if out.len() == n {
                return out;
            }
            out.push(t);
            t += delta as u64;
        }
    }
    out
}

fn u32_at(datos: &[u8], at: usize) -> Option<u32> {
    Some(u32::from_be_bytes(datos.get(at..at + 4)?.try_into().ok()?))
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::io::Cursor;

    fn caja(kind: &[u8; 4], cuerpo: &[u8]) -> Vec<u8> {
        let mut v = ((cuerpo.len() + 8) as u32).to_be_bytes().to_vec();
        v.extend_from_slice(kind);
        v.extend_from_slice(cuerpo);
        v
    }
    fn completa(kind: &[u8; 4], cuerpo: &[u8]) -> Vec<u8> {
        let mut c = vec![0u8; 4];
        c.extend_from_slice(cuerpo);
        caja(kind, &c)
    }
    /// Elemento de `ilst` con un `data` de tipo [tipo] y [valor].
    fn item(kind: &[u8; 4], tipo: u32, valor: &[u8]) -> Vec<u8> {
        let mut d = tipo.to_be_bytes().to_vec();
        d.extend_from_slice(&[0; 4]);
        d.extend_from_slice(valor);
        caja(kind, &caja(b"data", &d))
    }
    /// `mdhd` versión 0 con escala [escala] e idioma [idioma] (tres letras).
    fn mdhd_v0(escala: u32, idioma: &[u8; 3]) -> Vec<u8> {
        let mut c = vec![0u8; 8];
        c.extend_from_slice(&escala.to_be_bytes());
        c.extend_from_slice(&[0; 4]);
        let cod: u16 = idioma.iter().fold(0u16, |acc, &b| (acc << 5) | (b - 0x60) as u16);
        c.extend_from_slice(&cod.to_be_bytes());
        c.extend_from_slice(&[0; 2]);
        completa(b"mdhd", &c)
    }
    fn be32(v: &[u32]) -> Vec<u8> {
        v.iter().flat_map(|x| x.to_be_bytes()).collect()
    }
    /// Pista de texto con dos muestras tx3g («Hola» en 0 s, «Mundo» en 2 s) guardadas en [base] del archivo.
    fn pista_texto(base: u64, idioma: &[u8; 3]) -> (Vec<u8>, Vec<u8>) {
        let mut m1 = 4u16.to_be_bytes().to_vec();
        m1.extend_from_slice(b"Hola");
        let mut m2 = 5u16.to_be_bytes().to_vec();
        m2.extend_from_slice(b"Mundo");
        let mut datos = m1.clone();
        datos.extend_from_slice(&m2);
        // stsz: tamaño variable (0) con dos muestras; stco: un trozo en `base`; stsc: 2 muestras por trozo;
        // stts: 2 muestras de 2000 ms.
        let stsz = [be32(&[0, 2]), be32(&[m1.len() as u32, m2.len() as u32])].concat();
        let stco = [be32(&[1]), be32(&[base as u32])].concat();
        let stsc = be32(&[1, 1, 2, 1]);
        let stts = be32(&[1, 2, 2000]);
        let mut stbl = Vec::new();
        // Cada caja de una tabla lleva 4 bytes de versión y marcas antes de su contenido.
        stbl.extend(caja(b"stsz", &[&[0u8; 4][..], &stsz[..]].concat()));
        stbl.extend(caja(b"stco", &[&[0u8; 4][..], &stco[..]].concat()));
        stbl.extend(caja(b"stsc", &[&[0u8; 4][..], &stsc[..]].concat()));
        stbl.extend(caja(b"stts", &[&[0u8; 4][..], &stts[..]].concat()));
        let stsd_entrada = caja(b"tx3g", &[0u8; 8]);
        let mut stsd_cuerpo = vec![0u8; 4];
        stsd_cuerpo.extend_from_slice(&1u32.to_be_bytes());
        stsd_cuerpo.extend(stsd_entrada);
        let mut stbl_completa = caja(b"stsd", &stsd_cuerpo);
        stbl_completa.extend(stbl);
        let minf = caja(b"minf", &caja(b"stbl", &stbl_completa));
        // Manejador «text»: el tipo va en el byte 8 del cuerpo (tras versión y «pre_defined»).
        let hdlr = completa(b"hdlr", &[&[0u8; 4][..], b"text", &[0u8; 13][..]].concat());
        let mdia = caja(b"mdia", &[mdhd_v0(1000, idioma), hdlr, minf].concat());
        (caja(b"trak", &mdia), datos)
    }

    /// Archivo: ftyp, mdat con los subtítulos y un moov con metadatos, pista de vídeo en «eng» y pista de texto en «spa».
    fn archivo() -> Vec<u8> {
        let ftyp = caja(b"ftyp", b"isom\0\0\0\0isom");
        let mdat_inicio = (ftyp.len() + 8) as u64;
        let (trak_texto, datos) = pista_texto(mdat_inicio, b"spa");
        let mdat = caja(b"mdat", &datos);
        let ilst = [
            item(b"\xa9nam", 1, "Otro amor".as_bytes()),
            item(b"\xa9ART", 1, "Tom Odell".as_bytes()),
            item(b"\xa9day", 1, b"2014-05-12"),
            item(b"covr", 13, &[0xFF, 0xD8, 0xFF, 0xD9]),
        ].concat();
        let ilst = caja(b"ilst", &ilst);
        // «meta» completa: versión y marcas, luego un hdlr y el ilst.
        let meta = completa(b"meta", &[caja(b"hdlr", &[0u8; 25]), ilst].concat());
        let udta = caja(b"udta", &meta);
        let hdlr_video = completa(b"hdlr", &[&[0u8; 4][..], b"vide"].concat());
        let video_mdia = caja(b"mdia", &[mdhd_v0(1000, b"eng"), hdlr_video].concat());
        let trak_video = caja(b"trak", &video_mdia);
        let moov = caja(b"moov", &[udta, trak_video, trak_texto].concat());
        [ftyp, mdat, moov].concat()
    }

    #[test]
    fn lee_metadatos_portada_idioma_y_subtitulos() {
        let m = leer(&mut Cursor::new(archivo()));
        assert_eq!(m.titulo.as_deref(), Some("Otro amor"));
        assert_eq!(m.artista.as_deref(), Some("Tom Odell"));
        assert_eq!(m.fecha.as_deref(), Some("2014-05-12"));
        assert_eq!(m.idioma.as_deref(), Some("eng"), "el idioma del video va primero");
        assert_eq!(m.idioma_subtitulos.as_deref(), Some("spa"));
        let portada = m.portada.expect("covr JPEG");
        assert_eq!(portada.mime, "image/jpeg");
        assert_eq!(portada.data, vec![0xFF, 0xD8, 0xFF, 0xD9]);
        assert_eq!(m.subtitulos.len(), 2);
        assert_eq!((m.subtitulos[0].start_ms, m.subtitulos[0].text.as_str()), (0, "Hola"));
        assert_eq!((m.subtitulos[1].start_ms, m.subtitulos[1].text.as_str()), (2000, "Mundo"));
    }

    #[test]
    fn archivo_sin_metadatos_da_valores_vacios_y_no_falla() {
        let ftyp = caja(b"ftyp", b"isom\0\0\0\0isom");
        let moov = caja(b"moov", &caja(b"trak", &caja(b"mdia", &[])));
        let m = leer(&mut Cursor::new([ftyp, moov].concat()));
        assert_eq!(m.titulo, None);
        assert_eq!(m.portada, None);
        assert!(m.subtitulos.is_empty());
        assert_eq!(m.idioma.as_deref(), Some(IDIOMA_NINGUNO));
    }

    #[test]
    fn archivo_sin_moov_o_roto_no_hace_panico() {
        assert_eq!(leer(&mut Cursor::new(Vec::new())), Metadatos::default());
        assert_eq!(leer(&mut Cursor::new(b"no es un mp4 en absoluto".to_vec())), Metadatos::default());
        let mut roto = archivo();
        roto.truncate(roto.len() - 30);
        let _ = leer(&mut Cursor::new(roto));
        let mut basura = archivo();
        for b in basura.iter_mut().skip(40).step_by(7) {
            *b ^= 0xA5;
        }
        let _ = leer(&mut Cursor::new(basura));
    }

    #[test]
    fn el_idioma_se_decodifica_de_tres_letras() {
        let (escala, idioma) = mdhd(&mdhd_v0(600, b"fra")).unwrap();
        assert_eq!(escala, 600);
        assert_eq!(idioma.as_deref(), Some("fra"));
        assert_eq!(mdhd(&mdhd_v0(600, b"und")).unwrap().1, None);
    }
}
