# Memoria Persistente del Proyecto — NextTools

## Registro 2026-12-13 — Creación Inicial, Auditoría y Versión Base Funcional 1.0.0

### Qué cambió
- Se creó desde cero el proyecto Android nativo **NextTools** (`com.nexttools.app`) en `C:\Users\Sthan\.gemini\antigravity\scratch\NextTools`.
- Se implementaron 4 módulos 100% funcionales con interfaz Material 3 (*Material You* Dynamic Color):
  1. **Hardware y Energía:** Telemetría de SoC, CPU por núcleo, RAM/Swap, almacenamiento interno y batería eléctrica normalizada.
  2. **Sensores y Campo:** Brújula 3D compensada por inclinación, nivel de burbuja 2D, detector magnético/vibración, barómetro/altímetro, inventario de sensores, radar GPS GNSS y consulta de clima hiperlocal HTTPS.
  3. **Red y Conectividad:** Inspector Wi-Fi/Celular/IPv4/IPv6, consulta bajo demanda de IP pública por HTTPS y sondas activas de Ping TCP, Resolución DNS y Auditoría TLS/HTTPS.
  4. **Registros y Exportación:** Base de datos local SQLite (`nexttools_diagnostics.db`) y exportación real de reportes `.json` y `.csv` al almacenamiento del teléfono vía SAF.
- Se añadieron pruebas unitarias de seguridad/matemática (`NextToolsSecurityAndMathTest`) y de interfaz (`NextToolsScreensTest`), junto con documentación integral en español (`README.md`, `ARCHITECTURE.md`, `NOTICE.md`).

### Por qué cambió
- Solicitud del usuario para construir una aplicación móvil real, rápida, optimizada y funcional desde Antigravity (sin depender de Android Studio), tomando e inspeccionando referencias reales de GitHub (`ZeroDroid` y `CoreV SysInfo & Benchmark`) bajo auditoría de calidad y seguridad.

### Archivos afectados
- Configuración y recursos: `build.gradle.kts`, `gradle.properties`, `app/build.gradle.kts`, `app/proguard-rules.pro`, `app/src/main/AndroidManifest.xml`, `app/src/main/res/values/strings.xml`, `app/src/main/res/xml/network_security_config.xml`, `app/src/main/res/xml/backup_rules.xml`, `app/src/main/res/xml/data_extraction_rules.xml`.
- Código fuente principal: `MainActivity.kt`, `Navigation.kt`, `domain/model/SystemModels.kt`, `data/hardware/HardwareRepository.kt`, `data/sensors/SensorsRepository.kt`, `data/network/NetworkRepository.kt`, `data/storage/DiagnosticDatabase.kt`, `ui/NextToolsViewModel.kt`, `ui/components/NextToolsIcons.kt`, `ui/components/MetricComponents.kt`, `ui/screens/HardwareScreen.kt`, `ui/screens/SensorsScreen.kt`, `ui/screens/NetworkScreen.kt`, `ui/screens/RecordsScreen.kt`, `ui/theme/Color.kt`, `ui/theme/Type.kt`, `ui/theme/Theme.kt`.
- Pruebas y documentación: `NextToolsSecurityAndMathTest.kt`, `NextToolsScreensTest.kt`, `README.md`, `ARCHITECTURE.md`, `MEMORY.md`, `NOTICE.md`.

### Decisiones técnicas tomadas
- **Compatibilidad SDK:** `minSdk = 26` (Android 8.0) y `compileSdk / targetSdk = 36` (alineado con el SDK `android-36` instalado localmente).
- **Corrección de 6 defectos auditados en código de referencia:** escalado de CPU compatible con SELinux, normalización `µA/mA`, brújula con matriz de rotación 3D real, ping TCP real sin falsos positivos offline, lista blanca OWASP de hosts y bloqueo de tráfico HTTP sin cifrar.
- **APK ultraligero:** Iconografía vectorial propia en Compose y SQLite nativo para evitar inflar el binario ni introducir dependencias externas innecesarias.

### Estado actual del sistema
- **Compilación y Calidad Verificadas:** `compileDebugKotlin`, `testDebugUnitTest`, `lintDebug` y `assembleDebug` superados con código de salida `0` (0 errores, caché de configuración almacenada).
- **Artefacto APK generado:** `app/build/outputs/apk/debug/app-debug.apk` (11.45 MB, firmado con clave de depuración, listo para instalar en dispositivos Android 8.0 a Android 16).


## Registro 2026-12-13 — Despliegue y Validación en Hardware Físico Real (`Xiaomi M2101K6R`)

### Qué cambió
- Se instaló (`adb install -r`) y ejecutó en vivo `app-debug.apk` sobre el teléfono físico conectado por USB (`583dcc77` — `Xiaomi M2101K6R / sweet_global`, Android 17 / API 37).
- Se inspeccionó el árbol de interfaz en vivo mediante `android layout`, confirmando lecturas reales sin fallos: SoC `QTI SM7150`, batería al `39%` (`36.5 °C`, `3900 mV`, corriente normalizada `-123 mA`, `Li-poly`) y los `8 núcleos` con gobernador `schedutil` reportando frecuencias reales (`576` a `2304 MHz`).

### Por qué cambió
- Solicitud del usuario para instalar y lanzar directamente la aplicación en su dispositivo conectado al PC.

### Archivos afectados
- `MEMORY.md` (registro de validación en hardware real).

### Decisiones técnicas tomadas
- Se habilitó acceso directo al panel lateral `Android Device Hub` para espejado (*Mirror*) interactivo de la pantalla física desde Antigravity.

### Estado actual del sistema
- **En ejecución sobre dispositivo físico real:** `com.nexttools.app/.MainActivity` activa y verificada en `Xiaomi M2101K6R`.


## Registro 2026-12-13 — Actualización v1.1.0: Lenguaje Humano, Estética Liquid Glass e Icono Oficial

### Qué cambió
- **Motor de Lenguaje Humano (`HumanInsightsEngine.kt`):** Traducción semántica de métricas crudas (`mV`, `mA`, `MHz`, `dBm`, `µT`, `lux`, `ms`) a un Puntaje de Salud General (`0–100`), veredictos cotidianos de Internet (*juegos online / llamadas / 4K*) y herramientas del hogar (*nivelar muebles/cuadros*, *detector de metales/imanes*).
- **Estética Liquid Glass / HyperOS 4 (`MetricComponents.kt`, `Navigation.kt`):** Fondo ambiental reactivo con orbes luminosos (`LiquidGlassBackground`), tarjetas translúcidas esmeriladas con borde especular de `1dp` (`GlassCard`), mosaicos *Bento Grid* (`BentoGlassTile`), anillo animado de salud (`HealthScoreRing`), barra inferior flotante tipo cápsula de cristal y acordeones desplegables (`ExpandableTechnicalSection`) para mantener el modo experto accesible a un toque.
- **Icono Oficial Adaptativo (`ic_launcher_background.xml`, `ic_launcher_foreground.xml`, `ic_launcher_monochrome.xml`):** Nuevo icono vectorial multicapa estilo *Liquid Glass* con soporte para iconos temáticos monocromáticos y eliminación de los iconos rasterizados genéricos antiguos.
- **Despliegue en vivo (`versionCode = 2`, `versionName = "1.1.0"`):** Actualización instalada encima (`adb install -r`) y ejecutada en `Xiaomi M2101K6R` conservando la base de datos SQLite intacta.

### Por qué cambió
- Solicitud del usuario para acercar la interfaz a usuarios no técnicos mediante referencias modernas (*HyperOS Security*, *iOS Liquid Glass*, *WiFiman*, *AccuBattery*), incorporar *glassmorphism* e integrar un icono propio para la aplicación.

### Archivos afectados
- Nuevos: `app/src/main/kotlin/com/nexttools/app/domain/insights/HumanInsightsEngine.kt`, `app/src/main/res/drawable/ic_launcher_monochrome.xml`.
- Modificados: `app/build.gradle.kts`, `Navigation.kt`, `ui/NextToolsViewModel.kt`, `ui/components/MetricComponents.kt`, `ui/screens/HardwareScreen.kt`, `ui/screens/SensorsScreen.kt`, `ui/screens/NetworkScreen.kt`, `ui/screens/RecordsScreen.kt`, `ic_launcher_background.xml`, `ic_launcher_foreground.xml`, `ic_launcher.xml`, `ic_launcher_round.xml`, `NextToolsSecurityAndMathTest.kt`, `NextToolsScreensTest.kt`, `README.md`, `ARCHITECTURE.md`, `MEMORY.md`.
- Eliminados: carpetas heredadas `mipmap-*dpi` con el icono rasterizado genérico de plantilla Android.

### Decisiones técnicas tomadas
- **Revelación Progresiva (*Progressive Disclosure*):** Se priorizó la prueba de comprensión en 2 segundos en la vista principal, encapsulando las métricas de ingeniería dentro de `ExpandableTechnicalSection` con `AnimatedVisibility`.
- **Rendimiento GPU a 60/120 Hz:** El efecto *Liquid Glass* se implementó mediante gradientes radiales/lineales translúcidos y trazos especulares nativos en Canvas/Compose, evitando desenfoques pesados en tiempo real que penalicen GPUs móviles.

### Estado actual del sistema
- **Versión `1.1.0` (`versionCode = 2`) compilada, probada (`compileDebugKotlin`, `testDebugUnitTest`, `lintDebug`, `assembleDebug` en verde) e instalada en vivo en `Xiaomi M2101K6R`.**
