package com.nexttools.app.core.di

import android.app.Application
import com.nexttools.app.core.cache.TtlLruCache
import com.nexttools.app.core.execution.TaskOrchestrator
import com.nexttools.app.core.notification.SystemNotificationHelper
import com.nexttools.app.data.governance.GameBoosterRepository
import com.nexttools.app.data.governance.HardwareActuatorController
import com.nexttools.app.data.governance.SystemGovernanceRepository
import com.nexttools.app.data.hardware.DeviceCapabilitiesRepository
import com.nexttools.app.data.hardware.HardwareRepository
import com.nexttools.app.data.network.NetworkRepository
import com.nexttools.app.data.security.AppSecurityScannerRepository
import com.nexttools.app.data.sensors.AudioMeterRepository
import com.nexttools.app.data.sensors.SensorsRepository
import com.nexttools.app.data.storage.AlertPreferencesRepository
import com.nexttools.app.data.storage.DiagnosticDatabase
import com.nexttools.app.data.storage.DuplicateFileFinder
import com.nexttools.app.data.storage.StorageCleanerRepository
import com.nexttools.app.domain.model.AppSecurityAuditItem

/**
 * Contenedor único de inyección de dependencias (AppContainer) siguiendo el estándar oficial Android.
 * Evita instanciar repositorios dentro de ViewModels y centraliza la liberación de cachés y procesos.
 */
class AppContainer(val application: Application) {

  val taskOrchestrator: TaskOrchestrator = TaskOrchestrator()

  val securityAuditCache: TtlLruCache<String, AppSecurityAuditItem> =
    TtlLruCache(maxEntries = 220, defaultTtlMs = 30L * 60L * 1000L)

  val hardwareRepository: HardwareRepository by lazy { HardwareRepository(application) }
  val capabilitiesRepository: DeviceCapabilitiesRepository by lazy {
    DeviceCapabilitiesRepository(application)
  }
  val actuatorController: HardwareActuatorController by lazy {
    HardwareActuatorController(application)
  }
  val governanceRepository: SystemGovernanceRepository by lazy {
    SystemGovernanceRepository(application, actuatorController)
  }
  val gameBoosterRepository: GameBoosterRepository by lazy { GameBoosterRepository(application) }
  val securityScannerRepository: AppSecurityScannerRepository by lazy {
    AppSecurityScannerRepository(application, securityAuditCache)
  }
  val storageCleanerRepository: StorageCleanerRepository by lazy {
    StorageCleanerRepository(application)
  }
  val duplicateFileFinder: DuplicateFileFinder by lazy { DuplicateFileFinder(application) }
  val sensorsRepository: SensorsRepository by lazy { SensorsRepository(application) }
  val audioMeterRepository: AudioMeterRepository by lazy { AudioMeterRepository(application) }
  val networkRepository: NetworkRepository by lazy { NetworkRepository(application) }
  val alertPreferencesRepository: AlertPreferencesRepository by lazy {
    AlertPreferencesRepository(application)
  }
  val notificationHelper: SystemNotificationHelper by lazy { SystemNotificationHelper(application) }
  val diagnosticDatabase: DiagnosticDatabase by lazy { DiagnosticDatabase(application) }

  /**
   * Purga cachés acotadas cuando el sistema operativo solicita liberar RAM (onTrimMemory).
   */
  fun onTrimMemory() {
    securityAuditCache.clear()
  }

  /**
   * Libera bloqueos físicos y cancela carriles activos al pasar a segundo plano.
   */
  fun releaseActiveHardwareResources() {
    taskOrchestrator.cancelAll()
    actuatorController.stopSpeakerAudio()
    gameBoosterRepository.releaseAll()
  }
}
