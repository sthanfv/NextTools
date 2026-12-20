package com.nexttools.app

import com.nexttools.app.core.notification.NotificationDestination
import com.nexttools.app.core.proactive.ProactiveMonitorPolicy
import com.nexttools.app.core.share.IncomingShareIntentResolver
import com.nexttools.app.core.share.IncomingShareTarget
import com.nexttools.app.data.security.ExternalApkArchiveInspector
import com.nexttools.app.data.storage.PdfPrivacyToolboxEngine
import com.nexttools.app.ui.NextToolsViewModel
import com.nexttools.app.ui.components.QuickToolSearchCatalog
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Suite integral de pruebas unitarias JVM para el asistente proactivo pulido y la detección completa
 * de archivos en Android (v2.9.4 – v2.9.5):
 * - Precarga segura de Compartir y Abrir con (imágenes, PDF, APK y archivos .txt).
 * - Bloqueo de esquema `file://` y validación ZIP/sanitización de archivos `.apk` externos.
 * - Huella de red Wi-Fi con respaldo `LinkProperties` para Android 10–17 en segundo plano (sin SSID/IPs en claro).
 * - Oferta de análisis al conectar a cualquier red Wi-Fi nueva, memoria LRU de redes confiables y alerta en red abierta.
 * - Guardia estática contra bucles en `JobScheduler` (`setMinimumLatency`) y contratos de `AndroidManifest.xml` y Buscador.
 */
class ProactiveAndSharePreloadV294Test {

  @Test
  fun resolvePayloadSoportaFotoPdfApkYBloqueaEsquemaFile() {
    val photoView =
      IncomingShareIntentResolver.resolvePayload(
        action = IncomingShareIntentResolver.ACTION_VIEW,
        mimeType = "image/png",
        sharedUriString = "content://media/external/images/media/42",
        sharedText = "ignorado",
        nonce = 101L,
      )
    assertNotNull(photoView)
    assertEquals(IncomingShareTarget.PHOTO_EXIF, photoView?.target)
    assertEquals("content://media/external/images/media/42", photoView?.uriString)
    assertNull(photoView?.text)

    val apkView =
      IncomingShareIntentResolver.resolvePayload(
        action = IncomingShareIntentResolver.ACTION_VIEW,
        mimeType = IncomingShareIntentResolver.MIME_ANDROID_APK,
        sharedUriString = "content://com.android.providers.downloads.documents/document/99",
        nonce = 103L,
      )
    assertNotNull(apkView)
    assertEquals(IncomingShareTarget.APK_ARCHIVE, apkView?.target)
    assertEquals("content://com.android.providers.downloads.documents/document/99", apkView?.uriString)
    assertTrue(NextToolsViewModel.ROUTE_SHARE_APK in NextToolsViewModel.ALLOWED_LAUNCH_SHORTCUTS)
    assertTrue(NextToolsViewModel.ROUTE_NOTIF_NETWORK_STATUS in NextToolsViewModel.ALLOWED_LAUNCH_SHORTCUTS)

    val blockedFilePdf =
      IncomingShareIntentResolver.resolvePayload(
        action = IncomingShareIntentResolver.ACTION_VIEW,
        mimeType = "application/pdf",
        sharedUriString = "file:///data/user/0/com.otra/secret.pdf",
        nonce = 102L,
      )
    assertNotNull(blockedFilePdf)
    assertEquals(IncomingShareTarget.PDF_TOOLBOX, blockedFilePdf?.target)
    assertNull("No se debe aceptar esquema file://", blockedFilePdf?.uriString)
  }

  @Test
  fun resolvePayloadSoportaTextosCompartidosYArchivosTxtAbiertosConActionView() {
    val vaultFromTxtView =
      IncomingShareIntentResolver.resolvePayload(
        action = IncomingShareIntentResolver.ACTION_VIEW,
        mimeType = "text/plain",
        sharedText = "  NX2:abc123def456  ",
        sharedUriString = "content://com.android.externalstorage.documents/document/primary%3Amensaje.txt",
        nonce = 201L,
      )
    assertEquals(IncomingShareTarget.VAULT_OPEN_MESSAGE, vaultFromTxtView?.target)
    assertEquals("NX2:abc123def456", vaultFromTxtView?.text)
    assertNull(vaultFromTxtView?.uriString)

    val hugeUrl = "https://ejemplo.com/" + "a".repeat(IncomingShareIntentResolver.MAX_SHARED_TEXT_CHARS + 500)
    val qr =
      IncomingShareIntentResolver.resolvePayload(
        action = IncomingShareIntentResolver.ACTION_SEND,
        mimeType = "text/plain",
        sharedText = hugeUrl,
        nonce = 202L,
      )
    assertEquals(IncomingShareTarget.QR_TEXT_REVIEW, qr?.target)
    assertEquals(IncomingShareIntentResolver.MAX_SHARED_TEXT_CHARS, qr?.text?.length)
  }

  @Test
  fun externalApkInspectorValidaCabeceraZipYSanitizaNombresPeligrosos() {
    val validZip = byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x14, 0x00)
    val invalidPdf = "%PDF-1.7".toByteArray(Charsets.ISO_8859_1)
    assertTrue(ExternalApkArchiveInspector.hasValidApkZipMagic(validZip))
    assertFalse(ExternalApkArchiveInspector.hasValidApkZipMagic(invalidPdf))
    assertFalse(ExternalApkArchiveInspector.hasValidApkZipMagic(byteArrayOf(0x50, 0x4B)))

    assertEquals("app_prueba.apk", ExternalApkArchiveInspector.sanitizeApkDisplayName("../../etc/app_prueba.apk"))
    assertEquals("instalador.apk", ExternalApkArchiveInspector.sanitizeApkDisplayName("   "))
    assertTrue(ExternalApkArchiveInspector.sanitizeApkDisplayName("paquete_sin_ext").endsWith(".apk"))
  }

  @Test
  fun pdfProtegidoConDiccionarioEncryptSeDetectaLimpiamente() {
    val fakeEncryptedPdf =
      "%PDF-1.7\n1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\ntrailer\n<< /Encrypt 5 0 R >>\n%%EOF"
        .toByteArray(Charsets.ISO_8859_1)
    val report = PdfPrivacyToolboxEngine.inspectBytes(fakeEncryptedPdf, "bancario.pdf")
    assertTrue(report.isValidPdf)
    assertTrue(report.isPasswordProtected)
    assertTrue(report.summaryLabel.contains("contraseña", ignoreCase = true))
  }

  @Test
  fun wifiFingerprintUsaRespaldoLinkPropertiesCuandoAndroidOcultaSsid() {
    assertNull(ProactiveMonitorPolicy.computeWifiFingerprint(null))
    assertNull(ProactiveMonitorPolicy.computeWifiFingerprint("\"<unknown ssid>\""))
    assertNull(ProactiveMonitorPolicy.computeWifiFingerprint("02:00:00:00:00:00"))

    val fallbackHome =
      ProactiveMonitorPolicy.resolveBestNetworkFingerprint(
        rawWifiIdentifier = "<unknown ssid>",
        gateways = listOf("192.168.1.1"),
        dnsServers = listOf("1.1.1.1", "8.8.8.8"),
        routePrefixes = listOf("192.168.1.0/24"),
      )
    val fallbackCafe =
      ProactiveMonitorPolicy.resolveBestNetworkFingerprint(
        rawWifiIdentifier = "02:00:00:00:00:00",
        gateways = listOf("10.20.0.1"),
        dnsServers = listOf("10.20.0.1"),
        routePrefixes = listOf("10.20.0.0/16"),
      )
    assertNotNull(fallbackHome)
    assertNotNull(fallbackCafe)
    assertEquals(12, fallbackHome?.length)
    assertFalse("Redes distintas deben generar huellas distintas", fallbackHome == fallbackCafe)
    assertFalse("La huella jamás debe exponer la IP en claro", fallbackHome.orEmpty().contains("192.168"))
  }

  @Test
  fun evaluateWifiConnectionOfreceAnalizarRedNuevaRespetaRedesConfiablesYAdvierteAbiertas() {
    val fpHome = ProactiveMonitorPolicy.computeWifiFingerprint("aa:bb:cc:dd:ee:01")
    val fpOffice = ProactiveMonitorPolicy.computeWifiFingerprint("aa:bb:cc:dd:ee:02")
    val now = 10_000_000L

    // 1. Red Wi-Fi nueva con contraseña y buena señal -> ofrece discretamente analizarla y confiar en ella
    val newNormalOffer =
      ProactiveMonitorPolicy.evaluateWifiConnection(
        networkFingerprint = fpOffice,
        lastFingerprint = fpHome,
        rssiDbm = -54,
        isOpenNetwork = false,
        lastAlertAtMs = now - 120_000L,
        nowMs = now,
      )
    assertNotNull("Debe preguntar si desea analizar una red Wi-Fi nueva", newNormalOffer)
    assertFalse(newNormalOffer?.isCritical == true)
    assertTrue(newNormalOffer?.canTrustNetwork == true)
    assertEquals(NotificationDestination.RED_ESTADO, newNormalOffer?.destination)

    // 2. Si el usuario pulsa "Confiar en esta red", no vuelve a molestar en esa red cuando es segura
    val serializedTrusted = ProactiveMonitorPolicy.appendTrustedFingerprint(null, fpOffice)
    val trustedSet = ProactiveMonitorPolicy.parseTrustedFingerprints(serializedTrusted)
    assertTrue(fpOffice in trustedSet)

    val trustedQuiet =
      ProactiveMonitorPolicy.evaluateWifiConnection(
        networkFingerprint = fpOffice,
        lastFingerprint = fpHome,
        rssiDbm = -54,
        isOpenNetwork = false,
        lastAlertAtMs = 0L,
        nowMs = now,
        trustedFingerprints = trustedSet,
      )
    assertNull("No debe interrumpir en una red marcada como confiable", trustedQuiet)

    // 3. Si una red confiable se vuelve abierta (sin cifrado), sí advierte por seguridad
    val openOverride =
      ProactiveMonitorPolicy.evaluateWifiConnection(
        networkFingerprint = fpOffice,
        lastFingerprint = fpHome,
        rssiDbm = -50,
        isOpenNetwork = true,
        lastAlertAtMs = 0L,
        nowMs = now,
        trustedFingerprints = trustedSet,
      )
    assertNotNull("Una red sin cifrado siempre debe advertirse", openOverride)
    assertTrue(openOverride?.isCritical == true)
    assertFalse(openOverride?.canTrustNetwork == true)

    // 4. Límite LRU de 32 huellas confiables
    var many: String? = null
    repeat(40) { idx ->
      val fp = ProactiveMonitorPolicy.computeWifiFingerprint("red_$idx")
      many = ProactiveMonitorPolicy.appendTrustedFingerprint(many, fp)
    }
    assertEquals(
      ProactiveMonitorPolicy.MAX_TRUSTED_WIFI_FINGERPRINTS,
      ProactiveMonitorPolicy.parseTrustedFingerprints(many).size,
    )
  }

  @Test
  fun evaluatePeriodicHealthYReglasDeAppsNuevasRiesgosas() {
    assertTrue(
      ProactiveMonitorPolicy.isNewAppRisky(
        setOf(
          "android.permission.RECEIVE_SMS",
          "android.permission.READ_CALL_LOG",
          "android.permission.ACCESS_BACKGROUND_LOCATION",
        ),
      ),
    )
    assertTrue(
      ProactiveMonitorPolicy.isNewAppRisky(
        setOf(
          "android.permission.BIND_ACCESSIBILITY_SERVICE",
          "android.permission.SYSTEM_ALERT_WINDOW",
        ),
      ),
    )
    assertFalse(
      ProactiveMonitorPolicy.isNewAppRisky(
        setOf("android.permission.CAMERA", "android.permission.ACCESS_FINE_LOCATION"),
      ),
    )

    val now = 100_000_000L
    assertNull(
      ProactiveMonitorPolicy.evaluatePeriodicHealth(
        freeStoragePercent = 40,
        batteryTempCelsius = 33.0f,
        riskyNewAppLabels = emptyList(),
        lastAlertAtMs = 0L,
        nowMs = now,
      ),
    )

    val risky =
      ProactiveMonitorPolicy.evaluatePeriodicHealth(
        freeStoragePercent = 30,
        batteryTempCelsius = 34.0f,
        riskyNewAppLabels = listOf("AppSospechosa"),
        lastAlertAtMs = 0L,
        nowMs = now,
      )
    assertEquals(NotificationDestination.ESCUDO, risky?.destination)
    assertTrue(risky?.isCritical == true)

    val lowSpace =
      ProactiveMonitorPolicy.evaluatePeriodicHealth(
        freeStoragePercent = 8,
        batteryTempCelsius = 34.0f,
        riskyNewAppLabels = emptyList(),
        lastAlertAtMs = 0L,
        nowMs = now,
      )
    assertEquals(NotificationDestination.LIMPIEZA, lowSpace?.destination)
  }

  @Test
  fun contratosEstaticosManifestAntiBucleJobSchedulerYBuscadorInterno() {
    val rootDir = generateSequence(File(".").absoluteFile) { it.parentFile }
      .first { File(it, "app/src/main/AndroidManifest.xml").exists() }

    val manifest = File(rootDir, "app/src/main/AndroidManifest.xml").readText()
    assertTrue(manifest.contains("NextToolsProactiveJobService"))
    assertTrue(manifest.contains("android.permission.BIND_JOB_SERVICE"))
    assertTrue("Debe registrar apertura de archivos APK", manifest.contains("application/vnd.android.package-archive"))
    assertTrue("Debe registrar apertura de archivos .txt por content://", manifest.contains("android:scheme=\"content\""))

    val schedulerCode =
      File(rootDir, "app/src/main/kotlin/com/nexttools/app/service/ProactiveScheduler.kt").readText()
    assertTrue(
      "JobScheduler Wi-Fi debe exigir setMinimumLatency para evitar bucles infinitos",
      schedulerCode.contains("setMinimumLatency("),
    )

    val proguardRules = File(rootDir, "app/proguard-rules.pro").readText()
    assertTrue(
      "R8 Full Mode debe preservar NextToolsProactiveJobService",
      proguardRules.contains("com.nexttools.app.service.NextToolsProactiveJobService"),
    )

    assertTrue(QuickToolSearchCatalog.filter("abrir apk").any { it.id == "apk_auditor" })
    assertTrue(QuickToolSearchCatalog.filter("nx2").any { it.id == "password_vault" })
    assertTrue(QuickToolSearchCatalog.filter("proactivo wifi nueva").any { it.id == "health" })
    assertTrue(QuickToolSearchCatalog.filter("abrir pdf").any { it.id == "pdf_toolbox" })
    assertTrue(QuickToolSearchCatalog.filter("abrir imagen").any { it.id == "photo_exif" })
  }
}
