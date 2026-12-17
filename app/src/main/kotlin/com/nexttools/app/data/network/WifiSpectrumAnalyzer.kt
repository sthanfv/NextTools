package com.nexttools.app.data.network

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.wifi.ScanResult
import android.net.wifi.WifiManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.nexttools.app.domain.model.WifiAccessPointInfo
import com.nexttools.app.domain.model.WifiChannelRecommendation
import com.nexttools.app.domain.model.WifiSpectrumReport
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Analizador real de espectro Wi-Fi 2.4 / 5 / 6 GHz (Capa 2 — 100 % SDK público Android).
 * Calcula solapamiento co-canal y adyacente para recomendar el canal más limpio del enrutador.
 */
class WifiSpectrumAnalyzer(private val context: Context) {

  private val wifiManager by lazy {
    context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
  }

  private val locationManager by lazy {
    context.applicationContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
  }

  fun hasLocationPermission(): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
      PackageManager.PERMISSION_GRANTED ||
      ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
      PackageManager.PERMISSION_GRANTED

  private fun isSystemLocationEnabled(): Boolean {
    val lm = locationManager ?: return true
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      runCatching { lm.isLocationEnabled }.getOrDefault(true)
    } else {
      true
    }
  }

  /**
   * Lee y analiza los puntos de acceso Wi-Fi visibles en el entorno respetando las cuotas de Android
   * y diferenciando permiso revocado, ubicación global apagada o Wi-Fi inactivo.
   */
  @SuppressLint("MissingPermission")
  @Suppress("DEPRECATION")
  suspend fun scanSpectrum(triggerActiveScan: Boolean = true): WifiSpectrumReport =
    withContext(Dispatchers.IO) {
      ensureActive()
      val hasPermission = hasLocationPermission()
      if (!hasPermission) {
        return@withContext WifiSpectrumReport(
          hasLocationPermission = false,
          isWifiEnabled = wifiManager?.isWifiEnabled == true,
          statusMessage = "Autoriza ubicación aproximada o precisa para analizar canales Wi-Fi cercanos.",
        )
      }

      val manager = wifiManager
      if (manager == null || !manager.isWifiEnabled) {
        return@withContext WifiSpectrumReport(
          hasLocationPermission = true,
          isWifiEnabled = false,
          statusMessage = "Activa el Wi-Fi del teléfono para revisar las redes cercanas.",
        )
      }

      if (!isSystemLocationEnabled()) {
        return@withContext WifiSpectrumReport(
          hasLocationPermission = true,
          isWifiEnabled = true,
          statusMessage =
            "Enciende la Ubicación del teléfono en ajustes rápidos para poder buscar redes Wi-Fi cercanas.",
        )
      }

      val scanTriggered =
        if (triggerActiveScan) {
          try {
            manager.startScan()
          } catch (cancelled: CancellationException) {
            throw cancelled
          } catch (_: SecurityException) {
            false
          } catch (_: Throwable) {
            false
          }
        } else {
          false
        }

      val rawResults =
        try {
          manager.scanResults.orEmpty()
        } catch (cancelled: CancellationException) {
          throw cancelled
        } catch (_: SecurityException) {
          return@withContext WifiSpectrumReport(
            hasLocationPermission = false,
            isWifiEnabled = true,
            statusMessage = "Android o el gestor de privacidad bloqueó la lectura Wi-Fi. Revisa el permiso de ubicación.",
          )
        } catch (_: Throwable) {
          return@withContext WifiSpectrumReport(
            hasLocationPermission = true,
            isWifiEnabled = true,
            statusMessage = "El servicio Wi-Fi del sistema no respondió; vuelve a intentar en unos segundos.",
          )
        }

      val mapped =
        rawResults.mapNotNull { result -> mapScanResult(result) }
          .sortedByDescending { it.rssiDbm }

      val recommendations = computeRecommendations(mapped)
      val status =
        when {
          mapped.isEmpty() ->
            "No se encontraron redes Wi-Fi cercanas en este momento."
          !scanTriggered && triggerActiveScan ->
            "${mapped.size} redes Wi-Fi cercanas revisadas (con la última lectura guardada por Android)."
          else ->
            "${mapped.size} redes Wi-Fi revisadas con recomendación del canal menos saturado."
        }

      WifiSpectrumReport(
        hasLocationPermission = true,
        isWifiEnabled = true,
        accessPoints = mapped,
        recommendations = recommendations,
        statusMessage = status,
        lastUpdatedEpochMs = System.currentTimeMillis(),
      )
    }

  @Suppress("DEPRECATION")
  private fun mapScanResult(result: ScanResult): WifiAccessPointInfo? {
    val freq = result.frequency
    val channel = frequencyToChannel(freq)
    if (channel <= 0) return null

    val rawSsid =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        result.wifiSsid?.toString()?.trim('"').orEmpty()
      } else {
        result.SSID.orEmpty()
      }
    val cleanSsid = rawSsid.ifBlank { "Red oculta" }

    val widthMhz =
      when (result.channelWidth) {
        ScanResult.CHANNEL_WIDTH_40MHZ -> 40
        ScanResult.CHANNEL_WIDTH_80MHZ -> 80
        ScanResult.CHANNEL_WIDTH_160MHZ,
        ScanResult.CHANNEL_WIDTH_80MHZ_PLUS_MHZ,
        -> 160
        else -> 20
      }

    return WifiAccessPointInfo(
      ssid = cleanSsid,
      bssidMasked = maskBssid(result.BSSID.orEmpty()),
      frequencyMhz = freq,
      channel = channel,
      bandLabel = frequencyToBandLabel(freq),
      channelWidthMhz = widthMhz,
      rssiDbm = result.level,
      securityLabel = parseSecurityLabel(result.capabilities.orEmpty()),
    )
  }

  companion object {
    const val BAND_2_4_GHZ = "2.4 GHz"
    const val BAND_5_GHZ = "5 GHz"
    const val BAND_6_GHZ = "6 GHz"

    private val NON_OVERLAPPING_2_4_CHANNELS = listOf(1, 6, 11)
    private val PREFERRED_5_GHZ_CHANNELS = listOf(36, 40, 44, 48, 149, 153, 157, 161)
    private val PREFERRED_6_GHZ_CHANNELS = listOf(1, 5, 21, 37, 53, 69, 85, 101)

    /**
     * Convierte una frecuencia Wi-Fi en MHz a su número de canal IEEE 802.11 estándar (2.4, 5 UNII-4 y 6 GHz).
     */
    fun frequencyToChannel(frequencyMhz: Int): Int =
      when {
        frequencyMhz == 2484 -> 14
        frequencyMhz in 2412..2472 -> ((frequencyMhz - 2412) / 5) + 1
        frequencyMhz in 5170..5885 -> (frequencyMhz - 5000) / 5
        frequencyMhz == 5935 -> 2
        frequencyMhz in 5955..7115 -> ((frequencyMhz - 5955) / 5) + 1
        else -> 0
      }

    /**
     * Clasifica la banda de espectro según la frecuencia en MHz.
     */
    fun frequencyToBandLabel(frequencyMhz: Int): String =
      when {
        frequencyMhz in 2400..2500 -> BAND_2_4_GHZ
        frequencyMhz in 5000..5900 -> BAND_5_GHZ
        frequencyMhz >= 5925 -> BAND_6_GHZ
        else -> "Otra"
      }

    /**
     * Enmascara el BSSID dejando solo el prefijo OUI y el último octeto por privacidad.
     */
    fun maskBssid(bssid: String): String {
      val parts = bssid.trim().split(":")
      return if (parts.size == 6) "${parts[0]}:${parts[1]}:${parts[2]}:••:••:${parts[5]}" else "••:••:••"
    }

    /**
     * Extrae la etiqueta de cifrado Wi-Fi más alta soportada.
     */
    fun parseSecurityLabel(capabilities: String): String {
      val upper = capabilities.uppercase()
      return when {
        upper.contains("SAE") || upper.contains("WPA3") -> "WPA3"
        upper.contains("WPA2") -> "WPA2"
        upper.contains("WPA") -> "WPA"
        upper.contains("WEP") -> "WEP (inseguro)"
        else -> "Abierta"
      }
    }

    /**
     * Calcula de forma pura los canales menos congestionados para 2.4 GHz, 5 GHz y 6 GHz.
     */
    fun computeRecommendations(accessPoints: List<WifiAccessPointInfo>): List<WifiChannelRecommendation> {
      val recommendations = mutableListOf<WifiChannelRecommendation>()

      val aps24 = accessPoints.filter { it.bandLabel == BAND_2_4_GHZ }
      recommendations.add(scoreBest24GhzChannel(aps24))

      val aps5 = accessPoints.filter { it.bandLabel == BAND_5_GHZ }
      if (aps5.isNotEmpty()) {
        recommendations.add(scoreBestWideBandChannel(aps5, BAND_5_GHZ, PREFERRED_5_GHZ_CHANNELS))
      }

      val aps6 = accessPoints.filter { it.bandLabel == BAND_6_GHZ }
      if (aps6.isNotEmpty()) {
        recommendations.add(scoreBestWideBandChannel(aps6, BAND_6_GHZ, PREFERRED_6_GHZ_CHANNELS))
      }

      return recommendations
    }

    private fun scoreBest24GhzChannel(aps24: List<WifiAccessPointInfo>): WifiChannelRecommendation {
      var bestChannel = 1
      var bestPenalty = Int.MAX_VALUE
      var bestOverlaps = 0

      for (candidate in NON_OVERLAPPING_2_4_CHANNELS) {
        var penalty = 0
        var overlaps = 0
        for (ap in aps24) {
          val distance = abs(ap.channel - candidate)
          if (distance <= 4) {
            overlaps += 1
            val signalWeight = (ap.rssiDbm + 100).coerceIn(5, 70)
            val overlapFactor = 5 - distance
            penalty += signalWeight * overlapFactor
          }
        }
        if (penalty < bestPenalty) {
          bestPenalty = penalty
          bestChannel = candidate
          bestOverlaps = overlaps
        }
      }

      val score = (bestPenalty / 12).coerceIn(0, 100)
      val summary =
        if (bestOverlaps == 0) {
          "Canal $bestChannel libre de solapamiento en 2.4 GHz."
        } else {
          "Canal $bestChannel es el menos saturado ($bestOverlaps redes cercanas)."
        }

      return WifiChannelRecommendation(
        bandLabel = BAND_2_4_GHZ,
        bestChannel = bestChannel,
        overlappingNetworks = bestOverlaps,
        congestionScore = score,
        summary = summary,
      )
    }

    private fun scoreBestWideBandChannel(
      aps: List<WifiAccessPointInfo>,
      bandLabel: String,
      preferredChannels: List<Int>,
    ): WifiChannelRecommendation {
      var bestChannel = preferredChannels.first()
      var bestPenalty = Int.MAX_VALUE
      var bestOverlaps = 0

      for (candidate in preferredChannels) {
        var penalty = 0
        var overlaps = 0
        for (ap in aps) {
          val spread =
            when {
              ap.channelWidthMhz >= 160 -> 28
              ap.channelWidthMhz >= 80 -> 12
              ap.channelWidthMhz >= 40 -> 4
              else -> 2
            }
          val distance = abs(ap.channel - candidate)
          if (distance <= spread) {
            overlaps += 1
            val signalWeight = (ap.rssiDbm + 100).coerceIn(5, 70)
            penalty += signalWeight * if (distance == 0) 4 else 2
          }
        }
        if (penalty < bestPenalty) {
          bestPenalty = penalty
          bestChannel = candidate
          bestOverlaps = overlaps
        }
      }

      val score = (bestPenalty / 10).coerceIn(0, 100)
      val summary =
        if (bestOverlaps == 0) {
          "Canal $bestChannel totalmente despejado en $bandLabel."
        } else {
          "Canal $bestChannel ofrece menor interferencia en $bandLabel ($bestOverlaps redes)."
        }

      return WifiChannelRecommendation(
        bandLabel = bandLabel,
        bestChannel = bestChannel,
        overlappingNetworks = bestOverlaps,
        congestionScore = score,
        summary = summary,
      )
    }
  }
}
