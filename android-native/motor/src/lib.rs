//! Núcleo de Stone en Rust, sin recolector de basura.
//!
//! - [`source`]: lee MP3, AAC/M4A, FLAC, OGG y WAV (symphonia) con sus etiquetas y portada.
//! - [`convert`]: convierte a `.mpt4` (códec del Motor de audio) y lee `.mpt4` con saltos precisos.
//! - [`catalog`]: índice de la biblioteca convertida, en la carpeta de destino.
//! - `jni` (solo Android): el puente fino que usa Kotlin (`motor/MotorNative.kt`).

pub mod catalog;
pub mod convert;
pub mod source;

#[cfg(target_os = "android")]
mod jni;
