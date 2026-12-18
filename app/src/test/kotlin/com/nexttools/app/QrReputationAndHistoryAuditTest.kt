package com.nexttools.app

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import com.nexttools.app.data.scanner.BarcodeSecurityAnalyzer
import com.nexttools.app.data.scanner.QrScanHistoryRepository
import com.nexttools.app.data.scanner.QrUrlReputationSupport
import com.nexttools.app.domain.model.DiagnosticRecord
import com.nexttools.app.domain.model.SecurityRiskLevel
import com.nexttools.app.ui.theme.NextToolsMotion
import java.io.File
import java.net.Inet6Address
import java.net.InetAddress
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pruebas unitarias JVM rigurosas para reputación VirusTotal, defensa anti-SSRF del destapador de
 * acortadores y persistencia segura con miniaturas del historial QR/Barras.
 */
class QrReputationAndHistoryAuditTest {

  @Test
  fun virusTotalLookupNormalizesUrlsAndRejectsUnsafeSchemes() {
    val canonical = QrUrlReputationSupport.buildVirusTotalUrlLookup("https://example.com/")
    val upperWithDefaultPort = QrUrlReputationSupport.buildVirusTotalUrlLookup("https://EXAMPLE.COM:443")
    assertNotNull(canonical)
    assertEquals(canonical, upperWithDefaultPort)
    assertTrue(
      "El enlace VirusTotal debe contener exactamente 64 caracteres hexadecimales SHA-256",
      Regex("^https://www\\.virustotal\\.com/gui/url/[0-9a-f]{64}$").matches(canonical.orEmpty()),
    )

    val httpDefaultPort = QrUrlReputationSupport.normalizeUrlForVirusTotal("http://Example.Org:80/ruta?x=1")
    assertEquals("http://example.org/ruta?x=1", httpDefaultPort)

    val customPort = QrUrlReputationSupport.normalizeUrlForVirusTotal("https://example.org:8443/app")
    assertEquals("https://example.org:8443/app", customPort)

    val rejected =
      listOf(
        "",
        "   ",
        "javascript:alert(1)",
        "file:///etc/passwd",
        "tel:+525512345678",
        "https://evil.example/con espacios",
        "https://evil.example\\login",
        "https://evil.example/a\nb",
        "https://example.com/" + "a".repeat(2050),
      )
    rejected.forEach { bad ->
      assertNull("Se debió rechazar la URL insegura o malformada: $bad", QrUrlReputationSupport.buildVirusTotalUrlLookup(bad))
    }
  }

  @Test
  fun shortenerDetectionIdentifiesKnownRedirectorsOnly() {
    assertTrue(QrUrlReputationSupport.isShortenerUrl("https://bit.ly/3xDemo"))
    assertTrue(QrUrlReputationSupport.isShortenerUrl("http://TINYURL.COM/oferta"))
    assertTrue(QrUrlReputationSupport.isShortenerUrl("https://go.bit.ly/promo"))
    assertTrue(QrUrlReputationSupport.isShortenerUrl("https://t.co/abc123"))

    assertFalse(QrUrlReputationSupport.isShortenerUrl("https://example.com/bit.ly"))
    assertFalse(QrUrlReputationSupport.isShortenerUrl("https://notbit.ly/3xDemo"))
    assertFalse(QrUrlReputationSupport.isShortenerUrl("mailto:hola@bit.ly"))
    assertFalse(QrUrlReputationSupport.isShortenerUrl("WIFI:S:bit.ly;T:WPA;P:1234;;"))
  }

  @Test
  fun ssrfGuardBlocksPrivateLocalMetadataAndIpv4MappedIpv6Addresses() {
    val blockedIps =
      listOf(
        "0.0.0.0",
        "10.0.0.1",
        "100.64.0.1",
        "127.0.0.1",
        "169.254.169.254",
        "172.16.0.1",
        "172.31.255.254",
        "192.168.1.1",
        "198.18.0.1",
        "224.0.0.1",
        "::1",
        "fc00::1",
        "fd12:3456:789a::1",
        "fe80::1",
      )
    blockedIps.forEach { ip ->
      val addr = InetAddress.getByName(ip)
      assertTrue("La IP privada/local $ip debe ser bloqueada contra SSRF", QrUrlReputationSupport.isBlockedSsrfAddress(addr))
    }

    // IPv4-mapped IPv6 ::ffff:127.0.0.1 construido en bytes crudos
    val mappedLoopbackBytes = byteArrayOf(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, -1, -1, 127, 0, 0, 1)
    val mappedLoopback = Inet6Address.getByAddress(null, mappedLoopbackBytes, null)
    assertTrue("IPv4-mapped IPv6 hacia loopback debe bloquearse", QrUrlReputationSupport.isBlockedSsrfAddress(mappedLoopback))

    val allowedPublicIps = listOf("1.1.1.1", "8.8.8.8", "93.184.216.34", "2606:4700:4700::1111")
    allowedPublicIps.forEach { ip ->
      val addr = InetAddress.getByName(ip)
      assertFalse("La IP pública $ip debe permitirse", QrUrlReputationSupport.isBlockedSsrfAddress(addr))
    }
  }

  @Test
  fun outboundSyntaxAndShortenerResolverBlockUnsafeTargetsWithoutExternalIo() = runBlocking {
    assertNull(QrUrlReputationSupport.validateOutboundUrlSyntax("https://usuario:clave@bit.ly/abc"))
    assertNull(QrUrlReputationSupport.validateOutboundUrlSyntax("http://localhost/admin"))
    assertNull(QrUrlReputationSupport.validateOutboundUrlSyntax("http://router.local/panel"))
    assertNull(QrUrlReputationSupport.validateOutboundUrlSyntax("http://metadata.internal/token"))
    assertNull(QrUrlReputationSupport.validateOutboundUrlSyntax("ftp://example.com/file"))
    assertNotNull(QrUrlReputationSupport.validateOutboundUrlSyntax("https://bit.ly/valido"))

    val unsafeTargets =
      listOf(
        "http://127.0.0.1/panel",
        "http://192.168.1.1/login",
        "http://169.254.169.254/latest/meta-data/",
        "http://localhost:8080/internal",
        "javascript:alert(1)",
      )
    unsafeTargets.forEach { target ->
      val res = QrUrlReputationSupport.resolveShortenedUrlSafely(target)
      assertTrue("El destino peligroso $target debe bloquearse por seguridad", res.blockedBySafety)
      assertNotNull("Siempre debe devolver auditoría local del destino bloqueado", res.resolvedAudit)
    }
  }

  @Test
  fun thumbnailFileNameAndDirectoryContainmentBlockPathTraversal() {
    assertNull(QrScanHistoryRepository.sanitizeThumbnailFileName(null))
    assertNull(QrScanHistoryRepository.sanitizeThumbnailFileName(""))
    assertNull(QrScanHistoryRepository.sanitizeThumbnailFileName("../secret.jpg"))
    assertNull(QrScanHistoryRepository.sanitizeThumbnailFileName("/etc/passwd"))
    assertNull(QrScanHistoryRepository.sanitizeThumbnailFileName("qr_1710000000000_abcd1234.png"))
    assertNull(QrScanHistoryRepository.sanitizeThumbnailFileName("qr_123_abc.jpg"))

    val validName = "qr_1710000000000_ab12cd34.jpg"
    assertEquals(validName, QrScanHistoryRepository.sanitizeThumbnailFileName(validName))

    val tempRoot = Files.createTempDirectory("nexttools_qr_thumbs_test").toFile()
    try {
      val thumbsDir = File(tempRoot, "qr_thumbs").apply { mkdirs() }
      val validFile = File(thumbsDir, validName).apply { writeBytes(byteArrayOf(1, 2, 3)) }
      val outsideFile = File(tempRoot, "outside.jpg").apply { writeBytes(byteArrayOf(9, 9)) }

      assertTrue(QrScanHistoryRepository.isFileInsideDir(validFile, thumbsDir))
      assertFalse(QrScanHistoryRepository.isFileInsideDir(outsideFile, thumbsDir))
      assertEquals(validFile.absolutePath, QrScanHistoryRepository.resolveSafeThumbnailPath(thumbsDir, validName))
      assertNull(QrScanHistoryRepository.resolveSafeThumbnailPath(thumbsDir, "../outside.jpg"))
      assertNull(QrScanHistoryRepository.resolveSafeThumbnailPath(thumbsDir, "qr_1710000000000_deadbeef.jpg"))
    } finally {
      tempRoot.deleteRecursively()
    }
  }

  @Test
  fun historyPayloadRoundTripRedactsWifiSecretsProtectsHighRiskAndSupportsLegacyRecords() {
    val tempRoot = Files.createTempDirectory("nexttools_qr_history_test").toFile()
    try {
      val thumbsDir = File(tempRoot, "qr_thumbs").apply { mkdirs() }
      val thumbName = "qr_1710000000123_deadbeef.jpg"
      val thumbFile = File(thumbsDir, thumbName).apply { writeBytes(byteArrayOf(0xFF.toByte(), 0xD8.toByte())) }

      // 1) Enlace desde galería con miniatura válida
      val urlAudit = BarcodeSecurityAnalyzer.inspectAndClassify("https://bit.ly/ejemplo-seguro", "Código QR")
      val (urlSummary, urlJson) =
        QrScanHistoryRepository.buildHistoryPayload(urlAudit, QrScanHistoryRepository.SOURCE_GALLERY, thumbName)
      val urlRecord = DiagnosticRecord(10L, 1_710_000_000_123L, "ESCÁNER QR", "Código QR • Enlace Web", urlSummary, urlJson)
      val parsedUrl = QrScanHistoryRepository.parseHistoryEntry(urlRecord, thumbsDir)
      assertEquals(QrScanHistoryRepository.SOURCE_GALLERY, parsedUrl.sourceLabel)
      assertEquals(thumbFile.absolutePath, parsedUrl.thumbnailPath)
      assertEquals("https://bit.ly/ejemplo-seguro", parsedUrl.audit.rawValue)
      assertEquals(SecurityRiskLevel.REVISION, parsedUrl.audit.securityRisk)
      assertTrue(parsedUrl.audit.securityWarnings.isNotEmpty())

      // 2) Wi-Fi con contraseña: jamás persiste la clave ni la miniatura
      val wifiAudit = BarcodeSecurityAnalyzer.inspectAndClassify("WIFI:T:WPA;S:MiCasa5G;P:SuperSecreta99;;", "Código QR")
      val (wifiSummary, wifiJson) =
        QrScanHistoryRepository.buildHistoryPayload(wifiAudit, QrScanHistoryRepository.SOURCE_GALLERY, thumbName)
      assertFalse("La clave Wi-Fi no debe aparecer en el resumen", wifiSummary.contains("SuperSecreta99"))
      assertFalse("La clave Wi-Fi no debe aparecer en el JSON", wifiJson.contains("SuperSecreta99"))
      assertTrue("El JSON debe marcar credenciales protegidas", wifiJson.contains("[OCULTA]"))
      assertFalse("Los códigos Wi-Fi con contraseña no deben guardar miniatura", wifiJson.contains("thumbnailFile"))
      val wifiRecord = DiagnosticRecord(11L, 1_710_000_000_200L, "ESCÁNER QR", "Código QR • Red Wi-Fi", wifiSummary, wifiJson)
      val parsedWifi = QrScanHistoryRepository.parseHistoryEntry(wifiRecord, thumbsDir)
      assertNull(parsedWifi.audit.wifiPassword)
      assertNull(parsedWifi.thumbnailPath)
      assertEquals("MiCasa5G", parsedWifi.audit.wifiSsid)

      // 3) Registro manipulado con riesgo ALTO + JSON null nunca expone actionableUrl ni ruta "null"
      val tamperedJson =
        """{"format":"Código QR","category":"Enlace Web","risk":"ALTO","value":"http://192.168.1.9/login.apk","actionableUrl":"http://192.168.1.9/login.apk","thumbnailFile":null}"""
      val highRiskRecord = DiagnosticRecord(12L, 1_710_000_000_300L, "ESCÁNER QR", "Código QR", "Alto", tamperedJson)
      val parsedHigh = QrScanHistoryRepository.parseHistoryEntry(highRiskRecord, thumbsDir)
      assertEquals(SecurityRiskLevel.ALTO, parsedHigh.audit.securityRisk)
      assertNull("Un registro ALTO jamás debe restaurar actionableUrl", parsedHigh.audit.actionableUrl)
      assertNull("thumbnailFile null no debe convertirse en texto literal", parsedHigh.thumbnailPath)

      // 4) Compatibilidad retroactiva con registros JSON antiguos (v2.4.4 sin source ni thumbnailFile)
      val legacyJson = """{"format":"Código QR","category":"Enlace Web","risk":"SEGURO","value":"https://example.com"}"""
      val legacyRecord = DiagnosticRecord(13L, 1_710_000_000_400L, "ESCÁNER QR", "Código QR • Enlace Web", "Seguro", legacyJson)
      val parsedLegacy = QrScanHistoryRepository.parseHistoryEntry(legacyRecord, thumbsDir)
      assertEquals(QrScanHistoryRepository.SOURCE_CAMERA, parsedLegacy.sourceLabel)
      assertNull(parsedLegacy.thumbnailPath)
      assertEquals("https://example.com", parsedLegacy.audit.rawValue)
    } finally {
      tempRoot.deleteRecursively()
    }
  }

  @Test
  fun qrUiGuardsKeepCautionBannerVirusTotalOfflineProtectionAndPersistentHistory() {
    val root = locateProjectRoot()
    val resultCardCode = File(root, "app/src/main/kotlin/com/nexttools/app/ui/components/QrScannerResultCards.kt").readText()
    assertTrue(
      "QrScannerResultCards debe incluir el aviso preventivo al usuario",
      resultCardCode.contains("Ten cuidado con lo que escaneas"),
    )
    assertTrue(
      "QrScannerResultCards debe ofrecer consulta bajo clic a VirusTotal",
      resultCardCode.contains("buildVirusTotalUrlLookup") && resultCardCode.contains("VirusTotal"),
    )
    assertTrue(
      "QrScannerResultCards debe bloquear VirusTotal y destapador cuando Modo Offline está activo",
      resultCardCode.contains("Modo 100 % Offline activo"),
    )
    assertTrue(
      "QrScannerResultCards debe ofrecer destapador seguro para acortadores",
      resultCardCode.contains("resolveShortenedUrlSafely") && resultCardCode.contains("Ver destino real"),
    )

    val tabCode = File(root, "app/src/main/kotlin/com/nexttools/app/ui/screens/QrBarcodeScannerTab.kt").readText()
    assertTrue(
      "QrBarcodeScannerTab debe renderizar el historial persistente QR",
      tabCode.contains("QrPersistentHistoryCard"),
    )
    assertTrue(
      "QrBarcodeScannerTab debe conservar el apagado de linterna en ON_STOP",
      tabCode.contains("Lifecycle.Event.ON_STOP"),
    )
  }

  @Test
  fun qrResultCardMotionTokensAndReducedMotionDegradationAreConsistent() {
    // Clave determinista de AnimatedContent para resultados QR
    assertEquals("qr_result_empty", NextToolsMotion.resolveQrResultTransitionKey(null, null, null))
    assertEquals("qr_result_empty", NextToolsMotion.resolveQrResultTransitionKey("   ", "Código QR", 10L))
    val keyA = NextToolsMotion.resolveQrResultTransitionKey("https://example.com", "Código QR", 100L)
    val keyASame = NextToolsMotion.resolveQrResultTransitionKey("https://example.com", "Código QR", 100L)
    val keyB = NextToolsMotion.resolveQrResultTransitionKey("https://otra.example", "Código QR", 200L)
    assertEquals(keyA, keyASame)
    assertNotEquals(keyA, keyB)

    // Degradación estricta de accesibilidad cuando las animaciones del sistema están desactivadas
    assertEquals(EnterTransition.None, NextToolsMotion.qrDetailRevealEnter(animatorsEnabled = false))
    assertEquals(ExitTransition.None, NextToolsMotion.qrDetailRevealExit(animatorsEnabled = false))
    assertNotEquals(EnterTransition.None, NextToolsMotion.qrDetailRevealEnter(animatorsEnabled = true))
    assertNotEquals(ExitTransition.None, NextToolsMotion.qrDetailRevealExit(animatorsEnabled = true))

    val reducedCardSpec = NextToolsMotion.qrResultCardTransitionSpec(animatorsEnabled = false)
    assertEquals(EnterTransition.None, reducedCardSpec.targetContentEnter)
    assertEquals(ExitTransition.None, reducedCardSpec.initialContentExit)
    val activeCardSpec = NextToolsMotion.qrResultCardTransitionSpec(animatorsEnabled = true, hasTargetResult = true)
    assertNotEquals(EnterTransition.None, activeCardSpec.targetContentEnter)
    assertNotEquals(ExitTransition.None, activeCardSpec.initialContentExit)

    val reducedInlineSpec = NextToolsMotion.qrInlineSwapTransitionSpec(animatorsEnabled = false)
    assertEquals(EnterTransition.None, reducedInlineSpec.targetContentEnter)
    assertEquals(ExitTransition.None, reducedInlineSpec.initialContentExit)
    assertNotNull(NextToolsMotion.qrRiskColorSpec(animatorsEnabled = false))
    assertNotNull(NextToolsMotion.qrRiskColorSpec(animatorsEnabled = true))

    // Verificación de cableado en las pantallas y tarjetas QR
    val root = locateProjectRoot()
    val tabCode = File(root, "app/src/main/kotlin/com/nexttools/app/ui/screens/QrBarcodeScannerTab.kt").readText()
    assertTrue(tabCode.contains("AnimatedContent") && tabCode.contains("qrResultCardTransitionSpec"))
    assertTrue(tabCode.contains("LocalSystemAnimatorsEnabled"))

    val cardCode = File(root, "app/src/main/kotlin/com/nexttools/app/ui/components/QrScannerResultCards.kt").readText()
    assertTrue(cardCode.contains("animateColorAsState") && cardCode.contains("qrRiskColorSpec"))
    assertTrue(cardCode.contains("AnimatedVisibility") && cardCode.contains("qrDetailRevealEnter"))
    assertTrue(cardCode.contains("AnimatedContent") && cardCode.contains("qrInlineSwapTransitionSpec"))

    val histCode = File(root, "app/src/main/kotlin/com/nexttools/app/ui/components/QrHistorySectionCard.kt").readText()
    assertTrue(histCode.contains("AnimatedContent") && histCode.contains("key(entry.recordId)"))
  }

  private fun locateProjectRoot(): File {
    var dir = File(System.getProperty("user.dir") ?: ".").absoluteFile
    repeat(4) {
      if (File(dir, "app/src/main/kotlin").exists()) return dir
      dir = dir.parentFile ?: return dir
    }
    return File(".").absoluteFile
  }
}
