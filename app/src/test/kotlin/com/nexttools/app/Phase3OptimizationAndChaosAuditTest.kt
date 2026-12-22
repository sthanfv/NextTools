package com.nexttools.app

import com.nexttools.app.core.privilege.PrivilegeCommandPolicy
import com.nexttools.app.data.governance.UadSafetyCatalog
import com.nexttools.app.data.security.AutostartAppFinding
import com.nexttools.app.data.security.AutostartBatchRestrictionPolicy
import com.nexttools.app.data.security.HiddenBgRiskFlag
import com.nexttools.app.data.security.SafeBatchRestrictionPlan
import com.nexttools.app.data.storage.PdfPageCachePolicy
import com.nexttools.app.data.storage.PdfReadingMode
import com.nexttools.app.domain.governance.AndroidProfileShortcut
import com.nexttools.app.domain.governance.QuickOptimizationProfile
import com.nexttools.app.domain.governance.QuickOptimizationProfilePolicy
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Suite exhaustiva y adversaria de la Fase 3 orientada a los peores escenarios posibles:
 * - Visor PDF: entradas hostiles de salto de página, desbordamiento Int, NaN/Infinity y matrices GPU.
 * - Radar de 2º plano por lote: inyección de comandos, paquetes críticos, tope duro de 8,
 *   forja directa de planes Zero-Trust, pérdida de Shizuku a mitad de lote y cancelación cooperativa.
 * - Perfiles rápidos: aislamiento estricto Standard vs Power Root, candado de escrituras,
 *   Modo 100 % Offline y protección en emergencia de RAM.
 * - Cumplimiento estático de Google Play Policy, cableado dual Salud/Limpieza y estilo M3 Calmo.
 */
class Phase3OptimizationAndChaosAuditTest {

  private val ownPkg = "com.nexttools.app"

  @Test
  fun pdfJumpParserRejectsHostileEmptyOverflowAndOutOfBoundsInputs() {
    assertNull(PdfPageCachePolicy.parsePageJumpInput("", pageCount = 10))
    assertNull(PdfPageCachePolicy.parsePageJumpInput("   ", pageCount = 10))
    assertNull(PdfPageCachePolicy.parsePageJumpInput("0", pageCount = 10))
    assertNull(PdfPageCachePolicy.parsePageJumpInput("-3", pageCount = 10))
    assertNull(PdfPageCachePolicy.parsePageJumpInput("11", pageCount = 10))
    assertNull(PdfPageCachePolicy.parsePageJumpInput("12abc", pageCount = 10))
    assertNull(PdfPageCachePolicy.parsePageJumpInput("1; rm -rf /", pageCount = 10))
    assertNull(PdfPageCachePolicy.parsePageJumpInput("99999999999999999999", pageCount = 100))
    assertNull(PdfPageCachePolicy.parsePageJumpInput("1", pageCount = 0))
    assertNull(PdfPageCachePolicy.parsePageJumpInput("1", pageCount = -5))

    assertEquals(0, PdfPageCachePolicy.parsePageJumpInput("1", pageCount = 1))
    assertEquals(41, PdfPageCachePolicy.parsePageJumpInput(" 42 ", pageCount = 50_000))
    assertEquals(49_999, PdfPageCachePolicy.parsePageJumpInput("50000", pageCount = 50_000))
  }

  @Test
  fun pdfZoomClampAndPageIndexResistNanInfinityAndZeroPages() {
    assertEquals(1.0f, PdfPageCachePolicy.clampZoomScale(Float.NaN))
    assertEquals(1.0f, PdfPageCachePolicy.clampZoomScale(Float.POSITIVE_INFINITY))
    assertEquals(1.0f, PdfPageCachePolicy.clampZoomScale(Float.NEGATIVE_INFINITY))
    assertEquals(1.0f, PdfPageCachePolicy.clampZoomScale(-25f))
    assertEquals(3.5f, PdfPageCachePolicy.clampZoomScale(99f))

    assertEquals(0, PdfPageCachePolicy.clampPageIndex(-10, pageCount = 5))
    assertEquals(0, PdfPageCachePolicy.clampPageIndex(4, pageCount = 0))
    assertEquals(0, PdfPageCachePolicy.clampPageIndex(4, pageCount = -2))
    assertEquals(4, PdfPageCachePolicy.clampPageIndex(99, pageCount = 5))

    // Preserva el techo de ancho seguro sin regresiones de Fase 1/2
    val (scaledW, scaledH) = PdfPageCachePolicy.computeScaledDimensions(600, 800, targetWidthPx = 4000)
    assertEquals(1280, scaledW)
    assertTrue(scaledH in 320..2400)
  }

  @Test
  fun pdfGpuColorMatricesValidateNormalNocturnoAndSepiaTransforms() {
    assertNull(PdfPageCachePolicy.colorMatrixForReadingMode(PdfReadingMode.NORMAL))

    val dark = PdfPageCachePolicy.colorMatrixForReadingMode(PdfReadingMode.NOCTURNO)
    assertNotNull(dark)
    assertEquals(20, dark!!.size)
    // Blanco puro (255,255,255) debe transformarse a fondo oscuro legible (< 20)
    val darkWhiteR = dark[0] * 255f + dark[4]
    assertTrue("Nocturno debe oscurecer papel blanco, resultó $darkWhiteR", darkWhiteR < 20f)
    // Texto negro (0,0,0) debe elevarse a tono claro legible (>= 230)
    val darkBlackR = dark[0] * 0f + dark[4]
    assertTrue("Nocturno debe aclarar tinta negra, resultó $darkBlackR", darkBlackR >= 230f)
    // Canal alfa intacto
    assertEquals(1f, dark[18])

    val sepia = PdfPageCachePolicy.colorMatrixForReadingMode(PdfReadingMode.SEPIA)
    assertNotNull(sepia)
    assertEquals(20, sepia!!.size)
    val sepiaWhiteB = sepia[10] * 255f + sepia[11] * 255f + sepia[12] * 255f + sepia[14]
    assertTrue("Sepia debe atenuar el canal azul (< 85 %)", sepiaWhiteB < 255f * 0.85f)
    val sepiaBlackR = sepia[0] * 0f + sepia[4]
    assertEquals(0f, sepiaBlackR)
    assertEquals(1f, sepia[18])
  }

  @Test
  fun batchPlanBlocksHostilePackagesDeduplicatesAndEnforcesHardCap() {
    val hostileAndSafe =
      buildList {
        // Ataques de inyección, paquete propio, Shizuku y componentes críticos Android
        add(finding(ownPkg, "NextTools", 100))
        add(finding("com.android.systemui", "SystemUI", 100))
        add(finding("moe.shizuku.privileged.api", "Shizuku", 100))
        add(finding("com.evil;rm -rf /", "Inject1", 95))
        add(finding("com.evil && id", "Inject2", 95))
        add(finding("com.evil\nreboot", "Inject3", 95))
        add(finding("   ", "Blank", 95))
        add(finding("com.vendor.locked", "Locked", 90, safe = false))
        // 20 duplicados del mismo paquete seguro deben contar una sola vez
        repeat(20) { add(finding("com.user.dupapp", "DupApp", 88)) }
        // 14 apps de usuario válidas adicionales con puntuaciones crecientes
        for (i in 1..14) {
          add(finding("com.user.app$i", "App $i", 40 + i))
        }
      }

    // Intento malicioso de eludir el tope pasando maxBatchSize = 999
    val plan = AutostartBatchRestrictionPolicy.buildSafeBatchPlan(hostileAndSafe, ownPkg, maxBatchSize = 999)
    assertEquals(AutostartBatchRestrictionPolicy.MAX_SAFE_BATCH_SIZE, plan.approvedTargets.size)
    assertEquals(8, plan.excludedProtectedCount)
    assertEquals(7, plan.truncatedByCapCount)
    assertEquals("com.user.dupapp", plan.approvedTargets.first().packageName)
    assertTrue(plan.approvedTargets.none { it.packageName == ownPkg || it.packageName == "com.android.systemui" })

    // Tope mínimo seguro ante valor negativo y lista vacía
    val clampedMin = AutostartBatchRestrictionPolicy.buildSafeBatchPlan(hostileAndSafe, ownPkg, maxBatchSize = -5)
    assertEquals(1, clampedMin.approvedTargets.size)
    val emptyPlan = AutostartBatchRestrictionPolicy.buildSafeBatchPlan(emptyList(), ownPkg)
    assertFalse(emptyPlan.hasTargets)
  }

  @Test
  fun batchExecutionRevalidatesForgedPlanZeroTrustAndAbortsOnPrivilegeLoss() = runBlocking {
    // Plan forjado manualmente intentando colar 11 paquetes incluyendo críticos e inyección
    val forgedTargets =
      listOf(
        finding("com.android.systemui", "Sys", 100),
        finding("com.bad;reboot", "Bad", 99),
        finding("com.user.ok1", "Ok1", 90),
        finding("com.user.ok2", "Ok2", 85),
        finding("com.user.dropshizuku", "Drop", 80),
        finding("com.user.never1", "Never1", 70),
        finding("com.user.never2", "Never2", 60),
        finding("com.user.never3", "Never3", 50),
        finding("com.user.overflow9", "Over9", 40),
        finding("com.user.overflow10", "Over10", 30),
        finding("com.user.overflow11", "Over11", 20),
      )
    val invoked = mutableListOf<String>()
    val outcome =
      AutostartBatchRestrictionPolicy.executeSafeBatch(
        plan = SafeBatchRestrictionPlan(approvedTargets = forgedTargets),
        ownPackage = ownPkg,
      ) { pkg ->
        invoked.add(pkg)
        when (pkg) {
          "com.user.ok1", "com.user.ok2" -> true to "OK"
          "com.user.dropshizuku" -> false to "Shizuku binder revocado durante la sesión"
          else -> true to "No debía ejecutarse"
        }
      }

    // Jamás debe invocar systemui, inyección ni los elementos posteriores al corte de privilegio
    assertEquals(listOf("com.user.ok1", "com.user.ok2", "com.user.dropshizuku"), invoked)
    assertEquals(8, outcome.requestedCount)
    assertEquals(2, outcome.succeededCount)
    assertTrue(outcome.failedPackages.containsKey("com.android.systemui"))
    assertTrue(outcome.failedPackages.containsKey("com.bad;reboot"))
    assertNotNull(outcome.abortedReason)
    assertTrue(outcome.formatUserSummary().contains("2 de 8"))
  }

  @Test
  fun batchExecutionHandlesPerAppExceptionGracefullyAndPropagatesCancellation() = runBlocking {
    val plan =
      AutostartBatchRestrictionPolicy.buildSafeBatchPlan(
        listOf(
          finding("com.user.first", "First", 90),
          finding("com.user.throws", "Throws", 80),
          finding("com.user.third", "Third", 70),
        ),
        ownPkg,
      )

    val partial =
      AutostartBatchRestrictionPolicy.executeSafeBatch(plan, ownPkg) { pkg ->
        if (pkg == "com.user.throws") throw IllegalStateException("Error temporal de paquete")
        true to "OK"
      }
    assertEquals(2, partial.succeededCount)
    assertEquals(1, partial.failedCount)
    assertNull(partial.abortedReason)
    assertTrue(partial.formatUserSummary().contains("2 de 3"))

    // Si la excepción revela pérdida de binder, debe abortar limpiamente sin continuar con las demás apps
    val binderDrop =
      AutostartBatchRestrictionPolicy.executeSafeBatch(plan, ownPkg) { pkg ->
        if (pkg == "com.user.throws") throw IllegalStateException("Error transitorio de binder")
        true to "OK"
      }
    assertEquals(1, binderDrop.succeededCount)
    assertNotNull(binderDrop.abortedReason)

    var cancellationPropagated = false
    try {
      AutostartBatchRestrictionPolicy.executeSafeBatch(plan, ownPkg) { pkg ->
        if (pkg == "com.user.throws") throw CancellationException("Cancelado por el usuario")
        true to "OK"
      }
    } catch (_: CancellationException) {
      cancellationPropagated = true
    }
    assertTrue("CancellationException debe propagarse sin tragarse", cancellationPropagated)
  }

  @Test
  fun privilegeCommandPolicyValidatesRunAnyInBackgroundWhitelistStrictly() {
    assertTrue(
      PrivilegeCommandPolicy.isAllowedCommand(
        arrayOf("cmd", "appops", "set", "com.example.social", "RUN_ANY_IN_BACKGROUND", "deny"),
        ownPkg,
      ),
    )
    assertTrue(
      PrivilegeCommandPolicy.isAllowedCommand(
        arrayOf("cmd", "appops", "set", "com.example.social", "RUN_ANY_IN_BACKGROUND", "allow"),
        ownPkg,
      ),
    )
    assertFalse(
      PrivilegeCommandPolicy.isAllowedCommand(
        arrayOf("cmd", "appops", "set", "com.android.systemui", "RUN_ANY_IN_BACKGROUND", "deny"),
        ownPkg,
      ),
    )
    assertFalse(
      PrivilegeCommandPolicy.isAllowedCommand(
        arrayOf("cmd", "appops", "set", ownPkg, "RUN_ANY_IN_BACKGROUND", "deny"),
        ownPkg,
      ),
    )
    assertFalse(
      PrivilegeCommandPolicy.isAllowedCommand(
        arrayOf("cmd", "appops", "set", "com.example.social", "RUN_ANY_IN_BACKGROUND", "reset"),
        ownPkg,
      ),
    )
    assertFalse(
      PrivilegeCommandPolicy.isAllowedCommand(
        arrayOf("cmd", "appops", "set", "com.example.social;id", "RUN_ANY_IN_BACKGROUND", "deny"),
        ownPkg,
      ),
    )
  }

  @Test
  fun quickProfilesEnforceStandardIsolationRootLockOfflineAndEmergencyMemory() {
    // 1. Edición Standard JAMÁS propone gobernador CPU aunque lleguen banderas activas por error
    val stdGame =
      QuickOptimizationProfilePolicy.buildPlan(
        profile = QuickOptimizationProfile.JUEGO,
        shizukuReady = false,
        isPowerBuild = false,
        rootGranted = true,
        advancedSystemWritesUnlocked = true,
        offlineModeEnabled = false,
        isEmergencyMemory = false,
      )
    assertNull(stdGame.targetCpuGovernor)
    assertTrue(stdGame.enableWifiLowLatency)
    assertFalse(stdGame.trimGlobalCachesIfPrivileged)
    assertEquals(AndroidProfileShortcut.DO_NOT_DISTURB, stdGame.recommendedShortcut)

    // 2. Power Root con candado CERRADO bloquea escritura CPU e informa motivo honesto
    val lockedRoot =
      QuickOptimizationProfilePolicy.buildPlan(
        profile = QuickOptimizationProfile.AHORRO,
        shizukuReady = false,
        isPowerBuild = true,
        rootGranted = true,
        advancedSystemWritesUnlocked = false,
        offlineModeEnabled = false,
        isEmergencyMemory = false,
      )
    assertNull(lockedRoot.targetCpuGovernor)
    assertTrue(lockedRoot.enableSmartCharge80)
    assertTrue(lockedRoot.trimGlobalCachesIfPrivileged)
    assertEquals(AndroidProfileShortcut.BATTERY_SAVER, lockedRoot.recommendedShortcut)
    assertTrue(lockedRoot.omittedReasons.any { it.contains("candado") })

    // 3. Power Root desbloqueado solo emite gobernadores validados en SAFE_GOVERNOR_ALLOWLIST
    QuickOptimizationProfile.entries.forEach { profile ->
      val unlocked =
        QuickOptimizationProfilePolicy.buildPlan(
          profile = profile,
          shizukuReady = true,
          isPowerBuild = true,
          rootGranted = true,
          advancedSystemWritesUnlocked = true,
          offlineModeEnabled = false,
          isEmergencyMemory = false,
        )
      assertNotNull(unlocked.targetCpuGovernor)
      assertTrue(unlocked.targetCpuGovernor in UadSafetyCatalog.SAFE_GOVERNOR_ALLOWLIST)
    }

    // 4. Emergencia de RAM bloquea WifiLock, trim global y cambio de gobernador
    val emergency =
      QuickOptimizationProfilePolicy.buildPlan(
        profile = QuickOptimizationProfile.JUEGO,
        shizukuReady = true,
        isPowerBuild = true,
        rootGranted = true,
        advancedSystemWritesUnlocked = true,
        offlineModeEnabled = false,
        isEmergencyMemory = true,
      )
    assertFalse(emergency.enableWifiLowLatency)
    assertFalse(emergency.trimGlobalCachesIfPrivileged)
    assertNull(emergency.targetCpuGovernor)
    assertEquals(3, emergency.omittedReasons.size)

    // 5. Modo 100 % Offline omite bloqueo Wi-Fi y lo reporta honestamente
    val offlineGame =
      QuickOptimizationProfilePolicy.buildPlan(
        profile = QuickOptimizationProfile.JUEGO,
        shizukuReady = false,
        isPowerBuild = false,
        rootGranted = false,
        advancedSystemWritesUnlocked = false,
        offlineModeEnabled = true,
        isEmergencyMemory = false,
      )
    assertFalse(offlineGame.enableWifiLowLatency)
    assertTrue(offlineGame.omittedReasons.any { it.contains("Offline") })

    // 6. Todos los accesos directos oficiales tienen respaldo seguro a Ajustes de Android
    AndroidProfileShortcut.entries.forEach { shortcut ->
      assertTrue(shortcut.primaryAction.startsWith("android.settings."))
      assertEquals("android.settings.SETTINGS", shortcut.fallbackAction)
    }
  }

  @Test
  fun staticPlayPolicyAndPhase3DualPlacementAuditPasses() {
    val manifestText = readProjectFile("src/main/AndroidManifest.xml")
    val forbiddenPerms =
      listOf(
        "READ_EXTERNAL_STORAGE",
        "READ_MEDIA_IMAGES",
        "READ_MEDIA_VIDEO",
        "QUERY_ALL_PACKAGES",
        "SYSTEM_ALERT_WINDOW",
      )
    forbiddenPerms.forEach { perm ->
      assertFalse("Permiso prohibido en Play Store detectado: $perm", manifestText.contains(perm))
    }

    // Verifica que src/standard/kotlin no contenga referencias de ejecución Root
    val standardDir = resolveProjectFile("src/standard/kotlin")
    assertTrue(standardDir.exists())
    standardDir.walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { ktFile ->
      val content = ktFile.readText()
      assertFalse("Edición Standard no puede invocar ProcessBuilder", content.contains("ProcessBuilder("))
      assertFalse("Edición Standard no puede invocar Runtime.getRuntime", content.contains("Runtime.getRuntime()"))
    }

    // Verifica ubicación dual de Perfiles rápidos (Salud + Limpieza y Juegos) y extensión M3 Calmo
    assertTrue(readProjectFile("src/main/kotlin/com/nexttools/app/ui/screens/HardwareHealthTab.kt").contains("QuickOptimizationProfilesSection"))
    val maintenanceTab = readProjectFile("src/main/kotlin/com/nexttools/app/ui/screens/HardwareMaintenanceTab.kt")
    assertTrue(maintenanceTab.contains("QuickOptimizationProfilesSection"))
    assertTrue(maintenanceTab.contains("CalmSectionHeader"))
    assertTrue(readProjectFile("src/main/kotlin/com/nexttools/app/ui/screens/SensorsTabsContent.kt").contains("CalmSectionHeader"))
    assertTrue(readProjectFile("src/main/kotlin/com/nexttools/app/ui/screens/NetworkScreen.kt").contains("CalmSectionHeader"))
    // Verifica que el título esperado por el test de navegación se mantenga en Utilidades
    assertTrue(
      readProjectFile("src/main/kotlin/com/nexttools/app/ui/screens/SensorsUtilitiesCalmSection.kt")
        .contains("Linterna LED y Altavoz 165 Hz"),
    )
  }

  private fun finding(
    pkg: String,
    label: String,
    score: Int,
    safe: Boolean = true,
  ): AutostartAppFinding =
    AutostartAppFinding(
      packageName = pkg,
      appLabel = label,
      flags = listOf(HiddenBgRiskFlag.AUTOSTART_BOOT),
      riskScore = score,
      isSafeToControl = safe,
    )

  private fun resolveProjectFile(relativeUnderApp: String): File =
    listOf(File(relativeUnderApp), File("app/$relativeUnderApp")).first { it.exists() }

  private fun readProjectFile(relativeUnderApp: String): String =
    resolveProjectFile(relativeUnderApp).readText()
}
