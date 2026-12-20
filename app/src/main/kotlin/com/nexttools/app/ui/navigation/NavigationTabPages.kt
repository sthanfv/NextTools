package com.nexttools.app.ui.navigation

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nexttools.app.core.share.IncomingShareIntentResolver
import com.nexttools.app.core.share.IncomingShareTarget
import com.nexttools.app.domain.model.FlashlightMode
import com.nexttools.app.ui.NextToolsTab
import com.nexttools.app.ui.NextToolsViewModel
import com.nexttools.app.ui.SubTabRequest
import com.nexttools.app.ui.components.QrHistoryBindings
import com.nexttools.app.ui.screens.BatteryPowerMonitorScreen
import com.nexttools.app.ui.screens.DeepTelemetryBindings
import com.nexttools.app.ui.screens.HardwareScreen
import com.nexttools.app.ui.screens.NetworkAdvancedToolsBindings
import com.nexttools.app.ui.screens.NetworkScreen
import com.nexttools.app.ui.screens.RecordsScreen
import com.nexttools.app.ui.screens.SensorsScreen
import com.nexttools.app.ui.viewmodel.HardwareMaintenanceViewModel
import com.nexttools.app.ui.viewmodel.NetworkDiagnosticsViewModel
import com.nexttools.app.ui.viewmodel.PrivilegeAndPowerViewModel
import com.nexttools.app.ui.viewmodel.RecordsHistoryViewModel
import com.nexttools.app.ui.viewmodel.StorageAndSecurityViewModel
import com.nexttools.app.ui.viewmodel.ToolsSensorsViewModel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

/**
 * Página aislada para la pestaña Mi Equipo: recolecta únicamente los flujos de hardware,
 * gobernanza, seguridad y almacenamiento sin invalidar el contenedor raíz ni otras pestañas.
 */
@Composable
internal fun HardwareTabPage(
  viewModel: NextToolsViewModel,
  hardwareVm: HardwareMaintenanceViewModel,
  storageSecVm: StorageAndSecurityViewModel,
  toolsVm: ToolsSensorsViewModel,
  recordsVm: RecordsHistoryViewModel,
  hardwareCheckModalOpen: Boolean,
  subTabRequest: SubTabRequest?,
  onToggleAudioMeterOrRequestPermission: () -> Unit,
  haptic: () -> Unit, notify: (String) -> Unit,
  privilegeVm: PrivilegeAndPowerViewModel = viewModel(),
  onSubTabChanged: (Int) -> Unit = {},
) {
  val alertConfig by viewModel.alertConfig.collectAsStateWithLifecycle()
  val hardware by hardwareVm.hardwareState.collectAsStateWithLifecycle()
  val governance by hardwareVm.governanceState.collectAsStateWithLifecycle()
  val deviceCapabilities by hardwareVm.deviceCapabilities.collectAsStateWithLifecycle()
  val extendedTelemetry by hardwareVm.extendedTelemetry.collectAsStateWithLifecycle()
  val isRunningStorageSpeed by hardwareVm.isRunningStorageSpeedTest.collectAsStateWithLifecycle()
  val batteryTempHistory by hardwareVm.batteryTempHistory.collectAsStateWithLifecycle()
  val batteryPowerHistory by hardwareVm.batteryPowerHistory.collectAsStateWithLifecycle()
  val installedApps by hardwareVm.installedApps.collectAsStateWithLifecycle()
  val appStorageSummary by hardwareVm.appStorageSummary.collectAsStateWithLifecycle()
  val gameBoosterState by hardwareVm.gameBoosterState.collectAsStateWithLifecycle()
  val hardwareChecklist by hardwareVm.hardwareChecklist.collectAsStateWithLifecycle()

  val privilegeState by privilegeVm.privilegeState.collectAsStateWithLifecycle()
  val deepBatteryReport by privilegeVm.deepBatteryReport.collectAsStateWithLifecycle()
  val isRunningDeepBattery by privilegeVm.isRunningDeepBattery.collectAsStateWithLifecycle()
  val shizukuDeepReport by privilegeVm.shizukuDeepReport.collectAsStateWithLifecycle()
  val isRunningShizukuDeep by privilegeVm.isRunningShizukuDeep.collectAsStateWithLifecycle()
  val powerRootStatus by privilegeVm.powerRootStatus.collectAsStateWithLifecycle()
  val isRunningPowerRoot by privilegeVm.isRunningPowerRoot.collectAsStateWithLifecycle()
  val rootDeepReport by privilegeVm.rootDeepTelemetryReport.collectAsStateWithLifecycle()
  val isRunningRootDeep by privilegeVm.isRunningRootDeep.collectAsStateWithLifecycle()

  val securityAuditReport by storageSecVm.securityAuditReport.collectAsStateWithLifecycle()
  val storageCleanReport by storageSecVm.storageCleanReport.collectAsStateWithLifecycle()
  val duplicateScanReport by storageSecVm.duplicateScanReport.collectAsStateWithLifecycle()

  val isStereoTesting by toolsVm.isStereoTesting.collectAsStateWithLifecycle()
  val isEarpieceTesting by toolsVm.isEarpieceTesting.collectAsStateWithLifecycle()
  val soundMeter by toolsVm.soundMeterState.collectAsStateWithLifecycle()
  val proximityFlow =
    remember(toolsVm, hardwareCheckModalOpen) {
      if (hardwareCheckModalOpen) toolsVm.sensorsState.map { it.hasProximitySensor to it.proximityCm }.distinctUntilChanged()
      else flowOf(true to null)
    }
  val (hasProximitySensor, proximityCm) = proximityFlow.collectAsStateWithLifecycle(initialValue = true to null).value

  val effectiveGovernance = remember(governance, isStereoTesting) { governance.copy(isStereoTesting = isStereoTesting) }
  val pendingSharePayload by viewModel.pendingSharePayload.collectAsStateWithLifecycle()
  val storageTreeLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
      if (uri != null) storageSecVm.scanAuthorizedStorageTree(uri, notify)
    }
  val externalApkLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
    if (uri != null) storageSecVm.inspectExternalApkUri(uri, notify)
  }

  LaunchedEffect(pendingSharePayload?.nonce) {
    val payload = pendingSharePayload ?: return@LaunchedEffect
    if (payload.target != IncomingShareTarget.APK_ARCHIVE) return@LaunchedEffect
    viewModel.consumePendingShare(payload.nonce)
    payload.uriString?.takeIf { it.isNotBlank() }?.let { runCatching { Uri.parse(it) }.getOrNull() }?.let {
      storageSecVm.inspectExternalApkUri(it, notify)
    }
  }

  HardwareScreen(
    snapshot = hardware, governance = effectiveGovernance, installedApps = installedApps,
    batteryTempHistory = batteryTempHistory, batteryPowerHistory = batteryPowerHistory,
    alertConfig = alertConfig, deviceCapabilities = deviceCapabilities,
    storageCleanReport = storageCleanReport, duplicateScanReport = duplicateScanReport,
    appStorageSummary = appStorageSummary, privilegeState = privilegeState,
    deepBatteryReport = deepBatteryReport, isRunningDeepBattery = isRunningDeepBattery,
    powerRootStatus = powerRootStatus, isRunningPowerRoot = isRunningPowerRoot,
    securityAuditReport = securityAuditReport, gameBoosterState = gameBoosterState,
    proximityCm = proximityCm, hasProximitySensor = hasProximitySensor,
    isEarpieceTesting = isEarpieceTesting, soundMeter = soundMeter,
    hardwareChecklist = hardwareChecklist, externalHardwareCheckOpen = hardwareCheckModalOpen,
    requestedSubTab = subTabRequest?.takeIf { it.tab == NextToolsTab.HARDWARE }?.subTab,
    requestedSubTabNonce = subTabRequest?.takeIf { it.tab == NextToolsTab.HARDWARE }?.nonce ?: 0L,
    onOptimizeMemoryClick = { hardwareVm.runSafeMemoryOptimization(haptic, notify) },
    onSelectCpuProfile = { hardwareVm.applyCpuGovernorProfile(it, notify) },
    onStopAppClick = { hardwareVm.requestStopApp(it, notify) },
    onOpenAppDetailsClick = { hardwareVm.openAppDetailsSettings(it, notify) },
    onFreezeOrAdbAppClick = { hardwareVm.requestFreezeOrCopyAdb(it, notify) },
    onRestrictBackgroundClick = { hardwareVm.requestRestrictBackground(it, notify) },
    onRestoreAppClick = { hardwareVm.requestRestoreApp(it, notify) },
    onUninstallAppClick = { hardwareVm.requestUninstallApp(it, notify) },
    onRefreshAppsClick = hardwareVm::refreshInstalledApps,
    onResumeRefreshApps = { hardwareVm.refreshInstalledAppsIfNeeded(); privilegeVm.refreshPrivilegeState() },
    onOpenUsageAccessSettings = hardwareVm::openUsageAccessSettings,
    onStartSecurityAudit = { includeSys -> storageSecVm.runSecurityAudit(includeSys, notify) },
    onCancelSecurityAudit = { storageSecVm.cancelSecurityAudit(notify) },
    onPickExternalApkClick = {
      externalApkLauncher.launch(
        arrayOf(
          IncomingShareIntentResolver.MIME_ANDROID_APK, IncomingShareIntentResolver.MIME_APKM_BUNDLE,
          IncomingShareIntentResolver.MIME_XAPK_BUNDLE, "application/zip", "application/octet-stream",
        ),
      )
    },
    onInstallExternalApkClick = { storageSecVm.installAuditedExternalApk(notify) },
    onClearExternalApkAudit = storageSecVm::clearExternalApkAudit,
    onToggleWifiLowLatency = { enable -> hardwareVm.toggleWifiLowLatency(enable, haptic, notify) },
    onOpenDoNotDisturb = hardwareVm::openDoNotDisturbSettings,
    onOptimizeGamePackage = { pkg -> hardwareVm.optimizeGamePackage(pkg, notify) },
    onPickStorageFolderClick = { storageTreeLauncher.launch(null) },
    onCancelStorageScan = { storageSecVm.cancelStorageScan(notify) },
    onDeleteStorageCandidate = { cand -> storageSecVm.deleteStorageCandidate(cand, haptic, notify) },
    onCleanSafeJunkClick = { storageSecVm.cleanSafeJunkCategories(haptic, notify) },
    onSaveSnapshotClick = { recordsVm.saveFullSystemSnapshotToDb(toolsVm.sensorsState.value, toolsVm.gpsWeatherState.value, notify) },
    onRunStereoTest = { toolsVm.runStereoSpeakerTest(notify) },
    onRunEarpieceTest = { toolsVm.runEarpieceCallTest(notify) },
    onTestVibration = {
      toolsVm.runVibrationHardwareTest(
        onNotify = notify,
        onVerified = { ok ->
          val st = if (ok) com.nexttools.app.domain.model.HardwareCheckState.APROBADO else com.nexttools.app.domain.model.HardwareCheckState.REVISAR
          hardwareVm.updateHardwareCheckItem("Motor de Vibración", st)
        },
        onHardwareMissing = {
          hardwareVm.updateHardwareCheckItem("Motor de Vibración", com.nexttools.app.domain.model.HardwareCheckState.NO_COMPATIBLE)
        },
      )
    },
    onToggleMicrophoneTest = onToggleAudioMeterOrRequestPermission,
    onHardwareCheckModalChange = viewModel::setHardwareCheckModalOpen,
    onUpdateCheckItem = hardwareVm::updateHardwareCheckItem,
    onSaveChecklist = { hardwareVm.saveHardwareChecklistToDb(recordsVm::refreshRecords, notify) },
    onUpdateAlertConfig = viewModel::updateAlertConfig,
    onRequestShizukuPermission = { privilegeVm.requestShizukuPermission(notify) },
    onRefreshPrivilegeState = { privilegeVm.refreshPrivilegeState(notify) },
    onRunDeepBatteryAudit = { privilegeVm.runDeepBatteryAudit(hardware.batteryDesignCapacityMah, notify) },
    onRefreshRootStatus = { privilegeVm.refreshRootStatus(notify) },
    onApplyChargeLimit = { pct -> privilegeVm.applyChargeLimit(pct, notify) },
    onScanRootOrphans = { privilegeVm.scanRootOrphans(notify) },
    onDeleteRootOrphan = { path -> privilegeVm.deleteRootOrphan(path, notify) },
    onApplyRootGovernor = { gov -> privilegeVm.applyRootCpuGovernor(gov, notify) },
    onOpenPowerMonitor = { viewModel.setPowerMonitorOpen(true) },
    deepTelemetry =
      remember(extendedTelemetry, isRunningStorageSpeed, shizukuDeepReport, isRunningShizukuDeep, rootDeepReport, isRunningRootDeep) {
        DeepTelemetryBindings(
          extendedTelemetry = extendedTelemetry, isRunningStorageSpeedTest = isRunningStorageSpeed,
          shizukuDeepReport = shizukuDeepReport, isRunningShizukuDeep = isRunningShizukuDeep,
          rootDeepTelemetryReport = rootDeepReport, isRunningRootDeep = isRunningRootDeep,
          onEnsureExtendedSpecsLoaded = hardwareVm::ensureExtendedTelemetryLoaded,
          onRunStorageSpeedTest = { hardwareVm.runSafeStorageSpeedTest(notify) },
          onRunShizukuDeepAudit = { privilegeVm.runShizukuDeepAudit(notify) },
          onRunRootDeepTelemetry = { privilegeVm.runRootDeepTelemetry(notify) },
        )
      },
    onSubTabChanged = onSubTabChanged, onNotifyMessage = notify,
  )
}

/**
 * Página dedicada aislada para el Monitor de Batería, Consumo y Procesador.
 */
@Composable
internal fun BatteryPowerMonitorPage(
  hardwareVm: HardwareMaintenanceViewModel,
  privilegeVm: PrivilegeAndPowerViewModel,
  onNavigateBack: () -> Unit,
  notify: (String) -> Unit,
) {
  val hardware by hardwareVm.hardwareState.collectAsStateWithLifecycle()
  val batteryPowerHistory by hardwareVm.batteryPowerHistory.collectAsStateWithLifecycle()
  val batteryTempHistory by hardwareVm.batteryTempHistory.collectAsStateWithLifecycle()
  val cpuLoadHistory by hardwareVm.cpuLoadHistory.collectAsStateWithLifecycle()
  val batteryHistorySamples by privilegeVm.batteryHistorySamples.collectAsStateWithLifecycle()
  val report by privilegeVm.powerConsumptionReport.collectAsStateWithLifecycle()
  val privilegeState by privilegeVm.privilegeState.collectAsStateWithLifecycle()
  val powerRootStatus by privilegeVm.powerRootStatus.collectAsStateWithLifecycle()
  val lifecycleOwner = LocalLifecycleOwner.current
  var pendingSettingsRefresh by rememberSaveable { mutableStateOf(false) }

  LaunchedEffect(Unit) { privilegeVm.ensureBatteryHistoryLoaded() }

  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME && pendingSettingsRefresh) {
        pendingSettingsRefresh = false
        privilegeVm.runPowerConsumptionAudit(hardwareVm.hardwareState.value, notify, refreshPrivilegeFirst = true)
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  val shizukuReady = privilegeState.shizukuBinderAlive && privilegeState.shizukuPermissionGranted
  val privilegedReady = shizukuReady || powerRootStatus.rootGranted
  BatteryPowerMonitorScreen(
    snapshot = hardware, report = report, batteryPowerHistory = batteryPowerHistory,
    batteryTempHistory = batteryTempHistory, cpuLoadHistory = cpuLoadHistory,
    batteryHistorySamples = batteryHistorySamples, shizukuReady = privilegedReady,
    onNavigateBack = onNavigateBack, onRunAudit = { privilegeVm.runPowerConsumptionAudit(hardware, notify) },
    onRecordBatterySampleNow = { privilegeVm.recordBatteryHistoryPoint(hardware, force = true, onNotify = notify) },
    onStopAppClick = { pkg -> pendingSettingsRefresh = true; hardwareVm.requestStopApp(pkg, notify) },
    onRestrictBackgroundClick = { pkg -> pendingSettingsRefresh = true; hardwareVm.requestRestrictBackground(pkg, notify) },
    onOpenUsageAccessSettings = { pendingSettingsRefresh = true; hardwareVm.openUsageAccessSettings() },
    onRequestShizukuPermission = { pendingSettingsRefresh = true; privilegeVm.requestShizukuPermission(notify) },
    onOpenBatterySaverSettings = { pendingSettingsRefresh = true; privilegeVm.openBatterySaverSettings() },
    onOpenBatteryOptimizationSettings = { pendingSettingsRefresh = true; privilegeVm.openBatteryOptimizationSettings() },
  )
}

/**
 * Página aislada para la pestaña Herramientas: encapsula los flujos de alta frecuencia (30–60 Hz)
 * de sensores, sonómetro y GPS dentro de su propio ámbito de recomposición.
 */
@Composable
internal fun SensorsTabPage(
  viewModel: NextToolsViewModel,
  hardwareVm: HardwareMaintenanceViewModel,
  toolsVm: ToolsSensorsViewModel,
  recordsVm: RecordsHistoryViewModel,
  offline: Boolean, subTabRequest: SubTabRequest?,
  qrCameraAllowed: Boolean = true, onSubTabChanged: (Int) -> Unit = {},
  onToggleAudioMeterOrRequestPermission: () -> Unit, haptic: () -> Unit, notify: (String) -> Unit,
) {
  val governance by hardwareVm.governanceState.collectAsStateWithLifecycle()
  val pendingSharePayload by viewModel.pendingSharePayload.collectAsStateWithLifecycle()
  val sensors by toolsVm.sensorsState.collectAsStateWithLifecycle()
  val gps by toolsVm.gpsWeatherState.collectAsStateWithLifecycle()
  val magneticBaseline by toolsVm.magneticBaselineMicroTesla.collectAsStateWithLifecycle()
  val flashlightMode by toolsVm.flashlightMode.collectAsStateWithLifecycle()
  val isSpeakerCleaning by toolsVm.isSpeakerCleaning.collectAsStateWithLifecycle()
  val soundMeter by toolsVm.soundMeterState.collectAsStateWithLifecycle()
  val soundDbHistory by toolsVm.soundDbHistory.collectAsStateWithLifecycle()
  val qrHistory by recordsVm.qrHistory.collectAsStateWithLifecycle()

  val effectiveGovernance =
    remember(governance, flashlightMode, isSpeakerCleaning) {
      governance.copy(isTorchOn = flashlightMode != FlashlightMode.APAGADA, flashlightMode = flashlightMode, isSpeakerCleaning = isSpeakerCleaning)
    }
  val qrBindings =
    remember(qrHistory) {
      QrHistoryBindings(
        entries = qrHistory, onAutoRecordScan = recordsVm::recordQrScanAutomatically,
        onDeleteEntry = { recordsVm.deleteQrHistoryEntry(it, notify) },
        onClearHistory = { recordsVm.clearQrHistory(notify) },
      )
    }
  val locationPermissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { toolsVm.onLocationPermissionResult() }

  SensorsScreen(
    sensors = sensors, gps = gps, governance = effectiveGovernance, soundMeter = soundMeter,
    soundDbHistory = soundDbHistory, magneticBaselineMicroTesla = magneticBaseline, offlineModeEnabled = offline,
    requestedSubTab = subTabRequest?.takeIf { it.tab == NextToolsTab.SENSORES }?.subTab,
    requestedSubTabNonce = subTabRequest?.takeIf { it.tab == NextToolsTab.SENSORES }?.nonce ?: 0L,
    onSetFlashlightMode = { mode -> toolsVm.setFlashlightMode(mode, haptic, notify) },
    onToggleSpeakerCleaner = { toolsVm.toggleSpeakerWaterCleaner(notify) },
    onToggleSoundMeter = onToggleAudioMeterOrRequestPermission,
    onResetVibrationPeak = { toolsVm.resetVibrationPeak(haptic, notify) },
    onCalibrateMetalDetector = { toolsVm.calibrateMetalDetector(haptic, notify) },
    onResetMetalCalibration = { toolsVm.resetMetalDetectorCalibration(notify) },
    onRequestLocationPermission = {
      locationPermissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    },
    onRetryGpsSearch = toolsVm::retryGpsSearch,
    onResetSensorsSubsystem = { toolsVm.resetSensorsSubsystem(notify) },
    onFetchWeatherClick = { toolsVm.fetchWeatherForCurrentGps(offline, notify) },
    onSaveWaypointClick = { toolsVm.saveCurrentWaypointToDb(recordsVm::refreshRecords, notify) },
    onSaveQrScanToHistory = { title, summary, json -> recordsVm.saveQrScanToDb(title, summary, json, notify) },
    qrHistoryBindings = qrBindings, qrCameraAllowed = qrCameraAllowed, onSubTabChanged = onSubTabChanged,
    pendingSharePayload = pendingSharePayload, onConsumeSharePayload = viewModel::consumePendingShare,
    onHaptic = haptic, onNotifyMessage = notify,
  )
}

/**
 * Página aislada para la pestaña Internet: recolecta conectividad reactiva, RSSI y sondas activas.
 */
@Composable
internal fun NetworkTabPage(
  viewModel: NextToolsViewModel,
  networkVm: NetworkDiagnosticsViewModel,
  recordsVm: RecordsHistoryViewModel,
  offline: Boolean, subTabRequest: SubTabRequest?,
  onSubTabChanged: (Int) -> Unit = {}, notify: (String) -> Unit,
) {
  val network by networkVm.networkState.collectAsStateWithLifecycle()
  val wifiRssiHistory by networkVm.wifiRssiHistory.collectAsStateWithLifecycle()
  val lanHosts by networkVm.lanHosts.collectAsStateWithLifecycle()
  val isScanningLan by networkVm.isScanningLan.collectAsStateWithLifecycle()
  val diagnosticRunning by networkVm.diagnosticRunning.collectAsStateWithLifecycle()
  val lastDiagnostic by networkVm.lastNetworkDiagnostic.collectAsStateWithLifecycle()
  val wifiSpectrumReport by networkVm.wifiSpectrumReport.collectAsStateWithLifecycle()
  val isScanningSpectrum by networkVm.isScanningSpectrum.collectAsStateWithLifecycle()
  val cellularReport by networkVm.cellularReport.collectAsStateWithLifecycle()
  val isInspectingCellular by networkVm.isInspectingCellular.collectAsStateWithLifecycle()
  val firewallState by networkVm.firewallState.collectAsStateWithLifecycle()
  val firewallApps by networkVm.firewallApps.collectAsStateWithLifecycle()
  val appDataUsageReport by networkVm.appDataUsageReport.collectAsStateWithLifecycle()
  val isLoadingDataUsage by networkVm.isLoadingDataUsage.collectAsStateWithLifecycle()
  val context = LocalContext.current

  val networkLocationLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { permissions ->
      if (permissions.values.any { it }) networkVm.onNetworkLocationPermissionGranted(notify)
      else notify("Permiso de ubicación denegado: necesario para espectro Wi-Fi y celdas.")
    }

  val advancedTools =
    remember(
      wifiSpectrumReport, isScanningSpectrum, cellularReport, isInspectingCellular,
      firewallState, firewallApps, appDataUsageReport, isLoadingDataUsage,
    ) {
      NetworkAdvancedToolsBindings(
        wifiSpectrumReport = wifiSpectrumReport, isScanningSpectrum = isScanningSpectrum,
        cellularReport = cellularReport, isInspectingCellular = isInspectingCellular,
        firewallState = firewallState, firewallApps = firewallApps,
        appDataUsageReport = appDataUsageReport, isLoadingDataUsage = isLoadingDataUsage,
        onRequestLocationPermission = {
          networkLocationLauncher.launch(
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
          )
        },
        onScanWifiSpectrum = { networkVm.scanWifiSpectrum(notify) },
        onRefreshCellular = { networkVm.inspectCellularCells(notify) },
        onRefreshAppDataUsage = { networkVm.refreshAppDataUsage(notify) },
        onOpenUsageAccessSettings = {
          runCatching { context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        },
        onLoadFirewallApps = networkVm::loadFirewallApps,
        onToggleFirewallPackage = networkVm::toggleFirewallPackage,
        onPrepareFirewallVpnIntent = networkVm::prepareFirewallVpnIntent,
        onStartFirewall = { networkVm.startFirewall(notify) },
        onStopFirewall = { networkVm.stopFirewall(notify) },
        onClearFirewallRules = { networkVm.clearFirewallRules(notify) },
      )
    }

  NetworkScreen(
    network = network,
    isRunningDiagnostic = diagnosticRunning,
    lastDiagnostic = lastDiagnostic,
    wifiRssiHistory = wifiRssiHistory,
    lanHosts = lanHosts,
    isScanningLan = isScanningLan,
    offlineModeEnabled = offline,
    requestedSubTab = subTabRequest?.takeIf { it.tab == NextToolsTab.RED }?.subTab,
    requestedSubTabNonce = subTabRequest?.takeIf { it.tab == NextToolsTab.RED }?.nonce ?: 0L,
    advancedTools = advancedTools,
    onToggleOfflineMode = viewModel::toggleOfflineMode,
    onRunQuickCheck = { networkVm.runQuickInternetCheck(offline, notify) },
    onRunSpeedTest = { networkVm.runSpeedTest(offline, notify) },
    onRunLanScan = { networkVm.runLanScan(offline, notify) },
    onSaveDiagnosticToHistory = { networkVm.saveLastNetworkDiagnosticToDb(recordsVm::refreshRecords, notify) },
    onQueryPublicIp = { networkVm.queryPublicIp(offline, notify) },
    onRunLatency = { host -> networkVm.runLatencyTest(host, offline, notify) },
    onRunDns = { host -> networkVm.runDnsTest(host, offline, notify) },
    onRunHttps = { host -> networkVm.runHttpsTest(host, offline, notify) },
    onSubTabChanged = onSubTabChanged, onNotifyMessage = notify,
  )
}

/**
 * Página aislada para la pestaña Historial: solo observa registros SQLite y lee estados puntuales al exportar.
 */
@Composable
internal fun RecordsTabPage(
  toolsVm: ToolsSensorsViewModel,
  networkVm: NetworkDiagnosticsViewModel,
  recordsVm: RecordsHistoryViewModel,
  notify: (String) -> Unit,
) {
  val records by recordsVm.savedRecords.collectAsStateWithLifecycle()
  val hasMore by recordsVm.hasMoreRecords.collectAsStateWithLifecycle()
  val isLoadingMore by recordsVm.isLoadingMoreRecords.collectAsStateWithLifecycle()
  val redactOnExport by recordsVm.redactSensitiveOnExport.collectAsStateWithLifecycle()
  val exportJsonLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
    if (uri != null) recordsVm.exportRecordsToStorageUri(uri, false, toolsVm.sensorsState.value, toolsVm.gpsWeatherState.value, notify)
  }
  val exportCsvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
    if (uri != null) recordsVm.exportRecordsToStorageUri(uri, true, toolsVm.sensorsState.value, toolsVm.gpsWeatherState.value, notify)
  }
  val exportPdfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
    if (uri != null) recordsVm.exportPdfReportToStorageUri(uri, networkVm.lastNetworkDiagnostic.value, notify)
  }
  RecordsScreen(
    records = records,
    onCaptureNewSnapshot = { recordsVm.saveFullSystemSnapshotToDb(toolsVm.sensorsState.value, toolsVm.gpsWeatherState.value, notify) },
    onExportPdfReport = { exportPdfLauncher.launch("nexttools_reporte_${System.currentTimeMillis()}.pdf") },
    onExportJsonFile = { exportJsonLauncher.launch("nexttools_respaldo_${System.currentTimeMillis()}.json") },
    onExportCsvFile = { exportCsvLauncher.launch("nexttools_historial_${System.currentTimeMillis()}.csv") },
    onShareRecord = recordsVm::shareRecord, onDeleteRecord = recordsVm::deleteRecord,
    onClearAllRecords = { recordsVm.clearAllRecords(notify) },
    redactSensitiveOnExport = redactOnExport, onToggleRedactSensitiveOnExport = recordsVm::setRedactSensitiveOnExport,
    hasMoreRecords = hasMore, isLoadingMoreRecords = isLoadingMore, onLoadMoreRecords = recordsVm::loadMoreRecords,
  )
}
