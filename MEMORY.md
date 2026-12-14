# Memoria Persistente del Proyecto — NextTools

Este archivo conserva el estado vivo, el historial de evolución y las decisiones técnicas clave de **NextTools** (`com.nexttools.app`).

---

## Resumen de Hitos Históricos

- **v1.0.0 — Base nativa Android:** Construcción inicial en Kotlin + Jetpack Compose + Material 3 con MVVM, diagnóstico local y SQLite. Validación inicial en `Xiaomi M2101K6R`.
- **v1.1.0 – v1.3.0 (`sthanfv/NextTools`):** Gobernanza de 3 niveles, estética Liquid Glass, `HumanInsightsEngine`, limpieza acústica del altavoz e icono adaptativo `NT`.
- **v1.4.0:** Alineación con Gradle `9.3.1` / AGP `9.1.1` / JDK 21 → JVM 17 y firma `debug.keystore`; incorporación de Watts reales, sparklines en Canvas nativo, pruebas físicas base, SOS/Estrobo, regla física DPI, GPS interactivo, velocidad HTTPS, Wi-Fi 6E/7, escáner LAN RFC 1918 y comparador Antes vs. Después (8/8 pruebas unitarias).

---

## Registro de Cierre — v1.5.0 (Optimización Profunda, Nuevas Herramientas y Auditoría de Seguridad)

### Qué cambió
Se evolucionó el proyecto a **NextTools v1.5.0** (`versionCode = 6`, `versionName = "1.5.0"`) integrando la totalidad de las optimizaciones internas, nuevas utilidades y endurecimiento de seguridad solicitados por el usuario:

1. **Optimizaciones de rendimiento, batería y base de datos:**
   - **Caché de hardware estático (`HardwareRepository`):** Caché `lazy` de núcleos, frecuencias mín./máx., SoC, ABIs y nombre comercial; lectura de `StatFs` espaciada cada 12 segundos.
   - **Red reactiva (`NetworkRepository`):** Uso de `ConnectivityManager.NetworkCallback` con liberación en `awaitClose`.
   - **Ahorro por pestaña y ciclo de vida (`NextToolsViewModel`):** Pausa automática de `hardwareState`, `sensorsState` y `networkState` fuera de su pestaña o en segundo plano (`WhileSubscribed(3000L)`).
   - **SQLite v2 seguro (`DiagnosticDatabase`):** Migración no destructiva en `onUpgrade` (sin `DROP TABLE`), índice compuesto `(category, created_at DESC)` y consulta parametrizada por categoría.

2. **Nuevas capacidades de diagnóstico e ingeniería:**
   - **Salud profunda de batería:** Lectura de `CHARGE_COUNTER` (mAh), estimación de capacidad real al 100 % (`estimateFullBatteryCapacityMah`), ciclos en Android 14+ (`EXTRA_CYCLE_COUNT`), ritmo real (`%/h`) y ETA legible.
   - **Alertas preventivas locales (`AlertPreferencesRepository` + `HardwareScreen`):** Umbrales editables y acotados para temperatura de batería y cargador lento, con tarjeta de aviso automático.
   - **Sonómetro Ambiental (dB) (`AudioMeterRepository` + `SensorsScreen`):** Decibelímetro en tiempo real con Sparkline procesado 100 % en memoria RAM sin grabación de archivos.
   - **Red avanzada:** Auditoría HTTPS con inspección de certificados TLS X.509 (emisor y días restantes), lectura segura de red móvil (generación y señal dBm vía `NetworkCapabilities` sin pedir `READ_PHONE_STATE`) y escáner LAN con resolución de nombre y puertos comunes (`22`, `80`, `443`, `8080`).
   - **Chequeo Técnico Completo (7 pruebas — `HardwareCheckDialog`):** Ampliado con prueba de **micrófono**, **sensor de proximidad**, **botones de volumen (+/-)** y lista de verificación (*Aprobado / Revisar*) persistible en SQLite (`CHEQUEO`).
   - **Exportación PDF nativa (`PdfReportGenerator` + `RecordsScreen`):** Generación offline de informe técnico A4 con `android.graphics.pdf.PdfDocument` vía SAF (`CreateDocument`).
   - **Acceso rápido en barra de Android (`NextToolsSosTileService`):** `TileService` nativo para encender/apagar la linterna sincronizado con `CameraManager.TorchCallback`.

3. **Auditoría y endurecimiento de seguridad aplicado:**
   - Regex estricta de paquete Android con segmentos separados por punto y guarda `isPackageSafeToTrim` extendida también a `createUninstallIntent`.
   - Neutralización ampliada en `escapeCsvField` contra fórmulas precedidas por espacios, `\t` o `\r`.
   - Protección del `TileService` con `android.permission.BIND_QUICK_SETTINGS_TILE` y manejo defensivo ante ausencia de hardware o permisos.

### Por qué cambió
El usuario solicitó implementar la totalidad de las optimizaciones y nuevas utilidades propuestas para **v1.5.0**, auditar el sistema completo y aplicar salvaguardas de seguridad garantizando que ninguna acción pueda romper el sistema.

### Archivos afectados
- Configuración y recursos: `app/build.gradle.kts`, `app/src/main/AndroidManifest.xml`, `app/src/main/res/values/strings.xml`, `app/src/main/res/drawable/ic_tile_sos.xml`.
- Nuevos módulos: `AudioMeterRepository.kt`, `AlertPreferencesRepository.kt`, `PdfReportGenerator.kt`, `NextToolsSosTileService.kt`.
- Módulos actualizados: `SystemModels.kt`, `HumanInsightsEngine.kt`, `HardwareRepository.kt`, `NetworkRepository.kt`, `DiagnosticDatabase.kt`, `SystemGovernanceRepository.kt`, `NextToolsViewModel.kt`, `MetricComponents.kt`, `Navigation.kt`, `HardwareScreen.kt`, `SensorsScreen.kt`, `NetworkScreen.kt`, `RecordsScreen.kt`.
- Pruebas y documentación: `NextToolsSecurityAndMathTest.kt`, `README.md`, `ARCHITECTURE.md`, `MEMORY.md` y reporte de auditoría en `walkthrough.md`.

### Decisiones técnicas tomadas
- **Privacidad sin permisos invasivos:** La información de red celular aprovecha `NetworkCapabilities` sin exigir `READ_PHONE_STATE`; el sonómetro solicita `RECORD_AUDIO` solo bajo clic del usuario y nunca toca disco; el PDF usa SAF sin requerir permisos amplios de almacenamiento.
- **Estabilidad ante hardware heterogéneo:** Todas las lecturas de ciclos de batería, sensores de proximidad, flash LED, micrófono y certificados TLS están protegidas con comprobaciones de API y `runCatching` para no fallar en ningún modelo Android 8–16.

### Estado actual del sistema
- **Compilación Debug (`compile_applet` / `assembleDebug`):** ✅ EXITOSA (`app/build/outputs/apk/debug/app-debug.apk`, 12 MB).
- **Firma APK (`apksigner verify`):** ✅ VÁLIDA (`CN=Android Debug, O=Android, C=US`).
- **Pruebas Unitarias (`./gradlew testDebugUnitTest --no-daemon`):** ✅ 10/10 PASADAS (`0` fallos, `0` errores, `0` omitidas).
- **Análisis Estático (`lint_applet` / `lintDebug`):** ✅ EXITOSO (`BUILD SUCCESSFUL`, 0 errores bloqueantes).
- **Auditoría de Seguridad:** ✅ Completada con 3 mejoras preventivas aplicadas y verificadas en pruebas unitarias.
- **Documentación (`README.md`, `ARCHITECTURE.md`, `MEMORY.md`):** ✅ 100 % sincronizada en español.
- **Control de versiones Git:** Sin repositorio `.git` inicializado en el entorno del contenedor.

---

## Registro de Cierre — Auditoría de Cero Fugas y Carga Mínima (v1.5.0)

### Qué cambió
Se ejecutó una auditoría profunda de consumo de CPU, hilo principal, memoria, E/S y ciclo de vida en segundo plano para garantizar que **NextTools** ayude al sistema sin añadir carga innecesaria:

1. **Sensores fuera del hilo principal (`SensorsRepository.kt`):** Ejecución de `SensorEventListener` sobre un `HandlerThread` de prioridad en segundo plano (`Process.THREAD_PRIORITY_BACKGROUND`) con cierre limpio (`quitSafely()`).
2. **Red sin bloqueo de `ConnectivityThread` (`NetworkRepository.kt`):** Desacoplamiento de `NetworkCallback` con `Channel.CONFLATED` sobre `Dispatchers.IO` y mínimo de 1 s entre emisiones; cancelación cooperativa (`ensureActive()`) y timeout de 450 ms en DNS inverso durante el escaneo LAN.
3. **Liberación garantizada al minimizar (`NextToolsViewModel.kt` + `Navigation.kt`):** Observador `Lifecycle.Event.ON_STOP` que detiene al instante el sonómetro (`AudioRecord`), las pistas de audio (`AudioTrack`), el escáner LAN (`lanScanJob`) y los modos de destello SOS/Estrobo.
4. **Menor carga de E/S y RAM (`HardwareRepository.kt`, `HardwareScreen.kt`, `DiagnosticDatabase.kt`, `SystemGovernanceRepository.kt`):** Lectura *streaming* (`useLines` con regex precompilada) y caché de 12 s para `Swap` y `StatFs`, intervalo de muestreo a 2 s, modo SQLite WAL, eliminación de `Runtime.gc()` forzado y recarga inteligente de la lista de apps en `ON_RESUME` únicamente tras volver de Ajustes.
5. **Limpieza de advertencia Lint (`MetricComponents.kt`):** Reemplazo de `LocalContext.current.resources` por `LocalResources.current` en `PhysicalRulerCanvas`.

### Por qué cambió
El usuario consultó cómo descargar el APK y pidió asegurar con rigor que no existieran errores, fugas de recursos ni sobrecarga al sistema.

### Archivos afectados
- `SensorsRepository.kt`, `NetworkRepository.kt`, `HardwareRepository.kt`, `DiagnosticDatabase.kt`, `SystemGovernanceRepository.kt`, `MetricComponents.kt`, `NextToolsViewModel.kt`, `Navigation.kt`, `HardwareScreen.kt`.
- Documentación sincronizada: `README.md`, `ARCHITECTURE.md`, `MEMORY.md`.

### Estado actual del sistema
- **Compilación APK Debug (`compile_applet`):** ✅ EXITOSA (`app/build/outputs/apk/debug/app-debug.apk`, 12 MB, firma `Android Debug` verificada con `apksigner`).
- **Pruebas Unitarias (`./gradlew testDebugUnitTest --no-daemon`):** ✅ 10/10 PASADAS.
- **Análisis Estático (`lint_applet` / `lintDebug`):** ✅ `BUILD SUCCESSFUL` (0 errores).
- **Arranque ultra-rápido y seguro:** Se eliminó la lectura síncrona inicial en el constructor de `NextToolsViewModel` (`HardwareSnapshot()` / `NetworkSnapshot()` iniciales no bloqueantes) y se protegió `TelephonyManager` como nullable (`as? TelephonyManager`) para tablets y emuladores sin módem celular. Nota de entorno: este proyecto es Android nativo (`ANDROID_FRAMEWORK=true`), por lo que no ejecuta un servidor web Node/Vite en el puerto 3000; la vista previa usa el emulador Android con el APK compilado.

---

## Registro de Cierre — v1.6.0 (Herramientas Activas, Limpieza Visual, Animaciones 120 Hz y Capacidades Nativas)

### Qué cambió
Se evolucionó el proyecto a **NextTools v1.6.0** (`versionCode = 7`, `versionName = "1.6.0"`) combinando los bloques A, B, C y D junto con herramientas activas reales de mantenimiento y limpieza:

1. **A — Limpieza de interfaz sin scroll excesivo:**
   - Nuevo `GlassSegmentedControl` para dividir `HardwareScreen` (*Salud | Limpieza y Apps | Ficha y GPU*), `SensorsScreen` (*Utilidades | Sensores | GPS*) y `NetworkScreen` (*Estado | Pruebas | Red Local*).
2. **B — Animaciones nativas a 60/120 Hz conscientes del sistema:**
   - `HealthScoreRing` con física `spring` y halo atmosférico, `AnimatedMetricText`, brújula `CompassDialCanvas` sin salto `359° → 0°` con clic háptico al Norte, `BubbleLevelCanvas` con física `spring` y clic háptico al quedar nivelado, `AudioSpectrumCanvas` (18 barras en vivo) y `AcousticWaveCanvas` (onda 165 Hz bajo demanda).
3. **C — Ventajas 100 % nativas Android:**
   - Modelos `@Immutable` en `SystemModels.kt`.
   - Interruptor **Modo 100 % Offline** en la barra superior (`TopAppBar`) persistido en `AlertPreferencesRepository` que bloquea cualquier petición saliente.
   - **Widget nativo ultra-ligero** (`NextToolsWidgetProvider`, sin servicios en segundo plano).
   - **App Shortcuts nativos** (`res/xml/shortcuts.xml` + `MainActivity.kt`) para abrir directo *Chequeo Técnico*, *Linterna SOS*, *Sonómetro* o *Internet*.
4. **D + Herramientas Activas Reales:**
   - **Limpiador Profundo de Almacenamiento SAF (`StorageCleanerRepository`):** Escanea carpetas elegidas vía `OpenDocumentTree` buscando APKs sobrantes, temporales/logs, carpetas vacías y archivos ≥ 25 MB y permite borrarlos realmente.
   - **Debloater Seguro con Escudo Anti-Bootloop (`SystemGovernanceRepository`):** Amplía los prefijos críticos protegidos, añade congelación/restauración reversible con Root (`pm disable-user` / `pm enable`) y genera comandos ADB seguros y reversibles sin Root.
   - **Inspector Nativo de Hardware (`DeviceCapabilitiesRepository`):** Thermal Throttling oficial (`PowerManager`), Pantalla (Hz reales/soportados, HDR, Wide Color Gamut), Códecs por hardware (`AV1/HEVC/VP9/H.264`), Widevine DRM (`L1/L3`) y Cámaras reales (`Camera2` sin abrir cámara).
   - **Detector de Metales calibrable a `0 µT`, Luxómetro (`TYPE_LIGHT`) y Barómetro/Altímetro (`TYPE_PRESSURE`)** en `SensorsScreen`.

### Por qué cambió
El usuario solicitó implementar A, B, C y D, limpiar la interfaz, añadir animaciones nativas, aprovechar el hardware real de Android y evolucionar de un monitor pasivo hacia herramientas activas de limpieza y gestión segura sin comprometer la estabilidad del sistema.

### Archivos afectados
- Nuevos: `DeviceCapabilitiesRepository.kt`, `StorageCleanerRepository.kt`, `NextToolsWidgetProvider.kt`, `widget_bg_glass.xml`, `widget_nexttools.xml`, `nexttools_widget_info.xml`, `shortcuts.xml`.
- Actualizados: `app/build.gradle.kts`, `AndroidManifest.xml`, `strings.xml`, `MainActivity.kt`, `Navigation.kt`, `SystemModels.kt`, `AlertPreferencesRepository.kt`, `SystemGovernanceRepository.kt`, `NextToolsViewModel.kt`, `MetricComponents.kt`, `HardwareScreen.kt`, `SensorsScreen.kt`, `NetworkScreen.kt`, `NextToolsSecurityAndMathTest.kt`, `README.md`, `ARCHITECTURE.md`, `MEMORY.md`.

### Estado actual del sistema
- **Compilación APK Debug (`compile_applet`):** ✅ EXITOSA (`app/build/outputs/apk/debug/app-debug.apk`, 12 MB, `versionName = 1.6.0`, `versionCode = 7`, firma `Android Debug` verificada).
- **Pruebas Unitarias (`./gradlew testDebugUnitTest --no-daemon`):** ✅ 13/13 PASADAS (`0` fallos).
- **Análisis Estático (`lint_applet` / `lintDebug`):** ✅ `BUILD SUCCESSFUL` (`0` errores).
- **Documentación (`README.md`, `ARCHITECTURE.md`, `MEMORY.md`):** ✅ 100 % sincronizada en español.

---

## Registro de Cierre — v2.0.0 (Estándar Inmutable Android, Núcleo de Concurrencia/Caché y Suite Activa Modular)

### Qué cambió
Se ejecutó una refactorización integral por capas a **NextTools v2.0.0** (`versionCode = 8`, `versionName = "2.0.0"`) estableciendo un estándar oficial inmutable e integrando herramientas activas reales sobre una infraestructura sólida y libre de procesos colgados:

1. **Estándar Inmutable y Guardia Automatizada:**
   - Creación de `CODING_STANDARDS.md` fijando arquitectura por capas (`core/`, `domain/`, `data/`, `ui/`), UDF por dominio, límite duro de **≤ 450 líneas por archivo `.kt`**, obligatoriedad de timeouts/cancelación cooperativa, `destroyForcibly()` en subprocesos y caché acotada con purga en `onTrimMemory()`.
   - Creación de `ArchitectureStandardsTest.kt` que verifica automáticamente en cada compilación/prueba que **todos los archivos `.kt` de `app/src/main/kotlin/` cumplan ≤ 450 líneas** (archivo más grande actual: `SensorsRepository.kt` con 432 líneas; **0 violaciones**).
2. **Capa `core/` y ciclo de vida nativo:**
   - `TaskOrchestrator.kt`: carriles serializados por `Mutex` (`STORAGE`, `SECURITY`, `NETWORK`, `GOVERNANCE`, `REPORTS`), watchdog `withTimeout`, backoff exponencial acotado, `runSuspendCatching` (preserva `CancellationException`) y cancelación determinística.
   - `TtlLruCache.kt`: caché LRU + TTL segura para hilos con `evictExpired()` y `clear()`.
   - `AppContainer.kt` + `NextToolsApplication.kt`: contenedor central de dependencias, `StrictMode` en debug y liberación automática en `onTrimMemory()` / `onLowMemory()`.
3. **Desmantelamiento total de monolitos (> 450 líneas):**
   - `MetricComponents.kt` (1,479 L) → `GlassPrimitives.kt`, `MetricControls.kt`, `ChartsAndWaves.kt`, `SensorGauges.kt`, `HardwareCheckDialog.kt`.
   - `NextToolsViewModel.kt` (1,174 L) → `NextToolsViewModel.kt` (125 L) + 5 ViewModels de dominio (`HardwareMaintenanceViewModel`, `StorageAndSecurityViewModel`, `ToolsSensorsViewModel`, `NetworkDiagnosticsViewModel`, `RecordsHistoryViewModel`).
   - `HardwareScreen.kt` (864 L) → `HardwareScreen.kt` + `HardwareHealthTab.kt`, `HardwareSecurityTab.kt`, `HardwareMaintenanceTab.kt`, `HardwareSpecsTab.kt`.
   - `SensorsScreen.kt` (530 L) → `SensorsScreen.kt` + `SensorsTabsContent.kt` + `SensorsGpsTab.kt`.
   - `NetworkRepository.kt` (796 L) → `NetworkRepository.kt` + `NetworkDiagnosticsProbes.kt`.
   - `SystemGovernanceRepository.kt` (665 L) → `SystemGovernanceRepository.kt` + `UadSafetyCatalog.kt` + `HardwareActuatorController.kt` + `GameBoosterRepository.kt`.
   - `HardwareRepository.kt` (464 L) → `HardwareRepository.kt` + `BatteryTelemetryMath.kt`.
4. **Nuevas herramientas activas reales integradas sobre `core/`:**
   - **Antivirus / Auditor APK 100 % Offline (`AppSecurityScannerRepository.kt` + `HardwareSecurityTab.kt`):** SHA-256 en streaming cacheado por `packageName:lastUpdateTime`, permisos tóxicos, detección de sideloading/firma debug, rastreadores embebidos, bloqueador local (EICAR) y consulta por hash en VirusTotal sin subir archivos.
   - **Buscador de Duplicados Exactos + Mapa de Carpetas (`DuplicateFileFinder.kt` + `HardwareMaintenanceTab.kt`):** Algoritmo en 3 etapas (tamaño → 8 KB → SHA-256 completo) sobre SAF autorizado.
   - **Modo Juegos Real + Catálogo UAD-NG (`GameBoosterRepository.kt` + `UadSafetyCatalog.kt`):** `WifiLock` de baja latencia liberado en `ON_STOP`, acceso a *No Molestar*, precompilación AOT (`cmd package compile -m speed-profile -f`) + `cmd game mode performance` por Root o script ADB validado, y niveles de seguridad UAD-NG con escudo anti-bootloop.

### Por qué cambió
El usuario exigió reestructurar el código bajo el estándar oficial de Android, eliminar archivos monolíticos imponiendo un límite inmutable de líneas por archivo e integrar limpiamente herramientas reales (Antivirus offline, limpieza de duplicados y Modo Juegos) con control real de colas, caché, reintentos y cancelación sin dejar procesos colgados.

### Archivos afectados
- Estándar y configuración: `CODING_STANDARDS.md`, `app/build.gradle.kts`, `app/src/main/AndroidManifest.xml`.
- Núcleo y aplicación: `NextToolsApplication.kt`, `AppContainer.kt`, `TaskOrchestrator.kt`, `TtlLruCache.kt`.
- Modelos y repositorios: `SecurityStorageModels.kt`, `AppSecurityScannerRepository.kt`, `DuplicateFileFinder.kt`, `GameBoosterRepository.kt`, `UadSafetyCatalog.kt`, `HardwareActuatorController.kt`, `BatteryTelemetryMath.kt`, `NetworkDiagnosticsProbes.kt`, `HardwareRepository.kt`, `NetworkRepository.kt`, `SystemGovernanceRepository.kt`.
- ViewModels, componentes y pantallas: `NextToolsViewModel.kt`, `HardwareMaintenanceViewModel.kt`, `StorageAndSecurityViewModel.kt`, `ToolsSensorsViewModel.kt`, `NetworkDiagnosticsViewModel.kt`, `RecordsHistoryViewModel.kt`, `GlassPrimitives.kt`, `MetricControls.kt`, `ChartsAndWaves.kt`, `SensorGauges.kt`, `HardwareCheckDialog.kt`, `HardwareScreen.kt`, `HardwareHealthTab.kt`, `HardwareSecurityTab.kt`, `HardwareMaintenanceTab.kt`, `HardwareSpecsTab.kt`, `SensorsScreen.kt`, `SensorsTabsContent.kt`, `SensorsGpsTab.kt`, `Navigation.kt` (y eliminación del antiguo `MetricComponents.kt`).
- Pruebas y documentación: `ArchitectureStandardsTest.kt`, `README.md`, `ARCHITECTURE.md`, `MEMORY.md`.

### Decisiones técnicas tomadas
- **Endurecimiento en `GameBoosterRepository.buildAdbGameBoostScript`:** Al ejecutar las pruebas unitarias se detectó que el método auxiliar debía validar también el paquete contra `UadSafetyCatalog.isPackageSafeToTrim` devolviendo `null` ante nombres malformados o protegidos, cerrando cualquier vector potencial de inyección shell.
- **Límite duro ≤ 450 líneas verificado por CI/JUnit:** Se prefirió una prueba automatizada dentro de `testDebugUnitTest` para que ningún cambio futuro pueda reintroducir archivos monolíticos silenciosamente.

### Estado actual del sistema
- **Auditoría de líneas (`wc -l app/src/main/kotlin/**/*.kt`):** ✅ **0 archivos > 450 líneas** (máximo: `SensorsRepository.kt` con 432 líneas).
- **Pruebas Unitarias (`./gradlew testDebugUnitTest --no-daemon`):** ✅ **18/18 PASADAS** (`0` fallos, `0` errores, `0` advertencias de compilación).
- **Compilación APK Debug (`compile_applet`):** ✅ EXITOSA (`versionName = 2.0.0`, `versionCode = 8`).
- **Análisis Estático (`lint_applet` / `lintDebug`):** ✅ `BUILD SUCCESSFUL` (`0` errores bloqueantes).
- **Documentación (`CODING_STANDARDS.md`, `README.md`, `ARCHITECTURE.md`, `MEMORY.md`):** ✅ 100 % sincronizada en español.

---

## Registro de Cierre — Migración Oficial a Git, Optimización 120 FPS y Despliegue Físico v2.0.0 (`Xiaomi M2101K6R`)

### Qué cambió
1. **Migración limpia al repositorio Git oficial (`sthanfv/NextTools`):**
   - Se sincronizó la base nativa Android `v2.0.0` hacia `C:\Users\Sthan\.gemini\antigravity\scratch\NextTools` preservando el historial `.git`, `local.properties` y cachés de compilación, descartando todos los artefactos web del contenedor de exportación (`.aistudio/`, `public/`, `.env.local`, `package.json`, `tsconfig.json`, `vite.config.ts`).
   - Se reforzó `.gitignore` añadiendo `.kotlin`, `*.keystore` y `*.jks`.
2. **Firma de depuración adaptable (`app/build.gradle.kts`):**
   - `signingConfigs` verifica dinámicamente si existe `${rootDir}/debug.keystore`; en ausencia de dicho archivo utiliza la firma estándar `debug` del Android SDK local, permitiendo actualizaciones directas (`adb install -r`) sin pérdida de datos SQLite en dispositivos físicos previos.
3. **Aislamiento de recomposición a 120 FPS por pestaña (`Navigation.kt` + `NavigationTabPages.kt`):**
   - Se eliminaron las 30 suscripciones `collectAsStateWithLifecycle()` que residían en la raíz `MainNavigation`.
   - `MainNavigation` ahora solo observa el estado global mínimo y un flujo deduplicado `HealthMood` (`distinctUntilChanged()`), delegando `NextToolsTopBar` y `NextToolsBottomDock` con `derivedStateOf` sobre `PagerState`.
   - Se extrajo `ui/navigation/NavigationTabPages.kt` con `HardwareTabPage`, `SensorsTabPage`, `NetworkTabPage` y `RecordsTabPage` para que las emisiones de alta frecuencia (30–60 Hz en sensores/sonómetro, telemetría cada 2 s, RSSI Wi-Fi) solo recompongan su pestaña activa, manteniendo ambos archivos muy por debajo del límite inmutable de `450` líneas.
4. **Independencia regional en pruebas unitarias (`NextToolsSecurityAndMathTest.kt`):**
   - Se alinearon las aserciones decimales de Watts y Mbps con `Locale.getDefault()` para garantizar compatibilidad determinística tanto en sistemas configurados con coma decimal (`es_*`) como con punto decimal (`en_*`).

### Por qué cambió
Solicitud del usuario para migrar limpiamente `NextTools v2.0.0` al repositorio oficial conectado a GitHub, adaptar la configuración de firma al entorno Android SDK local, blindar la fluidez a 120 FPS del `HorizontalPager` respetando `≤ 450` líneas por archivo, validar toda la suite de pruebas/lint/build, publicar el lanzamiento `v2.0.0` en GitHub y verificar su ejecución real en el `Xiaomi Redmi Note 10 Pro` (`583dcc77`).

### Archivos afectados
- Modificados tras migración: `.gitignore`, `app/build.gradle.kts`, `app/src/main/kotlin/com/nexttools/app/Navigation.kt`, `app/src/test/kotlin/com/nexttools/app/NextToolsSecurityAndMathTest.kt`, `ARCHITECTURE.md`, `MEMORY.md` (junto con el árbol completo `v2.0.0` sincronizado).
- Nuevo submódulo de navegación aislada: `app/src/main/kotlin/com/nexttools/app/ui/navigation/NavigationTabPages.kt`.

### Decisiones técnicas tomadas
- **Sub-composables por ruta de Pager + lectura puntual `.value` en exportaciones:** En `RecordsTabPage` y `HardwareTabPage`, las acciones puntuales de guardado/exportación leen `toolsVm.sensorsState.value`, `toolsVm.gpsWeatherState.value` y `networkVm.lastNetworkDiagnostic.value` bajo demanda en lugar de suscribirse continuamente a flujos de sensores/red.
- **Suscripción condicional de proximidad:** `HardwareTabPage` solo observa `proximityCm` cuando `hardwareCheckModalOpen == true`, reduciendo a cero el costo de sensores en la pestaña *Mi Equipo* durante el uso normal.

### Estado actual del sistema
- **Guardia Inmutable (`ArchitectureStandardsTest`):** ✅ `5/5` pruebas pasadas (`0` archivos `.kt` > 450 líneas).
- **Suite de Seguridad y Telemetría (`NextToolsSecurityAndMathTest`):** ✅ `13/13` pruebas pasadas (**Total: `18/18` pruebas unitarias en verde**).
- **Análisis Estático (`lintDebug`) y Compilación (`assembleDebug`):** ✅ `BUILD SUCCESSFUL` (`app-debug.apk` de `11.91 MB`, firmado con `CN=Android Debug`).
- **Despliegue Físico ADB (`Xiaomi Redmi Note 10 Pro` — `583dcc77`, Android 17 / API 37):** ✅ Instalado vía `adb install -r` (`Success`), lanzado en vivo (`PID 4361`, `versionName=2.0.0`, `versionCode=8`) con **`0` errores fatales / `0` excepciones `AndroidRuntime`** en `logcat`.
- **Repositorio GitHub (`https://github.com/sthanfv/NextTools`):** ✅ Rama `main` y etiqueta `v2.0.0` sincronizadas en español.

---

## Registro de Cierre — v2.1.0 (Identidad Cromática Fija, Barras Auto-Ocultables Tipo YouTube, Jerarquía sin Saturación, Precisión de Hardware, Endurecimiento MASVS y APK Release R8 de 1.47 MB)

### Qué cambió
1. **Identidad visual oficial fija y barras auto-ocultables al hacer scroll (`Color.kt`, `Theme.kt`, `Navigation.kt`):**
   - Se fijaron los Design Tokens oficiales *Liquid Glass* (`dynamicColor = false` por defecto en `NextToolsTheme`) para impedir que el fondo de pantalla de Android altere los colores de la marca.
   - Se limpió la barra superior dejando únicamente **`NextTools`** (sin repetir el nombre de la pestaña inferior) junto al chip de conexión.
   - Se integró auto-ocultamiento coordinado estilo YouTube a 120 FPS: `TopAppBarDefaults.enterAlwaysScrollBehavior()` para el encabezado y `NestedScrollConnection` + `graphicsLayer` animado (`240 ms`) para ocultar suavemente el menú flotante inferior al desplazar hacia abajo y mostrarlo al deslizar hacia arriba o cambiar de pestaña.
2. **Rediseño de jerarquía visual sin saturación ni duplicados (`HardwareHealthTab.kt`, `HardwareSecurityTab.kt`, `HardwareMaintenanceTab.kt`):**
   - **Portada *Salud*:** Tarjeta principal reordenada en 3 niveles jerárquicos limpios (Anillo + Modelo + Estado breve con píldora de modo/térmica + 1 sola fila de 3 botones: *Optimizar*, *Chequeo (7)* y *Guardar*), eliminando el texto duplicado del modelo y la tarjeta redundante de barras *Uso de Recursos y Procesador*. Las gráficas en vivo y alertas quedaron bajo acordeones desplegables.
   - **Pestaña *Escudo*:** Se añadieron chips de filtro rápido (**`Todas` | `Con avisos`**), metadatos limpios (`Origen • MB reales • API targetSdk`) y traducción de `com.android.packageinstaller` a **`Instalación APK manual`**.
   - **Pestaña *Limpieza*:** Se eliminaron las frases repetitivas en cada aplicación de usuario, mostrando filas limpias con el peso real total alineado a la derecha y notas UAD-NG únicamente en paquetes de sistema/bloatware reales.
3. **Mayor precisión en telemetría del sistema (`BatteryTelemetryMath.kt`, `HardwareRepository.kt`, `AppSecurityScannerRepository.kt`, `SystemGovernanceRepository.kt`, `UadSafetyCatalog.kt`):**
   - **Batería calibrada:** Lectura de capacidad nominal de fábrica vía `sysfs` (`charge_full_design`) y `PowerProfile` (`5020 mAh` en `Redmi Note 10 Pro`), más filtro físico `resolveReliableBatteryCapacityMah` que descarta contadores `CHARGE_COUNTER` descalibrados (`< 45 %` o `> 115 %` del nominal) y calcula el ritmo real `%/h` y autonomía sobre la capacidad verdadera.
   - **Soporte Split APKs y APKs hasta `1.5 GB`:** El cálculo de peso suma `base.apk` + `splitSourceDirs`; el auditor SHA-256 procesa en streaming de `64 KB` hasta `1.5 GB` (habilitando `SHA-256` y `VirusTotal` en apps grandes como Facebook y Brave), inspecciona splits buscando SDKs rastreadores y audita `FLAG_DEBUGGABLE` y `targetSdk <= 28`.
   - **Catálogo UAD-NG exacto por segmento:** Comparación `matchesSegmentPrefix` que evita falsos positivos con el prefijo `"android"` y separa los demonios ocultos de Meta (`com.facebook.services/system/appmanager`) de las apps de usuario (`katana`/`orca`).
4. **Hoja de ruta de Seguridad OWASP MASVS, Build `Release` R8 y CI/CD (`backup_rules.xml`, `data_extraction_rules.xml`, `NextToolsViewModel.kt`, `app/build.gradle.kts`, `proguard-rules.pro`, `.github/workflows/android-ci.yml`):**
   - Exclusión explícita de `nexttools_diagnostics.db-wal` y `nexttools_diagnostics.db-shm` en respaldos y transferencias.
   - Protección de `SHORTCUT_FLASHLIGHT_SOS` contra disparos físicos no confirmados desde `Intent` externos hacia `MainActivity`.
   - Configuración `Release` (`v2.1.0`, `versionCode = 9`) con **R8 + ShrinkResources** y soporte seguro para `keystore.properties` / variables de entorno fuera de Git, reduciendo el binario final de **`11.92 MB` a `1.47 MB`** (**-87.7 %**).
   - Creación del pipeline CI oficial en GitHub Actions (`.github/workflows/android-ci.yml`).

### Por qué cambió
Retroalimentación visual y técnica del usuario a partir de capturas reales en su `Xiaomi Redmi Note 10 Pro` solicitando fijar colores oficiales, limpiar el encabezado, auto-ocultar la barra de navegación al hacer scroll estilo YouTube, eliminar la saturación visual de la primera tarjeta, afinar la exactitud de las herramientas de sistema y aplicar la hoja de ruta recomendada de seguridad y producción.

### Archivos afectados
- Tema y navegación: `Color.kt`, `Theme.kt`, `Navigation.kt`, `NextToolsViewModel.kt`.
- Pantallas rediseñadas: `HardwareScreen.kt`, `HardwareHealthTab.kt`, `HardwareSecurityTab.kt`, `HardwareMaintenanceTab.kt`, `SensorsScreen.kt`, `NetworkScreen.kt`, `RecordsScreen.kt`.
- Modelos y motores afinados: `SystemModels.kt`, `SecurityStorageModels.kt`, `BatteryTelemetryMath.kt`, `HardwareRepository.kt`, `AppSecurityScannerRepository.kt`, `SystemGovernanceRepository.kt`, `UadSafetyCatalog.kt`.
- Seguridad, Build, CI/CD y pruebas: `backup_rules.xml`, `data_extraction_rules.xml`, `.gitignore`, `app/build.gradle.kts`, `app/proguard-rules.pro`, `.github/workflows/android-ci.yml`, `ArchitectureStandardsTest.kt`, `NextToolsSecurityAndMathTest.kt`, `NextToolsScreensTest.kt`, `README.md`, `ARCHITECTURE.md`, `MEMORY.md`.

### Decisiones técnicas tomadas
- **Streaming de 64 KB sin inflación de RAM:** Ampliar el techo de hashing APK a `1.5 GB` mantiene un consumo constante de `64 KB` de memoria y garantiza cobertura del 100 % de apps modernas y juegos pesados.
- **Compatibilidad de firma en `assembleRelease` local:** Mientras no se defina un `keystore.properties` externo, `release` firma con el certificado local existente para permitir actualizar encima (`adb install -r`) del dispositivo físico con el binario R8 de **`1.47 MB`** sin perder el historial SQLite.

### Estado actual del sistema
- **Guardia Arquitectónica (`ArchitectureStandardsTest`):** ✅ `5/5` pasadas (`0` archivos `.kt` > `450` líneas; máximo `432` líneas).
- **Suite de Seguridad y Telemetría (`NextToolsSecurityAndMathTest`):** ✅ `13/13` pasadas (**Total: `18/18` en verde**).
- **Análisis Estático (`lintDebug` y `lintVitalRelease`):** ✅ `BUILD SUCCESSFUL` (`0` errores).
- **Artefacto Producción R8 (`assembleRelease`):** ✅ `app/build/outputs/apk/release/app-release.apk` (**`1.47 MB`**, firmado y verificado con `apksigner`).
- **Despliegue Físico y ADB Inalámbrico (`Xiaomi Redmi Note 10 Pro` — `583dcc77` / `192.168.1.35:5555`):** ✅ Instalado `app-release.apk` (`1.47 MB` R8) vía `platform-tools/adb.exe` (`v37.0.1`), arranque en frío en `1056 ms` (`PID 17301`, `versionName=2.1.0`, `versionCode=9`, **`0` errores `AndroidRuntime`**) y canal inalámbrico `192.168.1.35:5555` + mDNS OpenScreen operativos.

---

## Registro de Cierre — v2.2.0 (Estándar Visual `UI_DESIGN_STANDARDS.md`, Vibración + Auto-Marcado de Chequeo, Radar LAN Estilo WiFiman con MAC/NetBIOS/UPnP/mDNS, Notificaciones Nativas Android y Cero Espacios Vacíos)

### Qué cambió
1. **Estándar Visual Oficial (`UI_DESIGN_STANDARDS.md`) y eliminación de zonas vacías / regla innecesaria:**
   - Se creó `UI_DESIGN_STANDARDS.md` basado en *Material 3 Expressive*, *Android Adaptive Layouts* y suites técnicas de referencia (*Ubiquiti WiFiman*, *Castro* y *Fing*), imponiendo la composición en 3 bloques (Acción/Foco → Mosaicos Bento 2×2 → Panel de Detalle o Guía) para erradicar las zonas muertas inferiores en pantallas sin publicidad.
   - Se eliminó por completo la Regla Física (`PhysicalRulerCanvas`) de *Herramientas → Utilidades* y de `SensorGauges.kt`, rediseñando *Utilidades*, *GPS*, *Internet → Pruebas* e *Internet → Red Local* con mosaicos Bento cuantitativos y tarjetas ricas.
   - Se deduplicó el inventario de sensores en `SensorsRepository.kt` eliminando los clones `Wakeup / Non-wakeup` repetidos del kernel.
2. **Movimiento suave de la barra flotante (`Navigation.kt`):**
   - Se refinó el deslizamiento del dock flotante inferior a **`460 ms`** con curva cúbica desacelerada `CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)` y acumulador anti-temblor (`±32 px`) para una transición orgánica y fluida.
3. **Reparación del motor de vibración y auto-verificación de las 7 pruebas (`ToolsSensorsViewModel.kt`, `HardwareCheckDialog.kt`, `NavigationTabPages.kt`):**
   - Se migró la prueba de vibración a `VibrationAttributes.USAGE_ALARM` (API 33+) / `AudioAttributes.USAGE_ALARM` con triple pulso a máxima amplitud (`255`) para que Android 13–17 y HyperOS activen siempre el motor háptico físico aunque la vibración táctil esté silenciada.
   - `HardwareCheckDialog` ahora **marca automáticamente como `Aprobado`** cada una de las 7 pruebas apenas el hardware la confirma (ciclo de 5 colores de píxeles, `>= 2` dedos multitáctiles, motor de vibración, barrido estéreo L/R, pico de micrófono `>= 42 dB`, proximidad `< 2.5 cm` y botones `Vol +` / `Vol -`).
4. **Radar de Red Local (LAN) Profesional + SSID/BSSID Reales (`LanDeviceDiscoveryEngine.kt`, `LanVendorAndProtocolParser.kt`, `NetworkLanTab.kt`, `NetworkRepository.kt`):**
   - `NetworkCallback` ahora solicita `FLAG_INCLUDE_LOCATION_INFO` (API 31+) con fallback a `WifiInfo` para mostrar el **SSID real de la red Wi-Fi** y la **MAC del Router (`BSSID`)**.
   - Nuevo motor `LanDeviceDiscoveryEngine` compatible con Android 17 sin Root que combina: **NetBIOS NBSTAT (UDP 137)** (obteniendo nombre real de PCs Windows/NAS y **su dirección MAC física real de 6 bytes**), **SSDP/UPnP (UDP 1900 + XML `<friendlyName>`/`<manufacturer>`)**, **mDNS reverso (UDP 5353)**, banner HTTP por socket, catálogo OUI IEEE (incluyendo detección de MAC aleatoria privada) y barrido de **16 puertos TCP** para clasificar tipo de dispositivo, nombre, IP, MAC, fabricante y servicios.
5. **Notificaciones Nativas Reales de Android (`SystemNotificationHelper.kt` + `POST_NOTIFICATIONS`):**
   - Integración de `NotificationChannel` nativos en español (*Alertas de Temperatura y Salud* con enfriamiento anti-spam de 15 min, y *Reportes de Escaneo y Red* al finalizar auditorías del Escudo APK o escaneos LAN), más botón directo en *Salud → Alertas y notificaciones nativas* para activar/probar la notificación en la barra de Android.

### Por qué cambió
Revisión funcional y estética del usuario en su Xiaomi solicitando reparar la prueba de vibración y el estado `PENDIENTE` del Chequeo Técnico, eliminar la regla física, suavizar la velocidad de la barra flotante, potenciar el escáner LAN para identificar nombres, tipos de dispositivos, MAC y servicios, eliminar espacios vacíos adoptando un estándar oficial de diseño Android e integrar notificaciones nativas reales.

### Archivos afectados
- Nuevos: `UI_DESIGN_STANDARDS.md`, `app/src/main/kotlin/com/nexttools/app/core/notification/SystemNotificationHelper.kt`, `app/src/main/kotlin/com/nexttools/app/data/network/LanDeviceDiscoveryEngine.kt`, `app/src/main/kotlin/com/nexttools/app/data/network/LanVendorAndProtocolParser.kt`, `app/src/main/kotlin/com/nexttools/app/ui/screens/NetworkLanTab.kt`.
- Modificados: `app/build.gradle.kts`, `app/src/main/AndroidManifest.xml`, `AppContainer.kt`, `SystemModels.kt`, `Navigation.kt`, `NavigationTabPages.kt`, `HardwareCheckDialog.kt`, `SensorGauges.kt`, `ToolsSensorsViewModel.kt`, `HardwareMaintenanceViewModel.kt`, `StorageAndSecurityViewModel.kt`, `NetworkDiagnosticsViewModel.kt`, `NetworkRepository.kt`, `NetworkDiagnosticsProbes.kt`, `SensorsRepository.kt`, `HardwareHealthTab.kt`, `SensorsScreen.kt`, `SensorsTabsContent.kt`, `SensorsGpsTab.kt`, `NetworkScreen.kt`, `NextToolsSecurityAndMathTest.kt`, `README.md`, `ARCHITECTURE.md`, `MEMORY.md`.

### Decisiones técnicas tomadas
- **Subdivisión modular del motor LAN:** Para respetar de forma estricta el límite inmutable de `≤ 450` líneas por archivo (`CODING_STANDARDS.md`), el motor LAN se dividió en `LanDeviceDiscoveryEngine.kt` (~375 L), `LanVendorAndProtocolParser.kt` (~168 L) y `NetworkLanTab.kt` (~235 L).
- **Extracción legítima de MAC sin Root en Android 17:** Ante la restricción SELinux sobre `/proc/net/arp`, se combinaron las respuestas de protocolo de capa de aplicación (`NetBIOS NBSTAT Unit ID` de 6 bytes y `WifiInfo.getBssid()` del router) para obtener direcciones MAC y fabricantes OUI reales respetando íntegramente el sandbox de Android.

### Estado actual del sistema
- **Guardia Arquitectónica (`ArchitectureStandardsTest`):** ✅ `5/5` aprobadas (`0` archivos `.kt` > `450` líneas; máximo `SensorsRepository.kt` con `439` líneas).
- **Suite de Seguridad, Red y Telemetría (`NextToolsSecurityAndMathTest`):** ✅ `14/14` aprobadas (**Total: `19/19` pruebas unitarias en verde**).
- **Análisis Estático (`lintDebug` y `lintVitalRelease`):** ✅ `BUILD SUCCESSFUL` (`0` errores).
- **Artefacto Producción R8 (`assembleRelease`):** ✅ `app/build/outputs/apk/release/app-release.apk` (**`1.50 MB`**).
- **Despliegue en Vivo (`Xiaomi Redmi Note 10 Pro` — `583dcc77` y `192.168.1.35:5555`):** ✅ Instalado (`Success`), permiso `POST_NOTIFICATIONS` habilitado, lanzado en `734 ms` (**`PID 20508`**, `versionName=2.2.0`, `versionCode=10`) con **`0` errores fatales / `0` excepciones `AndroidRuntime`** en `logcat`.

---

## Registro de Cierre — v2.3.0 (Estándar Google Play Store, Material You Android 12+, Extended Icons, Buscador Rápido y Escáner QR/Barras Anti-Phishing)

### Qué cambió
1. **Material 3 Dynamic Color (Android 12+), Iconos Extendidos y Fluidez 120 FPS + Baseline Profiles:**
   - Se activó compatibilidad con colores dinámicos Material You (`dynamicDarkColorScheme` / `dynamicLightColorScheme`) en `Theme.kt` y `MainActivity.kt`, controlada por el campo persistido `dynamicColorEnabled` en `LocalAlertConfig` / `AlertPreferencesRepository` con interruptor en *Salud → Colores Material 3, alertas y notificaciones*.
   - Se integró `androidx.compose.material:material-icons-extended` en `NextToolsIcons.kt` aprovechando el *tree-shaking* de R8 (`app-release.apk` de **`2.34 MB`**).
   - Se optimizó `LiquidGlassBackground` con `Modifier.drawWithCache` y `GlassCard` con `remember(isDark)` en `GlassPrimitives.kt`, se desactivó la barra flotante al ocultarse (`hideProgress >= 0.98f` en `Navigation.kt`), se migraron `HardwareSecurityTab.kt` y `HardwareMaintenanceTab.kt` a `items(key = ...)` reciclables en `LazyColumn`, y se empaquetó `androidx.profileinstaller:profileinstaller` + `baseline-prof.txt` con compilación AOT (`compileReleaseArtProfile`).
2. **Buscador Rápido Superior y Recursos en Español (`QuickToolSearchSheet.kt`, `Navigation.kt`, `NextToolsViewModel.kt`, `strings.xml`):**
   - Se añadió el botón de búsqueda (`NextToolsIcons.Search`) en `NextToolsTopBar` abriendo `QuickToolSearchSheet` con las herramientas indexadas de NextTools para saltar directo a la pestaña y sub-pestaña (`SubTabRequest`) correspondiente.
   - Se centralizaron etiquetas principales de navegación, búsqueda y sub-pestañas en `app/src/main/res/values/strings.xml`.
3. **Escáner Mejorado de Códigos QR y Códigos de Barras 100 % Offline (`BarcodeSecurityAnalyzer.kt`, `QrBarcodeScannerTab.kt`, `QrScannerResultCards.kt`):**
   - Implementación nativa con **CameraX `1.4.2` + ZXing `3.5.3` 100 % offline** (sin Play Services ni telemetría), linterna integrada en visor, decodificación desde galería (`PickVisualMedia`), parser `WIFI:S:...` (SSID, tipo de seguridad y copia directa de clave), soporte de códigos comerciales (`EAN-13`, `UPC-A`, `Code-128`, `DataMatrix`, `PDF-417`), guardado en SQLite (`ESCÁNER QR`) y **auditoría anti-phishing** (`http://`, IP cruda, Punycode `xn--`, `@`, acortadores y `.apk`) en la nueva sub-pestaña `QR/Barras` de `Herramientas`.
4. **Cumplimiento Estricto Google Play Store, Concurrencia y SAF Exacto:**
   - Retiro completo de binarios `su`, escritura directa en nodos CPU del kernel, `KILL_BACKGROUND_PROCESSES` y reflexión no-SDK (`android.os.SystemProperties`, `PowerProfile`) en `SystemGovernanceRepository.kt`, `GameBoosterRepository.kt`, `HardwareRepository.kt`, `AndroidManifest.xml` (`allowBackup="false"`) y `proguard-rules.pro`.
   - Renombrado honesto a **"Auditor de Privacidad y Permisos APK"** y **"Limpieza Rápida"**; exigencia de keystore real al invocar `bundleRelease`.
   - Propagación obligatoria de `CancellationException` y desactivación de redirecciones ciegas (`instanceFollowRedirects = false`) en `NetworkDiagnosticsProbes.kt`; detección única de legibilidad `cpufreq` y lectura térmica cada `10 s` en `Dispatchers.IO`; y devolución exacta de `Set<String>` de URIs eliminadas en `StorageCleanerRepository.kt` + `StorageAndSecurityViewModel.kt`.

### Por qué cambió
Solicitud directa del usuario para integrar buscador superior de herramientas, Material 3 Dynamic Color (Android 12+), Material 3 Extended Icons, escáner mejorado de QR/códigos de barras con cámara y ejecutar íntegramente el plan de evolución al estándar Google Play Store a 120 FPS.

### Archivos afectados
- Nuevos: `app/src/main/baseline-prof.txt`, `app/src/main/kotlin/com/nexttools/app/data/scanner/BarcodeSecurityAnalyzer.kt`, `app/src/main/kotlin/com/nexttools/app/ui/screens/QrBarcodeScannerTab.kt`, `app/src/main/kotlin/com/nexttools/app/ui/components/QrScannerResultCards.kt`, `app/src/main/kotlin/com/nexttools/app/ui/components/QuickToolSearchSheet.kt`, `app/src/test/kotlin/com/nexttools/app/NextToolsPlayStoreAndScannerTest.kt`.
- Modificados: `gradle/libs.versions.toml`, `app/build.gradle.kts`, `app/proguard-rules.pro`, `app/src/main/AndroidManifest.xml`, `app/src/main/res/values/strings.xml`, `MainActivity.kt`, `Navigation.kt`, `NavigationTabPages.kt`, `NextToolsViewModel.kt`, `SystemModels.kt`, `AlertPreferencesRepository.kt`, `Theme.kt`, `GlassPrimitives.kt`, `NextToolsIcons.kt`, `SystemGovernanceRepository.kt`, `GameBoosterRepository.kt`, `HardwareRepository.kt`, `HardwareMaintenanceViewModel.kt`, `StorageAndSecurityViewModel.kt`, `RecordsHistoryViewModel.kt`, `NetworkDiagnosticsProbes.kt`, `StorageCleanerRepository.kt`, `HardwareScreen.kt`, `HardwareHealthTab.kt`, `HardwareSecurityTab.kt`, `HardwareMaintenanceTab.kt`, `HardwareSpecsTab.kt`, `SensorsScreen.kt`, `NetworkScreen.kt`, `README.md`, `ARCHITECTURE.md`, `UI_DESIGN_STANDARDS.md`, `MEMORY.md`.

### Decisiones técnicas tomadas
- **CameraX + ZXing `core` frente a ML Kit:** Elegido ZXing offline (`~250 KB` en R8) para evitar dependencias de Google Play Services en dispositivos con custom ROMs Android 17 y mantener la arquitectura 100 % local.
- **`java.net.URI` en analizador QR y exigencia de firma en `bundleRelease`:** Permite validar la auditoría anti-phishing en JUnit JVM puro sin Robolectric y blinda lanzamientos AAB de Play Store conservando intacto el flujo `assembleRelease` para ADB en el Xiaomi.

### Estado actual del sistema
- **Guardia Arquitectónica (`ArchitectureStandardsTest`):** ✅ `5/5` aprobadas (`0` archivos `.kt` > `450` líneas; máximo `Navigation.kt` con `440` líneas).
- **Suite de Seguridad, Escáner QR, SAF y Play Store (`NextToolsSecurityAndMathTest` + `NextToolsPlayStoreAndScannerTest`):** ✅ `18/18` aprobadas (**Total: `23/23` pruebas unitarias en verde**).
- **Análisis Estático (`lintDebug` y `lintVitalRelease`):** ✅ `BUILD SUCCESSFUL` (`0` errores).
- **Artefactos (`assembleDebug` y `assembleRelease` R8 + Baseline Profile):** ✅ `app-release.apk` (**`2.34 MB`**, firmado y verificado con `apksigner` SHA-256 `88dd95...`) y `app-debug.apk` (**`21.16 MB`**).
- **Despliegue en Vivo (`Xiaomi Redmi Note 10 Pro` — `192.168.1.35:5555`):** ✅ Instalado (`Success`), arranque en frío en `1084 ms` (**`PID 22367`**, `versionName=2.3.0`, `versionCode=11`, `targetSdk=36`) con **`0` errores fatales (`AndroidRuntime:E`)** en `logcat`.
