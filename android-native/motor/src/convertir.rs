//! Conversión opcional de lo ajeno a los formatos propios: canción → `.mmpt2`, vídeo → `.mmpt5`.
//!
//! El sonido y la imagen del original los lee y decodifica Android ([`crate::ajeno`], `AMediaCodec`); aquí no hay ningún
//! lector ni códec ajeno. La imagen pasa **una sola vez** por el decodificador del teléfono, que la deja en un
//! `AImageReader` (YUV 4:2:0 con sus pasos), y de ahí al códec propio GSBV ([`crate::escritor_video`]).
//!
//! Aquí vive la parte pura (pasar los planos de la imagen a I420, cuadros por segundo); la de Android, en `android`.

use mmpt_core::meta::lyrc::{Line, Lyrics};

use crate::mp4meta::{self, Metadatos};

/// Un plano de una imagen YUV 4:2:0 tal como lo entrega Android: datos, bytes por línea y bytes entre píxeles.
pub struct Plano<'a> {
    pub datos: &'a [u8],
    pub paso_fila: usize,
    pub paso_pixel: usize,
}

/// Copia los planos (Y, U, V) del recorte `(izq, arriba)` a un I420 compacto de `ancho`x`alto` (pares). Si la
/// imagen es más pequeña que eso, repite el último píxel. `false` si los planos no traen datos suficientes.
pub fn planos_a_i420(planos: [Plano<'_>; 3], izq: usize, arriba: usize, real: (usize, usize), ancho: usize, alto: usize, out: &mut Vec<u8>) -> bool {
    out.clear();
    let (rw, rh) = (real.0.max(1), real.1.max(1));
    for (i, p) in planos.iter().enumerate() {
        let (sub, w, h, ox, oy) = if i == 0 { (1, ancho, alto, izq, arriba) } else { (2, ancho / 2, alto / 2, izq / 2, arriba / 2) };
        let (mw, mh) = ((rw / sub).max(1), (rh / sub).max(1));
        if p.paso_pixel == 0 {
            return false;
        }
        for y in 0..h {
            let fila = (oy + y.min(mh - 1)) * p.paso_fila;
            for x in 0..w {
                let Some(&v) = p.datos.get(fila + (ox + x.min(mw - 1)) * p.paso_pixel) else { return false };
                out.push(v);
            }
        }
    }
    true
}

/// Cuadros por segundo nominales, en milésimas (para no perder 29,97): lo que declara el archivo o, si no lo dice, la
/// separación mediana de los primeros cuadros.
pub fn fps(declarado: Option<f32>, instantes_us: &[i64]) -> (u32, u32) {
    let medido = || {
        let mut t = instantes_us.to_vec();
        t.sort_unstable();
        let mut pasos: Vec<i64> = t.windows(2).map(|w| w[1] - w[0]).filter(|&d| d > 0).collect();
        pasos.sort_unstable();
        pasos.get(pasos.len() / 2).map(|&d| 1_000_000.0 / d as f64)
    };
    match declarado.map(f64::from).filter(|n| *n > 0.0).or_else(medido) {
        Some(n) => (((n * 1000.0).round()).clamp(1_000.0, 240_000.0) as u32, 1000),
        None => (30, 1),
    }
}

/// De dónde vino el sonido, para el bloque `ORIG`. `bits` son los del original sin pérdida y `salen` los guardados.
pub fn origen_sonido(formato: &str, bits: Option<u8>, salen: u8) -> String {
    match bits {
        Some(b) if b <= salen => format!("{formato}, sin pérdida ({b} bits)"),
        Some(b) => format!("{formato} de {b} bits; este Android lo entregó a {salen}"),
        None => format!("{formato}, con pérdida; decodificado por Android a PCM de {salen} bits"),
    }
}

/// Nombre del formato por el principio del archivo (y, si no basta, por su extensión).
pub fn nombre_formato(cabeza: &[u8], extension: &str) -> &'static str {
    match cabeza {
        [b'f', b'L', b'a', b'C', ..] => "FLAC",
        [b'R', b'I', b'F', b'F', ..] => "WAV (PCM)",
        [b'O', b'g', b'g', b'S', ..] => if extension == "opus" { "Opus (Ogg)" } else { "Ogg" },
        _ => match extension {
            "mp3" => "MP3",
            "m4a" | "mp4" | "m4b" => "M4A/MP4",
            "aac" => "AAC",
            "flac" => "FLAC",
            _ => "audio",
        },
    }
}

#[cfg(target_os = "android")]
pub mod android {
    use std::fs::File;
    use std::io::{BufWriter, Write};
    use std::mem::MaybeUninit;
    use std::time::{Duration, Instant};

    use ndk::media::image_reader::{AcquireResult, ImageFormat, ImageReader};
    use ndk::media::media_codec::{DequeuedInputBufferResult, DequeuedOutputBufferInfoResult, MediaCodec, MediaCodecDirection};

    use super::{fps, nombre_formato, origen_sonido, planos_a_i420, Plano};
    use crate::ajeno::{decodifica_todo, FIN};
    use crate::escritor::{write_mmpt2, Ficha};
    use crate::escritor_video::{ajustes_para, silencio, EscritorMmpt5, Fuente};
    use crate::extractor::{Extractor, Tramo};
    use crate::video_ajeno::{pista, OFFSET_US};

    /// Por qué no se convirtió: `SinVideo` (un MP4 solo de sonido: que vaya a `.mmpt2`), `Cancelado` u otro motivo.
    #[derive(Debug)]
    pub enum Fallo {
        SinVideo,
        Cancelado,
        Otro(String),
    }

    impl From<String> for Fallo {
        fn from(e: String) -> Self {
            Fallo::Otro(e)
        }
    }

    /// Resultado de una conversión.
    pub struct Hecho {
        pub ancho: usize,
        pub alto: usize,
        pub cuadros: u32,
        pub sin_sonido: bool,
    }

    /// Canción corriente → `.mmpt2`: el sonido lo decodifica Android; la ficha y el formato son propios.
    pub fn cancion(entrada: &Tramo, extension: &str, titulo: &str) -> Result<Vec<u8>, String> {
        let mut lector = entrada.lector().map_err(|e| format!("no se pudo leer: {e}"))?;
        let extras = crate::etiquetas::leer(&mut lector);
        let bits = crate::etiquetas::bits_sin_perdida(&mut lector);
        let mut cabeza = [0u8; 4];
        let _ = std::io::Seek::rewind(&mut lector).and_then(|_| std::io::Read::read_exact(&mut lector, &mut cabeza));
        drop(lector);
        let pcm = decodifica_todo(entrada, bits).map_err(|e| e.codigo())?;
        let origen = origen_sonido(nombre_formato(&cabeza, extension), bits, pcm.bits);
        write_mmpt2(&pcm, &Ficha::con_extras(titulo, origen, extras))
    }

    /// Convierte el vídeo de `entrada` a `.mmpt5` en `salida`. `avisa(‰)` informa del avance y devuelve `false` para
    /// cancelar.
    pub fn convierte(entrada: Tramo, salida: File, titulo: &str, mut avisa: impl FnMut(u32) -> bool) -> Result<Hecho, Fallo> {
        // La ficha se lee antes de abrir los lectores de Android: comparten la posición del archivo.
        let meta = entrada.lector().map(|mut l| crate::mp4meta::leer(&mut l)).unwrap_or_default();
        let abre = || Extractor::abre(&entrada).ok_or_else(|| Fallo::Otro("unknown".into()));
        let lector = abre()?;
        let Some((indice, mut formato, datos)) = pista(&lector) else { return Err(Fallo::SinVideo) };
        let codec = MediaCodec::from_decoder_type(&datos.mime).ok_or_else(|| Fallo::Otro(format!("codec:{}", datos.mime)))?;
        lector.elige(indice);
        let instantes: Vec<i64> = if datos.fps.is_some() { Vec::new() } else {
            let mut hueco = vec![MaybeUninit::uninit(); 1];
            let v = (0..60).map_while(|_| lector.paquete(&mut hueco)).map(|(_, t)| t).collect();
            lector.salta(0);
            v
        };

        // Sonido: el del original o, si no tiene (o este teléfono no lo lee), silencio del largo del vídeo. Si lo tiene y
        // falla a medias, no se convierte: una copia muda taparía al original en la biblioteca.
        let audio = match decodifica_todo(&entrada, None) {
            Ok(pcm) => Some(pcm),
            Err(crate::ajeno::Fallo::SinCodec(_) | crate::ajeno::Fallo::NoReconocido) => None,
            Err(e) => return Err(Fallo::Otro(e.codigo())),
        };
        let sin_sonido = audio.is_none();
        let pcm = audio.unwrap_or_else(|| silencio(datos.duracion_ms.max(1)));
        if !avisa(0) {
            return Err(Fallo::Cancelado);
        }

        let (ancho, alto) = ((datos.ancho as usize) & !1, (datos.alto as usize) & !1);
        let (fps_num, fps_den) = fps(datos.fps, &instantes);
        let fuente = Fuente { ancho, alto, giro: datos.giro, fps_num, fps_den };
        let origen = format!(
            "{}, {}x{}; imagen recodificada a GSBV, {}",
            datos.mime,
            datos.ancho,
            datos.alto,
            if sin_sonido { "sin sonido".to_owned() } else { format!("sonido decodificado por Android a PCM de {} bits", pcm.bits) }
        );
        let ficha = super::ficha_de(titulo, origen, meta);
        let mut escritor = EscritorMmpt5::empieza(BufWriter::with_capacity(1 << 20, salida), &pcm, &ficha, fuente, ajustes_para(&fuente))?;
        drop(pcm);

        let reader = ImageReader::new(datos.ancho as i32, datos.alto as i32, ImageFormat::YUV_420_888, 3)
            .map_err(|e| format!("lector de imágenes: {e}"))?;
        let window = reader.window().map_err(|e| format!("lector de imágenes: {e}"))?;
        // El giro lo aplica el escritor, no el decodificador.
        formato.set_i32("rotation-degrees", 0);
        codec.configure(&formato, Some(&window), MediaCodecDirection::Decoder).map_err(|e| format!("decodificador: {e}"))?;
        codec.start().map_err(|e| format!("decodificador: {e}"))?;

        let total_us = (datos.duracion_ms.max(1) * 1000) as i64;
        let mut fin_enviado = false;
        let mut i420 = Vec::new();
        let mut ultimo_aviso = Instant::now();
        let mut sin_salida = Instant::now();
        loop {
            // Entradas: los paquetes del vídeo en orden de decodificación, y el fin.
            for _ in 0..4 {
                if fin_enviado {
                    break;
                }
                let Ok(DequeuedInputBufferResult::Buffer(mut input)) = codec.dequeue_input_buffer(Duration::ZERO) else { break };
                match lector.paquete(input.buffer_mut()) {
                    Some((n, pts)) => { let _ = codec.queue_input_buffer(input, 0, n, (pts + OFFSET_US).max(0) as u64, 0); }
                    None => {
                        let _ = codec.queue_input_buffer(input, 0, 0, 0, FIN);
                        fin_enviado = true;
                    }
                }
            }
            // Salidas: cada imagen se pinta en el lector, se recoge y se codifica antes de pedir la siguiente.
            match codec.dequeue_output_buffer(Duration::from_millis(10)) {
                Ok(DequeuedOutputBufferInfoResult::Buffer(b)) => {
                    sin_salida = Instant::now();
                    let info = *b.info();
                    let fin = info.flags() & FIN != 0;
                    if fin && info.size() == 0 {
                        let _ = codec.release_output_buffer(b, false);
                        break;
                    }
                    let pts = info.presentation_time_us() - OFFSET_US;
                    codec.release_output_buffer(b, true).map_err(|e| format!("decodificador: {e}"))?;
                    if let Some(img) = espera_imagen(&reader) {
                        let leida = (|| -> Option<bool> {
                            let crop = img.crop_rect().ok()?;
                            let (izq, arriba) = (crop.left.max(0) as usize, crop.top.max(0) as usize);
                            let real = ((crop.right - crop.left).max(0) as usize, (crop.bottom - crop.top).max(0) as usize);
                            let plano = |i: i32| {
                                Some(Plano {
                                    datos: img.plane_data(i).ok()?,
                                    paso_fila: img.plane_row_stride(i).ok()?.max(0) as usize,
                                    paso_pixel: img.plane_pixel_stride(i).ok()?.max(0) as usize,
                                })
                            };
                            Some(planos_a_i420([plano(0)?, plano(1)?, plano(2)?], izq, arriba, real, ancho, alto, &mut i420))
                        })();
                        drop(img);
                        if leida == Some(true) {
                            escritor.cuadro(&i420, pts)?;
                        }
                    }
                    if ultimo_aviso.elapsed() > Duration::from_millis(250) {
                        ultimo_aviso = Instant::now();
                        if !avisa(((pts.max(0) * 1000) / total_us).clamp(0, 999) as u32) {
                            return Err(Fallo::Cancelado);
                        }
                    }
                    if fin {
                        break;
                    }
                }
                Ok(_) => {}
                Err(e) => return Err(Fallo::Otro(format!("decodificador: {e}"))),
            }
            if sin_salida.elapsed() > Duration::from_secs(10) {
                return Err(Fallo::Otro("el decodificador del teléfono dejó de responder".into()));
            }
        }
        let _ = codec.stop();
        let (w, h) = escritor.tamaño();
        let cuadros = escritor.cuadros();
        let mut out = escritor.termina()?;
        out.flush().map_err(|e| format!("no se pudo escribir: {e}"))?;
        avisa(1000);
        Ok(Hecho { ancho: w, alto: h, cuadros, sin_sonido })
    }

    /// Espera (hasta medio segundo) a que la imagen pintada llegue al lector.
    fn espera_imagen(reader: &ImageReader) -> Option<ndk::media::image_reader::Image> {
        let inicio = Instant::now();
        loop {
            match reader.acquire_next_image() {
                Ok(AcquireResult::Image(img)) => return Some(img),
                Ok(_) if inicio.elapsed() < Duration::from_millis(500) => std::thread::sleep(Duration::from_millis(2)),
                _ => return None,
            }
        }
    }
}

/// La ficha del `.mmpt5`: lo que trae el MP4 (título, artista, álbum, fecha, género, portada, idioma y subtítulos).
/// Lo que el MP4 no trae queda vacío; el título de reserva es el nombre del archivo.
#[cfg_attr(not(target_os = "android"), allow(dead_code))]
fn ficha_de(titulo: &str, origen: String, meta: Metadatos) -> crate::escritor::Ficha {
    let idioma = meta.idioma.clone().unwrap_or_else(|| mp4meta::IDIOMA_NINGUNO.to_owned());
    let mut etiquetas = vec![("LANGUAGE".to_owned(), idioma.clone())];
    if let Some(fecha) = &meta.fecha {
        etiquetas.push(("DATE".to_owned(), fecha.clone()));
    }
    if let Some(genero) = &meta.genero {
        etiquetas.push(("GENRE".to_owned(), genero.clone()));
    }
    let otras = [("COMMENT", &meta.comentario), ("LOCATION", &meta.ubicacion), ("CAMERA", &meta.camara),
        ("VIDEO_CODEC", &meta.tecnico.codec_video), ("PROFILE", &meta.tecnico.perfil), ("COLOR", &meta.tecnico.color),
        ("FPS", &meta.tecnico.fps), ("AUDIO_CODEC", &meta.tecnico.codec_audio)];
    for (clave, valor) in otras {
        if let Some(v) = valor {
            etiquetas.push((clave.to_owned(), v.clone()));
        }
    }
    if let Some(c) = meta.tecnico.canales {
        etiquetas.push(("CHANNELS".to_owned(), c.to_string()));
    }
    if let Some(hz) = meta.tecnico.muestreo {
        etiquetas.push(("SAMPLE_RATE".to_owned(), hz.to_string()));
    }
    if let Some(k) = meta.tecnico.bitrate_kbps {
        etiquetas.push(("AUDIO_BITRATE".to_owned(), format!("{k} kbps")));
    }
    if !meta.tecnico.capitulos.is_empty() {
        let lineas: Vec<String> = meta.tecnico.capitulos.iter()
            .map(|(ms, t)| format!("{:02}:{:02}:{:02} {t}", ms / 3_600_000, ms / 60_000 % 60, ms / 1000 % 60)).collect();
        etiquetas.push(("CHAPTERS".to_owned(), lineas.join("\n")));
    }
    let letras = (!meta.subtitulos.is_empty()).then(|| Lyrics {
        lang: idioma_bytes(meta.idioma_subtitulos.as_deref().unwrap_or(mp4meta::IDIOMA_NINGUNO)),
        lines: meta.subtitulos.iter().map(|l| Line { start_ms: l.start_ms, text: l.text.clone(), words: Vec::new() }).collect(),
    });
    crate::escritor::Ficha {
        titulo: meta.titulo.unwrap_or_else(|| titulo.to_owned()),
        artista: meta.artista.unwrap_or_default(),
        album: meta.album.unwrap_or_default(),
        anio: meta.fecha.as_deref().map(crate::etiquetas::anio_de).unwrap_or(0),
        etiquetas,
        origen,
        portada: meta.portada,
        letras,
    }
}

/// Código de idioma de tres letras para el bloque de letras; si no es válido, «und».
#[cfg_attr(not(target_os = "android"), allow(dead_code))]
fn idioma_bytes(codigo: &str) -> [u8; 3] {
    let arr: Option<[u8; 3]> = codigo.as_bytes().try_into().ok();
    arr.filter(|b| b.iter().all(u8::is_ascii_lowercase)).unwrap_or(*b"und")
}

/// Tono de llamada: `largo_ms` de la canción desde `inicio_ms`, en WAV PCM de 16 bits. Android no lee `.mmpt2`, así
/// que el tono sale en un formato que el sistema sabe sonar.
/// Vale para cualquier fuente del motor, propia o ajena.
pub fn tono_wav(lector: &mut dyn crate::player::Pcm, inicio_ms: u64, largo_ms: u64) -> Result<Vec<u8>, String> {
    let (canales, frecuencia) = (lector.channels().max(1) as usize, lector.sample_rate());
    let desde = lector.seek(inicio_ms);
    // El punto de salto puede quedar antes de lo pedido: se descartan esas muestras.
    let mut saltar = (inicio_ms.saturating_sub(desde) * frecuencia as u64 / 1000) as usize * canales;
    let total = (largo_ms.min(10 * 60_000) * frecuencia as u64 / 1000) as usize * canales;
    let mut muestras: Vec<i16> = Vec::with_capacity(total.min(1 << 24));
    while muestras.len() < total {
        let Some(bloque) = lector.next() else { break };
        let resto = &bloque[saltar.min(bloque.len())..];
        saltar = saltar.saturating_sub(bloque.len());
        muestras.extend_from_slice(&resto[..resto.len().min(total - muestras.len())]);
    }
    if muestras.is_empty() {
        return Err("no hay sonido en ese punto".into());
    }
    let datos = (muestras.len() * 2) as u32;
    let mut out = Vec::with_capacity(44 + datos as usize);
    out.extend_from_slice(b"RIFF");
    out.extend_from_slice(&(36 + datos).to_le_bytes());
    out.extend_from_slice(b"WAVEfmt ");
    out.extend_from_slice(&16u32.to_le_bytes());
    out.extend_from_slice(&1u16.to_le_bytes());
    out.extend_from_slice(&(canales as u16).to_le_bytes());
    out.extend_from_slice(&frecuencia.to_le_bytes());
    out.extend_from_slice(&(frecuencia * canales as u32 * 2).to_le_bytes());
    out.extend_from_slice(&(canales as u16 * 2).to_le_bytes());
    out.extend_from_slice(&16u16.to_le_bytes());
    out.extend_from_slice(b"data");
    out.extend_from_slice(&datos.to_le_bytes());
    for m in muestras {
        out.extend_from_slice(&m.to_le_bytes());
    }
    Ok(out)
}

#[cfg(test)]
mod tests {
    use mmpt_core::meta::pict::{Picture, ROL_PORTADA};

    fn linea(ms: u32, texto: &str) -> Line {
        Line { start_ms: ms, text: texto.to_owned(), words: Vec::new() }
    }

    #[test]
    fn ficha_lleva_lo_que_trae_el_mp4() {
        let meta = Metadatos {
            titulo: Some("Otro amor".into()),
            artista: Some("Tom Odell".into()),
            fecha: Some("2014-05-12".into()),
            genero: Some("Pop".into()),
            idioma: Some("eng".into()),
            idioma_subtitulos: Some("spa".into()),
            subtitulos: vec![linea(0, "Hola"), linea(2000, "Mundo")],
            portada: Some(Picture { role: ROL_PORTADA, mime: "image/jpeg".into(), data: vec![1, 2] }),
            ..Default::default()
        };
        let f = super::ficha_de("archivo", "origen".into(), meta);
        assert_eq!(f.titulo, "Otro amor");
        assert_eq!(f.artista, "Tom Odell");
        assert_eq!(f.anio, 2014);
        assert_eq!(f.origen, "origen");
        assert!(f.etiquetas.contains(&("LANGUAGE".to_owned(), "eng".to_owned())));
        assert!(f.etiquetas.contains(&("DATE".to_owned(), "2014-05-12".to_owned())));
        assert!(f.etiquetas.contains(&("GENRE".to_owned(), "Pop".to_owned())));
        let letras = f.letras.expect("subtítulos como letras");
        assert_eq!(letras.lang, *b"spa");
        assert_eq!(letras.lines.len(), 2);
        assert_eq!(letras.lines[1].start_ms, 2000);
        assert_eq!(f.portada.expect("portada").data, vec![1, 2]);
    }

    #[test]
    fn ficha_lleva_los_datos_tecnicos_y_los_capitulos() {
        let meta = Metadatos {
            camara: Some("Apple iPhone 15".into()),
            tecnico: crate::mp4meta::Tecnico {
                codec_video: Some("H.264 (AVC)".into()),
                fps: Some("29.97".into()),
                canales: Some(2),
                muestreo: Some(48000),
                capitulos: vec![(0, "Intro".into()), (3_723_500, "Final".into())],
                ..Default::default()
            },
            ..Default::default()
        };
        let f = super::ficha_de("archivo", "origen".into(), meta);
        let valor = |clave: &str| f.etiquetas.iter().find(|(k, _)| k == clave).map(|(_, v)| v.clone());
        assert_eq!(valor("CAMERA").as_deref(), Some("Apple iPhone 15"));
        assert_eq!(valor("VIDEO_CODEC").as_deref(), Some("H.264 (AVC)"));
        assert_eq!(valor("FPS").as_deref(), Some("29.97"));
        assert_eq!(valor("CHANNELS").as_deref(), Some("2"));
        assert_eq!(valor("SAMPLE_RATE").as_deref(), Some("48000"));
        assert_eq!(valor("CHAPTERS").as_deref(), Some("00:00:00 Intro\n01:02:03 Final"));
        assert_eq!(valor("COLOR"), None, "lo que no se conoce no genera etiqueta");
    }

    #[test]
    fn ficha_sin_datos_usa_el_nombre_del_archivo() {
        let f = super::ficha_de("Vacaciones", "origen".into(), Metadatos::default());
        assert_eq!(f.titulo, "Vacaciones");
        assert_eq!(f.anio, 0);
        assert!(f.letras.is_none());
        assert!(f.portada.is_none());
        assert_eq!(f.etiquetas, vec![("LANGUAGE".to_owned(), "und".to_owned())]);
    }

    #[test]
    fn el_codigo_de_idioma_invalido_pasa_a_und() {
        assert_eq!(super::idioma_bytes("spa"), *b"spa");
        assert_eq!(super::idioma_bytes("e5"), *b"und");
        assert_eq!(super::idioma_bytes("ESP"), *b"und");
    }
    #[test]
    fn el_tono_es_un_wav_del_trozo_pedido() {
        let samples: Vec<i32> = (0..8000 * 2 * 3).map(|i| ((i * 37) % 20_000) - 10_000).collect();
        let pcm = mmpt_core::gosbi::Pcm { sample_rate: 8000, channels: 2, bits: 16, samples };
        let bytes = crate::escritor::write_mmpt2(&pcm, &crate::escritor::Ficha::default()).unwrap();
        let abre = || crate::mmpt2::Mmpt2Reader::open(std::io::Cursor::new(bytes.clone())).unwrap();
        let wav = tono_wav(&mut abre(), 1000, 1000).unwrap();
        assert_eq!(&wav[..4], b"RIFF");
        assert_eq!(&wav[8..16], b"WAVEfmt ");
        assert_eq!(wav.len(), 44 + 8000 * 2 * 2);
        // Pide más de lo que queda: sale hasta el final.
        assert_eq!(tono_wav(&mut abre(), 2500, 30_000).unwrap().len(), 44 + 4000 * 2 * 2);
        assert!(tono_wav(&mut abre(), 10_000, 1000).is_err());
    }
    use super::*;

    #[test]
    fn planos_semiplanos_con_paso_y_recorte() {
        // Imagen 6x4 con 8 bytes por línea y recorte de 1 px a la izquierda; croma intercalada (paso 2), como NV12.
        let mut y = vec![0u8; 8 * 4];
        for f in 0..4 {
            for c in 0..8 {
                y[f * 8 + c] = (f * 10 + c) as u8;
            }
        }
        let uv: Vec<u8> = (0..16).map(|i| 100 + i as u8).collect();
        let (u, v) = (&uv[..], &uv[1..]);
        let mut out = Vec::new();
        let planos = [
            Plano { datos: &y, paso_fila: 8, paso_pixel: 1 },
            Plano { datos: u, paso_fila: 8, paso_pixel: 2 },
            Plano { datos: v, paso_fila: 8, paso_pixel: 2 },
        ];
        assert!(planos_a_i420(planos, 2, 0, (4, 4), 4, 4, &mut out));
        assert_eq!(&out[..4], &[2, 3, 4, 5]);
        assert_eq!(&out[12..16], &[32, 33, 34, 35]);
        // U: recorte 1 (2/2), pasos de 2 → 102, 104; V: 103, 105.
        assert_eq!(&out[16..18], &[102, 104]);
        assert_eq!(&out[20..22], &[103, 105]);
    }

    #[test]
    fn imagen_mas_pequena_repite_el_borde_y_datos_cortos_fallan() {
        let y = [7u8; 4];
        let c = [9u8; 1];
        let mut out = Vec::new();
        let p = || [
            Plano { datos: &y, paso_fila: 2, paso_pixel: 1 },
            Plano { datos: &c, paso_fila: 1, paso_pixel: 1 },
            Plano { datos: &c, paso_fila: 1, paso_pixel: 1 },
        ];
        assert!(planos_a_i420(p(), 0, 0, (2, 2), 4, 4, &mut out));
        assert_eq!(out.len(), 24);
        assert!(out[..16].iter().all(|&v| v == 7));
        assert!(!planos_a_i420(p(), 2, 2, (2, 2), 4, 4, &mut out), "recorte fuera de los datos");
        let cero = [Plano { datos: &y, paso_fila: 2, paso_pixel: 0 }, Plano { datos: &c, paso_fila: 1, paso_pixel: 1 }, Plano { datos: &c, paso_fila: 1, paso_pixel: 1 }];
        assert!(!planos_a_i420(cero, 0, 0, (2, 2), 2, 2, &mut out));
    }

    #[test]
    fn cuadros_por_segundo() {
        assert_eq!(fps(Some(29.97), &[]), (29_970, 1000));
        // Sin declarar: por los instantes, aunque lleguen en orden de decodificación y falte alguno.
        assert_eq!(fps(None, &[0, 120_000, 40_000, 80_000, 200_000, 240_000]), (25_000, 1000));
        assert_eq!(fps(None, &[0]), (30, 1));
        assert_eq!(fps(Some(0.0), &[]), (30, 1));
    }

    #[test]
    fn el_origen_dice_la_verdad() {
        assert_eq!(origen_sonido("FLAC", Some(16), 16), "FLAC, sin pérdida (16 bits)");
        assert_eq!(origen_sonido("FLAC", Some(24), 16), "FLAC de 24 bits; este Android lo entregó a 16");
        assert_eq!(origen_sonido("MP3", None, 24), "MP3, con pérdida; decodificado por Android a PCM de 24 bits");
        assert_eq!(nombre_formato(b"ID3\x04", "mp3"), "MP3");
        assert_eq!(nombre_formato(b"fLaC", "mp3"), "FLAC");
    }
}
