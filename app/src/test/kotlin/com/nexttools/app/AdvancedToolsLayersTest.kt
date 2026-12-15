package com.nexttools.app

import com.nexttools.app.core.privilege.PowerRootGuard
import com.nexttools.app.core.privilege.PrivilegeCommandPolicy
import com.nexttools.app.data.hardware.DeepBatteryDiagnosticsEngine
import com.nexttools.app.data.network.CellularInspector
import com.nexttools.app.data.network.LocalFirewallRepository
import com.nexttools.app.data.network.WifiSpectrumAnalyzer
import com.nexttools.app.data.storage.AppStorageStatsRepository
import com.nexttools.app.domain.model.AppStorageBreakdown
import com.nexttools.app.domain.model.ManagedAppItem
import com.nexttools.app.domain.model.WifiAccessPointInfo
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Suite de pruebas unitarias para las 8 capas de herramientas en los 3 niveles de privilegio:
 * Capa 1 (StorageStats), Capa 2 (Espectro Wi-Fi), Capa 3 (Celular 4G/5G), Capa 4 (Firewall VPN),
 * Capas 5–6 (Política anti-inyección Shizuku), Capa 7 (BMS dumpsys) y Capa 8 (aislamiento Root).
 */
class AdvancedToolsLayersTest {

  @Test
  fun capa1_storageStats_calculaResumenYOrdenaMayorCacheCorrectamente() {
    val apps =
      listOf(
        ManagedAppItem(appName = "Navegador", packageName = "com.example.browser", sizeMb = 40f, isSystemApp = false),
        ManagedAppItem(appName = "Galería", packageName = "com.example.gallery", sizeMb = 20f, isSystemApp = false),
      )
    val breakdowns =
      mapOf(
        "com.example.browser" to
          AppStorageBreakdown(
            packageName = "com.example.browser",
            apkBytes = 50_000_000L,
            dataBytes = 120_000_000L,
            cacheBytes = 350_000_000L,
          ),
        "com.example.gallery" to
          AppStorageBreakdown(
            packageName = "com.example.gallery",
            apkBytes = 15_000_000L,
            dataBytes = 30_000_000L,
            cacheBytes = 25_000_000L,
          ),
      )

    val (enriched, summary) = AppStorageStatsRepository.mergeBreakdowns(apps, breakdowns, hasUsagePermission = true)

    assertTrue(summary.hasUsageAccessPermission)
    assertEquals(2, summary.analyzedAppsCount)
    assertEquals(375_000_000L, summary.totalCacheBytes)
    assertEquals("com.example.browser", summary.topCacheApps.first().packageName)
    assertTrue(enriched.all { it.hasRealStorageStats })
  }

  @Test
  fun capa2_wifiSpectrum_calculaCanalesYRecomiendaCanalMasLimpio() {
    assertEquals(1, WifiSpectrumAnalyzer.frequencyToChannel(2412))
    assertEquals(6, WifiSpectrumAnalyzer.frequencyToChannel(2437))
    assertEquals(11, WifiSpectrumAnalyzer.frequencyToChannel(2462))
    assertEquals(36, WifiSpectrumAnalyzer.frequencyToChannel(5180))
    assertEquals(WifiSpectrumAnalyzer.BAND_6_GHZ, WifiSpectrumAnalyzer.frequencyToBandLabel(6115))
    assertEquals("AA:BB:CC:••:••:FF", WifiSpectrumAnalyzer.maskBssid("AA:BB:CC:DD:EE:FF"))

    val crowdedAps =
      listOf(
        WifiAccessPointInfo("Red1", "aa", 2412, 1, WifiSpectrumAnalyzer.BAND_2_4_GHZ, 20, -45, "WPA3"),
        WifiAccessPointInfo("Red2", "bb", 2417, 2, WifiSpectrumAnalyzer.BAND_2_4_GHZ, 20, -52, "WPA2"),
        WifiAccessPointInfo("Red3", "cc", 2437, 6, WifiSpectrumAnalyzer.BAND_2_4_GHZ, 20, -50, "WPA2"),
      )

    val recs = WifiSpectrumAnalyzer.computeRecommendations(crowdedAps)
    val rec24 = recs.first { it.bandLabel == WifiSpectrumAnalyzer.BAND_2_4_GHZ }
    assertEquals("Debe recomendar canal 11 libre de interferencias", 11, rec24.bestChannel)
    assertEquals(0, rec24.overlappingNetworks)
  }

  @Test
  fun capa3_cellularInspector_mapeaBandasLteNrYCalidadRsrp() {
    assertEquals("B3 (1800 MHz)", CellularInspector.resolveLteBandFromEarfcn(1500))
    assertEquals("B28 (700 MHz)", CellularInspector.resolveLteBandFromEarfcn(9400))
    assertEquals("n78 (3.5 GHz)", CellularInspector.resolveNrBandFromArfcn(632000))
    assertEquals("Excelente", CellularInspector.classifyRsrpQuality(-76))
    assertEquals("Buena", CellularInspector.classifyRsrpQuality(-90))
    assertEquals("Débil", CellularInspector.classifyRsrpQuality(-118))
  }

  @Test
  fun capa4_cortafuegosLocal_protegeNextToolsYPaquetesCriticosDelSistema() {
    assertFalse(LocalFirewallRepository.isPackageEligibleForFirewall("com.nexttools.app", "com.nexttools.app"))
    assertFalse(LocalFirewallRepository.isPackageEligibleForFirewall("com.android.systemui", "com.nexttools.app"))
    assertFalse(LocalFirewallRepository.isPackageEligibleForFirewall("android", "com.nexttools.app"))
    assertTrue(LocalFirewallRepository.isPackageEligibleForFirewall("com.example.socialapp", "com.nexttools.app"))
  }

  @Test
  fun capas5y6_politicaShizuku_aceptaListaBlancaYBloqueaInyeccionesYBootloop() {
    val own = "com.nexttools.app"

    // Comandos legítimos Nivel 2 permitidos
    assertTrue(PrivilegeCommandPolicy.isAllowedCommand(arrayOf("pm", "trim-caches", "4096G"), own))
    assertTrue(PrivilegeCommandPolicy.isAllowedCommand(arrayOf("am", "force-stop", "com.example.game"), own))
    assertTrue(
      PrivilegeCommandPolicy.isAllowedCommand(
        arrayOf("cmd", "package", "compile", "-m", "speed-profile", "-f", "com.example.game"),
        own,
      ),
    )
    assertTrue(
      PrivilegeCommandPolicy.isAllowedCommand(
        arrayOf("cmd", "appops", "set", "com.example.game", "RUN_IN_BACKGROUND", "ignore"),
        own,
      ),
    )
    assertTrue(PrivilegeCommandPolicy.isAllowedCommand(arrayOf("dumpsys", "battery"), own))
    assertTrue(
      PrivilegeCommandPolicy.isAllowedCommand(
        arrayOf("pm", "grant", own, "android.permission.BATTERY_STATS"),
        own,
      ),
    )

    // Bloqueo de shells arbitrarios, metacaracteres e intentos anti-bootloop
    assertFalse(PrivilegeCommandPolicy.isAllowedCommand(arrayOf("sh", "-c", "id"), own))
    assertFalse(PrivilegeCommandPolicy.isAllowedCommand(arrayOf("su", "-c", "id"), own))
    assertFalse(
      PrivilegeCommandPolicy.isAllowedCommand(
        arrayOf("pm", "disable-user", "--user", "0", "com.android.systemui"),
        own,
      ),
    )
    assertFalse(
      PrivilegeCommandPolicy.isAllowedCommand(
        arrayOf("am", "force-stop", "com.example.app;rm -rf /"),
        own,
      ),
    )
    assertFalse(
      PrivilegeCommandPolicy.isAllowedCommand(
        arrayOf("pm", "grant", "com.other.app", "android.permission.BATTERY_STATS"),
        own,
      ),
    )
  }

  @Test
  fun capa7_deepBatteryEngine_extraeCiclosSaludYDespertadoresDesdeDumpsys() {
    val sampleBattery =
      """
      Current Battery Service state:
        AC powered: false
        level: 80
        Charge counter: 3520000
        Cycle count: 214
      """.trimIndent()
    val sampleAlarm =
      """
      Alarm Stats:
        u0a201:com.example.chat +12s running, 64 wakeups:
        u0a205:com.example.news +4s running, 18 wakeups:
      """.trimIndent()

    val report =
      DeepBatteryDiagnosticsEngine.parseDeepBatteryOutputs(
        batteryDump = sampleBattery,
        alarmDump = sampleAlarm,
        fallbackDesignMah = 5000,
      )

    assertTrue(report.availableViaShizuku)
    assertEquals(214, report.cycleCount)
    assertEquals(3520, report.chargeCounterMah)
    assertEquals(4400, report.fullChargeCapacityMah)
    assertEquals(88, report.estimatedHealthPercent)
    assertEquals(2, report.topWakeupDrainers.size)
    assertEquals("com.example.chat", report.topWakeupDrainers.first().packageName)
    assertEquals(64, report.topWakeupDrainers.first().wakeupsCount)
  }

  @Test
  fun capa8_powerRootGuardYAislamientoPlayStore_garantizaCeroSuEnStandard() {
    // Rango de carga y lista blanca sysfs
    assertTrue(PowerRootGuard.isChargeLimitValid(80))
    assertFalse(PowerRootGuard.isChargeLimitValid(40))
    assertFalse(PowerRootGuard.isChargeLimitValid(105))
    assertTrue(PowerRootGuard.isAllowedChargeControlNode("/sys/class/power_supply/battery/input_suspend"))
    assertFalse(PowerRootGuard.isAllowedChargeControlNode("/sys/class/power_supply/battery/custom_hack"))

    // Confinamiento de rutas huérfanas
    assertTrue(PowerRootGuard.isSafeOrphanPath("/data/anr/anr_2026_01.txt"))
    assertTrue(PowerRootGuard.isSafeOrphanPath("/data/media/0/Android/data/com.old.uninstalled"))
    assertFalse(PowerRootGuard.isSafeOrphanPath("/data/media/0/Android/data/../../system"))
    assertFalse(PowerRootGuard.isSafeOrphanPath("/system/priv-app/SystemUI"))
    assertEquals(
      "com.old.uninstalled",
      PowerRootGuard.extractAndroidDataPackage("/data/media/0/Android/data/com.old.uninstalled"),
    )

    // Auditoría estática inmutable: el binario estándar de Google Play JAMÁS contiene invocaciones 'su'
    val standardBackend = resolveAppFile("src/standard/kotlin/com/nexttools/app/data/privilege/RootPowerBackend.kt")
    assertNotNull("Debe existir src/standard/kotlin/.../RootPowerBackend.kt", standardBackend)
    val content = standardBackend!!.readText()
    assertFalse(
      "El stub estándar Google Play jamás debe invocar ProcessBuilder ni Runtime.exec",
      content.contains("ProcessBuilder") || content.contains("Runtime.getRuntime") || content.contains("\"su\""),
    )
  }

  private fun resolveAppFile(relativePath: String): File? {
    val candidates = listOf(File(relativePath), File("app/$relativePath"))
    return candidates.firstOrNull { it.exists() }
  }
}
