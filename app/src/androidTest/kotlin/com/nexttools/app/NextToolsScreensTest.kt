package com.nexttools.app

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.nexttools.app.domain.model.HardwareSnapshot
import com.nexttools.app.ui.screens.HardwareScreen
import com.nexttools.app.ui.theme.NextToolsTheme
import org.junit.Rule
import org.junit.Test

/**
 * Pruebas instrumentadas de interfaz para verificar renderizado Material 3 en español.
 */
class NextToolsScreensTest {

  @get:Rule val composeTestRule = createAndroidComposeRule<ComponentActivity>()

  @Test
  fun pantallaHardware_muestraTelemetriaPrincipal() {
    composeTestRule.setContent {
      NextToolsTheme(dynamicColor = false) {
        HardwareScreen(
          snapshot =
            HardwareSnapshot(
              deviceManufacturer = "Samsung",
              deviceModel = "Galaxy",
              batteryPercent = 90,
            ),
          onSaveSnapshotClick = {},
        )
      }
    }
    composeTestRule.onNodeWithText("Telemetría Eléctrica de Batería").assertExists()
  }
}
