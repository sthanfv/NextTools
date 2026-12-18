package com.nexttools.app

import com.nexttools.app.data.hardware.BatteryHistoryRepository
import com.nexttools.app.data.hardware.BatteryHistorySample
import com.nexttools.app.data.network.BleDeviceItem
import com.nexttools.app.data.network.BleRadarEngine
import com.nexttools.app.domain.model.HardwareChecklistReport
import com.nexttools.app.ui.components.HardwareCheckGridMath
import com.nexttools.app.ui.components.QuickToolSearchCatalog
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Suite rigurosa de pruebas unitarias JVM del Bloque C (Diagnóstico físico ampliado,
 * historial persistente de batería 7/30 días y Radar Bluetooth BLE local 100 % offline).
 */
class BlockCDiagnosticsAndBleAuditTest {

  private fun resolveProjectRoot(): File {
    var dir = File(System.getProperty("user.dir") ?: ".").canonicalFile
    repeat(4) {
      if (File(dir, "app/src/main/AndroidManifest.xml").exists()) return dir
      dir = dir.parentFile ?: return dir
    }
    return dir
  }

  @Test
  fun hardwareQuickCheckExpandsToTenPhysicalTestsAndGridMathIsExact() {
    val report = HardwareChecklistReport()
    assertEquals(10, report.items.size)
    // Conserva exactamente las 7 pruebas originales sin romper claves existentes
    assertTrue(report.items.containsKey("Pantalla (Píxeles)"))
    assertTrue(report.items.containsKey("Panel Multitáctil"))
    assertTrue(report.items.containsKey("Motor de Vibración"))
    assertTrue(report.items.containsKey("Altavoces Estéreo"))
    assertTrue(report.items.containsKey("Micrófono"))
    assertTrue(report.items.containsKey("Sensor Proximidad"))
    assertTrue(report.items.containsKey("Botones Volumen"))
    // Agrega las 3 nuevas pruebas del Bloque C1
    assertTrue(report.items.containsKey("Rejilla Táctil (Zonas)"))
    assertTrue(report.items.containsKey("Linterna Flash LED"))
    assertTrue(report.items.containsKey("Sensores (Luz / Acelerómetro)"))

    // Mapeo exacto de rejilla 4×6 (24 zonas)
    assertEquals(0, HardwareCheckGridMath.resolveGridCellIndex(1f, 1f, 400f, 600f))
    assertEquals(3, HardwareCheckGridMath.resolveGridCellIndex(399f, 1f, 400f, 600f))
    assertEquals(20, HardwareCheckGridMath.resolveGridCellIndex(1f, 599f, 400f, 600f))
    assertEquals(23, HardwareCheckGridMath.resolveGridCellIndex(399f, 599f, 400f, 600f))
    assertNull(HardwareCheckGridMath.resolveGridCellIndex(10f, 10f, 0f, 600f))
    assertNull(HardwareCheckGridMath.resolveGridCellIndex(Float.NaN, 10f, 400f, 600f))

    assertFalse(HardwareCheckGridMath.isTouchGridPassed(21))
    assertTrue(HardwareCheckGridMath.isTouchGridPassed(22))
    assertTrue(HardwareCheckGridMath.isTouchGridPassed(24))

    assertFalse(HardwareCheckGridMath.isSensorCheckPassed(0.4f, lightLuxSampled = false))
    assertTrue(HardwareCheckGridMath.isSensorCheckPassed(1.5f, lightLuxSampled = false))
    assertTrue(HardwareCheckGridMath.isSensorCheckPassed(0.1f, lightLuxSampled = true))
    assertFalse(HardwareCheckGridMath.isSensorCheckPassed(Float.NaN, lightLuxSampled = false))
  }

  @Test
  fun batteryHistoryThrottlingPreventsRedundantWritesWhileCapturingKeyEvents() {
    val t0 = 1_700_000_000_000L
    val base = BatteryHistorySample(t0, percent = 80, tempCelsius = 31.0f, voltageMv = 4150, charging = false)

    // Primera muestra siempre se guarda
    assertTrue(BatteryHistoryRepository.shouldRecordSample(null, base))

    // Muestra casi idéntica 5 minutos después se omite para ahorrar E/S
    val soonSame = base.copy(timestampMs = t0 + 5L * 60_000L, percent = 79, tempCelsius = 31.5f)
    assertFalse(BatteryHistoryRepository.shouldRecordSample(base, soonSame))

    // Retroceso de reloj nunca escribe
    val backwards = base.copy(timestampMs = t0 - 1_000L)
    assertFalse(BatteryHistoryRepository.shouldRecordSample(base, backwards))

    // Tras 30 minutos sí se registra
    val afterHalfHour = base.copy(timestampMs = t0 + BatteryHistoryRepository.DEFAULT_MIN_INTERVAL_MS)
    assertTrue(BatteryHistoryRepository.shouldRecordSample(base, afterHalfHour))

    // Salto de >= 5 % de batería se registra de inmediato
    val pctDrop = base.copy(timestampMs = t0 + 2L * 60_000L, percent = 75)
    assertTrue(BatteryHistoryRepository.shouldRecordSample(base, pctDrop))

    // Salto térmico >= 3 °C se registra de inmediato
    val heatSpike = base.copy(timestampMs = t0 + 2L * 60_000L, tempCelsius = 34.5f)
    assertTrue(BatteryHistoryRepository.shouldRecordSample(base, heatSpike))

    // Cambio de estado de carga (enchufado) tras >= 1 minuto se registra
    val pluggedIn = base.copy(timestampMs = t0 + 90_000L, charging = true)
    assertTrue(BatteryHistoryRepository.shouldRecordSample(base, pluggedIn))
  }

  @Test
  fun batteryHistoryRoundtripPruningAndCorruptInputResilienceAreDeterministic() {
    val dayMs = 24L * 60L * 60L * 1000L
    val now = 1_750_000_000_000L
    val expired = BatteryHistorySample(now - 35L * dayMs, 40, 30.0f, 3850, false, 4600, 120)
    val recent = BatteryHistorySample(now - 2L * dayMs, 75, 33.4f, 4100, true, 4620, 121)
    val latest = BatteryHistorySample(now, 88, 35.2f, 4220, true, 4650, null)

    val pruned = BatteryHistoryRepository.appendAndPrune(listOf(expired, recent), latest, retentionDays = 30, maxEntries = 720)
    assertEquals(2, pruned.size)
    assertEquals(recent.timestampMs, pruned.first().timestampMs)
    assertEquals(latest.timestampMs, pruned.last().timestampMs)

    val tsv = BatteryHistoryRepository.serializeSamples(pruned)
    val corruptedTsv = tsv + "\nlinea_basura\n123\t999\tNaN\t0\t0\t0\n123\t50\t95.0\t4000\t0\t0\n"
    val parsed = BatteryHistoryRepository.parseSamples(corruptedTsv)
    assertEquals(2, parsed.size)
    assertEquals(75, parsed[0].percent)
    assertEquals(121, parsed[0].cycleCount)
    assertEquals(88, parsed[1].percent)
    assertNull(parsed[1].cycleCount)

    // Tope máximo de entradas (anillo acotado)
    val many = (1..20).map { i -> BatteryHistorySample(now - (20 - i) * 60_000L, 50, 32f, 4000, false) }
    val capped = BatteryHistoryRepository.appendAndPrune(many, latest, retentionDays = 30, maxEntries = 10)
    assertEquals(10, capped.size)
    assertEquals(latest.timestampMs, capped.last().timestampMs)
  }

  @Test
  fun batteryHistorySummarizeWindowComputesSevenAndThirtyDayTrendsCorrectly() {
    val dayMs = 24L * 60L * 60L * 1000L
    val now = 1_750_000_000_000L

    val emptySummary = BatteryHistoryRepository.summarizeWindow(emptyList(), windowDays = 7, nowMs = now)
    assertEquals(0, emptySummary.sampleCount)
    assertTrue(emptySummary.healthTrendVerdict.contains("7 días"))

    val samples =
      listOf(
        BatteryHistorySample(now - 20L * dayMs, percent = 25, tempCelsius = 43.0f, voltageMv = 3750, charging = true, estimatedFullMah = 4500),
        BatteryHistorySample(now - 5L * dayMs, percent = 60, tempCelsius = 32.0f, voltageMv = 3980, charging = false, estimatedFullMah = 4520),
        BatteryHistorySample(now - 3L * dayMs, percent = 30, tempCelsius = 41.5f, voltageMv = 3810, charging = true, estimatedFullMah = 4550),
        BatteryHistorySample(now - 1L * dayMs, percent = 95, tempCelsius = 34.0f, voltageMv = 4280, charging = true, estimatedFullMah = 4580),
        BatteryHistorySample(now - 10_000L, percent = 82, tempCelsius = 31.0f, voltageMv = 4120, charging = false, estimatedFullMah = 4600),
      )

    val sum7 = BatteryHistoryRepository.summarizeWindow(samples, windowDays = 7, nowMs = now)
    assertEquals(4, sum7.sampleCount)
    assertEquals(1, sum7.overheatEvents)
    assertEquals(1, sum7.chargeSessions)
    assertEquals(30, sum7.minPercent)
    assertEquals(95, sum7.maxPercent)
    assertEquals(4600, sum7.latestEstimatedMah)
    assertEquals(4, sum7.tempSeries.size)

    val sum30 = BatteryHistoryRepository.summarizeWindow(samples, windowDays = 30, nowMs = now)
    assertEquals(5, sum30.sampleCount)
    assertEquals(2, sum30.overheatEvents)
    assertEquals(2, sum30.chargeSessions)
    assertEquals(25, sum30.minPercent)
    assertNotNull(sum30.peakTempCelsius)
    assertTrue((sum30.peakTempCelsius ?: 0f) >= 43.0f)
  }

  @Test
  fun bleRadarEngineEstimatesDistanceIdentifiesVendorsTrackersAndSortsSafely() {
    // Distancia y etiquetas en español cotidiano
    val nearMeters = BleRadarEngine.estimateDistanceMeters(rssiDbm = -50)
    val farMeters = BleRadarEngine.estimateDistanceMeters(rssiDbm = -90)
    assertTrue(nearMeters < farMeters)
    assertTrue(nearMeters in 0.2f..50f)
    assertTrue(farMeters in 0.2f..50f)
    assertTrue(BleRadarEngine.classifyProximityLabel(-52).contains("Muy cerca"))
    assertTrue(BleRadarEngine.classifyProximityLabel(-68).contains("Cerca"))
    assertTrue(BleRadarEngine.classifyProximityLabel(-80).contains("Media"))
    assertTrue(BleRadarEngine.classifyProximityLabel(-96).contains("Lejos"))

    // Fabricantes SIG + extracción UUID de 16 bits
    assertEquals("Apple", BleRadarEngine.resolveCompanyName(0x004C))
    assertEquals("Samsung", BleRadarEngine.resolveCompanyName(0x0075))
    assertEquals("Xiaomi", BleRadarEngine.resolveCompanyName(0x038F))
    assertEquals("", BleRadarEngine.resolveCompanyName(0x9999))
    assertEquals(0xFD5A, BleRadarEngine.extractServiceUuid16("0000fd5a-0000-1000-8000-00805f9b34fb"))
    assertNull(BleRadarEngine.extractServiceUuid16("12345678-aaaa-bbbb-cccc-111122223333"))

    // Heurística local de posibles rastreadores / balizas
    val airTagHint = BleRadarEngine.detectPossibleTrackerHint(0x004C, byteArrayOf(0x12, 0x19), emptySet())
    assertNotNull(airTagHint)
    assertTrue(airTagHint!!.contains("AirTag"))
    assertNotNull(BleRadarEngine.detectPossibleTrackerHint(null, null, setOf(0xFD5A)))
    assertNotNull(BleRadarEngine.detectPossibleTrackerHint(0x067C, null, emptySet()))
    assertNotNull(BleRadarEngine.detectPossibleTrackerHint(null, null, setOf(0xFE2C)))
    assertNull(BleRadarEngine.detectPossibleTrackerHint(0x004C, byteArrayOf(0x07, 0x19), emptySet()))

    // Clasificación de tipo y fusión/ordenamiento priorizando rastreadores y señal fuerte
    assertEquals(
      "Audio / Audífonos",
      BleRadarEngine.classifyDeviceKind("Galaxy Buds2 Pro", "Samsung", emptySet(), null),
    )
    assertEquals(
      "Reloj / Pulsera",
      BleRadarEngine.classifyDeviceKind("Mi Smart Band 8", "Xiaomi", emptySet(), null),
    )

    val normalStrong =
      BleDeviceItem(
        address = "AA:BB:CC:DD:EE:01",
        displayName = "Galaxy Buds2",
        rssiDbm = -48,
        estimatedDistanceMeters = 0.5f,
        proximityLabel = "Muy cerca (< 1.5 m)",
        vendorName = "Samsung",
        deviceCategory = "Audio / Audífonos",
      )
    val trackerWeak =
      BleDeviceItem(
        address = "AA:BB:CC:DD:EE:02",
        displayName = "Equipo Apple",
        rssiDbm = -78,
        estimatedDistanceMeters = 6.2f,
        proximityLabel = "Media distancia (5–12 m)",
        vendorName = "Apple",
        deviceCategory = "Posible rastreador / baliza",
        possibleTrackerHint = "Posible localizador Apple Find My / AirTag",
      )

    val sorted = BleRadarEngine.mergeAndSortDevices(mapOf(normalStrong.address to normalStrong), trackerWeak)
    assertEquals(2, sorted.size)
    // Posible rastreador aparece primero para visibilidad inmediata del usuario
    assertEquals(trackerWeak.address, sorted.first().address)

    // Suavizado RSSI en actualización de un dispositivo existente y conservación de nombre real
    val updateGenericName = normalStrong.copy(displayName = "Dispositivo BLE", rssiDbm = -60)
    val merged = BleRadarEngine.mergeAndSortDevices(mapOf(normalStrong.address to normalStrong), updateGenericName)
    assertEquals(1, merged.size)
    assertEquals("Galaxy Buds2", merged.first().displayName)
    assertEquals((-48 * 2 + -60) / 3, merged.first().rssiDbm)
  }

  @Test
  fun blockCManifestWiringPrivacyAndQuickSearchAreProperlyConfigured() {
    val root = resolveProjectRoot()
    val manifest = File(root, "app/src/main/AndroidManifest.xml").readText()
    assertTrue(
      "Manifest debe declarar BLUETOOTH_SCAN con neverForLocation para evitar pedir GPS en Android 12+.",
      manifest.contains("android.permission.BLUETOOTH_SCAN") && manifest.contains("neverForLocation"),
    )
    assertTrue(
      "Manifest debe declarar bluetooth_le con required=false para no restringir compatibilidad en Play Store.",
      manifest.contains("android.hardware.bluetooth_le") && manifest.contains("android:required=\"false\""),
    )

    val hwDialog = File(root, "app/src/main/kotlin/com/nexttools/app/ui/components/HardwareCheckDialog.kt").readText()
    assertTrue(hwDialog.contains("TouchGridCheckOverlay") && hwDialog.contains("SensorsAndFlashCheckOverlay"))

    val powerTabs = File(root, "app/src/main/kotlin/com/nexttools/app/ui/screens/BatteryPowerMonitorTabs.kt").readText()
    assertTrue(powerTabs.contains("BatteryHistoryTrendCard"))

    val lanTab = File(root, "app/src/main/kotlin/com/nexttools/app/ui/screens/NetworkLanTab.kt").readText()
    assertTrue(lanTab.contains("BleRadarCard"))

    val bleCard = File(root, "app/src/main/kotlin/com/nexttools/app/ui/components/BleRadarCard.kt").readText()
    assertTrue(
      "BleRadarCard debe detener el escáner en ON_STOP y onDispose.",
      bleCard.contains("Lifecycle.Event.ON_STOP") && bleCard.contains("stopActiveScan()"),
    )

    val bleSearchHit = QuickToolSearchCatalog.filter("bluetooth airtag radar")
    assertTrue("El Buscador Rápido debe indexar el Radar Bluetooth BLE.", bleSearchHit.any { it.id == "ble_radar" })
    val checkSearchHit = QuickToolSearchCatalog.filter("rejilla tactil flash")
    assertTrue("El Buscador Rápido debe indexar las nuevas pruebas de hardware.", checkSearchHit.any { it.id == "hw_check" })
  }
}
