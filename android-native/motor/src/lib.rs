//! Núcleo de Stone en Rust, sin recolector de basura.
//!
//! Stone solo reproduce sus formatos propios: `.mmpt2` (música) y `.mmpt5` (vídeo). Los formatos ajenos solo los toca
//! el convertidor (`convertidor`, del Motor de audio) para traducirlos.
//!
//! - [`mmpt2`]: sonido de `.mmpt2` y `.mmpt5` por partes desde disco (GSBI), con su ficha, portada y letra.
//! - [`mmpt5`]: vídeo de `.mmpt5` por partes (códec propio GSBV) y paso a RGBA.
//! - [`convertir`]: vídeo ajeno → `.mmpt5` (el decodificador del teléfono solo se usa aquí, para leer la fuente).
//! - [`mp4meta`]: título, fecha, portada, idioma y subtítulos del MP4 original, para la ficha del `.mmpt5`.
//! - [`player`]: reproductor (colchón, sin cortes entre canciones, fundidos) que alimenta la salida de sonido.
//! - [`dsp`]: ecualizador de 10 bandas, refuerzo de volumen y limitador.
//! - `output` (solo Android): la salida de sonido AAudio que pide sonido al reproductor.
//! - `video` (solo Android): pinta el vídeo `.mmpt5` en la superficie al ritmo del sonido.
//! - `jni` (solo Android): el puente fino que usa Kotlin (`motor/MotorNative.kt`).

pub mod anc;
pub mod convertir;
pub mod dsp;
pub mod ficha;
pub mod mmpt2;
pub mod mmpt5;
pub mod mp4meta;
pub mod player;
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
