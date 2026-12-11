//! Vídeo de los `.mmpt5`, leído por partes desde disco: cabecera, tabla y el índice de la pista `VIDF` al abrir;
//! después, cada cuadro por su desplazamiento, decodificado con el códec propio GSBV (`mmpt_core::video`).
//! El sonido del mismo archivo lo lee [`crate::mmpt2::Mmpt2Reader`] (mismos bloques AUDF y SEEK).
//!
//! Los datos vienen de fuera: todo desplazamiento se comprueba contra el archivo y el índice, y un cuadro dañado
//! devuelve error (el vídeo espera al siguiente cuadro clave), nunca un pánico.

use std::io::{Read, Seek};

use mmpt_core::video::cuadro::Cuadro;
use mmpt_core::video::gsbv::Decodificador;
use mmpt_core::video::vidf::{self, clave_antes, Cabecera, Entrada, Pie};

use crate::mmpt2::{payload_range, read_exact_at, tabla};

/// Tope de un cuadro comprimido (un cuadro I de 4K con `qp` bajo no llega).
const MAX_CUADRO: u32 = 32 * 1024 * 1024;

/// Lo que Kotlin necesita saber de un `.mmpt5` antes de ponerlo.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct InfoVideo {
    pub ancho: u32,
    pub alto: u32,
    pub cuadros: u32,
    pub duracion_ms: u64,
}

/// Pista de vídeo abierta.
pub struct Mmpt5Video<R> {
    input: R,
    pub cabecera: Cabecera,
    indice: Vec<Entrada>,
    /// Primer byte de la carga VIDF dentro del archivo.
    base: u64,
    dec: Decodificador,
    siguiente: usize,
    buf: Vec<u8>,
    /// Tras un error, se espera a un cuadro clave.
    roto: bool,
}

impl<R: Read + Seek> Mmpt5Video<R> {
    /// Abre la pista: lee cabecera, tabla, cabecera de VIDF, pie e índice.
    pub fn open(mut input: R) -> Result<Self, String> {
        let (size, entries) = tabla(&mut input)?;
        let vidf = entries.iter().copied().find(|e| e.ty == *b"VIDF").ok_or("el archivo no tiene vídeo")?;
        let (ini, fin) = payload_range(&mut input, vidf, size, b"VIDF")?;
        let largo = fin - ini;
        if largo < (vidf::LARGO_CABECERA + vidf::LARGO_PIE) as u64 {
            return Err("pista de vídeo demasiado corta".into());
        }
        let mut c = [0u8; vidf::LARGO_CABECERA];
        read_exact_at(&mut input, ini, &mut c)?;
        let cabecera = Cabecera::lee(&c).map_err(|e| e.to_string())?;
        let mut p = [0u8; vidf::LARGO_PIE];
        read_exact_at(&mut input, fin - vidf::LARGO_PIE as u64, &mut p)?;
        let pie = Pie::lee(&p, largo).map_err(|e| e.to_string())?;
        let mut idx = vec![0u8; pie.cuadros as usize * vidf::LARGO_ENTRADA];
        read_exact_at(&mut input, ini + pie.indice, &mut idx)?;
        let indice = vidf::lee_indice(&idx, &pie).map_err(|e| e.to_string())?;
        if indice.is_empty() {
            return Err("el vídeo no tiene cuadros".into());
        }
        let dec = Decodificador::new(cabecera.ancho as usize, cabecera.alto as usize).map_err(|e| e.to_string())?;
        Ok(Mmpt5Video { input, cabecera, indice, base: ini, dec, siguiente: 0, buf: Vec::new(), roto: false })
    }

    pub fn info(&self) -> InfoVideo {
        let ultimo = self.indice.last().map_or(0, |e| e.instante_us.max(0) as u64);
        // La duración llega hasta el final del último cuadro (un cuadro más según los cuadros por segundo).
        let paso = 1_000_000 * self.cabecera.fps_den.max(1) as u64 / self.cabecera.fps_num.max(1) as u64;
        InfoVideo {
            ancho: self.cabecera.ancho as u32,
            alto: self.cabecera.alto as u32,
            cuadros: self.indice.len() as u32,
            duracion_ms: (ultimo + paso.min(1_000_000)) / 1000,
        }
    }

    /// Último cuadro decodificado bien.
    pub fn ultimo(&self) -> Option<&Cuadro> {
        self.dec.cuadro()
    }

    /// Instante (µs) del siguiente cuadro, o `None` al terminar.
    pub fn instante_siguiente(&self) -> Option<i64> {
        self.indice.get(self.siguiente).map(|e| e.instante_us)
    }

    /// Prepara la decodificación desde el cuadro clave en o antes de `us`.
    pub fn salta(&mut self, us: i64) {
        self.siguiente = clave_antes(&self.indice, us).unwrap_or(0);
        self.dec.reinicia();
        self.roto = false;
    }

    /// Decodifica el siguiente cuadro. `None` al terminar; `Some(Err)` si estaba dañado (se salta hasta el
    /// siguiente cuadro clave).
    pub fn siguiente(&mut self) -> Option<Result<(i64, &Cuadro), String>> {
        loop {
            let e = *self.indice.get(self.siguiente)?;
            self.siguiente += 1;
            if self.roto && !e.clave {
                continue;
            }
            if e.largo > MAX_CUADRO {
                self.roto = true;
                return Some(Err("cuadro demasiado grande".into()));
            }
            self.buf.resize(e.largo as usize, 0);
            if let Err(err) = read_exact_at(&mut self.input, self.base + e.desplazamiento, &mut self.buf) {
                self.roto = true;
                return Some(Err(err));
            }
            self.roto = false;
            if let Err(err) = self.dec.decodifica(&self.buf) {
                self.roto = true;
                self.dec.reinicia();
                return Some(Err(err.to_string()));
            }
            return self.dec.cuadro().map(|c| Ok((e.instante_us, c)));
        }
    }
}

/// Fotograma de vista previa: el cuadro en `ms` (o el primero que se pueda decodificar después), reducido para que
/// su lado mayor no pase de `max_lado`. Devuelve `(ancho, alto, píxeles)` en ARGB de 32 bits (como `Bitmap`).
pub fn fotograma<R: Read + Seek>(input: R, ms: u64, max_lado: usize) -> Result<(usize, usize, Vec<u32>), String> {
    let mut v = Mmpt5Video::open(input)?;
    let objetivo = (ms.min(i64::MAX as u64 / 1000) * 1000) as i64;
    v.salta(objetivo);
    let mut rgba = Vec::new();
    let (mut w, mut h) = (0, 0);
    // Del cuadro clave anterior hasta el pedido; si alguno falla, el siguiente que salga bien.
    while let Some(r) = v.siguiente() {
        let Ok((us, _)) = r else { continue };
        if us < objetivo && v.instante_siguiente().is_some() {
            continue;
        }
        let Some(c) = v.ultimo() else { break };
        (w, h) = (c.ancho, c.alto);
        rgba.resize(w * h * 4, 0);
        a_rgba(c, &mut rgba, w * 4);
        break;
    }
    if rgba.is_empty() {
        return Err("ningún cuadro se pudo leer".into());
    }
    let escala = (w.max(h) as f64 / max_lado.max(1) as f64).max(1.0);
    let (sw, sh) = (((w as f64 / escala) as usize).max(1), ((h as f64 / escala) as usize).max(1));
    let mut out = Vec::with_capacity(sw * sh);
    for y in 0..sh {
        let fy = (y * h / sh).min(h - 1);
        for x in 0..sw {
            let i = (fy * w + (x * w / sw).min(w - 1)) * 4;
            out.push(0xFF00_0000 | (rgba[i] as u32) << 16 | (rgba[i + 1] as u32) << 8 | rgba[i + 2] as u32);
        }
    }
    Ok((sw, sh, out))
}

/// Matriz de color: BT.709 para vídeos HD (lado mayor de 1280 o más), BT.601 para los demás. Rango limitado.
fn coeficientes(c: &Cuadro) -> [i32; 4] {
    // (R por V, G por U, G por V, B por U), en 1/1024.
    if c.ancho.max(c.alto) >= 1280 {
        [1836, 218, 546, 2163]
    } else {
        [1634, 401, 833, 2066]
    }
}

/// Pinta el área visible del cuadro en RGBA de 8 bits: la línea `y` empieza en `y · paso` de `salida`. Las líneas
/// que no caben se dejan.
pub fn a_rgba(c: &Cuadro, salida: &mut [u8], paso: usize) {
    let [rv, gu, gv, bu] = coeficientes(c);
    for y in 0..c.alto {
        let Some(out) = salida.get_mut(y * paso..y * paso + c.ancho * 4) else { return };
        let iy = c.y.indice(0, y as isize);
        let ic = c.u.indice(0, (y / 2) as isize);
        let (ly, lu, lv) = (&c.y.datos[iy..iy + c.ancho], &c.u.datos[ic..], &c.v.datos[ic..]);
        for (x, px) in out.chunks_exact_mut(4).take(c.ancho).enumerate() {
            let yy = (ly[x] as i32 - 16) * 1192;
            let u = lu[x / 2] as i32 - 128;
            let v = lv[x / 2] as i32 - 128;
            px[0] = ((yy + rv * v + 512) >> 10).clamp(0, 255) as u8;
            px[1] = ((yy - gu * u - gv * v + 512) >> 10).clamp(0, 255) as u8;
            px[2] = ((yy + bu * u + 512) >> 10).clamp(0, 255) as u8;
            px[3] = 255;
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use convertidor::mmpt::Ficha;
    use convertidor::video::{silencio, EscritorMmpt5, Fuente};
    use mmpt_core::video::gsbv::Ajustes;
    use std::io::Cursor;

    /// `.mmpt5` de prueba: un cuadrado que se mueve, 10 cuadros/s, clave cada 5 cuadros, con 1 s de silencio.
    fn archivo(cuadros: usize) -> Vec<u8> {
        let (w, h) = (48usize, 32usize);
        let fuente = Fuente { ancho: w, alto: h, giro: 0, fps_num: 10, fps_den: 1 };
        let ficha = Ficha { titulo: "Prueba".into(), ..Default::default() };
        let mut e =
            EscritorMmpt5::empieza(Cursor::new(Vec::new()), &silencio(1000), &ficha, fuente, Ajustes { qp: 20, gop: 5 }).unwrap();
        for t in 0..cuadros {
            let mut img = vec![128u8; w * h * 3 / 2];
            for y in 4..14 {
                for x in 0..10 {
                    img[y * w + (x + t * 3) % w] = 240;
                }
            }
            e.cuadro(&img, t as i64 * 100_000).unwrap();
        }
        e.termina().unwrap().into_inner()
    }

    #[test]
    fn abre_decodifica_y_salta() {
        let mut v = Mmpt5Video::open(Cursor::new(archivo(12))).unwrap();
        assert_eq!(v.info(), InfoVideo { ancho: 48, alto: 32, cuadros: 12, duracion_ms: 1200 });
        let mut n = 0;
        while let Some(r) = v.siguiente() {
            let (t, c) = r.unwrap();
            assert_eq!(t, n * 100_000);
            assert_eq!(c.y.px(1 + n as usize * 3 % 48, 8) > 200, true);
            n += 1;
        }
        assert_eq!(n, 12);
        v.salta(720_000);
        assert_eq!(v.instante_siguiente(), Some(500_000), "empieza en el cuadro clave anterior");
        assert!(v.siguiente().unwrap().is_ok());
    }

    #[test]
    fn el_sonido_del_mismo_archivo_lo_lee_el_lector_de_audio() {
        let r = crate::mmpt2::Mmpt2Reader::open(Cursor::new(archivo(3))).unwrap();
        assert_eq!(r.format(), (1, 8000));
        assert_eq!(r.duration_ms(), 1000);
    }

    #[test]
    fn rgba_de_un_gris_y_de_un_color() {
        let mut c = Cuadro::new(4, 2);
        for p in [&mut c.y, &mut c.u, &mut c.v] {
            p.datos.fill(128);
        }
        let mut salida = vec![0u8; 4 * 4 * 2];
        a_rgba(&c, &mut salida, 16);
        assert!(salida.chunks(4).all(|p| p == [130, 130, 130, 255]));
        // Rojo puro en BT.601 limitado: Y 81, U 90, V 240.
        c.y.datos.fill(81);
        c.u.datos.fill(90);
        c.v.datos.fill(240);
        let mut px = [0u8; 16];
        a_rgba(&c, &mut px, 16);
        assert!(px[0] >= 250 && px[1] <= 5 && px[2] <= 5, "{px:?}");
    }

    #[test]
    fn no_es_video_o_esta_danado() {
        let audio = convertidor::mmpt::write_mmpt2(&silencio(100), &Ficha::default()).unwrap();
        assert!(Mmpt5Video::open(Cursor::new(audio)).is_err());
        assert!(Mmpt5Video::open(Cursor::new(Vec::new())).is_err());
        let bueno = archivo(6);
        for corte in (0..bueno.len()).step_by(97) {
            if let Ok(mut v) = Mmpt5Video::open(Cursor::new(bueno[..corte].to_vec())) {
                while v.siguiente().is_some() {}
            }
        }
        let mut s = 5u32;
        for _ in 0..400 {
            let mut m = bueno.clone();
            for _ in 0..3 {
                s ^= s << 13;
                s ^= s >> 17;
                s ^= s << 5;
                let i = s as usize % m.len();
                m[i] ^= 1 << (s % 8);
            }
            if let Ok(mut v) = Mmpt5Video::open(Cursor::new(m)) {
                let mut vueltas = 0;
                while v.siguiente().is_some() {
                    vueltas += 1;
                    assert!(vueltas < 100);
                }
            }
        }
    }

    #[test]
    fn fotograma_de_vista_previa_reducido_y_sin_panico() {
        let datos = archivo(12);
        let (w, h, px) = fotograma(Cursor::new(datos.clone()), 700, 24).unwrap();
        assert_eq!((w, h), (24, 16));
        assert_eq!(px.len(), w * h);
        assert!(px.iter().all(|p| p >> 24 == 0xFF));
        // Más allá del final: el último cuadro.
        assert!(fotograma(Cursor::new(datos.clone()), 60_000, 1000).is_ok());
        for corte in [0, 32, datos.len() / 2] {
            let _ = fotograma(Cursor::new(&datos[..corte]), 0, 64);
        }
        let mut mala = datos.clone();
        for i in (200..mala.len()).step_by(53) {
            mala[i] ^= 0xA5;
        }
        let _ = fotograma(Cursor::new(mala), 300, 64);
    }
}
