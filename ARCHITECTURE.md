# Arquitectura Técnica — NextTools v2.3.0

Este documento describe la arquitectura oficial por capas, el núcleo de concurrencia y caché, los módulos de mantenimiento activo y las salvaguardas inmutables de **NextTools** (`com.nexttools.app`).

> **Regla Inmutable de Ingeniería:** Toda contribución o evolución de NextTools debe cumplir obligatoriamente las normas establecidas en [`CODING_STANDARDS.md`](CODING_STANDARDS.md), incluyendo el límite estricto de **≤ 450 líneas por archivo `.kt`** verificado automáticamente por la prueba unitaria `ArchitectureStandardsTest`.

---

## 1. Principios Arquitectónicos (Estándar Oficial Android UDF)

- **Separación estricta por capas (`core/` · `domain/` · `data/` · `ui/`):** Ninguna pantalla ni ViewModel instancia repositorios manualmente ni mezcla lógica de E/S o shell; todo se inyecta de forma centralizada desde `AppContainer` alojado en `NextToolsApplication`.
- **Unidirectional Data Flow (UDF) con 6 ViewModels modulares:** El antiguo ViewModel monolítico fue desmantelado en 6 ViewModels pequeños y especializados (`NextToolsViewModel`, `HardwareMaintenanceViewModel`, `StorageAndSecurityViewModel`, `ToolsSensorsViewModel`, `NetworkDiagnosticsViewModel`, `RecordsHistoryViewModel`) con `StateFlow` inmutable (`@Immutable`).
- **Concurrencia sin procesos colgados (`TaskOrchestrator`):** Toda tarea pesada (escaneo SAF, antivirus SHA-256, pruebas de red, LAN, comandos Root/ADB, exportación PDF/CSV/JSON) corre bajo carriles exclusivos (`TaskLane`) serializados con `Mutex`, timeout duro (`withTimeout`), reintento con backoff exponencial acotado, `runSuspendCatching` (nunca silencia `CancellationException`) y cancelación determinística por carril o en `ON_STOP`.
- **Caché LRU acotada con TTL (`TtlLruCache`):** Evita recalcular hashes SHA-256 de APKs sin cambios (`packageName:lastUpdateTime`) y libera memoria automáticamente ante eventos de presión del sistema (`NextToolsApplication.onTrimMemory()` / `onLowMemory()`).
- **Auditoría en desarrollo (`StrictMode`) y Privacidad 100 % Offline:** `NextToolsApplication` activa `StrictMode` en compilaciones debug; las búsquedas en VirusTotal se hacen solo por hash SHA-256 bajo clic explícito (jamás sube APKs ni abre puertos a la escucha).

---

## 2. Estructura Modular del Proyecto (100 % ≤ 450 líneas por archivo)

```text
/
├── .github/workflows/android-ci.yml              # Pipeline CI oficial (<= 450 líneas, tests, Lint y APK R8)
├── CODING_STANDARDS.md                           # Estándar inmutable de arquitectura y límite <= 450 líneas
├── UI_DESIGN_STANDARDS.md                        # Estándar oficial de densidad visual, movimiento y cero zonas vacías
├── README.md / ARCHITECTURE.md / MEMORY.md       # Documentación viva sincronizada en español
│   ├── gradle/libs.versions.toml                     # Compose BOM 2026.03.01, CameraX 1.4.2, ZXing 3.5.3, ProfileInstaller 1.4.1
└── app/
    ├── build.gradle.kts                          # v2.3.0 (versionCode = 11), R8 + ShrinkResources + exigencia keystore en bundleRelease
    └── src/
        ├── main/
        │   ├── AndroidManifest.xml               # allowBackup=false, CAMERA opcional, sin KILL_BACKGROUND_PROCESSES
        │   ├── baseline-prof.txt                 # Perfil base AOT para compilación anticipada tras instalación
        │   └── kotlin/com/nexttools/app/
        │       ├── NextToolsApplication.kt       # AppContainer, StrictMode (debug) y onTrimMemory()
        │       ├── MainActivity.kt               # Edge-to-Edge + Material 3 Dynamic Color + App Shortcuts nativos
        │       ├── Navigation.kt                 # Buscador rápido TopBar + barras auto-ocultables + ON_STOP
        │       ├── core/
        │       │   ├── execution/TaskOrchestrator.kt  # Carriles Mutex, timeout duro, backoff y cancelación
        │       │   ├── cache/TtlLruCache.kt           # Caché LRU + TTL acotada y purgable
        │       │   ├── notification/SystemNotificationHelper.kt # Canales nativos Android + anti-spam
        │       │   └── di/AppContainer.kt             # Contenedor central de dependencias
        │       ├── domain/
        │       │   ├── model/SystemModels.kt          # Modelos @Immutable principales + dynamicColorEnabled
        │       │   ├── model/SecurityStorageModels.kt # Modelos @Immutable Auditoría APK, Duplicados y Modo Juegos
        │       │   └── insights/HumanInsightsEngine.kt
        │       ├── data/
        │       │   ├── hardware/                      # HardwareRepository (100% APIs públicas), BatteryTelemetryMath, DeviceCapabilitiesRepository
        │       │   ├── scanner/                       # BarcodeSecurityAnalyzer (ZXing offline + auditor anti-phishing)
        │       │   ├── security/                      # AppSecurityScannerRepository (Auditor Privacidad APK + Trackers + SHA-256)
        │       │   ├── storage/                       # StorageCleanerRepository (borrado SAF por URI exacto), DuplicateFileFinder, DiagnosticDatabase, PdfReportGenerator, AlertPreferencesRepository
        │       │   ├── governance/                    # SystemGovernanceRepository (sin su), UadSafetyCatalog, GameBoosterRepository, HardwareActuatorController
        │       │   ├── sensors/                       # SensorsRepository (HandlerThread), AudioMeterRepository (RAM)
        │       │   └── network/                       # NetworkRepository, NetworkDiagnosticsProbes (sin redirección ciega), LanDeviceDiscoveryEngine, LanVendorAndProtocolParser
        │       └── ui/
        │           ├── NextToolsViewModel.kt          # Navegación global, subTabRequest, Modo Offline y háptica
        │           ├── navigation/NavigationTabPages.kt # Aislamiento de recolección StateFlow por página a 120 FPS
        │           ├── viewmodel/                     # HardwareMaintenanceVM, StorageAndSecurityVM, ToolsSensorsVM, NetworkDiagnosticsVM, RecordsHistoryVM
        │           ├── components/                    # GlassPrimitives (drawWithCache), QuickToolSearchSheet, QrScannerResultCards, MetricControls, ChartsAndWaves, SensorGauges, HardwareCheckDialog, NextToolsIcons (M3 Extended)
        │           └── screens/                       # HardwareScreen (+4 sub-pestañas LazyColumn reciclable), SensorsScreen (+Utilidades/QR/Sensores/GPS), NetworkScreen, RecordsScreen
        ├── test/kotlin/com/nexttools/app/
        │   ├── ArchitectureStandardsTest.kt           # Guardia automática <= 450 líneas + pruebas core/seguridad/juegos
        │   ├── NextToolsSecurityAndMathTest.kt        # 14 pruebas unitarias de seguridad, red, CSV y telemetría
        │   └── NextToolsPlayStoreAndScannerTest.kt    # 4 pruebas de Escáner QR anti-phishing, SAF parcial, Buscador y Play Store
        └── androidTest/kotlin/com/nexttools/app/NextToolsScreensTest.kt
```

---

## 3. Motores Activos Integrados en v2.0.0

1. **Antivirus y Auditor de Seguridad APK 100 % Offline (`AppSecurityScannerRepository`):**
   - Calcula SHA-256 en streaming por bloques de 64 KB (bajo consumo de RAM) y lo almacena en `TtlLruCache` indexado por `packageName:lastUpdateTime`.
   - Evalúa combinaciones tóxicas de permisos (Accesibilidad + SMS/Overlay/Instalación), origen *sideload*, certificado de depuración, firmas de rastreadores/SDKs embebidos y coincidencias locales de firmas conocidas (incluyendo EICAR).
   - Permite consultar únicamente el hash SHA-256 en VirusTotal sin subir jamás el archivo del usuario.
2. **Buscador de Duplicados Exactos y Mapa de Carpetas (`DuplicateFileFinder`):**
   - Motor en 3 etapas inspirado en *SD Maid SE*: agrupa por tamaño → compara hash parcial de 8 KB → verifica igualdad exacta mediante SHA-256 completo sobre el árbol SAF autorizado, evitando lecturas innecesarias de disco.
   - Calcula espacio recuperable real y construye el mapa de subcarpetas más pesadas.
3. **Modo Juegos Real y Debloater UAD-NG (`GameBoosterRepository` + `UadSafetyCatalog`):**
   - **Sin Root:** Activa `WifiLock` de baja latencia (`WIFI_MODE_FULL_LOW_LATENCY`), acceso rápido a *No Molestar* y genera scripts ADB validados (`cmd package compile -m speed-profile -f` + `cmd game mode performance`) y comandos reversibles de desactivación estilo UAD-NG.
   - **Con Root:** Ejecuta compilación AOT real y perfiles seguros con `Process.waitFor(...)` + `destroyForcibly()` y blindaje anti-inyección / anti-bootloop.

---

## 4. Controles de Seguridad y Carga Cero

- **Guardia automatizada de arquitectura:** `ArchitectureStandardsTest` impide que la suite de pruebas pase si cualquier archivo `.kt` en `app/src/main/kotlin` supera las 450 líneas.
- **Blindaje anti-inyección y anti-bootloop (`UadSafetyCatalog`):** Toda operación Root o generación de script ADB valida la regex estricta de paquete Android y la lista de componentes críticos del sistema antes de construir o ejecutar comandos.
- **Cierre determinístico en `ON_STOP` y `onCleared`:** Se cancelan los carriles activos (`STORAGE`, `SECURITY`, `NETWORK`) y se liberan `WifiLock`, `AudioRecord`, `AudioTrack`, `CameraManager` y procesos de subshell con `destroyForcibly()`.
