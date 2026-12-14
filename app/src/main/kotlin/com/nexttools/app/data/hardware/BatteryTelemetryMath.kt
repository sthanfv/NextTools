package com.nexttools.app.data.hardware

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Funciones matemáticas puras y determinísticas para telemetría de batería y carga de CPU.
 * Incluye validación física contra contadores coulombimétricos descalibrados respecto a la capacidad nominal.
 */
object BatteryTelemetryMath {

  /**
   * Normaliza lecturas de corriente de BatteryManager entre microamperios (µA) y miliamperios (mA).
   */
  fun normalizeBatteryCurrentToMa(rawValue: Int): Int {
    if (rawValue == Int.MIN_VALUE || rawValue == 0) return 0
    return if (abs(rawValue) > 10_000) rawValue / 1000 else rawValue
  }

  /**
   * Normaliza contadores de carga del kernel (µAh o mAh) a miliamperios-hora (mAh).
   */
  fun normalizeKernelCapacityToMah(rawValue: Long): Int {
    if (rawValue <= 0L) return 0
    val mah = if (rawValue > 100_000L) (rawValue / 1000L).toInt() else rawValue.toInt()
    return if (mah in 800..25_000) mah else 0
  }

  /**
   * Estima la capacidad total real actual de la batería al 100 % a partir de CHARGE_COUNTER y nivel %.
   */
  fun estimateFullBatteryCapacityMah(chargeCounterMah: Int, batteryPercent: Int): Int {
    if (chargeCounterMah <= 0 || batteryPercent !in 5..100) return 0
    val estimated = ((chargeCounterMah.toDouble() * 100.0) / batteryPercent.toDouble()).roundToInt()
    return if (estimated in 800..25_000) estimated else 0
  }

  /**
   * Resuelve la capacidad máxima fiable combinando el nodo charge_full del kernel, CHARGE_COUNTER
   * y la capacidad nominal de fábrica (PowerProfile), descartando lecturas físicamente imposibles (< 45 % o > 115 %).
   */
  fun resolveReliableBatteryCapacityMah(
    chargeCounterMah: Int,
    batteryPercent: Int,
    kernelChargeFullMah: Int = 0,
    designCapacityMah: Int = 0,
  ): Int {
    fun isPlausible(candidateMah: Int): Boolean {
      if (candidateMah !in 800..25_000) return false
      if (designCapacityMah !in 1000..25_000) return true
      val ratio = candidateMah.toFloat() / designCapacityMah.toFloat()
      return ratio in 0.45f..1.15f
    }

    if (isPlausible(kernelChargeFullMah)) return kernelChargeFullMah
    val fromCounter = estimateFullBatteryCapacityMah(chargeCounterMah, batteryPercent)
    if (isPlausible(fromCounter)) return fromCounter
    return 0
  }

  /**
   * Calcula un ritmo instantáneo aproximado en %/hora usando corriente real y la mejor capacidad conocida.
   */
  fun estimateInstantBatteryRatePerHour(
    isCharging: Boolean,
    currentMa: Int,
    estimatedFullMah: Int,
    designCapacityMah: Int = 0,
  ): Float? {
    val absMa = abs(currentMa)
    val refCapacity =
      when {
        estimatedFullMah in 1000..25_000 -> estimatedFullMah
        designCapacityMah in 1000..25_000 -> designCapacityMah
        else -> 4500
      }
    if (absMa < 30) return null
    val magnitude = ((absMa.toFloat() / refCapacity.toFloat()) * 100f).coerceIn(0.5f, 200f)
    return if (isCharging) magnitude else -magnitude
  }

  /**
   * Formatea el tiempo estimado restante para carga completa o autonomía restante.
   */
  fun calculateBatteryEtaLabel(
    batteryPercent: Int,
    isCharging: Boolean,
    ratePercentPerHour: Float?,
    chargeCounterMah: Int = 0,
    currentMa: Int = 0,
  ): String {
    if (isCharging && batteryPercent >= 100) return "Carga completa"
    val rate = ratePercentPerHour?.let { abs(it) } ?: 0f
    val hours =
      when {
        rate >= 0.5f && isCharging -> ((100 - batteryPercent).coerceAtLeast(0)) / rate
        rate >= 0.5f && !isCharging -> batteryPercent.coerceAtLeast(0) / rate
        !isCharging && chargeCounterMah > 0 && abs(currentMa) >= 50 ->
          chargeCounterMah.toFloat() / abs(currentMa).toFloat()
        else -> return ""
      }

    if (hours <= 0.05f || hours > 96f) return ""
    val totalMinutes = (hours * 60f).roundToInt()
    val h = totalMinutes / 60
    val m = totalMinutes % 60
    val duration =
      when {
        h > 0 && m > 0 -> "${h}h ${m}m"
        h > 0 -> "${h}h"
        else -> "${m} min"
      }
    return if (isCharging) {
      String.format(Locale.getDefault(), "Lleno en ~%s", duration)
    } else {
      String.format(Locale.getDefault(), "Autonomía ~%s", duration)
    }
  }

  /**
   * Calcula el porcentaje promedio de carga de CPU basado en el rango real de frecuencia por núcleo.
   */
  fun calculateFrequencyLoadPercent(
    currentMhz: List<Long>,
    minMhz: List<Long>,
    maxMhz: List<Long>,
  ): Float {
    if (currentMhz.isEmpty()) return 0f
    val ratios =
      currentMhz.indices.mapNotNull { idx ->
        val cur = currentMhz.getOrElse(idx) { 0L }
        val min = minMhz.getOrElse(idx) { 0L }
        val max = maxMhz.getOrElse(idx) { 0L }
        when {
          max > min && cur >= min -> ((cur - min).toFloat() / (max - min).toFloat()).coerceIn(0f, 1f)
          max > 0L -> (cur.toFloat() / max.toFloat()).coerceIn(0f, 1f)
          else -> null
        }
      }
    return if (ratios.isNotEmpty()) (ratios.average().toFloat() * 100f).coerceIn(0f, 100f) else 0f
  }
}
