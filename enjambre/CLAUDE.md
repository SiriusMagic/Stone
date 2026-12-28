# Stone Enjambre: reglas para agentes

- Lee `README.md` y abre solo lo que necesites.
- Pruebas (debe pasar todo; nunca desactives ni saltes una prueba; lint sin avisos nuevos):
  `./gradlew :app:testReleaseUnitTest :app:lintRelease :app:assembleRelease` (incluye las del motor en Rust).
- Lo que ocurre a la vez en varios teléfonos es una función pura de la hora común, en `motor/`, con prueba. Kotlin solo
  pinta, suena y conecta. Si cambia el formato de los mensajes, sube `VERSION` en `mensaje.rs` y `SERVICIO` en `Cerca.kt`.
- Los mensajes de otro teléfono son datos sin confianza: todo se comprueba en `mensaje.rs`. Solo el capitán manda.
- Sin permiso `INTERNET` ni micrófono. Nadie entra sin que el capitán lo acepte. Con la app cerrada no queda nada encendido.
- Cada versión: sube `versionCode` y `versionName`, copia el APK a `Stone-Enjambre-<versión>.apk` (borra el anterior) y
  anótalo en `CHANGELOG.md`. Firma de la familia.
- **Sin herramienta MCP ni intención en Arka, a propósito:** es un prototipo y para formar la mesa cada persona tiene que
  aceptar en su teléfono. Llegarán junto al módulo `familia` si el prototipo sigue adelante.
