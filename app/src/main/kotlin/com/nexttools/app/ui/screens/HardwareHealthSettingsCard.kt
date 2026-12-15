package com.nexttools.app.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexttools.app.NextToolsApplication
import com.nexttools.app.core.notification.SystemNotificationHelper
import com.nexttools.app.domain.model.HardwareSnapshot
import com.nexttools.app.domain.model.LocalAlertConfig
import com.nexttools.app.domain.model.ThemePreference
import com.nexttools.app.ui.components.NextToolsIcons
import com.nexttools.app.ui.components.TactileFeedbackType
import com.nexttools.app.ui.components.TactileFilterChip
import com.nexttools.app.ui.components.TactileOutlinedButton
import com.nexttools.app.ui.components.TactileSwitch
import com.nexttools.app.ui.components.performTactileFeedback
import com.nexttools.app.ui.components.tactilePressScale
import com.nexttools.app.ui.theme.LocalThemeStateHolder
import com.nexttools.app.ui.theme.NextToolsMotion
import com.nexttools.app.ui.theme.NextToolsSpacing

/**
 * Contenido del acordeón de apariencia Material Design 3 (selector Claro / Oscuro / Sistema,
 * colores dinámicos Material You), alertas preventivas locales y verificación de notificaciones.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HealthAlertsAndAppearanceSection(
  snapshot: HardwareSnapshot,
  alertConfig: LocalAlertConfig,
  onUpdateAlertConfig: (LocalAlertConfig) -> Unit,
) {
  val ctx = LocalContext.current
  val view = LocalView.current
  val animatorsOn = remember { NextToolsMotion.areSystemAnimatorsEnabled() }
  val notifHelper =
    remember(ctx) {
      (ctx.applicationContext as? NextToolsApplication)?.container?.notificationHelper
        ?: SystemNotificationHelper(ctx.applicationContext)
    }
  val notifLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
      if (granted) {
        notifHelper.notifyTestVerification(snapshot.batteryTempCelsius, snapshot.batteryPercent)
      }
    }

  // Selector segmentado oficial Material Design 3 (Sistema / Claro / Oscuro) con háptica y micro-animación
  val themeStateHolder = LocalThemeStateHolder.current
  val themeState = themeStateHolder.uiState
  Text(
    text = "Tema de la aplicación",
    style = MaterialTheme.typography.titleSmall,
    color = MaterialTheme.colorScheme.onSurface,
  )
  Spacer(modifier = Modifier.height(8.dp))
  val themeOptions = ThemePreference.entries
  SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
    themeOptions.forEachIndexed { index, option ->
      val selected = themeState.preference == option
      val interactionSource = remember { MutableInteractionSource() }
      val iconScale by animateFloatAsState(
        targetValue = if (selected) 1.12f else 1.0f,
        animationSpec = NextToolsMotion.tactilePressScaleSpec(animatorsOn),
        label = "EscalaIconoTemaSegmento",
      )
      val icon =
        when (option) {
          ThemePreference.SISTEMA -> NextToolsIcons.BrightnessAuto
          ThemePreference.CLARO -> NextToolsIcons.LightMode
          ThemePreference.OSCURO -> NextToolsIcons.DarkMode
        }
      SegmentedButton(
        selected = selected,
        onClick = {
          view.performTactileFeedback(TactileFeedbackType.SEGMENT)
          themeStateHolder.selectThemePreference(option)
          onUpdateAlertConfig(alertConfig.copy(themePreference = option))
        },
        modifier = Modifier.tactilePressScale(interactionSource, NextToolsMotion.TACTILE_PRESSED_SCALE_CHIP),
        interactionSource = interactionSource,
        shape = SegmentedButtonDefaults.itemShape(index = index, count = themeOptions.size),
        icon = {
          Icon(
            imageVector = icon,
            contentDescription = null,
            modifier =
              Modifier
                .size(18.dp)
                .graphicsLayer {
                  scaleX = iconScale
                  scaleY = iconScale
                },
          )
        },
        label = {
          Text(
            text = option.label,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
          )
        },
      )
    }
  }
  Spacer(modifier = Modifier.height(14.dp))

  if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
        Text("Colores dinámicos (Material 3)", style = MaterialTheme.typography.titleSmall)
        Text(
          "Adapta la interfaz al fondo de pantalla",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      TactileSwitch(
        checked = themeState.dynamicColorEnabled,
        onCheckedChange = { enabled ->
          themeStateHolder.setDynamicColorEnabled(enabled)
          onUpdateAlertConfig(alertConfig.copy(dynamicColorEnabled = enabled))
        },
      )
    }
    Spacer(modifier = Modifier.height(10.dp))
  }

  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text("Avisos preventivos locales", style = MaterialTheme.typography.bodyMedium)
    TactileSwitch(
      checked = alertConfig.alertsEnabled,
      onCheckedChange = { onUpdateAlertConfig(alertConfig.copy(alertsEnabled = it)) },
    )
  }
  Spacer(modifier = Modifier.height(10.dp))
  TactileOutlinedButton(
    onClick = {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notifHelper.hasNotificationPermission()) {
        notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
      } else {
        notifHelper.notifyTestVerification(snapshot.batteryTempCelsius, snapshot.batteryPercent)
      }
    },
    modifier = Modifier.fillMaxWidth(),
  ) {
    Text("Probar notificación", style = MaterialTheme.typography.labelLarge, maxLines = 1)
  }
  Spacer(modifier = Modifier.height(12.dp))
  Text("Umbral térmico", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
  Spacer(modifier = Modifier.height(NextToolsSpacing.microGap))
  FlowRow(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(NextToolsSpacing.chipHorizontalGap),
    verticalArrangement = Arrangement.spacedBy(NextToolsSpacing.chipVerticalGap),
  ) {
    listOf(39f, 42f, 45f).forEach { temp ->
      TactileFilterChip(
        selected = alertConfig.thermalThresholdCelsius == temp,
        onClick = { onUpdateAlertConfig(alertConfig.copy(thermalThresholdCelsius = temp)) },
        label = { Text("${temp.toInt()} °C", maxLines = 1) },
      )
    }
  }
  Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))
  Text("Mínimo de carga rápida", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
  Spacer(modifier = Modifier.height(NextToolsSpacing.microGap))
  FlowRow(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(NextToolsSpacing.chipHorizontalGap),
    verticalArrangement = Arrangement.spacedBy(NextToolsSpacing.chipVerticalGap),
  ) {
    listOf(5f, 8f, 15f).forEach { watts ->
      TactileFilterChip(
        selected = alertConfig.minChargerWattsThreshold == watts,
        onClick = { onUpdateAlertConfig(alertConfig.copy(minChargerWattsThreshold = watts)) },
        label = { Text("${watts.toInt()} W", maxLines = 1) },
      )
    }
  }
}
