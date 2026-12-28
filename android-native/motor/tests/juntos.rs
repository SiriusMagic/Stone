//! Teléfonos de mentira con relojes que no coinciden, una red que retrasa cada mensaje lo que quiere, y el reproductor de
//! verdad de cada uno: se mide lo que se oye.
use std::collections::HashSet;


use stone_motor::juntos::grupo::{Accion, Grupo, PUESTAS_MAX};
use stone_motor::juntos::mensaje::*;
use stone_motor::juntos::seguidor::Seguidor;
use stone_motor::player::{Engine, Pcm};

struct Azar(u64);
impl Azar {
    fn n(&mut self) -> f64 { self.0 ^= self.0 << 13; self.0 ^= self.0 >> 7; self.0 ^= self.0 << 17; (self.0 >> 11) as f64 / (1u64 << 53) as f64 }
    fn entre(&mut self, a: f64, b: f64) -> f64 { a + (b - a) * self.n() }
}

struct Pista { pos: usize, dura: usize }
impl Pcm for Pista {
    fn sample_rate(&self) -> u32 { 48_000 }
    fn channels(&self) -> u8 { 2 }
    fn duration_ms(&self) -> u64 { self.dura as u64 / 48 }
    fn next(&mut self) -> Option<Vec<i16>> {
        if self.pos >= self.dura { return None }
        let n = 960.min(self.dura - self.pos);
        self.pos += n;
        Some(vec![5000; n * 2])
    }
    fn seek(&mut self, ms: u64) -> u64 { self.pos = (ms as usize * 48).min(self.dura); ms }
}

const DURA_S: usize = 20;
fn clave(n: u8) -> Clave { [n; 16] }
fn cancion(n: u8) -> Cancion { Cancion { clave: clave(n), titulo: format!("Canción {n}"), artista: "Alguien".into(), dura_ms: DURA_S as u32 * 1000, tamano: 4_000_000, quien: 0 } }

/// `desfase` (µs) y `deriva` (partes por millón) de su reloj frente al tiempo de verdad.
struct Tel { g: Grupo, s: Seguidor, disco: HashSet<Clave>, entraron: Vec<Cancion>, rechazadas: Vec<Clave>, desfase: i64, deriva: f64, vivo: bool, callado: i64 }
impl Tel { fn reloj(&self, t: i64) -> i64 { t + self.desfase + (t as f64 * self.deriva / 1e6) as i64 } }

enum Vuela { Bytes(Vec<u8>), Archivo(Clave) }
struct Red { tels: Vec<Tel>, vuelan: Vec<(i64, usize, usize, Vuela)>, t: i64, azar: Azar, lento: (f64, f64), copia_us: i64, toca: Vec<u8>, ids: Vec<(i64, u8)>, rota: Option<Clave> }

impl Red {
    fn nueva(cuantos: usize, lento: (f64, f64), semilla: u64) -> Red {
        let mut azar = Azar(semilla);
        let tels = (0..cuantos).map(|i| Tel { g: Grupo::nuevo(i == 0, &format!("Tel {i}")), s: Seguidor::nuevo(Engine::new()), disco: HashSet::new(), entraron: vec![],
            rechazadas: vec![], desfase: azar.entre(-9e11, 9e11) as i64, deriva: azar.entre(-45.0, 45.0), vivo: true, callado: 0 }).collect();
        let mut r = Red { tels, vuelan: vec![], t: 5_000_000, azar, lento, copia_us: 1_500_000, toca: vec![], ids: vec![], rota: None };
        for i in 1..cuantos { r.conecta(i) }
        r
    }
    fn conecta(&mut self, i: usize) { self.tels[0].g.conectado(&i.to_string()); self.tels[i].g.conectado("0"); }

    /// El anfitrión pone estas canciones y empieza.
    fn pon(&mut self, cuales: &[u8]) {
        self.toca = cuales.to_vec();
        self.ids = cuales.iter().enumerate().map(|(i, n)| (i as i64 + 1, *n)).collect();
        let m = &self.tels[0].s.motor;
        m.load(1, Box::new(Pista { pos: 0, dura: DURA_S * 48_000 }), 0);
        m.play();
        self.cola();
    }
    fn cola(&mut self) { let c = self.toca.iter().map(|n| cancion(*n)).collect(); self.tels[0].g.pon_cola(c); }

    fn corre(&mut self, segundos: f64) {
        let fin = self.t + (segundos * 1e6) as i64;
        while self.t < fin {
            self.t += 1000;
            let t = self.t;
            let (llegan, siguen): (Vec<_>, Vec<_>) = std::mem::take(&mut self.vuelan).into_iter().partition(|m| m.0 <= t);
            self.vuelan = siguen;
            for (_, de, a, que) in llegan {
                if !self.tels[a].vivo { continue }
                let r = self.tels[a].reloj(t);
                match que {
                    Vuela::Bytes(b) => self.tels[a].g.llega(&de.to_string(), &b, r),
                    Vuela::Archivo(c) if self.rota == Some(c) => self.tels[a].g.fallo(c, r),
                    Vuela::Archivo(c) => { self.tels[a].disco.insert(c); self.tels[a].g.listo(c, r) }
                }
                self.mueve(a);
            }
            if t % 10_000 == 0 { for i in 0..self.tels.len() { if self.tels[i].vivo { self.suena(i) } } }
            if t % 50_000 == 0 { for i in 0..self.tels.len() { if self.tels[i].vivo { let r = self.tels[i].reloj(t); self.tels[i].g.late(r); self.mueve(i); } } }
        }
    }

    /// Diez milisegundos de altavoz: lo entregado se oye 60 ms después.
    fn suena(&mut self, i: usize) {
        let (t, sale) = (self.t, self.tels[i].reloj(self.t + 60_000));
        let ahora = self.tels[i].reloj(t);
        if i == 0 {
            let foto = self.tels[0].s.motor.snapshot();
            // El anfitrión encadena sus canciones como `MotorPlayer`.
            if let Some(k) = self.ids.iter().position(|x| x.0 == foto.track) {
                if k > 0 { self.ids.remove(0); self.toca.remove(0); self.cola(); }
                if let Some(s) = self.ids.get(1) { if foto.advanced as i64 + 1 == foto.track || foto.track == 1 { self.tels[0].s.motor.set_next(s.0, Box::new(Pista { pos: 0, dura: DURA_S * 48_000 })) } }
                let c = clave(self.ids[0].1);
                let oido = self.tels[0].s.motor.oido();
                let g = &mut self.tels[0].g;
                match oido {
                    Some((id, pos, at)) if foto.playing => if let Some(x) = self.ids.iter().find(|x| x.0 == id) { g.suena(clave(x.1), true, pos, at, ahora) },
                    _ if !foto.playing => g.suena(c, false, foto.position_ms as i64 * 1000, 0, ahora),
                    _ => {}
                }
            }
            self.mueve(0);
        } else if t % 50_000 == 0 {
            let Tel { g, s, disco, .. } = &mut self.tels[i];
            let abre = |c: &Clave| disco.contains(c).then(|| Ok(Box::new(Pista { pos: 0, dura: DURA_S * 48_000 }) as Box<dyn Pcm>));
            s.sigue(Some(g.marcha).filter(|_| !g.perdido()), g.desfase().map(|d| d.0), g.luego(), ahora, abre);
        }
        let m = &self.tels[i].s.motor;
        while m.pump() {}
        let mut out = [0i16; 960];
        m.render_at(&mut out, Some(sale));
        self.tels[i].callado = if out.iter().all(|v| *v == 0) { self.tels[i].callado + 10_000 } else { 0 };
    }

    fn mueve(&mut self, i: usize) {
        for (a, b) in self.tels[i].g.saca() {
            let mut ms = self.azar.entre(self.lento.0, self.lento.1);
            if self.azar.n() < 1.0 / 15.0 { ms += self.azar.entre(40.0, 250.0); }
            self.vuelan.push((self.t + (ms * 1000.0) as i64, i, a.parse().unwrap(), Vuela::Bytes(b)));
        }
        for q in self.tels[i].g.que_hacer() {
            match q {
                Accion::Envia { a, clave } => { let n = self.t; self.tels[i].g.envio(&a, clave, n, 4_000_000); self.mueve(i); }
                Accion::Recibe { de, clave, tamano, .. } => { assert_eq!(tamano, 4_000_000); self.vuelan.push((self.t + self.copia_us, de.parse().unwrap(), i, Vuela::Archivo(clave))) }
                Accion::Corta { clave } => self.vuelan.retain(|v| !(v.2 == i && matches!(v.3, Vuela::Archivo(c) if c == clave))),
                Accion::Entra(c) => self.tels[i].entraron.push(c),
                Accion::Rechazada(c) => self.tels[i].rechazadas.push(c),
            }
        }
    }

    /// Por dónde oye cada uno la canción en el mismo instante de verdad (µs); None si calla.
    fn oye(&self, i: usize) -> Option<i64> {
        let t = &self.tels[i];
        let (_, pos, at) = t.s.motor.oido()?;
        Some(pos + (t.reloj(self.t) - at))
    }
    /// Lo más que se separa un invitado del anfitrión, en ms.
    fn separados(&self) -> f64 {
        let h = self.oye(0).expect("suena el anfitrión");
        (1..self.tels.len()).filter(|i| self.tels[*i].vivo).map(|i| (self.oye(i).unwrap_or_else(|| panic!("el {i} calla")) - h).abs()).max().unwrap() as f64 / 1000.0
    }
}

#[test]
fn todos_oyen_lo_mismo_a_la_vez_y_pasan_de_cancion_juntos() {
    let mut peor = (0.0f64, 0.0f64);
    for semilla in 1..=4 {
        for (lento, tope, bluetooth) in [((2.0, 12.0), 9.0, false), ((15.0, 60.0), 25.0, true)] {
            let mut r = Red::nueva(4, lento, semilla * 7919);
            r.corre(1.0);
            r.pon(&[1, 2, 3, 4]);
            r.corre(6.0);
            for _ in 0..90 {
                r.corre(0.5);
                // Justo en el cambio cada uno puede ir por un lado un instante.
                let foto = r.tels[0].s.motor.snapshot().position_ms;
                if !(1_000..DURA_S as u64 * 1000 - 200).contains(&foto) { continue }
                let s = r.separados();
                if bluetooth { peor.1 = peor.1.max(s) } else { peor.0 = peor.0.max(s) }
                assert!(s < tope, "semilla {semilla}, por {foto}: {s:.2} ms");
                assert!(r.tels.iter().all(|t| t.callado < 20_000), "nadie se queda mudo");
            }
            assert!(r.tels.iter().all(|t| t.g.marcha.clave == clave(3)));
        }
    }
    println!("separación peor: wifi {:.2} ms, bluetooth {:.2} ms", peor.0, peor.1);
}

#[test]
fn el_cambio_de_cancion_no_se_corta_en_los_invitados() {
    let mut r = Red::nueva(3, (2.0, 12.0), 11);
    r.pon(&[1, 2, 3]);
    r.corre(10.0);
    let mut mudo = 0;
    for _ in 0..1_500 { r.corre(0.01); mudo = mudo.max(r.tels[1].callado).max(r.tels[2].callado); }
    assert_eq!(r.tels[1].g.marcha.clave, clave(2));
    assert!(mudo <= 60_000, "{mudo} µs de silencio");
}

#[test]
fn pausa_salto_y_volver_llegan_a_todos() {
    let mut r = Red::nueva(3, (2.0, 12.0), 5);
    r.pon(&[1, 2]);
    r.corre(5.0);
    r.tels[0].s.motor.pause();
    r.corre(1.0);
    assert!(r.tels[1..].iter().all(|t| !t.s.suena && t.callado > 300_000));
    r.tels[0].s.motor.seek(14_000);
    r.tels[0].s.motor.play();
    r.corre(2.0);
    assert!(r.separados() < 9.0, "{}", r.separados());
    r.tels[0].s.motor.seek(1_000);
    r.corre(2.0);
    assert!(r.separados() < 9.0 && r.oye(1).unwrap() < 4_000_000, "{}", r.separados());
}

#[test]
fn quien_llega_tarde_entra_por_donde_van_y_quien_se_va_no_estorba() {
    let mut r = Red::nueva(3, (2.0, 12.0), 21);
    r.apaga_antes(2);
    r.pon(&[1, 2]);
    r.corre(8.0);
    r.tels[2].vivo = true;
    r.conecta(2);
    r.corre(4.0);
    assert!(r.separados() < 9.0 && r.tels[1].g.cola.telefonos.len() == 3);
    r.tels[1].vivo = false;
    r.tels[0].g.desconectado("1");
    r.corre(1.0);
    assert_eq!(r.tels[2].g.cola.telefonos.iter().map(|t| t.nombre.as_str()).collect::<Vec<_>>(), ["Tel 0", "Tel 2"]);
    assert!(r.separados() < 9.0);
    // Se va el anfitrión: el invitado calla.
    r.tels[0].vivo = false;
    r.tels[2].g.desconectado("0");
    r.corre(0.5);
    assert!(r.tels[2].g.perdido() && !r.tels[2].s.suena);
}
impl Red { fn apaga_antes(&mut self, i: usize) { self.tels[i].vivo = false; self.tels[0].g.desconectado(&i.to_string()); self.tels[i].g = Grupo::nuevo(false, &format!("Tel {i}")); } }

#[test]
fn un_invitado_pone_una_cancion_y_el_anfitrion_decide() {
    let mut r = Red::nueva(3, (2.0, 12.0), 9);
    r.pon(&[1]);
    r.corre(4.0);
    assert!(r.tels[1].g.pone(cancion(50)));
    r.mueve(1);
    r.corre(3.0);
    let e = &r.tels[0].entraron;
    assert_eq!((e.len(), e[0].clave, e[0].quien), (1, clave(50), 1), "llega copiada y con quién la puso");
    // Entra en la cola: el otro invitado la copia; el que la puso no.
    r.tels[0].g.pon_cola(vec![cancion(1), Cancion { quien: 1, ..cancion(50) }]);
    r.corre(3.0);
    assert!(r.tels[2].disco.contains(&clave(50)) && !r.tels[1].disco.contains(&clave(50)));
    // Cerrada: no.
    r.tels[0].g.abre(false);
    let tarde = Mensaje::Pone(cancion(51)).escribe();
    let ahora = r.t;
    r.tels[0].g.llega("1", &tarde, ahora);
    r.corre(1.0);
    assert!(!r.tels[1].g.pone(cancion(51)));
    assert_eq!(r.tels[0].entraron.len(), 1);
    // Abierta, pero nadie puede llenar el teléfono del anfitrión.
    r.tels[0].g.abre(true);
    r.corre(1.0);
    for n in 100..100 + PUESTAS_MAX as u8 + 3 { r.tels[1].g.pone(cancion(n)); }
    r.mueve(1);
    r.corre(60.0);
    assert!(r.tels[1].rechazadas.len() >= 2, "{}", r.tels[1].rechazadas.len());
    assert!(r.tels[0].entraron.len() >= 1 + PUESTAS_MAX);
}

#[test]
fn una_copia_rota_se_repite_y_despues_se_deja() {
    let mut r = Red::nueva(2, (2.0, 12.0), 33);
    r.rota = Some(clave(1));
    r.pon(&[1, 2]);
    r.corre(8.0);
    assert!(!r.tels[1].disco.contains(&clave(1)) && r.tels[1].disco.contains(&clave(2)));
    assert!(!r.tels[1].s.suena && r.tels[1].g.bajando().is_none());
    r.corre(16.0);
    assert!(r.separados() < 9.0, "la segunda sí la oye");
}

#[test]
fn un_invitado_no_puede_mandar_ni_pedir_lo_que_no_toca() {
    let mut g = Grupo::nuevo(true, "A");
    g.conectado("x");
    let di = |g: &mut Grupo, m: Mensaje| g.llega("x", &m.escribe(), 1_000);
    di(&mut g, Mensaje::Quiero(clave(1)));
    g.pon_cola(vec![cancion(1)]);
    di(&mut g, Mensaje::Quiero(clave(1)));
    assert!(g.que_hacer().is_empty(), "sin presentarse, nada");
    di(&mut g, Mensaje::Hola { nombre: "B".into() });
    di(&mut g, Mensaje::Quiero(clave(2)));
    assert!(g.que_hacer().is_empty(), "eso no está en la cola");
    di(&mut g, Mensaje::Marcha(Marcha { serie: 99, clave: clave(9), sonando: true, pos_us: 5, at_us: 5 }));
    di(&mut g, Mensaje::Cola(Cola { serie: 99, abierta: true, telefonos: vec![Telefono { id: 3, nombre: "Z".into() }], canciones: vec![] }));
    assert!(g.marcha.clave != clave(9) && g.cola.canciones.len() == 1);
    di(&mut g, Mensaje::Va { clave: clave(7), envio: 1, tamano: 10 });
    assert!(g.que_hacer().is_empty(), "nadie pidió ese archivo");
    di(&mut g, Mensaje::Quiero(clave(1)));
    assert_eq!(g.que_hacer(), [Accion::Envia { a: "x".into(), clave: clave(1) }]);
    // Otro tamaño que el prometido no se admite.
    di(&mut g, Mensaje::Pone(cancion(5)));
    di(&mut g, Mensaje::Va { clave: clave(5), envio: 1, tamano: 150_000_000 });
    assert!(g.que_hacer().is_empty());
}

#[test]
fn caben_ocho_y_un_invitado_solo_entrega_lo_que_ofrecio() {
    let mut r = Red::nueva(10, (2.0, 12.0), 3);
    r.corre(2.0);
    assert_eq!(r.tels[0].g.cola.telefonos.len(), TELEFONOS_MAX);
    assert_eq!(r.tels.iter().filter(|t| t.g.yo() == u8::MAX).count(), 2);
    let ahora = r.t;
    r.tels[1].g.llega("0", &Mensaje::Quiero(clave(77)).escribe(), ahora);
    assert!(r.tels[1].g.que_hacer().is_empty());
}

#[test]
fn los_mensajes_van_y_vuelven_y_la_basura_no_entra() {
    let cola = Cola { serie: 7, abierta: true, telefonos: vec![Telefono { id: 0, nombre: "Ñandú 🎵".into() }], canciones: vec![cancion(1), cancion(2)] };
    let todos = [Mensaje::Hola { nombre: "Ana".into() }, Mensaje::Bienvenida { id: 3 }, Mensaje::Ping { t1: -5 }, Mensaje::Pong { t1: 1, t2: 2, t3: i64::MAX },
        Mensaje::Marcha(Marcha { serie: 1, clave: clave(4), sonando: true, pos_us: 5, at_us: -6 }), Mensaje::Cola(cola), Mensaje::Quiero(clave(1)),
        Mensaje::Va { clave: clave(1), envio: -9, tamano: 5 }, Mensaje::Pone(cancion(9)), Mensaje::No(clave(2))];
    let mut azar = Azar(99);
    for m in todos {
        let b = m.escribe();
        assert_eq!(Mensaje::lee(&b), Some(m));
        for n in 0..b.len() { assert_eq!(Mensaje::lee(&b[..n]), None, "cortado"); }
        assert_eq!(Mensaje::lee(&[&b[..], &[0]].concat()), None);
        for _ in 0..3_000 { let mut x = b.clone(); let i = (azar.n() * x.len() as f64) as usize; x[i] = (azar.n() * 256.0) as u8; let _ = Mensaje::lee(&x); }
    }
    let grande = Mensaje::Cola(Cola { serie: 0, abierta: true, telefonos: (0..8).map(|i| Telefono { id: i, nombre: "x".repeat(99) }).collect(),
        canciones: (0..12).map(|_| Cancion { titulo: "ñ".repeat(300), artista: "b".repeat(300), ..cancion(1) }).collect() }).escribe();
    assert!(grande.len() < TAMANO_MAX && Mensaje::lee(&grande).is_some(), "{}", grande.len());
    assert_eq!(limpia("  a\u{202e}b\n\u{7}c ", 99), "abc");
    assert_eq!(limpia_nombre("\u{200b}"), "?");
    let mut c = cancion(1);
    c.tamano = CANCION_MAX + 1;
    assert_eq!(Mensaje::lee(&Mensaje::Pone(c).escribe()), None);
    assert_eq!(de_texto(&en_texto(&clave(171))), Some(clave(171)));
    assert_eq!(de_texto("+f".repeat(16).as_str()), None);

}
