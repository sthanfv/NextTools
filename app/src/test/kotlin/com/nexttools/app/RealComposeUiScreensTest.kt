package com.nexttools.app

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.nexttools.app.core.legal.WhatsNewChangelogCatalog
import com.nexttools.app.domain.model.HardwareSnapshot
import com.nexttools.app.domain.model.NetworkSnapshot
import com.nexttools.app.ui.components.PasswordAndVaultCard
import com.nexttools.app.ui.components.QuickDeviceCheckCard
import com.nexttools.app.ui.components.VpnProminentDisclosureDialog
import com.nexttools.app.ui.components.WhatsNewChangelogDialog
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Pruebas reales de pantallas e interacciones Jetpack Compose en JVM sobre Robolectric.
 * Renderiza los composables reales y ejecuta clics reales verificando cambios de estado en UI.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class RealComposeUiScreensTest {

  @get:Rule val composeRule = createComposeRule()

  @Test
  fun whatsNewChangelogDialogCambiaEntrePestanasConClicReal() {
    var closed = false
    val latest = WhatsNewChangelogCatalog.resolveForVersion(43)
    composeRule.setContent {
      MaterialTheme {
        WhatsNewChangelogDialog(
          entry = latest,
          onSelectTool = {},
          onDismiss = { closed = true },
        )
      }
    }

    composeRule.onNodeWithText("Actual").assertIsDisplayed()
    composeRule.onNodeWithText("Funciones").performClick()
    composeRule.waitForIdle()
    assertTrue(composeRule.onAllNodesWithText("Todas (", substring = true).fetchSemanticsNodes().isNotEmpty())

    composeRule.onNode(hasText("Historial").and(hasClickAction())).performClick()
    composeRule.waitForIdle()
    assertTrue(composeRule.onAllNodesWithText("3.1.", substring = true).fetchSemanticsNodes().isNotEmpty())

    composeRule.onNodeWithText("¡Entendido!").performClick()
    composeRule.waitForIdle()
    assertTrue("El botón ¡Entendido! debe cerrar el diálogo", closed)
  }

  @Test
  fun vpnProminentDisclosureDialogEjecutaAceptarYCancelar() {
    var accepted = false
    var dismissed = false
    composeRule.setContent {
      MaterialTheme {
        VpnProminentDisclosureDialog(
          onAcceptAndContinue = { accepted = true },
          onDismiss = { dismissed = true },
        )
      }
    }

    composeRule.onNodeWithText("Entiendo y continuar").performClick()
    assertTrue("Debe invocar onAcceptAndContinue al pulsar Entiendo y continuar", accepted)

    composeRule.onNodeWithText("Cancelar").performClick()
    assertTrue("Debe invocar onDismiss al pulsar Cancelar", dismissed)
  }

  @Test
  fun passwordAndVaultCardGeneraClaveRealYCambiaAProtegerTexto() {
    var lastNotice = ""
    composeRule.setContent {
      MaterialTheme {
        PasswordAndVaultCard(
          onNotify = { lastNotice = it },
          initialExpanded = true,
        )
      }
    }

    composeRule.onNodeWithText("Crear").assertIsDisplayed()
    composeRule.onNodeWithText("Nueva clave").performClick()
    composeRule.waitForIdle()

    composeRule.onNodeWithText("Guardadas").assertIsDisplayed()
    composeRule.onNodeWithText("Cifrar").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithText("1. Escribe tu mensaje o pega uno protegido").assertExists()
    composeRule.onNodeWithText("Abrir mensaje").assertExists()
    assertTrue("No debe exponer acción externa de compartir secreto en claro", lastNotice.isEmpty())
  }

  @Test
  fun quickDeviceCheckCardDisparaAccionesDeLosTresPilares() {
    var batteryTapped = false
    var storageTapped = false
    var networkTapped = false

    composeRule.setContent {
      MaterialTheme {
        QuickDeviceCheckCard(
          hardware = HardwareSnapshot(batteryPercent = 82, batteryTempCelsius = 33.0f, internalUsagePercent = 35f),
          network = NetworkSnapshot(isConnected = true, wifiFrequencyMhz = 5180, routerLatencyMs = 3),
          securityFindingsCount = 0,
          onOpenBattery = { batteryTapped = true },
          onOpenStorage = { storageTapped = true },
          onOpenNetwork = { networkTapped = true },
          onOpenSecurity = {},
          onSaveQuickCheck = {},
        )
      }
    }

    composeRule.onNodeWithText("Batería").performClick()
    composeRule.onNodeWithText("Espacio").performClick()
    composeRule.onNodeWithText("Wi-Fi 5 GHz").performClick()
    assertTrue(batteryTapped)
    assertTrue(storageTapped)
    assertTrue(networkTapped)
  }
}
