//! Video del motor (fase 3). Rust lee el MP4 ([`crate::mp4`]), entrega cada fotograma al decodificador de hardware
//! del teléfono (AMediaCodec) y decide cuándo mostrarlo: cuando el sonido que se oye (el reloj de [`Engine`]) llega a
//! su instante. Los fotogramas van directo de la GPU a la superficie (ANativeWindow), sin copiarlos.
//!
//! Un hilo por video. Kotlin manda órdenes (superficie, salto, fin) y nunca espera al decodificador.

use std::fs::File;
use std::sync::mpsc::{channel, Receiver, RecvTimeoutError, Sender, TryRecvError};
use std::sync::Arc;
use std::time::Duration;

use ndk::media::media_codec::{DequeuedInputBufferResult, DequeuedOutputBufferInfoResult, MediaCodec, MediaCodecDirection, OutputBuffer};
use ndk::media::media_format::MediaFormat;
use ndk::native_window::NativeWindow;

use crate::mp4::{Mp4Info, VideoTrack};
use crate::player::Engine;

/// Los instantes que van al decodificador se desplazan esto, para que nunca sean negativos.
const OFFSET_US: i64 = 10_000_000;
/// Un fotograma se muestra si le faltan menos de esto para su instante.
const EARLY_US: i64 = 12_000;
/// Más retrasado que esto se descarta (el video se pone al día con el sonido).
const LATE_US: i64 = 80_000;
const BUFFER_FLAG_END_OF_STREAM: u32 = 4;

enum Cmd {
    Surface(Option<NativeWindow>),
    Seek(u64),
    Quit,
}

/// Un video sonando. Se detiene al soltarlo.
pub struct Video {
    tx: Sender<Cmd>,
    thread: Option<std::thread::JoinHandle<()>>,
}

/// ¿Hay un decodificador en este teléfono para `mime`?
pub fn can_decode(mime: &str) -> bool {
    MediaCodec::from_decoder_type(mime).is_some()
}

impl Video {
    /// Empieza a preparar el video de la canción `id` del motor, desde `start_ms`. Pinta cuando llegue una superficie.
    pub fn start(file: File, info: Mp4Info, engine: Arc<Engine>, id: i64, start_ms: u64) -> Video {
        let (tx, rx) = channel();
        let thread = std::thread::Builder::new()
            .name("stone-motor-video".into())
            .spawn(move || {
                let mut run = Run {
                    file,
                    track: info.video,
                    engine,
                    id,
                    window: None,
                    next: 0,
                    eos_sent: false,
                    target_us: start_ms as i64 * 1000,
                    need_frame: true,
                    scratch: Vec::new(),
                };
                // Un fallo dentro del decodificador apaga el video, nunca Stone (el sonido sigue).
                crate::guard((), || run.run(rx));
            })
            .ok();
        Video { tx, thread }
    }

    /// Superficie donde pintar (`None`: la pantalla se fue; el sonido sigue).
    pub fn set_surface(&self, window: Option<NativeWindow>) {
        let _ = self.tx.send(Cmd::Surface(window));
    }

    pub fn seek(&self, ms: u64) {
        let _ = self.tx.send(Cmd::Seek(ms));
    }
}

impl Drop for Video {
    fn drop(&mut self) {
        let _ = self.tx.send(Cmd::Quit);
        if let Some(t) = self.thread.take() {
            let _ = t.join();
        }
    }
}

struct Run {
    file: File,
    track: VideoTrack,
    engine: Arc<Engine>,
    id: i64,
    window: Option<NativeWindow>,
    /// Siguiente fotograma (orden de decodificación) que entra al decodificador.
    next: usize,
    eos_sent: bool,
    /// Tras un salto: los fotogramas anteriores se decodifican pero no se muestran.
    target_us: i64,
    /// Mostrar el primer fotograma en cuanto salga (también en pausa), para que no se vea negro.
    need_frame: bool,
    scratch: Vec<u8>,
}

impl Run {
    fn run(&mut self, rx: Receiver<Cmd>) {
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
                    // El decodificador se rompió (p. ej. se perdió la superficie): se vuelve a crear con la próxima.
                    codec = None;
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
                if let Some(c) = codec.as_ref() {
                    if c.flush().is_err() {
                        *codec = self.open();
                    }
                }
            }
        }
        true
    }

    fn restart_at(&mut self, us: i64) {
        self.target_us = us;
        self.next = self.track.sync_before(us);
        self.eos_sent = false;
        self.need_frame = true;
    }

    fn open(&self) -> Option<MediaCodec> {
        let window = self.window.as_ref()?;
        let codec = MediaCodec::from_decoder_type(self.track.mime)?;
        let mut format = MediaFormat::new();
        format.set_str("mime", self.track.mime);
        format.set_i32("width", self.track.width as i32);
        format.set_i32("height", self.track.height as i32);
        format.set_i32("rotation-degrees", self.track.rotation as i32);
        let biggest = self.track.samples.iter().map(|s| s.size).max().unwrap_or(0) as i32;
        format.set_i32("max-input-size", biggest + biggest / 8 + 1024);
        for (i, csd) in self.track.csd.iter().enumerate() {
            format.set_buffer(&format!("csd-{i}"), csd);
        }
        codec.configure(&format, Some(window), MediaCodecDirection::Decoder).ok()?;
        codec.start().ok()?;
        Some(codec)
    }

    /// Llena las entradas libres del decodificador con los siguientes fotogramas.
    fn feed(&mut self, codec: &MediaCodec) {
        for _ in 0..4 {
            if self.eos_sent {
                return;
            }
            let Ok(DequeuedInputBufferResult::Buffer(mut input)) = codec.dequeue_input_buffer(Duration::ZERO) else { return };
            let Some(sample) = self.track.samples.get(self.next).copied() else {
                let _ = codec.queue_input_buffer(input, 0, 0, 0, BUFFER_FLAG_END_OF_STREAM);
                self.eos_sent = true;
                return;
            };
            self.next += 1;
            let ok = self.track.read_sample(&mut self.file, &sample, &mut self.scratch).is_ok();
            let room = input.buffer_mut();
            let n = if ok { self.scratch.len().min(room.len()) } else { 0 };
            for (dst, src) in room.iter_mut().zip(&self.scratch[..n]) {
                dst.write(*src);
            }
            let time = (sample.pts_us + OFFSET_US).max(0) as u64;
            let _ = codec.queue_input_buffer(input, 0, n, time, 0);
        }
    }

    /// Espera al instante del fotograma y lo muestra (o lo descarta si llega tarde). Devuelve una orden que llegó
    /// mientras esperaba.
    fn present(&mut self, codec: &MediaCodec, rx: &Receiver<Cmd>, buffer: OutputBuffer<'_>) -> Option<Cmd> {
        let info = *buffer.info();
        if info.flags() & BUFFER_FLAG_END_OF_STREAM != 0 && info.size() == 0 {
            let _ = codec.release_output_buffer(buffer, false);
            return None;
        }
        let pts = info.presentation_time_us() - OFFSET_US;
        if pts < self.target_us - 1000 {
            let _ = codec.release_output_buffer(buffer, false); // antes del salto: se decodifica, no se ve
            return None;
        }
        loop {
            let clock = self.engine.clock_us(self.id);
            if self.need_frame {
                self.need_frame = false;
                self.target_us = i64::MIN;
                let _ = codec.release_output_buffer(buffer, true);
                return None;
            }
            if let Some(clock) = clock {
                let ahead = pts - clock;
                if ahead <= EARLY_US {
                    let _ = codec.release_output_buffer(buffer, ahead > -LATE_US);
                    return None;
                }
            }
            let wait = clock.map_or(20_000, |c| (pts - c - EARLY_US / 2).clamp(1_000, 20_000));
            match rx.recv_timeout(Duration::from_micros(wait as u64)) {
                Ok(cmd) => {
                    let _ = codec.release_output_buffer(buffer, false);
                    return Some(cmd);
                }
                Err(RecvTimeoutError::Timeout) => {}
                Err(RecvTimeoutError::Disconnected) => {
                    let _ = codec.release_output_buffer(buffer, false);
                    return Some(Cmd::Quit);
                }
            }
        }
    }
}
