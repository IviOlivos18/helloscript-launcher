#!/bin/bash
# Crea la app para teléfono en dist/vVERSIÓN. Necesita JDK 17, Gradle 8.11.1 y el SDK 35 de Android (ANDROID_HOME).
# Se firma con la clave de este equipo: si cambia, los teléfonos no aceptan la actualización.
set -euo pipefail
cd "$(dirname "$0")"; v=$(sed -n 's/^version = "\(.*\)"/\1/p' ../Cargo.toml | head -1); grep -q "versionName '$v'" build.gradle || { echo "build.gradle no dice $v"; exit 1; }
${GRADLE:-gradle} -q testDebugUnitTest assembleRelease; mkdir -p "../dist/v$v"; cp build/outputs/apk/release/*-release.apk "../dist/v$v/helloscript-Android-$v.apk"; ls -l "../dist/v$v/helloscript-Android-$v.apk"
