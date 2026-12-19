package com.nexttools.app

import android.hardware.Sensor
import android.hardware.SensorManager
import com.nexttools.app.core.execution.SubTabResourcePolicy
import com.nexttools.app.data.sensors.SensorsRepository
import com.nexttools.app.ui.NextToolsTab
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Suite JVM de auditoría para eficiencia energética estricta por sub-pestaña (cero consumo en reposo)
 * y adaptación Material 3 de 2 columnas en pantallas grandes (tablets, plegables y horizontal).
 */
class EnergyEfficiencyAndAdaptiveUiAuditTest {

  @Test
  fun politicaDeSubPestanasSoloEnciendeElHardwareDeLaHerramientaVisible() {
    // 1. Mi Equipo → Salud: solo telemetría de hardware; sensores, GPS, cámara y red apagados
    val hwHealth =
      SubTabResourcePolicy.resolve(
        activeTab = NextToolsTab.HARDWARE,
        powerMonitorOpen = false,
        hardwareCheckModalOpen = false,
        hardwareSubTab = 0,
        sensorsSubTab = 1,
        networkSubTab = 0,
      )
    assertTrue(hwHealth.hardwareTelemetryActive)
    assertFalse(hwHealth.physicalSensorsActive)
    assertFalse(hwHealth.gpsRadioActive)
    assertFalse(hwHealth.qrCameraActive)
    assertFalse(hwHealth.networkMonitorActive)
    assertFalse(hwHealth.soundMeterAllowed)

    // 2. Mi Equipo → Escudo / Limpieza / Ficha: CERO polleo periódico ni radios encendidas
    listOf(1, 2, 3).forEach { idleSubTab ->
      val gates =
        SubTabResourcePolicy.resolve(
          activeTab = NextToolsTab.HARDWARE,
          powerMonitorOpen = false,
          hardwareCheckModalOpen = false,
          hardwareSubTab = idleSubTab,
          sensorsSubTab = 2,
          networkSubTab = 0,
        )
      assertFalse("Hardware no debe sondear en sub-pestaña $idleSubTab", gates.hardwareTelemetryActive)
      assertFalse(gates.physicalSensorsActive)
      assertFalse(gates.gpsRadioActive)
      assertFalse(gates.qrCameraActive)
      assertFalse(gates.networkMonitorActive)
    }

    // 3. Herramientas → Utilidades (0): solo sonómetro permitido; GPS, sensores y cámara apagados
    val utilities =
      SubTabResourcePolicy.resolve(
        activeTab = NextToolsTab.SENSORES,
        powerMonitorOpen = false,
        hardwareCheckModalOpen = false,
        hardwareSubTab = 0,
        sensorsSubTab = 0,
        networkSubTab = 0,
      )
    assertTrue(utilities.soundMeterAllowed)
    assertFalse(utilities.physicalSensorsActive)
    assertFalse(utilities.gpsRadioActive)
    assertFalse(utilities.qrCameraActive)
    assertFalse(utilities.hardwareTelemetryActive)

    // 4. Herramientas → QR (1): solo cámara QR; GPS, sensores físicos y sonómetro apagados
    val qr =
      SubTabResourcePolicy.resolve(
        activeTab = NextToolsTab.SENSORES,
        powerMonitorOpen = false,
        hardwareCheckModalOpen = false,
        hardwareSubTab = 0,
        sensorsSubTab = 1,
        networkSubTab = 0,
      )
    assertTrue(qr.qrCameraActive)
    assertFalse("El GPS jamás debe encenderse al escanear un QR", qr.gpsRadioActive)
    assertFalse("Los sensores físicos no deben correr mientras se escanea un QR", qr.physicalSensorsActive)
    assertFalse(qr.soundMeterAllowed)
    assertFalse(qr.hardwareTelemetryActive)

    // 5. Herramientas → Sensores (2): solo sensores físicos; GPS y cámara QR apagados
    val sensors =
      SubTabResourcePolicy.resolve(
        activeTab = NextToolsTab.SENSORES,
        powerMonitorOpen = false,
        hardwareCheckModalOpen = false,
        hardwareSubTab = 0,
        sensorsSubTab = 2,
        networkSubTab = 0,
      )
    assertTrue(sensors.physicalSensorsActive)
    assertFalse(sensors.gpsRadioActive)
    assertFalse(sensors.qrCameraActive)
    assertFalse(sensors.soundMeterAllowed)

    // 6. Herramientas → GPS (3): solo radio GPS; sensores físicos y cámara QR apagados
    val gps =
      SubTabResourcePolicy.resolve(
        activeTab = NextToolsTab.SENSORES,
        powerMonitorOpen = false,
        hardwareCheckModalOpen = false,
        hardwareSubTab = 0,
        sensorsSubTab = 3,
        networkSubTab = 0,
      )
    assertTrue(gps.gpsRadioActive)
    assertFalse(gps.physicalSensorsActive)
    assertFalse(gps.qrCameraActive)

    // 7. Internet → Estado (0) vs Pruebas/Red Local/Bloqueo (1..3)
    val netStatus =
      SubTabResourcePolicy.resolve(
        activeTab = NextToolsTab.RED,
        powerMonitorOpen = false,
        hardwareCheckModalOpen = false,
        hardwareSubTab = 0,
        sensorsSubTab = 1,
        networkSubTab = 0,
      )
    assertTrue(netStatus.networkMonitorActive)
    assertFalse("Cámara QR debe apagarse al estar en Internet (aunque pager mantenga página vecina)", netStatus.qrCameraActive)

    listOf(1, 2, 3).forEach { netSub ->
      val netOther =
        SubTabResourcePolicy.resolve(
          activeTab = NextToolsTab.RED,
          powerMonitorOpen = false,
          hardwareCheckModalOpen = false,
          hardwareSubTab = 0,
          sensorsSubTab = 1,
          networkSubTab = netSub,
        )
      assertFalse("No debe sondear red en vivo en sub-pestaña $netSub", netOther.networkMonitorActive)
      assertFalse(netOther.qrCameraActive)
    }

    // 8. Monitor de Batería abierto: apaga cámara, sensores, GPS y red; mantiene hardware
    val powerOpen =
      SubTabResourcePolicy.resolve(
        activeTab = NextToolsTab.SENSORES,
        powerMonitorOpen = true,
        hardwareCheckModalOpen = false,
        hardwareSubTab = 2,
        sensorsSubTab = 1,
        networkSubTab = 0,
      )
    assertTrue(powerOpen.hardwareTelemetryActive)
    assertFalse(powerOpen.qrCameraActive)
    assertFalse(powerOpen.gpsRadioActive)
    assertFalse(powerOpen.physicalSensorsActive)
    assertFalse(powerOpen.networkMonitorActive)

    // 9. Chequeo Técnico abierto: activa sensores físicos y sonómetro, apaga cámara QR
    val checkOpen =
      SubTabResourcePolicy.resolve(
        activeTab = NextToolsTab.SENSORES,
        powerMonitorOpen = false,
        hardwareCheckModalOpen = true,
        hardwareSubTab = 0,
        sensorsSubTab = 1,
        networkSubTab = 0,
      )
    assertTrue(checkOpen.physicalSensorsActive)
    assertTrue(checkOpen.soundMeterAllowed)
    assertFalse(checkOpen.qrCameraActive)
  }

  @Test
  fun sensoresAmbientalesUsanMuestreoNormalYBrujulaUsaUi() {
    assertEquals(SensorManager.SENSOR_DELAY_UI, SensorsRepository.resolveSensorSamplingDelay(Sensor.TYPE_ACCELEROMETER))
    assertEquals(SensorManager.SENSOR_DELAY_UI, SensorsRepository.resolveSensorSamplingDelay(Sensor.TYPE_MAGNETIC_FIELD))
    assertEquals(SensorManager.SENSOR_DELAY_NORMAL, SensorsRepository.resolveSensorSamplingDelay(Sensor.TYPE_LIGHT))
    assertEquals(SensorManager.SENSOR_DELAY_NORMAL, SensorsRepository.resolveSensorSamplingDelay(Sensor.TYPE_PRESSURE))
    assertEquals(SensorManager.SENSOR_DELAY_NORMAL, SensorsRepository.resolveSensorSamplingDelay(Sensor.TYPE_PROXIMITY))
  }

  @Test
  fun cableadoEnergeticoYPantallasGrandesCumplenEstandarSinRegresiones() {
    val root = locateProjectRoot()

    val hwVm = File(root, "app/src/main/kotlin/com/nexttools/app/ui/viewmodel/HardwareMaintenanceViewModel.kt").readText()
    assertTrue("Debe cargar apps bajo demanda con ensureInstalledAppsLoaded()", hwVm.contains("fun ensureInstalledAppsLoaded()"))
    assertTrue("Debe capturar snapshot puntual en Ficha con ensureInitialHardwareSnapshot()", hwVm.contains("fun ensureInitialHardwareSnapshot()"))
    assertFalse("No debe lanzar delay(900L) para escanear todas las apps en arranque frío", hwVm.contains("delay(900L)"))
    assertTrue("HardwareState debe usar liberación rápida WhileSubscribed(500L)", hwVm.contains("SharingStarted.WhileSubscribed(500L)"))

    val toolsVm = File(root, "app/src/main/kotlin/com/nexttools/app/ui/viewmodel/ToolsSensorsViewModel.kt").readText()
    assertTrue(toolsVm.contains("isPhysicalSensorsActive") && toolsVm.contains("isGpsRadioActive"))
    assertTrue(toolsVm.contains("fun setActiveSubTabResources("))
    assertTrue("Debe cargar catálogo de chips en GPS sin registrar listeners físicos", toolsVm.contains("fun ensureSensorInventoryLoaded()"))
    assertTrue(toolsVm.contains("SharingStarted.WhileSubscribed(500L)"))

    val netVm = File(root, "app/src/main/kotlin/com/nexttools/app/ui/viewmodel/NetworkDiagnosticsViewModel.kt").readText()
    assertTrue("Red Local y Pruebas deben refrescar IP puntual sin sondeo continuo", netVm.contains("fun refreshNetworkSnapshotOnce()"))

    val nav = File(root, "app/src/main/kotlin/com/nexttools/app/Navigation.kt").readText()
    assertTrue(nav.contains("SubTabResourcePolicy.resolve("))
    assertTrue(nav.contains("qrCameraAllowed = gates.qrCameraActive"))
    assertTrue(nav.contains("hardwareVm.ensureInstalledAppsLoaded()"))
    assertTrue(nav.contains("hardwareVm.ensureInitialHardwareSnapshot()"))
    assertTrue(nav.contains("toolsVm.ensureSensorInventoryLoaded()"))
    assertTrue(nav.contains("networkVm.refreshNetworkSnapshotOnce()"))
    assertTrue(nav.contains("networkVm.ensureFirewallLoaded()"))
    assertTrue("subTabRequest debe sincronizar sub-pestaña de inmediato sin carreras", nav.contains("LaunchedEffect(subTabRequest?.nonce)"))

    val hwScreen = File(root, "app/src/main/kotlin/com/nexttools/app/ui/screens/HardwareScreen.kt").readText()
    assertTrue("Modal Chequeo Técnico restaurado debe sincronizar su estado de recursos", hwScreen.contains("LaunchedEffect(showHardwareCheckModal)"))

    val qrTab = File(root, "app/src/main/kotlin/com/nexttools/app/ui/screens/QrBarcodeScannerTab.kt").readText()
    val qrPreview = File(root, "app/src/main/kotlin/com/nexttools/app/ui/components/QrCameraPreviewBox.kt").readText()
    assertTrue("Cámara QR debe estar protegida por isTabVisible", qrTab.contains("isTabVisible && hasCameraPermission && !scannerPaused"))
    assertTrue("QR fuera de vista debe delegar al marcador estable de 250 dp", qrTab.contains("QrPausedOutOfViewPlaceholder()"))
    assertTrue("Marcador estable QR debe mantener altura fija sin saltos", qrPreview.contains("Cámara en pausa fuera de vista"))
    assertTrue("QR debe usar AdaptiveTwoColumnCardPair en pantallas grandes", qrTab.contains("AdaptiveTwoColumnCardPair("))

    val recordsScreen = File(root, "app/src/main/kotlin/com/nexttools/app/ui/screens/RecordsScreen.kt").readText()
    assertTrue("Emparejado en 2 columnas de Historial debe estar memoizado", recordsScreen.contains("remember(filteredRecords)"))

    val maintTab = File(root, "app/src/main/kotlin/com/nexttools/app/ui/screens/HardwareMaintenanceTab.kt").readText()
    assertTrue("hardwareMaintenanceItems debe delegar tarjetas para cumplir LongMethod", maintTab.contains("private fun StorageCleanerAndDuplicatesCard("))

    listOf(
      "app/src/main/kotlin/com/nexttools/app/ui/screens/HardwareSpecsTab.kt",
      "app/src/main/kotlin/com/nexttools/app/ui/screens/HardwareDeepTelemetryCards.kt",
      "app/src/main/kotlin/com/nexttools/app/ui/screens/HardwareMaintenanceTab.kt",
      "app/src/main/kotlin/com/nexttools/app/ui/screens/NetworkScreen.kt",
      "app/src/main/kotlin/com/nexttools/app/ui/screens/NetworkSpectrumAndCellCards.kt",
      "app/src/main/kotlin/com/nexttools/app/ui/screens/RecordsScreen.kt",
    ).forEach { rel ->
      val code = File(root, rel).readText()
      assertTrue("$rel debe adaptar sus tarjetas a 2 columnas con AdaptiveTwoColumnCardPair", code.contains("AdaptiveTwoColumnCardPair("))
    }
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
