#!/bin/bash
# Script para compilar APKs firmados de Stone
# Uso: ./build-signed-apk.sh [debug|release|preview|all]

set -e

BUILD_TYPE="${1:-release}"
GRADLE_WRAPPER="./gradlew"

echo "🔨 Stone - Builder de APKs Firmados"
echo "=================================="

# Verificar que el keystore existe
if [ ! -f "keystore/debug.keystore" ]; then
    echo "❌ Error: keystore/debug.keystore no encontrado"
    echo "   Ejecuta: keytool -genkey -v -keystore keystore/debug.keystore ..."
    exit 1
fi

echo "✅ Keystore encontrado: keystore/debug.keystore"
echo ""

# Limpiar builds anteriores
echo "🧹 Limpiando builds anteriores..."
$GRADLE_WRAPPER clean --quiet

# Función para compilar
build_apk() {
    local type=$1
    local task=""

    case $type in
        debug)
            task="assembleDebug"
            echo "📦 Compilando DEBUG..."
            ;;
        release)
            task="assembleRelease"
            echo "📦 Compilando RELEASE..."
            ;;
        preview)
            task="assemblePreview"
            echo "📦 Compilando PREVIEW..."
            ;;
        *)
            echo "❌ Tipo desconocido: $type"
            echo "   Uso: $0 [debug|release|preview|all]"
            exit 1
            ;;
    esac

    if $GRADLE_WRAPPER $task; then
        local apk_path=$(find app/build/outputs/apk -name "*.apk" -type f | head -1)
        if [ -n "$apk_path" ]; then
            echo "✅ APK generado: $apk_path"
            echo "   Tamaño: $(du -h "$apk_path" | cut -f1)"
            echo ""
        fi
    else
        echo "❌ Error compilando $type"
        exit 1
    fi
}

# Compilar según opción
case $BUILD_TYPE in
    all)
        build_apk "debug"
        build_apk "release"
        build_apk "preview"
        ;;
    debug|release|preview)
        build_apk "$BUILD_TYPE"
        ;;
    *)
        echo "❌ Uso: $0 [debug|release|preview|all]"
        exit 1
        ;;
esac

echo "✨ ¡Compilación completada!"
echo ""
echo "📱 Para instalar en tu dispositivo:"
echo "   adb uninstall com.zirakusa.stone.kotlin.preview"
echo "   adb install app/build/outputs/apk/release/app-release.apk"
