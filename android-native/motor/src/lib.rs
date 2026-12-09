//! Núcleo de Stone en Rust, sin recolector de basura.
//!
//! - [`source`]: lee MP3, AAC/M4A, FLAC, OGG y WAV (symphonia) con sus etiquetas y portada.
//! - [`convert`]: convierte a `.mpt4` (códec del Motor de audio) y lee `.mpt4` con saltos precisos.
//! - [`player`]: reproductor (colchón, sin cortes entre canciones, fundidos) que alimenta la salida de sonido.
//! - [`dsp`]: ecualizador de 10 bandas, refuerzo de volumen y limitador.
//! - [`catalog`]: índice de la biblioteca convertida, en la carpeta de destino.
//! - `output` (solo Android): la salida de sonido AAudio que pide sonido al reproductor.
//! - `jni` (solo Android): el puente fino que usa Kotlin (`motor/MotorNative.kt`).

pub mod catalog;
pub mod convert;
pub mod dsp;
pub mod player;
pub mod source;

#[cfg(target_os = "android")]
mod jni;
#[cfg(target_os = "android")]
mod output;
