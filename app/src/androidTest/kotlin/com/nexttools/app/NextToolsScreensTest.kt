package com.nexttools.app

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.nexttools.app.domain.model.GovernanceStatus
import com.nexttools.app.domain.model.HardwareSnapshot
import com.nexttools.app.ui.screens.HardwareScreen
import com.nexttools.app.ui.theme.NextToolsTheme
import org.junit.Rule
import org.junit.Test

/**
 * Pruebas instrumentadas de interfaz para verificar renderizado limpio y Gestor de Aplicaciones.
 */
class NextToolsScreensTest {

  @get:Rule val composeTestRule = createAndroidComposeRule<ComponentActivity>()

  @Test
  fun pantallaHardware_muestraGestorDeAplicacionesYRecursos() {
    composeTestRule.setContent {
      NextToolsTheme(dynamicColor = false) {
        HardwareScreen(
          snapshot =
            HardwareSnapshot(
              deviceManufacturer = "Xiaomi",
              commercialName = "Xiaomi Redmi Note 10 Pro",
              deviceModel = "M2101K6R",
              totalCores = 8,
              batteryPercent = 85,
              batteryTempCelsius = 34f,
            ),
          governance = GovernanceStatus(),
          installedApps = emptyList(),
          onOptimizeMemoryClick = {},
          onSelectCpuProfile = {},
          onStopAppClick = {},
          onUninstallAppClick = {},
          onRefreshAppsClick = {},
          onSaveSnapshotClick = {},
        )
      }
    }
    composeTestRule.onNodeWithText("Uso de Recursos y Procesador").assertExists()
  }
}
