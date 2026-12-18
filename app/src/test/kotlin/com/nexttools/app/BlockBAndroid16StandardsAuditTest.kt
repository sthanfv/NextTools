package com.nexttools.app

import com.nexttools.app.core.notification.Android16ProgressNotificationBuilder
import com.nexttools.app.data.hardware.Android16PerformanceTelemetry
import com.nexttools.app.ui.navigation.AdaptiveLayoutPolicy
import com.nexttools.app.ui.navigation.NextToolsWindowWidthClass
import com.nexttools.app.ui.navigation.PredictiveBackTransform
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pruebas unitarias JVM rigurosas para el Bloque B (Estándares Android 16 / API 36):
 * Diseño adaptativo con NavigationRail y 2 columnas (≥ 600 dp), PredictiveBackHandler,
 * ADPF CPU/GPU Headroom + ARR y Notificaciones centradas en progreso (ProgressStyle).
 */
class BlockBAndroid16StandardsAuditTest {

  @Test
  fun adaptiveLayoutPolicyClassifiesCompactMediumAndExpandedBreakpoints() {
    val phone = AdaptiveLayoutPolicy.resolve(screenWidthDp = 411)
    assertEquals(NextToolsWindowWidthClass.COMPACT, phone.widthClass)
    assertFalse(phone.useNavigationRail)
    assertFalse(phone.useTwoColumns)
    assertEquals(920, phone.maxContentWidthDp)

    val foldableOrMedium = AdaptiveLayoutPolicy.resolve(screenWidthDp = 600)
    assertEquals(NextToolsWindowWidthClass.MEDIUM, foldableOrMedium.widthClass)
    assertTrue(foldableOrMedium.useNavigationRail)
    assertTrue(foldableOrMedium.useTwoColumns)
    assertEquals(920, foldableOrMedium.maxContentWidthDp)

    val tabletExpanded = AdaptiveLayoutPolicy.resolve(screenWidthDp = 960)
    assertEquals(NextToolsWindowWidthClass.EXPANDED, tabletExpanded.widthClass)
    assertTrue(tabletExpanded.useNavigationRail)
    assertTrue(tabletExpanded.useTwoColumns)
    assertEquals(1120, tabletExpanded.maxContentWidthDp)
  }

  @Test
  fun predictiveBackTransformRespectsEdgeDirectionProgressBoundsAndAccessibility() {
    val noAnim =
      PredictiveBackTransform.compute(
        progress = 0.7f,
        swipeEdge = PredictiveBackTransform.EDGE_LEFT,
        animatorsEnabled = false,
      )
    assertEquals(1f, noAnim.scale, 0.0001f)
    assertEquals(0f, noAnim.translationXFraction, 0.0001f)
    assertEquals(1f, noAnim.alpha, 0.0001f)

    val leftSwipe =
      PredictiveBackTransform.compute(
        progress = 0.5f,
        swipeEdge = PredictiveBackTransform.EDGE_LEFT,
        animatorsEnabled = true,
      )
    assertTrue(leftSwipe.scale < 1f && leftSwipe.scale > 0.9f)
    assertTrue(leftSwipe.translationXFraction > 0f)
    assertTrue(leftSwipe.alpha in 0.85f..1f)

    val rightSwipe =
      PredictiveBackTransform.compute(
        progress = 1.5f,
        swipeEdge = PredictiveBackTransform.EDGE_RIGHT,
        animatorsEnabled = true,
      )
    assertEquals(0.92f, rightSwipe.scale, 0.001f)
    assertTrue(rightSwipe.translationXFraction < 0f)
    assertEquals(0.88f, rightSwipe.alpha, 0.001f)
  }

  @Test
  fun adpfPerformanceTelemetryNormalizesHeadroomArrRatesAndVerdicts() {
    assertNull(Android16PerformanceTelemetry.normalizeHeadroomPercent(null))
    assertNull(Android16PerformanceTelemetry.normalizeHeadroomPercent(Float.NaN))
    assertNull(Android16PerformanceTelemetry.normalizeHeadroomPercent(-5f))
    assertEquals(78, Android16PerformanceTelemetry.normalizeHeadroomPercent(77.6f))
    assertEquals(100, Android16PerformanceTelemetry.normalizeHeadroomPercent(145f))

    assertNull(Android16PerformanceTelemetry.normalizeSuggestedHz(Float.NaN))
    assertNull(Android16PerformanceTelemetry.normalizeSuggestedHz(10f))
    assertNull(Android16PerformanceTelemetry.normalizeSuggestedHz(360f))
    assertEquals(120f, Android16PerformanceTelemetry.normalizeSuggestedHz(120f) ?: 0f, 0.01f)

    val high = Android16PerformanceTelemetry.classifyAdpfVerdict(82, 74, arrSupported = true)
    assertTrue(high.contains("120 FPS"))
    assertTrue(high.contains("ARR"))

    val low = Android16PerformanceTelemetry.classifyAdpfVerdict(20, 60, arrSupported = false)
    assertTrue(low.contains("Carga elevada"))

    val fallbackArr = Android16PerformanceTelemetry.classifyAdpfVerdict(null, null, arrSupported = true)
    assertTrue(fallbackArr.contains("ARR"))
  }

  @Test
  fun android16ProgressNotificationPlanComputesSegmentedStagesAndBounds() {
    val indeterminate = Android16ProgressNotificationBuilder.buildPlan(progressCurrent = 0, progressMax = 0)
    assertTrue(indeterminate.indeterminate)
    assertEquals(100, indeterminate.segmentLengths.sum())
    assertEquals(indeterminate.segmentLengths.size, indeterminate.segmentColors.size)

    val half = Android16ProgressNotificationBuilder.buildPlan(progressCurrent = 25, progressMax = 50)
    assertFalse(half.indeterminate)
    assertEquals(50, half.normalizedProgress)

    val clamped = Android16ProgressNotificationBuilder.buildPlan(progressCurrent = 999, progressMax = 100)
    assertEquals(100, clamped.normalizedProgress)
  }

  @Test
  fun manifestNavigationSwappyAndNotificationsWireAndroid16StandardsProperly() {
    val root = locateProjectRoot()
    val manifest = File(root, "app/src/main/AndroidManifest.xml").readText()
    assertTrue(
      "AndroidManifest debe habilitar gesto Atrás Predictivo",
      manifest.contains("android:enableOnBackInvokedCallback=\"true\""),
    )

    val navigationCode = File(root, "app/src/main/kotlin/com/nexttools/app/Navigation.kt").readText()
    assertTrue(navigationCode.contains("PredictiveBackHandler"))
    assertTrue(navigationCode.contains("NextToolsNavigationRail"))
    assertTrue(
      "PredictiveBackTransform debe calcularse en fase Draw sin delegar progreso en composición",
      navigationCode.contains("predictiveBackProgressState.floatValue") &&
        !navigationCode.contains("var predictiveBackProgress by"),
    )
    assertFalse(
      "No debe conservar BackHandler legado cuando ya usa PredictiveBackHandler",
      navigationCode.contains("import androidx.activity.compose.BackHandler"),
    )

    val railCode =
      File(root, "app/src/main/kotlin/com/nexttools/app/ui/navigation/AdaptiveNavigationLayout.kt").readText()
    assertTrue(railCode.contains("WindowInsetsSides.Start"))
    assertTrue(railCode.contains("verticalScroll(rememberScrollState())"))

    val swappyCode =
      File(root, "app/src/main/kotlin/com/nexttools/app/data/scanner/SwappyFramePacingController.kt").readText()
    val arrIndex = swappyCode.indexOf("resolveArrPreferredHighHz")
    val modeLockIndex = swappyCode.indexOf("preferredDisplayModeId = optimalMode.modeId")
    assertTrue(
      "SwappyFramePacingController debe priorizar ARR antes de forzar preferredDisplayModeId",
      arrIndex in 1 until modeLockIndex,
    )

    val adpfCode =
      File(root, "app/src/main/kotlin/com/nexttools/app/data/hardware/Android16PerformanceTelemetry.kt").readText()
    assertTrue(adpfCode.contains("getCpuHeadroom"))
    assertTrue(adpfCode.contains("getGpuHeadroom"))
    assertTrue(adpfCode.contains("hasArrSupport"))
    assertTrue(adpfCode.contains("getSuggestedFrameRate"))
    assertTrue(adpfCode.contains("REQUESTED_FRAME_RATE_CATEGORY_HIGH"))

    val progressCode =
      File(root, "app/src/main/kotlin/com/nexttools/app/core/notification/Android16ProgressNotificationBuilder.kt").readText()
    assertTrue(progressCode.contains("Notification.ProgressStyle"))
    assertTrue(progressCode.contains("addProgressSegment"))
  }

  private fun locateProjectRoot(): File {
    var dir = File(System.getProperty("user.dir") ?: ".").absoluteFile
    repeat(4) {
      if (File(dir, "app/src/main/kotlin").exists()) return dir
      dir = dir.parentFile ?: return dir
    }
    return File(".").absoluteFile
  }
}
