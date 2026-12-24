//! Lo que trae un MP4 además de la imagen y el sonido: título, artista, álbum, fecha, género, portada, idioma y
//! subtítulos. Se lee por cajas (`moov`), sin decodificar nada. Lo que no esté queda vacío y nunca hace fallar la
//! conversión: un archivo raro da [`Metadatos::default`].
//!
//! Solo son datos de texto e imagen de portada: la imagen y el sonido del vídeo los lee Android.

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
    /// Comentario de la fuente (`©cmt`).
    pub comentario: Option<String>,
    /// Ubicación de la grabación (`©xyz`, tal como la escribió la cámara o el teléfono).
    pub ubicacion: Option<String>,
    /// Cámara o teléfono: fabricante y modelo (`©mak`, `©mod`).
    pub camara: Option<String>,
    /// Artista del álbum (`aART`), compositor (`©wrt`) y letra (`©lyr`).
    pub artista_album: Option<String>,
    pub compositor: Option<String>,
    pub letra: Option<String>,
    /// Número de pista (`trkn`) y de disco (`disk`).
    pub pista: Option<u16>,
    pub disco: Option<u16>,
    /// Género por número de ID3v1 (`gnre`, ya sin el uno de más), si no viene escrito.
    pub genero_id3: Option<u16>,
    /// Datos técnicos de las pistas y capítulos; vacíos donde no se conocen.
    pub tecnico: Tecnico,
}

/// Datos técnicos del vídeo y del sonido de la fuente, tal como los declara el contenedor.
#[derive(Debug, Default, Clone, PartialEq)]
pub struct Tecnico {
    /// Códec de vídeo con nombre legible («H.264 (AVC)», «H.265 (HEVC)», «AV1»…).
    pub codec_video: Option<String>,
    /// Perfil y nivel («High, nivel 4.1»).
    pub perfil: Option<String>,
    /// Color: primarios / transferencia · rango («BT.709 / BT.709 · limitado»).
    pub color: Option<String>,
    /// Cuadros por segundo, como texto («29.97»).
    pub fps: Option<String>,
    /// Códec de sonido («AAC», «AC-3», «Opus»…).
    pub codec_audio: Option<String>,
    /// Canales del primer sonido (2 = estéreo).
    pub canales: Option<u16>,
    /// Frecuencia de muestreo del sonido, en Hz.
    pub muestreo: Option<u32>,
    /// Velocidad media del sonido, en kbit/s (bytes de todas sus muestras entre su duración).
    pub bitrate_kbps: Option<u32>,
    /// Capítulos: (inicio en ms, título).
    pub capitulos: Vec<(u64, String)>,
}

/// Solo la ficha (`ilst`): para canciones M4A, sin recorrer las pistas. Nunca falla.
pub fn leer_ficha<R: Read + Seek>(entrada: &mut R) -> Metadatos {
    leer_moov(entrada).map(|moov| ficha_ilst(&moov)).unwrap_or_default()
}

fn ficha_ilst(moov: &[u8]) -> Metadatos {
    let mut out = Metadatos::default();
    let (mut fabricante, mut modelo) = (None, None);
    if let Some(ilst) = hijo(moov, b"udta").and_then(meta_ilst) {
        for (clave, item) in cajas(ilst) {
            match &clave {
                b"\xa9nam" => out.titulo = texto(item),
                b"\xa9ART" => out.artista = texto(item),
                b"\xa9alb" => out.album = texto(item),
                b"\xa9day" => out.fecha = texto(item),
                b"\xa9gen" => out.genero = texto(item),
                b"covr" => out.portada = imagen(item),
                b"\xa9cmt" => out.comentario = texto(item),
                b"\xa9xyz" => out.ubicacion = texto(item),
                b"\xa9mak" => fabricante = texto(item),
                b"\xa9mod" => modelo = texto(item),
                b"aART" => out.artista_album = texto(item),
                b"\xa9wrt" => out.compositor = texto(item),
                b"\xa9lyr" => out.letra = texto(item),
                b"trkn" => out.pista = numero(item, 2),
                b"disk" => out.disco = numero(item, 2),
                b"gnre" => out.genero_id3 = numero(item, 0).and_then(|n| n.checked_sub(1)),
                _ => {}
            }
        }
        out.camara = match (fabricante, modelo) {
            (Some(f), Some(m)) if m.starts_with(&f) => Some(m),
            (Some(f), Some(m)) => Some(format!("{f} {m}")),
            (f, m) => f.or(m),
        };
    }
    out
}

/// Lee lo que haya en [entrada]. Nunca falla.
pub fn leer<R: Read + Seek>(entrada: &mut R) -> Metadatos {
    let Some(moov) = leer_moov(entrada) else { return Metadatos::default() };
    let mut out = ficha_ilst(&moov);
    out.tecnico.capitulos = hijo(&moov, b"udta").and_then(|u| hijo(u, b"chpl")).map(capitulos).unwrap_or_default();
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
            b"vide" if idioma_video.is_none() => {
                idioma_video = idioma.clone();
                pista_video(&mut out.tecnico, mdia);
            }
            b"soun" if out.tecnico.codec_audio.is_none() => pista_sonido(&mut out.tecnico, mdia),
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

/// Número de dos bytes en `at` dentro del valor (`trkn`, `disk`: 2; `gnre`: 0).
fn numero(item: &[u8], at: usize) -> Option<u16> {
    u16_en(hijo(item, b"data")?.get(8..)?, at)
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

/// Título de un códec de vídeo, o su código de cuatro letras si no se conoce.
fn nombre_video(kind: &[u8; 4]) -> String {
    match kind {
        b"avc1" | b"avc3" => "H.264 (AVC)".into(),
        b"hvc1" | b"hev1" => "H.265 (HEVC)".into(),
        b"av01" => "AV1".into(),
        b"vp09" => "VP9".into(),
        b"mp4v" => "MPEG-4".into(),
        otro => String::from_utf8_lossy(otro).into_owned(),
    }
}

/// Título de un códec de sonido, o su código de cuatro letras si no se conoce.
fn nombre_sonido(kind: &[u8; 4]) -> String {
    match kind {
        b"mp4a" => "AAC".into(),
        b"ac-3" => "AC-3".into(),
        b"ec-3" => "E-AC-3".into(),
        b"Opus" => "Opus".into(),
        b"fLaC" => "FLAC".into(),
        b"alac" => "ALAC".into(),
        otro => String::from_utf8_lossy(otro).into_owned(),
    }
}

/// Primera entrada de `stsd` de una pista: su código y su cuerpo (sin la cabecera de la caja).
fn entrada_stsd(mdia: &[u8]) -> Option<([u8; 4], &[u8])> {
    let stbl = hijo(mdia, b"minf").and_then(|m| hijo(m, b"stbl"))?;
    let stsd = hijo(stbl, b"stsd")?;
    cajas(stsd.get(8..)?).next()
}

/// Vídeo: códec, perfil y nivel, color y cuadros por segundo de la primera pista de vídeo.
fn pista_video(t: &mut Tecnico, mdia: &[u8]) {
    let Some((kind, entrada)) = entrada_stsd(mdia) else { return };
    t.codec_video = Some(nombre_video(&kind));
    // Entrada visual: 78 bytes fijos antes de sus cajas hijas (avcC, hvcC, av1C, colr…).
    let hijos: Vec<([u8; 4], &[u8])> = entrada.get(78..).map(|h| cajas(h).collect()).unwrap_or_default();
    for (k, c) in &hijos {
        match k {
            b"avcC" => if let (Some(&p), Some(&nivel)) = (c.get(1), c.get(3)) {
                t.perfil = Some(format!("{}, nivel {}.{}", perfil_avc(p), nivel / 10, nivel % 10));
            },
            b"hvcC" => if let (Some(&p), Some(&nivel)) = (c.get(1), c.get(12)) {
                t.perfil = Some(format!("{}, nivel {}.{}", perfil_hevc(p & 0x1f), nivel / 30, (nivel % 30) / 3));
            },
            b"av1C" => if let Some(&b) = c.get(1) {
                t.perfil = Some(match b >> 5 { 0 => "Main", 1 => "High", 2 => "Professional", _ => "AV1" }.into());
            },
            b"colr" if c.get(0..4) == Some(&b"nclx"[..]) => {
                if let (Some(p), Some(tr), Some(m), Some(&rango)) = (u16_en(c, 4), u16_en(c, 6), u16_en(c, 8), c.get(10)) {
                    t.color = Some(format!("{} / {} / {} · {}", primarios(p), transferencia(tr), matriz(m),
                        if rango & 0x80 != 0 { "rango completo" } else { "rango limitado" }));
                }
            }
            _ => {}
        }
    }
    t.fps = fps_de(mdia);
}

/// Sonido: códec, canales y frecuencia de muestreo de la primera pista de sonido.
fn pista_sonido(t: &mut Tecnico, mdia: &[u8]) {
    let Some((kind, entrada)) = entrada_stsd(mdia) else { return };
    t.codec_audio = Some(nombre_sonido(&kind));
    // Entrada de sonido: canales a 16 bytes del cuerpo y la frecuencia (16.16) a 24.
    t.canales = u16_en(entrada, 16).filter(|&c| c > 0);
    t.muestreo = u32_at(entrada, 24).map(|v| v >> 16).filter(|&hz| hz > 0);
    t.bitrate_kbps = bitrate_de(mdia);
}

/// Duración de una pista en milisegundos (`mdhd`).
fn duracion_ms(mdia: &[u8]) -> Option<u64> {
    let caja = hijo(mdia, b"mdhd")?;
    let (escala, duracion) = if *caja.first()? == 1 {
        (u32_at(caja, 4 + 16)?, u64::from_be_bytes(caja.get(4 + 20..4 + 28)?.try_into().ok()?))
    } else {
        (u32_at(caja, 4 + 8)?, u32_at(caja, 4 + 12)? as u64)
    };
    (escala > 0).then(|| duracion * 1000 / escala as u64)
}

/// Kbit/s medios de una pista: los bytes de todas sus muestras (`stsz`) entre su duración.
fn bitrate_de(mdia: &[u8]) -> Option<u32> {
    let stbl = hijo(mdia, b"minf").and_then(|m| hijo(m, b"stbl"))?;
    let tamanos = tamanos_muestras(stbl)?;
    let bytes: u64 = tamanos.iter().map(|&t| t as u64).sum();
    let ms = duracion_ms(mdia).filter(|&ms| ms > 0)?;
    // bytes × 8 bits / ms = kbit/s
    u32::try_from(bytes * 8 / ms).ok().filter(|&k| k > 0)
}

fn u16_en(datos: &[u8], at: usize) -> Option<u16> {
    Some(u16::from_be_bytes(datos.get(at..at + 2)?.try_into().ok()?))
}

fn perfil_avc(p: u8) -> &'static str {
    match p {
        66 => "Baseline",
        77 => "Main",
        88 => "Extended",
        100 => "High",
        110 => "High 10",
        122 => "High 4:2:2",
        244 => "High 4:4:4",
        _ => "AVC",
    }
}

fn perfil_hevc(p: u8) -> &'static str {
    match p {
        1 => "Main",
        2 => "Main 10",
        3 => "Main Still Picture",
        _ => "HEVC",
    }
}

fn primarios(p: u16) -> String {
    match p {
        1 => "BT.709".into(),
        5 | 6 => "BT.601".into(),
        9 => "BT.2020".into(),
        otro => format!("código {otro}"),
    }
}

fn transferencia(t: u16) -> String {
    match t {
        1 | 6 => "BT.709".into(),
        13 => "sRGB".into(),
        16 => "PQ".into(),
        18 => "HLG".into(),
        otro => format!("código {otro}"),
    }
}

fn matriz(m: u16) -> String {
    match m {
        0 => "RGB".into(),
        1 => "BT.709".into(),
        5 | 6 => "BT.601".into(),
        9 => "BT.2020".into(),
        otro => format!("código {otro}"),
    }
}

/// Cuadros por segundo de una pista de vídeo: muestras entre su duración, con la escala de `mdhd`.
fn fps_de(mdia: &[u8]) -> Option<String> {
    let (escala, _) = mdhd(mdia)?;
    let stbl = hijo(mdia, b"minf").and_then(|m| hijo(m, b"stbl"))?;
    let caja = hijo(stbl, b"stts")?;
    let entradas = u32_at(caja, 4)? as usize;
    let (mut muestras, mut ticks) = (0u64, 0u64);
    for i in 0..entradas {
        let (cuenta, delta) = (u32_at(caja, 8 + 8 * i)? as u64, u32_at(caja, 12 + 8 * i)? as u64);
        muestras += cuenta;
        ticks += cuenta * delta;
    }
    if muestras == 0 || ticks == 0 {
        return None;
    }
    let fps = muestras as f64 * escala as f64 / ticks as f64;
    let texto = format!("{fps:.2}");
    Some(texto.trim_end_matches('0').trim_end_matches('.').to_owned())
}

/// Capítulos de la caja `chpl` (formato Nero): versión y marcas, cuatro bytes, número de capítulos (1 byte) y, por
/// cada uno, su instante en unidades de 100 ns (8 bytes), la longitud del título (1 byte) y el título.
fn capitulos(chpl: &[u8]) -> Vec<(u64, String)> {
    let Some(&n) = chpl.get(8) else { return Vec::new() };
    let mut out = Vec::new();
    let mut pos = 9usize;
    for _ in 0..n {
        let Some(t) = chpl.get(pos..pos + 8) else { break };
        let t = u64::from_be_bytes(t.try_into().unwrap_or([0; 8]));
        let Some(&largo) = chpl.get(pos + 8) else { break };
        let Some(titulo) = chpl.get(pos + 9..pos + 9 + largo as usize) else { break };
        let titulo = String::from_utf8_lossy(titulo).trim().to_owned();
        out.push((t / 10_000, titulo));
        pos += 9 + largo as usize;
    }
    out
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

    /// Pista de vídeo H.264 con su avcC (perfil High, nivel 4.1), colr nclx BT.709 de rango completo y 3000
    /// muestras a 30000/1001 cuadros por segundo; pista de sonido AAC estéreo a 48 kHz.
    fn pistas_tecnicas() -> (Vec<u8>, Vec<u8>) {
        let mut video_cuerpo = vec![0u8; 78];
        video_cuerpo.extend(caja(b"avcC", &[1, 100, 0, 41, 0xFF]));
        let mut colr = b"nclx".to_vec();
        colr.extend([0, 1, 0, 1, 0, 1, 0x80]);
        video_cuerpo.extend(caja(b"colr", &colr));
        let entrada_video = caja(b"avc1", &video_cuerpo);
        let mut stsd_v = vec![0u8; 4];
        stsd_v.extend(1u32.to_be_bytes());
        stsd_v.extend(entrada_video);
        let stts = be32(&[1, 3000, 1001]);
        let mut stbl_v = caja(b"stsd", &stsd_v);
        stbl_v.extend(caja(b"stts", &[&[0u8; 4][..], &stts].concat()));
        let hdlr_v = completa(b"hdlr", &[&[0u8; 4][..], b"vide"].concat());
        let video = caja(b"trak", &caja(b"mdia", &[
            mdhd_v0(30000, b"eng"),
            hdlr_v,
            caja(b"minf", &caja(b"stbl", &stbl_v)),
        ].concat()));

        let mut audio_cuerpo = vec![0u8; 16];
        audio_cuerpo.extend(2u16.to_be_bytes());
        audio_cuerpo.extend([0u8; 6]);
        audio_cuerpo.extend((48000u32 << 16).to_be_bytes());
        let mut stsd_a = vec![0u8; 4];
        stsd_a.extend(1u32.to_be_bytes());
        stsd_a.extend(caja(b"mp4a", &audio_cuerpo));
        let hdlr_a = completa(b"hdlr", &[&[0u8; 4][..], b"soun"].concat());
        let audio = caja(b"trak", &caja(b"mdia", &[
            mdhd_v0(48000, b"eng"),
            hdlr_a,
            caja(b"minf", &caja(b"stbl", &caja(b"stsd", &stsd_a))),
        ].concat()));
        (video, audio)
    }

    #[test]
    fn lee_datos_tecnicos_capitulos_y_camara() {
        let (video, audio) = pistas_tecnicas();
        // chpl (Nero): versión y marcas, 4 bytes, número de capítulos y, por cada uno, instante (100 ns) y título.
        let mut chpl = vec![0u8; 8];
        chpl.push(2);
        chpl.extend(0u64.to_be_bytes());
        chpl.push(5);
        chpl.extend(b"Intro");
        chpl.extend(600_000_000u64.to_be_bytes());
        chpl.push(5);
        chpl.extend(b"Final");
        let ilst = caja(b"ilst", &[
            item(b"\xa9cmt", 1, b"Grabado en la playa"),
            item(b"\xa9xyz", 1, b"-0.2201+078.5123/"),
            item(b"\xa9mak", 1, b"Apple"),
            item(b"\xa9mod", 1, b"iPhone 15"),
        ].concat());
        let udta = caja(b"udta", &[completa(b"meta", &[caja(b"hdlr", &[0u8; 25]), ilst].concat()), caja(b"chpl", &chpl)].concat());
        let ftyp = caja(b"ftyp", b"isom\0\0\0\0isom");
        let moov = caja(b"moov", &[udta, video, audio].concat());
        let m = leer(&mut Cursor::new([ftyp, moov].concat()));

        assert_eq!(m.comentario.as_deref(), Some("Grabado en la playa"));
        assert_eq!(m.ubicacion.as_deref(), Some("-0.2201+078.5123/"));
        assert_eq!(m.camara.as_deref(), Some("Apple iPhone 15"));
        let t = m.tecnico;
        assert_eq!(t.codec_video.as_deref(), Some("H.264 (AVC)"));
        assert_eq!(t.perfil.as_deref(), Some("High, nivel 4.1"));
        assert_eq!(t.color.as_deref(), Some("BT.709 / BT.709 / BT.709 · rango completo"));
        assert_eq!(t.fps.as_deref(), Some("29.97"));
        assert_eq!(t.codec_audio.as_deref(), Some("AAC"));
        assert_eq!(t.canales, Some(2));
        assert_eq!(t.muestreo, Some(48000));
        assert_eq!(t.bitrate_kbps, None, "sin tabla de tamaños no se calcula");
        assert_eq!(t.capitulos, vec![(0, "Intro".to_owned()), (60_000, "Final".to_owned())]);
    }

    #[test]
    fn el_bitrate_sale_de_los_bytes_entre_la_duracion() {
        // mdhd v0: creación, modificación, escala 1000 y duración 2000 (= 2 s); stsz con dos muestras de 1000 bytes.
        let mut mdhd_cuerpo = vec![0u8; 8];
        mdhd_cuerpo.extend(1000u32.to_be_bytes());
        mdhd_cuerpo.extend(2000u32.to_be_bytes());
        mdhd_cuerpo.extend([0u8; 4]);
        let stsz = caja(b"stsz", &[&[0u8; 4][..], &be32(&[0, 2, 1000, 1000])].concat());
        let mdia = [caja(b"mdhd", &[&[0u8; 4][..], &mdhd_cuerpo].concat()),
            caja(b"minf", &caja(b"stbl", &stsz))].concat();
        assert_eq!(duracion_ms(&mdia), Some(2000));
        assert_eq!(bitrate_de(&mdia), Some(8));
    }
}
