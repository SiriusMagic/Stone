//! Cuánto cuesta el sonido, y un WAV para oír las canciones: `cargo run --release --example medida -- salida.wav [canción]`.
use enjambre_motor::musica;
use std::io::Write;

fn main() {
    let sale = std::env::args().nth(1);
    let cual = std::env::args().nth(2).and_then(|s| s.parse().ok()).unwrap_or(0);
    let c = musica::cancion(cual);
    let ritmo = 48_000usize;
    let largo = c.dura();
    let mut todo = Vec::new();
    let antes = std::time::Instant::now();
    let mut peor = 0.0f64;
    for k in 0..(largo * 100.0) as usize {
        let mut t = vec![0.0f32; ritmo / 100];
        let a = std::time::Instant::now();
        musica::toca(cual, k as f64 / 100.0, 1.0 / ritmo as f64, &[(1.0, 1.0); 5], &mut t);
        peor = peor.max(a.elapsed().as_secs_f64() * 1000.0);
        todo.extend(t);
    }
    let tarda = antes.elapsed().as_secs_f64();
    let fuertes = todo.iter().filter(|v| v.abs() * 0.62 > 1.0).count() as f64 / todo.len() as f64;
    println!("{}: {largo:.1} s; las 5 partes ocupan {:.1} % de un núcleo; trozo peor de 10 ms: {peor:.2} ms; muestras que comprime: {:.2} %",
        c.nombre, tarda / largo * 100.0, fuertes * 100.0);
    if let Some(p) = sale {
        let pcm: Vec<u8> = todo.iter().flat_map(|v| (((v * 0.62).tanh() * 32_000.0) as i16).to_le_bytes()).collect();
        let mut f = std::fs::File::create(p).unwrap();
        let n = pcm.len() as u32;
        f.write_all(b"RIFF").unwrap(); f.write_all(&(36 + n).to_le_bytes()).unwrap(); f.write_all(b"WAVEfmt ").unwrap();
        for v in [16u32, 0x0001_0001, ritmo as u32, ritmo as u32 * 2, 0x0010_0002] { f.write_all(&v.to_le_bytes()).unwrap(); }
        f.write_all(b"data").unwrap(); f.write_all(&n.to_le_bytes()).unwrap(); f.write_all(&pcm).unwrap();
    }
}
