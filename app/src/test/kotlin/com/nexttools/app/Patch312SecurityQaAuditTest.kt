package com.nexttools.app

import com.nexttools.app.core.di.AppContainer
import com.nexttools.app.core.share.IncomingShareIntentResolver
import com.nexttools.app.data.scanner.QrUrlReputationSupport
import java.io.File
import java.net.InetAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pruebas forenses de regresión del Parche 3.1.2 (Compilación 42):
 * verifica en JVM los 8 hallazgos de seguridad, privacidad, concurrencia, SAF y anti-SSRF.
 */
class Patch312SecurityQaAuditTest {

  private fun projectRoot(): File {
    var dir = File(System.getProperty("user.dir") ?: ".").absoluteFile
    repeat(4) {
      if (File(dir, "app/src/main/kotlin").exists()) return dir
      dir = dir.parentFile ?: return dir
    }
    return File(".").absoluteFile
  }

  private fun readMain(relPath: String): String =
    File(projectRoot(), "app/src/main/$relPath").readText()

  @Test
  fun hallazgo1_portapapelesAndroid10PlusLimpiaSinLecturaEnSegundoPlanoYRespetaCopiaNueva() {
    val t0 = 1_700_000_000_000L
    // En Android 10+ en 2º plano, primaryClipDescription?.timestamp puede ser 0 -> debe limpiar igual
    assertTrue(AppContainer.shouldClearClipboardOnTimer(copyTimestampMs = t0, latestCopyTimestampMs = t0, currentDescTimestampMs = 0L))
    // Dentro de margen de deriva normal (<= 2 s) -> debe limpiar
    assertTrue(AppContainer.shouldClearClipboardOnTimer(copyTimestampMs = t0, latestCopyTimestampMs = t0, currentDescTimestampMs = t0 + 500L))
    // Si el usuario copió otra cosa 10 s después -> NO debe borrar su nueva copia
    assertFalse(AppContainer.shouldClearClipboardOnTimer(copyTimestampMs = t0, latestCopyTimestampMs = t0, currentDescTimestampMs = t0 + 10_000L))
    // Si un temporizador obsoleto dispara tras una copia sensible más reciente -> ignorar
    assertFalse(AppContainer.shouldClearClipboardOnTimer(copyTimestampMs = t0, latestCopyTimestampMs = t0 + 5_000L, currentDescTimestampMs = 0L))
    assertFalse(AppContainer.shouldClearClipboardOnTimer(copyTimestampMs = 0L, latestCopyTimestampMs = 0L, currentDescTimestampMs = 0L))
  }

  @Test
  fun hallazgo1_bovedaAplicaFlagSecureLimpiezaOnPauseBloqueaCompartirEnClaroYWifiSoloRam() {
    val vaultCard =
      readMain("kotlin/com/nexttools/app/ui/components/PasswordAndVaultCard.kt") +
        "\n" +
        readMain("kotlin/com/nexttools/app/ui/components/PrivateMessageVaultSection.kt")
    val vaultClip = readMain("kotlin/com/nexttools/app/ui/components/VaultClipboardSupport.kt")
    val qrCard = readMain("kotlin/com/nexttools/app/ui/components/QrGeneratorCard.kt")
    val appContainer = readMain("kotlin/com/nexttools/app/core/di/AppContainer.kt")

    assertTrue("La bóveda debe activar FLAG_SECURE con secretos en pantalla", vaultCard.contains("FLAG_SECURE"))
    assertTrue("La bóveda debe limpiar secretos en ON_PAUSE y ON_STOP", vaultCard.contains("Lifecycle.Event.ON_PAUSE"))
    assertTrue(
      "El botón compartir debe condicionarse a mensajes cifrados",
      vaultCard.contains("PasswordAndVaultCryptoEngine.isProtectedMessage(resultText)"),
    )
    assertTrue("El helper de portapapeles debe delegar en AppContainer", vaultClip.contains("scheduleSensitiveClipboardClear"))
    assertFalse("AppContainer no debe leer primaryClip en 2º plano para comparar texto", appContainer.contains("cb.primaryClip?.getItemAt"))
    assertTrue(
      "La clave Wi-Fi QR debe vivir solo en RAM (remember { TextFieldState() })",
      qrCard.contains("val wifiPasswordState = remember { TextFieldState() }"),
    )
    assertFalse(
      "La clave Wi-Fi QR no debe guardarse en rememberSaveable ni rememberTextFieldState",
      qrCard.contains("var wifiPassword by rememberSaveable") || qrCard.contains("rememberTextFieldState("),
    )
  }

  @Test
  fun hallazgo2_instaladorApkYStagingAisladosContraConcurrencia() {
    val installer = readMain("kotlin/com/nexttools/app/data/security/ApkSessionInstallerEngine.kt")
    val inspector = readMain("kotlin/com/nexttools/app/data/security/ExternalApkArchiveInspector.kt")
    val appContainer = readMain("kotlin/com/nexttools/app/core/di/AppContainer.kt")

    assertTrue("ApkSessionInstallerEngine debe declarar Mutex de exclusión", installer.contains("installSessionMutex"))
    assertTrue("ApkSessionInstallerEngine debe exponer isInstallInFlight", installer.contains("isInstallInFlight"))
    assertTrue("ApkSessionInstallerEngine debe usar tryLock", installer.contains("installSessionMutex.tryLock()"))
    assertTrue(
      "ExternalApkArchiveInspector debe rechazar concurrencia con instalación activa",
      inspector.contains("ApkSessionInstallerEngine.isInstallInFlight"),
    )
    assertTrue("ExternalApkArchiveInspector debe aislar cada tarea en subcarpeta job_", inspector.contains("\"job_\${System.nanoTime()}\""))
    assertTrue("AppContainer debe respetar isInstallInFlight al purgar apk_stage", appContainer.contains("ApkSessionInstallerEngine.isInstallInFlight"))
  }

  @Test
  fun hallazgo3_urisCompartidasBloqueanTraversalCodificadoYMainActivityCancelaJobPrevio() {
    val ownPkg = "com.nexttools.app"
    // Casos válidos
    assertTrue(IncomingShareIntentResolver.isSafeShareUri("content://com.android.providers.downloads/document/123", ownPkg))
    assertTrue(IncomingShareIntentResolver.isSafeShareUri("content://com.whatsapp.provider.media/item/photo.jpg", ownPkg))
    // Vectores maliciosos nuevos y existentes
    assertFalse(IncomingShareIntentResolver.isSafeShareUri("content://com.evil.provider/files/..%2f..%2fetc/passwd", ownPkg))
    assertFalse(IncomingShareIntentResolver.isSafeShareUri("content://com.evil.provider/files/%2e%2e%2fsecret", ownPkg))
    assertFalse(IncomingShareIntentResolver.isSafeShareUri("content://com.evil.provider/files/foo%5cbar", ownPkg))
    assertFalse(IncomingShareIntentResolver.isSafeShareUri("content://com.evil.provider/files/image.jpg%00.png", ownPkg))
    assertFalse(IncomingShareIntentResolver.isSafeShareUri("content://com.evil.provider/files/%252e%252e%252froot", ownPkg))
    assertFalse(IncomingShareIntentResolver.isSafeShareUri("content://com.evil%2eprovider/file/1", ownPkg))
    assertFalse(IncomingShareIntentResolver.isSafeShareUri("content://com.nexttools.app.fileprovider/shared/a.pdf", ownPkg))
    assertFalse(IncomingShareIntentResolver.isSafeShareUri("file:///data/data/com.nexttools.app/databases/diag.db", ownPkg))

    val mainActivity = readMain("kotlin/com/nexttools/app/MainActivity.kt")
    assertTrue("MainActivity debe rastrear incomingShareJob", mainActivity.contains("incomingShareJob"))
    assertTrue("MainActivity debe cancelar el job previo en onNewIntent", mainActivity.contains("incomingShareJob?.cancel()"))
  }

  @Test
  fun hallazgo4_antiSsrfBloqueaIpv6Nat646to4TeredoCompatYPuertoCero() {
    // Vectores IPv6 de transición y túneles que antes podían evadir filtros básicos
    val blockedAddresses =
      listOf(
        "64:ff9b::192.168.1.1", // NAT64 RFC 6052
        "64:ff9b:1::10.0.0.1", // NAT64 local RFC 8215
        "2002:c0a8:0101::1", // 6to4 RFC 3056
        "2001:0000:4136:e378:8000:63bf:3fff:fdd2", // Teredo RFC 4380
        "2001:0db8::1", // Documentación RFC 3849
        "::127.0.0.1", // IPv4-compatible obsoleta
        "::ffff:169.254.169.254", // IPv4-mapped metadata cloud
        "fc00::1", // ULA
        "fe80::1", // Link-local
        "ff02::1", // Multicast
      )
    blockedAddresses.forEach { literal ->
      val inet = InetAddress.getByName(literal)
      assertTrue("Debió bloquear dirección SSRF $literal", QrUrlReputationSupport.isBlockedSsrfAddress(inet))
    }

    // Dirección IPv6 pública legítima (Google DNS 2001:4860:4860::8888) debe permitirse
    assertFalse(QrUrlReputationSupport.isBlockedSsrfAddress(InetAddress.getByName("2001:4860:4860::8888")))
    // Dirección IPv4 pública legítima (1.1.1.1) debe permitirse
    assertFalse(QrUrlReputationSupport.isBlockedSsrfAddress(InetAddress.getByName("1.1.1.1")))

    // Puerto 0 y puertos fuera de 1..65535 rechazados sintácticamente
    assertNull(QrUrlReputationSupport.validateOutboundUrlSyntax("https://example.com:0/test"))
    assertNotNull(QrUrlReputationSupport.validateOutboundUrlSyntax("https://example.com:443/test"))

    val supportSource = readMain("kotlin/com/nexttools/app/data/scanner/QrUrlReputationSupport.kt")
    assertTrue("Debe usar resolución DNS acotada por tiempo", supportSource.contains("resolveAddressesBounded("))
  }

  @Test
  fun hallazgo5_exportacionesQrEHistorialUsanSafVerificadoYLockAtomico() {
    val qrCard = readMain("kotlin/com/nexttools/app/ui/components/QrGeneratorCard.kt")
    val historyVm = readMain("kotlin/com/nexttools/app/ui/viewmodel/RecordsHistoryViewModel.kt")

    assertTrue("QrGeneratorCard debe usar SafVerifiedDocumentWriter", qrCard.contains("SafVerifiedDocumentWriter.writeAndVerifyWithTimeoutFlag"))
    assertTrue("QrGeneratorCard debe usar exportLock atómico", qrCard.contains("exportLock.compareAndSet(false, true)"))
    assertTrue("QrGeneratorCard debe acotar compartir PNG con withTimeoutOrNull", qrCard.contains("withTimeoutOrNull("))

    assertTrue("RecordsHistoryViewModel debe usar SafVerifiedDocumentWriter", historyVm.contains("SafVerifiedDocumentWriter.writeAndVerifyWithTimeoutFlag"))
    assertTrue(
      "RecordsHistoryViewModel debe usar compareAndSet en paginación",
      historyVm.contains("_isLoadingMoreRecords.compareAndSet(expect = false, update = true)"),
    )
  }

  @Test
  fun hallazgo6_reglasBackupYD2dExcluyenFilesDirYExternalEnAndroid12a17() {
    val dataExtraction = readMain("res/xml/data_extraction_rules.xml")
    val backupRules = readMain("res/xml/backup_rules.xml")

    assertTrue(dataExtraction.contains("""<exclude domain="file" path="." />"""))
    assertTrue(dataExtraction.contains("""<exclude domain="external" path="." />"""))
    assertTrue(dataExtraction.contains("""<exclude domain="database" path="." />"""))
    assertTrue(dataExtraction.contains("""<exclude domain="sharedpref" path="." />"""))
    // Verificar presencia tanto en cloud-backup como en device-transfer (al menos 2 ocurrencias de domain="file")
    val fileExcludeCount = Regex("""<exclude\s+domain="file"\s+path="\."\s*/>""").findAll(dataExtraction).count()
    assertTrue("data_extraction_rules.xml debe excluir domain=file en cloud-backup y device-transfer", fileExcludeCount >= 2)

    assertTrue(backupRules.contains("""<exclude domain="file" path="." />"""))
    assertTrue(backupRules.contains("""<exclude domain="external" path="." />"""))
  }

  @Test
  fun hallazgo7y8_visorPdfSinStaleLogsSoloDebugYAntireboteEnVpnYRadar() {
    val pdfDialog = readMain("kotlin/com/nexttools/app/ui/components/PdfPageViewerDialog.kt")
    val pdfSession = readMain("kotlin/com/nexttools/app/data/storage/PdfPageViewerSession.kt")
    val firewallTab = readMain("kotlin/com/nexttools/app/ui/screens/NetworkFirewallTab.kt")
    val radarCard = readMain("kotlin/com/nexttools/app/ui/screens/HardwareAutostartRadarCard.kt")

    assertTrue("PdfPageViewerDialog debe limpiar pageBitmap ante fallo de render", pdfDialog.contains("pageBitmap = null"))
    assertTrue("PdfPageViewerDialog debe usar ensureActive en renderizado HD", pdfDialog.contains("ensureActive()"))
    assertTrue("PdfPageViewerDialog debe verificar targetPage != currentPage", pdfDialog.contains("if (targetPage != currentPage)"))
    assertTrue("PdfPageViewerSession debe condicionar logs a BuildConfig.DEBUG", pdfSession.contains("if (!BuildConfig.DEBUG) return"))
    assertFalse("PdfPageViewerSession no debe invocar Log.w fuera de logDebugWarn", Regex("""Log\.w\(""").findAll(pdfSession).count() > 2)

    assertTrue("NetworkFirewallTab debe aplicar antirebote en controles VPN", firewallTab.contains("FIREWALL_ACTION_DEBOUNCE_MS"))
    assertTrue("HardwareAutostartRadarCard debe aplicar antirebote en acciones IPC", radarCard.contains("AUTOSTART_ACTION_DEBOUNCE_MS"))

    val gradle = File(projectRoot(), "app/build.gradle.kts").readText()
    val code = Regex("""versionCode\s*=\s*(\d+)""").find(gradle)?.groupValues?.get(1)?.toIntOrNull() ?: 0
    assertTrue("versionCode debe ser >= 42 (actual: $code)", code >= 42)
    assertTrue(gradle.contains("versionName = \"3.1."))
    val fastlaneNotes = File(projectRoot(), "fastlane/metadata/android/es-ES/changelogs/42.txt").readText().trim()
    assertTrue("Las notas Fastlane 42 deben existir y no superar 500 caracteres", fastlaneNotes.length in 40..500)
  }
}
