# Motor Rust: Stone sin Media3

## Estado actual (1.8.18): solo formatos propios

- **Stone reproduce solo `.mmpt2` (audio) y `.mmpt5` (video)**, con su propio motor (`android-native/motor`). No abre
  ni reproduce MP3, M4A, FLAC, MP4… y no usa decodificadores del teléfono para reproducir.
- **Dependencias:** `mmpt-core` (contenedor MMPT v2, códec de audio GSBI, códec de video propio GSBV, sin dependencias)
  y `convertidor` (el único que lee formatos ajenos), ambos de
  [motor-de-audio](https://github.com/SiriusMagic/motor-de-audio) en el commit `a85ab92` (desde la 1.8.21: codificador GSBI en paralelo). Ya no se usa `motor-audio`
  (`e48a50a`) ni `.mpt4`.
- **Módulos:** `mmpt2.rs` (audio por partes desde disco; también lee el sonido de un `.mmpt5`), `mmpt5.rs` (video GSBV
  por partes, a RGBA; fotograma de vista previa), `video.rs` (Android: un hilo pinta cada cuadro en la superficie
  cuando el sonido llega a su instante, `Engine::clock_us`), `ficha.rs` (editar título, artista, álbum, género,
  portada y letra de un `.mmpt2` sin tocar el audio), `convertir.rs` (trabajo sucio: MP4 → `.mmpt5`; tono WAV),
  `player.rs`, `dsp.rs`, `anc.rs`, `jni.rs`.
- **Convertir video (Ajustes › Convertidor):** el lector MP4 del convertidor saca las muestras; `AMediaCodec` las
  decodifica **una sola vez** a un `AImageReader` (YUV 4:2:0); la imagen se endereza, se reduce a 1280 px de lado
  mayor y se codifica con GSBV (qp 26, cuadro clave cada 2 s). El sonido lo decodifica el convertidor y va como en
  `.mmpt2` (silencio si el video no tenía). Un MP4 sin imagen sale como `.mmpt2`.
- **Kotlin:** `MotorNative` (puente), `MotorLibrary` (abre solo `.mmpt2`/`.mmpt5`), `MotorPlayer`, `MotorVideo`,
  `Mmpt2Converter` (audio y video, con avance y cancelación), `AudioTagEditor` (solo `.mmpt2`, vía `mmpt2Retag`),
  `ArtworkLoader` (portada y fotogramas desde el motor).
- **Límites:** el codificador de video es de un hilo y de calidad fija; el sonido de un video largo se convierte en
  memoria; MKV/WebM no se convierten aún; la ficha de un `.mmpt5` no se reescribe (los cambios se guardan en Stone).

## Historia (antes de 1.8.18)

Lo que sigue describe el camino hasta aquí; parte ya no aplica (`.mpt4`, symphonia en el reproductor, MP4 por
hardware al reproducir).

Objetivo: el núcleo de Stone en Rust (sin recolector de basura), Media3 fuera para siempre y Kotlin solo para pantallas
y un puente fino (JNI). La música se convierte una vez al formato propio del motor (`.mpt4`) en una carpeta de destino
que elige la persona.

## Decisiones

- **Conversión obligatoria.** Tras la bienvenida, Stone pide la carpeta de destino y la calidad, y convierte toda la
  música. Las canciones nuevas o cambiadas se convierten solas al abrir la app (`MotorSync`). Los originales nunca se
  tocan ni se borran.
- **Códec: MPT4.5** de [Motor-de-audio](https://github.com/SiriusMagic/Motor-de-audio), rama `ccr-decfb053-8qadv1`,
  fijado al commit `e48a50a`. Es el último con el códec completo y probado (Cine sin pérdida verificado bit a bit).
  Los commits siguientes empiezan **MMPT2**, que aún no sirve: `BalancedEncoder`/`EcoEncoder` solo escriben una
  cabecera, `HiFiDecoder` devuelve ceros y `hifi_codec.rs` pierde datos con saltos de más de 15 bits. Subir de commit
  solo cuando MMPT2 tenga pruebas de ida y vuelta.
- **Leer los originales en Rust** con `symphonia` (MP3, AAC/M4A, FLAC, OGG Vorbis, WAV), sin MediaCodec ni Media3.
- **Video** también en el motor propio: Rust demultiplexa y entrega a los decodificadores de hardware del teléfono
  (NDK `AMediaCodec` + `ANativeWindow`). Un decodificador H.264/HEVC en Rust puro no es viable en un teléfono.

## Calidades (3 min de MP3 320 kbps, 7 MB)

| Calidad | Qué es | Tamaño | Convertir (PC) |
|---|---|---|---|
| Cine | Sin pérdida respecto a lo decodificado | 20 MB | 1,1 s |
| Equilibrada | Con pérdida suave (error < 64/32768) | 12 MB | 1,1 s |
| Eco | Mono | 6 MB | 0,5 s |

Cine ocupa más que el MP3 de origen: es el precio de no perder nada más. En el teléfono, unas 3–5 veces más lento.

**Primero Cine, luego comprimir.** La primera conversión siempre guarda en Cine (la máxima calidad: lo mismo que tenía
el original). Si la persona eligió Equilibrada o Eco, el motor recomprime después cada `.mpt4` (`convert::recompress`,
bloque a bloque; `Catalog::compressible` / `recompressed`). Bajar la calidad en Ajustes comprime lo ya convertido;
subirla solo afecta a lo nuevo (lo perdido no vuelve). Mientras tanto la carpeta ocupa lo de Cine. Cuando MMPT2 esté
listo, ese será el formato de máxima calidad.

## Fases

1. **Hecho — Núcleo y conversión.** `android-native/motor/` (Rust): `source` (leer), `convert` (escribir y leer
   `.mpt4` con saltos de ~93 ms), `catalog` (índice `stone-biblioteca.json` en la carpeta de destino) y `jni`.
   Kotlin: `motor/MotorNative`, `data/library/convert/` (conversor, carpeta SAF, servicio en primer plano),
   `feature/motor/` (pantalla de carga, elegir carpeta, Ajustes › Carpeta de destino). MCP: `library_motor_status`,
   `library_motor_convert`, `library_motor_pause`. Media3 sigue reproduciendo mientras tanto.
2. **Hecho — Reproductor en Rust.** Hecho: `motor/src/player.rs` (búfer de 2 s, hilo decodificador, siguiente
   canción sin pausa si tiene el mismo formato, fundidos de 256 muestras), `dsp.rs` (ecualizador de 10 bandas y
   refuerzo de volumen con limitador suave) y `output.rs` (AAudio, se reabre si cambia el formato o el dispositivo).
   Kotlin: `playback/engine/StonePlayer` (la API propia: cola, estado, órdenes y avisos), `playback/motor/` —
   `MotorPlayer` (la implementa sobre el motor; es el único reproductor), `MotorFocus` (foco de audio, auriculares
   desconectados, wake lock) y `MotorEffects` (ecualizador y refuerzo). `MotorLibrary` abre el `.mpt4` convertido
   o, si aún no existe, el original. `playback/session/StoneMediaSession` es la sesión de Android
   (`android.media.session`: Bluetooth, auriculares, pantalla de bloqueo, coche) y la notificación `MediaStyle`.
   La interfaz se une al servicio en el mismo proceso y usa el reproductor directamente.
   El crossfade lo hace `TrackTransitions` con el volumen del motor. Falta en Rust: velocidad de reproducción.
3. **Hecho (MP4) — Video en el motor.** Hecho (paso 1, MP4 y familia: MP4, MOV, M4V, 3GP):
   - `motor/src/mp4.rs`: lector MP4 propio, sin dependencias (pistas, tabla de muestras, listas de edición, giro de
     `tkhd`, `avcC`/`hvcC`/`esds`, paso a Annex-B). Probado contra `ffprobe` con videos de `motor/tests/data`.
     Códecs: H.264, H.265, VP9, AV1, MPEG-4 parte 2 y H.263 (lo que el teléfono sepa decodificar).
   - `motor/src/video.rs`: un hilo por video; AMediaCodec decodifica y pinta directo en la superficie
     (`ANativeWindow`, con `rotation-degrees`). Cada fotograma se muestra cuando el sonido que se oye llega a su
     instante (`Engine::clock_us`, sin cerrojos), y el retraso real de la salida se mide con las marcas de tiempo
     de AAudio (`Output::measure_latency`, importante con Bluetooth). Los atrasados se descartan.
   - El sonido del video lo lee symphonia (AAC); sin pista de sonido, el reloj es silencio (`Silence`).
   - Kotlin: `StoneVideoView` (una `SurfaceView` que se ajusta al tamaño: entero, recortado o estirado) le da la
     superficie a `MotorPlayer`, que informa el tamaño. Si un video no se puede (MKV, WebM, AVI, MP4 fragmentado,
     códec sin decodificador, sonido AC3/Opus…), el reproductor dice por qué en vez de sonar.
   **Media3 ya no existe en Stone** (1.8.8: `media3-*` fuera de Gradle, sin ExoPlayer, sin sesión de Media3).
   Falta: MKV/WebM (EBML en Rust), velocidad, subtítulos y elegir pista.
   Sin herramienta MCP nueva: es el mismo «reproducir» de siempre (las herramientas de reproducción ya lo cubren).
4. **Lo demás a Rust.** Búsqueda, etiquetas, letras y base de datos de la biblioteca.
5. **En curso — Cancelación de ruido propia (`motor/src/anc.rs`).** Filtro FxLMS normalizado con estimación de la
   trayectoria secundaria. Probado en simulación (9 pruebas): cancela ruido de motor de baja frecuencia (tonos) y ruido
   blanco cuando el antirruido llega a tiempo; no cancela ruido blanco si el altavoz tiene más retardo que el camino del
   ruido (límite físico, medido). **Sin conectar aún a la app ni a los audífonos:** el destino es audífonos cableados con
   micrófono de referencia y de error, y el interruptor de ANC independiente del modo (no forma parte de Deportes).

## Compilar

`./gradlew` compila el `.so` solo (`buildMotor`, antes de cada APK) y corre `cargo test` con las pruebas de la app
(`testMotor`). Hace falta una vez:

```bash
rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android
cargo install cargo-ndk
```

## Pendiente fuera de Stone

- No implementado: el mapa de herramientas (`laucher-mcp`) ya no existe. Elegir la carpeta de destino no tiene herramienta a
  propósito: necesita el selector de Android y el permiso de la persona.
- Intención en Arka propuesta, NO implementada en `gateway-hub-mcp`: «¿cuánto falta para convertir mi música?» → `library_motor_status`.
- «Cargar música de la carpeta» (1.8.9): Rust arma la lista desde el índice (`Catalog::library`, JNI `catalogLibrary`);
  Kotlin solo resuelve las direcciones SAF (`MotorSongs`). MCP: `library_motor_load`. Intención en Arka propuesta:
  «carga mi música convertida» → `library_motor_load` (pendiente en `gateway-hub-mcp`).
