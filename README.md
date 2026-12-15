# NextTools v2.3.3

**NextTools** es una suite nativa de **auditoría de privacidad APK 100 % offline, escáner QR/barras anti-phishing, limpieza profunda SAF, modo juegos y diagnóstico avanzado** para **Android**, construida bajo el estándar oficial por capas de Android (`core/` · `domain/` · `data/` · `ui/`) con **Kotlin**, **Jetpack Compose**, **Material 3 Dynamic Color (Android 12+) + Liquid Glass** y **Baseline Profiles**, regulada por [`CODING_STANDARDS.md`](CODING_STANDARDS.md) y [`UI_DESIGN_STANDARDS.md`](UI_DESIGN_STANDARDS.md).

> **Estándar Inmutable de Ingeniería (`CODING_STANDARDS.md`):** Todo archivo `.kt` en `app/src/main/kotlin/` está limitado estrictamente a **≤ 450 líneas** (verificado automáticamente por `ArchitectureStandardsTest`), toda tarea pesada corre con cola serializada (`Mutex`), timeout duro, backoff exponencial y cancelación cooperativa (`TaskOrchestrator`), y la caché LRU/TTL se purga automáticamente en `onTrimMemory()`.

---

## Arquitectura de Cumplimiento y APIs Públicas (Estándar Google Play Store)

1. **100 % APIs públicas del SDK Android:** Sin invocación de binarios `su`, sin escritura directa en nodos CPU del kernel, sin `KILL_BACKGROUND_PROCESSES` ni reflexión a interfaces no-SDK restringidas (`SystemProperties`, `PowerProfile`). `android:allowBackup="false"` garantiza almacenamiento local estricto.
2. **Material 3 Adaptive Layouts + Selector Dinámico de Tema + Movimiento Expressive:** Conmutador de tema **Sistema / Claro / Oscuro** con transiciones animadas (`260 ms`), sincronización dinámica Edge-to-Edge de barras del sistema, botón rápido animado en la `TopAppBar` y control segmentado oficial Material 3 (`SingleChoiceSegmentedButtonRow`) en *Apariencia y alertas*; transiciones fluidas Material Design 3 Expressive (`NextToolsMotion.kt` con curvas `EmphasizedDecelerate`/`EmphasizedAccelerate`, chevron con física `spring`, elevación/borde/radio sincronizados y respeto a accesibilidad) en tarjetas `CollapsibleGlassCard` y acordeones `ExpandableTechnicalSection`; escala tipográfica completa Material 3 (`headline`, `title`, `bodyMedium`, `labelLarge` con cifras tabulares `tnum`), espacios en blanco holgados anti-fatiga (`20 dp` laterales para pantallas curvas, `14 dp` entre bloques), compatibilidad universal desde `360 dp` hasta tablets y fuentes `1.15x–2.0x`, barra inferior opaca con `navigationBarsPadding` (`Equipo / Útiles / Red / Historial`), 38 vectores Material 3 Rounded en `NextToolsIcons.kt` y buscador global en la `TopAppBar`.
3. **Guías ADB reversibles con escudo anti-bootloop:** Los comandos de precompilación AOT/GameManager y UAD-NG permanecen disponibles únicamente como guía educativa copiable bajo acción voluntaria del usuario (`UadSafetyCatalog`).

---

## Módulos y Herramientas (v2.3.3)

### 1. Mi Equipo (`HardwareScreen` — 4 sub-secciones limpias a 120 FPS)
- **Salud:** Tarjeta resumen con jerarquía en 3 niveles, anillo `spring`, estado oficial **Thermal Throttling** (`PowerManager` en `Dispatchers.IO` cada 10 s), mosaicos Bento 2×2, salud real de batería por APIs públicas + `sysfs`, **Limpieza Rápida** honesta de caché temporal propia, selector dinámico de tema (**Sistema / Claro / Oscuro**) e interruptor de **Colores Dinámicos (Material 3)** y **Chequeo Técnico Completo (7 pruebas)**.
- **Escudo (Auditor de Privacidad y Permisos APK Offline):** Escaneo 100 % local cacheado en `TtlLruCache` y lista reciclable por paquete (`items(key=...)`); calcula SHA-256 en streaming de 64 KB (hasta `1.5 GB`), inspecciona **Split APKs (App Bundles)** con firmas precisas de rutas SDK (sin falsos positivos por iconos en `res/`), verifica historial completo de certificados de firma, detecta combinaciones sensibles de permisos, `targetSdk` obsoleto, `FLAG_DEBUGGABLE`, origen *sideload* y consulta opcional por hash sin subir archivos.
- **Limpieza y Juegos:**
  - **Modo Juegos Nativo (`GameBoosterRepository`):** Activa `WifiLock` de baja latencia (liberado automáticamente en `ON_STOP`), acceso rápido a *No Molestar* y guías ADB copiables AOT + GameManager.
  - **Limpiador SAF + Duplicados Exactos (`DuplicateFileFinder`):** Escanea la carpeta autorizada (`OpenDocumentTree`) detectando basura segura (con verificación estricta anti-pérdida de datos que nunca marca como vacía una carpeta no legible o truncada), **duplicados exactos por tamaño → 8 KB → SHA-256**, borrado parcial exacto por URI y mapa de carpetas pesadas.
  - **Gestor de Apps y Guía UAD-NG (`UadSafetyCatalog`):** Clasifica paquetes por nivel de seguridad (*Recomendado / Precaución / Crítico*) con escudo anti-bootloop y guía ADB copiable.
- **Ficha y GPU:** Inspector nativo de **Pantalla**, **Códecs de hardware**, **Widevine DRM (`L1/L3`)**, **Cámaras reales (`Camera2`)**, ZRAM y frecuencias CPU.

### 2. Herramientas (`SensorsScreen` — 4 sub-secciones limpias sin relleno)
- **Utilidades:** Linterna LED (**Fija / SOS / Estrobo**) + Quick Settings Tile, expulsión acústica de agua/polvo (165 Hz) y prueba estéreo con sincronización segura de `AudioTrack`, y **Sonómetro Ambiental (dB)** en RAM con espectro de 18 barras.
- **QR / Barras (CameraX + ZXing 100 % Offline):** Escaneo en vivo con marco guía, linterna y ciclo de vida seguro de `analysisExecutor`, decodificación submuestreada desde galería (`QrImageDecodeSupport` anti-OOM), parser `WIFI:S:...` con soporte de escapes RFC (`QrPayloadParsers`), ocultamiento visual, portapapeles protegido (`EXTRA_IS_SENSITIVE`) y redacción automática antes de guardar en SQLite, confirmación explícita para enlaces de riesgo ALTO, bloqueo de URLs malformadas, barras invertidas, IPs ofuscadas (decimal/hex/abreviada), `data:/content:/vbscript:` y códigos USSD directos o codificados (`tel:*%23`), más **auditoría anti-phishing** (`http://`, IPv4/IPv6, Punycode/Unicode, `@`, acortadores, `.apk`).
- **Sensores:** **Detector de Metales** calibrable a `0 µT`, **Luxómetro**, **Barómetro/Altímetro**, acelerómetro, **Brújula 3D fluida** y **Nivel de Burbuja háptico**.
- **GPS:** Coordenadas GNSS en vivo, mosaicos Bento satelitales, clima hiperlocal acotado en bytes sin redirecciones ciegas e inventario deduplicado de chips físicos.

### 3. Internet (`NetworkScreen` — 3 sub-secciones equilibradas estilo WiFiman)
- **Estado:** Conectividad reactiva (`NetworkCallback` + `FLAG_INCLUDE_LOCATION_INFO`), **SSID y MAC Router (BSSID) reales**, **Modo 100 % Offline** (insensible a mayúsculas en URLs), Wi-Fi 6E/7 con Sparkline RSSI, red móvil 4G/5G/dBm e IP pública manual validada.
- **Pruebas:** Calidad rápida, velocidad HTTPS (2 MB en RAM con límite de duración y sin redirecciones automáticas), Ping, DNS y auditoría **HTTPS TLS X.509** con validación estricta IPv4 y notificaciones de estado en español bajo `TaskOrchestrator`.
- **Red Local Enriquecida (`LanDeviceDiscoveryEngine`):** Descubre nombre real, tipo de equipo (*Windows, iPhone/Mac, Smart TV, Router, Impresora, IoT*), **MAC física y fabricante OUI** combinando **NetBIOS NBSTAT (UDP 137)**, **SSDP/UPnP endurecido** (estrictamente limitado a la subred local activa y misma IP emisora, anti-CRLF, acotado en bytes y con límite de reloj anti *slow-drip*), **mDNS Bonjour (UDP 5353)**, banner HTTP acotado y 16 puertos TCP.

### 4. Historial, Notificaciones Nivel Google (`SystemNotificationHelper`) y Widget
- **SQLite v2 en modo WAL** con paginación por defecto (`200`), retención transaccional automática (`500` registros), exportación completa verificada (**PDF A4**, **CSV endurecido** y **JSON** con comprobación real de flujo SAF) y techo estricto de payload tras escape (`128 KB`).
- **Notificaciones Nativas Estándar Google (Material 3 / Android 14–16, 100 % en español):** Ícono monocromo oficial 24 dp (`ic_stat_nexttools`), acento semántico por severidad, privacidad en pantalla bloqueada (`VISIBILITY_PRIVATE`), 3 canales calibrados (*Alertas de seguridad y batería*, *Tareas en curso* silenciosas con barra de progreso y botón *Cancelar*, y *Resultados y reportes* agrupados con expiración automática), conciencia de primer plano para evitar ruido en acciones instantáneas, `InboxStyle` en hallazgos del Escudo APK y Red Local, deep-linking directo a cada sub-pestaña y acciones en línea (**Ver**, **Abrir**, **Compartir**, **Silenciar 1 h**).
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
| **Cámara / Códigos / AOT** | CameraX `1.4.2` + ZXing Core `3.5.3` + ProfileInstaller `1.4.1` + Baseline Profile Plugin `1.5.0` |
| **Pruebas UI / Benchmarks** | JUnit4 + Compose Test Rule (`androidTest`) + Macrobenchmark `1.5.0` (`NextToolsMacrobenchmarkTest`) |
| **Calidad / Análisis Estático** | Detekt `2.0.0-alpha.8` (`config/detekt/detekt.yml`) + Android Lint + `ArchitectureStandardsTest` (`≤ 450` líneas) |
| **Versión de la app** | `2.3.3` (`versionCode = 14`) |
| **Estándares oficiales** | [`CODING_STANDARDS.md`](CODING_STANDARDS.md) (`≤ 450` líneas `.kt`) · [`UI_DESIGN_STANDARDS.md`](UI_DESIGN_STANDARDS.md) |

```bash
# Puerta integral de calidad, seguridad y rendimiento (Detekt + tests + Lint + verificación Baseline Profile):
./gradlew verifyPerformanceAndQuality
# Auditoría automatizada completa de CI (Detekt + R8 Release + verificación binaria de baseline.prof y .so):
./scripts/verify-baseline-and-startup.sh --ci
# Ejecución periódica de Macrobenchmarks (Startup TTID/TTFD + Frame Timing 120 FPS) con dispositivo/emulador ADB:
./scripts/verify-baseline-and-startup.sh --device
# Equivalente directo vía Gradle (requiere dispositivo/emulador conectado):
./gradlew runPeriodicStartupBenchmark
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

Los artefactos compilados se generan en `app/build/outputs/apk/release/` (optimizado con R8 Full Mode, reducción estricta de recursos `keep.xml`, `localeFilters` `es/en`, eliminación de logs/StrictMode, protección explícita de Compose, CameraX Quirks y librerías JNI `.so`, y `assets/dexopt/baseline.prof`, `2.00 MB`) y `app/build/outputs/apk/debug/app-debug.apk`.

### Descarga verificada desde GitHub Actions (Firma e Integridad SHA-256)

El flujo `.github/workflows/android-ci.yml` ejecuta pruebas, Lint, verificación criptográfica de firma (`apksigner verify --verbose --print-certs`) y cálculo de integridad `SHA-256` en cada `push` a `main`, etiqueta `v*` o ejecución manual (`workflow_dispatch`):

- **`nexttools-debug-instalable-apk`:** Contiene `app-debug.apk` firmado y listo para instalar en teléfono, junto con `SHA256SUMS_DEBUG.txt` y `FIRMA_Y_SHA256_DEBUG.txt`.
- **`nexttools-release-firmado-apk` (producción R8):** Se genera y firma automáticamente si defines los 4 secretos del repositorio en *Settings → Secrets and variables → Actions*:
  - `NEXTTOOLS_KEYSTORE_BASE64` (contenido del archivo `.jks`/`.keystore` codificado en Base64)
  - `NEXTTOOLS_KEYSTORE_PASSWORD`
  - `NEXTTOOLS_KEY_ALIAS`
  - `NEXTTOOLS_KEY_PASSWORD`
- El keystore temporal se borra siempre al terminar (`shred -u` / `rm -f`), y la pestaña **Summary** del workflow muestra el `SHA-256` del archivo `.apk` y la huella `SHA-256` del certificado firmante para verificar la integridad antes de instalar.
- **Verificación periódica de Baseline Profile y Startup (`.github/workflows/baseline-profile-performance.yml`):** Se ejecuta automáticamente cada lunes (`06:00 UTC`) o bajo demanda (`workflow_dispatch`) corriendo `./scripts/verify-baseline-and-startup.sh --ci` (Detekt, pruebas, R8, verificación binaria de `assets/dexopt/baseline.prof` y librerías `.so`), y ofrece un trabajo opcional en emulador Android API 34 con KVM para ejecutar `NextToolsMacrobenchmarkTest` y publicar los reportes JSON de `TTID`, `TTFD` y `FrameTiming`.
- **Alternativa en la nube (Codemagic):** El archivo raíz `codemagic.yaml` incluye los flujos `nexttools-android-instalable` (Detekt, tests, verificación Baseline Profile y Debug firmado listo para descargar al teléfono sin secretos) y `nexttools-android-release-firmado` (Detekt, Release R8 oficial y auditoría binaria de Baseline Profile mediante el grupo `nexttools_signing` con limpieza garantizada vía `trap`).


