//! Imagen de los vídeos corrientes (MP4, M4V, MKV, WebM, MOV, 3GP): Android lee y decodifica cada cuadro y lo deja
//! directamente en la superficie; el motor decide cuándo se ve, según el sonido que se oye (el reloj de [`Engine`]).
//!
//! Un hilo por vídeo, con las mismas órdenes que el de `.mmpt5` ([`crate::video::Video`]).

use std::sync::mpsc::{Receiver, RecvTimeoutError, TryRecvError};
use std::sync::Arc;
use std::time::Duration;

use ndk::media::media_codec::{DequeuedInputBufferResult, DequeuedOutputBufferInfoResult, MediaCodec, MediaCodecDirection, OutputBuffer};
use ndk::media::media_format::MediaFormat;
use ndk::native_window::NativeWindow;

use crate::ajeno::{duracion_ms, Fallo, FIN};
use crate::extractor::{mime, Extractor, Tramo};
use crate::player::Engine;
use crate::video::{Cmd, EARLY_US, LATE_US};

/// Los instantes que van al decodificador se desplazan esto, para que nunca sean negativos.
pub const OFFSET_US: i64 = 10_000_000;

/// Lo que se sabe de la imagen de un vídeo.
pub struct Datos {
    pub mime: String,
    /// Tamaño de las imágenes sin girar, y su giro.
    pub ancho: u32,
    pub alto: u32,
    pub giro: u32,
    pub duracion_ms: u64,
    pub fps: Option<f32>,
}

impl Datos {
    /// Tamaño tal como se ve.
    pub fn derecho(&self) -> (u32, u32) {
        if self.giro % 180 == 90 { (self.alto, self.ancho) } else { (self.ancho, self.alto) }
    }
}

/// Busca la primera pista de imagen: su número, su formato y sus datos.
pub fn pista(lector: &Extractor) -> Option<(usize, MediaFormat, Datos)> {
    let pistas = lector.pistas();
    let larga = pistas.iter().map(duracion_ms).max().unwrap_or(0);
    pistas.into_iter().enumerate().find_map(|(i, mut f)| {
        let mime = mime(&mut f);
        if !mime.starts_with("video/") {
            return None;
        }
        let lado = |k| f.i32(k).and_then(|n| u32::try_from(n).ok()).filter(|&n| n > 0 && n <= 16_384);
        let d = Datos {
            ancho: lado("width")?,
            alto: lado("height")?,
            giro: f.i32("rotation-degrees").unwrap_or(0).rem_euclid(360) as u32,
            duracion_ms: Some(duracion_ms(&f)).filter(|&n| n > 0).unwrap_or(larga),
            fps: f.i32("frame-rate").map(|n| n as f32).or_else(|| f.f32("frame-rate")).filter(|n| *n > 0.0 && *n <= 240.0),
            mime,
        };
        Some((i, f, d))
    })
}

/// Qué vídeo es y si este teléfono puede con él.
pub fn sonda(t: &Tramo) -> Result<Datos, Fallo> {
    let lector = Extractor::abre(t).ok_or(Fallo::NoReconocido)?;
    let (_, _, d) = pista(&lector).ok_or(Fallo::NoReconocido)?;
    if MediaCodec::from_decoder_type(&d.mime).is_none() {
        return Err(Fallo::SinCodec(d.mime));
    }
    Ok(d)
}

pub struct Imagen {
    lector: Extractor,
    formato: MediaFormat,
    mime: String,
    engine: Arc<Engine>,
    id: i64,
    window: Option<NativeWindow>,
    fin_enviado: bool,
    /// Tras un salto: los cuadros anteriores se decodifican pero no se ven.
    target_us: i64,
    /// Mostrar el primer cuadro en cuanto salga (también en pausa), para que no se vea negro.
    need_frame: bool,
}

// SAFETY: se crea en un hilo y se entrega entero al del vídeo, el único que lo usa después.
unsafe impl Send for Imagen {}

impl Imagen {
    pub fn abre(t: &Tramo, engine: Arc<Engine>, id: i64, start_ms: u64) -> Option<Imagen> {
        let lector = Extractor::abre(t)?;
        let (i, formato, datos) = pista(&lector)?;
        lector.elige(i).then_some(())?;
        Some(Imagen { lector, formato, mime: datos.mime, engine, id, window: None, fin_enviado: false,
            target_us: start_ms as i64 * 1000, need_frame: true })
    }

    pub fn run(&mut self, rx: Receiver<Cmd>) {
        let mut codec: Option<MediaCodec> = None;
        loop {
            let cmd = if codec.is_none() {
                match rx.recv_timeout(Duration::from_millis(200)) {
                    Ok(c) => Some(c),
                    Err(RecvTimeoutError::Timeout) => None,
                    Err(RecvTimeoutError::Disconnected) => return,
                }
            } else {
                match rx.try_recv() {
                    Ok(c) => Some(c),
                    Err(TryRecvError::Empty) => None,
                    Err(TryRecvError::Disconnected) => return,
                }
            };
            if let Some(cmd) = cmd {
                if !self.apply(cmd, &mut codec) {
                    return;
                }
                continue;
            }
            let Some(c) = codec.as_ref() else { continue };
            self.feed(c);
            let pending = match c.dequeue_output_buffer(Duration::from_millis(10)) {
                Ok(DequeuedOutputBufferInfoResult::Buffer(b)) => self.present(c, &rx, b),
                Ok(_) => None,
                Err(_) => {
                    codec = None; // se rompió (p. ej. se perdió la superficie): se crea otro con la próxima
                    None
                }
            };
            if let Some(cmd) = pending {
                if !self.apply(cmd, &mut codec) {
                    return;
                }
            }
        }
    }

    /// Aplica una orden; `false` = terminar.
    fn apply(&mut self, cmd: Cmd, codec: &mut Option<MediaCodec>) -> bool {
        match cmd {
            Cmd::Quit => return false,
            Cmd::Surface(window) => {
                *codec = None; // un decodificador por superficie: más simple y fiable que cambiarla en caliente
                self.window = window;
                if self.window.is_some() {
                    let now = self.engine.clock_us(self.id).unwrap_or(self.target_us.max(0));
                    self.restart_at(now);
                    *codec = self.open();
                }
            }
            Cmd::Seek(ms) => {
                self.restart_at(ms as i64 * 1000);
                if codec.as_ref().is_some_and(|c| c.flush().is_err()) {
                    *codec = None;
                    *codec = self.open();
                }
            }
        }
        true
    }

    fn restart_at(&mut self, us: i64) {
        self.target_us = us;
        self.lector.salta(us);
        self.fin_enviado = false;
        self.need_frame = true;
    }

    fn open(&self) -> Option<MediaCodec> {
        let window = self.window.as_ref()?;
        // Un `.mmpt5` anterior pudo fijar otro tamaño en la misma superficie: se vuelve al suyo.
        let _ = window.set_buffers_geometry(0, 0, None);
        let codec = MediaCodec::from_decoder_type(&self.mime)?;
        codec.configure(&self.formato, Some(window), MediaCodecDirection::Decoder).ok()?;
        codec.start().ok()?;
        Some(codec)
    }

    fn feed(&mut self, codec: &MediaCodec) {
        for _ in 0..4 {
            if self.fin_enviado {
                return;
            }
            let Ok(DequeuedInputBufferResult::Buffer(mut input)) = codec.dequeue_input_buffer(Duration::ZERO) else { return };
            match self.lector.paquete(input.buffer_mut()) {
                Some((n, pts)) => { let _ = codec.queue_input_buffer(input, 0, n, (pts + OFFSET_US).max(0) as u64, 0); }
                None => {
                    let _ = codec.queue_input_buffer(input, 0, 0, 0, FIN);
                    self.fin_enviado = true;
                }
            }
        }
    }

    /// Espera al instante del cuadro y lo muestra (o lo descarta si llega tarde). Devuelve una orden que llegó
    /// mientras esperaba.
    fn present(&mut self, codec: &MediaCodec, rx: &Receiver<Cmd>, buffer: OutputBuffer<'_>) -> Option<Cmd> {
        let info = *buffer.info();
        if info.flags() & FIN != 0 && info.size() == 0 {
            let _ = codec.release_output_buffer(buffer, false);
            return None;
        }
        let pts = info.presentation_time_us() - OFFSET_US;
        if pts < self.target_us - 1000 {
            let _ = codec.release_output_buffer(buffer, false); // antes del salto: se decodifica, no se ve
            return None;
        }
        if self.need_frame {
            self.need_frame = false;
            self.target_us = i64::MIN;
            let _ = codec.release_output_buffer(buffer, true);
            return None;
        }
        loop {
            let clock = self.engine.clock_us(self.id);
            if let Some(clock) = clock {
                let ahead = pts - clock;
                if ahead <= EARLY_US {
                    let _ = codec.release_output_buffer(buffer, ahead > -LATE_US);
                    return None;
                }
            }
            let wait = clock.map_or(20_000, |c| (pts - c - EARLY_US / 2).clamp(1_000, 20_000));
            match rx.recv_timeout(Duration::from_micros(wait as u64)) {
                Err(RecvTimeoutError::Timeout) => {}
                other => {
                    let _ = codec.release_output_buffer(buffer, false);
                    return Some(other.unwrap_or(Cmd::Quit));
                }
            }
        }
    }
}
