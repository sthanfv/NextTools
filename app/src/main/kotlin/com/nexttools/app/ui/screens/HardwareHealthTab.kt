package com.nexttools.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexttools.app.domain.insights.HealthCureAction
import com.nexttools.app.domain.insights.HealthCurePlan
import com.nexttools.app.domain.insights.HealthMood
import com.nexttools.app.domain.insights.HumanDeviceSummary
import com.nexttools.app.domain.insights.HumanFriendlyLabels
import com.nexttools.app.domain.model.DeepBatteryReport
import com.nexttools.app.domain.model.DeviceCapabilitiesSnapshot
import com.nexttools.app.domain.model.GovernanceStatus
import com.nexttools.app.domain.model.GovernanceTier
import com.nexttools.app.domain.model.HardwareSnapshot
import com.nexttools.app.domain.model.LocalAlertConfig
import com.nexttools.app.domain.model.PowerRootStatus
import com.nexttools.app.domain.model.PrivilegeBridgeState
import com.nexttools.app.ui.components.AdaptiveActionRow
import com.nexttools.app.ui.components.BentoGlassTile
import com.nexttools.app.ui.components.CollapsibleGlassCard
import com.nexttools.app.ui.components.CompactButtonPadding
import com.nexttools.app.ui.components.EqualHeightBentoRow
import com.nexttools.app.ui.components.GlassCard
import com.nexttools.app.ui.components.HealthCurePlanInlinePanel
import com.nexttools.app.ui.components.HealthScoreRing
import com.nexttools.app.ui.components.LiveSparklineCanvas
import com.nexttools.app.ui.components.MetricKeyValueRow
import com.nexttools.app.ui.components.NextToolsIcons
import com.nexttools.app.ui.components.PrivilegeVisualPolicy
import com.nexttools.app.ui.components.TactileButton
import com.nexttools.app.ui.components.TactileFeedbackType
import com.nexttools.app.ui.components.TactileFilledTonalButton
import com.nexttools.app.ui.components.TactileIconButton
import com.nexttools.app.ui.components.TactileTextButton
import com.nexttools.app.ui.components.formatBytesReadable
import com.nexttools.app.ui.components.performTactileFeedback
import com.nexttools.app.ui.theme.LocalThemeStateHolder
import java.util.Locale

/**
 * Sub-pestaña 0 de Equipo: Tarjeta principal aireada, mosaicos Bento 2×2
 * y paneles técnicos agrupados en acordeones colapsables Material 3.
 */
fun LazyListScope.hardwareHealthItems(
  isTablet: Boolean,
  friendlyDeviceName: String,
  snapshot: HardwareSnapshot,
  summary: HumanDeviceSummary,
  activeAlerts: List<String>,
  governance: GovernanceStatus,
  deviceCapabilities: DeviceCapabilitiesSnapshot,
  batteryTempHistory: List<Float>,
  batteryPowerHistory: List<Float>,
  alertConfig: LocalAlertConfig,
  privilegeState: PrivilegeBridgeState = PrivilegeBridgeState(),
  deepBatteryReport: DeepBatteryReport = DeepBatteryReport(),
  isRunningDeepBattery: Boolean = false,
  powerRootStatus: PowerRootStatus = PowerRootStatus(),
  isRunningPowerRoot: Boolean = false,
  onOptimizeMemoryClick: () -> Unit,
  onSaveSnapshotClick: () -> Unit,
  onOpenHardwareCheck: () -> Unit,
  onUpdateAlertConfig: (LocalAlertConfig) -> Unit,
  onRequestShizukuPermission: () -> Unit = {},
  onRefreshPrivilegeState: () -> Unit = {},
  onRunDeepBatteryAudit: () -> Unit = {},
  onRefreshRootStatus: () -> Unit = {},
  onApplyChargeLimit: (Int) -> Unit = {},
  onScanRootOrphans: () -> Unit = {},
  onDeleteRootOrphan: (String) -> Unit = {},
  onApplyRootGovernor: (String) -> Unit = {},
  onOpenPowerMonitor: () -> Unit = {},
  deepTelemetry: DeepTelemetryBindings = DeepTelemetryBindings(),
  healthCurePlan: HealthCurePlan = HealthCurePlan(),
  onExecuteCureAction: (HealthCureAction) -> Unit = {},
) {
  if (activeAlerts.isNotEmpty()) {
    item(key = "health_alerts", contentType = "alert_card") {
      GlassCard(title = "Aviso Preventivo") {
        activeAlerts.forEach { msg ->
          Text(
            text = "• $msg",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            fontWeight = FontWeight.SemiBold,
          )
          Spacer(modifier = Modifier.height(4.dp))
        }
        TactileTextButton(onClick = onOpenPowerMonitor) {
          Text("Revisar carga y temperatura", style = MaterialTheme.typography.labelLarge)
        }
      }
    }
  }

  // 1. Tarjeta principal limpia con jerarquía Material 3 y Plan de Cura Guiada al 100 %
  item(key = "health_hero", contentType = "hero_card") {
    HardwareHealthHeroCard(
      friendlyDeviceName = friendlyDeviceName,
      summary = summary,
      governance = governance,
      deviceCapabilities = deviceCapabilities,
      healthCurePlan = healthCurePlan,
      onOptimizeMemoryClick = onOptimizeMemoryClick,
      onSaveSnapshotClick = onSaveSnapshotClick,
      onOpenHardwareCheck = onOpenHardwareCheck,
      onExecuteCureAction = onExecuteCureAction,
    )
  }

  // 2. Cuadrícula Bento 2x2 limpia con títulos cortos y cero truncamientos
  val batteryMain = "${snapshot.batteryPercent}%"
  val wattsPart =
    if (snapshot.batteryPowerWatts >= 0.4f) {
      String.format(Locale.getDefault(), "%.1f W", snapshot.batteryPowerWatts)
    } else snapshot.batteryChargeSource
  val batteryNote =
    if (snapshot.batteryEtaLabel.isNotBlank()) "${snapshot.batteryEtaLabel} • $wattsPart"
    else wattsPart

  val tempMain = String.format(Locale.getDefault(), "%.1f °C", snapshot.batteryTempCelsius)
  val cpuAndTempNote =
    "${HumanFriendlyLabels.describeBatteryTemperatureVerdict(snapshot.batteryTempCelsius)} • CPU ${snapshot.estimatedCpuLoadPercent.toInt()}%"

  val ramMain =
    if (snapshot.totalRamMb > 0L) {
      String.format(Locale.getDefault(), "%.1f / %.1f GB", snapshot.usedRamMb / 1024f, snapshot.totalRamMb / 1024f)
    } else String.format(Locale.getDefault(), "%.0f%%", snapshot.ramUsagePercent)
  val ramNote = "${snapshot.availableRamMb} MB libres"

  val storageMain = formatBytesReadable(snapshot.internalFreeBytes)
  val storageNote =
    String.format(
      Locale.getDefault(),
      "%.0f%% usado de %s",
      snapshot.internalUsagePercent,
      formatBytesReadable(snapshot.internalTotalBytes),
    )

  val onBatteryOrTempTap = { onExecuteCureAction(HealthCureAction.OPEN_POWER_MONITOR) }
  val onRamTap = { onExecuteCureAction(HealthCureAction.OPEN_CLEANER_APPS) }
  val onStorageTap = { onExecuteCureAction(HealthCureAction.OPEN_CLEANER_STORAGE) }

  if (isTablet) {
    item(key = "health_bento_tablet", contentType = "bento_row") {
      EqualHeightBentoRow {
        BentoGlassTile("Batería", batteryMain, batteryNote, Modifier.weight(1f), onClick = onBatteryOrTempTap)
        BentoGlassTile("Temperatura", tempMain, cpuAndTempNote, Modifier.weight(1f), onClick = onBatteryOrTempTap)
        BentoGlassTile("RAM", ramMain, ramNote, Modifier.weight(1f), onClick = onRamTap)
        BentoGlassTile("Espacio", storageMain, storageNote, Modifier.weight(1f), onClick = onStorageTap)
      }
    }
  } else {
    item(key = "health_bento_row_1", contentType = "bento_row") {
      EqualHeightBentoRow {
        BentoGlassTile("Batería", batteryMain, batteryNote, Modifier.weight(1f), onClick = onBatteryOrTempTap)
        BentoGlassTile("Temperatura", tempMain, cpuAndTempNote, Modifier.weight(1f), onClick = onBatteryOrTempTap)
      }
    }
    item(key = "health_bento_row_2", contentType = "bento_row") {
      EqualHeightBentoRow {
        BentoGlassTile("RAM", ramMain, ramNote, Modifier.weight(1f), onClick = onRamTap)
        BentoGlassTile("Espacio", storageMain, storageNote, Modifier.weight(1f), onClick = onStorageTap)
      }
    }
  }

  // 3. Salud de Batería esencial con acceso directo al Monitor Dedicado de Energía y CPU
  item(key = "health_battery_summary", contentType = "battery_summary") {
    BatteryHealthSummaryCard(snapshot = snapshot, onOpenPowerMonitor = onOpenPowerMonitor)
  }

  // 4. Acordeón independiente: Gráficas en vivo (Watts y °C)
  if (batteryTempHistory.size >= 2 || batteryPowerHistory.size >= 2) {
    item(key = "health_live_charts", contentType = "collapsible_card") {
      CollapsibleGlassCard(
        title = "Gráficas en vivo",
        subtitle = "Cambios de carga y temperatura",
        summaryBadge = tempMain,
        initialExpanded = false,
      ) {
        LiveSparklineCanvas(
          label = if (snapshot.batteryCharging) "Potencia de Carga" else "Consumo Instantáneo",
          samples = batteryPowerHistory,
          unit = "W",
          lineColor = Color(0xFF22D3EE),
          minBound = 0f,
        )
        Spacer(modifier = Modifier.height(12.dp))
        LiveSparklineCanvas(
          label = "Temperatura Batería",
          samples = batteryTempHistory,
          unit = "°C",
          lineColor = Color(0xFFF59E0B),
          minBound = 20f,
          maxBound = 48f,
        )
      }
    }
  }

  // 5. Centro de Privilegios (Capas 5, 7 y 8: Shizuku, BMS profundo y Motor Root aislado)
  hardwarePrivilegeSectionItems(
    privilegeState = privilegeState,
    deepBatteryReport = deepBatteryReport,
    isRunningDeepBattery = isRunningDeepBattery,
    powerRootStatus = powerRootStatus,
    isRunningPowerRoot = isRunningPowerRoot,
    onRequestShizukuPermission = onRequestShizukuPermission,
    onRefreshPrivilegeState = onRefreshPrivilegeState,
    onRunDeepBatteryAudit = onRunDeepBatteryAudit,
    onRefreshRootStatus = onRefreshRootStatus,
    onApplyChargeLimit = onApplyChargeLimit,
    onScanRootOrphans = onScanRootOrphans,
    onDeleteRootOrphan = onDeleteRootOrphan,
    onApplyRootGovernor = onApplyRootGovernor,
  )
  hardwarePrivilegedTelemetryItems(
    shizukuReady = privilegeState.shizukuBinderAlive && privilegeState.shizukuPermissionGranted,
    bindings = deepTelemetry,
  )

  // 6. Acordeón independiente: Apariencia Material 3, alertas y notificaciones
  item(key = "health_appearance_alerts", contentType = "collapsible_card") {
    val activeThemeLabel = LocalThemeStateHolder.current.uiState.preference.label
    CollapsibleGlassCard(
      title = "Apariencia y alertas",
      subtitle = "Tema Claro/Oscuro, colores Material 3 y avisos",
      summaryBadge = activeThemeLabel,
      initialExpanded = false,
    ) {
      HealthAlertsAndAppearanceSection(
        snapshot = snapshot,
        alertConfig = alertConfig,
        onUpdateAlertConfig = onUpdateAlertConfig,
      )
    }
  }
}

@androidx.compose.runtime.Composable
private fun HardwareHealthHeroCard(
  friendlyDeviceName: String,
  summary: HumanDeviceSummary,
  governance: GovernanceStatus,
  deviceCapabilities: DeviceCapabilitiesSnapshot,
  healthCurePlan: HealthCurePlan,
  onOptimizeMemoryClick: () -> Unit,
  onSaveSnapshotClick: () -> Unit,
  onOpenHardwareCheck: () -> Unit,
  onExecuteCureAction: (HealthCureAction) -> Unit,
) {
  val tierShort =
    when (governance.activeTier) {
      GovernanceTier.NIVEL_3_ROOT -> "Control total"
      GovernanceTier.NIVEL_2_SHIZUKU -> "Modo avanzado"
      GovernanceTier.NIVEL_1_ESTANDAR -> "Modo normal"
    }
  val thermalShort =
    if (deviceCapabilities.thermalStatus.statusCode == 0) "Temperatura estable"
    else deviceCapabilities.thermalStatus.label
  val statusPhrase =
    when (summary.mood) {
      HealthMood.OPTIMO -> "Fluido y con temperatura estable"
      HealthMood.ATENCION -> "Estable, con recursos exigidos"
      HealthMood.ALERTA -> "Requiere atención térmica o de espacio"
    }

  GlassCard(animateSizeChanges = true) {
    val view = LocalView.current
    var showCurePlan by rememberSaveable { mutableStateOf(false) }
    val titleStyle =
      if (friendlyDeviceName.length > 18) MaterialTheme.typography.titleLarge
      else MaterialTheme.typography.headlineSmall

    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
      Box(
        modifier =
          Modifier
            .clip(MaterialTheme.shapes.large)
            .clickable(enabled = healthCurePlan.hasAnyAction) {
              view.performTactileFeedback(TactileFeedbackType.SEGMENT)
              showCurePlan = !showCurePlan
            },
      ) {
        HealthScoreRing(score = summary.score, mood = summary.mood)
      }
      Spacer(modifier = Modifier.width(14.dp))
      Column(modifier = Modifier.weight(1f)) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
          Text(
            text = friendlyDeviceName,
            style = titleStyle,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
          )
          TactileIconButton(onClick = onSaveSnapshotClick, hapticType = TactileFeedbackType.CONFIRM) {
            Icon(NextToolsIcons.SaveRecord, contentDescription = "Guardar revisión", tint = MaterialTheme.colorScheme.primary)
          }
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(
          text = statusPhrase,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(8.dp))
        val tierColor =
          if (deviceCapabilities.thermalStatus.statusCode >= 2) MaterialTheme.colorScheme.error
          else PrivilegeVisualPolicy.accentColorForGovernanceTier(governance.activeTier, MaterialTheme.colorScheme.primary)
        Surface(shape = MaterialTheme.shapes.small, color = tierColor.copy(alpha = 0.14f), contentColor = tierColor) {
          Text(
            text = "$tierShort • $thermalShort",
            style = MaterialTheme.typography.labelMedium,
            color = tierColor,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
          )
        }
      }
    }

    Spacer(modifier = Modifier.height(12.dp))
    HealthCurePlanInlinePanel(
      plan = healthCurePlan,
      expanded = showCurePlan,
      onToggleExpanded = { showCurePlan = !showCurePlan },
      onExecuteAction = onExecuteCureAction,
      isExecutingOptimization = governance.isExecutingAction,
    )

    Spacer(modifier = Modifier.height(12.dp))
    AdaptiveActionRow(
      primary = { mod ->
        TactileButton(
          onClick = onOptimizeMemoryClick,
          enabled = !governance.isExecutingAction,
          modifier = mod,
          contentPadding = CompactButtonPadding,
        ) {
          Text(
            text = if (governance.isExecutingAction) "Limpiando..." else "Limpieza Rápida",
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
          )
        }
      },
      secondary = { mod ->
        TactileFilledTonalButton(onClick = onOpenHardwareCheck, modifier = mod, contentPadding = CompactButtonPadding) {
          Text("Chequeo (10)", style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
        }
      },
    )
  }
}

@androidx.compose.runtime.Composable
private fun BatteryHealthSummaryCard(
  snapshot: HardwareSnapshot,
  onOpenPowerMonitor: () -> Unit = {},
) {
  GlassCard(title = "Salud de Batería") {
    val capacityValue =
      when {
        snapshot.batteryEstimatedFullMah > 0 &&
          snapshot.batteryDesignCapacityMah > 0 &&
          snapshot.batteryEstimatedFullMah != snapshot.batteryDesignCapacityMah -> {
          val healthPct =
            ((snapshot.batteryEstimatedFullMah.toFloat() / snapshot.batteryDesignCapacityMah.toFloat()) * 100f)
              .toInt()
              .coerceIn(50, 105)
          val healthLabel = HumanFriendlyLabels.describeBatteryHealthVerdict(healthPct)
          "~${snapshot.batteryEstimatedFullMah} / ${snapshot.batteryDesignCapacityMah} mAh • $healthLabel"
        }
        snapshot.batteryDesignCapacityMah > 0 -> "${snapshot.batteryDesignCapacityMah} mAh (capacidad de fábrica)"
        snapshot.batteryEstimatedFullMah > 0 -> "~${snapshot.batteryEstimatedFullMah} mAh estimados"
        else -> "No disponible en este modelo"
      }
    MetricKeyValueRow("Capacidad", capacityValue)

    val healthAndCycles =
      if (snapshot.batteryCycleCount != null) {
        "${snapshot.batteryHealth} • ${snapshot.batteryCycleCount} ciclos"
      } else {
        snapshot.batteryHealth
      }
    MetricKeyValueRow("Estado físico", healthAndCycles)

    val electricalInfo =
      buildString {
        snapshot.batteryRatePercentPerHour?.let {
          append(String.format(Locale.getDefault(), "%+.1f %%/h • ", it))
        }
        append(String.format(Locale.getDefault(), "%.2f V", snapshot.batteryVoltageMv / 1000f))
      }
    MetricKeyValueRow("Ritmo de carga", electricalInfo)

    Spacer(modifier = Modifier.height(12.dp))
    TactileFilledTonalButton(
      onClick = onOpenPowerMonitor,
      modifier = Modifier.fillMaxWidth(),
      contentPadding = CompactButtonPadding,
    ) {
      Text(
        text = "Monitor de Energía y Procesador",
        style = MaterialTheme.typography.labelLarge,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}
