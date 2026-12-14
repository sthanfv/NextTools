package com.nexttools.app

import com.nexttools.app.data.governance.SystemGovernanceRepository
import com.nexttools.app.data.hardware.DeviceCapabilitiesRepository
import com.nexttools.app.data.hardware.HardwareRepository
import com.nexttools.app.data.network.NetworkRepository
import com.nexttools.app.data.sensors.AudioMeterRepository
import com.nexttools.app.data.sensors.SensorsRepository
import com.nexttools.app.data.storage.AlertPreferencesRepository
import com.nexttools.app.data.storage.DiagnosticDatabase
import com.nexttools.app.data.storage.StorageCleanerRepository
import com.nexttools.app.domain.insights.HealthMood
import com.nexttools.app.domain.insights.HumanInsightsEngine
import com.nexttools.app.domain.model.HardwareSnapshot
import com.nexttools.app.domain.model.LocalAlertConfig
import com.nexttools.app.domain.model.NetworkDiagnosticResult
import com.nexttools.app.domain.model.NetworkSnapshot
import com.nexttools.app.domain.model.StorageCleanCategory
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Suite de pruebas unitarias JVM (NextTools v1.5.0) para validar seguridad defensiva,
 * guardas de gobernanza, salud profunda de batería, sonómetro dB, alertas locales,
 * certificados TLS, escáner LAN RFC 1918, exportación CSV endurecida y motor humano.
 */
class NextToolsSecurityAndMathTest {

  @Test
  fun validacionRed_aceptaDominiosEIpValidas_yRechazaInyecciones() {
    val limpio = NetworkRepository.sanitizeHostInput("https://cloudflare.com/ruta:8443")
    assertEquals("cloudflare.com", limpio)
    assertTrue(NetworkRepository.isValidHost(limpio))
    assertTrue(NetworkRepository.isValidHost("1.1.1.1"))

    assertFalse(NetworkRepository.isValidHost("-f"))
    assertFalse(NetworkRepository.isValidHost("google.com; rm -rf /"))
    assertFalse(NetworkRepository.isValidHost("dominio..invalido"))
  }

  @Test
  fun guardasGobernanza_protegePaquetesCriticosYRechazaInyeccionesShell() {
    val miApp = "com.nexttools.app"
    assertFalse(SystemGovernanceRepository.isPackageSafeToTrim("com.android.systemui", miApp))
    assertFalse(SystemGovernanceRepository.isPackageSafeToTrim("com.android.deskclock", miApp))
    assertFalse(SystemGovernanceRepository.isPackageSafeToTrim("com.android.phone", miApp))
    assertFalse(SystemGovernanceRepository.isPackageSafeToTrim(miApp, miApp))
    // Rechazo estricto de segmentos inválidos e inyecciones de shell
    assertFalse(SystemGovernanceRepository.isPackageSafeToTrim("sinpunto", miApp))
    assertFalse(SystemGovernanceRepository.isPackageSafeToTrim("com.app; reboot", miApp))
    assertFalse(SystemGovernanceRepository.isPackageSafeToTrim("com.app && id", miApp))
    assertFalse(SystemGovernanceRepository.isPackageSafeToTrim("com..app", miApp))
    assertTrue(SystemGovernanceRepository.isPackageSafeToTrim("com.ejemplo.juego", miApp))
  }

  @Test
  fun bateriaProfunda_calculaWattsCapacidadEstimadaRitmoYEta() {
    assertEquals(-350, HardwareRepository.normalizeBatteryCurrentToMa(-350_000))
    assertEquals(-350, HardwareRepository.normalizeBatteryCurrentToMa(-350))
    assertEquals(1800, HardwareRepository.normalizeBatteryCurrentToMa(1_800_000))

    val watts = HumanInsightsEngine.calculateChargingWatts(voltageMv = 9000, currentMa = 3000)
    assertEquals(27.0f, watts, 0.01f)
    assertEquals(0f, HumanInsightsEngine.calculateChargingWatts(voltageMv = 0, currentMa = 1000), 0.01f)

    // 2500 mAh al 50% => ~5000 mAh capacidad real estimada
    assertEquals(5000, HardwareRepository.estimateFullBatteryCapacityMah(2500, 50))
    assertEquals(0, HardwareRepository.estimateFullBatteryCapacityMah(0, 50))
    assertEquals(0, HardwareRepository.estimateFullBatteryCapacityMah(200, 2))

    // Filtro físico: descarta contador descalibrado (1132 mAh al 58% = ~1952 mAh) frente a 5020 mAh nominales
    assertEquals(
      0,
      com.nexttools.app.data.hardware.BatteryTelemetryMath.resolveReliableBatteryCapacityMah(
        chargeCounterMah = 1132,
        batteryPercent = 58,
        kernelChargeFullMah = 0,
        designCapacityMah = 5020,
      ),
    )
    assertEquals(
      4850,
      com.nexttools.app.data.hardware.BatteryTelemetryMath.resolveReliableBatteryCapacityMah(
        chargeCounterMah = 2813,
        batteryPercent = 58,
        kernelChargeFullMah = 0,
        designCapacityMah = 5020,
      ),
    )
    val rateWithDesignFallback =
      com.nexttools.app.data.hardware.BatteryTelemetryMath.estimateInstantBatteryRatePerHour(
        isCharging = false,
        currentMa = -502,
        estimatedFullMah = 0,
        designCapacityMah = 5020,
      )
    assertEquals(-10.0f, rateWithDesignFallback ?: 0f, 0.2f)

    val rateCharge =
      HardwareRepository.estimateInstantBatteryRatePerHour(
        isCharging = true,
        currentMa = 2500,
        estimatedFullMah = 5000,
      )
    assertEquals(50.0f, rateCharge ?: 0f, 0.1f)

    val etaCharge =
      HardwareRepository.calculateBatteryEtaLabel(
        batteryPercent = 50,
        isCharging = true,
        ratePercentPerHour = 50f,
      )
    assertEquals("Lleno en ~1h", etaCharge)

    val etaDrain =
      HardwareRepository.calculateBatteryEtaLabel(
        batteryPercent = 50,
        isCharging = false,
        ratePercentPerHour = -10f,
      )
    assertEquals("Autonomía ~5h", etaDrain)
  }

  @Test
  fun sonometro_calculaDecibeliosEnRangoYClasificaAmbiente() {
    val silencio = ShortArray(256) { 0 }
    val dbSilencio = AudioMeterRepository.calculateDbSplFromPcm(silencio)
    assertTrue(dbSilencio in 25f..40f)

    val fuerte = ShortArray(256) { if (it % 2 == 0) 20000 else -20000 }
    val dbFuerte = AudioMeterRepository.calculateDbSplFromPcm(fuerte)
    assertTrue(dbFuerte >= 90f)
    assertTrue(HumanInsightsEngine.describeSoundEnvironment(dbFuerte).contains("alto"))
    assertTrue(HumanInsightsEngine.describeSoundEnvironment(32f).contains("silencioso"))
  }

  @Test
  fun alertasLocales_acotaLimitesYEvaluaTemperaturaYCargadorLento() {
    val acotada =
      AlertPreferencesRepository.sanitizeConfig(
        LocalAlertConfig(
          alertsEnabled = true,
          thermalThresholdCelsius = 999f,
          minChargerWattsThreshold = -5f,
        )
      )
    assertEquals(AlertPreferencesRepository.MAX_THERMAL_C, acotada.thermalThresholdCelsius, 0.01f)
    assertEquals(AlertPreferencesRepository.MIN_CHARGER_W, acotada.minChargerWattsThreshold, 0.01f)

    val hwCritico =
      HardwareSnapshot(
        batteryPercent = 40,
        batteryCharging = true,
        batteryTempCelsius = 44.2f,
        batteryPowerWatts = 3.5f,
      )
    val alertas =
      HumanInsightsEngine.evaluateLocalAlerts(
        hwCritico,
        LocalAlertConfig(alertsEnabled = true, thermalThresholdCelsius = 42f, minChargerWattsThreshold = 8f),
      )
    assertEquals(2, alertas.size)
    assertTrue(alertas.any { it.contains("Alerta térmica") })
    assertTrue(alertas.any { it.contains("Cargador lento") })

    val sinAlertas =
      HumanInsightsEngine.evaluateLocalAlerts(
        hwCritico,
        LocalAlertConfig(alertsEnabled = false),
      )
    assertTrue(sinAlertas.isEmpty())
  }

  @Test
  fun redAvanzada_calculaJitterPerdidaBandas6GhzCertificadosTlsYSubredesRfc1918() {
    assertEquals(10L, NetworkRepository.calculateJitterMs(listOf(20L, 30L, 20L, 30L)))
    assertEquals(0L, NetworkRepository.calculateJitterMs(listOf(25L)))
    assertEquals(40, NetworkRepository.calculatePacketLossPercent(attempts = 5, received = 3))
    assertEquals(0, NetworkRepository.calculatePacketLossPercent(attempts = 5, received = 5))

    assertEquals("6 GHz Ultra", HumanInsightsEngine.describeWifiBand(6115))
    assertEquals("5 GHz Rápida", HumanInsightsEngine.describeWifiBand(5240))
    assertEquals("2.4 GHz Estable", HumanInsightsEngine.describeWifiBand(2437))
    assertEquals(33, NetworkRepository.frequencyToWifiChannel(6115))

    assertEquals("192.168.1", NetworkRepository.extractPrivateSubnetPrefix("192.168.1.45"))
    assertEquals("10.0.0", NetworkRepository.extractPrivateSubnetPrefix("10.0.0.12"))
    assertEquals("172.20.10", NetworkRepository.extractPrivateSubnetPrefix("172.20.10.2"))
    assertNull(NetworkRepository.extractPrivateSubnetPrefix("8.8.8.8"))
    assertNull(NetworkRepository.extractPrivateSubnetPrefix("172.32.0.1"))

    val now = 1_700_000_000_000L
    val tenDaysLater = now + 10L * 24L * 60L * 60L * 1000L
    assertEquals(10L, NetworkRepository.calculateCertificateDaysRemaining(tenDaysLater, now))
    assertEquals(
      "Let's Encrypt R10",
      NetworkRepository.extractCommonName("CN=Let's Encrypt R10, O=Let's Encrypt, C=US"),
    )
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
  fun exportacionCsv_neutralizaInyeccionDeFormulasYCaracteresDeControl() {
    assertTrue(DiagnosticDatabase.escapeCsvField("=CMD|' /C calc'!A0").startsWith("\"'="))
    assertTrue(DiagnosticDatabase.escapeCsvField("  +SUM(A1:A2)").startsWith("\"'"))
    assertTrue(DiagnosticDatabase.escapeCsvField("\t=1+1").startsWith("\"'"))
    assertTrue(DiagnosticDatabase.escapeCsvField("@HYPERLINK").startsWith("\"'@"))
    assertEquals("\"Texto normal\"", DiagnosticDatabase.escapeCsvField("Texto normal"))
  }

  @Test
  fun motorHumano_usaNombreComercialYEvaluaSaludYPotencia() {
    val equipoOptimo =
      HardwareSnapshot(
        deviceManufacturer = "Xiaomi",
        commercialName = "Xiaomi Redmi Note 10 Pro",
        batteryPercent = 80,
        batteryCharging = true,
        batteryChargeSource = "Cargador CA (Pared)",
        batteryTempCelsius = 34.5f,
        batteryPowerWatts = 24.5f,
        ramUsagePercent = 52f,
        internalUsagePercent = 48f,
      )
    val resumenOptimo = HumanInsightsEngine.evaluateDevice(equipoOptimo)
    assertEquals(HealthMood.OPTIMO, resumenOptimo.mood)
    assertTrue(resumenOptimo.headline.contains("Redmi Note 10 Pro"))
    assertTrue(resumenOptimo.batteryBadge.contains("Carga rápida"))
    val expectedWatts = String.format(Locale.getDefault(), "%.1f W", 24.5f)
    assertTrue(resumenOptimo.batteryBadge.contains(expectedWatts))
  }

  @Test
  fun motorHumano_evaluaLatenciaJitterVelocidadYCertificadoTls() {
    val red =
      NetworkSnapshot(
        transportType = "Wi-Fi",
        isConnected = true,
        wifiFrequencyMhz = 5200,
        wifiRssiDbm = -52,
      )
    val diagEstable =
      NetworkDiagnosticResult(
        toolName = "Latencia TCP",
        targetHost = "cloudflare.com",
        success = true,
        averageLatencyMs = 22,
        jitterMs = 3,
        packetLossPercent = 0,
      )
    val veredictoEstable = HumanInsightsEngine.evaluateNetwork(red, diagEstable)
    assertEquals(HealthMood.OPTIMO, veredictoEstable.mood)
    assertTrue(veredictoEstable.headline.contains("22 ms"))

    val diagInestable =
      NetworkDiagnosticResult(
        toolName = "Latencia TCP",
        targetHost = "cloudflare.com",
        success = true,
        averageLatencyMs = 35,
        jitterMs = 60,
        packetLossPercent = 20,
      )
    assertEquals(HealthMood.ATENCION, HumanInsightsEngine.evaluateNetwork(red, diagInestable).mood)

    val diagVelocidad =
      NetworkDiagnosticResult(
        toolName = "Velocidad HTTPS",
        targetHost = "speed.cloudflare.com",
        success = true,
        downloadSpeedMbps = 82.4f,
      )
    val veredictoVelocidad = HumanInsightsEngine.evaluateNetwork(red, diagVelocidad)
    assertEquals(HealthMood.OPTIMO, veredictoVelocidad.mood)
    val expectedMbps = String.format(Locale.getDefault(), "%.1f Mbps", 82.4f)
    assertTrue(veredictoVelocidad.headline.contains(expectedMbps))

    val diagTlsVencido =
      NetworkDiagnosticResult(
        toolName = "Auditoría HTTPS",
        targetHost = "ejemplo.com",
        success = true,
        tlsCertDaysRemaining = -2L,
        tlsCertIssuer = "Test CA",
      )
    assertEquals(HealthMood.ALERTA, HumanInsightsEngine.evaluateNetwork(red, diagTlsVencido).mood)

    val diagTlsVigente =
      NetworkDiagnosticResult(
        toolName = "Auditoría HTTPS",
        targetHost = "cloudflare.com",
        success = true,
        averageLatencyMs = 95,
        tlsCertDaysRemaining = 75L,
        tlsCertIssuer = "Google Trust Services",
      )
    val veredictoTls = HumanInsightsEngine.evaluateNetwork(red, diagTlsVigente)
    assertEquals(HealthMood.OPTIMO, veredictoTls.mood)
    assertTrue(veredictoTls.headline.contains("75 días"))
  }

  @Test
  fun limpiadorAlmacenamiento_clasificaApksTemporalesYArchivosGrandesSinTocarFotosNormales() {
    assertEquals(
      StorageCleanCategory.APK_OBSOLETO,
      StorageCleanerRepository.classifyFileCandidate("whatsapp_old.apk", 42_000_000L),
    )
    assertEquals(
      StorageCleanCategory.TEMPORAL,
      StorageCleanerRepository.classifyFileCandidate("debug_trace.log", 2048L),
    )
    assertEquals(
      StorageCleanCategory.TEMPORAL,
      StorageCleanerRepository.classifyFileCandidate("descarga.crdownload", 1024L),
    )
    assertEquals(
      StorageCleanCategory.ARCHIVO_GRANDE,
      StorageCleanerRepository.classifyFileCandidate("video_4k.mp4", 60L * 1024L * 1024L),
    )
    // Documentos o fotos normales pequeños no deben marcarse nunca
    assertNull(StorageCleanerRepository.classifyFileCandidate("foto_vacaciones.jpg", 3L * 1024L * 1024L))
    assertNull(StorageCleanerRepository.classifyFileCandidate("contrato.pdf", 500_000L))
  }

  @Test
  fun debloaterSeguro_bloqueaBootloopYGeneraComandosAdbReversibles() {
    val miApp = "com.nexttools.app"
    // Escudo anti-bootloop ampliado
    assertNull(SystemGovernanceRepository.buildSafeAdbDebloatCommands("com.google.android.gms", miApp))
    assertNull(SystemGovernanceRepository.buildSafeAdbDebloatCommands("com.android.vending", miApp))
    assertNull(SystemGovernanceRepository.buildSafeAdbDebloatCommands("com.android.webview", miApp))
    assertNull(SystemGovernanceRepository.buildSafeAdbDebloatCommands("com.app; rm -rf /", miApp))

    // Bloatware seguro genera comandos reversibles exactos
    assertTrue(SystemGovernanceRepository.isLikelyBloatwareCandidate("com.facebook.appmanager", true))
    val cmds = SystemGovernanceRepository.buildSafeAdbDebloatCommands("com.facebook.appmanager", miApp)
    assertEquals("adb shell pm uninstall --user 0 com.facebook.appmanager", cmds?.disableCommand)
    assertEquals("adb shell cmd package install-existing com.facebook.appmanager", cmds?.restoreCommand)
  }

  @Test
  fun capacidadesNativas_traduceEstadoTermicoOficial() {
    assertTrue(DeviceCapabilitiesRepository.describeThermalStatusCode(0).contains("Normal"))
    assertTrue(DeviceCapabilitiesRepository.describeThermalStatusCode(2).contains("Moderado"))
    assertTrue(DeviceCapabilitiesRepository.describeThermalStatusCode(3).contains("Severo"))
    assertTrue(DeviceCapabilitiesRepository.describeThermalStatusCode(4).contains("Crítico"))
  }

  @Test
  fun escanerLanEnriquecido_extraeNombreYMacNetBiosFabricanteOuiYClasificaEquipos() {
    assertEquals("Xiaomi", com.nexttools.app.data.network.LanDeviceDiscoveryEngine.resolveVendorFromMac("28:6c:07:aa:bb:cc"))
    assertTrue(
      com.nexttools.app.data.network.LanDeviceDiscoveryEngine
        .resolveVendorFromMac("C2:CB:92:BD:C1:70")
        .contains("MAC Privada Aleatoria")
    )

    // Simulación de paquete respuesta NetBIOS NBSTAT con 1 nombre ("DESKTOP-STHAN  ") + Unit ID MAC
    val packet = ByteArray(57 + 18 + 6)
    packet[56] = 1
    val paddedName = "DESKTOP-STHAN  ".toByteArray(Charsets.US_ASCII)
    System.arraycopy(paddedName, 0, packet, 57, 15)
    packet[57 + 15] = 0x20 // Server service
    packet[57 + 16] = 0x04 // Unique active name (sin bit 0x80 de grupo)
    packet[57 + 17] = 0x00
    val macBytes = byteArrayOf(0x3C, 0x97.toByte(), 0x0E, 0x11, 0x22, 0x33)
    System.arraycopy(macBytes, 0, packet, 57 + 18, 6)

    val (nbName, nbMac) =
      com.nexttools.app.data.network.LanDeviceDiscoveryEngine.parseNetBiosResponse(packet, packet.size)
    assertEquals("DESKTOP-STHAN", nbName)
    assertEquals("3C:97:0E:11:22:33", nbMac)
    assertEquals("Intel", com.nexttools.app.data.network.LanDeviceDiscoveryEngine.resolveVendorFromMac(nbMac))

    assertEquals(
      "PC / Equipo Windows",
      com.nexttools.app.data.network.LanDeviceDiscoveryEngine.classifyDeviceType(
        ip = "192.168.1.51",
        gatewayIp = "192.168.1.1",
        openPorts = listOf(135, 139, 445),
        name = nbName,
        vendor = "Intel",
      ),
    )
    assertEquals(
      "Apple iPhone / iPad",
      com.nexttools.app.data.network.LanDeviceDiscoveryEngine.classifyDeviceType(
        ip = "192.168.1.33",
        gatewayIp = "192.168.1.1",
        openPorts = listOf(62078),
        name = "",
        vendor = "",
      ),
    )
  }
}
