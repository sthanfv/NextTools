package com.nexttools.app

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import com.nexttools.app.data.security.PasswordAndVaultCryptoEngine
import com.nexttools.app.data.security.PasswordGeneratorConfig
import com.nexttools.app.ui.components.resolveExpandedAccordionTitle
import com.nexttools.app.ui.theme.NextToolsMotion
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pruebas deterministas de regresión para la animación suave de escala y desvanecimiento al expandir/contraer
 * tarjetas de utilidades y las correcciones de lógica, acciones y acabado visual auditadas.
 */
class UtilityCardMotionAndSystemAuditTest {

  private fun projectRoot(): File {
    val cwd = File(System.getProperty("user.dir") ?: ".")
    return if (File(cwd, "app/src/main/kotlin").exists()) cwd else cwd.parentFile ?: cwd
  }

  private fun readSource(relativePath: String): String =
    File(projectRoot(), relativePath).readText()

  @Test
  fun transicionesTarjetasUtilidadesIncluyenEscalaAncladaArribaYDesvanecimientoConDegradacionAccesible() {
    assertEquals(0.96f, NextToolsMotion.CARD_EXPAND_INITIAL_SCALE, 0.001f)
    assertEquals(0.97f, NextToolsMotion.NESTED_EXPAND_INITIAL_SCALE, 0.001f)
    assertEquals(0.5f, NextToolsMotion.CardExpandTransformOrigin.pivotFractionX, 0.001f)
    assertEquals(0f, NextToolsMotion.CardExpandTransformOrigin.pivotFractionY, 0.001f)

    assertEquals(EnterTransition.None, NextToolsMotion.accordionExpandTransition(animatorsEnabled = false))
    assertEquals(ExitTransition.None, NextToolsMotion.accordionCollapseTransition(animatorsEnabled = false))
    assertEquals(EnterTransition.None, NextToolsMotion.nestedAccordionExpandTransition(animatorsEnabled = false))
    assertEquals(ExitTransition.None, NextToolsMotion.nestedAccordionCollapseTransition(animatorsEnabled = false))

    val expand = NextToolsMotion.accordionExpandTransition(animatorsEnabled = true)
    val collapse = NextToolsMotion.accordionCollapseTransition(animatorsEnabled = true)
    val nestedExpand = NextToolsMotion.nestedAccordionExpandTransition(animatorsEnabled = true)
    val nestedCollapse = NextToolsMotion.nestedAccordionCollapseTransition(animatorsEnabled = true)

    assertNotEquals(EnterTransition.None, expand)
    assertNotEquals(ExitTransition.None, collapse)
    assertNotEquals(EnterTransition.None, nestedExpand)
    assertNotEquals(ExitTransition.None, nestedCollapse)

    val motionSource = readSource("app/src/main/kotlin/com/nexttools/app/ui/theme/NextToolsMotion.kt")
    assertTrue("accordionExpandTransition debe incluir scaleIn anclado arriba", motionSource.contains("initialScale = CARD_EXPAND_INITIAL_SCALE"))
    assertTrue("accordionCollapseTransition debe incluir scaleOut anclado arriba", motionSource.contains("targetScale = CARD_EXPAND_INITIAL_SCALE"))
    assertTrue("nestedAccordionExpandTransition debe incluir scaleIn", motionSource.contains("initialScale = NESTED_EXPAND_INITIAL_SCALE"))
    assertTrue("nestedAccordionCollapseTransition debe incluir scaleOut", motionSource.contains("targetScale = NESTED_EXPAND_INITIAL_SCALE"))
  }

  @Test
  fun etiquetasExpandidasAcordeonEvitanDobleVerboYCumplenObjetivoTactil48Dp() {
    assertEquals("Ocultar detalles técnicos", resolveExpandedAccordionTitle("Ver detalles técnicos"))
    assertEquals("Ocultar ajustes de caracteres", resolveExpandedAccordionTitle("Personalizar caracteres"))
    assertEquals("Ocultar ajustes de frase", resolveExpandedAccordionTitle("Personalizar frase"))
    assertEquals("Ocultar acciones", resolveExpandedAccordionTitle("Exportar o vaciar historial"))
    assertEquals("Ocultar ayuda", resolveExpandedAccordionTitle("¿Tu teléfono tiene Root? Opciones disponibles"))
    assertEquals("Ocultar guía de niveles dB (OMS)", resolveExpandedAccordionTitle("Guía de niveles dB (OMS)"))

    val collapsibleSrc = readSource("app/src/main/kotlin/com/nexttools/app/ui/components/CollapsibleCards.kt")
    assertTrue("ExpandableTechnicalSection debe garantizar altura táctil >= 48 dp", collapsibleSrc.contains(".heightIn(min = 48.dp)"))
    assertTrue("CollapsibleGlassCard debe animar suavemente la elevación", collapsibleSrc.contains("animateDpAsState"))
  }

  @Test
  fun generadorClavesImpideDesmarcarUltimoConjuntoDeCaracteresActivo() {
    val onlyDigits =
      PasswordGeneratorConfig(
        includeUppercase = false,
        includeLowercase = false,
        includeDigits = true,
        includeSymbols = false,
      )
    assertNotNull("Configuración con un conjunto activo es válida", PasswordAndVaultCryptoEngine.validateCharacterSetUpdate(onlyDigits))
    assertNull(
      "Desactivar el último conjunto de caracteres debe rechazarse para evitar desincronizar chips y clave",
      PasswordAndVaultCryptoEngine.validateCharacterSetUpdate(onlyDigits.copy(includeDigits = false)),
    )
  }

  @Test
  fun auditoriaLogicaAccionesYAcabadoVisualSeMantieneBlindada() {
    val toolsVm = readSource("app/src/main/kotlin/com/nexttools/app/ui/viewmodel/ToolsSensorsViewModel.kt")
    assertTrue(
      "calibrateMetalDetector debe validar magnetómetro y lectura > 0",
      toolsVm.contains("!snap.hasMagnetometer || currentUt <= 0f"),
    )
    assertTrue(
      "toggleSpeakerWaterCleaner debe reportar el resultado real de expulsión",
      toolsVm.contains("val outcomeMsg = container.governanceRepository.runSpeakerWaterEjection"),
    )

    val hwVm = readSource("app/src/main/kotlin/com/nexttools/app/ui/viewmodel/HardwareMaintenanceViewModel.kt")
    assertTrue(
      "toggleWifiLowLatency debe reportar fallo real cuando enable=true y active=false",
      hwVm.contains("enable -> onNotify(\"No se pudo activar Wi-Fi Baja Latencia"),
    )

    val privVm = readSource("app/src/main/kotlin/com/nexttools/app/ui/viewmodel/PrivilegeAndPowerViewModel.kt")
    assertTrue(
      "stopProcessFromTelemetry debe verificar éxito real de startActivity",
      privVm.contains("val opened = runCatching { getApplication<Application>().startActivity(fallbackIntent) }.isSuccess"),
    )

    val photoCard = readSource("app/src/main/kotlin/com/nexttools/app/ui/components/PhotoExifPrivacyCard.kt")
    assertTrue(
      "PhotoExifPrivacyCard debe liberar isPickerOpen si falla launch",
      photoCard.contains("No se encontró un selector de fotos disponible"),
    )

    val pdfCard = readSource("app/src/main/kotlin/com/nexttools/app/ui/components/PdfPrivacyToolboxCard.kt")
    assertTrue(
      "PdfPrivacyToolboxCard debe liberar isPickerOpen si falla launch",
      pdfCard.contains("No se encontró un selector de archivos PDF disponible"),
    )

    val compressPanel = readSource("app/src/main/kotlin/com/nexttools/app/ui/components/PhotoCompressionPanel.kt")
    assertTrue(
      "PhotoCompressionPanel debe usar onSuccess para no sobrescribir error de compartir",
      compressPanel.contains(".onSuccess { onNotify(shareMsg) }"),
    )
    assertTrue(
      "PhotoCompressionPanel debe proteger contra doble apertura del selector SAF",
      compressPanel.contains("isPickerOpen"),
    )

    val pdfCompose = readSource("app/src/main/kotlin/com/nexttools/app/ui/components/PdfComposeToolsSection.kt")
    assertTrue("PdfComposeToolsSection debe proteger los selectores con launchGuardedPicker", pdfCompose.contains("launchGuardedPicker("))

    val sensorsTabs = readSource("app/src/main/kotlin/com/nexttools/app/ui/screens/SensorsTabsContent.kt")
    assertFalse("SensorsTabsContent no debe usar Locale.getDefault() fuera de Compose", sensorsTabs.contains("Locale.getDefault()"))
    assertTrue("SensorsTabsContent debe volver accionables los mosaicos Bento de Utilidades", sensorsTabs.contains("onClick = onFlashTileClick"))

    val calmSection = readSource("app/src/main/kotlin/com/nexttools/app/ui/screens/SensorsUtilitiesCalmSection.kt")
    assertTrue("SensorsUtilitiesCalmSection debe animar la onda acústica con AnimatedVisibility", calmSection.contains("AnimatedVisibility("))
  }
}
