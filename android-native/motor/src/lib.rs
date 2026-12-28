//! Núcleo de Stone en Rust, sin recolector de basura.
//!
//! Propio de punta a punta: `.mmpt2` (música) y `.mmpt5` (vídeo). Lo demás (MP3, M4A, FLAC, OGG, WAV, MP4, MKV…) lo
//! decodifica Android y entra en el mismo motor como otra fuente. Aquí no hay ningún códec ajeno.
//!
//! - [`mmpt2`]: sonido de `.mmpt2` y `.mmpt5` por partes desde disco (GSBI), con su ficha, portada y letra.
//! - [`mmpt5`]: vídeo de `.mmpt5` por partes (códec propio GSBV) y paso a RGBA.
//! - [`sonido`]: lo que entrega Android, puesto en el formato del motor (profundidad, canales, remuestreo, recortes).
//! - `extractor`, `ajeno`, `video_ajeno` (solo Android): `AMediaExtractor` y `AMediaCodec` como fuente del motor.
//! - [`escritor`], [`escritor_video`]: escritura de `.mmpt2` y `.mmpt5`.
//! - [`convertir`]: canción o vídeo corriente → formato propio (opcional; decodifica Android).
//! - [`etiquetas`], [`mp4meta`]: ficha, letra y portada de los archivos corrientes (solo datos, nunca el sonido).
//! - [`etiquetar`]: escribe ficha, letra y portada dentro de los archivos corrientes, sin tocar el sonido.
//! - [`tramo`]: un trozo de un archivo visto como archivo entero.
//! - [`player`]: reproductor (colchón, sin cortes entre canciones, fundidos) que alimenta la salida de sonido.
//! - [`dsp`]: ecualizador de 10 bandas, refuerzo de volumen y limitador.
//! - [`volumen`]: lo fuerte que suena cada canción y su ganancia («Igualar el volumen»).
//! - [`juntos`]: «Escuchar juntos»: la hora común y las reglas del grupo de teléfonos.
//! - [`pegado`]: mantiene lo que suena pegado a esa hora.
//! - `output` (solo Android): la salida de sonido AAudio que pide sonido al reproductor.
//! - `video` (solo Android): pinta el vídeo en la superficie al ritmo del sonido.
//! - `jni` (solo Android): el puente fino que usa Kotlin (`motor/MotorNative.kt`).

pub mod anc;
pub mod convertir;
pub mod dsp;
pub mod escritor;
pub mod escritor_video;
pub mod etiquetar;
pub mod etiquetas;
pub mod ficha;
pub mod juntos;
pub mod mmpt2;
pub mod mmpt5;
pub mod mp4meta;
pub mod pegado;
pub mod player;
pub mod sonido;
pub mod stretch;
pub mod tramo;
pub mod volumen;

#[cfg(target_os = "android")]
mod ajeno;
#[cfg(target_os = "android")]
mod extractor;
#[cfg(target_os = "android")]
mod jni;
#[cfg(target_os = "android")]
mod output;
#[cfg(target_os = "android")]
mod video;
#[cfg(target_os = "android")]
mod video_ajeno;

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
