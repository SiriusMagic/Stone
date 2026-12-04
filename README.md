# Stone

Reproductor de música y video para Android (Kotlin + Jetpack Compose + Media3). Sus herramientas MCP llegan a Arka
(Gateway Hub) solo por IPC nativo firmado: sin servidor, relay ni tokens.

- **`android-native/`**: la app. [Guía de compilación](android-native/README.md).
- **`relay/`**: relay de Cloudflare que aún usan otras apps de la familia (Stone ya no); se borra al migrar la última.
- **`docs/`**: guía del MCP y planes vigentes.
- APK: `android-native/Stone-<versión>-optimized.apk`.

La versión web antigua (Expo/React Native y servidor de descargas) ya no está aquí. Si hace falta verla:
`git checkout a115471` (respaldo completo) o el commit `4f880a7` (último con sus notas).
