package com.nexttools.app.data.hardware

import com.nexttools.app.data.governance.UadSafetyCatalog
import com.nexttools.app.domain.model.BackgroundWakeupItem
import com.nexttools.app.domain.model.BatteryDrainerItem
import com.nexttools.app.domain.model.CpuCoreSnapshot
import com.nexttools.app.domain.model.DeepSleepStats
import com.nexttools.app.domain.model.HardwareSnapshot
import com.nexttools.app.domain.model.PowerDrainSeverity
import com.nexttools.app.domain.model.WakeupSourceKind
import java.util.Locale

/**
 * Funciones matemáticas y parsers puros para el motor de consumo eléctrico y reposo profundo.
 * Mantiene [PowerConsumptionMonitorEngine] modularizado y muy por debajo del límite de Detekt (`<= 450`).
 */
internal object PowerConsumptionMathAndParsers {

  private const val MAX_MERGED_ITEMS = 12

  private val WAKELOCK_HEADER_REGEX =
    Regex(
      "(PARTIAL_WAKE_LOCK|FULL_WAKE_LOCK|SCREEN_DIM_WAKE_LOCK|SCREEN_BRIGHT_WAKE_LOCK|" +
        "PROXIMITY_SCREEN_OFF_WAKE_LOCK|DOZE_WAKE_LOCK)\\s+'([^']*)'",
      RegexOption.IGNORE_CASE,
    )
  private val PKG_ATTR_REGEX = Regex("\\bpkg=([a-zA-Z0-9_.]+)")
  private val PACKAGE_FALLBACK_REGEX = Regex("\\b([a-z][a-z0-9_]*\\.[a-z][a-z0-9_]*(?:\\.[a-z0-9_]+)*)\\b")

  fun calculateDeepSleepStats(elapsedRealtimeMs: Long, uptimeMs: Long): DeepSleepStats {
    val safeTotalMs = elapsedRealtimeMs.coerceAtLeast(0L)
    val safeAwakeMs = uptimeMs.coerceIn(0L, safeTotalMs)
    val deepSleepMs = (safeTotalMs - safeAwakeMs).coerceAtLeast(0L)
    val ratioPct =
      if (safeTotalMs > 0L) ((deepSleepMs * 100L) / safeTotalMs).toInt().coerceIn(0, 100)
      else 0
    return DeepSleepStats(
      totalMinutes = safeTotalMs / 60_000L,
      deepSleepMinutes = deepSleepMs / 60_000L,
      awakeMinutes = safeAwakeMs / 60_000L,
      deepSleepPercent = ratioPct,
    )
  }

  fun buildCpuCoreSnapshots(
    currentMhz: List<Long>,
    maxMhz: List<Long>,
  ): List<CpuCoreSnapshot> {
    val coreCount = maxOf(currentMhz.size, maxMhz.size)
    if (coreCount == 0) return emptyList()
    val distinctMax = maxMhz.filter { it > 0L }.distinct().sorted()

    return (0 until coreCount).map { idx ->
      val cur = currentMhz.getOrElse(idx) { 0L }.coerceAtLeast(0L)
      val max = maxMhz.getOrElse(idx) { 0L }.coerceAtLeast(0L)
      val pct = if (max > 0L && cur > 0L) ((cur.toFloat() / max.toFloat()) * 100f).coerceIn(0f, 100f) else 0f
      val cluster =
        when {
          distinctMax.size <= 1 -> "Núcleo general"
          distinctMax.size == 2 -> if (max == distinctMax.first()) "Eficiencia" else "Rendimiento"
          max == distinctMax.first() -> "Eficiencia"
          max == distinctMax.last() -> "Principal"
          else -> "Rendimiento"
        }
      CpuCoreSnapshot(idx, cur, max, pct, cluster)
    }
  }

  fun parseDumpsysPowerWakelocks(
    powerDump: String,
    ownPackageName: String,
    appLabelResolver: (String) -> String,
  ): List<BackgroundWakeupItem> {
    if (powerDump.isBlank()) return emptyList()
    val countsByPkg = LinkedHashMap<String, Pair<Int, String>>()

    powerDump.lineSequence().forEach { line ->
      val header = WAKELOCK_HEADER_REGEX.find(line) ?: return@forEach
      val lockType = header.groupValues.getOrElse(1) { "" }.uppercase(Locale.ROOT)
      val tag = header.groupValues.getOrElse(2) { "" }
      val explicitPkg = PKG_ATTR_REGEX.find(line)?.groupValues?.getOrNull(1).orEmpty()
      val inferredPkg =
        explicitPkg.ifBlank {
          PACKAGE_FALLBACK_REGEX.find(tag)?.groupValues?.getOrNull(1)
            ?: PACKAGE_FALLBACK_REGEX.find(line)?.groupValues?.getOrNull(1).orEmpty()
        }
      if (inferredPkg.isBlank() || inferredPkg == ownPackageName || inferredPkg == "android") return@forEach
      val prev = countsByPkg[inferredPkg]
      val nextCount = (prev?.first ?: 0) + 1
      countsByPkg[inferredPkg] = nextCount to lockType
    }

    return countsByPkg.entries
      .sortedByDescending { it.value.first }
      .map { (pkg, info) ->
        val (count, lockType) = info
        val keepsScreenOn = lockType.contains("FULL") || lockType.contains("SCREEN")
        val impact =
          if (keepsScreenOn) "Mantiene pantalla y procesador encendidos en este momento."
          else "Mantiene el procesador despierto aunque apagues la pantalla."
        BackgroundWakeupItem(
          appName = appLabelResolver(pkg),
          packageName = pkg,
          sourceKind = WakeupSourceKind.ACTIVE_WAKELOCK,
          countOrDurationLabel = if (count == 1) "1 bloqueo activo ahora" else "$count bloqueos activos ahora",
          severity = if (count >= 2 || keepsScreenOn) PowerDrainSeverity.ALTO else PowerDrainSeverity.MODERADO,
          impactSummary = impact,
          canRestrictOrStop = UadSafetyCatalog.isPackageSafeToTrim(pkg, ownPackageName),
        )
      }
  }

  fun convertAlarmDrainersToWakeupItems(
    drainers: List<BatteryDrainerItem>,
    ownPackageName: String,
    appLabelResolver: (String) -> String,
  ): List<BackgroundWakeupItem> =
    drainers
      .filter { it.packageName.isNotBlank() && it.packageName != ownPackageName }
      .map { item ->
        val severity =
          when {
            item.wakeupsCount >= 50 -> PowerDrainSeverity.ALTO
            item.wakeupsCount >= 15 -> PowerDrainSeverity.MODERADO
            else -> PowerDrainSeverity.NORMAL
          }
        val impact =
          when (severity) {
            PowerDrainSeverity.ALTO -> "Despierta el teléfono con demasiada frecuencia cuando está guardado."
            PowerDrainSeverity.MODERADO -> "Se activa varias veces en segundo plano mientras descansa el equipo."
            PowerDrainSeverity.NORMAL -> "Activaciones ocasionales de sincronización."
          }
        BackgroundWakeupItem(
          appName = appLabelResolver(item.packageName),
          packageName = item.packageName,
          sourceKind = WakeupSourceKind.ALARM_WAKEUP,
          countOrDurationLabel = "${item.wakeupsCount} activaciones en reposo",
          severity = severity,
          impactSummary = impact,
          canRestrictOrStop = UadSafetyCatalog.isPackageSafeToTrim(item.packageName, ownPackageName),
        )
      }

  fun mergeBackgroundActivity(
    activeWakelocks: List<BackgroundWakeupItem>,
    alarmWakeups: List<BackgroundWakeupItem>,
    recentUsage: List<BackgroundWakeupItem>,
  ): List<BackgroundWakeupItem> {
    val byPackage = LinkedHashMap<String, BackgroundWakeupItem>()
    (activeWakelocks + alarmWakeups + recentUsage).forEach { candidate ->
      val existing = byPackage[candidate.packageName]
      if (existing == null || candidate.severity.ordinal > existing.severity.ordinal) {
        byPackage[candidate.packageName] = candidate
      }
    }
    return byPackage.values
      .sortedWith(
        compareByDescending<BackgroundWakeupItem> { it.sourceKind == WakeupSourceKind.ACTIVE_WAKELOCK }
          .thenByDescending { it.severity.ordinal }
          .thenBy { it.appName.lowercase(Locale.ROOT) },
      )
      .take(MAX_MERGED_ITEMS)
  }

  fun evaluateDrainVerdict(
    snapshot: HardwareSnapshot,
    deepSleep: DeepSleepStats,
    activeWakelocksCount: Int,
    highDrainAppsCount: Int,
    isPowerSaveMode: Boolean,
  ): Triple<String, PowerDrainSeverity, List<String>> {
    val recs = mutableListOf<String>()
    val highWattsDrain = !snapshot.batteryCharging && snapshot.batteryPowerWatts >= 4.5f
    val warmBattery = snapshot.batteryTempCelsius >= 39.5f
    val highCpu = snapshot.estimatedCpuLoadPercent >= 75f
    val lowDeepSleep = deepSleep.totalMinutes >= 30L && deepSleep.deepSleepPercent < 35

    if (activeWakelocksCount > 0) {
      recs.add("Hay $activeWakelocksCount bloqueo(s) impidiendo que el equipo descanse: revisa la pestaña Segundo plano.")
    }
    if (lowDeepSleep) {
      recs.add("Tu teléfono solo descansó ${deepSleep.deepSleepPercent} % del tiempo: limita apps que no necesites en segundo plano.")
    }
    if (highWattsDrain) {
      val wattsTxt = String.format(Locale.getDefault(), "%.1f W", snapshot.batteryPowerWatts)
      recs.add("Consumo actual alto ($wattsTxt): baja un poco el brillo o cierra tareas pesadas.")
    }
    if (warmBattery) {
      val tempTxt = String.format(Locale.getDefault(), "%.1f °C", snapshot.batteryTempCelsius)
      recs.add("Batería tibia ($tempTxt): el calor acelera la descarga y el desgaste.")
    }
    if (highCpu) {
      recs.add("El procesador está exigido (${snapshot.estimatedCpuLoadPercent.toInt()} %): detén apps pesadas para recuperar autonomía.")
    }
    if (!isPowerSaveMode && (highWattsDrain || lowDeepSleep || snapshot.batteryPercent in 1..25)) {
      recs.add("Activar el Ahorro de batería de Android reduce sincronizaciones y alarga varias horas la carga.")
    }
    if (recs.isEmpty()) {
      recs.add("Tu consumo está equilibrado y el teléfono entra en reposo de forma saludable.")
    }
    val highSeverity = activeWakelocksCount >= 2 || highDrainAppsCount >= 2 || warmBattery
    val moderateWakeup = activeWakelocksCount == 1 || highDrainAppsCount == 1 || lowDeepSleep
    val severity =
      when {
        highSeverity || (highWattsDrain && highCpu) -> PowerDrainSeverity.ALTO
        moderateWakeup || highWattsDrain || highCpu -> PowerDrainSeverity.MODERADO
        else -> PowerDrainSeverity.NORMAL
      }
    val verdict =
      when (severity) {
        PowerDrainSeverity.ALTO -> "Consumo elevado detectado"
        PowerDrainSeverity.MODERADO -> "Actividad moderada en segundo plano"
        PowerDrainSeverity.NORMAL -> "Consumo estable y saludable"
      }
    return Triple(verdict, severity, recs)
  }
}
