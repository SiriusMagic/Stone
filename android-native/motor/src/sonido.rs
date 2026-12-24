//! Lo que llega del decodificador de Android, puesto en el formato del motor. Parte pura (se prueba sin teléfono):
//! muestras de 8, 16, 24 y 32 bits o de coma flotante, mezcla a estéreo, remuestreo, cambio de formato a mitad, salto
//! exacto y recorte del silencio que añade el codificador (MP3, AAC).

use std::collections::VecDeque;

use crate::player::Pcm;

/// Cómo vienen las muestras (`pcm-encoding` de Android).
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Muestra {
    U8,
    I16,
    I24,
    I32,
    F32,
}

impl Muestra {
    /// Código de `AudioFormat.ENCODING_PCM_*`. Sin declarar, Android entrega 16 bits.
    pub fn de_android(codigo: Option<i32>) -> Option<Muestra> {
        match codigo {
            None | Some(0) | Some(2) => Some(Muestra::I16),
            Some(3) => Some(Muestra::U8),
            Some(4) => Some(Muestra::F32),
            Some(21) => Some(Muestra::I24),
            Some(22) => Some(Muestra::I32),
            _ => None,
        }
    }

    pub fn bytes(self) -> usize {
        match self {
            Muestra::U8 => 1,
            Muestra::I16 => 2,
            Muestra::I24 => 3,
            Muestra::I32 | Muestra::F32 => 4,
        }
    }

    fn f32(self, b: &[u8]) -> f32 {
        match self {
            Muestra::U8 => (b[0] as f32 - 128.0) / 128.0,
            Muestra::I16 => i16::from_le_bytes([b[0], b[1]]) as f32 / 32_768.0,
            Muestra::I24 => (i32::from_le_bytes([0, b[0], b[1], b[2]]) >> 8) as f32 / 8_388_608.0,
            Muestra::I32 => i32::from_le_bytes([b[0], b[1], b[2], b[3]]) as f32 / 2_147_483_648.0,
            Muestra::F32 => f32::from_le_bytes([b[0], b[1], b[2], b[3]]),
        }
    }
}

/// Formato de un trozo de sonido.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct Formato {
    pub muestra: Muestra,
    pub frecuencia: u32,
    pub canales: u16,
}

/// Muestra de salida: 16 bits para sonar, 24 bits (en `i32`) para convertir.
pub trait Salida: Copy {
    fn de_f32(v: f32) -> Self;
    /// Conversión directa, sin pasar por coma flotante cuando se puede.
    fn directa(m: Muestra, b: &[u8]) -> Self;
}

impl Salida for i16 {
    fn de_f32(v: f32) -> i16 {
        (v * 32_768.0).round().clamp(-32_768.0, 32_767.0) as i16
    }
    fn directa(m: Muestra, b: &[u8]) -> i16 {
        if m == Muestra::I16 { i16::from_le_bytes([b[0], b[1]]) } else { Self::de_f32(m.f32(b)) }
    }
}

/// 24 bits con signo.
impl Salida for i32 {
    fn de_f32(v: f32) -> i32 {
        (v * 8_388_608.0).round().clamp(-8_388_608.0, 8_388_607.0) as i32
    }
    fn directa(m: Muestra, b: &[u8]) -> i32 {
        match m {
            Muestra::I16 => (i16::from_le_bytes([b[0], b[1]]) as i32) << 8,
            Muestra::I24 => i32::from_le_bytes([0, b[0], b[1], b[2]]) >> 8,
            Muestra::I32 => i32::from_le_bytes([b[0], b[1], b[2], b[3]]) >> 8,
            _ => Self::de_f32(m.f32(b)),
        }
    }
}

/// Mezcla `de` canales a `a` (1 o 2). El orden es el de Android: izquierda, derecha, centro, graves, traseros, lados.
/// Los pesos suman uno: mezclar nunca satura.
fn mezcla(entrada: &[f32], de: usize, a: usize, out: &mut Vec<f32>) {
    const M: f32 = std::f32::consts::FRAC_1_SQRT_2;
    let pesos: &[(f32, f32)] = match de {
        3 => &[(1.0, 0.0), (0.0, 1.0), (M, M)],
        4 => &[(1.0, 0.0), (0.0, 1.0), (M, 0.0), (0.0, M)],
        5 => &[(1.0, 0.0), (0.0, 1.0), (M, M), (M, 0.0), (0.0, M)],
        6 => &[(1.0, 0.0), (0.0, 1.0), (M, M), (0.0, 0.0), (M, 0.0), (0.0, M)],
        7 => &[(1.0, 0.0), (0.0, 1.0), (M, M), (0.0, 0.0), (0.5, 0.5), (M, 0.0), (0.0, M)],
        8 => &[(1.0, 0.0), (0.0, 1.0), (M, M), (0.0, 0.0), (M, 0.0), (0.0, M), (M, 0.0), (0.0, M)],
        _ => &[],
    };
    for f in entrada.chunks_exact(de) {
        let (l, r) = match (de, a) {
            (1, _) => (f[0], f[0]),
            (2, _) => (f[0], f[1]),
            _ if pesos.is_empty() => {
                // Disposición desconocida: canales pares a la izquierda, impares a la derecha.
                let media = |i: usize| f.iter().skip(i).step_by(2).sum::<f32>() / (de - i).div_ceil(2) as f32;
                (media(0), media(1))
            }
            _ => {
                let suma = pesos.iter().map(|p| p.0).sum::<f32>();
                let (l, r) = f.iter().zip(pesos).fold((0.0, 0.0), |(l, r), (&x, p)| (l + x * p.0, r + x * p.1));
                (l / suma, r / suma)
            }
        };
        if a == 1 {
            out.push((l + r) / 2.0);
        } else {
            out.extend([l, r]);
        }
    }
}

/// Mitad del núcleo del remuestreo, en muestras de la frecuencia más baja.
const MEDIO: usize = 16;
/// Tope de fases guardadas; entre dos se interpola.
const MAX_FASES: usize = 1024;

/// Remuestreo por partes con un seno cardinal y ventana de Blackman. La posición es exacta (entera): no se desvía.
struct Remuestreo {
    canales: usize,
    /// Frecuencias divididas por su máximo común divisor.
    de: u64,
    a: u64,
    medio: usize,
    fases: usize,
    /// `fases + 1` filas de `2 · medio` coeficientes.
    tabla: Vec<f32>,
    /// Entrada pendiente (intercalada); empieza con `medio − 1` ceros.
    historia: Vec<f32>,
    /// Posición de la siguiente salida, en `1/a` muestras desde el principio de `historia` útil.
    pos: u64,
}

impl Remuestreo {
    fn new(de: u32, a: u32, canales: usize) -> Self {
        let mcd = |mut x: u64, mut y: u64| { while y != 0 { (x, y) = (y, x % y); } x.max(1) };
        let (de, a) = (de.max(1) as u64, a.max(1) as u64);
        let d = mcd(de, a);
        let corte = (a as f64 / de as f64).min(1.0);
        let medio = (MEDIO as f64 / corte).ceil() as usize;
        let fases = ((a / d) as usize).min(MAX_FASES);
        let mut tabla = Vec::with_capacity((fases + 1) * medio * 2);
        for f in 0..=fases {
            let frac = f as f64 / fases as f64;
            let fila: Vec<f64> = (0..medio * 2).map(|k| {
                let x = k as f64 - (medio as f64 - 1.0) - frac;
                let t = std::f64::consts::PI * x * corte;
                let seno = if t.abs() < 1e-9 { 1.0 } else { t.sin() / t };
                let v = std::f64::consts::PI * x / medio as f64;
                seno * if x.abs() >= medio as f64 { 0.0 } else { 0.42 + 0.5 * v.cos() + 0.08 * (2.0 * v).cos() }
            }).collect();
            let suma: f64 = fila.iter().sum();
            tabla.extend(fila.iter().map(|v| (v / suma) as f32));
        }
        Remuestreo { canales, de: de / d, a: a / d, medio, fases, tabla, historia: vec![0.0; (medio - 1) * canales], pos: 0 }
    }

    fn reinicia(&mut self) {
        self.historia.clear();
        self.historia.resize((self.medio - 1) * self.canales, 0.0);
        self.pos = 0;
    }

    fn mete(&mut self, entrada: &[f32], out: &mut Vec<f32>) {
        self.historia.extend_from_slice(entrada);
        let ch = self.canales;
        let largo = self.medio * 2;
        let total = self.historia.len() / ch;
        loop {
            let base = (self.pos / self.a) as usize;
            if base + largo > total {
                break;
            }
            let fase = (self.pos % self.a) as f64 / self.a as f64 * self.fases as f64;
            let (fila, resto) = (fase as usize, (fase - fase.floor()) as f32);
            let (a, b) = (&self.tabla[fila * largo..(fila + 1) * largo], &self.tabla[(fila + 1) * largo..(fila + 2) * largo]);
            let ventana = &self.historia[base * ch..(base + largo) * ch];
            for c in 0..ch {
                let mut s = 0.0;
                for (k, f) in ventana.chunks_exact(ch).enumerate() {
                    s += f[c] * (a[k] + (b[k] - a[k]) * resto);
                }
                out.push(s);
            }
            self.pos += self.de;
        }
        let gastado = ((self.pos / self.a) as usize).min(total);
        self.historia.drain(..gastado * ch);
        self.pos -= gastado as u64 * self.a;
    }

    /// Saca lo que queda dentro (el final de la canción).
    fn acaba(&mut self, out: &mut Vec<f32>) {
        self.mete(&vec![0.0; self.medio * self.canales], out);
        self.reinicia();
    }
}

/// Pone cualquier formato en el de destino (`frecuencia`, 1 o 2 canales), aunque cambie a mitad.
pub struct Normalizador {
    destino: (u32, u8),
    origen: Option<(u32, u16)>,
    remuestreo: Option<Remuestreo>,
    flotante: Vec<f32>,
    mezclado: Vec<f32>,
}

impl Normalizador {
    pub fn new(frecuencia: u32, canales: u8) -> Self {
        Normalizador { destino: (frecuencia, canales.clamp(1, 2)), origen: None, remuestreo: None, flotante: Vec::new(), mezclado: Vec::new() }
    }

    pub fn reinicia(&mut self) {
        if let Some(r) = self.remuestreo.as_mut() {
            r.reinicia();
        }
    }

    pub fn pasa<T: Salida>(&mut self, datos: &[u8], f: Formato, out: &mut Vec<T>) {
        let (canales, bytes) = (f.canales.max(1) as usize, f.muestra.bytes());
        let datos = &datos[..datos.len() - datos.len() % (canales * bytes)];
        if self.origen != Some((f.frecuencia, f.canales)) {
            self.acaba(out); // lo que quedaba del formato anterior
            self.origen = Some((f.frecuencia, f.canales));
            self.remuestreo = (f.frecuencia != self.destino.0)
                .then(|| Remuestreo::new(f.frecuencia, self.destino.0, self.destino.1 as usize));
        }
        if self.remuestreo.is_none() && canales == self.destino.1 as usize {
            out.extend(datos.chunks_exact(bytes).map(|b| T::directa(f.muestra, b)));
            return;
        }
        self.flotante.clear();
        self.flotante.extend(datos.chunks_exact(bytes).map(|b| f.muestra.f32(b)));
        self.mezclado.clear();
        mezcla(&self.flotante, canales, self.destino.1 as usize, &mut self.mezclado);
        match self.remuestreo.as_mut() {
            Some(r) => {
                let mut v = Vec::new();
                r.mete(&self.mezclado, &mut v);
                out.extend(v.into_iter().map(T::de_f32));
            }
            None => out.extend(self.mezclado.iter().map(|&v| T::de_f32(v))),
        }
    }

    pub fn acaba<T: Salida>(&mut self, out: &mut Vec<T>) {
        if let Some(r) = self.remuestreo.as_mut() {
            let mut v = Vec::new();
            r.acaba(&mut v);
            out.extend(v.into_iter().map(T::de_f32));
        }
    }
}

/// Junta los trozos que entrega Android: normaliza, recorta el retardo del codificador al principio y su relleno al
/// final, y tras un salto descarta lo anterior al instante pedido (el salto es exacto a la muestra).
pub struct Montaje<T: Salida> {
    norma: Normalizador,
    frecuencia: u32,
    canales: usize,
    retardo: u64,
    /// Parte del retardo (µs) que Android ya descontó en los tiempos del archivo: un M4A puede empezar en −23 ms.
    descontado: i64,
    /// Muestras del final que se retienen hasta saber si son las últimas.
    cola: usize,
    /// Tras un salto: instante (µs, en el tiempo del archivo) desde el que vale el sonido.
    objetivo: Option<i64>,
    saltar: usize,
    espera: VecDeque<T>,
}

impl<T: Salida> Montaje<T> {
    /// `retardo` y `relleno`: fotogramas que el codificador añadió al principio y al final (0 si no se sabe).
    pub fn new(frecuencia: u32, canales: u8, retardo: u32, relleno: u32) -> Self {
        let canales = canales.clamp(1, 2);
        // Más de medio segundo no es el retardo de ningún códec: es un dato roto.
        let cuerdo = |n: u32| if n <= frecuencia / 2 { n } else { 0 };
        Montaje {
            norma: Normalizador::new(frecuencia, canales),
            frecuencia,
            canales: canales as usize,
            retardo: cuerdo(retardo) as u64,
            descontado: 0,
            cola: cuerdo(relleno) as usize * canales as usize,
            objetivo: None,
            saltar: cuerdo(retardo) as usize,
            espera: VecDeque::new(),
        }
    }

    fn retardo_us(&self) -> i64 {
        (self.retardo * 1_000_000 / self.frecuencia.max(1) as u64) as i64
    }

    /// Instante del archivo en que empieza su primer trozo: si es negativo, el retardo ya está descontado en los tiempos.
    pub fn empieza_en(&mut self, pts_us: i64) {
        self.descontado = pts_us.saturating_neg().clamp(0, self.retardo_us());
    }

    /// Prepara un salto al instante `us` de la canción; devuelve el instante del archivo que hay que alcanzar.
    pub fn salta(&mut self, us: i64) -> i64 {
        self.norma.reinicia();
        self.espera.clear();
        self.saltar = 0;
        let en_archivo = us.max(0) + self.retardo_us() - self.descontado;
        self.objetivo = Some(en_archivo);
        en_archivo
    }

    /// Un trozo decodificado que empieza en `pts_us`; añade a `out` lo que ya es seguro que suena.
    pub fn trozo(&mut self, pts_us: i64, datos: &[u8], formato: Formato, out: &mut Vec<T>) {
        if let Some(objetivo) = self.objetivo.take() {
            let faltan = (objetivo - pts_us).max(0) as u64;
            self.saltar = ((faltan * self.frecuencia as u64 + 500_000) / 1_000_000) as usize;
        }
        let mut nuevo = Vec::new();
        self.norma.pasa(datos, formato, &mut nuevo);
        self.anade(nuevo, out);
    }

    fn anade(&mut self, nuevo: Vec<T>, out: &mut Vec<T>) {
        let fuera = self.saltar.min(nuevo.len() / self.canales);
        self.saltar -= fuera;
        let util = &nuevo[fuera * self.canales..];
        if self.cola == 0 {
            out.extend_from_slice(util);
            return;
        }
        self.espera.extend(util);
        let listo = self.espera.len().saturating_sub(self.cola);
        out.extend(self.espera.drain(..listo));
    }

    /// Se acabó el archivo: sale lo pendiente y se tira el relleno.
    pub fn fin(&mut self, out: &mut Vec<T>) {
        let mut resto = Vec::new();
        self.norma.acaba(&mut resto);
        self.anade(resto, out);
        self.espera.clear();
    }
}

/// Silencio de `ms`: el reloj de un vídeo sin sonido (o cuyo sonido no lee este teléfono).
pub struct Silencio {
    total: u64,
    pos: u64,
}

impl Silencio {
    const HZ: u64 = 48_000;

    pub fn new(ms: u64) -> Self {
        Silencio { total: ms.max(1) * Self::HZ / 1000, pos: 0 }
    }
}

impl Pcm for Silencio {
    fn sample_rate(&self) -> u32 { Self::HZ as u32 }
    fn channels(&self) -> u8 { 2 }
    fn duration_ms(&self) -> u64 { self.total * 1000 / Self::HZ }
    fn next(&mut self) -> Option<Vec<i16>> {
        let n = (self.total - self.pos).min(4096);
        self.pos += n;
        (n > 0).then(|| vec![0; n as usize * 2])
    }
    fn seek(&mut self, ms: u64) -> u64 {
        self.pos = (ms * Self::HZ / 1000).min(self.total);
        self.pos * 1000 / Self::HZ
    }
}

/// ¿Puede `nuevo` (Hz, canales) entrar detrás de `actual` sin volver a abrir la salida y sin perder calidad apreciable?
/// Bajar mucho la frecuencia o pasar de estéreo a mono sí se notaría: entonces se reabre la salida.
pub fn encaja(actual: (u32, u8), nuevo: (u32, u8)) -> bool {
    actual == nuevo || (actual.0 >= 44_100 && nuevo.0 <= 48_000 && nuevo.0 > 0 && actual.1 >= nuevo.1)
}

/// Una fuente puesta en otro formato, para que entre sin silencio detrás de la que suena.
pub struct Adaptado {
    fuente: Box<dyn Pcm>,
    formato: (u32, u8),
    norma: Normalizador,
    acabado: bool,
}

impl Adaptado {
    pub fn new(fuente: Box<dyn Pcm>, formato: (u32, u8)) -> Self {
        Adaptado { fuente, formato, norma: Normalizador::new(formato.0, formato.1), acabado: false }
    }
}

impl Pcm for Adaptado {
    fn sample_rate(&self) -> u32 { self.formato.0 }
    fn channels(&self) -> u8 { self.formato.1 }
    fn duration_ms(&self) -> u64 { self.fuente.duration_ms() }
    fn next(&mut self) -> Option<Vec<i16>> {
        let mut out = Vec::new();
        while out.is_empty() {
            if self.acabado {
                return None;
            }
            match self.fuente.next() {
                Some(v) => {
                    let bytes: Vec<u8> = v.iter().flat_map(|s| s.to_le_bytes()).collect();
                    let f = Formato { muestra: Muestra::I16, frecuencia: self.fuente.sample_rate(), canales: self.fuente.channels() as u16 };
                    self.norma.pasa(&bytes, f, &mut out);
                }
                None => {
                    self.acabado = true;
                    self.norma.acaba(&mut out);
                }
            }
        }
        Some(out)
    }
    fn seek(&mut self, ms: u64) -> u64 {
        self.acabado = false;
        self.norma.reinicia();
        self.fuente.seek(ms)
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    const S16: fn(u32, u16) -> Formato = |f, c| Formato { muestra: Muestra::I16, frecuencia: f, canales: c };

    fn bytes(v: &[i16]) -> Vec<u8> {
        v.iter().flat_map(|s| s.to_le_bytes()).collect()
    }

    fn tono(hz: f64, frecuencia: u32, n: usize) -> Vec<i16> {
        (0..n).map(|i| ((i as f64 * hz * std::f64::consts::TAU / frecuencia as f64).sin() * 16_000.0) as i16).collect()
    }

    #[test]
    fn todas_las_profundidades_dan_el_mismo_valor() {
        let casos: [(Muestra, Vec<u8>); 5] = [
            (Muestra::U8, vec![192]),
            (Muestra::I16, 16_384i16.to_le_bytes().to_vec()),
            (Muestra::I24, vec![0, 0, 0x40]),
            (Muestra::I32, (1i32 << 30).to_le_bytes().to_vec()),
            (Muestra::F32, 0.5f32.to_le_bytes().to_vec()),
        ];
        for (m, b) in casos {
            assert_eq!(<i16 as Salida>::directa(m, &b), 16_384, "{m:?}");
            assert_eq!(<i32 as Salida>::directa(m, &b), 4_194_304, "{m:?}");
            assert_eq!(m.bytes(), b.len());
        }
        assert_eq!(<i16 as Salida>::directa(Muestra::F32, &2f32.to_le_bytes()), i16::MAX, "se recorta, no da la vuelta");
        assert_eq!(<i16 as Salida>::directa(Muestra::F32, &f32::NAN.to_le_bytes()), 0);
        assert_eq!(<i32 as Salida>::directa(Muestra::I24, &[0xFF, 0xFF, 0xFF]), -1);
        assert_eq!(Muestra::de_android(Some(99)), None);
        assert_eq!(Muestra::de_android(None), Some(Muestra::I16));
    }

    #[test]
    fn el_mismo_formato_pasa_sin_tocar_una_muestra() {
        let v: Vec<i16> = (0..2000).map(|i| (i * 31 % 65_536 - 32_768) as i16).collect();
        let mut out: Vec<i16> = Vec::new();
        Normalizador::new(44_100, 2).pasa(&bytes(&v), S16(44_100, 2), &mut out);
        assert_eq!(out, v);
    }

    #[test]
    fn cinco_punto_uno_a_estereo_no_satura_y_conserva_el_centro() {
        let mut out: Vec<i16> = Vec::new();
        Normalizador::new(48_000, 2).pasa(&bytes(&[32_767; 6]), S16(48_000, 6), &mut out);
        assert_eq!(out, vec![32_767, 32_767]);
        out.clear();
        Normalizador::new(48_000, 2).pasa(&bytes(&[0, 0, 20_000, 0, 0, 0]), S16(48_000, 6), &mut out);
        assert!(out[0] > 5000 && out[0] == out[1], "la voz del centro se oye en los dos lados");
        for c in 1..=12u16 {
            out.clear();
            Normalizador::new(48_000, 2).pasa(&bytes(&vec![1000; c as usize * 10]), S16(48_000, c), &mut out);
            assert_eq!(out.len(), 20, "{c} canales");
        }
    }

    #[test]
    fn remuestrear_conserva_el_tono_y_la_duracion() {
        for (de, a) in [(44_100, 48_000), (48_000, 44_100), (22_050, 44_100), (96_000, 48_000), (8000, 48_000), (11_025, 48_000)] {
            let v = tono(440.0, de, de as usize);
            let mut n = Normalizador::new(a, 1);
            let mut out: Vec<i16> = Vec::new();
            for t in v.chunks(777) {
                n.pasa(&bytes(t), S16(de, 1), &mut out);
            }
            n.acaba(&mut out);
            assert!((out.len() as i64 - a as i64).abs() <= 2, "{de}→{a}: {} muestras", out.len());
            // Mismo tono, misma fase: error muy pequeño en todo el centro.
            let esperado = tono(440.0, a, a as usize);
            let error = (500..a as usize - 500).map(|i| (out[i] as i32 - esperado[i] as i32).abs()).max().unwrap();
            assert!(error < 60, "{de}→{a}: error {error}");
        }
    }

    #[test]
    fn el_formato_puede_cambiar_a_mitad() {
        let mut n = Normalizador::new(44_100, 2);
        let mut out: Vec<i16> = Vec::new();
        n.pasa(&bytes(&[100; 882]), S16(44_100, 2), &mut out);
        n.pasa(&bytes(&[100; 480]), S16(48_000, 1), &mut out);
        n.pasa(&bytes(&[100; 882]), S16(44_100, 2), &mut out);
        n.acaba(&mut out);
        assert!((out.len() as i32 / 2 - (441 + 441 + 441)).abs() <= 2, "{}", out.len() / 2);
        assert_eq!((out[0], *out.last().unwrap()), (100, 100));
    }

    #[test]
    fn recorta_el_retardo_y_el_relleno_del_codificador() {
        // 100 de retardo, 1000 de música, 50 de relleno.
        let archivo: Vec<i16> = (0..1150).map(|i| if (100..1100).contains(&i) { i as i16 } else { -1 }).collect();
        let mut m: Montaje<i16> = Montaje::new(1000, 1, 100, 50);
        let mut out = Vec::new();
        for (i, t) in archivo.chunks(37).enumerate() {
            m.trozo(i as i64 * 37_000, &bytes(t), S16(1000, 1), &mut out);
        }
        m.fin(&mut out);
        assert_eq!(out, (100..1100).map(|i| i as i16).collect::<Vec<_>>());
        // Un dato absurdo no se come la canción.
        let mut m: Montaje<i16> = Montaje::new(1000, 1, 900_000, 900_000);
        let mut out = Vec::new();
        m.trozo(0, &bytes(&[5; 10]), S16(1000, 1), &mut out);
        m.fin(&mut out);
        assert_eq!(out.len(), 10);
    }

    #[test]
    fn el_salto_es_exacto() {
        let mut m: Montaje<i16> = Montaje::new(1000, 1, 100, 0);
        // Se pide el ms 500 de la canción = 600 del archivo; el lector solo puede empezar en 580.
        assert_eq!(m.salta(500_000), 600_000);
        let mut out = Vec::new();
        m.trozo(580_000, &bytes(&(580..590).collect::<Vec<i16>>()), S16(1000, 1), &mut out);
        assert!(out.is_empty());
        m.trozo(590_000, &bytes(&(590..620).collect::<Vec<i16>>()), S16(1000, 1), &mut out);
        assert_eq!((out[0], out.len()), (600, 20));
    }

    #[test]
    fn el_retardo_no_se_descuenta_dos_veces() {
        // Android 11 entrega un M4A empezando en −100 y además declara 100 de retardo.
        let mut m: Montaje<i16> = Montaje::new(1000, 1, 100, 0);
        m.empieza_en(-100_000);
        let mut out = Vec::new();
        m.trozo(-100_000, &bytes(&(0..300).collect::<Vec<i16>>()), S16(1000, 1), &mut out);
        assert_eq!((out[0], out.len()), (100, 200));
        assert_eq!(m.salta(500_000), 500_000);
        // Sin descontar (otros Android, MP3) sigue igual; un inicio absurdo no se cree.
        m.empieza_en(0);
        assert_eq!(m.salta(500_000), 600_000);
        m.empieza_en(i64::MIN);
        assert_eq!(m.salta(500_000), 500_000);
    }

    #[test]
    fn silencio_y_encaje() {
        let mut s = Silencio::new(1000);
        let mut n = 0;
        while let Some(v) = s.next() { n += v.len() / 2; }
        assert_eq!((n, s.duration_ms(), s.seek(400)), (48_000, 1000, 400));
        assert!(encaja((44_100, 2), (48_000, 2)) && encaja((48_000, 2), (22_050, 1)));
        assert!(!encaja((8000, 1), (44_100, 2)) && !encaja((44_100, 1), (44_100, 2)) && !encaja((44_100, 2), (96_000, 2)));
    }

    #[test]
    fn adaptado_dura_lo_mismo() {
        struct Uno(usize);
        impl Pcm for Uno {
            fn sample_rate(&self) -> u32 { 22_050 }
            fn channels(&self) -> u8 { 1 }
            fn duration_ms(&self) -> u64 { 1000 }
            fn next(&mut self) -> Option<Vec<i16>> {
                let n = (22_050 - self.0).min(1000);
                self.0 += n;
                (n > 0).then(|| vec![1000; n])
            }
            fn seek(&mut self, ms: u64) -> u64 { self.0 = (ms * 22_050 / 1000) as usize; ms }
        }
        let mut a = Adaptado::new(Box::new(Uno(0)), (44_100, 2));
        let mut n = 0;
        while let Some(v) = a.next() { n += v.len() / 2; }
        assert!((n as i32 - 44_100).abs() <= 2, "{n}");
        assert_eq!(a.seek(500), 500);
        assert!(a.next().is_some(), "tras terminar se puede volver atrás");
    }
}
