# Arquitectura Técnica — NextTools v2.3.3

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
├── .github/workflows/android-ci.yml              # Pipeline CI oficial (wrapper-validation, verifyPerformanceAndQuality, Detekt, <= 450 líneas, Lint, firma apksigner, SHA-256 y entrega Release/Debug)
├── .github/workflows/baseline-profile-performance.yml # Auditoría semanal (cron lunes 06:00 UTC) y manual de Baseline Profile, Detekt, R8 y Macrobenchmark opcional en emulador API 34
├── codemagic.yaml                                # Pipeline alternativo en la nube (Codemagic gratuito mac_mini_m2 + JDK 21: Detekt, tests, Baseline Profile, APK instalable/Release y SHA-256)
├── config/detekt/detekt.yml                      # Reglas de análisis estático Detekt 2.0 (arquitectura Android/Compose, complejidad, corrutinas, rendimiento y estilo)
├── scripts/verify-baseline-and-startup.sh        # Script CI/local (--ci y --device) para validar Detekt, Baseline Profile, R8 y resumir métricas JSON de Startup/FrameTiming
├── build.gradle.kts                              # Plugins raíz (AGP, Kotlin, Compose, BaselineProfile, Detekt 2.0) y tareas agregadas verifyPerformanceAndQuality / runPeriodicStartupBenchmark
├── CODING_STANDARDS.md                           # Estándar inmutable de arquitectura y límite <= 450 líneas
├── UI_DESIGN_STANDARDS.md                        # Estándar oficial de densidad visual, movimiento y cero zonas vacías
├── README.md / ARCHITECTURE.md / MEMORY.md       # Documentación viva sincronizada en español
├── gradle/libs.versions.toml                     # Compose BOM 2026.03.01, Core SplashScreen 1.2.0, CameraX 1.4.2, ZXing 3.5.3, ProfileInstaller 1.4.1, Baseline Profile & Macrobenchmark 1.5.0, Detekt 2.0.0-alpha.8
├── baselineprofile/                              # Módulo com.android.test para generación de perfiles AOT y Macrobenchmarks (arranque + 120 FPS)
│   ├── build.gradle.kts                          # Plugin androidx.baselineprofile + targetProjectPath = ":app"
│   └── src/main/kotlin/com/nexttools/app/baselineprofile/
│       ├── BaselineProfileGenerator.kt           # Generador Baseline + Startup Profile con UiAutomator sobre flujos críticos
│       └── NextToolsMacrobenchmarkTest.kt        # Suite oficial Macrobenchmark: StartupTimingMetric (TTID/TTFD frío/caliente) y FrameTimingMetric (scroll + Pager 120 FPS)
└── app/
    ├── build.gradle.kts                          # v2.3.3 (versionCode = 14), plugin androidx.baselineprofile (dexLayoutOptimization + mergeIntoMain), tarea verifyBaselineProfilePackaging, localeFilters (es/en), R8 + ShrinkResources estricto
    ├── proguard-rules.pro                        # Reglas R8 Full Mode (-repackageclasses, -allowaccessmodification, Compose/ViewModel/Parcelable/JNI/.so, CameraX Quirks/ImageProcessingUtil/SurfaceUtil, Startup/ProfileInstaller, ZXing)
    └── src/
        ├── main/
        │   ├── AndroidManifest.xml               # Theme.NextTools.Starting en MainActivity, allowBackup=false, CAMERA opcional, sin KILL_BACKGROUND_PROCESSES
        │   ├── baseline-prof.txt                 # Perfil base AOT para arranque instantáneo, SplashScreen y animaciones Compose a 120 FPS
        │   ├── startup-prof.txt                  # Startup Profile para optimización DEX de clases de arranque (dexLayoutOptimization)
        │   ├── res/drawable/ic_splash_logo.xml   # Monograma vectorial 288dp NT adaptado a modo claro y oscuro (values/ y values-night/)
        │   ├── res/values[-night]/themes.xml     # Theme.NextTools.Starting (Theme.SplashScreen) -> postSplashScreenTheme=Theme.NextTools sin destellos
        │   ├── res/raw/keep.xml                  # tools:shrinkMode="strict" protegiendo iconos adaptativos, splash, notificaciones, widget y tile
        │   └── kotlin/com/nexttools/app/
        │       ├── NextToolsApplication.kt       # AppContainer, StrictMode (debug) y onTrimMemory()
        │       ├── MainActivity.kt               # AndroidX Core SplashScreen (installSplashScreen + salida 120 FPS), ReportDrawnWhen (TTFD), Edge-to-Edge dinámico por tema y App Shortcuts
        │       ├── Navigation.kt                 # Contenedor MainNavigation con Pager 120 FPS, selector rápido de tema, buscador y ciclo de vida ON_STOP
        │       ├── core/
        │       │   ├── execution/TaskOrchestrator.kt  # Carriles Mutex, registro atómico multijob (CoroutineStart.LAZY), timeout y cancelación total
        │       │   ├── cache/TtlLruCache.kt           # Caché LRU + TTL acotada y purgable
        │       │   ├── notification/SystemNotificationHelper.kt # Estándar Google: 3 canales, ic_stat_nexttools, VISIBILITY_PRIVATE, progreso, InboxStyle y deep-link
        │       │   ├── notification/NotificationPolicyAndModels.kt # Destinos deep-link, política de primer plano, enfriamiento/silencio y traductor al español
        │       │   ├── notification/NotificationActionReceiver.kt # Receptor no exportado para acciones en línea ("Silenciar 1 h" y "Cancelar")
        │       │   └── di/AppContainer.kt             # Contenedor central de dependencias
        │       ├── domain/
        │       │   ├── model/SystemModels.kt          # Modelos @Immutable principales + ThemePreference (Sistema/Claro/Oscuro) y dynamicColorEnabled
        │       │   ├── model/SecurityStorageModels.kt # Modelos @Immutable Auditoría APK, Duplicados y Modo Juegos
        │       │   └── insights/HumanInsightsEngine.kt
        │       ├── data/
        │       │   ├── hardware/                      # HardwareRepository (100% APIs públicas), BatteryTelemetryMath, DeviceCapabilitiesRepository
        │       │   ├── scanner/                       # BarcodeSecurityAnalyzer, QrPayloadParsers (Wi-Fi/IP ofuscada/porcentaje) y QrImageDecodeSupport
        │       │   ├── security/                      # AppSecurityScannerRepository (firmas SDK precisas sin falsos positivos + historial de firmas)
        │       │   ├── storage/                       # StorageCleanerRepository (anti-pérdida de datos SAF), DuplicateFileFinder, DiagnosticDatabase, PdfReportGenerator, AlertPreferencesRepository (StateFlow en RAM)
        │       │   ├── governance/                    # SystemGovernanceRepository (sin su), UadSafetyCatalog, GameBoosterRepository, HardwareActuatorController (AudioTrack sincronizado)
        │       │   ├── sensors/                       # SensorsRepository (HandlerThread + clima acotado), AudioMeterRepository (RAM)
        │       │   └── network/                       # NetworkRepository (validación IPv4), NetworkDiagnosticsProbes (errores en español + deadline), LanDeviceDiscoveryEngine (SSDP por subred + anti slow-drip), LanVendorAndProtocolParser
        │       └── ui/
        │           ├── NextToolsViewModel.kt          # Navegación global, subTabRequest, preferencia de tema y configFlow reactivo sin carreras
        │           ├── theme/                         # Color.kt, Type.kt (escala M3 completa), Theme.kt (LocalNextToolsDarkTheme + animateColorScheme 260 ms) y NextToolsMotion.kt (tokens EmphasizedDecelerate/Accelerate + spring M3)
        │           ├── navigation/                    # NavigationBars.kt (TopBar con selector rápido de tema animado + BottomDock opaco animado) y NavigationTabPages.kt (aislamiento 120 FPS)
        │           ├── viewmodel/                     # HardwareMaintenanceVM, StorageAndSecurityVM, ToolsSensorsVM, NetworkDiagnosticsVM, RecordsHistoryVM
        │           ├── components/                    # GlassPrimitives (drawWithCache + adaptiveListContentPadding), CollapsibleCards (CollapsibleGlassCard con updateTransition M3 Expressive), MetricControls (MetricKeyValueRow, AdaptiveActionRow y ExpandableTechnicalSection con movimiento Emphasized), QuickToolSearchSheet, QrScannerResultCards, ChartsAndWaves, SensorGauges, HardwareCheckDialog, NextToolsIcons
        │           └── screens/                       # Pantallas Material 3 "Dato primero" con acordeones colapsables y espacios en blanco holgados: HardwareScreen (+Salud/SettingsCard con SingleChoiceSegmentedButtonRow/Escudo/Limpieza/MaintenanceCards/Ficha Bento+Acordeones), SensorsScreen (+Utilidades/QR/Sensores/GPS), NetworkScreen (+LAN), RecordsScreen
        ├── test/kotlin/com/nexttools/app/
        │   ├── ArchitectureStandardsTest.kt           # Guardia automática <= 450 líneas + pruebas core/seguridad/juegos/selector de tema/movimiento Material 3
        │   ├── NextToolsSecurityAndMathTest.kt        # 14 pruebas unitarias de seguridad, red, CSV y telemetría
        │   ├── NextToolsPlayStoreAndScannerTest.kt    # 4 pruebas de Escáner QR anti-phishing, SAF parcial, Buscador y Play Store
        │   ├── ProductionSecurityHardeningTest.kt     # 6 pruebas de endurecimiento SSDP, lectura acotada, QR/USSD/Wi-Fi, galería anti-OOM y SQLite
        │   └── CriticalAuditRegressionTest.kt         # 7 pruebas adversariales de SAF, QR bypasses, concurrencia TaskOrchestrator, SQLite escape, notificaciones en español, SDKs y slow-drip
        └── androidTest/kotlin/com/nexttools/app/
            ├── NextToolsScreensTest.kt                # Pruebas instrumentadas JUnit4 + Compose Test Rule de pantallas, sub-pestañas, filtros, diálogos y buscador
            └── NextToolsMainNavigationTest.kt         # Pruebas E2E sobre MainActivity: dock 4 pestañas, chip Modo Offline y navegación desde Buscador Rápido
```

---

## 3. Motores Activos Integrados

1. **Auditor de Privacidad, Permisos y Firmas APK 100 % Offline (`AppSecurityScannerRepository`):**
   - Calcula SHA-256 en streaming por bloques de 64 KB (bajo consumo de RAM) y lo almacena en `TtlLruCache` indexado por `packageName:lastUpdateTime`.
   - Evalúa combinaciones tóxicas de permisos (Accesibilidad + SMS/Overlay/Instalación), origen *sideload*, historial completo de certificados de depuración, rutas reales de SDKs rastreadores (descartando recursos `res/`) y coincidencias locales SHA-256.
   - Permite consultar únicamente el hash SHA-256 en VirusTotal sin subir jamás el archivo del usuario.
2. **Buscador de Duplicados Exactos y Mapa de Carpetas (`DuplicateFileFinder`):**
   - Motor en 3 etapas inspirado en *SD Maid SE*: agrupa por tamaño → compara hash parcial de 8 KB → verifica igualdad exacta mediante SHA-256 completo sobre el árbol SAF autorizado, evitando lecturas innecesarias de disco.
   - Calcula espacio recuperable real y construye el mapa de subcarpetas más pesadas.
3. **Modo Juegos Nativo y Guía UAD-NG (`GameBoosterRepository` + `UadSafetyCatalog`):**
   - Activa `WifiLock` de baja latencia (`WIFI_MODE_FULL_LOW_LATENCY`), acceso rápido a *No Molestar* y genera scripts ADB validados (`cmd package compile -m speed-profile -f` + `cmd game mode performance`) y comandos reversibles de desactivación estilo UAD-NG con escudo anti-bootloop.

---

## 4. Controles de Seguridad, Integridad y Carga Cero

- **Guardia automatizada de arquitectura:** `ArchitectureStandardsTest` impide que la suite de pruebas pase si cualquier archivo `.kt` en `app/src/main/kotlin` supera las 450 líneas.
- **Protección anti-pérdida de datos y concurrencia nativa:** `StorageCleanerRepository` solo marca una carpeta como `CARPETA_VACIA` cuando el cursor SAF se abre sin errores y completa el recorrido con 0 entradas; `HardwareActuatorController` serializa el audio con `Mutex` y restringe `AudioTrack.release()` exclusivamente al hilo propietario; `TaskOrchestrator` registra múltiples trabajos por carril con `CoroutineStart.LAZY` para que `cancelLane`/`cancelAll` nunca pierdan referencias.
- **Notificaciones estándar Google Android (100 % en español, cero spam):** `SystemNotificationHelper` + `NotificationActionReceiver` usan el ícono monocromo oficial `ic_stat_nexttools` (24 dp), 3 canales calibrados (`HIGH` alertas críticas, `LOW` progreso silencioso con botón *Cancelar*, `DEFAULT` resultados agrupados con expiración), `VISIBILITY_PRIVATE`, conciencia de primer plano (`NextToolsApplication`) para no spammear acciones inmediatas ni cancelaciones, `InboxStyle` en Escudo APK/LAN, botones *Abrir*/*Compartir* en reportes exportados, *Silenciar 1 h* en alertas preventivas y deep-linking exacto por sub-pestaña.
- **Blindaje de red, escáner QR y widget:** `LanDeviceDiscoveryEngine` exige la subred local activa + límite de reloj anti *slow-drip*; `BarcodeSecurityAnalyzer` + `QrPayloadParsers` bloquean URLs malformadas, barras invertidas, IPs ofuscadas y USSD directos o `%23`; `QrBarcodeScannerTab` gestiona `analysisExecutor` dentro de `DisposableEffect(lifecycleOwner)`; `NextToolsWidgetProvider` limita refrescos externos a 1 cada 2 s.
- **Estabilidad de disco y memoria:** `AlertPreferencesRepository` mantiene `StateFlow` en RAM sin lecturas en hilo principal ni carreras de arranque; `DiagnosticDatabase` garantiza `length <= maxChars` tras escape JSON y expone exportación completa (`getAllRecordsForExport()`) verificando que `openOutputStream(uri)` no sea nulo.
- **Análisis estático Kotlin (`Detekt 2.0`), blindaje R8 Full Mode y auditoría periódica de arranque:** `config/detekt/detekt.yml` valida complejidad, corrutinas, excepciones, rendimiento y estilo (`0` incidencias en `:app` y `:baselineprofile`); `app/proguard-rules.pro` mantiene el binario Release en `2.00 MB` protegiendo explícitamente `ViewModel`, `Parcelable`, `PathIteratorPreApi34Impl`/`ConicConverter`, `CameraX` (`Quirk`, `QuirkSettingsLoader`, `Camera2Config$DefaultProvider`, `PreviewView`, `ImageProcessingUtil`, `SurfaceUtil`), `androidx.startup.Initializer`, `ProfileInstaller`, `AndroidDispatcherFactory` y métodos JNI `native`; y `:app:verifyBaselineProfilePackaging` + `scripts/verify-baseline-and-startup.sh` + `.github/workflows/baseline-profile-performance.yml` verifican semanalmente el empaquetado de `baseline.prof`, `baseline.profm`, las librerías `.so` y los Macrobenchmarks de inicio.
