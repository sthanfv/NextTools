package com.nexttools.app

import com.nexttools.app.core.share.IncomingShareIntentResolver
import com.nexttools.app.core.share.IncomingShareTarget
import com.nexttools.app.data.security.ApkPreInstallVerifier
import com.nexttools.app.data.security.ExternalApkArchiveInspector
import com.nexttools.app.data.security.SignatureTrustStatus
import com.nexttools.app.data.security.VersionTransitionStatus
import com.nexttools.app.ui.components.ExternalApkSystemHandoffPolicy
import com.nexttools.app.ui.components.QuickToolSearchCatalog
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pruebas unitarias JVM exhaustivas para el Instalador de Paquetes Verificado (v2.9.6 / Compilación 35):
 * - Comparación criptográfica X.509 (`FIRMA_COINCIDE` vs `FIRMA_DIFERENTE_PELIGRO` vs `CERTIFICADO_DEBUG`).
 * - Protección anti-downgrade y transiciones de versión.
 * - Compatibilidad física de `minSdk`, librerías nativas `lib/<abi>` y bloqueo de `.obb` antiguos.
 * - Diferencial de permisos sensibles agregados en actualizaciones.
 * - Traducción en español de todos los estados `PackageInstaller.STATUS_*`.
 * - Aislamiento estricto del permiso `REQUEST_INSTALL_PACKAGES` fuera de `src/main/AndroidManifest.xml`.
 */
class PackageInstallerV296Test {

  @Test
  fun evaluacionFirmaX509DetectaCoincidenciaSuplantacionYDebug() {
    val fpA = ApkPreInstallVerifier.computeCertSha256Fingerprint("cert-oficial-autor".toByteArray())
    val fpB = ApkPreInstallVerifier.computeCertSha256Fingerprint("cert-tercero-modificado".toByteArray())
    assertTrue(fpA.contains(':'))
    assertFalse(fpA == fpB)

    assertEquals(
      SignatureTrustStatus.FIRMA_COINCIDE,
      ApkPreInstallVerifier.evaluateSignatureTrust(setOf(fpA), setOf(fpA), isDebugSigned = false, isAlreadyInstalled = true),
    )
    assertEquals(
      SignatureTrustStatus.FIRMA_DIFERENTE_PELIGRO,
      ApkPreInstallVerifier.evaluateSignatureTrust(setOf(fpB), setOf(fpA), isDebugSigned = false, isAlreadyInstalled = true),
    )
    assertEquals(
      SignatureTrustStatus.CERTIFICADO_DEBUG,
      ApkPreInstallVerifier.evaluateSignatureTrust(setOf(fpA), emptySet(), isDebugSigned = true, isAlreadyInstalled = false),
    )
    assertEquals(
      SignatureTrustStatus.NUEVA_SIN_REFERENCIA,
      ApkPreInstallVerifier.evaluateSignatureTrust(setOf(fpA), emptySet(), isDebugSigned = false, isAlreadyInstalled = false),
    )
    assertEquals(
      SignatureTrustStatus.SIN_CERTIFICADO,
      ApkPreInstallVerifier.evaluateSignatureTrust(emptySet(), setOf(fpA), isDebugSigned = false, isAlreadyInstalled = true),
    )
  }

  @Test
  fun transicionDeVersionYPermisosNuevosFuncionanConPrecision() {
    assertEquals(VersionTransitionStatus.INSTALACION_LIMPIA, ApkPreInstallVerifier.evaluateVersionTransition(10L, null))
    assertEquals(VersionTransitionStatus.ACTUALIZACION, ApkPreInstallVerifier.evaluateVersionTransition(35L, 34L))
    assertEquals(VersionTransitionStatus.REINSTALACION_IGUAL, ApkPreInstallVerifier.evaluateVersionTransition(34L, 34L))
    assertEquals(VersionTransitionStatus.DOWNGRADE_RIESGOSO, ApkPreInstallVerifier.evaluateVersionTransition(33L, 34L))

    val added =
      ApkPreInstallVerifier.computeNewlyAddedPermissions(
        candidateSensitivePermissions = listOf("Micrófono", "Leer SMS / códigos OTP", "Ubicación en segundo plano"),
        installedSensitivePermissions = listOf("Micrófono"),
      )
    assertEquals(listOf("Leer SMS / códigos OTP", "Ubicación en segundo plano"), added)
  }

  @Test
  fun compatibilidadAbiSdkYObbBloqueaPaquetesIncompatibles() {
    val abis =
      ApkPreInstallVerifier.extractNativeAbisFromZipEntries(
        sequenceOf("AndroidManifest.xml", "lib/arm64-v8a/libcrypto.so", "lib/x86_64/libtest.so", "lib/desconocida/foo.so"),
      )
    assertEquals(setOf("arm64-v8a", "x86_64"), abis)

    val ok =
      ApkPreInstallVerifier.evaluateHardwareCompatibility(
        minSdk = 26,
        targetSdk = 36,
        deviceSdk = 35,
        apkNativeAbis = setOf("arm64-v8a"),
        deviceSupportedAbis = listOf("arm64-v8a", "armeabi-v7a"),
      )
    assertTrue(ok.isCompatibleWithDevice)
    assertNull(ok.blockingReason)

    val badSdk =
      ApkPreInstallVerifier.evaluateHardwareCompatibility(
        minSdk = 36,
        targetSdk = 36,
        deviceSdk = 33,
        apkNativeAbis = emptySet(),
        deviceSupportedAbis = listOf("arm64-v8a"),
      )
    assertFalse(badSdk.isCompatibleWithDevice)
    assertNotNull(badSdk.blockingReason)

    val badAbi =
      ApkPreInstallVerifier.evaluateHardwareCompatibility(
        minSdk = 26,
        targetSdk = 36,
        deviceSdk = 34,
        apkNativeAbis = setOf("x86_64"),
        deviceSupportedAbis = listOf("arm64-v8a"),
      )
    assertFalse(badAbi.isCompatibleWithDevice)
    assertTrue(badAbi.blockingReason.orEmpty().contains("procesador", ignoreCase = true))

    val hasObb =
      ApkPreInstallVerifier.evaluateHardwareCompatibility(
        minSdk = 26,
        targetSdk = 36,
        deviceSdk = 34,
        apkNativeAbis = setOf("arm64-v8a"),
        deviceSupportedAbis = listOf("arm64-v8a"),
        hasUnsupportedObbFiles = true,
      )
    assertFalse(hasObb.isCompatibleWithDevice)
    assertTrue(hasObb.blockingReason.orEmpty().contains("obb", ignoreCase = true))
  }

  @Test
  fun traduccionEstadosPackageInstallerYSoporteSplitApk() {
    assertTrue(
      ApkPreInstallVerifier.translateInstallerStatusToSpanish(ApkPreInstallVerifier.STATUS_SUCCESS)
        .contains("completada", ignoreCase = true),
    )
    assertTrue(
      ApkPreInstallVerifier.translateInstallerStatusToSpanish(ApkPreInstallVerifier.STATUS_FAILURE_CONFLICT)
        .contains("firma", ignoreCase = true),
    )
    assertTrue(
      ApkPreInstallVerifier.translateInstallerStatusToSpanish(
        ApkPreInstallVerifier.STATUS_FAILURE,
        "INSTALL_FAILED_VERSION_DOWNGRADE",
      ).contains("downgrade", ignoreCase = true),
    )

    assertEquals("juego.xapk", ExternalApkArchiveInspector.sanitizeApkDisplayName("../../juego.xapk"))
    assertEquals("suite.apks", ExternalApkArchiveInspector.sanitizeApkDisplayName("suite.apks"))
    assertEquals("paquete.apkm", ExternalApkArchiveInspector.sanitizeApkDisplayName("paquete.apkm"))

    val apkm = IncomingShareIntentResolver.resolve(IncomingShareIntentResolver.ACTION_VIEW, IncomingShareIntentResolver.MIME_APKM_BUNDLE)
    val xapk = IncomingShareIntentResolver.resolve(IncomingShareIntentResolver.ACTION_SEND, IncomingShareIntentResolver.MIME_XAPK_BUNDLE)
    assertEquals(IncomingShareTarget.APK_ARCHIVE, apkm?.target)
    assertEquals(IncomingShareTarget.APK_ARCHIVE, xapk?.target)
  }

  @Test
  fun aislamientoPermisoInstaladorProguardYBuscadorInterno() {
    val root = generateSequence(File(".").absoluteFile) { it.parentFile }
      .first { File(it, "app/src/main/AndroidManifest.xml").exists() }

    val mainManifest = File(root, "app/src/main/AndroidManifest.xml").readText()
    assertFalse(
      "REQUEST_INSTALL_PACKAGES no debe ir en src/main/AndroidManifest.xml para preservar -PplayStoreStrict=true",
      mainManifest.contains("android.permission.REQUEST_INSTALL_PACKAGES"),
    )
    assertTrue(mainManifest.contains("ApkInstallStatusReceiver"))
    assertTrue(mainManifest.contains("application/vnd.apkm"))
    assertTrue(mainManifest.contains("application/xapk-package-archive"))

    val installerManifest = File(root, "app/src/installer/AndroidManifest.xml").readText()
    assertTrue(installerManifest.contains("android.permission.REQUEST_INSTALL_PACKAGES"))

    val proguard = File(root, "app/proguard-rules.pro").readText()
    assertTrue(proguard.contains("com.nexttools.app.service.ApkInstallStatusReceiver"))

    assertTrue(QuickToolSearchCatalog.filter("xapk").any { it.id == "apk_auditor" })
    assertTrue(QuickToolSearchCatalog.filter("instalar apk").any { it.id == "apk_auditor" })
  }

  @Test
  fun escanerRastreadoresNoSeAutoDetectaEnSuPropioDex() {
    val root = generateSequence(File(".").absoluteFile) { it.parentFile }
      .first { File(it, "app/src/main/AndroidManifest.xml").exists() }
    val scannerSource =
      File(root, "app/src/main/kotlin/com/nexttools/app/data/security/ApkTrackerSignatureScanner.kt").readText()
    assertFalse(
      "No debe incluir literales contiguos Lcom/appsflyer/ en classes.dex",
      scannerSource.contains("\"Lcom/appsflyer/\""),
    )
    assertFalse(
      "No debe incluir literales contiguos com/facebook/appevents/ en classes.dex",
      scannerSource.contains("\"com/facebook/appevents/\""),
    )
    assertEquals(
      "Meta SDK",
      com.nexttools.app.data.security.ApkTrackerSignatureScanner.matchTrackerInApkEntry(
        "com/facebook/appevents/AppEventsLogger.class",
      ),
    )
    assertEquals(
      "AppsFlyer",
      com.nexttools.app.data.security.ApkTrackerSignatureScanner.matchTrackerInApkEntry(
        "appsflyer.properties",
      ),
    )
  }

  @Test
  fun escapeAlInstaladorDelSistemaYAclaracionVirusTotal() {
    assertTrue(
      ExternalApkSystemHandoffPolicy.canLaunchSystemInstaller(
        "content://com.android.providers.downloads.documents/document/42",
      ),
    )
    assertFalse(ExternalApkSystemHandoffPolicy.canLaunchSystemInstaller(null))
    assertFalse(ExternalApkSystemHandoffPolicy.canLaunchSystemInstaller("   "))
    assertFalse(ExternalApkSystemHandoffPolicy.canLaunchSystemInstaller("file:///sdcard/Download/app.apk"))
    assertFalse(ExternalApkSystemHandoffPolicy.canLaunchSystemInstaller("https://example.com/app.apk"))

    assertEquals(
      IncomingShareIntentResolver.MIME_ANDROID_APK,
      ExternalApkSystemHandoffPolicy.resolveSystemInstallerMimeType("app.apk", isSplitBundle = false),
    )
    assertEquals(
      IncomingShareIntentResolver.MIME_APKM_BUNDLE,
      ExternalApkSystemHandoffPolicy.resolveSystemInstallerMimeType("paquete.apkm", isSplitBundle = true),
    )
    assertEquals(
      IncomingShareIntentResolver.MIME_XAPK_BUNDLE,
      ExternalApkSystemHandoffPolicy.resolveSystemInstallerMimeType("juego.xapk", isSplitBundle = true),
    )
    assertEquals(
      IncomingShareIntentResolver.MIME_ANDROID_APK,
      ExternalApkSystemHandoffPolicy.resolveSystemInstallerMimeType("split.apks", isSplitBundle = true),
    )
    assertEquals(
      "package:com.nexttools.app",
      ExternalApkSystemHandoffPolicy.buildAppDetailsPackageUri(" com.nexttools.app "),
    )

    assertEquals("Abrir con instalador del sistema", ExternalApkSystemHandoffPolicy.SYSTEM_INSTALLER_BUTTON_LABEL)
    assertEquals("Elegir instalador", ExternalApkSystemHandoffPolicy.SYSTEM_INSTALLER_CHOOSER_TITLE)
    assertTrue(ExternalApkSystemHandoffPolicy.VIRUSTOTAL_PRIVACY_NOTE.contains("Item not found"))
    assertTrue(ExternalApkSystemHandoffPolicy.VIRUSTOTAL_PRIVACY_NOTE.contains("no sube tu archivo por privacidad"))
    assertTrue(ExternalApkSystemHandoffPolicy.DEFAULT_APP_HINT_TEXT.contains("Borrar valores predeterminados"))

    val root = generateSequence(File(".").absoluteFile) { it.parentFile }
      .first { File(it, "app/src/main/AndroidManifest.xml").exists() }
    val controlsSource =
      File(root, "app/src/main/kotlin/com/nexttools/app/ui/components/ExternalApkInstallerControls.kt").readText()
    val cardSource =
      File(root, "app/src/main/kotlin/com/nexttools/app/ui/components/ExternalApkAuditCard.kt").readText()
    val inspectorSource =
      File(root, "app/src/main/kotlin/com/nexttools/app/data/security/ExternalApkArchiveInspector.kt").readText()

    assertTrue(controlsSource.contains("Intent.createChooser("))
    assertTrue(controlsSource.contains("Intent.EXTRA_EXCLUDE_COMPONENTS"))
    assertTrue(controlsSource.contains("Intent.FLAG_GRANT_READ_URI_PERMISSION"))
    assertTrue(controlsSource.contains("Settings.ACTION_APPLICATION_DETAILS_SETTINGS"))
    assertFalse(controlsSource.contains("RoundedCornerShape("))

    assertTrue(cardSource.contains("ExternalApkSystemHandoffPolicy.VIRUSTOTAL_PRIVACY_NOTE"))
    assertTrue(cardSource.contains("ExternalApkSystemInstallerEscapeSection("))
    assertFalse(cardSource.contains("RoundedCornerShape("))

    assertTrue(inspectorSource.contains("sourceUriString ="))
  }

  @Test
  fun blindajeCorrutinasYEstadoInstaladorApkPrevieneFugas() {
    val root = generateSequence(File(".").absoluteFile) { it.parentFile }
      .first { File(it, "app/src/main/AndroidManifest.xml").exists() }

    val inspectorSource =
      File(root, "app/src/main/kotlin/com/nexttools/app/data/security/ExternalApkArchiveInspector.kt").readText()
    val engineSource =
      File(root, "app/src/main/kotlin/com/nexttools/app/data/security/ApkSessionInstallerEngine.kt").readText()
    val vmSource =
      File(root, "app/src/main/kotlin/com/nexttools/app/ui/viewmodel/StorageAndSecurityViewModel.kt").readText()
    val controlsSource =
      File(root, "app/src/main/kotlin/com/nexttools/app/ui/components/ExternalApkInstallerControls.kt").readText()
    val cardSource =
      File(root, "app/src/main/kotlin/com/nexttools/app/ui/components/ExternalApkAuditCard.kt").readText()

    assertTrue("Inspector debe propagar CancellationException", inspectorSource.contains("catch (cancelled: CancellationException)"))
    assertTrue("Motor de sesión debe propagar CancellationException", engineSource.contains("catch (cancelled: CancellationException)"))
    assertTrue("Motor de sesión debe reiniciar estado al cancelar", engineSource.contains("resetSessionState()"))

    assertTrue("ViewModel debe rastrear apkInstallJob", vmSource.contains("private var apkInstallJob: Job? = null"))
    assertTrue("ViewModel debe evitar sesiones duplicadas", vmSource.contains("if (apkInstallJob?.isActive == true) return"))
    assertTrue(
      "ViewModel debe limpiar temporales al destruirse",
      vmSource.contains("if (!ApkSessionInstallerEngine.sessionState.value.isInstalling)"),
    )
    assertTrue(
      "ViewModel debe reiniciar isInspectingExternalApk y externalApkAudit en onCleared",
      vmSource.contains("isInspectingExternalApk = false, externalApkAudit = null"),
    )

    assertTrue("Controles deben usar applicationContext en DisposableEffect", controlsSource.contains("context.applicationContext"))
    assertTrue("Controles deben usar rememberUpdatedState(onNotify)", controlsSource.contains("rememberUpdatedState(onNotify)"))
    assertTrue("Controles deben deduplicar avisos con rememberSaveable", controlsSource.contains("lastNotifiedSessionKey"))

    assertTrue(
      "Tarjeta APK debe obtener ClipboardManager desde applicationContext",
      cardSource.contains("context.applicationContext.getSystemService(Context.CLIPBOARD_SERVICE)"),
    )
    assertFalse(
      "Tarjeta APK no debe llamar getSystemService directamente sobre Activity context",
      cardSource.contains("context.getSystemService(Context.CLIPBOARD_SERVICE)"),
    )
  }
}
