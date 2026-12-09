//! Salida de sonido nativa de Android (AAudio). El hilo de AAudio pide sonido y [`Engine::render`] lo entrega
//! sin esperar nunca. Si el dispositivo de salida cambia (auriculares, Bluetooth), AAudio cierra el flujo:
//! se marca como perdido y se vuelve a abrir en la siguiente orden.

use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::Arc;

use ndk::audio::{
    AudioCallbackResult, AudioDirection, AudioFormat, AudioPerformanceMode, AudioSharingMode, AudioStream,
    AudioStreamBuilder,
};

use crate::player::Engine;

pub struct Output {
    stream: Option<AudioStream>,
    format: (u32, u8),
    lost: Arc<AtomicBool>,
}

impl Output {
    pub fn new() -> Output {
        Output { stream: None, format: (0, 0), lost: Arc::new(AtomicBool::new(false)) }
    }

    /// Abre (o vuelve a abrir) el flujo si el formato de la canción cambió o se perdió el dispositivo, y lo arranca.
    pub fn start(&mut self, engine: &Arc<Engine>) -> Result<(), String> {
        let format = engine.format();
        if self.stream.is_none() || self.format != format || self.lost.swap(false, Ordering::AcqRel) {
            self.stream = None;
            self.stream = Some(open(engine, format, Arc::clone(&self.lost))?);
            self.format = format;
        }
        self.stream.as_ref().map_or(Ok(()), |s| s.request_start().map_err(|e| e.to_string()))
    }

    /// Detiene el flujo (no gasta batería en pausa). El fundido de salida ya lo hizo el motor.
    pub fn pause(&mut self) {
        if let Some(s) = &self.stream {
            let _ = s.request_pause();
        }
    }

    pub fn close(&mut self) {
        self.stream = None;
    }
}

fn open(engine: &Arc<Engine>, (rate, channels): (u32, u8), lost: Arc<AtomicBool>) -> Result<AudioStream, String> {
    let ch = channels.max(1) as usize;
    let render = Arc::clone(engine);
    AudioStreamBuilder::new()
        .map_err(|e| e.to_string())?
        .direction(AudioDirection::Output)
        .format(AudioFormat::PCM_I16)
        .channel_count(ch as i32)
        .sample_rate(rate as i32)
        .sharing_mode(AudioSharingMode::Shared)
        .performance_mode(AudioPerformanceMode::PowerSaving)
        .data_callback(Box::new(move |_stream, data, frames| {
            // SAFETY: AAudio entrega un búfer de `frames` fotogramas I16 con `ch` canales, válido durante la llamada.
            let out = unsafe { std::slice::from_raw_parts_mut(data as *mut i16, frames as usize * ch) };
            if crate::guard(true, || { render.render(out); false }) {
                out.fill(0);
            }
            AudioCallbackResult::Continue
        }))
        .error_callback(Box::new(move |_stream, _error| lost.store(true, Ordering::Release)))
        .open_stream()
        .map_err(|e| e.to_string())
}
