package com.nexttools.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import com.nexttools.app.core.share.PendingSharePayload
import com.nexttools.app.domain.model.FlashlightMode
import com.nexttools.app.domain.model.GovernanceStatus
import com.nexttools.app.domain.model.GpsWeatherSnapshot
import com.nexttools.app.domain.model.SensorsSnapshot
import com.nexttools.app.domain.model.SoundMeterSnapshot
import com.nexttools.app.ui.components.AdaptiveScreenContainer
import com.nexttools.app.ui.components.CircularRevealPolicy
import com.nexttools.app.ui.components.GlassSegmentedControl
import com.nexttools.app.ui.components.LiquidGlassBackground
import com.nexttools.app.ui.components.QrHistoryBindings
import com.nexttools.app.ui.components.adaptiveListContentPadding
import com.nexttools.app.ui.components.circularRevealOnKeyChange
import com.nexttools.app.ui.theme.NextToolsSpacing
import com.nexttools.app.ui.theme.NextToolsTheme

private val SensorsSubTabs = listOf("Utilidades", "QR", "Sensores", "GPS")

/**
 * Pestaña 2 (Herramientas — v2.3.0) modularizada en 4 sub-secciones limpias:
 * 0 = Utilidades, 1 = QR/Barras (CameraX + Anti-Phishing), 2 = Sensores, 3 = GPS.
 */
@Composable
fun SensorsScreen(
  sensors: SensorsSnapshot,
  gps: GpsWeatherSnapshot,
  governance: GovernanceStatus,
  onSetFlashlightMode: (FlashlightMode) -> Unit,
  onToggleSpeakerCleaner: () -> Unit,
  onResetVibrationPeak: () -> Unit,
  onRequestLocationPermission: () -> Unit,
  onFetchWeatherClick: () -> Unit,
  onSaveWaypointClick: () -> Unit,
  modifier: Modifier = Modifier,
  soundMeter: SoundMeterSnapshot = SoundMeterSnapshot(),
  soundDbHistory: List<Float> = emptyList(),
  magneticBaselineMicroTesla: Float? = null,
  offlineModeEnabled: Boolean = false,
  requestedSubTab: Int? = null,
  requestedSubTabNonce: Long = 0L,
  onToggleSoundMeter: () -> Unit = {},
  onCalibrateMetalDetector: () -> Unit = {},
  onResetMetalCalibration: () -> Unit = {},
  onRetryGpsSearch: () -> Unit = {},
  onResetSensorsSubsystem: () -> Unit = {},
  onSaveQrScanToHistory: (String, String, String) -> Unit = { _, _, _ -> },
  qrHistoryBindings: QrHistoryBindings = QrHistoryBindings(),
  qrCameraAllowed: Boolean = true,
  pendingSharePayload: PendingSharePayload? = null,
  onConsumeSharePayload: (Long) -> Unit = {},
  onSubTabChanged: (Int) -> Unit = {},
  onHaptic: () -> Unit = {},
  onNotifyMessage: (String) -> Unit = {},
) {
  val context = LocalContext.current
  var subTab by rememberSaveable { mutableIntStateOf(0) }
  val listState = rememberLazyListState()

  LaunchedEffect(requestedSubTabNonce) {
    if (requestedSubTab != null && requestedSubTabNonce > 0L) {
      subTab = requestedSubTab.coerceIn(0, 3)
    }
  }
  LaunchedEffect(subTab) {
    onSubTabChanged(subTab)
    if (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0) {
      listState.scrollToItem(0)
    }
  }

  AdaptiveScreenContainer(modifier = modifier) { isTablet ->
    LazyColumn(
      state = listState,
      modifier =
        Modifier
          .fillMaxSize()
          .circularRevealOnKeyChange(
            revealKey = subTab,
            origin = CircularRevealPolicy.resolveTabOrigin(subTab, SensorsSubTabs.size, yFraction = 0.04f),
          ),
      contentPadding = adaptiveListContentPadding(),
      verticalArrangement = Arrangement.spacedBy(NextToolsSpacing.sectionGap),
    ) {
      item(key = "sensors_subtabs", contentType = "segmented_control") {
        GlassSegmentedControl(
          options = SensorsSubTabs,
          selectedIndex = subTab,
          onSelect = { subTab = it },
        )
      }

      when (subTab) {
        0 ->
          sensorsUtilitiesTabItems(
            isTablet = isTablet,
            governance = governance,
            soundMeter = soundMeter,
            soundDbHistory = soundDbHistory,
            onSetFlashlightMode = onSetFlashlightMode,
            onToggleSpeakerCleaner = onToggleSpeakerCleaner,
            onToggleSoundMeter = onToggleSoundMeter,
            onNotifyMessage = onNotifyMessage,
            pendingSharePayload = pendingSharePayload,
            onConsumeSharePayload = onConsumeSharePayload,
          )
        1 ->
          sensorsQrScannerTabItems(
            offlineModeEnabled = offlineModeEnabled,
            isTablet = isTablet,
            isTabVisible = qrCameraAllowed,
            onSaveScanToHistory = onSaveQrScanToHistory,
            onHaptic = onHaptic,
            onNotify = onNotifyMessage,
            qrHistoryBindings = qrHistoryBindings,
            pendingSharePayload = pendingSharePayload,
            onConsumeSharePayload = onConsumeSharePayload,
          )
        2 ->
          sensorsHardwareTabItems(
            sensors = sensors,
            isTablet = isTablet,
            magneticBaselineMicroTesla = magneticBaselineMicroTesla,
            onCalibrateMetalDetector = onCalibrateMetalDetector,
            onResetMetalCalibration = onResetMetalCalibration,
            onResetVibrationPeak = onResetVibrationPeak,
            onResetSensorsSubsystem = onResetSensorsSubsystem,
          )
        else ->
          sensorsGpsTabItems(
            context = context,
            isTablet = isTablet,
            sensors = sensors,
            gps = gps,
            offlineModeEnabled = offlineModeEnabled,
            onRequestLocationPermission = onRequestLocationPermission,
            onRetryGpsSearch = onRetryGpsSearch,
            onFetchWeatherClick = onFetchWeatherClick,
            onSaveWaypointClick = onSaveWaypointClick,
            onNotifyMessage = onNotifyMessage,
          )
      }
    }
  }
}

@Preview(showBackground = true)
@Composable
private fun SensorsScreenPreview() {
  NextToolsTheme(dynamicColor = false) {
    LiquidGlassBackground {
      SensorsScreen(
        sensors =
          SensorsSnapshot(
            hasCompass = true,
            azimuthDegrees = 18f,
            cardinalDirection = "N",
            isSurfaceLevel = true,
            magneticFieldMicroTesla = 47f,
            lightLux = 250f,
            proximityCm = 5f,
            detectedSensorsCount = 24,
          ),
        gps = GpsWeatherSnapshot(hasLocationPermission = false),
        governance = GovernanceStatus(hasFlashlightHardware = true),
        onSetFlashlightMode = {},
        onToggleSpeakerCleaner = {},
        onResetVibrationPeak = {},
        onRequestLocationPermission = {},
        onFetchWeatherClick = {},
        onSaveWaypointClick = {},
      )
    }
  }
}
