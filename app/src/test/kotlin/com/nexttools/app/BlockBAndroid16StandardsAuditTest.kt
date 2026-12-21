package com.nexttools.app

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import com.nexttools.app.core.notification.Android16ProgressNotificationBuilder
import com.nexttools.app.core.notification.NotificationGroupCategory
import com.nexttools.app.core.notification.NotificationGroupCoordinator
import com.nexttools.app.data.hardware.Android16PerformanceTelemetry
import com.nexttools.app.domain.model.ThemePreference
import com.nexttools.app.ui.navigation.AdaptiveLayoutPolicy
import com.nexttools.app.ui.navigation.NextToolsWindowHeightClass
import com.nexttools.app.ui.navigation.NextToolsWindowWidthClass
import com.nexttools.app.ui.navigation.PredictiveBackTransform
import com.nexttools.app.ui.theme.AmoledSurfaceColors
import com.nexttools.app.ui.theme.DarkSurfaceColors
import com.nexttools.app.ui.theme.LightSurfaceColors
import com.nexttools.app.ui.theme.ThemeStateHolder
import com.nexttools.app.ui.theme.calculateContrastRatio
import com.nexttools.app.ui.theme.resolveDarkColorSchemeForAmoled
import com.nexttools.app.ui.theme.resolveEffectiveSurfaces
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pruebas unitarias JVM rigurosas para el Bloque B (Estándares Android 16 / API 36):
 * Diseño adaptativo con NavigationRail, ventanas redimensionables Modo Escritorio, PredictiveBackHandler,
 * ADPF CPU/GPU Headroom + ARR, Modo Negro Puro AMOLED, Agrupación Inteligente de Notificaciones
 * y Píldoras en Vivo (Live Updates / ProgressStyle).
 */
class BlockBAndroid16StandardsAuditTest {

  @Test
  fun adaptiveLayoutPolicyClassifiesCompactMediumExpandedAndDesktopWindows() {
    val phone = AdaptiveLayoutPolicy.resolve(screenWidthDp = 411)
    assertEquals(NextToolsWindowWidthClass.COMPACT, phone.widthClass)
    assertFalse(phone.useNavigationRail)
    assertFalse(phone.useTwoColumns)
    assertEquals(920, phone.maxContentWidthDp)
    assertFalse(phone.isDesktopLikeWindow)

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
    assertTrue(tabletExpanded.isDesktopLikeWindow)

    val desktopWide = AdaptiveLayoutPolicy.resolve(screenWidthDp = 1280, screenHeightDp = 820)
    assertEquals(NextToolsWindowWidthClass.EXPANDED, desktopWide.widthClass)
    assertEquals(NextToolsWindowHeightClass.MEDIUM, desktopWide.heightClass)
    assertEquals(1240, desktopWide.maxContentWidthDp)
    assertFalse(desktopWide.isCompactHeight)
    assertTrue(desktopWide.isDesktopLikeWindow)

    val shortDesktopWindow = AdaptiveLayoutPolicy.resolve(screenWidthDp = 880, screenHeightDp = 420)
    assertEquals(NextToolsWindowHeightClass.COMPACT, shortDesktopWindow.heightClass)
    assertTrue(shortDesktopWindow.isCompactHeight)
    assertFalse(shortDesktopWindow.isDesktopLikeWindow)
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
  fun android16ProgressAndLiveUpdatePlanComputesSegmentsShortCriticalTextAndFallback() {
    val indeterminate =
      Android16ProgressNotificationBuilder.buildPlan(
        progressCurrent = 0,
        progressMax = 0,
        subText = "Equipos en tu Wi-Fi",
        canPostPromotedLiveUpdates = true,
      )
    assertTrue(indeterminate.indeterminate)
    assertEquals(100, indeterminate.segmentLengths.sum())
    assertEquals(indeterminate.segmentLengths.size, indeterminate.segmentColors.size)
    assertEquals("Red LAN", indeterminate.shortCriticalText)
    assertTrue(indeterminate.shortCriticalText.length <= 7)
    assertTrue(indeterminate.requestPromotedLiveUpdate)

    val half =
      Android16ProgressNotificationBuilder.buildPlan(
        progressCurrent = 25,
        progressMax = 50,
        subText = "Seguridad de apps",
        canPostPromotedLiveUpdates = false,
      )
    assertFalse(half.indeterminate)
    assertEquals(50, half.normalizedProgress)
    assertEquals("50%", half.shortCriticalText)
    assertFalse(half.requestPromotedLiveUpdate)

    val clamped = Android16ProgressNotificationBuilder.buildPlan(progressCurrent = 999, progressMax = 100)
    assertEquals(100, clamped.normalizedProgress)
    assertEquals("100%", clamped.shortCriticalText)
    assertEquals("Escudo", Android16ProgressNotificationBuilder.buildShortCriticalText(0, 0, "Seguridad de apps"))
    assertEquals("Espacio", Android16ProgressNotificationBuilder.buildShortCriticalText(0, 0, "Espacio libre"))
  }

  @Test
  fun amoledBlackModePreservesPureBlackCanvasAndVibrantDynamicAccents() {
    val dynamicDark = darkColorScheme(primary = Color(0xFF00E5FF), secondary = Color(0xFF69F0AE))
    val amoledScheme = resolveDarkColorSchemeForAmoled(dynamicDark, isDarkTheme = true, amoledBlackEnabled = true)
    assertEquals(Color.Black, amoledScheme.background)
    assertEquals(Color.Black, amoledScheme.surfaceContainerLowest)
    assertEquals(dynamicDark.primary, amoledScheme.primary)
    assertEquals(dynamicDark.secondary, amoledScheme.secondary)

    // En modo claro nunca altera el esquema
    val light = lightColorScheme()
    assertEquals(light, resolveDarkColorSchemeForAmoled(light, isDarkTheme = false, amoledBlackEnabled = true))

    val effectiveAmoled =
      resolveEffectiveSurfaces(
        base = AmoledSurfaceColors,
        colorScheme = amoledScheme,
        dynamicColorEnabled = true,
        isDarkTheme = true,
        amoledBlackEnabled = true,
      )
    assertEquals(Color.Black, effectiveAmoled.canvasBase)

    var persistedAmoled: Boolean? = null
    val holder =
      ThemeStateHolder(
        initialPreference = ThemePreference.OSCURO,
        initialDynamicColorEnabled = true,
        initialAmoledBlackEnabled = false,
        onPersistAmoledChange = { persistedAmoled = it },
      )
    assertEquals(DarkSurfaceColors, holder.uiState.surfaces)
    assertTrue(holder.setAmoledBlackEnabled(true))
    assertEquals(AmoledSurfaceColors, holder.uiState.surfaces)
    assertEquals(true, persistedAmoled)
    assertFalse(holder.setAmoledBlackEnabled(true))

    holder.selectThemePreference(ThemePreference.CLARO)
    assertEquals(LightSurfaceColors, holder.uiState.surfaces)
  }

  @Test
  fun amoledContrastGuardEnforcesWcagAgainstHostileOemPalettesAndTranslucentRegressions() {
    // Simula una paleta OEM Material You hostil (contenedores claros con texto oscuro o grises apagados)
    val hostileOemDark =
      darkColorScheme(
        primary = Color(0xFF005B66),
        onPrimary = Color(0xFF004048),
        primaryContainer = Color(0xFF4FD8EB),
        onPrimaryContainer = Color(0xFF00363D),
        secondary = Color(0xFF1E4D40),
        onSecondary = Color(0xFF102A22),
        secondaryContainer = Color(0xFF050507),
        onSecondaryContainer = Color(0xFF1A1F24),
        tertiary = Color(0xFF3E3A7A),
        onTertiary = Color(0xFF201E44),
        tertiaryContainer = Color(0xFF9FA8DA),
        onTertiaryContainer = Color(0xFF1A237E),
        error = Color(0xFF7F1D1D),
        onError = Color(0xFF450A0A),
        errorContainer = Color(0xFFFCA5A5),
        onErrorContainer = Color(0xFF450A0A),
        onBackground = Color(0xFF555555),
        onSurface = Color(0xFF666666),
        onSurfaceVariant = Color(0xFF3A3F47),
        outline = Color(0xFF181A20),
      )

    val guarded = resolveDarkColorSchemeForAmoled(hostileOemDark, isDarkTheme = true, amoledBlackEnabled = true)
    assertEquals(Color.Black, guarded.background)
    assertTrue(calculateContrastRatio(guarded.onBackground, guarded.background) >= 12.0f)
    assertTrue(calculateContrastRatio(guarded.onSurface, guarded.surface) >= 12.0f)
    assertTrue(calculateContrastRatio(guarded.onSurfaceVariant, guarded.surface) >= 7.0f)
    assertTrue(calculateContrastRatio(guarded.primary, guarded.surface) >= 5.5f)
    assertTrue(calculateContrastRatio(guarded.onPrimary, guarded.primary) >= 4.5f)
    assertTrue(calculateContrastRatio(guarded.secondary, guarded.surface) >= 5.5f)
    assertTrue(calculateContrastRatio(guarded.tertiary, guarded.surface) >= 5.5f)
    assertTrue(calculateContrastRatio(guarded.error, guarded.surface) >= 5.5f)
    assertTrue(calculateContrastRatio(guarded.onPrimaryContainer, guarded.primaryContainer) >= 7.0f)
    assertTrue(calculateContrastRatio(guarded.onSecondaryContainer, guarded.secondaryContainer) >= 7.0f)
    assertTrue(calculateContrastRatio(guarded.onTertiaryContainer, guarded.tertiaryContainer) >= 7.0f)
    assertTrue(calculateContrastRatio(guarded.onErrorContainer, guarded.errorContainer) >= 7.0f)
    assertTrue(calculateContrastRatio(guarded.outline, guarded.surface) >= 3.2f)

    // Ninguna tarjeta crítica debe volver a combinar *Container.copy(alpha) con on*Container
    val root = locateProjectRoot()
    val guardedFiles =
      listOf(
        "app/src/main/kotlin/com/nexttools/app/ui/components/QuickDeviceCheckCard.kt",
        "app/src/main/kotlin/com/nexttools/app/ui/components/RestrictedPermissionGuideCard.kt",
        "app/src/main/kotlin/com/nexttools/app/ui/components/QrScannerResultCards.kt",
        "app/src/main/kotlin/com/nexttools/app/ui/components/WhatsNewTabsContent.kt",
        "app/src/main/kotlin/com/nexttools/app/ui/components/ResilientStateCard.kt",
      )
    val translucentContainerRegex = Regex("(primary|secondary|tertiary|error)Container\\.copy\\(alpha")
    guardedFiles.forEach { relPath ->
      val content = File(root, relPath).readText()
      assertFalse(
        "$relPath no debe atenuar *Container con alpha sobre fondo AMOLED",
        translucentContainerRegex.containsMatchIn(content),
      )
    }
  }

  @Test
  fun notificationGroupCoordinatorBuildsInboxSummariesAndCleansOrphans() {
    val singleAlert =
      NotificationGroupCoordinator.evaluateSummaryPlan(
        category = NotificationGroupCategory.ALERTS,
        activeChildTitles = listOf("Temperatura alta"),
      )
    assertFalse(singleAlert.shouldPost)
    assertTrue(singleAlert.shouldCancelSummary)
    assertEquals(NotificationGroupCoordinator.GROUP_KEY_ALERTS, singleAlert.groupKey)

    val multipleAlerts =
      NotificationGroupCoordinator.evaluateSummaryPlan(
        category = NotificationGroupCategory.ALERTS,
        activeChildTitles = listOf("Temperatura alta", "Cargador lento", "Red pública abierta"),
      )
    assertTrue(multipleAlerts.shouldPost)
    assertFalse(multipleAlerts.shouldCancelSummary)
    assertEquals("Alertas de NextTools", multipleAlerts.title)
    assertEquals(3, multipleAlerts.inboxLines.size)

    val manyResults =
      NotificationGroupCoordinator.evaluateSummaryPlan(
        category = NotificationGroupCategory.RESULTS,
        activeChildTitles = listOf("1", "2", "3", "4", "5", "6", "7"),
      )
    assertTrue(manyResults.shouldPost)
    assertEquals(5, manyResults.inboxLines.size)
    assertEquals(NotificationGroupCoordinator.GROUP_KEY_RESULTS, manyResults.groupKey)
  }

  @Test
  fun manifestNavigationSwappyAndNotificationsWireAndroid16StandardsProperly() {
    val root = locateProjectRoot()
    val manifest = File(root, "app/src/main/AndroidManifest.xml").readText()
    assertTrue(
      "AndroidManifest debe habilitar gesto Atrás Predictivo",
      manifest.contains("android:enableOnBackInvokedCallback=\"true\""),
    )
    assertTrue(
      "AndroidManifest debe declarar permiso Android 16 POST_PROMOTED_NOTIFICATIONS",
      manifest.contains("android.permission.POST_PROMOTED_NOTIFICATIONS"),
    )
    assertTrue(
      "MainActivity debe habilitar ventanas redimensionables para Modo Escritorio",
      manifest.contains("android:resizeableActivity=\"true\"") &&
        manifest.contains("screenSize|smallestScreenSize|screenLayout|orientation"),
    )

    val mainActivityCode = File(root, "app/src/main/kotlin/com/nexttools/app/MainActivity.kt").readText()
    assertTrue(mainActivityCode.contains("override fun onConfigurationChanged("))
    assertTrue(mainActivityCode.contains("initialAmoledBlackEnabled"))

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
    assertTrue(progressCode.contains("canPostPromotedNotifications()"))
    assertTrue(progressCode.contains("EXTRA_REQUEST_PROMOTED_ONGOING"))
    assertTrue(progressCode.contains("android.requestPromotedOngoing"))
    assertTrue(progressCode.contains("setShortCriticalText("))

    val notifHelperCode =
      File(root, "app/src/main/kotlin/com/nexttools/app/core/notification/SystemNotificationHelper.kt").readText()
    assertTrue(notifHelperCode.contains("NotificationGroupCoordinator.GROUP_KEY_ALERTS"))
    assertTrue(notifHelperCode.contains("NotificationGroupCoordinator.syncAllGroupSummaries("))
    assertTrue(notifHelperCode.contains("GROUP_ALERT_CHILDREN"))

    val proactiveCode =
      File(root, "app/src/main/kotlin/com/nexttools/app/core/notification/ProactiveNotificationPublisher.kt").readText()
    assertTrue(proactiveCode.contains("NotificationGroupCoordinator.syncGroupSummary("))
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
