# Motor Rust: Stone sin Media3

## Estado actual (2.0.0): formatos propios con código propio, lo demás con Android

- **`.mmpt2` (audio) y `.mmpt5` (video)** los decodifica el motor (`android-native/motor`). **Todo lo demás** (MP3,
  M4A/AAC, FLAC, OGG, Opus, WAV; MP4, M4V, MKV, WebM, MOV, 3GP) lo decodifica Android: el motor llama a
  `AMediaExtractor` y `AMediaCodec` (NDK) y el sonido entra por el mismo camino que el propio. Qué formatos suenan
  depende, por tanto, de cada teléfono; si falta el decodificador, Stone lo dice y pasa a la siguiente.
- **Sin códecs ajenos en la app:** fuera `convertidor` y `symphonia`. Queda `mmpt-core` (contenedor MMPT v2, audio
  GSBI, video GSBV, sin dependencias), de [motor-de-audio](https://github.com/SiriusMagic/motor-de-audio) en el commit
  `a85ab92`. Lo comprueban `motor/tests/sin_codecs_ajenos.rs` y `tools/sin_codecs.py`.
- **Módulos propios:** `mmpt2.rs`, `mmpt5.rs`, `video.rs`, `ficha.rs`, `escritor.rs` (escribir `.mmpt2`),
  `escritor_video.rs` (`.mmpt5`), `convertir.rs`, `player.rs`, `dsp.rs`, `anc.rs` (sin conectar a la app), `jni.rs`.
- **Módulos para lo de Android:** `tramo.rs` (un archivo desde un descriptor, con desplazamiento y largo), `extractor.rs`
  (pistas y muestras), `ajeno.rs` (sonido: decodificar, convertir 16/24/32 bits y float a lo que usa el motor, bajar a
  estéreo, descartar el retardo inicial, saltar a un instante), `sonido.rs` (elige lector por la marca «MMPT» del
  archivo, no por su nombre), `video_ajeno.rs` (imagen directa a la superficie, al compás del sonido), `mp4meta.rs` y
  `etiquetas.rs` (título, portada y letra; solo texto e imagen).
- **Todo lo del motor vale para todos los formatos:** ecualizador, volumen y refuerzo, velocidad, cola sin cortes,
  fundidos, temporizador, notificación, widgets y sesión.
- **Convertidor (opcional):** lee los originales con Android y escribe `.mmpt2`/`.mmpt5` con código propio. Un video sin
  imagen sale como `.mmpt2`. Los originales no se tocan.
- **Límites:** el motor trabaja a 16 bits (un original de 24 bits se baja); la exactitud al saltar en un MP3 de caudal
  variable depende de Android; el sonido de un video largo se convierte en memoria; el codificador de video es de un hilo
  y calidad fija; la ficha de un video no se reescribe (los cambios se guardan en Stone); sin subtítulos ni elegir pista.
- **Qué se prueba sin teléfono:** en el ordenador no hay `AMediaCodec`. Las pruebas de Rust cubren los formatos propios, el
  reproductor, la conversión de muestras, las etiquetas de archivos reales pequeños y los descriptores con desplazamiento;
  la decodificación por Android, la sincronía del video y el retardo real solo se comprueban en un teléfono.

## Historia (antes de 2.0.0)

De la 1.8.18 a la 1.9.1 Stone solo reproducía `.mmpt2` y `.mmpt5` y había que convertir lo demás. Lo que sigue describe
el camino anterior; parte ya no aplica (`.mpt4`, symphonia, conversión obligatoria).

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
