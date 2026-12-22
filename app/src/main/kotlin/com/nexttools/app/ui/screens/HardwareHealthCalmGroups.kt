package com.nexttools.app.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nexttools.app.domain.model.HardwareSnapshot
import com.nexttools.app.domain.model.LocalAlertConfig
import com.nexttools.app.domain.model.PowerRootStatus
import com.nexttools.app.domain.model.PrivilegeBridgeState
import com.nexttools.app.ui.components.CalmExpandableRow
import com.nexttools.app.ui.components.CalmGroupDivider
import com.nexttools.app.ui.components.CalmGroupedCard
import com.nexttools.app.ui.components.CalmSectionHeader
import com.nexttools.app.ui.components.LiveSparklineCanvas
import com.nexttools.app.ui.theme.LocalThemeStateHolder
import com.nexttools.app.ui.theme.nextToolsSemanticColors

/**
 * Fila expandible de gráficas en vivo (potencia y temperatura de batería) dentro de Energía y estado.
 */
@Composable
internal fun HealthLiveSparklinesRow(
  snapshot: HardwareSnapshot,
  batteryPowerHistory: List<Float>,
  batteryTempHistory: List<Float>,
  tempMain: String,
) {
  CalmGroupDivider()
  CalmExpandableRow(
    title = "Gráficas en vivo",
    subtitle = "Cambios de potencia (W) y temperatura (°C)",
    summaryBadge = tempMain,
    initialExpanded = false,
  ) {
    val semantic = nextToolsSemanticColors()
    LiveSparklineCanvas(
      label = if (snapshot.batteryCharging) "Potencia de Carga" else "Consumo Instantáneo",
      samples = batteryPowerHistory,
      unit = "W",
      lineColor = semantic.accentCyan,
      minBound = 0f,
    )
    Spacer(modifier = Modifier.height(12.dp))
    LiveSparklineCanvas(
      label = "Temperatura Batería",
      samples = batteryTempHistory,
      unit = "°C",
      lineColor = semantic.warning,
      minBound = 20f,
      maxBound = 48f,
    )
  }
}

/**
 * Sección calma agrupada "Privilegios y diagnóstico avanzado" dentro de Mi Equipo → Salud.
 */
@Composable
internal fun HealthPrivilegeAndDiagnosticsGroup(
  privilegeState: PrivilegeBridgeState,
  powerRootStatus: PowerRootStatus,
  isRunningPowerRoot: Boolean,
  shizukuReady: Boolean,
  rootReady: Boolean,
  deepTelemetry: DeepTelemetryBindings,
  onRequestShizukuPermission: () -> Unit,
  onRefreshPrivilegeState: () -> Unit,
  onRefreshRootStatus: () -> Unit,
  onToggleRootAdvancedWrites: (Boolean) -> Unit,
  onApplyChargeLimit: (Int) -> Unit,
  onScanRootOrphans: () -> Unit,
  onDeleteRootOrphan: (String) -> Unit,
  onApplyRootGovernor: (String) -> Unit,
) {
  Column(modifier = Modifier.fillMaxWidth()) {
    CalmSectionHeader("Privilegios y diagnóstico avanzado")
    Spacer(modifier = Modifier.height(6.dp))
    CalmGroupedCard {
      PrivilegeCenterCard(
        privilegeState = privilegeState,
        powerRootStatus = powerRootStatus,
        isRunningPowerRoot = isRunningPowerRoot,
        onRequestShizukuPermission = onRequestShizukuPermission,
        onRefreshPrivilegeState = onRefreshPrivilegeState,
        onRefreshRootStatus = onRefreshRootStatus,
        onOpenRootManager = deepTelemetry.onOpenRootManager,
        embeddedInGroup = true,
      )
      if (powerRootStatus.isPowerBuild) {
        CalmGroupDivider()
        PowerRootControlCard(
          status = powerRootStatus,
          isBusy = isRunningPowerRoot,
          onRefreshRoot = onRefreshRootStatus,
          onOpenRootManager = deepTelemetry.onOpenRootManager,
          onToggleAdvancedWrites = onToggleRootAdvancedWrites,
          onApplyChargeLimit = onApplyChargeLimit,
          onScanOrphans = onScanRootOrphans,
          onDeleteOrphan = onDeleteRootOrphan,
          onApplyGovernor = onApplyRootGovernor,
          embeddedInGroup = true,
        )
      }
      CalmGroupDivider()
      ShizukuDeepSystemCard(
        report = deepTelemetry.shizukuDeepReport,
        isRunning = deepTelemetry.isRunningShizukuDeep,
        shizukuReady = shizukuReady,
        rootReady = rootReady,
        onRunAudit = deepTelemetry.onRunShizukuDeepAudit,
        onStopProcess = deepTelemetry.onStopTelemetryProcess,
        onRestrictProcess = deepTelemetry.onRestrictTelemetryProcess,
        embeddedInGroup = true,
      )
      if (deepTelemetry.rootDeepTelemetryReport.isPowerBuild) {
        CalmGroupDivider()
        RootDeepTelemetryCard(
          report = deepTelemetry.rootDeepTelemetryReport,
          isRunning = deepTelemetry.isRunningRootDeep,
          onRunAudit = deepTelemetry.onRunRootDeepTelemetry,
          embeddedInGroup = true,
        )
      }
    }
  }
}

/**
 * Sección calma agrupada "Personalización y alertas" dentro de Mi Equipo → Salud.
 */
@Composable
internal fun HealthPersonalizationAndAlertsGroup(
  snapshot: HardwareSnapshot,
  alertConfig: LocalAlertConfig,
  onUpdateAlertConfig: (LocalAlertConfig) -> Unit,
) {
  val activeThemeUi = LocalThemeStateHolder.current.uiState
  val activeThemeLabel =
    if (activeThemeUi.isDarkTheme && activeThemeUi.amoledBlackEnabled) "${activeThemeUi.preference.label} • AMOLED"
    else activeThemeUi.preference.label
  Column(modifier = Modifier.fillMaxWidth()) {
    CalmSectionHeader("Personalización y alertas")
    Spacer(modifier = Modifier.height(6.dp))
    CalmGroupedCard {
      CalmExpandableRow(
        title = "Apariencia y alertas",
        subtitle = "Tema Claro/Oscuro, AMOLED, colores dinámicos y avisos",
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
}
