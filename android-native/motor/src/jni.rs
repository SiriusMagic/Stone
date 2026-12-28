//! Puente con Kotlin (`com.zirakusa.stone.nativeapp.motor.MotorNative`). Fino a propósito: Kotlin solo abre
//! descriptores de archivo (permisos de Android) y Rust hace el trabajo. Los descriptores que llegan aquí pasan a
//! ser de Rust y se cierran al terminar.
#![allow(non_snake_case)]

use std::fs::File;
use std::os::fd::FromRawFd;

use jni::objects::{JClass, JObject, JString, JValue};
use jni::sys::{jint, jlong, jstring};
use jni::JNIEnv;

use crate::extractor::Tramo;

fn to_java(env: &mut JNIEnv, text: &str) -> jstring {
    env.new_string(text).map(|s| s.into_raw()).unwrap_or(std::ptr::null_mut())
}

fn from_java(env: &mut JNIEnv, text: &JString) -> String {
    env.get_string(text).map(|s| s.into()).unwrap_or_default()
}

/// Descriptor con su tramo (`openAssetFileDescriptor`: inicio y largo; −1 = hasta el final).
fn tramo(fd: jint, inicio: jlong, largo: jlong) -> Option<Tramo> {
    Tramo::new(file(fd)?, inicio, largo)
}

/// SAFETY: el descriptor lo entrega Kotlin con `detachFd()`, así que nadie más lo cierra.
fn file(fd: jint) -> Option<File> {
    (fd >= 0).then(|| unsafe { File::from_raw_fd(fd) })
}

/// Convierte la canción de `inFd` a `.mmpt2` en `outFd`; el sonido lo decodifica Android.
/// Devuelve `{"ok":true}` o `{"ok":false,"error":"…"}`. Los descriptores pasan a Rust y se cierran aquí.
#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_MotorNative_mmpt2Convert(
    mut env: JNIEnv, _: JClass, in_fd: jint, extension: JString, out_fd: jint, title: JString,
) -> jstring {
    let extension = from_java(&mut env, &extension).to_ascii_lowercase();
    let title = from_java(&mut env, &title);
    let (Some(input), Some(mut output)) = (tramo(in_fd, 0, -1), file(out_fd)) else {
        return to_java(&mut env, r#"{"ok":false,"error":"sin archivo"}"#);
    };
    let json = crate::guard(r#"{"ok":false,"error":"damaged"}"#.to_string(), || {
        use std::io::Write;
        match crate::convertir::android::cancion(&input, &extension, &title) {
            Ok(bytes) => match output.write_all(&bytes).and_then(|_| output.flush()) {
                Ok(()) => serde_json::json!({ "ok": true, "bytes": bytes.len() }).to_string(),
                Err(e) => serde_json::json!({ "ok": false, "error": format!("no se pudo escribir: {e}") }).to_string(),
            },
            Err(e) => serde_json::json!({ "ok": false, "error": e }).to_string(),
        }
    });
    to_java(&mut env, &json)
}

/// Etiquetas y letra guardadas en un archivo corriente (MP3, M4A, FLAC, OGG, Opus), sin decodificarlo:
/// `{"tags":{…},"lyrics":"…"}`. Vacío si no trae nada. El descriptor pasa a Rust.
#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_MotorNative_foreignTags(
    mut env: JNIEnv, _: JClass, fd: jint, offset: jlong, length: jlong,
) -> jstring {
    let extras = crate::guard(None, || {
        let mut lector = std::io::BufReader::new(tramo(fd, offset, length)?.lector().ok()?);
        Some(crate::etiquetas::leer_textos(&mut lector))
    })
    .unwrap_or_default();
    let tags: serde_json::Map<String, serde_json::Value> = extras.etiquetas.into_iter().map(|(k, v)| (k, v.into())).collect();
    to_java(&mut env, &serde_json::json!({ "tags": tags, "lyrics": extras.letras }).to_string())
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
    mut env: JNIEnv, _: JClass, src_fd: jint, mmpt_fd: jint, out_fd: jint, title: JString,
) -> jstring {
    let title = from_java(&mut env, &title);
    let (Some(mut source), Some(mut mmpt), Some(mut output)) = (file(src_fd), file(mmpt_fd), file(out_fd)) else {
        return to_java(&mut env, r#"{"ok":false,"error":"sin archivo"}"#);
    };
    let json = crate::guard(r#"{"ok":false,"error":"el archivo está dañado"}"#.to_string(), || {
        use std::io::{Read, Write};
        let mut actual = Vec::new();
        if let Err(e) = mmpt.read_to_end(&mut actual) {
            return serde_json::json!({ "ok": false, "error": format!("no se pudo leer: {e}") }).to_string();
        }
        let extras = crate::etiquetas::leer(&mut std::io::BufReader::new(&mut source));
        match crate::escritor::reescribe_ficha(&actual, &crate::escritor::Ficha::con_extras(&title, String::new(), extras)) {
            Ok(bytes) => match output.write_all(&bytes).and_then(|_| output.flush()) {
                Ok(()) => serde_json::json!({ "ok": true, "bytes": bytes.len() }).to_string(),
                Err(e) => serde_json::json!({ "ok": false, "error": format!("no se pudo escribir: {e}") }).to_string(),
            },
            Err(e) => serde_json::json!({ "ok": false, "error": e }).to_string(),
        }
    });
    to_java(&mut env, &json)
}

/// Convierte un vídeo corriente de `inFd` (MP4, MKV, WebM, MOV, 3GP…) a `.mmpt5` en `outFd`, con el códec propio. `progress` es un
/// `MotorNative.Progress`: `onProgress(perMille): Boolean` (false = cancelar). Devuelve `{"ok":true,"width","height",
/// "frames","silent"}` o `{"ok":false,"error","noVideo","cancelled"}` (`noVideo`: el MP4 solo tiene sonido; va a
/// `.mmpt2`). Los descriptores pasan a Rust y se cierran aquí.
#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_MotorNative_mmpt5Convert(
    mut env: JNIEnv, _: JClass, in_fd: jint, out_fd: jint, title: JString, progress: JObject,
) -> jstring {
    use crate::convertir::android::{convierte, Fallo};
    let title = from_java(&mut env, &title);
    let (Some(input), Some(output)) = (tramo(in_fd, 0, -1), file(out_fd)) else {
        return to_java(&mut env, r#"{"ok":false,"error":"sin archivo"}"#);
    };
    let result = crate::guard(Err(Fallo::Otro("damaged".into())), || {
        convierte(input, output, &title, |por_mil| {
            env.call_method(&progress, "onProgress", "(I)Z", &[JValue::Int(por_mil as jint)])
                .and_then(|v| v.z())
                .unwrap_or(false)
        })
    });
    if env.exception_check().unwrap_or(false) {
        let _ = env.exception_clear();
    }
    let json = match result {
        Ok(h) => serde_json::json!({ "ok": true, "width": h.ancho, "height": h.alto, "frames": h.cuadros, "silent": h.sin_sonido }),
        Err(Fallo::SinVideo) => serde_json::json!({ "ok": false, "error": "no tiene vídeo", "noVideo": true }),
        Err(Fallo::Cancelado) => serde_json::json!({ "ok": false, "error": "cancelado", "cancelled": true }),
        Err(Fallo::Otro(e)) => serde_json::json!({ "ok": false, "error": e }),
    };
    to_java(&mut env, &json.to_string())
}

/// Cambia la ficha de un `.mmpt2` (`inFd`) y escribe el archivo entero en `outFd`; el audio no se toca. `change` es
/// JSON con solo lo que cambia: `title`, `artist`, `album`, `genre`, `language`, `lyrics` (vacía la quita), `removeCover`;
/// `cover` (JPEG/PNG) pone portada nueva. Devuelve `{"ok":true}` o `{"ok":false,"error"}`.
#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_MotorNative_mmpt2Retag(
    mut env: JNIEnv, _: JClass, in_fd: jint, out_fd: jint, change: JString, cover: jni::objects::JByteArray,
) -> jstring {
    let change = from_java(&mut env, &change);
    let cover = if cover.is_null() { None } else { env.convert_byte_array(&cover).ok() };
    let (Some(mut input), Some(mut output)) = (file(in_fd), file(out_fd)) else {
        return to_java(&mut env, r#"{"ok":false,"error":"sin archivo"}"#);
    };
    let json = crate::guard(r#"{"ok":false,"error":"el archivo está dañado"}"#.to_string(), || {
        use std::io::{Read, Write};
        let c: serde_json::Value = serde_json::from_str(&change).unwrap_or_default();
        let texto = |k: &str| c.get(k).and_then(|v| v.as_str()).map(str::to_owned);
        let cambio = crate::ficha::Cambio {
            titulo: texto("title"),
            artista: texto("artist"),
            album: texto("album"),
            genero: texto("genre"),
            idioma: texto("language"),
            letra: texto("lyrics"),
            portada: cover,
            quitar_portada: c.get("removeCover").and_then(|v| v.as_bool()).unwrap_or(false),
        };
        let mut datos = Vec::new();
        if let Err(e) = Read::take(&mut input, crate::ficha::MAX_EDITABLE as u64 + 1).read_to_end(&mut datos) {
            return serde_json::json!({ "ok": false, "error": format!("no se pudo leer: {e}") }).to_string();
        }
        match crate::ficha::reetiqueta(&datos, &cambio) {
            Ok(bytes) => match output.write_all(&bytes).and_then(|_| output.flush()) {
                Ok(()) => serde_json::json!({ "ok": true }).to_string(),
                Err(e) => serde_json::json!({ "ok": false, "error": format!("no se pudo escribir: {e}") }).to_string(),
            },
            Err(e) => serde_json::json!({ "ok": false, "error": e }).to_string(),
        }
    });
    to_java(&mut env, &json)
}

/// Fotograma de vista previa de un `.mmpt5` en `ms`, con el lado mayor hasta `maxSide`: `[ancho, alto, píxeles ARGB…]`
/// (como `Bitmap.createBitmap(int[])`), o `null` si no se pudo leer. El descriptor pasa a Rust.
#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_MotorNative_mmpt5Frame(
    env: JNIEnv, _: JClass, fd: jint, ms: jlong, max_side: jint,
) -> jni::sys::jintArray {
    let Some(input) = file(fd) else { return std::ptr::null_mut() };
    let frame = crate::guard(None, || {
        crate::mmpt5::fotograma(std::io::BufReader::new(input), ms.max(0) as u64, max_side.clamp(16, 2048) as usize).ok()
    });
    let Some((w, h, px)) = frame else { return std::ptr::null_mut() };
    let mut out = Vec::with_capacity(px.len() + 2);
    out.push(w as i32);
    out.push(h as i32);
    out.extend(px.into_iter().map(|p| p as i32));
    let Ok(len) = i32::try_from(out.len()) else { return std::ptr::null_mut() };
    match env.new_int_array(len) {
        Ok(a) => {
            if env.set_int_array_region(&a, 0, &out).is_err() {
                return std::ptr::null_mut();
            }
            a.into_raw()
        }
        Err(_) => std::ptr::null_mut(),
    }
}

/// Tono de llamada: `lengthMs` de la canción de `inFd` (propia o corriente) desde `startMs`, en WAV, escrito en `outFd`.
/// Android no sabe sonar `.mmpt2`. `{"ok":true}` o `{"ok":false,"error"}`.
#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_MotorNative_mmpt2Ringtone(
    mut env: JNIEnv, _: JClass, in_fd: jint, out_fd: jint, start_ms: jlong, length_ms: jlong,
) -> jstring {
    let (Some(input), Some(mut output)) = (tramo(in_fd, 0, -1), file(out_fd)) else {
        return to_java(&mut env, r#"{"ok":false,"error":"sin archivo"}"#);
    };
    let json = crate::guard(r#"{"ok":false,"error":"el archivo está dañado"}"#.to_string(), || {
        use std::io::Write;
        let wav = open_pcm(&input)
            .and_then(|mut p| crate::convertir::tono_wav(p.as_mut(), start_ms.max(0) as u64, length_ms.max(0) as u64));
        match wav {
            Ok(bytes) => match output.write_all(&bytes).and_then(|_| output.flush()) {
                Ok(()) => serde_json::json!({ "ok": true }).to_string(),
                Err(e) => serde_json::json!({ "ok": false, "error": format!("no se pudo escribir: {e}") }).to_string(),
            },
            Err(e) => serde_json::json!({ "ok": false, "error": e }).to_string(),
        }
    });
    to_java(&mut env, &json)
}

// ── Reproductor ────────────────────────────────────────────────────────────────────────────────────────────

use std::sync::Arc;

use jni::sys::{jboolean, jfloat, jlongArray, JNI_FALSE, JNI_TRUE};

use crate::output::Output;
use crate::player::{Engine, Pcm};

/// Lo que Kotlin sostiene con un número: el motor, su salida y su hilo de decodificación.
struct Player {
    engine: Arc<Engine>,
    output: Output,
    decoder: Option<std::thread::JoinHandle<()>>,
    /// Video de la canción actual (fase 3), si es un video.
    video: Option<crate::video::Video>,
    /// «Escuchar juntos», en un invitado: quien lo lleva pegado al anfitrión.
    seguidor: Option<crate::juntos::seguidor::Seguidor>,
}

fn player<'a>(handle: jlong) -> Option<&'a mut Player> {
    // SAFETY: `handle` sale de `playerCreate`; Kotlin lo usa desde un solo hilo hasta `playerRelease`.
    (handle != 0).then(|| unsafe { &mut *(handle as *mut Player) })
}

/// ¿Es un archivo propio? Lo dice el contenido, no el nombre.
fn es_propio(t: &Tramo) -> bool {
    use std::io::Read;
    let mut m = [0u8; 4];
    t.lector().and_then(|mut l| l.read_exact(&mut m)).is_ok() && &m == mmpt_core::container::MAGIC
}

/// Abre el sonido de cualquier archivo, por partes desde disco: `.mmpt2` y `.mmpt5` con el lector propio; lo demás, con
/// el decodificador de Android. El error es un código que Kotlin traduce ([`crate::ajeno::Fallo::codigo`]).
fn open_pcm(t: &Tramo) -> Result<Box<dyn Pcm>, String> {
    crate::guard(Err("damaged".to_string()), || {
        if es_propio(t) {
            let lector = t.lector().map_err(|_| "damaged")?;
            return crate::mmpt2::Mmpt2Reader::open(lector).map(|r| Box::new(r) as Box<dyn Pcm>).map_err(|_| "damaged".into());
        }
        crate::ajeno::abre(t).map_err(|f| f.codigo())
    })
}

#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_MotorNative_playerCreate(_: JNIEnv, _: JClass) -> jlong {
    let engine = Engine::new();
    let decoder = Some(engine.spawn_decoder());
    Box::into_raw(Box::new(Player { engine, output: Output::new(), decoder, video: None, seguidor: None })) as jlong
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

/// Carga una canción desde `startMs`, sin empezar a sonar. Devuelve `null` si se abrió o el código de por qué no:
/// `codec:<tipo>`, `damaged`, `unknown`.
#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_MotorNative_playerLoad(
    mut env: JNIEnv, _: JClass, handle: jlong, id: jlong, fd: jint, offset: jlong, length: jlong, start_ms: jlong,
) -> jstring {
    let abierto = tramo(fd, offset, length).ok_or_else(|| "damaged".to_string()).and_then(|t| open_pcm(&t));
    let Some(p) = player(handle) else { return to_java(&mut env, "damaged") };
    match abierto {
        Ok(pcm) => {
            p.video = None; // otra canción: el video anterior se apaga (Kotlin abre el nuevo con playerVideoOpen)
            p.engine.load(id, pcm, start_ms.max(0) as u64);
            std::ptr::null_mut()
        }
        Err(e) => to_java(&mut env, &e),
    }
}

/// Qué es este vídeo: JSON `{"ok":true,"width","height","durationMs","hasAudio","own"}` o `{"ok":false,"error":"…"}`
/// (con `noVideo` si solo tiene sonido). El tamaño es el que se ve, ya girado.
#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_MotorNative_videoProbe(
    mut env: JNIEnv, _: JClass, fd: jint, offset: jlong, length: jlong,
) -> jstring {
    let Some(t) = tramo(fd, offset, length) else { return to_java(&mut env, r#"{"ok":false,"error":"damaged"}"#) };
    let json = crate::guard(serde_json::json!({ "ok": false, "error": "damaged" }), || {
        if es_propio(&t) {
            let abre = || t.lector().map_err(|e| e.to_string());
            let audio = abre().and_then(crate::mmpt2::Mmpt2Reader::open).is_ok();
            return match abre().and_then(crate::mmpt5::Mmpt5Video::open) {
                Ok(v) => {
                    let i = v.info();
                    serde_json::json!({ "ok": true, "width": i.ancho, "height": i.alto, "durationMs": i.duracion_ms,
                        "hasAudio": audio, "own": true })
                }
                Err(_) => serde_json::json!({ "ok": false, "error": "damaged", "noVideo": audio }),
            };
        }
        match crate::video_ajeno::sonda(&t) {
            Ok(d) => {
                let (w, h) = d.derecho();
                serde_json::json!({ "ok": true, "width": w, "height": h, "durationMs": d.duracion_ms,
                    "hasAudio": crate::ajeno::suena(&t), "own": false })
            }
            // Un archivo «de vídeo» sin imagen que se pueda ver, pero con sonido: suena como canción.
            Err(f) => serde_json::json!({ "ok": false, "error": f.codigo(), "noVideo": crate::ajeno::suena(&t) }),
        }
    });
    to_java(&mut env, &json.to_string())
}

/// Abre la imagen del vídeo de la canción `id` (su sonido ya cargado con `playerLoad`) desde `startMs`.
#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_MotorNative_playerVideoOpen(
    _: JNIEnv, _: JClass, handle: jlong, id: jlong, fd: jint, offset: jlong, length: jlong, start_ms: jlong,
) -> jboolean {
    let Some(t) = tramo(fd, offset, length) else { return JNI_FALSE };
    let Some(p) = player(handle) else { return JNI_FALSE };
    let start_ms = start_ms.max(0) as u64;
    let engine = Arc::clone(&p.engine);
    let video = crate::guard(None, || {
        if es_propio(&t) {
            let video = crate::mmpt5::Mmpt5Video::open(t.lector().ok()?).ok()?;
            Some(crate::video::Video::start(video, engine, id, start_ms))
        } else {
            crate::video_ajeno::Imagen::abre(&t, engine, id, start_ms).map(crate::video::Video::start_foreign)
        }
    });
    p.video = video;
    if p.video.is_some() { JNI_TRUE } else { JNI_FALSE }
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

/// La que sonará después, sin silencio entre ambas si comparten formato o se puede adaptar.
#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_MotorNative_playerSetNext(
    _: JNIEnv, _: JClass, handle: jlong, id: jlong, fd: jint, offset: jlong, length: jlong,
) -> jboolean {
    let Some(pcm) = tramo(fd, offset, length).and_then(|t| open_pcm(&t).ok()) else { return JNI_FALSE };
    let Some(p) = player(handle) else { return JNI_FALSE };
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
pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_MotorNative_playerSpeed(_: JNIEnv, _: JClass, handle: jlong, speed: jfloat) {
    if let Some(p) = player(handle) {
        p.engine.set_tempo(speed);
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
/// Lo fuerte que suena un archivo: `[LUFS, pico]`, o `null` si es silencio o no se pudo abrir. Decodifica medio minuto.
#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_MotorNative_loudness(
    env: JNIEnv, _: JClass, fd: jint, offset: jlong, length: jlong,
) -> jni::sys::jfloatArray {
    let m = crate::guard(None, || crate::volumen::mide(open_pcm(&tramo(fd, offset, length)?).ok()?.as_mut()));
    let Some(m) = m else { return std::ptr::null_mut() };
    match env.new_float_array(2) {
        Ok(a) if env.set_float_array_region(&a, 0, &[m.lufs, m.pico]).is_ok() => a.into_raw(),
        _ => std::ptr::null_mut(),
    }
}

/// «Igualar el volumen»: lo medido con `loudness` para la canción `id`. Con `peak` 0, la canción queda como está.
#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_MotorNative_playerLevel(
    _: JNIEnv, _: JClass, handle: jlong, id: jlong, lufs: jni::sys::jfloat, peak: jni::sys::jfloat,
) {
    if let Some(p) = player(handle) {
        let gain = if peak > 0.0 { crate::volumen::ganancia(crate::volumen::Medida { lufs, pico: peak }) } else { 1.0 };
        p.engine.set_level(id, gain);
    }
}

#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_MotorNative_playerBoost(_: JNIEnv, _: JClass, handle: jlong, percent: jint) {
    if let Some(p) = player(handle) {
        p.engine.set_boost_percent(percent);
    }
}

/// «Escuchar juntos»: con `on`, el motor sabe a qué hora se oye cada trozo; `adjust_us`, lo que tarda de más el altavoz.
#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_MotorNative_playerTogether(
    _: JNIEnv, _: JClass, handle: jlong, on: jboolean, adjust_us: jlong,
) {
    if let Some(p) = player(handle) {
        p.output.set_together(on != JNI_FALSE, adjust_us);
    }
}

/// `[canción, posición, hora]` (µs) de lo último entregado al altavoz, o `null` si no suena o no se sabe la hora.
#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_MotorNative_playerHeard(env: JNIEnv, _: JClass, handle: jlong) -> jlongArray {
    let Some((track, pos, at)) = player(handle).and_then(|p| p.engine.oido()) else { return std::ptr::null_mut() };
    let Ok(a) = env.new_long_array(3) else { return std::ptr::null_mut() };
    if env.set_long_array_region(&a, 0, &[track, pos, at]).is_err() { return std::ptr::null_mut() }
    a.into_raw()
}

/// Qué lado del estéreo sale por este teléfono: 0 los dos, 1 izquierdo, 2 derecho.
#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_MotorNative_playerSide(_: JNIEnv, _: JClass, handle: jlong, side: jint) {
    if let Some(p) = player(handle) {
        p.engine.set_side(side.clamp(0, 2) as u8);
    }
}

/// Un paso del invitado del grupo `group` (`TogetherNative`): carga de `dir` la canción que toca y la mantiene pegada a la
/// hora del anfitrión. Con `muted` calla. Devuelve si está sonando.
#[no_mangle]
pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_MotorNative_playerFollow(
    mut env: JNIEnv, _: JClass, handle: jlong, group: jlong, dir: JString, muted: jboolean, now_us: jlong,
) -> jboolean {
    use crate::juntos::{mensaje, puente, seguidor::Seguidor};
    let Some(p) = player(handle) else { return JNI_FALSE };
    let dir = std::path::PathBuf::from(from_java(&mut env, &dir));
    let suena = crate::guard(false, || {
        let que = puente::que_sigue(group).filter(|_| muted == JNI_FALSE);
        let (marcha, desfase, luego, tengo) = que.unwrap_or_default();
        let engine = &p.engine;
        let s = p.seguidor.get_or_insert_with(|| Seguidor::nuevo(Arc::clone(engine)));
        s.sigue(marcha, desfase, luego, now_us, |clave| {
            if !tengo.contains(clave) { return None }
            let abre = || {
                let f = File::open(dir.join(mensaje::en_texto(clave))).map_err(|_| "damaged".to_string())?;
                open_pcm(&Tramo::new(f, 0, -1).ok_or("damaged")?)
            };
            Some(abre())
        })
    });
    if let Some(s) = p.seguidor.as_ref() { puente::pon_mudas(group, &s.mudas); }
    p.output.keep(suena, &p.engine);
    if suena { JNI_TRUE } else { JNI_FALSE }
}
