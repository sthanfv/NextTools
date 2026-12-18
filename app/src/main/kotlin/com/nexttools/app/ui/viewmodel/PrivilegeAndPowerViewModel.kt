package com.nexttools.app.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nexttools.app.NextToolsApplication
import com.nexttools.app.core.di.AppContainer
import com.nexttools.app.core.execution.ExecutionFailureKind
import com.nexttools.app.core.execution.TaskLane
import com.nexttools.app.core.execution.TaskOrchestrator
import com.nexttools.app.core.notification.SystemNotificationHelper
import com.nexttools.app.domain.model.DeepBatteryReport
import com.nexttools.app.domain.model.HardwareSnapshot
import com.nexttools.app.domain.model.PowerConsumptionReport
import com.nexttools.app.domain.model.PowerRootStatus
import com.nexttools.app.domain.model.PrivilegeBridgeState
import com.nexttools.app.domain.model.RootDeepTelemetryReport
import com.nexttools.app.domain.model.ShizukuDeepSystemReport
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * ViewModel modular para Capas 5, 7 y 8:
 * - Todas las operaciones corren bajo [TaskOrchestrator] en el carril exclusivo [TaskLane.PRIVILEGE],
 *   con watchdog duro, cola de reintentos con auto-reconexión de Shizuku, disyuntor (Circuit Breaker)
 *   y cancelación garantizada en `ON_STOP` ([onAppBackgrounded]).
 */
class PrivilegeAndPowerViewModel(application: Application) : AndroidViewModel(application) {

  private val container: AppContainer =
    (application as? NextToolsApplication)?.container ?: AppContainer(application)
  private val orchestrator = container.taskOrchestrator

  val privilegeState: StateFlow<PrivilegeBridgeState> = container.shizukuPrivilegeBridge.state
  val powerRootStatus: StateFlow<PowerRootStatus> = container.rootPowerBackend.status
  val rootDeepTelemetryReport: StateFlow<RootDeepTelemetryReport> = container.rootDeepTelemetryReader.report

  private val _deepBatteryReport = MutableStateFlow(DeepBatteryReport())
  val deepBatteryReport: StateFlow<DeepBatteryReport> = _deepBatteryReport.asStateFlow()

  private val _isRunningDeepBattery = MutableStateFlow(false)
  val isRunningDeepBattery: StateFlow<Boolean> = _isRunningDeepBattery.asStateFlow()

  private val _shizukuDeepReport = MutableStateFlow(ShizukuDeepSystemReport())
  val shizukuDeepReport: StateFlow<ShizukuDeepSystemReport> = _shizukuDeepReport.asStateFlow()

  private val _isRunningShizukuDeep = MutableStateFlow(false)
  val isRunningShizukuDeep: StateFlow<Boolean> = _isRunningShizukuDeep.asStateFlow()

  private val _isRunningPowerRoot = MutableStateFlow(false)
  val isRunningPowerRoot: StateFlow<Boolean> = _isRunningPowerRoot.asStateFlow()

  private val _isRunningRootDeep = MutableStateFlow(false)
  val isRunningRootDeep: StateFlow<Boolean> = _isRunningRootDeep.asStateFlow()

  private val _powerConsumptionReport = MutableStateFlow(PowerConsumptionReport())
  val powerConsumptionReport: StateFlow<PowerConsumptionReport> = _powerConsumptionReport.asStateFlow()

  fun refreshPrivilegeState(onNotify: ((String) -> Unit)? = null) {
    orchestrator.launchTracked(
      scope = viewModelScope,
      lane = TaskLane.PRIVILEGE,
      replaceExisting = false,
      timeoutMs = TaskOrchestrator.SHELL_TIMEOUT_MS,
      maxRetries = 1,
      operationLabel = "Revisar funciones avanzadas",
      onTimeoutOrError = { err ->
        val reason = SystemNotificationHelper.translateThrowableToSpanish(err)
        onNotify?.invoke("No se pudo comprobar el estado avanzado: $reason.")
      },
    ) {
      val rootStatus =
        if (powerRootStatus.value.isPowerBuild) {
          container.rootPowerBackend.refreshRootStatus()
        } else {
          powerRootStatus.value
        }
      val updated = container.shizukuPrivilegeBridge.refreshState(rootGranted = rootStatus.rootGranted)
      onNotify?.invoke(updated.statusSummary)
    }
  }

  fun requestShizukuPermission(onNotify: (String) -> Unit) {
    val launched = container.shizukuPrivilegeBridge.requestShizukuPermission()
    if (!launched) {
      onNotify("Abre e inicia Shizuku primero para activar las funciones avanzadas.")
    }
  }

  fun runDeepBatteryAudit(fallbackDesignMah: Int, onNotify: (String) -> Unit) {
    if (_isRunningDeepBattery.value) return
    _isRunningDeepBattery.value = true
    orchestrator.launchTracked(
      scope = viewModelScope,
      lane = TaskLane.PRIVILEGE,
      replaceExisting = false,
      timeoutMs = TaskOrchestrator.PRIVILEGE_TIMEOUT_MS,
      maxRetries = 1,
      operationLabel = "Revisión avanzada de batería",
      onBeforeRetry = { _, failure, _ ->
        if (failure.kind == ExecutionFailureKind.IPC_OR_SERVICE_KILLED ||
          failure.kind == ExecutionFailureKind.TIMEOUT
        ) {
          container.shizukuPrivilegeBridge.resetConnection()
        }
      },
      onTimeoutOrError = { err ->
        _isRunningDeepBattery.value = false
        val reason = SystemNotificationHelper.translateThrowableToSpanish(err)
        val msg = "No se pudo completar la revisión de batería: $reason."
        _deepBatteryReport.value =
          _deepBatteryReport.value.copy(
            availableViaShizuku = false,
            statusMessage = msg,
          )
        onNotify(msg)
      },
    ) {
      try {
        val report = container.deepBatteryDiagnosticsEngine.runDeepBatteryAudit(fallbackDesignMah)
        _deepBatteryReport.value = report
        onNotify(report.statusMessage)
      } finally {
        _isRunningDeepBattery.value = false
      }
    }
  }

  /**
   * Auditoría profunda Nivel 2 (Shizuku solo lectura): procesos reales RAM/CPU y pantalla encendida.
   */
  fun runShizukuDeepAudit(onNotify: (String) -> Unit) {
    if (_isRunningShizukuDeep.value) return
    _isRunningShizukuDeep.value = true
    orchestrator.launchTracked(
      scope = viewModelScope,
      lane = TaskLane.PRIVILEGE,
      replaceExisting = false,
      timeoutMs = TaskOrchestrator.PRIVILEGE_TIMEOUT_MS,
      maxRetries = 1,
      operationLabel = "Auditoría profunda de procesos (Shizuku)",
      onBeforeRetry = { _, failure, _ ->
        if (failure.kind == ExecutionFailureKind.IPC_OR_SERVICE_KILLED ||
          failure.kind == ExecutionFailureKind.TIMEOUT
        ) {
          container.shizukuPrivilegeBridge.resetConnection()
        }
      },
      onTimeoutOrError = { err ->
        _isRunningShizukuDeep.value = false
        val msg = "Auditoría profunda detenida: ${SystemNotificationHelper.translateThrowableToSpanish(err)}."
        _shizukuDeepReport.update { it.copy(availableViaShizuku = false, statusMessage = msg) }
        onNotify(msg)
      },
    ) {
      try {
        val report = container.shizukuDeepInspectorEngine.runDeepSystemAudit()
        _shizukuDeepReport.value = report
        onNotify(report.statusMessage)
      } finally {
        _isRunningShizukuDeep.value = false
      }
    }
  }

  /**
   * Lectura profunda Nivel 3 (Root solo lectura, disponible únicamente en edición Power).
   */
  fun runRootDeepTelemetry(onNotify: (String) -> Unit) {
    if (_isRunningRootDeep.value) return
    _isRunningRootDeep.value = true
    orchestrator.launchTracked(
      scope = viewModelScope,
      lane = TaskLane.PRIVILEGE,
      replaceExisting = false,
      timeoutMs = TaskOrchestrator.PRIVILEGE_TIMEOUT_MS,
      maxRetries = 0,
      operationLabel = "Lectura profunda de sensores Root",
      onTimeoutOrError = { err ->
        _isRunningRootDeep.value = false
        onNotify("Lectura profunda Root detenida: ${SystemNotificationHelper.translateThrowableToSpanish(err)}.")
      },
    ) {
      try {
        val report = container.rootDeepTelemetryReader.readDeepTelemetry()
        onNotify(report.statusMessage)
      } finally {
        _isRunningRootDeep.value = false
      }
    }
  }

  /**
   * Ejecuta la auditoría dedicada de consumo eléctrico, bloqueos de reposo en segundo plano y uso de CPU
   * bajo el carril protegido [TaskLane.PRIVILEGE] con watchdog duro y reintento seguro.
   */
  fun runPowerConsumptionAudit(
    snapshot: HardwareSnapshot,
    onNotify: (String) -> Unit,
    refreshPrivilegeFirst: Boolean = false,
  ) {
    if (_powerConsumptionReport.value.isAuditing) return
    _powerConsumptionReport.update { it.copy(isAuditing = true) }
    orchestrator.launchTracked(
      scope = viewModelScope,
      lane = TaskLane.PRIVILEGE,
      replaceExisting = false,
      timeoutMs = TaskOrchestrator.PRIVILEGE_TIMEOUT_MS,
      maxRetries = 1,
      operationLabel = "Auditoría de consumo y segundo plano",
      onBeforeRetry = { _, failure, _ ->
        if (failure.kind == ExecutionFailureKind.IPC_OR_SERVICE_KILLED ||
          failure.kind == ExecutionFailureKind.TIMEOUT
        ) {
          container.shizukuPrivilegeBridge.resetConnection()
        }
      },
      onTimeoutOrError = { err ->
        val reason = SystemNotificationHelper.translateThrowableToSpanish(err)
        val msg = "La auditoría de energía se detuvo: $reason."
        _powerConsumptionReport.update { it.copy(isAuditing = false, auditStatusNote = msg) }
        onNotify(msg)
      },
    ) {
      try {
        if (refreshPrivilegeFirst) {
          val rootStatus =
            if (powerRootStatus.value.isPowerBuild) {
              container.rootPowerBackend.refreshRootStatus()
            } else {
              powerRootStatus.value
            }
          container.shizukuPrivilegeBridge.refreshState(rootGranted = rootStatus.rootGranted)
        }
        val report = container.powerConsumptionMonitorEngine.runPowerAudit(snapshot)
        _powerConsumptionReport.value = report
        onNotify(report.auditStatusNote)
      } finally {
        _powerConsumptionReport.update { it.copy(isAuditing = false) }
      }
    }
  }

  fun openBatterySaverSettings() {
    runCatching {
      getApplication<Application>().startActivity(
        container.powerConsumptionMonitorEngine.createBatterySaverSettingsIntent(),
      )
    }
  }

  fun openBatteryOptimizationSettings() {
    runCatching {
      getApplication<Application>().startActivity(
        container.powerConsumptionMonitorEngine.createBatteryOptimizationSettingsIntent(),
      )
    }
  }

  fun refreshRootStatus(onNotify: (String) -> Unit) {
    runPowerRootAction(
      operationLabel = "Comprobar control total",
      timeoutMs = TaskOrchestrator.SHELL_TIMEOUT_MS,
      maxRetries = 1,
      onNotify = onNotify,
    ) {
      val status = container.rootPowerBackend.refreshRootStatus()
      container.shizukuPrivilegeBridge.refreshState(rootGranted = status.rootGranted)
      status.lastActionReport
    }
  }

  fun applyChargeLimit(targetPercent: Int, onNotify: (String) -> Unit) {
    runPowerRootAction(
      operationLabel = "Límite de carga ($targetPercent %)",
      timeoutMs = TaskOrchestrator.SHELL_TIMEOUT_MS,
      maxRetries = 0,
      onNotify = onNotify,
    ) {
      container.rootPowerBackend.applyChargeLimit(targetPercent).second
    }
  }

  fun scanRootOrphans(onNotify: (String) -> Unit) {
    runPowerRootAction(
      operationLabel = "Buscar restos del sistema",
      timeoutMs = TaskOrchestrator.PRIVILEGE_TIMEOUT_MS,
      maxRetries = 1,
      onNotify = onNotify,
    ) {
      container.rootPowerBackend.scanSafeOrphans().lastActionReport
    }
  }

  fun deleteRootOrphan(path: String, onNotify: (String) -> Unit) {
    runPowerRootAction(
      operationLabel = "Borrar archivo sobrante",
      timeoutMs = TaskOrchestrator.SHELL_TIMEOUT_MS,
      maxRetries = 0,
      onNotify = onNotify,
    ) {
      container.rootPowerBackend.deleteSafeOrphan(path).second
    }
  }

  fun applyRootCpuGovernor(governor: String, onNotify: (String) -> Unit) {
    runPowerRootAction(
      operationLabel = "Cambiar modo de energía",
      timeoutMs = TaskOrchestrator.SHELL_TIMEOUT_MS,
      maxRetries = 0,
      onNotify = onNotify,
    ) {
      container.rootPowerBackend.applyCpuGovernor(governor).second
    }
  }

  /**
   * Cancela cualquier operación privilegiada en curso al pasar la app a segundo plano (`ON_STOP`)
   * para impedir que procesos Shizuku o Root queden consumiendo recursos sin supervisión.
   */
  fun onAppBackgrounded() {
    orchestrator.cancelLane(TaskLane.PRIVILEGE)
    _isRunningDeepBattery.value = false
    _isRunningShizukuDeep.value = false
    _isRunningPowerRoot.value = false
    _isRunningRootDeep.value = false
    _powerConsumptionReport.update { it.copy(isAuditing = false) }
  }

  private fun runPowerRootAction(
    operationLabel: String,
    timeoutMs: Long,
    maxRetries: Int = 0,
    onNotify: (String) -> Unit,
    action: suspend () -> String,
  ) {
    if (_isRunningPowerRoot.value) return
    _isRunningPowerRoot.value = true
    orchestrator.launchTracked(
      scope = viewModelScope,
      lane = TaskLane.PRIVILEGE,
      replaceExisting = false,
      timeoutMs = timeoutMs,
      maxRetries = maxRetries,
      operationLabel = operationLabel,
      onTimeoutOrError = { err ->
        _isRunningPowerRoot.value = false
        val reason = SystemNotificationHelper.translateThrowableToSpanish(err)
        onNotify("$operationLabel detenida: $reason.")
      },
    ) {
      try {
        val message = action()
        onNotify(message)
      } finally {
        _isRunningPowerRoot.value = false
      }
    }
  }
}
