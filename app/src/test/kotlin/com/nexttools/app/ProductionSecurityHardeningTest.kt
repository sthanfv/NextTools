package com.nexttools.app

import com.nexttools.app.data.network.LanDeviceDiscoveryEngine
import com.nexttools.app.data.network.NetworkDiagnosticsProbes
import com.nexttools.app.data.scanner.BarcodeSecurityAnalyzer
import com.nexttools.app.data.scanner.QrImageDecodeSupport
import com.nexttools.app.data.storage.DiagnosticDatabase
import com.nexttools.app.domain.model.SecurityRiskLevel
import java.io.ByteArrayInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Suite de pruebas unitarias de endurecimiento de seguridad y estabilidad en producción:
 * - Protección SSDP/UPnP contra redirección fuera de la LAN (SSRF) e inyección CRLF.
 * - Lectura acotada en bytes en sockets HTTP/UPnP y sondas HTTPS (anti-OOM).
 * - Validación estricta de IP pública, esquemas QR peligrosos, USSD, homógrafos Unicode y Wi-Fi.
 * - Redacción de credenciales Wi-Fi antes de persistir en SQLite y tope de payloads grandes.
 * - Submuestreo seguro de fotos de galería (12–108 MP) para prevenir OutOfMemoryError.
 */
class ProductionSecurityHardeningTest {

  @Test
  fun ssdpLocation_soloAceptaIpPrivadaDelEmisor_yBloqueaSsrfYCrlf() {
    val valid =
      LanDeviceDiscoveryEngine.parseSafeSsdpLocation(
        locationUrl = "http://192.168.1.25:8008/ssdp/device-desc.xml",
        expectedSenderIp = "192.168.1.25",
      )
    assertNotNull(valid)
    assertEquals("192.168.1.25", valid!!.first)
    assertEquals(8008, valid.second)
    assertEquals("/ssdp/device-desc.xml", valid.third)

    // Rechaza pivote a servidor externo público (intento de saltar cleartextTrafficPermitted)
    assertNull(
      LanDeviceDiscoveryEngine.parseSafeSsdpLocation(
        locationUrl = "http://atacante.example.com/desc.xml",
        expectedSenderIp = "192.168.1.25",
      )
    )

    // Rechaza pivote a otro dispositivo distinto dentro de la misma LAN
    assertNull(
      LanDeviceDiscoveryEngine.parseSafeSsdpLocation(
        locationUrl = "http://192.168.1.1/admin",
        expectedSenderIp = "192.168.1.25",
      )
    )

    // Rechaza IP pública aunque coincida con emisor
    assertNull(
      LanDeviceDiscoveryEngine.parseSafeSsdpLocation(
        locationUrl = "http://8.8.8.8/desc.xml",
        expectedSenderIp = "8.8.8.8",
      )
    )

    // Rechaza inyección CRLF, credenciales incrustadas y esquema distinto de http
    assertNull(
      LanDeviceDiscoveryEngine.parseSafeSsdpLocation(
        locationUrl = "http://192.168.1.25/desc\r\nX-Injected: true",
        expectedSenderIp = "192.168.1.25",
      )
    )
    assertNull(
      LanDeviceDiscoveryEngine.parseSafeSsdpLocation(
        locationUrl = "http://admin:1234@192.168.1.25/desc.xml",
        expectedSenderIp = "192.168.1.25",
      )
    )
    assertNull(
      LanDeviceDiscoveryEngine.parseSafeSsdpLocation(
        locationUrl = "file:///etc/hosts",
        expectedSenderIp = "192.168.1.25",
      )
    )
  }

  @Test
  fun lecturaAcotadaEnBytes_detieneFlujosGigantesSinAgotarMemoria() {
    val giantPayload = ByteArray(250_000) { 'A'.code.toByte() }

    val boundedLan = LanDeviceDiscoveryEngine.readBoundedUtf8(ByteArrayInputStream(giantPayload), maxBytes = 4096)
    assertEquals(4096, boundedLan.length)

    val boundedProbe =
      NetworkDiagnosticsProbes.readBoundedStreamText(ByteArrayInputStream(giantPayload), maxBytes = 64)
    assertEquals(64, boundedProbe.length)

    assertEquals("", LanDeviceDiscoveryEngine.readBoundedUtf8(ByteArrayInputStream(giantPayload), maxBytes = 0))
  }

  @Test
  fun validacionIpPublica_aceptaIpv4EIpv6_yRechazaHtmlOInyecciones() {
    assertTrue(NetworkDiagnosticsProbes.isValidPublicIpResponse("189.203.14.88"))
    assertTrue(NetworkDiagnosticsProbes.isValidPublicIpResponse("2001:4860:4860::8888"))

    assertFalse(NetworkDiagnosticsProbes.isValidPublicIpResponse("999.1.2.3"))
    assertFalse(NetworkDiagnosticsProbes.isValidPublicIpResponse("<html>502 Bad Gateway</html>"))
    assertFalse(NetworkDiagnosticsProbes.isValidPublicIpResponse("1.1.1.1; rm -rf /"))
    assertFalse(NetworkDiagnosticsProbes.isValidPublicIpResponse(""))
  }

  @Test
  fun escanerQr_bloqueaEsquemasPeligrososUssdHomografosUnicodeYResuelveModoOfflineSinDistincionDeMayusculas() {
    // Bloqueo de esquemas locales y ejecutables adicionales
    listOf("data:text/html,<script>alert(1)</script>", "content://com.android.contacts/data", "vbscript:msgbox(1)")
      .forEach { dangerous ->
        val res = BarcodeSecurityAnalyzer.inspectAndClassify(dangerous, "Código QR")
        assertEquals("Debe ser ALTO: $dangerous", SecurityRiskLevel.ALTO, res.securityRisk)
        assertNull("No debe ser accionable: $dangerous", res.actionableUrl)
      }

    // Bloqueo de códigos USSD/MMI en tel:
    val ussd = BarcodeSecurityAnalyzer.inspectAndClassify("tel:*#06#", "Código QR")
    assertEquals(SecurityRiskLevel.ALTO, ussd.securityRisk)
    assertNull(ussd.actionableUrl)

    // Teléfono normal sí es permitido
    val normalTel = BarcodeSecurityAnalyzer.inspectAndClassify("tel:+525512345678", "Código QR")
    assertEquals(SecurityRiskLevel.SEGURO, normalTel.securityRisk)
    assertEquals("tel:+525512345678", normalTel.actionableUrl)

    // SMS con cuerpo prellenado requiere revisión
    val smsPrefilled = BarcodeSecurityAnalyzer.inspectAndClassify("smsto:555000111:ENVIAR PAGO", "Código QR")
    assertEquals(SecurityRiskLevel.REVISION, smsPrefilled.securityRisk)

    // Homógrafo Unicode directo (cirílico antes de Punycode) y URL HTTP con IPv6 literal
    val unicodeHomograph = BarcodeSecurityAnalyzer.inspectAndClassify("https://аррӏе.com/login", "Código QR")
    assertEquals(SecurityRiskLevel.ALTO, unicodeHomograph.securityRisk)

    val httpIpv6 = BarcodeSecurityAnalyzer.inspectAndClassify("http://[::1]/panel", "Código QR")
    assertEquals(SecurityRiskLevel.ALTO, httpIpv6.securityRisk)

    // Modo Offline insensible a mayúsculas
    assertTrue(BarcodeSecurityAnalyzer.isWebUrl("HTTPS://EXAMPLE.COM/test"))
    assertTrue(BarcodeSecurityAnalyzer.isWebUrl("HTTP://example.com"))
    assertFalse(BarcodeSecurityAnalyzer.isWebUrl("geo:19.43,-99.13"))
    assertFalse(BarcodeSecurityAnalyzer.isWebUrl(null))
  }

  @Test
  fun escanerQr_wifiConCaracteresEscapadosYRedaccionDeClaveAntesDeGuardarEnSqlite() {
    val wifiQr = """WIFI:S:Casa\:5G\;Norte;T:WPA;P:Mi\;Clave\:2026\\;;"""
    val audited = BarcodeSecurityAnalyzer.inspectAndClassify(wifiQr, "Código QR")

    assertEquals(SecurityRiskLevel.SEGURO, audited.securityRisk)
    assertEquals("Casa:5G;Norte", audited.wifiSsid)
    assertEquals("""Mi;Clave:2026\""", audited.wifiPassword)

    // Al guardar en SQLite, la contraseña en texto plano nunca debe aparecer ni en resumen ni en JSON
    val (safeSummary, safeJson) = BarcodeSecurityAnalyzer.sanitizeQrForHistoryPersistence(audited)
    assertFalse(safeSummary.contains("Mi;Clave:2026"))
    assertFalse(safeJson.contains("Mi;Clave:2026"))
    assertTrue(safeJson.contains("[OCULTA]"))
    assertTrue(safeJson.contains("\"credencialesProtegidas\":true"))
  }

  @Test
  fun estabilidadMemoria_submuestreoGaleriaYRecortePayloadSqlite() {
    // Foto pequeña no se reduce
    assertEquals(1, QrImageDecodeSupport.calculateSampleSize(1200, 900, maxSide = 1400))
    // Foto 12 MP (4000x3000) -> sampleSize 4 (1000x750)
    assertEquals(4, QrImageDecodeSupport.calculateSampleSize(4000, 3000, maxSide = 1400))
    // Foto 108 MP (12000x9000) -> sampleSize 16 (750x562)
    assertEquals(16, QrImageDecodeSupport.calculateSampleSize(12000, 9000, maxSide = 1400))

    // Payload enorme en SQLite queda acotado en JSON válido
    val oversized = "X".repeat(200_000)
    val sanitized = DiagnosticDatabase.sanitizePayloadForStorage(oversized, maxChars = 4096)
    assertTrue(sanitized.length <= 4096)
    assertTrue(sanitized.contains("\"truncadoPorSeguridad\":true"))
  }
}
