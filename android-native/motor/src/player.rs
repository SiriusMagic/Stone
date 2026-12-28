//! Reproductor del motor: decodifica en su hilo, guarda un colchón de PCM y lo entrega a la salida de sonido
//! (AAudio en Android) sin bloquearla nunca.
//!
//! - Sin cortes entre canciones: la siguiente se decodifica detrás de la actual si comparte formato.
//! - Pausa, reanudar y volumen con un fundido corto, para que no suene un «clic».
//! - La salida pide sonido con [`Engine::render`]; si el candado está ocupado entrega silencio y no espera.
//! - Kotlin pregunta el estado con [`Engine::snapshot`] (posición, canción, si terminó).

use std::collections::VecDeque;
use std::sync::atomic::{AtomicBool, AtomicI64, AtomicU32, Ordering};
use std::sync::{Arc, Condvar, Mutex};

use crate::dsp::Effects;
use crate::pegado::{Linea, Tirador, ADELANTO_US, JUSTO_US, LEJOS_US, SALTO_US};
use crate::sonido::{encaja, Adaptado};
use crate::stretch::Stretch;
use crate::volumen::Nivel;

/// Segundos de sonido que se mantienen decodificados por delante.
const AHEAD_SECONDS: usize = 2;
/// Fotogramas que tarda un fundido (~6 ms a 44,1 kHz).
const RAMP_FRAMES: usize = 256;

/// Algo que entrega PCM intercalado de 16 bits.
pub trait Pcm: Send {
    fn sample_rate(&self) -> u32;
    fn channels(&self) -> u8;
    fn duration_ms(&self) -> u64;
    /// Siguiente trozo, o `None` al terminar.
    fn next(&mut self) -> Option<Vec<i16>>;
    /// Salta a `ms`; devuelve el instante real.
    fn seek(&mut self, ms: u64) -> u64;
}

/// Lo que Kotlin necesita saber del reproductor.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Default, serde::Serialize)]
pub struct Snapshot {
    /// Canción que suena (el número que dio Kotlin), o -1.
    pub track: i64,
    pub position_ms: u64,
    pub duration_ms: u64,
    pub playing: bool,
    /// Sin sonido decodificado todavía (abriendo o tras un salto).
    pub buffering: bool,
    /// La cola se acabó.
    pub ended: bool,
    pub sample_rate: u32,
    pub channels: u8,
    /// Cuenta cuántas veces cambió de canción sola (Kotlin lo compara para saber que debe avanzar la cola).
    pub advanced: u32,
}

/// Una canción dentro del colchón.
struct Segment {
    id: i64,
    /// Fotograma desde el que empezó (tras un salto).
    start_frame: u64,
    played_frames: u64,
    /// Muestras de esta canción que esperan en el colchón.
    queued: usize,
    decoded_all: bool,
    duration_ms: u64,
}

struct Inner {
    buf: VecDeque<i16>,
    segments: VecDeque<Segment>,
    rate: u32,
    channels: u8,
    playing: bool,
    volume: f32,
    gain: f32,
    ended: bool,
    advanced: u32,
    fx: Effects,
    /// Cambio de velocidad sin cambiar el tono; `fifo` guarda lo ya estirado y aún no sonado.
    stretch: Stretch,
    fifo: VecDeque<f32>,
    /// «Escuchar juntos»: por dónde tiene que ir la canción. Sin línea, el sonido sale tal cual.
    linea: Option<Linea>,
    tirador: Tirador,
    /// Parte de fotograma ya consumida mientras se corrige la velocidad.
    pico: f64,
    /// Lo último entregado: canción, posición (µs) y hora (µs) a la que se oye.
    oido: Option<(i64, i64, i64)>,
    /// 0 = los dos lados; 1 = solo el izquierdo; 2 = solo el derecho (por todos los altavoces de este teléfono).
    lado: u8,
}

/// Decodificadores: solo los toca el hilo de decodificación y las órdenes, nunca la salida de sonido.
struct Decoders {
    current: Option<(i64, Box<dyn Pcm>)>,
    next: Option<(i64, Box<dyn Pcm>)>,
    /// La siguiente ya empezó a entrar en el colchón detrás de la actual.
    next_started: bool,
    /// Ganancia de cada canción («Igualar el volumen»), por su número. Puede llegar antes o después de cargarla.
    levels: Vec<(i64, Nivel)>,
}

impl Decoders {
    fn level(&mut self, id: i64) -> &mut Nivel {
        let at = self.levels.iter().position(|l| l.0 == id).unwrap_or_else(|| {
            // Las que ya sonaron se olvidan: los números solo crecen.
            if self.levels.len() >= 8 {
                let old = (0..self.levels.len()).min_by_key(|&i| self.levels[i].0).unwrap();
                self.levels.swap_remove(old);
            }
            self.levels.push((id, Nivel::nuevo()));
            self.levels.len() - 1
        });
        &mut self.levels[at].1
    }

    /// Si la siguiente ya es la que suena (`playing`), pasa a ser la actual: deja sitio para preparar otra y los
    /// saltos actúan sobre ella.
    fn rotate(&mut self, playing: Option<i64>) {
        if self.next_started && playing.is_some() && self.next.as_ref().map(|n| n.0) == playing {
            self.current = self.next.take();
            self.next_started = false;
        }
    }
}

pub struct Engine {
    inner: Mutex<Inner>,
    decoders: Mutex<Decoders>,
    wake: Condvar,
    quit: AtomicBool,
    clock: Clock,
}

/// Reloj del sonido para el video, sin cerrojos: el hilo de AAudio lo escribe y el del video lo lee.
struct Clock {
    epoch: std::time::Instant,
    /// Canción que suena y su posición (µs) al terminar la última entrega a AAudio.
    track: AtomicI64,
    position_us: AtomicI64,
    /// Instante (ns desde `epoch`) de esa entrega, y si el sonido avanza.
    at_ns: AtomicI64,
    running: AtomicBool,
    /// Retraso de la salida (µs): lo entregado tarda esto en oírse (Bluetooth: cientos de ms).
    latency_us: AtomicI64,
    /// Velocidad actual (f32 en bits), para extrapolar el reloj entre entregas.
    tempo_bits: AtomicU32,
}

impl Clock {
    fn now_ns(&self) -> i64 {
        self.epoch.elapsed().as_nanos() as i64
    }
}

impl Inner {
    /// ¿Ya está todo decodificado? (lo que queda en el colchón es lo último que suena)
    fn input_done(&self) -> bool {
        self.segments.iter().all(|s| s.decoded_all)
    }

    /// Fotogramas consumidos que todavía no suenan (los que están en `fifo`, en tiempo de entrada).
    fn lag_frames(&self) -> u64 {
        let ch = self.channels.max(1) as usize;
        ((self.fifo.len() / ch) as f32 * self.stretch.tempo()) as u64
    }

    /// Quita un fotograma de la canción que suena.
    fn quita_uno(&mut self, ch: usize) {
        self.buf.drain(..ch.min(self.buf.len()));
        if let Some(s) = self.segments.front_mut() {
            s.queued = s.queued.saturating_sub(ch);
            s.played_frames += 1;
        }
    }

    /// Posición (µs) del próximo fotograma de la canción que suena.
    fn va_us(&self) -> Option<(i64, i64)> {
        self.segments.front().map(|s| (s.id, ((s.start_frame + s.played_frames) as f64 + self.pico) as i64 * 1_000_000 / self.rate.max(1) as i64))
    }

    /// Un salto de velocidad: pasa la entrada a `fifo` y consume lo que avanza. `false` si aún no hay
    /// entrada suficiente (y el resto de la canción no ha terminado).
    fn stretch_hop(&mut self) -> bool {
        let ch = self.channels.max(1) as usize;
        let avail = self.buf.len() / ch;
        if avail == 0 || (avail < self.stretch.needs() && !self.input_done()) {
            return false;
        }
        let consume = {
            let buf = &self.buf;
            let read = |t: usize, c: usize| buf.get(t * ch + c).map_or(0.0, |&v| v as f32);
            self.stretch.hop(ch, read, &mut self.fifo)
        };
        self.consume_frames(consume.min(avail));
        true
    }

    /// Quita `frames` fotogramas de entrada del colchón, llevando la cuenta de cada canción igual que
    /// la salida normal (y cambiando de canción al acabar una).
    fn consume_frames(&mut self, frames: usize) {
        let ch = self.channels.max(1) as usize;
        for _ in 0..frames {
            if self.buf.len() < ch {
                break;
            }
            let finished = self.segments.front().is_some_and(|f| f.queued < ch && f.decoded_all);
            if finished && self.segments.len() > 1 {
                self.segments.pop_front();
                self.advanced = self.advanced.wrapping_add(1);
            }
            self.buf.drain(..ch);
            if let Some(seg) = self.segments.front_mut() {
                seg.queued = seg.queued.saturating_sub(ch);
                seg.played_frames += 1;
            }
        }
    }
}

impl Engine {
    pub fn new() -> Arc<Engine> {
        Arc::new(Engine {
            inner: Mutex::new(Inner {
                buf: VecDeque::new(),
                segments: VecDeque::new(),
                rate: 44_100,
                channels: 2,
                playing: false,
                volume: 1.0,
                gain: 0.0,
                ended: false,
                advanced: 0,
                fx: Effects::default(),
                stretch: Stretch::new(),
                fifo: VecDeque::new(),
                linea: None,
                tirador: Tirador::default(),
                pico: 0.0,
                oido: None,
                lado: 0,
            }),
            decoders: Mutex::new(Decoders { current: None, next: None, next_started: false, levels: Vec::new() }),
            wake: Condvar::new(),
            quit: AtomicBool::new(false),
            clock: Clock {
                epoch: std::time::Instant::now(),
                track: AtomicI64::new(-1),
                position_us: AtomicI64::new(0),
                at_ns: AtomicI64::new(0),
                running: AtomicBool::new(false),
                latency_us: AtomicI64::new(0),
                tempo_bits: AtomicU32::new(1f32.to_bits()),
            },
        })
    }

    /// Lo que se oye ahora de la canción `track`, en µs; `None` si suena otra (o nada). Lo usa el video.
    pub fn clock_us(&self, track: i64) -> Option<i64> {
        let c = &self.clock;
        if c.track.load(Ordering::Acquire) != track {
            return None;
        }
        let pos = c.position_us.load(Ordering::Acquire);
        if !c.running.load(Ordering::Acquire) {
            return Some(pos);
        }
        // Entre dos entregas el sonido sigue avanzando (como mucho un cuarto de segundo sin noticias).
        let since = ((c.now_ns() - c.at_ns.load(Ordering::Acquire)) / 1000).clamp(0, 250_000);
        let tempo = f32::from_bits(c.tempo_bits.load(Ordering::Acquire)) as f64;
        Some((pos + (since as f64 * tempo) as i64 - c.latency_us.load(Ordering::Acquire)).max(0))
    }

    /// Retraso medido de la salida de sonido (lo calcula `output` con las marcas de tiempo de AAudio).
    pub fn set_latency_us(&self, us: i64) {
        self.clock.latency_us.store(us.clamp(0, 1_000_000), Ordering::Release);
    }

    /// Nanosegundos del reloj del motor (el mismo que usa [`Engine::clock_us`]).
    pub fn now_ns(&self) -> i64 {
        self.clock.now_ns()
    }

    fn publish_clock(&self, i: &Inner, played: bool) {
        let c = &self.clock;
        match i.segments.front() {
            Some(s) => {
                let heard = (s.start_frame + s.played_frames).saturating_sub(i.lag_frames());
                let us = heard as i64 * 1_000_000 / i.rate.max(1) as i64;
                c.track.store(s.id, Ordering::Release);
                c.position_us.store(us, Ordering::Release);
            }
            None => c.track.store(-1, Ordering::Release),
        }
        c.at_ns.store(c.now_ns(), Ordering::Release);
        c.running.store(played && i.playing, Ordering::Release);
    }

    /// Carga una canción y la deja lista desde `start_ms` (sin empezar a sonar). Devuelve su formato:
    /// si cambia, la salida debe volver a abrirse con [`Engine::format`].
    pub fn load(&self, id: i64, mut pcm: Box<dyn Pcm>, start_ms: u64) -> (u32, u8) {
        let at = if start_ms > 0 { pcm.seek(start_ms) } else { 0 };
        let (rate, channels, duration_ms) = (pcm.sample_rate(), pcm.channels(), pcm.duration_ms());
        let mut d = self.decoders.lock().unwrap();
        d.current = Some((id, pcm));
        d.next_started = false;
        let mut i = self.inner.lock().unwrap();
        i.buf.clear();
        i.segments.clear();
        i.fifo.clear();
        i.stretch.reset();
        i.segments.push_back(Segment {
            id,
            start_frame: at * rate as u64 / 1000,
            played_frames: 0,
            queued: 0,
            decoded_all: false,
            duration_ms,
        });
        i.rate = rate;
        i.channels = channels;
        i.fx.set_rate(rate);
        i.ended = false;
        i.gain = 0.0;
        self.publish_clock(&i, false);
        drop(i);
        drop(d);
        self.wake.notify_all();
        (rate, channels)
    }

    /// Canción que suena ahora.
    fn front(&self) -> Option<i64> {
        self.inner.lock().unwrap().segments.front().map(|s| s.id)
    }

    /// La que sonará después de la actual. Si comparte formato (o se puede adaptar sin perder calidad apreciable,
    /// [`encaja`]), entra sin silencio entre ambas.
    pub fn set_next(&self, id: i64, pcm: Box<dyn Pcm>) {
        let mut d = self.decoders.lock().unwrap();
        d.rotate(self.front());
        if d.next_started {
            return; // ya está sonando detrás; cambiarla ahora cortaría el sonido
        }
        d.next = Some((id, pcm));
        drop(d);
        self.wake.notify_all();
    }

    pub fn clear_next(&self) {
        let mut d = self.decoders.lock().unwrap();
        d.rotate(self.front());
        if !d.next_started {
            d.next = None;
        }
    }

    pub fn play(&self) {
        let mut i = self.inner.lock().unwrap();
        if !i.segments.is_empty() {
            i.playing = true;
            i.ended = false;
        }
    }

    pub fn pause(&self) {
        self.inner.lock().unwrap().playing = false;
    }

    pub fn set_volume(&self, volume: f32) {
        self.inner.lock().unwrap().volume = volume.clamp(0.0, 1.0);
    }

    /// Ecualizador de 10 bandas (−10…+10 cada una).
    pub fn set_equalizer(&self, enabled: bool, values: &[i32]) {
        self.inner.lock().unwrap().fx.set_equalizer(enabled, values);
    }

    /// Ganancia de la canción `id` para que suene como las demás (1 = como está). Lo ya decodificado no cambia.
    pub fn set_level(&self, id: i64, gain: f32) {
        self.decoders.lock().unwrap().level(id).pon(gain);
    }

    /// Refuerzo por encima del 100 % (hasta 300 %).
    pub fn set_boost_percent(&self, percent: i32) {
        self.inner.lock().unwrap().fx.set_boost_percent(percent);
    }

    /// Velocidad de reproducción (0,5 a 2) sin cambiar el tono. 1 = sonido tal cual.
    pub fn set_tempo(&self, tempo: f32) {
        let mut i = self.inner.lock().unwrap();
        i.stretch.set_tempo(tempo);
        i.fifo.clear();
        self.clock.tempo_bits.store(i.stretch.tempo().to_bits(), Ordering::Release);
    }

    /// Salta dentro de la canción actual.
    pub fn seek(&self, ms: u64) {
        let mut d = self.decoders.lock().unwrap();
        d.rotate(self.front());
        let Some((id, pcm)) = d.current.as_mut() else { return };
        let id = *id;
        let at = pcm.seek(ms);
        // Lo que ya entró de la siguiente se descarta: se volverá a decodificar.
        if d.next_started {
            d.next_started = false;
            d.next = None;
        }
        let mut i = self.inner.lock().unwrap();
        let rate = i.rate as u64;
        let duration_ms = i.segments.front().map_or(0, |s| s.duration_ms);
        i.buf.clear();
        i.segments.clear();
        i.fifo.clear();
        i.stretch.reset();
        i.segments.push_back(Segment { id, start_frame: at * rate / 1000, played_frames: 0, queued: 0, decoded_all: false, duration_ms });
        i.ended = false;
        i.gain = 0.0;
        self.publish_clock(&i, false);
        drop(i);
        drop(d);
        self.wake.notify_all();
    }

    pub fn stop(&self) {
        let mut d = self.decoders.lock().unwrap();
        d.current = None;
        d.next = None;
        d.next_started = false;
        let mut i = self.inner.lock().unwrap();
        i.buf.clear();
        i.segments.clear();
        i.fifo.clear();
        i.stretch.reset();
        i.playing = false;
    }

    /// «Escuchar juntos»: pega la canción a `linea` (`None`: suelta). Si va muy lejos, salta en el archivo.
    pub fn sigue(&self, linea: Option<Linea>, ahora_us: i64) {
        let salto = {
            let mut i = self.inner.lock().unwrap();
            i.linea = linea;
            if linea.is_none() {
                i.pico = 0.0;
            }
            match (linea, i.va_us(), i.segments.front().map(|s| s.duration_ms)) {
                (Some(l), Some((id, va)), Some(dura)) if id == l.track => {
                    let debe = l.debe(ahora_us);
                    let cabe = debe >= 0 && (dura == 0 || debe + ADELANTO_US < dura as i64 * 1000);
                    ((debe - va).abs() > LEJOS_US && cabe).then_some((debe + ADELANTO_US) / 1000)
                }
                _ => None,
            }
        };
        if let Some(ms) = salto {
            self.seek(ms as u64);
        }
    }

    /// (canción, posición, hora) de lo último entregado al altavoz, en µs. Solo si la salida sabe la hora.
    pub fn oido(&self) -> Option<(i64, i64, i64)> {
        self.inner.lock().unwrap().oido
    }

    /// Qué lado del estéreo sale por este teléfono: 0 los dos, 1 izquierdo, 2 derecho.
    pub fn set_side(&self, lado: u8) {
        self.inner.lock().unwrap().lado = lado;
    }

    /// Formato de la canción actual: la salida se abre con él.
    pub fn format(&self) -> (u32, u8) {
        let i = self.inner.lock().unwrap();
        (i.rate, i.channels)
    }

    pub fn snapshot(&self) -> Snapshot {
        let i = self.inner.lock().unwrap();
        let rate = i.rate.max(1) as u64;
        match i.segments.front() {
            Some(s) => Snapshot {
                track: s.id,
                position_ms: (s.start_frame + s.played_frames).saturating_sub(i.lag_frames()) * 1000 / rate,
                duration_ms: s.duration_ms,
                playing: i.playing,
                buffering: i.buf.is_empty() && !s.decoded_all,
                ended: i.ended,
                sample_rate: i.rate,
                channels: i.channels,
                advanced: i.advanced,
            },
            None => Snapshot { track: -1, ended: i.ended, sample_rate: i.rate, channels: i.channels, advanced: i.advanced, ..Default::default() },
        }
    }

    /// Decodifica lo que falte para llenar el colchón. Devuelve `false` si no había nada que hacer.
    /// La llama el hilo de decodificación (y las pruebas).
    pub fn pump(&self) -> bool {
        let mut d = self.decoders.lock().unwrap();
        let (rate, channels, queued, front) = {
            let i = self.inner.lock().unwrap();
            (i.rate, i.channels, i.buf.len(), i.segments.front().map(|s| s.id))
        };
        d.rotate(front);
        if queued >= rate as usize * channels as usize * AHEAD_SECONDS {
            return false;
        }
        // ¿Decodificar la actual o ya la siguiente?
        let use_next = d.next_started;
        let source = if use_next { d.next.as_mut() } else { d.current.as_mut() };
        let Some((id, pcm)) = source else { return false };
        let id = *id;
        match pcm.next() {
            Some(mut chunk) => {
                d.level(id).aplica(&mut chunk, channels as usize, rate);
                let mut i = self.inner.lock().unwrap();
                if i.segments.back().map(|s| s.id) != Some(id) {
                    return true; // un salto o una carga cambió todo mientras decodificábamos
                }
                if let Some(s) = i.segments.back_mut() {
                    s.queued += chunk.len();
                }
                i.buf.extend(chunk);
                true
            }
            None => {
                let mut i = self.inner.lock().unwrap();
                if let Some(s) = i.segments.back_mut() {
                    if s.id == id {
                        s.decoded_all = true;
                    }
                }
                drop(i);
                if use_next {
                    // La siguiente también terminó: la cola sigue desde Kotlin.
                    return false;
                }
                // Empieza a entrar la siguiente, sin silencio, si comparte formato o se puede adaptar.
                let fits = d.next.as_ref().is_some_and(|(_, n)| encaja((rate, channels), (n.sample_rate(), n.channels())));
                if fits {
                    d.next = d.next.take().map(|(id, n)| {
                        let same = n.sample_rate() == rate && n.channels() == channels;
                        (id, if same { n } else { Box::new(Adaptado::new(n, (rate, channels))) as Box<dyn Pcm> })
                    });
                }
                if fits {
                    let (next_id, duration_ms) = d.next.as_ref().map(|(id, n)| (*id, n.duration_ms())).unwrap();
                    d.next_started = true;
                    let mut i = self.inner.lock().unwrap();
                    i.segments.push_back(Segment { id: next_id, start_frame: 0, played_frames: 0, queued: 0, decoded_all: false, duration_ms });
                    true
                } else {
                    false
                }
            }
        }
    }

    /// Llena `out` (intercalado, con el formato de [`Engine::format`]). Nunca espera: si el candado está
    /// ocupado, entrega silencio.
    pub fn render(&self, out: &mut [i16]) {
        self.render_at(out, None);
    }

    /// Como [`Engine::render`], sabiendo a qué hora (µs) se oirá el primer fotograma.
    pub fn render_at(&self, out: &mut [i16], sale_us: Option<i64>) {
        let Ok(mut i) = self.inner.try_lock() else {
            out.fill(0);
            return;
        };
        let ch = i.channels.max(1) as usize;
        let frames = out.len() / ch;
        let mut target = if i.playing { i.volume } else { 0.0 };
        let step = 1.0 / RAMP_FRAMES as f32;
        let mut written = 0;
        let mut paso = 1.0;
        i.oido = None;
        if i.playing && i.stretch.tempo() == 1.0 {
            let rate = i.rate.max(1) as i64;
            match (i.linea, i.va_us(), sale_us) {
                (Some(l), Some((id, va)), Some(sale)) if l.track == id => {
                    let error = l.debe(sale) - va;
                    // En silencio (al empezar o tras un salto) no se oye el ajuste: entra clavada.
                    let cabe = if i.gain > 0.0 { SALTO_US } else { JUSTO_US };
                    if error.abs() <= cabe {
                        paso = i.tirador.paso(error);
                    } else if i.gain > 0.0 {
                        target = 0.0; // este trozo se apaga donde iba; el siguiente ya empieza en su sitio
                    } else if error < 0 {
                        written = frames.min((-error * rate / 1_000_000) as usize);
                        out[..written * ch].fill(0);
                    } else {
                        let sobran = ((error * rate / 1_000_000) as usize).min(i.segments.front().map_or(0, |s| s.queued / ch));
                        i.buf.drain(..sobran * ch);
                        if let Some(s) = i.segments.front_mut() {
                            s.queued -= sobran * ch;
                            s.played_frames += sobran as u64;
                        }
                        if error - sobran as i64 * 1_000_000 / rate > JUSTO_US {
                            written = frames; // falta decodificar: sigue en silencio hasta alcanzarla
                            out.fill(0);
                            self.wake.notify_all();
                        }
                    }
                }
                // Todavía no se sabe la hora de salida: mejor un instante de silencio que empezar mal.
                (Some(l), Some((id, _)), None) if l.track == id => {
                    out.fill(0);
                    self.publish_clock(&i, false);
                    return;
                }
                _ => {}
            }
            if let (Some((id, va)), Some(sale)) = (i.va_us(), sale_us) {
                if written < frames {
                    i.oido = Some((id, va, sale + written as i64 * 1_000_000 / rate));
                }
            }
        }
        if paso == 1.0 {
            i.pico = 0.0;
        }
        let mudos = written;
        let mut advanced = false;
        while written < frames {
            // Silencio en pausa una vez terminado el fundido: no se consume nada.
            if !i.playing && i.gain <= 0.0 {
                break;
            }
            if i.stretch.tempo() != 1.0 {
                if i.fifo.len() < ch {
                    if i.stretch_hop() {
                        continue;
                    }
                    if i.buf.is_empty() && i.input_done() {
                        i.playing = false;
                        i.ended = true;
                    }
                    break;
                }
                let gain = if i.gain < target { (i.gain + step).min(target) } else { (i.gain - step).max(target) };
                i.gain = gain;
                for c in 0..ch {
                    let s = i.fifo.pop_front().unwrap_or(0.0);
                    out[written * ch + c] = (s * gain) as i16;
                }
                written += 1;
                continue;
            }
            let Some(front) = i.segments.front() else { break };
            if front.queued < ch {
                if front.decoded_all && i.segments.len() > 1 {
                    i.segments.pop_front();
                    i.advanced = i.advanced.wrapping_add(1);
                    advanced = true;
                    continue;
                }
                if front.decoded_all {
                    i.playing = false;
                    i.ended = true;
                }
                break;
            }
            let gain = if i.gain < target { (i.gain + step).min(target) } else { (i.gain - step).max(target) };
            i.gain = gain;
            if paso == 1.0 {
                for c in 0..ch {
                    let s = i.buf.pop_front().unwrap_or(0);
                    out[written * ch + c] = (s as f32 * gain) as i16;
                }
                let seg = i.segments.front_mut().unwrap();
                seg.queued -= ch;
                seg.played_frames += 1;
            } else {
                // Entre dos fotogramas: así se va un pelo más rápido o más lento.
                for c in 0..ch {
                    let a = i.buf.get(c).map_or(0.0, |&v| v as f32);
                    let b = i.buf.get(ch + c).map_or(a, |&v| v as f32);
                    out[written * ch + c] = ((a + (b - a) * i.pico as f32) * gain) as i16;
                }
                i.pico += paso;
                while i.pico >= 1.0 {
                    i.pico -= 1.0;
                    i.quita_uno(ch);
                }
            }
            written += 1;
        }
        out[written * ch..].fill(0);
        if i.lado != 0 && ch == 2 {
            let lado = (i.lado as usize - 1).min(1);
            for f in out[..written * ch].chunks_exact_mut(2) {
                f[1 - lado] = f[lado];
            }
        }
        i.fx.process(&mut out[..written * ch], ch);
        self.publish_clock(&i, written > mudos);
        drop(i);
        if advanced || written > 0 {
            self.wake.notify_all();
        }
    }

    /// Hilo que mantiene el colchón lleno. Termina con [`Engine::shutdown`].
    pub fn spawn_decoder(self: &Arc<Self>) -> std::thread::JoinHandle<()> {
        let engine = Arc::clone(self);
        std::thread::Builder::new()
            .name("stone-motor-decoder".into())
            .spawn(move || {
                while !engine.quit.load(Ordering::Acquire) {
                    if !engine.pump() {
                        let d = engine.decoders.lock().unwrap();
                        let _ = engine.wake.wait_timeout(d, std::time::Duration::from_millis(50));
                    }
                }
            })
            .expect("hilo del decodificador")
    }

    pub fn shutdown(&self) {
        self.quit.store(true, Ordering::Release);
        self.wake.notify_all();
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    /// Una canción de prueba: rampa de valores para saber exactamente qué muestra suena.
    struct Fake { rate: u32, ch: u8, total: usize, pos: usize, value: i16 }

    impl Pcm for Fake {
        fn sample_rate(&self) -> u32 { self.rate }
        fn channels(&self) -> u8 { self.ch }
        fn duration_ms(&self) -> u64 { (self.total as u64) * 1000 / self.rate as u64 }
        fn next(&mut self) -> Option<Vec<i16>> {
            if self.pos >= self.total { return None; }
            let n = 1000.min(self.total - self.pos);
            self.pos += n;
            Some(vec![self.value; n * self.ch as usize])
        }
        fn seek(&mut self, ms: u64) -> u64 {
            self.pos = (ms as usize * self.rate as usize / 1000).min(self.total);
            (self.pos * 1000 / self.rate as usize) as u64
        }
    }

    fn fake(frames: usize, value: i16) -> Box<dyn Pcm> {
        Box::new(Fake { rate: 1000, ch: 2, total: frames, pos: 0, value })
    }

    fn fill(e: &Engine) { while e.pump() {} }

    fn play_frames(e: &Engine, frames: usize) -> Vec<i16> {
        let mut out = vec![0; frames * 2];
        e.render(&mut out);
        out
    }

    #[test]
    fn plays_with_fade_in_and_reports_position() {
        let e = Engine::new();
        assert_eq!(e.load(7, fake(3000, 10_000), 0), (1000, 2));
        fill(&e);
        assert_eq!(play_frames(&e, 10), vec![0; 20], "en pausa no suena ni avanza");
        assert_eq!(e.snapshot().position_ms, 0);
        e.play();
        let out = play_frames(&e, 500);
        assert!(out[0] < 100, "empieza con fundido");
        assert_eq!(out[999], 10_000, "luego a volumen completo");
        let s = e.snapshot();
        assert_eq!((s.track, s.position_ms, s.duration_ms, s.playing), (7, 500, 3000, true));
    }

    #[test]
    fn gapless_advances_to_next_and_then_ends() {
        let e = Engine::new();
        e.load(1, fake(1000, 1), 0);
        e.set_next(2, fake(500, 2));
        e.play();
        fill(&e);
        let out = play_frames(&e, 1200);
        assert_eq!(out[2 * 999], 1, "última muestra de la primera");
        assert_eq!(out[2 * 1000], 2, "sin silencio entre canciones");
        let s = e.snapshot();
        assert_eq!((s.track, s.advanced, s.position_ms), (2, 1, 200));
        play_frames(&e, 400);
        let s = e.snapshot();
        assert!(s.ended && !s.playing);
    }

    /// Antes, tras el primer cambio solo, la tercera canción se rechazaba y un salto volvía a la primera.
    #[test]
    fn a_long_queue_never_stops_being_gapless_and_seeks_the_right_song() {
        let e = Engine::new();
        e.load(1, fake(1000, 1), 0);
        e.set_next(2, fake(3000, 2));
        e.play();
        fill(&e);
        play_frames(&e, 1200);
        assert_eq!(e.snapshot().track, 2);
        e.set_next(3, fake(1000, 3));
        e.seek(2500);
        assert_eq!((e.snapshot().track, e.snapshot().position_ms), (2, 2500), "el salto es en la que suena");
        e.set_next(3, fake(1000, 3));
        fill(&e);
        let out = play_frames(&e, 700);
        assert_eq!((out[2 * 499], out[2 * 500]), (2, 3), "la tercera también entra sin silencio");
        e.set_next(4, fake(1000, 4));
        fill(&e);
        let out = play_frames(&e, 1000);
        assert_eq!((out[2 * 799], out[2 * 800]), (3, 4));
        assert_eq!((e.snapshot().track, e.snapshot().advanced), (4, 3));
    }

    #[test]
    fn a_song_with_another_rate_joins_without_a_gap() {
        let e = Engine::new();
        let song = |rate, ch, value| Box::new(Fake { rate, ch, total: rate as usize, pos: 0, value });
        e.load(1, song(48_000, 2, 1000), 0);
        e.set_next(2, song(22_050, 1, 2000));
        e.play();
        let mut sound = Vec::new();
        for _ in 0..210 {
            fill(&e);
            sound.extend(play_frames(&e, 480));
        }
        let s = e.snapshot();
        assert_eq!((s.track, s.advanced, s.ended, s.sample_rate), (2, 1, true, 48_000));
        assert!((900..2100).contains(&sound[2 * 48_000 - 40]) && sound[2 * 48_100] == 2000, "sin silencio en la unión");
        assert!((s.position_ms as i64 - 1000).abs() <= 1, "{}", s.position_ms);
    }

    #[test]
    fn different_format_waits_for_kotlin() {
        let e = Engine::new();
        e.load(1, fake(100, 1), 0);
        e.set_next(2, Box::new(Fake { rate: 2000, ch: 2, total: 100, pos: 0, value: 2 }));
        e.play();
        fill(&e);
        play_frames(&e, 300);
        let s = e.snapshot();
        assert_eq!((s.track, s.advanced, s.ended), (1, 0, true), "Kotlin carga la siguiente y reabre la salida");
    }

    #[test]
    fn seek_and_pause_with_fade_out() {
        let e = Engine::new();
        e.load(1, fake(10_000, 5000), 2000);
        assert_eq!(e.snapshot().position_ms, 2000, "carga desde donde se dejó");
        e.play();
        fill(&e);
        e.seek(6000);
        fill(&e);
        play_frames(&e, 1000);
        assert_eq!(e.snapshot().position_ms, 7000);
        e.pause();
        let out = play_frames(&e, 1000);
        assert!(out[0] > 0 && out[2 * RAMP_FRAMES] == 0, "fundido de salida y luego silencio");
        let paused_at = e.snapshot().position_ms;
        play_frames(&e, 1000);
        assert_eq!(e.snapshot().position_ms, paused_at, "en pausa no avanza");
    }

    #[test]
    fn volume_and_stop() {
        let e = Engine::new();
        e.load(1, fake(5000, 10_000), 0);
        e.set_volume(0.5);
        e.play();
        fill(&e);
        let out = play_frames(&e, 1000);
        assert_eq!(out[1999], 5000);
        e.stop();
        assert_eq!(e.snapshot().track, -1);
        assert_eq!(play_frames(&e, 10), vec![0; 20]);
    }

    #[test]
    fn decoder_thread_fills_the_buffer() {
        let e = Engine::new();
        e.load(1, fake(4000, 3), 0);
        let t = e.spawn_decoder();
        e.play();
        let mut heard = 0;
        for _ in 0..200 {
            if play_frames(&e, 100).iter().any(|&s| s != 0) { heard += 1; }
            std::thread::sleep(std::time::Duration::from_millis(1));
        }
        e.shutdown();
        t.join().unwrap();
        assert!(heard > 30, "el hilo mantiene el colchón: {heard}");
    }

    #[test]
    fn plays_a_real_mmpt2_file() {
        let (rate, frames) = (8000u32, 8000usize);
        let samples: Vec<i32> = (0..frames * 2).map(|i| ((i as i32 * 37) % 20_000) - 10_000).collect();
        let pcm = mmpt_core::gosbi::Pcm { sample_rate: rate, channels: 2, bits: 16, samples: samples.clone() };
        let bytes = crate::escritor::write_mmpt2(&pcm, &crate::escritor::Ficha::default()).unwrap();
        let reader = crate::mmpt2::Mmpt2Reader::open(std::io::Cursor::new(bytes)).unwrap();
        let e = Engine::new();
        assert_eq!(e.load(1, Box::new(reader), 0), (8000, 2));
        e.set_volume(1.0);
        e.play();
        fill(&e);
        let mut out = vec![0; 8000 * 2];
        e.render(&mut out);
        // Tras el fundido de entrada, cada muestra es la del original.
        let original: Vec<i16> = samples.iter().map(|&s| s as i16).collect();
        assert_eq!(&out[2 * 300..2 * 400], &original[2 * 300..2 * 400]);
        play_frames(&e, 1); // la salida vuelve a pedir y ve que no queda nada
        assert!(e.snapshot().ended);
    }

    #[test]
    fn clock_follows_what_is_heard_for_the_video() {
        let e = Engine::new();
        e.load(4, fake(3000, 100), 1000);
        assert_eq!(e.clock_us(4), Some(1_000_000), "tras cargar, el reloj está donde empieza");
        assert_eq!(e.clock_us(5), None, "otra canción: el video espera");
        e.seek(2000);
        assert_eq!(e.clock_us(4), Some(2_000_000), "un salto en pausa mueve el reloj");
        fill(&e);
        e.play();
        play_frames(&e, 500);
        let heard = e.clock_us(4).unwrap();
        assert!((2_500_000..2_760_000).contains(&heard), "{heard}");
        e.set_latency_us(200_000);
        let later = e.clock_us(4).unwrap();
        assert!(later < heard, "con retraso de salida, el video espera a que se oiga");
    }

    /// Una canción que cuenta: la muestra `n` vale `n`, para saber por dónde va lo que se oye.
    fn cuenta(e: &Engine, desde_ms: u64) {
        struct Regla { pos: usize }
        impl Pcm for Regla {
            fn sample_rate(&self) -> u32 { 48_000 }
            fn channels(&self) -> u8 { 2 }
            fn duration_ms(&self) -> u64 { 60_000 }
            fn next(&mut self) -> Option<Vec<i16>> {
                if self.pos >= 60 * 48_000 { return None; }
                let v = (self.pos..self.pos + 960).flat_map(|n| [(n / 100) as i16, -((n / 100) as i16)]).collect();
                self.pos += 960;
                Some(v)
            }
            fn seek(&mut self, ms: u64) -> u64 { self.pos = ms as usize * 48; ms }
        }
        e.load(9, Box::new(Regla { pos: 0 }), desde_ms);
        e.play();
    }

    /// Toca `ms` en trozos de 10 ms con la hora de salida de verdad; devuelve lo que se separa al final (µs).
    fn a_la_hora(e: &Engine, hora: &mut i64, ms: usize, reloj: f64) -> i64 {
        for _ in 0..ms / 10 {
            fill(e);
            e.render_at(&mut [0; 960], Some(*hora));
            *hora += (10_000.0 * reloj) as i64;
        }
        let l = e.inner.lock().unwrap().linea.unwrap();
        let (_, va, sale) = e.oido().expect("suena");
        l.debe(sale) - va
    }

    #[test]
    fn listening_together_waits_skips_and_stays_glued() {
        let e = Engine::new();
        cuenta(&e, 0);
        let mut hora = 5_000_000;
        // Empieza dentro de medio segundo: hasta entonces, silencio y sin gastar canción.
        e.sigue(Some(Linea { track: 9, pos_us: 0, at_us: hora + 500_000 }), hora);
        fill(&e);
        let mut out = vec![1; 480 * 2 * 49];
        e.render_at(&mut out, Some(hora));
        assert!(out.iter().all(|&v| v == 0) && e.oido().is_none());
        assert_eq!(e.snapshot().position_ms, 0);
        hora += 490_000;
        assert!(a_la_hora(&e, &mut hora, 500, 1.0).abs() < 100, "entra clavada");
        // El anfitrión va 300 ms por delante: se salta lo que falta.
        e.sigue(Some(Linea { track: 9, pos_us: 800_000, at_us: hora }), hora);
        assert!(a_la_hora(&e, &mut hora, 200, 1.0).abs() < 100);
        // Y 200 ms por detrás: espera.
        e.sigue(Some(Linea { track: 9, pos_us: 800_000, at_us: hora }), hora);
        assert!(a_la_hora(&e, &mut hora, 400, 1.0).abs() < 100);
        // Una diferencia de 12 ms se arrastra sin cortes en unos segundos.
        let l = e.inner.lock().unwrap().linea.unwrap();
        e.sigue(Some(Linea { pos_us: l.pos_us + 12_000, ..l }), hora);
        let antes = a_la_hora(&e, &mut hora, 500, 1.0);
        assert!((8_000..11_500).contains(&antes), "poco a poco: {antes}");
        let despues = a_la_hora(&e, &mut hora, 6_000, 1.0);
        assert!(despues.abs() < 1_500, "{despues}");
        // Un altavoz cuyo cristal corre 100 millonésimas de más nunca se separa.
        assert!(a_la_hora(&e, &mut hora, 30_000, 1.0001).abs() < 3_200);
        // Suelta: vuelve a sonar tal cual.
        e.sigue(None, hora);
        let mut out = vec![0; 960];
        fill(&e);
        e.render_at(&mut out, Some(hora));
        assert!(out[0] > 0 && out[1] == -out[0]);
    }

    #[test]
    fn far_away_it_jumps_in_the_file_and_without_a_clock_it_stays_quiet() {
        let e = Engine::new();
        cuenta(&e, 0);
        fill(&e);
        let mut hora = 1_000_000;
        e.sigue(Some(Linea { track: 9, pos_us: 30_000_000, at_us: hora }), hora);
        assert_eq!(e.snapshot().position_ms, 30_500);
        assert_eq!(play_frames(&e, 480), vec![0; 960], "sin saber la hora de salida, silencio");
        assert!(a_la_hora(&e, &mut hora, 1_000, 1.0).abs() < 100);
        // La línea de otra canción no estorba a la que suena.
        e.sigue(Some(Linea { track: 77, pos_us: 0, at_us: hora }), hora);
        fill(&e);
        assert!(play_frames(&e, 480).iter().any(|&v| v != 0));
        // Ni una hora absurda llegada de fuera rompe nada.
        for l in [i64::MIN, i64::MAX] {
            e.sigue(Some(Linea { track: 9, pos_us: l, at_us: -l.max(-i64::MAX) }), hora);
            e.render_at(&mut [0; 960], Some(hora));
        }
    }

    #[test]
    fn one_phone_can_be_the_left_or_the_right_speaker() {
        let e = Engine::new();
        cuenta(&e, 1_000);
        fill(&e);
        e.set_side(1);
        play_frames(&e, 480);
        let out = play_frames(&e, 480);
        assert!(out[0] > 0 && out.chunks(2).all(|f| f[0] == f[1]));
        e.set_side(2);
        let out = play_frames(&e, 480);
        assert!(out[0] < 0 && out.chunks(2).all(|f| f[0] == f[1]));
        e.set_side(0);
        let out = play_frames(&e, 480);
        assert!(out[0] == -out[1]);
    }

    /// Reproduce en bloques hasta el final; devuelve cuántos fotogramas salieron.
    fn play_to_end(e: &Engine) -> usize {
        let mut frames = 0;
        for _ in 0..1000 {
            fill(e); // lo que haría el hilo de decodificación
            play_frames(e, 100);
            frames += 100;
            if e.snapshot().ended {
                break;
            }
        }
        frames
    }

    #[test]
    fn each_song_has_its_own_level_from_its_first_sample() {
        let e = Engine::new();
        e.set_level(2, 0.5);
        e.load(1, fake(1000, 10_000), 0);
        e.set_next(2, fake(1000, 20_000));
        e.play();
        fill(&e);
        let mut out = Vec::new();
        for _ in 0..20 { out.extend(play_frames(&e, 100)); fill(&e); }
        assert!(out[1_000..2_000].iter().all(|&v| v == 10_000), "la primera, como está");
        assert!(out[2_000..4_000].iter().all(|&v| v == 10_000), "la segunda baja a la mitad justo en el corte");
    }

    #[test]
    fn double_speed_takes_half_the_time_and_keeps_the_position_in_the_track() {
        let e = Engine::new();
        e.load(5, fake(4000, 10_000), 0);
        e.set_tempo(2.0);
        e.play();
        fill(&e);
        let frames = play_to_end(&e);
        assert!((1800..=2300).contains(&frames), "a 2x: {frames} fotogramas (deberían ser ~2000)");
        let s = e.snapshot();
        assert!(s.ended, "terminó");
        assert!((3900..=4100).contains(&(s.position_ms as i64)), "la posición sigue la canción: {}", s.position_ms);
    }

    #[test]
    fn speed_keeps_the_loudness_of_the_sound() {
        let e = Engine::new();
        e.load(5, fake(4000, 10_000), 0);
        e.set_tempo(1.5);
        e.play();
        fill(&e);
        play_frames(&e, 300);
        fill(&e);
        let out = play_frames(&e, 400);
        let mid = &out[200..600];
        assert!(mid.iter().all(|&v| (9_000..=11_000).contains(&v)), "sin huecos ni saltos de volumen");
    }

    #[test]
    fn back_to_normal_speed_keeps_playing() {
        let e = Engine::new();
        e.load(5, fake(3000, 10_000), 0);
        e.play();
        fill(&e);
        play_frames(&e, 300);
        e.set_tempo(1.5);
        play_frames(&e, 300);
        e.set_tempo(1.0);
        let out = play_frames(&e, 300);
        assert!(out.iter().all(|&v| v == 10_000), "a 1x vuelve el sonido normal");
    }
}
