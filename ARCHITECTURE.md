# Arquitectura Técnica — NextTools v2.4.1

Este documento describe la arquitectura oficial por capas, el núcleo de concurrencia y caché, los módulos de mantenimiento activo y las salvaguardas inmutables de **NextTools** (`com.nexttools.app`).

> **Regla Inmutable de Ingeniería:** Toda contribución o evolución de NextTools debe cumplir obligatoriamente las normas establecidas en [`CODING_STANDARDS.md`](CODING_STANDARDS.md), incluyendo el límite estricto de **≤ 450 líneas por archivo `.kt`** verificado automáticamente por la prueba unitaria `ArchitectureStandardsTest`.

---

## 1. Principios Arquitectónicos (Estándar Oficial Android UDF)

- **Separación estricta por capas (`core/` · `domain/` · `data/` · `ui/`):** Ninguna pantalla ni ViewModel instancia repositorios manualmente ni mezcla lógica de E/S o shell; todo se inyecta de forma centralizada desde `AppContainer` alojado en `NextToolsApplication`.
- **Unidirectional Data Flow (UDF) con 7 ViewModels modulares:** El estado se separa en 7 ViewModels especializados (`NextToolsViewModel`, `HardwareMaintenanceViewModel`, `PrivilegeAndPowerViewModel`, `StorageAndSecurityViewModel`, `ToolsSensorsViewModel`, `NetworkDiagnosticsViewModel`, `RecordsHistoryViewModel`) con `StateFlow` inmutable (`@Immutable`).
- **Concurrencia resiliente, anti-OOM y gobernador adaptativo de recursos (`TaskOrchestrator` + `ResourceBudgetGovernor` + `ExecutionResilience`):** Toda tarea pesada o privilegiada corre bajo 6 carriles exclusivos (`TaskLane`, con marca `isHeavy`) con límite dinámico global de concurrencia (`2` en modo `NORMAL`, `1` en `CONSERVATIVE`, `0` en `EMERGENCY_THROTTLE`), pausas cooperativas en escaneos largos (`cooperativeThrottleCheck`), contención segura de `OutOfMemoryError` + `CoroutineExceptionHandler` (limpieza inmediata de cachés y notificación sin cierre forzoso), cancelación graduada ante `onTrimMemory(level)` / `onLowMemory()`, guardia de limpieza en `UncaughtExceptionHandler`, watchdog de timeout real, clasificador forense (`FailureClassifier`), auto-reparación (`onBeforeRetry`), `Circuit Breaker`, `ProcessWatchdogExecutor` anti-deadlock y cancelación en `ON_STOP`.
- **Caché LRU acotada con TTL (`TtlLruCache`) y Lenguaje Cotidiano (`HumanFriendlyLabels`):** Evita recalcular hashes SHA-256 de APKs sin cambios, purga automáticamente ante presión de memoria y traduce toda métrica técnica de radio, procesador, batería y errores de red a español cotidiano para usuarios no técnicos.
- **Auditoría en desarrollo (`StrictMode`) y Privacidad 100 % Offline:** `NextToolsApplication` activa `StrictMode` en compilaciones debug; las búsquedas en VirusTotal se hacen solo por hash SHA-256 bajo clic explícito (jamás sube APKs ni abre puertos a la escucha).

---

## 2. Estructura Modular del Proyecto (100 % ≤ 450 líneas por archivo)

```text
/
├── .github/workflows/android-ci.yml              # Pipeline CI oficial (wrapper-validation, verifyPerformanceAndQuality, Detekt, <= 450 líneas, Lint, firma apksigner, SHA-256 y entrega Release/Debug)
├── .github/workflows/baseline-profile-performance.yml # Auditoría semanal (cron lunes 06:00 UTC) y manual de Baseline Profile, Detekt, R8 y Macrobenchmark opcional en emulador API 34
├── codemagic.yaml                                # Pipeline alternativo en la nube (Codemagic gratuito mac_mini_m2 + JDK 21: Detekt, tests, Baseline Profile, APK instalable/Release y SHA-256)
├── config/detekt/detekt.yml                      # Reglas de análisis estático Detekt 2.0 (arquitectura Android/Compose, complejidad, corrutinas, rendimiento y estilo)
├── scripts/verify-baseline-and-startup.sh        # Script CI/local (--ci, --device y --theme-trace) para validar Detekt, Baseline Profile, R8 y resumir métricas JSON de Startup/FrameTiming/Perfetto 120 FPS
├── build.gradle.kts                              # Plugins raíz (AGP, Kotlin, Compose, BaselineProfile, Detekt 2.0) y tareas agregadas verifyPerformanceAndQuality / runPeriodicStartupBenchmark / runThemeTransitionBenchmark
├── CODING_STANDARDS.md                           # Estándar inmutable de arquitectura, límite <= 450 líneas y obligación de documentar optimizaciones de compilado
├── BUILD_AND_OPTIMIZATION_STANDARDS.md           # Guía inmutable de requisitos SDK/NDK/CMake (Swappy JNI), firma R8, Baseline Profiles y checklist previo a GitHub
├── UI_DESIGN_STANDARDS.md                        # Estándar oficial de densidad visual, espaciado NextToolsSpacing, formas uniformes y movimiento 120 FPS
├── README.md / ARCHITECTURE.md / MEMORY.md       # Documentación viva sincronizada en español
├── gradle/libs.versions.toml                     # Compose BOM 2026.03.01, Core SplashScreen 1.2.0, CameraX 1.4.2, Android Frame Pacing (Swappy) 2.1.3, Shizuku 13.1.5, ZXing 3.5.3, ProfileInstaller 1.4.1, Baseline Profile & Macrobenchmark 1.5.0, Detekt 2.0.0-alpha.8
├── baselineprofile/                              # Módulo com.android.test para generación de perfiles AOT y Macrobenchmarks (arranque + 120 FPS + traza de tema)
│   ├── build.gradle.kts                          # Plugin androidx.baselineprofile + targetProjectPath = ":app" + filtro automático para runThemeTransitionBenchmark
│   └── src/main/kotlin/com/nexttools/app/baselineprofile/
│       ├── BaselineProfileGenerator.kt           # Generador Baseline + Startup Profile con UiAutomator sobre flujos críticos
│       └── NextToolsMacrobenchmarkTest.kt        # Suite oficial Macrobenchmark: StartupTimingMetric (TTID/TTFD), FrameTimingMetric (scroll + Pager 120 FPS) y objetivo diagnóstico frameTimingYTrazaDiagnosticaCambioTema120Fps (FrameTimingMetric + TraceSectionMetric Perfetto)
└── app/
    ├── build.gradle.kts                          # v2.4.1 (versionCode = 16), aidl = true, bandera -PenablePowerRoot=true (por defecto false con src/standard/kotlin para Play Store y src/power/kotlin aislado para Root), prefab = true + CMake condicional NDK/Swappy, plugin androidx.baselineprofile, tarea verifyBaselineProfilePackaging, localeFilters (es/en), R8 + ShrinkResources estricto
    ├── proguard-rules.pro                        # Reglas R8 Full Mode personalizadas (-repackageclasses 'o', -allowaccessmodification, recorte de Intrinsics/ComposerKt/Coroutines DebugKt/CameraX Logger/BuildConfig.DEBUG, quirks allowshrinking sin vídeo huérfano, protección quirúrgica JNI de Compose/CameraX/Swappy/.so, LocalFirewallVpnService, ShizukuProvider + AIDL IShellUserService, Startup/ProfileInstaller y ZXing)
    └── src/
        ├── standard/kotlin/com/nexttools/app/data/privilege/
        │   └── RootPowerBackend.kt               # Stub seguro de compilación estándar (Play Store): CERO referencias a su, ProcessBuilder ni escrituras sysfs
        ├── power/kotlin/com/nexttools/app/data/privilege/
        │   └── RootPowerBackend.kt               # Motor Root Nivel 3 compilado SOLO con -PenablePowerRoot=true (límite de carga sysfs, limpieza huérfanos, governor CPU)
        ├── main/
        │   ├── AndroidManifest.xml               # Theme.NextTools.Starting, allowBackup=false, PACKAGE_USAGE_STATS, CHANGE_WIFI_STATE, FOREGROUND_SERVICE_SPECIAL_USE, LocalFirewallVpnService (BIND_VPN_SERVICE) y ShizukuProvider
        │   ├── aidl/com/nexttools/app/core/privilege/
        │   │   └── IShellUserService.aidl        # Contrato AIDL oficial Shizuku IUserService (destroy = 16777114, executeCommand(String[] args))
        │   ├── baseline-prof.txt                 # Perfil base AOT para arranque instantáneo, SplashScreen y animaciones Compose a 120 FPS
        │   ├── startup-prof.txt                  # Startup Profile para optimización DEX de clases de arranque (dexLayoutOptimization)
        │   ├── cpp/                              # Puente C++/JNI Prefab hacia games-frame-pacing::swappy (CMakeLists.txt + swappy_frame_pacer.cpp, compilado automáticamente si existe NDK+CMake)
        │   ├── res/drawable/ic_splash_logo.xml   # Monograma vectorial 288dp NT adaptado a modo claro y oscuro (values/ y values-night/)
        │   ├── res/values[-night]/themes.xml     # Theme.NextTools.Starting (Theme.SplashScreen) -> postSplashScreenTheme=Theme.NextTools sin destellos
        │   ├── res/raw/keep.xml                  # tools:shrinkMode="strict" protegiendo iconos adaptativos, splash, notificaciones, widget y tile
        │   └── kotlin/com/nexttools/app/
        │       ├── NextToolsApplication.kt       # AppContainer, StrictMode (debug), onTrimMemory/onLowMemory graduado y guardia segura de cierre
        │       ├── MainActivity.kt               # AndroidX Core SplashScreen (installSplashScreen + salida 120 FPS), ReportDrawnWhen (TTFD), rememberThemeStateHolder centralizado, Edge-to-Edge sincronizado y App Shortcuts
        │       ├── Navigation.kt                 # Contenedor MainNavigation con HorizontalPager (beyondViewportPageCount = 1), coordinador único de saltos, activación diferida (!isScrolling), aislamiento de bottomDockVisible y ON_STOP
        │       ├── core/
        │       │   ├── execution/ResourceBudgetGovernor.kt # Gobernador adaptativo de RAM, heap, temperatura y ahorro de batería (NORMAL / CONSERVATIVE / EMERGENCY_THROTTLE) y pausas cooperativas
        │       │   ├── execution/TaskOrchestrator.kt  # 6 carriles Mutex, tope adaptativo global de tareas pesadas, contención OutOfMemoryError + CoroutineExceptionHandler, cancelHeavyBackgroundLanes(), reintentos y Circuit Breaker
        │       │   ├── execution/ExecutionResilience.kt # FailureClassifier (incl. RESOURCE_PROTECTED), ProcessWatchdogExecutor sin deadlock, LaneHealthSnapshot y mensajes cotidianos en español
        │       │   ├── cache/TtlLruCache.kt           # Caché LRU + TTL acotada y purgable
        │       │   ├── notification/SystemNotificationHelper.kt # Estándar Google: 3 canales, ic_stat_nexttools, VISIBILITY_PRIVATE, progreso, InboxStyle y deep-link
        │       │   ├── notification/NotificationPolicyAndModels.kt # Destinos deep-link, política de primer plano, enfriamiento/silencio y traductor cotidiano al español
        │       │   ├── notification/NotificationActionReceiver.kt # Receptor no exportado para acciones en línea ("Silenciar 1 h" y "Cancelar")
        │       │   ├── privilege/                     # PrivilegeCommandPolicy (lista blanca estricta argv), ShizukuShellUserService (IUserService remoto), ShizukuPrivilegeBridge (ciclo de vida Shizuku 13.1.5) y PowerRootGuard (nodos sysfs/rutas/governors permitidos)
        │       │   └── di/AppContainer.kt             # Contenedor central de dependencias (inyección de budgetProvider y recuperación graduada de memoria)
        │       ├── service/
        │       │   └── LocalFirewallVpnService.kt     # Bloqueo de Internet local por app (VpnService sumidero local sin servidores externos, addAllowedApplication solo a bloqueadas)
        │       ├── domain/
        │       │   ├── model/SystemModels.kt          # Modelos @Immutable principales + ManagedAppItem con métricas reales APK/Datos/Caché + ThemePreference y dynamicColorEnabled
        │       │   ├── model/SecurityStorageModels.kt # Modelos @Immutable Auditoría APK, Duplicados y Modo Juegos
        │       │   ├── model/AdvancedToolsModels.kt   # Modelos @Immutable de las 8 capas con etiquetas cotidianas
        │       │   ├── model/PowerMonitorModels.kt    # Modelos @Immutable del Monitor de Batería, Consumo, Bloqueos de Reposo y Núcleos de CPU
        │       │   └── insights/                      # HumanInsightsEngine y HumanFriendlyLabels (traductor de Wi-Fi, señal móvil y modos de CPU a lenguaje natural)
        │       ├── data/
        │       │   ├── hardware/                      # HardwareRepository (100% APIs públicas), BatteryTelemetryMath, DeviceCapabilitiesRepository, DeepBatteryDiagnosticsEngine y PowerConsumptionMonitorEngine
        │       │   ├── scanner/                       # SwappyFramePacingController (Swappy 120 FPS + Surface.setFrameRate + Camera2Interop + Choreographer VSYNC), BarcodeSecurityAnalyzer, QrPayloadParsers y QrImageDecodeSupport
        │       │   ├── security/                      # AppSecurityScannerRepository (firmas SDK precisas, historial de firmas y pausa cooperativa anti-OOM)
        │       │   ├── storage/                       # StorageCleanerRepository (anti-pérdida SAF + tope adaptativo de archivos), AppStorageStatsRepository, DuplicateFileFinder (pausa cooperativa), DiagnosticDatabase, PdfReportGenerator, AlertPreferencesRepository
        │       │   ├── governance/                    # SystemGovernanceRepository (Nivel 1 + ejecución real Nivel 2 vía Shizuku), UadSafetyCatalog, GameBoosterRepository, HardwareActuatorController
        │       │   ├── sensors/                       # SensorsRepository (HandlerThread + flowOn(Dispatchers.IO) en sensores/GPS + clima acotado), AudioMeterRepository (RAM)
        │       │   └── network/                       # NetworkRepository, NetworkDiagnosticsProbes, LanDeviceDiscoveryEngine (lotes dinámicos por memoria), LanVendorAndProtocolParser, WifiSpectrumAnalyzer, CellularInspector y LocalFirewallRepository
        │       └── ui/
        │           ├── NextToolsViewModel.kt          # Navegación global, subTabRequest, powerMonitorOpen, persistThemeSettings (RAM síncrono + IO asíncrono) y configFlow reactivo sin carreras
        │           ├── theme/                         # Color.kt, Type.kt (escala M3 completa), NextToolsSpacing.kt, ThemeStateHolder.kt, Theme.kt y NextToolsMotion.kt
        │           ├── navigation/                    # NavigationBars.kt (TopBar + BottomDock táctil) y NavigationTabPages.kt (aislamiento 120 FPS con los 7 ViewModels + BatteryPowerMonitorPage)
        │           ├── viewmodel/                     # HardwareMaintenanceVM (incl. cpuLoadHistory), PrivilegeAndPowerVM (incl. powerConsumptionReport), StorageAndSecurityVM, ToolsSensorsVM, NetworkDiagnosticsVM, RecordsHistoryVM
        │           ├── components/                    # TactileInteractions, GlassPrimitives, CollapsibleCards, MetricControls, QuickToolSearchSheet, QrScannerResultCards, ChartsAndWaves, SensorGauges, HardwareCheckDialog, NextToolsIcons
        │           └── screens/                       # Pantallas Material 3 en lenguaje cotidiano 100 % táctiles: BatteryPowerMonitorScreen/Tabs/DetailTabs, HardwarePrivilegeCards, NetworkSpectrumAndCellCards, NetworkFirewallTab y visor CameraX + Swappy 120 FPS
        ├── test/kotlin/com/nexttools/app/
        │   ├── ArchitectureStandardsTest.kt           # Guardia automática <= 450 líneas + auditoría de formas/espaciado uniforme + contrato Perfetto + guardia R8/ProGuard + pruebas core/seguridad/juegos/tema/movimiento Material 3
        │   ├── SwappyTactileAndBuildStandardsTest.kt  # Guardia automatizada de Swappy 120 FPS, hápticos nativos API 26–36, cobertura táctil 100 % y estándar inmutable BUILD_AND_OPTIMIZATION_STANDARDS.md
        │   ├── AdvancedToolsLayersTest.kt             # 7 pruebas unitarias de las 8 capas (PrivilegeCommandPolicy, WifiSpectrumAnalyzer, CellularInspector, DeepBatteryDiagnosticsEngine, PowerRootGuard, aislamiento Play Store sin su y reglas R8)
        │   ├── ExecutionResilienceAuditTest.kt        # 8 pruebas forenses del motor (TimeoutCancellationException, auto-reparación onBeforeRetry, Circuit Breaker, ProcessWatchdogExecutor matando procesos colgados con nietos, FailureClassifier)
        │   ├── ResourceGovernorAndHumanUxTest.kt      # 5 pruebas unitarias del gobernador adaptativo (NORMAL/CONSERVATIVE/EMERGENCY_THROTTLE), serialización anti-cascada, contención OutOfMemoryError y traducción cotidiana (HumanFriendlyLabels)
        │   ├── PowerConsumptionMonitorTest.kt         # 8 pruebas unitarias del Monitor de Batería, Consumo, Bloqueos de Reposo (`dumpsys power`), clústeres de CPU y lista blanca segura
        │   ├── NextToolsSecurityAndMathTest.kt        # 14 pruebas unitarias de seguridad, red, CSV y telemetría
        │   ├── NextToolsPlayStoreAndScannerTest.kt    # 4 pruebas de Escáner QR anti-phishing, SAF parcial, Buscador y Play Store
        │   ├── ProductionSecurityHardeningTest.kt     # 6 pruebas de endurecimiento SSDP, lectura acotada, QR/USSD/Wi-Fi, galería anti-OOM y SQLite
        │   ├── CriticalAuditRegressionTest.kt         # 7 pruebas adversariales de SAF, QR bypasses, concurrencia TaskOrchestrator, SQLite escape, notificaciones en español, SDKs y slow-drip
        │   ├── ForensicPreReleaseAuditTest.kt         # 4 pruebas forenses pre-GitHub: confinamiento Root anti-punto/guion, bypass 0 MB RAM, cola Alarm Stats en Shizuku y cancelación de PRIVILEGE en emergencia
        │   └── UiFluidityAndThemeToggleAuditTest.kt   # 5 pruebas de regresión: rotación recta 360° en toggles de tema, selector simétrico 3 columnas, beyondViewportPageCount=1, cero BoxWithConstraints, ON_RESUME tras ON_PAUSE, flowOn(Dispatchers.IO), gráficos/medidores sin recomposición en drawWithCache, listas virtualizadas, FlowRow 360dp y reinicio de scroll en sub-pestañas
        └── androidTest/kotlin/com/nexttools/app/
            ├── NextToolsScreensTest.kt                # Pruebas instrumentadas JUnit4 + Compose Test Rule (incl. BatteryPowerMonitorScreen) sincronizadas con textos cotidianos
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
   - Activa `WifiLock` de baja latencia (`WIFI_MODE_FULL_LOW_LATENCY`), acceso rápido a *No Molestar* y ejecuta optimización AOT/GameMode (`cmd package compile -m speed-profile -f` + `cmd game mode performance`) y comandos reversibles de desactivación estilo UAD-NG con escudo anti-bootloop vía Shizuku Nivel 2 o exportación de scripts ADB.
4. **Suite de 8 Capas en 3 Niveles de Privilegio (`AppStorageStatsRepository`, `WifiSpectrumAnalyzer`, `CellularInspector`, `LocalFirewallVpnService`, `ShizukuPrivilegeBridge`, `DeepBatteryDiagnosticsEngine` y `RootPowerBackend`):**
   - **Nivel 1 (SDK público, sin Root ni Shizuku):** Métricas reales de APK/Datos/Caché por app (`StorageStatsManager` con `PACKAGE_USAGE_STATS`), analizador espectral Wi-Fi 2.4/5/6 GHz con gráfico Zero-GC (`Modifier.drawWithCache`) y recomendación del canal más limpio, inspector celular 4G LTE / 5G NR (`TelephonyManager.allCellInfo`: banda EARFCN/NR-ARFCN, RSRP/RSRQ/SINR/PCI y celdas vecinas) y Firewall local por app basado en `VpnService` (sumidero local con `addAllowedApplication` exclusivo para apps bloqueadas y escudo anti-bootloop).
   - **Nivel 2 (Shizuku `uid 2000` opcional vía AIDL `IShellUserService`):** Puente con `PrivilegeCommandPolicy` (lista blanca cerrada sin `sh`/`su` ni metacaracteres), purga global de caché (`pm trim-caches`), forzar cierre, restricción de fondo (`appops`), congelamiento/restauración reversible para `user 0`, optimización AOT de juegos y telemetría profunda BMS (`dumpsys battery`, `dumpsys alarm` y `dumpsys power` solo lectura para bloqueos activos de reposo y top apps que despiertan el dispositivo).
   - **Nivel 3 (Root aislado en compilación mediante `-PenablePowerRoot=true`):** `PowerRootGuard` confina rutas `sysfs` de límite de carga (`60..100 %`), limpieza de huérfanos (`/data/anr`, `/data/local/tmp`, carpetas de desinstaladas, bloqueando `.`/`..`/ocultos/guiones iniciales) y *governors* CPU; `RootPowerBackend` verifica además `rootGranted`, ausencia de enlaces simbólicos (`test ! -L`) y ruta canónica (`readlink -f --`) antes de borrar. En la compilación estándar (Play Store) se compila `src/standard/kotlin/.../RootPowerBackend.kt` con **cero** invocaciones `su`.
5. **Monitor Dedicado de Batería, Consumo y Procesador (`PowerConsumptionMonitorEngine` + `BatteryPowerMonitorScreen` / `BatteryPowerMonitorTabs` / `BatteryPowerMonitorDetailTabs`):**
   - Utilidad a pantalla completa accesible desde *Mi Equipo → Salud → Salud de Batería* y desde el *Buscador Rápido* (con `BackHandler` nativo y flecha de regreso), dividida en 3 secciones (*Resumen*, *Segundo plano* y *Procesador*).
   - Combina métricas 100 % públicas (reposo profundo `SystemClock.elapsedRealtime()` vs `uptimeMillis()`, Watts/mA, temperatura, ahorro de energía Android, clústeres de CPU núcleo por núcleo y actividad reciente 24 h vía `UsageStatsManager`) con auditoría en vivo opcional de bloqueos activos (`dumpsys power`) y despertadores (`dumpsys alarm`) vía Shizuku bajo `TaskOrchestrator` (`TaskLane.PRIVILEGE`) y `ResourceBudgetGovernor`, ofreciendo acciones directas de *Detener*, *Limitar 2º plano* y accesos a los ajustes oficiales de Ahorro y Optimización de Batería de Android.

---

## 4. Controles de Seguridad, Integridad y Carga Cero

- **Guardia automatizada de arquitectura:** `ArchitectureStandardsTest` impide que la suite de pruebas pase si cualquier archivo `.kt` en `app/src/main/kotlin` supera las 450 líneas (máximo actual: `448` líneas en `NetworkScreen.kt` y `447` en `SensorsRepository.kt` / `HardwareMaintenanceViewModel.kt`).
- **Aislamiento de privilegios y lista blanca cerrada:** `PrivilegeCommandPolicy` rechaza cualquier binario fuera de lista blanca, cualquier metacaracter de shell y cualquier paquete protegido por `UadSafetyCatalog`; `AdvancedToolsLayersTest` verifica estáticamente que `src/standard/kotlin` no contiene referencias a `su` ni `ProcessBuilder` para garantizar cumplimiento estricto de Google Play Store.
- **Protección anti-pérdida de datos y concurrencia nativa:** `StorageCleanerRepository` solo marca una carpeta como `CARPETA_VACIA` cuando el cursor SAF se abre sin errores y completa el recorrido con 0 entradas; `HardwareActuatorController` serializa el audio con `Mutex` y restringe `AudioTrack.release()` exclusivamente al hilo propietario; `TaskOrchestrator` registra múltiples trabajos por carril con `CoroutineStart.LAZY` para que `cancelLane`/`cancelAll` nunca pierdan referencias.
- **Notificaciones estándar Google Android (100 % en español, cero spam):** `SystemNotificationHelper` + `NotificationActionReceiver` usan el ícono monocromo oficial `ic_stat_nexttools` (24 dp), 3 canales calibrados (`HIGH` alertas críticas, `LOW` progreso silencioso con botón *Cancelar*, `DEFAULT` resultados agrupados con expiración), `VISIBILITY_PRIVATE`, conciencia de primer plano (`NextToolsApplication`) para no spammear acciones inmediatas ni cancelaciones, `InboxStyle` en Escudo APK/LAN, botones *Abrir*/*Compartir* en reportes exportados, *Silenciar 1 h* en alertas preventivas y deep-linking exacto por sub-pestaña.
- **Blindaje de red, firewall local, escáner QR y widget:** `LocalFirewallVpnService` nunca enruta tráfico a servidores externos y bloquea la auto-inclusión de NextTools o paquetes críticos del sistema; `LanDeviceDiscoveryEngine` exige la subred local activa + límite de reloj anti *slow-drip*; `BarcodeSecurityAnalyzer` + `QrPayloadParsers` bloquean URLs malformadas, barras invertidas, IPs ofuscadas y USSD directos o `%23`; `QrBarcodeScannerTab` gestiona `analysisExecutor` dentro de `DisposableEffect(lifecycleOwner)`; `NextToolsWidgetProvider` limita refrescos externos a 1 cada 2 s.
- **Estabilidad de disco y memoria:** `AlertPreferencesRepository` mantiene `StateFlow` en RAM sin lecturas en hilo principal ni carreras de arranque; `DiagnosticDatabase` garantiza `length <= maxChars` tras escape JSON y expone exportación completa (`getAllRecordsForExport()`) verificando que `openOutputStream(uri)` no sea nulo.
- **Análisis estático Kotlin (`Detekt 2.0`), Frame Pacing Swappy 120 FPS, blindaje R8 Full Mode y auditoría periódica de arranque:** `config/detekt/detekt.yml` valida complejidad, corrutinas, excepciones, rendimiento y estilo (`0` incidencias en `:app` y `:baselineprofile`); `SwappyFramePacingController` integra `androidx.games:games-frame-pacing:2.1.3` (Prefab/JNI opcional con puente CMake y degradación nativa transparente) junto con `PreviewView.ImplementationMode.PERFORMANCE`, `Surface.setFrameRate`, `Camera2Interop` y cadenciamiento adaptativo VSYNC Zero-GC en el escáner QR; `app/proguard-rules.pro` compacta el binario Release a **`2.09 MB`** (muy por debajo del presupuesto estricto `< 3.5 MB`) preservando `LocalFirewallVpnService`, `ShizukuProvider`, AIDL `IShellUserService`, `android.os.Trace` y los puentes JNI de Compose/CameraX/Swappy; y `:app:verifyBaselineProfilePackaging` + `scripts/verify-baseline-and-startup.sh` + `.github/workflows/baseline-profile-performance.yml` verifican semanalmente el empaquetado de `baseline.prof`, `baseline.profm`, las librerías `.so` y los Macrobenchmarks de inicio.
