package com.nexttools.app.core.di

import android.app.Application
import com.nexttools.app.core.cache.TtlLruCache
import com.nexttools.app.core.execution.ResourceBudgetGovernor
import com.nexttools.app.core.execution.TaskLane
import com.nexttools.app.core.execution.TaskOrchestrator
import com.nexttools.app.core.notification.SystemNotificationHelper
import com.nexttools.app.core.privilege.ShizukuPrivilegeBridge
import com.nexttools.app.data.governance.GameBoosterRepository
import com.nexttools.app.data.governance.HardwareActuatorController
import com.nexttools.app.data.governance.SystemGovernanceRepository
import com.nexttools.app.data.hardware.DeepBatteryDiagnosticsEngine
import com.nexttools.app.data.hardware.DeviceCapabilitiesRepository
import com.nexttools.app.data.hardware.HardwareRepository
import com.nexttools.app.data.hardware.PowerConsumptionMonitorEngine
import com.nexttools.app.data.network.CellularInspector
import com.nexttools.app.data.network.LocalFirewallRepository
import com.nexttools.app.data.network.NetworkRepository
import com.nexttools.app.data.network.WifiSpectrumAnalyzer
import com.nexttools.app.data.privilege.RootPowerBackend
import com.nexttools.app.data.security.AppSecurityScannerRepository
import com.nexttools.app.data.sensors.AudioMeterRepository
import com.nexttools.app.data.sensors.SensorsRepository
import com.nexttools.app.data.storage.AlertPreferencesRepository
import com.nexttools.app.data.storage.AppStorageStatsRepository
import com.nexttools.app.data.storage.DiagnosticDatabase
import com.nexttools.app.data.storage.DuplicateFileFinder
import com.nexttools.app.data.storage.StorageCleanerRepository
import com.nexttools.app.domain.model.AppSecurityAuditItem

/**
 * Contenedor único de inyección de dependencias (AppContainer) siguiendo el estándar oficial Android.
 * Centraliza el gobernador adaptativo de RAM/temperatura, cachés purgables y cancelación de procesos.
 */
class AppContainer(val application: Application) {

  val resourceBudgetGovernor: ResourceBudgetGovernor = ResourceBudgetGovernor(application)

  val securityAuditCache: TtlLruCache<String, AppSecurityAuditItem> =
    TtlLruCache(maxEntries = 220, defaultTtlMs = 30L * 60L * 1000L)

  val taskOrchestrator: TaskOrchestrator =
    TaskOrchestrator(
      budgetProvider = { resourceBudgetGovernor.currentBudget() },
      onEmergencyMemoryCleanup = { onEmergencyMemoryRecovery() },
    )

  private val shizukuBridgeLazy = lazy { ShizukuPrivilegeBridge(application) }
  val shizukuPrivilegeBridge: ShizukuPrivilegeBridge by shizukuBridgeLazy
  val rootPowerBackend: RootPowerBackend by lazy { RootPowerBackend(application) }
  val deepBatteryDiagnosticsEngine: DeepBatteryDiagnosticsEngine by lazy {
    DeepBatteryDiagnosticsEngine(shizukuPrivilegeBridge)
  }
  val powerConsumptionMonitorEngine: PowerConsumptionMonitorEngine by lazy {
    PowerConsumptionMonitorEngine(
      context = application,
      shizukuBridge = shizukuPrivilegeBridge,
      budgetProvider = { resourceBudgetGovernor.currentBudget() },
    )
  }

  val hardwareRepository: HardwareRepository by lazy { HardwareRepository(application) }
  val capabilitiesRepository: DeviceCapabilitiesRepository by lazy {
    DeviceCapabilitiesRepository(application)
  }
  val actuatorController: HardwareActuatorController by lazy {
    HardwareActuatorController(application)
  }
  val governanceRepository: SystemGovernanceRepository by lazy {
    SystemGovernanceRepository(
      context = application,
      actuators = actuatorController,
      shizukuBridge = shizukuPrivilegeBridge,
      rootPowerBackend = rootPowerBackend,
    )
  }
  val gameBoosterRepository: GameBoosterRepository by lazy {
    GameBoosterRepository(application, shizukuPrivilegeBridge)
  }
  val appStorageStatsRepository: AppStorageStatsRepository by lazy {
    AppStorageStatsRepository(application)
  }
  val securityScannerRepository: AppSecurityScannerRepository by lazy {
    AppSecurityScannerRepository(
      context = application,
      auditCache = securityAuditCache,
      budgetProvider = { resourceBudgetGovernor.currentBudget() },
    )
  }
  val storageCleanerRepository: StorageCleanerRepository by lazy {
    StorageCleanerRepository(
      context = application,
      budgetProvider = { resourceBudgetGovernor.currentBudget() },
    )
  }
  val duplicateFileFinder: DuplicateFileFinder by lazy {
    DuplicateFileFinder(
      context = application,
      budgetProvider = { resourceBudgetGovernor.currentBudget() },
    )
  }
  val sensorsRepository: SensorsRepository by lazy { SensorsRepository(application) }
  val audioMeterRepository: AudioMeterRepository by lazy { AudioMeterRepository(application) }
  val networkRepository: NetworkRepository by lazy {
    NetworkRepository(
      context = application,
      budgetProvider = { resourceBudgetGovernor.currentBudget() },
    )
  }
  val wifiSpectrumAnalyzer: WifiSpectrumAnalyzer by lazy { WifiSpectrumAnalyzer(application) }
  val cellularInspector: CellularInspector by lazy { CellularInspector(application) }
  val localFirewallRepository: LocalFirewallRepository by lazy {
    LocalFirewallRepository(application)
  }
  val alertPreferencesRepository: AlertPreferencesRepository by lazy {
    AlertPreferencesRepository(application)
  }
  val notificationHelper: SystemNotificationHelper by lazy { SystemNotificationHelper(application) }
  val diagnosticDatabase: DiagnosticDatabase by lazy { DiagnosticDatabase(application) }

  /**
   * Responde de forma graduada a señales de presión de memoria del sistema (`onTrimMemory` / `onLowMemory`):
   * siempre purga cachés y, ante presión baja o crítica, cancela escaneos pesados no esenciales para
   * que Android nunca tenga que matar otras aplicaciones ni desestabilizar el dispositivo.
   */
  fun onMemoryPressure(trimLevel: Int) {
    securityAuditCache.clear()
    resourceBudgetGovernor.notifyMemoryPressure(trimLevel)
    if (ResourceBudgetGovernor.shouldCancelHeavyBackgroundTasks(trimLevel)) {
      taskOrchestrator.cancelHeavyBackgroundLanes()
    }
  }

  /**
   * Contención inmediata ante una recuperación de memoria crítica (`OutOfMemoryError`).
   */
  fun onEmergencyMemoryRecovery() {
    securityAuditCache.clear()
    resourceBudgetGovernor.notifyOutOfMemoryRecovered()
    taskOrchestrator.cancelHeavyBackgroundLanes()
  }

  /**
   * Purga cachés acotadas cuando el sistema operativo solicita liberar RAM.
   */
  fun onTrimMemory() {
    securityAuditCache.clear()
  }

  /**
   * Libera actuadores físicos (linterna, altavoz, Wi-Fi Lock) y cancela carriles activos.
   * Si [preserveStorageWrites] es `true`, evita abortar borrados SAF en curso en [TaskLane.STORAGE_WRITE].
   */
  fun releaseActiveHardwareResources(preserveStorageWrites: Boolean = false) {
    if (preserveStorageWrites) {
      TaskLane.entries.filter { it != TaskLane.STORAGE_WRITE }.forEach { taskOrchestrator.cancelLane(it) }
    } else {
      taskOrchestrator.cancelAll()
    }
    runCatching { actuatorController.setFlashlightState(false) }
    actuatorController.stopSpeakerAudio()
    gameBoosterRepository.releaseAll()
    if (!preserveStorageWrites && shizukuBridgeLazy.isInitialized()) {
      runCatching { shizukuBridgeLazy.value.dispose() }
    }
  }
}
