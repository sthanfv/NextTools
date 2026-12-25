package com.nexttools.app

import com.nexttools.app.core.privilege.HardwareBootAttestationReader
import com.nexttools.app.core.privilege.HardwareRootOfTrust
import com.nexttools.app.core.privilege.PowerRootGuard
import com.nexttools.app.core.privilege.PrivilegeCommandPolicy
import com.nexttools.app.core.privilege.ShizukuShellUserService
import com.nexttools.app.data.hardware.ExtendedDeviceTelemetryRepository
import com.nexttools.app.data.hardware.ShizukuDeepInspectorEngine
import com.nexttools.app.data.network.AppNetworkUsageRepository
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Suite determinista JVM para la telemetría profunda en 3 niveles:
 * - Nivel 1 (SDK público): GPU/Vulkan, prueba de velocidad de disco y consumo de datos por app.
 * - Nivel 2 (Shizuku): parsers de `meminfo`, `cpuinfo`, `batterystats --checkin` y lista blanca estricta.
 * - Nivel 3 (Root aislado): zonas térmicas, desgaste UFS/eMMC, BMS, GPU en vivo, kernel y aislamiento Play Store.
 */
class DeepTelemetryAuditTest {

  @Test
  fun nivel1_gpuVulkanYVelocidadAlmacenamiento_formateanYClasificanCorrectamente() {
    val vulkan13 = (1 shl 22) or (3 shl 12) or 268
    assertEquals("Vulkan 1.3.268", ExtendedDeviceTelemetryRepository.formatVulkanVersion(vulkan13))
    assertEquals("No soportado", ExtendedDeviceTelemetryRepository.formatVulkanVersion(0))

    val eightMb = 8L * 1024L * 1024L
    val speedMbps = ExtendedDeviceTelemetryRepository.computeThroughputMbPerSec(eightMb, 20_000_000L)
    assertTrue("8 MB en 20 ms debe dar ~400 MB/s (real=$speedMbps)", speedMbps in 390f..410f)
    assertEquals(0f, ExtendedDeviceTelemetryRepository.computeThroughputMbPerSec(eightMb, 0L), 0.01f)

    assertTrue(
      ExtendedDeviceTelemetryRepository.classifyStorageSpeedVerdict(320f, 750f).contains("UFS"),
    )
    assertTrue(
      ExtendedDeviceTelemetryRepository.classifyStorageSpeedVerdict(140f, 260f).contains("Buena"),
    )
    assertTrue(
      ExtendedDeviceTelemetryRepository.classifyStorageSpeedVerdict(20f, 45f).contains("Lento"),
    )
  }

  @Test
  fun nivel1_consumoDatosPorApp_combinaWifiYMovilYOrdenaPorMayorGasto() {
    val wifi = mapOf(10100 to 50_000_000L, 10200 to 400_000_000L, 10300 to 0L)
    val mobile = mapOf(10100 to 120_000_000L, 10200 to 10_000_000L)
    val labels =
      mapOf(
        10100 to ("Videos" to "com.example.video"),
        10200 to ("Mensajes" to "com.example.chat"),
      )

    val sorted = AppNetworkUsageRepository.buildSortedItems(wifi, mobile, labels)

    assertEquals(2, sorted.size)
    assertEquals("Mensajes", sorted[0].appName)
    assertEquals(410_000_000L, sorted[0].totalBytes)
    assertEquals("Videos", sorted[1].appName)
    assertEquals(170_000_000L, sorted[1].totalBytes)

    // UIDs especiales negativos de NetworkStatsManager (-4 y -5) deben resolverse con etiquetas humanas
    assertEquals("Apps desinstaladas", AppNetworkUsageRepository.resolveSpecialUidLabel(-4)?.first)
    assertEquals("Zona Wi-Fi compartida", AppNetworkUsageRepository.resolveSpecialUidLabel(-5)?.first)
    assertEquals(null, AppNetworkUsageRepository.resolveSpecialUidLabel(10100))
  }

  @Test
  fun nivel2_shizukuDeepInspector_parseaMeminfoCpuinfoYBatterystatsConPoliticaSegura() {
    val own = "com.nexttools.app"
    assertTrue(PrivilegeCommandPolicy.isAllowedCommand(arrayOf("dumpsys", "meminfo"), own))
    assertTrue(PrivilegeCommandPolicy.isAllowedCommand(arrayOf("dumpsys", "cpuinfo"), own))
    assertTrue(PrivilegeCommandPolicy.isAllowedCommand(arrayOf("dumpsys", "batterystats", "--checkin"), own))
    assertFalse(PrivilegeCommandPolicy.isAllowedCommand(arrayOf("dumpsys", "meminfo", "--all"), own))
    assertFalse(PrivilegeCommandPolicy.isAllowedCommand(arrayOf("dumpsys", "cpuinfo;id"), own))

    assertEquals(
      ShizukuShellUserService.OutputCaptureMode.DUMPSYS_POWER_BOUNDED,
      ShizukuShellUserService.resolveCaptureMode(arrayOf("dumpsys", "meminfo")),
    )
    assertEquals(
      ShizukuShellUserService.OutputCaptureMode.DUMPSYS_BATTERYSTATS_CHECKIN,
      ShizukuShellUserService.resolveCaptureMode(arrayOf("dumpsys", "batterystats", "--checkin")),
    )

    // El acumulador streaming de checkin debe descartar >150 KB de ruido y conservar uid/m/pwi al final
    val acc =
      ShizukuShellUserService.BoundedOutputAccumulator(
        ShizukuShellUserService.OutputCaptureMode.DUMPSYS_BATTERYSTATS_CHECKIN,
      )
    val noiseLine = "9,0,l,hsp,123,com.example.noise,wakelock_entry_padding_0123456789abcdef0123456789"
    repeat(2500) { acc.appendLine(noiseLine) }
    acc.appendLine("9,0,i,uid,10214,com.example.browser")
    acc.appendLine("9,0,l,m,12600000,0,0,0,0")
    acc.appendLine("9,10214,l,pwi,uid,315.4,0,0")
    val streamed = acc.build()
    assertTrue("Debe conservar sección uid tras >150 KB de ruido", streamed.contains("com.example.browser"))
    assertTrue("Debe conservar sección pwi tras >150 KB de ruido", streamed.contains("315.4"))
    assertFalse("Debe filtrar líneas ruidosas hsp", streamed.contains("wakelock_entry_padding"))

    val sampleMem =
      """
      Total PSS by process:
        512,000K: com.example.browser (pid 4120 / activities)
        256,000K: com.example.chat (pid 4211 / activities)
      Total PSS by OOM adjustment:
      Total RAM: 8,388,608K (status normal)
       Free RAM: 2,097,152K (1,000,000K cached)
      """.trimIndent()

    val sampleCpu =
      """
      Load: 3.12 / 2.90 / 2.40
      CPU usage from 10000ms to 0ms ago:
        18.5% 4120/com.example.browser: 14% user + 4.5% kernel
        6.2% 4211/com.example.chat: 5% user + 1.2% kernel
      31.4% TOTAL: 22% user + 9.4% kernel
      """.trimIndent()

    // Incluye filas "l" (desde última carga) y "u" (total) para comprobar que no se duplican los mAh
    val sampleCheckin =
      """
      9,0,i,uid,10214,com.example.browser
      9,0,i,uid,10215,com.example.chat
      9,0,l,m,12600000,0,0,0,0
      9,10214,l,pwi,uid,315.4,0,0
      9,10214,u,pwi,uid,620.0,0,0
      9,10215,l,pwi,uid,88.2,0,0
      9,10215,u,pwi,uid,140.0,0,0
      """.trimIndent()

    val report = ShizukuDeepInspectorEngine.parseDeepOutputs(sampleMem, sampleCpu, sampleCheckin)

    assertTrue(report.availableViaShizuku)
    assertEquals(210L, report.screenOnTimeMinutes)
    assertEquals("3 h 30 min", ShizukuDeepInspectorEngine.formatMinutesHuman(210L))
    assertEquals(8192L, report.totalRamMb)
    assertEquals(2048L, report.freeRamMb)
    assertEquals(31.4f, report.cpuLoadTotalPercent ?: 0f, 0.05f)
    assertEquals("com.example.browser", report.topRamProcesses.first().processName)
    assertEquals(500f, report.topRamProcesses.first().pssMb, 0.5f)
    assertEquals("com.example.browser", report.topCpuProcesses.first().processName)
    assertEquals("com.example.browser", report.topBatteryApps.first().appLabel)
    assertEquals(315.4f, report.topBatteryApps.first().estimatedMah, 0.1f)

    // Respaldo a filas "u" cuando el fabricante no emite filas "l"
    val fallbackCheckin =
      """
      9,0,i,uid,10300,com.example.music
      9,10300,u,pwi,uid,95.5,0,0
      """.trimIndent()
    val fallbackReport = ShizukuDeepInspectorEngine.parseDeepOutputs("", "", fallbackCheckin)
    assertEquals(1, fallbackReport.topBatteryApps.size)
    assertEquals(95.5f, fallbackReport.topBatteryApps.first().estimatedMah, 0.1f)
  }

  @Test
  fun nivel3_powerRootGuardParsers_decodificaTermicasUfsBmsGpuKernelYAislamientoPlayStore() {
    val thermalRaw =
      """
      cpu-0-0-usr|48500
      gpuss-0-usr|56000
      battery|34200
      skin-therm|38100
      """.trimIndent()
    val zones = PowerRootGuard.parseRootThermalZones(thermalRaw)
    assertEquals(4, zones.size)
    assertEquals("gpuss-0-usr", zones.first().rawType)
    assertTrue(zones.first().friendlyLabel.contains("Chip gráfico"))
    assertEquals("Caliente", zones.first().verdictLabel)

    val wear = PowerRootGuard.parseRootStorageWear("life_a=0x02\nlife_b=0x03\npre_eol=0x01")
    assertTrue(wear.available)
    assertEquals(30, wear.estimatedWearPercent)
    assertTrue(wear.lifeTimeEstALabel.contains("10–20 %"))
    assertTrue(wear.preEolVerdict.contains("Normal"))

    val bms =
      PowerRootGuard.parseRootBmsElectrical(
        """
        cycle_count=185
        charge_full=4500000
        charge_full_design=5000000
        charge_type=Fast
        usb_current_max=3000000
        usb_voltage_max=9000000
        """.trimIndent(),
      )
    assertTrue(bms.available)
    assertEquals(185, bms.cycleCount)
    assertEquals(90, bms.healthPercent)
    assertEquals("Carga rápida", bms.usbChargeType)
    assertEquals(3000, bms.maxCurrentMa)
    assertEquals(9000, bms.maxVoltageMv)

    val gpu = PowerRootGuard.parseRootGpuLive("gpu_cur=585000000\ngpu_max=818000000\ngpu_busy=42%")
    assertTrue(gpu.available)
    assertEquals(585, gpu.currentFreqMhz)
    assertEquals(818, gpu.maxFreqMhz)
    assertEquals(42, gpu.busyPercent)

    val kernel =
      PowerRootGuard.parseRootKernelIntegrity(
        "kernel=6.1.75-android14\nselinux=Enforcing\nverified_boot=green\nflash_locked=1",
      )
    assertTrue(kernel.available)
    assertTrue(kernel.selinuxMode.contains("Enforcing"))
    assertTrue(kernel.verifiedBootState.contains("Verde"))
    assertTrue(kernel.bootloaderLockedLabel.contains("Bloqueado"))

    // Auditoría estática inmutable: el lector estándar Google Play jamás invoca 'su' ni ProcessBuilder
    val standardReader =
      listOf(
        File("src/standard/kotlin/com/nexttools/app/data/privilege/RootDeepTelemetryReader.kt"),
        File("app/src/standard/kotlin/com/nexttools/app/data/privilege/RootDeepTelemetryReader.kt"),
      ).firstOrNull { it.exists() }
    assertNotNull("Debe existir src/standard/.../RootDeepTelemetryReader.kt", standardReader)
    val content = standardReader!!.readText()
    assertFalse(
      "El stub estándar jamás debe contener ProcessBuilder, Runtime.getRuntime ni su",
      content.contains("ProcessBuilder") || content.contains("Runtime.getRuntime") || content.contains("\"su\""),
    )
  }

  @Test
  fun nivel3_hardwareAttestationDer_decodificaRootOfTrustTeeYRechazaSoftware() {
    val unlockedTeeDer = buildSyntheticAttestationDer(securityLevel = 1, deviceLocked = false, verifiedBootState = 2)
    val parsedUnlocked = HardwareBootAttestationReader.parseRootOfTrustFromAttestationExtension(unlockedTeeDer)
    assertNotNull("Debe decodificar RootOfTrust de atestación TEE", parsedUnlocked)
    assertFalse(parsedUnlocked!!.deviceLocked)
    assertEquals("orange", parsedUnlocked.verifiedBootRawKey)
    assertEquals("TEE", parsedUnlocked.securityLevelLabel)

    val lockedStrongBoxDer = buildSyntheticAttestationDer(securityLevel = 2, deviceLocked = true, verifiedBootState = 0)
    val parsedLocked = HardwareBootAttestationReader.parseRootOfTrustFromAttestationExtension(lockedStrongBoxDer)
    assertNotNull("Debe decodificar RootOfTrust de atestación StrongBox", parsedLocked)
    assertTrue(parsedLocked!!.deviceLocked)
    assertEquals("green", parsedLocked.verifiedBootRawKey)
    assertEquals("StrongBox", parsedLocked.securityLevelLabel)

    val softwareDer = buildSyntheticAttestationDer(securityLevel = 0, deviceLocked = true, verifiedBootState = 0)
    assertNull(
      "La atestación por software no debe aceptarse como hardware",
      HardwareBootAttestationReader.parseRootOfTrustFromAttestationExtension(softwareDer),
    )
    val mixedSoftwareKeymasterDer =
      buildSyntheticAttestationDer(
        securityLevel = 1,
        keymasterLevel = 0,
        deviceLocked = true,
        verifiedBootState = 0,
      )
    assertNull(
      "Una clave con keymasterSecurityLevel=0 (software) debe rechazarse aunque attestationLevel=1",
      HardwareBootAttestationReader.parseRootOfTrustFromAttestationExtension(mixedSoftwareKeymasterDer),
    )

    val expectedChallenge = byteArrayOf(1, 2, 3, 4)
    val wrongChallenge = byteArrayOf(9, 8, 7, 6)
    assertNotNull(
      "Debe aceptar atestación cuando el desafío anti-replay coincide exactamente",
      HardwareBootAttestationReader.parseRootOfTrustFromAttestationExtension(unlockedTeeDer, expectedChallenge),
    )
    assertNull(
      "Debe rechazar certificados reinyectados (replay) con desafío distinto",
      HardwareBootAttestationReader.parseRootOfTrustFromAttestationExtension(unlockedTeeDer, wrongChallenge),
    )
    assertNull(
      "DER corrupto o truncado debe devolver null sin lanzar excepción",
      HardwareBootAttestationReader.parseRootOfTrustFromAttestationExtension(byteArrayOf(0x04, 0x10, 0x30)),
    )
  }

  @Test
  fun nivel3_verificacionCruzadaBootloader_detectaCamuflajeRomRootYEtiquetaBootloader() {
    // Escenario A: ROM personalizada / Magisk camufla getprop como verde/bloqueado, pero TEE expone desbloqueo real
    val spoofedGetprop =
      """
      kernel=4.14.357-Spiteful/ce6cf14
      selinux=Enforcing
      verified_boot=green
      flash_locked=1
      """.trimIndent()
    val teeUnlocked = HardwareRootOfTrust(deviceLocked = false, verifiedBootStateCode = 2, securityLevelCode = 1)
    val verdictTee =
      PowerRootGuard.parseRootKernelIntegrity(
        rawOutput = spoofedGetprop,
        hardwareRootOfTrust = teeUnlocked,
        rootActive = true,
      )
    assertTrue(
      "Debe exponer bootloader desbloqueado camuflado",
      verdictTee.bootloaderLockedLabel.contains("Desbloqueado") &&
        verdictTee.bootloaderLockedLabel.contains("camuflado"),
    )
    assertTrue(
      "Debe exponer arranque Naranja camuflado",
      verdictTee.verifiedBootState.contains("Naranja") && verdictTee.verifiedBootState.contains("camuflado"),
    )
    assertTrue(
      "Debe indicar discrepancia TEE en la nota cruzada",
      verdictTee.integrityVerificationNote.contains("Camuflaje detectado") &&
        verdictTee.integrityVerificationNote.contains("TEE"),
    )

    // Escenario B: Sin TEE disponible, /proc/cmdline y /proc/bootconfig delatan desbloqueo frente a getprop
    val cmdlineMismatch =
      """
      kernel=5.15.120-custom
      selinux=Enforcing
      verified_boot=green
      flash_locked=1
      cmdline_raw=console=ttyMSM0 androidboot.flash.locked=0 androidboot.verifiedbootstate=orange
      bootconfig_raw=androidboot.vbmeta.device_state = "unlocked"
      """.trimIndent()
    val verdictCmdline =
      PowerRootGuard.parseRootKernelIntegrity(
        rawOutput = cmdlineMismatch,
        hardwareRootOfTrust = null,
        rootActive = true,
      )
    assertTrue(
      verdictCmdline.bootloaderLockedLabel.contains("Desbloqueado") &&
        verdictCmdline.bootloaderLockedLabel.contains("camuflado"),
    )
    assertTrue(
      verdictCmdline.verifiedBootState.contains("Naranja") && verdictCmdline.verifiedBootState.contains("camuflado"),
    )
    assertTrue(verdictCmdline.integrityVerificationNote.contains("/proc/cmdline"))

    // Escenario B2: AVB Naranja en cmdline contradice flash_locked=1 aunque no haya androidboot.flash.locked
    val orangeContradiction =
      """
      kernel=5.15.120-custom
      selinux=Enforcing
      verified_boot=green
      flash_locked=1
      cmdline_raw=androidboot.verifiedbootstate=orange
      """.trimIndent()
    val verdictOrange =
      PowerRootGuard.parseRootKernelIntegrity(
        rawOutput = orangeContradiction,
        hardwareRootOfTrust = null,
        rootActive = true,
      )
    assertTrue(
      "AVB Naranja jamás debe reportar bootloader bloqueado",
      verdictOrange.bootloaderLockedLabel.contains("Desbloqueado"),
    )

    // Escenario C: Ocultación total bajo Root (uid=0) con test-keys, ro.debuggable=1 y sin TEE
    val fullSpoofUnderRoot =
      """
      kernel=4.14.357-Spiteful/ce6cf14
      selinux=Enforcing
      verified_boot=green
      flash_locked=1
      build_tags=test-keys
      debuggable=1
      cmdline_raw=androidboot.flash.locked=1 androidboot.verifiedbootstate=green
      """.trimIndent()
    val verdictFullSpoof =
      PowerRootGuard.parseRootKernelIntegrity(
        rawOutput = fullSpoofUnderRoot,
        hardwareRootOfTrust = null,
        rootActive = true,
      )
    assertTrue(
      "Bajo Root no debe asegurar bloqueo sin advertir posible ocultación",
      verdictFullSpoof.bootloaderLockedLabel.contains("posible ocultación Root/ROM"),
    )
    assertTrue(verdictFullSpoof.verifiedBootState.contains("posible ocultación Root/ROM"))
    assertTrue(
      verdictFullSpoof.integrityVerificationNote.contains("Entorno Root activo") &&
        verdictFullSpoof.integrityVerificationNote.contains("test-keys") &&
        verdictFullSpoof.integrityVerificationNote.contains("depurable") &&
        verdictFullSpoof.integrityVerificationNote.contains("atestación TEE no disponible"),
    )

    // Verificación de etiqueta visible en interfaz: "Gestor de arranque / Bootloader" y fila de verificación cruzada
    val cardsFile =
      listOf(
        File("src/main/kotlin/com/nexttools/app/ui/screens/HardwarePrivilegedTelemetryCards.kt"),
        File("app/src/main/kotlin/com/nexttools/app/ui/screens/HardwarePrivilegedTelemetryCards.kt"),
      ).firstOrNull { it.exists() }
    assertNotNull("Debe existir HardwarePrivilegedTelemetryCards.kt", cardsFile)
    val cardsText = cardsFile!!.readText()
    assertTrue(
      "Debe mostrar etiqueta 'Gestor de arranque / Bootloader'",
      cardsText.contains("Gestor de arranque / Bootloader"),
    )
    assertTrue("Debe mostrar fila de 'Verificación cruzada'", cardsText.contains("Verificación cruzada"))
  }

  private fun buildSyntheticAttestationDer(
    securityLevel: Int,
    keymasterLevel: Int = securityLevel,
    deviceLocked: Boolean,
    verifiedBootState: Int,
    challenge: ByteArray = byteArrayOf(1, 2, 3, 4),
  ): ByteArray {
    val bootKey = derTlv(0x04, ByteArray(4) { 0x11 })
    val lockedBool = derTlv(0x01, byteArrayOf(if (deviceLocked) 0xFF.toByte() else 0x00))
    val vbEnum = derTlv(0x0A, byteArrayOf(verifiedBootState.toByte()))
    val rootOfTrustSeq = derTlv(0x30, bootKey + lockedBool + vbEnum)
    // Etiqueta contextual construida [704] = 0xBF 0x85 0x40
    val tag704 = byteArrayOf(0xBF.toByte(), 0x85.toByte(), 0x40, rootOfTrustSeq.size.toByte()) + rootOfTrustSeq
    val teeEnforced = derTlv(0x30, tag704)
    val swEnforced = derTlv(0x30, ByteArray(0))
    val keyDescBody =
      derTlv(0x02, byteArrayOf(4)) +
        derTlv(0x0A, byteArrayOf(securityLevel.toByte())) +
        derTlv(0x02, byteArrayOf(4)) +
        derTlv(0x0A, byteArrayOf(keymasterLevel.toByte())) +
        derTlv(0x04, challenge) +
        derTlv(0x04, ByteArray(0)) +
        swEnforced +
        teeEnforced
    val keyDescSeq = derTlv(0x30, keyDescBody)
    return derTlv(0x04, keyDescSeq)
  }

  private fun derTlv(tag: Int, value: ByteArray): ByteArray =
    byteArrayOf(tag.toByte(), value.size.toByte()) + value
}
