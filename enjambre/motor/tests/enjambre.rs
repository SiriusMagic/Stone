//! Teléfonos de mentira con relojes que no coinciden y una red que retrasa cada mensaje lo que quiere.
use enjambre_motor::altavoz::{Altavoz, Suena};
use enjambre_motor::grupo::{Grupo, HUERFANO_US};
use enjambre_motor::mensaje::{Escena, Mensaje, Telefono, Toque, NOMBRE_MAX, TELEFONOS_MAX};
use enjambre_motor::{musica, pez};

struct Azar(u64);
impl Azar {
    fn n(&mut self) -> f64 { self.0 ^= self.0 << 13; self.0 ^= self.0 >> 7; self.0 ^= self.0 << 17; (self.0 >> 11) as f64 / (1u64 << 53) as f64 }
    fn entre(&mut self, a: f64, b: f64) -> f64 { a + (b - a) * self.n() }
}

/// `desfase` (µs) y `deriva` (partes por millón) de su reloj frente al tiempo de verdad.
struct Tel { g: Grupo, desfase: i64, deriva: f64, vivo: bool }
impl Tel { fn reloj(&self, t: i64) -> i64 { t + self.desfase + (t as f64 * self.deriva / 1e6) as i64 } }

struct Red { tels: Vec<Tel>, vuelan: Vec<(i64, usize, usize, Vec<u8>)>, t: i64, azar: Azar, lento: (f64, f64) }
impl Red {
    /// `lento`: lo que tarda un mensaje, en ms (de, a); uno de cada quince tarda mucho más.
    fn nueva(cuantos: usize, lento: (f64, f64), semilla: u64) -> Red {
        let mut azar = Azar(semilla);
        let tels = (0..cuantos).map(|i| Tel { g: Grupo::nuevo(i == 0, &format!("Tel {i}")), desfase: azar.entre(-9e11, 9e11) as i64, deriva: azar.entre(-45.0, 45.0), vivo: true }).collect();
        let mut r = Red { tels, vuelan: vec![], t: 5_000_000, azar, lento };
        for i in 1..cuantos { r.tels[0].g.conectado(&i.to_string()); r.tels[i].g.conectado("0"); }
        r
    }
    fn corre(&mut self, segundos: f64) {
        let fin = self.t + (segundos * 1e6) as i64;
        while self.t < fin {
            self.t += 1000;
            let t = self.t;
            let (llegan, siguen): (Vec<_>, Vec<_>) = std::mem::take(&mut self.vuelan).into_iter().partition(|m| m.0 <= t);
            self.vuelan = siguen;
            for (_, de, a, b) in llegan {
                if self.tels[a].vivo { let r = self.tels[a].reloj(t); self.tels[a].g.llega(&de.to_string(), &b, r); self.envia(a); }
            }
            if t % 50_000 == 0 { for i in 0..self.tels.len() { if self.tels[i].vivo { let r = self.tels[i].reloj(t); self.tels[i].g.late(r); self.envia(i); } } }
        }
    }
    fn envia(&mut self, i: usize) {
        for (a, b) in self.tels[i].g.saca() {
            let mut ms = self.azar.entre(self.lento.0, self.lento.1);
            if self.azar.n() < 1.0 / 15.0 { ms += self.azar.entre(40.0, 250.0); }
            self.vuelan.push((self.t + (ms * 1000.0) as i64, i, a.parse().unwrap(), b));
        }
    }
    fn apaga(&mut self, i: usize) {
        self.tels[i].vivo = false;
        for j in 0..self.tels.len() {
            if j != i && self.tels[j].vivo { let r = self.tels[j].reloj(self.t); self.tels[j].g.desconectado(&i.to_string(), r); self.envia(j); }
        }
    }
    fn vivos(&self) -> impl Iterator<Item = &Tel> { self.tels.iter().filter(|t| t.vivo) }
    fn segundo(&self, i: usize) -> f64 { let g = &self.tels[i].g; g.segundo(g.hora(self.tels[i].reloj(self.t)).unwrap()).unwrap() }
    /// Lo más que se separan dos teléfonos en la canción, en ms.
    fn separados(&self) -> f64 {
        let s: Vec<f64> = (0..self.tels.len()).filter(|i| self.tels[*i].vivo).map(|i| self.segundo(i)).collect();
        (s.iter().cloned().fold(f64::MIN, f64::max) - s.iter().cloned().fold(f64::MAX, f64::min)) * 1000.0
    }
    fn manda(&mut self, f: impl FnOnce(&mut Grupo, i64)) { let r = self.tels[0].reloj(self.t); f(&mut self.tels[0].g, r); self.envia(0); }
}

fn todas_las_partes(r: &Red) { assert_eq!(r.vivos().fold(0, |m, t| m | t.g.mis_partes()), 0b11111, "alguna parte se quedó sin tocar"); }

#[test]
fn tres_telefonos_van_a_la_vez() {
    let mut peor = (0.0f64, 0.0f64);
    for semilla in 1..=12 {
        for (lento, tope, bluetooth) in [((2.0, 12.0), 4.0, false), ((15.0, 60.0), 16.0, true)] {
            let mut r = Red::nueva(3, lento, semilla * 7919);
            r.corre(3.0);
            r.manda(|g, t| g.sonar(true, t));
            for _ in 0..40 {
                r.corre(1.0);
                let s = r.separados();
                if bluetooth { peor.1 = peor.1.max(s) } else { peor.0 = peor.0.max(s) }
                assert!(s < tope, "semilla {semilla}: {s:.2} ms");
            }
            assert!(r.segundo(0) > 38.0);
            todas_las_partes(&r);
        }
    }
    println!("separación peor: wifi {:.2} ms, bluetooth {:.2} ms", peor.0, peor.1);
}

#[test]
fn si_se_apaga_uno_los_demas_recogen_lo_suyo() {
    let mut r = Red::nueva(4, (2.0, 12.0), 42);
    r.corre(2.0);
    r.manda(|g, t| g.sonar(true, t));
    r.corre(5.0);
    let antes = r.segundo(0);
    r.apaga(2);
    r.corre(1.0);
    assert!(r.vivos().all(|t| t.g.cuantos() == 3));
    todas_las_partes(&r);
    assert!((r.segundo(0) - antes - 1.0).abs() < 0.01, "la canción no se para ni salta");
    assert!(r.separados() < 4.0);
}

#[test]
fn si_se_va_el_capitan_siguen_solos_un_rato() {
    let mut r = Red::nueva(4, (2.0, 12.0), 77);
    r.corre(20.0);
    r.manda(|g, t| g.sonar(true, t));
    r.corre(5.0);
    r.apaga(0);
    r.corre(60.0);
    assert!(r.vivos().all(|t| t.g.sin_capitan() && t.g.cuantos() == 3 && t.g.escena.sonando));
    todas_las_partes(&r);
    println!("un minuto sin capitán: {:.2} ms", r.separados());
    assert!(r.separados() < 10.0, "{}", r.separados());
    r.corre(HUERFANO_US as f64 / 1e6 - 58.0);
    assert!(r.vivos().all(|t| !t.g.escena.sonando), "al final se despide en vez de sonar mal");
}

#[test]
fn solo_el_capitan_manda_y_ordena_la_mesa() {
    let mut r = Red::nueva(3, (2.0, 12.0), 5);
    r.corre(2.0);
    let ids = |r: &Red, i: usize| r.tels[i].g.escena.telefonos.iter().map(|t| t.id).collect::<Vec<_>>();
    assert_eq!(ids(&r, 1), ids(&r, 0));
    let de_dos = r.tels[2].reloj(r.t);
    r.tels[2].g.sonar(true, de_dos);
    r.tels[2].g.mover(0, 1, de_dos);
    r.envia(2);
    r.corre(1.0);
    assert!(!r.tels[0].g.escena.sonando && !r.tels[1].g.escena.sonando);
    // Una escena falsa enviada por un invitado no cambia nada en el capitán.
    let falsa = Mensaje::Escena(Escena { serie: 999, sonando: true, telefonos: vec![Telefono { id: 9, nombre: "X".into() }], ..Default::default() }).escribe();
    let t0 = r.tels[0].reloj(r.t);
    r.tels[0].g.llega("1", &falsa, t0);
    assert_eq!(r.tels[0].g.cuantos(), 3);
    r.manda(|g, t| g.mover(0, 9, t));
    r.corre(1.0);
    for i in 0..3 { assert_eq!(*ids(&r, i).last().unwrap(), 0); }
    assert_eq!(r.tels[0].g.mi_lugar(), Some(2));
}

#[test]
fn la_comida_cae_en_el_mismo_sitio_para_todos() {
    let mut r = Red::nueva(3, (2.0, 12.0), 9);
    r.corre(3.0);
    let lugar = r.tels[2].g.mi_lugar().unwrap();
    let t = r.tels[2].reloj(r.t);
    r.tels[2].g.tocar(0.25, 0.8, t);
    r.envia(2);
    r.corre(0.5);
    for i in 0..3 {
        let c = r.tels[i].g.escena.toques[0];
        assert!((c.x - (lugar as f32 * pez::PASO + 0.25)).abs() < 1e-5 && c.y == 0.8);
    }
    // Y a los 3 s el pez está encima, visto desde cualquiera.
    r.corre(2.7);
    for i in 0..3 {
        let g = &r.tels[i].g;
        let (x, y) = pez::sitio(g.hora(r.tels[i].reloj(r.t)).unwrap() as f64 / 1e6, 3.0, &g.escena.toques);
        assert!((x - g.escena.toques[0].x).abs() < 0.02 && (y - 0.8).abs() < 0.02, "{x} {y}");
    }
    r.corre(10.0);
    assert!(r.tels.iter().all(|t| t.g.escena.toques.is_empty()));
}

#[test]
fn no_caben_mas_de_ocho() {
    let mut r = Red::nueva(11, (2.0, 5.0), 3);
    r.corre(3.0);
    assert_eq!(r.tels[0].g.cuantos(), TELEFONOS_MAX);
    todas_las_partes(&r);
    // Al irse uno, entra el que esperaba.
    let fuera = r.tels.iter().filter(|t| t.g.mi_lugar().is_none()).count();
    assert_eq!(fuera, 3);
    let dentro = (1..11).find(|i| r.tels[*i].g.mi_lugar().is_some()).unwrap();
    r.apaga(dentro);
    assert_eq!(r.tels[0].g.cuantos(), TELEFONOS_MAX - 1);
    r.corre(3.0);
    assert_eq!(r.tels[0].g.cuantos(), TELEFONOS_MAX);
    assert_eq!(r.vivos().filter(|t| t.g.mi_lugar().is_none()).count(), 2);
}

#[test]
fn los_mensajes_rotos_no_hacen_dano() {
    let buenos = [
        Mensaje::Hola { nombre: "Tecno Camon 18 Pro 📱".into() }, Mensaje::Bienvenida { id: 3 }, Mensaje::Ping { t1: -5 },
        Mensaje::Pong { t1: i64::MIN, t2: 0, t3: i64::MAX }, Mensaje::Toque { x: 0.5, y: 1.0 },
        Mensaje::Escena(Escena { serie: 7, sonando: true, afinando: false, cancion: 1, inicio: 123,
            telefonos: vec![Telefono { id: 0, nombre: "Ana".into() }, Telefono { id: 4, nombre: "ñandú".into() }],
            toques: vec![Toque { cuando: 9, x: 2.5, y: 0.5 }] }),
    ];
    let mut azar = Azar(99);
    for m in &buenos {
        let b = m.escribe();
        assert_eq!(Mensaje::lee(&b).as_ref(), Some(m));
        for i in 0..b.len() { assert_eq!(Mensaje::lee(&b[..i]), None, "cortado en {i}"); }
        let mut largo = b.clone(); largo.push(0);
        assert_eq!(Mensaje::lee(&largo), None);
        for _ in 0..20_000 {
            let mut c = b.clone();
            for _ in 0..1 + (azar.n() * 3.0) as usize { let i = (azar.n() * c.len() as f64) as usize; c[i] = (azar.n() * 256.0) as u8; }
            for capitan in [true, false] {
                let mut g = Grupo::nuevo(capitan, "yo");
                g.conectado("1");
                g.llega("1", &c, 1000);
                g.llega("desconocido", &c, 1000);
                g.late(2000);
                assert!(g.cuantos() <= TELEFONOS_MAX);
                if let (Some(h), Some(_)) = (g.hora(3000), g.mi_lugar()) {
                    let mut o = vec![];
                    pez::pinta(h as f64 / 1e6, g.cuantos() as f32, 0, &g.escena.toques, &mut o);
                    assert!(o.iter().all(|v| v.is_finite()));
                    if let Some(s) = g.segundo(h) { musica::toca(g.escena.cancion as usize, s, 1.0 / 48000.0, &[(1.0, 1.0); 5], &mut [0.0; 64]); }
                }
            }
        }
    }
    assert_eq!(Mensaje::lee(&Mensaje::Toque { x: f32::NAN, y: 0.0 }.escribe()), None);
    let Some(Mensaje::Hola { nombre }) = Mensaje::lee(&Mensaje::Hola { nombre: format!("a\u{202e}b\n{}", "ñ".repeat(200)) }.escribe()) else { panic!() };
    assert!(nombre.starts_with("abñ") && nombre.len() <= NOMBRE_MAX);
}

#[test]
fn el_pez_nada_sin_saltos_y_pasa_por_todos() {
    for n in 1..=TELEFONOS_MAX {
        let toques = [Toque { cuando: 20_000_000, x: 0.1, y: 0.9 }, Toque { cuando: 23_000_000, x: (n - 1) as f32 * pez::PASO + 0.9, y: 0.1 }];
        let mut visto = vec![false; n];
        let mut antes = pez::sitio(0.0, n as f32, &toques);
        for k in 1..120 * 60 {
            let p = pez::sitio(k as f64 / 60.0, n as f32, &toques);
            // Cruzar toda la mesa por comida es lo más rápido que nada.
            assert!((p.0 - antes.0).hypot(p.1 - antes.1) < 0.02 * n as f32 + 0.02, "salto con {n} en {k}");
            assert!((0.0..=1.0).contains(&p.1));
            for (i, v) in visto.iter_mut().enumerate() { *v |= (0.0..=1.0).contains(&(p.0 - i as f32 * pez::PASO)); }
            antes = p;
        }
        assert!(visto.iter().all(|v| *v), "con {n} no pasa por todos: {visto:?}");
    }
    // Dos teléfonos vecinos ven el mismo pez, corrido una pantalla.
    let (mut a, mut b) = (vec![], vec![]);
    pez::pinta(12.3, 3.0, 0, &[], &mut a);
    pez::pinta(12.3, 3.0, 1, &[], &mut b);
    assert_eq!(a.len(), pez::LOMO * 2 + pez::CHICOS * 5);
    for i in 0..pez::LOMO { assert!((a[2 * i] - b[2 * i] - pez::PASO).abs() < 1e-4 && a[2 * i + 1] == b[2 * i + 1]); }
}

/// El altavoz de mentira: su cristal corre `ppm` distinto y Android dice la hora de salida con algo de error.
fn escucha(desfase_inicial: f64, ppm: f64, ruido_ms: f64, segundos: f64, partes: u8, que: Suena) -> (Vec<i16>, f64) {
    let (ritmo, trozo) = (48_000.0, 480);
    let mut azar = Azar(4242);
    let mut a = Altavoz::default();
    let (mut todo, mut sale) = (vec![], desfase_inicial);
    let mut peor = 0.0f64;
    while sale < segundos {
        let mut out = vec![0i16; trozo];
        let dice = sale + azar.entre(-ruido_ms, ruido_ms) / 1000.0;
        a.llena(que, dice, partes, ritmo, &mut out);
        if sale > desfase_inicial + 3.0 { peor = peor.max((a.error - (dice - sale)).abs()); }
        todo.extend(out);
        sale += trozo as f64 / (ritmo * (1.0 + ppm / 1e6));
    }
    (todo, peor * 1000.0)
}

#[test]
fn el_altavoz_se_pega_a_la_hora() {
    for (ppm, ruido) in [(0.0, 0.0), (80.0, 0.5), (-80.0, 1.5)] {
        let (_, peor) = escucha(0.0, ppm, ruido, 12.0, 0b11111, Suena::Cancion(0));
        assert!(peor < 1.0, "{ppm} ppm: {peor:.2} ms");
    }
    // Y lo que de verdad sale: el clic del segundo 5 está en su muestra, entrando a mitad.
    let (s, _) = escucha(1.234, 0.0, 0.5, 8.0, 0, Suena::Clic);
    let espera = ((5.0 - 1.234) * 48_000.0) as usize;
    let hay = (espera - 4800..espera + 4800).find(|i| s[*i].abs() > 1500).unwrap();
    assert!((hay as f64 - espera as f64).abs() < 72.0, "clic a {} muestras", hay as f64 - espera as f64);
}

#[test]
fn la_musica_es_la_misma_por_trozos_y_no_revienta() {
    for c in 0..musica::CANCIONES {
        let dt = 1.0 / 48_000.0;
        let g = [(1.0, 1.0); 5];
        let mut entero = vec![0.0f32; 4800];
        musica::toca(c, 30.0, dt, &g, &mut entero);
        let mut partido = vec![0.0f32; 4800];
        for (i, t) in partido.chunks_mut(480).enumerate() { musica::toca(c, 30.0 + i as f64 * 0.01, dt, &g, t); }
        for (a, b) in entero.iter().zip(&partido) { assert!((a - b).abs() < 2e-3, "{a} {b}"); }
        // Suma de partes = todas juntas: repartidas entre teléfonos no falta ni sobra nada.
        let mut suma = vec![0.0f32; 4800];
        for lugar in 0..3 { let m = musica::partes_de(lugar, 3); musica::toca(c, 30.0, dt, &std::array::from_fn(|p| { let v = (m >> p & 1) as f32; (v, v) }), &mut suma); }
        for (a, b) in entero.iter().zip(&suma) { assert!((a - b).abs() < 1e-3); }
        // Una vuelta entera: cada parte suena, nada se sale de escala y no hay silencios largos.
        let dura = musica::cancion(c).dura();
        for p in 0..musica::PARTES {
            let mut e = 0.0f32;
            for k in 0..200 { e = e.max(musica::cancion(c).brillo(p, dura * k as f64 / 200.0)); }
            assert!(e > 0.2, "la parte {p} de {c} no suena");
        }
        let mut callado = 0;
        for k in 0..(dura / 0.25) as usize {
            let mut t = vec![0.0f32; 600];
            musica::toca(c, k as f64 * 0.25, 4.0 * dt, &g, &mut t);
            let pico = t.iter().fold(0.0f32, |m, v| m.max(v.abs()));
            assert!(pico.is_finite() && pico < 5.0, "pico {pico}");
            callado = if pico < 0.02 { callado + 1 } else { 0 };
            assert!(callado < 4);
        }
    }
}

#[test]
fn los_cambios_no_chasquean() {
    let mut a = Altavoz::default();
    let mut s = vec![];
    for k in 0..300 {
        let t = 40.0 + k as f64 * 0.01;
        let (que, debe, partes) = match k { 0..=99 => (Suena::Cancion(1), t, 0b00101), 100..=199 => (Suena::Cancion(1), t + 7.0, 0b11111), _ => (Suena::Nada, 0.0, 0) };
        let mut o = vec![0i16; 480];
        a.llena(que, debe, partes, 48_000.0, &mut o);
        s.extend(o);
    }
    // El salto (trozo 100) y el apagado (200) no pueden dar un escalón mayor que los de la propia música.
    let escalon = |r: std::ops::Range<usize>| r.map(|i| (s[i] as i32 - s[i - 1] as i32).abs()).max().unwrap();
    let musica = escalon(1000..47_000).max(escalon(50_000..95_000));
    assert!(escalon(48_000 - 5..48_000 + 965) <= musica && escalon(96_000 - 5..96_000 + 965) <= musica);
    assert!(s[97_000..].iter().all(|v| *v == 0));
}
