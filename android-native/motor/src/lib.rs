//! Núcleo de Stone en Rust, sin recolector de basura.
//!
//! - [`source`]: lee MP3, AAC/M4A, FLAC, OGG y WAV (symphonia) con sus etiquetas y portada.
//! - [`convert`]: convierte a `.mpt4` (códec del Motor de audio) y lee `.mpt4` con saltos precisos.
//! - [`player`]: reproductor (colchón, sin cortes entre canciones, fundidos) que alimenta la salida de sonido.
//! - [`dsp`]: ecualizador de 10 bandas, refuerzo de volumen y limitador.
//! - [`catalog`]: índice de la biblioteca convertida, en la carpeta de destino.
//! - `output` (solo Android): la salida de sonido AAudio que pide sonido al reproductor.
//! - `jni` (solo Android): el puente fino que usa Kotlin (`motor/MotorNative.kt`).

pub mod anc;
pub mod catalog;
pub mod convert;
pub mod dsp;
pub mod mmpt2;
pub mod mp4;
pub mod player;
pub mod source;
pub mod stretch;

#[cfg(target_os = "android")]
mod jni;
#[cfg(target_os = "android")]
mod output;
#[cfg(target_os = "android")]
mod video;

/// Ejecuta `f` y, si falla por dentro (un archivo dañado que rompe al lector), devuelve `fallback` en vez de cerrar
/// la app: el motor vive dentro del proceso de Stone.
pub fn guard<T>(fallback: T, f: impl FnOnce() -> T) -> T {
    std::panic::catch_unwind(std::panic::AssertUnwindSafe(f)).unwrap_or(fallback)
}

#[cfg(test)]
mod guard_tests {
    #[test]
    fn guard_catches_a_failure_instead_of_closing() {
        let prev = std::panic::take_hook();
        std::panic::set_hook(Box::new(|_| {}));
        assert_eq!(super::guard(7, || -> i32 { panic!("archivo dañado") }), 7);
        std::panic::set_hook(prev);
        assert_eq!(super::guard(7, || 1), 1);
    }
}
