//! Un trozo de un archivo visto como si fuera el archivo entero: los proveedores de contenido de Android pueden dar un
//! descriptor que empieza a mitad de otro archivo.

use std::io::{Read, Result, Seek, SeekFrom};

pub struct Acotado<R> {
    dentro: R,
    inicio: u64,
    largo: u64,
    pos: u64,
}

impl<R: Read + Seek> Acotado<R> {
    pub fn new(mut dentro: R, inicio: u64, largo: u64) -> Result<Self> {
        dentro.seek(SeekFrom::Start(inicio))?;
        Ok(Acotado { dentro, inicio, largo, pos: 0 })
    }
}

impl<R: Read> Read for Acotado<R> {
    fn read(&mut self, buf: &mut [u8]) -> Result<usize> {
        let quedan = self.largo.saturating_sub(self.pos).min(buf.len() as u64) as usize;
        let n = self.dentro.read(&mut buf[..quedan])?;
        self.pos += n as u64;
        Ok(n)
    }
}

impl<R: Seek> Seek for Acotado<R> {
    fn seek(&mut self, a: SeekFrom) -> Result<u64> {
        let nueva = match a {
            SeekFrom::Start(n) => Some(n),
            SeekFrom::End(d) => self.largo.checked_add_signed(d),
            SeekFrom::Current(d) => self.pos.checked_add_signed(d),
        };
        let fuera = || std::io::Error::from(std::io::ErrorKind::InvalidInput);
        let nueva = nueva.ok_or_else(fuera)?;
        self.dentro.seek(SeekFrom::Start(self.inicio.checked_add(nueva).ok_or_else(fuera)?))?;
        self.pos = nueva;
        Ok(nueva)
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::io::Cursor;

    #[test]
    fn solo_se_ve_el_tramo() {
        let mut a = Acotado::new(Cursor::new(b"xxxHOLAyyy".to_vec()), 3, 4).unwrap();
        let mut s = String::new();
        a.read_to_string(&mut s).unwrap();
        assert_eq!(s, "HOLA");
        assert_eq!(a.seek(SeekFrom::End(-2)).unwrap(), 2);
        s.clear();
        a.read_to_string(&mut s).unwrap();
        assert_eq!(s, "LA");
        assert!(a.seek(SeekFrom::Current(-9)).is_err());
        a.seek(SeekFrom::Start(50)).unwrap();
        assert_eq!(a.read(&mut [0; 4]).unwrap(), 0);
    }

    #[test]
    fn un_mmpt2_a_mitad_de_otro_archivo_se_abre_igual() {
        let pcm = mmpt_core::gosbi::Pcm { sample_rate: 8000, channels: 1, bits: 16, samples: vec![7; 8000] };
        let bytes = crate::escritor::write_mmpt2(&pcm, &Default::default()).unwrap();
        let mut archivo = vec![9; 1000];
        archivo.extend(&bytes);
        archivo.extend([9; 500]);
        let a = Acotado::new(Cursor::new(archivo), 1000, bytes.len() as u64).unwrap();
        let mut r = crate::mmpt2::Mmpt2Reader::open(a).unwrap();
        assert_eq!(r.duration_ms(), 1000);
        assert_eq!(r.next_block().unwrap().unwrap()[0], 7);
    }
}
