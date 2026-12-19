package com.nexttools.app

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.nexttools.app.domain.model.BackgroundWakeupItem
import com.nexttools.app.domain.model.CpuCoreSnapshot
import com.nexttools.app.domain.model.DeepSleepStats
import com.nexttools.app.domain.model.GovernanceStatus
import com.nexttools.app.domain.model.HardwareSnapshot
import com.nexttools.app.domain.model.LocalAlertConfig
import com.nexttools.app.domain.model.PowerConsumptionReport
import com.nexttools.app.domain.model.PowerDrainSeverity
import com.nexttools.app.domain.model.ThemePreference
import com.nexttools.app.domain.model.WakeupSourceKind
import com.nexttools.app.ui.screens.BatteryPowerMonitorScreen
import com.nexttools.app.ui.screens.HardwareScreen
import com.nexttools.app.ui.theme.LocalThemeStateHolder
import com.nexttools.app.ui.theme.NextToolsTheme
import com.nexttools.app.ui.theme.ThemeStateHolder
import com.nexttools.app.ui.theme.isNextToolsDarkTheme
import com.nexttools.app.ui.theme.nextToolsSurfaceColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Pruebas instrumentadas dedicadas al selector de tema Material 3, sincronización de
 * [ThemeStateHolder] y pantalla del Monitor de Batería, Consumo y Procesador.
 */
@RunWith(AndroidJUnit4::class)
class NextToolsThemeAndPowerScreensTest {

  @get:Rule val composeTestRule = createAndroidComposeRule<ComponentActivity>()

  private val verticalLazyListMatcher =
    SemanticsMatcher("VerticalLazyList") { node ->
      node.config.contains(SemanticsProperties.VerticalScrollAxisRange) &&
        node.config.contains(SemanticsActions.ScrollToIndex)
    }

  private fun scrollVerticalListTo(text: String) {
    composeTestRule.onNode(verticalLazyListMatcher).performScrollToNode(hasText(text))
  }

  @Test
  fun pantallaHardware_permiteCambiarTemaDinamicoClaroOscuroSistema() {
    var updatedConfig: LocalAlertConfig? = null

    composeTestRule.setContent {
      NextToolsTheme(dynamicColor = false) {
        HardwareScreen(
          snapshot = HardwareSnapshot(deviceManufacturer = "Xiaomi", deviceModel = "M2101K6R", totalCores = 8),
          governance = GovernanceStatus(),
          installedApps = emptyList(),
          alertConfig = LocalAlertConfig(themePreference = ThemePreference.SISTEMA),
          onUpdateAlertConfig = { updatedConfig = it },
          onOptimizeMemoryClick = {},
          onSelectCpuProfile = {},
          onStopAppClick = {},
          onUninstallAppClick = {},
          onRefreshAppsClick = {},
          onSaveSnapshotClick = {},
        )
      }
    }

    composeTestRule.onNodeWithText("Tema de la aplicación").assertDoesNotExist()
    scrollVerticalListTo("Apariencia y alertas")
    composeTestRule.onNodeWithText("Apariencia y alertas").performClick()
    composeTestRule.onNodeWithText("Tema de la aplicación").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithText("Oscuro").performScrollTo().performClick()
    assertEquals(ThemePreference.OSCURO, updatedConfig?.themePreference)

    composeTestRule.onNodeWithText("Claro").performScrollTo().performClick()
    assertEquals(ThemePreference.CLARO, updatedConfig?.themePreference)

    scrollVerticalListTo("Apariencia y alertas")
    composeTestRule.onNodeWithText("Apariencia y alertas").performClick()
    composeTestRule.onNodeWithText("Tema de la aplicación").assertDoesNotExist()
  }

  @Test
  fun themeStateHolder_sincronizaMultiplesComposablesSimultaneamente() {
    val holder =
      ThemeStateHolder(
        initialPreference = ThemePreference.CLARO,
        initialDynamicColorEnabled = false,
        initialSystemInDarkTheme = false,
      )

    composeTestRule.setContent {
      NextToolsTheme(stateHolder = holder) {
        val currentHolder = LocalThemeStateHolder.current
        val dark = isNextToolsDarkTheme()
        val surfaces = nextToolsSurfaceColors()
        Column {
          Text(text = "Pref:${currentHolder.uiState.preference.label}")
          Text(text = "Dark:$dark")
          Text(text = "Canvas:${surfaces.canvasBase.value}")
          Button(onClick = { currentHolder.cycleThemePreference() }) {
            Text(text = "Alternar Tema")
          }
        }
      }
    }

    composeTestRule.onNodeWithText("Pref:Claro").assertIsDisplayed()
    composeTestRule.onNodeWithText("Dark:false").assertIsDisplayed()

    composeTestRule.onNodeWithText("Alternar Tema").performClick()

    composeTestRule.onNodeWithText("Pref:Oscuro").assertIsDisplayed()
    composeTestRule.onNodeWithText("Dark:true").assertIsDisplayed()
  }

  @Test
  fun pantallaMonitorEnergia_muestraReposoFiltraSegundoPlanoYDetallaProcesador() {
    var auditClicked = false
    var stoppedPkg = ""

    val sampleReport =
      PowerConsumptionReport(
        batteryDrainVerdict = "Actividad moderada en segundo plano",
        drainSeverity = PowerDrainSeverity.MODERADO,
        deepSleepStats = DeepSleepStats(totalMinutes = 120, deepSleepMinutes = 84, awakeMinutes = 36, deepSleepPercent = 70),
        cpuOverallLoadPercent = 42f,
        cpuProfileLabel = "Equilibrado",
        cpuCores =
          listOf(
            CpuCoreSnapshot(coreIndex = 0, currentMhz = 1200, maxMhz = 1800, usagePercent = 66f, clusterLabel = "Eficiencia"),
            CpuCoreSnapshot(coreIndex = 1, currentMhz = 2100, maxMhz = 2400, usagePercent = 87f, clusterLabel = "Principal"),
          ),
        wakeupItems =
          listOf(
            BackgroundWakeupItem(
              appName = "Chat Vivo",
              packageName = "com.example.chatvivo",
              sourceKind = WakeupSourceKind.ACTIVE_WAKELOCK,
              countOrDurationLabel = "2 bloqueos activos ahora",
              severity = PowerDrainSeverity.ALTO,
              impactSummary = "Mantiene el procesador despierto aunque apagues la pantalla.",
            ),
            BackgroundWakeupItem(
              appName = "Notas Hoy",
              packageName = "com.example.notas",
              sourceKind = WakeupSourceKind.BACKGROUND_ACTIVITY,
              countOrDurationLabel = "18 min de actividad hoy",
              severity = PowerDrainSeverity.NORMAL,
              impactSummary = "Actividad moderada dentro de lo esperado.",
            ),
          ),
        activeWakelocksCount = 1,
        hasUsageAccessPermission = true,
        usedShizukuDeepAudit = true,
        recommendations = listOf("Limita apps que impiden el reposo."),
        lastAuditedEpochMs = 1_700_000_000_000L,
      )

    composeTestRule.setContent {
      NextToolsTheme(dynamicColor = false) {
        BatteryPowerMonitorScreen(
          snapshot =
            HardwareSnapshot(
              batteryPercent = 74,
              batteryPowerWatts = 2.6f,
              batteryTempCelsius = 33.5f,
              estimatedCpuLoadPercent = 42f,
              totalCores = 2,
            ),
          report = sampleReport,
          onNavigateBack = {},
          onRunAudit = { auditClicked = true },
          onStopAppClick = { stoppedPkg = it },
        )
      }
    }

    composeTestRule.onNodeWithText("Monitor de Batería y Energía").assertIsDisplayed()
    composeTestRule.onNodeWithText("Auditar ahora").performClick()
    assertTrue("El botón Auditar ahora debe disparar onRunAudit", auditClicked)

    composeTestRule.onNodeWithText("Segundo plano").performClick()
    scrollVerticalListTo("Chat Vivo")
    composeTestRule.onNodeWithText("Chat Vivo").assertIsDisplayed()
    composeTestRule.onNodeWithText("Impiden reposo").performClick()
    composeTestRule.onNodeWithText("Notas Hoy").assertDoesNotExist()
    scrollVerticalListTo("Detener")
    composeTestRule.onNodeWithText("Detener").performClick()
    assertEquals("com.example.chatvivo", stoppedPkg)

    composeTestRule.onNodeWithText("Procesador").performClick()
    scrollVerticalListTo("Núcleos del procesador")
    composeTestRule.onNodeWithText("Núcleos del procesador").assertIsDisplayed()
    scrollVerticalListTo("Núcleo 1 • Eficiencia")
    composeTestRule.onNodeWithText("Núcleo 1 • Eficiencia").assertIsDisplayed()
  }
}
