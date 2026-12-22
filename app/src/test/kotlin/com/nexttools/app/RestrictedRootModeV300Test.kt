package com.nexttools.app

import com.nexttools.app.core.privilege.PowerRootGuard
import com.nexttools.app.domain.model.PowerRootStatus
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pruebas unitarias y auditoría estática del Modo Root Restringido (Nivel 3 Seguro)
 * y la compilación dual firmada (Estándar Play vs Power Root).
 */
class RestrictedRootModeV300Test {

  private fun repoRoot(): File {
    var dir = File(System.getProperty("user.dir") ?: ".").canonicalFile
    repeat(4) {
      if (File(dir, "app/build.gradle.kts").exists()) return dir
      dir = dir.parentFile ?: return dir
    }
    return dir
  }

  @Test
  fun clasificaGestoresRootModernosCorrectamente() {
    assertEquals("Magisk", PowerRootGuard.classifyRootManagerLabel(setOf("com.topjohnwu.magisk")))
    assertEquals("Magisk", PowerRootGuard.classifyRootManagerLabel(emptySet(), "28.1:MAGISKSU"))
    assertEquals("KernelSU", PowerRootGuard.classifyRootManagerLabel(setOf("me.weishu.kernelsu")))
    assertEquals("KernelSU", PowerRootGuard.classifyRootManagerLabel(setOf("com.rifsxd.ksunext")))
    assertEquals("KernelSU", PowerRootGuard.classifyRootManagerLabel(emptySet(), "11986:KernelSU"))
    assertEquals("APatch", PowerRootGuard.classifyRootManagerLabel(setOf("me.bmax.apatch")))
    assertEquals("APatch", PowerRootGuard.classifyRootManagerLabel(emptySet(), "10888:APatch"))
    assertEquals("Superusuario estándar", PowerRootGuard.classifyRootManagerLabel(emptySet(), "1.0-su"))
    assertEquals("No detectado", PowerRootGuard.classifyRootManagerLabel(emptySet(), ""))
  }

  @Test
  fun filtraSalidasDumpsysPreservandoSeccionesCriticas() {
    val alarmRaw = "Header largo\n".repeat(400) + "Alarm Stats:\n  u0a123:com.demo.app +1s 42 wakeups\n"
    val filteredAlarm = PowerRootGuard.filterPrivilegedDumpsysOutput(arrayOf("dumpsys", "alarm"), alarmRaw)
    assertTrue(filteredAlarm.startsWith("Alarm Stats:"))
    assertTrue(filteredAlarm.contains("42 wakeups"))

    val checkinRaw =
      """
      9,0,i,vers,36,36
      9,0,i,uid,10214,com.demo.video
      9,0,l,m,7200000,0,0
      9,10214,l,pwi,uid,140.5,0
      9,10214,l,wl,NoiseWakelock,100
      """.trimIndent()
    val filteredCheckin =
      PowerRootGuard.filterPrivilegedDumpsysOutput(arrayOf("dumpsys", "batterystats", "--checkin"), checkinRaw)
    assertTrue(filteredCheckin.contains(",uid,"))
    assertTrue(filteredCheckin.contains(",m,"))
    assertTrue(filteredCheckin.contains(",pwi,"))
    assertFalse(filteredCheckin.contains(",wl,"))
  }

  @Test
  fun estadoPowerRootBloqueaEscriturasAvanzadasPorDefecto() {
    val defaultStatus = PowerRootStatus(isPowerBuild = true, rootGranted = true)
    assertFalse(defaultStatus.advancedSystemWritesUnlocked)
    assertEquals("Sin comprobar", defaultStatus.detectedRootManagerLabel)
    assertTrue(PowerRootGuard.ROOT_MANAGER_GUIDE_STEPS.size >= 3)
    assertTrue(PowerRootGuard.STANDARD_EDITION_ROOT_NOTE.contains("Power Root"))
    assertTrue(PowerRootGuard.STANDARD_EDITION_ROOT_NOTE.contains("Shizuku"))
  }

  @Test
  fun estandarMantieneAislamientoCeroSuYPowerExigeCandadoEnEscrituras() {
    val root = repoRoot()
    val stdBackend = File(root, "app/src/standard/kotlin/com/nexttools/app/data/privilege/RootPowerBackend.kt").readText()
    assertFalse(stdBackend.contains("ProcessBuilder"))
    assertFalse(stdBackend.contains("Runtime.getRuntime"))
    assertFalse(stdBackend.contains("\"su\""))
    assertTrue(stdBackend.contains("setAdvancedSystemWritesUnlocked"))
    assertTrue(stdBackend.contains("readPrivilegedDumpsys"))

    val powerBackend = File(root, "app/src/power/kotlin/com/nexttools/app/data/privilege/RootPowerBackend.kt").readText()
    assertTrue(powerBackend.contains("advancedSystemWritesUnlocked"))
    assertTrue(powerBackend.contains("LOCKED_WRITES_MESSAGE"))
    assertTrue(powerBackend.contains("fun readPrivilegedDumpsys"))
    assertTrue(powerBackend.contains("PrivilegeCommandPolicy.isAllowedCommand"))
  }

  @Test
  fun motoresDiagnosticoYUiSoportanRootSinSondeoSilenciosoAlInicio() {
    val root = repoRoot()
    val deepBattery =
      File(root, "app/src/main/kotlin/com/nexttools/app/data/hardware/DeepBatteryDiagnosticsEngine.kt").readText()
    val deepInspector =
      File(root, "app/src/main/kotlin/com/nexttools/app/data/hardware/ShizukuDeepInspectorEngine.kt").readText()
    val governanceRepo =
      File(root, "app/src/main/kotlin/com/nexttools/app/data/governance/SystemGovernanceRepository.kt").readText()
    val rootCard =
      File(root, "app/src/main/kotlin/com/nexttools/app/ui/screens/HardwareRootControlCard.kt").readText()
    val privilegeCards =
      File(root, "app/src/main/kotlin/com/nexttools/app/ui/screens/HardwarePrivilegeCards.kt").readText()

    assertTrue(deepBattery.contains("readPrivilegedDumpsys"))
    assertTrue(deepInspector.contains("readPrivilegedDumpsys"))
    assertFalse(governanceRepo.contains("rootPowerBackend.refreshRootStatus()"))
    assertTrue(rootCard.contains("root_probe_button"))
    assertTrue(rootCard.contains("root_advanced_writes_switch"))
    assertTrue(privilegeCards.contains("privilege_request_root_button"))
    assertTrue(privilegeCards.contains("STANDARD_EDITION_ROOT_NOTE"))
  }

  @Test
  fun ciPublicaEdicionPowerRootFirmadaConVerificacionApksigner() {
    val ciYaml = File(repoRoot(), ".github/workflows/android-ci.yml").readText()
    assertTrue(ciYaml.contains("nexttools-power-root-debug-instalable-apk"))
    assertTrue(ciYaml.contains("nexttools-power-root-release-firmado-apk"))
    assertTrue(ciYaml.contains("assembleRelease -PenablePowerRoot=true --no-daemon"))
    assertTrue(ciYaml.contains("FIRMA_Y_SHA256_POWER_RELEASE.txt"))
    assertTrue(ciYaml.contains("nexttools-power-release.keystore"))
  }
}
