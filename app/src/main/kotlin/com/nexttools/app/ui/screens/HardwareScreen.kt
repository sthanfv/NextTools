package com.nexttools.app.ui.screens

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nexttools.app.domain.insights.DeviceHealthRemediationEngine
import com.nexttools.app.domain.insights.HealthCureAction
import com.nexttools.app.domain.insights.HumanInsightsEngine
import com.nexttools.app.domain.model.AppStorageSummary
import com.nexttools.app.domain.model.DeepBatteryReport
import com.nexttools.app.domain.model.DeviceCapabilitiesSnapshot
import com.nexttools.app.domain.model.DuplicateScanReport
import com.nexttools.app.domain.model.GameBoosterState
import com.nexttools.app.domain.model.GovernanceStatus
import com.nexttools.app.domain.model.HardwareCheckState
import com.nexttools.app.domain.model.HardwareChecklistReport
import com.nexttools.app.domain.model.HardwareSnapshot
import com.nexttools.app.domain.model.LocalAlertConfig
import com.nexttools.app.domain.model.ManagedAppItem
import com.nexttools.app.domain.model.NetworkSnapshot
import com.nexttools.app.domain.model.PowerRootStatus
import com.nexttools.app.domain.model.PrivilegeBridgeState
import com.nexttools.app.domain.model.SecurityAuditReport
import com.nexttools.app.domain.model.SecurityRiskLevel
import com.nexttools.app.domain.model.SoundMeterSnapshot
import com.nexttools.app.domain.model.StorageCleanCandidate
import com.nexttools.app.domain.model.StorageCleanReport
import com.nexttools.app.data.security.SafeBatchRestrictionPlan
import com.nexttools.app.ui.components.AdaptiveScreenContainer
import com.nexttools.app.ui.components.CircularRevealPolicy
import com.nexttools.app.ui.components.GlassSegmentedControl
import com.nexttools.app.ui.components.HardwareCheckDialog
import com.nexttools.app.ui.components.LiquidGlassBackground
import com.nexttools.app.domain.governance.QuickProfileBindings
import com.nexttools.app.ui.components.adaptiveListContentPadding
import com.nexttools.app.ui.components.circularRevealOnKeyChange
import com.nexttools.app.ui.theme.NextToolsSpacing
import com.nexttools.app.ui.theme.NextToolsTheme

private val HardwareSubTabs = listOf("Salud", "Escudo", "Limpieza", "Ficha")

/**
 * Pestaña 1 (Mi Equipo — v2.0.0) dividida en 4 sub-secciones limpias y modulares (< 200 líneas):
 * 0 = Salud | 1 = Escudo (Antivirus APK) | 2 = Limpieza y Juegos | 3 = Ficha y GPU.
 */
@Composable
fun HardwareScreen(
  snapshot: HardwareSnapshot,
  governance: GovernanceStatus,
  installedApps: List<ManagedAppItem>,
  batteryTempHistory: List<Float> = emptyList(),
  batteryPowerHistory: List<Float> = emptyList(),
  alertConfig: LocalAlertConfig = LocalAlertConfig(),
  deviceCapabilities: DeviceCapabilitiesSnapshot = DeviceCapabilitiesSnapshot(),
  storageCleanReport: StorageCleanReport = StorageCleanReport(),
  duplicateScanReport: DuplicateScanReport = DuplicateScanReport(),
  appStorageSummary: AppStorageSummary = AppStorageSummary(),
  privilegeState: PrivilegeBridgeState = PrivilegeBridgeState(),
  deepBatteryReport: DeepBatteryReport = DeepBatteryReport(),
  isRunningDeepBattery: Boolean = false,
  powerRootStatus: PowerRootStatus = PowerRootStatus(),
  isRunningPowerRoot: Boolean = false,
  securityAuditReport: SecurityAuditReport = SecurityAuditReport(),
  gameBoosterState: GameBoosterState = GameBoosterState(),
  proximityCm: Float? = null,
  hasProximitySensor: Boolean = true,
  isEarpieceTesting: Boolean = false,
  soundMeter: SoundMeterSnapshot = SoundMeterSnapshot(),
  hardwareChecklist: HardwareChecklistReport = HardwareChecklistReport(),
  externalHardwareCheckOpen: Boolean = false,
  requestedSubTab: Int? = null,
  requestedSubTabNonce: Long = 0L,
  onOptimizeMemoryClick: () -> Unit,
  onSelectCpuProfile: (String) -> Unit,
  onStopAppClick: (String) -> Unit,
  onOpenAppDetailsClick: (String) -> Unit = onStopAppClick,
  onFreezeOrAdbAppClick: (String) -> Unit = {},
  onRestrictBackgroundClick: (String) -> Unit = {},
  onRestrictBackgroundBatchClick: (SafeBatchRestrictionPlan) -> Unit = {},
  onRestoreAppClick: (String) -> Unit = {},
  onUninstallAppClick: (String) -> Unit,
  onRefreshAppsClick: () -> Unit,
  onResumeRefreshApps: () -> Unit = onRefreshAppsClick,
  onOpenUsageAccessSettings: () -> Unit = {},
  onStartSecurityAudit: (Boolean) -> Unit = {},
  onCancelSecurityAudit: () -> Unit = {},
  onPickExternalApkClick: () -> Unit = {},
  onInstallExternalApkClick: () -> Unit = {},
  onClearExternalApkAudit: () -> Unit = {},
  onToggleWifiLowLatency: (Boolean) -> Unit = {},
  onOpenDoNotDisturb: () -> Unit = {},
  onOptimizeGamePackage: (String) -> Unit = {},
  onPickStorageFolderClick: () -> Unit = {},
  onCancelStorageScan: () -> Unit = {},
  onDeleteStorageCandidate: (StorageCleanCandidate) -> Unit = {},
  onCleanSafeJunkClick: () -> Unit = {},
  onSaveSnapshotClick: () -> Unit,
  onRunStereoTest: () -> Unit = {},
  onRunEarpieceTest: () -> Unit = {},
  onTestVibration: () -> Unit = {},
  onToggleMicrophoneTest: () -> Unit = {},
  onHardwareCheckModalChange: (Boolean) -> Unit = {},
  onUpdateCheckItem: (String, HardwareCheckState) -> Unit = { _, _ -> },
  onSaveChecklist: () -> Unit = {},
  onUpdateAlertConfig: (LocalAlertConfig) -> Unit = {},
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
  quickProfile: QuickProfileBindings = QuickProfileBindings(),
  networkSnapshot: NetworkSnapshot = NetworkSnapshot(),
  onOpenNetworkStatus: () -> Unit = {},
  onNavigateToTool: ((com.nexttools.app.ui.components.QuickToolCatalogItem) -> Unit)? = null,
  onSubTabChanged: (Int) -> Unit = {},
  onNotifyMessage: (String) -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val summary = remember(snapshot) { HumanInsightsEngine.evaluateDevice(snapshot) }
  val activeAlerts =
    remember(snapshot, alertConfig) { HumanInsightsEngine.evaluateLocalAlerts(snapshot, alertConfig) }

  var subTab by rememberSaveable { mutableIntStateOf(0) }
  val listState = rememberLazyListState()
  LaunchedEffect(requestedSubTabNonce) {
    if (requestedSubTab != null && requestedSubTabNonce > 0L) {
      subTab = requestedSubTab.coerceIn(0, 3)
    }
  }
  var pendingMaintenanceScrollIndex by rememberSaveable { mutableIntStateOf(0) }
  LaunchedEffect(subTab) {
    onSubTabChanged(subTab)
    if (subTab == 3) deepTelemetry.onEnsureExtendedSpecsLoaded()
    if (subTab == 2 && pendingMaintenanceScrollIndex > 0) {
      val targetIndex = pendingMaintenanceScrollIndex
      pendingMaintenanceScrollIndex = 0
      listState.scrollToItem(targetIndex)
    } else if (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0) {
      listState.scrollToItem(0)
    }
  }
  val securityFindings =
    remember(securityAuditReport.items) {
      securityAuditReport.items.filter { it.riskLevel != SecurityRiskLevel.SEGURO || it.riskReasons.isNotEmpty() }
    }
  val healthCurePlan =
    remember(snapshot, alertConfig, securityFindings.size, appStorageSummary.totalCacheBytes, governance.activeTier) {
      DeviceHealthRemediationEngine.buildPlan(
        hw = snapshot,
        alertConfig = alertConfig,
        securityFindingsCount = securityFindings.size,
        recoverableCacheBytes = appStorageSummary.totalCacheBytes,
        activeTier = governance.activeTier,
      )
    }
  var showAllApps by rememberSaveable { mutableStateOf(false) }
  var appSearchQuery by rememberSaveable { mutableStateOf("") }
  var appFilterMode by rememberSaveable { mutableIntStateOf(0) }
  var securityOnlyFindings by rememberSaveable { mutableStateOf(false) }
  var showHardwareCheckModal by rememberSaveable { mutableStateOf(false) }
  LaunchedEffect(showHardwareCheckModal) {
    if (showHardwareCheckModal && !externalHardwareCheckOpen) onHardwareCheckModalChange(true)
  }

  val lifecycleOwner = LocalLifecycleOwner.current
  DisposableEffect(lifecycleOwner) {
    var hasPaused = false
    val observer = LifecycleEventObserver { _, event ->
      when (event) {
        Lifecycle.Event.ON_PAUSE -> hasPaused = true
        Lifecycle.Event.ON_RESUME ->
          if (hasPaused) {
            hasPaused = false
            onResumeRefreshApps()
          }
        else -> Unit
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  val filteredApps =
    remember(installedApps, appSearchQuery, appFilterMode) {
      val query = appSearchQuery.trim()
      val base =
        installedApps.filter { app ->
          val matchesType =
            when (appFilterMode) {
              0 -> !app.isSystemApp
              1 -> app.isSystemApp || app.isBloatwareCandidate
              else -> true
            }
          val matchesQuery =
            query.isEmpty() ||
              app.appName.contains(query, ignoreCase = true) ||
              app.packageName.contains(query, ignoreCase = true)
          matchesType && matchesQuery
        }
      if (appFilterMode == 3) base.sortedByDescending { it.cacheBytes } else base
    }

  val friendlyDeviceName =
    snapshot.commercialName.ifBlank {
      "${snapshot.deviceManufacturer} ${snapshot.deviceModel}".trim().ifEmpty { "Mi Equipo" }
    }

  if (showHardwareCheckModal || externalHardwareCheckOpen) {
    HardwareCheckDialog(
      isStereoTesting = governance.isStereoTesting,
      isEarpieceTesting = isEarpieceTesting,
      hasProximitySensor = hasProximitySensor,
      proximityCm = proximityCm,
      soundMeter = soundMeter,
      checklist = hardwareChecklist,
      onRunStereoTest = onRunStereoTest,
      onRunEarpieceTest = onRunEarpieceTest,
      onTestVibration = onTestVibration,
      onToggleMicrophoneTest = onToggleMicrophoneTest,
      onUpdateCheckItem = onUpdateCheckItem,
      onSaveChecklist = onSaveChecklist,
      onDismiss = {
        showHardwareCheckModal = false
        onHardwareCheckModalChange(false)
      },
    )
  }

  AdaptiveScreenContainer(modifier = modifier) { isTablet ->
    LazyColumn(
      state = listState,
      modifier =
        Modifier
          .fillMaxSize()
          .circularRevealOnKeyChange(
            revealKey = subTab,
            origin = CircularRevealPolicy.resolveTabOrigin(subTab, HardwareSubTabs.size, yFraction = 0.04f),
          ),
      contentPadding = adaptiveListContentPadding(),
      verticalArrangement = Arrangement.spacedBy(NextToolsSpacing.sectionGap),
    ) {
      item(key = "hw_subtabs", contentType = "segmented_control") {
        GlassSegmentedControl(
          options = HardwareSubTabs,
          selectedIndex = subTab,
          onSelect = { subTab = it },
        )
      }

      when (subTab) {
        0 ->
          hardwareHealthItems(
            isTablet = isTablet,
            friendlyDeviceName = friendlyDeviceName,
            snapshot = snapshot,
            summary = summary,
            activeAlerts = activeAlerts,
            governance = governance,
            deviceCapabilities = deviceCapabilities,
            batteryTempHistory = batteryTempHistory,
            batteryPowerHistory = batteryPowerHistory,
            alertConfig = alertConfig,
            privilegeState = privilegeState,
            deepBatteryReport = deepBatteryReport,
            isRunningDeepBattery = isRunningDeepBattery,
            powerRootStatus = powerRootStatus,
            isRunningPowerRoot = isRunningPowerRoot,
            onOptimizeMemoryClick = onOptimizeMemoryClick,
            onSaveSnapshotClick = onSaveSnapshotClick,
            onOpenHardwareCheck = {
              showHardwareCheckModal = true
              onHardwareCheckModalChange(true)
            },
            onUpdateAlertConfig = onUpdateAlertConfig,
            onRequestShizukuPermission = onRequestShizukuPermission,
            onRefreshPrivilegeState = onRefreshPrivilegeState,
            onRunDeepBatteryAudit = onRunDeepBatteryAudit,
            onRefreshRootStatus = onRefreshRootStatus,
            onToggleRootAdvancedWrites = onToggleRootAdvancedWrites,
            onApplyChargeLimit = onApplyChargeLimit,
            onScanRootOrphans = onScanRootOrphans,
            onDeleteRootOrphan = onDeleteRootOrphan,
            onApplyRootGovernor = onApplyRootGovernor,
            onOpenPowerMonitor = onOpenPowerMonitor,
            deepTelemetry = deepTelemetry,
            healthCurePlan = healthCurePlan,
            networkSnapshot = networkSnapshot,
            securityFindingsCount = securityFindings.size,
            onOpenNetworkStatus = onOpenNetworkStatus,
            quickProfile = quickProfile,
            onExecuteCureAction = { action ->
              when (action) {
                HealthCureAction.OPTIMIZE_MEMORY -> onOptimizeMemoryClick()
                HealthCureAction.OPEN_POWER_MONITOR -> onOpenPowerMonitor()
                HealthCureAction.OPEN_CLEANER_APPS -> {
                  appSearchQuery = ""; appFilterMode = 0; pendingMaintenanceScrollIndex = 3; subTab = 2
                }
                HealthCureAction.OPEN_CLEANER_STORAGE -> {
                  appSearchQuery = ""; appFilterMode = 3; pendingMaintenanceScrollIndex = 2; subTab = 2
                }
                HealthCureAction.OPEN_SECURITY_SHIELD -> {
                  securityOnlyFindings = securityFindings.isNotEmpty(); subTab = 1
                }
                HealthCureAction.OPEN_BATTERY_SAVER -> {
                  runCatching {
                    context.startActivity(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                  }.onFailure {
                    runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                  }
                }
              }
            },
          )

        1 -> {
          val secPrivileged =
            (privilegeState.shizukuBinderAlive && privilegeState.shizukuPermissionGranted) ||
              governance.hasRootAccess ||
              powerRootStatus.rootGranted
          hardwareSecurityItems(
            context = context,
            report = securityAuditReport,
            findingsList = securityFindings,
            offlineModeEnabled = alertConfig.offlineModeEnabled,
            onlyFindings = securityOnlyFindings,
            onToggleOnlyFindings = { securityOnlyFindings = it },
            onStartSecurityAudit = onStartSecurityAudit,
            onCancelSecurityAudit = onCancelSecurityAudit,
            onPickExternalApkClick = onPickExternalApkClick,
            onInstallExternalApkClick = onInstallExternalApkClick,
            onClearExternalApkAudit = onClearExternalApkAudit,
            onOpenAppDetailsClick = onOpenAppDetailsClick,
            onUninstallAppClick = onUninstallAppClick,
            privilegedReady = secPrivileged,
            onRestrictBackgroundClick = onRestrictBackgroundClick,
            onRestrictBackgroundBatchClick = onRestrictBackgroundBatchClick,
            onNotify = onNotifyMessage,
          )
        }

        2 -> {
          val shizukuReady = privilegeState.shizukuBinderAlive && privilegeState.shizukuPermissionGranted
          val privilegedReady = shizukuReady || governance.hasRootAccess || powerRootStatus.rootGranted
          hardwareMaintenanceItems(
            isTablet = isTablet,
            governance = governance,
            gameBoosterState = gameBoosterState,
            quickProfile = quickProfile,
            storageCleanReport = storageCleanReport,
            duplicateScanReport = duplicateScanReport,
            appStorageSummary = appStorageSummary,
            privilegedReady = privilegedReady,
            installedApps = installedApps,
            filteredApps = filteredApps,
            appSearchQuery = appSearchQuery,
            appFilterMode = appFilterMode,
            showAllApps = showAllApps,
            onAppSearchChange = { appSearchQuery = it },
            onAppFilterChange = { appFilterMode = it },
            onToggleShowAllApps = { showAllApps = !showAllApps },
            onToggleWifiLowLatency = onToggleWifiLowLatency,
            onOpenDoNotDisturb = onOpenDoNotDisturb,
            onOptimizeGamePackage = onOptimizeGamePackage,
            onOpenUsageAccessSettings = onOpenUsageAccessSettings,
            onPickStorageFolderClick = onPickStorageFolderClick,
            onCancelStorageScan = onCancelStorageScan,
            onDeleteStorageCandidate = onDeleteStorageCandidate,
            onCleanSafeJunkClick = onCleanSafeJunkClick,
            onStopAppClick = onStopAppClick,
            onOpenAppDetailsClick = onOpenAppDetailsClick,
            onFreezeOrAdbAppClick = onFreezeOrAdbAppClick,
            onRestrictBackgroundClick = onRestrictBackgroundClick,
            onRestoreAppClick = onRestoreAppClick,
            onUninstallAppClick = onUninstallAppClick,
            onRefreshAppsClick = onRefreshAppsClick,
          )
        }

        else ->
          hardwareSpecsItems(
            isTablet = isTablet,
            snapshot = snapshot,
            governance = governance,
            deviceCapabilities = deviceCapabilities,
            deepTelemetry = deepTelemetry,
            onNavigateToTool = onNavigateToTool,
            onNotifyMessage = onNotifyMessage,
          )
      }
    }
  }
}

@Preview(showBackground = true)
@Composable
private fun HardwareScreenPreview() {
  NextToolsTheme(dynamicColor = false) {
    LiquidGlassBackground {
      HardwareScreen(
        snapshot = HardwareSnapshot(deviceManufacturer = "Xiaomi", commercialName = "Xiaomi Redmi Note 10 Pro", batteryPercent = 80),
        governance = GovernanceStatus(),
        installedApps = emptyList(),
        onOptimizeMemoryClick = {},
        onSelectCpuProfile = {},
        onStopAppClick = {},
        onUninstallAppClick = {},
        onRefreshAppsClick = {},
        onSaveSnapshotClick = {},
      )
    }
  }
}
