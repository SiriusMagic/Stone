# Dependencias de Stone

La tabla y el árbol de abajo son de la 2.2.0. La revisión de vulnerabilidades se hizo el 17-11-2026, **antes** de quitar
Media3 y de añadir las piezas de Rust y Nearby Connections, y no se ha repetido (hace falta internet). Se hizo contra la base de datos pública de vulnerabilidades **OSV.dev**
(la de Google, que reúne GitHub Advisories, NVD y otras), dependencia por dependencia,
incluidas las que llegan arrastradas por otras.

| Parte | Paquetes | Vulnerables | Licencias |
|---|---|---|---|
| App, Kotlin/Java (va dentro del APK) | ver árbol | **0** en la revisión de noviembre | Apache-2.0; `play-services-*`, Android SDK License (Google, código cerrado) |
| App, motor en Rust (va dentro del APK) | ver «Motor en Rust» | sin revisar | MIT, Apache-2.0 o ambas, y Zlib (`zlib-rs`); `mmpt-core` es propio |
| Compilación (Gradle, Kotlin) | 2 plugins | **1 pendiente** (solo afecta al ordenador que compila, ver abajo) | Apache-2.0 |
| Solo pruebas (no van en el APK) | 63 | **0** | Apache-2.0, MIT, BSD, EPL-1.0, CDDL+GPLv2-CE, Bouncy Castle, Unicode |

Política: **la versión segura más antigua que ya lleve tiempo publicada**, no la última.
Lo que ya es seguro se deja para la migración siguiente (compileSdk 37 + AGP 9, ver `android-native/app/lint.xml`).

## Árbol (lo que va dentro del APK)

```text
Stone (app)
├── Kotlin 2.3.21 ............................... stdlib (JetBrains, Apache-2.0)
├── kotlinx-coroutines-android 1.11.0 ........... tareas en segundo plano
├── :core ...................................... código propio, sin dependencias
├── Jetpack Compose (BOM 2026.06.01) ............ interfaz (Google, Apache-2.0)
│   ├── compose-ui · foundation · animation · runtime 1.11.4
│   ├── material3 1.4.0
│   └── material-icons-extended 1.7.8
├── activity-compose 1.13.0
├── lifecycle-runtime-compose / viewmodel-compose 2.10.0
├── documentfile 1.0.0 ........................ carpetas elegidas (Google, Apache-2.0)
├── play-services-nearby 19.5.1 ............... «Escuchar juntos» (Google, Android SDK License; sin Servicios de
│                                               Google Play en el teléfono, solo falla esa función)
├── fragment 1.8.9 ............................ la pide la anterior, al día (Google, Apache-2.0)
├── libstone_motor.so ......................... motor propio en Rust (ver abajo)
└── (sin Media3 ni ExoPlayer, sin OkHttp, sin códecs ajenos)
```

## Motor en Rust (`android-native/motor`)

Licencias leídas del `Cargo.toml` de cada paquete. Los de «macros» solo trabajan al compilar.

| Paquetes | Licencia |
|---|---|
| `mmpt-core` (propio, repo motor-de-audio) | No consta: ese repositorio no tiene archivo de licencia ni campo `license` |
| `ndk`, `ndk-sys`, `jni-sys`, `bitflags`, `cfg-if`, `libc`, `log`, `thiserror`, `serde`, `serde_core`, `serde_json`, `itoa` | MIT o Apache-2.0 |
| `lofty`, `lofty_attr`, `ogg_pager`, `sirocco` (etiquetas); `flate2`, `crc32fast`, `miniz_oxide`, `adler2`, `adler32furious`, `paste`; `dasp_frame`, `dasp_sample`, `smallvec` | MIT o Apache-2.0 |
| `ebur128` (medir el volumen), `data-encoding`, `simd-adler32` | MIT |
| `byteorder` | Unlicense o MIT |
| `zlib-rs` | Zlib |
| `jni`, `cesu8` | MIT/Apache-2.0 |
| `num_enum` | BSD-3-Clause, MIT o Apache-2.0 |
| `memchr` | Unlicense o MIT |
| `combine`, `bytes`, `zmij` | MIT |

Lista completa y cerrada: `motor/tests/sin_codecs_ajenos.rs`.

## Códecs y formatos ajenos

La app no lleva ningún decodificador ni codificador de MP3, AAC, FLAC, Vorbis, Opus, H.264, etc.: los usa del teléfono, por
las API públicas de Android. `python3 android-native/tools/sin_codecs.py <apk>` lo comprueba. Esto describe lo que hay
dentro del APK; no es una opinión legal.

**lofty** y **ebur128** no son códecs: el primero lee y escribe etiquetas y copia el audio tal cual; el segundo mide lo fuerte
que suena el PCM ya decodificado. Desde la 2.1.0 no queda ninguna pieza LGPL dentro del APK (antes, jaudiotagger).

## Compilación

```text
Gradle 8.14.3
├── Android Gradle Plugin 8.13.2
└── Kotlin Gradle Plugin 2.3.21 (+ plugin de Compose 2.3.21) ⚠ ver "Pendiente"
```

## Cambios de la revisión de noviembre (Media3 y Guava ya no están)

| Paquete | Antes | Ahora | Motivo |
|---|---|---|---|
| Guava (llega con Media3) | 33.3.1-android | **33.7.2-android** | GHSA-xxph-c9ww-hj94 / CVE-2026-102554 (alta): al deserializar ciertas colecciones se podía reservar memoria sin límite. Stone no deserializa objetos de Java, pero se corrige igualmente. Se eligió la versión que lo arregla y no la 33.8.0, publicada hace solo dos semanas. |
| `ui-tooling-preview` | 1.x | **eliminada** | No se usaba. |

## Pendiente (para la migración a AGP 9)

| Paquete | Versión | Aviso | Por qué no se cambió ahora |
|---|---|---|---|
| Kotlin Gradle Plugin | 2.3.21 | GHSA-r937-wjx7-w2jp / CVE-2026-53914 (moderada): ejecución de código a través de la caché de compilación (corregido en 2.4.20) | Solo afecta al ordenador que compila, y solo si alguien con acceso a él manipula la caché. **No está en el APK.** Se probó Kotlin 2.4.21: el R8 de AGP 8.13.2 no entiende sus metadatos ("error parsing kotlin metadata"), y eso puede hacer que la app se cierre en el teléfono. Se arregla junto con AGP 9, que trae un R8 compatible. Mientras tanto se compila siempre en un contenedor nuevo, sin caché compartida. |

## Cómo repetir la revisión

```sh
cd android-native && ./gradlew :app:dependencies --configuration releaseRuntimeClasspath
# cada grupo:artefacto:versión → POST https://api.osv.dev/v1/querybatch
```
