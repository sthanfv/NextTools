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
import com.nexttools.app.core.notification.TaskNotificationStatus
import com.nexttools.app.data.governance.SystemGovernanceRepository
import com.nexttools.app.data.storage.DiagnosticDatabase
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

  private val _deviceCapabilities = MutableStateFlow(DeviceCapabilitiesSnapshot())
  val deviceCapabilities: StateFlow<DeviceCapabilitiesSnapshot> = _deviceCapabilities.asStateFlow()

  private val _governanceState = MutableStateFlow(GovernanceStatus())
  val governanceState: StateFlow<GovernanceStatus> = _governanceState.asStateFlow()

  private val _installedApps = MutableStateFlow<List<ManagedAppItem>>(emptyList())
  val installedApps: StateFlow<List<ManagedAppItem>> = _installedApps.asStateFlow()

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
        val nowElapsed = android.os.SystemClock.elapsedRealtime()
        if (lastThermalReadElapsedMs == 0L || nowElapsed - lastThermalReadElapsedMs >= 10_000L) {
          lastThermalReadElapsedMs = nowElapsed
          val thermal = withContext(Dispatchers.IO) { container.capabilitiesRepository.readThermalStatus() }
          _deviceCapabilities.update { it.copy(thermalStatus = thermal) }
        }
        val cfg = container.alertPreferencesRepository.currentConfig
        if (cfg.alertsEnabled) {
          if (hw.batteryTempCelsius >= cfg.thermalThresholdCelsius) {
            container.notificationHelper.notifyPreventiveAlert(
              alertKey = "thermal_high",
              title = "Alerta térmica en ${hw.commercialName.ifBlank { "tu equipo" }}",
              body = "Batería a ${hw.batteryTempCelsius} °C (supera tu límite de ${cfg.thermalThresholdCelsius.toInt()} °C).",
            )
          }
          if (hw.batteryCharging && hw.batteryPowerWatts in 0.4f..cfg.minChargerWattsThreshold) {
            val wattsText = String.format(java.util.Locale.getDefault(), "%.1f W", hw.batteryPowerWatts)
            container.notificationHelper.notifyPreventiveAlert(
              alertKey = "slow_charger",
              title = "Cargador lento detectado",
              body = "Tu equipo está cargando a $wattsText (por debajo de tu mínimo de ${cfg.minChargerWattsThreshold.toInt()} W).",
            )
          }
        }
      }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(3000L), lastHardwareSnapshot)

  init {
    refreshCapabilitiesAndGovernance()
    refreshInstalledApps()
  }

  fun setTabActive(active: Boolean) {
    isTabActive.value = active
  }

  private fun refreshCapabilitiesAndGovernance() {
    viewModelScope.launch {
      _deviceCapabilities.value = container.capabilitiesRepository.loadCapabilities()
    }
    viewModelScope.launch {
      val detected = container.governanceRepository.detectGovernanceCapabilities()
      _governanceState.update { current ->
        detected.copy(
          isTorchOn = current.isTorchOn,
          flashlightMode = current.flashlightMode,
          isSpeakerCleaning = current.isSpeakerCleaning,
          isStereoTesting = current.isStereoTesting,
          lastActionReport = current.lastActionReport,
        )
      }
    }
  }

  fun refreshInstalledApps() {
    viewModelScope.launch { _installedApps.value = container.governanceRepository.loadManageableApps() }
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
      timeoutMs = 20_000L,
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
          val msg = "Sin Root: comandos AOT/GameMode copiados para $packageName (listos para ADB/Shizuku)."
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
    runCatching {
      getApplication<Application>().startActivity(container.gameBoosterRepository.createDoNotDisturbIntent())
    }
  }

  fun runSafeMemoryOptimization(onHaptic: () -> Unit, onNotify: (String) -> Unit) {
    orchestrator.launchTracked(
      scope = viewModelScope,
      lane = TaskLane.GOVERNANCE,
      timeoutMs = 15_000L,
      onTimeoutOrError = { err ->
        _governanceState.update { it.copy(isExecutingAction = false) }
        val reason = SystemNotificationHelper.translateThrowableToSpanish(err)
        val msg = "Limpieza rápida interrumpida: $reason."
        container.notificationHelper.notifyTaskStatus(
          notificationId = SystemNotificationHelper.ID_OPTIMIZATION,
          taskTitle = "Limpieza Rápida",
          status = TaskNotificationStatus.ERROR,
          detail = msg,
        )
        onNotify(msg)
      },
    ) {
      _governanceState.update { it.copy(isExecutingAction = true) }
      onHaptic()
      try {
        val report = container.governanceRepository.runSafeSystemOptimization(_governanceState.value.hasRootAccess)
        _governanceState.update { it.copy(isExecutingAction = false, lastActionReport = report) }
        container.notificationHelper.notifyTaskStatus(
          notificationId = SystemNotificationHelper.ID_OPTIMIZATION,
          taskTitle = "Limpieza Rápida",
          status = TaskNotificationStatus.COMPLETADA,
          detail = report,
        )
        onNotify(report)
      } finally {
        _governanceState.update { it.copy(isExecutingAction = false) }
      }
    }
  }

  fun applyCpuGovernorProfile(governor: String, onNotify: (String) -> Unit) {
    orchestrator.launchTracked(scope = viewModelScope, lane = TaskLane.GOVERNANCE, timeoutMs = 10_000L) {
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
    orchestrator.launchTracked(scope = viewModelScope, lane = TaskLane.GOVERNANCE, timeoutMs = 8_000L) {
      val (stoppedByRoot, intent) =
        container.governanceRepository.stopAppAction(packageName, _governanceState.value.hasRootAccess)
      when {
        stoppedByRoot -> onNotify("Aplicación detenida inmediatamente por Root.")
        intent != null -> {
          pendingAppRefreshAfterExternalAction = true
          runCatching { getApplication<Application>().startActivity(intent) }
        }
        else -> onNotify("Paquete protegido del sistema: acción bloqueada por seguridad.")
      }
    }
  }

  fun requestFreezeOrCopyAdb(packageName: String, onNotify: (String) -> Unit) {
    orchestrator.launchTracked(scope = viewModelScope, lane = TaskLane.GOVERNANCE, timeoutMs = 8_000L) {
      if (_governanceState.value.hasRootAccess) {
        val (ok, msg) = container.governanceRepository.freezeAppWithRoot(packageName, true)
        onNotify(msg)
        if (ok) refreshInstalledApps()
      } else {
        val cmds =
          SystemGovernanceRepository.buildSafeAdbDebloatCommands(
            packageName,
            getApplication<Application>().packageName,
          )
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
    container.gameBoosterRepository.releaseAll()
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
