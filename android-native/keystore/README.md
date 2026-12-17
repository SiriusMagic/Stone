# Debug Keystore para Stone

## 📋 Información

- **Ubicación:** `keystore/debug.keystore`
- **Configuración:** `keystore/keystore.properties`
- **Válido hasta:** 2053 (10,000 días desde creación)
- **Alias:** `debug-key`
- **Propósito:** Desarrollo, testing y pruebas de penetración ética

## 🔐 Credenciales

```
Keystore Password: android
Key Password: android
Key Alias: debug-key
```

## ✅ Por qué está en Git

Este keystore es **centralizado** para que:
- ✅ Todos los APKs tengan la MISMA firma
- ✅ Los testers no tengan conflictos de instalación
- ✅ Puedas generar APKs desde cualquier máquina
- ✅ No pierdas la clave como pasó antes

## 🚀 Uso

### Opción 1: Build automático (RECOMENDADO)

```bash
cd android-native
./gradlew assembleDebug      # APK de debug
./gradlew assembleRelease    # APK de release (también firmado)
./gradlew assemblePreview    # APK de preview
```

Los APKs saldrán automáticamente **firmados con la misma firma**.

### Opción 2: Firmar manualmente

Si ya tienes un APK sin firmar:

```bash
cd android-native
jarsigner -verbose -sigalg SHA256withRSA -digestalg SHA-256 \
  -keystore keystore/debug.keystore \
  -storepass android -keypass android \
  app-release-unsigned.apk debug-key

# Alinear (opcional pero recomendado)
zipalign -v 4 app-release-unsigned.apk app-release.apk
```

## 📱 Para testers

Si necesitas instalar múltiples versiones:

```bash
# Desinstalar versión anterior (mismo APK, misma firma)
adb uninstall com.zirakusa.stone.kotlin.preview

# Instalar nueva versión
adb install app-release.apk
```

**Nota:** Con la misma firma, puedes actualizar sobre la misma app sin conflictos.

## ⚠️ Seguridad

- **NO** uses este keystore en producción
- **NO** compartas públicamente este keystore
- El keystore está en un **repo privado** para seguridad
- Si se expone, regenera uno nuevo en `keystore/`

## 🔄 Si pierdes la clave nuevamente

```bash
# Regenerar nuevo keystore
cd android-native
rm keystore/debug.keystore
keytool -genkey -v -keystore keystore/debug.keystore \
  -keyalg RSA -keysize 2048 -validity 10000 \
  -alias debug-key -storepass android -keypass android \
  -dname "CN=Stone Debug, OU=Testing, O=SiriusMagic, L=Testing, S=Testing, C=EC"

# Commit y push
git add keystore/
git commit -m "Regenerate debug keystore"
git push
```

## 📞 Problemas comunes

### Error: "keystore or password is incorrect"
- Verifica que `keystore.properties` tenga las contraseñas correctas
- Contraseña: `android` (minúsculas)

### APK no instala: "signatures do not match"
- Significa que tiene otra firma
- Desinstala la versión anterior: `adb uninstall com.zirakusa.stone.kotlin.preview`
- Instala la nueva: `adb install app-release.apk`

### Conflicto de instalación en la tienda
- Todos los APKs de la tienda deben estar firmados con EL MISMO keystore
- Si tienes APKs con firmas diferentes, debes regenerarlos todos

---

**Última actualización:** 2026-12-17  
**Responsable:** Sistema de Compilación Stone
