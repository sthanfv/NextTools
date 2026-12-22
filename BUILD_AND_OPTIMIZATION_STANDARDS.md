# Estándar Inmutable de Compilación, Empaquetado y Optimizaciones — NextTools Android

Este documento es una **regla inmutable y de lectura obligatoria** para cualquier desarrollador, colaborador o flujo CI/CD que descargue **NextTools** (`com.nexttools.app`) en un computador local (Windows, macOS o Linux) para compilarlo, validarlo o subir mejoras a GitHub.

> **Mandato de sincronización:** Toda nueva optimización de compilado, dependencia nativa (NDK/CMake/Prefab), bandera de Gradle, regla R8/ProGuard, perfil AOT o paso extra de empaquetado que se agregue al proyecto **DEBE documentarse obligatoriamente en este archivo antes de cerrar la tarea**. Si una acción no está aquí, quien compile en otro equipo podría generar un APK sin las optimizaciones aplicadas.

---

## 1. Requisitos Exactos del Entorno (PC Local y CI)

Para que **todas** las optimizaciones de NextTools (120 FPS, Swappy JNI, R8 Full Mode, Baseline Profiles y ShrinkResources) se apliquen sin degradación:

| Herramienta / Paquete SDK | Versión / Requisito | Obligatorio para |
| :--- | :--- | :--- |
| **Java Development Kit (JDK)** | **JDK 21** (Temurin / OpenJDK; genera bytecode `JVM 17`) | Gradle `9.3.1`, AGP `9.1.1` y Kotlin `2.3.20` |
| **Android SDK Platform** | **`platforms;android-37`** (`compileSdk = 37`, `targetSdk = 37`) | Compilación Debug y Release (Android 17) |
| **Android SDK Build-Tools** | **`build-tools;37.0.0`** (incluye `apksigner` y `zipalign`) | Empaquetado, alineación y verificación criptográfica |
| **Android NDK (Side by side)** | **NDK r26+ / r27+** (`ndk;<versión>`) | Compilar el puente nativo **`libnexttools_swappy.so`** (Swappy `2.1.3` vía Prefab) |
| **CMake** | **`cmake;3.22.1`** o superior | Compilar `app/src/main/cpp/CMakeLists.txt` |
| **RAM libre recomendada** | **≥ 6 GB** (`gradle.properties` reserva `-Xmx4096m`) | Dexing paralelo, R8 Full Mode y Lint |

### Cómo instalar los paquetes SDK extra para Swappy 120 FPS (NDK + CMake)

En `app/build.gradle.kts`, la compilación de `libnexttools_swappy.so` se activa **automáticamente** en cuanto Gradle detecta las carpetas `ndk/` y `cmake/` dentro del SDK configurado en `local.properties` (`sdk.dir=...`), `ANDROID_SDK_ROOT` o `ANDROID_HOME`.

- **Opción A — Desde Android Studio (recomendado en Windows / macOS):**
  1. Abrir *Settings / Preferences → Languages & Frameworks → Android SDK → SDK Tools*.
  2. Marcar **NDK (Side by side)** y **CMake (3.22.1 o superior)**.
  3. Aplicar cambios y sincronizar Gradle.
- **Opción B — Desde terminal con `sdkmanager` (Windows PowerShell / Linux / macOS):**
  ```bash
  sdkmanager --install "platforms;android-37" "build-tools;37.0.0" "cmake;3.22.1" "ndk;27.2.12479018"
  ```
- **Comportamiento si faltan NDK/CMake:** La compilación **no se bloquea** por defecto y NextTools usa su motor Android Frame Pacing nativo (`PreviewView.ImplementationMode.PERFORMANCE` + bloqueo `120 Hz` + `Surface.setFrameRate` + `Camera2Interop` + `Choreographer` Zero-GC), mostrando un aviso explícito en el log de Gradle.
- **Modo estricto para compilación de producción (exigir `libnexttools_swappy.so`):** Añade `-PrequireSwappyNative=true` al comando Gradle; si faltan NDK o CMake, el build se detendrá con error para evitar publicar un Release sin la librería nativa de Swappy.

---

## 2. Regla Crítica: Release Optimizado vs. Debug (Qué Optimización Aplica Cada Uno)

**Nunca entregues `app-debug.apk` como binario final de rendimiento.** Las optimizaciones de tamaño, fluidez y arranque solo se activan completamente en la variante **`release`**:

| Optimización activa en NextTools | `assembleDebug` | `assembleRelease` / `bundleRelease` |
| :--- | :---: | :---: |
| **R8 Full Mode + `proguard-rules.pro` personalizado** (`-repackageclasses 'o'`, recorte de `Intrinsics`, `ComposerKt`, `Coroutines DebugKt`, `CameraX Logger`, `androidx.camera.video.*`) | ❌ | ✅ |
| **Reducción estricta de recursos (`isShrinkResources = true` + `keep.xml`)** | ❌ | ✅ |
| **Plegado de `BuildConfig.DEBUG = false` y eliminación de `android.util.Log` (`v/d/i`)** | ❌ | ✅ |
| **Baseline Profile AOT + Startup Profile (`dexLayoutOptimization = true`, `assets/dexopt/baseline.prof`)** | ❌ | ✅ |
| **Filtro de idiomas `localeFilters = ["es", "en"]` y exclusión de `DebugProbesKt.bin`** | Parcial | ✅ |
| **Puente nativo Swappy (`libnexttools_swappy.so` si hay NDK + CMake)** | ✅ | ✅ |
| **Aislamiento Nivel 3 Root (`-PenablePowerRoot=true`, por defecto `false`)** | Opcional | Opcional (Play Store siempre `false`) |
| **AIDL Shizuku 13.1.5 (`IShellUserService` + reglas ProGuard estrictas)** | ✅ | ✅ |
| **Tamaño aproximado del APK resultante** | `~15 MB` | **`~2.06 MB`** (tope duro `< 3.5 MB`) |

### Compilación Dual (Estándar Google Play vs. Edición Power Root)

- **Compilación Estándar Google Play (por defecto, `enablePowerRoot = false`):** Compila `app/src/standard/kotlin/.../RootPowerBackend.kt` (stub sin `su` ni escrituras `sysfs`). Incluye Nivel 1 (StorageStats, espectro Wi-Fi, 4G/5G, cortafuegos local VPN), Nivel 2 opcional (Shizuku `uid 2000` o Shizuku sobre Root `uid 0` vía AIDL `UserService`) y aviso informativo en *Funciones avanzadas* para equipos con Root.
- **Compilación Edición Power Root (solo GitHub / uso propio avanzado):** Añade **`-PenablePowerRoot=true`** al comando Gradle para compilar `app/src/power/kotlin/.../RootPowerBackend.kt` con prueba explícita Root (`Magisk` / `KernelSU` / `APatch`), respaldo de solo lectura para diagnósticos profundos (`DeepBatteryDiagnosticsEngine`, `ShizukuDeepInspectorEngine`, `PowerConsumptionMonitorEngine`, `RootDeepTelemetryReader`), detención segura de apps y candado explícito por defecto sobre límite físico de carga (`60–100 %`), gobernador CPU y limpieza de residuos validados por `PowerRootGuard`:
  ```bash
  # Compilación Power Edition firmada (GitHub Releases con Motor Root Nivel 3 restringido):
  ./gradlew assembleRelease -PenablePowerRoot=true -PrequireSwappyNative=true --no-daemon
  ```
- **Entrega dual firmada en CI (`.github/workflows/android-ci.yml`):** El trabajo `validacion-power-root` genera y verifica con `apksigner` tanto `nexttools-power-root-debug-instalable-apk` como `nexttools-power-root-release-firmado-apk` (cuando están configurados los 4 secretos `NEXTTOOLS_KEYSTORE_*`), limpiando el keystore temporal con `shred -u` al finalizar.
- **Regla estricta Google Play:** Jamás pases `-PenablePowerRoot=true` al generar `bundleRelease` para Google Play Store.

---

## 3. Firma Criptográfica Obligatoria de Release (Sin Subir Secretos a GitHub)

Por seguridad, `app/build.gradle.kts` **bloquea** `assembleRelease` y `bundleRelease` si no encuentra un keystore real. Existen dos formas seguras (ambas excluidas de Git):

1. **En computador local (`keystore.properties` en la raíz del proyecto — NUNCA hacer commit):**
   ```properties
   storeFile=C:/ruta/segura/nexttools-release.jks
   storePassword=TU_CLAVE_STORE
   keyAlias=TU_ALIAS
   keyPassword=TU_CLAVE_ALIAS
   ```
   *(En Linux/macOS usa rutas tipo `/home/usuario/keys/nexttools-release.jks` con permisos `chmod 600`.)*
2. **En CI/CD o terminal mediante variables de entorno:**
   - `NEXTTOOLS_KEYSTORE_PATH`, `NEXTTOOLS_KEYSTORE_PASSWORD`, `NEXTTOOLS_KEY_ALIAS`, `NEXTTOOLS_KEY_PASSWORD`.
   - En GitHub Actions / Codemagic se usa `NEXTTOOLS_KEYSTORE_BASE64` (decodificado temporalmente con `umask 077` y borrado garantizado con `shred -u` / `trap`).
3. **Auditoría R8 sin keystore (solo pruebas locales/CI, NO instalable sin firmar):**
   ```bash
   ./gradlew assembleRelease -PallowUnsignedReleaseCheck=true --no-daemon
   ```

---

## 4. Procedimiento Obligatorio Antes de Subir a GitHub o Liberar un APK

Quien compile en el computador local tras descargar las mejoras debe ejecutar **en este orden exacto**:

```bash
# 1. Puerta integral de calidad, arquitectura, seguridad, pruebas y Lint:
#    Verifica Detekt (0 incidencias), <= 450 líneas, formas/espaciado uniforme,
#    cobertura táctil 100 %, reglas R8/Swappy, 43+ pruebas unitarias, lintDebug y lintVitalRelease.
./gradlew verifyPerformanceAndQuality --no-daemon

# 2. Compilación Release R8 optimizada y firmada (requiere keystore.properties o NEXTTOOLS_KEYSTORE_*):
#    Añade -PrequireSwappyNative=true para garantizar que NDK+CMake compilen libnexttools_swappy.so.
./gradlew assembleRelease -PrequireSwappyNative=true --no-daemon
#    (Para Google Play Store usar: ./gradlew bundleRelease -PrequireSwappyNative=true --no-daemon)

# 3. Verificación binaria de Baseline Profile, Startup Profile, librerías .so y presupuesto <= 3.5 MB:
./gradlew :app:verifyBaselineProfilePackaging --no-daemon
```

### Verificación criptográfica e integridad SHA-256 antes de instalar o publicar

```bash
# Verificar firma v1/v2/v3 del APK Release:
apksigner verify --verbose --print-certs app/build/outputs/apk/release/app-release.apk

# Generar huella SHA-256 de integridad:
sha256sum app/build/outputs/apk/release/app-release.apk
```
*(En Windows PowerShell usa `Get-FileHash app\build\outputs\apk\release\app-release.apk -Algorithm SHA256`.)*

### Regeneración de Baseline Profile y validación 120 FPS (solo cuando cambien flujos críticos de arranque o UI)

Si se agregan nuevas pantallas de arranque o cambios importantes en `Navigation.kt` / `ThemeStateHolder.kt` y hay un dispositivo físico Android (120 Hz recomendado) conectado por ADB:

```bash
# Regenera y guarda app/src/main/baseline-prof.txt y startup-prof.txt para versionarlos en Git:
./gradlew :app:generateReleaseBaselineProfile --no-daemon

# Mide tiempos exactos de transición de tema a 120 FPS (<= 8.33 ms/frame) con trazas Perfetto:
./scripts/verify-baseline-and-startup.sh --theme-trace

# Ejecuta la suite completa Macrobenchmark (TTID, TTFD y Frame Timing 120 FPS):
./scripts/verify-baseline-and-startup.sh --device
```

---

## 5. Prohibiciones Inmutables de Empaquetado y Optimización

Para impedir regresiones silenciosas al incorporar futuras mejoras:

1. **Prohibido reintroducir `androidx.compose.material:material-icons-extended`:** Todos los iconos vectoriales se mantienen embebidos con carga perezosa en `NextToolsIcons.kt` para evitar +10 000 clases y +30 MB de DEX en compilaciones Debug.
2. **Prohibido desactivar las optimizaciones de `gradle.properties` y compilación incremental:**
   - Conservar `org.gradle.jvmargs=-Xmx4096m -XX:MaxMetaspaceSize=1024m`, `org.gradle.parallel=true`, `org.gradle.caching=true`, `org.gradle.configuration-cache=true`, `org.gradle.configuration-cache.parallel=true`, `org.gradle.vfs.watch=true`, `kotlin.incremental=true`, `kotlin.incremental.useClasspathSnapshot=true`, `kotlin.compiler.execution.strategy=daemon`, `android.nonTransitiveRClass=true`, `android.experimental.cacheCompileLibResources=true` y `android.r8.optimizedResourceShrinking=true`.
   - Mantener los repositorios en `settings.gradle.kts` filtrados con `mavenContent { releasesOnly() }` y exclusión de grupos `androidx.*`/`com.android.*` en `gradlePluginPortal()`.
   - Mantener la aplicación declarativa de `alias(libs.plugins.detekt)` en `:app` y `:baselineprofile` (sin bloque ansioso `subprojects` en la raíz) y las consultas `providers.gradleProperty` / `providers.environmentVariable` (sin leer `gradle.startParameter.taskNames` en `app/build.gradle.kts`) para conservar caliente la *Configuration Cache* entre compilaciones incrementales.
   - Mantener deshabilitados los `buildFeatures` no usados (`resValues = false`, `viewBinding = false`, `shaders = false`) y las dependencias depuradas y centralizadas en `gradle/libs.versions.toml` (`libs.org.json`).
3. **Prohibido relajar `app/proguard-rules.pro` ni eliminar `android.os.Trace`:**
   - Nunca reintroducir `-keep class * implements androidx.camera.core.impl.Quirk { *; }` (arrastra `androidx.camera.video.*`).
   - Nunca añadir `-assumenosideeffects class android.os.Trace` (rompería las trazas Perfetto de Macrobenchmark 120 FPS).
   - Proteger siempre los puentes JNI (`PathIteratorPreApi34Impl`, `ConicConverter`, `ImageProcessingUtil`, `SurfaceUtil`, `SwappyNativeBridge`, `com.google.androidgamesdk.**`), `LocalFirewallVpnService`, `FirewallPersistenceReceiver` y los contratos IPC de Shizuku (`ShizukuProvider`, `IShellUserService**`, `ShizukuShellUserService`).
4. **Prohibido mezclar código Root en `src/main/kotlin` o `src/standard/kotlin`:** Toda invocación `su` o escritura `sysfs` pertenece exclusivamente a `app/src/power/kotlin/` (verificado automáticamente por `AdvancedToolsLayersTest`).
5. **Prohibido versionar secretos o rutas locales en Git:** Nunca subir `keystore.properties`, `*.jks`, `*.keystore`, `debug.keystore` ni `local.properties` a GitHub.
6. **Regla de mantenimiento continuo:** Si una mejora futura requiere una nueva variable de entorno, versión mínima de NDK/CMake/JDK, plugin Gradle, librería nativa `.so`, archivo `keep.xml`, regla ProGuard o paso previo al `git push`, **debe quedar escrita en este documento en el mismo cambio**.
