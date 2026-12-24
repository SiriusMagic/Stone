//! Sonido de los formatos corrientes con el decodificador que ya trae Android (`AMediaExtractor` + `AMediaCodec`), como
//! una fuente más del motor ([`Pcm`]): ecualizador, velocidad, fundidos y cola sin cortes funcionan igual que con
//! `.mmpt2`. Aquí solo se mueven paquetes; la parte pura (formatos, remuestreo, recortes, saltos) está en
//! [`crate::sonido`].

use std::time::{Duration, Instant};

use mmpt_core::gosbi;
use ndk::media::media_codec::{DequeuedInputBufferResult, DequeuedOutputBufferInfoResult, MediaCodec, MediaCodecDirection};
use ndk::media::media_format::MediaFormat;

use crate::extractor::{mime, Extractor, Tramo};
use crate::player::Pcm;
use crate::sonido::{Formato, Montaje, Muestra, Silencio};

pub const FIN: u32 = 4; // AMEDIACODEC_BUFFER_FLAG_END_OF_STREAM
/// Se entra un poco antes del punto pedido: MP3, AAC y Opus necesitan los paquetes anteriores para sonar bien.
/// Un MP3 de poco caudal guarda sonido hasta nueve cuadros antes (235 ms).
const ARRANQUE_US: i64 = 250_000;
/// Sin noticias del decodificador durante este tiempo: se da por roto. Al abrir y al convertir se espera más: un teléfono
/// ocupado tarda, y rendirse antes dejaría un vídeo mudo o una copia cortada.
const ATASCO: Duration = Duration::from_secs(4);
const ATASCO_ABRIR: Duration = Duration::from_secs(15);
const ATASCO_CONVERTIR: Duration = Duration::from_secs(60);
/// Tope de muestras de una conversión (unos 45 minutos de estéreo a 44,1 kHz): todo pasa por la memoria.
const MAX_MUESTRAS: usize = 240_000_000;

/// Por qué no se puede. Kotlin lo traduce al idioma de la app.
#[derive(Debug, Clone, PartialEq, Eq)]
pub enum Fallo {
    /// Este teléfono no trae decodificador para eso.
    SinCodec(String),
    Danado,
    /// Ni sonido ni vídeo que Android reconozca.
    NoReconocido,
    MuyLargo,
}

impl Fallo {
    pub fn codigo(&self) -> String {
        match self {
            Fallo::SinCodec(m) => format!("codec:{m}"),
            Fallo::Danado => "damaged".into(),
            Fallo::NoReconocido => "unknown".into(),
            Fallo::MuyLargo => "toolong".into(),
        }
    }
}

struct Trozo {
    pts: i64,
    datos: Vec<u8>,
    formato: Formato,
}

/// Una pista de sonido decodificándose.
struct Decodificador {
    lector: Extractor,
    /// `None`: la pista ya es PCM (WAV) y no hace falta decodificar.
    codec: Option<MediaCodec>,
    pista: MediaFormat,
    mime: String,
    formato: Formato,
    entrada_fin: bool,
    fin: bool,
    reintentos: u8,
    atasco: Duration,
    /// Se rindió antes del final: lo entregado está incompleto.
    roto: bool,
    /// Lo que se suma a los tiempos que van al decodificador, que no admite negativos (un M4A puede empezar en −23 ms).
    /// El primer paquete debe seguir en cero: ahí el decodificador de Opus descarta el arranque, no 80 ms de música.
    adelanto: i64,
    /// Tamaño del búfer para PCM sin decodificar.
    crudo: usize,
}

// SAFETY: los objetos de Android que hay dentro admiten usarse desde otro hilo si no es a la vez; el motor los usa
// siempre con el candado de sus decodificadores.
unsafe impl Send for Decodificador {}

fn formato_de(f: &MediaFormat) -> Option<Formato> {
    Some(Formato {
        muestra: Muestra::de_android(f.i32("pcm-encoding"))?,
        frecuencia: f.i32("sample-rate").and_then(|n| u32::try_from(n).ok()).filter(|n| (4000..=768_000).contains(n))?,
        canales: f.i32("channel-count").and_then(|n| u16::try_from(n).ok()).filter(|n| (1..=24).contains(n))?,
    })
}

fn arranca(pista: &MediaFormat, mime: &str) -> Result<MediaCodec, Fallo> {
    let sin = || Fallo::SinCodec(mime.to_owned());
    let codec = MediaCodec::from_decoder_type(mime).ok_or_else(sin)?;
    codec.configure(pista, None, MediaCodecDirection::Decoder).map_err(|_| sin())?;
    codec.start().map_err(|_| sin())?;
    Ok(codec)
}

impl Decodificador {
    /// Abre la primera pista de sonido que este teléfono sabe leer. `flotante`: pide toda la resolución (convertir).
    fn abre(t: &Tramo, flotante: bool) -> Result<(Decodificador, u32, u32, u64), Fallo> {
        let lector = Extractor::abre(t).ok_or(Fallo::NoReconocido)?;
        let mut fallo = Fallo::NoReconocido;
        for (i, mut pista) in lector.pistas().into_iter().enumerate() {
            let mime = mime(&mut pista);
            if !mime.starts_with("audio/") {
                continue;
            }
            let duracion = duracion_ms(&pista);
            // El silencio que añade el codificador lo quita el motor, igual en todas las versiones de Android.
            let recorte = |k: &str| pista.i32(k).and_then(|n| u32::try_from(n).ok()).unwrap_or(0);
            let (retardo, relleno) = (recorte("encoder-delay"), recorte("encoder-padding"));
            pista.set_i32("encoder-delay", 0);
            pista.set_i32("encoder-padding", 0);
            let crudo = mime == "audio/raw";
            let (codec, formato) = if crudo {
                let Some(f) = formato_de(&pista) else { fallo = Fallo::SinCodec(mime); continue };
                (None, f)
            } else {
                pista.set_i32("pcm-encoding", if flotante { 4 } else { 2 });
                match arranca(&pista, &mime) {
                    Ok(c) => (Some(c), Formato { muestra: Muestra::I16, frecuencia: 44_100, canales: 2 }),
                    Err(e) => { fallo = e; continue }
                }
            };
            if !lector.elige(i) {
                fallo = Fallo::Danado;
                continue;
            }
            let tope = pista.i32("max-input-size").and_then(|n| usize::try_from(n).ok()).unwrap_or(0).clamp(1 << 16, 1 << 22);
            let d = Decodificador { lector, codec, pista, mime, formato, entrada_fin: false, fin: false, reintentos: 3,
                atasco: ATASCO_ABRIR, roto: false, adelanto: 0, crudo: tope };
            return Ok((d, retardo, relleno, duracion));
        }
        Err(fallo)
    }

    /// Siguiente trozo decodificado, o `None` al terminar (o si el decodificador ya no responde).
    fn siguiente(&mut self) -> Option<Trozo> {
        if self.fin {
            return None;
        }
        if self.codec.is_none() {
            let mut datos: Vec<u8> = Vec::with_capacity(self.crudo);
            loop {
                let Some((n, pts)) = self.lector.paquete(datos.spare_capacity_mut()) else { self.fin = true; return None };
                if n > 0 {
                    // SAFETY: Android acaba de escribir `n` bytes al principio de la capacidad libre.
                    unsafe { datos.set_len(n) };
                    return Some(Trozo { pts, datos, formato: self.formato });
                }
            }
        }
        let inicio = Instant::now();
        while inicio.elapsed() < self.atasco {
            match self.paso() {
                Ok(Some(t)) => return Some(t),
                Ok(None) if self.fin => return None,
                Ok(None) => {}
                Err(()) => {
                    // Un paquete dañado puede tumbar el decodificador: se abre otro y se sigue por donde iba el lector.
                    self.codec = None;
                    if self.reintentos == 0 || self.entrada_fin {
                        break;
                    }
                    self.reintentos -= 1;
                    match arranca(&self.pista, &self.mime) {
                        Ok(c) => self.codec = Some(c),
                        Err(_) => break,
                    }
                }
            }
        }
        self.fin = true;
        self.roto = true;
        None
    }

    fn paso(&mut self) -> Result<Option<Trozo>, ()> {
        let codec = self.codec.as_ref().ok_or(())?;
        while !self.entrada_fin {
            let Ok(DequeuedInputBufferResult::Buffer(mut entrada)) = codec.dequeue_input_buffer(Duration::ZERO) else { break };
            match self.lector.paquete(entrada.buffer_mut()) {
                Some((n, pts)) => {
                    self.adelanto = self.adelanto.max(pts.saturating_neg());
                    codec.queue_input_buffer(entrada, 0, n, (pts + self.adelanto) as u64, 0).map_err(|_| ())?
                }
                None => {
                    self.entrada_fin = true;
                    codec.queue_input_buffer(entrada, 0, 0, 0, FIN).map_err(|_| ())?;
                }
            }
        }
        match codec.dequeue_output_buffer(Duration::from_millis(10)).map_err(|_| ())? {
            DequeuedOutputBufferInfoResult::Buffer(b) => {
                let info = *b.info();
                let desde = info.offset().max(0) as usize;
                let datos = if info.size() > 0 {
                    b.buffer().get(desde..desde + info.size() as usize).unwrap_or_default().to_vec()
                } else {
                    Vec::new()
                };
                let _ = codec.release_output_buffer(b, false);
                self.fin = info.flags() & FIN != 0;
                let t = Trozo { pts: info.presentation_time_us() - self.adelanto, datos, formato: self.formato };
                Ok((!t.datos.is_empty()).then_some(t))
            }
            DequeuedOutputBufferInfoResult::OutputFormatChanged => {
                // Puede cambiar a mitad (y siempre llega antes del primer trozo).
                self.formato = formato_de(&codec.output_format()).ok_or(())?;
                Ok(None)
            }
            _ => Ok(None),
        }
    }

    /// Por qué no salió ni un trozo: se rindió, o la pista está vacía.
    fn sin_nada(&self) -> Fallo {
        if self.roto { Fallo::Danado } else { Fallo::NoReconocido }
    }

    fn salta(&mut self, us: i64) {
        self.lector.salta(us - ARRANQUE_US);
        self.entrada_fin = false;
        self.fin = false;
        if !self.mime.eq("audio/raw") && self.codec.as_ref().is_none_or(|c| c.flush().is_err()) {
            self.codec = arranca(&self.pista, &self.mime).ok();
            self.fin = self.codec.is_none();
        }
    }
}

pub fn duracion_ms(f: &MediaFormat) -> u64 {
    f.i64("durationUs").map_or(0, |us| us.max(0) as u64 / 1000)
}

/// Una canción ajena sonando.
struct Ajeno {
    dec: Decodificador,
    montaje: Montaje<i16>,
    formato: (u32, u8),
    duracion: u64,
    /// Primer trozo, decodificado al abrir para conocer el formato de verdad.
    listo: Option<Trozo>,
    acabado: bool,
}

/// Abre un archivo ajeno. Un vídeo sin sonido (o con uno que este teléfono no lee) entra como silencio de su largo.
pub fn abre(t: &Tramo) -> Result<Box<dyn Pcm>, Fallo> {
    match abre_sonido(t) {
        Ok(a) => Ok(Box::new(a)),
        Err(fallo) => match crate::video_ajeno::sonda(t) {
            Ok(v) if v.duracion_ms > 0 => Ok(Box::new(Silencio::new(v.duracion_ms))),
            _ => Err(fallo),
        },
    }
}

/// ¿Trae un sonido que este teléfono lee?
pub fn suena(t: &Tramo) -> bool {
    Decodificador::abre(t, false).is_ok()
}

fn abre_sonido(t: &Tramo) -> Result<Ajeno, Fallo> {
    let (mut dec, retardo, relleno, duracion) = Decodificador::abre(t, false)?;
    let Some(primero) = dec.siguiente() else { return Err(dec.sin_nada()) };
    dec.atasco = ATASCO;
    let formato = (primero.formato.frecuencia, primero.formato.canales.min(2) as u8);
    let sobra = (retardo + relleno) as u64 * 1000 / formato.0.max(1) as u64;
    let mut montaje = Montaje::new(formato.0, formato.1, retardo, relleno);
    montaje.empieza_en(primero.pts);
    Ok(Ajeno {
        dec,
        montaje,
        formato,
        duracion: duracion.saturating_sub(sobra),
        listo: Some(primero),
        acabado: false,
    })
}

impl Pcm for Ajeno {
    fn sample_rate(&self) -> u32 { self.formato.0 }
    fn channels(&self) -> u8 { self.formato.1 }
    fn duration_ms(&self) -> u64 { self.duracion }
    /// Un fallo dentro del decodificador acaba la canción, nunca el hilo del motor.
    fn next(&mut self) -> Option<Vec<i16>> {
        crate::guard(None, || self.sigue())
    }
    fn seek(&mut self, ms: u64) -> u64 {
        let ms = if self.duracion > 0 { ms.min(self.duracion) } else { ms };
        self.listo = None;
        self.acabado = false;
        let en_archivo = self.montaje.salta(ms as i64 * 1000);
        crate::guard((), || self.dec.salta(en_archivo));
        ms
    }
}

impl Ajeno {
    fn sigue(&mut self) -> Option<Vec<i16>> {
        let mut out = Vec::new();
        while out.is_empty() {
            if self.acabado {
                return None;
            }
            match self.listo.take().or_else(|| self.dec.siguiente()) {
                Some(t) => self.montaje.trozo(t.pts, &t.datos, t.formato, &mut out),
                None => {
                    self.acabado = true;
                    self.montaje.fin(&mut out);
                }
            }
        }
        Some(out)
    }
}

/// Todo el sonido, para convertirlo. `bits` son los del original sin pérdida, si se conocen: 16 o menos salen exactos;
/// lo demás se pide en coma flotante y se guarda a 24 (o a 16 si este Android no da más).
pub fn decodifica_todo(t: &Tramo, bits: Option<u8>) -> Result<gosbi::Pcm, Fallo> {
    let (mut dec, retardo, relleno, _) = Decodificador::abre(t, bits.is_none_or(|b| b > 16))?;
    dec.atasco = ATASCO_CONVERTIR;
    let Some(primero) = dec.siguiente() else { return Err(dec.sin_nada()) };
    let profundo = primero.formato.muestra != Muestra::I16 && primero.formato.muestra != Muestra::U8;
    let (frecuencia, canales) = (primero.formato.frecuencia, primero.formato.canales.min(2) as u8);
    let mut montaje: Montaje<i32> = Montaje::new(frecuencia, canales, retardo, relleno);
    let mut samples = Vec::new();
    let mut trozo = Some(primero);
    while let Some(t) = trozo {
        montaje.trozo(t.pts, &t.datos, t.formato, &mut samples);
        if samples.len() > MAX_MUESTRAS {
            return Err(Fallo::MuyLargo);
        }
        trozo = dec.siguiente();
    }
    if dec.roto {
        return Err(Fallo::Danado); // mejor ninguna copia que una cortada que parece buena
    }
    montaje.fin(&mut samples);
    if samples.is_empty() {
        return Err(Fallo::NoReconocido);
    }
    if !profundo {
        samples.iter_mut().for_each(|s| *s >>= 8);
    }
    Ok(gosbi::Pcm { sample_rate: frecuencia, channels: canales, bits: if profundo { 24 } else { 16 }, samples })
}
