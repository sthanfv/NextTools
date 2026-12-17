# Informe Forense de Auditoría y Plan Quirúrgico de Lanzamiento — NextTools (v2.4.1)

**Fecha de auditoría:** 2026-12-17  
**Versión auditada:** `versionName = "2.4.1"` (`versionCode = 16`, `compileSdk = 36`, `targetSdk = 36`, `minSdk = 26`)  
**Alcance:** Repositorio Android Nativo (`app`, `baselineprofile`, `cpp/jni`, flavors `standard` y `power`, configuración Gradle, Detekt 2.0 y GitHub Actions CI).  
**Modalidad:** Auditoría estática **100 % solo lectura** sobre el código fuente actual.

---

## 1. Dictamen Ejecutivo de Lanzamiento

La revisión actual **NO está lista para salir a producción ni supera la compilación en CI** debido a **1 error de compilación Kotlin bloqueante** introducido tras refactorizar firmas en `SystemGovernanceRepository`, sumado a **2 incidencias altas** en runtime/privilegios y **3 regresiones medias** en privacidad, concurrencia y modo offline.

Al mismo tiempo, la gran mayoría de las correcciones de las dos auditorías anteriores (`B-01..B-05`, `S-01..S-02`, `M-01..M-02`, `M-04..M-06`, `F-01..F-02`, `F-06..F-09`) quedaron sólidamente implementadas. Cerrando las fases **P0 → P3** detalladas en este documento, el proyecto quedará en condiciones óptimas para compilar, firmar y distribuir tanto la edición **Standard (Google Play)** como la edición **Power (`-PenablePowerRoot=true`)**.

---

## 2. Matriz Forense Completa de Verificación (Checklist Previo)

### 2.1. Build, Manifest, Lint, Detekt y Swappy JNI

| ID | Hallazgo verificado | Estado | Evidencia exacta en el código fuente |
|---|---|---|---|
| **B-01 / H-11** | `windowSoftInputMode="adjustResize"` movido de `<application>` a `.MainActivity` | **`CORREGIDO`** | `app/src/main/AndroidManifest.xml:44-54` (`<application>` limpio) y `:59` (`android:windowSoftInputMode="adjustResize"` dentro de `<activity android:name=".MainActivity">`). |
| **B-02 / H-11** | Reglas Detekt `LargeClass` (≤ 450 líneas) y `MaxLineLength` (≤ 160 caracteres) | **`CORREGIDO`** *(sin margen en 1 VM)* | `NextToolsScreensTest.kt` reducido a **379 líneas**; `SystemGovernanceRepository.kt` en **357 líneas**; **0 líneas > 160 caracteres** en `app/src` (regla `config/detekt/detekt.yml:27, 136-144`); **0 wildcard imports** y **0 `printStackTrace`**. **Alerta:** `HardwareMaintenanceViewModel.kt` está en exactamente **450/450 líneas**. |
| **B-03 / H-11** | Inclusión de `src/power/kotlin` y `src/standard/kotlin` en `detekt.source` | **`CORREGIDO`** | `build.gradle.kts:19-27` incluye `"src/main/kotlin"`, `"src/power/kotlin"`, `"src/standard/kotlin"`, `"src/test/kotlin"` y `"src/androidTest/kotlin"`. |
| **B-04 / F-01** | Swappy JNI activo y `attachSurfaceFrameRatePacing` antes de montar `PreviewView`/`SurfaceView` | **`CORREGIDO`** *(1 fn JNI sin uso)* | `swappy_frame_pacer.cpp:20-40` expone `nativeGetSwappyVersion` y `nativeConfigureSwapInterval` (`gTargetSwapIntervalNs` atómico; líneas `7-11` documentan que CameraX gestiona su propio EGL swapchain). `SwappyFramePacingController.kt:40-68, 144, 223-292` usa `OnHierarchyChangeListener` + fallback `previewView.post` y `Surface.setFrameRate`. `QrBarcodeScannerTab.kt:305-307, 392` invoca `acquireForViewfinder` en `DisposableEffect`. *(Nota: `SwappyNativeBridge.swappyVersion()` en `:60-63` no tiene llamadas en Kotlin).* |
| **B-05** | Limpieza de dependencias Navigation 3 sin uso | **`CORREGIDO`** | `gradle/libs.versions.toml` y `app/build.gradle.kts` presentan **0** referencias a `navigation3` o `nav3`. |

### 2.2. Seguridad, Privilegios y Almacenamiento/Estado

| ID | Hallazgo verificado | Estado | Evidencia exacta en el código fuente |
|---|---|---|---|
| **S-01 / H-05** | Eliminación de ventana TOCTOU en `deleteSafeOrphan` y conteo real en `applyCpuGovernor` | **`CORREGIDO`** | `app/src/power/kotlin/com/nexttools/app/data/privilege/RootPowerBackend.kt:231-281, 334-341` (`buildAtomicDeleteScript` valida `-e/-L`, `! -L`, `readlink -f`, allowlist `/data/anr/*\|/data/local/tmp/*\|/data/media/0/Android/data/*`, `! -L "$CANON"` y `rm -rf -- "$CANON"` en un único `su -c`). `applyCpuGovernor` (`:295-302`) cuenta `written=$((written+1))` y exige `[ "$written" -gt 0 ]` *(el mensaje de éxito en `:301` no interpola `$written`)*. `executeGovernanceCommand` (`:325`) ejecuta solo tras `PrivilegeCommandPolicy.isAllowedCommand`. |
| **S-02 / H-06** | `ClipData` + `FLAG_GRANT_READ_URI_PERMISSION` en chooser y máscara segura de ID | **`CORREGIDO`** | `SystemNotificationHelper.kt:98-107` aplica `(alertKey.hashCode() and 0x0FFFFFFF).coerceAtLeast(2000)` evitando overflow al sumar `+ 10_000`. `buildChooserPendingIntent` (`:347-359`) configura `Intent.FLAG_GRANT_READ_URI_PERMISSION` y `clipData = ClipData.newRawUri("", fileUri)`. |
| **F-02 / H-01** | `runSuspendCatching`, caché SHA-256, exclusión de `res/` y firmas DEX | **`CORREGIDO`** *(límite estático 4 DEX / 16 MB)* | `AppSecurityScannerRepository.kt:79, 228-256` usa `runSuspendCatching`, relanza `ResourceProtectionException` (`:246, 255`) y no guarda en `auditCache` entradas con `apkSha256` vacío cuando existe `sourceDir` (`:79`). `ApkTrackerSignatureScanner.kt:120-127, 153-198` omite `res/` antes de `totalEntriesInspected++` y escanea hasta 4 `classes*.dex` / 16 MB (`:25-26`) con búferes streaming de 32 KB (`:65-82`). |
| **H-02** | Limpieza/TTL de portapapeles Wi-Fi y `recentResults` sin clave en claro | **`PARCIAL`** | `QrBarcodeScannerTab.kt:136-145` redacta `rawValue` y fuerza `wifiPassword = null` en `recentResults`. `QrScannerResultCards.kt:173-180, 282-310` marca `EXTRA_IS_SENSITIVE` (API 33+) y limpia a los 45 s. **Regresión:** `rememberCoroutineScope()` (`:60`) se cancela al salir de la tarjeta, abortando el borrado. |
| **H-03** | Exclusión de `sharedpref` en backups y redacción de sensibles (GPS, SSID, IP) | **`PARCIAL`** | `backup_rules.xml:7` y `data_extraction_rules.xml:8, 14` excluyen `<exclude domain="sharedpref" path="." />` + BD/WAL/SHM. `ExportPrivacyRedactor.kt:17-84` redacta coordenadas/IP/SSID al exportar (`_redactSensitiveOnExport = true` en `RecordsHistoryViewModel.kt:39`). **Brechas:** las escrituras locales en SQLite (`RecordsHistoryViewModel.kt:71`, `ToolsSensorsViewModel.kt:380`, `DiagnosticDatabase.kt:309, 320`) guardan datos sin redactar y falta patrón MAC/BSSID en `ExportPrivacyRedactor`. |
| **H-04** | Coherencia URI, anulación en `ALTO`, bloqueo USSD y Modo 100 % Offline | **`PARCIAL`** | `BarcodeSecurityAnalyzer.kt` anula `actionableUrl` en `ALTO` (`:152-160, 223, 261, 367`), decodifica `%` en `auditTelScheme`/`auditSmsScheme` (`:210, 250`) y audita URLs con `java.net.URI` (`:289-310`). **Brechas:** `"Mapas"` en `SensorsGpsTab.kt:138-158` omite `offlineModeEnabled`; `geo:`/`mailto:` (`BarcodeSecurityAnalyzer.kt:169-188`) no validan `URI`/controles; `QrScannerResultCards.kt:70, 82-119, 199-200` usa `Uri.parse` y mantiene rama muerta `showHighRiskDialog`. |

### 2.3. Fugas de Memoria, FD, Hardware y Concurrencia/Ciclo de Vida

| ID | Hallazgo verificado | Estado | Evidencia exacta en el código fuente |
|---|---|---|---|
| **M-01 / H-07** | Rotación YUV 180° segura con `reusableYBuffer` | **`CORREGIDO`** | `QrImageDecodeSupport.kt:72-84, 98-103` acota `total = minOf(data.size, width * height)` y recorta `expected = width * height` en `compactYPlane`. |
| **M-02 / F-06 / H-08** | Propiedad única de FD TUN, `join()` y `active = false` en `onDestroy()` | **`CORREGIDO`** | `LocalFirewallVpnService.kt:105-109, 173-175, 268-286` cierra únicamente vía `tunnelInterface?.close()`, espera `worker?.join(250L)` antes de recrear túnel y ejecuta `tearDownTunnel(null)` en `onDestroy()` actualizando `active = false`. |
| **M-03** | Apagado físico de linterna (incluida `FIJA`) al minimizar o fallar | **`PARCIAL`** | `NextToolsApplication.kt:51-62` y `AppContainer.kt:155-167` cubren crashes. **Fuga:** `ToolsSensorsViewModel.kt:397-402` en `onAppBackgrounded()` (`ON_STOP`) solo apaga `SOS` y `ESTROBO`, dejando **`FlashlightMode.FIJA` encendida físicamente al minimizar**. |
| **M-04** | Eliminación de `delay(120L)` en bucle `AudioRecord.read` | **`CORREGIDO`** | `AudioMeterRepository.kt:98-130` realiza lectura continua y regula emisiones con `SystemClock.elapsedRealtime() - lastEmitElapsedMs >= 120L` (`:117`). |
| **M-05** | Sincronización de `ShizukuPrivilegeBridge`, listeners y Binder bloqueante | **`CORREGIDO`** | `ShizukuPrivilegeBridge.kt:42-45, 60-108, 190-196, 302-348, 386-428` sincroniza con `bindMutex` + `connectionLock`, desregistra los 3 listeners y apaga `binderExecutor` en `dispose()`, y ejecuta Binder con `awaitBinderFuture`. |
| **M-06** | `AudioTrack.write` movido de `Default` a `Dispatchers.IO` | **`CORREGIDO`** | `HardwareActuatorController.kt:97, 144, 200-226` corre en `Dispatchers.IO` y confina `release()` al bloque `finally` del hilo propietario. |
| **F-03 / F-04 / H-09** | Guardas SAF, `ON_STOP` sin abortar SAF y colisiones en `TaskLane` | **`PARCIAL`** | Corregido: `isDeleting = true` síncrono y `onAppBackgrounded() = Unit` en `StorageAndSecurityViewModel.kt:241-294, 358`; `replaceExisting = false` en `StorageAndSecurityViewModel`, `NetworkDiagnosticsViewModel`, `HardwareMaintenanceViewModel`, `PrivilegeAndPowerViewModel` y `RecordsHistoryViewModel.saveFullSystemSnapshotToDb` (`:62`, con `onTimeoutOrError` `:65-67`). **Regresión:** falta `replaceExisting = false` en `RecordsHistoryViewModel.kt:150, 219` (`REPORTS`) y `ToolsSensorsViewModel.kt:340` (`NETWORK`). |

### 2.4. Bugs Funcionales de Gobernanza, Red, Almacenamiento y Telemetría

| ID | Hallazgo verificado | Estado | Evidencia exacta en el código fuente |
|---|---|---|---|
| **F-05 / H-10** | `MATCH_DISABLED_COMPONENTS`, delegación Root y botón `"Ajustes"` vs `force-stop` | **`PENDIENTE`** | `SystemGovernanceRepository.kt:75, 113, 181, 204` incorporó `MATCH_DISABLED_COMPONENTS` y retiró `hasRoot` de dos métodos, **rompiendo la compilación en `HardwareMaintenanceViewModel.kt:374-378, 396`**. Además, `HardwareScreen.kt:281` / `HardwareMaintenanceCards.kt:209-252` siguen mostrando `"Ajustes"` bajo Root sin Shizuku mientras ejecutan `am force-stop`. |
| **F-07** | Carpetas vacías `depth >= 0`, duplicados, `storageUuid` y PDF multipágina | **`CORREGIDO`** | `StorageCleanerRepository.kt:159`, `DuplicateFileFinder.kt:127, 160-163, 219-221`, `AppStorageStatsRepository.kt:93-95`, `PdfReportGenerator.kt:68-99`. |
| **F-08** | mDNS/SSDP, descompresión DNS y espectro Wi-Fi 6 GHz | **`CORREGIDO`** | `LanDeviceDiscoveryEngine.kt:221, 252`, `LanVendorAndProtocolParser.kt:108-168`, `WifiSpectrumAnalyzer.kt:197-199`, `NetworkRepository.kt:417`. |
| **F-09** | Telemetría hardware, batería y sensores | **`CORREGIDO`** | `HardwareRepository.kt:139-146, 277-283`, `BatteryTelemetryMath.kt:24-60`, `DeepBatteryDiagnosticsEngine.kt`, `PowerConsumptionMonitorEngine.kt`, `SensorsRepository.kt`. |

---

## 3. Plan Quirúrgico de Remediación (Qué hacer paso a paso)

### Fase P0 — Bloqueantes de compilación y umbral Detekt

#### P0-1. Corregir desajuste de firma entre `HardwareMaintenanceViewModel` y `SystemGovernanceRepository`
- **Archivos afectados:**
  - `app/src/main/kotlin/com/nexttools/app/ui/viewmodel/HardwareMaintenanceViewModel.kt:374-378, 396`
  - `app/src/main/kotlin/com/nexttools/app/data/governance/SystemGovernanceRepository.kt:134, 154, 181, 204, 248`
- **Causa raíz:** `SystemGovernanceRepository.restorePackageWithShizuku(packageName: String)` (`:181`) y `setAppBackgroundRestriction(packageName: String, restrict: Boolean)` (`:204`) ya consultan `isRootBackendReady()` internamente, pero `HardwareMaintenanceViewModel` todavía les pasa `hasRoot`.
- **Cambio requerido:**
  1. En `HardwareMaintenanceViewModel.kt:374-378`, eliminar `hasRoot = _governanceState.value.hasRootAccess`:
     ```kotlin
     val (_, msg) =
       container.governanceRepository.setAppBackgroundRestriction(
         packageName = packageName,
         restrict = true,
       )
     ```
  2. En `HardwareMaintenanceViewModel.kt:396`, eliminar el segundo argumento:
     ```kotlin
     val (ok, msg) = container.governanceRepository.restorePackageWithShizuku(packageName)
     ```
  3. *(Recomendado para consistencia total)*: retirar también el parámetro redundante `hasRoot: Boolean` de `stopAppAction`, `freezeAppWithRoot` y `runSafeSystemOptimization` en `SystemGovernanceRepository.kt:134, 154, 248` para que los 5 métodos de gobernanza usen exclusivamente `isRootBackendReady()` como fuente única de verdad.

#### P0-2. Reducir `HardwareMaintenanceViewModel.kt` por debajo del límite `LargeClass` (450 líneas)
- **Evidencia:** `config/detekt/detekt.yml:27` fija `allowedLines: 450`. Actualmente `HardwareMaintenanceViewModel.kt` mide exactamente **450 líneas**.
- **Cambio requerido:** Extraer al menos 25–35 líneas de lógica auxiliar pura (p. ej. construcción del resumen/guardado en `saveHardwareChecklistToDb` `:420-432`, `appendBounded` `:448-449` y/o formato de notificaciones de `hardwareState.onEach` `:101-121`) hacia un helper en `domain/` o `data/` para dejar el ViewModel en **≤ 415 líneas** y evitar que cualquier parche futuro rompa Detekt.

---

### Fase P1 — Incidencias altas de seguridad operativa y fugas de hardware

#### P1-1. Sincronizar estado Root en tiempo real y corregir `"Ajustes"` vs `am force-stop`
- **Traza forense completa:**
  1. `HardwareMaintenanceViewModel.init` (`:126`) llama `refreshCapabilitiesAndGovernance()` (`:137`) una sola vez al iniciar. En ese instante `rootPowerBackend?.status?.value?.rootGranted` es `false` hasta que `PrivilegeAndPowerViewModel` ejecute `refreshRootStatus()`. Posteriormente, aunque el usuario verifique Root en `Salud`, `_governanceState.value.hasRootAccess` nunca se actualiza en `HardwareMaintenanceViewModel`.
  2. `HardwareScreen.kt:281` y `NavigationTabPages.kt:215` calculan `shizukuReady = privilegeState.shizukuBinderAlive && privilegeState.shizukuPermissionGranted`, ignorando `governance.hasRootAccess` / `privilegeState.rootGranted`.
  3. En `HardwareMaintenanceCards.kt:125, 208-252`, cuando Root está activo sin Shizuku (`shizukuReady == false`), la tarjeta muestra **`"Ajustes"`** (`:213`), oculta **`"Limitar fondo"`** (`:229`) y **`"Reactivar"`** (`:240, 247`), pero al pulsar `"Ajustes"` dispara `onStopAppClick` → `stopAppAction`, ejecutando **`am force-stop` por Root sin consentimiento**.
- **Cambio requerido:**
  1. En `HardwareMaintenanceViewModel.kt`: observar `container.rootPowerBackend.status` y `container.shizukuPrivilegeBridge.state` (o exponer y re-ejecutar actualización de `_governanceState` en `onResumeRefreshApps` desde `NavigationTabPages.kt:125-128`) para mantener `activeTier` y `hasRootAccess` sincronizados.
  2. En `HardwareScreen.kt:281`, `HardwareMaintenanceTab.kt:55`, `HardwareMaintenanceCards.kt:125`, `BatteryPowerMonitorScreen.kt:66` y `NavigationTabPages.kt:215`: propagar un booleano explícito `privilegedReady = (privilegeState.shizukuBinderAlive && privilegeState.shizukuPermissionGranted) || governance.hasRootAccess` (o `privilegeState.rootGranted`).
  3. En `HardwareMaintenanceCards.kt:208-252`: usar `privilegedReady` para habilitar etiquetas y botones reales (`"Cerrar app"`, `"Acelerar juego"`, `"Limitar fondo"`, `"Pausar app"`, `"Reactivar"`). Y cuando `privilegedReady == false`, asegurarse de que el botón etiquetado **`"Ajustes"`** invoque explícitamente `onOpenAppDetailsClick` (`openAppDetailsSettings`) y nunca `requestStopApp`.

#### P1-2. Apagar físicamente `FlashlightMode.FIJA` en `ON_STOP`
- **Archivo:** `app/src/main/kotlin/com/nexttools/app/ui/viewmodel/ToolsSensorsViewModel.kt:397-402` (disparado desde `Navigation.kt:164`).
- **Cambio requerido:** Reemplazar la condición `if (_flashlightMode.value == FlashlightMode.SOS || _flashlightMode.value == FlashlightMode.ESTROBO)` por `if (_flashlightMode.value != FlashlightMode.APAGADA)` para garantizar el apagado inmediato del LED trasero también en modo `FIJA` al minimizar o bloquear la pantalla.

---

### Fase P2 — Regresiones de privacidad, carriles de concurrencia y modo offline

#### P2-1. Desacoplar el TTL del portapapeles Wi-Fi (45 s) de la composición UI
- **Archivo:** `app/src/main/kotlin/com/nexttools/app/ui/components/QrScannerResultCards.kt:60, 173-180` y `app/src/main/kotlin/com/nexttools/app/core/di/AppContainer.kt`.
- **Cambio requerido:**
  - En `AppContainer.kt`, definir un scope ligado al contenedor (`private val clipboardScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)`) y un método `scheduleSensitiveClipboardClear(secretText: String, ttlMs: Long = 45_000L)` que cancele únicamente el `Job?` anterior de limpieza y ejecute `delay(ttlMs)` + limpieza segura si el portapapeles sigue coincidiendo con `secretText`.
  - En `QrScannerResultCards.kt`, eliminar `val clipboardScope = rememberCoroutineScope()` (`:60`) y delegar al método de `AppContainer` (obtenido vía `(context.applicationContext as? NextToolsApplication)?.container`).

#### P2-2. Evitar cancelación mutua en `TaskLane.REPORTS` y `TaskLane.NETWORK`
- **Archivos:**
  - `app/src/main/kotlin/com/nexttools/app/ui/viewmodel/RecordsHistoryViewModel.kt:150` (`exportRecordsToStorageUri`) y `:219` (`exportPdfReportToStorageUri`).
  - `app/src/main/kotlin/com/nexttools/app/ui/viewmodel/ToolsSensorsViewModel.kt:340` (`fetchWeatherForCurrentGps`).
- **Cambio requerido:** Agregar explícitamente `replaceExisting = false` en las tres invocaciones a `container.taskOrchestrator.launchTracked(...)`, igual que ya hacen `saveFullSystemSnapshotToDb` (`RecordsHistoryViewModel.kt:62`) y `NetworkDiagnosticsViewModel` (`:122, 175, 222, 321, 348, 378`).

#### P2-3. Bloquear `"Mapas"` en Modo Offline y endurecer esquemas `geo:` / `mailto:` en QR
- **Archivos:**
  - `app/src/main/kotlin/com/nexttools/app/ui/screens/SensorsGpsTab.kt:138-158`
  - `app/src/main/kotlin/com/nexttools/app/data/scanner/BarcodeSecurityAnalyzer.kt:169-188`
  - `app/src/main/kotlin/com/nexttools/app/ui/components/QrScannerResultCards.kt:70, 82-119, 194-204`
- **Cambio requerido:**
  1. En `SensorsGpsTab.kt:138-158`: agregar `enabled = !offlineModeEnabled` al botón `"Mapas"` (y avisar si el modo offline está activo, replicando el comportamiento de `"Clima"` en `:82`).
  2. En `BarcodeSecurityAnalyzer.kt:169-188`: validar `geo:` y `mailto:` contra caracteres de control (`it.code < 0x20 || it.code == 0x7F`), saltos de línea y parseo válido con `java.net.URI`, devolviendo `SecurityRiskLevel.ALTO` con `actionableUrl = null` cuando estén malformados.
  3. En `QrScannerResultCards.kt`: retirar el diálogo muerto `showHighRiskDialog` (`:58, 82-119, 199-200`) y comprobar `runCatching { java.net.URI(targetUrl) }` antes de abrir `android.net.Uri.parse(targetUrl)` (`:70`).

---

### Fase P3 — Pulido de privacidad, higiene y pipeline de CI

1. **Redactor MAC/BSSID (`ExportPrivacyRedactor.kt:17-22, 70-75`):** añadir regex para direcciones MAC/BSSID (`(?:[0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}`) en `redactSummaryText` y valorar consistencia de parámetro `redactSensitiveData` en `DiagnosticDatabase.buildNetworkDiagnosticJson` (`:299`).
2. **Higiene menor:**
   - Eliminar o exponer `SwappyNativeBridge.swappyVersion()` (`SwappyFramePacingController.kt:60-63`).
   - Devolver el conteo real `$written` en `RootPowerBackend.applyCpuGovernor` (`:297-301`, flavor `power`).
3. **Cobertura real del flavor `power` en CI (`.github/workflows/android-ci.yml`):**
   - Actualmente `verifyPerformanceAndQuality` compila solo el flavor `standard` (`enablePowerRoot=false`), dejando `src/power/kotlin` sin compilar en CI (solo analizado por Detekt). Añadir al workflow:
     `./gradlew :app:compileDebugKotlin :app:testDebugUnitTest -PenablePowerRoot=true --no-daemon`.
4. **Secretos y toolchain nativo de Release (`app/build.gradle.kts` & `.github/workflows/android-ci.yml`):**
   - Verificar en GitHub Secrets (`NEXTTOOLS_KEYSTORE_BASE64`, `NEXTTOOLS_KEYSTORE_PASSWORD`, `NEXTTOOLS_KEY_ALIAS`, `NEXTTOOLS_KEY_PASSWORD`) o `keystore.properties` local para evitar generar solo `app-release-unsigned.apk`.
   - Confirmar **NDK y CMake ≥ 3.22.1** en la máquina/runner de release para compilar con `-PrequireSwappyNative=true` (verificando inclusión de `libnexttools_swappy.so`, `assets/dexopt/baseline.prof*`, ausencia de `DebugProbesKt.bin` y tamaño final **≤ 3.5 MB** según `verifyBaselineProfilePackaging` en `app/build.gradle.kts:289-324`).

---

## 4. Protocolo Final de Validación Pre-Release

### 4.1. Comandos Gradle obligatorios tras aplicar P0–P3
```bash
# 1. Suite completa Standard (Detekt multi-source, unit tests, compile androidTest & benchmark, Lint Debug/Vital, Baseline Profile)
./gradlew verifyPerformanceAndQuality --no-daemon

# 2. Compilación y pruebas unitarias del flavor Power (Root Nivel 3)
./gradlew :app:compileDebugKotlin :app:testDebugUnitTest -PenablePowerRoot=true --no-daemon

# 3. Empaquetado Release R8 + validación Swappy JNI + Baseline Profile + presupuesto <= 3.5 MB
./gradlew assembleRelease verifyBaselineProfilePackaging -PrequireSwappyNative=true --no-daemon

# 4. Paquete Play Store AAB firmado (requiere keystore.properties o NEXTTOOLS_KEYSTORE_PATH)
./gradlew bundleRelease verifyBaselineProfilePackaging -PrequireSwappyNative=true --no-daemon
```

### 4.2. Criterios de aceptación en dispositivo físico (QA Manual)
1. **Edición Power con Root (sin Shizuku):** comprobar que tras `"Comprobar control total"`, la lista de apps refleja los botones reales (`"Cerrar app"`, `"Limitar fondo"`, `"Pausar app"`, `"Reactivar"`) y que ningún botón etiquetado `"Ajustes"` ejecuta `am force-stop`.
2. **Linterna `FIJA` + `ON_STOP`:** activar linterna fija y pulsar Home / bloquear pantalla → confirmar apagado físico inmediato del LED.
3. **Portapapeles Wi-Fi TTL:** copiar clave Wi-Fi en Escáner QR, cambiar inmediatamente de pestaña y verificar borrado automático a los 45 s.
4. **Modo 100 % Offline:** verificar bloqueo efectivo de `"Mapas"` (GPS), `"Clima"`, `"Verificar en línea"` (Escudo) y `"Abrir"` (QR).
5. **Concurrencia en `TaskLane` y SAF:** exportar PDF mientras se guarda snapshot (`REPORTS`), pedir clima mientras escanea LAN (`NETWORK`) y minimizar durante borrado SAF masivo → cero cancelaciones cruzadas y notificación final correcta.
6. **Cortafuegos VPN y Audio:** iniciar/detener/revocar `LocalFirewallVpnService` y probar sonómetro + altavoz 165 Hz sin fugas de FD ni overruns.
