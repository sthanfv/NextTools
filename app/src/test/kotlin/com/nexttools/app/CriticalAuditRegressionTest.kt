package com.nexttools.app

import com.nexttools.app.core.execution.TaskLane
import com.nexttools.app.core.execution.TaskOrchestrator
import com.nexttools.app.core.notification.NotificationDeliveryDecision
import com.nexttools.app.core.notification.NotificationDestination
import com.nexttools.app.core.notification.SystemNotificationHelper
import com.nexttools.app.data.network.LanDeviceDiscoveryEngine
import com.nexttools.app.data.network.NetworkRepository
import com.nexttools.app.data.scanner.BarcodeSecurityAnalyzer
import com.nexttools.app.data.security.AppSecurityScannerRepository
import com.nexttools.app.data.storage.DiagnosticDatabase
import com.nexttools.app.data.storage.StorageCleanerRepository
import com.nexttools.app.domain.model.SecurityRiskLevel
import com.nexttools.app.widget.NextToolsWidgetProvider
import java.io.IOException
import java.io.InputStream
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pruebas de regresión adversariales diseñadas para reproducir y bloquear permanentemente cada una
 * de las fallas críticas detectadas en la auditoría de NextTools:
 * - Pérdida de datos por carpetas no legibles marcadas como vacías en SAF.
 * - Bypasses del auditor anti-phishing QR (URLs malformadas, barras invertidas, IPs ofuscadas, USSD %23).
 * - Fugas de Job y sobrescritura en TaskOrchestrator con replaceExisting = false.
 * - Desbordamiento tras escape JSON en DiagnosticDatabase.sanitizePayloadForStorage.
 * - Notificaciones y traducción de errores 100 % en español sin textos técnicos en inglés.
 * - Falsos positivos de rastreadores APK por iconos en res/.
 * - Ataque slow-drip en lectura de sockets LAN, validación IPv4 y anti-spam del widget.
 */
class CriticalAuditRegressionTest {

  @Test
  fun limpiadorSaf_nuncaMarcaComoVaciaUnaCarpetaNoLegibleOTrucada() {
    // Error de consulta o SecurityException -> jamás se clasifica como vacía
    assertFalse(
      StorageCleanerRepository.isDirectoryVerifiedEmpty(
        querySucceeded = false,
        cursorOpened = false,
        hitCapOrDepth = false,
        childrenSeen = 0,
      )
    )
    // Cursor nulo -> jamás vacía
    assertFalse(
      StorageCleanerRepository.isDirectoryVerifiedEmpty(
        querySucceeded = true,
        cursorOpened = false,
        hitCapOrDepth = false,
        childrenSeen = 0,
      )
    )
    // Alcanzó límite de archivos o profundidad -> jamás vacía
    assertFalse(
      StorageCleanerRepository.isDirectoryVerifiedEmpty(
        querySucceeded = true,
        cursorOpened = true,
        hitCapOrDepth = true,
        childrenSeen = 0,
      )
    )
    // Tiene al menos un hijo -> no vacía
    assertFalse(
      StorageCleanerRepository.isDirectoryVerifiedEmpty(
        querySucceeded = true,
        cursorOpened = true,
        hitCapOrDepth = false,
        childrenSeen = 1,
      )
    )
    // Solo cuando se leyó completa sin errores ni truncado y confirmó 0 hijos -> vacía verificada
    assertTrue(
      StorageCleanerRepository.isDirectoryVerifiedEmpty(
        querySucceeded = true,
        cursorOpened = true,
        hitCapOrDepth = false,
        childrenSeen = 0,
      )
    )
  }

  @Test
  fun auditorQr_bloqueaUrlsMalformadasBarrasInvertidasIpsOfuscadasYUssdCodificados() {
    // Bypass histórico: URL que rompía java.net.URI con '|' y terminaba en .apk sobre HTTP
    val malformedApk = BarcodeSecurityAnalyzer.inspectAndClassify("http://evil.com/trojan.apk?x=|", "Código QR")
    assertEquals(SecurityRiskLevel.ALTO, malformedApk.securityRisk)
    assertNull(malformedApk.actionableUrl)
    assertTrue(malformedApk.securityWarnings.size >= 2)

    // Evasión con barra invertida y '@'
    val backslashTrick =
      BarcodeSecurityAnalyzer.inspectAndClassify("https://google.com\\@evil.com/app.apk", "Código QR")
    assertEquals(SecurityRiskLevel.ALTO, backslashTrick.securityRisk)
    assertNull(backslashTrick.actionableUrl)

    // USSD codificado en porcentaje (%23 = #, %2A = *)
    val encodedUssd1 = BarcodeSecurityAnalyzer.inspectAndClassify("tel:*%2306%23", "Código QR")
    assertEquals(SecurityRiskLevel.ALTO, encodedUssd1.securityRisk)
    assertNull(encodedUssd1.actionableUrl)

    val encodedUssd2 = BarcodeSecurityAnalyzer.inspectAndClassify("tel:%2A%2321%23", "Código QR")
    assertEquals(SecurityRiskLevel.ALTO, encodedUssd2.securityRisk)
    assertNull(encodedUssd2.actionableUrl)

    // Pausa DTMF sospechosa en llamada
    val dtmfTel = BarcodeSecurityAnalyzer.inspectAndClassify("tel:+525512345678,999", "Código QR")
    assertEquals(SecurityRiskLevel.REVISION, dtmfTel.securityRisk)

    // IPs ofuscadas (decimal, hexadecimal y abreviada) sobre HTTP -> ALTO
    listOf("http://2130706433/admin", "http://0x7f000001/login", "http://127.1/panel").forEach { ipUrl ->
      val res = BarcodeSecurityAnalyzer.inspectAndClassify(ipUrl, "Código QR")
      assertEquals("Debe detectar IP ofuscada como ALTO: $ipUrl", SecurityRiskLevel.ALTO, res.securityRisk)
    }
  }

  @Test
  fun taskOrchestrator_rastreaMultiplesTrabajosEnColaSinFugasYCancelaTodos() = runBlocking {
    val orchestrator = TaskOrchestrator()
    val gate = CompletableDeferred<Unit>()
    val firstEntered = CompletableDeferred<Unit>()

    val job1 =
      orchestrator.launchTracked(
        scope = this,
        lane = TaskLane.STORAGE,
        replaceExisting = false,
        timeoutMs = 5_000L,
      ) {
        firstEntered.complete(Unit)
        gate.await()
      }
    firstEntered.await()

    val job2 =
      orchestrator.launchTracked(
        scope = this,
        lane = TaskLane.STORAGE,
        replaceExisting = false,
        timeoutMs = 5_000L,
      ) {
        delay(5_000L)
      }

    // Ambos trabajos deben permanecer rastreados en el carril STORAGE (sin sobrescribir job1)
    assertEquals(2, orchestrator.trackedJobCount(TaskLane.STORAGE))

    orchestrator.cancelLane(TaskLane.STORAGE)
    job1.join()
    job2.join()

    assertTrue(job1.isCancelled)
    assertTrue(job2.isCancelled)
    assertEquals(0, orchestrator.trackedJobCount(TaskLane.STORAGE))

    // Un trabajo ultra-rápido tampoco debe dejar referencias residuales en el registro
    val fastJob =
      orchestrator.launchTracked(scope = this, lane = TaskLane.REPORTS, replaceExisting = true) {
        // finalización inmediata
      }
    fastJob.join()
    assertEquals(0, orchestrator.trackedJobCount(TaskLane.REPORTS))
  }

  @Test
  fun sqliteSanitizePayload_respetaTechoEstrictoInclusoConPeorCasoDeEscapeJson() {
    val worstCase = "\"\\".repeat(5_000) // 10 000 caracteres donde cada carácter se duplica al escapar
    val sanitized = DiagnosticDatabase.sanitizePayloadForStorage(worstCase, maxChars = 512)
    assertTrue("No debe exceder 512 caracteres (obtuvo ${sanitized.length})", sanitized.length <= 512)
    assertTrue(sanitized.startsWith("{\"truncadoPorSeguridad\":true"))
    assertTrue(sanitized.endsWith("\"}"))
  }

  @Test
  fun notificacionesYErrores_cumplenEstandarGoogleYTraducenTodoAlEspanol() {
    val exceptions =
      listOf(
        SocketTimeoutException("Read timed out"),
        UnknownHostException("Unable to resolve host example.invalid"),
        ConnectException("Connection refused"),
        SSLHandshakeException("Trust anchor for certification path not found"),
        SecurityException("Permission denied"),
        IOException("Broken pipe"),
        RuntimeException("Timed out waiting for 45000 ms"),
        null,
      )
    val forbiddenEnglishTokens = listOf("Timed out", "Unable to", "Connection refused", "Permission denied", "Exception")

    exceptions.forEach { err ->
      val translated = SystemNotificationHelper.translateThrowableToSpanish(err)
      assertTrue("Traducción vacía para $err", translated.isNotBlank())
      forbiddenEnglishTokens.forEach { english ->
        assertFalse(
          "No debe filtrar inglés '$english' en '$translated'",
          translated.contains(english, ignoreCase = true),
        )
      }
    }

    // Regla oficial Google: acción limpia y rápida en primer plano NO dispara notificación del sistema
    assertEquals(
      NotificationDeliveryDecision.SKIP_FOREGROUND,
      SystemNotificationHelper.evaluateDeliveryPolicy(
        hasAlerts = false,
        isError = false,
        appInForeground = true,
        durationMs = 1_200L,
      ),
    )
    // Tarea larga (>= 4 s) limpia en primer plano reemplaza progreso de forma silenciosa
    assertEquals(
      NotificationDeliveryDecision.EMIT_SILENT,
      SystemNotificationHelper.evaluateDeliveryPolicy(
        hasAlerts = false,
        isError = false,
        appInForeground = true,
        durationMs = 6_500L,
      ),
    )
    // En segundo plano o cuando hay riesgos/errores: siempre notifica normalmente
    assertEquals(
      NotificationDeliveryDecision.EMIT_NORMAL,
      SystemNotificationHelper.evaluateDeliveryPolicy(
        hasAlerts = false,
        isError = false,
        appInForeground = false,
        durationMs = 800L,
      ),
    )
    assertEquals(
      NotificationDeliveryDecision.EMIT_NORMAL,
      SystemNotificationHelper.evaluateDeliveryPolicy(
        hasAlerts = true,
        isError = false,
        appInForeground = true,
        durationMs = 500L,
      ),
    )

    // Enfriamiento 15 min y "Silenciar 1 h" bloquean duplicados hasta expirar
    val now = 1_000_000L
    assertTrue(SystemNotificationHelper.shouldEmitPreventiveAlert(null, null, now))
    assertFalse(SystemNotificationHelper.shouldEmitPreventiveAlert(now - 60_000L, null, now))
    assertFalse(SystemNotificationHelper.shouldEmitPreventiveAlert(null, now + 3_600_000L, now))
    assertTrue(SystemNotificationHelper.shouldEmitPreventiveAlert(now - 20L * 60_000L, now - 1L, now))

    // Todos los destinos de navegación profunda tienen ruta y etiqueta en español
    assertEquals(6, NotificationDestination.entries.size)
    NotificationDestination.entries.forEach { dest ->
      assertTrue(dest.routeExtra.startsWith("notif_route_"))
      assertTrue(dest.subTextEs.isNotBlank() && dest.actionLabelEs.isNotBlank())
    }
  }

  @Test
  fun auditorApk_descartaIconosFalsosPositivosYDetectaRutasRealesDeSdk() {
    // Recursos visuales con el nombre "facebook" jamás deben disparar Meta SDK
    assertNull(AppSecurityScannerRepository.matchTrackerInApkEntry("res/drawable-xhdpi/ic_facebook.png"))
    assertNull(AppSecurityScannerRepository.matchTrackerInApkEntry("res/layout/share_facebook_button.xml"))
    assertNull(AppSecurityScannerRepository.matchTrackerInApkEntry("assets/icons/facebook_logo.svg"))

    // Artefactos reales del SDK sí deben detectarse
    assertEquals("Meta SDK", AppSecurityScannerRepository.matchTrackerInApkEntry("com/facebook/appevents/AppEventsLogger.class"))
    assertEquals("Meta SDK", AppSecurityScannerRepository.matchTrackerInApkEntry("META-INF/com.facebook.android_facebook-core.version"))
    assertEquals("Firebase Analytics", AppSecurityScannerRepository.matchTrackerInApkEntry("firebase-analytics.properties"))
    assertEquals("AppsFlyer", AppSecurityScannerRepository.matchTrackerInApkEntry("com/appsflyer/AppsFlyerLib.class"))
  }

  @Test
  fun redYWidget_bloqueaSlowDripIpv4InvalidaYSpamDeWidget() {
    // Flujo lento (slow-drip) que duerme 90 ms por byte: debe cortar cerca del límite de 220 ms
    val slowStream =
      object : InputStream() {
        override fun read(): Int {
          Thread.sleep(90)
          return 'A'.code
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
          Thread.sleep(90)
          b[off] = 'A'.code.toByte()
          return 1
        }
      }
    val startMs = System.currentTimeMillis()
    val readText = LanDeviceDiscoveryEngine.readBoundedUtf8(slowStream, maxBytes = 8_192, maxDurationMs = 220L)
    val elapsedMs = System.currentTimeMillis() - startMs
    assertTrue("Slow-drip no debe bloquearse (tardó ${elapsedMs} ms)", elapsedMs < 900L)
    assertTrue("No debe leer miles de bytes bajo slow-drip", readText.length < 32)

    // IPv4 numérica fuera de rango 0..255 debe ser rechazada
    assertFalse(NetworkRepository.isValidHost("999.999.999.999"))
    assertFalse(NetworkRepository.isValidHost("192.168.1.300"))
    assertTrue(NetworkRepository.isValidHost("1.1.1.1"))
    assertTrue(NetworkRepository.isValidHost("cloudflare.com"))

    // Protección anti-spam del widget (ventana de 2000 ms)
    NextToolsWidgetProvider.resetRateLimitForTest()
    assertTrue(NextToolsWidgetProvider.shouldAllowManualRefresh(10_000L))
    assertFalse(NextToolsWidgetProvider.shouldAllowManualRefresh(10_500L))
    assertFalse(NextToolsWidgetProvider.shouldAllowManualRefresh(11_999L))
    assertTrue(NextToolsWidgetProvider.shouldAllowManualRefresh(12_000L))
  }
}
