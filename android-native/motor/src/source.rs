//! Lee cualquier archivo de audio que tenga la persona (MP3, AAC/M4A, FLAC, OGG Vorbis, WAV) y lo entrega como
//! PCM de 16 bits intercalado, por trozos, junto con sus etiquetas y su portada. Todo en Rust (symphonia).

use std::io::{Read, Seek};

use symphonia::core::audio::SampleBuffer;
use symphonia::core::codecs::{DecoderOptions, CODEC_TYPE_NULL};
use symphonia::core::errors::Error as SymError;
use symphonia::core::formats::FormatOptions;
use symphonia::core::io::MediaSourceStream;
use symphonia::core::meta::{MetadataOptions, MetadataRevision, StandardTagKey};
use symphonia::core::probe::Hint;

/// Extensiones que Stone convierte.
pub const AUDIO_EXTENSIONS: &[&str] = &["mp3", "m4a", "aac", "flac", "ogg", "oga", "wav"];

/// Etiquetas que se conservan al convertir.
#[derive(Debug, Clone, Default, PartialEq, Eq, serde::Serialize, serde::Deserialize)]
pub struct Tags {
    pub title: String,
    pub artist: String,
    pub album: String,
    pub genre: String,
    pub year: String,
    pub track: u32,
}

/// Lo que se sabe de un archivo al abrirlo.
pub struct Opened {
    pub sample_rate: u32,
    pub channels: u8,
    pub tags: Tags,
    pub cover: Option<Vec<u8>>,
    /// Duración si el archivo la declara (MP3 sin cabecera Xing puede no hacerlo).
    pub duration_ms: Option<u64>,
    reader: Box<dyn symphonia::core::formats::FormatReader>,
    decoder: Box<dyn symphonia::core::codecs::Decoder>,
    track_id: u32,
    buffer: Option<SampleBuffer<i16>>,
}

/// Error al leer un archivo de origen.
#[derive(Debug, PartialEq, Eq)]
pub enum SourceError {
    Unsupported,
    NoAudioTrack,
    Corrupt(String),
    Io(String),
}

impl std::fmt::Display for SourceError {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        match self {
            SourceError::Unsupported => write!(f, "formato no compatible"),
            SourceError::NoAudioTrack => write!(f, "el archivo no tiene audio"),
            SourceError::Corrupt(m) => write!(f, "archivo dañado: {m}"),
            SourceError::Io(m) => write!(f, "no se pudo leer: {m}"),
        }
    }
}

fn map_err(e: SymError) -> SourceError {
    match e {
        SymError::Unsupported(_) => SourceError::Unsupported,
        SymError::IoError(io) => SourceError::Io(io.to_string()),
        other => SourceError::Corrupt(other.to_string()),
    }
}

/// Abre un archivo. `extension` es una pista (sin punto); el contenido manda.
pub fn open<R: Read + Seek + Send + Sync + 'static>(input: R, extension: &str) -> Result<Opened, SourceError> {
    let mut input = input;
    // El tamaño hace falta para MP4/M4A con el índice (`moov`) al final: sin él symphonia no puede saltar hasta allí.
    let len = input.seek(std::io::SeekFrom::End(0)).ok();
    input.seek(std::io::SeekFrom::Start(0)).map_err(|e| SourceError::Io(e.to_string()))?;
    let mss = MediaSourceStream::new(Box::new(SeekableSource(input, len)), Default::default());
    let mut hint = Hint::new();
    if !extension.is_empty() {
        hint.with_extension(&extension.to_ascii_lowercase());
    }
    let mut probed = symphonia::default::get_probe()
        .format(&hint, mss, &FormatOptions::default(), &MetadataOptions::default())
        .map_err(map_err)?;

    let mut tags = Tags::default();
    let mut cover = None;
    if let Some(rev) = probed.metadata.get().as_ref().and_then(|m| m.current()) {
        read_revision(rev, &mut tags, &mut cover);
    }
    let mut reader = probed.format;
    if let Some(rev) = reader.metadata().current() {
        read_revision(rev, &mut tags, &mut cover);
    }

    let track = reader
        .tracks()
        .iter()
        .find(|t| t.codec_params.codec != CODEC_TYPE_NULL)
        .ok_or(SourceError::NoAudioTrack)?;
    let track_id = track.id;
    let params = track.codec_params.clone();
    let decoder = symphonia::default::get_codecs()
        .make(&params, &DecoderOptions::default())
        .map_err(map_err)?;
    let sample_rate = params.sample_rate.unwrap_or(44_100);
    let channels = params.channels.map(|c| c.count()).unwrap_or(2).clamp(1, 8) as u8;
    let duration_ms = params.n_frames.map(|n| n * 1000 / sample_rate.max(1) as u64);
    Ok(Opened { sample_rate, channels, tags, cover, duration_ms, reader, decoder, track_id, buffer: None })
}

impl Opened {
    /// Salta a `ms`; devuelve el instante real al que llegó.
    pub fn seek_ms(&mut self, ms: u64) -> Result<u64, SourceError> {
        use symphonia::core::formats::{SeekMode, SeekTo};
        use symphonia::core::units::Time;
        let time = Time::new(ms / 1000, (ms % 1000) as f64 / 1000.0);
        let to = self
            .reader
            .seek(SeekMode::Accurate, SeekTo::Time { time, track_id: Some(self.track_id) })
            .map_err(map_err)?;
        self.decoder.reset();
        Ok(to.actual_ts * 1000 / self.sample_rate.max(1) as u64)
    }

    /// Siguiente trozo de PCM intercalado (`channels` canales), o `None` al terminar.
    /// Los paquetes dañados se saltan, como haría cualquier reproductor.
    pub fn next_chunk(&mut self) -> Result<Option<&[i16]>, SourceError> {
        loop {
            let packet = match self.reader.next_packet() {
                Ok(p) => p,
                Err(SymError::IoError(e)) if e.kind() == std::io::ErrorKind::UnexpectedEof => return Ok(None),
                Err(SymError::ResetRequired) => return Ok(None),
                Err(e) => return Err(map_err(e)),
            };
            if packet.track_id() != self.track_id {
                continue;
            }
            let decoded = match self.decoder.decode(&packet) {
                Ok(d) => d,
                Err(SymError::DecodeError(_)) => continue,
                Err(e) => return Err(map_err(e)),
            };
            let spec = *decoded.spec();
            let frames = decoded.capacity() as u64;
            let need_new = self.buffer.as_ref().is_none_or(|b| (b.capacity() as u64) < frames * spec.channels.count() as u64);
            if need_new {
                self.buffer = Some(SampleBuffer::<i16>::new(frames, spec));
            }
            let buffer = self.buffer.as_mut().expect("buffer");
            buffer.copy_interleaved_ref(decoded);
            if buffer.samples().is_empty() {
                continue;
            }
            return Ok(Some(self.buffer.as_ref().expect("buffer").samples()));
        }
    }
}

fn read_revision(rev: &MetadataRevision, tags: &mut Tags, cover: &mut Option<Vec<u8>>) {
    for tag in rev.tags() {
        let value = tag.value.to_string().trim().to_string();
        if value.is_empty() {
            continue;
        }
        match tag.std_key {
            Some(StandardTagKey::TrackTitle) if tags.title.is_empty() => tags.title = value,
            Some(StandardTagKey::Artist) if tags.artist.is_empty() => tags.artist = value,
            Some(StandardTagKey::AlbumArtist) if tags.artist.is_empty() => tags.artist = value,
            Some(StandardTagKey::Album) if tags.album.is_empty() => tags.album = value,
            Some(StandardTagKey::Genre) if tags.genre.is_empty() => tags.genre = value,
            Some(StandardTagKey::Date) | Some(StandardTagKey::ReleaseDate) if tags.year.is_empty() => {
                tags.year = value.chars().take(4).collect()
            }
            Some(StandardTagKey::TrackNumber) if tags.track == 0 => {
                tags.track = value.split('/').next().and_then(|n| n.trim().parse().ok()).unwrap_or(0)
            }
            _ => {}
        }
    }
    if cover.is_none() {
        if let Some(v) = rev.visuals().first() {
            if !v.data.is_empty() && v.data.len() <= 8 * 1024 * 1024 {
                *cover = Some(v.data.to_vec());
            }
        }
    }
}

/// Adaptador para que symphonia lea de un archivo (o descriptor de Android) con búsqueda.
struct SeekableSource<R>(R, Option<u64>);

impl<R: Read> Read for SeekableSource<R> {
    fn read(&mut self, buf: &mut [u8]) -> std::io::Result<usize> {
        self.0.read(buf)
    }
}

impl<R: Seek> Seek for SeekableSource<R> {
    fn seek(&mut self, pos: std::io::SeekFrom) -> std::io::Result<u64> {
        self.0.seek(pos)
    }
}

impl<R: Read + Seek + Send + Sync> symphonia::core::io::MediaSource for SeekableSource<R> {
    fn is_seekable(&self) -> bool {
        true
    }
    fn byte_len(&self) -> Option<u64> {
        self.1
    }
}
