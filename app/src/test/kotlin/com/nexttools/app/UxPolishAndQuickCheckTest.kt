package com.nexttools.app

import com.nexttools.app.domain.model.HardwareSnapshot
import com.nexttools.app.domain.model.NetworkSnapshot
import com.nexttools.app.ui.components.QuickCheckStatus
import com.nexttools.app.ui.components.QuickHealthCheckPolicy
import com.nexttools.app.ui.components.QuickToolSearchCatalog
import com.nexttools.app.ui.components.QuickToolUsagePolicy
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pruebas unitarias JVM y guardia de estándares Android/Google para:
 * 1) Recientes y favoritas del Buscador Rápido (`QuickToolUsagePolicy`),
 * 2) Chequeo Rápido de 3 pilares (`QuickHealthCheckPolicy`),
 * 3) Revelado circular en sub-pestañas y estados iniciales guiados Material 3.
 */
class UxPolishAndQuickCheckTest {

  @Test
  fun politicaDeRecientesYFavoritasRespetaTopesOrdenYSanitizacion() {
    var recents = emptyList<String>()
    recents = QuickToolUsagePolicy.recordRecent(recents, "qr_scanner")
    recents = QuickToolUsagePolicy.recordRecent(recents, "wifi_state")
    recents = QuickToolUsagePolicy.recordRecent(recents, "power_monitor")
    recents = QuickToolUsagePolicy.recordRecent(recents, "saf_cleaner")
    recents = QuickToolUsagePolicy.recordRecent(recents, "lan_scanner")
    assertEquals(listOf("lan_scanner", "saf_cleaner", "power_monitor", "wifi_state"), recents)

    // Repetir un elemento existente lo sube al primer lugar sin duplicarlo
    recents = QuickToolUsagePolicy.recordRecent(recents, "power_monitor")
    assertEquals(listOf("power_monitor", "lan_scanner", "saf_cleaner", "wifi_state"), recents)

    // Ignora entradas vacías o en blanco
    assertEquals(recents, QuickToolUsagePolicy.recordRecent(recents, "   "))

    // Alternar favoritas añade, respeta tope y elimina al volver a pulsar
    var favs = emptyList<String>()
    favs = QuickToolUsagePolicy.toggleFavorite(favs, "qr_scanner")
    favs = QuickToolUsagePolicy.toggleFavorite(favs, "wifi_state")
    assertEquals(listOf("wifi_state", "qr_scanner"), favs)
    favs = QuickToolUsagePolicy.toggleFavorite(favs, "qr_scanner")
    assertEquals(listOf("wifi_state"), favs)

    // Sanitización descarta IDs inválidos o corruptos contra el catálogo real
    val validIds = QuickToolSearchCatalog.items.map { it.id }.toSet()
    val raw = QuickToolUsagePolicy.serializeIds(listOf("qr_scanner", "id_inexistente", "wifi_state", "qr_scanner"))
    val restored = QuickToolUsagePolicy.deserializeIds(raw, validIds, maxItems = 4)
    assertEquals(listOf("qr_scanner", "wifi_state"), restored)

    val catalogById = QuickToolSearchCatalog.items.associateBy { it.id }
    val resolved = QuickToolUsagePolicy.resolveItemsByIds(restored, catalogById)
    assertEquals(listOf("qr_scanner", "wifi_state"), resolved.map { it.id })
  }

  @Test
  fun chequeoRapidoEvaluaBateriaEspacioYRedConPrioridadCorrecta() {
    val gb = 1024L * 1024L * 1024L
    val healthyHw =
      HardwareSnapshot(
        batteryPercent = 82,
        batteryTempCelsius = 31.5f,
        internalTotalBytes = 128L * gb,
        internalFreeBytes = 48L * gb,
        internalUsagePercent = 62f,
      )
    val healthyNet =
      NetworkSnapshot(
        isConnected = true,
        transportType = "Wi-Fi",
        wifiFrequencyMhz = 5180,
        wifiRssiDbm = -56,
        wifiLinkSpeedMbps = 433,
      )

    val ok = QuickHealthCheckPolicy.evaluate(healthyHw, healthyNet, securityFindingsCount = 0)
    assertEquals(QuickCheckStatus.OPTIMO, ok.overallStatus)
    assertEquals(3, ok.pillars.size)
    assertEquals(QuickHealthCheckPolicy.ACTION_SAVE, ok.primaryActionId)
    // Nunca debe mostrar el enlace teórico del chip (433 Mbps) como velocidad de Internet
    val netPillarNoSpeed = ok.pillars.last()
    assertFalse("No debe mostrar enlace teórico wifiLinkSpeedMbps", netPillarNoSpeed.hint.contains("433"))
    assertFalse("No debe mostrar enlace teórico wifiLinkSpeedMbps", netPillarNoSpeed.value.contains("433"))

    // Con ping real al router (6 ms) muestra la latencia medida real y no el enlace teórico
    val withRouterPing = QuickHealthCheckPolicy.evaluate(healthyHw, healthyNet.copy(routerLatencyMs = 6L))
    assertEquals("6 ms", withRouterPing.pillars.last().value)
    assertTrue(withRouterPing.pillars.last().hint.contains("Router"))

    // Latencia alta al router (>= 80 ms) dispara ALERTA de red
    val highRouterRtt = QuickHealthCheckPolicy.evaluate(healthyHw, healthyNet.copy(routerLatencyMs = 95L))
    assertEquals(QuickCheckStatus.ALERTA, highRouterRtt.overallStatus)
    assertEquals(QuickHealthCheckPolicy.PILLAR_NETWORK, highRouterRtt.primaryActionId)

    // Con velocidad real medida (80 Mbps = 10.0 MB/s) muestra MB/s reales y aclara Mbps + ping
    val withRealSpeed = QuickHealthCheckPolicy.evaluate(
      healthyHw,
      healthyNet.copy(routerLatencyMs = 5L, measuredDownloadMbps = 80f),
    )
    assertTrue(withRealSpeed.pillars.last().value.contains("MB/s"))
    assertTrue(withRealSpeed.pillars.last().hint.contains("80 Mbps"))
    assertTrue(withRealSpeed.pillars.last().hint.contains("5 ms"))

    // Espacio crítico dispara ALERTA y acción de limpieza
    val lowStorageHw = healthyHw.copy(internalFreeBytes = 1L * gb, internalUsagePercent = 94f)
    val storageAlert = QuickHealthCheckPolicy.evaluate(lowStorageHw, healthyNet)
    assertEquals(QuickCheckStatus.ALERTA, storageAlert.overallStatus)
    assertEquals(QuickHealthCheckPolicy.PILLAR_STORAGE, storageAlert.primaryActionId)

    // Batería muy caliente dispara ALERTA y lleva al monitor de batería
    val hotBatteryHw = healthyHw.copy(batteryTempCelsius = 42.5f)
    val batteryAlert = QuickHealthCheckPolicy.evaluate(hotBatteryHw, healthyNet)
    assertEquals(QuickCheckStatus.ALERTA, batteryAlert.overallStatus)
    assertEquals(QuickHealthCheckPolicy.PILLAR_BATTERY, batteryAlert.primaryActionId)

    // Wi-Fi muy débil dispara ALERTA de red
    val weakWifiNet = healthyNet.copy(wifiRssiDbm = -85)
    val wifiAlert = QuickHealthCheckPolicy.evaluate(healthyHw, weakWifiNet)
    assertEquals(QuickCheckStatus.ALERTA, wifiAlert.overallStatus)
    assertEquals(QuickHealthCheckPolicy.PILLAR_NETWORK, wifiAlert.primaryActionId)

    // Hallazgos de seguridad con hardware y red sanos sugieren abrir Escudo
    val secReview = QuickHealthCheckPolicy.evaluate(healthyHw, healthyNet, securityFindingsCount = 2)
    assertEquals(QuickCheckStatus.REVISAR, secReview.overallStatus)
    assertEquals(QuickHealthCheckPolicy.ACTION_SECURITY, secReview.primaryActionId)
  }

  @Test
  fun cableadoYReglasAndroidEstanCumplidosEnLasCuatroMejoras() {
    val root = locateProjectRoot()
    val usageStore = readRel(root, "app/src/main/kotlin/com/nexttools/app/ui/components/QuickToolUsageStore.kt")
    val searchSheet = readRel(root, "app/src/main/kotlin/com/nexttools/app/ui/components/QuickToolSearchSheet.kt")
    val emptyCard = readRel(root, "app/src/main/kotlin/com/nexttools/app/ui/components/GuidedEmptyStateCard.kt")
    val quickCheck = readRel(root, "app/src/main/kotlin/com/nexttools/app/ui/components/QuickDeviceCheckCard.kt")
    val healthTab = readRel(root, "app/src/main/kotlin/com/nexttools/app/ui/screens/HardwareHealthTab.kt")
    val lanTab = readRel(root, "app/src/main/kotlin/com/nexttools/app/ui/screens/NetworkLanTab.kt")
    val spectrum = readRel(root, "app/src/main/kotlin/com/nexttools/app/ui/screens/NetworkSpectrumAndCellCards.kt")
    val records = readRel(root, "app/src/main/kotlin/com/nexttools/app/ui/screens/RecordsScreen.kt")

    // Preferencias locales asíncronas (apply, nunca commit síncrono) y carga en Dispatchers.IO
    assertTrue(usageStore.contains(".apply()"))
    assertFalse("Nunca usar SharedPreferences.commit() en hilo principal", usageStore.contains(".commit()"))
    assertTrue(searchSheet.contains("Dispatchers.IO"))
    assertTrue(searchSheet.contains("QuickToolShortcutsSection("))
    assertTrue(searchSheet.contains("QuickToolSearchRow("))

    // Chequeo rápido y estados iniciales guiados conectados
    assertTrue(healthTab.contains("QuickDeviceCheckCard("))
    assertTrue(lanTab.contains("GuidedEmptyStateCard("))
    assertTrue(spectrum.contains("GuidedEmptyStateInlineHint("))
    assertTrue(records.contains("GuidedEmptyStateCard("))

    // Revelado circular aplicado en las 4 pantallas con sub-pestañas
    listOf(
      "app/src/main/kotlin/com/nexttools/app/ui/screens/HardwareScreen.kt",
      "app/src/main/kotlin/com/nexttools/app/ui/screens/SensorsScreen.kt",
      "app/src/main/kotlin/com/nexttools/app/ui/screens/NetworkScreen.kt",
      "app/src/main/kotlin/com/nexttools/app/ui/screens/BatteryPowerMonitorScreen.kt",
    ).forEach { rel ->
      val text = readRel(root, rel)
      assertTrue("$rel debe usar circularRevealOnKeyChange", text.contains("circularRevealOnKeyChange("))
      assertTrue("$rel debe preservar rememberLazyListState", text.contains("rememberLazyListState()"))
    }

    // Cero RoundedCornerShape directo en componentes nuevos
    listOf(usageStore, emptyCard, quickCheck).forEach { src ->
      assertFalse("No debe usar RoundedCornerShape directo fuera de Theme.kt", src.contains("RoundedCornerShape("))
    }
  }

  private fun readRel(root: File, rel: String): String = File(root, rel).readText()

  private fun locateProjectRoot(): File {
    var dir = File(System.getProperty("user.dir") ?: ".").absoluteFile
    repeat(4) {
      if (File(dir, "app/src/main/kotlin").exists()) return dir
      dir = dir.parentFile ?: return dir
    }
    return File(".").absoluteFile
  }
}
