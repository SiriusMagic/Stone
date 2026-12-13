//! Editar la ficha (título, artista, álbum, género, idioma, portada, letra) de un `.mmpt2` sin tocar el audio. Es el único
//! editor de etiquetas de Stone: los MP3, FLAC o M4A ya no se tocan; se convierten y se edita su `.mmpt2`.
//!
//! Lee lo que el archivo ya tiene (HEAD, TAGS, PICT, LYRC), cambia solo lo pedido y lo vuelve a escribir con
//! `convertidor::reescribe_ficha`, que copia los demás bloques (el audio) tal cual.

use std::io::Cursor;

use convertidor::mmpt::Ficha;
use mmpt_core::meta::pict::{Picture, ROL_PORTADA};

use crate::mmpt2::{ficha_extra, portada, Mmpt2Reader};

/// Lo que se quiere cambiar. `None`: se queda como está.
#[derive(Debug, Default, Clone)]
pub struct Cambio {
    pub titulo: Option<String>,
    pub artista: Option<String>,
    pub album: Option<String>,
    pub genero: Option<String>,
    /// Idioma (etiqueta LANGUAGE); vacío la quita.
    pub idioma: Option<String>,
    /// Letra (LRC o texto); vacía la quita.
    pub letra: Option<String>,
    /// Portada nueva (JPEG o PNG).
    pub portada: Option<Vec<u8>>,
    pub quitar_portada: bool,
}

/// Tope de un `.mmpt2` que se edita en memoria (una canción larga en GSBI ocupa bastante menos).
pub const MAX_EDITABLE: usize = 512 * 1024 * 1024;

/// El `.mmpt2` [`datos`] con la ficha cambiada según [`cambio`]. Error si no es un `.mmpt2` de música o está dañado.
pub fn reetiqueta(datos: &[u8], cambio: &Cambio) -> Result<Vec<u8>, String> {
    if datos.len() > MAX_EDITABLE {
        return Err("el archivo es demasiado grande para editarlo".into());
    }
    let lector = Mmpt2Reader::open(Cursor::new(datos))?;
    let meta = lector.meta().clone();
    let extra = ficha_extra(Cursor::new(datos))?;
    let mut etiquetas = extra.tags;
    if let Some(g) = &cambio.genero {
        etiquetas.retain(|(k, _)| !k.eq_ignore_ascii_case("GENRE"));
        if !g.trim().is_empty() {
            etiquetas.push(("GENRE".into(), g.trim().into()));
        }
    }
    if let Some(i) = &cambio.idioma {
        etiquetas.retain(|(k, _)| !k.eq_ignore_ascii_case("LANGUAGE"));
        if !i.trim().is_empty() {
            etiquetas.push(("LANGUAGE".into(), i.trim().into()));
        }
    }
    let portada_nueva = match &cambio.portada {
        Some(bytes) => Some(Picture { role: ROL_PORTADA, mime: mime_de(bytes)?.into(), data: bytes.clone() }),
        None if cambio.quitar_portada => None,
        None => portada(Cursor::new(datos))?,
    };
    let letras = match &cambio.letra {
        Some(texto) => convertidor::etiquetas::letras_lyrc(texto.trim()),
        None => convertidor::etiquetas::letras_lyrc(&texto_de(&extra.lyrics)),
    };
    let ficha = Ficha {
        titulo: cambio.titulo.clone().unwrap_or(meta.title),
        artista: cambio.artista.clone().unwrap_or(meta.artist),
        album: cambio.album.clone().unwrap_or(meta.album),
        etiquetas,
        origen: String::new(),
        anio: meta.year,
        portada: portada_nueva,
        letras,
    };
    convertidor::reescribe_ficha(datos, &ficha)
}

/// La letra guardada, otra vez como texto (LRC si tiene tiempos), para volver a escribirla igual.
fn texto_de(lineas: &[(u32, String)]) -> String {
    let con_tiempo = lineas.iter().any(|(ms, _)| *ms > 0);
    lineas
        .iter()
        .map(|(ms, t)| {
            if con_tiempo {
                format!("[{:02}:{:02}.{:02}]{t}", ms / 60_000, ms / 1000 % 60, ms % 1000 / 10)
            } else {
                t.clone()
            }
        })
        .collect::<Vec<_>>()
        .join("\n")
}

fn mime_de(bytes: &[u8]) -> Result<&'static str, String> {
    match bytes {
        [0xFF, 0xD8, 0xFF, ..] => Ok("image/jpeg"),
        [0x89, b'P', b'N', b'G', ..] => Ok("image/png"),
        _ => Err("la portada debe ser JPEG o PNG".into()),
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn cancion() -> Vec<u8> {
        let samples: Vec<i32> = (0..16_000).map(|i| ((i * 37) % 20_000) - 10_000).collect();
        let pcm = mmpt_core::gosbi::Pcm { sample_rate: 8000, channels: 2, bits: 16, samples };
        let ficha = Ficha {
            titulo: "Original".into(),
            etiquetas: vec![("GENRE".into(), "Rock".into())],
            letras: convertidor::etiquetas::letras_lyrc("[00:01.00]Hola\n[00:02.50]Adiós"),
            ..Default::default()
        };
        convertidor::mmpt::write_mmpt2(&pcm, &ficha).unwrap()
    }

    #[test]
    fn cambia_solo_lo_pedido_y_el_audio_queda_igual() {
        let antes = cancion();
        let cambio = Cambio { titulo: Some("Nuevo".into()), genero: Some("Jazz".into()), idioma: Some("spa".into()), ..Default::default() };
        let despues = reetiqueta(&antes, &cambio).unwrap();
        let r = Mmpt2Reader::open(Cursor::new(&despues)).unwrap();
        assert_eq!(r.meta().title, "Nuevo");
        let extra = ficha_extra(Cursor::new(&despues)).unwrap();
        assert!(extra.tags.contains(&("GENRE".into(), "Jazz".into())));
        assert!(!extra.tags.iter().any(|(_, v)| v == "Rock"));
        assert!(extra.tags.contains(&("LANGUAGE".into(), "spa".into())));
        let sin_idioma = reetiqueta(&despues, &Cambio { idioma: Some(String::new()), ..Default::default() }).unwrap();
        assert!(!ficha_extra(Cursor::new(&sin_idioma)).unwrap().tags.iter().any(|(k, _)| k == "LANGUAGE"));
        assert_eq!(extra.lyrics, vec![(1000, "Hola".into()), (2500, "Adiós".into())]);
        assert_eq!(audio(&antes), audio(&despues));
    }

    #[test]
    fn pone_y_quita_portada_y_letra() {
        let png = [0x89, b'P', b'N', b'G', 13, 10, 26, 10, 1, 2, 3].to_vec();
        let con = reetiqueta(&cancion(), &Cambio { portada: Some(png.clone()), letra: Some(String::new()), ..Default::default() }).unwrap();
        assert_eq!(portada(Cursor::new(&con)).unwrap().unwrap().data, png);
        assert!(ficha_extra(Cursor::new(&con)).unwrap().lyrics.is_empty());
        let sin = reetiqueta(&con, &Cambio { quitar_portada: true, ..Default::default() }).unwrap();
        assert!(portada(Cursor::new(&sin)).unwrap().is_none());
        assert!(reetiqueta(&con, &Cambio { portada: Some(vec![1, 2, 3]), ..Default::default() }).is_err());
    }

    #[test]
    fn lo_que_no_es_un_mmpt2_se_rechaza_sin_panico() {
        let buena = cancion();
        assert!(reetiqueta(b"no es nada", &Cambio::default()).is_err());
        for corte in [0, 10, 40, buena.len() / 2] {
            let _ = reetiqueta(&buena[..corte], &Cambio::default());
        }
        let mut mala = buena.clone();
        for i in (0..mala.len()).step_by(97) {
            mala[i] ^= 0x5A;
        }
        let _ = reetiqueta(&mala, &Cambio::default());
    }

    fn audio(datos: &[u8]) -> Vec<i16> {
        let mut r = Mmpt2Reader::open(Cursor::new(datos)).unwrap();
        let mut out = Vec::new();
        while let Some(b) = r.next_block().unwrap() {
            out.extend(b);
        }
        out
    }
}
