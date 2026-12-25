package com.nexttools.app

import com.nexttools.app.core.privilege.HardwareAttestationEvidence
import com.nexttools.app.core.privilege.HardwareRootOfTrust
import com.nexttools.app.core.privilege.PowerRootGuard
import com.nexttools.app.ui.components.ScreenPrivacyFlagState
import com.nexttools.app.ui.components.WindowSecureFlagCoordinator
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Suite diagnóstica avanzada para validar:
 * 1. Detección de bypasses de `suhide`, Magisk/Zygisk, TrickyStore, OverlayFS y ROMs personalizadas
 *    en la lectura del Bootloader y System Integrity.
 * 2. Estado visual verificable y reactivo del flag anticapturas (`FLAG_SECURE`) en la Bóveda.
 */
class SystemIntegrityBypassDiagnosticTest {

  private fun projectFile(relativePath: String): File {
    val direct = File(relativePath)
    if (direct.exists()) return direct
    return File("..", relativePath)
  }

  @Test
  fun magiskResetpropAndTeeMismatchFlaggedAsBypass() {
    val spoofedKernelOutput =
      """
      kernel=5.10.209-android12-9-g123456
      selinux=Enforcing
      verified_boot=green
      flash_locked=1
      vbmeta_state=locked
      build_tags=release-keys
      build_type=user
      debuggable=0
      ro_secure=1
      vbmeta_digest=aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa
      cmdline_raw=androidboot.verifiedbootstate=orange androidboot.flash.locked=0
      """.trimIndent()
    val teeEvidence =
      HardwareAttestationEvidence(
        rootOfTrust =
          HardwareRootOfTrust(
            deviceLocked = false,
            verifiedBootStateCode = HardwareRootOfTrust.VERIFIED_BOOT_UNVERIFIED,
            securityLevelCode = HardwareRootOfTrust.SECURITY_LEVEL_TEE,
          ),
        certificateChainLength = 3,
        rootSubjectDn = "CN=Android Keystore",
      )

    val info =
      PowerRootGuard.parseRootKernelIntegrity(
        rawOutput = spoofedKernelOutput,
        hardwareRootOfTrust = teeEvidence.rootOfTrust,
        rootActive = true,
        attestationEvidence = teeEvidence,
      )

    val byId = info.bypassChecks.associateBy { it.id }
    assertTrue("Debe marcar bypass en cruce getprop vs cmdline", byId["prop_vs_cmdline"]?.suspicious == true)
    assertTrue("Debe marcar camuflaje en atestación TEE", byId["tee_attestation"]?.suspicious == true)
    assertTrue("El bootloader debe reportarse desbloqueado", info.bootloaderLockedLabel.contains("Desbloqueado"))
    assertTrue("El resumen debe indicar vectores detectados", info.bypassAuditSummary.contains("detectado"))
  }

  @Test
  fun suhideOverlayfsZygiskLsposedModulesAndFakeKeyboxAllDetected() {
    val heavilyHiddenOutput =
      """
      kernel=4.14.357-Spiteful
      selinux=Enforcing
      verified_boot=green
      flash_locked=1
      vbmeta_state=locked
      build_tags=test-keys
      build_type=userdebug
      debuggable=1
      ro_secure=0
      vbmeta_digest=MISSING
      mount_hits=123 1 0:42 / /system/bin rw - tmpfs tmpfs rw;124 1 0:43 / /sbin/.magisk/suhide rw - overlay overlay rw
      maps_hits=7f01000-7f02000 r-xp 00000000 00:00 0 /data/adb/modules/zygisk_lsposed/libzygisk.so
      adb_modules=shamiko,tricky_store,playintegrityfix,disableflagsecure,suhide_ng
      adb_traces=/data/adb/magisk,/data/adb/suhide
      """.trimIndent()
    val fakeKeyboxAttestation =
      HardwareAttestationEvidence(
        rootOfTrust =
          HardwareRootOfTrust(
            deviceLocked = true,
            verifiedBootStateCode = HardwareRootOfTrust.VERIFIED_BOOT_VERIFIED,
            securityLevelCode = HardwareRootOfTrust.SECURITY_LEVEL_TEE,
          ),
        certificateChainLength = 1,
        rootSubjectDn = "CN=Software Fake Attestation Root",
        isSelfSignedLeaf = true,
      )

    val info =
      PowerRootGuard.parseRootKernelIntegrity(
        rawOutput = heavilyHiddenOutput,
        hardwareRootOfTrust = fakeKeyboxAttestation.rootOfTrust,
        rootActive = true,
        attestationEvidence = fakeKeyboxAttestation,
      )

    val byId = info.bypassChecks.associateBy { it.id }
    assertEquals("Deben evaluarse las 7 pruebas diagnósticas", 7, info.bypassChecks.size)
    assertTrue("Debe detectar cadena X.509/keybox sospechosa", byId["tee_attestation"]?.suspicious == true)
    assertTrue("Debe detectar montajes suhide/Magisk/tmpfs", byId["mount_namespace"]?.suspicious == true)
    assertTrue("Debe detectar inyección Zygisk/LSPosed en /proc/self/maps", byId["proc_maps"]?.suspicious == true)
    assertTrue("Debe detectar anomalía de firma/compilación/vbmeta", byId["build_vbmeta"]?.suspicious == true)
    assertTrue("Debe detectar módulos ocultos y rutas /data/adb", byId["stealth_modules"]?.suspicious == true)
    assertTrue("Debe detectar paradoja de Root + estado limpio", byId["root_paradox"]?.suspicious == true)
    assertTrue("Debe reportar múltiples vectores", info.bypassAuditSummary.contains("6 vectores"))
  }

  @Test
  fun totalStealthRootParadoxNeverReportsClean() {
    val stealthRootOutput =
      """
      kernel=5.15.148-android13
      selinux=Enforcing
      verified_boot=green
      flash_locked=1
      vbmeta_state=locked
      build_tags=release-keys
      build_type=user
      debuggable=0
      ro_secure=1
      vbmeta_digest=0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef
      cmdline_raw=androidboot.verifiedbootstate=green androidboot.flash.locked=1
      """.trimIndent()

    val info =
      PowerRootGuard.parseRootKernelIntegrity(
        rawOutput = stealthRootOutput,
        hardwareRootOfTrust = null,
        rootActive = true,
        attestationEvidence = null,
      )

    val byId = info.bypassChecks.associateBy { it.id }
    assertTrue("Paradoja Root debe activarse ante ocultación total", byId["root_paradox"]?.suspicious == true)
    assertTrue("Ausencia de TEE bajo Root debe marcarse sospechosa", byId["tee_attestation"]?.suspicious == true)
    assertFalse("No puede declarar sistema libre de bypass", info.bypassAuditSummary.startsWith("Sin señales"))
  }

  @Test
  fun cleanStockDeviceWithoutRootPassesAllSevenBypassProbes() {
    val stockOutput =
      """
      kernel=6.1.75-android14-11
      selinux=Enforcing
      verified_boot=green
      flash_locked=1
      vbmeta_state=locked
      build_tags=release-keys
      build_type=user
      debuggable=0
      ro_secure=1
      vbmeta_digest=abcdef0123456789abcdef0123456789abcdef0123456789abcdef0123456789
      cmdline_raw=androidboot.verifiedbootstate=green androidboot.flash.locked=1
      """.trimIndent()
    val validTee =
      HardwareAttestationEvidence(
        rootOfTrust =
          HardwareRootOfTrust(
            deviceLocked = true,
            verifiedBootStateCode = HardwareRootOfTrust.VERIFIED_BOOT_VERIFIED,
            securityLevelCode = HardwareRootOfTrust.SECURITY_LEVEL_STRONGBOX,
          ),
        certificateChainLength = 4,
        rootSubjectDn = "CN=Google Hardware Attestation Root",
        isSelfSignedLeaf = false,
      )

    val info =
      PowerRootGuard.parseRootKernelIntegrity(
        rawOutput = stockOutput,
        hardwareRootOfTrust = validTee.rootOfTrust,
        rootActive = false,
        attestationEvidence = validTee,
      )

    assertEquals(7, info.bypassChecks.size)
    assertTrue("Dispositivo stock limpio no debe marcar falsos positivos", info.bypassChecks.none { it.suspicious })
    assertEquals("Sin señales de bypass en 7 pruebas cruzadas", info.bypassAuditSummary)
  }

  @Test
  fun vaultPrivacyBannerStateResolutionAndUiWiringAreConsistent() {
    assertEquals(
      ScreenPrivacyFlagState.PROTECTED,
      WindowSecureFlagCoordinator.resolveVisualState(coordinatorExpectsSecure = true, windowHasSecureFlag = true),
    )
    assertEquals(
      ScreenPrivacyFlagState.OVERRIDDEN_OR_UNAVAILABLE,
      WindowSecureFlagCoordinator.resolveVisualState(coordinatorExpectsSecure = true, windowHasSecureFlag = false),
    )
    assertEquals(
      ScreenPrivacyFlagState.STANDBY,
      WindowSecureFlagCoordinator.resolveVisualState(coordinatorExpectsSecure = false, windowHasSecureFlag = false),
    )

    val scope = Any()
    val before = WindowSecureFlagCoordinator.stateRevision.value
    assertTrue(WindowSecureFlagCoordinator.acquireToken(scope, "vault_test"))
    val afterAcquire = WindowSecureFlagCoordinator.stateRevision.value
    assertTrue("stateRevision debe incrementarse al adquirir token", afterAcquire > before)
    assertTrue(WindowSecureFlagCoordinator.releaseToken(scope, "vault_test"))
    assertTrue("stateRevision debe incrementarse al liberar token", WindowSecureFlagCoordinator.stateRevision.value > afterAcquire)

    val vaultUi = projectFile("app/src/main/kotlin/com/nexttools/app/ui/components/PasswordAndVaultCard.kt").readText()
    assertTrue(vaultUi.contains("vault_secure_flag_indicator"))
    assertTrue(vaultUi.contains("VaultScreenPrivacyBanner"))
    assertTrue(vaultUi.contains("WindowSecureFlagCoordinator.stateRevision"))

    val telemetryUi = projectFile("app/src/main/kotlin/com/nexttools/app/ui/screens/HardwarePrivilegedTelemetryCards.kt").readText()
    assertTrue(telemetryUi.contains("integrity_bypass_diagnostics_list"))
    assertTrue(telemetryUi.contains("Auditoría anti-bypass"))

    val standardReader = projectFile("app/src/standard/kotlin/com/nexttools/app/data/privilege/RootDeepTelemetryReader.kt").readText()
    assertFalse("El flavor standard no debe invocar su", standardReader.contains("\"su\""))
    assertFalse("El flavor standard no debe usar ProcessBuilder", standardReader.contains("ProcessBuilder"))
  }
}
