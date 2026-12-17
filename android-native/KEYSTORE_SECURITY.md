# 🔐 Política de Seguridad del Keystore

## 📋 Resumen

Este documento explica cómo se maneja de forma segura el keystore de debug de Stone en un repositorio privado.

## ✅ Medidas de Seguridad

### 1. Repositorio Privado
- El keystore está en un **repo privado** de GitHub
- Solo miembros autorizados tienen acceso
- No es accesible públicamente

### 2. Propósito: Solo Desarrollo
- ✅ Desarrollo local
- ✅ Testing interno
- ✅ Pruebas de penetración ética
- ✅ QA y testing
- ❌ **NO para producción**

### 3. Credenciales Públicas (Por Diseño)
```
Keystore Password: android
Key Password: android
Key Alias: debug-key
```

**Por qué son públicas:**
- Es un keystore de DEBUG, no de producción
- Las contraseñas están documentadas en el README
- Si alguien obtiene acceso al repo, el keystore ya está comprometido
- Facilita que otros desarrolladores lo usen

### 4. Versionado en Git
```
keystore/
├── debug.keystore          ← La clave privada (IMPORTANTE: en repo privado)
├── keystore.properties     ← Configuración (público: solo contraseñas conocidas)
└── README.md              ← Documentación
```

## 🚨 Si el Keystore se Expone

**Escenario:** Alguien obtiene acceso al repo privado o copia el keystore

### Riesgos
- Podrían firmar APKs con esta firma
- Podrían hacer APKs maliciosos que se instalan como si fueran de Stone
- En producción: esto sería catastrófico
- En testing: bajo riesgo porque es solo para desarrollo

### Mitigación
1. **Regenerar inmediatamente** (ver más abajo)
2. **Comunicar** a todos los testers
3. **Recompilar todos** los APKs
4. **Redistribuir** a la tienda

## 🔄 Regenerar el Keystore

Si necesitas regenerar (porque se expuso o por otra razón):

```bash
cd android-native

# Paso 1: Eliminar el viejo
rm keystore/debug.keystore

# Paso 2: Generar uno nuevo
keytool -genkey -v -keystore keystore/debug.keystore \
  -keyalg RSA -keysize 2048 -validity 10000 \
  -alias debug-key -storepass android -keypass android \
  -dname "CN=Stone Debug, OU=Testing, O=SiriusMagic, L=Testing, S=Testing, C=EC"

# Paso 3: Commit y push
git add keystore/debug.keystore
git commit -m "Regenerate debug keystore"
git push -u origin claude/sleepy-feynman-9irg53

# Paso 4: Recompilar todos los APKs
./gradlew clean
./build-signed-apk.sh all

# Paso 5: Actualizar la tienda (todos los 18 APKs)
# ... copiar nuevos APKs a tienda-de-app/apks/
```

## 📊 Control de Acceso

### Quién tiene acceso
- ✅ Desarrolladores autorizados de SiriusMagic
- ✅ Testers del proyecto
- ✅ CI/CD (si está configurado)

### Quién NO tiene acceso
- ❌ Público general
- ❌ Colaboradores no autorizados
- ❌ Forks públicos

## 🛡️ Buenas Prácticas

### ✅ HACER
```bash
# Compilar desde Stone
cd Stone/android-native
./gradlew assembleRelease

# Usar los APKs compilados
cp app/build/outputs/apk/release/app-release.apk tienda-de-app/apks/

# Mantener el keystore en git privado
git add keystore/
git commit -m "Keystore centralizado"
```

### ❌ NO HACER
```bash
# No compartas el keystore públicamente
git push origin keystore/  # En repo PÚBLICO

# No uses el mismo keystore para múltiples apps
# (excepto diferentes versiones del mismo app)

# No ignores el keystore en .gitignore
# (queremos que esté en control de versiones)

# No dejes el keystore en /tmp o Downloads
# (úsalo desde el repo)
```

## 🔍 Verificación

Para verificar qué keystore está en uso:

```bash
cd android-native

# Ver la firma del APK
jarsigner -verify -verbose app/build/outputs/apk/release/app-release.apk

# Ver detalles del keystore
keytool -list -v -keystore keystore/debug.keystore -storepass android
```

## 📝 Cambios Realizados (2026-12-17)

1. ✅ Creado `keystore/debug.keystore` centralizado
2. ✅ Configurado `app/build.gradle.kts` para usarlo
3. ✅ Documentado en `keystore/README.md`
4. ✅ Script `build-signed-apk.sh` para facilitar compilaciones
5. ✅ Guía para la tienda en `tienda-de-app/GUIA_KEYSTORE.md`

## 🎯 Próximos Pasos

1. Compilar todos los 18 APKs de la tienda con este keystore
2. Verificar que instalan sin conflictos
3. Comunicar a testers la nueva forma de compilar
4. Archivar el README antiguo (si existe)

---

**Responsable:** Sistema de Compilación Stone  
**Última revisión:** 2026-12-17  
**Versión:** 1.0
