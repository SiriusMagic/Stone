//! El puente del grupo con Kotlin (`motor/TogetherNative.kt`). Compilado también para el PC: las pruebas de la app juntan
//! teléfonos de mentira de verdad.
//!
//! El número que guarda Kotlin es un índice de la tabla de abajo, nunca una dirección de memoria: uno viejo o inventado
//! no encuentra nada en vez de romper la app.
#![allow(non_snake_case)]

use std::collections::{HashMap, HashSet};
use std::sync::{Arc, Mutex, MutexGuard, OnceLock};

use jni::objects::{JByteArray, JClass, JObject, JObjectArray, JString};
use jni::sys::{jboolean, jint, jlong, jobjectArray, jstring};
use jni::JNIEnv;
use serde::Deserialize;
use serde_json::json;

use super::grupo::{Accion, Grupo};
use super::mensaje::{de_texto, en_texto, Cancion, Clave, Marcha, TAMANO_MAX};
use crate::pegado::Linea;

struct Vista { grupo: Grupo, mudas: HashSet<Clave> }

fn tabla() -> MutexGuard<'static, (i64, HashMap<i64, Arc<Mutex<Vista>>>)> {
    static T: OnceLock<Mutex<(i64, HashMap<i64, Arc<Mutex<Vista>>>)>> = OnceLock::new();
    T.get_or_init(Default::default).lock().unwrap_or_else(|e| e.into_inner())
}
fn seguro<T>(si_falla: T, f: impl FnOnce() -> Option<T>) -> T { crate::guard(None, f).unwrap_or(si_falla) }
fn con<T>(n: jlong, f: impl FnOnce(&mut Vista) -> T) -> Option<T> {
    let v = tabla().1.get(&n).cloned()?;
    let mut v = v.lock().unwrap_or_else(|e| e.into_inner());
    Some(f(&mut v))
}
fn texto(env: &mut JNIEnv, s: &JString) -> Option<String> { env.get_string(s).ok().map(Into::into) }
fn da(env: &JNIEnv, s: String) -> Option<jstring> { Some(env.new_string(s).ok()?.into_raw()) }

/// Una canción como la dice Kotlin.
#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct Dicha { key: String, #[serde(default)] title: String, #[serde(default)] artist: String, #[serde(default)] duration_ms: u32, size: u64, #[serde(default)] by: u8 }
impl Dicha {
    fn cancion(self) -> Option<Cancion> {
        Some(Cancion { clave: de_texto(&self.key)?, titulo: self.title, artista: self.artist, dura_ms: self.duration_ms, tamano: self.size, quien: self.by })
    }
}
fn cuenta(c: &Cancion) -> serde_json::Value {
    json!({ "key": en_texto(&c.clave), "title": c.titulo, "artist": c.artista, "durationMs": c.dura_ms, "size": c.tamano, "by": c.quien })
}

/// Lo que ve la pantalla.
fn estado(v: &Vista, ahora: i64) -> serde_json::Value {
    let g = &v.grupo;
    let (m, d) = (&g.marcha, g.desfase());
    let pos = if m.sonando { Linea { track: 0, pos_us: m.pos_us, at_us: m.at_us }.debe(ahora.saturating_add(d.map_or(0, |d| d.0))) } else { m.pos_us };
    let canciones: Vec<_> = g.cola.canciones.iter().map(|c| {
        let mut j = cuenta(c);
        j["here"] = json!(g.es_anfitrion() || g.tiene(&c.clave));
        j["mute"] = json!(v.mudas.contains(&c.clave));
        j
    }).collect();
    json!({
        "host": g.es_anfitrion(), "me": g.yo(), "inside": g.es_anfitrion() || g.yo() != u8::MAX, "lost": g.perdido(),
        "open": g.cola.abierta, "playing": m.sonando, "key": en_texto(&m.clave), "positionMs": pos.max(0) / 1000,
        "marginMs": d.map_or(-1.0, |d| d.1 as f64 / 1000.0), "copying": g.bajando().map(|c| en_texto(&c)),
        "phones": g.cola.telefonos.iter().map(|t| json!({ "id": t.id, "name": t.nombre })).collect::<Vec<_>>(), "songs": canciones,
    })
}

/// Lo que necesita el reproductor de un invitado: marcha, desfase, la siguiente y las copias que ya están.
pub type Sigue = (Option<Marcha>, Option<i64>, Option<Clave>, HashSet<Clave>);
pub fn que_sigue(n: i64) -> Option<Sigue> {
    con(n, |v| {
        let g = &v.grupo;
        let tengo = g.cola.canciones.iter().map(|c| c.clave).filter(|c| g.tiene(c)).collect();
        (Some(g.marcha).filter(|_| !g.perdido()), g.desfase().map(|d| d.0), g.luego(), tengo)
    })
}
pub fn pon_mudas(n: i64, mudas: &HashMap<Clave, String>) {
    con(n, |v| if v.mudas.len() != mudas.len() { v.mudas = mudas.keys().copied().collect() });
}

#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_TogetherNative_open(mut env: JNIEnv, _: JClass, host: jboolean, name: JString) -> jlong {
    seguro(0, || {
        let grupo = Grupo::nuevo(host != 0, &texto(&mut env, &name)?);
        let mut t = tabla();
        t.0 += 1;
        let n = t.0;
        t.1.insert(n, Arc::new(Mutex::new(Vista { grupo, mudas: HashSet::new() })));
        Some(n)
    })
}

#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_TogetherNative_close(_: JNIEnv, _: JClass, n: jlong) {
    seguro((), || { tabla().1.remove(&n); Some(()) })
}

#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_TogetherNative_connection(mut env: JNIEnv, _: JClass, n: jlong, who: JString, open: jboolean) {
    seguro((), || {
        let q = texto(&mut env, &who)?;
        con(n, |v| if open != 0 { v.grupo.conectado(&q) } else { v.grupo.desconectado(&q) })
    })
}

#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_TogetherNative_arrived(mut env: JNIEnv, _: JClass, n: jlong, who: JString, bytes: JByteArray, now_us: jlong) {
    seguro((), || {
        if env.get_array_length(&bytes).ok()? as usize > TAMANO_MAX { return None }
        let (q, b) = (texto(&mut env, &who)?, env.convert_byte_array(&bytes).ok()?);
        con(n, |v| v.grupo.llega(&q, &b, now_us))
    })
}

/// Avanza y devuelve lo que hay que enviar: destino, bytes, destino, bytes…
#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_TogetherNative_beat(mut env: JNIEnv, _: JClass, n: jlong, now_us: jlong) -> jobjectArray {
    seguro(std::ptr::null_mut(), || {
        let salida = con(n, |v| { v.grupo.late(now_us); v.grupo.saca() })?;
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

/// Lo que tiene que hacer Kotlin, en JSON: `send` (to, key), `receive` (from, key, transfer, size), `cancel` (key),
/// `add` (song) y `refused` (key). `null` si nada.
#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_TogetherNative_todo(env: JNIEnv, _: JClass, n: jlong) -> jstring {
    seguro(std::ptr::null_mut(), || {
        let que = con(n, |v| v.grupo.que_hacer()).filter(|q| !q.is_empty())?;
        let j: Vec<_> = que.into_iter().map(|a| match a {
            Accion::Envia { a, clave } => json!({ "do": "send", "to": a, "key": en_texto(&clave) }),
            Accion::Recibe { de, clave, envio, tamano } => json!({ "do": "receive", "from": de, "key": en_texto(&clave), "transfer": envio, "size": tamano }),
            Accion::Corta { clave } => json!({ "do": "cancel", "key": en_texto(&clave) }),
            Accion::Entra(c) => json!({ "do": "add", "song": cuenta(&c) }),
            Accion::Rechazada(clave) => json!({ "do": "refused", "key": en_texto(&clave) }),
        }).collect();
        da(&env, serde_json::Value::Array(j).to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_TogetherNative_state(env: JNIEnv, _: JClass, n: jlong, now_us: jlong) -> jstring {
    seguro(std::ptr::null_mut(), || da(&env, con(n, |v| estado(v, now_us))?.to_string()))
}

/// `what`: 0 la copia de `key` está completa y comprobada, 1 falló, 2 llegaron más bytes, 3 se borró.
#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_TogetherNative_file(mut env: JNIEnv, _: JClass, n: jlong, key: JString, what: jint, now_us: jlong) {
    seguro((), || {
        let c = de_texto(&texto(&mut env, &key)?)?;
        con(n, |v| match what {
            0 => v.grupo.listo(c, now_us),
            1 => v.grupo.fallo(c, now_us),
            2 => v.grupo.avanza(&c, now_us),
            3 => v.grupo.olvida(&c),
            _ => {}
        })
    })
}

/// Kotlin va a enviar `key` a `to` con el envío `transfer`; con `size` 0, no pudo abrirla.
#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_TogetherNative_sending(mut env: JNIEnv, _: JClass, n: jlong, to: JString, key: JString, transfer: jlong, size: jlong) {
    seguro((), || {
        let (a, c) = (texto(&mut env, &to)?, de_texto(&texto(&mut env, &key)?)?);
        con(n, |v| if size > 0 { v.grupo.envio(&a, c, transfer, size as u64) } else { v.grupo.no_hay(&a, c) })
    })
}

/// (Anfitrión) `key` va por `position_us` y se oye a las `at_us`.
#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_TogetherNative_playing(mut env: JNIEnv, _: JClass, n: jlong, key: JString, playing: jboolean, position_us: jlong, at_us: jlong, now_us: jlong) {
    seguro((), || {
        let c = de_texto(&texto(&mut env, &key)?)?;
        con(n, |v| v.grupo.suena(c, playing != 0, position_us, at_us, now_us))
    })
}

/// (Anfitrión) la que suena y las siguientes, en JSON.
#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_TogetherNative_queue(mut env: JNIEnv, _: JClass, n: jlong, songs: JString) {
    seguro((), || {
        let c: Vec<Dicha> = serde_json::from_str(&texto(&mut env, &songs)?).ok()?;
        con(n, |v| v.grupo.pon_cola(c.into_iter().filter_map(Dicha::cancion).collect()))
    })
}

/// (Anfitrión) los invitados pueden poner canciones.
#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_TogetherNative_allow(_: JNIEnv, _: JClass, n: jlong, on: jboolean) {
    seguro((), || con(n, |v| v.grupo.abre(on != 0)))
}

/// (Invitado) ofrece una canción de este teléfono.
#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_TogetherNative_offer(mut env: JNIEnv, _: JClass, n: jlong, song: JString) -> jboolean {
    seguro(0, || {
        let c = serde_json::from_str::<Dicha>(&texto(&mut env, &song)?).ok()?.cancion()?;
        con(n, |v| v.grupo.pone(c) as jboolean)
    })
}
