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
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.nexttools.app.domain.model.NetworkSnapshot
import com.nexttools.app.domain.model.PowerRootStatus
import com.nexttools.app.domain.model.PrivilegeBridgeState
import com.nexttools.app.ui.components.AdaptiveActionRow
import com.nexttools.app.ui.components.BatteryHealthSummaryCard
import com.nexttools.app.ui.components.BentoGlassTile
import com.nexttools.app.ui.components.CalmActionRow
import com.nexttools.app.ui.components.CalmExpandableRow
import com.nexttools.app.ui.components.CalmGroupDivider
import com.nexttools.app.ui.components.CalmGroupedCard
import com.nexttools.app.ui.components.CalmSectionHeader
import com.nexttools.app.ui.components.CompactButtonPadding
import com.nexttools.app.ui.components.EqualHeightBentoRow
import com.nexttools.app.ui.components.GlassCard
import com.nexttools.app.ui.components.HealthCurePlanInlinePanel
import com.nexttools.app.ui.components.HealthScoreRing
import com.nexttools.app.ui.components.NextToolsIcons
import com.nexttools.app.ui.components.PrivilegeVisualPolicy
import com.nexttools.app.ui.components.QuickCheckStatus
import com.nexttools.app.ui.components.QuickDeviceCheckCard
import com.nexttools.app.ui.components.QuickHealthCheckPolicy
import com.nexttools.app.ui.components.TactileButton
import com.nexttools.app.ui.components.TactileFeedbackType
import com.nexttools.app.ui.components.TactileFilledTonalButton
import com.nexttools.app.ui.components.TactileIconButton
import com.nexttools.app.ui.components.TactileTextButton
import com.nexttools.app.ui.components.formatBytesReadable
import com.nexttools.app.ui.components.performTactileFeedback
import com.nexttools.app.ui.theme.nextToolsSemanticColors
import java.util.Locale

/**
 * Sub-pestaña 0 de Equipo: diseño Material 3 calmo con resumen protagonista, mosaicos Bento 2×2
 * y 3 secciones agrupadas (Energía y estado, Privilegios y diagnóstico, Personalización y alertas).
 */
@Suppress("LongParameterList")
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
  onToggleRootAdvancedWrites: (Boolean) -> Unit = {},
  onApplyChargeLimit: (Int) -> Unit = {},
  onScanRootOrphans: () -> Unit = {},
  onDeleteRootOrphan: (String) -> Unit = {},
  onApplyRootGovernor: (String) -> Unit = {},
  onOpenPowerMonitor: () -> Unit = {},
  deepTelemetry: DeepTelemetryBindings = DeepTelemetryBindings(),
  healthCurePlan: HealthCurePlan = HealthCurePlan(),
  networkSnapshot: NetworkSnapshot = NetworkSnapshot(),
  securityFindingsCount: Int = 0,
  onOpenNetworkStatus: () -> Unit = {},
  onExecuteCureAction: (HealthCureAction) -> Unit = {},
  quickProfile: com.nexttools.app.domain.governance.QuickProfileBindings =
    com.nexttools.app.domain.governance.QuickProfileBindings(),
) {
  if (activeAlerts.isNotEmpty()) {
    item(key = "health_alerts", contentType = "alert_card") {
      GlassCard(title = "Aviso preventivo") {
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

  // 1. Tarjeta protagonista limpia con Plan de Cura Guiada al 100 %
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

  // 2. Cuadrícula Bento 2×2 tocable
  val batteryMain = "${snapshot.batteryPercent}%"
  val wattsPart =
    if (snapshot.batteryPowerWatts >= 0.4f) String.format(Locale.getDefault(), "%.1f W", snapshot.batteryPowerWatts)
    else snapshot.batteryChargeSource
  val batteryNote =
    if (snapshot.batteryEtaLabel.isNotBlank()) "${snapshot.batteryEtaLabel} • $wattsPart" else wattsPart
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

  val shizukuReady = privilegeState.shizukuBinderAlive && privilegeState.shizukuPermissionGranted
  val rootReady = powerRootStatus.isPowerBuild && powerRootStatus.rootGranted

  // 3. Sección agrupada calma: Energía y estado (sin tarjetas sueltas duplicadas)
  item(key = "health_energy_group", contentType = "calm_group") {
    val quickSummary =
      remember(snapshot, networkSnapshot, securityFindingsCount) {
        QuickHealthCheckPolicy.evaluate(snapshot, networkSnapshot, securityFindingsCount)
      }
    val quickBadge =
      when (quickSummary.overallStatus) {
        QuickCheckStatus.OPTIMO -> "En orden"
        QuickCheckStatus.REVISAR -> "Revisar"
        QuickCheckStatus.ALERTA -> "Atención"
      }
    Column(modifier = Modifier.fillMaxWidth()) {
      CalmSectionHeader("Energía y estado")
      Spacer(modifier = Modifier.height(6.dp))
      CalmGroupedCard {
        com.nexttools.app.ui.components.QuickOptimizationProfilesSection(
          bindings = quickProfile,
          embeddedInGroup = true,
        )
        CalmGroupDivider()
        CalmActionRow(
          title = "Monitor de batería y procesador",
          subtitle = "Consumo en vivo, bloqueos de reposo y núcleos de CPU",
          badge = wattsPart,
          onClick = onOpenPowerMonitor,
          testTagName = "health_open_power_monitor_row",
        )
        CalmGroupDivider()
        CalmExpandableRow(
          title = "Chequeo rápido",
          subtitle = quickSummary.subtitle,
          summaryBadge = quickBadge,
          initialExpanded = quickSummary.overallStatus != QuickCheckStatus.OPTIMO,
        ) {
          QuickDeviceCheckCard(
            hardware = snapshot,
            network = networkSnapshot,
            securityFindingsCount = securityFindingsCount,
            onOpenBattery = onBatteryOrTempTap,
            onOpenStorage = onStorageTap,
            onOpenNetwork = onOpenNetworkStatus,
            onOpenSecurity = { onExecuteCureAction(HealthCureAction.OPEN_SECURITY_SHIELD) },
            onSaveQuickCheck = onSaveSnapshotClick,
            embeddedInGroup = true,
          )
        }
        CalmGroupDivider()
        CalmExpandableRow(
          title = "Salud de batería",
          subtitle = snapshot.batteryCycleCount?.let { "${snapshot.batteryHealth} • $it ciclos" } ?: snapshot.batteryHealth,
          summaryBadge = batteryMain,
          initialExpanded = false,
        ) {
          BatteryHealthSummaryCard(snapshot = snapshot, onOpenPowerMonitor = onOpenPowerMonitor, embeddedInGroup = true)
        }
        if (batteryTempHistory.size >= 2 || batteryPowerHistory.size >= 2) {
          HealthLiveSparklinesRow(
            snapshot = snapshot,
            batteryPowerHistory = batteryPowerHistory,
            batteryTempHistory = batteryTempHistory,
            tempMain = tempMain,
          )
        }
        CalmGroupDivider()
        DeepBatteryDiagnosticsCard(
          report = deepBatteryReport,
          isRunningAudit = isRunningDeepBattery,
          shizukuReady = shizukuReady,
          rootReady = rootReady,
          onRunDeepBatteryAudit = onRunDeepBatteryAudit,
          embeddedInGroup = true,
        )
      }
    }
  }

  // 4. Sección agrupada calma: Privilegios y diagnóstico avanzado
  item(key = "health_privilege_group", contentType = "calm_group") {
    HealthPrivilegeAndDiagnosticsGroup(
      privilegeState = privilegeState,
      powerRootStatus = powerRootStatus,
      isRunningPowerRoot = isRunningPowerRoot,
      shizukuReady = shizukuReady,
      rootReady = rootReady,
      deepTelemetry = deepTelemetry,
      onRequestShizukuPermission = onRequestShizukuPermission,
      onRefreshPrivilegeState = onRefreshPrivilegeState,
      onRefreshRootStatus = onRefreshRootStatus,
      onToggleRootAdvancedWrites = onToggleRootAdvancedWrites,
      onApplyChargeLimit = onApplyChargeLimit,
      onScanRootOrphans = onScanRootOrphans,
      onDeleteRootOrphan = onDeleteRootOrphan,
      onApplyRootGovernor = onApplyRootGovernor,
    )
  }

  // 5. Sección agrupada calma: Personalización y alertas
  item(key = "health_appearance_alerts", contentType = "calm_group") {
    HealthPersonalizationAndAlertsGroup(
      snapshot = snapshot,
      alertConfig = alertConfig,
      onUpdateAlertConfig = onUpdateAlertConfig,
    )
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
          else {
            PrivilegeVisualPolicy.accentColorForGovernanceTier(
              tier = governance.activeTier,
              fallbackPrimary = MaterialTheme.colorScheme.primary,
              semantic = nextToolsSemanticColors(),
            )
          }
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
