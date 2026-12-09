//! Índice de la biblioteca convertida: qué archivo original corresponde a cada `.mpt4`, sus etiquetas y su duración.
//! Vive como `stone-biblioteca.json` en la carpeta de destino, así que la biblioteca viaja con la carpeta.
//! Los originales nunca se tocan: si uno cambia (tamaño o fecha), se vuelve a convertir.

use std::collections::{BTreeMap, HashSet};

use crate::convert::{Converted, Recompressed};

/// Nombre del índice dentro de la carpeta de destino.
pub const CATALOG_FILE: &str = "stone-biblioteca.json";
const VERSION: u32 = 1;

/// Un archivo original encontrado en el teléfono.
#[derive(Debug, Clone, PartialEq, Eq, serde::Serialize, serde::Deserialize)]
pub struct SourceFile {
    /// Identificador estable del original (su `content://`).
    pub id: String,
    pub name: String,
    pub size: u64,
    pub modified: u64,
}

/// Una canción ya convertida.
#[derive(Debug, Clone, PartialEq, Eq, serde::Serialize, serde::Deserialize)]
pub struct Entry {
    pub source: SourceFile,
    /// Nombre del `.mpt4` dentro de la carpeta de destino.
    pub file: String,
    /// Nombre de la portada junto al `.mpt4`, si la había.
    #[serde(default)]
    pub cover: Option<String>,
    pub info: Converted,
}

/// El índice completo.
#[derive(Debug, Clone, Default, PartialEq, Eq, serde::Serialize, serde::Deserialize)]
pub struct Catalog {
    pub version: u32,
    /// Clave: `source.id`.
    pub entries: BTreeMap<String, Entry>,
}

impl Catalog {
    /// Lee el índice; uno dañado o de otra versión se trata como vacío (se reconvierte lo necesario).
    pub fn from_json(text: &str) -> Catalog {
        serde_json::from_str::<Catalog>(text)
            .ok()
            .filter(|c| c.version == VERSION)
            .unwrap_or_default()
    }

    pub fn to_json(&self) -> String {
        let mut copy = self.clone();
        copy.version = VERSION;
        serde_json::to_string(&copy).unwrap_or_else(|_| "{}".into())
    }

    /// Originales que faltan por convertir (nuevos o cambiados), en el orden recibido.
    pub fn pending<'a>(&self, sources: &'a [SourceFile]) -> Vec<&'a SourceFile> {
        sources
            .iter()
            .filter(|s| is_audio(&s.name))
            .filter(|s| match self.entries.get(&s.id) {
                Some(e) => e.source.size != s.size || e.source.modified != s.modified,
                None => true,
            })
            .collect()
    }

    /// Nombre libre para el `.mpt4` de una canción: «Artista - Título.mpt4», sin caracteres prohibidos.
    /// Una canción que se reconvierte conserva su nombre.
    pub fn file_name_for(&self, source: &SourceFile, title: &str, artist: &str) -> String {
        if let Some(e) = self.entries.get(&source.id) {
            return e.file.clone();
        }
        let base_title = if title.trim().is_empty() { stem(&source.name) } else { title.trim().to_string() };
        let base = if artist.trim().is_empty() { base_title } else { format!("{} - {}", artist.trim(), base_title) };
        let base = clean(&base);
        let taken: HashSet<String> = self.entries.values().map(|e| e.file.to_lowercase()).collect();
        let mut name = format!("{base}.mpt4");
        let mut n = 2;
        while taken.contains(&name.to_lowercase()) {
            name = format!("{base} ({n}).mpt4");
            n += 1;
        }
        name
    }

    /// Qué hacer con la lista de originales que manda Kotlin (JSON). Tolera datos imperfectos: un tamaño o una
    /// fecha desconocidos (negativos) cuentan como 0, y una entrada ilegible se cuenta aparte en vez de tirar
    /// la lista entera (antes, una sola canción rara dejaba «nada que convertir»).
    pub fn plan(&self, sources_json: &str) -> Plan {
        let values = match serde_json::from_str::<serde_json::Value>(sources_json) {
            Ok(serde_json::Value::Array(v)) => v,
            _ => return Plan { invalid: 1, ..Plan::default() },
        };
        let mut plan = Plan::default();
        let mut sources = Vec::with_capacity(values.len());
        for v in &values {
            let id = v.get("id").and_then(|x| x.as_str()).unwrap_or_default();
            let name = v.get("name").and_then(|x| x.as_str()).unwrap_or_default();
            if id.is_empty() {
                plan.invalid += 1;
                continue;
            }
            let number = |key: &str| {
                let n = v.get(key).and_then(|x| x.as_i64().or_else(|| x.as_f64().map(|f| f as i64)));
                n.unwrap_or(0).max(0) as u64
            };
            let source = SourceFile { id: id.into(), name: name.into(), size: number("size"), modified: number("modified") };
            if !is_audio(&source.name) {
                plan.unsupported.push(source.name.clone());
                continue;
            }
            if self.entries.contains_key(&source.id) && self.pending(std::slice::from_ref(&source)).is_empty() {
                plan.converted += 1;
            }
            sources.push(source);
        }
        plan.pending = self.pending(&sources).into_iter().cloned().collect();
        plan
    }

    /// Las canciones convertidas como entradas de la biblioteca, ordenadas por título. `known`: originales que ya
    /// están en la biblioteca de Stone; esas se marcan (`in_library`) porque ya suenan desde su `.mpt4`.
    pub fn library(&self, known: &[String]) -> Vec<LibrarySong> {
        let known: HashSet<&str> = known.iter().map(String::as_str).collect();
        let mut songs: Vec<LibrarySong> = self
            .entries
            .values()
            .map(|e| {
                let stem = e.file.strip_suffix(".mpt4").unwrap_or(&e.file);
                let tags = &e.info.tags;
                LibrarySong {
                    source: e.source.id.clone(),
                    file: e.file.clone(),
                    cover: e.cover.clone().unwrap_or_default(),
                    title: if tags.title.trim().is_empty() { stem.to_string() } else { tags.title.clone() },
                    artist: tags.artist.clone(),
                    album: tags.album.clone(),
                    genre: tags.genre.clone(),
                    duration_ms: e.info.duration_ms,
                    bytes: e.info.bytes,
                    in_library: known.contains(e.source.id.as_str()),
                }
            })
            .collect();
        songs.sort_by_cached_key(|s| (s.title.to_lowercase(), s.file.clone()));
        songs
    }

    pub fn put(&mut self, entry: Entry) {
        self.entries.insert(entry.source.id.clone(), entry);
    }

    /// Canciones guardadas con más calidad que `target` (0 Cine, 1 Equilibrada, 2 Eco), que el motor puede
    /// comprimir. Nunca se sube la calidad: lo perdido no vuelve.
    pub fn compressible(&self, target: u8) -> Vec<&Entry> {
        self.entries.values().filter(|e| e.info.quality < target.min(2)).collect()
    }

    /// Anota que el `.mpt4` de `source_id` ya está en otra calidad. `false` si no está en el índice.
    pub fn recompressed(&mut self, source_id: &str, r: Recompressed) -> bool {
        let Some(e) = self.entries.get_mut(source_id) else { return false };
        e.info.quality = r.quality;
        e.info.channels = r.channels;
        e.info.bytes = r.bytes;
        true
    }
}

/// Una canción convertida, lista para la biblioteca (ver [`Catalog::library`]).
#[derive(Debug, Clone, PartialEq, Eq, serde::Serialize)]
pub struct LibrarySong {
    pub source: String,
    pub file: String,
    /// Portada en `.portadas/`, o vacío.
    pub cover: String,
    pub title: String,
    pub artist: String,
    pub album: String,
    pub genre: String,
    pub duration_ms: u64,
    pub bytes: u64,
    pub in_library: bool,
}

/// Resultado de [`Catalog::plan`]: lo que falta, lo que ya está y lo que el motor no sabe leer.
#[derive(Debug, Clone, Default, PartialEq, Eq, serde::Serialize)]
pub struct Plan {
    pub pending: Vec<SourceFile>,
    /// Nombres de archivos con un formato que el motor no lee (por ejemplo `.opus`, `.wma`).
    pub unsupported: Vec<String>,
    /// Entradas sin identificador.
    pub invalid: usize,
    /// Ya convertidas y sin cambios.
    pub converted: usize,
}

/// ¿Stone sabe convertir este archivo?
pub fn is_audio(name: &str) -> bool {
    let ext = name.rsplit_once('.').map(|(_, e)| e.to_ascii_lowercase()).unwrap_or_default();
    crate::source::AUDIO_EXTENSIONS.contains(&ext.as_str())
}

fn stem(name: &str) -> String {
    name.rsplit_once('.').map(|(s, _)| s.to_string()).unwrap_or_else(|| name.to_string())
}

/// Quita lo que los sistemas de archivos no aceptan y limita la longitud.
fn clean(name: &str) -> String {
    let cleaned: String = name
        .chars()
        .map(|c| if "/\\:*?\"<>|".contains(c) || c.is_control() { '_' } else { c })
        .collect();
    let trimmed = cleaned.trim().trim_matches('.').trim();
    let short: String = trimmed.chars().take(120).collect();
    if short.is_empty() { "Canción".into() } else { short }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::source::Tags;

    fn src(id: &str, name: &str, size: u64) -> SourceFile {
        SourceFile { id: id.into(), name: name.into(), size, modified: 7 }
    }

    fn entry(s: SourceFile, file: &str) -> Entry {
        Entry {
            source: s,
            file: file.into(),
            cover: None,
            info: Converted { tags: Tags::default(), sample_rate: 44_100, channels: 2, quality: 0, frames: 1, duration_ms: 0, bytes: 20 },
        }
    }

    #[test]
    fn pending_skips_converted_and_non_audio() {
        let mut c = Catalog::default();
        c.put(entry(src("a", "a.mp3", 10), "a.mpt4"));
        let sources = vec![src("a", "a.mp3", 10), src("b", "b.flac", 5), src("c", "nota.txt", 1), src("d", "v.mp4", 1)];
        let ids: Vec<_> = c.pending(&sources).iter().map(|s| s.id.as_str()).collect();
        assert_eq!(ids, ["b"]);
        // Si el original cambia, se vuelve a convertir.
        let changed = vec![src("a", "a.mp3", 11)];
        assert_eq!(c.pending(&changed).len(), 1);
    }

    #[test]
    fn one_odd_song_never_empties_the_plan() {
        let mut c = Catalog::default();
        c.put(entry(src("a", "a.mp3", 10), "a.mpt4"));
        // Tamaño y fecha desconocidos (-1), una sin id, un formato que no lee y una ya convertida.
        let json = r#"[{"id":"b","name":"b.flac","size":-1,"modified":-1},{"id":"","name":"x.mp3","size":1,"modified":1},
            {"id":"c","name":"c.opus","size":5,"modified":5},{"id":"a","name":"a.mp3","size":10,"modified":7},
            {"id":"d","name":"d.M4A","size":3.0,"modified":2}]"#;
        let plan = c.plan(json);
        let ids: Vec<_> = plan.pending.iter().map(|s| s.id.as_str()).collect();
        assert_eq!(ids, ["b", "d"]);
        assert_eq!(plan.pending[0].size, 0);
        assert_eq!(plan.unsupported, ["c.opus"]);
        assert_eq!((plan.invalid, plan.converted), (1, 1));
        assert_eq!(c.plan("no es json").invalid, 1);
    }

    #[test]
    fn converted_songs_become_library_entries() {
        let mut c = Catalog::default();
        let mut b = entry(src("b", "b.mp3", 10), "Zeta - Banda.mpt4");
        b.info.tags.title = "Zeta".into();
        b.info.tags.artist = "Banda".into();
        b.info.duration_ms = 1234;
        b.cover = Some("Zeta - Banda.jpg".into());
        c.put(b);
        c.put(entry(src("a", "a.flac", 10), "sin etiquetas.mpt4"));
        let songs = c.library(&["b".to_string()]);
        assert_eq!(songs.len(), 2);
        // Sin título: el nombre del archivo, sin la extensión.
        assert_eq!((songs[0].title.as_str(), songs[0].in_library), ("sin etiquetas", false));
        assert_eq!((songs[1].title.as_str(), songs[1].artist.as_str(), songs[1].duration_ms), ("Zeta", "Banda", 1234));
        assert_eq!((songs[1].cover.as_str(), songs[1].in_library), ("Zeta - Banda.jpg", true));
    }

    #[test]
    fn compression_only_goes_down() {
        let mut c = Catalog::default();
        c.put(entry(src("a", "a.mp3", 10), "a.mpt4"));
        c.put(entry(src("b", "b.mp3", 10), "b.mpt4"));
        assert!(c.compressible(0).is_empty());
        assert_eq!(c.compressible(1).len(), 2);
        assert!(c.recompressed("a", Recompressed { quality: 2, channels: 1, bytes: 5 }));
        assert!(!c.recompressed("zz", Recompressed { quality: 2, channels: 1, bytes: 5 }));
        let left: Vec<_> = c.compressible(1).iter().map(|e| e.file.as_str()).collect();
        assert_eq!(left, ["b.mpt4"]);
        assert_eq!(c.entries["a"].info.bytes, 5);
        assert_eq!(c.compressible(9).len(), 1);
    }

    #[test]
    fn names_are_clean_unique_and_stable() {
        let mut c = Catalog::default();
        let s1 = src("1", "x.mp3", 1);
        assert_eq!(c.file_name_for(&s1, "Hola/Adiós?", "Ana"), "Ana - Hola_Adiós_.mpt4");
        c.put(entry(s1.clone(), "Ana - Hola_Adiós_.mpt4"));
        assert_eq!(c.file_name_for(&src("2", "y.mp3", 1), "Hola/Adiós?", "ana"), "ana - Hola_Adiós_ (2).mpt4");
        assert_eq!(c.file_name_for(&s1, "Otro", "Otra"), "Ana - Hola_Adiós_.mpt4");
        assert_eq!(c.file_name_for(&src("3", "mi tema.m4a", 1), " ", ""), "mi tema.mpt4");
        assert_eq!(c.file_name_for(&src("4", "...", 1), "", ""), "Canción.mpt4");
    }

    #[test]
    fn json_roundtrip_and_damaged_file() {
        let mut c = Catalog::default();
        c.put(entry(src("a", "a.mp3", 10), "a.mpt4"));
        let back = Catalog::from_json(&c.to_json());
        assert_eq!(back.entries, c.entries);
        assert_eq!(back.version, 1);
        assert!(Catalog::from_json("{roto").entries.is_empty());
        assert!(Catalog::from_json(r#"{"version":99,"entries":{}}"#).entries.is_empty());
    }
}
