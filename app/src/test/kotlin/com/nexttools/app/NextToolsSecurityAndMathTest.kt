package com.nexttools.app

import com.nexttools.app.data.governance.SystemGovernanceRepository
import com.nexttools.app.data.hardware.HardwareRepository
import com.nexttools.app.data.network.NetworkRepository
import com.nexttools.app.data.sensors.SensorsRepository
import com.nexttools.app.data.storage.DiagnosticDatabase
import com.nexttools.app.domain.insights.HealthMood
import com.nexttools.app.domain.insights.HumanInsightsEngine
import com.nexttools.app.domain.model.HardwareSnapshot
import com.nexttools.app.domain.model.NetworkDiagnosticResult
import com.nexttools.app.domain.model.NetworkSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Suite de pruebas unitarias para validar endurecimiento OWASP, guardas de seguridad de gobernanza,
 * normalización física, exportación segura y traducción humana de métricas.
 */
class NextToolsSecurityAndMathTest {

  @Test
  fun validacionOwasp_aceptaDominiosEIpValidas_yRechazaInyecciones() {
    val limpio = NetworkRepository.sanitizeHostInput("https://cloudflare.com/ruta:8443")
    assertEquals("cloudflare.com", limpio)
    assertTrue(NetworkRepository.isValidHost(limpio))
    assertTrue(NetworkRepository.isValidHost("1.1.1.1"))

    assertFalse(NetworkRepository.isValidHost("-f"))
    assertFalse(NetworkRepository.isValidHost("google.com; rm -rf /"))
    assertFalse(NetworkRepository.isValidHost("dominio..invalido"))
  }

  @Test
  fun guardasGobernanza_protegePaquetesCriticosDelSistema() {
    val miApp = "com.nexttools.app"
    assertFalse(SystemGovernanceRepository.isPackageSafeToTrim("com.android.systemui", miApp))
    assertFalse(SystemGovernanceRepository.isPackageSafeToTrim("com.android.deskclock", miApp))
    assertFalse(SystemGovernanceRepository.isPackageSafeToTrim("com.android.phone", miApp))
    assertFalse(SystemGovernanceRepository.isPackageSafeToTrim(miApp, miApp))
    assertTrue(SystemGovernanceRepository.isPackageSafeToTrim("com.ejemplo.juego", miApp))
  }

  @Test
  fun normalizacionBateria_convierteMicroamperiosAMiliamperiosCorrectamente() {
    assertEquals(-350, HardwareRepository.normalizeBatteryCurrentToMa(-350_000))
    assertEquals(-350, HardwareRepository.normalizeBatteryCurrentToMa(-350))
    assertEquals(1800, HardwareRepository.normalizeBatteryCurrentToMa(1_800_000))
  }

  @Test
  fun brujula_normalizaGradosYCalculaPuntosCardinalesEnEspanol() {
    assertEquals(350f, SensorsRepository.normalizeDegrees(-10f), 0.01f)
    assertEquals("N", SensorsRepository.azimuthToCardinal(5f))
    assertEquals("E", SensorsRepository.azimuthToCardinal(90f))
    assertEquals("S", SensorsRepository.azimuthToCardinal(180f))
    assertEquals("O", SensorsRepository.azimuthToCardinal(270f))
  }

  @Test
  fun exportacionCsv_neutralizaInyeccionDeFormulas() {
    val seguro = DiagnosticDatabase.escapeCsvField("=CMD|' /C calc'!A0")
    assertTrue(seguro.startsWith("\"'="))
  }

  @Test
  fun motorHumano_usaNombreComercialYEvaluaSalud() {
    val equipoOptimo =
      HardwareSnapshot(
        deviceManufacturer = "Xiaomi",
        commercialName = "Xiaomi Redmi Note 10 Pro",
        batteryPercent = 80,
        batteryTempCelsius = 34.5f,
        ramUsagePercent = 52f,
        internalUsagePercent = 48f,
      )
    val resumenOptimo = HumanInsightsEngine.evaluateDevice(equipoOptimo)
    assertEquals(HealthMood.OPTIMO, resumenOptimo.mood)
    assertTrue(resumenOptimo.headline.contains("Redmi Note 10 Pro"))
  }

  @Test
  fun motorHumano_traduceLatenciaRedALenguajeCotidiano() {
    val red =
      NetworkSnapshot(
        transportType = "Wi-Fi",
        isConnected = true,
        wifiFrequencyMhz = 5200,
        wifiRssiDbm = -52,
      )
    val diag =
      NetworkDiagnosticResult(
        toolName = "Latencia TCP",
        targetHost = "cloudflare.com",
        success = true,
        averageLatencyMs = 22,
      )
    val veredicto = HumanInsightsEngine.evaluateNetwork(red, diag)
    assertEquals(HealthMood.OPTIMO, veredicto.mood)
    assertTrue(veredicto.headline.contains("22 ms"))
  }
}
