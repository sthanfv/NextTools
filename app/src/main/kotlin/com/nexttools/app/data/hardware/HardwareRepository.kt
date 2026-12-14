package com.nexttools.app.data.hardware

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.Settings
import com.nexttools.app.domain.model.HardwareSnapshot
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

/**
 * Repositorio de telemetría real de hardware, energía, memoria y almacenamiento.
 *
 * Incluye mejoras de auditoría sobre CoreV SysInfo:
 * 1. Cálculo de carga de CPU por escalado de frecuencias (/sys/devices/system/cpu), compatible con SELinux Android 8-16.
 * 2. Normalización automática de corriente eléctrica (µA vs mA) entre fabricantes (Xiaomi, Samsung, Pixel).
 */
class HardwareRepository(private val context: Context) {

  private val activityManager by lazy {
    context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
  }

  private val batteryManager by lazy {
    context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
  }

  /**
   * Emite instantáneas periódicas de hardware mientras la pantalla esté activa en primer plano.
   */
  fun observeHardware(intervalMs: Long = 1500L): Flow<HardwareSnapshot> =
    flow {
        while (true) {
          emit(captureSnapshot())
          delay(intervalMs)
        }
      }
      .flowOn(Dispatchers.IO)

  /**
   * Captura de forma síncrona el estado físico actual del dispositivo.
   */
  fun captureSnapshot(): HardwareSnapshot {
    val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
    val curFreqs = (0 until cores).map { readCoreFreqMhz(it, "scaling_cur_freq") }
    val minFreqs = (0 until cores).map { readCoreFreqMhz(it, "cpuinfo_min_freq") }
    val maxFreqs = (0 until cores).map { readCoreFreqMhz(it, "cpuinfo_max_freq") }
    val estimatedLoad = calculateFrequencyLoadPercent(curFreqs, minFreqs, maxFreqs)

    val memInfo = ActivityManager.MemoryInfo()
    activityManager.getMemoryInfo(memInfo)
    val totalRamMb = memInfo.totalMem / (1024L * 1024L)
    val availRamMb = memInfo.availMem / (1024L * 1024L)
    val usedRamMb = (totalRamMb - availRamMb).coerceAtLeast(0L)
    val ramPct = if (totalRamMb > 0L) (usedRamMb.toFloat() / totalRamMb.toFloat()) * 100f else 0f
    val procMem = readProcMemInfoMb()

    val statFs = StatFs(Environment.getDataDirectory().path)
    val internalTotal = statFs.totalBytes
    val internalFree = statFs.availableBytes
    val internalUsed = (internalTotal - internalFree).coerceAtLeast(0L)
    val internalPct =
      if (internalTotal > 0L) (internalUsed.toFloat() / internalTotal.toFloat()) * 100f else 0f

    val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
    val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
    val batteryPct = if (level >= 0 && scale > 0) (level * 100) / scale else 0
    val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
    val isCharging =
      status == BatteryManager.BATTERY_STATUS_CHARGING ||
        status == BatteryManager.BATTERY_STATUS_FULL

    val plugged = batteryIntent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1) ?: -1
    val chargeSource =
      when (plugged) {
        BatteryManager.BATTERY_PLUGGED_AC -> "Cargador CA (Pared)"
        BatteryManager.BATTERY_PLUGGED_USB -> "Puerto USB"
        BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Carga Inalámbrica"
        else -> if (isCharging) "Cargando" else "En batería"
      }

    val tempRaw = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
    val voltageMv = batteryIntent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
    val rawCurrent =
      try {
        batteryManager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
      } catch (_: Exception) {
        0
      }

    val healthStr =
      when (batteryIntent?.getIntExtra(BatteryManager.EXTRA_HEALTH, -1)) {
        BatteryManager.BATTERY_HEALTH_GOOD -> "Óptima"
        BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Sobrecalentamiento"
        BatteryManager.BATTERY_HEALTH_DEAD -> "Degradada"
        BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Sobrevoltaje"
        BatteryManager.BATTERY_HEALTH_COLD -> "Temperatura baja"
        else -> "Normal"
      }

    val socModel =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        "${Build.SOC_MANUFACTURER} ${Build.SOC_MODEL}".trim().ifEmpty { Build.HARDWARE }
      } else {
        readCpuHardwareName().ifEmpty { Build.HARDWARE }
      }

    val manufacturerClean = Build.MANUFACTURER.replaceFirstChar { it.uppercase() }
    val commercialMarketName = resolveCommercialDeviceName(manufacturerClean)

    return HardwareSnapshot(
      deviceManufacturer = manufacturerClean,
      commercialName = commercialMarketName,
      deviceModel = Build.MODEL,
      androidVersion = Build.VERSION.RELEASE ?: "Desconocida",
      sdkInt = Build.VERSION.SDK_INT,
      securityPatch = Build.VERSION.SECURITY_PATCH ?: "No reportado",
      socHardware = socModel,
      supportedAbis = Build.SUPPORTED_ABIS.joinToString(", "),
      totalCores = cores,
      governor = readGovernor(0),
      coreFrequenciesMhz = curFreqs,
      coreMaxFrequenciesMhz = maxFreqs,
      estimatedCpuLoadPercent = estimatedLoad,
      totalRamMb = totalRamMb,
      usedRamMb = usedRamMb,
      availableRamMb = availRamMb,
      swapTotalMb = procMem["SwapTotal"] ?: 0L,
      swapFreeMb = procMem["SwapFree"] ?: 0L,
      ramUsagePercent = ramPct,
      internalTotalBytes = internalTotal,
      internalUsedBytes = internalUsed,
      internalFreeBytes = internalFree,
      internalUsagePercent = internalPct,
      batteryPercent = batteryPct,
      batteryCharging = isCharging,
      batteryChargeSource = chargeSource,
      batteryTempCelsius = tempRaw / 10f,
      batteryVoltageMv = voltageMv,
      batteryCurrentMa = normalizeBatteryCurrentToMa(rawCurrent),
      batteryHealth = healthStr,
      batteryTechnology = batteryIntent?.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY) ?: "Li-ion",
    )
  }

  private fun readCoreFreqMhz(coreIndex: Int, fileName: String): Long =
    try {
      File("/sys/devices/system/cpu/cpu$coreIndex/cpufreq/$fileName")
        .readText()
        .trim()
        .toLongOrNull()
        ?.div(1000L) ?: 0L
    } catch (_: Exception) {
      0L
    }

  private fun readGovernor(coreIndex: Int): String =
    try {
      File("/sys/devices/system/cpu/cpu$coreIndex/cpufreq/scaling_governor").readText().trim()
    } catch (_: Exception) {
      "Automático del kernel"
    }

  private fun readCpuHardwareName(): String =
    try {
      File("/proc/cpuinfo")
        .readLines()
        .firstOrNull {
          it.startsWith("Hardware", ignoreCase = true) ||
            it.startsWith("model name", ignoreCase = true)
        }
        ?.substringAfter(":")
        ?.trim() ?: ""
    } catch (_: Exception) {
      ""
    }

  private fun readProcMemInfoMb(): Map<String, Long> =
    try {
      File("/proc/meminfo").readLines().associate { line ->
        val parts = line.trim().split(Regex("\\s+"))
        val key = parts.getOrElse(0) { "" }.removeSuffix(":")
        val valueMb = parts.getOrElse(1) { "0" }.toLongOrNull()?.div(1024L) ?: 0L
        key to valueMb
      }
    } catch (_: Exception) {
      emptyMap()
    }

  /**
   * Obtiene el nombre comercial real del teléfono o tablet (ej. "Redmi Note 10 Pro" en vez de "M2101K6R").
   */
  private fun resolveCommercialDeviceName(manufacturer: String): String {
    val propKeys =
      listOf(
        "ro.product.marketname",
        "ro.vendor.oplus.market.name",
        "ro.config.marketing_name",
        "ro.product.vendor.marketname",
      )
    for (key in propKeys) {
      val value = readSystemProperty(key)
      if (value.isNotBlank()) {
        return if (value.startsWith(manufacturer, ignoreCase = true)) value
        else "$manufacturer $value"
      }
    }

    val userDeviceName =
      runCatching { Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME) }
        .getOrNull()
        .orEmpty()
        .trim()

    if (userDeviceName.isNotBlank() && !userDeviceName.equals(Build.MODEL, ignoreCase = true)) {
      return if (userDeviceName.startsWith(manufacturer, ignoreCase = true)) userDeviceName
      else "$manufacturer $userDeviceName"
    }

    return "$manufacturer ${Build.MODEL}".trim()
  }

  private fun readSystemProperty(key: String): String =
    try {
      val clazz = Class.forName("android.os.SystemProperties")
      val getMethod = clazz.getMethod("get", String::class.java, String::class.java)
      (getMethod.invoke(null, key, "") as? String).orEmpty().trim()
    } catch (_: Exception) {
      ""
    }

  companion object {
    /**
     * Normaliza lecturas de corriente de BatteryManager entre microamperios (µA) y miliamperios (mA).
     */
    fun normalizeBatteryCurrentToMa(rawValue: Int): Int {
      if (rawValue == Int.MIN_VALUE || rawValue == 0) return 0
      return if (abs(rawValue) > 10_000) rawValue / 1000 else rawValue
    }

    /**
     * Calcula el porcentaje promedio de carga de CPU basado en el rango real de frecuencia de cada núcleo.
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
}
