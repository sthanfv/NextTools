package com.nexttools.app

import com.nexttools.app.core.execution.ResourceBudgetGovernor
import com.nexttools.app.core.execution.ResourceTier
import com.nexttools.app.data.hardware.DeepBatteryDiagnosticsEngine
import com.nexttools.app.data.hardware.PowerConsumptionMonitorEngine
import com.nexttools.app.data.network.LanVendorAndProtocolParser
import com.nexttools.app.data.network.NetworkRepository
import com.nexttools.app.data.network.WifiSpectrumAnalyzer
import com.nexttools.app.data.scanner.BarcodeSecurityAnalyzer
import com.nexttools.app.data.scanner.QrImageDecodeSupport
import com.nexttools.app.data.security.ApkTrackerSignatureScanner
import com.nexttools.app.data.storage.DiagnosticDatabase
import com.nexttools.app.data.storage.ExportPrivacyRedactor
import com.nexttools.app.domain.model.DiagnosticRecord
import com.nexttools.app.domain.model.GpsWeatherSnapshot
import com.nexttools.app.domain.model.HardwareSnapshot
import com.nexttools.app.domain.model.NetworkSnapshot
import com.nexttools.app.domain.model.SecurityRiskLevel
import com.nexttools.app.domain.model.SensorsSnapshot
import com.nexttools.app.domain.model.StorageCleanCategory
import com.nexttools.app.domain.model.WifiAccessPointInfo
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pruebas unitarias JVM puras para los hallazgos de seguridad, resiliencia, red,
 * escáner QR, espectro Wi-Fi 6 GHz, DEX tracker streaming y redacción privada (v2.4.1).
 */
class SecurityAndResilienceAuditTest {

  @Test
  fun qrPlaneCompactionAndRotationHandleOversizedBuffersWithoutException() {
    val width = 4
    val height = 3
    val oversized = ByteArray(width * height + 10) { idx -> (idx + 1).toByte() }
    val compacted = QrImageDecodeSupport.compactYPlane(oversized, width, height, rowStride = width)
    assertEquals(width * height, compacted.size)

    val (rotated, rw, rh) = QrImageDecodeSupport.rotateYPlane(oversized, width, height, degrees = 180)
    assertEquals(width * height, rotated.size)
    assertEquals(width, rw)
    assertEquals(height, rh)
    assertEquals(12.toByte(), rotated[0])
    assertEquals(1.toByte(), rotated[width * height - 1])
  }

  @Test
  fun barcodeSecurityAnalyzerBlocksHighRiskUrlsAndEncodedUssdInSms() {
    val phishing = BarcodeSecurityAnalyzer.inspectAndClassify("http://192.168.1.50/login.apk", "Código QR")
    assertEquals(SecurityRiskLevel.ALTO, phishing.securityRisk)
    assertNull("Las URLs de riesgo ALTO no deben exponerse como accionables", phishing.actionableUrl)

    val encodedUssdSms = BarcodeSecurityAnalyzer.inspectAndClassify("smsto:%2A%2306%23:hola", "Código QR")
    assertEquals(SecurityRiskLevel.ALTO, encodedUssdSms.securityRisk)
    assertNull(encodedUssdSms.actionableUrl)
  }

  @Test
  fun diagnosticDatabaseSanitizesNonFiniteFloatsAndDoubles() {
    val hw = HardwareSnapshot(batteryTempCelsius = Float.NaN, batteryPowerWatts = Float.POSITIVE_INFINITY)
    val sens = SensorsSnapshot(azimuthDegrees = Float.NaN, magneticFieldMicroTesla = Float.NEGATIVE_INFINITY)
    val gps = GpsWeatherSnapshot(latitude = Double.NaN, longitude = Double.POSITIVE_INFINITY)
    val net = NetworkSnapshot()

    val json = DiagnosticDatabase.buildFullSnapshotJson(hw, sens, gps, net)
    assertFalse("El JSON no debe contener NaN literal", json.contains("NaN"))
    assertFalse("El JSON no debe contener Infinity literal", json.contains("Infinity"))
  }

  @Test
  fun wifiSpectrumAndNetworkRepositorySupport6GhzChannel2AndUnii4() {
    assertEquals(2, WifiSpectrumAnalyzer.frequencyToChannel(5935))
    assertEquals(169, WifiSpectrumAnalyzer.frequencyToChannel(5845))
    assertEquals(177, WifiSpectrumAnalyzer.frequencyToChannel(5885))
    assertEquals(2, NetworkRepository.frequencyToWifiChannel(5935))
    assertEquals(177, NetworkRepository.frequencyToWifiChannel(5885))

    val aps =
      listOf(
        WifiAccessPointInfo(
          ssid = "Router6E",
          bssidMasked = "AA:BB:CC:••:••:01",
          frequencyMhz = 5955,
          channel = 1,
          bandLabel = WifiSpectrumAnalyzer.BAND_6_GHZ,
          channelWidthMhz = 80,
          rssiDbm = -52,
          securityLabel = "WPA3",
        ),
      )
    val recs = WifiSpectrumAnalyzer.computeRecommendations(aps)
    assertTrue("Debe generar recomendación para 6 GHz", recs.any { it.bandLabel == WifiSpectrumAnalyzer.BAND_6_GHZ })
  }

  @Test
  fun dexTrackerScannerDetectsDescriptorsSplitAcrossStreamBoundaries() = runBlocking {
    val padding = ByteArray(32 * 1024 - 6) { 'A'.code.toByte() }
    val splitDescriptor = "Lcom/appsflyer/AppsFlyerLib;".toByteArray(Charsets.ISO_8859_1)
    val extraDescriptor = "Lio/sentry/Sentry;Lcom/unity3d/ads/UnityAds;".toByteArray(Charsets.ISO_8859_1)
    val payload = padding + splitDescriptor + extraDescriptor

    val found = LinkedHashSet<String>()
    ApkTrackerSignatureScanner.scanDexStreamForTrackers(ByteArrayInputStream(payload), found)
    assertTrue("Debe detectar AppsFlyer dividido en frontera de 32 KB", "AppsFlyer" in found)
    assertTrue("Debe detectar Sentry en DEX", "Sentry Telemetry" in found)
    assertTrue("Debe detectar Unity Ads en DEX", "Unity Ads" in found)
  }

  @Test
  fun exportPrivacyRedactorHidesGpsSsidAndIpsInJsonAndCsv() {
    val sampleRecord =
      DiagnosticRecord(
        id = 1L,
        createdAtMs = 1_700_000_000_000L,
        category = "REVISIÓN",
        title = "Estado general",
        summary = "GPS 4.6097, -74.0817 • IP 192.168.1.45",
        payloadJson =
          """{"gpsClima":{"latitud":4.6097,"longitud":-74.0817,"altitudM":2640.0},""" +
            """"red":{"wifiSsid":"OficinaPrivada","ipv4Local":"192.168.1.45","ipPublica":"181.50.10.2"}}""",
      )
    val json = DiagnosticDatabase.exportRecordsAsJson(listOf(sampleRecord), redactSensitiveData = true)
    assertFalse(json.contains("4.6097"))
    assertFalse(json.contains("-74.0817"))
    assertFalse(json.contains("OficinaPrivada"))
    assertFalse(json.contains("192.168.1.45"))
    assertFalse(json.contains("181.50.10.2"))
    assertTrue(json.contains(ExportPrivacyRedactor.REDACTED_PLACEHOLDER))

    val csv = DiagnosticDatabase.exportRecordsAsCsv(listOf(sampleRecord), redactSensitiveData = true)
    assertFalse(csv.contains("4.6097"))
    assertFalse(csv.contains("192.168.1.45"))
    assertTrue(csv.contains(ExportPrivacyRedactor.REDACTED_PLACEHOLDER))
    assertEquals("Duplicado exacto", StorageCleanCategory.DUPLICADO.label)
  }

  @Test
  fun powerMonitorParsesTwoSegmentPackagesAndRejectsJavaClassNames() {
    val dump =
      """
      Wake Locks: size=2
        PARTIAL_WAKE_LOCK 'sync_tag' ACQ=-30s (uid=10200 pid=1234 ws=WorkSource{10200 com.whatsapp})
        PARTIAL_WAKE_LOCK 'SystemJobService' ACQ=-10s (uid=1000 pid=999)
      """.trimIndent()
    val items = PowerConsumptionMonitorEngine.parseDumpsysPowerWakelocks(dump)
    assertEquals(1, items.size)
    assertEquals("com.whatsapp", items.first().packageName)
  }

  @Test
  fun alarmParserDoesNotStealWakeupsAcrossAdjacentPackages() {
    val dump =
      """
      Alarm Stats:
        u0a100:com.quiet.app +2s running
        u0a200:com.noisy.app +10s running, 42 wakeups:
      """.trimIndent()
    val drainers = DeepBatteryDiagnosticsEngine.parseTopAlarmWakeupDrainers(dump)
    assertEquals(1, drainers.size)
    assertEquals("com.noisy.app", drainers.first().packageName)
    assertEquals(42, drainers.first().wakeupsCount)
  }

  @Test
  fun mdnsPtrParserDecodesWireFormatLabelsWithCompression() {
    val out = ByteArrayOutputStream()
    DataOutputStream(out).use { dos ->
      dos.writeShort(0)
      dos.writeShort(0x8400)
      dos.writeShort(0)
      dos.writeShort(1)
      dos.writeShort(0)
      dos.writeShort(0)
      dos.writeByte(1)
      dos.writeByte('1'.code)
      dos.writeByte(0)
      dos.writeShort(12)
      dos.writeShort(1)
      dos.writeInt(120)
      dos.writeShort(16)
      dos.writeByte(8)
      dos.write("nas-casa".toByteArray(Charsets.US_ASCII))
      dos.writeByte(5)
      dos.write("local".toByteArray(Charsets.US_ASCII))
      dos.writeByte(0)
    }
    val bytes = out.toByteArray()
    assertEquals("nas-casa", LanVendorAndProtocolParser.parseMdnsPtrResponse(bytes, bytes.size))
  }

  @Test
  fun resourceBudgetGovernorHandlesBackgroundAndCompleteTrimLevels() {
    val bgBudget =
      ResourceBudgetGovernor.evaluateBudget(
        availRamMb = 2048L,
        totalRamMb = 4096L,
        isSystemLowMemory = false,
        isLowRamDevice = false,
        heapUsageRatio = 0.30f,
        thermalStatus = 0,
        isPowerSaveMode = false,
        recentTrimLevel = 40,
      )
    assertEquals(ResourceTier.CONSERVATIVE, bgBudget.tier)

    val completeBudget =
      ResourceBudgetGovernor.evaluateBudget(
        availRamMb = 2048L,
        totalRamMb = 4096L,
        isSystemLowMemory = false,
        isLowRamDevice = false,
        heapUsageRatio = 0.30f,
        thermalStatus = 0,
        isPowerSaveMode = false,
        recentTrimLevel = 80,
      )
    assertEquals(ResourceTier.EMERGENCY_THROTTLE, completeBudget.tier)
  }

  @Test
  fun manifestAndBackupRulesEnforceSecurityHardening() {
    val projectRoot = resolveProjectRoot()
    val manifest = File(projectRoot, "app/src/main/AndroidManifest.xml").readText()
    val appTag = Regex("<application[^>]*>").find(manifest)?.value.orEmpty()
    assertFalse("windowSoftInputMode no debe estar en <application>", appTag.contains("windowSoftInputMode"))
    assertTrue("windowSoftInputMode debe estar en MainActivity", manifest.contains("android:windowSoftInputMode=\"adjustResize\""))

    val backupRules = File(projectRoot, "app/src/main/res/xml/backup_rules.xml").readText()
    val extractionRules = File(projectRoot, "app/src/main/res/xml/data_extraction_rules.xml").readText()
    assertTrue(backupRules.contains("domain=\"sharedpref\""))
    assertTrue(extractionRules.contains("domain=\"sharedpref\""))
  }

  private fun resolveProjectRoot(): File {
    val cwd = File(System.getProperty("user.dir") ?: ".")
    return if (File(cwd, "app/src/main/AndroidManifest.xml").exists()) cwd
    else cwd.parentFile ?: cwd
  }
}
