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
 * Pruebas instrumentadas de interfaz para verificar renderizado Liquid Glass y lenguaje humano.
 */
class NextToolsScreensTest {

  @get:Rule val composeTestRule = createAndroidComposeRule<ComponentActivity>()

  @Test
  fun pantallaHardware_muestraResumenHumanoYMosaicosBento() {
    composeTestRule.setContent {
      NextToolsTheme(dynamicColor = false) {
        HardwareScreen(
          snapshot =
            HardwareSnapshot(
              deviceManufacturer = "Xiaomi",
              deviceModel = "M2101K6R",
              batteryPercent = 85,
              batteryTempCelsius = 34f,
            ),
          onSaveSnapshotClick = {},
        )
      }
    }
    composeTestRule.onNodeWithText("Capacidad y Rendimiento").assertExists()
  }
}
