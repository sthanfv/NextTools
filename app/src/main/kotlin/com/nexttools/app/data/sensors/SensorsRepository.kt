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
import com.nexttools.app.core.notification.SystemNotificationHelper
import com.nexttools.app.domain.model.GpsWeatherSnapshot
import com.nexttools.app.domain.model.SensorsSnapshot
import java.net.URL
import java.util.Locale
import javax.net.ssl.HttpsURLConnection
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Repositorio físico de sensores, brújula 3D compensada por inclinación, GPS GNSS y clima hiperlocal.
 *
 * Incluye limitador de frecuencia de emisión (~55 ms) para ahorro de batería y fluidez a 60/120 Hz,
 * reinicio de pico de vibración bajo demanda y desconexión estricta en awaitClose.
 */
class SensorsRepository(private val context: Context) {

  private val sensorManager by lazy {
    context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
  }

  private val locationManager by lazy {
    context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
  }

  /**
   * Observa los sensores físicos del dispositivo únicamente mientras la vista esté suscrita.
   */
  fun observeSensors(peakResetCounter: StateFlow<Int>? = null): Flow<SensorsSnapshot> = callbackFlow {
    val allSensors =
      try {
        sensorManager.getSensorList(Sensor.TYPE_ALL)
      } catch (_: Exception) {
        emptyList()
      }

    val accelSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    val magSensor = sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
    val pressureSensor = sensorManager.getDefaultSensor(Sensor.TYPE_PRESSURE)
    val lightSensor = sensorManager.getDefaultSensor(Sensor.TYPE_LIGHT)
    val proximitySensor = sensorManager.getDefaultSensor(Sensor.TYPE_PROXIMITY)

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

    val summaryNames =
      allSensors
        .map { s ->
          val clean = s.name.replace(Regex("\\b(Non-wakeup|Wakeup)\\b", RegexOption.IGNORE_CASE), "").replace(Regex("\\s+"), " ").trim()
          "$clean (${s.vendor})"
        }
        .distinct()
        .take(16)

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

    // Emisión inicial inmediata con el inventario de sensores disponibles
    emitCurrentState(force = true)

    val listener =
      object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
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

            Sensor.TYPE_LIGHT -> {
              lightLux = event.values.firstOrNull()
            }

            Sensor.TYPE_PROXIMITY -> {
              proximityCm = event.values.firstOrNull()
            }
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

    listOfNotNull(accelSensor, magSensor, pressureSensor, lightSensor, proximitySensor).forEach {
      sensor ->
      if (sensor.reportingMode != Sensor.REPORTING_MODE_ONE_SHOT) {
        sensorManager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI, sensorHandler)
      }
    }

    awaitClose {
      sensorManager.unregisterListener(listener)
      sensorThread.quitSafely()
    }
  }.flowOn(Dispatchers.IO)

  private fun hasFineLocationPermission(): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
      PackageManager.PERMISSION_GRANTED

  /**
   * Verifica si el usuario otorgó permiso de ubicación precisa o aproximada.
   */
  fun hasLocationPermission(): Boolean =
    hasFineLocationPermission() ||
      ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
      PackageManager.PERMISSION_GRANTED

  /**
   * Observa coordenadas GPS reales y satélites GNSS cuando el permiso ha sido concedido.
   * Si solo se otorgó ubicación aproximada (COARSE), usa únicamente NETWORK_PROVIDER sin fallar.
   */
  @SuppressLint("MissingPermission")
  fun observeGps(): Flow<GpsWeatherSnapshot> = callbackFlow {
    val finePermitted = hasFineLocationPermission()
    val permitted = finePermitted || hasLocationPermission()
    val gpsEnabled =
      runCatching {
          (finePermitted && locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) ||
            locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
        }
        .getOrDefault(false)

    if (!permitted) {
      trySend(GpsWeatherSnapshot(hasLocationPermission = false, isGpsProviderEnabled = gpsEnabled))
      close()
      return@callbackFlow
    }

    var visibleSats = 0
    var fixedSats = 0
    var latestLocation: Location? =
      runCatching {
          (if (finePermitted) locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER) else null)
            ?: locationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
        }
        .getOrNull()

    fun emitGpsState() {
      val loc = latestLocation
      trySend(
        GpsWeatherSnapshot(
          hasLocationPermission = true,
          isGpsProviderEnabled = gpsEnabled,
          latitude = loc?.latitude,
          longitude = loc?.longitude,
          altitudeMeters = loc?.altitude,
          speedKmh = (loc?.speed ?: 0f) * 3.6f,
          accuracyMeters = loc?.accuracy,
          visibleSatellites = visibleSats,
          fixedSatellites = fixedSats,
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
          for (i in 0 until status.satelliteCount) {
            if (status.usedInFix(i)) used++
          }
          fixedSats = used
          emitGpsState()
        }
      }

    val locationListener =
      object : LocationListener {
        override fun onLocationChanged(location: Location) {
          latestLocation = location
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
      trySend(GpsWeatherSnapshot(hasLocationPermission = false, isGpsProviderEnabled = gpsEnabled))
    }

    awaitClose {
      runCatching { locationManager.removeUpdates(locationListener) }
      if (gnssRegistered) runCatching { locationManager.unregisterGnssStatusCallback(gnssCallback) }
    }
  }.flowOn(Dispatchers.IO)

  /**
   * Consulta condiciones meteorológicas reales mediante HTTPS a Open-Meteo usando coordenadas GPS.
   * No requiere claves de API ni envía identificadores del dispositivo.
   */
  suspend fun fetchHyperlocalWeather(
    latitude: Double,
    longitude: Double,
  ): Triple<String, Double?, Double?> =
    withContext(Dispatchers.IO) {
      if (latitude.isNaN() || longitude.isNaN() || latitude !in -90.0..90.0 || longitude !in -180.0..180.0) {
        return@withContext Triple("Coordenadas GPS fuera de rango válido", null, null)
      }
      // Redondeo a ~1.1 km (2 decimales) por privacidad antes de consultar el clima público
      val latStr = String.format(Locale.US, "%.2f", latitude)
      val lonStr = String.format(Locale.US, "%.2f", longitude)
      val endpoint =
        "https://api.open-meteo.com/v1/forecast?latitude=$latStr&longitude=$lonStr&current_weather=true"

      var conn: HttpsURLConnection? = null
      try {
        conn = (URL(endpoint).openConnection() as HttpsURLConnection).apply {
          requestMethod = "GET"
          connectTimeout = 6000
          readTimeout = 6000
          instanceFollowRedirects = false
          setRequestProperty("Accept", "application/json")
        }
        val code = conn.responseCode
        if (code != 200) {
          return@withContext Triple("Error HTTP $code al consultar clima", null, null)
        }
        val body =
          conn.inputStream.use {
            com.nexttools.app.data.network.NetworkDiagnosticsProbes.readBoundedStreamText(it, 16_384)
          }
        val current = JSONObject(body).optJSONObject("current_weather")
          ?: return@withContext Triple("Respuesta meteorológica sin datos actuales", null, null)

        val temp = current.optDouble("temperature").takeIf { it.isFinite() }
        val wind = current.optDouble("windspeed").takeIf { it.isFinite() }
        val desc = describeWmoWeatherCode(current.optInt("weathercode", -1))
        Triple(desc, temp, wind)
      } catch (e: Exception) {
        if (e is CancellationException) throw e
        Triple("No fue posible consultar el clima (${SystemNotificationHelper.translateThrowableToSpanish(e)}).", null, null)
      } finally {
        conn?.disconnect()
      }
    }

  companion object {
    private const val MIN_EMIT_INTERVAL_MS = 55L

    /**
     * Normaliza cualquier ángulo en grados al rango [0, 360).
     */
    fun normalizeDegrees(degrees: Float): Float {
      var normalized = degrees % 360f
      if (normalized < 0f) normalized += 360f
      return normalized
    }

    /**
     * Suaviza la transición circular entre 359° y 0° para evitar saltos bruscos de aguja.
     */
    fun smoothAngleDegrees(current: Float, target: Float, factor: Float = 0.2f): Float {
      var delta = target - current
      if (delta > 180f) delta -= 360f
      if (delta < -180f) delta += 360f
      return normalizeDegrees(current + factor * delta)
    }

    /**
     * Convierte grados acimutales en punto cardinal en español.
     */
    fun azimuthToCardinal(degrees: Float): String {
      val directions = listOf("N", "NE", "E", "SE", "S", "SO", "O", "NO")
      val index = (((normalizeDegrees(degrees) + 22.5f) / 45f).toInt()) % 8
      return directions[index]
    }

    /**
     * Traduce códigos meteorológicos estándar WMO de Open-Meteo a español.
     */
    private fun describeWmoWeatherCode(code: Int): String =
      when (code) {
        0 -> "Cielo despejado"
        1, 2, 3 -> "Parcialmente nublado"
        45, 48 -> "Niebla / bruma"
        51, 53, 55 -> "Llovizna ligera"
        61, 63, 65 -> "Lluvia activa"
        71, 73, 75 -> "Nieve"
        80, 81, 82 -> "Chubascos"
        95, 96, 99 -> "Tormenta eléctrica"
        else -> "Condición meteorológica estándar (código ${(code * 1f).roundToInt()})"
      }
  }
}
