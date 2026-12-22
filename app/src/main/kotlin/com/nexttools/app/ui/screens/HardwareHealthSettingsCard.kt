package com.nexttools.app.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexttools.app.NextToolsApplication
import com.nexttools.app.core.notification.SystemNotificationHelper
import com.nexttools.app.core.proactive.ProactiveCheckRunner
import com.nexttools.app.domain.model.HardwareSnapshot
import com.nexttools.app.domain.model.LocalAlertConfig
import com.nexttools.app.domain.model.ThemePreference
import com.nexttools.app.ui.components.NextToolsIcons
import com.nexttools.app.ui.components.TactileFeedbackType
import com.nexttools.app.ui.components.TactileFilterChip
import com.nexttools.app.ui.components.TactileOutlinedButton
import com.nexttools.app.ui.components.TactileSwitch
import com.nexttools.app.ui.components.TrustedWifiNetworksSection
import com.nexttools.app.ui.components.performTactileFeedback
import com.nexttools.app.ui.components.tactilePressScale
import com.nexttools.app.ui.theme.LocalSystemAnimatorsEnabled
import com.nexttools.app.ui.theme.LocalThemeStateHolder
import com.nexttools.app.ui.theme.NextToolsMotion
import com.nexttools.app.ui.theme.NextToolsSpacing
import com.nexttools.app.ui.theme.nextToolsSurfaceColors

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
  val surfaces = nextToolsSurfaceColors()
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

  // Selector simétrico Material Design 3 de 3 columnas (Sistema / Claro / Oscuro) sin deformación de bordes
  val themeStateHolder = LocalThemeStateHolder.current
  val themeState = themeStateHolder.uiState
  val containerBorder = remember(surfaces.cardBorder) { BorderStroke(1.dp, surfaces.cardBorder) }
  val primaryColor = MaterialTheme.colorScheme.primary
  val activeBorder = remember(primaryColor) { BorderStroke(1.dp, primaryColor.copy(alpha = 0.45f)) }

  Text(
    text = "Tema de la aplicación",
    style = MaterialTheme.typography.titleSmall,
    color = MaterialTheme.colorScheme.onSurface,
  )
  Spacer(modifier = Modifier.height(8.dp))
  Surface(
    modifier = Modifier.fillMaxWidth(),
    shape = MaterialTheme.shapes.medium,
    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.36f),
    contentColor = MaterialTheme.colorScheme.onSurface,
    border = containerBorder,
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(4.dp),
      horizontalArrangement = Arrangement.spacedBy(4.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      ThemePreference.entries.forEach { option ->
        val isSelected = themeState.preference == option
        val interactionSource = remember { MutableInteractionSource() }
        val icon =
          when (option) {
            ThemePreference.SISTEMA -> NextToolsIcons.BrightnessAuto
            ThemePreference.CLARO -> NextToolsIcons.LightMode
            ThemePreference.OSCURO -> NextToolsIcons.DarkMode
          }
        val animatorsOn = LocalSystemAnimatorsEnabled.current
        val colorSpec = remember(animatorsOn) { NextToolsMotion.expressiveEffectsColorSpec(animatorsOn) }
        val segmentBg by
          animateColorAsState(
            targetValue = if (isSelected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
            animationSpec = colorSpec,
            label = "FondoSelectorTema",
          )
        val contentTint by
          animateColorAsState(
            targetValue =
              if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer
              else MaterialTheme.colorScheme.onSurfaceVariant,
            animationSpec = colorSpec,
            label = "TinteSelectorTema",
          )
        val iconScaleState =
          animateFloatAsState(
            targetValue = if (isSelected) 1.08f else 1.0f,
            animationSpec = NextToolsMotion.expressiveFastSpatialSpec(animatorsOn),
            label = "EscalaIconoSelectorTema",
          )

        Surface(
          modifier =
            Modifier
              .weight(1f)
              .fillMaxHeight()
              .heightIn(min = 56.dp)
              .tactilePressScale(interactionSource, NextToolsMotion.TACTILE_PRESSED_SCALE_CHIP),
          shape = MaterialTheme.shapes.small,
          color = segmentBg,
          contentColor = contentTint,
          border = if (isSelected) activeBorder else null,
        ) {
          Column(
            modifier =
              Modifier
                .fillMaxWidth()
                .fillMaxHeight()
                .clip(MaterialTheme.shapes.small)
                .background(Color.Transparent)
                .semantics { selected = isSelected }
                .clickable(
                  interactionSource = interactionSource,
                  indication = ripple(color = MaterialTheme.colorScheme.primary),
                  role = Role.Tab,
                ) {
                  view.performTactileFeedback(TactileFeedbackType.SEGMENT)
                  themeStateHolder.selectThemePreference(option)
                  onUpdateAlertConfig(alertConfig.copy(themePreference = option))
                }
                .padding(horizontal = 6.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
          ) {
            Icon(
              imageVector = icon,
              contentDescription = null,
              tint = contentTint,
              modifier =
                Modifier
                  .size(20.dp)
                  .graphicsLayer {
                    val scale = iconScaleState.value
                    scaleX = scale
                    scaleY = scale
                  },
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
              text = option.label,
              style = MaterialTheme.typography.labelMedium,
              fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
              color = contentTint,
              textAlign = TextAlign.Center,
              maxLines = 1,
              softWrap = false,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }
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
        Text(
          "Colores dinámicos (Material 3)",
          style = MaterialTheme.typography.titleSmall,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
          "Toma tonos de tu fondo de pantalla en Android 12+ para botones, acentos y tarjetas",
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
    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
      Text(
        "Negro puro AMOLED",
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurface,
      )
      Text(
        "Usa negro real (#000000) en modo oscuro para mayor contraste y ahorro en pantallas OLED/AMOLED",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    TactileSwitch(
      checked = themeState.amoledBlackEnabled,
      onCheckedChange = { enabled ->
        themeStateHolder.setAmoledBlackEnabled(enabled)
        onUpdateAlertConfig(alertConfig.copy(amoledBlackEnabled = enabled))
      },
    )
  }
  Spacer(modifier = Modifier.height(10.dp))

  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      "Avisos preventivos locales",
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurface,
    )
    TactileSwitch(
      checked = alertConfig.alertsEnabled,
      onCheckedChange = { onUpdateAlertConfig(alertConfig.copy(alertsEnabled = it)) },
    )
  }
  Spacer(modifier = Modifier.height(10.dp))
  Text(
    "Asistente proactivo (opcional, consumo mínimo)",
    style = MaterialTheme.typography.titleSmall,
    color = MaterialTheme.colorScheme.onSurface,
  )
  Text(
    "Despierta solo cuando hace falta, usa notificaciones con progreso en vivo (Live Updates en Android 16–17) y vuelve a reposo.",
    style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
  )
  Spacer(modifier = Modifier.height(6.dp))
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
      Text(
        "Detector de seguridad Wi-Fi",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface,
      )
      Text(
        "Al conectar a una red nueva o abierta sugiere revisar riesgos; en Android 17+ el escáner LAN usa el permiso Dispositivos cercanos (Red local y BLE)",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    TactileSwitch(
      checked = alertConfig.proactiveWifiCheckEnabled,
      onCheckedChange = { enabled ->
        if (!enabled) {
          ProactiveCheckRunner.dismissInAppPrompt()
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notifHelper.hasNotificationPermission()) {
          notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        onUpdateAlertConfig(alertConfig.copy(proactiveWifiCheckEnabled = enabled))
      },
    )
  }
  if (alertConfig.proactiveWifiCheckEnabled) {
    Spacer(modifier = Modifier.height(6.dp))
    Row(
      modifier = Modifier.fillMaxWidth().padding(start = 8.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
        Text(
          "Sugerir también en redes conocidas",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
          "Al reconectar a una red habitual, ofrece revisar de forma sutil si hay dispositivos nuevos o vulnerabilidades",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      TactileSwitch(
        checked = alertConfig.proactiveWifiPromptKnownNetworks,
        onCheckedChange = { enabled ->
          onUpdateAlertConfig(alertConfig.copy(proactiveWifiPromptKnownNetworks = enabled))
        },
      )
    }
    Spacer(modifier = Modifier.height(8.dp))
    TrustedWifiNetworksSection(modifier = Modifier.padding(start = 8.dp))
  }
  Spacer(modifier = Modifier.height(8.dp))
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
      Text(
        "Revisión periódica inteligente",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface,
      )
      Text(
        "Sugiere liberar espacio, enfriar el equipo o revisar apps nuevas con permisos sensibles",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    TactileSwitch(
      checked = alertConfig.proactiveHealthCheckEnabled,
      onCheckedChange = { enabled ->
        if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notifHelper.hasNotificationPermission()) {
          notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        onUpdateAlertConfig(alertConfig.copy(proactiveHealthCheckEnabled = enabled))
      },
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
  Text("Aviso de cargador lento (mínimo configurable)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
  Text(
    "Referencia editable (no es la potencia de tu teléfono): te avisa si el cargador o cable entrega menos vatios que este umbral.",
    style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
  )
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
  HardwareSmartChargeSettingsSection(
    alertConfig = alertConfig,
    notifHelper = notifHelper,
    notifLauncher = notifLauncher,
    onUpdateAlertConfig = onUpdateAlertConfig,
  )
}
