package com.nexttools.app

import com.nexttools.app.data.scanner.BarcodeSecurityAnalyzer
import com.nexttools.app.domain.model.SecurityRiskLevel
import com.nexttools.app.domain.model.StorageCleanCandidate
import com.nexttools.app.domain.model.StorageCleanCategory
import com.nexttools.app.ui.components.QuickToolSearchCatalog
import com.nexttools.app.ui.viewmodel.StorageAndSecurityViewModel
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pruebas unitarias JVM (NextTools v2.3.0) para validar el Escáner QR/Barras Anti-Phishing,
 * borrado parcial SAF, buscador rápido de herramientas y cumplimiento estricto de Google Play Store.
 */
class NextToolsPlayStoreAndScannerTest {

  @Test
  fun escanerQr_auditaUrlsAntiPhishing_wifiYCodigosProducto() {
    val cleanHttps = BarcodeSecurityAnalyzer.inspectAndClassify("https://github.com/sthanfv", "Código QR")
    assertEquals(SecurityRiskLevel.SEGURO, cleanHttps.securityRisk)

    val httpIp = BarcodeSecurityAnalyzer.inspectAndClassify("http://192.168.1.50/panel", "Código QR")
    assertEquals(SecurityRiskLevel.ALTO, httpIp.securityRisk)
    assertTrue(httpIp.securityWarnings.size >= 2)

    val punycode = BarcodeSecurityAnalyzer.inspectAndClassify("https://xn--pple-43d.com/auth", "Código QR")
    assertEquals(SecurityRiskLevel.ALTO, punycode.securityRisk)

    val apkDrop = BarcodeSecurityAnalyzer.inspectAndClassify("https://ejemplo.com/app/update.apk", "Código QR")
    assertEquals(SecurityRiskLevel.ALTO, apkDrop.securityRisk)

    val shortener = BarcodeSecurityAnalyzer.inspectAndClassify("https://bit.ly/3xDemo", "Código QR")
    assertEquals(SecurityRiskLevel.REVISION, shortener.securityRisk)

    val wifiSecure = BarcodeSecurityAnalyzer.inspectAndClassify("WIFI:S:MiFibra_5G;T:WPA;P:SuperClave99;;", "Código QR")
    assertEquals(SecurityRiskLevel.SEGURO, wifiSecure.securityRisk)
    assertEquals("MiFibra_5G", wifiSecure.wifiSsid)
    assertEquals("SuperClave99", wifiSecure.wifiPassword)
    assertEquals("WPA", wifiSecure.wifiSecurityType)

    val wifiOpen = BarcodeSecurityAnalyzer.inspectAndClassify("WIFI:S:CafeAbierto;T:nopass;;", "Código QR")
    assertEquals(SecurityRiskLevel.REVISION, wifiOpen.securityRisk)

    val eanProduct = BarcodeSecurityAnalyzer.inspectAndClassify("7501055300075", "EAN-13")
    assertEquals(SecurityRiskLevel.SEGURO, eanProduct.securityRisk)
    assertTrue(eanProduct.semanticCategory.contains("producto", ignoreCase = true))
  }

  @Test
  fun limpiadorSaf_mantieneArchivosCuandoAndroidRechazaBorradoParcial() {
    val c1 = StorageCleanCandidate("content://doc/1", "viejo.apk", "Download", 10_000L, StorageCleanCategory.APK_OBSOLETO)
    val c2 = StorageCleanCandidate("content://doc/2", "protegido.tmp", "Download", 4_000L, StorageCleanCategory.TEMPORAL)
    val remaining = StorageAndSecurityViewModel.filterRemainingCandidates(listOf(c1, c2), setOf("content://doc/1"))

    assertEquals(1, remaining.size)
    assertEquals("content://doc/2", remaining.first().uriString)
  }

  @Test
  fun buscadorRapido_encuentraHerramientasClave() {
    assertTrue(QuickToolSearchCatalog.filter("qr").any { it.id == "qr_scanner" })
    assertTrue(QuickToolSearchCatalog.filter("lan").any { it.id == "lan_scanner" })
    assertTrue(QuickToolSearchCatalog.filter("duplicados").any { it.id == "saf_cleaner" })
    assertTrue(QuickToolSearchCatalog.filter("pdf").any { it.id == "history_export" })
  }

  @Test
  fun cumplimientoPlayStore_sinRootNiReflexionNoSdkEnCodigoPrincipal() {
    val sourceRoots = listOf(File("src/main/kotlin"), File("app/src/main/kotlin"))
    val kotlinDir = sourceRoots.firstOrNull { it.exists() && it.isDirectory }!!
    val forbiddenTokens =
      listOf(
        "ProcessBuilder(\"su\"",
        "android.os.SystemProperties",
        "com.android.internal.os.PowerProfile",
        "killBackgroundProcesses",
      )
    val hits = mutableListOf<String>()
    kotlinDir.walkTopDown()
      .filter { it.isFile && it.extension == "kt" }
      .forEach { file ->
        val content = file.readText()
        forbiddenTokens.forEach { token ->
          if (content.contains(token)) hits.add("${file.name}: contiene '$token'")
        }
      }
    assertTrue("Hallazgos bloqueantes de Play Store: $hits", hits.isEmpty())
  }
}
