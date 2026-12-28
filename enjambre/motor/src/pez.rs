//! El pez y su cardumen. Su sitio depende solo de la hora común, de cuántos teléfonos hay y de la comida que cayó, así
//! que cada teléfono lo calcula por su cuenta y pinta solo el trozo de agua que le toca.
use crate::mensaje::Toque;

/// Ancho de una pantalla más el hueco (marcos y mesa) hasta la siguiente, en pantallas.
pub const PASO: f32 = 1.14;
/// Alto de una pantalla medido en anchos: para que el cuerpo no se deforme al girar.
const ALTO: f32 = 2.1;
pub const TOQUE_VIVE_US: i64 = 9_000_000;
/// Puntos del lomo del pez grande y largo de su cuerpo, en anchos de pantalla.
pub const LOMO: usize = 16;
const LARGO: f32 = 0.62;
pub const CHICOS: usize = 7;

fn suave(x: f32) -> f32 { let x = x.clamp(0.0, 1.0); x * x * (3.0 - 2.0 * x) }

/// Posición (x en pantallas del mundo, y de 0 a 1) a la hora `t` (s). `n` puede ir cambiando poco a poco.
pub fn sitio(t: f64, n: f32, toques: &[Toque]) -> (f32, f32) {
    let ancho = (n - 1.0) * PASO + 1.0;
    let vuelta = 7.0 + 4.5 * n as f64; // segundos en ir y volver
    let onda = |f: f64, d: f64| ((t * f + d) * std::f64::consts::TAU).sin() as f32;
    let mut x = ancho / 2.0 + (ancho / 2.0 - 0.18) * onda(1.0 / vuelta, 0.0) + 0.07 * onda(0.21, 0.3);
    let mut y = 0.48 + 0.2 * onda(0.083, 0.1) + 0.07 * onda(0.19, 0.6);
    for c in toques {
        let d = (t - c.cuando as f64 / 1e6) as f32;
        let gana = suave(d / 1.8) * (1.0 - suave((d - 3.4) / 2.6));
        x += (c.x - x) * gana;
        y += (c.y - y) * gana;
    }
    (x, y)
}

/// Lo que pinta el teléfono `lugar`: posiciones ya en su pantalla (0 a 1; fuera de ahí, no se ve).
/// Primero el lomo del grande, de la cabeza a la cola, y luego cada chico: x, y, dx, dy, tamaño.
pub fn pinta(t: f64, n: f32, lugar: usize, toques: &[Toque], out: &mut Vec<f32>) {
    let mio = lugar as f32 * PASO;
    // Camino hacia atrás en el tiempo hasta cubrir el largo del cuerpo: así se dobla por donde de verdad pasó.
    let cabeza = sitio(t, n, toques);
    let mut puntos = vec![cabeza];
    let tramo = LARGO / (LOMO - 1) as f32;
    let (mut antes, mut falta) = (cabeza, tramo);
    let mut rumbo = (-1.0f32, 0.0f32); // hacia la cola, por si el pez está casi quieto
    let mut k = 1;
    while puntos.len() < LOMO && k < 400 {
        let p = sitio(t - k as f64 * 0.02, n, toques);
        let (dx, dy) = (p.0 - antes.0, (p.1 - antes.1) * ALTO);
        let d = dx.hypot(dy);
        if d > 1e-6 { rumbo = (dx / d, dy / d); }
        let mut hecho = 0.0;
        while d - hecho >= falta && puntos.len() < LOMO {
            hecho += falta;
            puntos.push((antes.0 + rumbo.0 * hecho, antes.1 + rumbo.1 * hecho / ALTO));
            falta = tramo;
        }
        falta -= d - hecho;
        antes = p;
        k += 1;
    }
    while puntos.len() < LOMO {
        let u = puntos[puntos.len() - 1];
        puntos.push((u.0 + rumbo.0 * tramo, u.1 + rumbo.1 * tramo / ALTO));
    }
    // El coletazo: crece hacia la cola.
    for i in 0..LOMO {
        let (a, b) = (puntos[i.saturating_sub(1)], puntos[(i + 1).min(LOMO - 1)]);
        let (dx, dy) = (b.0 - a.0, (b.1 - a.1) * ALTO);
        let l = dx.hypot(dy).max(1e-6);
        let f = i as f32 / (LOMO - 1) as f32;
        let m = 0.045 * f * f * ((t * 1.35).fract() as f32 * std::f32::consts::TAU - f * 4.2).sin();
        out.push(puntos[i].0 - dy / l * m - mio);
        out.push(puntos[i].1 + dx / l * m / ALTO);
    }
    for i in 0..CHICOS {
        let atras = 1.1 + 0.38 * i as f64;
        let bamboleo = |f: f64, d: f64| ((t * f + d + i as f64 * 0.37) * std::f64::consts::TAU).sin() as f32;
        let s = |t: f64| { let p = sitio(t - atras, n, toques); (p.0, p.1) };
        let (a, b) = (s(t), s(t + 0.05));
        let abre = 0.05 + 0.022 * i as f32;
        out.extend([
            a.0 + abre * bamboleo(0.17, 0.0) - mio, a.1 + abre * bamboleo(0.13, 0.25),
            b.0 - a.0, (b.1 - a.1) * ALTO, 0.5 + 0.5 * ((i * 5 % 7) as f32 / 6.0),
        ]);
    }
}
