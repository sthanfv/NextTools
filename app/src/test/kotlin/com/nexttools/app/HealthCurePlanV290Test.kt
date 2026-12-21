package com.nexttools.app

import com.nexttools.app.domain.insights.DeviceHealthRemediationEngine
import com.nexttools.app.domain.insights.HealthCureAction
import com.nexttools.app.domain.insights.HealthCureSeverity
import com.nexttools.app.domain.insights.HumanInsightsEngine
import com.nexttools.app.domain.model.GovernanceTier
import com.nexttools.app.domain.model.HardwareSnapshot
import com.nexttools.app.domain.model.LocalAlertConfig
import com.nexttools.app.ui.NextToolsTab
import com.nexttools.app.ui.components.QuickToolSearchCatalog
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pruebas unitarias v2.9.0 para el motor "Diagnóstico + Cura Guiada al 100 %":
 * - Paridad matemática 1:1 con [HumanInsightsEngine.evaluateDevice].
 * - Escenario real (82 % con 41.2 °C + 80 % RAM + cargador lento 0.8 W).
 * - Escenarios óptimos, críticos y avisos preventivos accionables.
 * - Verificación de cableado UI en Salud, mosaicos Bento y acciones curativas.
 */
class HealthCurePlanV290Test {

  @Test
  fun escenarioReal82PorCientoExplicaPenalizacionesYCargadorLento() {
    val hw =
      HardwareSnapshot(
        deviceManufacturer = "Xiaomi",
        commercialName = "Xiaomi Redmi Note 10 Pro",
        batteryPercent = 75,
        batteryCharging = true,
        batteryTempCelsius = 41.2f,
        batteryPowerWatts = 0.8f,
        ramUsagePercent = 80f,
        internalUsagePercent = 31f,
      )
    val eval = HumanInsightsEngine.evaluateDevice(hw)
    val plan =
      DeviceHealthRemediationEngine.buildPlan(
        hw = hw,
        alertConfig = LocalAlertConfig(alertsEnabled = true, minChargerWattsThreshold = 8f),
      )

    assertEquals(82, eval.score)
    assertEquals(eval.score, plan.score)
    assertEquals(18, plan.pointsMissing)
    assertEquals(8, plan.softwareRecoverablePoints)
    assertEquals(10, plan.physicalRecoveryPoints)
    assertEquals(2, plan.scoreReducers.size)
    assertEquals(listOf("temp_warm", "ram_high"), plan.scoreReducers.map { it.id })
    assertEquals(HealthCureAction.OPEN_POWER_MONITOR, plan.scoreReducers[0].primaryAction)
    assertEquals(HealthCureAction.OPTIMIZE_MEMORY, plan.scoreReducers[1].primaryAction)
    assertEquals(HealthCureAction.OPEN_CLEANER_APPS, plan.scoreReducers[1].secondaryAction)
    assertEquals(1, plan.advisoryItems.size)
    assertEquals("slow_charger", plan.advisoryItems.single().id)
    assertEquals(HealthCureAction.OPEN_POWER_MONITOR, plan.advisoryItems.single().primaryAction)
    assertTrue(plan.hasAnyAction)
  }

  @Test
  fun equipoOptimoAl100SinAvisosNoMuestraPenalizaciones() {
    val hw =
      HardwareSnapshot(
        batteryPercent = 84,
        batteryCharging = false,
        batteryTempCelsius = 33.4f,
        ramUsagePercent = 54f,
        internalUsagePercent = 42f,
      )
    val eval = HumanInsightsEngine.evaluateDevice(hw)
    val plan = DeviceHealthRemediationEngine.buildPlan(hw = hw)

    assertEquals(100, eval.score)
    assertEquals(100, plan.score)
    assertEquals(0, plan.pointsMissing)
    assertEquals(0, plan.softwareRecoverablePoints)
    assertEquals(0, plan.physicalRecoveryPoints)
    assertTrue(plan.scoreReducers.isEmpty())
    assertTrue(plan.advisoryItems.isEmpty())
    assertFalse(plan.hasAnyAction)
  }

  @Test
  fun escenarioCriticoMultiFactorMantieneParidadConTopeMinimo35() {
    val hw =
      HardwareSnapshot(
        batteryPercent = 12,
        batteryCharging = false,
        batteryTempCelsius = 44.5f,
        ramUsagePercent = 93f,
        internalUsagePercent = 95f,
      )
    val eval = HumanInsightsEngine.evaluateDevice(hw)
    val plan =
      DeviceHealthRemediationEngine.buildPlan(
        hw = hw,
        recoverableCacheBytes = 600L * 1024L * 1024L,
        activeTier = GovernanceTier.NIVEL_2_SHIZUKU,
      )

    assertEquals(35, eval.score)
    assertEquals(eval.score, plan.score)
    assertEquals(65, plan.pointsMissing)
    assertEquals(4, plan.scoreReducers.size)
    assertTrue(plan.scoreReducers.all { it.severity == HealthCureSeverity.CRITICA })
    assertEquals(
      listOf("temp_high", "ram_critical", "storage_critical", "battery_low"),
      plan.scoreReducers.map { it.id },
    )
    assertEquals(HealthCureAction.OPEN_BATTERY_SAVER, plan.scoreReducers.last().primaryAction)
    // Si el almacenamiento ya penaliza puntaje, no duplica aviso de caché recuperable
    assertTrue(plan.advisoryItems.none { it.id == "recoverable_cache" })
  }

  @Test
  fun avisosPreventivosIncluyenEscudoYCacheRecuperableCuandoEspacioEsNormal() {
    val hw =
      HardwareSnapshot(
        batteryPercent = 65,
        batteryCharging = false,
        batteryTempCelsius = 35.0f,
        ramUsagePercent = 60f,
        internalUsagePercent = 48f,
      )
    val plan =
      DeviceHealthRemediationEngine.buildPlan(
        hw = hw,
        securityFindingsCount = 2,
        recoverableCacheBytes = 412L * 1024L * 1024L,
      )

    assertEquals(100, plan.score)
    assertEquals(0, plan.pointsMissing)
    assertEquals(2, plan.advisoryItems.size)
    assertEquals(listOf("security_findings", "recoverable_cache"), plan.advisoryItems.map { it.id })
    assertEquals(HealthCureAction.OPEN_SECURITY_SHIELD, plan.advisoryItems[0].primaryAction)
    assertEquals(HealthCureAction.OPEN_CLEANER_STORAGE, plan.advisoryItems[1].primaryAction)
    assertTrue(plan.hasAnyAction)
  }

  @Test
  fun cableadoUiConectaPlanDeCuraYMosaicosBentoAccionables() {
    val root = locateProjectRoot()
    val healthTab = File(root, "app/src/main/kotlin/com/nexttools/app/ui/screens/HardwareHealthTab.kt").readText()
    assertTrue("HardwareHealthTab debe renderizar HealthCurePlanInlinePanel", healthTab.contains("HealthCurePlanInlinePanel("))
    assertTrue("Aviso Preventivo debe ofrecer acción directa al Monitor", healthTab.contains("Revisar carga y temperatura"))
    assertTrue("Mosaico RAM debe abrir Limpieza → Apps", healthTab.contains("HealthCureAction.OPEN_CLEANER_APPS"))
    assertTrue("Mosaico Espacio debe abrir Limpieza → Caché", healthTab.contains("HealthCureAction.OPEN_CLEANER_STORAGE"))
    assertTrue("HardwareHealthTab debe renderizar BatteryHealthSummaryCard", healthTab.contains("BatteryHealthSummaryCard("))
    val quickCheck = File(root, "app/src/main/kotlin/com/nexttools/app/ui/components/QuickDeviceCheckCard.kt").readText()
    assertTrue("Etiqueta corta Capacidad presente", quickCheck.contains("\"Capacidad\""))
    assertTrue("Etiqueta corta Ritmo de carga presente", quickCheck.contains("\"Ritmo de carga\""))

    val hwScreen = File(root, "app/src/main/kotlin/com/nexttools/app/ui/screens/HardwareScreen.kt").readText()
    assertTrue("HardwareScreen debe construir el plan con DeviceHealthRemediationEngine", hwScreen.contains("DeviceHealthRemediationEngine.buildPlan("))
    assertTrue("HardwareScreen debe despachar HealthCureAction.OPEN_BATTERY_SAVER", hwScreen.contains("HealthCureAction.OPEN_BATTERY_SAVER"))

    val glass = File(root, "app/src/main/kotlin/com/nexttools/app/ui/components/GlassPrimitives.kt").readText()
    assertTrue("BentoGlassTile debe aceptar onClick opcional", glass.contains("onClick: (() -> Unit)? = null"))

    val section = File(root, "app/src/main/kotlin/com/nexttools/app/ui/components/HealthCurePlanSection.kt").readText()
    assertTrue("Panel debe mostrar la pregunta guía al 100 %", section.contains("¿Cómo llegar al 100 %?"))

    assertTrue("HardwareScreen debe dirigir el scroll en Limpieza", hwScreen.contains("pendingMaintenanceScrollIndex"))
    val vm = File(root, "app/src/main/kotlin/com/nexttools/app/ui/viewmodel/HardwareMaintenanceViewModel.kt").readText()
    assertTrue("Limpieza Rápida debe reportar antes vs después", vm.contains("formatQuickOptimizationOutcome("))

    val powerTabs = File(root, "app/src/main/kotlin/com/nexttools/app/ui/screens/BatteryPowerMonitorTabs.kt").readText()
    assertTrue(
      "Monitor de Energía debe hacer accionables sus mosaicos Bento",
      powerTabs.contains("onClick = onGoToBackgroundTab") && powerTabs.contains("onClick = onGoToCpuTab"),
    )

    val netScreen = File(root, "app/src/main/kotlin/com/nexttools/app/ui/screens/NetworkScreen.kt").readText()
    assertTrue("Red → Estado debe incluir NetworkStatusCureActionRow", netScreen.contains("NetworkStatusCureActionRow("))
  }

  @Test
  fun limpiezaRapidaReportaMejoraRealAntesDespuesYFactoresFisicosPendientes() {
    val before =
      HardwareSnapshot(
        batteryPercent = 75,
        batteryCharging = true,
        batteryTempCelsius = 41.2f,
        ramUsagePercent = 84f,
        availableRamMb = 920L,
      )
    val after =
      before.copy(
        ramUsagePercent = 74f,
        availableRamMb = 1280L,
      )
    val msg =
      DeviceHealthRemediationEngine.formatQuickOptimizationOutcome(
        before = before,
        after = after,
        baseReport = "Procesos en segundo plano ajustados.",
      )
    assertTrue("Debe reportar subida real 82 -> 90", msg.contains("Salud: 82 → 90 (+8 pts)"))
    assertTrue("Debe reportar RAM liberada en MB", msg.contains("+360 MB RAM libres"))
    assertTrue("Debe explicar los puntos físicos pendientes por calor", msg.contains("Restan +10 pts físicos"))

    val noScoreJump =
      DeviceHealthRemediationEngine.formatQuickOptimizationOutcome(
        before = after,
        after = after.copy(availableRamMb = 1360L),
        baseReport = "Caché recortada.",
      )
    assertTrue("Debe informar MB liberados aunque el puntaje no cambie", noScoreJump.contains("+80 MB RAM liberados"))
  }

  @Test
  fun auditoriaIntegralVerificaCorreccionesDeColisionesAtajosYBuscador() {
    val hwRamHigh = HardwareSnapshot(ramUsagePercent = 84f, batteryTempCelsius = 34f, batteryPercent = 80)
    val plan = DeviceHealthRemediationEngine.buildPlan(hw = hwRamHigh)
    val ramReducer = plan.scoreReducers.first { it.id == "ram_high" }
    assertEquals("Liberar RAM", ramReducer.primaryActionLabel)
    assertFalse("No debe colisionar con el botón Hero Limpieza Rápida", ramReducer.primaryActionLabel == "Limpieza Rápida")

    val firewallMatches = QuickToolSearchCatalog.filter("cortafuegos")
    val firewallTool = firewallMatches.firstOrNull { it.id == "local_firewall" }
    assertTrue("El buscador rápido debe indexar Cortafuegos Local", firewallTool != null)
    assertEquals(NextToolsTab.RED, firewallTool?.targetTab)
    assertEquals(3, firewallTool?.targetSubTab)

    val root = locateProjectRoot()
    val vmSource = File(root, "app/src/main/kotlin/com/nexttools/app/ui/NextToolsViewModel.kt").readText()
    assertTrue(
      "navigateToTool debe cerrar overlays al cambiar de herramienta",
      vmSource.contains("setPowerMonitorOpen(opensPowerMonitor)") && vmSource.contains("setHardwareCheckModalOpen(opensHardwareCheck)"),
    )
    assertTrue(
      "SHORTCUT_FLASHLIGHT_SOS debe unificarse a través de navigateToTool",
      vmSource.contains("SHORTCUT_FLASHLIGHT_SOS ->") &&
        vmSource.contains("navigateToTool(NextToolsTab.SENSORES, subTab = 0)"),
    )

    val netHelpers = File(root, "app/src/main/kotlin/com/nexttools/app/ui/screens/NetworkProbesHelpers.kt").readText()
    assertTrue("Debe ofrecer apertura de ajustes de redes móviles sin duplicar Wi-Fi", netHelpers.contains("openAndroidWirelessSettings("))
    assertTrue("En Modo Offline el CTA conectado no debe prometer pruebas bloqueadas", netHelpers.contains("offlineModeEnabled -> \"Ir a Pruebas\""))

    val hwScreen = File(root, "app/src/main/kotlin/com/nexttools/app/ui/screens/HardwareScreen.kt").readText()
    assertTrue("Saltar a Limpieza desde Salud debe limpiar búsquedas previas de apps", hwScreen.contains("appSearchQuery = \"\""))
    assertTrue("Saltar a Escudo debe activar filtro Con avisos si hay hallazgos", hwScreen.contains("securityOnlyFindings = securityFindings.isNotEmpty()"))

    val screensTest = File(root, "app/src/androidTest/kotlin/com/nexttools/app/NextToolsScreensTest.kt").readText()
    assertTrue("SensorsSnapshot en androidTest debe activar hasMagnetometer = true", screensTest.contains("hasMagnetometer = true"))
    assertTrue("androidTest debe usar performScrollToNode para LazyColumn", screensTest.contains("performScrollToNode(hasText(text))"))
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
