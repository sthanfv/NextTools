package com.nexttools.app

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.nexttools.app.core.privilege.PrivilegeCommandPolicy
import com.nexttools.app.data.scanner.QrUrlReputationSupport
import com.nexttools.app.data.security.MultiLayerVaultCipher
import com.nexttools.app.data.storage.PdfPrivacyToolboxEngine
import com.nexttools.app.data.storage.PhotoExifPrivacyEngine
import com.nexttools.app.ui.theme.AmoledSemanticColors
import com.nexttools.app.ui.theme.AmoledSurfaceColors
import com.nexttools.app.ui.theme.DarkSemanticColors
import com.nexttools.app.ui.theme.DarkSurfaceColors
import com.nexttools.app.ui.theme.LightSemanticColors
import com.nexttools.app.ui.theme.LightSurfaceColors
import com.nexttools.app.ui.theme.ScreenTestCalibrationColors
import com.nexttools.app.ui.theme.resolveSemanticColors
import java.io.File
import java.net.InetAddress
import java.net.Socket
import java.net.URI
import kotlin.math.max
import kotlin.math.min
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Pruebas unitarias JVM de verificación para la remediación integral de auditoría técnica v2.9.8:
 * - Bloque A: HTTPS obligatorio, reescritura IP fijada y bloqueo anti-DNS-rebinding en sockets, y rechazo de comillas en PrivilegeCommandPolicy.
 * - Bloque B: Contraste WCAG AA (≥ 4.5:1) de SemanticColors en Claro (blanco y canvasBase), Oscuro y Negro Puro AMOLED.
 * - Bloque C: Tope pre-Base64 y validación de llave extra en bóveda NX2, limpiador PDF copia-cero y aviso WebP.
 * - Bloque D: Filtro de idioma `es` y etiquetas `testTag` en navegación principal.
 */
class AuditRemediationV298Test {

  @Test
  fun bloqueA_qrUrlReputationPromueveHttpAHttpsFijaIpYBloqueaSocketsDesviados() {
    val upgraded = QrUrlReputationSupport.upgradeHttpUriToHttps(URI("http://bit.ly/nexttools?a=1#fin"))
    assertEquals("https://bit.ly/nexttools?a=1#fin", upgraded)

    val upgradedPort80 = QrUrlReputationSupport.upgradeHttpUriToHttps(URI("http://tinyurl.com:80/demo"))
    assertEquals("https://tinyurl.com/demo", upgradedPort80)

    assertNull(QrUrlReputationSupport.upgradeHttpUriToHttps(URI("https://bit.ly/ya-cifrado")))
    assertNull(QrUrlReputationSupport.upgradeHttpUriToHttps(URI("ftp://ejemplo.com/recurso")))

    val ipv4 = InetAddress.getByName("93.184.216.34")
    val pinnedV4 = QrUrlReputationSupport.buildPinnedHttpsUrl("https://example.com/ruta?x=1", ipv4)
    assertEquals("https://93.184.216.34/ruta?x=1" to "example.com", pinnedV4)

    val ipv6 = InetAddress.getByName("2606:2800:220:1:248:1893:25c8:1946")
    val pinnedV6 = QrUrlReputationSupport.buildPinnedHttpsUrl("https://example.com:8443/v2", ipv6)
    assertNotNull(pinnedV6)
    assertTrue(pinnedV6!!.first.startsWith("https://[") && pinnedV6.first.endsWith("]:8443/v2"))
    assertEquals("example.com:8443", pinnedV6.second)

    assertNull(QrUrlReputationSupport.buildPinnedHttpsUrl("http://example.com/sin-tls", ipv4))

    val pinnedFactory =
      QrUrlReputationSupport.createPinnedSslSocketFactory(
        pinnedAddress = ipv4,
        expectedHost = "example.com",
      )
    assertNotNull(pinnedFactory)
    assertTrue(pinnedFactory.supportedCipherSuites.isNotEmpty())

    val forgedLoopbackSocket =
      object : Socket() {
        override fun getInetAddress(): InetAddress = InetAddress.getByName("127.0.0.1")
      }
    try {
      pinnedFactory.createSocket(forgedLoopbackSocket, "example.com", 443, true)
      fail("Debió rechazar el socket desviado hacia 127.0.0.1")
    } catch (expected: SecurityException) {
      assertTrue(expected.message.orEmpty().contains("no coincide", ignoreCase = true))
    }

    val unconnectedSocket = Socket()
    try {
      pinnedFactory.createSocket(unconnectedSocket, "example.com", 443, true)
      fail("Debió rechazar un socket sin dirección remota validada")
    } catch (_: SecurityException) {
      // Comportamiento esperado
    }
  }

  @Test
  fun bloqueA_privilegeCommandPolicyRechazaComillasSimplesYDoblesEnArgumentos() {
    assertFalse(PrivilegeCommandPolicy.isAllowedCommand(arrayOf("pm", "enable", "'com.example.app'"), "com.nexttools.app"))
    assertFalse(PrivilegeCommandPolicy.isAllowedCommand(arrayOf("pm", "enable", "\"com.example.app\""), "com.nexttools.app"))
    assertTrue(PrivilegeCommandPolicy.isAllowedCommand(arrayOf("dumpsys", "battery"), "com.nexttools.app"))
  }

  @Test
  fun bloqueB_coloresSemanticosCumplenContrasteWcagAaEnClaroOscuroYAmoled() {
    assertEquals(LightSemanticColors, resolveSemanticColors(isDarkTheme = false, amoledBlackEnabled = false))
    assertEquals(LightSemanticColors, resolveSemanticColors(isDarkTheme = false, amoledBlackEnabled = true))
    assertEquals(DarkSemanticColors, resolveSemanticColors(isDarkTheme = true, amoledBlackEnabled = false))
    assertEquals(AmoledSemanticColors, resolveSemanticColors(isDarkTheme = true, amoledBlackEnabled = true))

    val lightTokens =
      listOf(
        "success" to LightSemanticColors.success,
        "warning" to LightSemanticColors.warning,
        "danger" to LightSemanticColors.danger,
        "info" to LightSemanticColors.info,
        "accentCyan" to LightSemanticColors.accentCyan,
        "accentIndigo" to LightSemanticColors.accentIndigo,
        "accentViolet" to LightSemanticColors.accentViolet,
      )
    lightTokens.forEach { (name, color) ->
      val ratioOnWhite = wcagContrastRatio(color, Color.White)
      val ratioOnCanvas = wcagContrastRatio(color, LightSurfaceColors.canvasBase)
      assertTrue(
        "LightSemanticColors.$name debe cumplir WCAG AA (≥ 4.5:1) sobre blanco; obtenido=$ratioOnWhite",
        ratioOnWhite >= 4.5,
      )
      assertTrue(
        "LightSemanticColors.$name debe cumplir WCAG AA (≥ 4.5:1) sobre canvasBase; obtenido=$ratioOnCanvas",
        ratioOnCanvas >= 4.5,
      )
    }

    val darkSurface = DarkSurfaceColors.cardSurface
    val amoledSurface = AmoledSurfaceColors.cardSurface
    val darkTokens =
      listOf(
        "success" to DarkSemanticColors.success,
        "warning" to DarkSemanticColors.warning,
        "danger" to DarkSemanticColors.danger,
        "info" to DarkSemanticColors.info,
        "accentCyan" to DarkSemanticColors.accentCyan,
        "accentIndigo" to DarkSemanticColors.accentIndigo,
        "accentViolet" to DarkSemanticColors.accentViolet,
      )
    darkTokens.forEach { (name, color) ->
      val darkRatio = wcagContrastRatio(color, darkSurface)
      val amoledRatio = wcagContrastRatio(color, amoledSurface)
      assertTrue("DarkSemanticColors.$name debe cumplir ≥ 4.5:1 sobre oscuro; obtenido=$darkRatio", darkRatio >= 4.5)
      assertTrue("AmoledSemanticColors.$name debe cumplir ≥ 4.5:1 sobre AMOLED; obtenido=$amoledRatio", amoledRatio >= 4.5)
    }

    assertEquals(Color(0xFFFF0000), ScreenTestCalibrationColors.PureRed)
    assertEquals(Color(0xFF00FF00), ScreenTestCalibrationColors.PureGreen)
    assertEquals(Color(0xFF0000FF), ScreenTestCalibrationColors.PureBlue)
  }

  @Test
  fun bloqueC_bovedaNx2LimitaTamanoPreBase64YDetectaLlaveExtraSobrante() {
    val oversizedNx2 = "${MultiLayerVaultCipher.PREFIX_V2}${"A".repeat(120_500)}"
    val rejectedV2 = MultiLayerVaultCipher.decryptAny(oversizedNx2, "ClaveSegura123!")
    assertFalse(rejectedV2.success)
    assertTrue(rejectedV2.message.contains("tamaño máximo", ignoreCase = true))

    val oversizedNt1 = "${MultiLayerVaultCipher.PREFIX_V1}${"A".repeat(120_500)}"
    val rejectedV1 = MultiLayerVaultCipher.decryptAny(oversizedNt1, "ClaveSegura123!")
    assertFalse(rejectedV1.success)
    assertTrue(rejectedV1.message.contains("tamaño máximo", ignoreCase = true))

    val encryptedSingleKey = MultiLayerVaultCipher.encryptV2("Secreto local verificado", "ClaveMaestra2026", extraSecret = "")
    assertTrue(encryptedSingleKey.success)

    val wrongExtra = MultiLayerVaultCipher.decryptAny(encryptedSingleKey.outputText, "ClaveMaestra2026", extraSecret = "LlaveInnecesaria")
    assertFalse(wrongExtra.success)
    assertTrue(wrongExtra.message.contains("no usa llave extra", ignoreCase = true))

    val opened = MultiLayerVaultCipher.decryptAny(encryptedSingleKey.outputText, "ClaveMaestra2026", extraSecret = "")
    assertTrue(opened.success)
    assertEquals("Secreto local verificado", opened.outputText)
  }

  @Test
  fun bloqueC_limpiadorPdfCopiaCeroPreservaLongitudExactaYWebpInformaExportacionJpeg() {
    val samplePdf =
      (
        "%PDF-1.7\n" +
          "1 0 obj << /Title (Reporte Privado) /Author (Usuario Real) /Creator (Suite Office) >> endobj\n" +
          "<x:xmpmeta xmlns:x=\"adobe:ns:meta/\"><rdf:RDF>MetadatoXmpOculto</rdf:RDF></x:xmpmeta>\n" +
          "%%EOF\n"
        ).toByteArray(Charsets.ISO_8859_1)

    val cleaned = PdfPrivacyToolboxEngine.cleanAndVerifyBytes(samplePdf, "auditoria.pdf")
    assertNotNull(cleaned)
    assertEquals("La limpieza en el lugar debe preservar exactamente la longitud para no romper xref", samplePdf.size, cleaned!!.cleanedBytes.size)
    assertTrue(cleaned.beforeReport.hasAnyMetadata)
    assertFalse(cleaned.afterReport.hasAnyMetadata)
    assertTrue(cleaned.xmpWiped)

    // Encabezado RIFF/WEBP mínimo válido
    val minimalWebp =
      byteArrayOf(
        'R'.code.toByte(), 'I'.code.toByte(), 'F'.code.toByte(), 'F'.code.toByte(),
        4, 0, 0, 0,
        'W'.code.toByte(), 'E'.code.toByte(), 'B'.code.toByte(), 'P'.code.toByte(),
      )
    val webpReport = PhotoExifPrivacyEngine.inspectBytes(minimalWebp)
    assertEquals("WebP", webpReport.formatLabel)
    assertTrue(webpReport.privacyVerdict.contains("JPEG", ignoreCase = true))
  }

  @Test
  fun bloqueD_buildGradleFiltraIdiomaEspanolYDbActualizaIndiceYControlesTienenTestTag() {
    val buildFile = listOf(File("build.gradle.kts"), File("app/build.gradle.kts")).firstOrNull { it.exists() }
    assertNotNull(buildFile)
    val gradleText = buildFile!!.readText()
    assertTrue(gradleText.contains("localeFilters += listOf(\"es\")"))

    val dbFile =
      listOf(
        File("src/main/kotlin/com/nexttools/app/data/storage/DiagnosticDatabase.kt"),
        File("app/src/main/kotlin/com/nexttools/app/data/storage/DiagnosticDatabase.kt"),
      ).firstOrNull { it.exists() }
    assertNotNull(dbFile)
    val dbText = dbFile!!.readText()
    assertTrue(dbText.contains("INDEX_CREATED_AT"))
    assertTrue(dbText.contains("DatabaseUtils.queryNumEntries"))

    val navBarsFile =
      listOf(
        File("src/main/kotlin/com/nexttools/app/ui/navigation/NavigationBars.kt"),
        File("app/src/main/kotlin/com/nexttools/app/ui/navigation/NavigationBars.kt"),
      ).firstOrNull { it.exists() }
    assertNotNull(navBarsFile)
    val navText = navBarsFile!!.readText()
    assertTrue(navText.contains("testTag(\"top_bar_search_button\")"))
    assertTrue(navText.contains("testTag(\"top_bar_offline_chip\")"))
    assertTrue(navText.contains("testTag(\"nav_tab_"))
  }

  private fun wcagContrastRatio(foreground: Color, background: Color): Double {
    val l1 = foreground.luminance().toDouble()
    val l2 = background.luminance().toDouble()
    val lighter = max(l1, l2)
    val darker = min(l1, l2)
    return (lighter + 0.05) / (darker + 0.05)
  }
}
