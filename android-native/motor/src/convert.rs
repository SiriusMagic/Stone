//! Convierte un archivo de la persona a `.mpt4` (códec del Motor de audio) y lee `.mpt4` de vuelta a PCM.
//!
//! El archivo `.mpt4` es la cabecera de 16 bytes y bloques con prefijo de longitud (ver `motor_audio::mpt4`).
//! Stone escribe bloques de [`BLOCK_FRAMES`] fotogramas para poder saltar a cualquier punto con precisión de ~0,1 s.

use std::io::{Read, Seek, Write};

use motor_audio::{mpt4, Quality};

use crate::source::{self, SourceError, Tags};

/// Fotogramas por bloque (~93 ms a 44,1 kHz).
pub const BLOCK_FRAMES: usize = 4096;

/// Resultado de una conversión: lo que el índice guarda de la canción.
#[derive(Debug, Clone, PartialEq, Eq, serde::Serialize, serde::Deserialize)]
pub struct Converted {
    pub tags: Tags,
    pub sample_rate: u32,
    pub channels: u8,
    pub quality: u8,
    pub frames: u64,
    pub duration_ms: u64,
    pub bytes: u64,
}

/// Por qué falló una conversión.
#[derive(Debug, PartialEq, Eq)]
pub enum ConvertError {
    Source(SourceError),
    Read(String),
    Write(String),
    Cancelled,
    Empty,
}

impl std::fmt::Display for ConvertError {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        match self {
            ConvertError::Source(e) => write!(f, "{e}"),
            ConvertError::Read(m) => write!(f, "no se pudo leer: {m}"),
            ConvertError::Write(m) => write!(f, "no se pudo escribir: {m}"),
            ConvertError::Cancelled => write!(f, "cancelado"),
            ConvertError::Empty => write!(f, "el archivo no tiene sonido"),
        }
    }
}

/// Calidad desde su número (0 Cine, 1 Equilibrada, 2 Eco); por defecto Cine (sin pérdida).
pub fn quality(id: u8) -> Quality {
    mpt4::quality_from_id(id).unwrap_or(Quality::Cinema)
}

/// Convierte `input` a `.mpt4` en `output`. `progress(ms_convertidos)` devuelve `false` para cancelar.
/// La portada (si hay) se entrega aparte por `cover`, para guardarla junto al archivo.
pub fn convert<R, W, P>(
    input: R,
    extension: &str,
    output: &mut W,
    quality_id: u8,
    cover: &mut Option<Vec<u8>>,
    mut progress: P,
) -> Result<Converted, ConvertError>
where
    R: Read + Seek + Send + Sync + 'static,
    W: Write,
    P: FnMut(u64) -> bool,
{
    let q = quality(quality_id);
    let mut src = source::open(input, extension).map_err(ConvertError::Source)?;
    let channels = src.channels;
    let sample_rate = src.sample_rate;
    *cover = src.cover.take();

    let header = mpt4::write_header(sample_rate, channels, q);
    let mut bytes = header.len() as u64;
    output.write_all(&header).map_err(|e| ConvertError::Write(e.to_string()))?;

    let block_len = BLOCK_FRAMES * channels as usize;
    let mut pending: Vec<i16> = Vec::with_capacity(block_len * 2);
    let mut frames = 0u64;
    let write_block = |pcm: &[i16], output: &mut W| -> Result<u64, ConvertError> {
        let payload = mpt4::encode_block(pcm, channels, q);
        output.write_all(&(payload.len() as u32).to_le_bytes()).map_err(|e| ConvertError::Write(e.to_string()))?;
        output.write_all(&payload).map_err(|e| ConvertError::Write(e.to_string()))?;
        Ok(4 + payload.len() as u64)
    };

    while let Some(chunk) = src.next_chunk().map_err(ConvertError::Source)? {
        pending.extend_from_slice(chunk);
        let mut start = 0;
        while pending.len() - start >= block_len {
            bytes += write_block(&pending[start..start + block_len], output)?;
            start += block_len;
            frames += BLOCK_FRAMES as u64;
            if !progress(frames * 1000 / sample_rate.max(1) as u64) {
                return Err(ConvertError::Cancelled);
            }
        }
        pending.drain(..start);
    }
    if !pending.is_empty() {
        let tail = pending.len() - pending.len() % channels as usize;
        if tail > 0 {
            bytes += write_block(&pending[..tail], output)?;
            frames += (tail / channels as usize) as u64;
        }
    }
    if frames == 0 {
        return Err(ConvertError::Empty);
    }
    output.flush().map_err(|e| ConvertError::Write(e.to_string()))?;
    progress(frames * 1000 / sample_rate.max(1) as u64);
    Ok(Converted {
        tags: src.tags.clone(),
        sample_rate,
        channels: mpt4::stored_channels(channels, q),
        quality: quality_id.min(2),
        frames,
        duration_ms: frames * 1000 / sample_rate.max(1) as u64,
        bytes,
    })
}

/// Resultado de bajar la calidad de un `.mpt4`.
#[derive(Debug, Clone, Copy, PartialEq, Eq, serde::Serialize)]
pub struct Recompressed {
    pub quality: u8,
    pub channels: u8,
    pub bytes: u64,
}

/// Vuelve a codificar un `.mpt4` (guardado en Cine, sin pérdida) en otra calidad, bloque a bloque.
/// Así la primera conversión siempre guarda lo mejor posible y el motor comprime después.
/// `progress(ms_hechos)` devuelve `false` para cancelar.
pub fn recompress<R, W, P>(input: R, output: &mut W, quality_id: u8, mut progress: P) -> Result<Recompressed, ConvertError>
where
    R: Read + Seek,
    W: Write,
    P: FnMut(u64) -> bool,
{
    let q = quality(quality_id);
    let mut reader = Mpt4Reader::open(input).map_err(ConvertError::Read)?;
    let (rate, channels) = (reader.header.sample_rate, reader.header.channels);
    let header = mpt4::write_header(rate, channels, q);
    let mut bytes = header.len() as u64;
    output.write_all(&header).map_err(|e| ConvertError::Write(e.to_string()))?;
    let mut frames = 0u64;
    while let Some(pcm) = reader.next_block().map_err(ConvertError::Read)? {
        let payload = mpt4::encode_block(&pcm, channels, q);
        output.write_all(&(payload.len() as u32).to_le_bytes()).map_err(|e| ConvertError::Write(e.to_string()))?;
        output.write_all(&payload).map_err(|e| ConvertError::Write(e.to_string()))?;
        bytes += 4 + payload.len() as u64;
        frames += (pcm.len() / channels.max(1) as usize) as u64;
        if !progress(frames * 1000 / rate.max(1) as u64) {
            return Err(ConvertError::Cancelled);
        }
    }
    if frames == 0 {
        return Err(ConvertError::Empty);
    }
    output.flush().map_err(|e| ConvertError::Write(e.to_string()))?;
    Ok(Recompressed { quality: quality_id.min(2), channels: mpt4::stored_channels(channels, q), bytes })
}

/// Lector de `.mpt4`: entrega PCM intercalado bloque a bloque y sabe saltar a un instante.
pub struct Mpt4Reader<R: Read + Seek> {
    input: R,
    pub header: mpt4::Mpt4Header,
    /// Desplazamiento de cada bloque en el archivo y su primer fotograma.
    blocks: Vec<(u64, u64)>,
    next: usize,
    pub total_frames: u64,
}

impl<R: Read + Seek> Mpt4Reader<R> {
    /// Abre y recorre el archivo una vez (solo cabeceras de bloque) para poder saltar.
    pub fn open(mut input: R) -> Result<Self, String> {
        let mut head = [0u8; mpt4::HEADER_LEN];
        input.read_exact(&mut head).map_err(|e| e.to_string())?;
        let header = mpt4::read_header(&head).ok_or("no es un archivo MPT4")?;
        let mut blocks = Vec::new();
        let mut offset = mpt4::HEADER_LEN as u64;
        let mut frame = 0u64;
        loop {
            let mut len = [0u8; 4];
            match input.read_exact(&mut len) {
                Ok(()) => {}
                Err(e) if e.kind() == std::io::ErrorKind::UnexpectedEof => break,
                Err(e) => return Err(e.to_string()),
            }
            let len = u32::from_le_bytes(len) as u64;
            // Cada canal lleva su número de muestras en los bytes 4..8 de su flujo: basta leer el primero.
            let mut probe = [0u8; 12];
            input.read_exact(&mut probe).map_err(|e| e.to_string())?;
            let samples = u32::from_le_bytes([probe[8], probe[9], probe[10], probe[11]]) as u64;
            blocks.push((offset, frame));
            frame += samples;
            offset += 4 + len;
            input.seek(std::io::SeekFrom::Start(offset)).map_err(|e| e.to_string())?;
        }
        input.seek(std::io::SeekFrom::Start(mpt4::HEADER_LEN as u64)).map_err(|e| e.to_string())?;
        Ok(Self { input, header, blocks, next: 0, total_frames: frame })
    }

    /// Duración en milisegundos.
    pub fn duration_ms(&self) -> u64 {
        self.total_frames * 1000 / self.header.sample_rate.max(1) as u64
    }

    /// Salta al bloque que contiene `ms`; devuelve el instante real (inicio de ese bloque).
    pub fn seek_ms(&mut self, ms: u64) -> u64 {
        let target = ms * self.header.sample_rate as u64 / 1000;
        let idx = match self.blocks.binary_search_by(|(_, f)| f.cmp(&target)) {
            Ok(i) => i,
            Err(0) => 0,
            Err(i) => i - 1,
        };
        self.next = idx;
        self.blocks.get(idx).map_or(self.duration_ms(), |(_, f)| f * 1000 / self.header.sample_rate.max(1) as u64)
    }

    /// Siguiente bloque decodificado, o `None` al terminar.
    pub fn next_block(&mut self) -> Result<Option<Vec<i16>>, String> {
        let Some(&(offset, _)) = self.blocks.get(self.next) else { return Ok(None) };
        self.next += 1;
        self.input.seek(std::io::SeekFrom::Start(offset)).map_err(|e| e.to_string())?;
        let mut len = [0u8; 4];
        self.input.read_exact(&mut len).map_err(|e| e.to_string())?;
        let mut payload = vec![0u8; u32::from_le_bytes(len) as usize];
        self.input.read_exact(&mut payload).map_err(|e| e.to_string())?;
        Ok(Some(mpt4::decode_block(&payload, self.header.channels)))
    }
}

#[cfg(test)]
pub(crate) mod tests {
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

    fn convert_wav(frames: usize, quality_id: u8) -> (Converted, Vec<u8>, Vec<i16>) {
        let (file, pcm) = wav(frames, 44_100, 2);
        let mut out = Vec::new();
        let mut cover = None;
        let info = convert(Cursor::new(file), "wav", &mut out, quality_id, &mut cover, |_| true).unwrap();
        (info, out, pcm)
    }

    #[test]
    fn cinema_conversion_is_lossless_and_keeps_tags() {
        let (info, out, pcm) = convert_wav(44_100 + 123, 0);
        assert_eq!(info.frames, 44_223);
        assert_eq!(info.duration_ms, 1002);
        assert_eq!(info.tags.title, "Prueba");
        assert_eq!(info.bytes, out.len() as u64);
        let mut reader = Mpt4Reader::open(Cursor::new(out)).unwrap();
        assert_eq!(reader.total_frames, 44_223);
        let mut back = Vec::new();
        while let Some(block) = reader.next_block().unwrap() {
            back.extend(block);
        }
        assert_eq!(back, pcm);
    }

    #[test]
    fn eco_conversion_is_mono() {
        let (info, out, _) = convert_wav(10_000, 2);
        assert_eq!(info.channels, 1);
        assert_eq!(Mpt4Reader::open(Cursor::new(out)).unwrap().header.channels, 1);
    }

    #[test]
    fn seek_lands_on_block_start() {
        let (_, out, pcm) = convert_wav(44_100 * 2, 0);
        let mut reader = Mpt4Reader::open(Cursor::new(out)).unwrap();
        let at = reader.seek_ms(1000);
        // 1 s = fotograma 44 100, dentro del bloque 10 (empieza en 40 960 = 928 ms).
        assert_eq!(at, 40_960 * 1000 / 44_100);
        let first = reader.next_block().unwrap().unwrap();
        let start = 40_960 * 2;
        assert_eq!(&first[..8], &pcm[start..start + 8]);
        let end = reader.seek_ms(999_999);
        assert!(end < reader.duration_ms() && reader.duration_ms() - end < 100);
        assert!(reader.next_block().unwrap().is_some());
        assert!(reader.next_block().unwrap().is_none());
    }

    #[test]
    fn cancel_stops_conversion() {
        let (file, _) = wav(44_100, 44_100, 2);
        let mut cover = None;
        let r = convert(Cursor::new(file), "wav", &mut Vec::new(), 0, &mut cover, |_| false);
        assert_eq!(r, Err(ConvertError::Cancelled));
    }

    #[test]
    fn recompress_lowers_quality_and_keeps_length() {
        let (cinema, file, _) = convert_wav(20_000, 0);
        let mut out = Vec::new();
        let mut last = 0;
        let r = recompress(Cursor::new(file.clone()), &mut out, 2, |ms| { last = ms; true }).unwrap();
        assert_eq!(r, Recompressed { quality: 2, channels: 1, bytes: out.len() as u64 });
        assert!(r.bytes < cinema.bytes);
        assert_eq!(last, cinema.duration_ms);
        let reader = Mpt4Reader::open(Cursor::new(out)).unwrap();
        assert_eq!(reader.header.quality, quality(2));
        assert_eq!(reader.total_frames, cinema.frames);
        assert!(recompress(Cursor::new(file), &mut Vec::new(), 1, |_| false) == Err(ConvertError::Cancelled));
        assert!(matches!(recompress(Cursor::new(b"nada".to_vec()), &mut Vec::new(), 1, |_| true), Err(ConvertError::Read(_))));
    }

    #[test]
    fn garbage_is_rejected() {
        let mut cover = None;
        let r = convert(Cursor::new(b"esto no es audio".to_vec()), "mp3", &mut Vec::new(), 0, &mut cover, |_| true);
        assert!(matches!(r, Err(ConvertError::Source(_))), "{r:?}");
        assert!(Mpt4Reader::open(Cursor::new(b"NOPE".to_vec())).is_err());
    }
}
