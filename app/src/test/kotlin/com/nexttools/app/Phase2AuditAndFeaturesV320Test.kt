package com.nexttools.app

import com.nexttools.app.core.notification.SmartChargeAction
import com.nexttools.app.core.notification.SmartChargeNotificationPolicy
import com.nexttools.app.data.network.NetworkDnsAndStabilityProbes
import com.nexttools.app.data.security.AutostartAndHiddenPermsAuditor
import com.nexttools.app.data.security.HiddenBgRiskFlag
import com.nexttools.app.data.storage.AlertPreferencesRepository
import com.nexttools.app.data.storage.HeavyFileBucket
import com.nexttools.app.data.storage.PdfPageCachePolicy
import com.nexttools.app.data.storage.PhotoCompressionEngine
import com.nexttools.app.data.storage.SafHeavyFilesAnalyzer
import com.nexttools.app.domain.model.LocalAlertConfig
import com.nexttools.app.domain.model.StorageCleanCandidate
import com.nexttools.app.domain.model.StorageCleanCategory
import com.nexttools.app.ui.NextToolsViewModel
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pruebas unitarias JVM que verifican:
 * - Hallazgos forenses corregidos de la Fase 1 (DoH anti-portal cautivo y métricas honestas de compresión).
 * - Fase 2A: Radar de Archivos Pesados SAF agrupados por categoría (>= 20 MB).
 * - Fase 2B: Radar de Inicio Automático y Permisos Ocultos en 2º plano.
 * - Fase 2C: Alerta Inteligente de Carga 80/85/90 % y píldora en vivo Android 16–17.
 * - Fase 2D: Mosaicos rápidos del sistema (Bloqueo Red y Monitor Salud) en AndroidManifest.
 */
class Phase2AuditAndFeaturesV320Test {

  @Test
  fun dohPayloadValidatorRejectsCaptivePortalHtmlAndAcceptsDnsJson() {
    val validCloudflare = """{"Status":0,"TC":false,"Answer":[{"name":"cloudflare.com","type":1,"data":"1.1.1.1"}]}"""
    val validGoogle = """{"Status":0,"AD":true}"""
    val captivePortalHtml = """<!DOCTYPE html><html><head><title>Iniciar sesión Wi-Fi</title></head><body>Portal</body></html>"""

    assertTrue(NetworkDnsAndStabilityProbes.isValidDohJsonPayload(validCloudflare))
    assertTrue(NetworkDnsAndStabilityProbes.isValidDohJsonPayload(validGoogle))
    assertFalse(NetworkDnsAndStabilityProbes.isValidDohJsonPayload(captivePortalHtml))
    assertFalse(NetworkDnsAndStabilityProbes.isValidDohJsonPayload(""))
    assertFalse(NetworkDnsAndStabilityProbes.isValidDohJsonPayload("""{"hello":"world"}"""))
  }

  @Test
  fun photoCompressionMetricsReportZeroSavingsHonestlyWhenAlreadyOptimized() {
    assertEquals(0, PhotoCompressionEngine.calculateSavingsPercent(originalBytes = 100_000L, compressedBytes = 110_000L))
    assertEquals(0, PhotoCompressionEngine.calculateSavingsPercent(originalBytes = 100_000L, compressedBytes = 100_000L))
    assertEquals(40, PhotoCompressionEngine.calculateSavingsPercent(originalBytes = 100_000L, compressedBytes = 60_000L))
  }

  @Test
  fun safHeavyFilesAnalyzerClassifiesAndGroupsCategoriesDescending() {
    assertEquals(HeavyFileBucket.VIDEOS, SafHeavyFilesAnalyzer.classifyBucket("vacaciones.MP4"))
    assertEquals(HeavyFileBucket.APKS, SafHeavyFilesAnalyzer.classifyBucket("app_backup.apks"))
    assertEquals(HeavyFileBucket.ARCHIVES, SafHeavyFilesAnalyzer.classifyBucket("respaldo.7z"))
    assertEquals(HeavyFileBucket.DOCUMENTS, SafHeavyFilesAnalyzer.classifyBucket("contrato.PDF"))
    assertEquals(HeavyFileBucket.AUDIO, SafHeavyFilesAnalyzer.classifyBucket("podcast.flac"))
    assertEquals(HeavyFileBucket.OTHER, SafHeavyFilesAnalyzer.classifyBucket("imagen_raw.bin"))

    val mb = 1024L * 1024L
    val candidates =
      listOf(
        StorageCleanCandidate("content://1", "clip1.mp4", "clip1.mp4", 60 * mb, StorageCleanCategory.ARCHIVO_GRANDE),
        StorageCleanCandidate("content://2", "clip2.mkv", "clip2.mkv", 40 * mb, StorageCleanCategory.ARCHIVO_GRANDE),
        StorageCleanCandidate("content://3", "respaldo.zip", "respaldo.zip", 35 * mb, StorageCleanCategory.ARCHIVO_GRANDE),
        StorageCleanCandidate("content://4", "chico.apk", "chico.apk", 8 * mb, StorageCleanCategory.APK_OBSOLETO),
        StorageCleanCandidate("content://5", "vacia", "vacia", 0L, StorageCleanCategory.CARPETA_VACIA),
      )

    val report = SafHeavyFilesAnalyzer.analyzeCandidates(candidates)
    assertEquals(3, report.totalHeavyCount)
    assertEquals(135 * mb, report.totalHeavyBytes)
    assertEquals(2, report.categories.size)
    assertEquals(HeavyFileBucket.VIDEOS, report.categories.first().bucket)
    assertEquals(100 * mb, report.categories.first().totalBytes)
    assertEquals("clip1.mp4", report.topHeavyFiles.first().candidate.displayName)
  }

  @Test
  fun autostartAuditorDetectsHiddenBackgroundFlagsAndCapsScore() {
    val perms =
      setOf(
        "android.permission.RECEIVE_BOOT_COMPLETED",
        "android.permission.SYSTEM_ALERT_WINDOW",
        "android.permission.ACCESS_BACKGROUND_LOCATION",
        "android.permission.SCHEDULE_EXACT_ALARM",
        "android.permission.FOREGROUND_SERVICE",
      )
    val flags = AutostartAndHiddenPermsAuditor.evaluateAppFlags(perms, isIgnoringBatteryOptimizations = true)
    assertTrue(HiddenBgRiskFlag.BATTERY_UNRESTRICTED in flags)
    assertTrue(HiddenBgRiskFlag.AUTOSTART_BOOT in flags)
    assertTrue(HiddenBgRiskFlag.OVERLAY_WINDOWS in flags)
    assertTrue(HiddenBgRiskFlag.BACKGROUND_LOCATION in flags)
    assertTrue(HiddenBgRiskFlag.EXACT_ALARMS in flags)
    assertTrue(HiddenBgRiskFlag.FOREGROUND_SERVICES in flags)
    assertEquals(100, AutostartAndHiddenPermsAuditor.computeRiskScore(flags))

    val cleanFlags = AutostartAndHiddenPermsAuditor.evaluateAppFlags(setOf("android.permission.INTERNET"), false)
    assertTrue(cleanFlags.isEmpty())
    assertEquals(0, AutostartAndHiddenPermsAuditor.computeRiskScore(cleanFlags))
  }

  @Test
  fun smartChargePolicyEmitsOngoingPillUnplugAlertOnceAndClearsWhenUnplugged() {
    val disabled = SmartChargeNotificationPolicy.evaluate(65, isCharging = true, enabled = false, targetPercent = 80, alreadyAlertedThisCycle = false)
    assertEquals(SmartChargeAction.CLEAR_PILL, disabled.action)

    val unplugged = SmartChargeNotificationPolicy.evaluate(65, isCharging = false, enabled = true, targetPercent = 80, alreadyAlertedThisCycle = false)
    assertEquals(SmartChargeAction.CLEAR_PILL, unplugged.action)

    val chargingBelow = SmartChargeNotificationPolicy.evaluate(64, isCharging = true, enabled = true, targetPercent = 80, alreadyAlertedThisCycle = false)
    assertEquals(SmartChargeAction.SHOW_ONGOING_PILL, chargingBelow.action)
    assertEquals(80, chargingBelow.progressPercent)
    assertEquals("64/80", chargingBelow.shortPillText)
    assertTrue(chargingBelow.shortPillText.length <= 7)

    val reachedFirstTime = SmartChargeNotificationPolicy.evaluate(80, isCharging = true, enabled = true, targetPercent = 80, alreadyAlertedThisCycle = false)
    assertEquals(SmartChargeAction.ALERT_UNPLUG_NOW, reachedFirstTime.action)

    val alreadyAlerted = SmartChargeNotificationPolicy.evaluate(82, isCharging = true, enabled = true, targetPercent = 80, alreadyAlertedThisCycle = true)
    assertEquals(SmartChargeAction.NONE, alreadyAlerted.action)

    val sanitizedLow = AlertPreferencesRepository.sanitizeConfig(LocalAlertConfig(smartChargeTargetPercent = 30))
    val sanitizedHigh = AlertPreferencesRepository.sanitizeConfig(LocalAlertConfig(smartChargeTargetPercent = 100))
    assertEquals(AlertPreferencesRepository.MIN_SMART_CHARGE_PCT, sanitizedLow.smartChargeTargetPercent)
    assertEquals(AlertPreferencesRepository.MAX_SMART_CHARGE_PCT, sanitizedHigh.smartChargeTargetPercent)
  }

  @Test
  fun quickSettingsTilesAndFirewallShortcutAreProperlyRegistered() {
    assertEquals(
      NextToolsViewModel.SHORTCUT_FIREWALL,
      NextToolsViewModel.sanitizeLaunchShortcut(NextToolsViewModel.SHORTCUT_FIREWALL),
    )

    val manifestFile =
      listOf(File("src/main/AndroidManifest.xml"), File("app/src/main/AndroidManifest.xml")).first { it.exists() }
    val manifestText = manifestFile.readText()
    assertTrue(manifestText.contains(".service.NextToolsFirewallTileService"))
    assertTrue(manifestText.contains(".service.NextToolsQuickCheckTileService"))
    assertTrue(manifestText.contains("android.permission.BIND_QUICK_SETTINGS_TILE"))
  }

  @Test
  fun pdfViewerSupportsZoomBoundsAndHighDetailRender() {
    assertEquals(1.0f, PdfPageCachePolicy.clampZoomScale(0.2f))
    assertEquals(3.5f, PdfPageCachePolicy.clampZoomScale(9.0f))
    val (zoomW, zoomH) = PdfPageCachePolicy.computeZoomedDimensions(595, 842, zoomScale = 2.2f)
    assertTrue("El ancho HD en zoom debe mejorar sobre 1280px", zoomW in 1800..2160)
    assertTrue("La altura HD debe respetar proporción A4 acotada", zoomH in 2500..3840)

    val viewerSources =
      listOf("PdfPageViewerDialog.kt", "PdfViewerControls.kt").joinToString("\n") { name ->
        listOf(
          File("src/main/kotlin/com/nexttools/app/ui/components/$name"),
          File("app/src/main/kotlin/com/nexttools/app/ui/components/$name"),
        ).first { it.exists() }.readText()
      }
    assertTrue(viewerSources.contains("detectTransformGestures"))
    assertTrue(viewerSources.contains("pdf_zoom_in_button"))
    assertTrue(viewerSources.contains("pdf_zoom_out_button"))
    assertTrue(viewerSources.contains("renderHighDetailPage"))
  }
}
