//! Reproducción de `.mmpt2` desde disco, por partes: cabecera, tabla y bloque SEEK al abrir; después solo se leen
//! y decodifican los bloques GSBI que suenan. Nunca se carga el archivo entero, así que una hora de música no
//! ocupa la memoria de una hora de PCM.
//!
//! Sin mmap ni `unsafe`. Los datos vienen de fuera: cada desplazamiento y longitud se comprueba contra el tamaño
//! del archivo, y un fallo al decodificar termina la canción (la guardia de `lib::guard`), nunca cierra Stone.
//! Lo que no se puede comprobar por bloque: el CRC de la carga AUDF (leerla entera costaría toda la memoria que
//! se quiere ahorrar). Un bloque dañado suena mal o corta la canción; no provoca pánico.

use std::io::{Read, Seek, SeekFrom};

use mmpt_core::gosbi::{self, Stream, FRAME};
use mmpt_core::meta::head::Head;
use mmpt_core::meta::lyrc::Lyrics;
use mmpt_core::meta::pict::Picture;
use mmpt_core::meta::tags::Tags;
use mmpt_core::meta::seek::SeekTable;
use mmpt_core::v2::{self, Entry, BLOCK_HEADER_LEN};

use crate::player::Pcm;

/// Cabecera del flujo GSBI (ver `mmpt_core::gosbi`).
const GSBI_HEADER_LEN: usize = 20;
/// Tope de la tabla y del bloque SEEK: un archivo con más de esto no es música convertida por Stone.
const MAX_TABLE_BYTES: u64 = 16 * 1024 * 1024;

/// Ficha que el convertidor guarda en HEAD (título, artista, álbum). Vacía si el archivo no la tiene.
#[derive(Debug, Clone, Default, PartialEq, Eq)]
pub struct Metadatos {
    pub title: String,
    pub artist: String,
    pub album: String,
    /// Año de grabación (0 si no se sabe).
    pub year: u16,
}

/// Lo que el `.mmpt2` guarda además de HEAD: etiquetas (TAGS), letra (LYRC) y si trae portada (PICT).
#[derive(Debug, Clone, Default, PartialEq, Eq)]
pub struct FichaExtra {
    pub tags: Vec<(String, String)>,
    /// (inicio en ms, texto) por línea. Todas a 0 ms: letra sin tiempos.
    pub lyrics: Vec<(u32, String)>,
    pub has_cover: bool,
}

/// Tope de lo que se lee de TAGS y LYRC (texto), y de PICT (imagen).
const MAX_TEXT_BLOCK: u64 = 1024 * 1024;
const MAX_PICTURE: u64 = 8 * 1024 * 1024;

/// Etiquetas, letra y si hay portada, leyendo solo la tabla y esos bloques pequeños (nunca el audio).
/// Un bloque dañado se ignora: la canción sigue con lo demás.
pub fn ficha_extra<R: Read + Seek>(mut input: R) -> Result<FichaExtra, String> {
    let (size, entries) = tabla(&mut input)?;
    let mut extra = FichaExtra::default();
    if let Some(e) = entries.iter().copied().find(|e| e.ty == *b"TAGS") {
        if let Ok(bytes) = carga(&mut input, e, size, MAX_TEXT_BLOCK) {
            extra.tags = Tags::decode(&bytes).map(|t| t.entries).unwrap_or_default();
        }
    }
    if let Some(e) = entries.iter().copied().find(|e| e.ty == *b"LYRC") {
        if let Ok(bytes) = carga(&mut input, e, size, MAX_TEXT_BLOCK) {
            if let Ok(l) = Lyrics::decode(&bytes) {
                extra.lyrics = l.lines.into_iter().map(|line| (line.start_ms, line.text)).collect();
            }
        }
    }
    extra.has_cover = entries.iter().any(|e| e.ty == *b"PICT" && e.len > 0 && e.len <= MAX_PICTURE);
    Ok(extra)
}

/// Portada del `.mmpt2` (bloque PICT), o `None` si no tiene o está dañada.
pub fn portada<R: Read + Seek>(mut input: R) -> Result<Option<Picture>, String> {
    let (size, entries) = tabla(&mut input)?;
    let Some(e) = entries.iter().copied().find(|e| e.ty == *b"PICT") else { return Ok(None) };
    Ok(carga(&mut input, e, size, MAX_PICTURE).ok().and_then(|b| Picture::decode(&b).ok()).filter(|p| !p.data.is_empty()))
}

/// Cabecera y tabla de bloques (con sus comprobaciones); devuelve el tamaño del archivo y las entradas.
pub(crate) fn tabla<R: Read + Seek>(input: &mut R) -> Result<(u64, Vec<Entry>), String> {
    let size = input.seek(SeekFrom::End(0)).map_err(|e| e.to_string())?;
    let mut head = [0u8; v2::HEADER_LEN];
    read_exact_at(input, 0, &mut head)?;
    let h = v2::read_header(&head).map_err(|e| format!("no es un .mmpt2 válido: {e:?}"))?;
    if h.count == 0 || h.count > 4096 {
        return Err("número de bloques fuera de rango".into());
    }
    let table_len = h.count as u64 * v2::ENTRY_LEN as u64;
    if h.table_off.checked_add(table_len).is_none_or(|end| end > size) {
        return Err("tabla fuera del archivo".into());
    }
    let mut table = vec![0u8; table_len as usize];
    read_exact_at(input, h.table_off, &mut table)?;
    let entries = v2::read_table(&table, h.count).map_err(|e| format!("tabla: {e:?}"))?;
    Ok((size, entries))
}

/// Carga entera de un bloque pequeño, comprobada contra su CRC.
fn carga<R: Read + Seek>(input: &mut R, e: Entry, size: u64, max: u64) -> Result<Vec<u8>, String> {
    if e.len > max {
        return Err("bloque demasiado grande".into());
    }
    let (start, end) = payload_range(input, e, size, &e.ty)?;
    let mut bytes = vec![0u8; (end - start) as usize];
    read_exact_at(input, start, &mut bytes)?;
    if v2::crc32(&bytes) != e.crc {
        return Err("bloque dañado (CRC)".into());
    }
    Ok(bytes)
}

pub struct Mmpt2Reader<R> {
    input: R,
    stream: Stream,
    meta: Metadatos,
    /// Primer byte de datos GSBI dentro del archivo.
    data_off: u64,
    /// Final de la carga AUDF dentro del archivo.
    data_end: u64,
    /// (muestra de inicio, bit de inicio dentro de los datos): un punto por bloque GSBI.
    points: Vec<(u64, u64)>,
    /// Siguiente bloque a decodificar.
    next: usize,
}

impl<R: Read + Seek> Mmpt2Reader<R> {
    /// Abre el archivo leyendo solo cabecera, tabla, cabecera GSBI y el bloque SEEK.
    pub fn open(mut input: R) -> Result<Self, String> {
        let (size, entries) = tabla(&mut input)?;

        let audio = find(&entries, *b"AUDF")?;
        let seek = find(&entries, *b"SEEK")?;

        // Cabecera GSBI: está al principio de la carga AUDF.
        let audio_payload = payload_range(&mut input, audio, size, b"AUDF")?;
        let mut gsb = [0u8; GSBI_HEADER_LEN];
        read_exact_at(&mut input, audio_payload.0, &mut gsb)?;
        let stream = gosbi::stream_header(&gsb).map_err(|e| format!("GSBI: {e:?}"))?;

        // Tabla de saltos (SEEK): sin ella no hay dónde empezar a decodificar.
        let seek_range = payload_range(&mut input, seek, size, b"SEEK")?;
        let seek_len = seek_range.1 - seek_range.0;
        if seek_len > MAX_TABLE_BYTES {
            return Err("tabla de saltos demasiado grande".into());
        }
        let mut seek_bytes = vec![0u8; seek_len as usize];
        read_exact_at(&mut input, seek_range.0, &mut seek_bytes)?;
        if v2::crc32(&seek_bytes) != seek.crc {
            return Err("tabla de saltos dañada (CRC)".into());
        }
        let points = SeekTable::decode(&seek_bytes).map_err(|e| format!("SEEK: {e:?}"))?.points;

        let data_off = audio_payload.0 + GSBI_HEADER_LEN as u64;
        let data_end = audio_payload.1;
        let data_bits = (data_end - data_off) * 8;
        if points.is_empty() || points[0].0 != 0 {
            return Err("tabla de saltos sin inicio".into());
        }
        if points.iter().any(|&(_, bit)| bit >= data_bits) || points.windows(2).any(|w| w[1].0 <= w[0].0) {
            return Err("tabla de saltos fuera de los datos".into());
        }
        // HEAD es pequeño y opcional: si falta o está dañado, la canción sigue sonando sin ficha.
        let meta = match entries.iter().copied().find(|e| e.ty == *b"HEAD") {
            Some(head) => read_head(&mut input, head, size).unwrap_or_default(),
            None => Metadatos::default(),
        };
        Ok(Self { input, stream, meta, data_off, data_end, points, next: 0 })
    }

    /// Ficha de la canción (título, artista, álbum).
    pub fn meta(&self) -> &Metadatos {
        &self.meta
    }

    /// Canales y tasa de muestreo, tal como los declara el flujo.
    pub fn format(&self) -> (u8, u32) {
        (self.stream.channels, self.stream.sample_rate)
    }

    /// Duración total en milisegundos.
    pub fn duration_ms(&self) -> u64 {
        self.stream.frames * 1000 / self.stream.sample_rate.max(1) as u64
    }

    /// Salta al bloque que contiene `ms`; devuelve el instante real (inicio de ese bloque).
    pub fn seek_ms(&mut self, ms: u64) -> u64 {
        let target = ms.saturating_mul(self.stream.sample_rate as u64) / 1000;
        let idx = match self.points.binary_search_by(|&(s, _)| s.cmp(&target)) {
            Ok(i) => i,
            Err(0) => 0,
            Err(i) => i - 1,
        };
        self.next = idx;
        self.points.get(idx).map_or(self.duration_ms(), |&(s, _)| s * 1000 / self.stream.sample_rate.max(1) as u64)
    }

    /// Siguiente bloque decodificado en 16 bits, o `None` al terminar.
    pub fn next_block(&mut self) -> Result<Option<Vec<i16>>, String> {
        let Some(&(sample, bit)) = self.points.get(self.next) else { return Ok(None) };
        let total = self.stream.frames;
        let frames = (total - sample).min(FRAME as u64) as usize;
        self.next += 1;

        // Bytes que cubre el bloque: desde su primer bit hasta el inicio del siguiente, más un byte de margen.
        let start = self.data_off + bit / 8;
        let end = match self.points.get(self.next) {
            Some(&(_, next_bit)) => (self.data_off + next_bit / 8 + 2).min(self.data_end),
            None => self.data_end,
        };
        if end <= start {
            return Err("bloque vacío".into());
        }
        let mut buf = vec![0u8; (end - start) as usize];
        read_exact_at(&mut self.input, start, &mut buf)?;
        let samples = gosbi::decode_block(&buf, (bit % 8) as u32, &self.stream, frames)
            .map_err(|e| format!("bloque GSBI: {e:?}"))?;
        Ok(Some(to_16(&samples, self.stream.bits)))
    }
}

/// 16 bits tal cual; 24 bits se reducen a 16 (como el resto del reproductor).
fn to_16(samples: &[i32], bits: u8) -> Vec<i16> {
    if bits == 24 {
        samples.iter().map(|&s| (s >> 8) as i16).collect()
    } else {
        samples.iter().map(|&s| s as i16).collect()
    }
}

fn find(entries: &[Entry], ty: [u8; 4]) -> Result<Entry, String> {
    entries
        .iter()
        .copied()
        .find(|e| e.ty == ty)
        .ok_or_else(|| format!("sin bloque {}", String::from_utf8_lossy(&ty)))
}

/// Rango `[inicio, fin)` de la carga de un bloque. Comprueba en el archivo que la cabecera del bloque
/// tiene el mismo tipo y longitud que la tabla, y que la carga cabe.
pub(crate) fn payload_range<R: Read + Seek>(input: &mut R, e: Entry, size: u64, ty: &[u8; 4]) -> Result<(u64, u64), String> {
    let mut hdr = [0u8; BLOCK_HEADER_LEN];
    read_exact_at(input, e.off, &mut hdr)?;
    if hdr[..4] != *ty {
        return Err(format!("bloque {}: el tipo no coincide con la tabla", String::from_utf8_lossy(ty)));
    }
    let mut len = [0u8; 8];
    len.copy_from_slice(&hdr[8..16]);
    if u64::from_le_bytes(len) != e.len {
        return Err(format!("bloque {}: la longitud no coincide con la tabla", String::from_utf8_lossy(ty)));
    }
    let start = e.off.checked_add(BLOCK_HEADER_LEN as u64).ok_or("bloque fuera del archivo")?;
    let end = start.checked_add(e.len).filter(|&end| end <= size).ok_or("bloque fuera del archivo")?;
    Ok((start, end))
}

/// Lee y valida la ficha HEAD (cabe de sobra en 4 KB; si no cuadra, error).
pub(crate) fn read_head<R: Read + Seek>(input: &mut R, e: Entry, size: u64) -> Result<Metadatos, String> {
    if e.len > 4096 {
        return Err("ficha demasiado grande".into());
    }
    let (start, end) = payload_range(input, e, size, b"HEAD")?;
    let mut bytes = vec![0u8; (end - start) as usize];
    read_exact_at(input, start, &mut bytes)?;
    if v2::crc32(&bytes) != e.crc {
        return Err("ficha dañada (CRC)".into());
    }
    let h = Head::decode(&bytes).map_err(|e| format!("HEAD: {e:?}"))?;
    Ok(Metadatos { title: h.title, artist: h.artist, album: h.album, year: h.year })
}

/// Lee exactamente `buf.len()` bytes desde `at`; un archivo más corto es error, no pánico.
pub(crate) fn read_exact_at<R: Read + Seek>(input: &mut R, at: u64, buf: &mut [u8]) -> Result<(), String> {
    input.seek(SeekFrom::Start(at)).map_err(|e| e.to_string())?;
    input.read_exact(buf).map_err(|e| format!("lectura: {e}"))
}

impl<R: Read + Seek + Send> Pcm for Mmpt2Reader<R> {
    fn sample_rate(&self) -> u32 { self.stream.sample_rate }
    fn channels(&self) -> u8 { self.stream.channels }
    fn duration_ms(&self) -> u64 { Mmpt2Reader::duration_ms(self) }
    fn next(&mut self) -> Option<Vec<i16>> { crate::guard(None, || self.next_block().ok().flatten()) }
    fn seek(&mut self, ms: u64) -> u64 { crate::guard(0, || self.seek_ms(ms)) }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::io::Cursor;

    /// WAV de 16 bits hecho a mano, con una etiqueta de título (LIST/INFO).
    pub(crate) fn wav(frames: usize, rate: u32, channels: u16) -> (Vec<u8>, Vec<i16>) {
        let pcm: Vec<i16> = (0..frames)
            .flat_map(|i| {
                let t = i as f32 / rate as f32;
                (0..channels).map(move |c| ((t * (440.0 + 220.0 * c as f32) * std::f32::consts::TAU).sin() * 9000.0) as i16)
            })
            .collect();
        let data: Vec<u8> = pcm.iter().flat_map(|s| s.to_le_bytes()).collect();
        let title = b"INAM\x06\x00\x00\x00Prueba";
        let list_len = 4 + title.len() as u32;
        let mut out = Vec::new();
        out.extend_from_slice(b"RIFF");
        out.extend_from_slice(&(4 + 24 + 8 + data.len() as u32 + 8 + list_len).to_le_bytes());
        out.extend_from_slice(b"WAVEfmt ");
        out.extend_from_slice(&16u32.to_le_bytes());
        out.extend_from_slice(&1u16.to_le_bytes());
        out.extend_from_slice(&channels.to_le_bytes());
        out.extend_from_slice(&rate.to_le_bytes());
        out.extend_from_slice(&(rate * channels as u32 * 2).to_le_bytes());
        out.extend_from_slice(&(channels * 2).to_le_bytes());
        out.extend_from_slice(&16u16.to_le_bytes());
        out.extend_from_slice(b"LIST");
        out.extend_from_slice(&list_len.to_le_bytes());
        out.extend_from_slice(b"INFO");
        out.extend_from_slice(title);
        out.extend_from_slice(b"data");
        out.extend_from_slice(&(data.len() as u32).to_le_bytes());
        out.extend_from_slice(&data);
        (out, pcm)
    }

    /// `.mmpt2` hecho por el convertidor a partir de un WAV de prueba, y las muestras originales.
    fn mmpt2(frames: usize, rate: u32, channels: u16) -> (Vec<u8>, Vec<i16>) {
        let (wav, pcm) = wav(frames, rate, channels);
        (convertidor::a_mmpt2(&wav, "wav", "Prueba").expect("convertir"), pcm)
    }

    fn leer_todo(r: &mut Mmpt2Reader<Cursor<Vec<u8>>>) -> Vec<i16> {
        let mut out = Vec::new();
        while let Ok(Some(bloque)) = r.next_block() {
            out.extend(bloque);
        }
        out
    }

    /// `.mmpt2` con portada, letra y etiquetas (lo que escribe el convertidor desde un MP3 etiquetado).
    fn con_ficha() -> Vec<u8> {
        use convertidor::mmpt::Ficha;
        use mmpt_core::meta::lyrc::{Line, Lyrics};
        let (base, _) = mmpt2(4000, 44100, 2);
        let ficha = Ficha {
            titulo: "After Dark".into(),
            artista: "Mr.Kitty".into(),
            album: "Time".into(),
            anio: 2014,
            etiquetas: vec![("GENRE".into(), "Synthwave".into()), ("FUENTE_LEIDA".into(), "1".into())],
            portada: Some(Picture { role: 0, mime: "image/jpeg".into(), data: vec![0xFF, 0xD8, 0xFF, 9, 9] }),
            letras: Some(Lyrics { lang: *b"und", lines: vec![
                Line { start_ms: 1000, text: "Uno".into(), words: vec![] },
                Line { start_ms: 2500, text: "Dos".into(), words: vec![] },
            ] }),
            ..Ficha::default()
        };
        convertidor::mmpt::reescribe_ficha(&base, &ficha).expect("ficha")
    }

    #[test]
    fn lee_etiquetas_letra_y_portada_sin_tocar_el_audio() {
        let data = con_ficha();
        let r = Mmpt2Reader::open(Cursor::new(data.clone())).unwrap();
        assert_eq!(r.meta().title, "After Dark");
        assert_eq!(r.meta().artist, "Mr.Kitty");
        assert_eq!(r.meta().year, 2014);
        let extra = ficha_extra(Cursor::new(data.clone())).unwrap();
        assert!(extra.has_cover);
        assert!(extra.tags.contains(&("GENRE".to_string(), "Synthwave".to_string())));
        assert_eq!(extra.lyrics, vec![(1000, "Uno".to_string()), (2500, "Dos".to_string())]);
        let p = portada(Cursor::new(data)).unwrap().unwrap();
        assert_eq!(p.mime, "image/jpeg");
        assert_eq!(p.data, vec![0xFF, 0xD8, 0xFF, 9, 9]);
    }

    #[test]
    fn sin_ficha_extra_y_con_bytes_alterados_no_hay_panico() {
        let (sin, _) = mmpt2(2000, 22050, 1);
        let extra = ficha_extra(Cursor::new(sin.clone())).unwrap();
        assert!(!extra.has_cover && extra.lyrics.is_empty());
        assert!(portada(Cursor::new(sin)).unwrap().is_none());
        let data = con_ficha();
        for cut in [0, 10, 31, data.len() / 2, data.len() - 1] {
            let _ = ficha_extra(Cursor::new(data[..cut].to_vec()));
            let _ = portada(Cursor::new(data[..cut].to_vec()));
        }
        let mut alterado = data.clone();
        let n = alterado.len();
        for i in (0..n).step_by(97).chain(n.saturating_sub(400)..n) {
            alterado[i] ^= 0x5A;
            let _ = ficha_extra(Cursor::new(alterado.clone()));
            let _ = portada(Cursor::new(alterado.clone()));
            alterado[i] ^= 0x5A;
        }
    }

    #[test]
    fn lo_que_suena_es_igual_que_el_original_en_estereo() {
        let (bytes, pcm) = mmpt2(FRAME * 2 + 123, 44_100, 2);
        let mut r = Mmpt2Reader::open(Cursor::new(bytes)).unwrap();
        assert_eq!((r.stream.channels, r.stream.sample_rate), (2, 44_100));
        assert_eq!(leer_todo(&mut r), pcm);
    }

    #[test]
    fn mono_y_tres_canales_tambien_son_exactos() {
        for ch in [1u16, 3] {
            let (bytes, pcm) = mmpt2(FRAME + 77, 22_050, ch);
            let mut r = Mmpt2Reader::open(Cursor::new(bytes)).unwrap();
            assert_eq!(leer_todo(&mut r), pcm, "{ch} canales");
        }
    }

    #[test]
    fn saltar_a_un_bloque_empieza_en_sus_muestras() {
        // A 4096 Hz, cada bloque de FRAME (4096) fotogramas dura 1000 ms: el segundo bloque empieza en 1000 ms.
        let (bytes, pcm) = mmpt2(FRAME * 3, 4096, 2);
        let mut r = Mmpt2Reader::open(Cursor::new(bytes)).unwrap();
        assert_eq!(r.seek_ms(1000), 1000);
        let bloque = r.next_block().unwrap().unwrap();
        // Estéreo: un bloque son FRAME fotogramas × 2 muestras; el segundo empieza en la muestra FRAME×2.
        assert_eq!(bloque, pcm[FRAME * 2..FRAME * 4].to_vec());
    }

    #[test]
    fn duracion_y_formato_salen_de_la_cabecera_gsbi() {
        let (bytes, _) = mmpt2(44_100, 44_100, 2);
        let r = Mmpt2Reader::open(Cursor::new(bytes)).unwrap();
        assert_eq!(r.duration_ms(), 1000);
    }

    #[test]
    fn la_ficha_sale_del_bloque_head() {
        let (wav, _) = wav(FRAME, 44_100, 2);
        let bytes = convertidor::a_mmpt2(&wav, "wav", "Canción de prueba").unwrap();
        let r = Mmpt2Reader::open(Cursor::new(bytes)).unwrap();
        assert_eq!(r.meta().title, "Canción de prueba");
        assert_eq!(r.format(), (2, 44_100));
    }

    #[test]
    fn no_es_un_mmpt2_es_error() {
        assert!(Mmpt2Reader::open(Cursor::new(b"RIFF0000WAVEfmt ".to_vec())).is_err());
        assert!(Mmpt2Reader::open(Cursor::new(Vec::new())).is_err());
    }

    #[test]
    fn truncado_es_error_o_suena_menos_nunca_panico() {
        let (bytes, _) = mmpt2(FRAME + 500, 44_100, 2);
        for cut in (0..bytes.len()).step_by(bytes.len() / 53 + 1) {
            if let Ok(mut r) = Mmpt2Reader::open(Cursor::new(bytes[..cut].to_vec())) {
                let _ = leer_todo(&mut r);
            }
        }
    }

    #[test]
    fn bytes_alterados_nunca_hacen_panico() {
        let (bytes, _) = mmpt2(FRAME + 500, 44_100, 2);
        for i in (0..bytes.len()).step_by(bytes.len() / 211 + 1) {
            let mut malo = bytes.clone();
            malo[i] ^= 0x5A;
            if let Ok(mut r) = Mmpt2Reader::open(Cursor::new(malo)) {
                let _ = leer_todo(&mut r);
                let _ = r.seek_ms(10);
            }
        }
    }
}
