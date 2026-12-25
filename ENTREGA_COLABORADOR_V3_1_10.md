# Guía de Entrega para Compilación y QA en PC — NextTools `v3.1.10` (Compilación `50`)

Este documento concentra **toda la información técnica, cambios aplicados, validaciones ya ejecutadas y pasos exactos de compilación, firma y pruebas en dispositivo real** para el colaborador que generará el APK/AAB final de **NextTools `v3.1.10` (`versionCode = 50`)** en su computador.

---

## 1. Resumen Ejecutivo de la Entrega

- **Aplicación:** NextTools (`com.nexttools.app`)
- **Versión:** `3.1.10` (`versionCode = 50`) — definida en `app/build.gradle.kts`
- **Tipo de actualización:** Parche de endurecimiento forense DevSecOps, criptografía vinculada a hardware/biometría, concurrencia QA y saneamiento total de Detekt (resolución de tipos), Android Lint y dependencias Android 17.
- **Estado actual del código fuente:**
  - `:app:detekt`, `:baselineprofile:detekt` y `:app:detektDebug` (con resolución de tipos): ✅ **0 hallazgos** (eliminado todo código muerto y malas prácticas).
  - `:app:lintDebug` y `:app:lintVitalRelease`: ✅ **0 errores y 0 advertencias en código Kotlin/Compose/XML** (solo 5 avisos informativos de versiones fijadas en `libs.versions.toml` / `gradle-wrapper.properties` para estabilidad Android 17).
  - `:app:compileDebugKotlin`, `:app:compileReleaseKotlin` y `:app:testDebugUnitTest`: ✅ **Aprobados con 0 advertencias de deprecación** (`285/285` pruebas unitarias aprobadas con `kotlinx-coroutines-test 1.11.0`, `Kotlin/Compose Compiler 2.3.20`, `AGP 9.1.1` y `Compose BOM 2026.12.00`).
  - Regla arquitectónica `≤ 450` líneas por archivo `.kt`: ✅ **100 % cumplida** (`ArchitectureStandardsTest`).
  - Documentación y notas de versión sincronizadas 100 % en español (`CHANGELOG.md`, `README.md`, `ARCHITECTURE.md`, `MEMORY.md`, `WhatsNewChangelogCatalog.kt`, `fastlane/metadata/android/es-ES/changelogs/50.txt`).

---

## 2. Detalle de las 7 Remediaciones Aplicadas en `v3.1.10`

1. **Bóveda de Mensajes solo en RAM y anti-carreras (`PrivateMessageVaultSection.kt`):**
   - Las llaves `masterKeyState` y `extraKeyState` usan `remember { TextFieldState() }` exclusivo en RAM (sin persistencia en `Bundle` / `savedInstanceState`).
   - Control de época `wipeEpoch: AtomicLong` y cancelación inmediata de `activeCryptoJob` al limpiar o salir a segundo plano (`ON_PAUSE` / `ON_STOP`), evitando que un descifrado tardío escriba texto en claro después de la limpieza.
   - `FLAG_SECURE` incluye también `inputText.isNotEmpty()` y `onDispose` solo limpia la bandera si este componente la activó.

2. **Cifrado Híbrido `NTKV2` vinculado a autenticación del teléfono + candados anti-carreras (`LocalPasswordVaultCrypto.kt`, `LocalPasswordVaultStore.kt`, `SavedPasswordsVaultSection.kt`, `SavedPasswordEntryCard.kt`):**
   - Sobre cifrado híbrido `NTKV2`: clave simétrica efímera `AES-256-GCM` envuelta con par `RSA-2048 OAEP` en `AndroidKeyStore` configurado con `setUserAuthenticationRequired(true)` y ventana autenticada de `30 s` (`AUTH_BIOMETRIC_STRONG or AUTH_DEVICE_CREDENTIAL` en API 30+ y `setUserAuthenticationValidityDurationSeconds(30)` en API 26–29).
   - **Migración transparente `v1 → v2`:** al desbloquear una bóveda creada en versiones anteriores (`v3.1.6`–`v3.1.9`), se descifra automáticamente con la clave heredada `v1`, se re-cifra atómicamente en `NTKV2` y se elimina la clave `v1` del almacén.
   - **Buzón cifrado asíncrono (`local_password_vault_inbox.enc`):** al copiar una clave nueva en el generador, se cifra con la clave pública RSA sin interrumpir al usuario con un diálogo biométrico ni sobrescribir el archivo principal; al abrir *Guardadas*, el buzón se drena, deduplica y sella atómicamente.
   - Nuevo estado `VaultReadResult.AuthRequired` ante `UserNotAuthenticatedException`, control `lockEpoch` + cancelación de `activeVaultJob` en `ON_PAUSE`/`onDispose`, extracción de `SavedPasswordEntryCard.kt` (`135` líneas) y candado `isMutating` que deshabilita renombrar/eliminar/vaciar durante mutaciones en curso.

3. **Validación estricta de URIs compartidas antes de `ContentResolver` (`IncomingShareIntentResolver.kt`, `MainActivity.kt`):**
   - `MainActivity.extractSafeSharePayloadIo` ejecuta `IncomingShareIntentResolver.isSafeShareUri(uri, packageName)` **antes** de consultar `contentResolver.getType(uri)` o leer `OpenableColumns.DISPLAY_NAME`, neutralizando el acceso prematuro a proveedores internos o rutas maliciosas.

4. **Defensa reforzada contra doble/triple codificación en QR `tel:` y `sms:` (`QrPayloadParsers.kt`, `BarcodeSecurityAnalyzer.kt`):**
   - Nuevos utilitarios `decodePercentIteratively(raw, maxRounds = 3)`, `hasControlChars(...)` e `isSafePhoneRecipient(...)`.
   - `auditTelScheme` y `auditSmsScheme` bloquean caracteres de control, códigos USSD camuflados con doble/triple codificación (`%2523`, `%252A`) y sintaxis telefónica inválida anulando `actionableUrl = null`.

5. **Privacidad de pantalla y control anti-doble toque en Escáner y Generador QR (`QrScannerResultCards.kt`, `QrGeneratorCard.kt`):**
   - `QrScannerResultCards`: activa `FLAG_SECURE` al revelar una contraseña Wi-Fi escaneada, la oculta automáticamente en `ON_PAUSE`/`ON_STOP` y bloquea copias repetidas en el botón *«Guardar copia»* (`savedCurrentPayload`).
   - `QrGeneratorCard`: todos los campos viven exclusivamente en RAM (`remember`), la contraseña Wi-Fi migra a `OutlinedSecureTextField` con `remember { TextFieldState() }` (cero deprecaciones), activa `FLAG_SECURE` + limpieza en `ON_STOP` si hay secreto Wi-Fi visible (sin interferir con el selector SAF) y congela la instantánea `pendingSaveBitmap` + bandera `isSavePickerOpen` al pulsar *«Guardar PNG»*.

6. **Redacción IPv6 RFC 5952, títulos de registro y reglas R8 precisas (`ExportPrivacyRedactor.kt`, `app/proguard-rules.pro`):**
   - `ExportPrivacyRedactor` cubre direcciones IPv6 comprimidas (`fe80::1a2b:3c4d`, `2001:db8::1`, `::1`), contraseñas Wi-Fi embebidas (`;P:...`) y también redacta `record.title` al exportar o compartir.
   - `app/proguard-rules.pro` incorpora `-keep` explícitos para `NextToolsFirewallTileService` y `NextToolsQuickCheckTileService`, y acota `ShizukuShellUserService` exclusivamente a su contrato AIDL (`<init>`, `destroy()`, `executeCommand(java.lang.String)`).

7. **Pruebas forenses automatizadas (`Patch3110ForensicSecurityAuditTest.kt`):**
   - 6 pruebas deterministas JVM que validan los 7 hallazgos, más sincronización de `Patch312SecurityQaAuditTest`, `Patch313RootAndClarityAuditTest`, `WhatsNewChangelogTest` y `Patch319BugfixAuditTest`.

8. **Auditoría Integral de Detekt, Android Lint y Catálogo `libs.versions.toml` (Android 17 + Compose Compiler):**
   - **Detekt 2.0 (sintaxis + `:app:detektDebug` con resolución de tipos):** reducidos **151 hallazgos a 0** corrigiendo los 23 casos reales de código muerto y malas prácticas (`applyCpuGovernorProfile` y `onSelectCpuProfile` retirados, `sealed interface` en resultados cerrados, `NoNameShadowing`, `HasPlatformType`, `UnusedVariable`, `UnusedImport`, `UselessCallOnNotNull`, `ObjectLiteralToLambda`, `UseCheckOrError`, `UseOrEmpty`) y documentando `InjectDispatcher: active: false` en `config/detekt/detekt.yml`.
   - **Android Lint y compilador Kotlin/Material 3:** reducidos **1 error + 33 advertencias** a **0 errores y 0 advertencias de código** (`LocalLocale.current.platformLocale`, 16 firmas Compose con `modifier` como primer parámetro opcional, `Slider(state=...)`, `rememberBottomSheetState`, limpieza `ObsoleteSdkInt`, `@SuppressLint("QueryPermissionsNeeded")` y atributos `tools:targetApi`/`tools:ignore` en XML).
   - **Dependencias Android 17 (`gradle/libs.versions.toml`):** actualizado `kotlinxCoroutinesTest` a `1.11.0`; todas las librerías AndroidX ya estaban al día para SDK 37 (`Compose BOM 2026.12.00`, `Core 1.20.0`, `Lifecycle 2.11.1`, `Activity 1.13.1`, `CameraX 1.7.0`, `Swappy 2.1.3`); se mantuvieron deliberadamente `AGP 9.1.1` (Gradle `9.3.1`), `Kotlin/Compose Compiler 2.3.20` (sin advertencias del return-value-checker de 2.5.0) y `Robolectric 4.14.1` (ejecución estable sin descargas lentas de `android-all`).

9. **Auto-desbloqueo biométrico/PIN en «Guardadas» + Coordinador `WindowSecureFlagCoordinator` (`PasswordAndVaultCard.kt`, `SavedPasswordsVaultSection.kt`, `VaultClipboardSupport.kt`, `PrivateMessageVaultSection.kt`, `QrGeneratorCard.kt`, `QrScannerResultCards.kt`, `QrCameraPreviewBox.kt`):**
   - Al tocar explícitamente *Guardadas*, la app lanza automáticamente huella/rostro/PIN una única vez tras verificar foco (`Lifecycle.State.RESUMED`, `delay(140 ms)`), sin bucles tras cancelar ni saltos al rotar/reanudar y manteniendo el botón manual *«Desbloquear con tu teléfono»*.
   - `WindowSecureFlagCoordinator` gestiona `FLAG_SECURE` y `setRecentsScreenshotEnabled(false)` (API 33+) por contador de referencias de tokens, evitando que el `onDispose` de una pestaña saliente apague la protección de otra pestaña sensible activa (nota: si el teléfono tiene Root/Magisk con un módulo *Disable Flag Secure* o ajuste de Custom ROM, el propio sistema anulará `FLAG_SECURE` a nivel global en todas las apps).

10. **Verificación cruzada forense del Gestor de arranque / Bootloader anti-camuflaje (`HardwareAttestationDerParser.kt`, `HardwareBootAttestationReader.kt`, `PowerRootGuard.kt`, `RootDeepTelemetryReader.kt`, `DeepTelemetryModels.kt`, `HardwarePrivilegedTelemetryCards.kt`, `DeepTelemetryAuditTest.kt`):**
    - Cruza 3 fuentes independientes: propiedades `getprop` (incluyendo `ro.debuggable`), parámetros reales de arranque del núcleo (`/proc/cmdline` y `/proc/bootconfig`) y atestación criptográfica hardware TEE/StrongBox (`AndroidKeyStore`, curva `EC secp256r1` sincronizada, ASN.1 DER OID `1.3.6.1.4.1.11129.2.1.17` → `teeEnforced [704] RootOfTrust` con verificación anti-replay del `attestationChallenge` en tiempo constante y validación dual `attestationSecurityLevel` + `keymasterSecurityLevel`).
    - Renombra la fila visible a **«Gestor de arranque / Bootloader»**, añade **«Verificación cruzada»**, detecta contradicciones `AVB Naranja` frente a `flash_locked=1` y advierte honestamente *«posible ocultación Root/ROM»* (más estado de disponibilidad TEE) cuando corre bajo Root (`uid=0`).

11. **Endurecimiento forense de bóveda cifrada, URIs entrantes, caché QR y desbloqueo heredado (`LocalPasswordVaultStore.kt`, `IncomingShareIntentResolver.kt`, `QrCodeGeneratorEngine.kt`, `SavedPasswordsVaultSection.kt`, `Patch3110ForensicSecurityAuditTest.kt`):**
    - Elimina la pérdida silenciosa de `local_password_vault_inbox.enc` ante errores de descifrado (`InboxReadOutcome.Corrupt` + preservación ante fallos parciales) y reporta `VaultReadResult.ReadError` cuando falla la escritura cifrada en disco durante consolidación, renombrado o eliminación.
    - Bloquea evasiones multicodificadas (`%255c`, `%25252e%25252e`, `%0d%0a`) en `IncomingShareIntentResolver.isSafeShareUri` mediante decodificación iterativa (hasta 3 rondas).
    - Purga automáticamente los PNG temporales de códigos QR (incluidos QR Wi-Fi) tras 10 minutos (`MAX_SHARE_FILE_AGE_MS`) y añade la guarda `isLegacyAuthPending` contra pantallas PIN apiladas en Android 8–10 (API 26–29).

12. **Indicador visual verificable del estado de privacidad de pantalla (`FLAG_SECURE`) en la Bóveda (`VaultClipboardSupport.kt`, `PasswordAndVaultCard.kt`):**
    - Muestra en tiempo real debajo de las pestañas *Crear / Cifrar / Guardadas* el banner `VaultScreenPrivacyBanner` (`vault_secure_flag_indicator`), sincronizado con `WindowSecureFlagCoordinator.stateRevision`, la verificación directa del bit `WindowManager.LayoutParams.FLAG_SECURE` y eventos `ON_RESUME`.
    - Distingue 3 estados verificables: **Anticapturas activo (`FLAG_SECURE`)**, **Anticapturas en espera (`Automático`)** cuando *Cifrar* está vacío y **Anticapturas no reflejado (`Revisar`)** si una ROM o módulo externo anula el flag en la ventana.

13. **Prueba diagnóstica avanzada anti-bypass `suhide`/Magisk/System Integrity (`SystemIntegrityBypassAuditor.kt`, `HardwareBootAttestationReader.kt`, `PowerRootGuard.kt`, `RootDeepTelemetryReader.kt`, `DeepTelemetryModels.kt`, `HardwarePrivilegedTelemetryCards.kt`, `SystemIntegrityBypassDiagnosticTest.kt`):**
    - Evalúa 7 pruebas cruzadas: `getprop` vs `/proc/cmdline` y `/proc/bootconfig`, atestación hardware TEE + cadena X.509/keybox (con coincidencia de palabra completa `\btest\b` para no generar falsos positivos con *Attestation*), montajes ocultos (`suhide`/Magisk/OverlayFS/`tmpfs`), inyección en `/proc/self/maps` (Zygisk/Riru/LSPosed/Frida), firma/compilación y digest `ro.boot.vbmeta.digest`, módulos de ocultación en `/data/adb/modules` (Shamiko, TrickyStore, PIF, DisableFlagSecure, suhide) y paradoja de integridad bajo Root `uid=0`.
    - Expone el resumen **«Auditoría anti-bypass»** y el panel desplegable **«Pruebas suhide / Magisk / Integrity (7)»** (`integrity_bypass_diagnostics_list`) en la sección de telemetría Root, preservando 100 % el aislamiento de `-PplayStoreStrict=true`.

---

## 3. Inventario de Archivos Tocados en esta Entrega

### Archivos nuevos (`9`)
- `app/src/main/kotlin/com/nexttools/app/core/privilege/HardwareAttestationDerParser.kt`
- `app/src/main/kotlin/com/nexttools/app/core/privilege/HardwareBootAttestationReader.kt`
- `app/src/main/kotlin/com/nexttools/app/core/privilege/SystemIntegrityBypassAuditor.kt`
- `app/src/main/kotlin/com/nexttools/app/data/security/LocalPasswordVaultCrypto.kt`
- `app/src/main/kotlin/com/nexttools/app/ui/components/SavedPasswordEntryCard.kt`
- `app/src/test/kotlin/com/nexttools/app/Patch3110ForensicSecurityAuditTest.kt`
- `app/src/test/kotlin/com/nexttools/app/SystemIntegrityBypassDiagnosticTest.kt`
- `fastlane/metadata/android/es-ES/changelogs/50.txt`
- `ENTREGA_COLABORADOR_V3_1_10.md` *(este documento)*

### Archivos modificados (Seguridad, Calidad Detekt/Lint, Dependencias y Documentación)
- **Seguridad, criptografía e integridad de arranque (`app/src/main` y `app/src/power`):** `PasswordAndVaultCard.kt`, `VaultClipboardSupport.kt`, `PrivateMessageVaultSection.kt`, `LocalPasswordVaultStore.kt`, `SavedPasswordsVaultSection.kt`, `IncomingShareIntentResolver.kt`, `MainActivity.kt`, `QrPayloadParsers.kt`, `BarcodeSecurityAnalyzer.kt`, `QrCodeGeneratorEngine.kt`, `QrScannerResultCards.kt`, `QrGeneratorCard.kt`, `ExportPrivacyRedactor.kt`, `PowerRootGuard.kt`, `DeepTelemetryModels.kt`, `HardwarePrivilegedTelemetryCards.kt`, `RootDeepTelemetryReader.kt`, `WhatsNewChangelogCatalog.kt`, `WhatsNewHistoricalEntries.kt`.
- **Saneamiento Detekt, Android Lint y Compose Material 3 (`app/src/main`):** `AppContainer.kt`, `HardwareRepository.kt`, `LanVendorAndProtocolParser.kt`, `NetworkRepository.kt`, `SensorsRepository.kt`, `ApkSessionInstallerEngine.kt`, `AppSecurityScannerRepository.kt`, `AutostartAndHiddenPermsAuditor.kt`, `PasswordAndVaultCryptoEngine.kt`, `SafVerifiedDocumentWriter.kt`, `ProactiveCheckRunner.kt`, `SystemGovernanceRepository.kt`, `RootPowerBackend.kt`, `FirewallPersistenceReceiver.kt`, `NextToolsViewModel.kt`, `HardwareMaintenanceViewModel.kt`, `NavigationTabPages.kt`, `AboutAndLegalSection.kt`, `CalmGroupedSection.kt`, `ChartsAndWaves.kt`, `CircularRevealContainer.kt`, `CollapsibleCards.kt`, `ExternalApkInstallerControls.kt`, `GlassPrimitives.kt`, `HealthCurePlanSection.kt`, `QrHistorySectionCard.kt`, `QuickToolSearchSheet.kt`, `BatteryPowerMonitorScreen.kt`, `HardwareHealthTab.kt`, `HardwareMaintenanceTab.kt`, `HardwareRootControlCard.kt`, `HardwareScreen.kt`, `HardwareSpecsTab.kt`, `NetworkProbesCalmSection.kt`, `NetworkScreen.kt`, `RecordsScreen.kt`, `SensorsScreen.kt`, `SensorsTabsContent.kt`, `AndroidManifest.xml`, `nexttools_widget_info.xml`, `ic_splash_logo.xml`.
- **Compilación, calidad y dependencias:** `app/build.gradle.kts`, `app/proguard-rules.pro`, `config/detekt/detekt.yml`, `gradle/libs.versions.toml`.
- **Pruebas:** `DeepTelemetryAuditTest.kt`, `Patch312SecurityQaAuditTest.kt`, `Patch313RootAndClarityAuditTest.kt`, `WhatsNewChangelogTest.kt`, `Patch319BugfixAuditTest.kt`, `NextToolsScreensTest.kt`, `NextToolsThemeAndPowerScreensTest.kt`.
- **Documentación:** `CHANGELOG.md`, `README.md`, `ARCHITECTURE.md`, `MEMORY.md`, `LEEME_PRIMERO_COMPILACION.md`.

---

## 4. Requisitos Previos en el PC del Colaborador

Consulta [`BUILD_AND_OPTIMIZATION_STANDARDS.md`](BUILD_AND_OPTIMIZATION_STANDARDS.md) si es la primera vez que compilas en esa máquina. Resumen obligatorio:

1. **Java (JDK 21):** requerido por Gradle `9.3.1` + AGP `9.1.1` (el bytecode generado sigue siendo JVM 17).
2. **Android SDK `37` (`compileSdk = 37`, `targetSdk = 37`)** y Build-Tools actualizados.
3. **NDK + CMake `>= 3.22.1`** *(recomendado para producción)*: permite compilar `libnexttools_swappy.so` (Android Frame Pacing 120 FPS). Si no están instalados, el proyecto compila automáticamente usando el motor nativo de respaldo salvo que pases `-PrequireSwappyNative=true`.
4. **Firma Release (fuera de Git):** configurar `keystore.properties` en la raíz (ignorado por `.gitignore`) **o** las variables de entorno `NEXTTOOLS_KEYSTORE_PATH`, `NEXTTOOLS_KEYSTORE_PASSWORD`, `NEXTTOOLS_KEY_ALIAS` y `NEXTTOOLS_KEY_PASSWORD`.
   - **Nunca** subir `keystore.properties`, `.jks`, `.keystore` ni `.env` al repositorio.

---

## 5. Comandos Exactos de Compilación, Verificación y Firma

> **Nota para Windows:** sustituye `./gradlew` por `.\gradlew.bat`.

### Paso 1 — Validación completa previa al empaquetado
```bash
# Puerta completa de calidad, seguridad, Detekt, 285 tests, Lint y Baseline Profile:
./gradlew verifyPerformanceAndQuality

# Validación en edición estricta de Google Play (sin Root ni REQUEST_INSTALL_PACKAGES):
./gradlew verifyQuickLocal -PplayStoreStrict=true
```

### Paso 2 — Compilación de artefactos Release R8 firmados

**A) APK oficial para GitHub Releases / instalación directa (Edición Completa con Root opcional):**
```bash
./gradlew assembleRelease -PrequireSwappyNative=true
./gradlew :app:verifyBaselineProfilePackaging
```
- **Salida:** `app/build/outputs/apk/release/app-release.apk`
- **Nombre sugerido para publicación:** `NextTools-v3.1.10-R8-instalable.apk`
- *(Si solo deseas probar R8 sin configurar el keystore todavía, añade `-PallowUnsignedReleaseCheck=true`.)*

**B) Bundle `.aab` estricto para Google Play Console (excluye `su`, `sysfs` y `REQUEST_INSTALL_PACKAGES`):**
```bash
./gradlew bundleRelease -PplayStoreStrict=true -PrequireSwappyNative=true
```
- **Salida:** `app/build/outputs/bundle/release/app-release.aab`

**C) APK Debug (solo para pruebas rápidas sin firma Release):**
```bash
./gradlew assembleDebug
```
- **Salida:** `app/build/outputs/apk/debug/app-debug.apk`

### Paso 3 — Verificación de tamaño, firma e integridad SHA-256

1. **Tamaño R8 esperado:** `< 3.5 MB` (línea base reciente `~3.0 MB`).
2. **Verificar firma con `apksigner`:**
   ```bash
   apksigner verify --verbose --print-certs app/build/outputs/apk/release/app-release.apk
   ```
   Confirmar que coincide con la huella oficial del proyecto (`CN=sthanfv`, SHA-256 `b5bac7d7b77286369eb4c7132bbb233f214269f1a9e9a2e6d6b85e7e9d9dbb55`).
3. **Generar hash SHA-256 del APK final para adjuntar en GitHub Releases:**
   - **Linux/macOS:** `sha256sum app/build/outputs/apk/release/app-release.apk`
   - **Windows PowerShell:** `Get-FileHash app\build\outputs\apk\release\app-release.apk -Algorithm SHA256`

---

## 6. Checklist QA Obligatorio en Teléfono Físico (`v3.1.10`)

Antes de publicar el APK final, verificar manualmente estos 7 escenarios en un dispositivo real (idealmente actualizando sobre `v3.1.9` para probar la migración en caliente):

- [ ] **1. Migración `v1 → v2` de la Bóveda de Claves (CRÍTICO):**
  - Tener al menos 1 clave guardada desde `v3.1.9` → actualizar encima con `v3.1.10` → abrir *Herramientas → Utilidades → Claves y Mensajes → Guardadas* → pulsar *Desbloquear* con huella/rostro o PIN del teléfono → comprobar que todas las claves previas siguen intactas y visibles.
- [ ] **2. Guardado silencioso + fusión del buzón cifrado:**
  - Con la bóveda bloqueada, ir a *Crear*, generar una clave y pulsar *Copiar* (NO debe pedir biometría en ese momento) → abrir *Guardadas* y desbloquear → la clave recién copiada debe aparecer automáticamente en la lista.
- [ ] **3. Bloqueo inmediato y anti-doble toque en Bóveda:**
  - Con la bóveda abierta, minimizar la app (`Home`) y volver → la bóveda debe aparecer bloqueada de nuevo.
  - Al renombrar o eliminar una entrada, los botones deben bloquearse durante la operación sin duplicar ni fallar con toques rápidos repetidos.
- [ ] **4. Bóveda de Mensajes (`FLAG_SECURE` y limpieza en segundo plano):**
  - Escribir texto secreto o llave en *Proteger texto* → intentar tomar captura de pantalla (debe bloquearse) → minimizar la app y volver → llaves, texto de entrada y resultado deben estar limpios.
- [ ] **5. Escáner y Generador QR (privacidad Wi-Fi y anti-duplicados):**
  - Escanear un QR Wi-Fi → al mostrar la contraseña, intentar captura de pantalla (bloqueada) y comprobar que al minimizar se oculta; pulsar *Guardar copia* y confirmar que cambia a *Guardado* sin duplicar registros.
  - En *Generar QR → Wi-Fi*, escribir contraseña (campo seguro oculto), generar QR y pulsar *Guardar PNG* varias veces rápido → debe abrir un único selector del sistema sin apilar diálogos.
- [ ] **6. Códigos QR maliciosos `tel:` / `sms:`:**
  - Probar escaneo de un QR con `tel:%252a%252306%2523` o `sms:+5215512345678?body=hola%0Aataque` → debe clasificarse como riesgo alto/revisión sin habilitar botón de llamada/envío directo.
- [ ] **7. Exportación privada y Mosaicos Rápidos (R8):**
  - Exportar/compartir un registro del *Historial* con privacidad activada y confirmar que oculta direcciones IPv6 comprimidas, contraseñas Wi-Fi y datos sensibles en el título.
  - Probar los 4 Mosaicos Rápidos en el panel de Android (*SOS*, *Escáner QR*, *Cortafuegos* y *Monitor Batería/CPU*) en el APK Release R8 para confirmar que ninguno falla por ofuscación.

---

## 7. Commit Sugerido en Español (Política del Repositorio)

> **Recordatorio:** En este repositorio **todos** los mensajes de commit deben escribirse en español (`seguridad:`, `corrección:`, `característica:`, `documentación:`, `refactorización:`). No usar prefijos en inglés (`feat:`, `fix:`, `chore:`).

```bash
git status
git add .
git commit -m "seguridad: aplicar remediaciones forenses DevSecOps y QA del parche v3.1.10 (compilación 50)"
```

Si también creas etiqueta de lanzamiento tras verificar el APK firmado en teléfono real:
```bash
git tag -a v3.1.10 -m "lanzamiento: NextTools v3.1.10 (compilación 50) — endurecimiento forense DevSecOps y QA"
```
