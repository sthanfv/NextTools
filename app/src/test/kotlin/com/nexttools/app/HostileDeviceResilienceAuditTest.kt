package com.nexttools.app

import com.nexttools.app.core.resilience.GpsWatchdogPhase
import com.nexttools.app.core.resilience.LivenessWatchdogPolicy
import com.nexttools.app.core.resilience.QrWatchdogPhase
import com.nexttools.app.core.resilience.SensorEducationalCatalog
import com.nexttools.app.domain.model.HardwareCheckState
import com.nexttools.app.domain.model.HardwareChecklistReport
import com.nexttools.app.domain.model.HardwareSnapshot
import com.nexttools.app.ui.viewmodel.HardwareMaintenanceHelpers
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Auditoría integral de Resiliencia en Dispositivos Difíciles ("Design for Failure / Modo Guerra"):
 * valida políticas puras de relojes guardianes (watchdogs), disyuntores, catálogo educativo de sensores,
 * estado honesto NO_COMPATIBLE y cableado completo de recuperación en manifiesto, repositorios y UI.
 */
class HostileDeviceResilienceAuditTest {

  @Test
  fun politicasWatchdog_gps_qr_luz_y_linterna_operan_en_umbrales_seguros() {
    // GPS: buscando → tardando en interiores (12 s) → detenido sin señal con apagado automático (30 s)
    assertEquals(
      GpsWatchdogPhase.BUSCANDO_NORMAL,
      LivenessWatchdogPolicy.evaluateGpsPhase(elapsedWithoutFixMs = 4_000L, hasCoordinates = false),
    )
    assertEquals(
      GpsWatchdogPhase.TARDANDO_INTERIORES,
      LivenessWatchdogPolicy.evaluateGpsPhase(elapsedWithoutFixMs = 12_000L, hasCoordinates = false),
    )
    assertEquals(
      GpsWatchdogPhase.DETENIDO_SIN_SENAL,
      LivenessWatchdogPolicy.evaluateGpsPhase(elapsedWithoutFixMs = 30_000L, hasCoordinates = false),
    )
    assertEquals(
      GpsWatchdogPhase.BUSCANDO_NORMAL,
      LivenessWatchdogPolicy.evaluateGpsPhase(elapsedWithoutFixMs = 99_000L, hasCoordinates = true),
    )

    // Escáner QR: escaneando → consejos (8 s) → auto-pausa por inactividad (45 s)
    assertEquals(QrWatchdogPhase.ESCANEANDO, LivenessWatchdogPolicy.evaluateQrPhase(elapsedWithoutScanMs = 3_000L))
    assertEquals(QrWatchdogPhase.MOSTRAR_CONSEJOS, LivenessWatchdogPolicy.evaluateQrPhase(elapsedWithoutScanMs = 8_000L))
    assertEquals(QrWatchdogPhase.PAUSADO_POR_INACTIVIDAD, LivenessWatchdogPolicy.evaluateQrPhase(elapsedWithoutScanMs = 45_000L))

    // Detección de poca luz, sensores mudos (4 s) y micrófono plano (5 s)
    assertTrue(30 < LivenessWatchdogPolicy.QR_LOW_LIGHT_LUMA_THRESHOLD)
    assertFalse(110 < LivenessWatchdogPolicy.QR_LOW_LIGHT_LUMA_THRESHOLD)
    assertFalse(LivenessWatchdogPolicy.isSensorUnresponsive(isHardwarePresent = false, hasReceivedEvent = false, elapsedMs = 10_000L))
    assertFalse(LivenessWatchdogPolicy.isSensorUnresponsive(isHardwarePresent = true, hasReceivedEvent = true, elapsedMs = 10_000L))
    assertFalse(LivenessWatchdogPolicy.isSensorUnresponsive(isHardwarePresent = true, hasReceivedEvent = false, elapsedMs = 2_000L))
    assertTrue(LivenessWatchdogPolicy.isSensorUnresponsive(isHardwarePresent = true, hasReceivedEvent = false, elapsedMs = 4_000L))
    assertFalse(LivenessWatchdogPolicy.isMicrophoneFlatStalled(2_500L))
    assertTrue(LivenessWatchdogPolicy.isMicrophoneFlatStalled(5_000L))

    // Disyuntor de linterna (3 fallos seguidos y tope térmico de 10 minutos)
    assertFalse(LivenessWatchdogPolicy.shouldTripFlashlightBreaker(consecutiveFailures = 2))
    assertTrue(LivenessWatchdogPolicy.shouldTripFlashlightBreaker(consecutiveFailures = 3))
    assertEquals(600_000L, LivenessWatchdogPolicy.FLASH_MAX_PATTERN_MS)
  }

  @Test
  fun catalogoEducativoYEstadoNoCompatible_sonClarosYCompletos() {
    assertTrue("Debe incluir al menos 5 guías educativas de sensores", SensorEducationalCatalog.guides.size >= 5)
    SensorEducationalCatalog.guides.forEach { entry ->
      assertTrue(entry.title.isNotBlank())
      assertTrue(entry.plainDescription.length >= 25)
      assertTrue(entry.whatIfMissing.length >= 20)
    }

    val updated =
      HardwareMaintenanceHelpers.updateChecklistMap(
        HardwareChecklistReport(),
        "Sensor Proximidad",
        HardwareCheckState.NO_COMPATIBLE,
      )
    assertEquals(HardwareCheckState.NO_COMPATIBLE, updated.items["Sensor Proximidad"])
    val summary =
      HardwareMaintenanceHelpers.buildChecklistSummary(
        updated,
        HardwareSnapshot(commercialName = "Equipo Prueba"),
      )
    assertTrue("El resumen guardado debe mencionar elementos No incluidos", summary.contains("No incluidos: 1"))
  }

  @Test
  fun arquitecturaResiliente_cableadaEnManifiestoRepositoriosYUi() {
    val root = locateProjectRoot()

    val manifest = File(root, "app/src/main/AndroidManifest.xml").readText()
    assertTrue("Manifiesto debe declarar visibilidad <queries> para geo", manifest.contains("android:scheme=\"geo\""))
    assertTrue("Manifiesto debe declarar visibilidad <queries> para https", manifest.contains("android:scheme=\"https\""))

    val sensorsRepo = File(root, "app/src/main/kotlin/com/nexttools/app/data/sensors/SensorsRepository.kt").readText()
    assertTrue("SensorsRepository debe aplicar watchdog de 4 s a sensores mudos", sensorsRepo.contains("LivenessWatchdogPolicy.SENSOR_SILENCE_TIMEOUT_MS"))
    assertTrue("SensorsRepository debe aplicar watchdog de 30 s al GPS", sensorsRepo.contains("LivenessWatchdogPolicy.GPS_STALL_TIMEOUT_MS"))
    assertTrue("SensorsRepository debe detectar presencia física del GPS", sensorsRepo.contains("FEATURE_LOCATION_GPS"))

    val audioRepo = File(root, "app/src/main/kotlin/com/nexttools/app/data/sensors/AudioMeterRepository.kt").readText()
    assertTrue("AudioMeterRepository debe detectar hardware de micrófono", audioRepo.contains("FEATURE_MICROPHONE"))
    assertTrue("AudioMeterRepository debe avisar tras 5 s de silencio plano", audioRepo.contains("isMicrophoneFlatStalled"))

    val actuator = File(root, "app/src/main/kotlin/com/nexttools/app/data/governance/HardwareActuatorController.kt").readText()
    assertTrue("Actuador debe incluir disyuntor de linterna", actuator.contains("shouldTripFlashlightBreaker"))
    assertTrue("Actuador debe soportar prueba de auricular de llamada", actuator.contains("fun runEarpieceCallTest("))

    val gpsTab = File(root, "app/src/main/kotlin/com/nexttools/app/ui/screens/SensorsGpsTab.kt").readText()
    assertTrue("GPS debe usar cadena de respaldo sin Google Maps", gpsTab.contains("openCoordinatesWithFallback("))
    assertTrue("GPS debe ofrecer botón de reintento tras pausa automática", gpsTab.contains("onRetryGpsSearch"))

    val qrPreview = File(root, "app/src/main/kotlin/com/nexttools/app/ui/components/QrCameraPreviewBox.kt").readText()
    assertTrue("Cámara QR debe hacer respaldo a cámara frontal si falta trasera", qrPreview.contains("DEFAULT_FRONT_CAMERA"))
    assertTrue("Cámara QR debe medir luz baja en frames Y", qrPreview.contains("QR_LOW_LIGHT_LUMA_THRESHOLD"))

    val sensorsTabs = File(root, "app/src/main/kotlin/com/nexttools/app/ui/screens/SensorsTabsContent.kt").readText()
    assertTrue("Sensores debe mostrar guía educativa colapsable", sensorsTabs.contains("SensorEducationalGuideAccordion()"))
    assertTrue("Sensores debe ofrecer recuperación de sensores sin respuesta", sensorsTabs.contains("UnresponsiveSensorsBanner("))

    val checkDialog = File(root, "app/src/main/kotlin/com/nexttools/app/ui/components/HardwareCheckDialog.kt").readText()
    assertTrue("Chequeo Técnico debe incluir estado NO_COMPATIBLE", checkDialog.contains("HardwareCheckState.NO_COMPATIBLE"))
    assertTrue("Chequeo Técnico debe abrir prueba de Audio y Auricular", checkDialog.contains("AudioAndEarpieceCheckOverlay("))

    val toolsVm = File(root, "app/src/main/kotlin/com/nexttools/app/ui/viewmodel/ToolsSensorsViewModel.kt").readText()
    assertTrue("ViewModel debe permitir reiniciar sensores sin reiniciar la app", toolsVm.contains("fun resetSensorsSubsystem("))
    assertTrue("ViewModel debe permitir reintentar GPS", toolsVm.contains("fun retryGpsSearch()"))
    assertTrue("ViewModel debe exponer prueba de auricular de llamada", toolsVm.contains("fun runEarpieceCallTest("))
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
