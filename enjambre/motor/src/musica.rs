//! La música, escrita como datos y tocada como una función del tiempo: la misma hora da siempre el mismo sonido, en
//! cualquier teléfono y sin recordar nada. Por eso un teléfono puede entrar a mitad de la canción y sonar en su sitio.
//!
//! «Canon» es el canon en re de Johann Pachelbel (hacia 1680, dominio público), con arreglo propio. «Marea» es propia.
use std::f64::consts::TAU;
use std::sync::OnceLock;

pub const PARTES: usize = 5;
pub const CANCIONES: usize = 2;
pub const MELODIA: usize = 0;
pub const BAJO: usize = 1;
pub const ARPA: usize = 2;
pub const RITMO: usize = 3;
pub const CUERDAS: usize = 4;
/// Lo máximo que una nota sigue sonando después de soltarla (s).
const COLA: f64 = 1.6;

const BOMBO: u8 = 1;
const PLATO: u8 = 2;
const PALMA: u8 = 3;

/// `paso` y `largo` en pasos de la canción; `tono` en MIDI, o el golpe si la parte es el ritmo.
#[derive(Clone, Copy, Debug)]
pub struct Nota { paso: u32, largo: u32, tono: u8, fuerza: f32 }

pub struct Cancion { pub nombre: &'static str, seg_paso: f64, pasos: u32, partes: [Vec<Nota>; PARTES] }

/// Qué toca el teléfono `lugar` de `n`: bits por parte. Siempre se tocan todas, haya los teléfonos que haya; cuando
/// sobran teléfonos, doblan una.
pub fn partes_de(lugar: usize, n: usize) -> u8 {
    if n == 0 || lugar >= n { return 0 }
    if lugar >= PARTES { return 1 << (lugar % PARTES) }
    (0..PARTES).filter(|p| p % n == lugar).fold(0, |m, p| m | 1 << p)
}

fn n(paso: u32, largo: u32, tono: u8, fuerza: f32) -> Nota { Nota { paso, largo, tono, fuerza } }

fn canon() -> Cancion {
    // Ocho acordes de 8 pasos: re, la, si m, fa# m, sol, re, sol, la. Vuelta de 64 pasos; la canción, 8 vueltas.
    const BAJOS: [u8; 8] = [50, 45, 47, 42, 43, 38, 43, 45];
    const ACORDES: [[u8; 4]; 8] = [[62, 66, 69, 74], [61, 64, 69, 73], [62, 66, 71, 74], [61, 66, 69, 73],
        [62, 67, 71, 74], [62, 66, 69, 74], [62, 67, 71, 74], [61, 64, 69, 73]];
    const TEMA: [(u8, u32); 8] = [(78, 8), (76, 8), (74, 8), (73, 8), (71, 8), (69, 8), (71, 8), (73, 8)];
    const PASEO: [(u8, u32); 16] = [(74, 4), (78, 4), (81, 4), (79, 4), (78, 4), (74, 4), (78, 4), (76, 4),
        (74, 4), (71, 4), (74, 4), (81, 4), (79, 4), (83, 4), (81, 4), (79, 4)];
    const VUELO_1: [(u8, u32); 28] = [(81, 4), (78, 2), (79, 2), (81, 4), (78, 2), (79, 2),
        (81, 2), (69, 2), (71, 2), (73, 2), (74, 2), (76, 2), (78, 2), (79, 2),
        (78, 4), (74, 2), (76, 2), (78, 4), (66, 2), (67, 2),
        (69, 2), (71, 2), (69, 2), (67, 2), (69, 2), (66, 2), (67, 2), (69, 2)];
    const VUELO_2: [(u8, u32); 28] = [(67, 4), (71, 2), (69, 2), (67, 4), (66, 2), (64, 2),
        (66, 2), (64, 2), (62, 2), (64, 2), (66, 2), (67, 2), (69, 2), (71, 2),
        (67, 4), (71, 2), (69, 2), (71, 4), (73, 2), (74, 2),
        (69, 2), (71, 2), (73, 2), (74, 2), (76, 2), (78, 2), (79, 2), (81, 2)];
    let voces: [&[(u8, u32)]; 6] = [&TEMA, &PASEO, &VUELO_1, &VUELO_2, &PASEO, &TEMA];
    let mut p: [Vec<Nota>; PARTES] = Default::default();
    // El canon de verdad: las cuerdas repiten lo que cantó la melodía una vuelta antes.
    for (parte, entrada, fuerza) in [(MELODIA, 1, 0.9), (CUERDAS, 2, 0.7)] {
        let mut paso = entrada * 64;
        for v in voces { for (tono, largo) in v { p[parte].push(n(paso, *largo, *tono, fuerza)); paso += largo; } }
    }
    for vuelta in 0..8 {
        for a in 0..8u32 {
            let s = vuelta * 64 + a * 8;
            p[BAJO].push(n(s, 7, BAJOS[a as usize], 1.0));
            for (i, k) in [0usize, 2, 1, 3].into_iter().enumerate() {
                p[ARPA].push(n(s + 2 * i as u32, 2, ACORDES[a as usize][k], if i == 0 { 0.85 } else { 0.6 }));
            }
            if vuelta >= 1 {
                p[RITMO].push(n(s, 1, BOMBO, 0.7));
                p[RITMO].push(n(s + 4, 1, PLATO, 0.6));
                if vuelta >= 3 { p[RITMO].extend([n(s + 2, 1, PLATO, 0.3), n(s + 6, 1, PLATO, 0.35)]); }
            }
        }
    }
    Cancion { nombre: "Canon", seg_paso: 0.13, pasos: 512, partes: p }
}

fn marea() -> Cancion {
    // Si m, sol, re, la; 16 pasos cada uno. Vuelta de 64; la canción, 4 vueltas.
    const BAJOS: [u8; 4] = [47, 43, 50, 45];
    const ACORDES: [[u8; 3]; 4] = [[62, 66, 71], [62, 67, 71], [62, 66, 69], [61, 64, 69]];
    const CANTO_A: [(u32, u32, u8); 13] = [(0, 6, 78), (6, 4, 76), (10, 6, 74), (16, 6, 74), (22, 4, 71), (26, 6, 69),
        (32, 4, 69), (36, 4, 74), (40, 8, 78), (48, 6, 76), (54, 4, 73), (58, 3, 69), (61, 3, 71)];
    const CANTO_B: [(u32, u32, u8); 12] = [(0, 4, 83), (4, 4, 81), (8, 8, 78), (16, 4, 79), (20, 4, 78), (24, 8, 74),
        (32, 6, 81), (38, 4, 78), (42, 6, 74), (48, 8, 76), (56, 4, 73), (60, 4, 76)];
    let mut p: [Vec<Nota>; PARTES] = Default::default();
    for vuelta in 0..4u32 {
        let v = vuelta * 64;
        let canto: &[(u32, u32, u8)] = if vuelta % 2 == 0 { &CANTO_A } else { &CANTO_B };
        if vuelta > 0 { for (s, l, t) in canto { p[MELODIA].push(n(v + s, *l, *t, 0.9)); } }
        for a in 0..4u32 {
            let s = v + a * 16;
            let (b, c) = (BAJOS[a as usize], ACORDES[a as usize]);
            for (d, l, t, f) in [(0, 5, b, 1.0), (6, 3, b, 0.75), (10, 4, b + 12, 0.7), (14, 2, b, 0.7)] { p[BAJO].push(n(s + d, l, t, f)); }
            for i in 0..8u32 { p[ARPA].push(n(s + 2 * i, 2, c[[0, 1, 2, 1, 0, 2, 1, 2][i as usize]] + if i % 4 == 3 { 12 } else { 0 }, if i % 4 == 0 { 0.8 } else { 0.55 })); }
            for t in c { p[CUERDAS].push(n(s, 15, t, 0.42)); }
            for i in 0..4u32 { p[RITMO].extend([n(s + 4 * i, 1, BOMBO, 0.9), n(s + 4 * i + 2, 1, PLATO, 0.6)]); }
            p[RITMO].extend([n(s + 4, 1, PALMA, 0.7), n(s + 12, 1, PALMA, 0.7)]);
        }
    }
    Cancion { nombre: "Marea", seg_paso: 0.137, pasos: 256, partes: p }
}

pub fn cancion(i: usize) -> &'static Cancion {
    static TODAS: OnceLock<[Cancion; CANCIONES]> = OnceLock::new();
    &TODAS.get_or_init(|| [canon(), marea()])[i.min(CANCIONES - 1)]
}

impl Cancion {
    pub fn dura(&self) -> f64 { self.pasos as f64 * self.seg_paso }

    /// Cada nota de la parte que suena entre `a` y `b` (s de canción, que se repite sin fin): (empieza, nota).
    fn suenan(&self, parte: usize, a: f64, b: f64, mut cada: impl FnMut(f64, &Nota)) {
        let dura = self.dura();
        for nota in &self.partes[parte] {
            let ini = nota.paso as f64 * self.seg_paso;
            let fin = ini + nota.largo as f64 * self.seg_paso + COLA;
            let mut v = ((a - fin) / dura).ceil().max(0.0);
            while ini + v * dura < b {
                cada(ini + v * dura, nota);
                v += 1.0;
            }
        }
    }

    /// De 0 a 1: cuánto acaba de sonar esa parte. Para la luz.
    pub fn brillo(&self, parte: usize, t: f64) -> f32 {
        let mut e = 0.0f32;
        self.suenan(parte, t, t + 1e-6, |ini, n| if t >= ini { e = e.max(n.fuerza * (-4.0 * (t - ini)).exp() as f32) });
        e
    }
}

fn ruido(k: i64) -> f32 {
    let mut x = (k as u64).wrapping_mul(0x9E37_79B9_7F4A_7C15);
    x ^= x >> 29; x = x.wrapping_mul(0xBF58_476D_1CE4_E5B9); x ^= x >> 32;
    (x as u32 as f32 / u32::MAX as f32) * 2.0 - 1.0
}

/// La fase (radianes) tras `ciclos` vueltas.
fn fase(ciclos: f64) -> f32 { (ciclos.fract() * TAU) as f32 }

/// El sonido de una nota `u` segundos después de empezar.
fn voz(parte: usize, tono: u8, u: f64, largo: f64) -> f32 {
    if u < 0.0 { return 0.0 }
    let uf = u as f32;
    let ataca = |s: f32| (uf / s).min(1.0);
    let suelta = |s: f32| (1.0 - (u - largo) as f32 / s).clamp(0.0, 1.0);
    if parte == RITMO {
        return match tono {
            BOMBO => { // baja de 170 a 60 Hz: la fase es la integral de la frecuencia
                let vueltas = 60.0 * u + 110.0 * (1.0 - (-28.0 * u).exp()) / 28.0;
                (fase(vueltas).sin() * 1.1 + 0.35 * fase(2.0 * vueltas).sin()) * (-9.0 * uf).exp() * ataca(0.002)
            }
            PLATO => (ruido((u * 32_000.0) as i64) - ruido((u * 32_000.0) as i64 - 1)) * 0.28 * (-45.0 * uf).exp(),
            _ => ruido((u * 16_000.0) as i64) * 0.5 * (-22.0 * uf).exp() * if uf < 0.02 { 0.6 + 0.4 * (uf * 1500.0).sin().abs() } else { 1.0 },
        };
    }
    let f = 440.0 * 2f64.powf((tono as f64 - 69.0) / 12.0);
    let a = |k: f64, g: f32| fase(f * k * u).sin() * g;
    match parte {
        MELODIA => (a(1.0, 1.0) + a(2.0, 0.3) * (-3.0 * uf).exp() + a(4.0, 0.22) * (-9.0 * uf).exp()) * (-2.6 * uf).exp() * ataca(0.003) * suelta(1.5) * 0.62,
        BAJO => (a(1.0, 0.8) + a(2.0, 0.55) + a(3.0, 0.3) + a(4.0, 0.12)) * (-1.5 * uf).exp() * ataca(0.008) * suelta(0.12) * 0.55,
        ARPA => (a(1.0, 1.0) + a(2.0, 0.45) * (-4.0 * uf).exp() + a(3.0, 0.2) * (-8.0 * uf).exp()) * (-4.2 * uf).exp() * ataca(0.003) * suelta(1.2) * 0.4,
        _ => {
            let vib = 0.0022 * (5.2 * TAU * u).sin() * ataca(0.4) as f64 / 5.2; // en segundos: mueve un poco la fase
            let s: f32 = (1..=5).map(|k| fase(f * k as f64 * (u + vib / TAU)).sin() / k as f32).sum();
            s * ataca(0.09) * suelta(0.3) * 0.34
        }
    }
}

/// Suma en `out` lo que toca `ganancia` (por parte, de → a en este trozo) desde el segundo `t0`, avanzando `dt` por muestra.
pub fn toca(cual: usize, t0: f64, dt: f64, ganancia: &[(f32, f32); PARTES], out: &mut [f32]) {
    let c = cancion(cual);
    let m = out.len();
    let fin = t0 + dt * m as f64;
    if fin <= 0.0 { return }
    for (parte, &(de, a)) in ganancia.iter().enumerate() {
        if de == 0.0 && a == 0.0 { continue }
        c.suenan(parte, t0, fin, |ini, nota| {
            let largo = nota.largo as f64 * c.seg_paso;
            let desde = (((ini - t0) / dt).ceil().max(0.0) as usize).min(m);
            for (i, o) in out.iter_mut().enumerate().skip(desde) {
                let g = de + (a - de) * i as f32 / m as f32;
                *o += voz(parte, nota.tono, t0 + dt * i as f64 - ini, largo) * nota.fuerza * g;
            }
        });
    }
}

/// El clic para afinar: uno por segundo, más agudo cada cuatro.
pub fn clic(t0: f64, dt: f64, out: &mut [f32]) {
    for (i, o) in out.iter_mut().enumerate() {
        let t = t0 + dt * i as f64;
        if t < 0.0 { continue }
        let u = t.fract();
        if u < 0.05 {
            let f = if (t as i64) % 4 == 0 { 2400.0 } else { 1600.0 };
            *o += (u * f * TAU).sin() as f32 * (-90.0 * u).exp() as f32 * 0.8;
        }
    }
}
