package com.nexttools.app.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.result.ActivityResultLauncher
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.nexttools.app.core.notification.SystemNotificationHelper
import com.nexttools.app.domain.model.LocalAlertConfig
import com.nexttools.app.ui.components.TactileFilterChip
import com.nexttools.app.ui.components.TactileSwitch
import com.nexttools.app.ui.theme.NextToolsSpacing

/**
 * Controles Material 3 de la Alerta Inteligente de Carga (80 % / 85 % / 90 %) dentro de
 * Personalización y alertas. Funciona sin Root en cualquier Android y aprovecha píldora en vivo
 * en Android 16–17 cuando el usuario habilita las notificaciones.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HardwareSmartChargeSettingsSection(
  alertConfig: LocalAlertConfig,
  notifHelper: SystemNotificationHelper,
  notifLauncher: ActivityResultLauncher<String>,
  onUpdateAlertConfig: (LocalAlertConfig) -> Unit,
) {
  Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
      Text(
        "Alerta inteligente de carga (${alertConfig.smartChargeTargetPercent} %)",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface,
      )
      Text(
        "Muestra progreso de carga (píldora en vivo en Android 16+) y te avisa para desconectar al llegar al objetivo.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    TactileSwitch(
      checked = alertConfig.smartChargeAlertEnabled,
      onCheckedChange = { enabled ->
        if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notifHelper.hasNotificationPermission()) {
          notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        onUpdateAlertConfig(alertConfig.copy(smartChargeAlertEnabled = enabled))
      },
      modifier = Modifier.testTag("smart_charge_alert_switch"),
    )
  }

  if (alertConfig.smartChargeAlertEnabled) {
    Spacer(modifier = Modifier.height(NextToolsSpacing.microGap))
    FlowRow(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(NextToolsSpacing.chipHorizontalGap),
      verticalArrangement = Arrangement.spacedBy(NextToolsSpacing.chipVerticalGap),
    ) {
      listOf(80, 85, 90).forEach { target ->
        TactileFilterChip(
          selected = alertConfig.smartChargeTargetPercent == target,
          onClick = { onUpdateAlertConfig(alertConfig.copy(smartChargeTargetPercent = target)) },
          label = { Text("$target %", maxLines = 1) },
        )
      }
    }
  }
}
