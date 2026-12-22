package com.nexttools.app.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nexttools.app.NextToolsApplication
import com.nexttools.app.core.di.AppContainer
import com.nexttools.app.core.execution.TaskLane
import com.nexttools.app.core.notification.SystemNotificationHelper
import com.nexttools.app.data.security.SafeBatchRestrictionPlan
import com.nexttools.app.data.storage.DiagnosticDatabase
import com.nexttools.app.domain.governance.AndroidProfileShortcut
import com.nexttools.app.domain.governance.QuickOptimizationProfile
import com.nexttools.app.domain.governance.QuickProfileUiState
import com.nexttools.app.domain.insights.DeviceHealthRemediationEngine
import com.nexttools.app.domain.model.AppStorageSummary
import com.nexttools.app.domain.model.DeviceCapabilitiesSnapshot
import com.nexttools.app.domain.model.ExtendedDeviceTelemetrySnapshot
import com.nexttools.app.domain.model.GameBoosterState
import com.nexttools.app.domain.model.GovernanceStatus
import com.nexttools.app.domain.model.HardwareCheckState
import com.nexttools.app.domain.model.HardwareChecklistReport
import com.nexttools.app.domain.model.HardwareSnapshot
import com.nexttools.app.domain.model.LocalAlertConfig
import com.nexttools.app.domain.model.ManagedAppItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * ViewModel dedicado a la pestaña Mi Equipo:
 * Telemetría de hardware, Gobernanza/Debloater UAD-NG, Modo Juegos Real y Chequeo Técnico.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HardwareMaintenanceViewModel(application: Application) : AndroidViewModel(application) {

  private val container: AppContainer =
    (application as? NextToolsApplication)?.container ?: AppContainer(application)
  private val orchestrator = container.taskOrchestrator

  private val isTabActive = MutableStateFlow(true)
  private val oneShotRefreshTick = MutableStateFlow(0)
  private var lastHardwareSnapshot = HardwareSnapshot()
  private var pendingAppRefreshAfterExternalAction = false
  @Volatile private var lastThermalReadElapsedMs = 0L
  @Volatile private var extendedTelemetryRequested = false
  @Volatile private var installedAppsLoaded = false
  private var storageSpeedJob: Job? = null

  private val _batteryTempHistory = MutableStateFlow<List<Float>>(emptyList())
  val batteryTempHistory: StateFlow<List<Float>> = _batteryTempHistory.asStateFlow()

  private val _batteryPowerHistory = MutableStateFlow<List<Float>>(emptyList())
  val batteryPowerHistory: StateFlow<List<Float>> = _batteryPowerHistory.asStateFlow()

  private val _cpuLoadHistory = MutableStateFlow<List<Float>>(emptyList())
  val cpuLoadHistory: StateFlow<List<Float>> = _cpuLoadHistory.asStateFlow()

  private val _deviceCapabilities = MutableStateFlow(DeviceCapabilitiesSnapshot())
  val deviceCapabilities: StateFlow<DeviceCapabilitiesSnapshot> = _deviceCapabilities.asStateFlow()

  private val _extendedTelemetry = MutableStateFlow(ExtendedDeviceTelemetrySnapshot())
  val extendedTelemetry: StateFlow<ExtendedDeviceTelemetrySnapshot> = _extendedTelemetry.asStateFlow()

  private val _isRunningStorageSpeedTest = MutableStateFlow(false)
  val isRunningStorageSpeedTest: StateFlow<Boolean> = _isRunningStorageSpeedTest.asStateFlow()

  private val _governanceState = MutableStateFlow(GovernanceStatus())
  val governanceState: StateFlow<GovernanceStatus> = _governanceState.asStateFlow()

  private val _installedApps = MutableStateFlow<List<ManagedAppItem>>(emptyList())
  val installedApps: StateFlow<List<ManagedAppItem>> = _installedApps.asStateFlow()

  private val _appStorageSummary = MutableStateFlow(AppStorageSummary())
  val appStorageSummary: StateFlow<AppStorageSummary> = _appStorageSummary.asStateFlow()

  private val _gameBoosterState = MutableStateFlow(GameBoosterState())
  val gameBoosterState: StateFlow<GameBoosterState> = _gameBoosterState.asStateFlow()
  val quickProfileState: StateFlow<QuickProfileUiState> = container.quickOptimizationProfileRepository.state
  private val _hardwareChecklist = MutableStateFlow(HardwareChecklistReport())
  val hardwareChecklist: StateFlow<HardwareChecklistReport> = _hardwareChecklist.asStateFlow()

  val hardwareState: StateFlow<HardwareSnapshot> =
    isTabActive
      .flatMapLatest { active ->
        if (active) {
          container.hardwareRepository.observeHardware(2000L).onEach { hw ->
            lastHardwareSnapshot = hw
            if (hw.batteryTempCelsius > 0f) {
              _batteryTempHistory.update { HardwareMaintenanceHelpers.appendBoundedMetric(it, hw.batteryTempCelsius) }
            }
            _batteryPowerHistory.update { HardwareMaintenanceHelpers.appendBoundedMetric(it, hw.batteryPowerWatts) }
            _cpuLoadHistory.update { HardwareMaintenanceHelpers.appendBoundedMetric(it, hw.estimatedCpuLoadPercent) }
            val nowElapsed = android.os.SystemClock.elapsedRealtime()
            if (lastThermalReadElapsedMs == 0L || nowElapsed - lastThermalReadElapsedMs >= 10_000L) {
              lastThermalReadElapsedMs = nowElapsed
              val thermal = withContext(Dispatchers.IO) { container.capabilitiesRepository.readThermalStatus() }
              _deviceCapabilities.update { it.copy(thermalStatus = thermal) }
            }
            HardwareMaintenanceHelpers.dispatchHardwarePreventiveAlerts(
              hw, container.alertPreferencesRepository.currentConfig, container.notificationHelper,
            )
            container.batteryHistoryRepository.recordFromSnapshot(hw)
          }
        } else {
          oneShotRefreshTick.flatMapLatest { flowOf(lastHardwareSnapshot) }
        }
      }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(500L), lastHardwareSnapshot)

  init {
    refreshCapabilitiesAndGovernance()
    observePrivilegeStatusChanges()
  }

  private fun observePrivilegeStatusChanges() {
    viewModelScope.launch {
      combine(container.rootPowerBackend.status, container.shizukuPrivilegeBridge.state, ::Pair)
        .collect { (root, shizuku) ->
          _governanceState.update { HardwareMaintenanceHelpers.mergePrivilegeState(it, root, shizuku) }
        }
    }
  }

  fun setTabActive(active: Boolean) { isTabActive.value = active }

  /** Captura una lectura puntual de hardware si aún no existe ninguna (ej. al abrir Ficha directo, sin polleo). */
  fun ensureInitialHardwareSnapshot() {
    if (lastHardwareSnapshot.totalCores > 0) return
    viewModelScope.launch {
      runCatching { withContext(Dispatchers.IO) { container.hardwareRepository.captureSnapshot() } }
        .onSuccess { snap -> lastHardwareSnapshot = snap; oneShotRefreshTick.value += 1 }
    }
  }

  private fun refreshCapabilitiesAndGovernance() {
    viewModelScope.launch { _deviceCapabilities.value = container.capabilitiesRepository.loadCapabilities() }
    viewModelScope.launch {
      val detected = container.governanceRepository.detectGovernanceCapabilities()
      _governanceState.update { cur -> HardwareMaintenanceHelpers.mergeDetectedGovernance(detected, cur) }
    }
  }

  /** Carga telemetría extendida Nivel 1 bajo demanda en Ficha con timeout acotado y reintento ante fallo. */
  fun ensureExtendedTelemetryLoaded() {
    if (extendedTelemetryRequested) return
    extendedTelemetryRequested = true
    viewModelScope.launch {
      val ext = try { kotlinx.coroutines.withTimeoutOrNull(12_000L) { container.extendedTelemetryRepository.loadSnapshot() } }
        catch (ce: kotlinx.coroutines.CancellationException) { extendedTelemetryRequested = false; throw ce }
        catch (_: Exception) { null }
      if (ext != null) _extendedTelemetry.update { cur -> ext.copy(storageSpeed = cur.storageSpeed) } else extendedTelemetryRequested = false
    }
  }

  fun runSafeStorageSpeedTest(onNotify: (String) -> Unit) {
    if (_isRunningStorageSpeedTest.value) return
    _isRunningStorageSpeedTest.value = true
    storageSpeedJob =
      orchestrator.launchTracked(
        scope = viewModelScope, lane = TaskLane.STORAGE, replaceExisting = false, timeoutMs = 15_000L, maxRetries = 0,
        operationLabel = "Prueba de velocidad de almacenamiento",
        onTimeoutOrError = { err ->
          _isRunningStorageSpeedTest.value = false
          storageSpeedJob = null
          onNotify("Prueba de almacenamiento detenida: ${SystemNotificationHelper.translateThrowableToSpanish(err)}.")
        },
      ) {
        try {
          val result = container.extendedTelemetryRepository.runSafeStorageSpeedCheck()
          _extendedTelemetry.update { it.copy(storageSpeed = result) }
          onNotify(result.statusMessage)
        } finally {
          _isRunningStorageSpeedTest.value = false
          storageSpeedJob = null
        }
      }
  }

  /** Carga la lista de aplicaciones y su caché real solo al entrar por primera vez a Limpieza. */
  fun ensureInstalledAppsLoaded() {
    if (installedAppsLoaded && _installedApps.value.isNotEmpty()) return
    installedAppsLoaded = true
    refreshInstalledApps()
  }

  fun refreshInstalledApps() {
    installedAppsLoaded = true
    orchestrator.launchTracked(
      scope = viewModelScope, lane = TaskLane.GOVERNANCE, replaceExisting = false, timeoutMs = 20_000L, maxRetries = 1,
      operationLabel = "Cargar apps y almacenamiento real", onTimeoutOrError = { installedAppsLoaded = false },
    ) {
      val baseApps = container.governanceRepository.loadManageableApps()
      val (enriched, summary) = container.appStorageStatsRepository.enrichAppsWithStorageStats(baseApps)
      _installedApps.value = enriched
      _appStorageSummary.value = summary
    }
  }

  fun openUsageAccessSettings() {
    pendingAppRefreshAfterExternalAction = true
    val repo = container.appStorageStatsRepository
    HardwareMaintenanceHelpers.launchUsageSettingsWithFallback(
      getApplication(), repo.createUsageAccessSettingsIntent(), repo.createFallbackUsageAccessSettingsIntent(),
    )
  }

  fun openAppDetailsSettings(packageName: String, onNotify: (String) -> Unit) {
    val launched =
      HardwareMaintenanceHelpers.launchExternalIntentOrNotify(
        app = getApplication(), intent = container.governanceRepository.createAppDetailsIntent(packageName),
        nullMessage = "No se pudo abrir los ajustes de $packageName.",
        failMessage = "Android no permitió abrir la ficha de ajustes de $packageName.", onNotify = onNotify,
      )
    if (launched) pendingAppRefreshAfterExternalAction = true
  }

  fun refreshInstalledAppsIfNeeded() {
    if (!pendingAppRefreshAfterExternalAction) return
    pendingAppRefreshAfterExternalAction = false
    refreshInstalledApps()
  }

  fun toggleWifiLowLatency(enable: Boolean, onHaptic: () -> Unit, onNotify: (String) -> Unit) {
    val active = container.gameBoosterRepository.setWifiLowLatencyEnabled(enable)
    _gameBoosterState.update { it.copy(isWifiLowLatencyActive = active) }
    if (active) {
      onHaptic()
      onNotify("Modo Juegos Wi-Fi Baja Latencia activado (se libera automáticamente al minimizar).")
    } else onNotify("Modo Wi-Fi Baja Latencia desactivado.")
  }

  fun optimizeGamePackage(packageName: String, onNotify: (String) -> Unit) {
    orchestrator.launchTracked(
      scope = viewModelScope, lane = TaskLane.GOVERNANCE, replaceExisting = false, timeoutMs = 20_000L, maxRetries = 0,
      onTimeoutOrError = { _gameBoosterState.update { it.copy(isOptimizingGame = false) }; onNotify("Optimización de juego detenida por timeout.") },
    ) {
      _gameBoosterState.update { it.copy(isOptimizingGame = true) }
      try {
        val (applied, reportOrScript) = container.gameBoosterRepository.optimizeGamePackage(packageName)
        var notifyMsg = reportOrScript
        _gameBoosterState.update { cur ->
          val (nextState, msg) =
            HardwareMaintenanceHelpers.resolveGameBoostOutcome(getApplication(), cur, packageName, applied, reportOrScript)
          notifyMsg = msg; nextState
        }
        onNotify(notifyMsg)
      } finally { _gameBoosterState.update { it.copy(isOptimizingGame = false) } }
    }
  }

  fun openDoNotDisturbSettings() {
    val app = getApplication<Application>()
    if (runCatching { app.startActivity(container.gameBoosterRepository.createDoNotDisturbIntent()) }.isFailure) {
      runCatching {
        app.startActivity(android.content.Intent(android.provider.Settings.ACTION_SETTINGS).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
      }
    }
  }

  fun runSafeMemoryOptimization(onHaptic: () -> Unit, onNotify: (String) -> Unit) {
    orchestrator.launchTracked(
      scope = viewModelScope, lane = TaskLane.GOVERNANCE, replaceExisting = false, timeoutMs = 15_000L, maxRetries = 0,
      onTimeoutOrError = { err ->
        _governanceState.update { it.copy(isExecutingAction = false) }
        onNotify("Limpieza rápida interrumpida: ${SystemNotificationHelper.translateThrowableToSpanish(err)}.")
      },
    ) {
      _governanceState.update { it.copy(isExecutingAction = true) }
      onHaptic()
      try {
        val before = withContext(Dispatchers.IO) { container.hardwareRepository.captureSnapshot() }
        val baseReport = container.governanceRepository.runSafeSystemOptimization()
        val after = withContext(Dispatchers.IO) { container.hardwareRepository.captureSnapshot() }
        lastHardwareSnapshot = after
        oneShotRefreshTick.value += 1
        val report = DeviceHealthRemediationEngine.formatQuickOptimizationOutcome(before, after, baseReport)
        _governanceState.update { it.copy(isExecutingAction = false, lastActionReport = report) }
        onNotify(report)
      } finally { _governanceState.update { it.copy(isExecutingAction = false) } }
    }
  }

  fun applyCpuGovernorProfile(governor: String, onNotify: (String) -> Unit) {
    orchestrator.launchTracked(
      scope = viewModelScope, lane = TaskLane.GOVERNANCE, replaceExisting = false, timeoutMs = 10_000L, maxRetries = 0,
      operationLabel = "Cambiar gobernador CPU",
      onTimeoutOrError = { err ->
        _governanceState.update { it.copy(isExecutingAction = false) }
        onNotify("Cambio de perfil CPU interrumpido: ${SystemNotificationHelper.translateThrowableToSpanish(err)}.")
      },
    ) {
      _governanceState.update { it.copy(isExecutingAction = true) }
      try {
        val (ok, msg) = container.governanceRepository.applySafeCpuGovernor(governor)
        _governanceState.update {
          it.copy(isExecutingAction = false, activeCpuGovernor = if (ok) governor else it.activeCpuGovernor, lastActionReport = msg)
        }
        onNotify(msg)
      } finally { _governanceState.update { it.copy(isExecutingAction = false) } }
    }
  }

  private fun launchGovernanceAction(
    timeoutMs: Long,
    operationLabel: String,
    errorPrefix: String,
    onNotify: (String) -> Unit,
    block: suspend () -> Unit,
  ) {
    orchestrator.launchTracked(
      scope = viewModelScope,
      lane = TaskLane.GOVERNANCE,
      replaceExisting = false,
      timeoutMs = timeoutMs,
      maxRetries = 0,
      operationLabel = operationLabel,
      onTimeoutOrError = { err -> onNotify("$errorPrefix: ${SystemNotificationHelper.translateThrowableToSpanish(err)}.") },
      block = block,
    )
  }

  fun requestStopApp(packageName: String, onNotify: (String) -> Unit) {
    launchGovernanceAction(8_000L, "Detener $packageName", "No se pudo detener $packageName", onNotify) {
      val (stoppedDirectly, intent) = container.governanceRepository.stopAppAction(packageName)
      when {
        stoppedDirectly -> onNotify("Aplicación $packageName detenida inmediatamente.")
        intent != null -> {
          pendingAppRefreshAfterExternalAction = true
          if (runCatching { getApplication<Application>().startActivity(intent) }.isFailure) {
            onNotify("Android no permitió abrir los ajustes de $packageName en este equipo.")
          }
        }
        else -> onNotify("App esencial del sistema: acción bloqueada por seguridad.")
      }
    }
  }

  fun requestFreezeOrCopyAdb(packageName: String, onNotify: (String) -> Unit) {
    launchGovernanceAction(10_000L, "Congelar $packageName", "No se pudo congelar $packageName", onNotify) {
      if (_governanceState.value.hasRootAccess || container.shizukuPrivilegeBridge.isShizukuReady()) {
        val (ok, msg) = container.governanceRepository.freezeAppWithRoot(packageName)
        onNotify(msg)
        if (ok) refreshInstalledApps()
      } else {
        onNotify(HardwareMaintenanceHelpers.copyDebloatCommandsOrProtect(getApplication(), packageName))
      }
    }
  }

  fun requestRestrictBackground(packageName: String, onNotify: (String) -> Unit) {
    val canPrivileged = _governanceState.value.hasRootAccess || container.shizukuPrivilegeBridge.isShizukuReady()
    if (!canPrivileged) { openAppDetailsSettings(packageName, onNotify); return }
    launchGovernanceAction(10_000L, "Limitar segundo plano", "Restricción interrumpida", onNotify) {
      onNotify(container.governanceRepository.setAppBackgroundRestriction(packageName, restrict = true).second)
    }
  }

  fun requestRestrictBackgroundBatch(plan: SafeBatchRestrictionPlan, onNotify: (String) -> Unit) {
    val canPrivileged = _governanceState.value.hasRootAccess || container.shizukuPrivilegeBridge.isShizukuReady()
    if (!canPrivileged) { onNotify("Activa Shizuku o Root para aplicar restricciones por lote."); return }
    launchGovernanceAction(25_000L, "Limitar lote en 2º plano", "Lote interrumpido", onNotify) {
      onNotify(container.governanceRepository.restrictBackgroundBatch(plan).formatUserSummary())
    }
  }

  fun applyQuickOptimizationProfile(
    profile: QuickOptimizationProfile,
    offlineModeEnabled: Boolean,
    onAlertConfigSynced: (LocalAlertConfig) -> Unit,
    onNotify: (String) -> Unit,
  ) {
    launchGovernanceAction(15_000L, "Aplicar perfil ${profile.label}", "Perfil interrumpido", onNotify) {
      val state = container.quickOptimizationProfileRepository.applyProfile(profile, offlineModeEnabled, onAlertConfigSynced)
      _gameBoosterState.update { it.copy(isWifiLowLatencyActive = container.gameBoosterRepository.isWifiLowLatencyHeld()) }
      state.statusSummary?.let(onNotify)
    }
  }

  fun openQuickProfileShortcut(shortcut: AndroidProfileShortcut, onNotify: (String) -> Unit) {
    onNotify(container.quickOptimizationProfileRepository.openAndroidShortcut(shortcut).second)
  }

  fun requestRestoreApp(packageName: String, onNotify: (String) -> Unit) {
    launchGovernanceAction(10_000L, "Restaurar $packageName", "Restauración interrumpida", onNotify) {
      val (ok, msg) = container.governanceRepository.restorePackageWithShizuku(packageName)
      onNotify(msg)
      if (ok) refreshInstalledApps()
    }
  }

  fun requestUninstallApp(packageName: String, onNotify: (String) -> Unit) {
    val launched =
      HardwareMaintenanceHelpers.launchExternalIntentOrNotify(
        app = getApplication(),
        intent = container.governanceRepository.createUninstallIntent(packageName),
        nullMessage = "No se permite desinstalar un paquete protegido del sistema.",
        failMessage = "Android no permitió iniciar la desinstalación de $packageName.",
        onNotify = onNotify,
      )
    if (launched) pendingAppRefreshAfterExternalAction = true
  }

  fun updateHardwareCheckItem(itemName: String, nextState: HardwareCheckState) {
    _hardwareChecklist.update { cur -> HardwareMaintenanceHelpers.updateChecklistMap(cur, itemName, nextState) }
  }

  fun saveHardwareChecklistToDb(onSaved: () -> Unit, onNotify: (String) -> Unit) {
    viewModelScope.launch {
      val report = _hardwareChecklist.value
      val hw = withContext(Dispatchers.IO) { container.hardwareRepository.captureSnapshot() }
      val payload = DiagnosticDatabase.buildHardwareChecklistJson(report, hw)
      val summary = HardwareMaintenanceHelpers.buildChecklistSummary(report, hw)
      container.diagnosticDatabase.insertRecord("CHEQUEO", "Chequeo Técnico de Hardware", summary, payload)
      onSaved()
      onNotify("Chequeo técnico guardado en tu Historial.")
    }
  }

  fun onAppBackgrounded() {
    orchestrator.cancelLane(TaskLane.GOVERNANCE)
    storageSpeedJob?.cancel(); storageSpeedJob = null
    container.gameBoosterRepository.releaseAll()
    container.quickOptimizationProfileRepository.onAppBackgrounded()
    _governanceState.update { it.copy(isExecutingAction = false) }
    _gameBoosterState.update { it.copy(isWifiLowLatencyActive = false, isOptimizingGame = false) }
    _isRunningStorageSpeedTest.value = false
  }
}
