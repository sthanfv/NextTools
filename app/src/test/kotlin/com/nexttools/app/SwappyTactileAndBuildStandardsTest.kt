package com.nexttools.app

import android.os.Build
import android.view.HapticFeedbackConstants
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
}
