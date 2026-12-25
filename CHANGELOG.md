# Registro de Cambios y Política de Versionado — NextTools

Este proyecto sigue estrictamente **Versionado Semántico (`SemVer 2.0.0`)** y el estándar oficial de versionado de Android (`versionCode` entero estrictamente creciente + `versionName` en formato `MAYOR.MENOR.PARCHE` en `app/build.gradle.kts`).

### Reglas de Versionado de NextTools
- **`MAYOR` (`X.0.0`):** Rediseño estructural mayor o cambios incompatibles de base de datos/arquitectura.
- **`MENOR` (`2.X.0`):** Nuevas herramientas, módulos o estándares de plataforma retrocompatibles.
- **`PARCHE` (`2.5.X`):** Correcciones de fallos, mejoras de resiliencia o ajustes visuales sin nuevas funciones mayores.
- **`versionCode`:** Entero único que **siempre sube en +1** con cada APK/AAB publicado en Google Play, F-Droid o GitHub Releases.
- **Fuente única de verdad:** `app/build.gradle.kts` (`defaultConfig.versionName` y `defaultConfig.versionCode`), expuesta en tiempo de compilación vía `BuildConfig` dentro de **Mi Equipo → Ficha → Acerca de NextTools y Legal** y en el pie del **Buscador Rápido**.

---

## [3.1.10] — Compilación `50` (Actual)

### Parche de Endurecimiento Forense DevSecOps, Criptografía Hardware y Concurrencia QA
- **Bóveda de mensajes sin persistencia en `Bundle` y anti-carreras (`PrivateMessageVaultSection.kt`):** sustituye `rememberTextFieldState()` por `remember { TextFieldState() }` exclusivo en RAM para llaves, introduce control de época `wipeEpoch` + cancelación de `activeCryptoJob` al salir a segundo plano (`ON_PAUSE`/`ON_STOP`) para evitar que un descifrado tardío reescriba texto en claro tras la limpieza, incluye `inputText` dentro de `FLAG_SECURE` y condiciona `clearFlags(FLAG_SECURE)` en `onDispose`.
- **Cifrado híbrido v2 vinculado a autenticación del dispositivo y anti-carreras en bóveda de claves (`LocalPasswordVaultCrypto.kt`, `LocalPasswordVaultStore.kt`, `SavedPasswordsVaultSection.kt`, `SavedPasswordEntryCard.kt`):**
  - Introduce formato de sobre cifrado híbrido `NTKV2` (`AES-256-GCM` efímero envuelto con par `RSA-2048 OAEP` en `AndroidKeyStore` con `setUserAuthenticationRequired(true)` y ventana autenticada de 30 s) con migración transparente desde el formato anterior `v1`.
  - El guardado automático al copiar claves nuevas cifra de forma asíncrona con la clave pública hacia un buzón cifrado (`local_password_vault_inbox.enc`) sin exigir biometría en ese instante ni sobrescribir el archivo principal bloqueado; al desbloquear, el buzón se fusiona y sella atómicamente con la clave privada autenticada por hardware.
  - Introduce `VaultReadResult.AuthRequired` ante `UserNotAuthenticatedException`, bloquea doble toque destructivo en renombrar/eliminar/vaciar mediante candado `isMutating` y cancela lecturas/mutaciones pendientes en `ON_PAUSE` y `onDispose` con `lockEpoch`.
- **Validación estricta de URIs compartidas antes de consultar `ContentResolver` (`IncomingShareIntentResolver.kt`, `MainActivity.kt`):** exige `IncomingShareIntentResolver.isSafeShareUri(uri, packageName)` antes de invocar `contentResolver.getType(...)` o leer `OpenableColumns.DISPLAY_NAME`, neutralizando el acceso anticipado a proveedores internos o rutas anómalas.
- **Defensa reforzada en códigos QR de llamada y SMS (`QrPayloadParsers.kt`, `BarcodeSecurityAnalyzer.kt`):** añade decodificación iterativa (`decodePercentIteratively` hasta 3 rondas), detección de caracteres de control y validación estricta de sintaxis telefónica (`isSafePhoneRecipient`), anulando `actionableUrl` ante doble codificación o símbolos USSD camuflados.
- **Privacidad de pantalla y control anti-doble toque en QR (`QrScannerResultCards.kt`, `QrGeneratorCard.kt`):** activa `FLAG_SECURE` mientras se muestra una contraseña Wi-Fi escaneada o se genera un QR de red Wi-Fi (con ocultamiento automático en `ON_PAUSE`/`ON_STOP`), migra todos los campos del generador QR a estado efímero en RAM (con `OutlinedSecureTextField` para clave Wi-Fi), evita copias duplicadas en «Guardar copia» y congela el bitmap + selector SAF en «Guardar PNG» para impedir ventanas apiladas.
- **Redacción IPv6 completa, títulos de registro y reglas R8 precisas (`ExportPrivacyRedactor.kt`, `app/proguard-rules.pro`):** amplía `IPV6_REGEX` para cubrir formatos comprimidos RFC 5952 (`fe80::1a2b:3c4d`, `2001:db8::1`, `::1`), redacta contraseñas Wi-Fi embebidas (`;P:...`) y el campo `title` de los registros exportados; añade reglas `-keep` explícitas para `NextToolsFirewallTileService` y `NextToolsQuickCheckTileService` y acota `ShizukuShellUserService` exclusivamente a su contrato AIDL.
- **Saneamiento integral Detekt (sintaxis + resolución de tipos), Android Lint y catálogo `libs.versions.toml` para Android 17:** elimina 1 error (`NonObservableLocale`), 27 advertencias de código/Compose/XML (`ModifierParameter` en 16 Composables, `ObsoleteSdkInt`, `QueryPermissionsNeeded`, `targetApi`/`VectorRaster`), 2 avisos de deprecación en compilación (`Slider` y `rememberBottomSheetState` en Material 3 1.5+) y 23 incidencias reales de código muerto/estilo detectadas por `:app:detektDebug` (retirando `applyCpuGovernorProfile` y `onSelectCpuProfile` sin uso, convirtiendo jerarquías selladas a `sealed interface` y corrigiendo `NoNameShadowing`, `HasPlatformType`, `UnusedVariable`, `UnusedImport` y `UselessCallOnNotNull`); actualiza `kotlinx-coroutines-test` a `1.11.0` y documenta la matriz verificada Android 17 (`AGP 9.1.1` + `Kotlin/Compose Compiler 2.3.20` + `Compose BOM 2026.12.00` + `Gradle 9.3.1`).
- **Auto-desbloqueo biométrico/PIN en «Guardadas» y coordinador centralizado `WindowSecureFlagCoordinator` (`PasswordAndVaultCard.kt`, `SavedPasswordsVaultSection.kt`, `VaultClipboardSupport.kt`, `PrivateMessageVaultSection.kt`, `QrGeneratorCard.kt`, `QrScannerResultCards.kt`):** al tocar explícitamente *Guardadas*, lanza automáticamente el desbloqueo del teléfono una sola vez tras confirmar foco activo (`Lifecycle.State.RESUMED`, sin bucles al cancelar ni saltos sorpresa al rotar/reanudar y manteniendo el botón manual de respaldo); unifica `FLAG_SECURE` y `setRecentsScreenshotEnabled(false)` (API 33+) bajo contador de referencias por token para impedir que el `onDispose` de una sub-pestaña apague la protección mientras otra muestra secretos.
- **Verificación cruzada forense del Gestor de arranque / Bootloader anti-camuflaje (`HardwareAttestationDerParser.kt`, `HardwareBootAttestationReader.kt`, `PowerRootGuard.kt`, `RootDeepTelemetryReader.kt`, `DeepTelemetryModels.kt`, `HardwarePrivilegedTelemetryCards.kt`):** sustituye la lectura ingenua de `getprop` por un cruce de 3 fuentes (`getprop` incluyendo `ro.debuggable` + parámetros reales `/proc/cmdline` y `/proc/bootconfig` + atestación criptográfica hardware TEE/StrongBox vía `AndroidKeyStore` OID `1.3.6.1.4.1.11129.2.1.17` -> `RootOfTrust [704]` con curva `secp256r1`, bloqueo `attestLock`, validación anti-replay en tiempo constante del `attestationChallenge` y exigencia hardware en `attestationSecurityLevel` y `keymasterSecurityLevel`), renombra la etiqueta visible a **«Gestor de arranque / Bootloader»**, delata contradicciones `AVB Naranja` vs `flash_locked=1` y advierte honestamente *«posible ocultación Root/ROM»* (y ausencia de TEE si aplica) bajo Root activo (`uid=0`).
- **Endurecimiento forense de bóveda, URIs entrantes, caché QR y desbloqueo heredado (`LocalPasswordVaultStore.kt`, `IncomingShareIntentResolver.kt`, `QrCodeGeneratorEngine.kt`, `SavedPasswordsVaultSection.kt`):** impide el borrado silencioso de `local_password_vault_inbox.enc` ante errores de descifrado (`InboxReadOutcome.Corrupt` y preservación ante fallos parciales), devuelve `VaultReadResult.ReadError` explícito si falla la escritura en disco al consolidar/renombrar/eliminar, incorpora decodificación porcentual iterativa (hasta 3 pasadas) contra traversal multicodificado (`%255c`, `%25252e%25252e`, `%0d%0a`) en `isSafeShareUri`, purga PNG compartidos de códigos QR tras 10 minutos (`MAX_SHARE_FILE_AGE_MS`) y evita apilamiento de diálogos PIN heredados en API 26–29 (`isLegacyAuthPending`).
- **Indicador visual verificable del estado de privacidad de pantalla (`FLAG_SECURE`) en la Bóveda (`VaultClipboardSupport.kt`, `PasswordAndVaultCard.kt`):** incorpora un indicador visual en vivo (`VaultScreenPrivacyBanner`, `vault_secure_flag_indicator`) conectado a `WindowSecureFlagCoordinator.stateRevision` y a la lectura real del bit `WindowManager.LayoutParams.FLAG_SECURE` en composición y `ON_RESUME`, distinguiendo claramente tres estados: **Anticapturas activo (`FLAG_SECURE`)**, **Anticapturas en espera (`Automático`)** y **Anticapturas no reflejado (`Revisar`)** ante anulaciones externas de ROM/módulos.
- **Prueba diagnóstica avanzada anti-bypass `suhide`/Magisk/System Integrity (`SystemIntegrityBypassAuditor.kt`, `HardwareBootAttestationReader.kt`, `PowerRootGuard.kt`, `RootDeepTelemetryReader.kt`, `DeepTelemetryModels.kt`, `HardwarePrivilegedTelemetryCards.kt`, `SystemIntegrityBypassDiagnosticTest.kt`):** añade un auditor puro de 7 pruebas cruzadas (cruce `getprop` vs `/proc/cmdline`/`/proc/bootconfig`, cadena X.509/TEE/keybox con filtro anti-falso positivo para *Attestation*, montajes ocultos `suhide`/Magisk/OverlayFS/`tmpfs`, inyección en `/proc/self/maps` de Zygisk/Riru/LSPosed, consistencia `test-keys`/`ro.debuggable`/`ro.secure`/`ro.boot.vbmeta.digest`, módulos en `/data/adb/modules` y paradoja de integridad bajo Root `uid=0`), visible en *Sensores internos → Integridad del núcleo y arranque* mediante el resumen **«Auditoría anti-bypass»** y el panel desplegable **«Pruebas suhide / Magisk / Integrity (7)»**.
- **Auditoría forense Frontend, estado en memoria, validación URI y concurrencia QA (`QrScanHistoryRepository.kt`, `QrScannerResultCards.kt`, `BarcodeSecurityAnalyzer.kt`, `QrPayloadParsers.kt`, `QrGeneratorCard.kt`, `PasswordAndVaultCard.kt`, `SavedPasswordsVaultSection.kt`, `PdfPrivacyToolboxCard.kt`, `PhotoExifPrivacyCard.kt`, `RecordsScreen.kt`, `ExportPrivacyRedactor.kt`, `FrontendSecurityAndQaAuditTest.kt`):** impone re-auditoría *fail-closed* del historial QR SQLite sin heredar `actionableUrl` manipulados ni niveles de riesgo obsoletos; valida esquemas externos anti-diferencial de parser (`isStrictExternalUriSafe`) y bloquea CRLF/`attach=` en `mailto:` y destinatarios inválidos en `sms:`/`smsto:`; migra `urlInput` del generador QR a RAM e invalida el bitmap previo con `isRenderingQr` para impedir exportar un QR sensible anterior; rota `generatedSecret` en `ON_STOP`, añade candado atómico `copySaveLock` en *Copiar*, limpia `searchQuery`/`editingLabel` al bloquear la bóveda y verifica `hasSavedFile` tras vaciarla; protege selectores SAF en PDF y Fotos con `isPickerOpen` + snapshots inmutables, añade anti-rebote en `RecordsScreen` y amplía `ExportPrivacyRedactor` para credenciales URL, tokens `Bearer` y claves JSON sensibles.
- **Transiciones suaves de escala y opacidad en la barra de navegación (`NavBarMotion.kt`, `NavigationBars.kt`, `AdaptiveNavigationLayout.kt`, `SwappyTactileAndBuildStandardsTest.kt`):** añade animaciones fluidas en fase Draw (`graphicsLayer`) de escala (`scaleX`/`scaleY`) y opacidad (`alpha`) tanto en iconos como en etiquetas al cambiar de pestaña en `NextToolsBottomDock` y `NextToolsNavigationRail`, con degradación instantánea cuando las animaciones del sistema están desactivadas.
- **Animación suave de escala y desvanecimiento en tarjetas de utilidades + auditoría de lógica, acciones y acabado visual (`NextToolsMotion.kt`, `NavBarMotion.kt`, `CollapsibleCards.kt`, `CalmGroupedSection.kt`, `SensorsUtilitiesCalmSection.kt`, `SensorsTabsContent.kt`, `SensorsGpsTab.kt`, `PasswordAndVaultCryptoEngine.kt`, `PasswordAndVaultCard.kt`, `ToolsSensorsViewModel.kt`, `HardwareMaintenanceViewModel.kt`, `PrivilegeAndPowerViewModel.kt`, `PhotoExifPrivacyCard.kt`, `PdfPrivacyToolboxCard.kt`, `PhotoCompressionPanel.kt`, `PdfComposeToolsSection.kt`, `UtilityCardMotionAndSystemAuditTest.kt`):**
  - Añade `scaleIn`/`scaleOut` anclado al borde superior (`TransformOrigin(0.5f, 0f)`, `0.96f`/`0.97f`) combinado con `fadeIn`/`fadeOut` y expansión vertical por resorte en `accordionExpandTransition`, `accordionCollapseTransition`, `nestedAccordionExpandTransition` y `nestedAccordionCollapseTransition`, junto con interpolación de elevación (`animateDpAsState`), tinte de chevron y fondo de insignia en `CollapsibleGlassCard` y `CalmExpandableRow`, además de `AnimatedVisibility` para los avisos SOS/Estrobo, la onda de 165 Hz y la lista técnica de sensores en GPS.
  - Corrige la altura táctil mínima (`48.dp`) y las etiquetas con doble verbo en `ExpandableTechnicalSection` (`resolveExpandedAccordionTitle`, p. ej. *«Ocultar detalles técnicos»* en lugar de *«Ocultar Ver detalles técnicos»*), migra `SensorsTabsContent`/`SensorsGpsTab` a `LocalLocale.current.platformLocale` y vuelve accionables en 1 toque los mosaicos Bento de *Flash LED*, *Altavoz* y *Ruido*.
  - Cierra fallos reales de lógica y acciones: reporta el resultado real (incluidos bloqueos de audio en 2º plano) de `runSpeakerWaterEjection` en `ToolsSensorsViewModel`, exige lectura real del magnetómetro antes de calibrar a `0 µT`, impide desactivar el último conjunto de caracteres en el generador de claves (`validateCharacterSetUpdate`), corrige avisos falsos al fallar `toggleWifiLowLatency` o `startActivity` en telemetría/compartir imagen comprimida, y blinda todos los lanzadores SAF/PhotoPicker en Fotos y PDF contra `ActivityNotFoundException` y bloqueos permanentes de `isPickerOpen`.
- **Verificador y actualizador seguro bajo demanda aislado en compilación (`AppUpdateContract.kt`, `src/updater/.../AppUpdateBackend.kt`, `src/noupdater/.../AppUpdateBackend.kt`, `AppUpdateCoordinator.kt`, `AppUpdateSection.kt`, `scripts/generate-update-manifest.sh`, `.github/workflows/android-ci.yml`, `AppUpdateSystemAuditTest.kt`):**
  - Añade en *Mi Equipo → Ficha → Acerca de NextTools y Legal* el botón explícito **«Buscar actualizaciones»** y el interruptor opcional **«Avisar al abrir si hay versión nueva»** (apagado por defecto, respeta *Modo 100 % Offline*, espera 24 h entre consultas y se difiere tras el arranque para cero impacto en `TTID/TTFD`).
  - Consulta de solo lectura el archivo estático `version.json` en GitHub Releases (sin cuota de API REST y con `ETag`, más respaldo automático a `/releases/latest`), compara por `versionCode` real y elige automáticamente la edición instalada (*Completa* vs *Estándar*).
  - Ofrece **Modo simple** (abrir enlace oficial HTTPS en navegador + copiar `SHA-256`, cero permisos extra) y **Modo integrado en 1 toque** (descarga acotada a `20 MB` en `cacheDir/apk_stage/`, validación obligatoria *fail-closed* de `SHA-256`, paquete, anti-downgrade y **certificado firmante X.509** antes de abrir `ApkSessionInstallerEngine`, con limpieza automática en `MY_PACKAGE_REPLACED`).
  - Aislado en tiempo de compilación mediante `sourceSets` (`src/updater/kotlin` vs `src/noupdater/kotlin`): en compilaciones de Google Play (`-PplayStoreStrict=true`) o F-Droid (`-PenableSelfUpdater=false`) desaparece por completo el botón y no se compila ningún código de descarga ni instalación externa.
  - Automatiza la generación de `version.json` (con `versionCode`, `SHA-256`, huella del certificado y notas en español desde `fastlane/metadata/`) dentro de `.github/workflows/android-ci.yml`.
- **Saneamiento integral del repositorio, activos y cumplimiento de orden/seguridad Google y Android (`.gitignore`, `README.md`, `ARCHITECTURE.md`, `CONTRIBUTING.md`):**
  - Elimina documentación obsoleta o redundante (`ENTREGA_COLABORADOR_V3_1_10.md`, `PENDIENTE_EN_PC.md`, `LEEME_PRIMERO_COMPILACION.md`, `VERIFICATION_AND_APK_QA_GUIDE.md`, `docs/GUIA_HERRAMIENTAS_PERMISOS_Y_ROOT.md`, `docs/NextTools-v3.0.0-README.pdf`), 16 imágenes de capturas duplicadas y no usadas por la app (`docs/screenshots/*.jpg` y `fastlane/metadata/android/es-ES/images/phoneScreenshots/*.jpg`) y 20 notas Fastlane históricas ya archivadas en `CHANGELOG.md`.
  - Verifica que el 100 % de los recursos en `app/src/main/res/` (`drawable`, `layout`, `mipmap`, `xml`, `values`), dependencias en `gradle/libs.versions.toml` y configuraciones de seguridad (`allowBackup="false"`, `network_security_config.xml`, `file_paths.xml`, `backup_rules.xml`, `data_extraction_rules.xml`) sean necesarios y estén activos, y endurece `.gitignore` contra volcados de memoria (`*.hprof`), artefactos de compilación (`**/build/`) y credenciales accidentales.

---

## [3.1.9] — Compilación `49`

### Parche de Estabilidad, Privacidad de Pantalla y Pulido Integral
- **Protección anti-capturas acotada a la tarjeta abierta (`PasswordAndVaultCard.kt`):** mueve `FLAG_SECURE` dentro del cuerpo desplegado de `CollapsibleGlassCard` para evitar bloquear capturas de pantalla en *Equipo* o *Red* mientras *Claves y Mensajes* permanece plegada.
- **Desbloqueo fiable en MIUI/HyperOS, confirmación y recuperación de bóveda (`SavedPasswordsVaultSection.kt`, `LocalPasswordVaultStore.kt`):**
  - `ON_PAUSE` bloquea únicamente una bóveda ya abierta sin cancelar un `BiometricPrompt` en curso (evita abortar el cambio de huella a PIN/patrón en MIUI/HyperOS y otros OEMs); `ON_STOP` y `onDispose` mantienen la cancelación y limpieza total.
  - Refresca `isDeviceSecure` en `ON_RESUME` al volver desde *Ajustes de seguridad*.
  - Añade diálogo `AlertDialog` de confirmación antes de vaciar todas las claves guardadas.
  - Introduce `VaultReadResult` (`Success` / `ReadError`) para impedir sobrescribir un archivo cifrado existente si falla el descifrado, borra a ceros los búferes en claro en memoria (`Arrays.fill`), normaliza búsqueda sin tildes y adopta `LocalLocale.current.platformLocale`.
- **Generador de claves coherente (`PasswordAndVaultCryptoEngine.kt`, `PasswordAndVaultCard.kt`):** amplía el tope interno de frases memorables a `10` palabras (alineado con el deslizador `4..10`) y normaliza automáticamente el largo mediante `normalizeConfigForMode` al cambiar entre *Clave*, *Frase* y *PIN*.
- **Radar Bluetooth BLE, barra inferior y pruebas de audio (`BleRadarCard.kt`, `NavigationBars.kt`, `ToolsSensorsViewModel.kt`):**
  - Separa `errorHandled` de `sessionAlive` en `BleRadarCard` para no perder mensajes de error síncronos al iniciar el escáner BLE.
  - Desplaza la barra inferior completamente fuera del área táctil (`resolveDockHiddenTranslationY`) cuando se oculta con animaciones desactivadas, manteniendo la composición intacta a 60/120 FPS.
  - Unifica `stopActiveAudioJobs()` en `toggleSpeakerWaterCleaner` y `runStereoSpeakerTest` para cancelar cualquier prueba previa del auricular superior.

---

## [3.1.8] — Compilación `48`

### Auditoría Proactiva de Resiliencia y Campos Seguros Modernos
- **Desbloqueo y bóveda cifrada más sólidos (`DeviceLockAuthenticator.kt`, `LocalPasswordVaultStore.kt`, `PasswordAndVaultCard.kt`):** envuelve `BiometricPrompt.Builder(...).build()` dentro del `try/catch` para garantizar el respaldo a `KeyguardManager`, protege `writeEntriesLocked` con `runCatching` y limpieza de `.tmp`, y mueve `saveEntry(...)` a `Dispatchers.IO` para evitar trabajo de `AndroidKeyStore`/`StrongBox` en el hilo principal.
- **Sonómetro protegido al iniciar (`AudioMeterRepository.kt`):** captura `SecurityException` e `IllegalStateException` alrededor de `recorder.startRecording()` emitiendo un estado claro en español si el micrófono es ocupado o revocado.
- **Campos de clave actualizados (`PrivateMessageVaultSection.kt`):** migra `PasswordVisualTransformation` a `OutlinedSecureTextField` con `InputTransformation.maxLengthTrim`, compilando con cero avisos de deprecación.

---

## [3.1.7] — Compilación `47`

### Parche Urgente: Permiso Oficial de Biometría en «Guardadas»
- **Corrección de cierre inesperado (`AndroidManifest.xml`, `DeviceLockAuthenticator.kt`, `SavedPasswordsVaultSection.kt`):** añade el permiso normal oficial `android.permission.USE_BIOMETRIC` requerido por `BiometricPrompt` en Android 11–17 y respaldo automático al PIN/patrón del teléfono (`KeyguardManager`) si el lector biométrico lanza excepción.

---

## [3.1.6] — Compilación `46`

### Claves Poscuánticas, Bóveda Cifrada con Bloqueo del Teléfono y Barra Inferior sin Borde
- **Estándares serios y nivel poscuántico (`PasswordQuickPresetsRow`, `PasswordAndVaultCryptoEngine`, `PasswordAndVaultCard`):** presets `Estándar 16`, `Alta 24`, `Máxima 32`, `Poscuántica 44` (≥ 256 bits) y `Frase 6` garantizando mayúscula, minúscula, número y símbolo; mínimo de clave subido a 12 caracteres y advertencia clara en modo PIN.
- **Bóveda cifrada local «Guardadas» (`LocalPasswordVaultStore`, `DeviceLockAuthenticator`, `SavedPasswordsVaultSection`):** guardado automático cifrado (`AES-256-GCM` en `AndroidKeyStore` / `StrongBox`) al copiar una clave generada; desbloqueo nativo con el mismo método de seguridad del teléfono (`BiometricPrompt` huella/rostro o PIN/patrón/contraseña, con respaldo `KeyguardManager` en API 26–29) y auto-bloqueo en `ON_PAUSE` / `ON_STOP`.
- **Protección anti-capturas (`FLAG_SECURE`):** activa dentro de `Crear` y `Guardadas` igual que apps bancarias/WhatsApp.
- **Barra inferior flotante limpia (`NavigationBars.kt`):** eliminada la línea de contorno (`border = null`) y añadida sutil transparencia glassmorphism (`alpha = 0.90f`).

---

## [3.1.5] — Compilación `45`

### Pulido Quirúrgico de Interfaz, Modo Avión, Velocidad y Claves Rápidas
- **Detección explícita de Modo Avión en señal móvil (`CellularInspector`, `AdvancedToolsModels`, `NetworkSpectrumAndCellCards`):** muestra *«Modo avión activado — radio móvil apagada»* en vez de celdas en caché o «Sin SIM».
- **Sincronización silenciosa de Acceso de Uso (`NetworkDiagnosticsViewModel`):** oculta automáticamente la guía visual de permiso en *Red → Consumo por app* cuando ya está otorgado.
- **Pruebas de velocidad mejoradas (`NetworkProbesCalmSection`):** barra de progreso en vivo y resumen visual (`Mbps`, `MB/s` y veredicto cotidiano).
- **Contraste semántico en Chequeo rápido (`QuickDeviceCheckCard`):** colores claros (verde = Óptimo, ámbar = Revisar, rojo = Alerta) con mejor relleno y borde en modo oscuro/AMOLED.
- **Reducción global de textos truncados (`CollapsibleCards`, `CalmGroupedSection`, `PrivilegeStatusIndicator`):** títulos y subtítulos ampliados a 2 líneas y barra Root sin corte `ajustes de ener...`.
- **Presets rápidos en Claves y Mensajes (`PasswordQuickPresetsRow`, `PasswordAndVaultCard`):** ajustes en 1 toque (*Rápida*, *Fuerte*, *Máxima*, *Frase*, *PIN 6*), entropía en `bits` y migración de `Slider` a `SliderState` (Material 3 `1.5.0`).
- **Auditoría confirmada del Modo Seguro Root (`RootPowerBackend`):** verificado que el candado `advancedSystemWritesUnlocked` arranca en `false` y bloquea escrituras del sistema hasta que el usuario lo desbloquea manualmente.

---

## [3.1.4] — Compilación `44`

### Estandarización Real de Pruebas Android (Robolectric + Compose UI Test) y Correcciones Reales
- **Corrección real en decodificación de imágenes (`QrImageDecodeSupport`):** añade respaldo automático hacia `BitmapFactory` con submuestreo cuando `ImageDecoder` falla en API 28+ (evita fallos silenciosos en compresión/limpieza de fotos).
- **Blindaje del visor PDF (`PdfPageViewerSession`):** captura `Throwable` al inicializar `PdfRenderer` para devolver diagnóstico legible sin cerrar la aplicación ante errores nativos o archivos corruptos.
- **5 suites reales de integración, caos y UI Compose (`RealDatabaseAndPrefsIntegrationTest`, `RealSafAndStorageChaosTest`, `RealMediaPdfAndQrIntegrationTest`, `RealSecurityApkAndGovernanceTest`, `RealComposeUiScreensTest`):** cubren SQLite WAL, proveedor SAF con falsos éxitos OEM y rollback de `0 bytes`, EXIF/GPS real, PDF 1.4, decodificación inversa QR con ZXing, bóveda `NX2`, APK/ZIP concurrente, cortafuegos/lote seguro y clics reales en Compose UI.

---

## [3.1.3] — Compilación `43`

### Parche de Acceso Root Directo por Defecto (Excluido Solo para Google Play) y Lenguaje Cotidiano sin Tecnicismos
- **Acceso Root directo activo por defecto con exclusión exclusiva para Google Play (`app/build.gradle.kts`, `RootPowerBackendHelpers.kt`, `RootPowerBackend.kt`, `PowerRootGuard.kt`):**
  - La compilación estándar/directa ahora activa por defecto el motor Root directo (`enablePowerRoot = true`, etiqueta `Completa (con Root opcional)`), permitiendo detectar y solicitar permiso directamente a **Magisk**, **KernelSU**, **KernelSU Next** y **APatch** en modo seguro (lectura profunda y cierre de apps sin escrituras de sistema hasta desbloquear el candado manual).
  - La compilación para Google Play (`-PplayStoreStrict=true`) y la desactivación explícita (`-PenablePowerRoot=false`) excluyen por completo en tiempo de compilación todo el código Root (`src/power/kotlin`, `src/power/AndroidManifest.xml`) y el permiso de instalación directa de APKs (`REQUEST_INSTALL_PACKAGES`).
  - Se amplió la detección pasiva de Magisk para Android 12–17 incorporando las rutas modernas `/debug_ramdisk/su` y `/product/bin/su`.
- **Novedades (Changelog) y Centro de Permisos en lenguaje cotidiano sin tecnicismos (`WhatsNewChangelogCatalog.kt`, `WhatsNewHistoricalEntries.kt`, `HardwarePrivilegeCards.kt`, `HardwareRootControlCard.kt`, `PrivilegeStatusIndicator.kt`, `ShizukuBridgeProtocol.kt`, `fastlane/.../43.txt`):**
  - Reescritura integral de todo el historial de Novedades visible en la app (`v3.1.3` hasta `v2.9.0`) a español claro y comprensible para cualquier persona, eliminando tecnicismos internos (`FLAG_SECURE`, `ON_PAUSE`, `SAF`, `anti-SSRF`, `NAT64`, `Teredo`, `D2D`, `StatFs`, `RUN_ANY_IN_BACKGROUND`, `MIME`, `rollback`, `uid 0`, `uid 2000`, `sysfs`).
  - Renovación de los textos del **Centro de permisos**, **Tarjeta Root** e **Indicador superior de permisos** (`Funciones básicas`, `Sin Root (Shizuku)`, `Acceso Root (Magisk / KernelSU)`, `Detalle del nivel de acceso`, `Comprobar permisos ahora`), ocultando códigos internos como `uid 10241`, `uid 2000` y `uid 0`.

---

## [3.1.2] — Compilación `42`

### Parche de Auditoría Forense DevSecOps y QA: Privacidad de Secretos, Concurrencia, Anti-SSRF IPv6 y Verificación SAF
- **Bóveda de Claves, Portapapeles Android 10+ y Wi-Fi QR (`AppContainer`, `VaultClipboardSupport`, `PasswordAndVaultCard`, `QrGeneratorCard`):**
  - `FLAG_SECURE` dinámico en la ventana mientras existan contraseñas o secretos visibles en pantalla (bloquea capturas y miniaturas del selector de apps recientes).
  - Limpieza inmediata de estado sensible al pasar a segundo plano (`ON_PAUSE` y `ON_STOP`) y bloqueo del botón *Compartir* cuando el resultado es texto descifrado en claro.
  - Temporizador de borrado del portapapeles (`scheduleSensitiveClipboardClear` + `shouldClearClipboardOnTimer`) rediseñado con marcas de tiempo de `primaryClipDescription` para operar sin fallos en Android 10+ ni retener texto plano en memoria.
  - Contraseña de QR Wi-Fi mantenida exclusivamente en RAM (`remember` en lugar de `rememberSaveable`).
- **Instalador APK y Staging Aislado (`ApkSessionInstallerEngine`, `ExternalApkArchiveInspector`, `AppContainer`):**
  - Exclusión mutua (`Mutex` + `isInstallInFlight`) para impedir sesiones de instalación concurrentes y aislamiento de cada inspección en subcarpetas únicas `apk_stage/job_<nanoTime>/` con purga segura que respeta instalaciones en curso.
- **URIs Compartidas y Anti-SSRF IPv6 Ampliado (`IncomingShareIntentResolver`, `MainActivity`, `QrUrlReputationSupport`):**
  - Bloqueo de traversal codificado (`%2f`, `%5c`, `%00`, `%252e`, `%252f`) y `%` en `authority`, más cancelación cooperativa del `incomingShareJob` previo ante `onNewIntent` rápidos.
  - Defensa anti-SSRF ampliada a rangos IPv6 de transición NAT64 (`64:ff9b::`), 6to4 (`2002::/16`), Teredo (`2001:0000::/32`), documentación (`2001:0db8::/32`), multicast (`ff00::/8`), IPv4-compatible (`::a.b.c.d`), rechazo de puerto `0` y resolución DNS acotada (`3.5 s`).
- **Verificación SAF, Reglas D2D, Visor PDF y Antirebote (`QrGeneratorCard`, `RecordsHistoryViewModel`, `data_extraction_rules.xml`, `backup_rules.xml`, `PdfPageViewerDialog`, `PdfPageViewerSession`, `NetworkFirewallTab`, `HardwareAutostartRadarCard`):**
  - Exportaciones de QR PNG y respaldos CSV/JSON/PDF del Historial migradas a `SafVerifiedDocumentWriter` con comprobación post-escritura, rollback de archivos `0 B` y locks atómicos (`AtomicBoolean` / `compareAndSet`).
  - Exclusión explícita de `domain="file"` y `domain="external"` en respaldos en la nube y migraciones D2D (Android 12–17).
  - Visor PDF sin páginas obsoletas al fallar renderizado, guardia `ensureActive()` + `targetPage` en zoom HD y trazas `Log.w` restringidas exclusivamente a `BuildConfig.DEBUG`.
  - Antirebote de controles críticos en Cortafuegos VPN (`600 ms`) y Radar de 2º plano (`800 ms`).

---

## [3.1.1] — Compilación `41`

### Parche Integral de Fiabilidad Real: Verificación Post-Acción, Timeouts Seguros y Cero Falsos Éxitos
- **Limpiador SAF y Buscador de Duplicados (`StorageCleanerRepository`, `DuplicateFileFinder`, `StorageAndSecurityViewModel`, `StorageAndSecurityFormatters`):**
  - Borrado verificado (`deleteCandidatesVerified`): ordena archivos antes que carpetas vacías anidadas (de mayor a menor profundidad), aplica timeout acotado por archivo (`6 s`), comprueba post-borrado que el documento realmente dejó de existir y reporta la causa exacta ante bloqueos OEM, permisos revocados o timeouts sin ocultar archivos intactos.
  - Cálculo SHA-256 por archivo en duplicados protegido con timeout por documento (`12 s`) para evitar cuelgues en proveedores SAF lentos.
- **Privacidad de Fotos, Compresor WebP/JPEG y Caja PDF Local (`SafVerifiedDocumentWriter`, `PhotoCompressionPanel`, `PhotoExifPrivacyCard`, `PdfPrivacyToolboxCard`, `PdfComposeToolsSection`, `PdfComposerAndMergerEngine`):**
  - Corrección del contrato MIME congelado en `PhotoCompressionPanel`: ahora usa dos lanzadores estáticos `CreateDocument("image/webp")` y `CreateDocument("image/jpeg")` independientes.
  - Nuevo `SafVerifiedDocumentWriter`: verifica tras cada exportación que el documento no haya quedado en `0 B`, impone timeouts seguros (`25 s` / `40 s`) y elimina automáticamente archivos vacíos huérfanos mediante rollback `DocumentsContract.deleteDocument`.
  - Bloqueo `AtomicBoolean` en `PhotoExifPrivacyCard`, copy explícito de que la foto original en galería no se borra ni altera, y cancelación cooperativa entre páginas/imágenes en `PdfComposerAndMergerEngine`.
- **Gobernanza, Limpieza Rápida y Perfiles (`SystemGovernanceRepository`, `UadSafetyCatalog`, `QuickOptimizationProfileRepository`, `HardwareMaintenanceViewModel`):**
  - `setAppBackgroundRestriction` ahora evalúa de forma estricta `RUN_ANY_IN_BACKGROUND` en Android 9+ (API 28+) sin ignorar rechazos del sistema o del fabricante.
  - `runSafeSystemOptimization` mide la diferencia real en almacenamiento interno con `StatFs` antes y después de `pm trim-caches 4096G`, diferenciando espacio real liberado, temporales propios y RAM libre observada.
  - Pasos privilegiados de `QuickOptimizationProfileRepository` acotados a `8 s` (`withTimeoutOrNull`), reintento limpio si falla `refreshInstalledApps()` y respaldo a `Settings.ACTION_SETTINGS` en `openDoNotDisturbSettings()`.
- **Red, DNS y Cortafuegos Local (`NetworkDnsAndStabilityProbes`, `LocalFirewallVpnService`, `LocalFirewallRepository`):**
  - `measureSystemDnsMs` acotado mediante `measureBoundedDnsLookup` (`3.5 s`) para impedir bloqueos de 20–60 s en routers con DNS caído.
  - `LocalFirewallVpnService` reporta con transparencia cuántas apps siguen instaladas y activas frente a las desinstaladas u omitidas, y `LocalFirewallRepository.startFirewall()` revierte la persistencia si falla el inicio del servicio en primer plano.

---

## [3.0.0] — Compilación `40`

### Generación Android 17 (API 37), Auditoría Forense 0 Errores Lint, Blindaje de Seguridad y Empaquetado R8 Certificado
- **Plataforma Android 17 (API 37) completa (`AndroidManifest.xml`, `LocalNetworkPermissionPolicy`, `NetworkScreen`, `HardwareActuatorController`):**
  - Soporte nativo para `compileSdk/targetSdk = 37`, permiso en tiempo de ejecución **`ACCESS_LOCAL_NETWORK`** (grupo *Dispositivos cercanos*) con flujo guiado para escáner LAN, ping al router y sondas a IPs locales, protección de audio en primer plano y concesión explícita de URIs compartidas (`FLAG_GRANT_READ_URI_PERMISSION` + `ClipData`).
- **Remediación forense de calidad estática (`0` errores en Android Lint y `0` incidencias en Detekt):**
  - Eliminados los **39 errores `NonObservableLocale`** en 17 componentes Compose migrando a `LocalLocale.current.platformLocale`, corregido `UnclosedTrace` en `SwappyFramePacingController`, migradas las medidas de ventana a `LocalWindowInfo.current.containerSize`, depuradas las advertencias `UseKtx`, `InlinedApi`, `ObsoleteSdkInt` (`mipmap-anydpi/`), `EmptySuperCall` y recursos huérfanos.
- **Blindaje de seguridad y concurrencia (`IncomingShareIntentResolver`, `QuickToolUsageStore`):**
  - Bloqueo estricto contra reflexión hacia proveedores propios (`com.nexttools.app.*`), path traversal (`..`, `%2e%2e`, `\`) y caracteres de control en URIs compartidas; persistencia de favoritos/recientes en `Dispatchers.IO` fuera del hilo principal.
- **Textos informativos y transparencia de permisos (`strings.xml`, `QuickToolSearchSheet`, `AboutAndLegalSection`, `AppLegalAndVersionCatalog`, `HardwareHealthSettingsCard`, `NetworkFirewallTab`, `PRIVACY_POLICY.md`):**
  - Sincronización integral reflejando compatibilidad **Android 8–17 (API 26–37)**, acceso directo **Chequeo Técnico (10 pruebas)**, Selector de Fotos nativo (`PickVisualMedia` sin permiso de galería), consultas acotadas (`<queries>`, sin `QUERY_ALL_PACKAGES`) e instalador opcional excluido con `-PplayStoreStrict=true`.
- **Verificación binaria Release R8 + Baseline Profile:**
  - Compilación real de APK Release R8 con `ShrinkResources` estricto y certificación binaria de `assets/dexopt/baseline.prof`, `baseline.profm`, librerías `.so` y presupuesto `< 3.5 MB`.

---

## [2.9.8] — Compilación `39`

### Estándares Android 16 (AMOLED Expressive, Agrupación Inteligente, Modo Escritorio y Píldoras en Vivo) + Red Real y 60 FPS
- **Material 3 Expressive + Modo Negro Puro AMOLED (`Theme.kt`, `ThemeStateHolder.kt`, `NextToolsMotion.kt`, `HardwareHealthSettingsCard.kt`):**
  - Nuevo ajuste persistente **«Negro puro AMOLED»** en *Equipo → Salud → Apariencia* con lienzo `#000000` en modo oscuro (conservando acentos vivos Material You y contraste nítido, sin afectar el modo claro) y curva física expresiva `expressiveSpatialSpec`.
- **Agrupación inteligente completa de notificaciones (`NotificationGroupCoordinator`, `SystemNotificationHelper`, `ProactiveNotificationPublisher`):**
  - Separa alertas preventivas/proactivas (`GROUP_KEY_ALERTS`) de resultados y reportes (`GROUP_KEY_RESULTS`) con resúmenes `InboxStyle` (hasta 5 líneas), `GROUP_ALERT_CHILDREN` para evitar doble sonido y limpieza automática de resúmenes huérfanos al quedar menos de 2 avisos activos.
- **Modo Escritorio Android 16 con ventanas redimensionables (`AndroidManifest.xml`, `MainActivity.kt`, `AdaptiveNavigationLayout.kt`, `GlassPrimitives.kt`, `Navigation.kt`):**
  - Habilitación de `android:resizeableActivity="true"` y `configChanges` sin destruir la actividad al redimensionar ventanas libres o plegables, incorporando clases de altura (`NextToolsWindowHeightClass`) y adaptación de escritorio hasta `1240 dp` en pantallas `≥ 1200 dp`.
- **Píldoras en vivo Android 16 (`Android16ProgressNotificationBuilder`, `AndroidManifest.xml`):**
  - Declaración de `POST_PROMOTED_NOTIFICATIONS`, consulta en vivo `canPostPromotedNotifications()`, promoción con `Notification.EXTRA_REQUEST_PROMOTED_ONGOING` y texto ultracorto `setShortCriticalText` (`≤ 7` caracteres) para escaneos activos, con respaldo automático a `Notification.ProgressStyle` sin interrupciones.
- **Diagnóstico real de red y bloqueo exacto a 60 FPS (`NetworkDiagnosticsProbes`, `QuickDeviceCheckCard`, `CircularRevealContainer`, `WhatsNewChangelogDialog`):**
  - Ping real al router (`ms`) en lugar de mostrar solo el enlace teórico Wi-Fi, velocidad real en `MB/s` + `Mbps` en la prueba de descarga y bloqueo exacto a 60 FPS (`withFrameNanos`) en el diálogo de novedades e índice de funciones.

---

## [2.9.8] — Compilación `38`

### Índice Completo de Funciones, Auditoría Wi-Fi en App y Limpieza Interna
- **Cartelera de novedades ampliada (`WhatsNewChangelogCatalog`, `WhatsNewChangelogDialog`, `WhatsNewTabsContent`, `AboutAndLegalSection`):**
  - 3 pestañas Material 3 (`Actual`, `Funciones`, `Historial`) con altura adaptable, etiquetas *Keep a Changelog* (`Nuevo`, `Mejora`, `Corrección`, `Seguridad`) y botón `✕` flotante sin fondo.
  - Función `entriesSince(lastSeenVersionCode, currentVersionCode)` para mostrar novedades acumuladas cuando el usuario salta varias versiones.
  - Pestaña **Funciones** alimentada directamente desde `QuickToolSearchCatalog` (fuente única de verdad) con salto directo en un toque a cada herramienta y botón permanente **«Novedades e índice de funciones»** en *Mi Equipo → Ficha → Acerca de NextTools y Legal*.
  - Salto directo desde `36` a `38` en este repositorio para actualizar limpiamente sobre la compilación local `37` (`v2.9.8`).
- **Auditoría Wi-Fi proactiva en la app (`WifiSecurityAuditDialog`, `TrustedWifiNetworksSection`, `ProactiveCheckRunner`):**
  - Diálogo claro con nivel de riesgo (`LOW`/`MEDIUM`/`HIGH`), recomendación práctica, señal en dBm, opción de escanear la red local y gestión desplegable de redes confiables (huellas SHA-256 truncadas).
- **Indicador dinámico Shizuku/Root, pulido del instalador APK y refactorización:**
  - Barra dinámica con transiciones fluidas (`NextToolsPrivilegeMotion`), cancelación cooperativa (`ensureActive()` + `CancellationException`) en `ExtendedDeviceTelemetryRepository`, blindaje `applicationContext` en `ResourceBudgetGovernor` y división modular para mantener margen holgado bajo `450` líneas y `25` funciones.

---

## [2.9.7] — Compilación `36`

### Corrección de Falsos Positivos en Escudo APK y Feedback Visual en Segundo Plano
- **Escudo APK sin auto-detección (`ApkTrackerSignatureScanner`):**
  - Las firmas ZIP y descriptores Dalvik se almacenan invertidos y se decodifican en ejecución para impedir que `classes.dex` de NextTools genere 15 falsos rastreadores al auto-auditarse (manteniendo intacta la detección real en APKs externos).
- **Monitor de Batería → Segundo plano (`BatteryPowerMonitorScreen`, `BatteryPowerMonitorDetailTabs`):**
  - Al tocar **Detener** o **Limitar 2º plano**, la tarjeta se atenúa suavemente (`alpha = 0.58f`), cambia la insignia a verde (**Detenida / Limitada / Optimizada**) y deshabilita el botón ya trabajado hasta pulsar **Volver a auditar**.
- **Instalador verificado (`ExternalApkInstallerControls`):**
  - Emite un mensaje flotante (`Snackbar`) inmediato confirmando si el paquete se instaló correctamente o explicando el motivo si se canceló o falló.

---

## [2.9.6] — Compilación `35`

### Instalador de Paquetes Verificado (`PackageInstaller.Session` + Split APKs + Aislamiento Play Store)
- **Verificador pre-instalación determinista (`ApkPreInstallVerifier`):**
  - Compara huellas `SHA-256` del certificado X.509 contra la app instalada (`FIRMA_COINCIDE`, `FIRMA_DIFERENTE_PELIGRO`, `CERTIFICADO_DEBUG`, `NUEVA_SIN_REFERENCIA`).
  - Detecta transiciones de versión (`INSTALACION_LIMPIA`, `ACTUALIZACION`, `REINSTALACION_IGUAL`, `DOWNGRADE_RIESGOSO`), `minSdkVersion`, librerías nativas `lib/<abi>/*.so` frente a `Build.SUPPORTED_ABIS`, archivos `.obb` no soportados y permisos sensibles añadidos en actualizaciones.
- **Instalador transaccional oficial (`ApkSessionInstallerEngine` + `ApkInstallStatusReceiver`):**
  - Soporta `.apk` individuales y contenedores divididos (`.apks`, `.apkm`, `.xapk`) en una sola sesión `PackageInstaller.Session` atómica con `fsync`, `USER_ACTION_REQUIRED` y `PACKAGE_SOURCE_LOCAL_FILE`.
  - Receptor explícito no exportado con `PendingIntent.FLAG_MUTABLE` (estándar Android 14–16), validación OWASP de que `Intent.EXTRA_INTENT` pertenezca al sistema y limpieza automática de `cacheDir/apk_stage/`.
- **Aislamiento para Google Play Store (`src/installer/AndroidManifest.xml`):**
  - `REQUEST_INSTALL_PACKAGES` vive únicamente en `src/installer/AndroidManifest.xml` y se excluye por completo al compilar con `-PplayStoreStrict=true`.
- **Pruebas y metadatos:** Nueva suite `PackageInstallerV296Test` y changelog `fastlane/metadata/android/es-ES/changelogs/35.txt`.

---

## [2.9.5] — Compilación `34`

### Apertura Universal de Archivos, Auditoría de `.apk` Externos y Estabilización del Asistente Proactivo
- **Integración completa con *"Abrir con..."* (`ACTION_VIEW`) y *Compartir* (`ACTION_SEND`):**
  - **Instaladores `.apk` (`application/vnd.android.package-archive`):** Nuevo motor `ExternalApkArchiveInspector` y tarjeta `ExternalApkAuditResultCard` en **Mi Equipo → Escudo** para inspeccionar permisos delicados, certificado de depuración, `targetSdk`, rastreadores y huella `SHA-256` de cualquier archivo `.apk` externo sin necesidad de instalarlo (con validación ZIP y borrado garantizado del archivo temporal).
  - **Imágenes (`image/*`) y documentos PDF (`application/pdf`):** Apertura directa desde cualquier gestor de archivos o galería hacia **Privacidad de Fotos** y **Caja PDF local**.
  - **Archivos `.txt` (`text/plain`, `content://`):** Lectura segura y acotada en `Dispatchers.IO` cumpliendo `StrictMode`, precargando textos cifrados `NX2:`/`NT1:` en **Claves y Mensajes** o enlaces en **QR / Barras**.
- **Estabilización y precisión del asistente proactivo (`ProactiveCheckRunner`, `ProactiveWifiRuntimeMonitor`, `ProactiveNotificationPublisher`):**
  - Ofrece analizar cualquier red Wi-Fi nueva a la que se conecte el equipo e incorpora la acción rápida **«Confiar en esta red»** (registro local LRU de hasta 32 huellas SHA-256 sin almacenar SSID, BSSID ni IPs en claro).
  - Respaldo determinista mediante propiedades de enlace (`LinkProperties`) para detectar cambios de red en Android 10–17 cuando el sistema oculta el SSID en segundo plano.
  - Monitor reactivo en memoria (`ConnectivityManager.NetworkCallback`, 0 % servicios persistentes) combinado con reprogramación segura en `JobScheduler` bajo latencia mínima obligatoria (`setMinimumLatency`) para evitar bucles de ejecución.
- **Buscador interno ampliado:** Indexación directa por formato y acción (`abrir apk`, `abrir pdf`, `abrir imagen`, `nx2`, `txt`, `wifi nueva`, `proactivo`).

---

## [2.9.4] — Compilación `33`

### NextTools Proactiva (`JobScheduler` Nativo) y Share Sheet Completo
- **Share Sheet con precarga automática (`PendingSharePayload`):**
  - Al compartir un PDF desde otra app se abre directamente en `NativePdfPageViewerDialog` y se detectan PDFs protegidos con contraseña (`/Encrypt`) de forma limpia sin bloquear ni exponer claves.
  - Al compartir una imagen se expande y analiza automáticamente en **Privacidad de Fotos**.
  - Al compartir un mensaje cifrado `NX2:` o `NT1:` se precarga automáticamente en **Claves y Mensajes**.
  - Al compartir un enlace o texto se audita automáticamente en **QR / Barras**.
  - Seguridad reforzada: solo se aceptan URIs `content://` (bloqueando `file://`) y el texto compartido se acota a `32 768` caracteres.
- **Cuidado proactivo ligero y opt-in (`ProactiveMonitorPolicy`, `ProactiveScheduler`, `NextToolsProactiveJobService`):**
  - Basado en `JobScheduler` nativo (*"despertar, revisar, avisar y apagarse"*), desactivado por defecto y con 2 interruptores independientes en *Equipo → Salud*.
  - Aviso discreto al conectarse a una red Wi-Fi nueva abierta (sin cifrado) o con señal débil (`<= -75 dBm`), comparando solo huellas SHA-256 truncadas sin almacenar SSID/BSSID.
  - Chequeo periódico silencioso cada `~12 h` (`setRequiresBatteryNotLow(true)`) para espacio libre bajo, batería caliente o apps nuevas con permisos riesgosos.
- **Pruebas y metadatos:** Nueva suite `ProactiveAndSharePreloadV294Test` y changelog `fastlane/metadata/android/es-ES/changelogs/33.txt`.

---

## [2.9.3] — Compilación `32`

### Ventana de Novedades Integrada («¿Qué hay de nuevo?») con Botón de Cerrar Flotante
- **Catálogo de novedades por versión (`WhatsNewChangelogCatalog`):**
  - Lógica pura y testable (`shouldShowWhatsNew` y `resolveForVersion`) que detecta automáticamente cuando el usuario actualiza a un nuevo `versionCode` y muestra las mejoras de esa versión una sola vez.
- **Diseño Material 3 / Liquid Glass (`WhatsNewChangelogDialog`):**
  - Cabecera degradada con insignia de versión, lista desplazable con etiquetas y botón principal *«¡Entendido!»*.
  - Botón de cerrar (`✕`) **flotante, ubicado fuera del contenedor y completamente sin fondo ni borde**, con área táctil accesible de `48.dp`.
- **Integración limpia (`MainActivity`):**
  - Lectura y guardado de `last_seen_version_code` en `Dispatchers.IO` (`SharedPreferences`), cumpliendo `StrictMode` y sin tocar el límite de `Navigation.kt`.
- **Pruebas y metadatos:** Nueva suite `WhatsNewChangelogTest` y changelog `fastlane/metadata/android/es-ES/changelogs/32.txt`.

---

## [2.9.2] — Compilación `31`

### Configuración Avanzada de Permisos Shizuku y Root (`su`) con Verificación de UID en Vivo
- **Comprobación de UID en tiempo de ejecución (`PrivilegeBridgeState`, `ShizukuPrivilegeBridge`):**
  - Captura y expone el UID real del proceso de NextTools (`Process.myUid()`), el UID en vivo de Shizuku (`Shizuku.getUid()`: `2000` ADB o `0` Root) y el UID verificado de Root (`uid 0` solo en compilación Power `-PenablePowerRoot=true`).
  - Nuevo helper `PrivilegeBridgeState.runtimeUidSummary()` para presentar los 3 UIDs en formato claro y legible.
- **Sección avanzada en Equipo → Salud (`HardwarePrivilegeCards`):**
  - Nuevo acordeón *"Configuración avanzada: permisos y UID en vivo"* con filas de **UID de NextTools**, **UID de Shizuku** y **UID de Root (su)** (en Estándar indica explícitamente *"Excluido en Estándar (Play / F-Droid)"* preservando aislamiento estricto) y botón **"Verificar UID ahora"**.
- **Pruebas y metadatos:** Prueba unitaria ampliada en `NextLevelFeaturesV291Test` y changelog `fastlane/metadata/android/es-ES/changelogs/31.txt`.

---

## [2.9.1] — Compilación `30`

### Hoja de Compartir Nativa, Detección Anti-Stalkerware y Contador de Bloqueos en Cortafuegos
- **Integración nativa con el sistema (`IncomingShareIntentResolver`, `AndroidManifest.xml`, `MainActivity`, `NextToolsViewModel`):**
  - NextTools ahora aparece en la hoja de compartir de Android (`ACTION_SEND` y `ACTION_VIEW`) para:
    - **Imágenes (`image/*`)** → enruta a *Herramientas → Utilidades* (*Privacidad de Fotos* EXIF).
    - **Documentos PDF (`application/pdf`)** → enruta a *Herramientas → Utilidades* (*Caja PDF local*).
    - **Texto o enlaces (`text/plain`)** → detecta automáticamente mensajes cifrados `NX2:` / `NT1:` hacia *Claves y Mensajes* o enlaces/textos hacia *QR / Barras*.
- **Escudo APK endurecido contra perfiles espía / rastreadores (`AppSecurityScannerRepository`):**
  - Nuevas reglas deterministas de alta precisión: combinación `SMS + Historial de llamadas + Ubicación en segundo plano` (+40 pts) y apps externas con `Micrófono + Ubicación en segundo plano` (+35 pts), manteniendo cero falsos positivos en apps cotidianas.
- **Transparencia en vivo del Cortafuegos local (`LocalFirewallState`, `LocalFirewallRepository`, `LocalFirewallVpnService`, `NetworkFirewallTab`):**
  - Contador atómico en RAM (`blockedPacketsCount`) actualizado sin sobrecargar CPU ni batería para mostrar cuántos paquetes fueron bloqueados en la sesión activa.
- **Higiene y pruebas:** Tamaño real R8 actualizado en `README.md` (`~2.42 MB`), nueva suite `NextLevelFeaturesV291Test` y changelog `fastlane/metadata/android/es-ES/changelogs/30.txt`.

---

## [2.9.0] — Compilación `29`

### Diagnóstico + Cura Guiada al 100 % y Mosaicos Accionables en Equipo → Salud
- **Motor determinista de cura (`DeviceHealthRemediationEngine`):**
  - Sincronizado punto por punto con `HumanInsightsEngine.evaluateDevice` (temperatura, RAM, almacenamiento y batería baja descargando) para explicar exactamente qué resta puntos y separar cuántos son recuperables ahora por software frente a factores físicos (enfriar `< 39.5 °C` o cargar).
  - Incorpora además recomendaciones preventivas accionables (cargador lento, hallazgos de *Escudo APK* y caché acumulada `>= 256 MB`).
- **Plan de Cura interactivo integrado en la tarjeta principal (`HealthCurePlanSection`, `HardwareHealthTab`, `HardwareScreen`):**
  - Banner táctil compacto *"¿Cómo llegar al 100 %? (+X pts)"* (o estado óptimo al `100 %` / recomendaciones preventivas) desplegable con un toque —también al tocar el anillo `HealthScoreRing`— con desglose `-X pts` y botones directos que ejecutan *Limpieza Rápida*, abren *Limpieza → Apps*, *Limpieza → Mayor caché*, *Escudo APK*, *Monitor de Energía* o *Ahorro de batería* del sistema.
- **Medición real Antes vs Después en Limpieza Rápida (`DeviceHealthRemediationEngine`, `HardwareMaintenanceViewModel`):**
  - Captura el estado real antes y después de optimizar, refresca el panel al instante e informa la mejora concreta (por ejemplo `Salud: 82 → 90 (+8 pts) • +360 MB RAM libres`) junto con los puntos físicos pendientes por calor o batería baja.
- **Scroll dirigido de Salud → Limpieza (`HardwareScreen`):**
  - Al tocar *RAM / Ver apps* o *Espacio / Ver mayor caché*, la sub-pestaña *Limpieza* desplaza automáticamente hasta *Aplicaciones* o *Caché y almacenamiento real* en lugar de quedarse arriba en *Modo Juegos*.
- **Mosaicos Bento accionables en Salud, Monitor de Energía y Red (`GlassPrimitives`, `HardwareHealthTab`, `BatteryPowerMonitorTabs`, `BatteryPowerMonitorScreen`, `NetworkScreen`, `NetworkProbesHelpers`):**
  - En *Salud*: *Batería* y *Temperatura* abren el Monitor de Energía; *RAM* abre *Limpieza → Apps*; *Espacio* abre *Limpieza → Mayor caché*.
  - En *Monitor de Energía*: *Reposo profundo* y *Segundo plano* abren la pestaña *Segundo plano*; *Procesador* abre *Procesador*; *Consumo actual* relanza la auditoría.
  - En *Red → Estado*: botones directos de cura (*Ajustes Wi-Fi*, *Probar calidad*, *Bloquear apps*) cuando no hay conexión, la señal Wi-Fi es débil (`< -70 dBm`) o el diagnóstico detecta inestabilidad, más mosaicos Wi-Fi accionables.
- **Pulido visual en Salud (`HardwareHealthTab`):**
  - *Aviso Preventivo* ahora incluye botón directo *"Revisar carga y temperatura"*, el nombre comercial del equipo permite hasta 2 líneas sin truncarse (`Xiaomi Redmi Note 10 Pro`), y las etiquetas de *Salud de Batería* se acortaron (*Capacidad*, *Estado físico*, *Ritmo de carga*) para mantener alineación de una sola línea.
- **Pruebas y metadatos:** Suite `HealthCurePlanV290Test` (`6` pruebas JVM) y changelog `fastlane/metadata/android/es-ES/changelogs/29.txt`.

---

## [2.8.4] — Compilación `28`

### Pantallas Más Aireadas (Opción B), Claves sin Recortes e Historial Lazy Incremental
- **Utilidades despejada (`SensorsTabsContent`, `PhotoExifPrivacyCard`, `PdfPrivacyToolboxCard`, `PasswordAndVaultCard`):**
  - *Sonómetro (dB)*, *Privacidad de Fotos*, *Caja PDF local* y *Claves y Mensajes* ahora se muestran como tarjetas `CollapsibleGlassCard` compactas cerradas por defecto en teléfono (abiertas en tablet o si el sonómetro está midiendo), evitando pantallas saturadas sin dejar zonas vacías abajo.
  - Aviso de clave Morse y fotosensibilidad oculto salvo cuando `SOS` o `Estrobo` están activos; notas Bento concisas (`Activa`, `165 Hz`, `Sin grabar`, `Solo en RAM`).
- **Claves y Mensajes Privados corregida (`PasswordAndVaultCryptoEngine`, `PasswordAndVaultCard`):**
  - Selector de 2 pestañas (`Crear clave` | `Proteger texto`), etiquetas cortas sin truncamiento (`Clave`, `Frase`, `PIN`), fila de fortaleza con separación limpia (`Máxima` / `Práct. imposible`), botones `Nueva clave` y `Copiar` lado a lado, `Slider` limpio sin 55 puntos en línea y chips plegados en *Personalizar caracteres / frase*.
- **Equipo → Salud más limpia (`HardwareHealthTab`):**
  - Se conserva el anillo `HealthScoreRing` con el nombre del equipo, *Guardar* pasa a botón discreto de icono arriba a la derecha, *Limpieza Rápida* y *Chequeo (10)* permanecen lado a lado, y los títulos Bento se acortan (`Batería`, `Temperatura`, `RAM`, `Espacio`).
- **Historial incremental verdadero en SQLite (`DiagnosticDatabase`, `RecordsHistoryViewModel`, `RecordsScreen`, `NavigationTabPages`):**
  - Carga inicial y por lotes de `25` registros usando cláusula `LIMIT offset,limit` en SQLite (`+1` fila para detectar páginas restantes sin `COUNT(*)` extra).
  - Paginación automática al hacer scroll (`rememberLazyListState` + `snapshotFlow`) y botón de respaldo *Cargar registros anteriores*.
- **Pruebas y metadatos:** Nuevas regresiones en `RecordsAndSearchPolishTest` y changelog `fastlane/metadata/android/es-ES/changelogs/28.txt`.

---

## [2.8.3] — Compilación `27`

### Historial en Cajones por Fecha, Búsqueda Optimizada y Barra Inferior Suave
- **Historial ordenado y acotado (`RecordsHistoryFilter`, `RecordsHistoryControls`, `RecordsScreen`):**
  - Agrupación automática por fecha local (*Hoy*, *Ayer* y `d MMM yyyy`) en cajones plegables (solo el día más reciente abierto al entrar, botón *Abrir todos / Plegar días*), con tope de `8` registros visibles por día y botón *Mostrar X más* para evitar pantallas infinitas.
  - Nuevo buscador interno por título, resumen, categoría, fecha y hora (sin distinguir tildes) y accesos rápidos de fecha (*Todas, Hoy, Ayer, 7 días, Fecha*).
  - Selector de fecha Material 3 blindado (`SelectableDates` + `yearRange`) que impide elegir años absurdos como `1940` o `2050`: solo permite fechas entre el primer registro guardado y hoy.
- **Buscador rápido de herramientas optimizado (`QuickToolSearchSheet`):**
  - Índice pre-normalizado sin tildes calculado una sola vez (`lazy`), expresión regular de espacios en caché y orden por relevancia (*título al inicio → título → subtítulo → palabra clave*).
- **Barra inferior más fluida (`NavigationBars`, `Navigation`):**
  - Corregido el salto brusco al ocultar/mostrar la barra inferior cuando el teléfono tiene **animaciones reducidas**: se sustituyó `tween(0)` por una transición suave de **`180 ms`** (`FastOutSlowInEasing`, desvanecimiento y mínima deriva vertical). En modo normal pasa a **`300 ms` al aparecer / `320 ms` al ocultarse** con desvanecimiento suave y mayor histéresis de scroll (`-56f` / `+40f`).
- **Pruebas y metadatos:** Nueva suite `RecordsAndSearchPolishTest` y changelog Fastlane `fastlane/metadata/android/es-ES/changelogs/27.txt`.

---

## [2.8.2] — Compilación `26`

### Corrección del Visor PDF Nativo
- **Visor PDF (`PdfPageViewerSession`, `PdfPrivacyToolboxCard`):**
  - Corregida la causa raíz de *«No se pudo renderizar esta página.»*: Android `PdfRenderer.Page.render()` exige estrictamente **`Bitmap.Config.ARGB_8888`**; usar `RGB_565` lanzaba `IllegalArgumentException` silenciosa. Se restauró `ARGB_8888` conservando la sesión persistente, la caché LRU de 3 páginas, el precargado adyacente, el modo oscuro y la eliminación de parpadeo.
  - Agregado `PdfRenderResult` con `errorDetail` + registro `Log.w("NextToolsPdfViewer", ...)` para mostrar en pantalla el motivo técnico exacto si un PDF dañado o restringido falla en el teléfono.
- **Pruebas (`PrivacyToolboxAndV280AuditTest`):** Nueva regresión que exige `Bitmap.Config.ARGB_8888`, prohíbe `Bitmap.Config.RGB_565` en `PdfPageViewerSession.kt` y valida `PdfPageCachePolicy.formatRenderError(...)`.
- **Preparación F-Droid / IzzyOnDroid / Play Store (`app/build.gradle.kts`, `fastlane/metadata/android/es-ES/*`, `PENDIENTE_EN_PC.md`):** Desactivado `dependenciesInfo` (`includeInApk = false`, `includeInBundle = false`) para compilaciones reproducibles, añadidos textos oficiales Fastlane en español (`v2.8.2 / 26`) y guía de pasos pendientes en PC.

---

## [2.8.1] — Compilación `25`

### Criptografía Multicapa, Interfaz Intuitiva, Visor PDF y Compilación Incremental
- **Claves y Mensajes Privados — Motor Multicapa «Doble Candado» (`MultiLayerVaultCipher` NX2 + `PasswordAndVaultCard` + `QuickToolSearchSheet`):**
  - Interfaz rediseñada en lenguaje 100 % cotidiano (cero tecnicismos ni referencias a marcas ajenas): modos *Clave segura / Palabras / PIN*, auto-detección de mensajes protegidos al pegarlos, opción de **Doble llave (extra)** y botón directo **Compartir**.
  - Motor criptográfico reforzado **`NX2`** (compatible de lectura con mensajes `NT1` previos): `PBKDF2-HMAC-SHA256` (`250 000` iteraciones) con sal CSPRNG de 24 bytes y mezcla HMAC opcional de la segunda llave, derivación de 3 subclaves independientes (`K_interna`, `K_externa`, `K_sello`), relleno aleatorio en bloques de 64 bytes que oculta la longitud real del mensaje, cifrado en cascada de doble capa (`AES-256-CBC` interno + `AES-256-GCM` externo con AAD) y sello `HMAC-SHA256` de compromiso de clave verificado en tiempo constante antes de descifrar.
- **Visor PDF sin parpadeo y optimizado para modo oscuro/60 FPS (`PdfPageViewerSession`, `PdfPrivacyToolboxCard`):**
  - Sesión persistente con único `PdfRenderer`, caché LRU de 3 páginas en `RGB_565` (mitad de RAM/ancho de banda GPU) y precarga automática de páginas vecinas.
  - Eliminación total del parpadeo al pasar de página (hoja siempre montada, altura estable de `430.dp`, botones sin parpadeo, reinicio de scroll y marco adaptable a modo oscuro).
- **Aceleración de compilación incremental en Gradle (`gradle.properties`, `settings.gradle.kts`, `libs.versions.toml`, `build.gradle.kts`, `app/build.gradle.kts`, `baselineprofile/build.gradle.kts`):**
  - Activación de `org.gradle.configuration-cache.parallel=true`, `org.gradle.vfs.watch=true`, `kotlin.incremental.useClasspathSnapshot=true`, `kotlin.compiler.execution.strategy=daemon`, `android.experimental.cacheCompileLibResources=true` y `android.r8.optimizedResourceShrinking=true`.
  - Filtros `releasesOnly()` en repositorios, aplicación declarativa de `detekt` sin `subprojects` ansioso, `providers.*` + validación de firma en `doFirst` (preservando la *Configuration Cache*), `buildFeatures` mínimos y limpieza de dependencias.
- **Remediaciones de auditoría forense y QA (`PasswordAndVaultCard`, `PdfPrivacyToolboxCard`, `PdfPrivacyToolboxEngine`, `AppContainer`, `FirewallPersistenceReceiver`, `AndroidManifest.xml`, `proguard-rules.pro`, `MainActivity`, `NextToolsViewModel`):**
  - Auto-limpieza de secretos en `ON_STOP`, topes de entrada, purga automática con confinamiento canónico de `cacheDir/shared_media/`, sanitización de `DISPLAY_NAME`, bloqueos atómicos `AtomicBoolean` con `try/finally`, cero `!!`, retiro de `LOCKED_BOOT_COMPLETED`, regla R8 para `FirewallPersistenceReceiver` y lista blanca + `runCatching` en `MainActivity`.

- **Gobernanza Open Source, Licencia `GPL-3.0` y preparación para donaciones (`LICENSE`, `NOTICE.md`, `TERMS_OF_SERVICE.md`, `SECURITY.md`, `CONTRIBUTING.md`, `CODE_OF_CONDUCT.md`, `.github/FUNDING.yml`, `.github/ISSUE_TEMPLATE/*`, `.github/PULL_REQUEST_TEMPLATE.md`, `AppLegalAndVersionCatalog.kt`, `README.md`):**
  - Incorporación del texto oficial íntegro **GNU General Public License v3.0 (`GPL-3.0`)** en `LICENSE` (100 % compatible con las dependencias Apache 2.0 / MIT documentadas en `NOTICE.md` y lista para GitHub/F-Droid).
  - Aviso explícito de protección del nombre **«NextTools»** e ícono oficial para compilaciones oficiales, plantillas estructuradas de Issues y Pull Requests en español, política de reporte privado de seguridad (`SECURITY.md`), insignia visual en `README.md`, revisión legal `2026.2` y plantilla `.github/FUNDING.yml` comentada lista para activar canales de apoyo voluntario sin enlaces rotos.

---

## [2.8.0] — Compilación `24`

### Añadido y Mejorado
- **Persistencia real del Cortafuegos local tras actualizaciones y reinicios (`FirewallPersistenceReceiver`, `LocalFirewallRepository`, `LocalFirewallVpnService`, `NetworkFirewallTab`):**
  - Guarda de forma persistente si el usuario dejó el bloqueo activo y restaura automáticamente las reglas al actualizar el APK (`MY_PACKAGE_REPLACED`), tras desbloquear después de un reinicio (`BOOT_COMPLETED`) o al abrir la app, junto con botón directo a *«VPN siempre activa»* en Ajustes de Android.
- **Caja de Herramientas PDF 100 % Local (`PdfPrivacyToolboxEngine` + `PdfPrivacyToolboxCard`):**
  - Visor nativo ligero sin publicidad ni librerías externas (`android.graphics.pdf.PdfRenderer` con navegación página por página) más auditor y limpiador forense de metadatos ocultos (`/Info` y XMP) preservando exactamente los offsets `xref`.
- **Generador de Contraseñas y Cifrado Local (`PasswordAndVaultCryptoEngine` + `PasswordAndVaultCard`):**
  - Generador 100 % offline respaldado por `SecureRandom` en 3 modos, copiado privado con auto-borrado a los 45 s (`EXTRA_IS_SENSITIVE`) y cifrado local autenticado.
- **Pulido de campo (UI, Hardware y Sensores):**
  - Filtros de aplicaciones en una sola fila horizontal deslizable (`LazyRow`), estimación de almacenamiento (`~UFS / eMMC`) y Bluetooth, detección de sensores de proximidad virtuales/ultrasónicos y guía rápida de 3 pasos para Shizuku sin Root.

---

## [2.7.0] — Compilación `22` / [2.7.1] — Compilación `23`

### Añadido y Mejorado (Pruebas de campo en dispositivos reales)
- **Inventario completo y explicado de sensores físicos (`SensorInventoryCatalog`):**
  - Se amplió la detección para mostrar todos los chips reportados por la placa (hasta 96 sensores, sin recorte a 16) agrupados en 5 categorías cotidianas (*Movimiento, Brújula/magnetismo, Luz/entorno, Bolsillo/SAR y Ayudantes del fabricante*) con explicación clara y lista técnica desplegable completa.
- **Escáner y Generador QR HD (`1024×1024 px`):**
  - Etiquetas cotidianas claras (*"QR y barras de productos"*, *"Enlaces falsos y VirusTotal"* sin texto truncado) y generación PNG sin pérdida a **1024×1024 px** con zona de silencio estándar ISO (`margin = 4`).
- **Metadatos y Privacidad de Fotos 100 % local (extracción precisa + borrado selectivo verificado):**
  - Renombrado a *"Metadatos y Privacidad de Fotos"* con soporte binario completo TIFF/EXIF/XMP (tipos `BYTE`, `UNDEFINED` y `SRATIONAL`: altitud GPS positiva/negativa, fecha/hora GPS UTC, zona horaria, números de serie/propietario de cámara, óptica/lente, `f/`/obturación/ISO/focal/EV, dimensiones EXIF, extracción local XMP y aclaración de etiquetas heredadas como *Picasa*).
  - Nuevo sanitizador binario sin pérdida **`PhotoExifSelectiveSanitizer`**: chips táctiles para elegir borrar **GPS**, **Cámara**, **Fecha** y/o **Software y otros** (sobrescritura local con `0x00` y recálculo CRC-32 en PNG) con re-auditoría automática antes/después (*Verificado localmente*).
- **Guía visual paso a paso de «Acceso de Uso / Ajustes restringidos» (Android 13–16 y Xiaomi MIUI/HyperOS):**
  - Tarjeta visual **`UsageAccessRestrictedGuideCard`** (`UsageAccessVisualGuideCatalog`) con 4 pasos numerados, selector de capa (**Android estándar / Samsung** vs **Xiaomi / Poco / Redmi** con autodetección por fabricante), rutas visuales del sistema y botones directos **«1. Info de NextTools»** y **«2. Acceso de Uso»**, abierta automáticamente en **Red → Consumo por app** cuando falta el permiso.
- **Radar Bluetooth BLE y Pruebas de Red mejorados:**
  - Corrección de recorte de texto en esquinas curvas en `BleDeviceRow`, 2 filtros táctiles (*Solo cerca (< 3 m)* y *Con nombre*), nota sobre rotación de MAC por privacidad y clasificación mejorada (Smart TV/Multimedia y Teléfono/Tablet/PC).
  - 5 servidores de prueba rápidos en 1 toque (*Cloudflare, Google, Quad9, GitHub, Wikipedia*) y guía cotidiana para *Tiempo de respuesta (Ping)* y *Sitio seguro (certificado HTTPS)*.
- **Snackbar flotante con cierre manual (`✕`), Material You extendido y ayudas cotidianas:**
  - Avisos globales flotantes redondeados (`NextToolsFloatingSnackbarHost`) con `SnackbarDuration.Long` y botón táctil `✕` de cierre manual.
  - Tinte dinámico sutil (`resolveEffectiveSurfaces`) de Material You sobre superficies Liquid Glass en Android 12+ preservando contraste y relieve.
  - Explicación clara en **Linterna SOS / Estrobo** (incluyendo aviso de fotosensibilidad) y renombrado claro de **Aviso de cargador lento (mínimo configurable)** en los ajustes de salud.

---

## [2.6.0] — Compilación `21`
- Pulido del mosaico rápido QR (`NextToolsQrTileService`), modos extra del Chequeo Técnico (`HardwareCheckExtraModes`), tarjetas de resultado QR y calibración de movimiento táctil (`NextToolsMotion`).

---

## [2.5.0] — Compilación `20`

### Añadido
- **Versionado visible y cumplimiento legal integral (Estándar Android / Google Play / F-Droid):**
  - Tarjeta **"Acerca de NextTools y Legal"** con versión visible (`v2.5.0 · Compilación 20`), edición (`Estándar` / `Power Root`), ID de paquete y botón para copiar datos de soporte.
  - Visor integrado 100 % offline de **Política de Privacidad**, **Términos y Condiciones**, **Transparencia de Permisos** y **Licencias de Código Abierto**.
  - **Divulgación Prominente obligatoria de `VpnService`** antes de solicitar el permiso VPN del sistema en el Cortafuegos Local.
  - Documentación legal raíz: `PRIVACY_POLICY.md`, `TERMS_OF_SERVICE.md`, `CHANGELOG.md` y `NOTICE.md` ampliado.
- **Resiliencia en Dispositivos Difíciles ("Design for Failure / Modo Guerra") y UX Educativa:**
  - Watchdogs automáticos para sensores mudos (`4 s`), GPS sin señal (`12 s` aviso / `30 s` pausa), QR oscuro o ilegible (`8 s` consejos / `45 s` pausa + respaldo a cámara frontal), micrófono en silencio plano (`5 s`) y disyuntor de linterna (`3` fallos / `10 min`).
  - Cadena de respaldo de 4 pasos para Mapas en equipos sin Google Maps (`geo:` → OpenStreetMap → compartir → portapapeles).
  - Acordeón educativo *"¿Para qué sirve cada sensor?"* en español cotidiano y **Chequeo Técnico** con pantalla dedicada de **Audio y Auricular de Llamada**, confirmación humana y estado **`No incluido`**.
- **Eficiencia energética estricta por sub-pestaña (`SubTabResourcePolicy`) y adaptación Material 3 para tablets/pantallas grandes (`AdaptiveTwoColumnCardPair`).**
- **Bloques A, B y C:** Generador QR offline, Privacidad de Fotos EXIF sin pérdida, Android 16 (NavigationRail, Atrás Predictivo, ADPF/ARR, `ProgressStyle`), Historial de Batería 7/30 días, Radar Bluetooth BLE cercano y Chequeo Técnico de 10 pruebas con rejilla táctil 4×6.

---

## [2.4.0] — Compilación `19`
- Telemetría profunda en 3 niveles (GPU OpenGL/Vulkan, velocidad de almacenamiento, consumo real de datos por app, auditoría profunda Shizuku Nivel 2 y lector Root aislado Nivel 3).
- Historial persistente del escáner QR con miniaturas locales, reputación segura en VirusTotal por SHA-256, destapador anti-SSRF y transiciones Material 3 Expressive.

## [2.3.x] — Compilaciones `16–18`
- Monitor dedicado de Batería, Consumo, Bloqueos de Reposo y Procesador.
- Gobernador adaptativo de memoria/temperatura (`ResourceBudgetGovernor`) y traducción total a lenguaje cotidiano (`HumanFriendlyLabels`).
- Frame pacing nativo a 120 FPS (Swappy) y Baseline Profiles + Macrobenchmark.
