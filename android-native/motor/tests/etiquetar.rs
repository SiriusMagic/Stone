//! Escribir etiquetas dentro de archivos de verdad: queda lo escrito, no cambia el sonido y no se pierde lo ajeno.

use std::path::PathBuf;

use stone_motor::etiquetar::{escribe, lee, portada, Cambios, Ficha};
use stone_motor::etiquetas::leer;

const JPEG: &[u8] = include_bytes!("../../app/src/test/resources/tags/cover.jpg");

/// Un WAV corto con la ficha `LIST INFO` que ponen los programas de siempre.
fn wav() -> Vec<u8> {
    let datos: Vec<u8> = (0..8_820i32).flat_map(|i| ((i * 97 % 20_000 - 10_000) as i16).to_le_bytes()).collect();
    let bloque = |id: &[u8], d: &[u8]| [id, &(d.len() as u32).to_le_bytes(), d, if d.len() % 2 == 1 { &[0][..] } else { &[] }].concat();
    let info = [&b"INFO"[..], &bloque(b"INAM", b"Viejo\0"), &bloque(b"ISFT", b"Grabadora\0")].concat();
    let fmt = [1u16.to_le_bytes(), 1u16.to_le_bytes(), 44_100u32.to_le_bytes()[..2].try_into().unwrap(), 44_100u32.to_le_bytes()[2..].try_into().unwrap(),
        88_200u32.to_le_bytes()[..2].try_into().unwrap(), 88_200u32.to_le_bytes()[2..].try_into().unwrap(), 2u16.to_le_bytes(), 16u16.to_le_bytes()].concat();
    let cuerpo = [&b"WAVE"[..], &bloque(b"fmt ", &fmt), &bloque(b"LIST", &info), &bloque(b"data", &datos)].concat();
    bloque(b"RIFF", &cuerpo)
}

fn casos() -> Vec<(&'static str, Vec<u8>)> {
    vec![("mp3", include_bytes!("fixtures/tono.mp3").to_vec()), ("m4a", include_bytes!("fixtures/tono.m4a").to_vec()),
        ("flac", include_bytes!("fixtures/tono.flac").to_vec()), ("ogg", include_bytes!("fixtures/tono.ogg").to_vec()),
        ("opus", include_bytes!("fixtures/tono.opus").to_vec()), ("aac", include_bytes!("fixtures/tono.aac").to_vec()), ("wav", wav())]
}

fn copia(nombre: &str, ext: &str, d: &[u8]) -> PathBuf {
    let dir = std::env::temp_dir().join(format!("stone-etiquetar-{}-{nombre}", std::process::id()));
    std::fs::create_dir_all(&dir).unwrap();
    let p = dir.join(format!("{nombre}.{ext}"));
    std::fs::write(&p, d).unwrap();
    p
}

fn borra(nombre: &str) { let _ = std::fs::remove_dir_all(copia(nombre, "x", b"").parent().unwrap()); }

#[test]
fn todo_queda_escrito_y_el_resto_no_cambia() {
    let nueva = Ficha { title: "Señal de Luz".into(), artist: "Ana 東京".into(), album: "Día".into(), genre: "Folk".into(), language: "spa".into(), lyrics: "[00:01.00]Uno\nDós".into() };
    for (ext, datos) in casos() {
        let p = copia("todo", ext, &datos);
        let tenia = leer(&mut std::io::Cursor::new(&datos));
        let c = Cambios { title: Some("Señal\u{7} de Luz ".into()), artist: Some(nueva.artist.clone()), album: Some("Día".into()), genre: Some("Folk".into()),
            language: Some("spa".into()), lyrics: Some(nueva.lyrics.clone()), quita_portada: false };
        escribe(&p, &c, Some(JPEG.to_vec())).unwrap_or_else(|e| panic!("{ext}: {e}"));
        assert_eq!(lee(&p).unwrap(), nueva, "{ext}");
        assert_eq!(portada(&p).as_deref(), Some(JPEG), "{ext}");
        // El lector propio de Stone ve lo mismo (en M4A no mira el idioma), y lo que nadie tocó sigue ahí.
        let bytes = std::fs::read(&p).unwrap();
        let e = leer(&mut std::io::Cursor::new(&bytes));
        let v = |k: &str| e.etiquetas.iter().find(|t| t.0 == k).map(|t| t.1.as_str());
        assert_eq!((v("TITLE"), v("ARTIST"), v("GENRE"), v("LANGUAGE")), (Some("Señal de Luz"), Some("Ana 東京"), Some("Folk"), if ext == "m4a" { None } else { Some("spa") }), "{ext}");
        assert_eq!(e.letras.as_deref(), Some(nueva.lyrics.as_str()), "{ext}");
        assert_eq!(e.portada.as_ref().map(|p| p.data.as_slice()), Some(JPEG), "{ext}");
        assert_eq!(e.anio, tenia.anio, "{ext}: el año no se tocó");
        if ext == "wav" {
            assert!(!bytes.windows(5).any(|w| w == b"Viejo"), "la ficha vieja también se actualiza");
            assert!(bytes.windows(9).any(|w| w == b"Grabadora"), "lo ajeno se queda");
        }
        // Solo la letra: lo demás, como estaba.
        escribe(&p, &Cambios { lyrics: Some("Tres".into()), ..Default::default() }, None).unwrap();
        assert_eq!(lee(&p).unwrap(), Ficha { lyrics: "Tres".into(), ..nueva.clone() }, "{ext}");
        assert_eq!(portada(&p).as_deref(), Some(JPEG), "{ext}");
        // Vaciar.
        let nada = || Some(String::new());
        escribe(&p, &Cambios { title: nada(), artist: nada(), album: nada(), genre: nada(), language: nada(), lyrics: nada(), quita_portada: true }, None).unwrap();
        assert_eq!(lee(&p).unwrap(), Ficha::default(), "{ext}");
        assert_eq!(portada(&p), None, "{ext}");
        // El sonido, igual: el final del archivo (donde no van etiquetas) en los que lo llevan al final.
        let ahora = std::fs::read(&p).unwrap();
        let cola = |d: &[u8]| d[d.len() - 800..].to_vec();
        if matches!(ext, "flac" | "aac") { assert_eq!(cola(&datos), cola(&ahora), "{ext}") }
        if ext == "wav" { let s = |d: &[u8]| { let i = d.windows(4).position(|w| w == b"data").unwrap(); d[i..i + 8 + 17_640].to_vec() }; assert_eq!(s(&datos), s(&ahora)) }
    }
    borra("todo");
}

#[test]
fn un_archivo_danado_ni_un_video_se_tocan() {
    for (ext, datos) in casos() {
        let basura: Vec<u8> = (0..3_000).map(|i| (i * 7) as u8).collect();
        let p = copia("roto", ext, &basura);
        assert!(escribe(&p, &Cambios { title: Some("X".into()), ..Default::default() }, None).is_err(), "{ext}");
        assert_eq!(std::fs::read(&p).unwrap(), basura, "{ext}");
        // Cortado o con bytes cambiados: puede fallar, pero nunca entra en pánico.
        for i in 0..120usize {
            let mut d = datos.clone();
            let n = d.len();
            d[(i * 7919) % n.min(4_000)] ^= (i as u8).wrapping_mul(31) | 1;
            if i % 3 == 0 { d.truncate(n * i / 120) }
            let p = copia("danado", ext, &d);
            let _ = escribe(&p, &Cambios { title: Some("X".into()), ..Default::default() }, None);
        }
    }
    borra("roto"); borra("danado");
}
