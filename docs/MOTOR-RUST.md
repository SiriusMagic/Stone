# Motor Rust: Stone sin Media3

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

## Fases

1. **Hecho — Núcleo y conversión.** `android-native/motor/` (Rust): `source` (leer), `convert` (escribir y leer
   `.mpt4` con saltos de ~93 ms), `catalog` (índice `stone-biblioteca.json` en la carpeta de destino) y `jni`.
   Kotlin: `motor/MotorNative`, `data/library/convert/` (conversor, carpeta SAF, servicio en primer plano),
   `feature/motor/` (pantalla de carga, elegir carpeta, Ajustes › Carpeta de destino). MCP: `library_motor_status`,
   `library_motor_convert`, `library_motor_pause`. Media3 sigue reproduciendo mientras tanto.
2. **Reproductor en Rust.** Salida con AAudio (NDK) desde Rust; cola, transiciones, crossfade, ecualizador, modo Eco y
   volumen en Rust. Sesión de medios con `android.media.session` (notificación, pantalla de bloqueo, Bluetooth,
   widget). La biblioteca lee del índice del motor. **Aquí se quita Media3 del audio.**
3. **Video en el motor.** Demultiplexar MP4/MKV en Rust, decodificar con `AMediaCodec`, pintar en `ANativeWindow`,
   sincronizar con el reloj de audio de la fase 2. **Aquí desaparece Media3 del todo** (`media3-*` fuera de Gradle).
4. **Lo demás a Rust.** Búsqueda, etiquetas, letras y base de datos de la biblioteca.

## Compilar

`./gradlew` compila el `.so` solo (`buildMotor`, antes de cada APK) y corre `cargo test` con las pruebas de la app
(`testMotor`). Hace falta una vez:

```bash
rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android
cargo install cargo-ndk
```

## Pendiente fuera de Stone

- Anotar las tres herramientas en `Laucher-mcp/MCP-MAPA.md`. Elegir la carpeta de destino no tiene herramienta a
  propósito: necesita el selector de Android y el permiso de la persona.
- Intención en Arka (`gateway-hub-mcp`): «¿cuánto falta para convertir mi música?» → `library_motor_status`.
