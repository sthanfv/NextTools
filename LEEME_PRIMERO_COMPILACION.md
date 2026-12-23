# LÉEME PRIMERO — Mapa Rápido para Compilar y Generar el APK de NextTools

Este documento corto te indica **qué instructivos debes leer y en qué orden** al descargar o abrir el proyecto para que toda la compilación, las pruebas y la generación del **APK** salgan bien a la primera.

---

## 1. Qué documentos leer (en este orden exacto)

0. **[`ENTREGA_COLABORADOR_V3_1_10.md`](ENTREGA_COLABORADOR_V3_1_10.md)** — **Guía exprés de la entrega actual (`v3.1.10` / Compilación `50`).**
   - Resume exactamente qué cambió en este parche de seguridad/QA, qué pruebas ya pasaron, los comandos listos para compilar/firmar en PC (edición Completa y Google Play estricta) y el checklist QA en teléfono físico.
1. **[`VERIFICATION_AND_APK_QA_GUIDE.md`](VERIFICATION_AND_APK_QA_GUIDE.md)** — **Instructivo principal paso a paso.**
   - Explica cómo preparar tu equipo (o compilar en la nube sin instalar Android Studio), qué pruebas dirigidas correr primero, cómo ejecutar la puerta completa de calidad, cómo firmar/verificar el APK y el checklist QA para probarlo en un teléfono real.
2. **[`BUILD_AND_OPTIMIZATION_STANDARDS.md`](BUILD_AND_OPTIMIZATION_STANDARDS.md)** — **Requisitos exactos de compilación, firma y optimizaciones.**
   - Detalla las versiones obligatorias (**JDK 21**, **Android SDK 37**, **NDK + CMake** para Swappy 120 FPS), cómo configurar `keystore.properties` fuera de Git, la diferencia entre la edición estándar (Play Store) y Power Root (`-PenablePowerRoot=true`), y el presupuesto de tamaño R8 (`< 3.5 MB`).
3. **[`CODING_STANDARDS.md`](CODING_STANDARDS.md)** — **Reglas de código y Detekt (solo si vas a editar código antes de compilar).**
   - Resume las normas que valida Gradle/Detekt automáticamente (como el límite de `≤ 450` líneas por archivo `.kt` y `0` incidencias Detekt).
4. **[`README.md`](README.md) · [`ARCHITECTURE.md`](ARCHITECTURE.md) · [`MEMORY.md`](MEMORY.md)** — **Referencia técnica y estado actual.**
   - Útiles para consultar qué hace cada módulo o el historial actualizado hasta `v3.1.10` (`versionCode = 50`). Para pasos de publicación en F-Droid / IzzyOnDroid / Play Store / GitHub revisa [`PENDIENTE_EN_PC.md`](PENDIENTE_EN_PC.md), [`CHANGELOG.md`](CHANGELOG.md), [`PRIVACY_POLICY.md`](PRIVACY_POLICY.md) y [`TERMS_OF_SERVICE.md`](TERMS_OF_SERVICE.md).

---

## 2. Resumen exprés para generar el APK (cuando ya leíste los dos primeros)

### Opción A — En tu computador (requiere JDK 21 + Android SDK 37)
```bash
# Paso 1: Validar rápido las pruebas críticas y Detekt
./gradlew :app:testDebugUnitTest --tests "com.nexttools.app.SecurityAndResilienceAuditTest" :app:detekt --no-daemon

# Paso 2: Ejecutar la puerta completa (estándar + sabor Power + R8 + Baseline Profile)
./scripts/verify-baseline-and-startup.sh --ci

# Paso 3: Generar el APK instalable
#   - Para pruebas rápidas en tu teléfono (sin keystore):
./gradlew :app:assembleDebug --no-daemon
#   - Para producción Release R8 optimizado (requiere keystore.properties o variables NEXTTOOLS_KEYSTORE_*):
./gradlew :app:assembleRelease -PrequireSwappyNative=true --no-daemon
./gradlew :app:verifyBaselineProfilePackaging --no-daemon
```

> **Dónde queda el APK generado:**
> - Debug instalable: `app/build/outputs/apk/debug/app-debug.apk`
> - Release optimizado: `app/build/outputs/apk/release/app-release.apk`

### Opción B — En la nube (sin instalar Android Studio ni SDK)
- **GitHub Actions (`.github/workflows/android-ci.yml`):** Sube los cambios a `main` o lanza el flujo manualmente para descargar el APK Debug firmado o el Release R8 firmado (si configuraste los 4 secretos `NEXTTOOLS_KEYSTORE_*`).
- **Codemagic (`codemagic.yaml`):** Ejecuta `nexttools-android-instalable` (sin secretos) o `nexttools-android-release-firmado` (con el grupo `nexttools_signing`).

---

## 3. Tres reglas clave para que la compilación nunca falle

1. **Usa JDK 21** (Gradle `9.3.1` + AGP `9.1.1` lo requieren; el bytecode generado sigue siendo JVM 17).
2. **Nunca subas `keystore.properties` ni archivos `.jks`/`.keystore` a Git.** Para pruebas de R8 sin keystore usa `-PallowUnsignedReleaseCheck=true`.
3. **Si modificas código Kotlin**, mantén cada archivo `.kt` en `≤ 450` líneas y pasa `:app:detekt` antes de generar el APK final.
