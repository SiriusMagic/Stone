//! Vídeo del motor: `.mmpt5` con el códec propio GSBV. Rust lee y decodifica cada cuadro ([`crate::mmpt5`]), lo
//! pasa a RGBA y lo pinta en la superficie (ANativeWindow) cuando el sonido que se oye (el reloj de [`Engine`])
//! llega a su instante. Sin decodificadores del teléfono: los vídeos corrientes van por [`crate::video_ajeno`].
//!
//! Un hilo por vídeo. Kotlin manda órdenes (superficie, salto, fin) y nunca espera al decodificador.

use std::fs::File;
use std::sync::mpsc::{channel, Receiver, RecvTimeoutError, Sender, TryRecvError};
use std::sync::Arc;
use std::time::Duration;

use ndk::hardware_buffer_format::HardwareBufferFormat;
use ndk::native_window::NativeWindow;

use crate::mmpt5::{a_rgba, Mmpt5Video};
use crate::player::Engine;
use crate::tramo::Acotado;

/// Un cuadro se muestra si le faltan menos de esto para su instante.
pub(crate) const EARLY_US: i64 = 12_000;
/// Más retrasado que esto se decodifica pero no se pinta (el vídeo se pone al día con el sonido).
pub(crate) const LATE_US: i64 = 80_000;

pub(crate) enum Cmd {
    Surface(Option<NativeWindow>),
    Seek(u64),
    Quit,
}

/// Un vídeo sonando. Se detiene al soltarlo.
pub struct Video {
    tx: Sender<Cmd>,
    thread: Option<std::thread::JoinHandle<()>>,
}

impl Video {
    /// Empieza a preparar el vídeo de la canción `id` del motor, desde `start_ms`. Pinta cuando llegue una superficie.
    pub fn start(video: Mmpt5Video<Acotado<File>>, engine: Arc<Engine>, id: i64, start_ms: u64) -> Video {
        let (tx, rx) = channel();
        let thread = std::thread::Builder::new()
            .name("stone-motor-video".into())
            .spawn(move || {
                let mut run = Run {
                    video,
                    engine,
                    id,
                    window: None,
                    target_us: start_ms as i64 * 1000,
                    need_frame: true,
                    rgba: Vec::new(),
                };
                run.video.salta(run.target_us);
                // Un fallo dentro del decodificador apaga el vídeo, nunca Stone (el sonido sigue).
                crate::guard((), || run.run(rx));
            })
            .ok();
        Video { tx, thread }
    }

    /// Igual, con un vídeo corriente que decodifica Android.
    pub fn start_foreign(mut imagen: crate::video_ajeno::Imagen) -> Video {
        let (tx, rx) = channel();
        let thread = std::thread::Builder::new()
            .name("stone-motor-video".into())
            .spawn(move || crate::guard((), || imagen.run(rx)))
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
    video: Mmpt5Video<Acotado<File>>,
    engine: Arc<Engine>,
    id: i64,
    window: Option<NativeWindow>,
    /// Tras un salto: los cuadros anteriores se decodifican pero no se pintan.
    target_us: i64,
    /// Pintar el primer cuadro en cuanto salga (también en pausa), para que no se vea negro.
    need_frame: bool,
    /// Cuadro en RGBA, compacto (ancho · 4 bytes por línea).
    rgba: Vec<u8>,
}

impl Run {
    fn run(&mut self, rx: Receiver<Cmd>) {
        loop {
            // Sin superficie o sin cuadros por delante: esperar órdenes.
            let idle = self.window.is_none() || self.video.instante_siguiente().is_none();
            let cmd = if idle {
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
                if !self.apply(cmd) {
                    return;
                }
                continue;
            }
            if idle {
                continue;
            }
            if let Some(cmd) = self.next_frame(&rx) {
                if !self.apply(cmd) {
                    return;
                }
            }
        }
    }

    /// Aplica una orden; `false` = terminar.
    fn apply(&mut self, cmd: Cmd) -> bool {
        match cmd {
            Cmd::Quit => return false,
            Cmd::Surface(window) => {
                self.window = window;
                if let Some(w) = self.window.as_ref() {
                    let c = &self.video.cabecera;
                    let _ = w.set_buffers_geometry(c.ancho as i32, c.alto as i32, Some(HardwareBufferFormat::R8G8B8A8_UNORM));
                    let now = self.engine.clock_us(self.id).unwrap_or(self.target_us.max(0));
                    self.restart_at(now);
                }
            }
            Cmd::Seek(ms) => self.restart_at(ms as i64 * 1000),
        }
        true
    }

    fn restart_at(&mut self, us: i64) {
        self.target_us = us;
        self.video.salta(us);
        self.need_frame = true;
    }

    /// Decodifica el siguiente cuadro, espera a su instante y lo pinta (o lo deja si llega tarde). Devuelve una
    /// orden que llegó mientras esperaba.
    fn next_frame(&mut self, rx: &Receiver<Cmd>) -> Option<Cmd> {
        let Some(res) = self.video.siguiente() else { return None };
        let Ok((pts, _)) = res else { return None };
        if pts < self.target_us - 1000 {
            return None; // antes del salto: se decodifica, no se ve
        }
        loop {
            let clock = self.engine.clock_us(self.id);
            if self.need_frame {
                self.need_frame = false;
                self.target_us = i64::MIN;
                self.paint();
                return None;
            }
            if let Some(clock) = clock {
                let ahead = pts - clock;
                if ahead <= EARLY_US {
                    if ahead > -LATE_US {
                        self.paint();
                    }
                    return None;
                }
            }
            let wait = clock.map_or(20_000, |c| (pts - c - EARLY_US / 2).clamp(1_000, 20_000));
            match rx.recv_timeout(Duration::from_micros(wait as u64)) {
                Ok(cmd) => return Some(cmd),
                Err(RecvTimeoutError::Timeout) => {}
                Err(RecvTimeoutError::Disconnected) => return Some(Cmd::Quit),
            }
        }
    }

    /// Pinta el último cuadro decodificado en la superficie.
    fn paint(&mut self) {
        let Some(cuadro) = self.video.ultimo() else { return };
        let (w, h) = (cuadro.ancho, cuadro.alto);
        self.rgba.resize(w * h * 4, 0);
        a_rgba(cuadro, &mut self.rgba, w * 4);
        let Some(window) = self.window.as_ref() else { return };
        let Ok(mut lock) = window.lock(None) else { return };
        if lock.width() < w || lock.height() < h || lock.format() != HardwareBufferFormat::R8G8B8A8_UNORM {
            return; // la superficie aún no tiene el tamaño pedido: se pinta el siguiente
        }
        let paso = lock.stride() * 4;
        let Some(bytes) = lock.bytes() else { return };
        for (y, fila) in self.rgba.chunks_exact(w * 4).enumerate() {
            let Some(destino) = bytes.get_mut(y * paso..y * paso + w * 4) else { return };
            // SAFETY: `destino` tiene exactamente `fila.len()` bytes; escribir en memoria sin iniciar con un puntero
            // crudo es válido, y `MaybeUninit<u8>` tiene la disposición de `u8`.
            unsafe { std::ptr::copy_nonoverlapping(fila.as_ptr(), destino.as_mut_ptr().cast::<u8>(), fila.len()) };
        }
    }
}
