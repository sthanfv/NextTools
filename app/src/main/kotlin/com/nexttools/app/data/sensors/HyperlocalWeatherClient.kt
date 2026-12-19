package com.nexttools.app.data.sensors

import com.nexttools.app.core.notification.SystemNotificationHelper
import com.nexttools.app.data.network.NetworkDiagnosticsProbes
import java.net.URL
import java.util.Locale
import javax.net.ssl.HttpsURLConnection
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Cliente HTTPS mínimo y privado para consultar el clima local en Open-Meteo usando coordenadas
 * redondeadas (~1.1 km) sin claves de API ni identificadores del dispositivo.
 */
internal object HyperlocalWeatherClient {

  suspend fun fetch(latitude: Double, longitude: Double): Triple<String, Double?, Double?> =
    withContext(Dispatchers.IO) {
      if (latitude.isNaN() || longitude.isNaN() || latitude !in -90.0..90.0 || longitude !in -180.0..180.0) {
        return@withContext Triple("Coordenadas GPS fuera de rango válido", null, null)
      }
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
          return@withContext Triple("No se pudo leer el clima (código $code)", null, null)
        }
        val body = conn.inputStream.use { NetworkDiagnosticsProbes.readBoundedStreamText(it, 16_384) }
        val current = JSONObject(body).optJSONObject("current_weather")
          ?: return@withContext Triple("Respuesta del clima sin datos actuales", null, null)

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
