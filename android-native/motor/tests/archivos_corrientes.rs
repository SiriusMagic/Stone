//! Lectores propios de etiquetas contra archivos de verdad (un tono de 0,3 s hecho con ffmpeg; ver `fixtures/LEEME.txt`),
//! y la ficha llevada a un `.mmpt2` sin tocar el sonido.

use std::io::Cursor;

use stone_motor::escritor::{reescribe_ficha, write_mmpt2, Ficha};
use stone_motor::etiquetas::{bits_sin_perdida, leer, leer_textos, Extras};
use stone_motor::mmpt2::{ficha_extra, portada, Mmpt2Reader};

const PNG: &[u8] = include_bytes!("fixtures/c.png");
const MP3: &[u8] = include_bytes!("fixtures/tono.mp3");
const M4A: &[u8] = include_bytes!("fixtures/tono.m4a");
const OGG: &[u8] = include_bytes!("fixtures/tono.ogg");
const OPUS: &[u8] = include_bytes!("fixtures/tono.opus");
const FLAC: &[u8] = include_bytes!("fixtures/tono.flac");
const WAV24: &[u8] = include_bytes!("fixtures/tono24.wav");

fn valor<'a>(e: &'a Extras, clave: &str) -> Option<&'a str> {
    e.etiquetas.iter().find(|(k, _)| k == clave).map(|(_, v)| v.as_str())
}

#[test]
fn todos_dan_la_misma_ficha() {
    for (nombre, datos, con_portada) in [("mp3", MP3, true), ("m4a", M4A, true), ("ogg", OGG, false), ("opus", OPUS, false), ("flac", FLAC, true)] {
        let e = leer(&mut Cursor::new(datos));
        assert_eq!(e.titulo.as_deref(), Some("Canción de prueba"), "{nombre}");
        assert_eq!(e.artista.as_deref(), Some("Artista Propio"), "{nombre}");
        assert_eq!(e.album.as_deref(), Some("Disco"), "{nombre}");
        assert_eq!(e.anio, 2014, "{nombre}");
        assert_eq!(valor(&e, "GENRE"), Some("Synthwave"), "{nombre}");
        assert_eq!(e.portada.as_ref().map(|p| (p.mime.as_str(), p.data.as_slice())), con_portada.then_some(("image/png", PNG)), "{nombre}");
    }
    assert_eq!(leer_textos(&mut Cursor::new(MP3)).letras.as_deref(), Some("[00:00.10]Primera\n[00:00.20]Segunda"));
    assert_eq!(leer_textos(&mut Cursor::new(M4A)).letras.as_deref(), Some("Sin tiempos"));
    assert_eq!(leer_textos(&mut Cursor::new(OGG)).letras.as_deref(), Some("Sin tiempos"));
    assert_eq!(valor(&leer(&mut Cursor::new(M4A)), "TRACKNUMBER"), Some("3"));
}

#[test]
fn se_sabe_la_profundidad_de_lo_que_no_pierde() {
    assert_eq!(bits_sin_perdida(&mut Cursor::new(WAV24)), Some(24));
    assert_eq!(bits_sin_perdida(&mut Cursor::new(FLAC)), Some(16));
    for con_perdida in [MP3, M4A, OGG, OPUS, b"" as &[u8]] {
        assert_eq!(bits_sin_perdida(&mut Cursor::new(con_perdida)), None);
    }
}

#[test]
fn completar_la_ficha_no_toca_el_sonido() {
    let pcm = mmpt_core::gosbi::Pcm { sample_rate: 8000, channels: 1, bits: 16, samples: (0..8000).map(|i| i % 900).collect() };
    let viejo = write_mmpt2(&pcm, &Ficha { titulo: "_archivo_".into(), ..Default::default() }).unwrap();
    let nuevo = reescribe_ficha(&viejo, &Ficha::con_extras("reserva", String::new(), leer(&mut Cursor::new(MP3)))).unwrap();
    let abre = |b: &[u8]| Mmpt2Reader::open(Cursor::new(b.to_vec())).unwrap();
    assert_eq!(abre(&nuevo).meta().title, "Canción de prueba");
    let extra = ficha_extra(Cursor::new(&nuevo)).unwrap();
    assert_eq!(extra.lyrics, vec![(100, "Primera".into()), (200, "Segunda".into())]);
    assert!(extra.tags.contains(&("FUENTE_LEIDA".into(), "1".into())));
    assert_eq!(portada(Cursor::new(&nuevo)).unwrap().unwrap().data, PNG);
    assert_eq!(abre(&viejo).next_block().unwrap(), abre(&nuevo).next_block().unwrap());
    // Sin etiquetas, manda el nombre de reserva.
    let sin = reescribe_ficha(&viejo, &Ficha::con_extras("Reserva", String::new(), leer(&mut Cursor::new(WAV24)))).unwrap();
    assert_eq!(abre(&sin).meta().title, "Reserva");
}

#[test]
fn archivos_cortados_o_con_bytes_cambiados_no_rompen_nada() {
    for datos in [MP3, M4A, OGG, OPUS, FLAC, WAV24] {
        for corte in (0..datos.len()).step_by(53) {
            let _ = leer(&mut Cursor::new(&datos[..corte]));
            let _ = bits_sin_perdida(&mut Cursor::new(&datos[..corte]));
        }
        let mut azar = 7u32;
        for _ in 0..600 {
            let mut m = datos.to_vec();
            for _ in 0..4 {
                azar = azar.wrapping_mul(1_664_525).wrapping_add(1_013_904_223);
                let i = azar as usize % m.len().min(2000);
                m[i] = (azar >> 24) as u8;
            }
            let _ = leer(&mut Cursor::new(&m));
        }
    }
}
