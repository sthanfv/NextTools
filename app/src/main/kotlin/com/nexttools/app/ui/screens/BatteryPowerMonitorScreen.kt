package com.nexttools.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nexttools.app.data.hardware.BatteryHistorySample
import com.nexttools.app.data.hardware.PowerConsumptionMonitorEngine
import com.nexttools.app.domain.model.BackgroundWakeupItem
import com.nexttools.app.domain.model.DeepSleepStats
import com.nexttools.app.domain.model.HardwareSnapshot
import com.nexttools.app.domain.model.PowerConsumptionReport
import com.nexttools.app.domain.model.PowerDrainSeverity
import com.nexttools.app.domain.model.WakeupSourceKind
import com.nexttools.app.ui.components.AdaptiveScreenContainer
import com.nexttools.app.ui.components.CircularRevealPolicy
import com.nexttools.app.ui.components.GlassSegmentedControl
import com.nexttools.app.ui.components.LiquidGlassBackground
import com.nexttools.app.ui.components.NextToolsIcons
import com.nexttools.app.ui.components.TactileFeedbackType
import com.nexttools.app.ui.components.TactileIconButton
import com.nexttools.app.ui.components.circularRevealOnKeyChange
import com.nexttools.app.ui.theme.NextToolsSpacing
import com.nexttools.app.ui.theme.NextToolsTheme

private val PowerMonitorSections = listOf("Resumen", "Segundo plano", "Procesador")

/**
 * Pantalla dedicada de monitoreo de batería, consumo eléctrico, actividad que impide el reposo
 * y uso del procesador núcleo por núcleo.
 *
 * Permite auditar de forma clara y en español cotidiano qué consume energía, cuánto tiempo
 * descansa el teléfono en reposo profundo y qué aplicaciones conviene limitar o detener.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BatteryPowerMonitorScreen(
  snapshot: HardwareSnapshot,
  report: PowerConsumptionReport,
  batteryPowerHistory: List<Float> = emptyList(),
  batteryTempHistory: List<Float> = emptyList(),
  cpuLoadHistory: List<Float> = emptyList(),
  batteryHistorySamples: List<BatteryHistorySample> = emptyList(),
  shizukuReady: Boolean = false,
  onNavigateBack: () -> Unit,
  onRunAudit: () -> Unit,
  onRecordBatterySampleNow: () -> Unit = {},
  onStopAppClick: (String) -> Unit = {},
  onRestrictBackgroundClick: (String) -> Unit = {},
  onOpenUsageAccessSettings: () -> Unit = {},
  onRequestShizukuPermission: () -> Unit = {},
  onOpenBatterySaverSettings: () -> Unit = {},
  onOpenBatteryOptimizationSettings: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  var selectedSection by rememberSaveable { mutableIntStateOf(0) }
  var backgroundFilter by rememberSaveable { mutableIntStateOf(0) }
  var stoppedPackages by rememberSaveable { mutableStateOf(emptyList<String>()) }
  var restrictedPackages by rememberSaveable { mutableStateOf(emptyList<String>()) }
  val runFreshAudit = {
    stoppedPackages = emptyList()
    restrictedPackages = emptyList()
    onRunAudit()
  }
  val listState = rememberLazyListState()
  LaunchedEffect(selectedSection) {
    if (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0) {
      listState.scrollToItem(0)
    }
  }

  // Lanza una primera auditoría automática al abrir la pantalla si aún no existe un reporte previo.
  LaunchedEffect(Unit) {
    if (report.lastAuditedEpochMs == 0L && !report.isAuditing) {
      onRunAudit()
    }
  }

  val liveCpuCores =
    remember(snapshot.coreFrequenciesMhz, snapshot.coreMaxFrequenciesMhz, report.cpuCores) {
      val fromSnapshot =
        PowerConsumptionMonitorEngine.buildCpuCoreSnapshots(
          currentMhz = snapshot.coreFrequenciesMhz,
          maxMhz = snapshot.coreMaxFrequenciesMhz,
        )
      if (fromSnapshot.isNotEmpty()) fromSnapshot else report.cpuCores
    }

  val filteredWakeups =
    remember(report.wakeupItems, backgroundFilter) {
      when (backgroundFilter) {
        1 -> report.wakeupItems.filter { it.severity == PowerDrainSeverity.ALTO }
        2 -> report.wakeupItems.filter { it.sourceKind == WakeupSourceKind.ACTIVE_WAKELOCK }
        else -> report.wakeupItems
      }
    }

  val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
  val listPadding =
    remember(navBarBottom) {
      PaddingValues(
        start = NextToolsSpacing.screenHorizontal,
        top = NextToolsSpacing.screenTop,
        end = NextToolsSpacing.screenHorizontal,
        bottom = navBarBottom + 28.dp,
      )
    }

  Scaffold(
    modifier = modifier.fillMaxSize(),
    containerColor = Color.Transparent,
    topBar = {
      TopAppBar(
        title = {
          Column {
            Text(
              text = "Monitor de Batería y Energía",
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.Bold,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = if (report.isAuditing) "Analizando consumo y reposo..." else report.batteryDrainVerdict,
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        },
        navigationIcon = {
          TactileIconButton(
            onClick = onNavigateBack,
            hapticType = TactileFeedbackType.CLICK,
          ) {
            Icon(
              imageVector = NextToolsIcons.ArrowBack,
              contentDescription = "Volver",
            )
          }
        },
        actions = {
          TactileIconButton(
            onClick = runFreshAudit,
            enabled = !report.isAuditing,
            hapticType = TactileFeedbackType.CONFIRM,
          ) {
            Icon(
              imageVector = NextToolsIcons.Refresh,
              contentDescription = "Actualizar auditoría",
            )
          }
        },
        colors =
          TopAppBarDefaults.topAppBarColors(
            containerColor = Color.Transparent,
            scrolledContainerColor = Color.Transparent,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
          ),
      )
    },
  ) { innerPadding ->
    AdaptiveScreenContainer(modifier = Modifier.padding(top = innerPadding.calculateTopPadding())) { isTablet ->
      LazyColumn(
        state = listState,
        modifier =
          Modifier
            .fillMaxSize()
            .circularRevealOnKeyChange(
              revealKey = selectedSection,
              origin = CircularRevealPolicy.resolveTabOrigin(selectedSection, PowerMonitorSections.size, yFraction = 0.04f),
            ),
        contentPadding = listPadding,
        verticalArrangement = Arrangement.spacedBy(NextToolsSpacing.sectionGap),
      ) {
        item(key = "power_sections", contentType = "segmented_control") {
          GlassSegmentedControl(
            options = PowerMonitorSections,
            selectedIndex = selectedSection,
            onSelect = { selectedSection = it },
          )
        }

        when (selectedSection) {
          0 ->
            powerMonitorOverviewItems(
              isTablet = isTablet,
              snapshot = snapshot,
              report = report,
              batteryPowerHistory = batteryPowerHistory,
              batteryTempHistory = batteryTempHistory,
              cpuLoadHistory = cpuLoadHistory,
              batteryHistorySamples = batteryHistorySamples,
              onRunAudit = onRunAudit,
              onRecordBatterySampleNow = onRecordBatterySampleNow,
              onOpenBatterySaverSettings = onOpenBatterySaverSettings,
              onGoToBackgroundTab = { selectedSection = 1 },
              onGoToCpuTab = { selectedSection = 2 },
            )

          1 ->
            powerMonitorBackgroundItems(
              report = report,
              filteredItems = filteredWakeups,
              selectedFilter = backgroundFilter,
              shizukuReady = shizukuReady,
              stoppedPackages = stoppedPackages.toSet(),
              restrictedPackages = restrictedPackages.toSet(),
              onSelectFilter = { backgroundFilter = it },
              onRunAudit = runFreshAudit,
              onOpenUsageAccessSettings = onOpenUsageAccessSettings,
              onRequestShizukuPermission = onRequestShizukuPermission,
              onOpenBatteryOptimizationSettings = onOpenBatteryOptimizationSettings,
              onStopAppClick = { pkg ->
                if (pkg !in stoppedPackages) stoppedPackages = stoppedPackages + pkg
                onStopAppClick(pkg)
              },
              onRestrictBackgroundClick = { pkg ->
                if (pkg !in restrictedPackages) restrictedPackages = restrictedPackages + pkg
                onRestrictBackgroundClick(pkg)
              },
            )

          else ->
            powerMonitorCpuItems(
              snapshot = snapshot,
              report = report,
              cpuCores = liveCpuCores,
              cpuLoadHistory = cpuLoadHistory,
            )
        }
      }
    }
  }
}

@Preview(showBackground = true)
@Composable
private fun BatteryPowerMonitorScreenPreview() {
  NextToolsTheme(dynamicColor = false) {
    LiquidGlassBackground {
      BatteryPowerMonitorScreen(
        snapshot =
          HardwareSnapshot(
            batteryPercent = 76,
            batteryPowerWatts = 2.8f,
            batteryCurrentMa = -680,
            batteryTempCelsius = 33.4f,
            batteryEtaLabel = "~7 h restantes",
            estimatedCpuLoadPercent = 34f,
            totalCores = 8,
            coreFrequenciesMhz = listOf(1200, 1200, 1400, 1400, 1800, 1800, 2100, 2400),
            coreMaxFrequenciesMhz = listOf(1800, 1800, 1800, 1800, 2400, 2400, 2400, 2800),
          ),
        report =
          PowerConsumptionReport(
            batteryDrainVerdict = "Actividad moderada en segundo plano",
            drainSeverity = PowerDrainSeverity.MODERADO,
            deepSleepStats = DeepSleepStats(totalMinutes = 180, deepSleepMinutes = 112, awakeMinutes = 68, deepSleepPercent = 62),
            cpuOverallLoadPercent = 34f,
            cpuProfileLabel = "Equilibrado",
            wakeupItems =
              listOf(
                BackgroundWakeupItem(
                  appName = "Red Social",
                  packageName = "com.example.social",
                  sourceKind = WakeupSourceKind.ACTIVE_WAKELOCK,
                  countOrDurationLabel = "2 bloqueos activos ahora",
                  severity = PowerDrainSeverity.ALTO,
                  impactSummary = "Mantiene el procesador despierto aunque apagues la pantalla.",
                ),
              ),
            activeWakelocksCount = 1,
            recommendations = listOf("Revisa la pestaña Segundo plano para limitar apps que impiden el reposo."),
            lastAuditedEpochMs = 1L,
          ),
        onNavigateBack = {},
        onRunAudit = {},
      )
    }
  }
}
