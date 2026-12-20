package com.nexttools.app.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.IntState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.nexttools.app.ui.components.NextToolsFloatingSnackbarHost
import com.nexttools.app.ui.viewmodel.HardwareMaintenanceViewModel
import com.nexttools.app.ui.viewmodel.PrivilegeAndPowerViewModel

/**
 * Contenedor del Monitor de Energía con transformación de Atrás Predictivo en fase Draw (`graphicsLayer`)
 * y host de notificaciones flotantes. Extraído de `MainNavigation` para mantener `Navigation.kt` holgado.
 */
@Composable
internal fun BoxScope.BatteryPowerMonitorOverlay(
  hardwareVm: HardwareMaintenanceViewModel,
  privilegeVm: PrivilegeAndPowerViewModel,
  snackbarHostState: SnackbarHostState,
  predictiveBackProgressState: FloatState,
  predictiveBackEdgeState: IntState,
  animatorsEnabled: Boolean,
  onNavigateBack: () -> Unit,
  notify: (String) -> Unit,
) {
  Box(
    modifier =
      Modifier
        .fillMaxSize()
        .graphicsLayer {
          val backTransform =
            PredictiveBackTransform.compute(
              progress = predictiveBackProgressState.floatValue,
              swipeEdge = predictiveBackEdgeState.intValue,
              animatorsEnabled = animatorsEnabled,
            )
          scaleX = backTransform.scale
          scaleY = backTransform.scale
          translationX = size.width * backTransform.translationXFraction
          alpha = backTransform.alpha
        },
  ) {
    BatteryPowerMonitorPage(
      hardwareVm = hardwareVm,
      privilegeVm = privilegeVm,
      onNavigateBack = onNavigateBack,
      notify = notify,
    )
  }
  NextToolsFloatingSnackbarHost(
    hostState = snackbarHostState,
    modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 16.dp),
  )
}
