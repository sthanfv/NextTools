# Informe Técnico de Auditoría Forense — NextTools (Android Nativo)

- **Repositorio analizado:** `sthanfv/NextTools`
- **Versión del proyecto:** `2.4.1` (`versionCode = 16`, `compileSdk = 36`, `targetSdk = 36`, `minSdk = 26`)
- **Fecha del informe:** 16 de diciembre de 2026
- **Modalidad de auditoría:** Análisis estático y forense de código fuente en modo **estrictamente solo lectura** (Kotlin, C++/JNI, XML, Gradle, ProGuard y reglas Detekt)

---

## 1. Resumen Ejecutivo

El proyecto **NextTools** cuenta con una arquitectura modular sólida (separación por dominios, aislamiento en tiempo de compilación entre variante estándar y `-PenablePowerRoot=true`, listas blancas de comandos Shizuku/Root en `PrivilegeCommandPolicy` y `PowerRootGuard`, y uso de `TaskOrchestrator`).

Sin embargo, la auditoría detectó **21 hallazgos verificados** que impiden aprobar actualmente la pipeline de calidad (`verifyPerformanceAndQuality`), introducen **crashes reproducibles en tiempo de ejecución**, **fugas de descriptores y hardware físico**, **condiciones de carrera en operaciones privilegiadas**, y **fallos funcionales silenciosos** en módulos clave (escáner QR, cortafuegos VPN, auditoría de APKs, almacenamiento SAF, descubrimiento LAN y gobernanza).

### Matriz Resumen por Severidad

| Severidad | Cantidad | Impacto Principal |
|---|---:|---|
| **Crítica** | 4 | Fallo de pipeline CI (`Detekt`), crash en rotación YUV 180°, doble cierre de FD en VPN y condición TOCTOU en borrado `root`. |
| **Alta** | 7 | Fuga de linterna física, overrun continuo de micrófono, listeners/race en Shizuku, cancelación silenciada con envenenamiento de caché en escáner APK, `windowSoftInputMode` ignorado por Android, y permisos faltantes en notificación SAF. |
| **Media** | 8 | Colisiones entre tareas de `TaskLane`, notificaciones en segundo plano inalcanzables, inconsistencias en gobernanza/botón Ajustes, pérdida de carpetas vacías de nivel 1, mDNS/SSDP defectuosos, desincronización de estado VPN en `onDestroy` y bloqueo de `Dispatchers.Default` en audio. |
| **Baja** | 2 | Dependencias declaradas sin uso en `libs.versions.toml` y PDF técnico fijo sin paginación ni ajuste de ancho. |

---

## 2. Errores de Build, Gradle, Manifest, Lint y Detekt

### [B-01] `android:windowSoftInputMode="adjustResize"` ubicado en el elemento incorrecto del Manifest (Lint `WrongManifestParent`)
- **Severidad:** Alta
- **Ubicación:** `app/src/main/AndroidManifest.xml` — línea `55` (dentro de `<application>`, líneas `44–55`, en lugar de `<activity android:name=".MainActivity">`, líneas `56–68`).
- **Descripción:** Android solo reconoce `windowSoftInputMode` a nivel de `<activity>`. Al declararlo en `<application>`, el sistema lo ignora en tiempo de ejecución y Lint genera error/advertencia en `lintDebug` y `lintVitalRelease`.
- **Acción recomendada:** Mover `android:windowSoftInputMode="adjustResize"` al nodo `<activity android:name=".MainActivity">`.

### [B-02] Fallo garantizado de `:app:detekt` en la tarea `verifyPerformanceAndQuality`
- **Severidad:** Crítica (bloquea CI)
- **Ubicaciones:**
  1. `app/src/androidTest/kotlin/com/nexttools/app/NextToolsScreensTest.kt` — líneas `1–543` (**543 líneas**). `build.gradle.kts` (línea `23`) incluye `"src/androidTest/kotlin"` en `detekt.source`, y `config/detekt/detekt.yml` (líneas `25–27`) establece `LargeClass: allowedLines: 450`.
  2. `app/src/main/kotlin/com/nexttools/app/data/governance/SystemGovernanceRepository.kt` — línea `209` (**195 caracteres**). Viola `MaxLineLength: maxLineLength: 160` (`config/detekt/detekt.yml`, líneas `136–144`), al tratarse de un literal `String` normal.
- **Acción recomendada:** Dividir `NextToolsScreensTest.kt` en dos clases de prueba instrumentada (`<= 450` líneas cada una) y partir la cadena de la línea `209` de `SystemGovernanceRepository.kt`.

### [B-03] Código fuente `power` y `standard` excluido del análisis estático Detekt
- **Severidad:** Media
- **Ubicación:** `build.gradle.kts` — líneas `19–25`.
- **Descripción:** `detekt.source` solo contempla `src/main/kotlin`, `src/test/kotlin` y `src/androidTest/kotlin`, dejando fuera `src/power/kotlin` (`RootPowerBackend.kt`) y `src/standard/kotlin`. El código con mayores privilegios (`uid 0`) escapa a las reglas de calidad y seguridad de Detekt.
- **Acción recomendada:** Incorporar `src/power/kotlin` y `src/standard/kotlin` en la configuración de `detekt.source`.

### [B-04] Integración JNI de Swappy incompleta y método nativo sin uso
- **Severidad:** Media
- **Ubicaciones:**
  - `app/src/main/cpp/swappy_frame_pacer.cpp` — líneas `4, 8, 27–46`
  - `app/src/main/kotlin/com/nexttools/app/data/scanner/SwappyFramePacingController.kt` — línea `68`
  - `app/build.gradle.kts` — líneas `120, 219`
- **Descripción:** Aunque se enlaza `androidx.games:games-frame-pacing:2.1.3` mediante Prefab, el código C++ no inicializa ni ejecuta el motor de pacing de superficie (`SwappyGL_*`); únicamente lee `SWAPPY_PACKED_VERSION` y almacena un entero en `std::atomic<int64_t> gTargetSwapIntervalNs`. Además, `nativeGetConfiguredSwapInterval()` (`SwappyFramePacingController.kt:68`) es código muerto sin llamadores.
- **Acción recomendada:** Eliminar la sobrecarga JNI si el pacing se gestiona vía `Surface.setFrameRate` + `Choreographer` en Kotlin, o implementar el ciclo de vida nativo real si se requiere Swappy C++.

### [B-05] Dependencias declaradas sin uso en el catálogo de versiones
- **Severidad:** Baja
- **Ubicación:** `gradle/libs.versions.toml` — líneas `19–20, 49–51`.
- **Descripción:** `androidx-navigation3-runtime`, `androidx-navigation3-ui` y `androidx-lifecycle-viewmodel-navigation3` no se referencian en `app/build.gradle.kts` ni en `baselineprofile/build.gradle.kts`.
- **Acción recomendada:** Limpiar las entradas obsoletas del catálogo TOML.

---

## 3. Fugas de Memoria, Descriptores (FD), Hilos y Recursos de Hardware

### [M-01] Crash reproducible (`ArrayIndexOutOfBoundsException`) al rotar frames YUV 180° en el escáner QR
- **Severidad:** Crítica
- **Ubicaciones:**
  - `app/src/main/kotlin/com/nexttools/app/ui/screens/QrBarcodeScannerTab.kt` — líneas `336, 347–359`
  - `app/src/main/kotlin/com/nexttools/app/data/scanner/QrImageDecodeSupport.kt` — líneas `72–73, 95–99`
- **Causa raíz:**
  1. `reusableYBuffer` únicamente se reasigna si `reusableYBuffer.size < requiredBytes` (`QrBarcodeScannerTab.kt:348`), conservando un tamaño superior si antes se procesó un fotograma con mayor `rowStride` o resolución.
  2. `compactYPlane` (`QrImageDecodeSupport.kt:73`) retorna `yBytes` directamente cuando `rowStride == width && yBytes.size >= width * height` (acepta mayor longitud sin recortar).
  3. `rotateYPlane` para `180` grados (`QrImageDecodeSupport.kt:95–99`) instancia `out = ByteArray(width * height)` e itera `for (idx in data.indices) out[data.size - 1 - idx] = data[idx]`. Si `data.size > width * height`, la primera escritura (`idx = 0`) accede a `out[data.size - 1]` fuera de rango y cierra la app.
- **Acción recomendada:** Exigir tamaño exacto `width * height` (copiar `0 until width * height` o usar `yBytes.size == width * height` en `compactYPlane`) y acotar el bucle de rotación 180° a `0 until (width * height)`.

### [M-02] Doble cierre de File Descriptor (`fd`) e hilo drenador sin `join()` en el Cortafuegos VPN
- **Severidad:** Crítica
- **Ubicación:** `app/src/main/kotlin/com/nexttools/app/service/LocalFirewallVpnService.kt` — líneas `136–162, 241–247`.
- **Causa raíz:**
  - `startSinkholeDrainLoop` (línea `143`) abre `FileInputStream(pfd.fileDescriptor).use { ... }`, el cual cierra el descriptor nativo al salir de `.use`, mientras `closeTunnelAndDrainOnly()` (línea `243`) invoca también `tunnelInterface?.close()`. En Android, cerrar ambos cierra dos veces el **mismo** `fd` subyacente (riesgo de cerrar un `fd` recién reasignado a otro hilo y disparo de `StrictMode.detectLeakedClosableObjects`).
  - `closeTunnelAndDrainOnly()` (línea `245`) interrumpe `drainThread` sin esperar con `join(timeout)`, pudiendo solapar brevemente dos hilos `NextTools-FirewallSinkhole` al cambiar reglas con el túnel activo.
- **Acción recomendada:** Envolver únicamente `pfd.close()` como dueño del descriptor (leyendo con `ParcelFileDescriptor.AutoCloseInputStream` o sin cerrar dos veces el mismo `fd`) y hacer `worker.join(250L)` tras cerrar el descriptor.

### [M-03] Fuga de hardware: la linterna en modo `FIJA` queda encendida en segundo plano y tras crashes
- **Severidad:** Alta
- **Ubicaciones:**
  - `app/src/main/kotlin/com/nexttools/app/ui/viewmodel/ToolsSensorsViewModel.kt` — líneas `359–375`
  - `app/src/main/kotlin/com/nexttools/app/core/di/AppContainer.kt` — líneas `152–156`
  - `app/src/main/kotlin/com/nexttools/app/NextToolsApplication.kt` — líneas `51–62`
- **Causa raíz:** `onAppBackgrounded()` (`ToolsSensorsViewModel.kt:369`) solo apaga el flash si está en `SOS` o `ESTROBO`, dejando encendido el LED trasero físico al minimizar en `FlashlightMode.FIJA`. Asimismo, `AppContainer.releaseActiveHardwareResources()` (invocado también por `UncaughtExceptionHandler` en `NextToolsApplication.kt:56`) detiene audio y Wi-Fi Lock, pero nunca llama a `actuatorController.setFlashlightState(false)`.
- **Acción recomendada:** Apagar el flash en `releaseActiveHardwareResources()` (o decidir explícitamente si `FIJA` debe persistir en background, pero garantizar su apagado ante cierre/crash) y sincronizar `_flashlightMode`.

### [M-04] Desbordamiento continuo del buffer de micrófono (`AudioRecord` overrun) en el Sonómetro
- **Severidad:** Alta
- **Ubicación:** `app/src/main/kotlin/com/nexttools/app/data/sensors/AudioMeterRepository.kt` — líneas `49, 91, 98, 113`.
- **Causa raíz:** A `16_000` Hz, `pcmBuffer = ShortArray(1024)` representa `64 ms` de audio por lectura. Sin embargo, el bucle introduce `delay(120L)` (línea `113`) mientras `AudioRecord` continúa capturando. Se consumen `64 ms` cada `~184 ms`, saturando el buffer circular nativo y provocando lecturas atrasadas o pérdida continua de muestras.
- **Acción recomendada:** Eliminar el `delay(120L)` (permitir que `recorder.read(...)` regule el ritmo por hardware) y aplicar un limitador de emisión (`MIN_EMIT_INTERVAL_MS`) antes de llamar a `emit(...)`.

### [M-05] Fuga de listeners estáticos, condición de carrera en enlace y bloqueo Binder no cancelable en `ShizukuPrivilegeBridge`
- **Severidad:** Alta
- **Ubicación:** `app/src/main/kotlin/com/nexttools/app/core/privilege/ShizukuPrivilegeBridge.kt` — líneas `52–92, 279, 340–373`.
- **Causa raíz:**
  1. Los tres listeners registrados en `init` (`addBinderReceivedListenerSticky`, `addBinderDeadListener`, `addRequestPermissionResultListener`, líneas `87–89`) no se desregistran nunca.
  2. `serviceConnection` (líneas `54–67`) y `binderDeadListener` (líneas `72–77`) mutan `remoteService` y `pendingConnection` fuera de `bindMutex`, compitiendo con `getOrBindService()` / `invalidateAndUnbindLocked()` (líneas `340–373`).
  3. `withTimeout(REMOTE_CALL_TIMEOUT_MS) { service.executeCommand(args) }` (línea `279`) envuelve una llamada Binder AIDL bloqueante que ignora la cancelación cooperativa de corrutinas si el servicio remoto queda colgado en `transact()`.
- **Acción recomendada:** Proteger las transiciones de conexión con un objeto lock dedicado o actor, añadir método `dispose()` y mover la llamada AIDL bloqueante a un ejecutor cancelable/supervisado.

### [M-06] Bloqueo de hilos de `Dispatchers.Default` durante reproducción acústica de altavoz
- **Severidad:** Media
- **Ubicación:** `app/src/main/kotlin/com/nexttools/app/data/governance/HardwareActuatorController.kt` — líneas `96–141, 143–193`.
- **Causa raíz:** `runSpeakerWaterEjection` y `runStereoSpeakerTest` ejecutan `AudioTrack.write(...)` (operación I/O bloqueante de hasta ~6 s bajo `audioPlaybackMutex`) sobre `Dispatchers.Default` (pool de CPU compartido con cálculos y animaciones Compose).
- **Acción recomendada:** Cambiar ambos `withContext(Dispatchers.Default)` a `withContext(Dispatchers.IO)`.

---

## 4. Vulnerabilidades de Seguridad y Privilegios

### [S-01] Condición de carrera TOCTOU en borrado `root` (`deleteSafeOrphan`) y fallo de evaluación en CPU Governor
- **Severidad:** Crítica
- **Ubicación:** `app/src/power/kotlin/com/nexttools/app/data/privilege/RootPowerBackend.kt` — líneas `227–249, 277–280`.
- **Causa raíz:**
  1. `deleteSafeOrphan` lanza **cuatro** subprocesos `su -c` separados (`test ! -L` en `227`, `test -e` en `231`, `readlink -f` en `243` y `test ! -L && rm -rf` en `249`). Entre la comprobación y el `rm -rf` existe una ventana de carrera TOCTOU (crítica en `/data/local/tmp`, accesible por `shell`/ADB) donde sustituir la ruta tras la validación puede redirigir el borrado privilegiado.
  2. En `applyCpuGovernor` (línea `279`), el bucle `for f in /sys/...; do [ -w "$f" ] && printf '%s' '$governor' > "$f"; done` devuelve el código de salida únicamente del último núcleo iterado: si el último núcleo está offline o no es escribible, `applyCpuGovernor` reporta error aunque los demás núcleos sí se hayan actualizado.
- **Acción recomendada:** Ejecutar validación atómica y borrado en una única invocación `su -c` verificando que el nodo padre no es modificable/enlace simbólico y usando `rm -rf` sin seguir symlinks (`--one-file-system` / verificación de `stat`), y rastrear un contador explícito de escrituras exitosas en el bucle de CPU.

### [S-02] Intent de reporte exportado sin `ClipData` ni propagación garantizada de permisos URI y riesgo de colisión/overflow de `requestCode`
- **Severidad:** Alta
- **Ubicación:** `app/src/main/kotlin/com/nexttools/app/core/notification/SystemNotificationHelper.kt` — líneas `98, 105, 151, 252–281, 363–364`.
- **Causa raíz:**
  - `notifyExportedReport` envuelve `viewIntent` (`ACTION_VIEW`) y `shareIntent` (`ACTION_SEND`) dentro de `Intent.createChooser(target, chooserTitle)` (línea `364`) sin adjuntar `ClipData` ni añadir `FLAG_GRANT_READ_URI_PERMISSION` al chooser resultante. Al pulsar **"Abrir"**, la app receptora puede recibir `SecurityException` al leer el `Uri` de SAF.
  - En las líneas `98, 105, 151, 279–280`, sumar `+ 10_000` o `+ 20_000` sobre `(alertKey.hashCode() and 0x7FFFFFFF)` puede provocar desbordamiento de `Int` si el hash está próximo a `Int.MAX_VALUE`.
- **Acción recomendada:** Asignar `clipData = ClipData.newRawUri("", fileUri)` y `addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)` en el chooser/intent, y acotar el `notificationId` base (p. ej. `and 0x0FFFFFFF`).

---

## 5. Bugs Funcionales, de Concurrencia, Ciclo de Vida y Experiencia de Usuario

### [F-01] `SwappyFramePacingController.attachSurfaceFrameRatePacing` nunca encuentra el `SurfaceView`
- **Severidad:** Alta
- **Ubicaciones:**
  - `app/src/main/kotlin/com/nexttools/app/ui/screens/QrBarcodeScannerTab.kt` — líneas `300–305, 387`
  - `app/src/main/kotlin/com/nexttools/app/data/scanner/SwappyFramePacingController.kt` — líneas `212–253`
- **Causa raíz:** `acquireForViewfinder` se llama en `DisposableEffect` (`QrBarcodeScannerTab.kt:305`) antes de que `AndroidView` (`QrBarcodeScannerTab.kt:387`) infle el `PreviewView` y antes de que CameraX cree su `SurfaceView` hijo. `findSurfaceView(previewView)` (`SwappyFramePacingController.kt:214`) siempre devuelve `null`, anulando `Surface.setFrameRate` y el `SurfaceHolder.Callback`.
- **Acción recomendada:** Adjuntar el observer al `PreviewView` tras el `AndroidView` / `preview.surfaceProvider` o mediante `OnHierarchyChangeListener` / `post`.

### [F-02] Cancelación silenciada por `runCatching`, envenenamiento de caché y firmas de rastreadores inoperantes en el Auditor de Seguridad
- **Severidad:** Alta
- **Ubicación:** `app/src/main/kotlin/com/nexttools/app/data/security/AppSecurityScannerRepository.kt` — líneas `71–73, 196–214, 219–238, 285–318`.
- **Causa raíz:**
  1. `computeApkSha256Streaming` (líneas `196–214`) y `scanApkFilesForTrackersSafe` (líneas `219–238`) ejecutan `ensureActive()` y `cooperativeThrottleCheck(...)` **dentro** de `runCatching { ... }.getOrDefault(...)`. Esto atrapa `CancellationException` y `ResourceProtectionException`, devuelve SHA-256 vacío `""` y `emptyList()`, y en la línea `73` persiste ese resultado corrupto en `auditCache` durante 30 minutos.
  2. `totalInspected` (límite `2200`, líneas `228–232`) contabiliza también archivos de `res/` que luego se ignoran en la línea `316`, agotando el cupo en APKs medianos antes de revisar entradas posteriores.
  3. 12 de las 21 firmas de `TRACKER_APK_SIGNATURES` (líneas `287–307`, p. ej. `"com/appsflyer/"`, `"com/adjust/sdk/"`, `"com/facebook/appevents/"`, `"com/unity3d/ads/"`, `"com/google/firebase/crashlytics/"`) buscan prefijos de clases Java como entradas ZIP, cuando en APKs compilados dichas clases residen dentro de `classes*.dex`.
- **Acción recomendada:** Sustituir `runCatching` por `runSuspendCatching` (propagando `CancellationException` y `ResourceProtectionException`), no almacenar en caché auditorías sin SHA-256 o interrumpidas, descontar `res/` del cupo o filtrar por extensiones/rutas relevantes (`.properties`, `assets/`, `META-INF/`), y revisar firmas reales de artefactos SDK o lectura de cadenas DEX si se desea detectar SDKs compilados.

### [F-03] Notificaciones de escaneos largos imposibles de recibir y doble borrado concurrente en Almacenamiento
- **Severidad:** Media
- **Ubicaciones:**
  - `app/src/main/kotlin/com/nexttools/app/Navigation.kt` — líneas `160–166`
  - `app/src/main/kotlin/com/nexttools/app/ui/viewmodel/StorageAndSecurityViewModel.kt` — líneas `132–141, 209–215, 272–286, 345–353`
  - `app/src/main/kotlin/com/nexttools/app/ui/viewmodel/NetworkDiagnosticsViewModel.kt` — líneas `253–260, 408–415`
- **Causa raíz:**
  - `ON_STOP` cancela `TaskLane.STORAGE`, `TaskLane.SECURITY` y `TaskLane.NETWORK`. Dado que `notifyLongTaskResult` omite notificaciones si la app está en primer plano (`SKIP_FOREGROUND`, `SystemNotificationHelper.kt:195`), las notificaciones de resultados de escaneos largos nunca pueden mostrarse.
  - `StorageAndSecurityViewModel.onAppBackgrounded()` (línea `346`) cancela también eliminaciones SAF activas (`deleteStorageCandidate` / `cleanSafeJunkCategories`).
  - `cleanSafeJunkCategories` (`StorageAndSecurityViewModel.kt:272–286`) no comprueba `_storageCleanReport.value.isDeleting`, permitiendo encolar múltiples pulsaciones repetidas con la lista previa de candidatos.
- **Acción recomendada:** Separar carriles de análisis cancelables vs. eliminaciones SAF atómicas, verificar `isDeleting` al inicio de `cleanSafeJunkCategories`, y decidir explícitamente qué escaneos pueden concluir en background o retirar la lógica muerta de `notifyLongTaskResult` para escaneos cancelados en `ON_STOP`.

### [F-04] Colisiones entre operaciones que comparten `TaskLane` con `replaceExisting = true`
- **Severidad:** Media
- **Ubicaciones:**
  - `app/src/main/kotlin/com/nexttools/app/ui/viewmodel/NetworkDiagnosticsViewModel.kt` — líneas `118, 170, 216, 314, 341` (`queryPublicIp`, `runDiagnosticProbe` y `runLanScan` cancelan un `scanWifiSpectrum` o `inspectCellularCells` en curso).
  - `app/src/main/kotlin/com/nexttools/app/ui/viewmodel/HardwareMaintenanceViewModel.kt` — líneas `156, 202, 249, 272, 300, 324, 367, 383` y `NetworkDiagnosticsViewModel.kt` línea `372` (cualquier acción en `TaskLane.GOVERNANCE` cancela silenciosamente `refreshInstalledApps()` o `loadFirewallApps()`).
  - `app/src/main/kotlin/com/nexttools/app/ui/viewmodel/PrivilegeAndPowerViewModel.kt` — líneas `82, 128, 248` (`runDeepBatteryAudit`, `runPowerConsumptionAudit` y `runPowerRootAction` se cancelan entre sí en `TaskLane.PRIVILEGE`).
  - `app/src/main/kotlin/com/nexttools/app/ui/viewmodel/RecordsHistoryViewModel.kt` — línea `52` (`saveFullSystemSnapshotToDb` carece de callback `onTimeoutOrError`, ocultando errores al usuario).
- **Acción recomendada:** Configurar `replaceExisting = false` (o carriles diferenciados de lectura vs. acción) e incorporar `onTimeoutOrError` en `saveFullSystemSnapshotToDb`.

### [F-05] Bugs en Gobernanza de Aplicaciones: apps desactivadas invisibles, `hasRoot` ignorado y botón "Ajustes" que fuerza el cierre
- **Severidad:** Media
- **Ubicaciones:**
  - `app/src/main/kotlin/com/nexttools/app/data/governance/SystemGovernanceRepository.kt` — líneas `71–72, 115, 130, 190`
  - `app/src/main/kotlin/com/nexttools/app/ui/screens/HardwareMaintenanceCards.kt` — líneas `240, 247`
  - `app/src/main/kotlin/com/nexttools/app/ui/screens/HardwareSecurityTab.kt` — líneas `304–310`
  - `app/src/main/kotlin/com/nexttools/app/ui/viewmodel/HardwareMaintenanceViewModel.kt` — líneas `310–319`
- **Causa raíz:**
  1. `loadManageableApps()` (`SystemGovernanceRepository.kt:71–72`) usa `queryIntentActivities(..., 0)` sin `PackageManager.MATCH_DISABLED_COMPONENTS` y solo sobre actividades con `CATEGORY_LAUNCHER`: oculta servicios/bloatware sin ícono en el lanzador y hace desaparecer toda app desactivada tras `pm disable-user`, impidiendo usar el botón **"Reactivar"** de `HardwareMaintenanceCards.kt:240, 247`.
  2. `stopAppAction` (`115`), `freezeAppWithRoot` (`130`) y `runSafeSystemOptimization` (`190`) marcan `hasRoot` con `@Suppress("UNUSED_PARAMETER")` y no delegan en `rootPowerBackend`, fallando si el equipo tiene Root sin Shizuku.
  3. En `HardwareSecurityTab.kt:304–310`, el botón para apps de sistema dice **"Ajustes"**, pero llama a `onStopAppClick` (`requestStopApp`), que con Shizuku activo ejecuta `am force-stop` en lugar de abrir la pantalla de información de la app.
- **Acción recomendada:** Consultar `getInstalledApplications(PackageManager.MATCH_DISABLED_COMPONENTS)` (o combinar con launcher), delegar en `RootPowerBackend` cuando `hasRoot == true` sin Shizuku, y separar la acción de abrir detalles de app (`createAppDetailsIntent`) del botón `"Cerrar app"`.

### [F-06] Desincronización de estado activo del Cortafuegos VPN ante destrucción del servicio por Android
- **Severidad:** Media
- **Ubicaciones:**
  - `app/src/main/kotlin/com/nexttools/app/service/LocalFirewallVpnService.kt` — líneas `76–79, 233–239`
  - `app/src/main/kotlin/com/nexttools/app/data/network/LocalFirewallRepository.kt` — líneas `115–138, 174`
- **Causa raíz:** `LocalFirewallVpnService.onDestroy()` (línea `77`) invoca `tearDownTunnel(null)`. Dentro de `tearDownTunnel` (línea `236`), `updateRuntimeStatus(active = false, ...)` solo se ejecuta si `statusMessage != null`. Si Android destruye el servicio sin pasar por `onRevoke()` o `ACTION_STOP`, la UI sigue mostrando el cortafuegos como **activo** (`isActive = true`).
- **Acción recomendada:** En `tearDownTunnel`, actualizar siempre `active = false` aunque `statusMessage == null` (conservando o estableciendo un mensaje por defecto cuando corresponda).

### [F-07] Pérdida de carpetas vacías de primer nivel, exclusión de duplicados y UUID fijo en Almacenamiento
- **Severidad:** Media (y Baja en PDF)
- **Ubicaciones:**
  - `app/src/main/kotlin/com/nexttools/app/data/storage/StorageCleanerRepository.kt` — líneas `60, 159` (`depth >= 1` descarta todas las subcarpetas vacías directas de la carpeta autorizada, ya que entran con `depth = 0`).
  - `app/src/main/kotlin/com/nexttools/app/data/storage/DuplicateFileFinder.kt` — líneas `127, 165, 208, 210` (omite duplicados `< 1 KB` o `> 64 MB` y etiqueta todos los hallazgos como `ARCHIVO_GRANDE`).
  - `app/src/main/kotlin/com/nexttools/app/data/storage/AppStorageStatsRepository.kt` — líneas `89–93` (usa fijo `StorageManager.UUID_DEFAULT` en lugar del `storageUuid` de cada `ApplicationInfo`, fallando en almacenamiento adoptable/externo).
  - `app/src/main/kotlin/com/nexttools/app/data/storage/PdfReportGenerator.kt` — líneas `40–42, 212–218, 243–246` (1 página fija sin paginación ni wrap de texto, recortando cadenas largas fuera del borde derecho).

### [F-08] Fallos de protocolo en Red: mDNS reverso inoperante, SSDP cortado a 350 ms y Wi-Fi 6 GHz / UNII-4 incompleto
- **Severidad:** Media
- **Ubicaciones:**
  - `app/src/main/kotlin/com/nexttools/app/data/network/LanDeviceDiscoveryEngine.kt` — líneas `206–234` (`queryReverseMdnsPtr` envía QCLASS `1` sin bit unicast `QU = 0x8000` y busca `.local` literal sobre bytes wire-format DNS donde las etiquetas usan prefijos de longitud).
  - `app/src/main/kotlin/com/nexttools/app/data/network/LanDeviceDiscoveryEngine.kt` — líneas `255–265` (`discoverSsdpDevicesSafe` rompe el bucle `while` ante el primer timeout de `350 ms`, ignorando el `deadline` de `900 ms`).
  - `app/src/main/kotlin/com/nexttools/app/data/network/WifiSpectrumAnalyzer.kt` — líneas `192–210, 237–249` y `NetworkRepository.kt` — líneas `414–421` (`computeRecommendations` no recomienda canal para `6 GHz`; `frequencyToChannel` omite el canal 2 de 6 GHz en `5935 MHz` y la banda 5 GHz UNII-4 en `5845–5885 MHz`).

### [F-09] Condiciones de carrera e inconsistencias en Telemetría de Batería, Consumo, Sensores y UI
- **Severidad:** Media
- **Ubicaciones:**
  - `app/src/main/kotlin/com/nexttools/app/data/hardware/HardwareRepository.kt` — líneas `64–72, 208–222, 240–245` (acceso sin sincronización a `sessionBaseline*` y `cachedStorage*` ante llamadas concurrentes a `captureSnapshot()`).
  - `app/src/main/kotlin/com/nexttools/app/data/hardware/DeepBatteryDiagnosticsEngine.kt` — líneas `70–71` y `PowerConsumptionMonitorEngine.kt` — línea `166` (`ALARM_WAKEUP_REGEX` limitado a `u0a\d+` y con `[\s\S]{0,120}?` capaz de cruzar al bloque siguiente; `queryUsageStats(INTERVAL_DAILY, now - 24h, now)` agrega múltiples buckets diarios de hasta 48 h bajo etiqueta `"hoy"`).
  - `app/src/main/kotlin/com/nexttools/app/data/sensors/SensorsRepository.kt` — líneas `107–111` vs. `141–145` (discrepancia al reiniciar pico de vibración: `emitCurrentState` fija `peakVib = currentVib` mientras `onSensorChanged` fija `peakVib = 0f`).
  - `app/src/main/kotlin/com/nexttools/app/ui/navigation/NavigationTabPages.kt` — líneas `189, 198` (`pendingSettingsRefresh` usa `remember` en lugar de `rememberSaveable` y silencia errores con `onNotify = {}`).

---

## 6. Hoja de Ruta Recomendada para el Equipo

### Sprint 1 — Bloqueadores de Build, Crashes y Seguridad Crítica (Prioridad Inmediata)
1. **Corregir rotación YUV 180° (`[M-01]`)** en `QrImageDecodeSupport.kt` y `QrBarcodeScannerTab.kt`.
2. **Desbloquear CI y Lint (`[B-01]`, `[B-02]`)**: mover `windowSoftInputMode` a `<activity>`, dividir `NextToolsScreensTest.kt` (`<= 450` líneas) y ajustar línea `209` de `SystemGovernanceRepository.kt`.
3. **Corregir doble cierre de FD e hilo VPN (`[M-02]`, `[F-06]`)** en `LocalFirewallVpnService.kt`.
4. **Mitigar TOCTOU `root` y salida CPU Governor (`[S-01]`)** en `RootPowerBackend.kt`, e incluir `src/power/kotlin` en Detekt (`[B-03]`).

### Sprint 2 — Fugas de Hardware, Shizuku, Seguridad y Escáner APK
5. **Garantizar apagado de linterna (`[M-03]`)**, eliminar overrun de `AudioRecord` (`[M-04]`) y mover audio a `Dispatchers.IO` (`[M-06]`).
6. **Blindar `ShizukuPrivilegeBridge` (`[M-05]`)** (sincronización de estado de enlace y limpieza de listeners) y corregir permisos `ClipData` en chooser de reportes (`[S-02]`).
7. **Corregir `AppSecurityScannerRepository` (`[F-02]`)** (`runSuspendCatching`, evitar envenenar caché, filtro previo a `MAX_ZIP_ENTRIES_SCAN` y revisión de firmas).

### Sprint 3 — Concurrencia, Protocolos de Red, Almacenamiento y Pulido UI
8. **Ajustar `TaskOrchestrator` y ViewModels (`[F-03]`, `[F-04]`)** para evitar cancelaciones cruzadas entre tareas del mismo carril y pérdidas de acciones SAF.
9. **Corregir Gobernanza (`[F-05]`)**, `SwappyFramePacingController` (`[F-01]`, `[B-04]`), descubrimiento mDNS/SSDP y Wi-Fi 6 GHz (`[F-08]`).
10. **Resolver incidencias de Almacenamiento/PDF (`[F-07]`)** y telemetría/sensores/UI (`[F-09]`, `[B-05]`).
