package com.nexttools.app.data.hardware

import android.content.Context
import androidx.compose.runtime.Immutable
import com.nexttools.app.domain.model.HardwareSnapshot
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Muestra compacta y persistente de salud de batería para tendencias históricas de 7 y 30 días.
 */
@Immutable
data class BatteryHistorySample(
  val timestampMs: Long,
  val percent: Int,
  val tempCelsius: Float,
  val voltageMv: Int,
  val charging: Boolean,
  val estimatedFullMah: Int = 0,
  val cycleCount: Int? = null,
)

/**
 * Resumen analítico de una ventana histórica de batería (7 o 30 días) en lenguaje cotidiano.
 */
@Immutable
data class BatteryTrendWindowSummary(
  val windowDays: Int,
  val sampleCount: Int,
  val coveredDays: Int,
  val avgTempCelsius: Float?,
  val peakTempCelsius: Float?,
  val overheatEvents: Int,
  val chargeSessions: Int,
  val minPercent: Int?,
  val maxPercent: Int?,
  val latestEstimatedMah: Int?,
  val healthTrendVerdict: String,
  val tempSeries: List<Float>,
  val levelSeries: List<Float>,
)

/**
 * Repositorio 100 % offline de historial persistente de batería a 7 y 30 días sin drenaje en segundo plano.
 *
 * Persiste un buffer acotado en `filesDir/battery_history_v1.tsv` mediante escritura atómica
 * (`.tmp` → `renameTo`) con retención automática de 30 días (máximo 720 muestras) y deduplicación
 * inteligente (registra cada 30 minutos o ante cambios relevantes de carga/temperatura).
 */
class BatteryHistoryRepository(private val context: Context) {

  private val mutex = Mutex()
  @Volatile private var loadedFromDisk = false

  private val _samples = MutableStateFlow<List<BatteryHistorySample>>(emptyList())
  val samples: StateFlow<List<BatteryHistorySample>> = _samples.asStateFlow()

  private val historyFile: File
    get() = File(context.filesDir, HISTORY_FILE_NAME)

  /** Carga las muestras almacenadas desde disco una sola vez en `Dispatchers.IO`. */
  suspend fun ensureLoaded() {
    if (loadedFromDisk) return
    withContext(Dispatchers.IO) {
      mutex.withLock {
        if (loadedFromDisk) return@withLock
        val loaded =
          runCatching {
            val file = historyFile
            if (!file.exists()) emptyList() else parseSamples(file.readText(Charsets.UTF_8))
          }.getOrDefault(emptyList())
        val pruned = pruneOldSamples(loaded, System.currentTimeMillis(), MAX_RETENTION_DAYS, MAX_RETAINED_SAMPLES)
        _samples.value = pruned
        loadedFromDisk = true
      }
    }
  }

  /**
   * Registra una muestra desde la telemetría en vivo si cumple el umbral de tiempo o delta,
   * o de forma inmediata cuando [force] es `true`.
   */
  suspend fun recordFromSnapshot(
    snapshot: HardwareSnapshot,
    force: Boolean = false,
    nowMs: Long = System.currentTimeMillis(),
  ): Boolean {
    if (snapshot.batteryPercent !in 0..100) return false
    ensureLoaded()
    val candidate =
      BatteryHistorySample(
        timestampMs = nowMs,
        percent = snapshot.batteryPercent,
        tempCelsius = snapshot.batteryTempCelsius.takeIf { it.isFinite() && it in 0f..90f } ?: 0f,
        voltageMv = snapshot.batteryVoltageMv.coerceIn(0, 20_000),
        charging = snapshot.batteryCharging,
        estimatedFullMah = snapshot.batteryEstimatedFullMah.coerceIn(0, 30_000),
        cycleCount = snapshot.batteryCycleCount?.takeIf { it >= 0 },
      )
    return withContext(Dispatchers.IO) {
      mutex.withLock {
        val current = _samples.value
        val last = current.lastOrNull()
        if (!force && !shouldRecordSample(last, candidate, DEFAULT_MIN_INTERVAL_MS)) {
          return@withLock false
        }
        val next = appendAndPrune(current, candidate, MAX_RETENTION_DAYS, MAX_RETAINED_SAMPLES)
        if (!writeAtomically(next)) return@withLock false
        _samples.value = next
        true
      }
    }
  }

  /** Borra el historial local de batería bajo solicitud explícita del usuario. */
  suspend fun clearHistory() {
    withContext(Dispatchers.IO) {
      mutex.withLock {
        runCatching { if (historyFile.exists()) historyFile.delete() }
        _samples.value = emptyList()
        loadedFromDisk = true
      }
    }
  }

  private fun writeAtomically(list: List<BatteryHistorySample>): Boolean =
    runCatching {
      val target = historyFile
      val payload = serializeSamples(list)
      val temp = File(target.parentFile, "$HISTORY_FILE_NAME.tmp")
      temp.writeText(payload, Charsets.UTF_8)
      if (!temp.renameTo(target)) {
        target.writeText(payload, Charsets.UTF_8)
        temp.delete()
      }
      true
    }.getOrDefault(false)

  companion object {
    private const val HISTORY_FILE_NAME = "battery_history_v1.tsv"
    const val MAX_RETENTION_DAYS = 30
    const val MAX_RETAINED_SAMPLES = 720
    const val DEFAULT_MIN_INTERVAL_MS = 30L * 60L * 1000L
    const val OVERHEAT_THRESHOLD_C = 41.0f
    private const val DAY_MS = 24L * 60L * 60L * 1000L
    private const val MAX_SERIES_POINTS = 36

    /** Determina si conviene persistir [candidate] evitando escrituras redundantes en disco. */
    fun shouldRecordSample(
      last: BatteryHistorySample?,
      candidate: BatteryHistorySample,
      minIntervalMs: Long = DEFAULT_MIN_INTERVAL_MS,
    ): Boolean {
      if (last == null) return true
      val elapsed = candidate.timestampMs - last.timestampMs
      if (elapsed < 0L) return false
      if (elapsed >= minIntervalMs) return true
      val pctJump = abs(candidate.percent - last.percent) >= 5
      val tempJump =
        candidate.tempCelsius > 0f && last.tempCelsius > 0f &&
          abs(candidate.tempCelsius - last.tempCelsius) >= 3.0f
      val chargeToggled = candidate.charging != last.charging && elapsed >= 60_000L
      return pctJump || tempJump || chargeToggled
    }

    /** Agrega la muestra, ordena por tiempo y aplica ventana de retención y tope máximo. */
    fun appendAndPrune(
      existing: List<BatteryHistorySample>,
      candidate: BatteryHistorySample,
      retentionDays: Int = MAX_RETENTION_DAYS,
      maxEntries: Int = MAX_RETAINED_SAMPLES,
    ): List<BatteryHistorySample> =
      pruneOldSamples(existing + candidate, candidate.timestampMs, retentionDays, maxEntries)

    private fun pruneOldSamples(
      list: List<BatteryHistorySample>,
      referenceNowMs: Long,
      retentionDays: Int,
      maxEntries: Int,
    ): List<BatteryHistorySample> {
      val cutoffMs = referenceNowMs - (retentionDays.coerceAtLeast(1).toLong() * DAY_MS)
      return list
        .filter { it.timestampMs >= cutoffMs }
        .sortedBy { it.timestampMs }
        .takeLast(maxEntries.coerceAtLeast(1))
    }

    /** Calcula métricas diarias y series listas para graficar en ventanas de 7 o 30 días. */
    fun summarizeWindow(
      samples: List<BatteryHistorySample>,
      windowDays: Int,
      nowMs: Long = System.currentTimeMillis(),
    ): BatteryTrendWindowSummary {
      val safeDays = windowDays.coerceIn(1, MAX_RETENTION_DAYS)
      val cutoff = nowMs - (safeDays.toLong() * DAY_MS)
      val inWindow = samples.filter { it.timestampMs in cutoff..nowMs }.sortedBy { it.timestampMs }
      if (inWindow.isEmpty()) {
        return BatteryTrendWindowSummary(
          windowDays = safeDays,
          sampleCount = 0,
          coveredDays = 0,
          avgTempCelsius = null,
          peakTempCelsius = null,
          overheatEvents = 0,
          chargeSessions = 0,
          minPercent = null,
          maxPercent = null,
          latestEstimatedMah = null,
          healthTrendVerdict = "Aún sin registros en los últimos $safeDays días. Registra tu primera muestra.",
          tempSeries = emptyList(),
          levelSeries = emptyList(),
        )
      }

      val validTemps = inWindow.mapNotNull { it.tempCelsius.takeIf { t -> t > 5f && t < 85f } }
      val avgTemp = if (validTemps.isNotEmpty()) validTemps.average().toFloat() else null
      val peakTemp = validTemps.maxOrNull()
      val overheatEvents = validTemps.count { it >= OVERHEAT_THRESHOLD_C }
      val coveredDays = inWindow.map { it.timestampMs / DAY_MS }.distinct().size
      var chargeSessions = 0
      var prevCharging = false
      inWindow.forEachIndexed { idx, sample ->
        if (sample.charging && (idx == 0 || !prevCharging)) chargeSessions++
        prevCharging = sample.charging
      }
      val minPct = inWindow.minOf { it.percent }
      val maxPct = inWindow.maxOf { it.percent }
      val latestMah = inWindow.lastOrNull { it.estimatedFullMah > 500 }?.estimatedFullMah

      val verdict =
        when {
          overheatEvents >= 3 || (peakTemp != null && peakTemp >= 44f) ->
            "Calor frecuente en $safeDays días: evita usar el teléfono mientras carga rápida."
          (avgTemp != null && avgTemp >= 38f) || overheatEvents >= 1 ->
            "Temperatura algo elevada en momentos puntuales; conviene vigilar apps pesadas."
          inWindow.size < 3 ->
            "Historial inicial en marcha ($coveredDays día(s)). Se actualiza al usar NextTools."
          else ->
            "Tendencia térmica estable (${avgTemp?.roundToInt() ?: 32} °C promedio) en los últimos $safeDays días."
        }

      return BatteryTrendWindowSummary(
        windowDays = safeDays,
        sampleCount = inWindow.size,
        coveredDays = coveredDays,
        avgTempCelsius = avgTemp,
        peakTempCelsius = peakTemp,
        overheatEvents = overheatEvents,
        chargeSessions = chargeSessions,
        minPercent = minPct,
        maxPercent = maxPct,
        latestEstimatedMah = latestMah,
        healthTrendVerdict = verdict,
        tempSeries = downsampleFloats(validTemps, MAX_SERIES_POINTS),
        levelSeries = downsampleFloats(inWindow.map { it.percent.toFloat() }, MAX_SERIES_POINTS),
      )
    }

    /** Serializa las muestras en TSV compacto y seguro. */
    fun serializeSamples(samples: List<BatteryHistorySample>): String =
      buildString {
        samples.forEach { s ->
          append(s.timestampMs).append('\t')
          append(s.percent).append('\t')
          append(String.format(Locale.US, "%.1f", s.tempCelsius)).append('\t')
          append(s.voltageMv).append('\t')
          append(if (s.charging) '1' else '0').append('\t')
          append(s.estimatedFullMah).append('\t')
          append(s.cycleCount ?: -1).append('\n')
        }
      }

    /** Parsea líneas TSV ignorando de forma segura cualquier fila dañada o fuera de rango. */
    fun parseSamples(raw: String): List<BatteryHistorySample> {
      if (raw.isBlank()) return emptyList()
      val out = mutableListOf<BatteryHistorySample>()
      raw.lineSequence().forEach { line ->
        val parts = line.trim().split('\t')
        if (parts.size < 6) return@forEach
        val ts = parts[0].toLongOrNull() ?: return@forEach
        val pct = parts[1].toIntOrNull()?.takeIf { it in 0..100 } ?: return@forEach
        val temp = parts[2].toFloatOrNull()?.takeIf { it.isFinite() && it in 0f..90f } ?: return@forEach
        val mv = parts[3].toIntOrNull()?.coerceIn(0, 20_000) ?: 0
        val chg = parts[4] == "1"
        val mah = parts[5].toIntOrNull()?.coerceIn(0, 30_000) ?: 0
        val cycles = parts.getOrNull(6)?.toIntOrNull()?.takeIf { it >= 0 }
        out.add(BatteryHistorySample(ts, pct, temp, mv, chg, mah, cycles))
      }
      return out.sortedBy { it.timestampMs }
    }

    private fun downsampleFloats(values: List<Float>, maxPoints: Int): List<Float> {
      if (values.size <= maxPoints) return values
      val step = values.size.toDouble() / maxPoints.toDouble()
      return List(maxPoints) { idx ->
        val pos = (idx * step).toInt().coerceIn(0, values.lastIndex)
        values[pos]
      }
    }
  }
}
