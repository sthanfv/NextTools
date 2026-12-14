package com.nexttools.app.ui

import android.app.Application
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nexttools.app.data.governance.SystemGovernanceRepository
import com.nexttools.app.data.hardware.HardwareRepository
import com.nexttools.app.data.network.NetworkRepository
import com.nexttools.app.data.sensors.SensorsRepository
import com.nexttools.app.data.storage.DiagnosticDatabase
import com.nexttools.app.domain.model.DiagnosticRecord
import com.nexttools.app.domain.model.GovernanceStatus
import com.nexttools.app.domain.model.GpsWeatherSnapshot
import com.nexttools.app.domain.model.HardwareSnapshot
import com.nexttools.app.domain.model.ManagedAppItem
import com.nexttools.app.domain.model.NetworkDiagnosticResult
import com.nexttools.app.domain.model.NetworkSnapshot
import com.nexttools.app.domain.model.SensorsSnapshot
import java.util.Locale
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
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Secciones principales de navegación de NextTools.
 */
enum class NextToolsTab(val label: String) {
  HARDWARE("Mi Equipo"),
  SENSORES("Herramientas"),
  RED("Internet"),
  ARCHIVOS("Historial"),
}

/**
 * Coordinador reactivo de estado y gobernanza segura de 3 niveles para NextTools.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class NextToolsViewModel(application: Application) : AndroidViewModel(application) {

  private val hardwareRepo = HardwareRepository(application)
  private val sensorsRepo = SensorsRepository(application)
  private val networkRepo = NetworkRepository(application)
  private val governanceRepo = SystemGovernanceRepository(application)
  private val database = DiagnosticDatabase(application)

  private val _selectedTab = MutableStateFlow(NextToolsTab.HARDWARE)
  val selectedTab: StateFlow<NextToolsTab> = _selectedTab.asStateFlow()

  private val _locationPermissionRefresh = MutableStateFlow(0)

  private val _statusBanner = MutableStateFlow<String?>(null)
  val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

  private val _governanceState = MutableStateFlow(GovernanceStatus())
  val governanceState: StateFlow<GovernanceStatus> = _governanceState.asStateFlow()

  private var speakerCleanJob: Job? = null

  val hardwareState: StateFlow<HardwareSnapshot> =
    hardwareRepo
      .observeHardware(1500L)
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = hardwareRepo.captureSnapshot(),
      )

  val sensorsState: StateFlow<SensorsSnapshot> =
    _selectedTab
      .flatMapLatest { tab ->
        if (tab == NextToolsTab.SENSORES) {
          sensorsRepo.observeSensors()
        } else {
          flowOf(SensorsSnapshot())
        }
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(3000L),
        initialValue = SensorsSnapshot(),
      )

  private val _weatherOverlay = MutableStateFlow<Triple<String?, Double?, Double?>>(Triple(null, null, null))
  private val _fetchingWeather = MutableStateFlow(false)

  val gpsWeatherState: StateFlow<GpsWeatherSnapshot> =
    combine(_selectedTab, _locationPermissionRefresh) { tab, _ -> tab }
      .flatMapLatest { tab ->
        if (tab == NextToolsTab.SENSORES) {
          sensorsRepo.observeGps()
        } else {
          flowOf(GpsWeatherSnapshot(hasLocationPermission = sensorsRepo.hasLocationPermission()))
        }
      }
      .combine(_weatherOverlay) { gps, weather ->
        gps.copy(
          weatherSummary = weather.first,
          weatherTempCelsius = weather.second,
          weatherWindKmh = weather.third,
        )
      }
      .combine(_fetchingWeather) { gps, loading ->
        gps.copy(isFetchingWeather = loading)
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(3000L),
        initialValue = GpsWeatherSnapshot(hasLocationPermission = sensorsRepo.hasLocationPermission()),
      )

  private val _publicIpOverlay = MutableStateFlow<String?>(null)
  private val _fetchingPublicIp = MutableStateFlow(false)

  val networkState: StateFlow<NetworkSnapshot> =
    combine(
        networkRepo.observeNetwork(3000L),
        _publicIpOverlay,
        _fetchingPublicIp,
      ) { net, pubIp, loadingIp ->
        net.copy(publicIp = pubIp, isFetchingPublicIp = loadingIp)
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = networkRepo.captureNetworkSnapshot(),
      )

  private val _diagnosticRunning = MutableStateFlow(false)
  val diagnosticRunning: StateFlow<Boolean> = _diagnosticRunning.asStateFlow()

  private val _lastNetworkDiagnostic = MutableStateFlow<NetworkDiagnosticResult?>(null)
  val lastNetworkDiagnostic: StateFlow<NetworkDiagnosticResult?> = _lastNetworkDiagnostic.asStateFlow()

  private val _savedRecords = MutableStateFlow<List<DiagnosticRecord>>(emptyList())
  val savedRecords: StateFlow<List<DiagnosticRecord>> = _savedRecords.asStateFlow()

  private val _installedApps = MutableStateFlow<List<ManagedAppItem>>(emptyList())
  val installedApps: StateFlow<List<ManagedAppItem>> = _installedApps.asStateFlow()

  init {
    refreshRecords()
    refreshGovernanceCapabilities()
    refreshInstalledApps()
  }

  fun refreshInstalledApps() {
    viewModelScope.launch {
      _installedApps.value = governanceRepo.loadManageableApps()
    }
  }

  /**
   * Detiene una aplicación (instantáneo con Root, o abre ficha exacta del sistema sin Root).
   */
  fun requestStopApp(packageName: String) {
    viewModelScope.launch {
      val (stoppedByRoot, settingsIntent) =
        governanceRepo.stopAppAction(packageName, _governanceState.value.hasRootAccess)
      if (stoppedByRoot) {
        _statusBanner.value = "Aplicación detenida inmediatamente por Root."
      } else if (settingsIntent != null) {
        runCatching { getApplication<Application>().startActivity(settingsIntent) }
      }
    }
  }

  /**
   * Lanza el diálogo oficial de Android para desinstalar una aplicación seleccionada.
   */
  fun requestUninstallApp(packageName: String) {
    runCatching {
      val intent = governanceRepo.createUninstallIntent(packageName)
      getApplication<Application>().startActivity(intent)
    }
  }

  fun selectTab(tab: NextToolsTab) {
    if (_selectedTab.value != tab) {
      _selectedTab.value = tab
    }
  }

  fun clearBanner() {
    _statusBanner.value = null
  }

  fun onLocationPermissionResult() {
    _locationPermissionRefresh.value += 1
  }

  fun refreshGovernanceCapabilities() {
    viewModelScope.launch {
      val detected = governanceRepo.detectGovernanceCapabilities()
      _governanceState.update { current ->
        detected.copy(
          isTorchOn = current.isTorchOn,
          isSpeakerCleaning = current.isSpeakerCleaning,
          lastActionReport = current.lastActionReport,
        )
      }
    }
  }

  /**
   * Ejecuta limpieza segura de memoria RAM y temporales adaptada al nivel detectado.
   */
  fun runSafeMemoryOptimization() {
    if (_governanceState.value.isExecutingAction) return
    viewModelScope.launch {
      _governanceState.update { it.copy(isExecutingAction = true) }
      triggerSoftHaptic()
      val report = governanceRepo.runSafeSystemOptimization(_governanceState.value.hasRootAccess)
      _governanceState.update {
        it.copy(isExecutingAction = false, lastActionReport = report)
      }
      _statusBanner.value = report
    }
  }

  /**
   * Aplica un perfil de gobernador de CPU validado (Nivel 3 Root / KernelSU).
   */
  fun applyCpuGovernorProfile(governor: String) {
    if (_governanceState.value.isExecutingAction) return
    viewModelScope.launch {
      _governanceState.update { it.copy(isExecutingAction = true) }
      val (ok, msg) = governanceRepo.applySafeCpuGovernor(governor)
      val refreshedGov = if (ok) governor else _governanceState.value.activeCpuGovernor
      _governanceState.update {
        it.copy(
          isExecutingAction = false,
          activeCpuGovernor = refreshedGov,
          lastActionReport = msg,
        )
      }
      _statusBanner.value = msg
    }
  }

  /**
   * Conmuta físicamente la linterna trasera LED sin pedir permiso de cámara.
   */
  fun toggleFlashlight() {
    val next = !_governanceState.value.isTorchOn
    val ok = governanceRepo.setFlashlightState(next)
    if (ok) {
      triggerSoftHaptic()
      _governanceState.update { it.copy(isTorchOn = next) }
    } else {
      _statusBanner.value = "Este dispositivo no cuenta con flash LED disponible."
    }
  }

  /**
   * Activa o detiene la onda acústica de 165 Hz para expulsar agua/polvo del altavoz.
   */
  fun toggleSpeakerWaterCleaner() {
    if (_governanceState.value.isSpeakerCleaning) {
      speakerCleanJob?.cancel()
      governanceRepo.stopSpeakerWaterEjection()
      _governanceState.update { it.copy(isSpeakerCleaning = false) }
      return
    }

    speakerCleanJob =
      viewModelScope.launch {
        _governanceState.update { it.copy(isSpeakerCleaning = true) }
        _statusBanner.value = "Emitiendo pulsos de 165 Hz: coloca el altavoz mirando hacia abajo."
        try {
          governanceRepo.runSpeakerWaterEjection(durationSeconds = 6)
        } finally {
          _governanceState.update { it.copy(isSpeakerCleaning = false) }
        }
      }
  }

  fun runQuickInternetCheck() {
    if (_diagnosticRunning.value) return
    viewModelScope.launch {
      _diagnosticRunning.value = true
      _lastNetworkDiagnostic.value = networkRepo.runLatencyProbe("cloudflare.com", attempts = 3)
      _diagnosticRunning.value = false
    }
  }

  fun queryPublicIp() {
    if (_fetchingPublicIp.value) return
    viewModelScope.launch {
      _fetchingPublicIp.value = true
      _publicIpOverlay.value = networkRepo.fetchPublicIp()
      _fetchingPublicIp.value = false
    }
  }

  fun runLatencyTest(targetHost: String) {
    if (_diagnosticRunning.value) return
    viewModelScope.launch {
      _diagnosticRunning.value = true
      _lastNetworkDiagnostic.value = networkRepo.runLatencyProbe(targetHost)
      _diagnosticRunning.value = false
    }
  }

  fun runDnsTest(targetHost: String) {
    if (_diagnosticRunning.value) return
    viewModelScope.launch {
      _diagnosticRunning.value = true
      _lastNetworkDiagnostic.value = networkRepo.runDnsLookup(targetHost)
      _diagnosticRunning.value = false
    }
  }

  fun runHttpsTest(targetHost: String) {
    if (_diagnosticRunning.value) return
    viewModelScope.launch {
      _diagnosticRunning.value = true
      _lastNetworkDiagnostic.value = networkRepo.runHttpsAudit(targetHost)
      _diagnosticRunning.value = false
    }
  }

  fun fetchWeatherForCurrentGps() {
    val currentGps = gpsWeatherState.value
    val lat = currentGps.latitude
    val lon = currentGps.longitude
    if (lat == null || lon == null) {
      _statusBanner.value = "Esperando fijación de coordenadas GPS antes de consultar clima."
      return
    }
    if (_fetchingWeather.value) return
    viewModelScope.launch {
      _fetchingWeather.value = true
      try {
        val result = sensorsRepo.fetchHyperlocalWeather(lat, lon)
        _weatherOverlay.value = result
      } catch (e: Exception) {
        _statusBanner.value = "No se pudo consultar el clima por red: ${e.message}"
      } finally {
        _fetchingWeather.value = false
      }
    }
  }

  fun saveFullSystemSnapshotToDb() {
    viewModelScope.launch {
      val hw = hardwareState.value
      val sens = sensorsState.value
      val gps = gpsWeatherState.value
      val net = networkState.value

      val payload = DiagnosticDatabase.buildFullSnapshotJson(hw, sens, gps, net)
      val displayTitle = hw.commercialName.ifBlank { "${hw.deviceManufacturer} ${hw.deviceModel}".trim() }
      val summary =
        String.format(
          Locale.getDefault(),
          "%s | Batería %d%% (%.1f°C) | RAM %d/%d MB | Red: %s",
          displayTitle,
          hw.batteryPercent,
          hw.batteryTempCelsius,
          hw.usedRamMb,
          hw.totalRamMb,
          net.transportType,
        )

      database.insertRecord(
        category = "REVISIÓN",
        title = "Estado general de mi equipo",
        summary = summary,
        payloadJson = payload,
      )
      refreshRecords()
      _statusBanner.value = "Revisión guardada en tu Historial."
    }
  }

  fun saveCurrentWaypointToDb() {
    viewModelScope.launch {
      val sens = sensorsState.value
      val gps = gpsWeatherState.value
      val hw = hardwareState.value
      val net = networkState.value

      val coords =
        if (gps.latitude != null && gps.longitude != null) {
          String.format(Locale.US, "Lat %.5f, Lon %.5f", gps.latitude, gps.longitude)
        } else {
          "Sin fijación GPS"
        }

      val summary =
        String.format(
          Locale.getDefault(),
          "%s | Rumbo %.0f° (%s) | Campo %.1f µT",
          coords,
          sens.azimuthDegrees,
          sens.cardinalDirection,
          sens.magneticFieldMicroTesla,
        )

      val payload = DiagnosticDatabase.buildFullSnapshotJson(hw, sens, gps, net)
      database.insertRecord(
        category = "UBICACIÓN",
        title = "Ubicación y brújula guardada",
        summary = summary,
        payloadJson = payload,
      )
      refreshRecords()
      _statusBanner.value = "Ubicación guardada en tu Historial."
    }
  }

  fun deleteRecord(id: Long) {
    viewModelScope.launch {
      database.deleteRecord(id)
      refreshRecords()
    }
  }

  fun clearAllRecords() {
    viewModelScope.launch {
      database.clearAllRecords()
      refreshRecords()
      _statusBanner.value = "Historial vaciado correctamente."
    }
  }

  fun exportRecordsToStorageUri(uri: Uri, asCsv: Boolean) {
    viewModelScope.launch {
      val currentRecords = database.getAllRecords()
      val content =
        if (asCsv) {
          DiagnosticDatabase.exportRecordsAsCsv(currentRecords)
        } else {
          if (currentRecords.isNotEmpty()) {
            DiagnosticDatabase.exportRecordsAsJson(currentRecords)
          } else {
            DiagnosticDatabase.buildFullSnapshotJson(
              hardwareState.value,
              sensorsState.value,
              gpsWeatherState.value,
              networkState.value,
            )
          }
        }

      val written =
        withContext(Dispatchers.IO) {
          runCatching {
              getApplication<Application>().contentResolver.openOutputStream(uri)?.use { stream ->
                stream.write(content.toByteArray(Charsets.UTF_8))
                stream.flush()
              }
              true
            }
            .getOrDefault(false)
        }

      _statusBanner.value =
        if (written) {
          "Reporte exportado exitosamente al almacenamiento del dispositivo."
        } else {
          "No fue posible escribir el archivo en la ubicación seleccionada."
        }
    }
  }

  private fun triggerSoftHaptic() {
    runCatching {
      val app = getApplication<Application>()
      val vibrator =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
          (app.getSystemService(Application.VIBRATOR_MANAGER_SERVICE) as VibratorManager)
            .defaultVibrator
        } else {
          @Suppress("DEPRECATION")
          app.getSystemService(Application.VIBRATOR_SERVICE) as Vibrator
        }
      vibrator.vibrate(VibrationEffect.createOneShot(25L, VibrationEffect.DEFAULT_AMPLITUDE))
    }
  }

  private fun refreshRecords() {
    viewModelScope.launch { _savedRecords.value = database.getAllRecords() }
  }

  override fun onCleared() {
    // Apagado de seguridad garantizado de linterna y audio al cerrar la aplicación
    if (_governanceState.value.isTorchOn) {
      governanceRepo.setFlashlightState(false)
    }
    governanceRepo.stopSpeakerWaterEjection()
    database.close()
    super.onCleared()
  }
}
