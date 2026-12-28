//! El puente con Kotlin (`Motor.kt`). Cada función atrapa sus fallos y devuelve algo inofensivo.
//!
//! El número que guarda Kotlin es un índice de la tabla de abajo, nunca una dirección de memoria: uno viejo o
//! inventado no encuentra nada en vez de romper la app.
use std::collections::HashMap;
use std::panic::{catch_unwind, AssertUnwindSafe};
use std::sync::{Arc, Mutex, OnceLock};

use jni::objects::{JByteArray, JClass, JObject, JObjectArray, JShortArray, JString};
use jni::sys::{jboolean, jdouble, jfloat, jfloatArray, jint, jlong, jobjectArray, jstring};
use jni::JNIEnv;

use crate::altavoz::{Altavoz, Suena};
use crate::grupo::Grupo;
use crate::mensaje::TAMANO_MAX;
use crate::{musica, pez};

struct Motor { grupo: Mutex<Vista>, altavoz: Mutex<Altavoz> }
/// `anchura`: cuántos teléfonos hay, pero cambiando poco a poco, para que el pez no salte cuando uno entra o se va.
struct Vista { grupo: Grupo, anchura: f32, antes: i64 }

fn tabla() -> &'static Mutex<HashMap<i64, Arc<Motor>>> {
    static T: OnceLock<Mutex<HashMap<i64, Arc<Motor>>>> = OnceLock::new();
    T.get_or_init(Default::default)
}
fn cierra<T>(m: &Mutex<T>) -> std::sync::MutexGuard<'_, T> { m.lock().unwrap_or_else(|e| e.into_inner()) }
fn de(n: jlong) -> Option<Arc<Motor>> { cierra(tabla()).get(&n).cloned() }
fn seguro<T>(si_falla: T, f: impl FnOnce() -> Option<T>) -> T {
    catch_unwind(AssertUnwindSafe(f)).ok().flatten().unwrap_or(si_falla)
}
fn con<T>(n: jlong, f: impl FnOnce(&mut Grupo) -> T) -> Option<T> { de(n).map(|m| f(&mut cierra(&m.grupo).grupo)) }
fn texto(env: &mut JNIEnv, s: &JString) -> Option<String> { env.get_string(s).ok().map(Into::into) }

/// Lo que ve la pantalla del grupo, en JSON.
fn estado(g: &Grupo) -> String {
    let e = &g.escena;
    let escapa = |s: &str| s.chars().flat_map(|c| match c { '"' | '\\' => vec!['\\', c], c => vec![c] }).collect::<String>();
    let t: Vec<String> = e.telefonos.iter().enumerate()
        .map(|(i, t)| format!("{{\"id\":{},\"nombre\":\"{}\",\"partes\":{}}}", t.id, escapa(&t.nombre), musica::partes_de(i, g.cuantos()))).collect();
    format!("{{\"capitan\":{},\"solo\":{},\"sonando\":{},\"afinando\":{},\"cancion\":{},\"lugar\":{},\"margen\":{},\"telefonos\":[{}]}}",
        g.es_capitan(), g.sin_capitan(), e.sonando, e.afinando, e.cancion,
        g.mi_lugar().map_or(-1, |i| i as i64), g.margen().unwrap_or(-1), t.join(","))
}

#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_enjambre_Motor_abre(mut env: JNIEnv, _: JClass, capitan: jboolean, nombre: JString) -> jlong {
    seguro(0, || {
        let g = Grupo::nuevo(capitan != 0, &texto(&mut env, &nombre)?);
        let mut t = cierra(tabla());
        static SIGUE: Mutex<i64> = Mutex::new(0);
        let n = { let mut s = cierra(&SIGUE); *s += 1; *s };
        t.insert(n, Arc::new(Motor { grupo: Mutex::new(Vista { grupo: g, anchura: 0.0, antes: 0 }), altavoz: Default::default() }));
        Some(n)
    })
}

#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_enjambre_Motor_cierra(_: JNIEnv, _: JClass, n: jlong) {
    seguro((), || { cierra(tabla()).remove(&n); Some(()) })
}

#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_enjambre_Motor_conexion(mut env: JNIEnv, _: JClass, n: jlong, quien: JString, abierta: jboolean, ahora: jlong) {
    seguro((), || {
        let q = texto(&mut env, &quien)?;
        con(n, |g| if abierta != 0 { g.conectado(&q) } else { g.desconectado(&q, ahora) })
    })
}

#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_enjambre_Motor_llega(mut env: JNIEnv, _: JClass, n: jlong, quien: JString, bytes: JByteArray, ahora: jlong) {
    seguro((), || {
        if env.get_array_length(&bytes).ok()? as usize > TAMANO_MAX { return None }
        let (q, b) = (texto(&mut env, &quien)?, env.convert_byte_array(&bytes).ok()?);
        con(n, |g| g.llega(&q, &b, ahora))
    })
}

/// Avanza y devuelve lo que hay que enviar: destino, bytes, destino, bytes…
#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_enjambre_Motor_late(mut env: JNIEnv, _: JClass, n: jlong, ahora: jlong) -> jobjectArray {
    seguro(std::ptr::null_mut(), || {
        let salida = con(n, |g| { g.late(ahora); g.saca() })?;
        let a: JObjectArray = env.new_object_array(salida.len() as i32 * 2, "java/lang/Object", JObject::null()).ok()?;
        for (i, (q, b)) in salida.iter().enumerate() {
            let (q, b) = (env.new_string(q).ok()?, env.byte_array_from_slice(b).ok()?);
            env.set_object_array_element(&a, i as i32 * 2, &q).ok()?;
            env.set_object_array_element(&a, i as i32 * 2 + 1, &b).ok()?;
            let _ = (env.delete_local_ref(q), env.delete_local_ref(b));
        }
        Some(a.into_raw())
    })
}

/// `que`: 0 parar, 1 tocar, 2 cancion `a`, 3 afinar (`a` 0 o 1), 4 mover el teléfono `a` `b` sitios.
#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_enjambre_Motor_ordena(_: JNIEnv, _: JClass, n: jlong, que: jint, a: jint, b: jint, ahora: jlong) {
    seguro((), || con(n, |g| match que {
        0 => g.sonar(false, ahora),
        1 => g.sonar(true, ahora),
        2 => if let Ok(c) = u8::try_from(a) { g.cancion(c, ahora) },
        3 => g.afinar(a != 0, ahora),
        4 => if let Ok(id) = u8::try_from(a) { g.mover(id, b, ahora) },
        _ => {}
    }))
}

#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_enjambre_Motor_toca(_: JNIEnv, _: JClass, n: jlong, x: jfloat, y: jfloat, ahora: jlong) {
    seguro((), || con(n, |g| g.tocar(x, y, ahora)))
}

#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_enjambre_Motor_estado(env: JNIEnv, _: JClass, n: jlong) -> jstring {
    seguro(std::ptr::null_mut(), || Some(env.new_string(con(n, |g| estado(g))?).ok()?.into_raw()))
}

/// Un trozo de sonido mono que saldrá por el altavoz en `sale` (µs del reloj de este teléfono, ajuste incluido).
/// Devuelve cuánto se separaba de su sitio (s).
#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_enjambre_Motor_suena(env: JNIEnv, _: JClass, n: jlong, sale: jlong, ritmo: jint, pcm: JShortArray) -> jdouble {
    seguro(0.0, || {
        let m = de(n)?;
        let largo = env.get_array_length(&pcm).ok()? as usize;
        let (que, debe, partes) = {
            let v = cierra(&m.grupo);
            let g = &v.grupo;
            match g.hora(sale).and_then(|h| g.segundo(h)) {
                Some(s) if g.escena.afinando => (Suena::Clic, s, 0),
                Some(s) => (Suena::Cancion(g.escena.cancion as usize), s, g.mis_partes()),
                None => (Suena::Nada, 0.0, 0),
            }
        };
        let mut out = vec![0i16; largo];
        let mut a = cierra(&m.altavoz);
        a.llena(que, debe, partes, ritmo.max(8000) as f64, &mut out);
        env.set_short_array_region(&pcm, 0, &out).ok()?;
        Some(a.error)
    })
}

/// Lo que hay que pintar ahora: [toques, x, y, edad…, 5 brillos (0 si la parte no es mía), lomo, chicos]. Vacío: nada.
#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_enjambre_Motor_cuadro(env: JNIEnv, _: JClass, n: jlong, ahora: jlong) -> jfloatArray {
    seguro(std::ptr::null_mut(), || {
        let m = de(n)?;
        let mut out = Vec::with_capacity(96);
        {
            let mut v = cierra(&m.grupo);
            if let (Some(hora), Some(lugar)) = (v.grupo.hora(ahora), v.grupo.mi_lugar()) {
                let meta = v.grupo.cuantos() as f32;
                let pasa = (ahora.saturating_sub(v.antes) as f64 / 1e6).clamp(0.0, 1.0) as f32;
                v.anchura = if v.anchura == 0.0 { meta } else { v.anchura + (meta - v.anchura) * (1.0 - (-1.8 * pasa).exp()) };
                v.antes = ahora;
                let (t, g) = (hora as f64 / 1e6, &v.grupo);
                out.push(0.0);
                for c in &g.escena.toques {
                    let edad = (t - c.cuando as f64 / 1e6) as f32;
                    if (0.0..5.0).contains(&edad) { out.extend([c.x - lugar as f32 * pez::PASO, c.y, edad]); out[0] += 1.0; }
                }
                let s = g.segundo(hora).filter(|_| g.escena.sonando);
                let mias = g.mis_partes();
                for p in 0..musica::PARTES {
                    out.push(match s { Some(s) if mias >> p & 1 == 1 => musica::cancion(g.escena.cancion as usize).brillo(p, s), _ => 0.0 });
                }
                pez::pinta(t, v.anchura, lugar, &g.escena.toques, &mut out);
            }
        }
        let a = env.new_float_array(out.len() as i32).ok()?;
        env.set_float_array_region(&a, 0, &out).ok()?;
        Some(a.into_raw())
    })
}

