# NextTools v2.6.0

**NextTools** es una suite nativa de **auditoría de privacidad APK 100 % offline, escáner QR/barras anti-phishing, limpieza profunda SAF, modo juegos y diagnóstico avanzado** para **Android**, construida bajo el estándar oficial por capas de Android (`core/` · `domain/` · `data/` · `ui/`) con **Kotlin**, **Jetpack Compose**, **Material 3 Dynamic Color (Android 12+) + Liquid Glass** y **Baseline Profiles**, regulada por [`CODING_STANDARDS.md`](CODING_STANDARDS.md), [`UI_DESIGN_STANDARDS.md`](UI_DESIGN_STANDARDS.md) y [`BUILD_AND_OPTIMIZATION_STANDARDS.md`](BUILD_AND_OPTIMIZATION_STANDARDS.md).

> **Estándar Inmutable de Ingeniería (`CODING_STANDARDS.md` + `BUILD_AND_OPTIMIZATION_STANDARDS.md`):** Todo archivo `.kt` en `app/src/main/kotlin/` está limitado estrictamente a **≤ 450 líneas** (verificado automáticamente por `ArchitectureStandardsTest`), toda tarea pesada o privilegiada corre bajo el motor resiliente y consciente de RAM/temperatura (`TaskOrchestrator` + `ResourceBudgetGovernor` + `ExecutionResilience`: tope adaptativo de concurrencia global, pausas cooperativas en dispositivos con RAM ajustada o calor, contención segura ante `OutOfMemoryError` + `CoroutineExceptionHandler`, cancelación automática en `onTrimMemory()`/`ON_STOP`, 7 carriles `Mutex` con `STORAGE_WRITE` aislado, watchdog sin deadlocks y `Circuit Breaker`), toda la interfaz visible se presenta en **español cotidiano comprensible** (`HumanFriendlyLabels`), y **toda acción extra de compilación, paquetes SDK (NDK/CMake para Swappy) y optimización Release queda registrada obligatoriamente en [`BUILD_AND_OPTIMIZATION_STANDARDS.md`](BUILD_AND_OPTIMIZATION_STANDARDS.md)**.

---

## Arquitectura Escalonada de 3 Niveles (Estándar Google Play + Shizuku + Root Aislado)

1. **Nivel 1 — 100 % APIs públicas del SDK Android (Play Store por defecto):** Incluye almacenamiento y caché real por aplicación (`StorageStatsManager` + `PACKAGE_USAGE_STATS`), **consumo real de Wi-Fi y datos móviles por aplicación** (`NetworkStatsManager`), **telemetría física extendida** (GPU real OpenGL ES / EGL + Vulkan, volúmenes de almacenamiento y prueba rápida segura de velocidad en `cacheDir`, periféricos Audio/USB/Bluetooth, matriz StrongBox/biometría/NFC/eSIM/UWB y pronóstico térmico 10/30/60 s), **Monitor Dedicado de Batería, Consumo y Procesador** (reposo profundo real `elapsedRealtime` vs `uptimeMillis`, consumo en Watts/mA, **historial persistente de batería y temperatura a 7 y 30 días 100 % offline**, carga por núcleo y actividad reciente 24 h vía `UsageStatsManager`), analizador de espectro Wi-Fi 2.4 / 5 / 6 GHz (`WifiManager.scanResults`), inspector celular 4G LTE / 5G NR (`TelephonyManager.allCellInfo`), **Radar Bluetooth BLE Cercano 100 % offline** (`BLUETOOTH_SCAN` `neverForLocation`, estimación de proximidad y aviso de posibles balizas/rastreadores), cortafuegos local por aplicación sin Root (`VpnService` en modo sumidero local sin servidores externos), auditor APK offline, escáner QR 120 FPS y limpiador SAF. El binario estándar jamás compila invocaciones `su` ni escrituras `sysfs`.
2. **Nivel 2 — Shizuku opcional (`uid 2000` vía AIDL `UserService`):** Compatible con Google Play, GitHub y F-Droid. Cuando el usuario autoriza Shizuku (`dev.rikka.shizuku:api:13.1.5`), habilita acciones reales validadas por lista blanca estricta (`PrivilegeCommandPolicy` sin intérprete shell y con escudo anti-bootloop `UadSafetyCatalog`): `pm trim-caches 4096G`, `am force-stop`, `cmd appops` (2º plano), congelación/restauración UAD-NG reversible, compilación AOT (`speed-profile`) + Game Mode, auditoría profunda de batería BMS y despertadores en reposo (`dumpsys battery` + `dumpsys alarm`), lectura en vivo de bloqueos activos de reposo (`dumpsys power`) y **auditoría profunda de procesos reales RAM/CPU y pantalla encendida** (`dumpsys meminfo`, `dumpsys cpuinfo` y `dumpsys batterystats --checkin`, solo lectura acotada bajo Binder IPC).
3. **Nivel 3 — Motor Root aislado en tiempo de compilación (`-PenablePowerRoot=true`):** Excluido del binario estándar mediante conjuntos fuente separados (`src/standard/kotlin` vs `src/power/kotlin`, con paridad exacta de `RootPowerBackend` y `RootDeepTelemetryReader`). Al compilar la edición Power para GitHub habilita límite físico de carga (`60–100 %` en nodos `sysfs` autorizados), limpieza de residuos huérfanos confinados, gobernadores de CPU (con conteo real de núcleos aplicados), ejecución directa en vivo de gobernanza de apps/Modo Juegos y **lectura profunda solo lectura de sensores térmicos internos (`thermal_zone*`), desgaste flash UFS/eMMC, datos eléctricos BMS, frecuencia/carga real de GPU (`kgsl-3d0`/`devfreq`) e integridad de kernel/SELinux/Verified Boot** bajo `PowerRootGuard`.
4. **Material 3 Adaptive Layouts (Android 16) + Gesto Atrás Predictivo + `ThemeStateHolder` Centralizado + Lenguaje con Rangos Saludables:** Navegación adaptativa automática con **`NextToolsNavigationRail`** y **2 columnas (`AdaptiveTwoColumnCardPair`) en pantallas ≥ 600 dp** (plegables desplegados, tablets, horizontal y ventanas libres, ancho máximo hasta `1120 dp` en `≥ 840 dp`) frente al **dock inferior flotante** en teléfonos compactos; **gesto Atrás Predictivo nativo (`enableOnBackInvokedCallback="true"` + `PredictiveBackHandler`)** con vista previa física en fase Draw sin bloquear Back-to-Home en la raíz; conmutador de tema **Sistema / Claro / Oscuro** gobernado por `@Stable ThemeStateHolder` con giro exacto de `360°`, contraste garantizado en modo oscuro, métricas con rangos saludables (`HumanFriendlyLabels`), hápticos nativos (API 26–36) y renderizado Zero-GC a 120 FPS.

---

## Módulos y Herramientas (v2.6.0)

### 1. Mi Equipo (`HardwareScreen` — 4 sub-secciones limpias a 120 FPS)
- **Salud:** Tarjeta resumen con jerarquía en 3 niveles, anillo `spring`, estado oficial **Thermal Throttling**, mosaicos Bento 2×2, salud de batería con acceso directo en un toque al **Monitor Dedicado de Batería, Consumo y Procesador** (`BatteryPowerMonitorScreen`, ahora con **Historial de Batería y Tendencias Térmicas a 7 y 30 días 100 % offline** sin drenaje en segundo plano), **Limpieza Rápida**, **Centro de Privilegios (3 Niveles)**, **Auditoría BMS y despertadores en reposo (Capa 7)**, **Procesos reales RAM/CPU y pantalla encendida (Nivel 2 Shizuku)**, **Motor Root Aislado + Sensores internos, desgaste flash UFS/eMMC, BMS, GPU y kernel (Nivel 3, solo edición Power)**, selector dinámico de tema y **Chequeo Técnico Completo (10 pruebas: pantalla, multitouch, rejilla táctil 4×6 de zonas muertas, vibración, estéreo, micrófono, sensor de proximidad, botones de volumen, linterna flash LED y sensores de luz/acelerómetro)**.
- **Escudo (Auditor de Privacidad y Permisos APK Offline):** Escaneo 100 % local cacheado en `TtlLruCache`, SHA-256 en streaming de 64 KB, Split APKs, inspección ZIP + streaming DEX Zero-OOM de firmas SDK (`ApkTrackerSignatureScanner`) e historial de certificados.
- **Limpieza y Juegos:**
  - **Modo Juegos Nativo (`GameBoosterRepository`):** `WifiLock` de baja latencia, *No Molestar* y ejecución directa AOT `speed-profile` + Game Mode con Shizuku o Root Nivel 3 (o copia de guías ADB en Nivel 1).
  - **Almacenamiento y caché real por apps (`AppStorageStatsRepository` — Capa 1):** Desglose exacto de APK, datos y caché temporal por aplicación mediante `StorageStatsManager`, total recuperable y filtro **Mayor caché**.
  - **Limpiador SAF + Duplicados Exactos (`DuplicateFileFinder`):** Detección en 3 etapas (tamaño → 8 KB → SHA-256) y mapa de carpetas pesadas.
  - **Gestor de Apps y UAD-NG (`UadSafetyCatalog`):** Escudo anti-bootloop con forzar cierre, restricción de 2º plano, congelación y restauración en 1 toque vía Shizuku o Root Nivel 3 (y botón *Ajustes* / guías ADB en Nivel 1).
- **Ficha y GPU:** Inspector nativo cargado bajo demanda al abrir la sub-pestaña (sin impacto en arranque frío): **Pantalla**, **Códecs de hardware**, **Widevine DRM (`L1/L3`)**, **Cámaras reales (`Camera2`)**, **GPU real (OpenGL ES + Vulkan)**, **Volúmenes y prueba segura de velocidad de almacenamiento (8 MB en `cacheDir`, cancelable en segundo plano)**, **Audio/USB/Bluetooth**, **Seguridad física (StrongBox, biometría, NFC, eSIM, UWB, 5G), pronóstico térmico 10/30/60 s, margen ADPF de CPU/GPU y soporte de Refresco Adaptativo ARR (Android 16 / API 36)**, ZRAM y frecuencias CPU.

### 2. Herramientas (`SensorsScreen` — 4 sub-secciones limpias sin relleno)
- **Utilidades:** Linterna LED (**Fija / SOS / Estrobo**, apagado automático seguro en segundo plano `ON_STOP`) + Quick Settings Tile, expulsión acústica de agua/polvo (165 Hz) y prueba estéreo con sincronización segura de `AudioTrack`, **Sonómetro Ambiental (dB)** en RAM con espectro de 18 barras, y **Privacidad de Fotos (EXIF 100 % Offline)** (`PhotoExifPrivacyEngine` + `PhotoExifTiffParser` + `PhotoExifPrivacyCard`: detecta GPS exacto, modelo de cámara, fecha, software, XMP/IPTC y comentarios, y genera/comparte copias limpias vía `FileProvider` sin pérdida de calidad visual en JPEG normal y PNG, horneando orientación EXIF `2..8` cuando aplica).
- **QR / Barras (CameraX + Android Frame Pacing Swappy 120 FPS + ZXing 100 % Offline + Generador + Reputación Segura + Transiciones M3 Expressive):** Acceso directo desde el **Quick Settings Tile `Escáner QR`** (`NextToolsQrTileService`, `PendingIntent.FLAG_IMMUTABLE` en Android 14–16), visor en vivo sincronizado a **120 FPS** mediante `SwappyFramePacingController` (`androidx.games:games-frame-pacing:2.1.3` + Prefab/CMake, `PreviewView.ImplementationMode.PERFORMANCE`, bloqueo y restauración de modo de pantalla `120 Hz`, `Surface.setFrameRate` API 30+/31+, rango AE `Camera2Interop` precargado en segundo plano, búfer YUV reutilizable Zero-GC y cadenciamiento adaptativo VSYNC vía `Choreographer`), **tarjetas de resultados con transiciones fluidas Material 3 Expressive** (`AnimatedContent` con resortes espaciales interrumpibles y morphing de tamaño, insignia de riesgo con transición cromática sin rebote, `AnimatedVisibility` para miniatura/aviso/destino real y degradación instantánea si el usuario desactiva animaciones), **Generador de Códigos QR 100 % Offline** (`QrCodeGeneratorEngine` + `QrGeneratorCard`: crea QR de Enlaces, Wi-Fi con escape RFC, Texto y Contactos vCard, guardado PNG por SAF y compartido seguro vía `FileProvider`), marco guía, linterna táctil con reinicio automático en `ON_STOP`/`onDispose`, decodificación submuestreada desde galería (`QrImageDecodeSupport` anti-OOM), **historial persistente SQLite integrado en la propia pestaña QR con miniaturas locales comprimidas (`filesDir/qr_thumbs/`)** (`QrScanHistoryRepository` + `QrHistorySectionCard`), portapapeles protegido (`EXTRA_IS_SENSITIVE`, limpieza a los 45 s), **aviso preventivo visible**, **verificación en VirusTotal por SHA-256 sin API key** (`QrUrlReputationSupport`) y **destapador seguro de acortadores ("Ver destino real", `HEAD` sin HTML, máx. 5 saltos, anti-SSRF)** respetando el Modo 100 % Offline, más **auditoría local anti-phishing**.
- **Sensores:** **Detector de Metales** calibrable a `0 µT`, **Luxómetro**, **Barómetro/Altímetro**, acelerómetro, **Brújula 3D fluida** y **Nivel de Burbuja háptico**.
- **GPS:** Coordenadas GNSS en vivo (con degradación segura a ubicación aproximada `NETWORK_PROVIDER`), botón *Mapas* respetuoso del Modo Offline, mosaicos Bento satelitales, clima hiperlocal acotado en bytes con redondeo de privacidad (~1.1 km) sin redirecciones ciegas y saneamiento `NaN`, e inventario deduplicado de chips físicos.

### 3. Internet (`NetworkScreen` — 4 sub-secciones claras y cotidianas)
- **Estado:** Conectividad reactiva (`NetworkCallback`), nombre real de red, **Modo 100 % Offline**, cobertura Wi-Fi con gráfica de estabilidad, **Saturación de Wi-Fi y mejor canal 2.4 / 5 (incl. UNII-4) / 6 GHz (Capa 2)** con recomendación sencilla, **Calidad de señal móvil (Capa 3)** traducida a lenguaje cotidiano y **Consumo real de Internet (Wi-Fi y datos móviles) por aplicación (`AppNetworkUsageRepository`)**.
- **Pruebas:** Calidad rápida, velocidad de descarga (2 MB en RAM sin redirecciones), tiempo de respuesta (Ping), DNS y verificación de sitio seguro.
- **Red Local Enriquecida (`LanDeviceDiscoveryEngine`) + Radar Bluetooth BLE Cercano (`BleRadarEngine`):** Descubrimiento local dosificado según memoria libre (lotes dinámicos `16`/`6`), NetBIOS, SSDP endurecido, mDNS Bonjour wire-format RFC 1035/6762 con punteros comprimidos y bit `QU`, fabricantes y puertos; más **Radar Bluetooth BLE Cercano 100 % offline** (`BleRadarCard`, escaneo acotado a 8 s con `BLUETOOTH_SCAN neverForLocation`, estimación de proximidad en metros, identificación de fabricantes Bluetooth SIG y aviso heurístico local para posibles balizas AirTag/SmartTag/Tile/Encontrar mi dispositivo).
- **Bloqueo (`LocalFirewallVpnService` — Capa 4):** Bloqueo de Internet por aplicación sin Root ni servidores externos con parada segura desde notificación; solo las apps elegidas se aíslan localmente mientras el resto funciona directo sin latencia.

### 4. Historial, Notificaciones Nivel Google (`SystemNotificationHelper`) y Widget
- **SQLite v2 en modo WAL** con paginación por defecto (`200`), retención transaccional automática (`500` registros), filtro dedicado `ESCÁNER QR`, opción de **ocultar GPS, Wi-Fi, IPs, gateway, DNS y MAC/BSSID al exportar o compartir** activada por defecto (`ExportPrivacyRedactor`), exportación completa verificada (**PDF A4 multipágina**, **CSV endurecido** y **JSON** saneado contra `NaN`/`Infinity` con comprobación real de flujo SAF) y techo estricto de payload tras escape (`128 KB`).
- **Notificaciones Nativas Estándar Google (Material 3 / Android 14–16, 100 % en español):** Ícono monocromo oficial 24 dp (`ic_stat_nexttools`), acento semántico por severidad, privacidad en pantalla bloqueada (`VISIBILITY_PRIVATE`), **estilo nativo centrado en progreso segmentado (`Notification.ProgressStyle`) en Android 16 (API 36)** con degradación transparente en API 26–35, 3 canales calibrados (*Alertas de seguridad y batería*, *Tareas en curso* silenciosas con barra de progreso, botón *Cancelar* y limpieza garantizada en `finally`, y *Resultados y reportes* agrupados con expiración automática), conciencia de primer plano, `InboxStyle` en hallazgos del Escudo APK y Red Local, deep-linking directo a cada sub-pestaña y acciones en línea (**Ver**, **Abrir**, **Compartir**, **Silenciar 1 h**).
- **Widget Nativo Ultra-Ligero** con protección anti-spam de frecuencia mínima (`2 s`) y **App Shortcuts**.

---

## Requisitos Técnicos y Compilación

| Componente | Versión / Configuración |
| :--- | :--- |
| **Lenguaje** | Kotlin `2.3.20` (JVM target `17`) |
| **Android Gradle Plugin (AGP)** | `9.1.1` |
| **Gradle Wrapper** | `9.3.1` |
| **SDK Android** | `minSdk = 26` · `compileSdk / targetSdk = 36` |
| **UI / Arranque** | Jetpack Compose BOM `2026.03.01` + Material 3 + AndroidX Core SplashScreen `1.2.0` + `ReportDrawnWhen` |
| **Cámara / Frame Pacing / AOT** | CameraX `1.4.2` + Android Frame Pacing (Swappy) `2.1.3` (Prefab/JNI) + ZXing Core `3.5.3` + ProfileInstaller `1.4.1` + Baseline Profile Plugin `1.5.0` |
| **Pruebas UI / Benchmarks** | JUnit4 + Compose Test Rule (`androidTest`) + Macrobenchmark `1.5.0` (`NextToolsMacrobenchmarkTest`) |
| **Calidad / Análisis Estático** | Detekt `2.0.0-alpha.8` (`config/detekt/detekt.yml`) + Android Lint + `ArchitectureStandardsTest` (`≤ 450` líneas) |
| **Versión de la app** | `2.6.0` (`versionCode = 21`) |
| **Estándares y guías oficiales** | [`LEEME_PRIMERO_COMPILACION.md`](LEEME_PRIMERO_COMPILACION.md) (mapa rápido) · [`VERIFICATION_AND_APK_QA_GUIDE.md`](VERIFICATION_AND_APK_QA_GUIDE.md) · [`BUILD_AND_OPTIMIZATION_STANDARDS.md`](BUILD_AND_OPTIMIZATION_STANDARDS.md) · [`CODING_STANDARDS.md`](CODING_STANDARDS.md) (`≤ 450` líneas `.kt`) · [`UI_DESIGN_STANDARDS.md`](UI_DESIGN_STANDARDS.md) |

> **Importante antes de compilar en otro computador o subir a GitHub:** Empieza por [`LEEME_PRIMERO_COMPILACION.md`](LEEME_PRIMERO_COMPILACION.md) para ver en orden qué instructivos leer; luego sigue [`BUILD_AND_OPTIMIZATION_STANDARDS.md`](BUILD_AND_OPTIMIZATION_STANDARDS.md) (JDK 21, SDK 36, **NDK + CMake `>= 3.22.1`**, `keystore.properties` y R8) y [`VERIFICATION_AND_APK_QA_GUIDE.md`](VERIFICATION_AND_APK_QA_GUIDE.md) para ejecutar las pruebas y el checklist QA del APK en teléfono real.

```bash
# Puerta integral de calidad, seguridad y rendimiento (Detekt + tests + Lint + verificación Baseline Profile):
./gradlew verifyPerformanceAndQuality
# Auditoría automatizada completa de CI (Detekt + R8 Release + verificación binaria de baseline.prof y .so):
./scripts/verify-baseline-and-startup.sh --ci
# Ejecución periódica de Macrobenchmarks (Startup TTID/TTFD + Frame Timing 120 FPS + Traza de Tema) vía ADB:
./scripts/verify-baseline-and-startup.sh --device
# Ejecución exclusiva del objetivo diagnóstico de cambio de tema 120 FPS (FrameTimingMetric + Perfetto TraceSectionMetric):
./scripts/verify-baseline-and-startup.sh --theme-trace
# Equivalentes directos vía Gradle (requieren dispositivo/emulador conectado):
./gradlew runPeriodicStartupBenchmark
./gradlew runThemeTransitionBenchmark
./gradlew assembleDebug
./gradlew testDebugUnitTest
./gradlew :app:detekt :baselineprofile:detekt
./gradlew :app:verifyBaselineProfilePackaging
./gradlew :app:compileDebugAndroidTestKotlin
# Pruebas instrumentadas UI (JUnit4 + Compose Test Rule) en dispositivo/emulador conectado:
./gradlew :app:connectedDebugAndroidTest
# Regeneración de Baseline Profile y Startup Profile en dispositivo/emulador conectado:
./gradlew :app:generateReleaseBaselineProfile
./gradlew lintDebug lintVitalRelease
# Compilación Release firmada (requiere keystore.properties o NEXTTOOLS_KEYSTORE_PATH):
./gradlew assembleRelease
./gradlew bundleRelease
# Verificación R8 + Baseline Profile + ShrinkResources estricto en CI sin keystore:
./gradlew assembleRelease -PallowUnsignedReleaseCheck=true
```

Los artefactos compilados se generan en `app/build/outputs/apk/release/` (optimizado con R8 Full Mode, reducción estricta de recursos `keep.xml`, `localeFilters` `es/en`, plegado de `BuildConfig.DEBUG`, recorte personalizado de `kotlin.jvm.internal.Intrinsics`, `ComposerKt`, `Coroutines DebugKt`, `CameraX Logger` y quirks huérfanos, protección quirúrgica JNI/IPC de Compose, CameraX, Swappy, `LocalFirewallVpnService` y Shizuku 13.1.5, y `assets/dexopt/baseline.prof`, **`2.09 MB`**) y `app/build/outputs/apk/debug/app-debug.apk`. Para compilar la edición Power Root con Nivel 3 usa `-PenablePowerRoot=true` según [`BUILD_AND_OPTIMIZATION_STANDARDS.md`](BUILD_AND_OPTIMIZATION_STANDARDS.md).

### Descarga verificada desde GitHub Actions (Firma e Integridad SHA-256)

El flujo `.github/workflows/android-ci.yml` ejecuta pruebas (incluyendo compilación y pruebas unitarias del sabor Power con `-PenablePowerRoot=true`), Lint, verificación criptográfica de firma (`apksigner verify --verbose --print-certs`) y cálculo de integridad `SHA-256` en cada `push` a `main`, etiqueta `v*` o ejecución manual (`workflow_dispatch`):

- **`nexttools-debug-instalable-apk`:** Contiene `app-debug.apk` firmado y listo para instalar en teléfono, junto con `SHA256SUMS_DEBUG.txt` y `FIRMA_Y_SHA256_DEBUG.txt`.
- **`nexttools-release-firmado-apk` (producción R8):** Se genera y firma automáticamente si defines los 4 secretos del repositorio en *Settings → Secrets and variables → Actions*:
  - `NEXTTOOLS_KEYSTORE_BASE64` (contenido del archivo `.jks`/`.keystore` codificado en Base64)
  - `NEXTTOOLS_KEYSTORE_PASSWORD`
  - `NEXTTOOLS_KEY_ALIAS`
  - `NEXTTOOLS_KEY_PASSWORD`
- El keystore temporal se borra siempre al terminar (`shred -u` / `rm -f`), y la pestaña **Summary** del workflow muestra el `SHA-256` del archivo `.apk` y la huella `SHA-256` del certificado firmante para verificar la integridad antes de instalar.
- **Verificación periódica de Baseline Profile y Startup (`.github/workflows/baseline-profile-performance.yml`):** Se ejecuta automáticamente cada lunes (`06:00 UTC`) o bajo demanda (`workflow_dispatch`) corriendo `./scripts/verify-baseline-and-startup.sh --ci` (Detekt, pruebas estándar y sabor Power `-PenablePowerRoot=true`, R8, verificación binaria de `assets/dexopt/baseline.prof` y librerías `.so`), y ofrece un trabajo opcional en emulador Android API 34 con KVM para ejecutar `NextToolsMacrobenchmarkTest` y publicar los reportes JSON de `TTID`, `TTFD` y `FrameTiming`.
- **Alternativa en la nube (Codemagic):** El archivo raíz `codemagic.yaml` incluye los flujos `nexttools-android-instalable` (Detekt, tests estándar + sabor Power `-PenablePowerRoot=true`, verificación Baseline Profile y Debug firmado listo para descargar al teléfono sin secretos) y `nexttools-android-release-firmado` (Detekt, tests estándar + Power, Release R8 oficial y auditoría binaria posterior de `verifyBaselineProfilePackaging` mediante el grupo `nexttools_signing` con limpieza garantizada vía `trap`).


