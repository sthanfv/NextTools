package com.nexttools.app.data.hardware

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.SystemClock
import android.provider.Settings
import com.nexttools.app.domain.insights.HumanInsightsEngine
import com.nexttools.app.domain.model.HardwareSnapshot
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

/**
 * Repositorio optimizado de telemetría real de hardware, batería profunda (Watts, mAh, ciclos, ETA),
 * memoria RAM y almacenamiento con caché de metadatos inmutables y lectura espaciada cada 12 s.
 */
class HardwareRepository(private val context: Context) {

  private val activityManager by lazy {
    context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
  }
  private val batteryManager by lazy {
    context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
  }

  private val cachedCores: Int by lazy { Runtime.getRuntime().availableProcessors().coerceAtLeast(1) }
  private val canReadCpuFreqNodes: Boolean by lazy {
    runCatching { File("/sys/devices/system/cpu/cpu0/cpufreq/scaling_cur_freq").canRead() }.getOrDefault(false)
  }
  private val canReadGovernorNode: Boolean by lazy {
    runCatching { File("/sys/devices/system/cpu/cpu0/cpufreq/scaling_governor").canRead() }.getOrDefault(false)
  }
  private val cachedMinFreqsMhz: List<Long> by lazy {
    if (!canReadCpuFreqNodes) List(cachedCores) { 0L }
    else (0 until cachedCores).map { readCoreFreqMhz(it, "cpuinfo_min_freq") }
  }
  private val cachedMaxFreqsMhz: List<Long> by lazy {
    if (!canReadCpuFreqNodes) List(cachedCores) { 0L }
    else (0 until cachedCores).map { readCoreFreqMhz(it, "cpuinfo_max_freq") }
  }
  private val cachedManufacturer: String by lazy {
    Build.MANUFACTURER.replaceFirstChar { it.uppercase() }
  }
  private val cachedCommercialName: String by lazy { resolveCommercialDeviceName(cachedManufacturer) }
  private val cachedSocHardware: String by lazy {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      "${Build.SOC_MANUFACTURER} ${Build.SOC_MODEL}".trim().ifEmpty { Build.HARDWARE }
    } else {
      readCpuHardwareName().ifEmpty { Build.HARDWARE }
    }
  }
  private val cachedSupportedAbis: String by lazy { Build.SUPPORTED_ABIS.joinToString(", ") }
  private val cachedDesignBatteryMah: Int by lazy { readDesignBatteryCapacityMah() }

  private val telemetryLock = Any()
  private var lastStorageReadMs: Long = 0L
  private var cachedStorageTotal: Long = 0L
  private var cachedStorageFree: Long = 0L
  private var cachedSwapTotalMb: Long = 0L
  private var cachedSwapFreeMb: Long = 0L

  private var sessionBaselinePercent: Int? = null
  private var sessionBaselineElapsedMs: Long = 0L
  private var sessionBaselineCharging: Boolean? = null

  /**
   * Emite instantáneas periódicas de hardware únicamente mientras existan observadores activos.
   */
  fun observeHardware(intervalMs: Long = 2000L): Flow<HardwareSnapshot> =
    flow {
        while (true) {
          emit(captureSnapshot())
          delay(intervalMs)
        }
      }
      .flowOn(Dispatchers.IO)

  /**
   * Captura el estado físico actual reutilizando metadatos inmutables cacheados.
   */
  fun captureSnapshot(): HardwareSnapshot {
    val curFreqs =
      if (canReadCpuFreqNodes) (0 until cachedCores).map { readCoreFreqMhz(it, "scaling_cur_freq") }
      else List(cachedCores) { 0L }
    val estimatedLoad = calculateFrequencyLoadPercent(curFreqs, cachedMinFreqsMhz, cachedMaxFreqsMhz)

    val memInfo = ActivityManager.MemoryInfo()
    activityManager.getMemoryInfo(memInfo)
    val totalRamMb = memInfo.totalMem / (1024L * 1024L)
    val availRamMb = memInfo.availMem / (1024L * 1024L)
    val usedRamMb = (totalRamMb - availRamMb).coerceAtLeast(0L)
    val ramPct = if (totalRamMb > 0L) (usedRamMb.toFloat() / totalRamMb.toFloat()) * 100f else 0f

    val (storagePair, swapPair) = readStorageAndSwapCached()
    val (internalTotal, internalFree) = storagePair
    val (swapTotalMb, swapFreeMb) = swapPair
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

    val chargeSource =
      when (batteryIntent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1) ?: -1) {
        BatteryManager.BATTERY_PLUGGED_AC -> "Cargador CA (Pared)"
        BatteryManager.BATTERY_PLUGGED_USB -> "Puerto USB"
        BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Carga Inalámbrica"
        else -> if (isCharging) "Cargando" else "En batería"
      }

    val tempRaw = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
    val voltageMv = batteryIntent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
    val rawCurrent =
      runCatching { batteryManager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) }
        .getOrDefault(0)
    val normalizedCurrentMa = normalizeBatteryCurrentToMa(rawCurrent)
    val powerWatts = HumanInsightsEngine.calculateChargingWatts(voltageMv, normalizedCurrentMa)

    val chargeCounterUah =
      runCatching { batteryManager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER) }
        .getOrDefault(0)
    val chargeCounterMah = if (chargeCounterUah > 0) chargeCounterUah / 1000 else 0
    val kernelFullMah = readKernelBatteryNodeMah("charge_full")
    val estimatedFullMah =
      BatteryTelemetryMath.resolveReliableBatteryCapacityMah(
        chargeCounterMah = chargeCounterMah,
        batteryPercent = batteryPct,
        kernelChargeFullMah = kernelFullMah,
        designCapacityMah = cachedDesignBatteryMah,
      )
    val cycleCount = readBatteryCycleCountSafe(batteryIntent)

    val (ratePerHour, etaLabel) =
      updateAndComputeBatteryRate(
        batteryPct = batteryPct,
        isCharging = isCharging,
        currentMa = normalizedCurrentMa,
        chargeCounterMah = if (estimatedFullMah > 0) chargeCounterMah else 0,
        estimatedFullMah = estimatedFullMah,
        designCapacityMah = cachedDesignBatteryMah,
      )

    val healthStr =
      when (batteryIntent?.getIntExtra(BatteryManager.EXTRA_HEALTH, -1)) {
        BatteryManager.BATTERY_HEALTH_GOOD -> "Óptima"
        BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Sobrecalentamiento"
        BatteryManager.BATTERY_HEALTH_DEAD -> "Degradada"
        BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Sobrevoltaje"
        BatteryManager.BATTERY_HEALTH_COLD -> "Temperatura baja"
        else -> "Normal"
      }

    return HardwareSnapshot(
      deviceManufacturer = cachedManufacturer,
      commercialName = cachedCommercialName,
      deviceModel = Build.MODEL,
      androidVersion = Build.VERSION.RELEASE ?: "Desconocida",
      sdkInt = Build.VERSION.SDK_INT,
      securityPatch = Build.VERSION.SECURITY_PATCH ?: "No reportado",
      socHardware = cachedSocHardware,
      supportedAbis = cachedSupportedAbis,
      totalCores = cachedCores,
      governor = readGovernor(0),
      coreFrequenciesMhz = curFreqs,
      coreMaxFrequenciesMhz = cachedMaxFreqsMhz,
      estimatedCpuLoadPercent = estimatedLoad,
      totalRamMb = totalRamMb,
      usedRamMb = usedRamMb,
      availableRamMb = availRamMb,
      swapTotalMb = swapTotalMb,
      swapFreeMb = swapFreeMb,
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
      batteryCurrentMa = normalizedCurrentMa,
      batteryPowerWatts = powerWatts,
      batteryChargeCounterMah = chargeCounterMah,
      batteryEstimatedFullMah = estimatedFullMah,
      batteryDesignCapacityMah = cachedDesignBatteryMah,
      batteryCycleCount = cycleCount,
      batteryRatePercentPerHour = ratePerHour,
      batteryEtaLabel = etaLabel,
      batteryHealth = healthStr,
      batteryTechnology = batteryIntent?.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY) ?: "Li-ion",
    )
  }

  private fun readStorageAndSwapCached(): Pair<Pair<Long, Long>, Pair<Long, Long>> =
    synchronized(telemetryLock) {
      val now = SystemClock.elapsedRealtime()
      if (cachedStorageTotal == 0L || now - lastStorageReadMs >= STORAGE_REFRESH_INTERVAL_MS) {
        runCatching {
          val statFs = StatFs(Environment.getDataDirectory().path)
          cachedStorageTotal = statFs.totalBytes
          cachedStorageFree = statFs.availableBytes
        }
        val (swapTotal, swapFree) = readSwapFromProcMemInfoMb()
        cachedSwapTotalMb = swapTotal
        cachedSwapFreeMb = swapFree
        lastStorageReadMs = now
      }
      (cachedStorageTotal to cachedStorageFree) to (cachedSwapTotalMb to cachedSwapFreeMb)
    }

  private fun readBatteryCycleCountSafe(batteryIntent: Intent?): Int? {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && batteryIntent != null) {
      val cycles = batteryIntent.getIntExtra(BatteryManager.EXTRA_CYCLE_COUNT, -1)
      if (cycles >= 0) return cycles
    }
    return null
  }

  private fun updateAndComputeBatteryRate(
    batteryPct: Int,
    isCharging: Boolean,
    currentMa: Int,
    chargeCounterMah: Int,
    estimatedFullMah: Int,
    designCapacityMah: Int,
  ): Pair<Float?, String> {
    val now = SystemClock.elapsedRealtime()
    val (baselinePct, baselineElapsedMs) =
      synchronized(telemetryLock) {
        if (sessionBaselinePercent == null || sessionBaselineCharging != isCharging) {
          sessionBaselinePercent = batteryPct
          sessionBaselineElapsedMs = now
          sessionBaselineCharging = isCharging
        }
        (sessionBaselinePercent ?: batteryPct) to sessionBaselineElapsedMs
      }

    val elapsedMinutes = (now - baselineElapsedMs) / 60_000f
    val observedRate =
      if (elapsedMinutes >= 2f && batteryPct != baselinePct) {
        ((batteryPct - baselinePct).toFloat() / elapsedMinutes) * 60f
      } else {
        null
      }

    val effectiveRate =
      observedRate
        ?: BatteryTelemetryMath.estimateInstantBatteryRatePerHour(
          isCharging = isCharging,
          currentMa = currentMa,
          estimatedFullMah = estimatedFullMah,
          designCapacityMah = designCapacityMah,
        )

    val etaLabel =
      calculateBatteryEtaLabel(batteryPct, isCharging, effectiveRate, chargeCounterMah, currentMa)
    return effectiveRate to etaLabel
  }

  private fun readDesignBatteryCapacityMah(): Int {
    val fromSysfs =
      readKernelBatteryNodeMah("charge_full_design")
        .takeIf { it in 1000..25_000 }
        ?: readKernelBatteryNodeMah("energy_full_design").takeIf { it in 1000..25_000 }
    return fromSysfs ?: 0
  }

  private fun readKernelBatteryNodeMah(nodeName: String): Int {
    val paths =
      listOf(
        "/sys/class/power_supply/battery/$nodeName",
        "/sys/class/power_supply/bms/$nodeName",
      )
    for (p in paths) {
      val f = File(p)
      if (!runCatching { f.canRead() }.getOrDefault(false)) continue
      val raw = runCatching { f.readText().trim().toLongOrNull() }.getOrNull() ?: continue
      val mah = BatteryTelemetryMath.normalizeKernelCapacityToMah(raw)
      if (mah > 0) return mah
    }
    return 0
  }

  private fun readCoreFreqMhz(coreIndex: Int, fileName: String): Long {
    if (!canReadCpuFreqNodes) return 0L
    return try {
      File("/sys/devices/system/cpu/cpu$coreIndex/cpufreq/$fileName")
        .readText()
        .trim()
        .toLongOrNull()
        ?.div(1000L) ?: 0L
    } catch (_: Exception) {
      0L
    }
  }

  private fun readGovernor(coreIndex: Int): String {
    if (!canReadGovernorNode) return "Automático del kernel"
    return try {
      File("/sys/devices/system/cpu/cpu$coreIndex/cpufreq/scaling_governor").readText().trim()
    } catch (_: Exception) {
      "Automático del kernel"
    }
  }

  private fun readCpuHardwareName(): String =
    try {
      File("/proc/cpuinfo").useLines { lines ->
        lines
          .firstOrNull {
            it.startsWith("Hardware", ignoreCase = true) ||
              it.startsWith("model name", ignoreCase = true)
          }
          ?.substringAfter(":")
          ?.trim()
          .orEmpty()
      }
    } catch (_: Exception) {
      ""
    }

  private fun readSwapFromProcMemInfoMb(): Pair<Long, Long> =
    runCatching {
        var swapTotal = 0L
        var swapFree = 0L
        var found = 0
        File("/proc/meminfo").useLines { lines ->
          for (line in lines) {
            if (line.startsWith("SwapTotal:")) {
              swapTotal = line.trim().split(WHITESPACE_REGEX).getOrElse(1) { "0" }.toLongOrNull()?.div(1024L) ?: 0L
              found++
            } else if (line.startsWith("SwapFree:")) {
              swapFree = line.trim().split(WHITESPACE_REGEX).getOrElse(1) { "0" }.toLongOrNull()?.div(1024L) ?: 0L
              found++
            }
            if (found >= 2) break
          }
        }
        swapTotal to swapFree
      }
      .getOrDefault(0L to 0L)

  private fun resolveCommercialDeviceName(manufacturer: String): String {
    val userDeviceName =
      runCatching { Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME) }
        .getOrNull()
        .orEmpty()
        .trim()

    if (userDeviceName.isNotBlank() && !userDeviceName.equals(Build.MODEL, ignoreCase = true)) {
      return if (userDeviceName.startsWith(manufacturer, ignoreCase = true)) userDeviceName
      else "$manufacturer $userDeviceName"
    }

    val knownMarketing = KNOWN_MODEL_NAMES[Build.MODEL.trim().uppercase()]
    if (knownMarketing != null) {
      return if (knownMarketing.startsWith(manufacturer, ignoreCase = true)) knownMarketing
      else "$manufacturer $knownMarketing"
    }

    return "$manufacturer ${Build.MODEL}".trim()
  }

  companion object {
    private const val STORAGE_REFRESH_INTERVAL_MS = 12_000L
    private val WHITESPACE_REGEX = Regex("\\s+")
    private val KNOWN_MODEL_NAMES =
      mapOf(
        "M2101K6R" to "Redmi Note 10 Pro",
        "M2101K6G" to "Redmi Note 10 Pro",
        "M2101K6P" to "Redmi Note 10 Pro",
      )

    fun normalizeBatteryCurrentToMa(rawValue: Int): Int =
      BatteryTelemetryMath.normalizeBatteryCurrentToMa(rawValue)

    fun estimateFullBatteryCapacityMah(chargeCounterMah: Int, batteryPercent: Int): Int =
      BatteryTelemetryMath.estimateFullBatteryCapacityMah(chargeCounterMah, batteryPercent)

    fun estimateInstantBatteryRatePerHour(
      isCharging: Boolean,
      currentMa: Int,
      estimatedFullMah: Int,
    ): Float? =
      BatteryTelemetryMath.estimateInstantBatteryRatePerHour(isCharging, currentMa, estimatedFullMah)

    fun calculateBatteryEtaLabel(
      batteryPercent: Int,
      isCharging: Boolean,
      ratePercentPerHour: Float?,
      chargeCounterMah: Int = 0,
      currentMa: Int = 0,
    ): String =
      BatteryTelemetryMath.calculateBatteryEtaLabel(
        batteryPercent,
        isCharging,
        ratePercentPerHour,
        chargeCounterMah,
        currentMa,
      )

    fun calculateFrequencyLoadPercent(
      currentMhz: List<Long>,
      minMhz: List<Long>,
      maxMhz: List<Long>,
    ): Float = BatteryTelemetryMath.calculateFrequencyLoadPercent(currentMhz, minMhz, maxMhz)
  }
}
