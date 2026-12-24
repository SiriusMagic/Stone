//! Envoltura mínima del lector de contenedores de Android (`AMediaExtractor`): qué pistas trae un archivo y sus
//! paquetes sin decodificar. El crate `ndk` no lo ofrece. Todo lo ajeno (MP3, M4A, FLAC, OGG, WAV, MP4, MKV…) entra por
//! aquí: Stone no lleva lectores ni códecs de esos formatos.

use std::fs::File;
use std::mem::MaybeUninit;
use std::os::fd::AsRawFd;
use std::ptr::NonNull;

use ndk::media::media_format::MediaFormat;
use ndk_sys as ffi;

/// Un archivo, o la parte de un archivo (`inicio`, `largo`) que da un proveedor de contenido.
pub struct Tramo {
    pub archivo: File,
    pub inicio: u64,
    pub largo: u64,
}

impl Tramo {
    /// `largo` negativo o cero: hasta el final.
    pub fn new(archivo: File, inicio: i64, largo: i64) -> Option<Tramo> {
        let total = archivo.metadata().ok()?.len();
        let inicio = u64::try_from(inicio).ok()?;
        let quedan = total.checked_sub(inicio).filter(|&n| n > 0)?;
        let largo = u64::try_from(largo).ok().filter(|&n| n > 0).map_or(quedan, |n| n.min(quedan));
        Some(Tramo { archivo, inicio, largo })
    }

    /// Lector acotado al tramo. Comparte la posición con el archivo: no usarlo a la vez que un [`Extractor`].
    pub fn lector(&self) -> std::io::Result<crate::tramo::Acotado<File>> {
        crate::tramo::Acotado::new(self.archivo.try_clone()?, self.inicio, self.largo)
    }
}

pub struct Extractor(NonNull<ffi::AMediaExtractor>);

impl Extractor {
    pub fn abre(t: &Tramo) -> Option<Extractor> {
        // SAFETY: `new` devuelve un objeto propio (o nulo); `setDataSourceFd` duplica el descriptor, que sigue siendo
        // nuestro.
        unsafe {
            let ex = Extractor(NonNull::new(ffi::AMediaExtractor_new())?);
            let ok = ffi::AMediaExtractor_setDataSourceFd(ex.0.as_ptr(), t.archivo.as_raw_fd(), t.inicio as i64, t.largo as i64);
            (ok == ffi::media_status_t::AMEDIA_OK).then_some(ex)
        }
    }

    /// Formato de cada pista, en orden.
    pub fn pistas(&self) -> Vec<MediaFormat> {
        // SAFETY: índices dentro de la cuenta; cada formato devuelto es nuestro y `MediaFormat` lo libera.
        unsafe {
            (0..ffi::AMediaExtractor_getTrackCount(self.0.as_ptr()).min(64))
                .map(|i| NonNull::new(ffi::AMediaExtractor_getTrackFormat(self.0.as_ptr(), i)).map_or_else(MediaFormat::new, |p| MediaFormat::from_ptr(p)))
                .collect()
        }
    }

    pub fn elige(&self, pista: usize) -> bool {
        // SAFETY: Android comprueba el índice.
        unsafe { ffi::AMediaExtractor_selectTrack(self.0.as_ptr(), pista) == ffi::media_status_t::AMEDIA_OK }
    }

    /// Copia el siguiente paquete en `destino` y avanza: (bytes, instante en µs). `None` al terminar.
    pub fn paquete(&self, destino: &mut [MaybeUninit<u8>]) -> Option<(usize, i64)> {
        // SAFETY: Android escribe como mucho `destino.len()` bytes en `destino`.
        unsafe {
            let n = ffi::AMediaExtractor_readSampleData(self.0.as_ptr(), destino.as_mut_ptr().cast(), destino.len());
            let pts = ffi::AMediaExtractor_getSampleTime(self.0.as_ptr());
            if n < 0 && pts < 0 {
                return None;
            }
            ffi::AMediaExtractor_advance(self.0.as_ptr());
            // Un paquete que no cabe o no se lee se salta: el resto del archivo puede estar bien.
            Some((usize::try_from(n).unwrap_or(0).min(destino.len()), pts))
        }
    }

    /// Va al punto de entrada anterior a `us` (o al más cercano que haya).
    pub fn salta(&self, us: i64) {
        // SAFETY: llamada simple sobre un objeto vivo.
        unsafe { ffi::AMediaExtractor_seekTo(self.0.as_ptr(), us.max(0), ffi::SeekMode::AMEDIAEXTRACTOR_SEEK_PREVIOUS_SYNC) };
    }
}

impl Drop for Extractor {
    fn drop(&mut self) {
        // SAFETY: se libera una sola vez.
        unsafe { ffi::AMediaExtractor_delete(self.0.as_ptr()) };
    }
}

/// Texto `mime` de una pista.
pub fn mime(f: &mut MediaFormat) -> String {
    f.str("mime").unwrap_or_default().to_owned()
}
