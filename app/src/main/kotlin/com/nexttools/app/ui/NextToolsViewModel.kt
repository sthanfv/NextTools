package com.nexttools.app.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nexttools.app.data.hardware.HardwareRepository
import com.nexttools.app.data.network.NetworkRepository
import com.nexttools.app.data.sensors.SensorsRepository
import com.nexttools.app.data.storage.DiagnosticDatabase
import com.nexttools.app.domain.model.DiagnosticRecord
import com.nexttools.app.domain.model.GpsWeatherSnapshot
import com.nexttools.app.domain.model.HardwareSnapshot
import com.nexttools.app.domain.model.NetworkDiagnosticResult
import com.nexttools.app.domain.model.NetworkSnapshot
import com.nexttools.app.domain.model.SensorsSnapshot
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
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
 * Coordinador reactivo de estado para todos los módulos de NextTools.
 * Garantiza que sensores y GPS solo se activen cuando el usuario visita la pestaña de Sensores.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class NextToolsViewModel(application: Application) : AndroidViewModel(application) {

  private val hardwareRepo = HardwareRepository(application)
  private val sensorsRepo = SensorsRepository(application)
  private val networkRepo = NetworkRepository(application)
  private val database = DiagnosticDatabase(application)

  private val _selectedTab = MutableStateFlow(NextToolsTab.HARDWARE)
  val selectedTab: StateFlow<NextToolsTab> = _selectedTab.asStateFlow()

  private val _locationPermissionRefresh = MutableStateFlow(0)

  private val _statusBanner = MutableStateFlow<String?>(null)
  val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

  // Flujo de Hardware activo mientras haya suscriptores en primer plano
  val hardwareState: StateFlow<HardwareSnapshot> =
    hardwareRepo
      .observeHardware(1500L)
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = hardwareRepo.captureSnapshot(),
      )

  // Flujo de Sensores: se apaga automáticamente al salir de la pestaña SENSORES para ahorrar batería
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

  // Estado meteorológico enriquecido sobre la ubicación GPS
  private val _weatherOverlay = MutableStateFlow<Triple<String?, Double?, Double?>>(Triple(null, null, null))
  private val _fetchingWeather = MutableStateFlow(false)

  val gpsWeatherState: StateFlow<GpsWeatherSnapshot> =
    combine(
        _selectedTab,
        _locationPermissionRefresh,
      ) { tab, _ -> tab }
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

  // Flujo de Red con superposición de IP pública consultada bajo demanda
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

  init {
    refreshRecords()
  }

  fun selectTab(tab: NextToolsTab) {
    _selectedTab.value = tab
  }

  fun clearBanner() {
    _statusBanner.value = null
  }

  fun onLocationPermissionResult() {
    _locationPermissionRefresh.value += 1
  }

  fun queryPublicIp() {
    if (_fetchingPublicIp.value) return
    viewModelScope.launch {
      _fetchingPublicIp.value = true
      _publicIpOverlay.value = networkRepo.fetchPublicIp()
      _fetchingPublicIp.value = false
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

  /**
   * Guarda una auditoría integral del dispositivo en la base de datos SQLite local.
   */
  fun saveFullSystemSnapshotToDb() {
    viewModelScope.launch {
      val hw = hardwareState.value
      val sens = sensorsState.value
      val gps = gpsWeatherState.value
      val net = networkState.value

      val payload = DiagnosticDatabase.buildFullSnapshotJson(hw, sens, gps, net)
      val summary =
        String.format(
          Locale.getDefault(),
          "%s %s | Batería %d%% (%.1f°C) | RAM %d/%d MB | Red: %s (%s)",
          hw.deviceManufacturer,
          hw.deviceModel,
          hw.batteryPercent,
          hw.batteryTempCelsius,
          hw.usedRamMb,
          hw.totalRamMb,
          net.transportType,
          net.localIpv4,
        )

      database.insertRecord(
        category = "REVISIÓN",
        title = "Estado general de mi teléfono",
        summary = summary,
        payloadJson = payload,
      )
      refreshRecords()
      _statusBanner.value = "Revisión guardada en tu Historial."
    }
  }

  /**
   * Guarda la posición GPS y lectura barométrica/magnética actual como Punto de Campo (Waypoint).
   */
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

  /**
   * Escribe un archivo real (.json o .csv) en el almacenamiento seleccionado por el usuario mediante SAF.
   */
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

  private fun refreshRecords() {
    viewModelScope.launch { _savedRecords.value = database.getAllRecords() }
  }

  override fun onCleared() {
    database.close()
    super.onCleared()
  }
}
