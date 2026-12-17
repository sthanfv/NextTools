package com.nexttools.app.data.hardware

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.provider.Settings
import com.nexttools.app.core.execution.ResourceBudget
import com.nexttools.app.core.execution.ResourceBudgetGovernor
import com.nexttools.app.core.privilege.ShizukuPrivilegeBridge
import com.nexttools.app.data.governance.UadSafetyCatalog
import com.nexttools.app.domain.insights.HumanFriendlyLabels
import com.nexttools.app.domain.model.BackgroundWakeupItem
import com.nexttools.app.domain.model.BatteryDrainerItem
import com.nexttools.app.domain.model.CpuCoreSnapshot
import com.nexttools.app.domain.model.DeepSleepStats
import com.nexttools.app.domain.model.HardwareSnapshot
import com.nexttools.app.domain.model.PowerConsumptionReport
import com.nexttools.app.domain.model.PowerDrainSeverity
import com.nexttools.app.domain.model.WakeupSourceKind
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Motor dedicado de monitoreo de consumo de batería, bloqueos de reposo en segundo plano
 * y uso del procesador núcleo por núcleo.
 *
 * Opera en dos niveles con degradación transparente:
 * - Nivel 1 (100 % APIs públicas Android): reposo profundo real (`elapsedRealtime` vs `uptimeMillis`),
 *   carga y clústeres de CPU, ahorro de energía y actividad reciente vía `UsageStatsManager`.
 * - Nivel 2 (Shizuku opcional): lectura real de bloqueos activos (`dumpsys power`) y despertadores
 *   en reposo (`dumpsys alarm`), traducidos completamente a lenguaje cotidiano.
 */
class PowerConsumptionMonitorEngine(
  private val context: Context,
  private val shizukuBridge: ShizukuPrivilegeBridge,
  private val budgetProvider: () -> ResourceBudget = { ResourceBudget.normal() },
) {

  /**
   * Ejecuta una auditoría completa de consumo eléctrico, reposo profundo, actividad en segundo plano y CPU.
   */
  suspend fun runPowerAudit(snapshot: HardwareSnapshot): PowerConsumptionReport =
    withContext(Dispatchers.IO) {
      ResourceBudgetGovernor.cooperativeThrottleCheck(0, budgetProvider)

      val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
      val isPowerSave = runCatching { powerManager?.isPowerSaveMode ?: false }.getOrDefault(false)
      val deepSleep = calculateDeepSleepStats(SystemClock.elapsedRealtime(), SystemClock.uptimeMillis())
      val cpuCores = buildCpuCoreSnapshots(snapshot.coreFrequenciesMhz, snapshot.coreMaxFrequenciesMhz)
      val cpuProfile = HumanFriendlyLabels.describeCpuGovernor(snapshot.governor)

      val hasUsageAccess = hasUsageStatsPermission()
      val usageItems = if (hasUsageAccess) readRecentUsageActivity() else emptyList()

      var usedShizuku = false
      val shizukuWakelocks = mutableListOf<BackgroundWakeupItem>()
      val shizukuAlarms = mutableListOf<BackgroundWakeupItem>()

      if (shizukuBridge.isShizukuReady()) {
        ResourceBudgetGovernor.cooperativeThrottleCheck(1, budgetProvider)
        val powerDump = withTimeoutOrNull(SHIZUKU_PROBE_TIMEOUT_MS) { shizukuBridge.readDumpsysPower() } ?: (false to "")
        val alarmDump = withTimeoutOrNull(SHIZUKU_PROBE_TIMEOUT_MS) { shizukuBridge.readDumpsysAlarm() } ?: (false to "")
        if (powerDump.first || alarmDump.first) usedShizuku = true
        if (powerDump.first) {
          shizukuWakelocks.addAll(
            parseDumpsysPowerWakelocks(
              powerDump = powerDump.second,
              ownPackageName = context.packageName,
              appLabelResolver = ::resolveAppLabel,
            ),
          )
        }
        if (alarmDump.first) {
          val alarmDrainers = DeepBatteryDiagnosticsEngine.parseTopAlarmWakeupDrainers(alarmDump.second)
          shizukuAlarms.addAll(
            convertAlarmDrainersToWakeupItems(
              drainers = alarmDrainers,
              ownPackageName = context.packageName,
              appLabelResolver = ::resolveAppLabel,
            ),
          )
        }
      }

      val mergedItems = mergeBackgroundActivity(shizukuWakelocks, shizukuAlarms, usageItems)
      val activeWakelocksCount = shizukuWakelocks.size
      val (verdict, severity, recommendations) =
        evaluateDrainVerdict(
          snapshot = snapshot,
          deepSleep = deepSleep,
          activeWakelocksCount = activeWakelocksCount,
          highDrainAppsCount = mergedItems.count { it.severity == PowerDrainSeverity.ALTO },
          isPowerSaveMode = isPowerSave,
        )

      val statusNote =
        when {
          usedShizuku && mergedItems.isNotEmpty() ->
            "Auditoría completa lista: ${mergedItems.size} app(s) con actividad relevante en segundo plano."
          usedShizuku ->
            "Auditoría completa lista: no hay bloqueos activos ni apps despertando de más tu teléfono."
          hasUsageAccess && mergedItems.isNotEmpty() ->
            "Revisamos reposo, procesador y actividad reciente (${mergedItems.size} apps). Activa el modo avanzado para ver bloqueos de reposo en vivo."
          hasUsageAccess ->
            "Reposo y procesador analizados con normalidad. Activa el modo avanzado si quieres revisar bloqueos internos."
          else ->
            "Reposo y procesador analizados. Concede Acceso de Uso o activa el modo avanzado para identificar qué apps gastan en segundo plano."
        }

      PowerConsumptionReport(
        isAuditing = false,
        batteryDrainVerdict = verdict,
        drainSeverity = severity,
        deepSleepStats = deepSleep,
        isPowerSaveMode = isPowerSave,
        cpuOverallLoadPercent = snapshot.estimatedCpuLoadPercent,
        cpuProfileLabel = cpuProfile,
        cpuCores = cpuCores,
        wakeupItems = mergedItems,
        activeWakelocksCount = activeWakelocksCount,
        hasUsageAccessPermission = hasUsageAccess,
        usedShizukuDeepAudit = usedShizuku,
        recommendations = recommendations,
        auditStatusNote = statusNote,
        lastAuditedEpochMs = System.currentTimeMillis(),
      )
    }

  /**
   * Crea el Intent seguro hacia la pantalla oficial de Ahorro de batería de Android.
   */
  fun createBatterySaverSettingsIntent(): Intent =
    Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

  /**
   * Crea el Intent seguro hacia la lista oficial de optimización de batería por aplicación.
   */
  fun createBatteryOptimizationSettingsIntent(): Intent =
    Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

  @Suppress("DEPRECATION")
  private fun hasUsageStatsPermission(): Boolean =
    runCatching {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
        val mode =
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
          } else {
            appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
          }
        mode == AppOpsManager.MODE_ALLOWED
      }
      .getOrDefault(false)

  private fun readRecentUsageActivity(): List<BackgroundWakeupItem> =
    runCatching {
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return emptyList()
        val now = System.currentTimeMillis()
        val stats = usm.queryAndAggregateUsageStats(now - WINDOW_24H_MS, now).orEmpty().values
        val aggregatedMs = LinkedHashMap<String, Long>()
        stats.forEach { entry ->
          val pkg = entry.packageName.orEmpty()
          if (pkg.isBlank() || pkg == context.packageName || pkg == "android") return@forEach
          val totalMs = entry.totalTimeInForeground.coerceAtLeast(0L)
          if (totalMs >= MIN_REPORTABLE_USAGE_MS) {
            aggregatedMs[pkg] = (aggregatedMs[pkg] ?: 0L) + totalMs
          }
        }
        aggregatedMs.entries
          .sortedByDescending { it.value }
          .take(MAX_USAGE_ITEMS)
          .map { (pkg, totalMs) ->
            val minutes = (totalMs / 60_000L).coerceAtLeast(1L)
            val severity =
              when {
                minutes >= 90L -> PowerDrainSeverity.ALTO
                minutes >= 30L -> PowerDrainSeverity.MODERADO
                else -> PowerDrainSeverity.NORMAL
              }
            val durationText =
              if (minutes >= 60L) "${minutes / 60L} h ${minutes % 60L} min hoy"
              else "$minutes min de actividad hoy"
            val impact =
              when (severity) {
                PowerDrainSeverity.ALTO -> "Uso prolongado que eleva el consumo de batería y procesador."
                PowerDrainSeverity.MODERADO -> "Actividad frecuente durante las últimas 24 horas."
                PowerDrainSeverity.NORMAL -> "Actividad moderada dentro de lo esperado."
              }
            BackgroundWakeupItem(
              appName = resolveAppLabel(pkg),
              packageName = pkg,
              sourceKind = WakeupSourceKind.BACKGROUND_ACTIVITY,
              countOrDurationLabel = durationText,
              severity = severity,
              impactSummary = impact,
              canRestrictOrStop = UadSafetyCatalog.isPackageSafeToTrim(pkg, context.packageName),
            )
          }
      }
      .getOrDefault(emptyList())

  private fun resolveAppLabel(packageName: String): String =
    runCatching {
        val pm = context.packageManager
        val info = pm.getApplicationInfo(packageName, 0)
        pm.getApplicationLabel(info).toString().ifBlank { packageName }
      }
      .getOrDefault(packageName.substringAfterLast('.').replaceFirstChar { it.uppercase() })

  companion object {
    private const val WINDOW_24H_MS = 24L * 60L * 60L * 1000L
    private const val MIN_REPORTABLE_USAGE_MS = 3L * 60L * 1000L
    private const val SHIZUKU_PROBE_TIMEOUT_MS = 6_000L
    private const val MAX_USAGE_ITEMS = 8
    private const val MAX_MERGED_ITEMS = 12

    private val WAKELOCK_HEADER_REGEX =
      Regex(
        "(PARTIAL_WAKE_LOCK|FULL_WAKE_LOCK|SCREEN_DIM_WAKE_LOCK|SCREEN_BRIGHT_WAKE_LOCK|" +
          "PROXIMITY_SCREEN_OFF_WAKE_LOCK|DOZE_WAKE_LOCK)\\s+'([^']*)'",
        RegexOption.IGNORE_CASE,
      )
    private val PKG_ATTR_REGEX = Regex("\\bpkg=([a-zA-Z0-9_.]+)")
    private val PACKAGE_FALLBACK_REGEX = Regex("\\b([a-z][a-z0-9_]*\\.[a-z][a-z0-9_]*(?:\\.[a-z0-9_]+)*)\\b")

    /**
     * Calcula de forma pura y determinista cuánto tiempo descansó el teléfono en reposo profundo
     * comparando reloj total (`elapsedRealtimeMs`) contra tiempo despierto (`uptimeMs`).
     */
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

    /**
     * Construye el detalle por núcleo físico clasificando clústeres de Eficiencia, Rendimiento y Principal.
     */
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

    /**
     * Parsea bloqueos activos de reposo desde la salida de `dumpsys power` y los traduce a español natural.
     */
    fun parseDumpsysPowerWakelocks(
      powerDump: String,
      ownPackageName: String = "com.nexttools.app",
      appLabelResolver: (String) -> String = { pkg ->
        pkg.substringAfterLast('.').replaceFirstChar { it.uppercase() }
      },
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

    /**
     * Convierte drenadores de alarmas en reposo (`dumpsys alarm`) en elementos accionables para la UI.
     */
    fun convertAlarmDrainersToWakeupItems(
      drainers: List<BatteryDrainerItem>,
      ownPackageName: String = "com.nexttools.app",
      appLabelResolver: (String) -> String = { pkg ->
        pkg.substringAfterLast('.').replaceFirstChar { it.uppercase() }
      },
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

    /**
     * Combina bloqueos activos, activaciones en reposo y actividad reciente sin duplicar paquetes,
     * priorizando siempre las señales más urgentes primero.
     */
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

    /**
     * Evalúa el veredicto general de consumo energético y redacta recomendaciones claras en español.
     */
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
}
