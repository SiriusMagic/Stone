//! El motor no lleva ningún códec ajeno: sus dependencias son exactamente estas. Añadir una obliga a mirarla aquí (y a
//! anotar su licencia en `DEPENDENCIAS.md`). El `.so` y el APK ya hechos se miran con `tools/sin_codecs.py`.

use std::collections::BTreeSet;

/// Núcleo propio, JSON, medir el volumen (`ebur128` y sus tres piezas, que solo miran PCM), escribir etiquetas (`lofty` y las
/// suyas: solo datos, nunca el sonido) y enlaces con Android; el resto son piezas de compilación de esos (y las de Windows, que Cargo
/// anota siempre aunque nunca se compilen).
const PERMITIDAS: &[&str] = &[
    "adler2", "adler32furious", "bitflags", "byteorder", "bytes", "cesu8", "cfg-if", "combine", "crc32fast",
    "dasp_frame", "dasp_sample", "data-encoding", "ebur128", "equivalent", "flate2", "hashbrown", "indexmap", "itoa",
    "jni", "jni-sys", "jni-sys-macros", "libc", "lofty", "lofty_attr", "log", "memchr", "miniz_oxide", "mmpt-core",
    "ndk", "ndk-sys", "num_enum", "num_enum_derive", "ogg_pager", "paste", "proc-macro-crate", "proc-macro2", "quote",
    "rustversion", "same-file", "serde", "serde_core", "serde_derive", "serde_json", "simd-adler32", "sirocco",
    "smallvec", "stone-motor", "syn", "thiserror", "thiserror-impl", "toml_datetime", "toml_edit", "toml_parser",
    "unicode-ident", "walkdir", "winapi-util", "windows-link", "windows-sys", "windows-targets",
    "windows_aarch64_gnullvm", "windows_aarch64_msvc", "windows_i686_gnu", "windows_i686_msvc", "windows_x86_64_gnu",
    "windows_x86_64_gnullvm", "windows_x86_64_msvc", "winnow", "zlib-rs", "zmij",
];

#[test]
fn las_dependencias_son_las_conocidas_y_ninguna_es_un_codec() {
    let lock = include_str!("../Cargo.lock");
    let halladas: BTreeSet<&str> =
        lock.lines().filter_map(|l| l.strip_prefix("name = \"")?.strip_suffix('"')).collect();
    let conocidas: BTreeSet<&str> = PERMITIDAS.iter().copied().collect();
    assert_eq!(halladas, conocidas);
}
