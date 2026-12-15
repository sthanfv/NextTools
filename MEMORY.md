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

---

## Registro de Cierre — Corrección de Arranque del Entorno de Desarrollo Android (v2.3.0)

### Qué cambió
1. **Eliminación del cuello de botella de dexing en frío (`NextToolsIcons.kt`, `app/build.gradle.kts`, `gradle/libs.versions.toml`):**
   - Se diagnosticó que el arranque inicial (`./gradlew assembleDebug`) excedía el tiempo límite del entorno (~5 minutos en frío) porque `androidx.compose.material:material-icons-extended` introducía más de 10 000 clases de iconos y ~67.8 MB de DEX sin comprimir en compilaciones Debug (donde R8 está desactivado).
   - Se extrajeron directamente los trazos vectoriales oficiales 24×24 Material 3 Rounded de los 34 iconos usados por la aplicación y se embebieron con carga perezosa (`by lazy` + `addPathNodes`) en `NextToolsIcons.kt` (`260` líneas, cumpliendo estrictamente el límite `≤ 450` líneas), retirando la dependencia pesada `material-icons-extended` sin alterar un solo píxel ni firma pública de la interfaz.
2. **Aceleración del demonio Gradle (`gradle.properties`):**
   - Se amplió el heap JVM de Gradle a `-Xmx4096m -XX:MaxMetaspaceSize=1024m` y se habilitó `org.gradle.parallel=true` para eliminar la presión de GC durante compilación y empaquetado.

### Por qué cambió
El usuario reportó que el servidor de desarrollo no arrancó (`The dev server didn't start, please fix it`). La investigación de procesos en vivo confirmó que `./gradlew assembleDebug` quedaba atascado >3 minutos en D8 dexing sobre `material-icons-extended` bajo un heap reducido de 2 GB.

### Archivos afectados
- `app/src/main/kotlin/com/nexttools/app/ui/components/NextToolsIcons.kt`
- `app/build.gradle.kts`
- `gradle/libs.versions.toml`
- `gradle.properties`
- `README.md`, `ARCHITECTURE.md`, `MEMORY.md`

### Decisiones técnicas tomadas
- **Vectores oficiales Material 3 embebidos en lugar de dependencia `material-icons-extended`:** Mantiene fidelidad visual 100 % idéntica (`autoMirror = true` en `OpenExternal`, mismos trazos `Rounded`), reduce el DEX Debug a la mitad (de `67.8 MB` a `35.1 MB`), baja `app-debug.apk` de `22 MB` a `15 MB` y garantiza arranques y reinicios rápidos del servidor de desarrollo.

### Estado actual del sistema
- **Pruebas Unitarias (`./gradlew testDebugUnitTest --no-daemon`):** ✅ **23/23 PASADAS** (incluyendo guardia `≤ 450` líneas de `ArchitectureStandardsTest`, `NextToolsIcons.kt` = `260` líneas).
- **Compilación APK Debug (`compile_applet` / `assembleDebug`):** ✅ EXITOSA (`app/build/outputs/apk/debug/app-debug.apk`, `15 MB`, firma `CN=Android Debug` verificada con `apksigner`).
- **Análisis Estático (`lint_applet`) y Reinicio (`restart_dev_server`):** ✅ Validado en el cierre de la entrega.
- **Documentación (`README.md`, `ARCHITECTURE.md`, `MEMORY.md`):** ✅ 100 % sincronizada en español.

---

## Registro de Cierre — Remediación Integral de Estándares de Producción y Seguridad (v2.3.0)

### Qué cambió
Se ejecutó el plan completo en 3 fases para cerrar vulnerabilidades de red/QR, riesgos de estabilidad en dispositivos reales y brechas de entrega Release/CI:

1. **Fase 1 — Endurecimiento de seguridad (Red, Escáner QR y Privacidad):**
   - **SSDP/UPnP y sockets LAN (`LanDeviceDiscoveryEngine.kt`):** Nueva validación `parseSafeSsdpLocation` que exige `http://`, IP privada RFC 1918 idéntica al emisor UDP, puerto `1..65535`, ausencia de credenciales incrustadas y bloqueo de inyección CRLF; límite máximo de `128` dispositivos SSDP y nueva lectura acotada `readBoundedUtf8` (`8 KB` UPnP / `4 KB` banner HTTP) en lugar de `readText()` sin techo.
   - **Sondas HTTPS y clima (`NetworkDiagnosticsProbes.kt`, `SensorsRepository.kt`):** Desactivación de redirecciones automáticas (`instanceFollowRedirects = false`) en IP pública, test de velocidad y Open-Meteo; lectura acotada en bytes (`readBoundedStreamText`), validación estricta IPv4/IPv6 en `isValidPublicIpResponse` y validación de rango de coordenadas GPS.
   - **Escáner QR anti-phishing y secretos Wi-Fi (`BarcodeSecurityAnalyzer.kt`, `QrScannerResultCards.kt`):** Bloqueo como riesgo `ALTO` (no accionable) de `data:`, `content:`, `vbscript:` y códigos telefónicos USSD/MMI (`tel:*#...`); aviso `REVISION` en `smsto:`/`sms:` con texto prellenado; detección de dominios Unicode no ASCII e IPv6 literales; parser Wi-Fi con soporte completo de escapes RFC (`\;`, `\:`, `\\`); `isWebUrl()` insensible a mayúsculas corrigiendo el bypass de Modo Offline; diálogo `AlertDialog` obligatorio antes de abrir enlaces de riesgo `ALTO`; ocultamiento visual de contraseñas Wi-Fi, bandera `ClipDescription.EXTRA_IS_SENSITIVE = true` en Android 13+ al copiar y redacción obligatoria (`sanitizeQrForHistoryPersistence`) antes de guardar en SQLite.

2. **Fase 2 — Estabilidad, memoria, SQLite y `StrictMode`:**
   - **Galería QR anti-OOM (`QrImageDecodeSupport.kt`, `QrBarcodeScannerTab.kt`):** Nuevo módulo dedicado que aplica submuestreo previo (`ImageDecoder.setTargetSize` + `ALLOCATOR_SOFTWARE` en API 28+, y doble pasada `BitmapFactory` con `calculateSampleSize` en API 26–27) y reciclado garantizado en `finally`.
   - **CameraX no bloqueante (`QrBarcodeScannerTab.kt`):** Eliminación del bloqueo `providerFuture.get()` en `onDispose` usando referencia `resolvedProvider`, bandera `disposed` y limpieza `onCameraBound(null)`.
   - **SQLite acotado (`DiagnosticDatabase.kt`):** Límite por defecto en consultas (`DEFAULT_QUERY_LIMIT = 200`), retención transaccional automática (`MAX_RETAINED_RECORDS = 500`) y truncado seguro en JSON válido (`sanitizePayloadForStorage`, techo `128 KB`) para prevenir `SQLiteBlobTooBigException`.
   - **Cero E/S de disco en hilo principal (`NextToolsViewModel.kt`):** Carga y guardado de `AlertPreferencesRepository` trasladados a `Dispatchers.IO`, eliminando violaciones de `StrictMode`.
   - **Transparencia Play Store Android 11+ (`HardwareSecurityTab.kt`):** Subtítulo actualizado para comunicar con honestidad la auditoría de aplicaciones visibles sin requerir `QUERY_ALL_PACKAGES`.

3. **Fase 3 — Estándar Release, ProGuard, CI y nueva suite de pruebas:**
   - **Build y firma segura (`build.gradle.kts`, `app/build.gradle.kts`, `gradle/libs.versions.toml`):** Retiro del plugin sin uso `kotlin.serialization`; `assembleRelease` ahora falla por seguridad si no hay keystore real (salvo bandera explícita `-PallowUnsignedReleaseCheck=true` para verificación R8 en CI, generando APK explícitamente sin firma en lugar de firmar silenciosamente en debug).
   - **ProGuard / R8 (`app/proguard-rules.pro`):** Eliminación de `android.util.Log` (`v/d/i`) en release con `-assumenosideeffects` y retiro del `-keep` amplio innecesario sobre `domain.model.**`.
   - **Pipeline CI (`.github/workflows/android-ci.yml`):** Incorporación de `gradle/actions/wrapper-validation@v4`, ejecución de `lintVitalRelease` y verificación R8 honesta con `-PallowUnsignedReleaseCheck=true`.
   - **Pruebas nuevas (`ProductionSecurityHardeningTest.kt`):** 6 pruebas exhaustivas cubriendo SSDP/SSRF/CRLF, lectura acotada anti-OOM, validación IP pública, QR peligrosos/USSD/Unicode/Offline, Wi-Fi escapado + redacción SQLite, y submuestreo galería + recorte de payload SQLite.

### Por qué cambió
El usuario solicitó iniciar y ejecutar la remediación integral de seguridad, estabilidad, datos y pruebas adicionales tras la auditoría completa del sistema, con objetivo de llevar NextTools a estándares reales de producción.

### Archivos afectados
- Nuevos: `app/src/main/kotlin/com/nexttools/app/data/scanner/QrImageDecodeSupport.kt`, `app/src/test/kotlin/com/nexttools/app/ProductionSecurityHardeningTest.kt`.
- Modificados: `LanDeviceDiscoveryEngine.kt`, `NetworkDiagnosticsProbes.kt`, `SensorsRepository.kt`, `BarcodeSecurityAnalyzer.kt`, `QrScannerResultCards.kt`, `QrBarcodeScannerTab.kt`, `DiagnosticDatabase.kt`, `NextToolsViewModel.kt`, `HardwareSecurityTab.kt`, `build.gradle.kts`, `app/build.gradle.kts`, `gradle/libs.versions.toml`, `app/proguard-rules.pro`, `.github/workflows/android-ci.yml`, `README.md`, `ARCHITECTURE.md`, `MEMORY.md`.

### Decisiones técnicas tomadas
- **Serialización JSON pura en utilidades de seguridad (`BarcodeSecurityAnalyzer` y `DiagnosticDatabase`):** Evita depender de `org.json.JSONObject` (stubbed en `android.jar` de pruebas JVM locales), permitiendo ejecutar pruebas unitarias rápidas en JVM pura sin Robolectric y manteniendo 100 % validez JSON en Android.
- **Extracción de `QrImageDecodeSupport.kt`:** Separa el procesamiento binario/YUV y submuestreo de galería de la lógica anti-phishing de `BarcodeSecurityAnalyzer.kt`, manteniendo todos los archivos estrictamente bajo el estándar `≤ 450` líneas.

### Estado actual del sistema
- **Pruebas Unitarias (`./gradlew testDebugUnitTest --no-daemon`):** ✅ **29/29 PASADAS** (`ArchitectureStandardsTest` 5/5 con `0` archivos > 450 líneas + `NextToolsSecurityAndMathTest` 14/14 + `NextToolsPlayStoreAndScannerTest` 4/4 + `ProductionSecurityHardeningTest` 6/6).
- **Análisis Estático Release (`lintVitalRelease`) y Debug (`lint_applet`):** ✅ `BUILD SUCCESSFUL` (`0` errores bloqueantes).
- **Compilación Release R8 (`assembleRelease -PallowUnsignedReleaseCheck=true`):** ✅ `app-release-unsigned.apk` (`2.4 MB`, R8 + ShrinkResources + Baseline Profile compilado y logs stripped).
- **Compilación Debug (`compile_applet`):** ✅ Validada en el cierre final.
- **Documentación (`README.md`, `ARCHITECTURE.md`, `MEMORY.md`):** ✅ 100 % sincronizada en español.

---

## Registro de Cierre — Corrección de Fallas Críticas P0/P1 y Notificaciones Nativas 100 % en Español (v2.3.0)

### Qué cambió
A partir de la auditoría adversarial del código completo y la exigencia de notificaciones 100 % en español con reporte real de estado de cada tarea, se corrigieron de raíz todas las fallas críticas detectadas:

1. **Bloque P0 — Integridad de datos, estabilidad nativa y bypasses QR:**
   - **Anti-pérdida de datos en limpiador SAF (`StorageCleanerRepository.kt`):** `walkDirectory` ahora devuelve `WALK_INCOMPLETE_OR_UNREADABLE (-1)` ante cursor nulo, `SecurityException` o tope de profundidad/archivos, y usa `isDirectoryVerifiedEmpty(...)` para que jamás se marque como `CARPETA_VACIA` una carpeta no legible o truncada.
   - **Ciclo de vida seguro de `AudioTrack` (`HardwareActuatorController.kt`):** Serialización mediante `Mutex`, control por generación atómica y propiedad exclusiva de `track.release()` en el `finally` del hilo reproductor (`stopSpeakerAudio()` solo pausa y vacía de forma sincronizada), eliminando el riesgo de crash nativo en `ON_STOP`.
   - **Cierre de bypasses anti-phishing QR (`BarcodeSecurityAnalyzer.kt`, `QrPayloadParsers.kt`):** Las URLs malformadas que rompen `java.net.URI(...)` o emplean barras invertidas `\` ahora se marcan siempre como `ALTO` (no accionables) manteniendo la inspección de `http://`, `@` y `.apk`; se bloquean códigos USSD codificados en porcentaje (`tel:*%2306%23`), se advierten pausas DTMF (`,` / `;`) y se detectan IPs ofuscadas (decimal, hexadecimal y abreviada).
   - **Cero lecturas de disco en hilo principal y sin carreras de arranque (`AlertPreferencesRepository.kt`, `NextToolsViewModel.kt`, `HardwareMaintenanceViewModel.kt`):** `AlertPreferencesRepository` expone un único `StateFlow` (`configFlow` + `currentConfig` en RAM) con `ensureLoaded()` protegido contra sobreescritura de cambios del usuario y lectura lazy de `SharedPreferences`.

2. **Bloque P1 — Notificaciones nativas 100 % en español, concurrencia, SQLite, LAN, APK y cámara:**
   - **Notificaciones de estado de tareas y traductor al español (`SystemNotificationHelper.kt` + los 5 ViewModels + `HardwareHealthTab.kt` + `NetworkDiagnosticsProbes.kt`):** Nuevo enum `TaskNotificationStatus` (*Completado / Atención requerida / Cancelado / Error*), método `notifyTaskStatus(...)` y traductor `translateThrowableToSpanish(...)` para impedir que excepciones técnicas en inglés (*Timed out waiting for...*, *UnknownHostException*, *Connection refused*, etc.) lleguen al usuario. Se cablearon notificaciones nativas reales en español al finalizar Auditoría APK, Escaneo/Limpieza SAF, Pruebas de Red (Latencia/Velocidad/DNS/HTTPS), Escaneo LAN, Limpieza Rápida, Exportaciones PDF/CSV/JSON y Alertas Preventivas de Temperatura + Cargador Lento; `HardwareHealthTab` reutiliza el singleton de `AppContainer`.
   - **Concurrencia sin fugas (`TaskOrchestrator.kt`):** Registro multijob por carril (`activeJobsByLane`) con `CoroutineStart.LAZY` e `invokeOnCompletion` para que `replaceExisting = false` nunca pierda referencias ni deje `Job` completados atascados.
   - **SQLite y exportación fiel (`DiagnosticDatabase.kt`, `RecordsHistoryViewModel.kt`):** `sanitizePayloadForStorage` mide la longitud final *ya escapada* garantizando `length <= maxChars`; nuevo `getAllRecordsForExport()` exporta hasta los `500` registros retenidos y verifica que `openOutputStream(uri)` no sea nulo antes de reportar éxito.
   - **Red, Escáner APK, CameraX y Widget (`LanDeviceDiscoveryEngine.kt`, `NetworkRepository.kt`, `AppSecurityScannerRepository.kt`, `QrBarcodeScannerTab.kt`, `NextToolsWidgetProvider.kt`):** SSDP restringido a la subred local activa (`expectedSubnetPrefix`) + deadline de reloj en `readBoundedUtf8` anti *slow-drip*; validación IPv4 `0..255` en `isValidHost`; firmas precisas de rutas SDK (`matchTrackerInApkEntry`) que descartan recursos `res/` + revisión del historial completo de certificados de firma; creación de `analysisExecutor` dentro de `DisposableEffect(lifecycleOwner)`; y rate-limit de `2 s` en `NextToolsWidgetProvider`.

3. **Bloque P2 — Suite adversarial de regresión (`CriticalAuditRegressionTest.kt`):**
   - 7 nuevas pruebas unitarias enfocadas directamente en reproducir y bloquear cada falla corregida (SAF, bypasses QR, concurrencia `TaskOrchestrator`, peor caso de escape SQLite, traducción 100 % español de notificaciones/errores, falsos positivos SDK APK, *slow-drip* LAN, IPv4 inválida y anti-spam del widget).

### Por qué cambió
Respuesta directa a la auditoría crítica del código solicitada por el usuario para erradicar fallas reales de pérdida de datos, cierres nativos, bypasses de seguridad, fugas de concurrencia y notificaciones incompletas o con textos técnicos en inglés antes de instalar en el teléfono.

### Archivos afectados
- Nuevos: `app/src/main/kotlin/com/nexttools/app/data/scanner/QrPayloadParsers.kt`, `app/src/test/kotlin/com/nexttools/app/CriticalAuditRegressionTest.kt`.
- Modificados: `StorageCleanerRepository.kt`, `HardwareActuatorController.kt`, `BarcodeSecurityAnalyzer.kt`, `AlertPreferencesRepository.kt`, `SystemNotificationHelper.kt`, `TaskOrchestrator.kt`, `DiagnosticDatabase.kt`, `LanDeviceDiscoveryEngine.kt`, `NetworkRepository.kt`, `NetworkDiagnosticsProbes.kt`, `AppSecurityScannerRepository.kt`, `QrBarcodeScannerTab.kt`, `NextToolsWidgetProvider.kt`, `HardwareHealthTab.kt`, `NextToolsViewModel.kt`, `HardwareMaintenanceViewModel.kt`, `StorageAndSecurityViewModel.kt`, `NetworkDiagnosticsViewModel.kt`, `RecordsHistoryViewModel.kt`, `ToolsSensorsViewModel.kt`, `README.md`, `ARCHITECTURE.md`, `MEMORY.md`.

### Decisiones técnicas tomadas
- **Propiedad única de `AudioTrack.release()`:** Evita carreras nativas entre `ON_STOP` (hilo principal) y el bucle de escritura PCM (`Dispatchers.Default`), ya que `pause()/flush()` son seguros para desbloquear `write()` mientras la liberación nativa se confina al bloque `finally`.
- **Extracción de `QrPayloadParsers.kt`:** Mantiene todos los archivos de `app/src/main/kotlin/` estrictamente por debajo de `450` líneas (verificado automáticamente por `ArchitectureStandardsTest`).

### Estado actual del sistema
- **Pruebas Unitarias (`./gradlew testDebugUnitTest --no-daemon`):** ✅ **36/36 PASADAS** (`ArchitectureStandardsTest` 5/5 + `NextToolsSecurityAndMathTest` 14/14 + `NextToolsPlayStoreAndScannerTest` 4/4 + `ProductionSecurityHardeningTest` 6/6 + `CriticalAuditRegressionTest` 7/7).
- **Análisis Estático (`lintVitalRelease` y `lint_applet`):** ✅ Validado en el cierre final.
- **Compilación Release R8 (`assembleRelease -PallowUnsignedReleaseCheck=true`) y Debug (`compile_applet`):** ✅ Validado en el cierre final.
- **Documentación (`README.md`, `ARCHITECTURE.md`, `MEMORY.md`):** ✅ 100 % sincronizada en español.



---

## Registro de Cierre — Pipeline CI con Verificación de Firma (`apksigner`), Integridad SHA-256 y Entrega Instalable (v2.3.0)

### Qué cambió
1. **Entrega verificada en GitHub Actions (`.github/workflows/android-ci.yml`):**
   - Se incorporó disparo manual (`workflow_dispatch`) además de `push` a `main`, etiquetas `v*` y `pull_request`.
   - Se agregó compilación automática de `app-debug.apk` instalable en teléfono, verificación obligatoria de firma criptográfica mediante `apksigner verify --verbose --print-certs`, generación de `SHA256SUMS_DEBUG.txt` + `FIRMA_Y_SHA256_DEBUG.txt` y publicación del resumen de huellas en `$GITHUB_STEP_SUMMARY` bajo el artefacto `nexttools-debug-instalable-apk`.
   - Se añadió soporte seguro de firma oficial `Release` R8 mediante los 4 *GitHub Secrets* (`NEXTTOOLS_KEYSTORE_BASE64`, `NEXTTOOLS_KEYSTORE_PASSWORD`, `NEXTTOOLS_KEY_ALIAS`, `NEXTTOOLS_KEY_PASSWORD`) bloqueado en `pull_request`, con permisos `0600` (`umask 077`), validación obligatoria de `apksigner`, `SHA256SUMS_RELEASE.txt` y borrado garantizado (`if: always()` con `shred -u` / `rm -f`) del keystore temporal al finalizar.
   - Si los secretos de producción aún no están configurados, el pipeline mantiene la verificación R8 sin firma (`nexttools-r8-ci-check-sin-firma`) con suma `SHA-256` y guía en el resumen de ejecución.
2. **Documentación sincronizada (`README.md`, `ARCHITECTURE.md`, `MEMORY.md`):**
   - Documentación completa en español sobre descarga de artefactos verificados, huellas `SHA-256` y configuración de los 4 secretos de firma Release en GitHub Actions.

### Por qué cambió
El usuario solicitó dejar el pipeline listo para descargar el APK directo en su teléfono desde su repositorio original priorizando la integridad del archivo (`SHA-256`) y la verificación de su firma criptográfica.

### Archivos afectados
- `.github/workflows/android-ci.yml`
- `README.md`
- `ARCHITECTURE.md`
- `MEMORY.md`

### Decisiones técnicas tomadas
- **Limpieza garantizada y mínimo privilegio en CI:** El flujo mantiene `permissions: contents: read`, impide acceso a secretos de firma en `pull_request` y elimina siempre el archivo temporal de keystore en un paso `if: always()`.
- **Verificación estricta con `apksigner` + `sha256sum`:** Cualquier fallo de firma o integridad detiene el flujo antes de publicar el artefacto, garantizando que el usuario pueda cotejar el hash `SHA-256` del APK y del certificado firmante directamente desde el navegador del teléfono.

### Estado actual del sistema
- **Sintaxis YAML de `.github/workflows/android-ci.yml`:** ✅ Validada.
- **Compilación y verificación local (`apksigner verify` + `sha256sum` + `compile_applet` + `lint_applet`):** ✅ Validado en el cierre final.
- **Documentación (`README.md`, `ARCHITECTURE.md`, `MEMORY.md`):** ✅ 100 % sincronizada en español.


---

## Registro de Cierre — Consolidación y Verificación Integral v2.3.1 (`versionCode = 12`) + Entrega Remota Firmada

### Qué cambió
1. **Auditoría cruzada ZIP del usuario vs. GitHub (`origin/main` `1b2b3b0`):**
   - Se verificó byte por byte que los 103 archivos del paquete subido por el usuario (`nexttools-14-dic-2026-12-23-17-p-m.zip`) coinciden al **100 %** con el commit `1b2b3b0` en `origin/main` de `sthanfv/NextTools` (descartando archivos del contenedor web externo `package.json`, `tsconfig.json`, `vite.config.ts` y `public/`).
   - Se diagnosticó la causa exacta del fallo de GitHub Actions (`conclusion: startup_failure`, `path: BuildFailed`, `0 s`, `jobs: []`): restricción de ejecución de Actions a nivel de cuenta/facturación de GitHub para repositorios privados, no error de compilación del código Android.
2. **Elevación de versión a `v2.3.1` (`versionCode = 12`) y empaquetado instalable compatible:**
   - Se elevó `versionCode = 12` y `versionName = "2.3.1"` en `app/build.gradle.kts` para garantizar actualización directa en caliente sobre `v2.3.0` (`versionCode = 11`) en el `Xiaomi Redmi Note 10 Pro` del usuario sin pérdida del historial SQLite.
   - Se alineó (`zipalign -p 4`) y firmó (`apksigner`) el binario `Release` R8 con el certificado local del desarrollador (`SHA-256: 88dd9538fa746117e83f8e08ec0b8ae554ba5bddbc2c016bdcf7c8822de7e507`), generando `NextTools-v2.3.1-R8-instalable.apk` (**`2.35 MB`**) y `NextTools-v2.3.1-debug.apk` (**`14.28 MB`**).

### Por qué cambió
El usuario solicitó verificar sus propios arreglos adjuntados en ZIP frente a lo subido a GitHub, diagnosticar qué falló al subirlo y entregarle el APK compilado por una vía accesible en remoto desde su teléfono móvil.

### Archivos afectados
- `app/build.gradle.kts`
- `README.md`
- `ARCHITECTURE.md`
- `MEMORY.md`

### Decisiones técnicas tomadas
- **Doble canal privado de entrega remota (Google Drive `fv9316@gmail.com` + GitHub Releases `v2.3.1`):** Como el teléfono se encuentra fuera de la red local ADB y el repositorio GitHub es privado, publicar el APK R8 firmado (`2.35 MB`) tanto en `GitHub Releases` como en una carpeta privada de su propio Google Drive permite descargarlo e instalarlo con un toque desde el teléfono sin exponer enlaces públicos.

### Estado actual del sistema
- **Guardia Arquitectónica (`ArchitectureStandardsTest`):** ✅ `5/5` aprobadas (`0` archivos `.kt` > `450` líneas; máximo `SensorsRepository.kt` con `446` líneas).
- **Suite Total de Pruebas Unitarias (`testDebugUnitTest`):** ✅ **`36/36` aprobadas (`0` fallos, `0` errores)** (`ArchitectureStandardsTest` 5 + `NextToolsSecurityAndMathTest` 14 + `NextToolsPlayStoreAndScannerTest` 4 + `ProductionSecurityHardeningTest` 6 + `CriticalAuditRegressionTest` 7).
- **Análisis Estático (`lintDebug` y `lintVitalRelease`):** ✅ `BUILD SUCCESSFUL` (`0` errores).
- **Artefactos Firmados Verificados (`apksigner verify`):**
  - `NextTools-v2.3.1-R8-instalable.apk` (**`2.35 MB`**, `SHA-256: D7B82FC37F23681430518EEA85C52DC0F59FBC890E1876575F51E711D4FAA468`).
  - `NextTools-v2.3.1-debug.apk` (**`14.28 MB`**, `SHA-256: 761AC4899A3D22C468F0A5F3CE0A5EB8A57D6AAB3BB6AA521A6383D24ED47A01`).

---

## Registro de Cierre — Rediseño Oficial del Logotipo Adaptativo `NT` (Estándar Google Adaptive Icons v2.3.1)

### Qué cambió
1. **Monograma Geométrico Esculpido `NT` (`ic_launcher_foreground.xml`, `ic_launcher_background.xml`, `ic_launcher_monochrome.xml`, `ic_stat_nexttools.xml`):**
   - **Fondo sin cortes duros (`ic_launcher_background.xml`):** Se reemplazaron los dos círculos planos translúcidos por un degradado azul noche profundo con dos halos **radiales** suaves (`#00E5FF` y `#34D399` fundidos a `0 %` opacidad) que se adaptan limpiamente a cualquier máscara de lanzador (círculo, squircle, gota o cuadrado redondeado).
   - **Foreground sin caja interior (`ic_launcher_foreground.xml`):** Se eliminó el recuadro interior que chocaba con máscaras circulares y se esculpió el monograma `NT` mediante polígonos geométricos sólidos con simetría óptica, separación en espacio negativo (`3 dp`), biseles sutiles de precisión, sombra suave Material 3 y degradado cian→esmeralda en la `T`, estrictamente dentro de la zona segura de `66×66 dp` (`x = 28..80`, `y = 36..72`).
   - **Consistencia 1:1 en Android 13+ y notificaciones (`ic_launcher_monochrome.xml` e `ic_stat_nexttools.xml`):** Ambos vectores comparten exactamente la misma silueta geométrica sólida escalada con precisión a `108 dp` (Material You temático) y `24 dp` (barra de estado y encabezados de notificaciones).
2. **Documentación sincronizada (`README.md`, `MEMORY.md`):**
   - Registro completo de la nueva identidad vectorial adaptativa `NT` en español.

### Por qué cambió
El usuario solicitó rediseñar el logotipo `NT` al estándar profesional de diseño Android (eligiendo la propuesta 1 de monograma geométrico esculpido) antes de subir y compilar el nuevo APK.

### Archivos afectados
- `app/src/main/res/drawable/ic_launcher_background.xml`
- `app/src/main/res/drawable/ic_launcher_foreground.xml`
- `app/src/main/res/drawable/ic_launcher_monochrome.xml`
- `app/src/main/res/drawable/ic_stat_nexttools.xml`
- `README.md`, `MEMORY.md`

### Decisiones técnicas tomadas
- **Polígonos rellenos con grosor óptico calibrado en lugar de trazos `stroke` simples:** Garantiza nitidez de marca a cualquier densidad (`mdpi` hasta `xxxhdpi`), evita colisiones en la unión de la `N` y la `T` y mantiene legibilidad instantánea en el ícono monocromo de `24 dp` de la barra de estado.

### Estado actual del sistema
- **Pruebas unitarias (`testDebugUnitTest`), Lint (`lintVitalRelease` y `lint_applet`) y compilación (`assembleRelease -PallowUnsignedReleaseCheck=true` y `compile_applet`):** ✅ Validado en el cierre final.
- **Documentación (`README.md`, `ARCHITECTURE.md`, `MEMORY.md`):** ✅ 100 % sincronizada en español.

---

## Registro de Cierre — Incremento de Versión a `v2.3.2` (`versionCode = 13`)

### Qué cambió
- Se incrementó la versión de lanzamiento en `app/build.gradle.kts` a `versionName = "2.3.2"` y `versionCode = 13` (propagándose automáticamente a `BuildConfig.VERSION_NAME`, reportes PDF y exportaciones JSON).
- Se sincronizaron las referencias de versión en `ic_launcher_foreground.xml`, `README.md`, `ARCHITECTURE.md` y `MEMORY.md`.

### Por qué cambió
Solicitud directa del usuario para distinguir el nuevo release (que agrupa las notificaciones estándar Google Android y el logotipo adaptativo `NT` rediseñado) respecto de `v2.3.1` (`versionCode = 12`) y permitir actualización directa en el dispositivo.

### Archivos afectados
- `app/build.gradle.kts`
- `app/src/main/res/drawable/ic_launcher_foreground.xml`
- `README.md`, `ARCHITECTURE.md`, `MEMORY.md`

### Decisiones técnicas tomadas
- **Incremento conjunto de `versionCode` (`12 → 13`) y `versionName` (`2.3.1 → 2.3.2`):** Garantiza que Android reconozca el paquete como actualización válida sobre `v2.3.1` conservando los datos locales cuando se firma con el mismo certificado.

### Estado actual del sistema
- **Compilación (`compile_applet`) y Análisis Estático (`lint_applet`):** ✅ Validado en el cierre final.
- **Documentación (`README.md`, `ARCHITECTURE.md`, `MEMORY.md`):** ✅ 100 % sincronizada en español.

---

## Registro de Cierre — Configuración de Compilación en la Nube con Codemagic (`codemagic.yaml`, v2.3.2)

### Qué cambió
- Se creó `/codemagic.yaml` con 2 flujos nativos Android (`linux_x2`, `java: 21`):
  1. `nexttools-android-instalable`: ejecuta pruebas unitarias (`testDebugUnitTest`), compila `app-debug.apk`, verifica firma criptográfica con `apksigner verify --verbose --print-certs`, genera `SHA256SUMS_DEBUG.txt` y `FIRMA_Y_SHA256_DEBUG.txt` y publica los 3 artefactos descargables.
  2. `nexttools-android-release-firmado`: soporta firma oficial Release R8 leyendo el grupo de variables `nexttools_signing` con limpieza garantizada (`trap 'shred -u ...' EXIT`) del keystore temporal.
- Se sincronizaron `README.md`, `ARCHITECTURE.md` y `MEMORY.md` en español.

### Por qué cambió
El usuario conectó el repositorio `sthanfv/NextTools` a Codemagic desde su teléfono para compilar y descargar el APK `v2.3.2` gratis en la nube mientras GitHub Actions permanece bloqueado por facturación.

### Archivos afectados
- Nuevo: `codemagic.yaml`.
- Modificados: `README.md`, `ARCHITECTURE.md`, `MEMORY.md`.

### Decisiones técnicas tomadas
- **Cero PII ni secretos en `codemagic.yaml`:** Sin correos personales ni credenciales incrustadas; el flujo Debug no exige secretos para pruebas inmediatas y el flujo Release usa variables cifradas de entorno + limpieza automática en `trap EXIT`.

### Estado actual del sistema
- **Compilación (`compile_applet`) y Análisis Estático (`lint_applet`):** ✅ Validado en el cierre final.
- **Documentación (`README.md`, `ARCHITECTURE.md`, `MEMORY.md`):** ✅ 100 % sincronizada en español.

---

## Registro de Cierre — Corrección de Instancia Gratuita Codemagic (`mac_mini_m2`) y Compatibilidad macOS/Linux (`codemagic.yaml`)

### Qué cambió
- Se cambió `instance_type: linux_x2` (reservada al plan de pago) por `instance_type: mac_mini_m2` (incluida en los 500 min/mes gratuitos de Codemagic) en ambos flujos de `codemagic.yaml`.
- Se aseguró compatibilidad dual macOS/Linux en el cálculo `SHA-256` (`sha256sum` con fallback automático a `shasum -a 256`) y decodificación portable Base64 mediante `python3`.
- Se actualizó `ARCHITECTURE.md` y `MEMORY.md` en español.

### Por qué cambió
Codemagic rechazó `linux_x2` en el plan gratuito del usuario con *"The selected instance type is not available with the current billing plan."*

### Archivos afectados
- `codemagic.yaml`, `ARCHITECTURE.md`, `MEMORY.md`.

### Decisiones técnicas tomadas
- **`mac_mini_m2` + scripts portables BSD/GNU:** Permite compilar gratis sin tarjeta en la máquina Apple Silicon M2 gratuita de Codemagic y previene errores por diferencias entre utilidades GNU (`sha256sum`/`base64 --decode`) y macOS (`shasum -a 256`).

### Estado actual del sistema
- **Validación estructural de `codemagic.yaml`, `compile_applet` y `lint_applet`:** ✅ Validado en el cierre final.

---

## Registro de Cierre — Baseline Profiles Oficial (120 FPS), Pruebas Instrumentadas Compose (JUnit4) y Optimización Máxima R8 / Recursos (`v2.3.2`)

### Qué cambió
1. **Baseline Profiles y Startup Profiles oficiales (`app/build.gradle.kts`, `:baselineprofile`, `baseline-prof.txt`, `startup-prof.txt`):**
   - Se integró el plugin oficial `androidx.baselineprofile` (`1.5.0`) en `app/build.gradle.kts` con bloque `baselineProfile { mergeIntoMain = true; dexLayoutOptimization = true; saveInSrc = true; automaticGenerationDuringBuild = false }` y dependencia `baselineProfile(project(":baselineprofile"))`.
   - Se creó el módulo dedicado `:baselineprofile` (`com.android.test`) con `BaselineProfileGenerator.kt` (UiAutomator sobre arranque en frío, scroll fling a 120 FPS, sub-pestañas, dock inferior y Buscador Rápido) y `StartupBenchmarks.kt` (`StartupTimingMetric` + `FrameTimingMetric` comparando `CompilationMode.None()` vs `BaselineProfileMode.Require`).
   - Se enriqueció `app/src/main/baseline-prof.txt` (incluyendo rutas críticas de `androidx.compose.animation.core`, `foundation.lazy`, `foundation.pager` y `ui.graphics`) y se creó `app/src/main/startup-prof.txt` para optimizar el empaquetado DEX inicial (`classes.dex`).
2. **Suite de Pruebas Instrumentadas JUnit4 + Compose Test Rule (`app/src/androidTest/`):**
   - Se declaró explícitamente `testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"` en `app/build.gradle.kts`.
   - Se amplió `NextToolsScreensTest.kt` (`@RunWith(AndroidJUnit4::class)` + `createAndroidComposeRule<ComponentActivity>()`) cubriendo acciones principales de `HardwareScreen` (Limpieza Rápida, Guardar, diálogo Chequeo Técnico, sub-pestañas Escudo/Limpieza/Ficha, filtro "Con avisos", Wi-Fi Gaming y búsqueda de apps), `SensorsScreen` (linterna SOS, altavoz 165 Hz, calibración de metales), `NetworkScreen` (bloqueo y desactivación de Modo Offline, Ping/DNS con entrada de dominio, Red Local), `RecordsScreen` (filtros de categoría, eliminación y confirmación de vaciado) y `QuickToolSearchSheet` (filtrado en vivo y enrutamiento exacto).
   - Se añadió `NextToolsMainNavigationTest.kt` (`createAndroidComposeRule<MainActivity>()`) validando de extremo a extremo la navegación por el dock inferior de 4 pestañas, alternancia reversible del chip *En línea / Modo Offline* y salto directo desde el Buscador Rápido.
3. **Reducción máxima de código y recursos sin romper librerías nativas (`app/proguard-rules.pro`, `app/src/main/res/raw/keep.xml`, `app/build.gradle.kts`):**
   - Se ajustó `app/proguard-rules.pro` para R8 Full Mode: `-repackageclasses 'o'`, `-allowaccessmodification`, eliminación de `Log.v/d/i` y `StrictMode` en Release, conservación de atributos de Play Console (`SourceFile,LineNumberTable`) y blindaje explícito de métodos JNI `native <methods>` (protegiendo `libandroidx.graphics.path.so`, `libimage_processing_util_jni.so` y `libsurface_util_jni.so`), `@Keep`, `CameraX` (`Camera2Config$DefaultProvider`, `CameraXConfig$Provider`, `PreviewView`), `ProfileInstaller` / `androidx.startup.Initializer`, `ZXing` enums y componentes de manifiesto (`Widget`, `TileService`, `NotificationActionReceiver`).
   - Se creó `app/src/main/res/raw/keep.xml` con `tools:shrinkMode="strict"` y se añadió `androidResources { localeFilters += listOf("es", "en") }` + exclusión de `/DebugProbesKt.bin` y `/META-INF/*.version` (preservando íntegros `META-INF/services/`).

### Por qué cambió
Solicitud directa del usuario para implementar y configurar Baseline Profiles en `app/build.gradle.kts` (arranque y animaciones 120 FPS), agregar pruebas instrumentadas JUnit4 con Compose Test Rule para interacciones principales de UI y ajustar `proguard-rules.pro` logrando reducción máxima de código y recursos sin afectar librerías nativas.

### Archivos afectados
- Configuración y perfiles: `gradle/libs.versions.toml`, `settings.gradle.kts`, `build.gradle.kts`, `app/build.gradle.kts`, `app/proguard-rules.pro`, `app/src/main/baseline-prof.txt`, `app/src/main/startup-prof.txt`, `app/src/main/res/raw/keep.xml`.
- Módulo generador y benchmarks: `baselineprofile/build.gradle.kts`, `baselineprofile/src/main/AndroidManifest.xml`, `baselineprofile/src/main/kotlin/com/nexttools/app/baselineprofile/BaselineProfileGenerator.kt`, `baselineprofile/src/main/kotlin/com/nexttools/app/baselineprofile/StartupBenchmarks.kt`.
- Pruebas instrumentadas: `app/src/androidTest/kotlin/com/nexttools/app/NextToolsScreensTest.kt`, `app/src/androidTest/kotlin/com/nexttools/app/NextToolsMainNavigationTest.kt`.
- Documentación sincronizada: `README.md`, `ARCHITECTURE.md`, `MEMORY.md`.

### Decisiones técnicas tomadas
- **`automaticGenerationDuringBuild = false` + `saveInSrc = true`:** Evita fallos en pipelines sin emulador (GitHub Actions / Codemagic) manteniendo empaquetados y versionados `baseline-prof.txt` y `startup-prof.txt`, mientras deja lista la regeneración bajo demanda con `:app:generateReleaseBaselineProfile`.
- **Preservación de `META-INF/services/` y métodos `native`:** Asegura que los `ServiceLoader` de Coroutines/CameraX y las librerías `.so` nativas (`libandroidx.graphics.path.so`, `libimage_processing_util_jni.so`, `libsurface_util_jni.so`) funcionen intactas bajo `-repackageclasses 'o'` y R8 Full Mode.

### Estado actual del sistema
- **Pruebas Unitarias (`:app:testDebugUnitTest`, incluye `ArchitectureStandardsTest <= 450 líneas`):** ✅ APROBADAS.
- **Compilación de Pruebas Instrumentadas (`:app:compileDebugAndroidTestKotlin`):** ✅ EXITOSA (`0` errores).
- **Compilación Módulo `:baselineprofile` (`:baselineprofile:compileBenchmarkReleaseKotlin`):** ✅ EXITOSA (`0` errores).
- **Release R8 + Baseline/Startup Profile + Strict Resource Shrinking (`:app:assembleRelease -PallowUnsignedReleaseCheck=true`):** ✅ `app-release-unsigned.apk` reducido a **`2.15 MB`** con `assets/dexopt/baseline.prof`, `assets/dexopt/baseline.profm`, las 3 librerías nativas `.so` (4 ABIs) y `META-INF/services/` verificados intactos, y `DebugProbesKt.bin` eliminado.
- **Análisis Estático (`:app:lintVitalRelease`, `compile_applet`, `lint_applet`):** ✅ `BUILD SUCCESSFUL` (`0` errores).
- **Documentación (`README.md`, `ARCHITECTURE.md`, `MEMORY.md`):** ✅ 100 % sincronizada en español.

---

## Registro de Cierre — Suite Profesional Macrobenchmark (`NextToolsMacrobenchmarkTest`) y AndroidX Core SplashScreen API (`v2.3.2`)

### Qué cambió
1. **AndroidX Core SplashScreen API (`1.2.0`) de nivel profesional Google Android (`themes.xml`, `values-night/`, `ic_splash_logo.xml`, `AndroidManifest.xml`, `MainActivity.kt`, `NextToolsViewModel.kt`):**
   - Se agregó `androidx.core:core-splashscreen:1.2.0` en `gradle/libs.versions.toml` y `app/build.gradle.kts`.
   - Se crearon paletas de ventana día/noche (`res/values/colors.xml` con `#EEF4FA` y `res/values-night/colors.xml` con `#080D16`), el vector oficial de 288 dp `res/drawable/ic_splash_logo.xml` (monograma `NT` en zona segura 66/108 adaptado a ambos modos) y los estilos `Theme.NextTools.Starting` (`parent="Theme.SplashScreen"` con `postSplashScreenTheme="@style/Theme.NextTools"`) en `values/themes.xml` y `values-night/themes.xml`, asignados a `MainActivity` en `AndroidManifest.xml` y blindados en `res/raw/keep.xml`.
   - En `NextToolsViewModel.kt` se expuso `isStartupReady: StateFlow<Boolean>` tras `ensureLoaded()` en `Dispatchers.IO`.
   - En `MainActivity.kt` se invocó `installSplashScreen()` antes de `super.onCreate()`, se sincronizó `setKeepOnScreenCondition { !rootViewModel.isStartupReady.value }` (cero parpadeo de tema), se añadió transición de salida acelerada por hardware (`alpha` + escala `1.08x` en `240 ms` con `PathInterpolator(0.2f, 0f, 0f, 1f)`, respetando `ValueAnimator.areAnimatorsEnabled()` y protección defensiva `runCatching`) y se integró `ReportDrawnWhen { isStartupReady }` para reportar TTFD exacto al sistema Android y a Macrobenchmark.
   - Se incluyó `androidx/core/splashscreen/**` en `startup-prof.txt` y `baseline-prof.txt`.
2. **Clase Profesional Macrobenchmark en `:baselineprofile` (`NextToolsMacrobenchmarkTest.kt`):**
   - Sustituye al borrador `StartupBenchmarks.kt` con una suite oficial `@RunWith(AndroidJUnit4::class)` + `@LargeTest` + `MacrobenchmarkRule`:
     - **Startup (`StartupTimingMetric` — TTID y TTFD):** `arranqueFrioSinBaselineProfile` (`CompilationMode.None`, `COLD`), `arranqueFrioConBaselineProfile` (`BaselineProfileMode.Require`, `COLD`) y `arranqueCalienteConBaselineProfile` (`WARM`).
     - **Frame Timing (`FrameTimingMetric` — P50/P90/P95/P99 y `frameOverrunMs` a 120 FPS):** `frameTimingScrollYAutoOcultamientoDock` (`LazyColumn` fling vertical + barras auto-ocultables) y `frameTimingNavegacionHorizontalYSubPestanas` (sub-pestañas de *Mi Equipo*, 4 pestañas de `HorizontalPager` y Buscador Rápido).
   - Se reforzó `BaselineProfileGenerator.kt` para esperar el primer cuadro completo de Compose tras la salida del SplashScreen (`NextTools` + `Salud`).

### Por qué cambió
Solicitud directa del usuario para implementar una clase Macrobenchmark profesional en `:baselineprofile` (Startup y Frame Timing automáticos) e integrar AndroidX Core SplashScreen API según los estándares oficiales de Google/Android para suavizar la transición del arranque frío a Jetpack Compose.

### Archivos afectados
- Configuración y recursos: `gradle/libs.versions.toml`, `app/build.gradle.kts`, `app/src/main/AndroidManifest.xml`, `app/src/main/res/raw/keep.xml`, `app/src/main/res/values/colors.xml`, `app/src/main/res/values-night/colors.xml`, `app/src/main/res/values/themes.xml`, `app/src/main/res/values-night/themes.xml`, `app/src/main/res/drawable/ic_splash_logo.xml`, `app/src/main/baseline-prof.txt`, `app/src/main/startup-prof.txt`.
- Código app y benchmarks: `app/src/main/kotlin/com/nexttools/app/MainActivity.kt`, `app/src/main/kotlin/com/nexttools/app/ui/NextToolsViewModel.kt`, `baselineprofile/src/main/kotlin/com/nexttools/app/baselineprofile/NextToolsMacrobenchmarkTest.kt`, `baselineprofile/src/main/kotlin/com/nexttools/app/baselineprofile/BaselineProfileGenerator.kt` (y eliminación de `StartupBenchmarks.kt`).
- Documentación sincronizada: `README.md`, `ARCHITECTURE.md`, `MEMORY.md`.

### Decisiones técnicas tomadas
- **Temas SplashScreen duales (`values/` + `values-night/`) + `setKeepOnScreenCondition`:** Garantiza coincidencia exacta de fondo (`#EEF4FA` claro / `#080D16` oscuro) desde el primer milisegundo de arranque en frío hasta el primer cuadro de Jetpack Compose sin flash blanco ni salto de tema dinámico.
- **`ReportDrawnWhen { isStartupReady }`:** Permite que `StartupTimingMetric` mida no solo el primer cuadro (`TTID`), sino el tiempo real hasta que la UI está completamente lista tras el SplashScreen (`TTFD`).

### Estado actual del sistema
- **Pruebas Unitarias (`:app:testDebugUnitTest`, incluye `ArchitectureStandardsTest <= 450 líneas`):** ✅ APROBADAS.
- **Compilación Pruebas Instrumentadas y Macrobenchmark (`:app:compileDebugAndroidTestKotlin`, `:baselineprofile:compileBenchmarkReleaseKotlin`):** ✅ EXITOSAS (`0` errores).
- **Release R8 + SplashScreen + Baseline/Startup Profile (`:app:assembleRelease -PallowUnsignedReleaseCheck=true`):** ✅ `app-release-unsigned.apk` (`~2.0 MB`), `BUILD SUCCESSFUL`.
- **Análisis Estático (`:app:lintVitalRelease`, `compile_applet`, `lint_applet`):** ✅ `BUILD SUCCESSFUL` (`0` errores).
- **Documentación (`README.md`, `ARCHITECTURE.md`, `MEMORY.md`):** ✅ 100 % sincronizada en español.

---

## Registro de Cierre — Reglas ProGuard/R8 Blindadas (Compose/CameraX/JNI), Detekt 2.0 y Verificación Periódica de Baseline Profile y Startup (`v2.3.2`)

### Qué cambió
1. **Reglas ProGuard y R8 Full Mode de máxima reducción y compatibilidad multidispositivo (`app/proguard-rules.pro`):**
   - Se refinaron y blindaron las reglas para R8 Full Mode (`-repackageclasses 'o'`, `-allowaccessmodification`, eliminación de `Log.v/d/i` y `StrictMode` en Release, trazas de Play Console con `SourceFile,LineNumberTable`) garantizando que ningún dispositivo Android 8–16 pierda clases esenciales al optimizar:
     - **Jetpack Compose, ViewModel, Lifecycle y Parcelable:** Conservación explícita de constructores de `ViewModel`/`AndroidViewModel`, `Parcelable.CREATOR`, anotaciones `@Keep`, y clases nativas de respaldo pre-API 34 (`androidx.graphics.path.PathIteratorPreApi34Impl` y `ConicConverter`).
     - **CameraX (`1.4.2`) en OEMs heterogéneos:** Protección de `Camera2Config$DefaultProvider`, `CameraXConfig$Provider`, implementaciones de `androidx.camera.core.impl.Quirk` y `QuirkSettingsLoader` (vital para evitar fallos de cámara en Xiaomi, Samsung, Motorola, Pixel y MediaTek), `PreviewView`, y puentes JNI (`ImageProcessingUtil`, `SurfaceUtil`).
     - **Librerías nativas `.so`, Coroutines, Jetpack Startup, ProfileInstaller y ZXing:** Preservación universal de `native <methods>`, `androidx.startup.Initializer`, `ProfileInstallReceiver`, `ProfileInstallerInitializer`, `AndroidDispatcherFactory`, `ServiceLoader` en `META-INF/services/`, componentes declarados en `AndroidManifest.xml` y enums/clases ZXing.
2. **Integración completa de Detekt `2.0.0-alpha.8` (`gradle/libs.versions.toml`, `build.gradle.kts`, `config/detekt/detekt.yml`):**
   - Se incorporó el plugin oficial `dev.detekt` `2.0.0-alpha.8` (compatible nativamente con Gradle `9.3.1`, AGP `9.1.1`, Kotlin `2.3.20` y Configuration Cache) aplicado a todos los submódulos (`:app` y `:baselineprofile`) generando reportes HTML, SARIF y Markdown.
   - Se creó `config/detekt/detekt.yml` calibrado para Jetpack Compose, `CODING_STANDARDS.md` (`LargeClass <= 450` líneas), corrutinas seguras, rendimiento y prevención de falsos positivos (excluyendo vectores SVG de `NextToolsIcons.kt` en `MaxLineLength` y desactivando `StringShouldBeRawString` para proteger cadenas de protocolo CRLF `\r\n` en SSDP/HTTP).
   - Se corrigieron los 4 hallazgos reales detectados en el código: eliminación de lambda redundante en `ShortArray(256)` (`NextToolsSecurityAndMathTest.kt`) y ajuste de 3 líneas largas (`HardwareMaintenanceTab.kt`, `HardwareMaintenanceViewModel.kt`), alcanzando **`0` incidencias** en `:app:detekt` y `:baselineprofile:detekt`.
3. **Automatización Gradle y CI periódico de Baseline Profile y Startup (`app/build.gradle.kts`, `build.gradle.kts`, `scripts/verify-baseline-and-startup.sh`, `.github/workflows/baseline-profile-performance.yml`, `.github/workflows/android-ci.yml`, `codemagic.yaml`):**
   - Se añadió la tarea compatible con Configuration Cache `:app:verifyBaselineProfilePackaging` en `app/build.gradle.kts` que audita los tokens críticos de `baseline-prof.txt` y `startup-prof.txt`, y verifica dentro del APK Release la presencia real de `assets/dexopt/baseline.prof`, `assets/dexopt/baseline.profm`, las 3 librerías nativas `.so` (`libandroidx.graphics.path.so`, `libimage_processing_util_jni.so`, `libsurface_util_jni.so`), la ausencia de `DebugProbesKt.bin` y el presupuesto de peso (`<= 3.5 MB`).
   - Se añadieron en el `build.gradle.kts` raíz las tareas agregadas `verifyPerformanceAndQuality` y `runPeriodicStartupBenchmark`.
   - Se creó el script ejecutable `scripts/verify-baseline-and-startup.sh` con modo `--ci` y modo `--device` (incluyendo resumen JSON en Python de métricas `TTID`, `TTFD` y `FrameTiming`).
   - Se creó `.github/workflows/baseline-profile-performance.yml` con programación semanal (`cron: "0 6 * * 1"`) + ejecución manual (`workflow_dispatch`) con trabajo opcional de Macrobenchmark en emulador Android API 34 (KVM), y se integraron Detekt + `verifyBaselineProfilePackaging` en `.github/workflows/android-ci.yml` y `codemagic.yaml`.

### Por qué cambió
Solicitud directa del usuario para refinar y blindar las reglas ProGuard/R8 (Compose, CameraX, librerías de terceros y máxima reducción), integrar Detekt como análisis estático Kotlin bajo estándares Android, y automatizar mediante Gradle y CI la verificación periódica de Baseline Profiles y rendimiento de inicio maximizando seguridad y compatibilidad multidispositivo.

### Archivos afectados
- ProGuard / R8 y Detekt: `app/proguard-rules.pro`, `gradle/libs.versions.toml`, `build.gradle.kts`, `config/detekt/detekt.yml`.
- Tareas Gradle y automatización CI: `app/build.gradle.kts`, `scripts/verify-baseline-and-startup.sh`, `.github/workflows/baseline-profile-performance.yml`, `.github/workflows/android-ci.yml`, `codemagic.yaml`.
- Mejoras de código detectadas por Detekt: `app/src/test/kotlin/com/nexttools/app/NextToolsSecurityAndMathTest.kt`, `app/src/main/kotlin/com/nexttools/app/ui/screens/HardwareMaintenanceTab.kt`, `app/src/main/kotlin/com/nexttools/app/ui/viewmodel/HardwareMaintenanceViewModel.kt`.
- Documentación sincronizada: `README.md`, `ARCHITECTURE.md`, `MEMORY.md`.

### Decisiones técnicas tomadas
- **Detekt `2.0.0-alpha.8` (`dev.detekt`) frente a `1.23.x`:** La rama 1.x no es compatible con Kotlin `2.3.20` ni Gradle `9.3.1`; `dev.detekt` `2.0.0-alpha.8` opera de forma nativa con Configuration Cache y genera reportes SARIF listos para GitHub Security.
- **Protección explícita de `CameraX Quirk` y `PathIteratorPreApi34Impl`:** Los *quirks* de CameraX se cargan dinámicamente para compensar errores de HAL específicos por fabricante (Xiaomi, Samsung, Motorola, etc.) y `PathIteratorPreApi34Impl` respalda trazos vectoriales Compose en Android 8–13; blindarlos en `proguard-rules.pro` evita cierres silenciosos en Release sin sacrificar el peso final (`2.00 MB`).
- **Desactivación consciente de `StringShouldBeRawString` en `detekt.yml`:** Evita convertir cadenas de protocolo SSDP/HTTP con `\r\n` real en raw strings literales que corromperían el descubrimiento LAN.

### Estado actual del sistema
- **Script integral CI (`./scripts/verify-baseline-and-startup.sh --ci`):** ✅ `BUILD SUCCESSFUL` (`Configuration cache entry reused`).
- **Análisis Estático Kotlin (`:app:detekt` y `:baselineprofile:detekt`):** ✅ **`0` incidencias**.
- **Pruebas Unitarias y Guardia `≤ 450` líneas (`:app:testDebugUnitTest`):** ✅ APROBADAS.
- **Compilación Pruebas Instrumentadas y Macrobenchmark (`:app:compileDebugAndroidTestKotlin`, `:baselineprofile:compileBenchmarkReleaseKotlin`):** ✅ EXITOSA (`0` errores).
- **Auditoría Binaria Baseline Profile + R8 (`:app:verifyBaselineProfilePackaging`):** ✅ **`app-release-unsigned.apk` (`2.00 MB`)** verificado con `assets/dexopt/baseline.prof`, `baseline.profm`, las 3 librerías nativas `.so` intactas y sin `DebugProbesKt.bin`.
- **Android Lint (`:app:lintDebug`, `:app:lintVitalRelease`, `compile_applet`, `lint_applet`):** ✅ `BUILD SUCCESSFUL` (`0` errores).
- **Documentación (`README.md`, `ARCHITECTURE.md`, `MEMORY.md`):** ✅ 100 % sincronizada en español.

---

## Registro de Cierre — Rediseño Visual Adaptativo Universal (Pantallas Curvas, 360 dp, Fuente Grande HyperOS/MIUI y Estándar "Dato Primero")

### Qué cambió
1. **Diagnóstico real sobre capturas de Redmi Note 15 Pro (pantalla curva + HyperOS con fuente agrandada + barra de 3 botones):**
   - Se identificó que los fallos NO eran culpa de la pantalla curva ni de HyperOS, sino errores de layout rígido en Compose ante anchos efectivos `~360 dp` y `fontScale >= 1.15x`:
     - `MetricKeyValueRow` usaba `weight(1f)` solo en la etiqueta sin acotar el valor, colapsando `"Calidad de señal"` en letras verticales (`C\na\nl\ni\nd\na\nd...`) sobre el texto del valor.
     - `FilterChip` en `Row` fijo colapsaba `"Todas"` en vertical (`T\no\nd\na\ns`).
     - Parejas de botones rígidas cortaban `"Restablece\nr"`, `"Wi-Fi Gaming:"`, `"No"` y desnivelaban `"Guardar\nPunto"`.
     - El dock inferior translúcido dejaba texto fantasma borroso detrás de los 3 botones clásicos de Android y truncaba `"Herramien..."`.
     - Exceso de párrafos/subtítulos repetitivos y fondo claro teñido por orbes agresivos de Material You.
2. **Corrección estructural siguiendo Google Material 3 Adaptive Layouts, Apple HIG y HyperOS:**
   - **`MetricControls.kt`:**
     - `MetricKeyValueRow` ahora evalúa `LocalDensity.current.fontScale` y `BoxWithConstraints`: apila limpiamente en vertical (estilo iOS/HyperOS) si `fontScale >= 1.18f`, `maxWidth < 280.dp`, `value.length > 22` o suma `> 34`; en horizontal reparte pesos explícitos `0.44f / 0.56f` (imposible el colapso vertical letra por letra).
     - Nuevo `AdaptiveActionRow` (misma altura `IntrinsicSize.Min` en horizontal, apilado automático en `Column` si `fontScale >= 1.22f` o `maxWidth < 290.dp`) y `CompactButtonPadding`.
     - `GlassSegmentedControl` adapta automáticamente a `labelSmall` con 4 segmentos y fuente grande.
   - **`GlassPrimitives.kt` + `Type.kt`:**
     - Nuevo `adaptiveListContentPadding()` con **`18 dp` horizontales** (margen seguro en bordes curvos) y **`WindowInsets.navigationBars + 96 dp`** abajo (compatible con gestos y barra de 3 botones).
     - Fondo neutro limpio (`#F3F5F9` claro / `#080D16` oscuro) con orbes sutiles (`alpha 0.08f–0.11f` en claro) y tarjetas nítidas (`#FFFFFF` / `#111A2B`) sin saturación cromática.
     - `BentoGlassTile` rediseñado en patrón **"Dato primero"** con etiqueta discreta, cifra dominante adaptativa a `fontScale` y nota de **1 sola línea**.
   - **`Navigation.kt` + `strings.xml`:**
     - Barra inferior Material 3 opaca anclada al borde inferior con `navigationBarsPadding()` integrado (cero texto fantasma bajo los 3 botones) y etiquetas cortas que jamás se truncan (`Equipo`, `Útiles`, `Red`, `Historial`, chip `Offline`).
   - **Limpieza textual y `FlowRow` en todas las pantallas:**
     - `HardwareMaintenanceTab.kt`, `HardwareHealthTab.kt`, `HardwareSecurityTab.kt`, `SensorsScreen.kt`, `SensorsTabsContent.kt`, `SensorsGpsTab.kt`, `NetworkScreen.kt`, `NetworkLanTab.kt`, `QrBarcodeScannerTab.kt` y `RecordsScreen.kt` migrados a `FlowRow`, `AdaptiveActionRow`, `adaptiveListContentPadding()` y textos escaneables sin subtítulos de relleno.
     - Extracción limpia de `ManagedAppItemCard` y `HealthAlertsAndAppearanceSection` para mantener todas las funciones `≤ 300` líneas (Detekt `LongMethod`) y todos los archivos `≤ 450` líneas (`ArchitectureStandardsTest`).
   - **Pruebas y estándares sincronizados:** Actualizados `NextToolsScreensTest.kt`, `NextToolsMainNavigationTest.kt`, `NextToolsMacrobenchmarkTest.kt`, `BaselineProfileGenerator.kt` y `UI_DESIGN_STANDARDS.md`.

### Por qué cambió
El usuario compartió 4 capturas reales en un **Redmi Note 15 Pro** con pantalla curva donde la interfaz se rompía por completo (texto apilado letra por letra, botones y chips cortados, texto fantasma detrás del dock y exceso de texto agotador) y solicitó investigar guías oficiales de Google/Android/iOS/MIUI para pulir el diseño y garantizar compatibilidad universal.

### Archivos afectados
- Primitivas y tema: `GlassPrimitives.kt`, `MetricControls.kt`, `Navigation.kt`, `Type.kt`, `app/src/main/res/values/strings.xml`.
- Pantallas: `HardwareScreen.kt`, `HardwareHealthTab.kt`, `HardwareSecurityTab.kt`, `HardwareMaintenanceTab.kt`, `SensorsScreen.kt`, `SensorsTabsContent.kt`, `SensorsGpsTab.kt`, `QrBarcodeScannerTab.kt`, `NetworkScreen.kt`, `NetworkLanTab.kt`, `RecordsScreen.kt`.
- Pruebas y estándares: `NextToolsScreensTest.kt`, `NextToolsMainNavigationTest.kt`, `NextToolsMacrobenchmarkTest.kt`, `BaselineProfileGenerator.kt`, `UI_DESIGN_STANDARDS.md`, `README.md`, `ARCHITECTURE.md`, `MEMORY.md`.

### Decisiones técnicas tomadas
- **Barra inferior Material 3 opaca con `navigationBarsPadding()` interno frente a dock flotante translúcido:** En teléfonos con navegación clásica de 3 botones (`< O []`), un dock flotante con hueco inferior siempre expone texto borroso detrás de los botones del sistema; integrarlo como `Surface` opaca con esquinas superiores `24 dp` erradica la superposición visual en todos los dispositivos.
- **Umbrales adaptativos por `fontScale` y `maxWidth` en `MetricKeyValueRow` y `AdaptiveActionRow`:** Garantiza compatibilidad determinística desde `360 dp` hasta tablets y desde `1.0x` hasta `2.0x` de accesibilidad de fuente sin depender del fabricante ni de la capa (HyperOS, One UI, Pixel, ColorOS).

### Estado actual del sistema
- **Puerta Integral (`./gradlew verifyPerformanceAndQuality --no-daemon`):** ✅ `BUILD SUCCESSFUL` (`:app:detekt` y `:baselineprofile:detekt` con `0` incidencias, `ArchitectureStandardsTest ≤ 450` líneas aprobado, pruebas unitarias aprobadas, compilación `androidTest` y `:baselineprofile` limpia, `lintDebug` y `lintVitalRelease` sin errores).
- **Compilación y Lint finales (`compile_applet`, `lint_applet`):** ✅ Validado en el cierre final.
- **Documentación (`UI_DESIGN_STANDARDS.md`, `README.md`, `ARCHITECTURE.md`, `MEMORY.md`):** ✅ 100 % sincronizada en español.

---

## Registro de Cierre — Refactorización Visual Material Design 3 (Acordeones Colapsables, Escala Tipográfica Global y Espacios en Blanco Anti-Fatiga)

### Qué cambió
1. **Escala tipográfica estándar Material Design 3 (`Type.kt`):**
   - Se completaron todos los roles estándar (`displaySmall`, `headlineLarge`, `headlineMedium`, `headlineSmall`, `titleLarge`, `titleMedium`, `titleSmall`, `bodyLarge`, `bodyMedium`, `bodySmall`, `labelLarge`, `labelMedium`, `labelSmall`) con interlineados respiratorios (`21 sp` en `bodyMedium`, `24 sp` en `titleMedium`, `28 sp` en `headlineSmall`), `letterSpacing` oficial Material 3 y cifras tabulares (`tnum`).
   - Se aplicó `headlineSmall` a la marca en `NextToolsTopBar` y al encabezado del dispositivo en *Salud*, `bodyMedium` al texto principal y `labelLarge` de forma coherente a todos los botones y acordeones.
2. **Acordeones colapsables Material 3 y espacios en blanco optimizados (`GlassPrimitives.kt`, `MetricControls.kt`, `NextToolsIcons.kt`):**
   - Nuevo vector Material 3 Rounded `NextToolsIcons.ExpandMore` (chevron 24×24 dp).
   - Nuevo componente **`CollapsibleGlassCard`** (tarjeta acordeón con título, subtítulo opcional, insignia resumen en píldora, chevron con rotación animada `0° → 180°` y transición `expandVertically + fadeIn`).
   - Mejora de `ExpandableTechnicalSection` con `initialExpanded`, tipografía `labelLarge`, chevron vectorial animado y despliegue fluido.
   - Optimización de espacios en blanco para reducir fatiga visual: márgenes horizontales a `20 dp` (`adaptiveListContentPadding`), separación vertical de `14 dp` en todas las pantallas (`LazyColumn`), `12 dp` entre mosaicos Bento, `18 × 16 dp` de padding interno y radio `24 dp` en tarjetas, más fondo claro neutro `#F4F6FA` con orbes sutiles (`0.05f–0.06f`).
3. **Agrupación de bloques de texto densos en toda la interfaz principal:**
   - **`HardwareSpecsTab.kt` (Ficha):** Sustitución del muro de >20 filas abiertas por un resumen **Bento 2×2** (*Pantalla Hz*, *DRM Widevine*, *Procesador*, *Sistema*) seguido de **3 `CollapsibleGlassCard`** (*Pantalla, Códecs y DRM*, *Cámaras Reales Camera2* y *Procesador y Memoria ZRAM*).
   - **`HardwareHealthTab.kt` + `HardwareHealthSettingsCard.kt` (Salud):** Tarjeta de batería limpia con 3 datos esenciales y extracción de *Gráficas en vivo* y *Apariencia y alertas* como `CollapsibleGlassCard` independientes.
   - **`HardwareSecurityTab.kt` (Escudo):** Tarjetas compactas con insignia de riesgo y detalles técnicos (razones, permisos sensibles, SDKs, SHA-256 y acciones) dentro de `ExpandableTechnicalSection` (abierto automáticamente solo en riesgo `ALTO`).
   - **`HardwareMaintenanceTab.kt` + `HardwareMaintenanceCards.kt` (Limpieza):** Agrupación de *Carpetas pesadas*, *Duplicados exactos* y *Archivos sugeridos* en acordeones colapsables limpios.
   - **`SensorsTabsContent.kt` y `SensorsGpsTab.kt` (Útiles):** Guía OMS de dB colapsada dentro del Sonómetro e inventario crudo de chips de *Sensores físicos* movido a `CollapsibleGlassCard` cerrado por defecto.
   - **`NetworkScreen.kt` y `NetworkLanTab.kt` (Red):** En *Estado* solo 3 datos visibles arriba y detalles avanzados (*BSSID, IPv6, Gateway, DNS, IP pública*) bajo acordeón; en *Pruebas* la *Referencia de calidad* pasa a `CollapsibleGlassCard` y la consola técnica usa `surfaceContainerHighest` para contraste limpio en modo claro y oscuro; en *Red Local* los *Protocolos de descubrimiento* pasan a `CollapsibleGlassCard`.
   - **`RecordsScreen.kt` (Historial):** Exportaciones (PDF, CSV, JSON) y *Vaciar historial* agrupados en acordeón bajo el botón primario, y *Comparador de revisiones* convertido en `CollapsibleGlassCard`.
4. **Pruebas instrumentadas y límite arquitectónico (`NextToolsScreensTest.kt`, `ArchitectureStandardsTest`):**
   - Se actualizaron las pruebas instrumentadas en `NextToolsScreensTest.kt` para verificar la apertura interactiva de los nuevos acordeones en *Ficha*, *Red* e *Historial*.
   - Al superar inicialmente las 450 líneas en `HardwareHealthTab.kt` (489 L) y `HardwareMaintenanceTab.kt` (464 L), se modularizaron `HardwareHealthSettingsCard.kt` y `HardwareMaintenanceCards.kt`, cumpliendo al 100 % el límite inmutable `≤ 450` líneas.

### Por qué cambió
El usuario inició la fase iterativa de mejoras y ajustes visuales solicitando refactorizar la interfaz principal para agrupar bloques de texto densos en tarjetas limpias y acordeones colapsables inspirados en Material Design 3, actualizar la jerarquía tipográfica global (`headline`, `bodyMedium`, `labelLarge`) y optimizar los espacios en blanco para reducir la fatiga visual en móviles.

### Archivos afectados
- Tema e íconos: `Type.kt`, `NextToolsIcons.kt`.
- Primitivos: `GlassPrimitives.kt`, `MetricControls.kt`, `Navigation.kt`.
- Pantallas (modificadas y nuevos módulos extraídos): `HardwareScreen.kt`, `HardwareHealthTab.kt`, `HardwareHealthSettingsCard.kt` (nuevo), `HardwareSpecsTab.kt`, `HardwareSecurityTab.kt`, `HardwareMaintenanceTab.kt`, `HardwareMaintenanceCards.kt` (nuevo), `SensorsScreen.kt`, `SensorsTabsContent.kt`, `SensorsGpsTab.kt`, `NetworkScreen.kt`, `NetworkLanTab.kt`, `RecordsScreen.kt`.
- Pruebas y documentación: `NextToolsScreensTest.kt`, `UI_DESIGN_STANDARDS.md`, `README.md`, `ARCHITECTURE.md`, `MEMORY.md`.

### Decisiones técnicas tomadas
- **Acordeones cerrados por defecto con excepción de riesgo `ALTO` en *Escudo*:** Reduce drásticamente la carga cognitiva y el desplazamiento vertical innecesario, manteniendo a la vista de forma inmediata únicamente las métricas clave (Bento 2×2) y cualquier alerta de seguridad crítica.
- **Modularización proactiva (`HardwareHealthSettingsCard.kt`, `HardwareMaintenanceCards.kt`):** Preserva el cumplimiento estricto de `≤ 450` líneas por archivo (`ArchitectureStandardsTest`) y `LongMethod ≤ 300` en Detekt sin sacrificar legibilidad.

### Estado actual del sistema
- **Puerta Integral (`./gradlew verifyPerformanceAndQuality --no-daemon`):** ✅ `BUILD SUCCESSFUL` (`:app:detekt` y `:baselineprofile:detekt` con `0` incidencias, `36/36` pruebas unitarias incluyendo `ArchitectureStandardsTest ≤ 450` líneas aprobadas, compilación de `androidTest` y `:baselineprofile` limpia, `:app:verifyBaselineProfilePackaging`, `lintDebug` y `lintVitalRelease` en verde).
- **Compilación y Lint finales (`compile_applet`, `lint_applet`):** ✅ Verificados en el cierre final.
- **Documentación (`UI_DESIGN_STANDARDS.md`, `README.md`, `ARCHITECTURE.md`, `MEMORY.md`):** ✅ 100 % sincronizada en español.

---

## Registro de Cierre — Selector Dinámico de Tema Claro/Oscuro/Sistema (Material Design 3)

### Qué cambió
1. **Modelo y persistencia local (`SystemModels.kt`, `AlertPreferencesRepository.kt`, `NextToolsViewModel.kt`):**
   - Se añadió `enum class ThemePreference(val label: String)` (`SISTEMA`, `CLARO`, `OSCURO`) con métodos `next()` y `fromStoredName(...)` y propiedad `themePreference` en `LocalAlertConfig`.
   - Se persistió la clave `KEY_THEME_PREFERENCE` en `AlertPreferencesRepository` y se expusieron `setThemePreference(...)` y `cycleThemePreference()` en `NextToolsViewModel` con retroalimentación instantánea en barra de estado.
2. **Motor de tema animado, propagación global y barras Edge-to-Edge (`Theme.kt`, `MainActivity.kt`, `GlassPrimitives.kt`, `MetricControls.kt`):**
   - Se incorporó `LocalNextToolsDarkTheme` (`isNextToolsDarkTheme()`), `resolveDarkTheme(...)` y `animateColorScheme(...)` (`animateColorAsState`, `260 ms`) en `NextToolsTheme`.
   - `MainActivity.kt` calcula `effectiveDarkTheme` y sincroniza dinámicamente el contraste de las barras del sistema (`enableEdgeToEdge` con `SystemBarStyle.dark` / `SystemBarStyle.light`) mediante `DisposableEffect(effectiveDarkTheme)`.
   - Se migraron todos los componentes visuales (`LiquidGlassBackground`, `GlassCard`, `CollapsibleGlassCard`, `GlassSegmentedControl` y `NextToolsBottomDock`) de `isSystemInDarkTheme()` a `isNextToolsDarkTheme()` con transiciones de color suaves (`260 ms`), eliminando cualquier fuga de contraste al anular el modo del sistema.
3. **Controles Material Design 3 e iconos vectoriales (`NextToolsIcons.kt`, `NavigationBars.kt`, `Navigation.kt`, `HardwareHealthSettingsCard.kt`, `HardwareHealthTab.kt`, `strings.xml`):**
   - Se añadieron los vectores 24×24 Material 3 Rounded `LightMode`, `DarkMode` y `BrightnessAuto` en `NextToolsIcons.kt` y el recurso `action_switch_theme` en `strings.xml`.
   - Se extrajo `ui/navigation/NavigationBars.kt` (manteniendo `Navigation.kt` muy por debajo de 450 líneas) incorporando en `NextToolsTopBar` un `IconButton` con `AnimatedContent` para ciclar *Sistema → Claro → Oscuro* al instante.
   - Se añadió en `HardwareHealthSettingsCard.kt` el componente oficial Material 3 `SingleChoiceSegmentedButtonRow` + `SegmentedButton` (`Sistema`, `Claro`, `Oscuro`) encima del interruptor de Colores Dinámicos, y se actualizó la insignia resumen del acordeón *Apariencia y alertas* en `HardwareHealthTab.kt`.
4. **Pruebas unitarias e instrumentadas (`ArchitectureStandardsTest.kt`, `NextToolsScreensTest.kt`):**
   - Se agregó la prueba unitaria `selectorDeTemaMaterial3ResuelveCiclaYRecuperaPreferenciasConSeguridad` validando el ciclo de modos, el fallback seguro ante valores corruptos y `resolveDarkTheme`.
   - Se agregó la prueba instrumentada `pantallaHardware_permiteCambiarTemaDinamicoClaroOscuroSistema` en Compose verificando el selector segmentado Material 3.

### Por qué cambió
Solicitud del usuario para implementar un selector dinámico de tema claro y oscuro siguiendo las guías oficiales de Material Design 3 con persistencia, transiciones fluidas y coherencia visual en toda la aplicación.

### Archivos afectados
- Modelo, persistencia y ViewModel: `SystemModels.kt`, `AlertPreferencesRepository.kt`, `NextToolsViewModel.kt`.
- Tema, actividad e íconos: `Theme.kt`, `MainActivity.kt`, `NextToolsIcons.kt`, `app/src/main/res/values/strings.xml`.
- Navegación y componentes: `Navigation.kt`, `ui/navigation/NavigationBars.kt` (nuevo), `GlassPrimitives.kt`, `MetricControls.kt`, `HardwareHealthSettingsCard.kt`, `HardwareHealthTab.kt`.
- Pruebas y documentación: `ArchitectureStandardsTest.kt`, `NextToolsScreensTest.kt`, `UI_DESIGN_STANDARDS.md`, `README.md`, `ARCHITECTURE.md`, `MEMORY.md`.

### Decisiones técnicas tomadas
- **`LocalNextToolsDarkTheme` en lugar de `isSystemInDarkTheme()`:** En Jetpack Compose, `isSystemInDarkTheme()` siempre lee la configuración global de Android e ignora una anulación manual dentro de la app; exponer un `CompositionLocal` desde `NextToolsTheme` asegura que las tarjetas Liquid Glass, los segmentadores y la barra inferior reaccionen al instante al tema elegido por el usuario.
- **Extracción de `NavigationBars.kt`:** Mantiene `Navigation.kt` en ~315 líneas y `NavigationBars.kt` en ~196 líneas, respetando holgadamente el estándar inmutable `≤ 450` líneas por archivo.

### Estado actual del sistema
- **Puerta Integral (`./gradlew verifyPerformanceAndQuality --no-daemon`):** ✅ `BUILD SUCCESSFUL` (`:app:detekt` y `:baselineprofile:detekt` con `0` incidencias, `37/37` pruebas unitarias incluyendo `ArchitectureStandardsTest ≤ 450` líneas aprobadas, compilación de `androidTest` y `:baselineprofile` limpia, `:app:verifyBaselineProfilePackaging`, `lintDebug` y `lintVitalRelease` sin errores).
- **Compilación y Lint finales (`compile_applet`, `lint_applet`):** ✅ Verificados en el cierre final.
- **Documentación (`UI_DESIGN_STANDARDS.md`, `README.md`, `ARCHITECTURE.md`, `MEMORY.md`):** ✅ 100 % sincronizada en español.

---

## Registro de Cierre — Transiciones Fluidas Material Design 3 Expressive en Tarjetas y Acordeones Colapsables

### Qué cambió
1. **Tokens centralizados de movimiento Material Design 3 (`ui/theme/NextToolsMotion.kt`):**
   - Definición de las curvas oficiales **`EmphasizedDecelerate`** (`0.05, 0.7, 0.1, 1.0`), **`EmphasizedAccelerate`** (`0.3, 0.0, 0.8, 0.15`), **`StandardEasing`** y **`StandardDecelerate`**, junto con duraciones oficiales (`110–400 ms`), física `spring(dampingRatio = 0.72f, stiffness = 420f)` para el chevron y resorte sin rebote para cambios de tamaño de contenedor.
   - Coreografía de entrada/salida dedicada (`accordionExpandTransition`, `accordionCollapseTransition`, `nestedAccordionExpandTransition`, `nestedAccordionCollapseTransition`): expansión vertical con ligero deslizamiento descendente y fundido diferido (`55 ms / 40 ms`) para evitar compresión de texto, y salida cuyo fundido concluye en `110 ms` antes de completar el colapso vertical.
   - Degradación limpia a `EnterTransition.None` / `ExitTransition.None` cuando el usuario desactiva animaciones en Android (`areSystemAnimatorsEnabled()`).
2. **Coreografía integral en tarjetas y acordeones (`CollapsibleCards.kt`, `GlassPrimitives.kt`, `MetricControls.kt`):**
   - Extracción y evolución de **`CollapsibleGlassCard`** en `CollapsibleCards.kt` usando `updateTransition`: sincroniza rotación del chevron con física `spring` dentro de un botón circular tonal, tinte dinámico del borde hacia el color primario al abrirse, elevación suave (`1 dp → 4 dp` en modo claro), respiración de esquinas (`24 dp → 26 dp`), superficie tonal sutil en oscuro y accesibilidad TalkBack (`stateDescription = "Expandido" / "Contraído"`).
   - Evolución de **`ExpandableTechnicalSection`** en `MetricControls.kt` usando `updateTransition`, borde y fondo reactivos, `AnimatedContent` para fundido cruzado en la etiqueta (*Ver…* ↔ *Ocultar…*), chevron con física `spring` y transiciones Emphasized de `NextToolsMotion`.
   - Soporte opcional `animateSizeChanges` en `GlassCard` evitando doble interpolación cuando alberga un `AnimatedVisibility` interno (garantizando 120 FPS sin arrastre).
3. **Pruebas y verificación (`ArchitectureStandardsTest.kt`, `NextToolsScreensTest.kt`):**
   - Nueva prueba unitaria `tokensDeMovimientoMaterial3RespetanAccesibilidadYJerarquiaDeProfundidad` verificando accesibilidad sin animaciones, orden de duraciones y tokens de elevación/esquinas.
   - Ampliación de la prueba instrumentada en `NextToolsScreensTest.kt` validando estado inicial colapsado, expansión interactiva y contracción completa del acordeón `CollapsibleGlassCard`.

### Por qué cambió
Solicitud del usuario para agregar transiciones fluidas de Material Design 3 al expandir tarjetas y acordeones colapsables en la aplicación.

### Archivos afectados
- Nuevos: `app/src/main/kotlin/com/nexttools/app/ui/theme/NextToolsMotion.kt`, `app/src/main/kotlin/com/nexttools/app/ui/components/CollapsibleCards.kt`.
- Modificados: `GlassPrimitives.kt`, `MetricControls.kt`, `ArchitectureStandardsTest.kt`, `NextToolsScreensTest.kt`, `UI_DESIGN_STANDARDS.md`, `README.md`, `ARCHITECTURE.md`, `MEMORY.md`.

### Decisiones técnicas tomadas
- **Evitar doble interpolación (`animateContentSize` + `AnimatedVisibility`):** Al usar `expandVertically`/`shrinkVertically` dentro de `CollapsibleGlassCard`, se evitó encadenar `animateContentSize` sobre el mismo contenedor para que las curvas `EmphasizedDecelerate`/`EmphasizedAccelerate` trabajen puras a 120 FPS sin retraso de cola.
- **Cumplimiento estricto de Detekt (`MatchingDeclarationName`) y `≤ 450` líneas:** Se nombró `NextToolsMotion.kt` coincidiendo exactamente con el `object NextToolsMotion` y se separó `CollapsibleCards.kt` para mantener todos los archivos muy por debajo de 450 líneas.

### Estado actual del sistema
- **Puerta Integral (`./gradlew verifyPerformanceAndQuality --no-daemon`):** ✅ `BUILD SUCCESSFUL` (`:app:detekt` y `:baselineprofile:detekt` con `0` incidencias, `38/38` pruebas unitarias incluyendo `ArchitectureStandardsTest ≤ 450` líneas aprobadas, compilación de `androidTest` y `:baselineprofile` limpia, `:app:verifyBaselineProfilePackaging`, `lintDebug` y `lintVitalRelease` sin errores).
- **Compilación y Lint finales (`compile_applet`, `lint_applet`):** ✅ Verificados en el cierre final.
- **Documentación (`UI_DESIGN_STANDARDS.md`, `README.md`, `ARCHITECTURE.md`, `MEMORY.md`):** ✅ 100 % sincronizada en español.




---

## Registro de Cierre — v2.3.3 (Compilación y Release Remoto sobre Rediseño Adaptativo Material 3)

### Qué cambió
1. **Actualización de versión (`app/build.gradle.kts`):**
   - Incremento de `versionCode = 13` → `14` y `versionName = "2.3.2"` → `"2.3.3"` para permitir actualización directa sobre instalaciones previas de `v2.3.2`.
2. **Integración, validación y empaquetado de cambios recientes (`2e9d903` y `51746a2`):**
   - Integración de `AndroidX Core SplashScreen`, puerta de calidad `Detekt 2.0`, rediseño UI adaptativo Material Design 3, selector dinámico de tema (**Sistema / Claro / Oscuro**), acordeones colapsables (`CollapsibleGlassCard`) y transiciones `NextToolsMotion`.
   - Validación completa con `./gradlew.bat verifyPerformanceAndQuality --no-daemon`, compilación de `assembleDebug` y `assembleRelease -PallowUnsignedReleaseCheck=true`, firma de `NextTools-v2.3.3-R8-instalable.apk` con `apksigner` y publicación del release `v2.3.3` en GitHub.

### Por qué cambió
Solicitud del usuario para revisar los últimos cambios subidos a GitHub, traerlos, compilarlos y dejar el release listo para descargar de forma remota.

### Archivos afectados
- `app/build.gradle.kts`
- `README.md`, `ARCHITECTURE.md`, `MEMORY.md`

### Decisiones técnicas tomadas
- **Incremento de `versionCode` a `14` (`v2.3.3`):** Evita conflictos de actualización en Android al instalar encima de `v2.3.2` y mantiene intacto el historial de releases en GitHub.
- **Doble artefacto en GitHub Release:** Se publican `NextTools-v2.3.3-R8-instalable.apk` (R8 optimizado + Baseline Profile, firmado con `apksigner`) y `NextTools-v2.3.3-debug.apk` (Debug instalable) con hashes `SHA-256` verificados.

### Estado actual del sistema
- **Puerta Integral (`verifyPerformanceAndQuality`):** ✅ `BUILD SUCCESSFUL`.
- **Release `v2.3.3` en GitHub:** ✅ Publicado y listo para descarga remota.
- **Documentación (`README.md`, `ARCHITECTURE.md`, `MEMORY.md`):** ✅ 100 % sincronizada en español.
