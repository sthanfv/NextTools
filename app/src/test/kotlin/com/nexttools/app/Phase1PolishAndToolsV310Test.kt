package com.nexttools.app

import com.nexttools.app.core.privilege.PowerRootGuard
import com.nexttools.app.data.network.DnsBenchmarkEntry
import com.nexttools.app.data.network.NetworkDnsAndStabilityProbes
import com.nexttools.app.data.network.StabilityTier
import com.nexttools.app.data.storage.PdfComposerAndMergerEngine
import com.nexttools.app.data.storage.PhotoCompressionEngine
import com.nexttools.app.data.storage.PhotoCompressionPreset
import com.nexttools.app.data.storage.PhotoExportFormat
import com.nexttools.app.ui.screens.isTelemetryProcessActionable
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pruebas unitarias de la Fase 1 (Interfaz Calma Material 3, detección pasiva de Root,
 * procesos accionables, compresor de fotos, Fotos a PDF / Unir PDFs y estabilidad + comparador DNS).
 */
class Phase1PolishAndToolsV310Test {

  private fun projectRoot(): File {
    val cwd = File(System.getProperty("user.dir") ?: ".")
    return if (File(cwd, "app/src/main/kotlin").exists()) cwd else cwd.parentFile ?: cwd
  }

  @Test
  fun passiveRootStatusMessage_handlesDetectedManagersAndSuCorrectly() {
    val magiskMsg =
      PowerRootGuard.buildPassiveRootStatusMessage(
        managerLabel = "Magisk",
        suBinaryVisible = true,
        rootGranted = false,
      )
    assertTrue(magiskMsg.contains("Magisk"))
    assertTrue(magiskMsg.contains("solicitar Root", ignoreCase = true))

    val suOnlyMsg =
      PowerRootGuard.buildPassiveRootStatusMessage(
        managerLabel = "",
        suBinaryVisible = true,
        rootGranted = false,
      )
    assertTrue(suOnlyMsg.contains("Root", ignoreCase = true))
    assertTrue(suOnlyMsg.contains("solicitar Root", ignoreCase = true))

    val noneMsg =
      PowerRootGuard.buildPassiveRootStatusMessage(
        managerLabel = "",
        suBinaryVisible = false,
        rootGranted = false,
      )
    assertTrue(noneMsg.contains("No se detectó", ignoreCase = true))

    val grantedMsg =
      PowerRootGuard.buildPassiveRootStatusMessage(
        managerLabel = "KernelSU",
        suBinaryVisible = true,
        rootGranted = true,
      )
    assertTrue(grantedMsg.contains("verificado", ignoreCase = true) && grantedMsg.contains("KernelSU"))
  }

  @Test
  fun rootManagerQueries_existOnlyInPowerManifest_neverInStandardOrMain() {
    val root = projectRoot()
    val powerManifest = File(root, "app/src/power/AndroidManifest.xml").readText()
    val mainManifest = File(root, "app/src/main/AndroidManifest.xml").readText()
    val installerManifest = File(root, "app/src/installer/AndroidManifest.xml").readText()

    assertTrue("El manifiesto Power debe declarar <queries> de Magisk", powerManifest.contains("com.topjohnwu.magisk"))
    assertTrue("El manifiesto Power debe declarar <queries> de KernelSU", powerManifest.contains("me.weishu.kernelsu"))
    assertTrue("El manifiesto Power debe declarar <queries> de APatch", powerManifest.contains("me.bmax.apatch"))
    assertFalse("El manifiesto principal no debe listar Magisk", mainManifest.contains("com.topjohnwu.magisk"))
    assertFalse("El manifiesto principal no debe listar KernelSU", mainManifest.contains("me.weishu.kernelsu"))
    assertFalse("El manifiesto installer no debe listar Magisk", installerManifest.contains("com.topjohnwu.magisk"))
  }

  @Test
  fun telemetryProcessSafety_blocksSystemAndKernelAllowsUserApps() {
    val ownPkg = "com.nexttools.app"
    assertTrue(isTelemetryProcessActionable("com.instagram.android", ownPkg))
    assertTrue(isTelemetryProcessActionable("com.spotify.music", ownPkg))
    assertFalse(isTelemetryProcessActionable("com.android.systemui", ownPkg))
    assertFalse(isTelemetryProcessActionable("android", ownPkg))
    assertFalse(isTelemetryProcessActionable("com.nexttools.app", ownPkg))
    assertFalse(isTelemetryProcessActionable("surfaceflinger", ownPkg))
    assertFalse(isTelemetryProcessActionable("kworker/u16:2", ownPkg))
    assertFalse(isTelemetryProcessActionable("com.android.phone", ownPkg))
  }

  @Test
  fun photoCompressionMath_computesSavingsAndScaledDimensionsAccurately() {
    assertEquals(50, PhotoCompressionEngine.calculateSavingsPercent(1_000_000L, 500_000L))
    assertEquals(0, PhotoCompressionEngine.calculateSavingsPercent(500_000L, 600_000L))
    assertEquals(0, PhotoCompressionEngine.calculateSavingsPercent(0L, 100L))

    assertEquals(1920 to 1080, PhotoCompressionEngine.computeScaledDimensions(3840, 2160, 1920))
    assertEquals(800 to 600, PhotoCompressionEngine.computeScaledDimensions(800, 600, 1920))
    assertEquals(720 to 1280, PhotoCompressionEngine.computeScaledDimensions(1440, 2560, 1280))

    val webpName = PhotoCompressionEngine.suggestCompressedFileName(PhotoExportFormat.WEBP, PhotoCompressionPreset.EQUILIBRADA, 12345L)
    assertEquals("foto_equilibrada_12345.webp", webpName)
    val jpgName = PhotoCompressionEngine.suggestCompressedFileName(PhotoExportFormat.JPEG, PhotoCompressionPreset.LIGERA, 99L)
    assertEquals("foto_ligera_99.jpg", jpgName)
  }

  @Test
  fun pdfComposerAndMerger_respectsA4AspectFitAndSafetyCaps() {
    val landscape = PdfComposerAndMergerEngine.computeFitRectInA4(imgWidth = 2000, imgHeight = 1000)
    assertTrue(landscape.left >= PdfComposerAndMergerEngine.A4_MARGIN_PT)
    assertTrue(landscape.right <= PdfComposerAndMergerEngine.A4_WIDTH_PT - PdfComposerAndMergerEngine.A4_MARGIN_PT)
    assertTrue(landscape.width > landscape.height)

    val portrait = PdfComposerAndMergerEngine.computeFitRectInA4(imgWidth = 1000, imgHeight = 2000)
    assertTrue(portrait.top >= PdfComposerAndMergerEngine.A4_MARGIN_PT)
    assertTrue(portrait.bottom <= PdfComposerAndMergerEngine.A4_HEIGHT_PT - PdfComposerAndMergerEngine.A4_MARGIN_PT)
    assertTrue(portrait.height > portrait.width)

    assertEquals(PdfComposerAndMergerEngine.MAX_IMAGES_TO_PDF, PdfComposerAndMergerEngine.clampImageCount(50))
    assertEquals(PdfComposerAndMergerEngine.MAX_MERGE_FILES, PdfComposerAndMergerEngine.clampMergeFileCount(20))
    assertTrue(PdfComposerAndMergerEngine.suggestOutputFileName("fotos", 42L).endsWith("_42.pdf"))
  }

  @Test
  fun networkStabilityVerdict_mapsLatencyJitterAndLossToEverydaySpanish() {
    val excellent = NetworkDnsAndStabilityProbes.evaluateStabilityVerdict(avgLatencyMs = 24L, jitterMs = 4L, packetLossPercent = 0)
    assertEquals(StabilityTier.EXCELENTE, excellent.tier)

    val stable = NetworkDnsAndStabilityProbes.evaluateStabilityVerdict(avgLatencyMs = 62L, jitterMs = 15L, packetLossPercent = 0)
    assertEquals(StabilityTier.ESTABLE, stable.tier)

    val regular = NetworkDnsAndStabilityProbes.evaluateStabilityVerdict(avgLatencyMs = 115L, jitterMs = 22L, packetLossPercent = 0)
    assertEquals(StabilityTier.REGULAR, regular.tier)

    val unstable = NetworkDnsAndStabilityProbes.evaluateStabilityVerdict(avgLatencyMs = 40L, jitterMs = 8L, packetLossPercent = 30)
    assertEquals(StabilityTier.INESTABLE, unstable.tier)
  }

  @Test
  fun dnsComparatorRanking_sortsFastestFirstAndHandlesUnreachable() {
    val report =
      NetworkDnsAndStabilityProbes.rankDnsEntries(
        targetDomain = "cloudflare.com",
        rawEntries =
          listOf(
            DnsBenchmarkEntry("DNS del sistema", "Proveedor actual", 64L, true),
            DnsBenchmarkEntry("Cloudflare (1.1.1.1)", "one.one.one.one", 19L, true),
            DnsBenchmarkEntry("Google (8.8.8.8)", "dns.google", 31L, true),
            DnsBenchmarkEntry("Quad9 (9.9.9.9)", "dns.quad9.net", null, false),
          ),
      )
    assertEquals("Cloudflare (1.1.1.1)", report.entries.first().providerName)
    assertTrue(report.entries.first().fastest)
    assertFalse(report.entries[1].fastest)
    assertEquals("Quad9 (9.9.9.9)", report.entries.last().providerName)
    assertFalse(report.entries.last().reachable)
    assertTrue(report.recommendation.contains("one.one.one.one"))
  }

  @Test
  fun calmMaterial3Grouping_isWiredInHardwareHealthAndNetworkProbes() {
    val root = projectRoot()
    val calmFile = File(root, "app/src/main/kotlin/com/nexttools/app/ui/components/CalmGroupedSection.kt")
    assertTrue("Debe existir CalmGroupedSection.kt", calmFile.exists())

    val healthTab = File(root, "app/src/main/kotlin/com/nexttools/app/ui/screens/HardwareHealthTab.kt").readText()
    assertTrue(healthTab.contains("CalmSectionHeader"))
    assertTrue(healthTab.contains("CalmGroupedCard"))

    val netScreen = File(root, "app/src/main/kotlin/com/nexttools/app/ui/screens/NetworkScreen.kt").readText()
    assertTrue(netScreen.contains("NetworkDnsComparatorCard"))
  }
}
