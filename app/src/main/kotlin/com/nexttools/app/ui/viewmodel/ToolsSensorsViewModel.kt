package com.nexttools.app.ui.viewmodel

import android.app.Application
import android.media.AudioAttributes
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nexttools.app.NextToolsApplication
import com.nexttools.app.core.di.AppContainer
import com.nexttools.app.core.execution.TaskLane
import com.nexttools.app.data.storage.DiagnosticDatabase
import com.nexttools.app.domain.model.FlashlightMode
import com.nexttools.app.domain.model.GpsWeatherSnapshot
import com.nexttools.app.domain.model.SensorsSnapshot
import com.nexttools.app.domain.model.SoundMeterSnapshot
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
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * ViewModel dedicado a la pestaña Herramientas:
 * Sensores físicos, Detector de Metales, Sonómetro en RAM, Linterna SOS, Altavoz 165 Hz y GPS/Clima.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ToolsSensorsViewModel(application: Application) : AndroidViewModel(application) {

  private val container: AppContainer =
    (application as? NextToolsApplication)?.container ?: AppContainer(application)

  private val isToolsTabActive = MutableStateFlow(false)
  private val isCheckModalActive = MutableStateFlow(false)
  private val locationPermissionRefresh = MutableStateFlow(0)
  private val vibrationPeakResetCounter = MutableStateFlow(0)

  private val _magneticBaselineMicroTesla = MutableStateFlow<Float?>(null)
  val magneticBaselineMicroTesla: StateFlow<Float?> = _magneticBaselineMicroTesla.asStateFlow()

  private val _flashlightMode = MutableStateFlow(FlashlightMode.APAGADA)
  val flashlightMode: StateFlow<FlashlightMode> = _flashlightMode.asStateFlow()

  private val _isSpeakerCleaning = MutableStateFlow(false)
  val isSpeakerCleaning: StateFlow<Boolean> = _isSpeakerCleaning.asStateFlow()

  private val _isStereoTesting = MutableStateFlow(false)
  val isStereoTesting: StateFlow<Boolean> = _isStereoTesting.asStateFlow()

  private val _soundDbHistory = MutableStateFlow<List<Float>>(emptyList())
  val soundDbHistory: StateFlow<List<Float>> = _soundDbHistory.asStateFlow()

  private val _soundMeterState =
    MutableStateFlow(SoundMeterSnapshot(hasAudioPermission = container.audioMeterRepository.hasAudioPermission()))
  val soundMeterState: StateFlow<SoundMeterSnapshot> = _soundMeterState.asStateFlow()

  private val _weatherOverlay = MutableStateFlow<Triple<String?, Double?, Double?>>(Triple(null, null, null))
  private val _fetchingWeather = MutableStateFlow(false)

  private var lastSensorsSnapshot = SensorsSnapshot()
  private var lastGpsSnapshot =
    GpsWeatherSnapshot(hasLocationPermission = container.sensorsRepository.hasLocationPermission())

  private var speakerCleanJob: Job? = null
  private var stereoTestJob: Job? = null
  private var flashlightJob: Job? = null
  private var soundMeterJob: Job? = null

  val sensorsState: StateFlow<SensorsSnapshot> =
    combine(isToolsTabActive, isCheckModalActive) { tab, modal -> tab || modal }
      .flatMapLatest { active ->
        if (active) container.sensorsRepository.observeSensors(peakResetCounter = vibrationPeakResetCounter)
        else flowOf(lastSensorsSnapshot)
      }
      .onEach { lastSensorsSnapshot = it }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(3000L), lastSensorsSnapshot)

  val gpsWeatherState: StateFlow<GpsWeatherSnapshot> =
    combine(isToolsTabActive, locationPermissionRefresh) { active, _ -> active }
      .flatMapLatest { active ->
        if (active) container.sensorsRepository.observeGps()
        else flowOf(lastGpsSnapshot.copy(hasLocationPermission = container.sensorsRepository.hasLocationPermission()))
      }
      .onEach { lastGpsSnapshot = it }
      .combine(_weatherOverlay) { gps, w ->
        gps.copy(weatherSummary = w.first, weatherTempCelsius = w.second, weatherWindKmh = w.third)
      }
      .combine(_fetchingWeather) { gps, loading -> gps.copy(isFetchingWeather = loading) }
      .stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(3000L),
        lastGpsSnapshot,
      )

  fun setActiveContext(toolsTabOpen: Boolean, checkModalOpen: Boolean) {
    isToolsTabActive.value = toolsTabOpen
    isCheckModalActive.value = checkModalOpen
    if (!toolsTabOpen && !checkModalOpen) stopSoundMeter()
  }

  fun onLocationPermissionResult() {
    locationPermissionRefresh.value += 1
  }

  fun onAudioPermissionResult(granted: Boolean, onNotify: (String) -> Unit) {
    _soundMeterState.update { it.copy(hasAudioPermission = granted) }
    if (granted) startSoundMeter()
    else onNotify("Permiso de micrófono denegado. El sonómetro requiere acceso temporal en RAM.")
  }

  fun toggleSoundMeter() {
    if (_soundMeterState.value.isRunning) {
      stopSoundMeter()
      return
    }
    if (!container.audioMeterRepository.hasAudioPermission()) {
      _soundMeterState.update { it.copy(hasAudioPermission = false) }
      return
    }
    startSoundMeter()
  }

  private fun startSoundMeter() {
    soundMeterJob?.cancel()
    _soundDbHistory.value = emptyList()
    soundMeterJob =
      viewModelScope.launch {
        container.audioMeterRepository.observeSoundLevel().collect { reading ->
          _soundMeterState.value = reading
          if (reading.isRunning && reading.currentDb > 0f) {
            _soundDbHistory.update { list -> (list + reading.currentDb).takeLast(24) }
          }
        }
      }
  }

  fun stopSoundMeter() {
    soundMeterJob?.cancel()
    soundMeterJob = null
    _soundMeterState.update {
      it.copy(
        hasAudioPermission = container.audioMeterRepository.hasAudioPermission(),
        isRunning = false,
        environmentLabel = "En pausa",
      )
    }
  }

  fun calibrateMetalDetector(onHaptic: () -> Unit, onNotify: (String) -> Unit) {
    val currentUt = sensorsState.value.magneticFieldMicroTesla
    _magneticBaselineMicroTesla.value = currentUt
    onHaptic()
    onNotify(String.format(Locale.getDefault(), "Detector calibrado a cero (base %.1f µT).", currentUt))
  }

  fun resetMetalDetectorCalibration(onNotify: (String) -> Unit) {
    _magneticBaselineMicroTesla.value = null
    onNotify("Calibración del detector de metales restablecida.")
  }

  fun resetVibrationPeak(onHaptic: () -> Unit, onNotify: (String) -> Unit) {
    vibrationPeakResetCounter.value += 1
    onHaptic()
    onNotify("Pico máximo del acelerómetro reiniciado.")
  }

  fun setFlashlightMode(targetMode: FlashlightMode, onHaptic: () -> Unit, onNotify: (String) -> Unit) {
    val effective = if (_flashlightMode.value == targetMode) FlashlightMode.APAGADA else targetMode
    flashlightJob?.cancel()
    flashlightJob = null

    if (effective == FlashlightMode.APAGADA) {
      container.governanceRepository.setFlashlightState(false)
      _flashlightMode.value = FlashlightMode.APAGADA
      return
    }
    if (effective == FlashlightMode.FIJA) {
      if (container.governanceRepository.setFlashlightState(true)) {
        onHaptic()
        _flashlightMode.value = FlashlightMode.FIJA
      } else {
        onNotify("Este dispositivo no cuenta con flash LED disponible.")
      }
      return
    }
    if (!container.governanceRepository.setFlashlightState(false)) {
      onNotify("Este dispositivo no cuenta con flash LED disponible.")
      return
    }
    onHaptic()
    _flashlightMode.value = effective
    var launchedJob: Job? = null
    launchedJob =
      viewModelScope.launch {
        try {
          container.governanceRepository.runFlashlightPattern(effective)
        } finally {
          if (flashlightJob === launchedJob) {
            flashlightJob = null
            _flashlightMode.value = FlashlightMode.APAGADA
          }
        }
      }
    flashlightJob = launchedJob
  }

  fun toggleSpeakerWaterCleaner(onNotify: (String) -> Unit) {
    if (_isSpeakerCleaning.value) {
      speakerCleanJob?.cancel()
      speakerCleanJob = null
      container.governanceRepository.stopSpeakerWaterEjection()
      _isSpeakerCleaning.value = false
      return
    }
    stereoTestJob?.cancel()
    stereoTestJob = null
    container.governanceRepository.stopSpeakerWaterEjection()
    _isStereoTesting.value = false
    var launchedJob: Job? = null
    launchedJob =
      viewModelScope.launch {
        _isSpeakerCleaning.value = true
        onNotify("Emitiendo pulsos de 165 Hz: coloca el altavoz mirando hacia abajo.")
        try {
          container.governanceRepository.runSpeakerWaterEjection(durationSeconds = 6)
        } finally {
          if (speakerCleanJob === launchedJob) {
            speakerCleanJob = null
            _isSpeakerCleaning.value = false
          }
        }
      }
    speakerCleanJob = launchedJob
  }

  fun runStereoSpeakerTest(onNotify: (String) -> Unit, onCompleted: () -> Unit = {}) {
    if (_isStereoTesting.value) {
      stereoTestJob?.cancel()
      stereoTestJob = null
      container.governanceRepository.stopSpeakerWaterEjection()
      _isStereoTesting.value = false
      return
    }
    speakerCleanJob?.cancel()
    speakerCleanJob = null
    container.governanceRepository.stopSpeakerWaterEjection()
    _isSpeakerCleaning.value = false
    var launchedJob: Job? = null
    launchedJob =
      viewModelScope.launch {
        _isStereoTesting.value = true
        onNotify("Probando audio estéreo: canal Izquierdo → canal Derecho.")
        try {
          val msg = container.governanceRepository.runStereoSpeakerTest()
          onCompleted()
          onNotify(msg)
        } finally {
          if (stereoTestJob === launchedJob) {
            stereoTestJob = null
            _isStereoTesting.value = false
          }
        }
      }
    stereoTestJob = launchedJob
  }

  fun runVibrationHardwareTest(onNotify: (String) -> Unit, onVerified: (Boolean) -> Unit = {}) {
    runCatching {
      val app = getApplication<Application>()
      val vibrator =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
          (app.getSystemService(Application.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
          @Suppress("DEPRECATION")
          app.getSystemService(Application.VIBRATOR_SERVICE) as? Vibrator
        }

      if (vibrator == null || !vibrator.hasVibrator()) {
        onVerified(false)
        onNotify("Este dispositivo no reporta motor físico de vibración.")
        return
      }

      val timings = longArrayOf(0L, 180L, 90L, 180L, 90L, 260L)
      val effect =
        if (vibrator.hasAmplitudeControl()) {
          VibrationEffect.createWaveform(timings, intArrayOf(0, 255, 0, 255, 0, 255), -1)
        } else {
          VibrationEffect.createWaveform(timings, -1)
        }

      // USAGE_ALARM evita que Android 13-17 / HyperOS bloquee la prueba cuando la vibración táctil está silenciada
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val attrs = VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM)
        vibrator.vibrate(effect, attrs)
      } else {
        @Suppress("DEPRECATION")
        val audioAttrs =
          AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        @Suppress("DEPRECATION")
        vibrator.vibrate(effect, audioAttrs)
      }
      onVerified(true)
      onNotify("Prueba de motor háptico enviada a máxima potencia (3 pulsos).")
    }.onFailure {
      onVerified(false)
      onNotify("No fue posible activar el motor de vibración.")
    }
  }

  fun fetchWeatherForCurrentGps(offlineMode: Boolean, onNotify: (String) -> Unit) {
    if (offlineMode) {
      onNotify("Modo 100 % Offline activo: bloqueada cualquier salida a red.")
      return
    }
    val lat = gpsWeatherState.value.latitude
    val lon = gpsWeatherState.value.longitude
    if (lat == null || lon == null) {
      onNotify("Esperando fijación de coordenadas GPS antes de consultar clima.")
      return
    }
    if (_fetchingWeather.value) return
    container.taskOrchestrator.launchTracked(
      scope = viewModelScope,
      lane = TaskLane.NETWORK,
      timeoutMs = 10_000L,
      maxRetries = 1,
      onTimeoutOrError = { err ->
        _fetchingWeather.value = false
        val reason =
          com.nexttools.app.core.notification.SystemNotificationHelper.translateThrowableToSpanish(err)
        onNotify("No se pudo consultar el clima: $reason.")
      },
    ) {
      _fetchingWeather.value = true
      try {
        _weatherOverlay.value = container.sensorsRepository.fetchHyperlocalWeather(lat, lon)
      } finally {
        _fetchingWeather.value = false
      }
    }
  }

  fun saveCurrentWaypointToDb(onSaved: () -> Unit, onNotify: (String) -> Unit) {
    viewModelScope.launch {
      val sens = sensorsState.value
      val gps = gpsWeatherState.value
      val hw = withContext(Dispatchers.IO) { container.hardwareRepository.captureSnapshot() }
      val net = withContext(Dispatchers.IO) { container.networkRepository.captureNetworkSnapshot() }
      val coords =
        if (gps.latitude != null && gps.longitude != null) {
          String.format(Locale.US, "Lat %.5f, Lon %.5f", gps.latitude, gps.longitude)
        } else "Sin fijación GPS"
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
      container.diagnosticDatabase.insertRecord("UBICACIÓN", "Ubicación y brújula guardada", summary, payload)
      onSaved()
      onNotify("Ubicación guardada en tu Historial.")
    }
  }

  fun onAppBackgrounded() {
    stopSoundMeter()
    speakerCleanJob?.cancel()
    speakerCleanJob = null
    stereoTestJob?.cancel()
    stereoTestJob = null
    container.governanceRepository.stopSpeakerWaterEjection()
    _isSpeakerCleaning.value = false
    _isStereoTesting.value = false

    if (_flashlightMode.value == FlashlightMode.SOS || _flashlightMode.value == FlashlightMode.ESTROBO) {
      flashlightJob?.cancel()
      flashlightJob = null
      container.governanceRepository.setFlashlightState(false)
      _flashlightMode.value = FlashlightMode.APAGADA
    }
  }

  override fun onCleared() {
    onAppBackgrounded()
    if (_flashlightMode.value != FlashlightMode.APAGADA) {
      container.governanceRepository.setFlashlightState(false)
      _flashlightMode.value = FlashlightMode.APAGADA
    }
    super.onCleared()
  }
}
