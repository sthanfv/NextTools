package com.nexttools.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Pruebas instrumentadas de extremo a extremo sobre [MainActivity] con JUnit4 y Compose Test Rule.
 * Valida arranque real, navegación entre las 4 pestañas principales, interruptor Offline y Buscador Rápido.
 */
@RunWith(AndroidJUnit4::class)
class NextToolsMainNavigationTest {

  @get:Rule val composeTestRule = createAndroidComposeRule<MainActivity>()

  @Test
  fun navegacionPrincipal_cambiaEntreLasCuatroPestanasDelDockInferior() {
    composeTestRule.onNodeWithText("NextTools").assertIsDisplayed()

    // 1. Pestaña Herramientas
    composeTestRule.onNodeWithText("Herramientas").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Linterna LED y Altavoz 165 Hz").assertIsDisplayed()

    // 2. Pestaña Internet
    composeTestRule.onNodeWithText("Internet").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Estado").assertIsDisplayed()
    composeTestRule.onNodeWithText("Pruebas").assertIsDisplayed()

    // 3. Pestaña Historial
    composeTestRule.onNodeWithText("Historial").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Mi Historial Privado").assertIsDisplayed()

    // 4. Regreso a Mi Equipo
    composeTestRule.onNodeWithText("Mi Equipo").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Salud").assertIsDisplayed()
  }

  @Test
  fun barraSuperior_alternaModoOfflineYAbreBuscadorRapidoConSaltoDirecto() {
    // 1. Alternancia del chip En línea <-> Modo Offline y restauración al estado original
    val wasOffline =
      runCatching {
        composeTestRule.onNodeWithText("Modo Offline").assertExists()
        true
      }.getOrDefault(false)

    val initialLabel = if (wasOffline) "Modo Offline" else "En línea"
    val toggledLabel = if (wasOffline) "En línea" else "Modo Offline"

    composeTestRule.onNodeWithText(initialLabel).performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText(toggledLabel).assertIsDisplayed()

    // Restaura el estado previo para no alterar las preferencias del dispositivo
    composeTestRule.onNodeWithText(toggledLabel).performClick()
    composeTestRule.waitForIdle()

    // 2. Apertura del Buscador Rápido y navegación directa hacia Internet -> Red Local
    composeTestRule.onNodeWithContentDescription("Buscar herramienta").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Buscar herramienta o utilidad").assertIsDisplayed()
    composeTestRule.onNodeWithText("Ej: QR, batería, Wi-Fi, duplicados, LAN, PDF...").performTextInput("LAN")
    composeTestRule.onNodeWithText("Radar de Red Local (LAN)").performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithText("Radar de Red Local (LAN)").assertIsDisplayed()
  }
}
