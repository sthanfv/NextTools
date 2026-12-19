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
import com.nexttools.app.data.privilege.RootPowerBackend
import com.nexttools.app.domain.insights.HumanFriendlyLabels
import com.nexttools.app.domain.model.BackgroundWakeupItem
import com.nexttools.app.domain.model.BatteryDrainerItem
import com.nexttools.app.domain.model.CpuCoreSnapshot
import com.nexttools.app.domain.model.DeepSleepStats
import com.nexttools.app.domain.model.HardwareSnapshot
import com.nexttools.app.domain.model.PowerConsumptionReport
import com.nexttools.app.domain.model.PowerDrainSeverity
import com.nexttools.app.domain.model.WakeupSourceKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Motor dedicado de monitoreo de consumo de batería, bloqueos de reposo en segundo plano
 * y uso del procesador núcleo por núcleo.
 *
 * Opera en niveles progresivos con degradación transparente:
 * - Nivel 1 (100 % APIs públicas Android): reposo profundo real, CPU por núcleo y `UsageStatsManager`.
 * - Nivel 2 / 3 (Shizuku o Root en edición Power): lectura de `dumpsys power` y `dumpsys alarm`.
 */
class PowerConsumptionMonitorEngine(
  private val context: Context,
  private val shizukuBridge: ShizukuPrivilegeBridge,
  private val rootPowerBackend: RootPowerBackend? = null,
  private val budgetProvider: () -> ResourceBudget = { ResourceBudget.normal() },
) {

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

      val (usedPrivilegedAudit, wakelocks, alarms) = collectPrivilegedWakeupSignals()
      val mergedItems = mergeBackgroundActivity(wakelocks, alarms, usageItems)
      val activeWakelocksCount = wakelocks.size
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
          usedPrivilegedAudit && mergedItems.isNotEmpty() ->
            "Auditoría completa lista: ${mergedItems.size} app(s) con actividad relevante en segundo plano."
          usedPrivilegedAudit ->
            "Auditoría completa lista: no hay bloqueos activos ni apps despertando de más tu teléfono."
          hasUsageAccess && mergedItems.isNotEmpty() ->
            "Revisamos reposo, procesador y actividad reciente (${mergedItems.size} apps). Activa el modo avanzado para ver bloqueos en vivo."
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
        usedShizukuDeepAudit = usedPrivilegedAudit,
        recommendations = recommendations,
        auditStatusNote = statusNote,
        lastAuditedEpochMs = System.currentTimeMillis(),
      )
    }

  private suspend fun collectPrivilegedWakeupSignals():
    Triple<Boolean, List<BackgroundWakeupItem>, List<BackgroundWakeupItem>> {
    val (powerDump, alarmDump) = readPrivilegedDumps()
    if (!powerDump.first && !alarmDump.first) {
      return Triple(false, emptyList(), emptyList())
    }
    val wakelocks =
      if (powerDump.first) {
        parseDumpsysPowerWakelocks(powerDump.second, context.packageName, ::resolveAppLabel)
      } else {
        emptyList()
      }
    val alarms =
      if (alarmDump.first) {
        val alarmDrainers = DeepBatteryDiagnosticsEngine.parseTopAlarmWakeupDrainers(alarmDump.second)
        convertAlarmDrainersToWakeupItems(alarmDrainers, context.packageName, ::resolveAppLabel)
      } else {
        emptyList()
      }
    return Triple(true, wakelocks, alarms)
  }

  private suspend fun readPrivilegedDumps(): Pair<Pair<Boolean, String>, Pair<Boolean, String>> {
    if (shizukuBridge.isShizukuReady()) {
      ResourceBudgetGovernor.cooperativeThrottleCheck(1, budgetProvider)
      val power = withTimeoutOrNull(PRIVILEGED_PROBE_TIMEOUT_MS) { shizukuBridge.readDumpsysPower() } ?: (false to "")
      val alarm = withTimeoutOrNull(PRIVILEGED_PROBE_TIMEOUT_MS) { shizukuBridge.readDumpsysAlarm() } ?: (false to "")
      return power to alarm
    }
    val backend = activeRootAuditBackend()
    if (backend != null) {
      ResourceBudgetGovernor.cooperativeThrottleCheck(1, budgetProvider)
      val power =
        withTimeoutOrNull(PRIVILEGED_PROBE_TIMEOUT_MS) {
          backend.executeGovernanceCommand(arrayOf("dumpsys", "power"))
        } ?: (false to "")
      val alarm =
        withTimeoutOrNull(PRIVILEGED_PROBE_TIMEOUT_MS) {
          backend.executeGovernanceCommand(arrayOf("dumpsys", "alarm"))
        } ?: (false to "")
      return power to alarm
    }
    return (false to "") to (false to "")
  }

  private suspend fun activeRootAuditBackend(): RootPowerBackend? {
    val backend = rootPowerBackend ?: return null
    val current = backend.status.value
    if (!current.isPowerBuild) return null
    val granted = current.rootGranted || backend.refreshRootStatus().rootGranted
    return if (granted) backend else null
  }

  fun createBatterySaverSettingsIntent(): Intent =
    Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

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
          .map { (pkg, totalMs) -> buildUsageWakeupItem(pkg, totalMs) }
      }
      .getOrDefault(emptyList())

  private fun buildUsageWakeupItem(pkg: String, totalMs: Long): BackgroundWakeupItem {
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
    return BackgroundWakeupItem(
      appName = resolveAppLabel(pkg),
      packageName = pkg,
      sourceKind = WakeupSourceKind.BACKGROUND_ACTIVITY,
      countOrDurationLabel = durationText,
      severity = severity,
      impactSummary = impact,
      canRestrictOrStop = UadSafetyCatalog.isPackageSafeToTrim(pkg, context.packageName),
    )
  }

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
    private const val PRIVILEGED_PROBE_TIMEOUT_MS = 6_000L
    private const val MAX_USAGE_ITEMS = 8

    fun calculateDeepSleepStats(elapsedRealtimeMs: Long, uptimeMs: Long): DeepSleepStats =
      PowerConsumptionMathAndParsers.calculateDeepSleepStats(elapsedRealtimeMs, uptimeMs)

    fun buildCpuCoreSnapshots(currentMhz: List<Long>, maxMhz: List<Long>): List<CpuCoreSnapshot> =
      PowerConsumptionMathAndParsers.buildCpuCoreSnapshots(currentMhz, maxMhz)

    fun parseDumpsysPowerWakelocks(
      powerDump: String,
      ownPackageName: String = "com.nexttools.app",
      appLabelResolver: (String) -> String = { pkg ->
        pkg.substringAfterLast('.').replaceFirstChar { it.uppercase() }
      },
    ): List<BackgroundWakeupItem> =
      PowerConsumptionMathAndParsers.parseDumpsysPowerWakelocks(powerDump, ownPackageName, appLabelResolver)

    fun convertAlarmDrainersToWakeupItems(
      drainers: List<BatteryDrainerItem>,
      ownPackageName: String = "com.nexttools.app",
      appLabelResolver: (String) -> String = { pkg ->
        pkg.substringAfterLast('.').replaceFirstChar { it.uppercase() }
      },
    ): List<BackgroundWakeupItem> =
      PowerConsumptionMathAndParsers.convertAlarmDrainersToWakeupItems(drainers, ownPackageName, appLabelResolver)

    fun mergeBackgroundActivity(
      activeWakelocks: List<BackgroundWakeupItem>,
      alarmWakeups: List<BackgroundWakeupItem>,
      recentUsage: List<BackgroundWakeupItem>,
    ): List<BackgroundWakeupItem> =
      PowerConsumptionMathAndParsers.mergeBackgroundActivity(activeWakelocks, alarmWakeups, recentUsage)

    fun evaluateDrainVerdict(
      snapshot: HardwareSnapshot,
      deepSleep: DeepSleepStats,
      activeWakelocksCount: Int,
      highDrainAppsCount: Int,
      isPowerSaveMode: Boolean,
    ): Triple<String, PowerDrainSeverity, List<String>> =
      PowerConsumptionMathAndParsers.evaluateDrainVerdict(
        snapshot,
        deepSleep,
        activeWakelocksCount,
        highDrainAppsCount,
        isPowerSaveMode,
      )
  }
}
