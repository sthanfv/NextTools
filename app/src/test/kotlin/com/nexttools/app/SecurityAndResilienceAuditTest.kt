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
import com.nexttools.app.domain.model.GovernanceTier
import com.nexttools.app.domain.model.GpsWeatherSnapshot
import com.nexttools.app.domain.model.HardwareCheckState
import com.nexttools.app.domain.model.HardwareChecklistReport
import com.nexttools.app.domain.model.HardwareSnapshot
import com.nexttools.app.domain.model.NetworkDiagnosticResult
import com.nexttools.app.domain.model.NetworkSnapshot
import com.nexttools.app.domain.model.SecurityRiskLevel
import com.nexttools.app.domain.model.SensorsSnapshot
import com.nexttools.app.domain.model.StorageCleanCategory
import com.nexttools.app.domain.model.WifiAccessPointInfo
import com.nexttools.app.ui.viewmodel.HardwareMaintenanceHelpers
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

    val validGeo = BarcodeSecurityAnalyzer.inspectAndClassify("geo:19.4326,-99.1332", "Código QR")
    assertEquals(SecurityRiskLevel.SEGURO, validGeo.securityRisk)
    assertEquals("geo:19.4326,-99.1332", validGeo.actionableUrl)

    val injectedGeo = BarcodeSecurityAnalyzer.inspectAndClassify("geo:19.43,-99.13\njavascript:alert(1)", "Código QR")
    assertEquals(SecurityRiskLevel.ALTO, injectedGeo.securityRisk)
    assertNull(injectedGeo.actionableUrl)

    val validMailto = BarcodeSecurityAnalyzer.inspectAndClassify("mailto:soporte@nexttools.example", "Código QR")
    assertEquals(SecurityRiskLevel.SEGURO, validMailto.securityRisk)
    assertEquals("mailto:soporte@nexttools.example", validMailto.actionableUrl)

    val malformedMailto = BarcodeSecurityAnalyzer.inspectAndClassify("mailto:bad\r\ncc:evil@x.com", "Código QR")
    assertEquals(SecurityRiskLevel.ALTO, malformedMailto.securityRisk)
    assertNull(malformedMailto.actionableUrl)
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

    val redactedMac = ExportPrivacyRedactor.redactSummaryText("Router AA:BB:CC:DD:EE:FF en 192.168.0.1")
    assertFalse("MAC/BSSID debe redactarse", redactedMac.contains("AA:BB:CC:DD:EE:FF"))
    assertFalse("IPv4 debe redactarse", redactedMac.contains("192.168.0.1"))

    val netJson =
      DiagnosticDatabase.buildNetworkDiagnosticJson(
        network = NetworkSnapshot(wifiSsid = "RedCasaPrivada"),
        diagnostic = NetworkDiagnosticResult(reportLog = "Gateway AA:11:22:33:44:55 • 10.0.0.1"),
        redactSensitiveData = true,
      )
    assertFalse(netJson.contains("RedCasaPrivada"))
    assertFalse(netJson.contains("AA:11:22:33:44:55"))
    assertFalse(netJson.contains("10.0.0.1"))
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

  @Test
  fun forensicReleaseP0ToP3RegressionsRemainClosed() {
    assertEquals(GovernanceTier.NIVEL_3_ROOT, HardwareMaintenanceHelpers.resolveGovernanceTier(true, false))
    assertEquals(GovernanceTier.NIVEL_2_SHIZUKU, HardwareMaintenanceHelpers.resolveGovernanceTier(false, true))
    assertEquals(GovernanceTier.NIVEL_1_ESTANDAR, HardwareMaintenanceHelpers.resolveGovernanceTier(false, false))
    val summary =
      HardwareMaintenanceHelpers.buildChecklistSummary(
        HardwareChecklistReport(mapOf("Pantalla" to HardwareCheckState.APROBADO, "Audio" to HardwareCheckState.REVISAR)),
        HardwareSnapshot(commercialName = "Pixel 9"),
      )
    assertTrue(summary.contains("Aprobadas: 1/2"))

    val root = resolveProjectRoot()
    val toolsVm =
      File(root, "app/src/main/kotlin/com/nexttools/app/ui/viewmodel/ToolsSensorsViewModel.kt")
        .readText()
        .replace("\r\n", "\n")
    assertTrue(toolsVm.contains("if (_flashlightMode.value != FlashlightMode.APAGADA)"))
    assertTrue(toolsVm.contains("lane = TaskLane.NETWORK,\n      replaceExisting = false,"))

    val recordsVm = File(root, "app/src/main/kotlin/com/nexttools/app/ui/viewmodel/RecordsHistoryViewModel.kt").readText()
    assertEquals(3, Regex("replaceExisting = false").findAll(recordsVm).count())

    val gpsTab = File(root, "app/src/main/kotlin/com/nexttools/app/ui/screens/SensorsGpsTab.kt").readText()
    assertTrue(
      gpsTab.contains("enabled = !offlineModeEnabled") ||
        gpsTab.contains("offlineModeEnabled = offlineModeEnabled"),
    )

    val qrCard = File(root, "app/src/main/kotlin/com/nexttools/app/ui/components/QrScannerResultCards.kt").readText()
    assertFalse(qrCard.contains("rememberCoroutineScope"))
    assertFalse(qrCard.contains("showHighRiskDialog"))
    assertTrue(qrCard.contains("scheduleSensitiveClipboardClear"))

    val maintCards = File(root, "app/src/main/kotlin/com/nexttools/app/ui/screens/HardwareMaintenanceCards.kt").readText()
    assertTrue(maintCards.contains("if (privilegedReady) onStopAppClick(app.packageName)"))
    assertTrue(maintCards.contains("else onOpenAppDetailsClick(app.packageName)"))
  }

  @Test
  fun secondPassForensicAuditRegressionsRemainClosed() {
    assertFalse(ResourceBudgetGovernor.isMemoryPressureSignal(20))
    assertTrue(ResourceBudgetGovernor.isMemoryPressureSignal(5))
    assertTrue(ResourceBudgetGovernor.isMemoryPressureSignal(15))
    assertTrue(ResourceBudgetGovernor.isMemoryPressureSignal(80))

    val redactedJson =
      ExportPrivacyRedactor.redactPayloadJson(
        """{"gatewayIp":"192.168.1.1","dnsServers":"8.8.8.8","wifiBssid":"AA:BB:CC:DD:EE:FF"}""",
      )
    assertFalse(redactedJson.contains("192.168.1.1"))
    assertFalse(redactedJson.contains("8.8.8.8"))
    assertFalse(redactedJson.contains("AA:BB:CC:DD:EE:FF"))

    assertEquals(
      "PC / Equipo Windows",
      LanVendorAndProtocolParser.classifyDeviceType("192.168.1.15", "192.168.1.1", listOf(445), "", ""),
    )
    assertEquals(
      "Smart TV / Multimedia",
      LanVendorAndProtocolParser.classifyDeviceType("192.168.1.22", "192.168.1.1", listOf(8009), "", ""),
    )
    assertEquals(
      "Impresora de Red",
      LanVendorAndProtocolParser.classifyDeviceType("192.168.1.30", "192.168.1.1", listOf(9100), "", ""),
    )

    val root = resolveProjectRoot()
    val mainVm = File(root, "app/src/main/kotlin/com/nexttools/app/ui/NextToolsViewModel.kt").readText()
    assertTrue(mainVm.contains("releaseActiveHardwareResources(preserveStorageWrites = true)"))

    val appContainer = File(root, "app/src/main/kotlin/com/nexttools/app/core/di/AppContainer.kt").readText()
    assertTrue(appContainer.contains("unbindTransientService()"))

    val storageVm = File(root, "app/src/main/kotlin/com/nexttools/app/ui/viewmodel/StorageAndSecurityViewModel.kt").readText()
    assertEquals(2, Regex("if \\(!finalNotificationPosted\\)").findAll(storageVm).count())

    val networkVm = File(root, "app/src/main/kotlin/com/nexttools/app/ui/viewmodel/NetworkDiagnosticsViewModel.kt").readText()
    assertTrue(networkVm.contains("if (!finalNotificationPosted)"))
    assertTrue(networkVm.contains("localFirewallRepository.ensureLoaded()"))

    val firewallRepo = File(root, "app/src/main/kotlin/com/nexttools/app/data/network/LocalFirewallRepository.kt").readText()
    assertFalse("LocalFirewallRepository no debe leer SharedPreferences en init", firewallRepo.contains("init {"))
    assertTrue(firewallRepo.contains("suspend fun ensureLoaded()"))

    val recordsVm = File(root, "app/src/main/kotlin/com/nexttools/app/ui/viewmodel/RecordsHistoryViewModel.kt").readText()
    assertTrue(recordsVm.contains("ExportPrivacyRedactor.redactSummaryText(record.summary)"))

    val pdfGen = File(root, "app/src/main/kotlin/com/nexttools/app/data/storage/PdfReportGenerator.kt").readText()
    assertTrue(pdfGen.contains("ExportPrivacyRedactor.redactSummaryText(lastNetworkDiagnostic.targetHost)"))

    val appClass = File(root, "app/src/main/kotlin/com/nexttools/app/NextToolsApplication.kt").readText()
    assertTrue(appClass.contains("level == ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN"))

    val qrTab = File(root, "app/src/main/kotlin/com/nexttools/app/ui/screens/QrBarcodeScannerTab.kt").readText()
    assertTrue(qrTab.contains("Lifecycle.Event.ON_STOP"))

    val codemagic = File(root, "codemagic.yaml").readText()
    val releaseAssembleIdx = codemagic.indexOf("./gradlew assembleRelease --no-daemon")
    val releaseVerifyIdx = codemagic.lastIndexOf(":app:verifyBaselineProfilePackaging")
    assertTrue("verifyBaselineProfilePackaging debe correr después de assembleRelease en Codemagic", releaseVerifyIdx > releaseAssembleIdx)
    assertTrue(codemagic.contains("-PenablePowerRoot=true"))

    val governanceRepo = File(root, "app/src/main/kotlin/com/nexttools/app/data/governance/SystemGovernanceRepository.kt").readText()
    assertTrue("detectGovernanceCapabilities debe leer el estado Root sin disparar su en silencio", governanceRepo.contains("rootPowerBackend?.status?.value"))

    val powerEngine = File(root, "app/src/main/kotlin/com/nexttools/app/data/hardware/PowerConsumptionMonitorEngine.kt").readText()
    assertTrue(powerEngine.contains("private val rootPowerBackend: RootPowerBackend? = null"))
    assertTrue(powerEngine.contains("backend.readPrivilegedDumpsys(arrayOf(\"dumpsys\", \"power\"))"))

    val githubCi = File(root, ".github/workflows/android-ci.yml").readText()
    val ciReleaseIdx = githubCi.indexOf("./gradlew assembleRelease --no-daemon")
    val ciVerifyIdx = githubCi.indexOf(":app:verifyBaselineProfilePackaging", startIndex = ciReleaseIdx.coerceAtLeast(0))
    assertTrue("android-ci.yml debe verificar Baseline Profile después de assembleRelease", ciVerifyIdx > ciReleaseIdx)
    assertTrue(githubCi.contains("-PenablePowerRoot=true"))
    assertTrue(githubCi.contains(":app:lintDebug"))
  }

  private fun resolveProjectRoot(): File {
    val cwd = File(System.getProperty("user.dir") ?: ".")
    return if (File(cwd, "app/src/main/AndroidManifest.xml").exists()) cwd
    else cwd.parentFile ?: cwd
  }
}
