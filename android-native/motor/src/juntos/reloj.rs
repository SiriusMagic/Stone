//! La hora del capitán vista desde otro teléfono. Cada ida y vuelta da una muestra; las que tardaron más llegaron tarde
//! por una cola en algún lado y mienten, así que solo cuentan las más rápidas de los últimos segundos.
use std::collections::VecDeque;

/// Muestras más viejas que esto no cuentan: los relojes de dos teléfonos se separan hasta ~50 µs por segundo.
const VIDA_US: i64 = 20_000_000;
const CABEN: usize = 96;
/// Una vuelta más lenta que esto no sirve para nada.
const VUELTA_MAX_US: i64 = 2_000_000;

#[derive(Clone, Copy, Debug)]
struct Muestra { cuando: i64, desfase: i64, vuelta: i64 }

#[derive(Default, Debug)]
pub struct Reloj { muestras: VecDeque<Muestra> }

impl Reloj {
    /// `t1` salida y `t4` llegada en este teléfono; `t2` llegada y `t3` salida en el del capitán (µs).
    /// Los números vienen de fuera: si no tienen sentido se ignoran.
    pub fn anade(&mut self, t1: i64, t2: i64, t3: i64, t4: i64) -> bool {
        let (Some(ida), Some(regreso), Some(fuera), Some(alli)) =
            (t2.checked_sub(t1), t3.checked_sub(t4), t4.checked_sub(t1), t3.checked_sub(t2)) else { return false };
        if alli < 0 || fuera < alli || fuera - alli > VUELTA_MAX_US { return false }
        let Some(suma) = ida.checked_add(regreso) else { return false };
        self.muestras.push_back(Muestra { cuando: t4, desfase: suma / 2, vuelta: fuera - alli });
        while self.muestras.len() > CABEN { self.muestras.pop_front(); }
        while self.muestras.front().is_some_and(|m| t4.saturating_sub(m.cuando) > VIDA_US) { self.muestras.pop_front(); }
        true
    }

    /// (lo que hay que sumar al reloj de aquí para tener el del capitán, la vuelta más rápida), en µs.
    pub fn desfase(&self) -> Option<(i64, i64)> {
        let mejor = self.muestras.iter().map(|m| m.vuelta).min()?;
        let tope = mejor + (mejor / 4).max(400);
        let mut buenas: Vec<i64> = self.muestras.iter().filter(|m| m.vuelta <= tope).map(|m| m.desfase).collect();
        buenas.sort_unstable();
        Some((buenas[buenas.len() / 2], mejor))
    }

    pub fn cuantas(&self) -> usize { self.muestras.len() }
}
