//! Escribir etiquetas, portada y letra dentro de MP3, M4A, FLAC, OGG, Opus, AAC y WAV con `lofty`: el sonido se copia tal
//! cual. Trabaja sobre una copia privada; Kotlin (`AudioTagEditor`) sustituye el original por su camino seguro.

use std::path::Path;

use lofty::config::WriteOptions;
use lofty::file::{AudioFile, FileType, TaggedFile, TaggedFileExt};
use lofty::picture::{MimeType, Picture, PictureType};
use lofty::tag::{ItemKey, Tag, TagType};
use serde::{Deserialize, Serialize};

/// La ficha que enseña y edita Stone.
#[derive(Debug, Default, Clone, PartialEq, Serialize, Deserialize)]
#[serde(default)]
pub struct Ficha { pub title: String, pub artist: String, pub album: String, pub genre: String, pub language: String, pub lyrics: String }

/// Lo que se cambia; `None` deja lo que haya, vacío lo quita.
#[derive(Debug, Default, Clone, Deserialize)]
#[serde(default)]
pub struct Cambios {
    pub title: Option<String>, pub artist: Option<String>, pub album: Option<String>, pub genre: Option<String>,
    pub language: Option<String>, pub lyrics: Option<String>,
    #[serde(rename = "removeCover")] pub quita_portada: bool,
}

const CLAVES: [ItemKey; 5] = [ItemKey::TrackTitle, ItemKey::TrackArtist, ItemKey::AlbumTitle, ItemKey::Genre, ItemKey::Language];

fn abre(ruta: &Path) -> Result<TaggedFile, String> {
    let f = lofty::probe::Probe::open(ruta).and_then(|p| Ok(p.guess_file_type()?)).and_then(|p| p.read()).map_err(|e| e.to_string())?;
    // Solo lo que se ha probado; en un video, ni tocarlo.
    match f.file_type() {
        FileType::Mpeg | FileType::Mp4 | FileType::Flac | FileType::Vorbis | FileType::Opus | FileType::Aac | FileType::Wav => Ok(f),
        _ => Err("formato no admitido".into()),
    }
}

/// Primero la etiqueta principal del formato; las demás (ID3v1, la ficha vieja de un WAV…), de reserva.
fn texto(f: &TaggedFile, clave: ItemKey) -> String {
    f.primary_tag().into_iter().chain(f.tags()).filter_map(|t| t.get_string(clave)).map(str::trim)
        .find(|t| !t.is_empty()).unwrap_or_default().to_owned()
}

fn ficha(f: &TaggedFile) -> Ficha {
    let [title, artist, album, genre, language] = CLAVES.map(|k| texto(f, k));
    let mut lyrics = texto(f, ItemKey::Lyrics);
    if lyrics.is_empty() { lyrics = texto(f, ItemKey::UnsyncLyrics) }
    Ficha { title, artist, album, genre, language, lyrics }
}

pub fn lee(ruta: &Path) -> Result<Ficha, String> { Ok(ficha(&abre(ruta)?)) }

/// La portada: la delantera o, si no hay, la primera imagen.
pub fn portada(ruta: &Path) -> Option<Vec<u8>> {
    let f = abre(ruta).ok()?;
    let todas = || f.tags().iter().flat_map(Tag::pictures);
    todas().find(|p| p.pic_type() == PictureType::CoverFront).or_else(|| todas().next()).map(|p| p.data().to_vec())
}

fn pon(tag: &mut Tag, clave: ItemKey, valor: &str) {
    tag.remove_key(clave);
    if !valor.is_empty() { tag.insert_text(clave, valor.to_owned()); }
}

/// Escribe `c` (y `nueva` portada) en el archivo. Solo toca los campos que cambian; lo demás queda como estaba.
pub fn escribe(ruta: &Path, c: &Cambios, nueva: Option<Vec<u8>>) -> Result<(), String> {
    let mut f = abre(ruta)?;
    let (antes, dura, hz) = (ficha(&f), f.properties().duration(), f.properties().sample_rate());
    let principal = f.primary_tag_type();
    if f.tag(principal).is_none() { f.insert_tag(Tag::new(principal)); }
    let limpio = |t: &String| t.chars().filter(|c| !c.is_control()).collect::<String>().trim().to_owned();
    let campos = [&c.title, &c.artist, &c.album, &c.genre, &c.language].map(|v| v.as_ref().map(limpio));
    let viejos = [&antes.title, &antes.artist, &antes.album, &antes.genre, &antes.language];
    let imagen = nueva.map(|b| {
        let mut p = Picture::from_reader(&mut b.as_slice()).unwrap_or_else(|_| Picture::unchecked(b).mime_type(MimeType::Jpeg).build());
        p.set_pic_type(PictureType::CoverFront);
        p
    });
    let tipos: Vec<TagType> = f.tags().iter().map(Tag::tag_type).collect();
    for tipo in tipos {
        let Some(tag) = f.tag_mut(tipo) else { continue };
        for ((clave, valor), viejo) in CLAVES.into_iter().zip(&campos).zip(viejos) {
            if let Some(v) = valor.as_ref().filter(|v| *v != viejo) { pon(tag, clave, v) }
        }
        if let Some(l) = &c.lyrics {
            tag.remove_key(ItemKey::Lyrics);
            // ID3 no conoce `Lyrics`; en los demás es la que leen los reproductores.
            let clave = if tipo == TagType::Id3v2 { ItemKey::UnsyncLyrics } else { tag.remove_key(ItemKey::UnsyncLyrics); ItemKey::Lyrics };
            if tipo == principal { pon(tag, clave, l.trim()) }
        }
        if c.quita_portada || imagen.is_some() {
            while tag.picture_count() > 0 { tag.remove_picture(0); }
            if tipo == principal { if let Some(p) = &imagen { tag.push_picture(p.clone()) } }
        }
    }
    // ID3v2.3 es lo que entienden también los aparatos viejos; el que ya venía en 2.4 sigue en 2.4.
    let mut opciones = WriteOptions::default();
    let opciones = opciones.use_id3v23(!con_id3v24(ruta));
    f.save_to_path(ruta, opciones).map_err(|e| e.to_string())?;
    // Antes de tocar el original: la copia escrita se vuelve a leer, dura lo mismo y dice lo pedido.
    let g = abre(ruta)?;
    let despues = ficha(&g);
    let quedo = [&despues.title, &despues.artist, &despues.album, &despues.genre, &despues.language];
    let igual = campos.iter().zip(viejos).zip(quedo).all(|((c, v), q)| q == c.as_ref().unwrap_or(v));
    if igual && g.properties().duration().abs_diff(dura).as_millis() < 50 && g.properties().sample_rate() == hz { Ok(()) }
    else { Err("No se pudo comprobar la copia editada".into()) }
}

fn con_id3v24(ruta: &Path) -> bool {
    use std::io::Read;
    let mut b = [0; 4];
    std::fs::File::open(ruta).and_then(|mut f| f.read_exact(&mut b)).is_ok() && b == *b"ID3\x04"
}

/// Puente con Kotlin (`motor/TagsNative.kt`). Compilado también para el PC: las pruebas de la app escriben de verdad.
mod puente {
    use super::*;
    use jni::objects::{JByteArray, JClass, JString};
    use jni::sys::{jbyteArray, jstring};
    use jni::JNIEnv;

    fn da(env: &JNIEnv, t: String) -> jstring { env.new_string(t).map(|s| s.into_raw()).unwrap_or(std::ptr::null_mut()) }

    /// La ficha en JSON, o `null` si el archivo no se entiende.
    #[no_mangle]
    pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_TagsNative_read(mut env: JNIEnv, _: JClass, ruta: JString) -> jstring {
        let Ok(ruta) = env.get_string(&ruta).map(String::from) else { return std::ptr::null_mut() };
        match crate::guard(None, || lee(Path::new(&ruta)).ok()) {
            Some(f) => da(&env, serde_json::to_string(&f).unwrap_or_default()),
            None => std::ptr::null_mut(),
        }
    }

    #[no_mangle]
    pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_TagsNative_cover(mut env: JNIEnv, _: JClass, ruta: JString) -> jbyteArray {
        let Ok(ruta) = env.get_string(&ruta).map(String::from) else { return std::ptr::null_mut() };
        crate::guard(None, || portada(Path::new(&ruta)))
            .and_then(|b| env.byte_array_from_slice(&b).ok()).map(|a| a.into_raw()).unwrap_or(std::ptr::null_mut())
    }

    /// `null` si se escribió; si no, por qué no.
    #[no_mangle]
    pub extern "system" fn Java_com_zirakusa_stone_nativeapp_motor_TagsNative_write(
        mut env: JNIEnv, _: JClass, ruta: JString, cambios: JString, imagen: JByteArray,
    ) -> jstring {
        let (Ok(ruta), Ok(cambios)) = (env.get_string(&ruta).map(String::from), env.get_string(&cambios).map(String::from))
            else { return da(&env, "datos ilegibles".into()) };
        let imagen = if imagen.is_null() { None } else { env.convert_byte_array(&imagen).ok() };
        let r = crate::guard(Err("el archivo está dañado".into()), || {
            escribe(Path::new(&ruta), &serde_json::from_str(&cambios).map_err(|e| e.to_string())?, imagen)
        });
        match r { Ok(()) => std::ptr::null_mut(), Err(e) => da(&env, e) }
    }
}
