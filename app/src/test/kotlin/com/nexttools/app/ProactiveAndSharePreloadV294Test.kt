package com.nexttools.app

import com.nexttools.app.core.notification.NotificationDestination
import com.nexttools.app.core.proactive.ProactiveMonitorPolicy
import com.nexttools.app.core.share.IncomingShareIntentResolver
import com.nexttools.app.core.share.IncomingShareTarget
import com.nexttools.app.data.storage.PdfPrivacyToolboxEngine
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pruebas unitarias JVM de v2.9.4 (NextTools proactiva):
 * - Precarga segura de la hoja de compartir (`PendingSharePayload`) y bloqueo de `file://`.
 * - Detección limpia de PDFs protegidos con contraseña (`/Encrypt`).
 * - Políticas puras de proactividad (`ProactiveMonitorPolicy`) y huella SHA-256 sin SSID/BSSID.
 * - Contrato estático de `NextToolsProactiveJobService` en `AndroidManifest.xml` y ausencia de `RoundedCornerShape`.
 */
class ProactiveAndSharePreloadV294Test {

  @Test
  fun resolvePayloadPrecargaUriContentYBloqueaEsquemaFile() {
    val photoPayload =
      IncomingShareIntentResolver.resolvePayload(
        action = IncomingShareIntentResolver.ACTION_SEND,
        mimeType = "image/jpeg",
        sharedUriString = "content://media/external/images/media/42",
        sharedText = "ignorado",
        nonce = 101L,
      )
    assertNotNull(photoPayload)
    assertEquals(IncomingShareTarget.PHOTO_EXIF, photoPayload?.target)
    assertEquals("content://media/external/images/media/42", photoPayload?.uriString)
    assertNull(photoPayload?.text)

    val blockedFilePdf =
      IncomingShareIntentResolver.resolvePayload(
        action = IncomingShareIntentResolver.ACTION_VIEW,
        mimeType = "application/pdf",
        sharedUriString = "file:///data/user/0/com.otra/secret.pdf",
        nonce = 102L,
      )
    assertNotNull(blockedFilePdf)
    assertEquals(IncomingShareTarget.PDF_TOOLBOX, blockedFilePdf?.target)
    assertNull("No se debe aceptar esquema file:// en Share Sheet", blockedFilePdf?.uriString)
  }

  @Test
  fun resolvePayloadDistingueMensajeCifradoYEnlaceQrConLimiteDeLongitud() {
    val vault =
      IncomingShareIntentResolver.resolvePayload(
        action = IncomingShareIntentResolver.ACTION_SEND,
        mimeType = "text/plain",
        sharedText = "  NX2:abc123def456  ",
        nonce = 201L,
      )
    assertEquals(IncomingShareTarget.VAULT_OPEN_MESSAGE, vault?.target)
    assertEquals("NX2:abc123def456", vault?.text)
    assertNull(vault?.uriString)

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
  fun wifiFingerprintOcultaIdentificadoresRealesYDescartaDesconocidos() {
    assertNull(ProactiveMonitorPolicy.computeWifiFingerprint(null))
    assertNull(ProactiveMonitorPolicy.computeWifiFingerprint("<unknown ssid>"))
    assertNull(ProactiveMonitorPolicy.computeWifiFingerprint("02:00:00:00:00:00"))
    val fp = ProactiveMonitorPolicy.computeWifiFingerprint("MiCasa_5G")
    assertNotNull(fp)
    assertEquals(12, fp?.length)
    assertFalse(fp.orEmpty().contains("MiCasa"))
  }

  @Test
  fun evaluateWifiConnectionAlertaRedAbiertaODebilYRespetaCooldown() {
    val fpA = ProactiveMonitorPolicy.computeWifiFingerprint("aa:bb:cc:dd:ee:01")
    val fpB = ProactiveMonitorPolicy.computeWifiFingerprint("aa:bb:cc:dd:ee:02")
    val now = 10_000_000L

    val openAlert =
      ProactiveMonitorPolicy.evaluateWifiConnection(
        networkFingerprint = fpA,
        lastFingerprint = null,
        rssiDbm = -50,
        isOpenNetwork = true,
        lastAlertAtMs = 0L,
        nowMs = now,
      )
    assertNotNull(openAlert)
    assertTrue(openAlert?.isCritical == true)
    assertEquals(NotificationDestination.RED_LOCAL, openAlert?.destination)

    val weakNewAlert =
      ProactiveMonitorPolicy.evaluateWifiConnection(
        networkFingerprint = fpB,
        lastFingerprint = fpA,
        rssiDbm = -82,
        isOpenNetwork = false,
        lastAlertAtMs = now - 120_000L,
        nowMs = now,
      )
    assertNotNull(weakNewAlert)
    assertFalse(weakNewAlert?.isCritical == true)

    val suppressedSame =
      ProactiveMonitorPolicy.evaluateWifiConnection(
        networkFingerprint = fpB,
        lastFingerprint = fpB,
        rssiDbm = -82,
        isOpenNetwork = false,
        lastAlertAtMs = now - 60_000L,
        nowMs = now,
      )
    assertNull(suppressedSame)

    val strongSecure =
      ProactiveMonitorPolicy.evaluateWifiConnection(
        networkFingerprint = fpB,
        lastFingerprint = fpA,
        rssiDbm = -55,
        isOpenNetwork = false,
        lastAlertAtMs = 0L,
        nowMs = now,
      )
    assertNull(strongSecure)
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
    val healthy =
      ProactiveMonitorPolicy.evaluatePeriodicHealth(
        freeStoragePercent = 40,
        batteryTempCelsius = 33.0f,
        riskyNewAppLabels = emptyList(),
        lastAlertAtMs = 0L,
        nowMs = now,
      )
    assertNull(healthy)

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

    val cooledDown =
      ProactiveMonitorPolicy.evaluatePeriodicHealth(
        freeStoragePercent = 5,
        batteryTempCelsius = 45.0f,
        riskyNewAppLabels = listOf("AppSospechosa"),
        lastAlertAtMs = now - 60_000L,
        nowMs = now,
      )
    assertNull(cooledDown)
  }

  @Test
  fun manifiestoDeclaraJobServiceSeguroYNuevosArchivosCumplenEstandar() {
    val rootDir = generateSequence(File(".").absoluteFile) { it.parentFile }
      .first { File(it, "app/src/main/AndroidManifest.xml").exists() }
    val manifest = File(rootDir, "app/src/main/AndroidManifest.xml").readText()
    assertTrue(manifest.contains("NextToolsProactiveJobService"))
    assertTrue(manifest.contains("android.permission.BIND_JOB_SERVICE"))

    val newUiFile = File(rootDir, "app/src/main/kotlin/com/nexttools/app/ui/components/PdfPageViewerDialog.kt")
    assertTrue(newUiFile.exists())
    assertFalse(newUiFile.readText().contains("RoundedCornerShape("))
  }
}
