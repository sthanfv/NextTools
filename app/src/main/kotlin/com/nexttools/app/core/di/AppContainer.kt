package com.nexttools.app.core.di

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import com.nexttools.app.core.cache.TtlLruCache
import com.nexttools.app.core.execution.ResourceBudgetGovernor
import com.nexttools.app.core.execution.TaskLane
import com.nexttools.app.core.execution.TaskOrchestrator
import com.nexttools.app.core.notification.SystemNotificationHelper
import com.nexttools.app.core.privilege.ShizukuPrivilegeBridge
import com.nexttools.app.data.governance.GameBoosterRepository
import com.nexttools.app.data.governance.HardwareActuatorController
import com.nexttools.app.data.governance.SystemGovernanceRepository
import com.nexttools.app.data.hardware.BatteryHistoryRepository
import com.nexttools.app.data.hardware.DeepBatteryDiagnosticsEngine
import com.nexttools.app.data.hardware.DeviceCapabilitiesRepository
import com.nexttools.app.data.hardware.ExtendedDeviceTelemetryRepository
import com.nexttools.app.data.hardware.HardwareRepository
import com.nexttools.app.data.hardware.PowerConsumptionMonitorEngine
import com.nexttools.app.data.hardware.ShizukuDeepInspectorEngine
import com.nexttools.app.data.network.AppNetworkUsageRepository
import com.nexttools.app.data.network.CellularInspector
import com.nexttools.app.data.network.LocalFirewallRepository
import com.nexttools.app.data.network.NetworkRepository
import com.nexttools.app.data.network.WifiSpectrumAnalyzer
import com.nexttools.app.data.privilege.RootDeepTelemetryReader
import com.nexttools.app.data.privilege.RootPowerBackend
import com.nexttools.app.data.scanner.QrScanHistoryRepository
import com.nexttools.app.data.security.ApkSessionInstallerEngine
import com.nexttools.app.data.security.AppSecurityScannerRepository
import com.nexttools.app.data.sensors.AudioMeterRepository
import com.nexttools.app.data.sensors.SensorsRepository
import com.nexttools.app.data.storage.AlertPreferencesRepository
import com.nexttools.app.data.storage.AppStorageStatsRepository
import com.nexttools.app.data.storage.DiagnosticDatabase
import com.nexttools.app.data.storage.DuplicateFileFinder
import com.nexttools.app.data.storage.StorageCleanerRepository
import com.nexttools.app.data.update.AppUpdateBackend
import com.nexttools.app.domain.model.AppSecurityAuditItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

/**
 * Contenedor único de inyección de dependencias (AppContainer) siguiendo el estándar oficial Android.
 * Centraliza el gobernador adaptativo de RAM/temperatura, cachés purgables y cancelación de procesos.
 */
class AppContainer(val application: Application) {

  private val clipboardScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  @Volatile private var pendingClipboardClearJob: Job? = null
  @Volatile private var lastSensitiveCopyTimestampMs: Long = 0L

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
  val rootDeepTelemetryReader: RootDeepTelemetryReader by lazy { RootDeepTelemetryReader() }
  val deepBatteryDiagnosticsEngine: DeepBatteryDiagnosticsEngine by lazy {
    DeepBatteryDiagnosticsEngine(
      shizukuBridge = shizukuPrivilegeBridge,
      rootPowerBackend = rootPowerBackend,
    )
  }
  val shizukuDeepInspectorEngine: ShizukuDeepInspectorEngine by lazy {
    ShizukuDeepInspectorEngine(
      shizukuBridge = shizukuPrivilegeBridge,
      rootPowerBackend = rootPowerBackend,
      budgetProvider = { resourceBudgetGovernor.currentBudget() },
    )
  }
  val powerConsumptionMonitorEngine: PowerConsumptionMonitorEngine by lazy {
    PowerConsumptionMonitorEngine(
      context = application,
      shizukuBridge = shizukuPrivilegeBridge,
      rootPowerBackend = rootPowerBackend,
      budgetProvider = { resourceBudgetGovernor.currentBudget() },
    )
  }

  val hardwareRepository: HardwareRepository by lazy { HardwareRepository(application) }
  val batteryHistoryRepository: BatteryHistoryRepository by lazy { BatteryHistoryRepository(application) }
  val capabilitiesRepository: DeviceCapabilitiesRepository by lazy {
    DeviceCapabilitiesRepository(application)
  }
  val extendedTelemetryRepository: ExtendedDeviceTelemetryRepository by lazy {
    ExtendedDeviceTelemetryRepository(
      context = application,
      budgetProvider = { resourceBudgetGovernor.currentBudget() },
    )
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
    GameBoosterRepository(application, shizukuPrivilegeBridge, rootPowerBackend)
  }
  val quickOptimizationProfileRepository: com.nexttools.app.data.governance.QuickOptimizationProfileRepository by lazy {
    com.nexttools.app.data.governance.QuickOptimizationProfileRepository(
      context = application,
      governanceRepository = governanceRepository,
      gameBoosterRepository = gameBoosterRepository,
      alertPreferencesRepository = alertPreferencesRepository,
      shizukuBridge = shizukuPrivilegeBridge,
      rootPowerBackend = rootPowerBackend,
      budgetProvider = { resourceBudgetGovernor.currentBudget() },
    )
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
  val appNetworkUsageRepository: AppNetworkUsageRepository by lazy { AppNetworkUsageRepository(application) }
  val localFirewallRepository: LocalFirewallRepository by lazy {
    LocalFirewallRepository(application)
  }
  val alertPreferencesRepository: AlertPreferencesRepository by lazy {
    AlertPreferencesRepository(application)
  }
  val notificationHelper: SystemNotificationHelper by lazy { SystemNotificationHelper(application) }
  val diagnosticDatabase: DiagnosticDatabase by lazy { DiagnosticDatabase(application) }
  val qrScanHistoryRepository: QrScanHistoryRepository by lazy {
    QrScanHistoryRepository(application, diagnosticDatabase)
  }
  val appUpdateBackend: AppUpdateBackend by lazy { AppUpdateBackend(application) }

  /**
   * Responde de forma graduada a señales de presión de memoria del sistema (`onTrimMemory` / `onLowMemory`):
   * siempre purga cachés y, ante presión baja o crítica, cancela escaneos pesados no esenciales para
   * que Android nunca tenga que matar otras aplicaciones ni desestabilizar el dispositivo.
   */
  fun onMemoryPressure(trimLevel: Int) {
    securityAuditCache.clear()
    purgeSharedMediaCache(maxAgeMs = 0L)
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
    purgeSharedMediaCache(maxAgeMs = 0L)
    resourceBudgetGovernor.notifyOutOfMemoryRecovered()
    taskOrchestrator.cancelHeavyBackgroundLanes()
  }

  /**
   * Purga cachés acotadas cuando el sistema operativo solicita liberar RAM.
   */
  fun onTrimMemory() {
    securityAuditCache.clear()
    purgeSharedMediaCache(maxAgeMs = 0L)
  }

  /**
   * Elimina archivos temporales compartibles (PDFs, fotos limpias y QR) de `cacheDir/shared_media/`
   * verificando confinamiento de ruta canónica para impedir fugas residuales en disco.
   */
  fun purgeSharedMediaCache(maxAgeMs: Long = 0L) {
    runCatching {
      val shareDir = File(application.cacheDir, "shared_media")
      if (!shareDir.exists() || !shareDir.isDirectory) return@runCatching
      val canonicalRoot = shareDir.canonicalPath + File.separator
      val cutoff = if (maxAgeMs > 0L) System.currentTimeMillis() - maxAgeMs else Long.MAX_VALUE
      shareDir.listFiles()?.forEach { entry ->
        val safePath = runCatching { entry.canonicalPath }.getOrNull().orEmpty()
        if (entry.isFile && safePath.startsWith(canonicalRoot) && entry.lastModified() <= cutoff) {
          runCatching { entry.delete() }
        }
      }
    }
    purgeStaleApkStagingCache(maxAgeMs = if (maxAgeMs == 0L) 30L * 60L * 1000L else maxAgeMs)
  }

  private fun purgeStaleApkStagingCache(maxAgeMs: Long) {
    if (ApkSessionInstallerEngine.isInstallInFlight) return
    runCatching {
      val stageDir = File(application.cacheDir, "apk_stage")
      if (!stageDir.exists() || !stageDir.isDirectory) return@runCatching
      val canonicalRoot = stageDir.canonicalPath + File.separator
      val cutoff = if (maxAgeMs > 0L) System.currentTimeMillis() - maxAgeMs else Long.MAX_VALUE
      stageDir.listFiles()?.forEach { entry ->
        val safePath = runCatching { entry.canonicalPath }.getOrNull().orEmpty()
        if (safePath.startsWith(canonicalRoot) && entry.lastModified() <= cutoff) {
          runCatching {
            if (entry.isDirectory) entry.deleteRecursively() else entry.delete()
          }
        }
      }
    }
  }

  /**
   * Programa la limpieza diferida de un secreto copiado (p. ej. clave de bóveda o Wi-Fi QR) fuera
   * del ciclo de vida de la UI sin retener el secreto en claro ni depender de `primaryClip` en
   * segundo plano (bloqueado desde Android 10+).
   */
  fun scheduleSensitiveClipboardClear(secretText: String, ttlMs: Long = 45_000L) {
    if (secretText.isEmpty()) return
    val copyStamp = System.currentTimeMillis()
    lastSensitiveCopyTimestampMs = copyStamp
    pendingClipboardClearJob?.cancel()
    pendingClipboardClearJob =
      clipboardScope.launch {
        delay(ttlMs)
        runCatching {
          val cb = application.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return@runCatching
          val descTimestamp = cb.primaryClipDescription?.timestamp ?: 0L
          if (shouldClearClipboardOnTimer(copyStamp, lastSensitiveCopyTimestampMs, descTimestamp)) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
              cb.clearPrimaryClip()
            } else {
              cb.setPrimaryClip(ClipData.newPlainText("", ""))
            }
          }
        }
      }
  }

  companion object {
    private const val CLIPBOARD_TIMESTAMP_DRIFT_MS = 2_000L

    /**
     * Decide de forma pura si debe limpiarse el portapapeles al vencer el temporizador:
     * evita fallos silenciosos en Android 10+ cuando `primaryClip` devuelve `null` en 2º plano,
     * respetando si el usuario copió algo nuevo más tarde (`currentDescTimestampMs`).
     */
    internal fun shouldClearClipboardOnTimer(
      copyTimestampMs: Long,
      latestCopyTimestampMs: Long,
      currentDescTimestampMs: Long,
    ): Boolean {
      if (copyTimestampMs <= 0L || copyTimestampMs != latestCopyTimestampMs) return false
      return currentDescTimestampMs <= 0L || currentDescTimestampMs <= copyTimestampMs + CLIPBOARD_TIMESTAMP_DRIFT_MS
    }
  }

  /**
   * Libera actuadores físicos (linterna, altavoz, Wi-Fi Lock) y cancela carriles activos.
   * Si [preserveStorageWrites] es `true` (cierre de Activity con proceso vivo), evita abortar
   * borrados SAF en [TaskLane.STORAGE_WRITE] y solo desenlaza el UserService transitorio de Shizuku
   * sin destruir listeners ni el ejecutor del singleton.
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
    purgeSharedMediaCache(maxAgeMs = if (preserveStorageWrites) 15L * 60L * 1000L else 0L)
    if (shizukuBridgeLazy.isInitialized()) {
      if (preserveStorageWrites) {
        runCatching { shizukuBridgeLazy.value.unbindTransientService() }
      } else {
        runCatching { shizukuBridgeLazy.value.dispose() }
      }
    }
  }
}
