# Guía Exhaustiva de Verificación, Compilación y QA del APK — NextTools v2.9.0 (`versionCode = 29`)

Esta guía reúne los **pasos exactos, verificables y en orden** para comprobar que todo el código nativo de **NextTools** (`com.nexttools.app`) compila sin errores, supera todas las pruebas automatizadas y funciona al 100 % en un teléfono Android real después de descargar la versión actualizada.

> **Referencia complementaria:** Para requisitos detallados de SDK/NDK/CMake, firma criptográfica y prohibiciones de empaquetado consulta [`BUILD_AND_OPTIMIZATION_STANDARDS.md`](BUILD_AND_OPTIMIZATION_STANDARDS.md).

---

## 1. Preparación del Entorno de Compilación

Tienes dos caminos válidos según cómo quieras generar el `.apk`:

### Opción A — Compilación en tu computador (Windows / Linux / macOS)
Verifica en tu terminal que tienes instaladas las herramientas mínimas:

```bash
java -version          # Requerido: JDK 21 (Temurin / OpenJDK)
echo "$ANDROID_HOME"   # Debe apuntar a tu Android SDK (o estar en local.properties)
```

Paquetes SDK necesarios (instalables vía `sdkmanager` o Android Studio SDK Manager):
```bash
sdkmanager --install "platforms;android-36" "build-tools;36.0.0" "cmake;3.22.1" "ndk;27.2.12479018"
```
- Si solo quieres compilar rápido sin instalar NDK/CMake todavía, Gradle compila igualmente usando el pacing nativo de plataforma (`Surface.setFrameRate` + `Camera2Interop` + `Choreographer`). Para exigir el empaquetado de `libnexttools_swappy.so` en Release, agrega `-PrequireSwappyNative=true`.

### Opción B — Compilación 100 % en la nube (sin instalar Android Studio ni SDK)
Si editas desde un editor web/Antigravity y subes los cambios a tu repositorio Git:
- **GitHub Actions (`.github/workflows/android-ci.yml`):** Al hacer `push` a `main` o lanzar el workflow manualmente, ejecuta pruebas, Detekt, Lint, firma y publica los artefactos `nexttools-debug-instalable-apk` y `nexttools-release-firmado-apk` junto con sus huellas `SHA-256`.
- **Codemagic (`codemagic.yaml`):** Ofrece los flujos `nexttools-android-instalable` (sin secretos) y `nexttools-android-release-firmado`.

---

## 2. Paso 1 — Validación Rápida Dirigida (Recomendada Primero)

Antes de lanzar toda la batería pesada, valida en pocos segundos los módulos recién corregidos y el análisis estático **Detekt**:

```bash
# 1. Ejecutar únicamente las suites unitarias afectadas por la remediación + Detekt:
./gradlew :app:testDebugUnitTest \
  --tests "com.nexttools.app.SecurityAndResilienceAuditTest" \
  --tests "com.nexttools.app.CriticalAuditRegressionTest" \
  --tests "com.nexttools.app.ForensicPreReleaseAuditTest" \
  --tests "com.nexttools.app.PrivacyToolboxAndV280AuditTest" \
  --tests "com.nexttools.app.RecordsAndSearchPolishTest" \
  --tests "com.nexttools.app.HealthCurePlanV290Test" \
  :app:detekt --no-daemon
```

**Qué confirma que este paso salió bien:**
- `BUILD SUCCESSFUL` con `0` pruebas fallidas.
- `0` incidencias de Detekt (incluyendo ahora `app/src/power/kotlin` y `app/src/standard/kotlin`, límite `≤ 450` líneas por archivo y `≤ 160` caracteres por línea).

---

## 3. Paso 2 — Puerta Exhaustiva de Calidad, Ambos Sabores y Empaquetado APK

Cuando el paso anterior esté en verde, ejecuta la verificación integral completa antes de instalar o distribuir el APK:

```bash
# 1. Puerta integral estándar (Play Store): Detekt + todas las pruebas JVM + ArchitectureStandardsTest + Lint + Baseline Profile
./gradlew verifyPerformanceAndQuality --no-daemon

# 2. Compilar pruebas instrumentadas Android (verifica que NextToolsScreensTest + NextToolsThemeAndPowerScreensTest compilen limpias)
./gradlew :app:compileDebugAndroidTestKotlin --no-daemon

# 3. Validar también la edición Power Root (-PenablePowerRoot=true): compilación, pruebas y Detekt sobre RootPowerBackend
./gradlew :app:compileDebugKotlin :app:testDebugUnitTest :app:detekt -PenablePowerRoot=true --no-daemon

# 4. Compilar APK Release R8 optimizado:
#    - Con keystore.properties o variables NEXTTOOLS_KEYSTORE_* (instalable en teléfono):
./gradlew :app:assembleRelease -PrequireSwappyNative=true --no-daemon
#    - Sin keystore todavía (solo para verificar que R8 + ShrinkResources + Baseline Profile pasen):
./gradlew :app:assembleRelease -PallowUnsignedReleaseCheck=true --no-daemon

# 5. Verificar empaquetado binario (baseline.prof, startup-prof, .so y tamaño <= 3.5 MB):
./gradlew :app:verifyBaselineProfilePackaging --no-daemon
```

### Verificación criptográfica e integridad del APK antes de instalar
```bash
# Comprobar firma válida v2/v3 del APK Release:
apksigner verify --verbose --print-certs app/build/outputs/apk/release/app-release.apk

# Comprobar integridad SHA-256 (Linux/macOS):
sha256sum app/build/outputs/apk/release/app-release.apk
# En Windows PowerShell:
# Get-FileHash app\build\outputs\apk\release\app-release.apk -Algorithm SHA256
```

**Criterios obligatorios de aprobación del binario:**
- `app-release.apk` (estándar) pesa **< 3.5 MB** (`~2.1 MB` habitual).
- `verifyBaselineProfilePackaging` confirma `assets/dexopt/baseline.prof` y `baseline.profm`.
- Si compilaste para **Google Play**, asegúrate de **NO** pasar `-PenablePowerRoot=true`.
- Si deseas la **Edición Power Root** para uso propio/GitHub, compila con:
  ```bash
  ./gradlew :app:assembleRelease -PenablePowerRoot=true -PrequireSwappyNative=true --no-daemon
  ```

---

## 4. Paso 3 — Pruebas Instrumentadas y Benchmarks en Dispositivo Conectado (ADB)

Con un teléfono Android real (o emulador API 34+) conectado por USB con Depuración USB activa:

```bash
# 1. Instalar el APK Release (o Debug si vas a correr connectedDebugAndroidTest):
adb install -r app/build/outputs/apk/release/app-release.apk

# 2. Ejecutar pruebas UI Compose instrumentadas (NextToolsScreensTest, NextToolsThemeAndPowerScreensTest, NextToolsMainNavigationTest):
./gradlew :app:connectedDebugAndroidTest --no-daemon

# 3. (Opcional recomendado) Verificar 120 FPS en cambio de tema y tiempos de arranque TTID/TTFD:
./scripts/verify-baseline-and-startup.sh --theme-trace
./scripts/verify-baseline-and-startup.sh --device

# 4. Monitorear en vivo que no existan crashes, fugas de StrictMode ni errores JNI/VPN:
adb logcat -c && adb logcat *:E StrictMode:W AndroidRuntime:E
```

---

## 5. Paso 4 — Checklist QA Exhaustivo en Teléfono Real (Módulo por Módulo)

Recorre cada bloque en el teléfono instalado con el APK compilado para confirmar que todas las funciones y correcciones operan correctamente:

### A. Arranque, Interfaz, Tema y Teclado
- [ ] **SplashScreen y fluidez:** La app abre limpia con el monograma `NT`, sin destellos blancos/negros y con desplazamiento fluido entre las 4 pestañas.
- [ ] **Toggles de tema rectos:** Al pulsar el botón de tema superior (Sistema → Claro → Oscuro), el ícono siempre termina 100 % recto (`0°`), y en *Mi Equipo → Salud* el selector de 3 columnas se ve simétrico incluso en pantallas de `360 dp`.
- [ ] **Teclado virtual (`adjustResize`):** Al escribir en campos de texto (buscador rápido, filtros de apps o ping/DNS en *Internet*), el teclado empuja el contenido sin tapar el campo ni botones.
- [ ] **Cambio de tema del sistema / Material You:** Al cambiar el fondo de pantalla o modo oscuro de Android y regresar a la app, los colores dinámicos se actualizan correctamente.

### B. Mi Equipo (`HardwareScreen` y `BatteryPowerMonitorScreen`)
- [ ] **Monitor Dedicado de Batería, Consumo y Procesador:** Abrir desde *Salud → Salud de Batería* y desde el *Buscador Rápido*; verificar las 3 pestañas (*Resumen*, *Segundo plano*, *Procesador*), carga por núcleo, botón *Volver* y refresco automático al regresar desde *Ajustes de acceso de uso* de Android.
- [ ] **Escudo APK (Auditoría Offline + DEX Streaming):**
  - [ ] Ejecutar **"Revisar Mis Apps"** y comprobar detección de permisos (incl. servicios de accesibilidad instalados) y SDKs rastreadores (ZIP + `classes*.dex`) sin trabar el teléfono ni subir el consumo de RAM.
  - [ ] Minimizar la app durante un escaneo largo: debe continuar con notificación de progreso (con botón **"Cancelar"**) y emitir el aviso final al terminar.
  - [ ] Cancelar un escaneo a mitad y reintentarlo: los resultados previos cancelados **no** deben quedar envenenados en caché con SHA-256 vacío.
  - [ ] Activar **"Incluir del sistema"** y tocar **"Ajustes"** en una app de sistema: debe abrir *Información de la aplicación* de Android, **nunca** ejecutar `force-stop`.
- [ ] **Limpieza SAF, Duplicados y Gobernanza:**
  - [ ] Autorizar una carpeta con subcarpetas vacías directas (nivel 1) y verificar que se detectan como *Carpeta vacía*.
  - [ ] Ejecutar **Duplicados exactos** con archivos pequeños (`> 64 B`) y grandes (`< 256 MB`): los duplicados genéricos deben mostrarse con etiqueta **Duplicado exacto**.
  - [ ] Iniciar una limpieza SAF, pulsar dos veces rápido **"Limpiar"** (debe ignorar el segundo toque) y minimizar brevemente la app: el borrado en `TaskLane.STORAGE_WRITE` debe completarse sin abortarse a mitad.
  - [ ] Congelar/desactivar una app no crítica (con Shizuku/Root), refrescar la lista y confirmar que sigue visible para poder pulsar **"Reactivar"** en 1 toque; verificar que también aparecen candidatos de bloatware sin ícono en el lanzador.
- [ ] **Ficha y GPU / Chequeo Técnico Completo:** Abrir *Ficha y GPU* (pantalla, códecs, Widevine, cámaras) y el diálogo de 7 pruebas físicas (*Chequeo Técnico*).

### C. Herramientas (`SensorsScreen` y `QrBarcodeScannerTab`)
- [ ] **Linterna LED (`Fija` / `SOS` / `Estrobo`) y Quick Settings Tile:** Encender en cada modo, alternar rápido sin carreras y confirmar que al cerrar la app o liberar recursos la linterna queda apagada.
- [ ] **Altavoz (165 Hz y prueba estéreo) y Sonómetro (dB):** Reproducir expulsión de agua y prueba estéreo verificando que la UI no se congela (`Dispatchers.IO`). Abrir el sonómetro: debe responder al sonido sin atraso creciente y detenerse limpiamente si otra app toma el micrófono.
- [ ] **Escáner QR / Barras 120 FPS y Seguridad Anti-Phishing:**
  - [ ] Conceder permiso de cámara desde Ajustes y volver (`ON_RESUME`): la cámara debe iniciar sin reiniciar la app.
  - [ ] Escanear en orientación normal e invertida (`180°`) y desde galería sin cierre forzoso.
  - [ ] Probar un QR malicioso (`http://192.168.1.50/app.apk` o `smsto:*%2321%23:test`): debe marcar **Riesgo alto** y **no** ofrecer botón de apertura directa.
  - [ ] Activar el chip **Modo 100 % Offline** y probar un QR `mailto:`, `sms:` o `https://`: debe bloquear la salida a aplicaciones externas.
  - [ ] Escanear un QR `WIFI:S:...;P:...;;`: pulsar **"Copiar Clave"**, esperar `45 s` y comprobar que el portapapeles se limpia automáticamente; comprobar también que la entrada en *Recientes* y en *Historial* no conserva la contraseña en claro.
- [ ] **Sensores y GPS:** Probar brújula, nivel, detector de metales (calibrar y reiniciar), reinicio de pico de vibración y permiso de **Ubicación aproximada (Coarse)**: GPS debe degradar a ubicación por red sin crashear, y el clima no debe mostrar `NaN`.

### D. Internet (`NetworkScreen`, `NetworkLanTab` y `NetworkFirewallTab`)
- [ ] **Estado y Espectro Wi-Fi (2.4 / 5 UNII-4 / 6 GHz) + Celular (4G/5G):** Verificar número de canal en *Estado* y *Saturación Wi-Fi* (incl. redes 5 GHz altos y 6 GHz si tu router lo soporta) y lectura celular en lenguaje cotidiano.
- [ ] **Pruebas de red y Red Local (LAN):** Lanzar *Espectro Wi-Fi* y luego *Ping*/*DNS*/*HTTPS* sin cancelaciones cruzadas; ejecutar barrido LAN y confirmar descubrimiento de equipos (mDNS/SSDP/NetBIOS) + notificación de resultado al minimizar.
- [ ] **Cortafuegos Local VPN:**
  - [ ] Bloquear una app de prueba, activar el cortafuegos y verificar que esa app queda sin Internet mientras el resto navega normal.
  - [ ] Alternar varias apps rápido con el cortafuegos encendido (sin fugas de FD ni crashes en `logcat`).
  - [ ] Pulsar **"Detener"** desde la notificación persistente del VPN y confirmar que el servicio se detiene y el interruptor en UI pasa a inactivo.

### E. Historial, Exportación Privada y Notificaciones (`RecordsScreen`)
- [ ] **Guardado, Comparador y Filtros:** Guardar dos revisiones del sistema (verificar comparador *Antes vs. Después*) y filtrar por todas las categorías, incluida **`QR`** (`ESCÁNER QR`).
- [ ] **Privacidad por Diseño al Exportar:** Abrir *"Exportar o vaciar historial"*, confirmar que el interruptor **"Ocultar GPS, Wi-Fi e IPs al exportar"** aparece **activado por defecto**, exportar **JSON**, **CSV** y **PDF A4** (con varios registros para validar salto de página y ajuste de texto largo) y verificar que los archivos contienen `[Oculto por privacidad]` en lugar de tus coordenadas, SSID o IP.
- [ ] **Notificación de Reporte Exportado:** Pulsar **"Abrir"** y **"Compartir"** en la notificación generada: el lector PDF/texto o la app receptora debe abrir el archivo sin `SecurityException`.

### F. Privilegios Avanzados (Opcional: Shizuku Nivel 2 y Edición Power Root Nivel 3)
- [ ] **Shizuku (Nivel 2):** Con Shizuku activo, validar purga global de caché (`pm trim-caches`), auditoría BMS (`dumpsys battery`/`alarm`/`power`) y detención/congelación reversible sin congelamientos de UI si se detiene el servicio Shizuku.
- [ ] **Edición Power Root (`-PenablePowerRoot=true`, Nivel 3):** En dispositivo con Root, verificar búsqueda y borrado atómico de huérfanos (sin listar apps instaladas en perfiles secundarios), límite físico de carga sysfs y cambio de perfil de CPU confirmando reporte real de éxito/error.

---

## 6. Diagnóstico Rápido de Errores Frecuentes al Compilar

| Síntoma al compilar o instalar | Causa habitual | Solución directa |
| :--- | :--- | :--- |
| `Unsupported class file major version` o fallo de Gradle `9.3.1` | JDK distinto de `21` en `JAVA_HOME` | Instala **JDK 21** (Temurin/OpenJDK) y apúntalo en `JAVA_HOME` |
| Aviso de Swappy o fallo con `-PrequireSwappyNative=true` | Falta NDK o CMake `>= 3.22.1` en el SDK | Instala `cmake;3.22.1` y `ndk;27.2.12479018` con `sdkmanager` |
| Error de firma al ejecutar `assembleRelease` | Falta `keystore.properties` o variables `NEXTTOOLS_KEYSTORE_*` | Crea `keystore.properties` fuera de Git o usa `-PallowUnsignedReleaseCheck=true` solo para probar |
| `INSTALL_FAILED_UPDATE_INCOMPATIBLE` al instalar el APK | El APK anterior en el teléfono estaba firmado con otro keystore (ej. Debug vs. Release) | Desinstala la versión previa (`adb uninstall com.nexttools.app`) e instala el nuevo APK firmado |
| `OutOfMemoryError` del daemon de Gradle en PC con poca RAM | Varios workers en paralelo consumiendo > 4 GB | Ejecuta Gradle añadiendo `--max-workers=1 --no-daemon` |

---

## 7. Política de Commits (En Español)

Si subes los cambios verificados a tu repositorio Git, utiliza exclusivamente prefijos en español:

```bash
git add -A
git commit -m "seguridad: remediar auditoría forense, pentesting, escáner DEX y exportación privada"
git commit -m "documentación: agregar guía exhaustiva de verificación, compilación y QA del APK"
```
