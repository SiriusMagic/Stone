# Arquitectura de Stone

Stone es una app de música y video para Android (Kotlin). Sus herramientas MCP solo llegan a **Arka (Gateway
Hub)** por **IPC nativo de Android firmado**: sin servidor, puerto, relay, enlace
público ni tokens. Está organizada como un **monorepo modular**: cada parte vive en
su carpeta, no se mezclan entre sí y comparten la lógica común.

Detalle de cada carpeta de la app: [`android-native/ARQUITECTURA.md`](android-native/ARQUITECTURA.md).
Mapa archivo por archivo: [`android-native/MAP.md`](android-native/MAP.md).

```text
Stone/
├── ARQUITECTURA.md                 # Este árbol
├── README.md · CHANGELOG.md
├── docs/                           # Documentación, planes y migración a Kotlin
├── enjambre/                       # 🐟 Stone Enjambre: otra app, con su propio Gradle, motor y CLAUDE.md (no comparte
│                                   #    código con Stone)
│
└── android-native/                 # App Android
    ├── motor/                      # 🦀 Núcleo Rust: decodifica .mmpt2/.mmpt5, pide a Android lo demás, ecualiza y
    │                               #    convierte (docs/MOTOR-RUST.md). Gradle lo compila a libstone_motor.so
    ├── core/                       # 🧠 Lógica pura compartida, sin Android (letras, Song, diseño, HubSession)
    │
    └── app/src/
        ├── main/java/…/nativeapp/
        │   ├── MainActivity.kt
        │   ├── motor/              # Puente fino con el núcleo Rust (MotorNative, JNI)
        │   │
        │   ├── playback/           # 🎵 Motor de audio (lo usan la interfaz y el MCP)
        │   │   ├── StonePlaybackService.kt · StoneWidgetProvider.kt
        │   │   ├── control/        # Cola, transiciones, modo Eco
        │   │   ├── together/       # «Escuchar juntos»: conexión (Nearby), copias, cola del grupo y reproductores
        │   │   ├── audio/          # Volumen, ecualizador, género
        │   │   └── diagnostics/
        │   │
        │   ├── data/               # 💾 Datos (lo usan la interfaz y el MCP)
        │   │   ├── persistence/    # Base de datos, ajustes
        │   │   └── library/
        │   │       ├── scan/       # Encontrar canciones y videos
        │   │       ├── user/       # Playlists, favoritos, papelera
        │   │       ├── tags/       # Etiquetas: .mmpt2 (motor), MP3/M4A/FLAC/OGG/Opus/AAC/WAV (motor, con lofty)
        │   │       ├── lyrics/     # Letras (archivo, LRCLIB, índice)
        │   │       ├── artwork/    # Portadas
        │   │       ├── convert/    # Conversión opcional: conversor, carpeta de destino (SAF), servicio
        │   │       ├── web/        # Ritmo de peticiones a internet
        │   │       └── notifications/
        │   │
        │   ├── automation/         # 🤖 Herramientas MCP, aisladas del resto
        │   │   ├── ipc/            # Canal de Arka: HubIpc (interruptor, firma, historial; copia de familia › hub),
        │   │   │                   # StoneMcp (JSON-RPC) y HubLinkProvider (content://<id>.hublink)
        │   │   ├── actions/        # Tools que ve la IA (library_search, playlist_create…)
        │   │   ├── auth/           # Permisos (lectura / escritura / total) y AuthContext por llamada
        │   │   └── activity/       # Registro de llamadas (stone_activity)
        │   │
        │   ├── feature/            # 🧩 Funciones visibles, una carpeta cada una
        │   │   ├── library/        # Biblioteca (components/, video/)
        │   │   ├── player/         # Reproductor (lyrics/, sheets/, tags/, video/)
        │   │   ├── together/       # Hoja de «Escuchar juntos» y su franja
        │   │   ├── motor/          # Carpeta de destino, calidad y la pantalla de carga de la conversión
        │   │   ├── settings/       # Ajustes (look/, feedback/, HubIpcSettings: Conexión IPC con Gateway Hub)
        │   │   └── onboarding/
        │   │
        │   └── ui/                 # 🎨 Armazón visual compartido (theme/, components/, system/)
        │
        ├── main/res/               # Textos, iconos, imágenes, network_security_config (solo HTTPS)
        └── test/                   # Pruebas de la app y del MCP (seguridad incluida)
```

## Cómo encajan las piezas

```text
Arka ──IPC firmado (HMAC)──▶ automation/ipc ──▶ automation/actions
                                                        ▲
Interfaz (feature/, ui/) ───────────────────────────────┘
            │                                                          │
            └──────────────▶ playback/  ·  data/  ·  core/ ◀───────────┘
```

- **`playback/`, `data/` y `core/` alimentan a los dos mundos.** La interfaz y las tools del MCP
  usan el mismo código para reproducir, buscar o editar, así que nada se escribe dos veces.
- **`automation/` está aislado.** La interfaz solo conoce `HubIpc` (el interruptor y el historial).
- **Lo nuevo va en `feature/<nombre>/`.** Por ejemplo, un identificador de canciones tendría su
  carpeta propia; si su lógica la necesita también el MCP, esa lógica va en `data/` o `playback/`.
- **Las dependencias van en una sola dirección:** `feature` → `playback` / `data` / `automation` → `core`.

## Formatos: quién decodifica qué

```text
.mmpt2 / .mmpt5 ──▶ motor Rust (mmpt-core, propio) ─────────────┐
                                                                ├─▶ PCM ─▶ player.rs + dsp.rs ─▶ AAudio
MP3, M4A, FLAC, OGG, Opus, WAV, MP4, MKV… ──▶ Android           │         (ecualizador, volumen, cola sin cortes,
   (AMediaExtractor + AMediaCodec, desde el mismo motor) ───────┘          fundidos: iguales para todos)
```

- **Ningún códec ajeno dentro de la app.** Lo vigilan `motor/tests/sin_codecs_ajenos.rs` (lista cerrada de crates) y
  `tools/sin_codecs.py` (mira el APK ya hecho).
- **Una canción y su conversión se ven una sola vez** (`core/ConvertedTwins`): se ve la `.mmpt2`; ante la duda, las dos.

## Escuchar juntos

```text
Anfitrión: MotorPlayer ─ qué suena y cuándo ─▶ motor/src/juntos/grupo.rs ─▶ TogetherAir (Nearby, cifrado) ─▶ invitados
Invitado:  TogetherAir ─▶ grupo.rs ─▶ seguidor.rs ─▶ AAudio, pegado a la hora del anfitrión
```

- **Las reglas y la hora común viven en Rust** (`motor/src/juntos/`), y se prueban con teléfonos simulados
  (`motor/tests/juntos.rs`). Kotlin solo conecta, copia archivos y dibuja.
- **Cada canción viaja entera y se comprueba** (tamaño y huella) antes de sonar; la copia vive en la caché y se borra al salir.
- **Un invitado no manda:** puede ofrecer canciones si el anfitrión lo permite, y nadie entra sin comparar el código.
- Con «Escuchar juntos» la velocidad queda en 1×. Los videos no se comparten.

## Seguridad del canal

- **Sin puertos ni enlace público:** nada escucha en la red; solo Arka llega, por `content://<id>.hublink`.
- **Cerraduras, todas necesarias:** permiso de firma `com.zirakusa.gatewayhub.permission.LINK`; quien llama es el
  paquete oficial de Arka con la misma firma; el interruptor de Ajustes (apagado de fábrica); y, desde que Arka abre
  sesión, cada petición y respuesta firmadas (HMAC-SHA256, clave por sesión solo en memoria, ventana de 60 s, sin
  nonces repetidos).
- **Historial** (`HubLog`): cuándo, quién, resultado, herramienta y ms; nunca argumentos ni respuestas.
- **Archivos ignorados por Git:** `.env`, `local.properties`, `*.keystore` y `*.jks`.
