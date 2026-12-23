package com.nexttools.app.data.network

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import android.provider.Settings
import android.telephony.CellInfo
import android.telephony.CellInfoGsm
import android.telephony.CellInfoLte
import android.telephony.CellInfoNr
import android.telephony.CellInfoWcdma
import android.telephony.CellIdentityLte
import android.telephony.CellIdentityNr
import android.telephony.CellSignalStrengthLte
import android.telephony.CellSignalStrengthNr
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import com.nexttools.app.domain.insights.HumanFriendlyLabels
import com.nexttools.app.domain.model.CellularCellSnapshot
import com.nexttools.app.domain.model.CellularInspectorReport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Inspector real de señal celular 4G LTE y 5G NR (Capa 3 — 100 % SDK público Android).
 * Extrae torre servidora y celdas vecinas con banda, RSRP, RSRQ, SINR, PCI y ARFCN.
 */
class CellularInspector(private val context: Context) {

  private val telephonyManager by lazy {
    context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
  }

  private val locationManager by lazy {
    context.applicationContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
  }

  fun hasLocationPermission(): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
      PackageManager.PERMISSION_GRANTED

  private fun isSystemLocationEnabled(): Boolean {
    val lm = locationManager ?: return true
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      runCatching { lm.isLocationEnabled }.getOrDefault(true)
    } else {
      true
    }
  }

  private fun isAirplaneModeOn(): Boolean =
    runCatching {
      Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0
    }.getOrDefault(false)

  /**
   * Consulta las celdas celulares visibles y clasifica calidad RF de la torre servidora.
   */
  @SuppressLint("MissingPermission")
  suspend fun inspectCells(): CellularInspectorReport =
    withContext(Dispatchers.IO) {
      ensureActive()
      if (isAirplaneModeOn()) {
        return@withContext CellularInspectorReport(
          hasLocationPermission = hasLocationPermission(),
          isAirplaneModeEnabled = true,
          operatorName = "Modo avión activado",
          networkGeneration = "Radio móvil apagada",
          servingCell = null,
          neighborCells = emptyList(),
          statusMessage = "Modo avión activado — radio móvil apagada. Desactívalo para medir la señal 4G / 5G.",
        )
      }
      val manager = telephonyManager
      val operator = manager?.networkOperatorName?.takeIf { it.isNotBlank() } ?: "Sin SIM / sin servicio"

      if (!hasLocationPermission()) {
        return@withContext CellularInspectorReport(
          hasLocationPermission = false,
          operatorName = operator,
          statusMessage = "Autoriza ubicación precisa para revisar la calidad de tu señal móvil.",
        )
      }

      if (!isSystemLocationEnabled()) {
        return@withContext CellularInspectorReport(
          hasLocationPermission = true,
          operatorName = operator,
          statusMessage =
            "Enciende la Ubicación del teléfono en ajustes rápidos para leer la señal móvil.",
        )
      }

      val rawCells =
        try {
          manager?.allCellInfo.orEmpty()
        } catch (cancelled: CancellationException) {
          throw cancelled
        } catch (_: SecurityException) {
          return@withContext CellularInspectorReport(
            hasLocationPermission = false,
            operatorName = operator,
            statusMessage = "Android bloqueó la lectura de la señal móvil. Revisa el permiso de ubicación.",
          )
        } catch (_: Throwable) {
          return@withContext CellularInspectorReport(
            hasLocationPermission = true,
            operatorName = operator,
            statusMessage = "La antena del teléfono no respondió; intenta nuevamente.",
          )
        }

      val snapshots = rawCells.mapNotNull { mapCellInfo(it) }
      val serving = snapshots.firstOrNull { it.isRegistered } ?: snapshots.firstOrNull()
      val neighbors = snapshots.filter { it != serving }.take(6)

      val generation = serving?.generation ?: "Sin señal celular"
      val status =
        if (serving == null) {
          "No hay señal móvil activa (puede estar en modo avión o sin tarjeta SIM)."
        } else {
          val friendlyGen = HumanFriendlyLabels.describeCellularGeneration(serving.generation)
          "Conectado en $friendlyGen • ${neighbors.size} antenas cercanas."
        }

      CellularInspectorReport(
        hasLocationPermission = true,
        operatorName = operator,
        networkGeneration = generation,
        servingCell = serving,
        neighborCells = neighbors,
        statusMessage = status,
      )
    }

  @SuppressLint("InlinedApi")
  private fun mapCellInfo(cell: CellInfo): CellularCellSnapshot? =
    when {
      Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && cell is CellInfoNr -> {
        val identity = cell.cellIdentity as? CellIdentityNr
        val signal = cell.cellSignalStrength as? CellSignalStrengthNr
        val rsrp = sanitizeMetric(signal?.ssRsrp)
        val rsrq = sanitizeMetric(signal?.ssRsrq)
        val sinr = sanitizeMetric(signal?.ssSinr)
        val pci = identity?.pci?.takeIf { it != CellInfo.UNAVAILABLE && it >= 0 }
        val nrarfcn = identity?.nrarfcn?.takeIf { it != CellInfo.UNAVAILABLE && it > 0 }
        val explicitBand =
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            identity?.bands?.firstOrNull()?.let { "n$it" }
          } else {
            null
          }
        CellularCellSnapshot(
          generation = "5G NR",
          bandLabel = explicitBand ?: resolveNrBandFromArfcn(nrarfcn),
          rsrpDbm = rsrp,
          rsrqDb = rsrq,
          sinrDb = sinr,
          pci = pci,
          arfcn = nrarfcn,
          isRegistered = cell.isRegistered,
          qualityLabel = classifyRsrpQuality(rsrp),
        )
      }
      cell is CellInfoLte -> {
        val identity: CellIdentityLte = cell.cellIdentity
        val signal: CellSignalStrengthLte = cell.cellSignalStrength
        val rsrp = sanitizeMetric(signal.rsrp)
        val rsrq = sanitizeMetric(signal.rsrq)
        val sinr = sanitizeMetric(signal.rssnr)
        val pci = identity.pci.takeIf { it != CellInfo.UNAVAILABLE && it >= 0 }
        val earfcn = identity.earfcn.takeIf { it != CellInfo.UNAVAILABLE && it > 0 }
        val explicitBand =
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            identity.bands.firstOrNull()?.let { "B$it" }
          } else {
            null
          }
        CellularCellSnapshot(
          generation = "4G LTE",
          bandLabel = explicitBand ?: resolveLteBandFromEarfcn(earfcn),
          rsrpDbm = rsrp,
          rsrqDb = rsrq,
          sinrDb = sinr,
          pci = pci,
          arfcn = earfcn,
          isRegistered = cell.isRegistered,
          qualityLabel = classifyRsrpQuality(rsrp),
        )
      }
      cell is CellInfoWcdma -> {
        val dbm = sanitizeMetric(cell.cellSignalStrength.dbm)
        CellularCellSnapshot(
          generation = "3G WCDMA",
          bandLabel = "UMTS",
          rsrpDbm = dbm,
          rsrqDb = null,
          sinrDb = null,
          pci = cell.cellIdentity.psc.takeIf { it != CellInfo.UNAVAILABLE && it >= 0 },
          arfcn = cell.cellIdentity.uarfcn.takeIf { it != CellInfo.UNAVAILABLE && it > 0 },
          isRegistered = cell.isRegistered,
          qualityLabel = classifyRsrpQuality(dbm),
        )
      }
      cell is CellInfoGsm -> {
        val dbm = sanitizeMetric(cell.cellSignalStrength.dbm)
        CellularCellSnapshot(
          generation = "2G GSM",
          bandLabel = "GSM",
          rsrpDbm = dbm,
          rsrqDb = null,
          sinrDb = null,
          pci = null,
          arfcn = cell.cellIdentity.arfcn.takeIf { it != CellInfo.UNAVAILABLE && it > 0 },
          isRegistered = cell.isRegistered,
          qualityLabel = classifyRsrpQuality(dbm),
        )
      }
      else -> null
    }

  @SuppressLint("InlinedApi")
  private fun sanitizeMetric(value: Int?): Int? {
    if (value == null || value == CellInfo.UNAVAILABLE || value == Int.MAX_VALUE || value == Int.MIN_VALUE) {
      return null
    }
    return value
  }

  companion object {
    /**
     * Clasifica la calidad RF real a partir del RSRP en dBm según estándar 3GPP.
     */
    fun classifyRsrpQuality(rsrpDbm: Int?): String =
      when {
        rsrpDbm == null -> "Sin lectura"
        rsrpDbm >= -80 -> "Excelente"
        rsrpDbm >= -95 -> "Buena"
        rsrpDbm >= -110 -> "Regular"
        else -> "Débil"
      }

    /**
     * Estima la banda 4G LTE más común a partir del canal EARFCN (3GPP TS 36.101).
     */
    fun resolveLteBandFromEarfcn(earfcn: Int?): String =
      when (earfcn) {
        null -> "LTE"
        in 0..599 -> "B1 (2100 MHz)"
        in 600..1199 -> "B2 (1900 MHz)"
        in 1200..1949 -> "B3 (1800 MHz)"
        in 1950..2399 -> "B4 (AWS)"
        in 2400..2649 -> "B5 (850 MHz)"
        in 2750..3449 -> "B7 (2600 MHz)"
        in 3450..3799 -> "B8 (900 MHz)"
        in 5010..5179 -> "B12 (700 MHz)"
        in 6150..6449 -> "B20 (800 MHz)"
        in 9210..9659 -> "B28 (700 MHz)"
        in 66436..67335 -> "B66 (AWS-3)"
        else -> "LTE · $earfcn"
      }

    /**
     * Estima la banda 5G NR más común a partir del NR-ARFCN (3GPP TS 38.101).
     */
    fun resolveNrBandFromArfcn(nrarfcn: Int?): String =
      when (nrarfcn) {
        null -> "5G NR"
        in 123400..130400 -> "n71 (600 MHz)"
        in 151600..160600 -> "n28 (700 MHz)"
        in 422000..434000 -> "n1 (2100 MHz)"
        in 499200..537999 -> "n41 (2.5 GHz)"
        in 620000..653333 -> "n78 (3.5 GHz)"
        in 653334..680000 -> "n77 (3.7 GHz)"
        else -> "NR · $nrarfcn"
      }
  }
}
