package com.nexttools.app

import com.nexttools.app.ui.theme.NextToolsMotion
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Guardia automatizada de fluidez de navegación (60/120 FPS) y alineación estricta de los
 * conmutadores de tema (Sistema / Claro / Oscuro) para impedir regresiones de jank o iconos torcidos.
 */
class UiFluidityAndThemeToggleAuditTest {

  private fun locateMainKotlinDir(): File {
    val candidates = listOf(File("src/main/kotlin/com/nexttools/app"), File("app/src/main/kotlin/com/nexttools/app"))
    return candidates.firstOrNull { it.exists() && it.isDirectory }
      ?: error("No se encontró src/main/kotlin/com/nexttools/app para auditar fluidez UI.")
  }

  @Test
  fun rotacionDeToggleDeTemaSiempreDescansaRectaEnMultiplosDe360Grados() {
    assertEquals(0f, NextToolsMotion.resolveThemeToggleTargetRotation(0, animatorsEnabled = true), 0.001f)
    assertEquals(0f, NextToolsMotion.resolveThemeToggleTargetRotation(-3, animatorsEnabled = true), 0.001f)

    for (taps in 1..20) {
      val angle = NextToolsMotion.resolveThemeToggleTargetRotation(taps, animatorsEnabled = true)
      assertEquals(
        "El icono de tema debe descansar siempre a 0° mod 360° (nunca 120° ni 240°): tap=$taps, angle=$angle",
        0f,
        angle % 360f,
        0.001f,
      )
      assertTrue("Cada pulsación con animaciones activas debe avanzar un giro completo.", angle == taps * 360f)
      assertEquals(
        "Sin animaciones del sistema el ángulo debe permanecer estrictamente en 0°.",
        0f,
        NextToolsMotion.resolveThemeToggleTargetRotation(taps, animatorsEnabled = false),
        0.001f,
      )
    }
  }

  @Test
  fun selectorDeTemaEnAjustesUsaTresColumnasSimetricasSinBordesCompartidosDeformados() {
    val settingsFile = File(locateMainKotlinDir(), "ui/screens/HardwareHealthSettingsCard.kt")
    assertTrue("Debe existir HardwareHealthSettingsCard.kt", settingsFile.exists())
    val content = settingsFile.readText()

    assertFalse(
      "HardwareHealthSettingsCard no debe usar SingleChoiceSegmentedButtonRow con bordes compartidos deformables.",
      content.contains("SingleChoiceSegmentedButtonRow"),
    )
    assertTrue(
      "HardwareHealthSettingsCard debe centrar iconos y etiquetas por columna uniforme (weight(1f)).",
      content.contains("horizontalAlignment = Alignment.CenterHorizontally") && content.contains(".weight(1f)"),
    )
  }

  @Test
  fun navegacionDePestanasEvitaDobleScrollReinflacionYSubcomposeLayoutEnListas() {
    val root = locateMainKotlinDir()

    val navigationText = File(root, "Navigation.kt").readText()
    assertTrue(
      "HorizontalPager debe mantener páginas vecinas calientes (beyondViewportPageCount = 1).",
      navigationText.contains("beyondViewportPageCount = 1"),
    )
    val animateScrollOccurrences = Regex("""animateScrollToPage\s*\(""").findAll(navigationText).count()
    assertEquals(
      "Navigation.kt debe tener una única invocación coordinada de animateScrollToPage (cero peleas de corrutinas).",
      1,
      animateScrollOccurrences,
    )
    assertTrue(
      "Saltos no adyacentes deben usar scrollToPage instantáneo sin inflar pestañas intermedias.",
      navigationText.contains("pagerState.scrollToPage(targetPage)"),
    )
    assertTrue(
      "Activación de streams pesados debe esperar a que el pager deje de desplazarse (!isScrolling).",
      navigationText.contains("!isScrolling"),
    )

    val navBarsText = File(root, "ui/navigation/NavigationBars.kt").readText()
    assertFalse(
      "NextToolsTopBar nunca debe rotar por 120f (dejaba el icono torcido).",
      navBarsText.contains("* 120f"),
    )
    assertFalse(
      "NextToolsBottomDock no debe destruir su árbol con early return al ocultarse.",
      navBarsText.contains("if (hideProgress >= 0.98f && !visible) return"),
    )

    val glassText = File(root, "ui/components/GlassPrimitives.kt").readText()
    val metricsText = File(root, "ui/components/MetricControls.kt").readText()
    assertFalse("GlassPrimitives.kt no debe usar BoxWithConstraints (SubcomposeLayout).", glassText.contains("BoxWithConstraints"))
    assertFalse("MetricControls.kt no debe usar BoxWithConstraints (SubcomposeLayout).", metricsText.contains("BoxWithConstraints"))

    val hardwareScreenText = File(root, "ui/screens/HardwareScreen.kt").readText()
    assertTrue(
      "HardwareScreen solo debe refrescar en ON_RESUME tras un ON_PAUSE real (nunca al cambiar de pestaña).",
      hardwareScreenText.contains("Lifecycle.Event.ON_PAUSE") && hardwareScreenText.contains("if (hasPaused)"),
    )

    val sensorsRepoText = File(root, "data/sensors/SensorsRepository.kt").readText()
    val flowOnIoCount = Regex("""\.flowOn\(Dispatchers\.IO\)""").findAll(sensorsRepoText).count()
    assertTrue(
      "SensorsRepository debe ejecutar observeSensors y observeGps en Dispatchers.IO (encontrados: $flowOnIoCount).",
      flowOnIoCount >= 2,
    )
    assertNotNull(sensorsRepoText)
  }

  @Test
  fun graficosYMedidoresAnimadosDifierenLecturasAlDrawSinRecomposicionPorFotograma() {
    val root = locateMainKotlinDir()
    val chartsText = File(root, "ui/components/ChartsAndWaves.kt").readText()
    val gaugesText = File(root, "ui/components/SensorGauges.kt").readText()
    val spectrumText = File(root, "ui/screens/NetworkSpectrumAndCellCards.kt").readText()

    assertFalse(
      "ChartsAndWaves no debe delegar `by animateFloatAsState` en Composición (provocaría recomposición a 60–120 Hz).",
      chartsText.contains("by animateFloatAsState"),
    )
    assertFalse(
      "SensorGauges no debe delegar `by animateFloatAsState` en Composición (provocaría recomposición a 60–120 Hz).",
      gaugesText.contains("by animateFloatAsState"),
    )
    assertTrue(
      "ChartsAndWaves debe usar drawWithCache y respetar LocalSystemAnimatorsEnabled.",
      chartsText.contains("drawWithCache") && chartsText.contains("LocalSystemAnimatorsEnabled"),
    )
    assertTrue(
      "SensorGauges debe usar drawWithCache y precalcular vectores cardinales fuera del bloque draw.",
      gaugesText.contains("drawWithCache") && gaugesText.contains("CompassCardinalVectors"),
    )
    assertFalse(
      "WifiChannelSpectrumChart no debe asignar listOf(1, 6, 11) dentro del renderizado.",
      spectrumText.contains("listOf(1, 6, 11).forEach"),
    )
    assertTrue(
      "WifiChannelSpectrumChart debe precalcular canales y trazos con drawWithCache.",
      spectrumText.contains("WifiReferenceChannels") && spectrumText.contains("drawWithCache"),
    )
  }

  @Test
  fun listasLargosChipsAdaptativosYReinicioDeScrollCumplenEstandarVisual360dp() {
    val root = locateMainKotlinDir()

    val firewallTabText = File(root, "ui/screens/NetworkFirewallTab.kt").readText()
    assertFalse(
      "NetworkFirewallTab debe virtualizar apps con LazyListScope.items (no .take(40).forEach en un solo item).",
      firewallTabText.contains(".take(40).forEach"),
    )
    assertTrue(
      "NetworkFirewallTab debe declarar items con key y contentType.",
      firewallTabText.contains("contentType = { \"firewall_app_row\" }"),
    )

    val lanTabText = File(root, "ui/screens/NetworkLanTab.kt").readText()
    assertTrue(
      "NetworkLanTab debe virtualizar dispositivos LAN con items + key + contentType.",
      lanTabText.contains("contentType = { \"lan_host_card\" }"),
    )

    val powerDetailsText = File(root, "ui/screens/BatteryPowerMonitorDetailTabs.kt").readText()
    assertTrue(
      "BatteryPowerMonitorDetailTabs debe usar FlowRow para los chips de filtro evitando desborde en 360dp.",
      powerDetailsText.contains("FlowRow(") && powerDetailsText.contains("contentType = { \"wakeup_item_card\" }"),
    )

    val healthTabText = File(root, "ui/screens/HardwareHealthTab.kt").readText()
    val metricControlsText = File(root, "ui/components/MetricControls.kt").readText()
    assertTrue(
      "HardwareHealthTab debe usar AdaptiveActionRow y MetricControls debe apilar en pantallas angostas o fuente grande.",
      healthTabText.contains("AdaptiveActionRow(") &&
        metricControlsText.contains("fun AdaptiveActionRow(") &&
        metricControlsText.contains("screenWidthDp < 360"),
    )

    listOf(
      "ui/screens/HardwareScreen.kt",
      "ui/screens/SensorsScreen.kt",
      "ui/screens/NetworkScreen.kt",
      "ui/screens/BatteryPowerMonitorScreen.kt",
    ).forEach { relativePath ->
      val screenText = File(root, relativePath).readText()
      assertTrue(
        "$relativePath debe mantener rememberLazyListState y reiniciar el scroll al cambiar de sub-pestaña.",
        screenText.contains("rememberLazyListState()") && screenText.contains("listState.scrollToItem(0)"),
      )
    }
  }
}
