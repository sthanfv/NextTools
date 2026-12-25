package com.nexttools.app

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import com.nexttools.app.data.scanner.DisplayModeCandidate
import com.nexttools.app.data.scanner.SwappyFramePacingController
import com.nexttools.app.ui.components.TactileFeedbackType
import com.nexttools.app.ui.components.resolveNativeHapticConstant
import com.nexttools.app.ui.theme.NextToolsMotion
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Guardia automatizada para Android Frame Pacing (Swappy 120 FPS), respuesta háptica nativa con
 * micro-animaciones táctiles al 100 % y el estándar inmutable de compilación/optimización.
 */
class SwappyTactileAndBuildStandardsTest {

  @Test
  fun swappyFramePacingSelecciona120HzIntervaloCamera2YCadenciaAdaptativa() {
    val modes =
      listOf(
        DisplayModeCandidate(modeId = 1, width = 1080, height = 2400, refreshRateHz = 60f),
        DisplayModeCandidate(modeId = 2, width = 1080, height = 2400, refreshRateHz = 90f),
        DisplayModeCandidate(modeId = 3, width = 1080, height = 2400, refreshRateHz = 120f),
        DisplayModeCandidate(modeId = 4, width = 1440, height = 3200, refreshRateHz = 120f),
        DisplayModeCandidate(modeId = 5, width = 1080, height = 2400, refreshRateHz = 144f),
      )
    val chosen =
      SwappyFramePacingController.selectOptimalHighRefreshMode(
        modes = modes,
        activeWidth = 1080,
        activeHeight = 2400,
        targetMaxHz = SwappyFramePacingController.TARGET_FPS_120,
      )
    assertEquals(3, chosen?.modeId)
    assertEquals(120f, chosen?.refreshRateHz)

    assertEquals(SwappyFramePacingController.SWAP_INTERVAL_120_FPS_NS, SwappyFramePacingController.computeSwapIntervalNs(120f))
    assertEquals(SwappyFramePacingController.SWAP_INTERVAL_90_FPS_NS, SwappyFramePacingController.computeSwapIntervalNs(90f))
    assertEquals(SwappyFramePacingController.SWAP_INTERVAL_60_FPS_NS, SwappyFramePacingController.computeSwapIntervalNs(60f))
    assertEquals(SwappyFramePacingController.SWAP_INTERVAL_60_FPS_NS, SwappyFramePacingController.computeSwapIntervalNs(0f))

    val cameraRanges = listOf(15..30, 30..30, 30..60, 60..60)
    assertEquals(60..60, SwappyFramePacingController.selectOptimalCameraFpsRange(cameraRanges, displayHz = 120f))
    assertEquals(30..60, SwappyFramePacingController.selectOptimalCameraFpsRange(listOf(15..30, 30..60), displayHz = 120f))
    assertNull(SwappyFramePacingController.selectOptimalCameraFpsRange(emptyList(), displayHz = 120f))

    val budget120 = SwappyFramePacingController.SWAP_INTERVAL_120_FPS_NS
    assertEquals(
      SwappyFramePacingController.ANALYSIS_INTERVAL_FAST_MS,
      SwappyFramePacingController.computeAdaptiveAnalysisIntervalMs(8_400_000L, budget120, consecutiveJankFrames = 0),
    )
    assertEquals(
      SwappyFramePacingController.ANALYSIS_INTERVAL_BALANCED_MS,
      SwappyFramePacingController.computeAdaptiveAnalysisIntervalMs(12_500_000L, budget120, consecutiveJankFrames = 1),
    )
    assertEquals(
      SwappyFramePacingController.ANALYSIS_INTERVAL_PROTECTIVE_MS,
      SwappyFramePacingController.computeAdaptiveAnalysisIntervalMs(19_000_000L, budget120, consecutiveJankFrames = 3),
    )

    assertTrue(SwappyFramePacingController.TRACE_SWAPPY_CAMERA_PACING.length <= 127)
    assertTrue(SwappyFramePacingController.TRACE_QR_YUV_DECODE.length <= 127)
  }

  @Test
  fun hapticosNativosYMicroAnimacionesTactilesCubrenTodaLaInterfaz() {
    assertEquals(
      HapticFeedbackConstants.CONFIRM,
      resolveNativeHapticConstant(TactileFeedbackType.CONFIRM, Build.VERSION_CODES.UPSIDE_DOWN_CAKE),
    )
    assertEquals(
      HapticFeedbackConstants.TOGGLE_ON,
      resolveNativeHapticConstant(TactileFeedbackType.TOGGLE_ON, Build.VERSION_CODES.UPSIDE_DOWN_CAKE),
    )
    assertEquals(
      HapticFeedbackConstants.TOGGLE_OFF,
      resolveNativeHapticConstant(TactileFeedbackType.TOGGLE_OFF, Build.VERSION_CODES.UPSIDE_DOWN_CAKE),
    )
    assertEquals(
      HapticFeedbackConstants.SEGMENT_TICK,
      resolveNativeHapticConstant(TactileFeedbackType.SEGMENT, Build.VERSION_CODES.UPSIDE_DOWN_CAKE),
    )
    assertEquals(
      HapticFeedbackConstants.REJECT,
      resolveNativeHapticConstant(TactileFeedbackType.REJECT, Build.VERSION_CODES.UPSIDE_DOWN_CAKE),
    )

    assertEquals(
      HapticFeedbackConstants.CONTEXT_CLICK,
      resolveNativeHapticConstant(TactileFeedbackType.CONFIRM, Build.VERSION_CODES.O),
    )
    assertEquals(
      HapticFeedbackConstants.CONTEXT_CLICK,
      resolveNativeHapticConstant(TactileFeedbackType.TOGGLE_ON, Build.VERSION_CODES.O),
    )
    assertEquals(
      HapticFeedbackConstants.CLOCK_TICK,
      resolveNativeHapticConstant(TactileFeedbackType.SEGMENT, Build.VERSION_CODES.O),
    )
    assertEquals(
      HapticFeedbackConstants.LONG_PRESS,
      resolveNativeHapticConstant(TactileFeedbackType.REJECT, Build.VERSION_CODES.O),
    )

    val scales =
      listOf(
        NextToolsMotion.TACTILE_PRESSED_SCALE_BUTTON,
        NextToolsMotion.TACTILE_PRESSED_SCALE_CHIP,
        NextToolsMotion.TACTILE_PRESSED_SCALE_ICON,
        NextToolsMotion.TACTILE_PRESSED_SCALE_TEXT,
      )
    scales.forEach { scale ->
      assertTrue("Escala táctil fuera de rango ergonómico (0.85..0.99): $scale", scale in 0.85f..0.99f)
    }
    assertNotNull(NextToolsMotion.tactilePressScaleSpec(animatorsEnabled = false))
    assertNotNull(NextToolsMotion.themeToggleRotationSpec(animatorsEnabled = false))
    assertNotNull(NextToolsMotion.themeIconTransitionSpec(animatorsEnabled = false))

    val uiDir =
      listOf(File("src/main/kotlin/com/nexttools/app/ui"), File("app/src/main/kotlin/com/nexttools/app/ui"))
        .firstOrNull { it.exists() && it.isDirectory }
    assertNotNull("No se encontró el directorio ui/ para auditar cobertura táctil.", uiDir)

    val rawMaterialImports =
      listOf(
        "import androidx.compose.material3.Button\n",
        "import androidx.compose.material3.FilledTonalButton\n",
        "import androidx.compose.material3.OutlinedButton\n",
        "import androidx.compose.material3.TextButton\n",
        "import androidx.compose.material3.IconButton\n",
        "import androidx.compose.material3.FilterChip\n",
        "import androidx.compose.material3.Switch\n",
      )
    val nonTactileViolations = mutableListOf<String>()
    uiDir!!.walkTopDown()
      .filter { it.isFile && it.extension == "kt" && it.name != "TactileInteractions.kt" }
      .forEach { file ->
        val normalized = file.readText().replace("\r\n", "\n")
        rawMaterialImports.forEach { forbidden ->
          if (normalized.contains(forbidden)) {
            nonTactileViolations.add("${file.name}: ${forbidden.trim()}")
          }
        }
      }
    assertTrue(
      "Se detectaron controles Material 3 sin envoltura táctil fuera de TactileInteractions.kt:\n${nonTactileViolations.joinToString("\n")}",
      nonTactileViolations.isEmpty(),
    )
  }

  @Test
  fun estandarInmutableDeCompilacionYOptimizacionesEstaDocumentado() {
    val rootCandidates = listOf(File(".."), File("."))
    val buildStdFile =
      rootCandidates.map { File(it, "BUILD_AND_OPTIMIZATION_STANDARDS.md") }.firstOrNull { it.exists() && it.isFile }
    val codingStdFile =
      rootCandidates.map { File(it, "CODING_STANDARDS.md") }.firstOrNull { it.exists() && it.isFile }
    val readmeFile =
      rootCandidates.map { File(it, "README.md") }.firstOrNull { it.exists() && it.isFile }

    assertNotNull("Debe existir BUILD_AND_OPTIMIZATION_STANDARDS.md en la raíz del repositorio.", buildStdFile)
    assertNotNull("Debe existir CODING_STANDARDS.md en la raíz del repositorio.", codingStdFile)
    assertNotNull("Debe existir README.md en la raíz del repositorio.", readmeFile)

    val buildStd = buildStdFile!!.readText()
    assertTrue(buildStd.contains("libnexttools_swappy.so"))
    assertTrue(buildStd.contains("requireSwappyNative"))
    assertTrue(buildStd.contains("verifyPerformanceAndQuality"))
    assertTrue(buildStd.contains("verifyBaselineProfilePackaging"))
    assertTrue(buildStd.contains("keystore.properties"))
    assertTrue(codingStdFile!!.readText().contains("BUILD_AND_OPTIMIZATION_STANDARDS.md"))
    assertTrue(readmeFile!!.readText().contains("BUILD_AND_OPTIMIZATION_STANDARDS.md"))
  }

  @Test
  fun fisicaAsimetricaExpressiveYComponentesInteractivosMantienenFluidezTactil() {
    val pressSpec = NextToolsMotion.tactileScaleSpec(isPressed = true, animatorsEnabled = true) as SpringSpec<Float>
    val releaseSpec = NextToolsMotion.tactileScaleSpec(isPressed = false, animatorsEnabled = true) as SpringSpec<Float>
    assertTrue("Al presionar debe comprimir firme sin rebote excesivo.", pressSpec.dampingRatio >= 0.85f)
    assertTrue("Al soltar debe ofrecer rebote elástico Material 3 Expressive.", releaseSpec.dampingRatio in 0.55f..0.72f)
    assertTrue("La compresión inicial debe responder más rápido que el rebote.", pressSpec.stiffness > releaseSpec.stiffness)

    val reducedPress = NextToolsMotion.tactileScaleSpec(isPressed = true, animatorsEnabled = false) as TweenSpec<Float>
    val reducedFast = NextToolsMotion.expressiveFastSpatialSpec(animatorsEnabled = false) as TweenSpec<Float>
    val reducedColor = NextToolsMotion.expressiveEffectsColorSpec(animatorsEnabled = false) as TweenSpec<*>
    assertEquals(0, reducedPress.durationMillis)
    assertEquals(0, reducedFast.durationMillis)
    assertEquals(0, reducedColor.durationMillis)

    assertEquals(
      NextToolsMotion.TACTILE_PRESSED_SCALE_ICON,
      NextToolsMotion.resolveNavIconTargetScale(isPressed = true, isSelected = true),
      0.001f,
    )
    assertEquals(
      NextToolsMotion.TACTILE_SELECTED_SCALE_NAV_ICON,
      NextToolsMotion.resolveNavIconTargetScale(isPressed = false, isSelected = true),
      0.001f,
    )
    assertEquals(
      1.0f,
      NextToolsMotion.resolveNavIconTargetScale(isPressed = false, isSelected = false),
      0.001f,
    )
    assertEquals(1.0f, com.nexttools.app.ui.theme.NavBarMotion.resolveIconAlpha(isPressed = false, isSelected = true), 0.001f)
    assertEquals(
      com.nexttools.app.ui.theme.NavBarMotion.UNSELECTED_ICON_ALPHA,
      com.nexttools.app.ui.theme.NavBarMotion.resolveIconAlpha(isPressed = false, isSelected = false),
      0.001f,
    )
    assertEquals(
      com.nexttools.app.ui.theme.NavBarMotion.SELECTED_LABEL_SCALE,
      com.nexttools.app.ui.theme.NavBarMotion.resolveLabelScale(isPressed = false, isSelected = true),
      0.001f,
    )
    assertEquals(
      com.nexttools.app.ui.theme.NavBarMotion.UNSELECTED_LABEL_SCALE,
      com.nexttools.app.ui.theme.NavBarMotion.resolveLabelScale(isPressed = false, isSelected = false),
      0.001f,
    )
    assertEquals(1.0f, com.nexttools.app.ui.theme.NavBarMotion.resolveLabelAlpha(isPressed = false, isSelected = true), 0.001f)
    assertEquals(
      com.nexttools.app.ui.theme.NavBarMotion.UNSELECTED_LABEL_ALPHA,
      com.nexttools.app.ui.theme.NavBarMotion.resolveLabelAlpha(isPressed = false, isSelected = false),
      0.001f,
    )
    val reducedNavAlpha = com.nexttools.app.ui.theme.NavBarMotion.alphaSpec(animatorsEnabled = false) as TweenSpec<Float>
    val reducedNavLabelScale = com.nexttools.app.ui.theme.NavBarMotion.labelScaleSpec(animatorsEnabled = false) as TweenSpec<Float>
    assertEquals(0, reducedNavAlpha.durationMillis)
    assertEquals(0, reducedNavLabelScale.durationMillis)
    assertTrue(com.nexttools.app.ui.theme.NavBarMotion.labelScaleSpec(animatorsEnabled = true) is SpringSpec<Float>)

    val uiDir =
      listOf(File("src/main/kotlin/com/nexttools/app/ui"), File("app/src/main/kotlin/com/nexttools/app/ui"))
        .firstOrNull { it.exists() && it.isDirectory }!!

    val tactileCode = File(uiDir, "components/TactileInteractions.kt").readText()
    assertTrue(
      "tactilePressScale debe usar física asimétrica tactileScaleSpec",
      tactileCode.contains("tactileScaleSpec("),
    )
    assertTrue(
      "TactileSwitch debe ofrecer thumbContent expresivo con Check",
      tactileCode.contains("thumbContent =") && tactileCode.contains("NextToolsIcons.Check"),
    )

    val metricsCode = File(uiDir, "components/MetricControls.kt").readText()
    assertTrue(
      "GlassSegmentedControl debe deslizar su píldora en fase Draw con resorte Expressive",
      metricsCode.contains(".drawBehind") && metricsCode.contains("expressiveFastSpatialSpec("),
    )
    assertTrue(
      "MetricControls debe incluir onda táctil ripple en controles interactivos",
      metricsCode.contains("indication = ripple("),
    )

    val collapsibleCode = File(uiDir, "components/CollapsibleCards.kt").readText()
    assertTrue(
      "CollapsibleCards debe usar ripple y háptica diferenciada",
      collapsibleCode.contains("indication = ripple(") &&
        collapsibleCode.contains("TactileFeedbackType.TOGGLE_ON"),
    )

    val glassCode = File(uiDir, "components/GlassPrimitives.kt").readText()
    assertTrue(
      "BentoGlassTile debe usar ripple táctil y desplazamiento de chevron en fase Draw",
      glassCode.contains("indication = ripple(") && glassCode.contains("chevronShiftState.value"),
    )

    val settingsCode = File(uiDir, "screens/HardwareHealthSettingsCard.kt").readText()
    assertTrue(
      "El selector simétrico de tema debe usar ripple y color Expressive",
      settingsCode.contains("indication = ripple(") &&
        settingsCode.contains("expressiveEffectsColorSpec("),
    )
  }
}
