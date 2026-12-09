//! Puente con Kotlin (`com.zirakusa.stone.nativeapp.motor.MotorNative`). Fino a propósito: Kotlin solo abre
//! descriptores de archivo (permisos de Android) y Rust hace el trabajo. Los descriptores que llegan aquí pasan a
//! ser de Rust y se cierran al terminar.
#![allow(non_snake_case)]

use std::fs::File;
use std::os::fd::FromRawFd;

use jni::objects::{JClass, JObject, JString, JValue};
use jni::sys::{jint, jlong, jstring};
use jni::JNIEnv;

use crate::catalog::{Catalog, Entry, SourceFile};
use crate::convert::{self, Converted};

fn to_java(env: &mut JNIEnv, text: &str) -> jstring {
    env.new_string(text).map(|s| s.into_raw()).unwrap_or(std::ptr::null_mut())
}

fn from_java(env: &mut JNIEnv, text: &JString) -> String {
    env.get_string(text).map(|s| s.into()).unwrap_or_default()
}

/// SAFETY: el descriptor lo entrega Kotlin con `detachFd()`, así que nadie más lo cierra.
fn file(fd: jint) -> Option<File> {
    (fd >= 0).then(|| unsafe { File::from_raw_fd(fd) })
}

fn catalog<'a>(handle: jlong) -> Option<&'a mut Catalog> {
    // SAFETY: `handle` sale de `catalogOpen` y Kotlin lo usa desde un solo hilo hasta `catalogClose`.
    (handle != 0).then(|| unsafe { &mut *(handle as *mut Catalog) })
}

#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_MotorNative_catalogOpen(
    mut env: JNIEnv, _: JClass, json: JString,
) -> jlong {
    let text = from_java(&mut env, &json);
    Box::into_raw(Box::new(Catalog::from_json(&text))) as jlong
}

#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_MotorNative_catalogClose(_: JNIEnv, _: JClass, handle: jlong) {
    if handle != 0 {
        // SAFETY: ver `catalog`; tras esto Kotlin olvida el número.
        drop(unsafe { Box::from_raw(handle as *mut Catalog) });
    }
}

#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_MotorNative_catalogJson(
    mut env: JNIEnv, _: JClass, handle: jlong,
) -> jstring {
    let json = catalog(handle).map(|c| c.to_json()).unwrap_or_default();
    to_java(&mut env, &json)
}

/// `sources`: lista JSON de `SourceFile`. Devuelve la lista JSON de los que faltan por convertir.
#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_MotorNative_catalogPending(
    mut env: JNIEnv, _: JClass, handle: jlong, sources: JString,
) -> jstring {
    let text = from_java(&mut env, &sources);
    let list: Vec<SourceFile> = serde_json::from_str(&text).unwrap_or_default();
    let pending: Vec<&SourceFile> = catalog(handle).map(|c| c.pending(&list)).unwrap_or_default();
    let json = serde_json::to_string(&pending).unwrap_or_else(|_| "[]".into());
    to_java(&mut env, &json)
}

#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_MotorNative_catalogFileName(
    mut env: JNIEnv, _: JClass, handle: jlong, source: JString, title: JString, artist: JString,
) -> jstring {
    let source: Option<SourceFile> = serde_json::from_str(&from_java(&mut env, &source)).ok();
    let (title, artist) = (from_java(&mut env, &title), from_java(&mut env, &artist));
    let name = match (catalog(handle), source) {
        (Some(c), Some(s)) => c.file_name_for(&s, &title, &artist),
        _ => String::new(),
    };
    to_java(&mut env, &name)
}

/// Guarda una canción convertida. `info` es el JSON que devolvió `convert`.
#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_MotorNative_catalogPut(
    mut env: JNIEnv, _: JClass, handle: jlong, source: JString, file: JString, cover: JString, info: JString,
) -> jint {
    let source: Option<SourceFile> = serde_json::from_str(&from_java(&mut env, &source)).ok();
    let info: Option<Converted> = serde_json::from_str(&from_java(&mut env, &info)).ok();
    let file = from_java(&mut env, &file);
    let cover = Some(from_java(&mut env, &cover)).filter(|c| !c.is_empty());
    match (catalog(handle), source, info) {
        (Some(c), Some(source), Some(info)) if !file.is_empty() => {
            c.put(Entry { source, file, cover, info });
            c.entries.len() as jint
        }
        _ => -1,
    }
}

/// Lee de `inFd` (MP3, AAC, FLAC, OGG o WAV) y escribe `.mpt4` en `outFd`.
/// `listener` es un `MotorNative.Listener`: `onProgress(ms): Boolean` (false = cancelar) y `onCover(ByteArray)`.
/// Devuelve JSON: `{"ok":true,"info":{…}}` o `{"ok":false,"error":"…","cancelled":bool}`.
#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_MotorNative_convert(
    mut env: JNIEnv, _: JClass, in_fd: jint, extension: JString, out_fd: jint, quality: jint, listener: JObject,
) -> jstring {
    let extension = from_java(&mut env, &extension);
    let (Some(input), Some(output)) = (file(in_fd), file(out_fd)) else {
        return to_java(&mut env, r#"{"ok":false,"error":"sin archivo","cancelled":false}"#);
    };
    let mut output = std::io::BufWriter::with_capacity(256 * 1024, output);
    let mut cover = None;
    let result = convert::convert(input, &extension, &mut output, quality.clamp(0, 2) as u8, &mut cover, |ms| {
        env.call_method(&listener, "onProgress", "(J)Z", &[JValue::Long(ms as jlong)])
            .and_then(|v| v.z())
            .unwrap_or(false)
    });
    if let Some(bytes) = cover {
        if let Ok(array) = env.byte_array_from_slice(&bytes) {
            let _ = env.call_method(&listener, "onCover", "([B)V", &[JValue::Object(&array)]);
        }
    }
    let json = match result {
        Ok(info) => serde_json::json!({ "ok": true, "info": info }).to_string(),
        Err(e) => serde_json::json!({
            "ok": false, "error": e.to_string(), "cancelled": e == convert::ConvertError::Cancelled
        })
        .to_string(),
    };
    if env.exception_check().unwrap_or(false) {
        let _ = env.exception_clear();
    }
    to_java(&mut env, &json)
}
