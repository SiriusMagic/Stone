//! Salida de sonido nativa de Android (AAudio). El hilo de AAudio pide sonido y [`Engine::render`] lo entrega
//! sin esperar nunca. Si el dispositivo de salida cambia (auriculares, Bluetooth), AAudio cierra el flujo:
//! se marca como perdido y se vuelve a abrir en la siguiente orden.

use std::sync::atomic::{AtomicBool, AtomicI64, Ordering};
use std::sync::Arc;

use ndk::audio::{
    AudioCallbackResult, AudioDirection, AudioFormat, AudioPerformanceMode, AudioSharingMode, AudioStream,
    AudioStreamBuilder,
};

use crate::pegado::HoraDeSalida;
use crate::player::Engine;

/// Lo que comparten las órdenes y el hilo de AAudio.
#[derive(Default)]
struct Comun {
    /// AAudio cerró el flujo.
    lost: AtomicBool,
    /// «Escuchar juntos»: el motor necesita saber a qué hora sale cada trozo. Apagado, no se pregunta nada a Android.
    juntos: AtomicBool,
    /// Lo que un altavoz Bluetooth tarda de más sin decirlo (µs).
    ajuste_us: AtomicI64,
    /// Cuándo arrancó el flujo (ns): las marcas de antes de una pausa ya no valen.
    desde_ns: AtomicI64,
}

pub struct Output {
    stream: Option<AudioStream>,
    format: (u32, u8),
    /// Arrancado y sin pausar.
    andando: bool,
    comun: Arc<Comun>,
}

/// CLOCK_MONOTONIC en ns: el reloj de las marcas de AAudio y de `System.nanoTime()`.
fn ahora_ns() -> i64 {
    let mut t = libc::timespec { tv_sec: 0, tv_nsec: 0 };
    // SAFETY: clock_gettime solo escribe en `t`.
    if unsafe { libc::clock_gettime(libc::CLOCK_MONOTONIC, &mut t) } != 0 {
        return 0;
    }
    // En ARM de 32 bits son i32; en 64 bits, i64: la conversión hace falta solo en unos.
    #[allow(clippy::useless_conversion)]
    let ns = i64::from(t.tv_sec) * 1_000_000_000 + i64::from(t.tv_nsec);
    ns
}

impl Output {
    pub fn new() -> Output {
        Output { stream: None, format: (0, 0), andando: false, comun: Arc::default() }
    }

    /// «Escuchar juntos»: empieza (o deja) de decirle al motor a qué hora se oye lo que entrega, con `ajuste_us` de más.
    pub fn set_together(&self, on: bool, ajuste_us: i64) {
        self.comun.ajuste_us.store(ajuste_us, Ordering::Release);
        self.comun.juntos.store(on, Ordering::Release);
    }

    /// Abre (o vuelve a abrir) el flujo si el formato de la canción cambió o se perdió el dispositivo, y lo arranca.
    pub fn start(&mut self, engine: &Arc<Engine>) -> Result<(), String> {
        self.andando = true;
        let format = engine.format();
        if self.stream.is_none() || self.format != format || self.comun.lost.swap(false, Ordering::AcqRel) {
            self.open_fresh(engine, format)?;
        }
        self.comun.desde_ns.store(ahora_ns(), Ordering::Release);
        if let Some(s) = &self.stream {
            if s.request_start().is_ok() {
                return Ok(());
            }
        }
        // El flujo murió sin avisar (p. ej. se desconectó Bluetooth): se abre otro y se intenta una vez más.
        self.open_fresh(engine, format)?;
        self.stream.as_ref().map_or(Ok(()), |s| s.request_start().map_err(|e| e.to_string()))
    }

    fn open_fresh(&mut self, engine: &Arc<Engine>, format: (u32, u8)) -> Result<(), String> {
        self.stream = None;
        self.stream = Some(open(engine, format, Arc::clone(&self.comun))?);
        self.format = format;
        Ok(())
    }

    /// Se llama en cada consulta mientras suena: solo reabre si el flujo falta o se perdió. Así no se reabre en
    /// cada consulta (eso cortaba y arrancaba el sonido varias veces por segundo).
    pub fn recover_if_lost(&mut self, engine: &Arc<Engine>) -> Result<(), String> {
        if self.stream.is_some() && !self.comun.lost.load(Ordering::Acquire) && self.format == engine.format() {
            return Ok(());
        }
        self.start(engine)
    }

    /// Detiene el flujo (no gasta batería en pausa). El fundido de salida ya lo hizo el motor.
    pub fn pause(&mut self) {
        self.andando = false;
        if let Some(s) = &self.stream {
            let _ = s.request_pause();
        }
    }

    /// El invitado de «Escuchar juntos»: que el flujo ande o no, sin repetir órdenes.
    pub fn keep(&mut self, on: bool, engine: &Arc<Engine>) {
        if on && !self.andando {
            let _ = self.start(engine);
        } else if on {
            let _ = self.recover_if_lost(engine);
        } else if self.andando {
            std::thread::sleep(std::time::Duration::from_millis(20)); // el fundido de salida
            self.pause();
        }
    }

    pub fn close(&mut self) {
        self.stream = None;
    }

    /// Mide cuánto tarda en oírse lo entregado (marcas de tiempo de AAudio) y se lo dice al motor, para que el
    /// video espere al sonido (con Bluetooth, cientos de milisegundos).
    pub fn measure_latency(&self, engine: &Engine) {
        let Some(s) = &self.stream else { return };
        let Ok(ts) = s.timestamp(ndk::audio::Clockid::Monotonic) else { return };
        let rate = s.sample_rate().max(1) as i64;
        let now_ns = ahora_ns();
        let presented_now = ts.frame_position + (now_ns - ts.time_nanoseconds).max(0) * rate / 1_000_000_000;
        let pending = s.frames_written() - presented_now;
        if pending >= 0 {
            engine.set_latency_us(pending * 1_000_000 / rate);
        }
    }
}

fn open(engine: &Arc<Engine>, (rate, channels): (u32, u8), comun: Arc<Comun>) -> Result<AudioStream, String> {
    let ch = channels.max(1) as usize;
    let render = Arc::clone(engine);
    let perdido = Arc::clone(&comun);
    let (mut hora, mut arranque) = (HoraDeSalida::default(), 0);
    AudioStreamBuilder::new()
        .map_err(|e| e.to_string())?
        .direction(AudioDirection::Output)
        .format(AudioFormat::PCM_I16)
        .channel_count(ch as i32)
        .sample_rate(rate as i32)
        .sharing_mode(AudioSharingMode::Shared)
        .performance_mode(AudioPerformanceMode::PowerSaving)
        .data_callback(Box::new(move |stream, data, frames| {
            // SAFETY: AAudio entrega un búfer de `frames` fotogramas I16 con `ch` canales, válido durante la llamada.
            let out = unsafe { std::slice::from_raw_parts_mut(data as *mut i16, frames as usize * ch) };
            if crate::guard(true, || {
                if comun.juntos.load(Ordering::Acquire) {
                    let desde = comun.desde_ns.load(Ordering::Acquire);
                    if desde != arranque {
                        arranque = desde;
                        hora.olvida();
                    }
                    let (escritos, ritmo) = (stream.frames_written(), i64::from(stream.sample_rate().max(1)));
                    if hora.toca(escritos, ritmo) {
                        if let Ok(t) = stream.timestamp(ndk::audio::Clockid::Monotonic) {
                            if t.time_nanoseconds > desde {
                                hora.lee(t.frame_position, t.time_nanoseconds, escritos, ritmo);
                            }
                        }
                    }
                    let sale = hora.de(escritos, ritmo).map(|h| h + comun.ajuste_us.load(Ordering::Acquire));
                    render.render_at(out, sale);
                } else {
                    render.render(out);
                }
                false
            }) {
                out.fill(0);
            }
            AudioCallbackResult::Continue
        }))
        .error_callback(Box::new(move |_stream, _error| perdido.lost.store(true, Ordering::Release)))
        .open_stream()
        .map_err(|e| e.to_string())
}
