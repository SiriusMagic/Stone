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

/// `known`: lista JSON de direcciones de originales que ya tiene la biblioteca. Devuelve la lista JSON de
/// canciones convertidas (`LibrarySong`) para mostrarlas y reproducirlas desde la carpeta de destino.
#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_MotorNative_catalogLibrary(
    mut env: JNIEnv, _: JClass, handle: jlong, known: JString,
) -> jstring {
    let text = from_java(&mut env, &known);
    let known: Vec<String> = serde_json::from_str(&text).unwrap_or_default();
    let songs = catalog(handle).map(|c| c.library(&known)).unwrap_or_default();
    let json = serde_json::to_string(&songs).unwrap_or_else(|_| "[]".into());
    to_java(&mut env, &json)
}

/// `sources`: lista JSON de `SourceFile`. Devuelve el plan JSON: `{pending, unsupported, invalid, converted}`.
#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_MotorNative_catalogPending(
    mut env: JNIEnv, _: JClass, handle: jlong, sources: JString,
) -> jstring {
    let text = from_java(&mut env, &sources);
    let plan = catalog(handle).map(|c| c.plan(&text)).unwrap_or_default();
    let json = serde_json::to_string(&plan).unwrap_or_else(|_| "{}".into());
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
    let result = crate::guard(Err(convert::ConvertError::Read("el archivo está dañado".into())), || {
        convert::convert(input, &extension, &mut output, quality.clamp(0, 2) as u8, &mut cover, |ms| {
            env.call_method(&listener, "onProgress", "(J)Z", &[JValue::Long(ms as jlong)])
                .and_then(|v| v.z())
                .unwrap_or(false)
        })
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

/// Convierte cualquier audio soportado de `inFd` a `.mmpt2` en `outFd`, sin recomprimir (el perfil se aplica al reproducir).
/// Devuelve `{"ok":true}` o `{"ok":false,"error":"…"}`. Los descriptores pasan a Rust y se cierran aquí.
#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_MotorNative_mmpt2Convert(
    mut env: JNIEnv, _: JClass, in_fd: jint, extension: JString, out_fd: jint, title: JString,
) -> jstring {
    let extension = from_java(&mut env, &extension);
    let title = from_java(&mut env, &title);
    let (Some(mut input), Some(mut output)) = (file(in_fd), file(out_fd)) else {
        return to_java(&mut env, r#"{"ok":false,"error":"sin archivo"}"#);
    };
    let json = crate::guard(r#"{"ok":false,"error":"el archivo está dañado"}"#.to_string(), || {
        use std::io::{Read, Write};
        let mut data = Vec::new();
        if let Err(e) = input.read_to_end(&mut data) {
            return serde_json::json!({ "ok": false, "error": format!("no se pudo leer: {e}") }).to_string();
        }
        match convertidor::a_mmpt2(&data, &extension, &title) {
            Ok(bytes) => match output.write_all(&bytes).and_then(|_| output.flush()) {
                Ok(()) => serde_json::json!({ "ok": true, "bytes": bytes.len() }).to_string(),
                Err(e) => serde_json::json!({ "ok": false, "error": format!("no se pudo escribir: {e}") }).to_string(),
            },
            Err(e) => serde_json::json!({ "ok": false, "error": e }).to_string(),
        }
    });
    to_java(&mut env, &json)
}

/// Ficha y formato de un `.mmpt2` sin reproducirlo:
/// `{"ok":true,"title","artist","album","year","durationMs","sampleRate","channels","tags":{…},"lyrics":[{"ms","text"}],
/// "hasCover","sourceRead"}` o `{"ok":false,"error"}`. Lee solo cabecera, tabla, HEAD, SEEK, TAGS y LYRC (nunca el audio
/// ni la portada). El descriptor pasa a Rust.
#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_MotorNative_mmpt2Info(mut env: JNIEnv, _: JClass, fd: jint) -> jstring {
    let Some(input) = file(fd) else {
        return to_java(&mut env, r#"{"ok":false,"error":"sin archivo"}"#);
    };
    let json = crate::guard(r#"{"ok":false,"error":"el archivo está dañado"}"#.to_string(), || {
        let extra = input.try_clone().ok().and_then(|f| crate::mmpt2::ficha_extra(f).ok()).unwrap_or_default();
        match crate::mmpt2::Mmpt2Reader::open(input) {
            Ok(r) => {
                let (channels, sample_rate) = r.format();
                let m = r.meta();
                let tags: serde_json::Map<String, serde_json::Value> =
                    extra.tags.iter().map(|(k, v)| (k.clone(), serde_json::Value::from(v.clone()))).collect();
                let lyrics: Vec<_> =
                    extra.lyrics.iter().map(|(ms, text)| serde_json::json!({ "ms": ms, "text": text })).collect();
                let source_read = extra.tags.iter().any(|(k, _)| k == "FUENTE_LEIDA");
                serde_json::json!({
                    "ok": true, "title": m.title, "artist": m.artist, "album": m.album, "year": m.year,
                    "durationMs": r.duration_ms(), "sampleRate": sample_rate, "channels": channels,
                    "tags": tags, "lyrics": lyrics, "hasCover": extra.has_cover, "sourceRead": source_read,
                })
                .to_string()
            }
            Err(e) => serde_json::json!({ "ok": false, "error": e }).to_string(),
        }
    });
    to_java(&mut env, &json)
}

/// Bytes de la portada de un `.mmpt2` (bloque PICT), o `null` si no tiene. El descriptor pasa a Rust.
#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_MotorNative_mmpt2Cover(
    env: JNIEnv, _: JClass, fd: jint,
) -> jni::sys::jbyteArray {
    let Some(input) = file(fd) else { return std::ptr::null_mut() };
    let picture = crate::guard(None, || crate::mmpt2::portada(input).ok().flatten());
    match picture {
        Some(p) => env.byte_array_from_slice(&p.data).map(|a| a.into_raw()).unwrap_or(std::ptr::null_mut()),
        None => std::ptr::null_mut(),
    }
}

/// Completa la ficha de un `.mmpt2` ya convertido (`mmptFd`) con las etiquetas, la portada y la letra de su fuente
/// (`srcFd`), y escribe el resultado en `outFd`. El audio no se vuelve a codificar. Devuelve `{"ok":true}` o
/// `{"ok":false,"error"}`. Los tres descriptores pasan a Rust y se cierran aquí.
#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_MotorNative_mmpt2Complete(
    mut env: JNIEnv, _: JClass, src_fd: jint, extension: JString, mmpt_fd: jint, out_fd: jint, title: JString,
) -> jstring {
    let extension = from_java(&mut env, &extension);
    let title = from_java(&mut env, &title);
    let (Some(mut source), Some(mut mmpt), Some(mut output)) = (file(src_fd), file(mmpt_fd), file(out_fd)) else {
        return to_java(&mut env, r#"{"ok":false,"error":"sin archivo"}"#);
    };
    let json = crate::guard(r#"{"ok":false,"error":"el archivo está dañado"}"#.to_string(), || {
        use std::io::{Read, Write};
        let (mut fuente, mut actual) = (Vec::new(), Vec::new());
        if let Err(e) = source.read_to_end(&mut fuente).and_then(|_| mmpt.read_to_end(&mut actual)) {
            return serde_json::json!({ "ok": false, "error": format!("no se pudo leer: {e}") }).to_string();
        }
        match convertidor::completa_ficha(&actual, &fuente, &extension, &title) {
            Ok(bytes) => match output.write_all(&bytes).and_then(|_| output.flush()) {
                Ok(()) => serde_json::json!({ "ok": true, "bytes": bytes.len() }).to_string(),
                Err(e) => serde_json::json!({ "ok": false, "error": format!("no se pudo escribir: {e}") }).to_string(),
            },
            Err(e) => serde_json::json!({ "ok": false, "error": e }).to_string(),
        }
    });
    to_java(&mut env, &json)
}

/// Canciones del índice con más calidad que `quality`: JSON `[{"source":"…","file":"…","duration_ms":…}]`.
#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_MotorNative_catalogCompressible(
    mut env: JNIEnv, _: JClass, handle: jlong, quality: jint,
) -> jstring {
    let list: Vec<_> = catalog(handle)
        .map(|c| {
            c.compressible(quality.clamp(0, 2) as u8)
                .into_iter()
                .map(|e| serde_json::json!({ "source": e.source.id, "file": e.file, "duration_ms": e.info.duration_ms }))
                .collect()
        })
        .unwrap_or_default();
    to_java(&mut env, &serde_json::Value::Array(list).to_string())
}

/// Anota la nueva calidad de una canción ya recomprimida. `false` si no está en el índice.
#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_MotorNative_catalogRecompressed(
    mut env: JNIEnv, _: JClass, handle: jlong, source: JString, quality: jint, channels: jint, bytes: jlong,
) -> jni::sys::jboolean {
    let source = from_java(&mut env, &source);
    let r = convert::Recompressed { quality: quality.clamp(0, 2) as u8, channels: channels.clamp(1, 255) as u8, bytes: bytes.max(0) as u64 };
    let ok = catalog(handle).is_some_and(|c| c.recompressed(&source, r));
    ok as jni::sys::jboolean
}

/// Lee un `.mpt4` de `inFd` y lo escribe en `outFd` con la calidad `quality` (el motor baja la compresión).
/// `listener.onProgress(ms)` devuelve `false` para cancelar. Devuelve JSON `{"ok":true,"info":{quality,channels,bytes}}`
/// o `{"ok":false,"error":"…","cancelled":bool}`.
#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_MotorNative_recompress(
    mut env: JNIEnv, _: JClass, in_fd: jint, out_fd: jint, quality: jint, listener: JObject,
) -> jstring {
    let (Some(input), Some(output)) = (file(in_fd), file(out_fd)) else {
        return to_java(&mut env, r#"{"ok":false,"error":"sin archivo","cancelled":false}"#);
    };
    let input = std::io::BufReader::with_capacity(256 * 1024, input);
    let mut output = std::io::BufWriter::with_capacity(256 * 1024, output);
    let result = crate::guard(Err(convert::ConvertError::Read("el archivo está dañado".into())), || {
        convert::recompress(input, &mut output, quality.clamp(0, 2) as u8, |ms| {
            env.call_method(&listener, "onProgress", "(J)Z", &[JValue::Long(ms as jlong)])
                .and_then(|v| v.z())
                .unwrap_or(false)
        })
    });
    if env.exception_check().unwrap_or(false) {
        let _ = env.exception_clear();
    }
    let json = match result {
        Ok(info) => serde_json::json!({ "ok": true, "info": info }).to_string(),
        Err(e) => serde_json::json!({
            "ok": false, "error": e.to_string(), "cancelled": e == convert::ConvertError::Cancelled
        })
        .to_string(),
    };
    to_java(&mut env, &json)
}

// ── Reproductor ────────────────────────────────────────────────────────────────────────────────────────────

use std::sync::Arc;

use jni::sys::{jboolean, jfloat, jlongArray, JNI_FALSE, JNI_TRUE};

use crate::output::Output;
use crate::player::{Engine, Original, Pcm};

/// Lo que Kotlin sostiene con un número: el motor, su salida y su hilo de decodificación.
struct Player {
    engine: Arc<Engine>,
    output: Output,
    decoder: Option<std::thread::JoinHandle<()>>,
    /// Video de la canción actual (fase 3), si es un video.
    video: Option<crate::video::Video>,
}

fn player<'a>(handle: jlong) -> Option<&'a mut Player> {
    // SAFETY: `handle` sale de `playerCreate`; Kotlin lo usa desde un solo hilo hasta `playerRelease`.
    (handle != 0).then(|| unsafe { &mut *(handle as *mut Player) })
}

/// `kind` 0 = `.mpt4` convertido, 1 = original sin convertir (MP3, FLAC…), 2 = `.mmpt2` (por partes, desde disco).
fn open_pcm(env: &mut JNIEnv, fd: jint, kind: jint, extension: &JString) -> Option<Box<dyn Pcm>> {
    let file = file(fd)?;
    let ext = if kind == 1 { from_java(env, extension) } else { String::new() };
    crate::guard(None, move || {
        if kind == 0 {
            crate::convert::Mpt4Reader::open(file).ok().map(|r| Box::new(r) as Box<dyn Pcm>)
        } else if kind == 2 {
            crate::mmpt2::Mmpt2Reader::open(file).ok().map(|r| Box::new(r) as Box<dyn Pcm>)
        } else {
            crate::source::open(file, &ext).ok().map(|o| Box::new(Original(o)) as Box<dyn Pcm>)
        }
    })
}

#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_MotorNative_playerCreate(_: JNIEnv, _: JClass) -> jlong {
    let engine = Engine::new();
    let decoder = Some(engine.spawn_decoder());
    Box::into_raw(Box::new(Player { engine, output: Output::new(), decoder, video: None })) as jlong
}

#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_MotorNative_playerRelease(_: JNIEnv, _: JClass, handle: jlong) {
    if handle == 0 {
        return;
    }
    // SAFETY: ver `player`; tras esto Kotlin olvida el número.
    let mut p = unsafe { Box::from_raw(handle as *mut Player) };
    p.video = None;
    p.output.close();
    p.engine.shutdown();
    if let Some(t) = p.decoder.take() {
        let _ = t.join();
    }
}

/// Carga una canción desde `startMs`, sin empezar a sonar. Devuelve false si no se pudo abrir.
#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_MotorNative_playerLoad(
    mut env: JNIEnv, _: JClass, handle: jlong, id: jlong, fd: jint, kind: jint, extension: JString, start_ms: jlong,
) -> jboolean {
    let Some(p) = player(handle) else { return JNI_FALSE };
    let Some(pcm) = open_pcm(&mut env, fd, kind, &extension) else { return JNI_FALSE };
    p.video = None; // otra canción: el video anterior se apaga (Kotlin abre el nuevo con playerVideoOpen)
    p.engine.load(id, pcm, start_ms.max(0) as u64);
    JNI_TRUE
}

/// Carga `durationMs` de silencio como canción `id`: el reloj de un video sin sonido.
#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_MotorNative_playerLoadSilence(
    _: JNIEnv, _: JClass, handle: jlong, id: jlong, duration_ms: jlong, start_ms: jlong,
) -> jboolean {
    let Some(p) = player(handle) else { return JNI_FALSE };
    p.video = None;
    p.engine.load(id, Box::new(crate::player::Silence::new(duration_ms.max(1) as u64)), start_ms.max(0) as u64);
    JNI_TRUE
}

/// Qué es este video y si el motor puede ponerlo: JSON `{"ok":true,"mime","width","height","rotation",
/// "durationMs","hasAudio"}` (ancho y alto ya girados) o `{"ok":false,"error":"…"}`.
#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_MotorNative_videoProbe(mut env: JNIEnv, _: JClass, fd: jint) -> jstring {
    let Some(mut f) = file(fd) else { return to_java(&mut env, r#"{"ok":false,"error":"sin archivo"}"#) };
    let json = crate::guard(serde_json::json!({ "ok": false, "error": "MP4 dañado" }), || match crate::mp4::probe(&mut f) {
        Ok(info) if !crate::video::can_decode(info.video.mime) => serde_json::json!({
            "ok": false, "error": format!("este teléfono no decodifica {}", info.video.mime)
        }),
        Ok(info) => {
            let (w, h) = info.video.display_size();
            serde_json::json!({
                "ok": true, "mime": info.video.mime, "width": w, "height": h, "rotation": info.video.rotation,
                "durationMs": info.duration_ms, "hasAudio": info.has_audio
            })
        }
        Err(e) => serde_json::json!({ "ok": false, "error": e.to_string() }),
    });
    to_java(&mut env, &json.to_string())
}

/// Abre el video de la canción `id` (ya cargada con `playerLoad`/`playerLoadSilence`) desde `startMs`.
#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_MotorNative_playerVideoOpen(
    _: JNIEnv, _: JClass, handle: jlong, id: jlong, fd: jint, start_ms: jlong,
) -> jboolean {
    let Some(p) = player(handle) else { return JNI_FALSE };
    let Some(mut f) = file(fd) else { return JNI_FALSE };
    let Some(info) = crate::guard(None, || crate::mp4::probe(&mut f).ok()) else { return JNI_FALSE };
    p.video = Some(crate::video::Video::start(f, info, Arc::clone(&p.engine), id, start_ms.max(0) as u64));
    JNI_TRUE
}

/// Superficie donde pintar el video (`android.view.Surface`), o null si la pantalla se fue.
#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_MotorNative_playerVideoSurface(
    env: JNIEnv, _: JClass, handle: jlong, surface: JObject,
) {
    let Some(p) = player(handle) else { return };
    let Some(video) = p.video.as_ref() else { return };
    let window = if surface.is_null() {
        None
    } else {
        // SAFETY: `surface` es un android.view.Surface vivo durante esta llamada; ANativeWindow toma su referencia.
        unsafe { ndk::native_window::NativeWindow::from_surface(env.get_raw() as *mut _, surface.as_raw() as _) }
    };
    video.set_surface(window);
}

#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_MotorNative_playerVideoClose(_: JNIEnv, _: JClass, handle: jlong) {
    if let Some(p) = player(handle) {
        p.video = None;
    }
}

/// La que sonará después, sin silencio entre ambas si comparten formato.
#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_MotorNative_playerSetNext(
    mut env: JNIEnv, _: JClass, handle: jlong, id: jlong, fd: jint, kind: jint, extension: JString,
) -> jboolean {
    let Some(p) = player(handle) else { return JNI_FALSE };
    let Some(pcm) = open_pcm(&mut env, fd, kind, &extension) else { return JNI_FALSE };
    p.engine.set_next(id, pcm);
    JNI_TRUE
}

#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_MotorNative_playerClearNext(_: JNIEnv, _: JClass, handle: jlong) {
    if let Some(p) = player(handle) {
        p.engine.clear_next();
    }
}

/// Empieza a sonar. Devuelve false si Android no dejó abrir la salida de sonido.
#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_MotorNative_playerPlay(_: JNIEnv, _: JClass, handle: jlong) -> jboolean {
    let Some(p) = player(handle) else { return JNI_FALSE };
    p.engine.play();
    if p.output.start(&p.engine).is_ok() { JNI_TRUE } else { JNI_FALSE }
}

#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_MotorNative_playerPause(_: JNIEnv, _: JClass, handle: jlong) {
    if let Some(p) = player(handle) {
        p.engine.pause();
        // Deja terminar el fundido (~6 ms) antes de parar el flujo.
        std::thread::sleep(std::time::Duration::from_millis(20));
        p.output.pause();
    }
}

#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_MotorNative_playerSeek(_: JNIEnv, _: JClass, handle: jlong, ms: jlong) {
    if let Some(p) = player(handle) {
        p.engine.seek(ms.max(0) as u64);
        if let Some(v) = p.video.as_ref() {
            v.seek(ms.max(0) as u64);
        }
    }
}

#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_MotorNative_playerVolume(_: JNIEnv, _: JClass, handle: jlong, volume: jfloat) {
    if let Some(p) = player(handle) {
        p.engine.set_volume(volume);
    }
}

#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_MotorNative_playerStop(_: JNIEnv, _: JClass, handle: jlong) {
    if let Some(p) = player(handle) {
        p.video = None;
        p.engine.stop();
        p.output.pause();
    }
}

/// `[canción, posiciónMs, duraciónMs, sonando, cargando, terminó, avances]` (booleanos como 0/1).
/// Si la salida de sonido se perdió (auriculares, Bluetooth) mientras sonaba, la vuelve a abrir aquí.
#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_MotorNative_playerState(env: JNIEnv, _: JClass, handle: jlong) -> jlongArray {
    let Some(p) = player(handle) else { return std::ptr::null_mut() };
    let s = p.engine.snapshot();
    if s.playing {
        // Si no se puede abrir la salida, no fingir que suena: se pasa a pausa y la app lo muestra.
        if p.output.recover_if_lost(&p.engine).is_err() {
            p.engine.pause();
        } else {
            p.output.measure_latency(&p.engine);
        }
    }
    let values = [s.track, s.position_ms as jlong, s.duration_ms as jlong, s.playing as jlong, s.buffering as jlong,
        s.ended as jlong, s.advanced as jlong];
    let Ok(array) = env.new_long_array(values.len() as i32) else { return std::ptr::null_mut() };
    if env.set_long_array_region(&array, 0, &values).is_err() {
        return std::ptr::null_mut();
    }
    array.into_raw()
}

/// Ecualizador de 10 bandas, de −10 a +10.
#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_MotorNative_playerEqualizer(
    env: JNIEnv, _: JClass, handle: jlong, enabled: jboolean, values: jni::objects::JIntArray,
) {
    let Some(p) = player(handle) else { return };
    let mut bands = [0i32; 10];
    let _ = env.get_int_array_region(&values, 0, &mut bands);
    p.engine.set_equalizer(enabled != JNI_FALSE, &bands);
}

/// Refuerzo de volumen por encima del 100 % (hasta 300 %).
#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_MotorNative_playerBoost(_: JNIEnv, _: JClass, handle: jlong, percent: jint) {
    if let Some(p) = player(handle) {
        p.engine.set_boost_percent(percent);
    }
}
