# Publicar Stone en F-Droid

Paquete `com.zirakusa.stone.kotlin.preview` · versión 1.8.15 (88).

## Qué ya está listo
- `fastlane/metadata/android/es-ES/` y `en-US/`: nombre, descripción corta y larga, novedades de la versión
  `88` e icono de 512 px. F-Droid los lee solo desde el repo.
- `tools/fdroid_capturas.sh`: corre las pruebas de pantallas (Roborazzi, sin emulador) y copia las capturas reales a
  `fastlane/metadata/android/en-US/images/phoneScreenshots/`. Store muestra esas mismas capturas.
- `fdroid/com.zirakusa.stone.kotlin.preview.yml`: borrador de la receta para fdroiddata.
- Dependencias: todas libres (AndroidX, Kotlin y las del propio repo). Sin Google Play Services, Firebase ni rastreadores.

## Qué falta antes de enviar
- **Licencia:** ✅ Apache-2.0 (archivo `LICENSE`).
- **Capturas:** correr `tools/fdroid_capturas.sh` donde haya SDK de Android y subir los PNG.
- **Etiqueta de versión:** F-Droid compila desde una etiqueta (`v1.8.15`) y busca las nuevas solas.
- **APK dentro del repo:** el escáner de F-Droid lo marca; la receta lo borra antes de compilar (`rm:`).
- **Firma:** F-Droid firma con su propia clave. Quien instale desde F-Droid no podrá actualizar desde Store (Store
  exige la firma de la familia) y al revés. Para que sean la misma app habría que usar compilaciones reproducibles
  con una clave de publicación propia (no la de depuración).
- El motor Rust baja `Motor-de-audio` por git (rev fija). Su `Cargo.toml` dice MIT pero ese repo no tiene archivo `LICENSE`: conviene añadirlo allí también.
- Hay que construir con Rust y cargo-ndk (la receta lo trae).

## Antifunciones (avisos que F-Droid mostrará)
- **NonFreeNet:** iTunes Search API (etiquetas y portadas) y webs de letras (Google, Genius, Musixmatch, Letras.com), solo si la persona lo pide.

## Enviar (paso tuyo)
Abrir un merge request en https://gitlab.com/fdroid/fdroiddata con `fdroid/com.zirakusa.stone.kotlin.preview.yml` como
`metadata/com.zirakusa.stone.kotlin.preview.yml`, o pedirlo en https://gitlab.com/fdroid/rfp/-/issues. Nada se ha enviado todavía.
