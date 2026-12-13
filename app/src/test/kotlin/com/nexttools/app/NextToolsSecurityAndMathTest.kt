package com.nexttools.app

import com.nexttools.app.data.hardware.HardwareRepository
import com.nexttools.app.data.network.NetworkRepository
import com.nexttools.app.data.sensors.SensorsRepository
import com.nexttools.app.data.storage.DiagnosticDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Suite de pruebas unitarias para validar endurecimiento OWASP, normalización física y exportación segura.
 */
class NextToolsSecurityAndMathTest {

  @Test
  fun validacionOwasp_aceptaDominiosEIpValidas_yRechazaInyecciones() {
    val limpio = NetworkRepository.sanitizeHostInput("https://cloudflare.com/ruta:8443")
    assertEquals("cloudflare.com", limpio)
    assertTrue(NetworkRepository.isValidHost(limpio))
    assertTrue(NetworkRepository.isValidHost("1.1.1.1"))

    // Bloqueo de inyección de argumentos tipo flag (-f) o comandos shell
    assertFalse(NetworkRepository.isValidHost("-f"))
    assertFalse(NetworkRepository.isValidHost("google.com; rm -rf /"))
    assertFalse(NetworkRepository.isValidHost("dominio..invalido"))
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
}
