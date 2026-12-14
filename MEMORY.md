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


## Registro 2026-12-13 — Actualización v1.2.0: Gobernanza Segura de 3 Niveles, Simetría Bento, Modo Tablet e Icono N

### Qué cambió
- **Motor de Gobernanza Adaptativa de 3 Niveles (`SystemGovernanceRepository.kt`):**
  - *Nivel 1 (Universal sin Root):* Optimización real y segura de memoria RAM cerrando procesos secundarios no críticos (`killBackgroundProcesses` protegido por lista blanca de sistema `CRITICAL_SYSTEM_PREFIXES`), limpieza de temporales, **Linterna Física LED** (`CameraManager.setTorchMode` sin permiso invasivo de cámara) y **Expulsor Acústico de Agua/Polvo del Altavoz a `165 Hz`** (`AudioTrack` modulado estilo HyperOS).
  - *Nivel 2 (Shizuku):* Detección automática del paquete `moe.shizuku.privileged.api`.
  - *Nivel 3 (Root / KernelSU):* Sondeo seguro de `su -c id`, limpieza profunda (`drop_caches` + `sm fstrim`) y selector de perfil de CPU (`powersave`, `schedutil`, `performance`) validado contra `scaling_available_governors`.
- **Nombre Comercial Real (`HardwareRepository.kt`):** Lectura de `ro.product.marketname` y `Settings.Global.DEVICE_NAME` para mostrar **`Xiaomi Redmi Note 10 Pro`** en portada y conservar `M2101K6R` dentro de la ficha técnica desplegable.
- **Identidad Visual, Bento Simétrico y Adaptación Tablet (`Type.kt`, `MetricComponents.kt`, `Navigation.kt`):**
  - Tipografía Sans-Serif con cifras tabulares fijas (`tnum`) para evitar vibración de texto en actualizaciones en vivo.
  - Filas `EqualHeightBentoRow` (`IntrinsicSize.Max` + `fillMaxHeight()`) que garantizan altura idéntica al milímetro entre tarjetas hermanas, cambiando automáticamente a **4 columnas** y dock centrado en **Tablets (`>= 600dp`)**.
  - Navegación deslizable `HorizontalPager` a 60/120 Hz con animación elástica en iconos inferiores y transición suave de color ambiental (`900 ms`).
  - Brújula con puntos **`N · E · S · O`** dibujados dentro del dial, estado de calibración en tiempo real y cápsulas explicativas `ToolHintPill` en cada herramienta.
  - Nuevo icono oficial adaptativo con monograma **`N` geométrico puro de 3 trazos** (eliminando la ambigüedad visual N/M).

### Por qué cambió
- Retroalimentación directa del usuario tras auditar la app en su Xiaomi: requería acciones reales sobre el dispositivo (no solo lectura), seguridad absoluta en teléfonos nuevos o tablets sin riesgo de bloqueos, tarjetas Bento del mismo tamaño, adaptación a Tablet, transiciones fluidas entre pestañas, explicación clara en brújula/herramientas, nombre comercial humano e icono inequívoco.

### Archivos afectados
- Nuevo: `app/src/main/kotlin/com/nexttools/app/data/governance/SystemGovernanceRepository.kt`.
- Modificados: `app/build.gradle.kts`, `AndroidManifest.xml`, `SystemModels.kt`, `HardwareRepository.kt`, `SensorsRepository.kt`, `HumanInsightsEngine.kt`, `Type.kt`, `MetricComponents.kt`, `NextToolsViewModel.kt`, `Navigation.kt`, `HardwareScreen.kt`, `SensorsScreen.kt`, `NetworkScreen.kt`, `RecordsScreen.kt`, `ic_launcher_foreground.xml`, `ic_launcher_monochrome.xml`, `NextToolsSecurityAndMathTest.kt`, `NextToolsScreensTest.kt`, `README.md`, `ARCHITECTURE.md`, `MEMORY.md`.

### Decisiones técnicas tomadas
- **Guardas de Seguridad (`SafetyGuard`):** Toda acción de Nivel 1 excluye paquetes del sistema (`SystemUI`, telefonía, reloj, lanzadores) y toda acción de Nivel 3 verifica capacidades del kernel antes de escribir, garantizando cero congelamientos en celulares nuevos, ROMs personalizadas o tablets.
- **Linterna sin permiso de Cámara:** Se utilizó `CameraManager.setTorchMode`, que en Android moderno opera el LED físico sin solicitar el permiso sensible `android.permission.CAMERA`, preservando máxima privacidad.

### Estado actual del sistema
- **Versión `1.2.0` (`versionCode = 3`) compilada, verificada (`compileDebugKotlin`, `testDebugUnitTest`, `lintDebug`, `assembleDebug` en verde) e instalada en vivo sobre `Xiaomi Redmi Note 10 Pro` (`583dcc77`).**


## Registro 2026-12-13 — Actualización v1.3.0: Auditoría ADB en Vivo, Gestor Real de Apps, Audio Multimedia e Icono NT

### Qué cambió
- **Auditoría ADB en vivo sobre `Xiaomi Redmi Note 10 Pro` (`583dcc77`):**
  - Se verificó mediante `df -h /data` que el almacenamiento real es `25 GB / 107 GB` (`23%` ocupado, `82 GB` libres); se corrigió la etiqueta de progreso para mostrar primero el porcentaje (`23%`) evitando confundir `107 GB` con `107%`.
  - Se verificó mediante `cmd media_session volume` que `STREAM_NOTIFICATION` estaba en `0/7` (timbre en vibración) mientras `STREAM_MUSIC` estaba en `9/15`; se migró el limpiador de altavoz a `AudioAttributes.USAGE_MEDIA` (`MODE_STREAM`) con onda compuesta audible (`165 Hz + 330 Hz + 495 Hz`).
  - Se verificó mediante `/proc/meminfo` que Android 17 retiene procesos en ZRAM e ignora `killBackgroundProcesses` sin privilegios Root/Shizuku; se reemplazó el mensaje ambiguo por un reporte honesto y se integró el **Gestor Real de Aplicaciones (`Detener` / `Borrar`)** usando `PackageManager`, `ACTION_APPLICATION_DETAILS_SETTINGS`, `REQUEST_DELETE_PACKAGES` y `am force-stop` cuando hay Root.
- **Reducción drástica de texto y restauración de sensores visibles:**
  - Se eliminaron párrafos largos y se colocaron tarjetas *Bento* directas en *Herramientas* para **Acelerómetro (`m/s²`)**, **Sensor de Luz (`lux`)**, **Detector Magnético (`µT`)** y **Proximidad / Barómetro**.
- **Nuevo Icono Oficial Ligadura Bicolor `NT`:** El pilar derecho de la `N` blanca forma simultáneamente el tallo y travesaño de la `T` en degradado cian/menta (`#00E5FF` → `#34D399`).
- **Control estricto de tamaño binario:** El `.apk` completo de depuración se mantuvo en `11.51 MB` (+60 KB respecto a `v1.0.0`, cero librerías pesadas añadidas).

### Por qué cambió
- Revisión crítica del usuario solicitando pruebas reales por ADB, eliminación de muros de texto, corrección de lectura visual del almacenamiento, sonido audible en el limpiador de altavoz, visibilidad inmediata del acelerómetro y sensor de luz, funciones reales para detener/borrar aplicaciones y ligadura `NT` en el icono.

### Archivos afectados
- Modificados: `app/build.gradle.kts`, `AndroidManifest.xml`, `SystemModels.kt`, `SystemGovernanceRepository.kt`, `NextToolsViewModel.kt`, `Navigation.kt`, `HardwareScreen.kt`, `SensorsScreen.kt`, `ic_launcher_foreground.xml`, `ic_launcher_monochrome.xml`, `NextToolsScreensTest.kt`, `README.md`, `MEMORY.md`.

### Decisiones técnicas tomadas
- Uso de `USAGE_MEDIA` + `AudioTrack.MODE_STREAM` para garantizar salida acústica audible independientemente del estado de silencio/vibración del timbre de llamadas.
- Cero inflación del binario (+60 KB totales en tres versiones) reutilizando APIs nativas del SDK de Android.

### Estado actual del sistema
- **Versión `1.3.0` (`versionCode = 4`) compilada, probada (`compileDebugKotlin`, `testDebugUnitTest`, `lintDebug`, `assembleDebug` en verde) e instalada en vivo en `583dcc77` (`PID` activo sin errores en `logcat`).**


## Registro 2026-12-13 — Creación y Respaldo en Repositorio GitHub (`sthanfv/NextTools`)

### Qué cambió
- Se renombró la rama principal local a `main` y se creó el repositorio privado **`sthanfv/NextTools`** en GitHub (`https://github.com/sthanfv/NextTools`), subiendo el historial completo de commits y la etiqueta `v1.3.0`.

### Por qué cambió
- Solicitud directa del usuario para mantener una copia remota segura del proyecto en su cuenta de GitHub.

### Archivos afectados
- `MEMORY.md` y configuración remota `origin` en `.git/config`.

### Decisiones técnicas tomadas
- **Visibilidad privada por defecto:** Se configuró como `PRIVATE` siguiendo la convención de los demás repositorios activos de la cuenta (`sthanfv`), con exclusión verificada de `local.properties` y binarios compilados (`build/`).

### Estado actual del sistema
- **Repositorio remoto sincronizado:** `https://github.com/sthanfv/NextTools` al día con la rama `main` y versión `v1.3.0`.
