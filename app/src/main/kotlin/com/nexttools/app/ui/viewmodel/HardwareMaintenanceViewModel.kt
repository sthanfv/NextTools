package com.nexttools.app.ui.viewmodel

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nexttools.app.NextToolsApplication
import com.nexttools.app.core.di.AppContainer
import com.nexttools.app.core.execution.TaskLane
import com.nexttools.app.core.notification.SystemNotificationHelper
import com.nexttools.app.data.governance.SystemGovernanceRepository
import com.nexttools.app.data.storage.DiagnosticDatabase
import com.nexttools.app.domain.model.AppStorageSummary
import com.nexttools.app.domain.model.DeviceCapabilitiesSnapshot
import com.nexttools.app.domain.model.GameBoosterState
import com.nexttools.app.domain.model.GovernanceStatus
import com.nexttools.app.domain.model.HardwareCheckState
import com.nexttools.app.domain.model.HardwareChecklistReport
import com.nexttools.app.domain.model.HardwareSnapshot
import com.nexttools.app.domain.model.ManagedAppItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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
  private var lastHardwareSnapshot = HardwareSnapshot()
  private var pendingAppRefreshAfterExternalAction = false
  @Volatile private var lastThermalReadElapsedMs = 0L

  private val _batteryTempHistory = MutableStateFlow<List<Float>>(emptyList())
  val batteryTempHistory: StateFlow<List<Float>> = _batteryTempHistory.asStateFlow()

  private val _batteryPowerHistory = MutableStateFlow<List<Float>>(emptyList())
  val batteryPowerHistory: StateFlow<List<Float>> = _batteryPowerHistory.asStateFlow()

  private val _cpuLoadHistory = MutableStateFlow<List<Float>>(emptyList())
  val cpuLoadHistory: StateFlow<List<Float>> = _cpuLoadHistory.asStateFlow()

  private val _deviceCapabilities = MutableStateFlow(DeviceCapabilitiesSnapshot())
  val deviceCapabilities: StateFlow<DeviceCapabilitiesSnapshot> = _deviceCapabilities.asStateFlow()

  private val _governanceState = MutableStateFlow(GovernanceStatus())
  val governanceState: StateFlow<GovernanceStatus> = _governanceState.asStateFlow()

  private val _installedApps = MutableStateFlow<List<ManagedAppItem>>(emptyList())
  val installedApps: StateFlow<List<ManagedAppItem>> = _installedApps.asStateFlow()

  private val _appStorageSummary = MutableStateFlow(AppStorageSummary())
  val appStorageSummary: StateFlow<AppStorageSummary> = _appStorageSummary.asStateFlow()

  private val _gameBoosterState = MutableStateFlow(GameBoosterState())
  val gameBoosterState: StateFlow<GameBoosterState> = _gameBoosterState.asStateFlow()

  private val _hardwareChecklist = MutableStateFlow(HardwareChecklistReport())
  val hardwareChecklist: StateFlow<HardwareChecklistReport> = _hardwareChecklist.asStateFlow()

  val hardwareState: StateFlow<HardwareSnapshot> =
    isTabActive
      .flatMapLatest { active ->
        if (active) container.hardwareRepository.observeHardware(2000L)
        else flowOf(lastHardwareSnapshot)
      }
      .onEach { hw ->
        lastHardwareSnapshot = hw
        if (hw.batteryTempCelsius > 0f) {
          _batteryTempHistory.update { appendBounded(it, hw.batteryTempCelsius) }
        }
        _batteryPowerHistory.update { appendBounded(it, hw.batteryPowerWatts) }
        _cpuLoadHistory.update { appendBounded(it, hw.estimatedCpuLoadPercent) }
        val nowElapsed = android.os.SystemClock.elapsedRealtime()
        if (lastThermalReadElapsedMs == 0L || nowElapsed - lastThermalReadElapsedMs >= 10_000L) {
          lastThermalReadElapsedMs = nowElapsed
          val thermal = withContext(Dispatchers.IO) { container.capabilitiesRepository.readThermalStatus() }
          _deviceCapabilities.update { it.copy(thermalStatus = thermal) }
        }
        val cfg = container.alertPreferencesRepository.currentConfig
        if (cfg.alertsEnabled) {
          if (hw.batteryTempCelsius >= cfg.thermalThresholdCelsius) {
            val tempLabel = String.format(java.util.Locale.getDefault(), "%.1f °C", hw.batteryTempCelsius)
            container.notificationHelper.notifyPreventiveAlert(
              alertKey = "thermal_high",
              title = "Batería sobrecalentada ($tempLabel)",
              body =
                "Supera tu límite de ${cfg.thermalThresholdCelsius.toInt()} °C en " +
                  "${hw.commercialName.ifBlank { "tu equipo" }}. Evita carga rápida o juegos intensivos.",
              isCritical = true,
            )
          }
          if (hw.batteryCharging && hw.batteryPowerWatts in 0.4f..cfg.minChargerWattsThreshold) {
            val wattsText = String.format(java.util.Locale.getDefault(), "%.1f W", hw.batteryPowerWatts)
            container.notificationHelper.notifyPreventiveAlert(
              alertKey = "slow_charger",
              title = "Cargador lento detectado ($wattsText)",
              body = "Por debajo de tu mínimo configurado de ${cfg.minChargerWattsThreshold.toInt()} W. Revisa el cable o adaptador.",
              isCritical = false,
            )
          }
        }
      }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(3000L), lastHardwareSnapshot)

  init {
    refreshCapabilitiesAndGovernance()
    viewModelScope.launch {
      kotlinx.coroutines.delay(900L)
      refreshInstalledApps()
    }
  }

  fun setTabActive(active: Boolean) {
    isTabActive.value = active
  }

  private fun refreshCapabilitiesAndGovernance() {
    viewModelScope.launch { _deviceCapabilities.value = container.capabilitiesRepository.loadCapabilities() }
    viewModelScope.launch {
      val detected = container.governanceRepository.detectGovernanceCapabilities()
      _governanceState.update { cur ->
        detected.copy(
          isTorchOn = cur.isTorchOn, flashlightMode = cur.flashlightMode,
          isSpeakerCleaning = cur.isSpeakerCleaning, isStereoTesting = cur.isStereoTesting, lastActionReport = cur.lastActionReport,
        )
      }
    }
  }

  fun refreshInstalledApps() {
    orchestrator.launchTracked(
      scope = viewModelScope, lane = TaskLane.GOVERNANCE, replaceExisting = false, timeoutMs = 20_000L, maxRetries = 1,
      operationLabel = "Cargar apps y almacenamiento real", onTimeoutOrError = {},
    ) {
      val baseApps = container.governanceRepository.loadManageableApps()
      val (enriched, summary) = container.appStorageStatsRepository.enrichAppsWithStorageStats(baseApps)
      _installedApps.value = enriched
      _appStorageSummary.value = summary
    }
  }

  fun openUsageAccessSettings() {
    pendingAppRefreshAfterExternalAction = true
    val app = getApplication<Application>()
    runCatching { app.startActivity(container.appStorageStatsRepository.createUsageAccessSettingsIntent()) }
      .onFailure {
        runCatching { app.startActivity(container.appStorageStatsRepository.createFallbackUsageAccessSettingsIntent()) }
      }
  }

  fun openAppDetailsSettings(packageName: String, onNotify: (String) -> Unit) {
    val intent = container.governanceRepository.createAppDetailsIntent(packageName)
    if (intent == null) {
      onNotify("No se pudo abrir los ajustes de $packageName.")
      return
    }
    pendingAppRefreshAfterExternalAction = true
    runCatching { getApplication<Application>().startActivity(intent) }.onFailure {
      onNotify("Android no permitió abrir la ficha de ajustes de $packageName.")
    }
  }

  fun refreshInstalledAppsIfNeeded() {
    if (pendingAppRefreshAfterExternalAction) {
      pendingAppRefreshAfterExternalAction = false
      refreshInstalledApps()
    }
  }

  fun toggleWifiLowLatency(enable: Boolean, onHaptic: () -> Unit, onNotify: (String) -> Unit) {
    val active = container.gameBoosterRepository.setWifiLowLatencyEnabled(enable)
    _gameBoosterState.update { it.copy(isWifiLowLatencyActive = active) }
    if (active) {
      onHaptic()
      onNotify("Modo Juegos Wi-Fi Baja Latencia activado (se libera automáticamente al minimizar).")
    } else {
      onNotify("Modo Wi-Fi Baja Latencia desactivado.")
    }
  }

  fun optimizeGamePackage(packageName: String, onNotify: (String) -> Unit) {
    orchestrator.launchTracked(
      scope = viewModelScope,
      lane = TaskLane.GOVERNANCE,
      replaceExisting = false,
      timeoutMs = 20_000L,
      maxRetries = 0,
      onTimeoutOrError = {
        _gameBoosterState.update { it.copy(isOptimizingGame = false) }
        onNotify("Optimización de juego detenida por timeout.")
      },
    ) {
      _gameBoosterState.update { it.copy(isOptimizingGame = true) }
      try {
        val hasRoot = _governanceState.value.hasRootAccess
        val (applied, reportOrScript) =
          container.gameBoosterRepository.optimizeGamePackage(packageName, hasRoot)
        if (applied) {
          _gameBoosterState.update {
            it.copy(
              isOptimizingGame = false,
              lastBoostSummary = reportOrScript,
              lastBoostedPackage = packageName,
            )
          }
          onNotify(reportOrScript)
        } else if (!hasRoot && reportOrScript.contains("adb shell")) {
          copyToClipboard("Comandos Modo Juegos NextTools", reportOrScript)
          val msg = "Pasos avanzados copiados para acelerar $packageName con permiso extendido."
          _gameBoosterState.update {
            it.copy(isOptimizingGame = false, lastBoostSummary = msg, lastBoostedPackage = packageName)
          }
          onNotify(msg)
        } else {
          _gameBoosterState.update { it.copy(isOptimizingGame = false, lastBoostSummary = reportOrScript) }
          onNotify(reportOrScript)
        }
      } finally {
        _gameBoosterState.update { it.copy(isOptimizingGame = false) }
      }
    }
  }

  fun openDoNotDisturbSettings() {
    runCatching { getApplication<Application>().startActivity(container.gameBoosterRepository.createDoNotDisturbIntent()) }
  }

  fun runSafeMemoryOptimization(onHaptic: () -> Unit, onNotify: (String) -> Unit) {
    orchestrator.launchTracked(
      scope = viewModelScope,
      lane = TaskLane.GOVERNANCE,
      replaceExisting = false,
      timeoutMs = 15_000L,
      maxRetries = 0,
      onTimeoutOrError = { err ->
        _governanceState.update { it.copy(isExecutingAction = false) }
        onNotify("Limpieza rápida interrumpida: ${SystemNotificationHelper.translateThrowableToSpanish(err)}.")
      },
    ) {
      _governanceState.update { it.copy(isExecutingAction = true) }
      onHaptic()
      try {
        val report = container.governanceRepository.runSafeSystemOptimization(_governanceState.value.hasRootAccess)
        _governanceState.update { it.copy(isExecutingAction = false, lastActionReport = report) }
        onNotify(report)
      } finally {
        _governanceState.update { it.copy(isExecutingAction = false) }
      }
    }
  }

  fun applyCpuGovernorProfile(governor: String, onNotify: (String) -> Unit) {
    orchestrator.launchTracked(
      scope = viewModelScope,
      lane = TaskLane.GOVERNANCE,
      replaceExisting = false,
      timeoutMs = 10_000L,
      maxRetries = 0,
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
          it.copy(
            isExecutingAction = false,
            activeCpuGovernor = if (ok) governor else it.activeCpuGovernor,
            lastActionReport = msg,
          )
        }
        onNotify(msg)
      } finally {
        _governanceState.update { it.copy(isExecutingAction = false) }
      }
    }
  }

  fun requestStopApp(packageName: String, onNotify: (String) -> Unit) {
    orchestrator.launchTracked(
      scope = viewModelScope,
      lane = TaskLane.GOVERNANCE,
      replaceExisting = false,
      timeoutMs = 8_000L,
      maxRetries = 0,
      operationLabel = "Detener $packageName",
      onTimeoutOrError = { err ->
        onNotify("No se pudo detener $packageName: ${SystemNotificationHelper.translateThrowableToSpanish(err)}.")
      },
    ) {
      val (stoppedDirectly, intent) =
        container.governanceRepository.stopAppAction(packageName, _governanceState.value.hasRootAccess)
      when {
        stoppedDirectly -> onNotify("Aplicación $packageName detenida inmediatamente.")
        intent != null -> {
          pendingAppRefreshAfterExternalAction = true
          runCatching { getApplication<Application>().startActivity(intent) }
        }
        else -> onNotify("App esencial del sistema: acción bloqueada por seguridad.")
      }
    }
  }

  fun requestFreezeOrCopyAdb(packageName: String, onNotify: (String) -> Unit) {
    orchestrator.launchTracked(
      scope = viewModelScope,
      lane = TaskLane.GOVERNANCE,
      replaceExisting = false,
      timeoutMs = 10_000L,
      maxRetries = 0,
      operationLabel = "Congelar $packageName",
      onTimeoutOrError = { err ->
        onNotify("No se pudo congelar $packageName: ${SystemNotificationHelper.translateThrowableToSpanish(err)}.")
      },
    ) {
      if (_governanceState.value.hasRootAccess || container.shizukuPrivilegeBridge.isShizukuReady()) {
        val (ok, msg) = container.governanceRepository.freezeAppWithRoot(packageName, true)
        onNotify(msg)
        if (ok) refreshInstalledApps()
      } else {
        val cmds = SystemGovernanceRepository.buildSafeAdbDebloatCommands(packageName, getApplication<Application>().packageName)
        if (cmds == null) {
          onNotify("Escudo anti-bootloop: paquete crítico protegido.")
          return@launchTracked
        }
        val text = "# Desactivar sin Root (reversible):\n${cmds.disableCommand}\n\n# Restaurar:\n${cmds.restoreCommand}"
        copyToClipboard("Comando ADB Seguro NextTools", text)
        onNotify("Comandos ADB seguros (desactivar + restaurar) copiados para $packageName.")
      }
    }
  }

  fun requestRestrictBackground(packageName: String, onNotify: (String) -> Unit) {
    val canPrivileged = _governanceState.value.hasRootAccess || container.shizukuPrivilegeBridge.isShizukuReady()
    if (!canPrivileged) {
      openAppDetailsSettings(packageName, onNotify)
      return
    }
    orchestrator.launchTracked(
      scope = viewModelScope,
      lane = TaskLane.GOVERNANCE,
      replaceExisting = false,
      timeoutMs = 10_000L,
      maxRetries = 0,
      operationLabel = "Limitar segundo plano",
      onTimeoutOrError = { err ->
        onNotify("Restricción interrumpida: ${SystemNotificationHelper.translateThrowableToSpanish(err)}.")
      },
    ) {
      val (_, msg) =
        container.governanceRepository.setAppBackgroundRestriction(
          packageName = packageName,
          restrict = true,
          hasRoot = _governanceState.value.hasRootAccess,
        )
      onNotify(msg)
    }
  }

  fun requestRestoreApp(packageName: String, onNotify: (String) -> Unit) {
    orchestrator.launchTracked(
      scope = viewModelScope,
      lane = TaskLane.GOVERNANCE,
      replaceExisting = false,
      timeoutMs = 10_000L,
      maxRetries = 0,
      operationLabel = "Restaurar $packageName",
      onTimeoutOrError = { err ->
        onNotify("Restauración interrumpida: ${SystemNotificationHelper.translateThrowableToSpanish(err)}.")
      },
    ) {
      val (ok, msg) =
        container.governanceRepository.restorePackageWithShizuku(packageName, _governanceState.value.hasRootAccess)
      onNotify(msg)
      if (ok) refreshInstalledApps()
    }
  }

  fun requestUninstallApp(packageName: String, onNotify: (String) -> Unit) {
    val intent = container.governanceRepository.createUninstallIntent(packageName)
    if (intent == null) {
      onNotify("No se permite desinstalar un paquete protegido del sistema.")
      return
    }
    pendingAppRefreshAfterExternalAction = true
    runCatching { getApplication<Application>().startActivity(intent) }
  }

  fun updateHardwareCheckItem(itemName: String, nextState: HardwareCheckState) {
    _hardwareChecklist.update { cur ->
      val updated = LinkedHashMap(cur.items)
      if (updated.containsKey(itemName)) updated[itemName] = nextState
      HardwareChecklistReport(updated)
    }
  }

  fun saveHardwareChecklistToDb(onSaved: () -> Unit, onNotify: (String) -> Unit) {
    viewModelScope.launch {
      val report = _hardwareChecklist.value
      val hw = withContext(Dispatchers.IO) { container.hardwareRepository.captureSnapshot() }
      val approved = report.items.values.count { it == HardwareCheckState.APROBADO }
      val review = report.items.values.count { it == HardwareCheckState.REVISAR }
      val payload = DiagnosticDatabase.buildHardwareChecklistJson(report, hw)
      val summary = "Aprobadas: $approved/${report.items.size} • Revisar: $review • ${hw.commercialName.ifBlank { hw.deviceModel }}"
      container.diagnosticDatabase.insertRecord("CHEQUEO", "Chequeo Técnico de Hardware", summary, payload)
      onSaved()
      onNotify("Chequeo técnico guardado en tu Historial.")
    }
  }

  fun onAppBackgrounded() {
    orchestrator.cancelLane(TaskLane.GOVERNANCE)
    container.gameBoosterRepository.releaseAll()
    _governanceState.update { it.copy(isExecutingAction = false) }
    _gameBoosterState.update { it.copy(isWifiLowLatencyActive = false, isOptimizingGame = false) }
  }

  private fun copyToClipboard(label: String, text: String) {
    runCatching {
      val cb = getApplication<Application>().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
      cb.setPrimaryClip(ClipData.newPlainText(label, text))
    }
  }

  private fun appendBounded(current: List<Float>, nextValue: Float, maxSize: Int = 24): List<Float> =
    (current + nextValue).let { if (it.size > maxSize) it.takeLast(maxSize) else it }
}
