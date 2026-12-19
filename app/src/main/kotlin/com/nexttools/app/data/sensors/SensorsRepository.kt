package com.nexttools.app.data.sensors

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.GnssStatus
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.nexttools.app.core.resilience.LivenessWatchdogPolicy
import com.nexttools.app.domain.model.GpsWeatherSnapshot
import com.nexttools.app.domain.model.SensorsSnapshot
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Repositorio físico de sensores, brújula 3D compensada por inclinación, GPS GNSS y clima hiperlocal.
 *
 * Incluye limitador de frecuencia de emisión (~55 ms) para ahorro de batería y fluidez a 60/120 Hz,
 * reinicio de pico de vibración bajo demanda y desconexión estricta en awaitClose.
 */
class SensorsRepository(private val context: Context) {

  private val sensorManager by lazy { context.getSystemService(Context.SENSOR_SERVICE) as SensorManager }
  private val locationManager by lazy { context.getSystemService(Context.LOCATION_SERVICE) as LocationManager }

  /** Lee una sola vez el catálogo de sensores instalados sin registrar listeners físicos (0 mW). */
  suspend fun loadSensorInventorySummary(): Pair<Int, List<String>> =
    withContext(Dispatchers.IO) {
      val allSensors = runCatching { sensorManager.getSensorList(Sensor.TYPE_ALL) }.getOrDefault(emptyList())
      allSensors.size to formatSensorInventoryNames(allSensors)
    }

  private fun formatSensorInventoryNames(allSensors: List<Sensor>): List<String> =
    allSensors
      .map { s ->
        val clean =
          s.name.replace(Regex("\\b(Non-wakeup|Wakeup)\\b", RegexOption.IGNORE_CASE), "").replace(Regex("\\s+"), " ").trim()
        "$clean (${s.vendor})"
      }
      .distinct()
      .take(96)

  /** Observa los sensores físicos del dispositivo únicamente mientras la vista esté suscrita. */
  fun observeSensors(peakResetCounter: StateFlow<Int>? = null): Flow<SensorsSnapshot> = callbackFlow {
    val allSensors = runCatching { sensorManager.getSensorList(Sensor.TYPE_ALL) }.getOrDefault(emptyList())

    val accelSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    val magSensor = sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
    val pressureSensor = sensorManager.getDefaultSensor(Sensor.TYPE_PRESSURE)
    val lightSensor = sensorManager.getDefaultSensor(Sensor.TYPE_LIGHT)
    val proximitySensor = sensorManager.getDefaultSensor(Sensor.TYPE_PROXIMITY)
    val isVirtualProximity =
      proximitySensor != null && isLikelyVirtualProximitySensor(proximitySensor.name, proximitySensor.vendor)

    val gravity = FloatArray(3)
    val geomagnetic = FloatArray(3)
    val rotationMatrix = FloatArray(9)
    val orientation = FloatArray(3)
    var hasGravity = false
    var hasMagnetic = false

    var smoothedAzimuth = 0f
    var compassAccuracy = SensorManager.SENSOR_STATUS_ACCURACY_HIGH
    var pitchDeg = 0f
    var rollDeg = 0f
    var magMicroTesla = 0f
    var currentVib = 0f
    var peakVib = 0f
    var lastResetToken = peakResetCounter?.value ?: 0
    var lastEmitElapsedMs = 0L
    var pressureHpa: Float? = null
    var baroAltitude: Float? = null
    var lightLux: Float? = null
    var proximityCm: Float? = null

    val receivedTypes = ConcurrentHashMap.newKeySet<Int>()
    var unresponsiveLabels: List<String> = emptyList()
    val summaryNames = formatSensorInventoryNames(allSensors)

    fun emitCurrentState(force: Boolean = false) {
      val now = SystemClock.elapsedRealtime()
      if (!force && now - lastEmitElapsedMs < MIN_EMIT_INTERVAL_MS) return
      lastEmitElapsedMs = now

      val currentResetToken = peakResetCounter?.value ?: lastResetToken
      if (currentResetToken != lastResetToken) {
        lastResetToken = currentResetToken
        peakVib = 0f
      }

      trySend(
        SensorsSnapshot(
          hasCompass = accelSensor != null && magSensor != null,
          hasAccelerometer = accelSensor != null,
          hasMagnetometer = magSensor != null,
          hasLightSensor = lightSensor != null,
          hasPressureSensor = pressureSensor != null,
          hasProximitySensor = proximitySensor != null,
          isVirtualProximitySensor = isVirtualProximity,
          unresponsiveSensors = unresponsiveLabels,
          azimuthDegrees = smoothedAzimuth,
          cardinalDirection = azimuthToCardinal(smoothedAzimuth),
          compassAccuracyLevel = compassAccuracy,
          pitchDegrees = pitchDeg,
          rollDegrees = rollDeg,
          isSurfaceLevel = abs(pitchDeg) < 1.5f && abs(rollDeg) < 1.5f,
          magneticFieldMicroTesla = magMicroTesla,
          netVibrationMs2 = currentVib,
          peakVibrationMs2 = peakVib,
          pressureHpa = pressureHpa,
          estimatedBarometricAltitudeM = baroAltitude,
          lightLux = lightLux,
          proximityCm = proximityCm,
          detectedSensorsCount = allSensors.size,
          sensorNamesSummary = summaryNames,
        )
      )
    }

    // Emisión inicial inmediata con el inventario y presencia real de chips
    emitCurrentState(force = true)

    val listener =
      object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
          receivedTypes.add(event.sensor.type)
          val currentResetToken = peakResetCounter?.value ?: lastResetToken
          if (currentResetToken != lastResetToken) {
            lastResetToken = currentResetToken
            peakVib = 0f
          }

          when (event.sensor.type) {
            Sensor.TYPE_ACCELEROMETER -> {
              // Inicialización directa en primera muestra; filtro paso bajo en muestras posteriores
              val a = if (hasGravity) 0.85f else 0f
              gravity[0] = a * gravity[0] + (1f - a) * event.values[0]
              gravity[1] = a * gravity[1] + (1f - a) * event.values[1]
              gravity[2] = a * gravity[2] + (1f - a) * event.values[2]
              hasGravity = true

              val gx = event.values[0]
              val gy = event.values[1]
              val gz = event.values[2]
              pitchDeg =
                Math.toDegrees(atan2(gy.toDouble(), sqrt((gx * gx + gz * gz).toDouble()))).toFloat()
              rollDeg =
                Math.toDegrees(atan2(gx.toDouble(), sqrt((gy * gy + gz * gz).toDouble()))).toFloat()

              val netForce = abs(sqrt(gx * gx + gy * gy + gz * gz) - SensorManager.GRAVITY_EARTH)
              currentVib = netForce
              if (netForce > peakVib) peakVib = netForce
            }

            Sensor.TYPE_MAGNETIC_FIELD -> {
              compassAccuracy = event.accuracy
              val a = if (hasMagnetic) 0.85f else 0f
              geomagnetic[0] = a * geomagnetic[0] + (1f - a) * event.values[0]
              geomagnetic[1] = a * geomagnetic[1] + (1f - a) * event.values[1]
              geomagnetic[2] = a * geomagnetic[2] + (1f - a) * event.values[2]
              hasMagnetic = true

              val mx = event.values[0]
              val my = event.values[1]
              val mz = event.values[2]
              magMicroTesla = sqrt(mx * mx + my * my + mz * mz)
            }

            Sensor.TYPE_PRESSURE -> {
              val p = event.values.firstOrNull()
              if (p != null && p > 0f) {
                pressureHpa = p
                baroAltitude = SensorManager.getAltitude(SensorManager.PRESSURE_STANDARD_ATMOSPHERE, p)
              }
            }

            Sensor.TYPE_LIGHT -> lightLux = event.values.firstOrNull()
            Sensor.TYPE_PROXIMITY -> proximityCm = event.values.firstOrNull()
          }

          if (hasGravity && hasMagnetic) {
            if (SensorManager.getRotationMatrix(rotationMatrix, null, gravity, geomagnetic)) {
              SensorManager.getOrientation(rotationMatrix, orientation)
              val rawDeg = normalizeDegrees(Math.toDegrees(orientation[0].toDouble()).toFloat())
              smoothedAzimuth = smoothAngleDegrees(smoothedAzimuth, rawDeg)
            }
          }

          emitCurrentState()
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
          if (sensor?.type == Sensor.TYPE_MAGNETIC_FIELD) {
            compassAccuracy = accuracy
            emitCurrentState(force = true)
          }
        }
      }

    // Hilo dedicado en baja prioridad para sacar toda la trigonometría de sensores del hilo UI
    val sensorThread =
      HandlerThread("NextToolsSensors", Process.THREAD_PRIORITY_BACKGROUND).apply { start() }
    val sensorHandler = Handler(sensorThread.looper)

    val monitoredSensors = listOfNotNull(accelSensor, magSensor, pressureSensor, lightSensor, proximitySensor)
    monitoredSensors.forEach { sensor ->
      if (sensor.reportingMode != Sensor.REPORTING_MODE_ONE_SHOT) {
        sensorManager.registerListener(listener, sensor, resolveSensorSamplingDelay(sensor.type), sensorHandler)
      }
    }

    // Reloj guardián de 4 s: detecta chips presentes pero mudos/dañados y los desregistra para no malgastar batería
    val silenceWatchdog =
      launch {
        delay(LivenessWatchdogPolicy.SENSOR_SILENCE_TIMEOUT_MS)
        val stuck = mutableListOf<String>()
        listOf(
          accelSensor to "Acelerómetro",
          magSensor to "Brújula / Magnetómetro",
          pressureSensor to "Barómetro",
        ).forEach { (sensor, label) ->
          if (sensor != null && !receivedTypes.contains(sensor.type)) {
            stuck.add(label)
            runCatching { sensorManager.unregisterListener(listener, sensor) }
          }
        }
        if (stuck.isNotEmpty()) {
          unresponsiveLabels = stuck
          emitCurrentState(force = true)
        }
      }

    awaitClose {
      silenceWatchdog.cancel()
      sensorManager.unregisterListener(listener)
      sensorThread.quitSafely()
    }
  }.flowOn(Dispatchers.IO)

  private fun hasFineLocationPermission(): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

  /** Verifica si el usuario otorgó permiso de ubicación precisa o aproximada. */
  fun hasLocationPermission(): Boolean =
    hasFineLocationPermission() ||
      ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

  /**
   * Observa coordenadas GPS reales y satélites GNSS cuando el permiso ha sido concedido.
   * Si solo se otorgó ubicación aproximada (COARSE), usa únicamente NETWORK_PROVIDER sin fallar.
   */
  @SuppressLint("MissingPermission")
  fun observeGps(): Flow<GpsWeatherSnapshot> = callbackFlow {
    val hasGpsHw = runCatching { context.packageManager.hasSystemFeature(PackageManager.FEATURE_LOCATION_GPS) }.getOrDefault(true)
    val finePermitted = hasFineLocationPermission()
    val permitted = finePermitted || hasLocationPermission()
    val gpsEnabled =
      runCatching {
        (finePermitted && locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) ||
          locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
      }.getOrDefault(false)

    if (!permitted) {
      trySend(GpsWeatherSnapshot(hasLocationPermission = false, hasGpsHardware = hasGpsHw, isGpsProviderEnabled = gpsEnabled))
      close()
      return@callbackFlow
    }
    if (!gpsEnabled) {
      trySend(
        GpsWeatherSnapshot(
          hasLocationPermission = true, hasGpsHardware = hasGpsHw, isGpsProviderEnabled = false,
          statusMessage = "La ubicación del teléfono está apagada. Actívala en Ajustes para obtener coordenadas.",
        )
      )
      close()
      return@callbackFlow
    }

    var visibleSats = 0
    var fixedSats = 0
    var takingLong = false
    var timedOut = false
    var statusMsg: String? = null
    var latestLocation: Location? =
      runCatching {
        (if (finePermitted) locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER) else null)
          ?: locationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
      }.getOrNull()

    fun emitGpsState() {
      val loc = latestLocation
      trySend(
        GpsWeatherSnapshot(
          hasLocationPermission = true, hasGpsHardware = hasGpsHw, isGpsProviderEnabled = gpsEnabled,
          isTakingLong = takingLong && loc == null, isSearchTimedOut = timedOut && loc == null,
          statusMessage = if (loc != null) null else statusMsg,
          latitude = loc?.latitude, longitude = loc?.longitude, altitudeMeters = loc?.altitude,
          speedKmh = (loc?.speed ?: 0f) * 3.6f, accuracyMeters = loc?.accuracy,
          visibleSatellites = visibleSats, fixedSatellites = fixedSats,
          lastUpdateTimestamp = loc?.time ?: System.currentTimeMillis(),
        )
      )
    }

    emitGpsState()

    val gnssCallback =
      object : GnssStatus.Callback() {
        override fun onSatelliteStatusChanged(status: GnssStatus) {
          visibleSats = status.satelliteCount
          var used = 0
          for (i in 0 until status.satelliteCount) { if (status.usedInFix(i)) used++ }
          fixedSats = used
          emitGpsState()
        }
      }

    val locationListener =
      object : LocationListener {
        override fun onLocationChanged(location: Location) {
          latestLocation = location
          takingLong = false
          timedOut = false
          statusMsg = null
          emitGpsState()
        }
      }

    var gnssRegistered = false
    try {
      if (finePermitted && locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
        locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 2000L, 1f, locationListener, Looper.getMainLooper())
      }
      if (locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
        locationManager.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 3000L, 2f, locationListener, Looper.getMainLooper())
      }
      if (finePermitted) {
        locationManager.registerGnssStatusCallback(gnssCallback, Handler(Looper.getMainLooper()))
        gnssRegistered = true
      }
    } catch (_: SecurityException) {
      trySend(GpsWeatherSnapshot(hasLocationPermission = false, hasGpsHardware = hasGpsHw, isGpsProviderEnabled = gpsEnabled))
    }

    // Reloj guardián GPS: a los 12 s avisa interiores; a los 30 s sin fix apaga la radio para cuidar tu batería
    val gpsWatchdog =
      launch {
        delay(LivenessWatchdogPolicy.GPS_SLOW_HINT_MS)
        if (latestLocation == null) {
          takingLong = true
          statusMsg = "Tardando en captar señal. Acércate a una ventana o sal al exterior para recibir satélites."
          emitGpsState()
        }
        delay(LivenessWatchdogPolicy.GPS_STALL_TIMEOUT_MS - LivenessWatchdogPolicy.GPS_SLOW_HINT_MS)
        if (latestLocation == null) {
          timedOut = true
          takingLong = false
          statusMsg = "No se logró señal GPS tras 30 s. Apagamos la búsqueda para cuidar tu batería; toca Reintentar."
          emitGpsState()
          close()
        }
      }

    awaitClose {
      gpsWatchdog.cancel()
      runCatching { locationManager.removeUpdates(locationListener) }
      if (gnssRegistered) runCatching { locationManager.unregisterGnssStatusCallback(gnssCallback) }
    }
  }.flowOn(Dispatchers.IO)

  /** Consulta condiciones meteorológicas reales mediante HTTPS a Open-Meteo usando coordenadas GPS. */
  suspend fun fetchHyperlocalWeather(
    latitude: Double,
    longitude: Double,
  ): Triple<String, Double?, Double?> = HyperlocalWeatherClient.fetch(latitude, longitude)

  companion object {
    private const val MIN_EMIT_INTERVAL_MS = 55L

    /**
     * Diferencia la frecuencia de muestreo por tipo de sensor para ahorrar batería:
     * acelerómetro y magnetómetro (brújula/nivel) usan `SENSOR_DELAY_UI`;
     * sensores ambientales lentos (luz, barómetro, proximidad) usan `SENSOR_DELAY_NORMAL`.
     */
    fun resolveSensorSamplingDelay(sensorType: Int): Int =
      when (sensorType) {
        Sensor.TYPE_ACCELEROMETER,
        Sensor.TYPE_MAGNETIC_FIELD,
        -> SensorManager.SENSOR_DELAY_UI
        else -> SensorManager.SENSOR_DELAY_NORMAL
      }

    /** Normaliza cualquier ángulo en grados al rango [0, 360). */
    fun normalizeDegrees(degrees: Float): Float {
      var normalized = degrees % 360f
      if (normalized < 0f) normalized += 360f
      return normalized
    }

    /** Suaviza la transición circular entre 359° y 0° para evitar saltos bruscos de aguja. */
    fun smoothAngleDegrees(current: Float, target: Float, factor: Float = 0.2f): Float {
      var delta = target - current
      if (delta > 180f) delta -= 360f
      if (delta < -180f) delta += 360f
      return normalizeDegrees(current + factor * delta)
    }

    /** Convierte grados acimutales en punto cardinal en español. */
    fun azimuthToCardinal(degrees: Float): String {
      val directions = listOf("N", "NE", "E", "SE", "S", "SO", "O", "NO")
      val index = (((normalizeDegrees(degrees) + 22.5f) / 45f).toInt()) % 8
      return directions[index]
    }

    /** Detecta si el sensor de proximidad es virtual/ultrasónico (ej. Elliptic Labs en Xiaomi/Poco). */
    fun isLikelyVirtualProximitySensor(name: String?, vendor: String?): Boolean {
      val combined = "${name.orEmpty()} ${vendor.orEmpty()}".lowercase()
      return listOf("elliptic", "virtual", "ultrasound", "ultrasonic", "earpiece", "touch_prox").any { it in combined }
    }
  }
}
