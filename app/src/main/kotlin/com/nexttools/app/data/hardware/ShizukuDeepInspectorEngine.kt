package com.nexttools.app.data.hardware

import com.nexttools.app.core.execution.ResourceBudget
import com.nexttools.app.core.privilege.ShizukuPrivilegeBridge
import com.nexttools.app.data.privilege.RootPowerBackend
import com.nexttools.app.domain.model.ShizukuBatteryDrainApp
import com.nexttools.app.domain.model.ShizukuCpuConsumerItem
import com.nexttools.app.domain.model.ShizukuDeepSystemReport
import com.nexttools.app.domain.model.ShizukuProcessRamItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Motor de inspección profunda de procesos y consumo (Nivel 2 Shizuku o respaldo Nivel 3 Root en solo lectura):
 * consulta procesos reales con mayor memoria RAM (`dumpsys meminfo`), consumo real de CPU
 * (`dumpsys cpuinfo`) y tiempo de pantalla / drenaje estimado por app (`dumpsys batterystats --checkin`).
 */
class ShizukuDeepInspectorEngine(
  private val shizukuBridge: ShizukuPrivilegeBridge,
  private val rootPowerBackend: RootPowerBackend? = null,
  private val budgetProvider: () -> ResourceBudget = { ResourceBudget.normal() },
) {

  suspend fun runDeepSystemAudit(): ShizukuDeepSystemReport =
    withContext(Dispatchers.IO) {
      if (!budgetProvider().allowHeavyTasks) {
        return@withContext ShizukuDeepSystemReport(
          availableViaShizuku = false,
          statusMessage = "Auditoría profunda en pausa para cuidar tu equipo por memoria o calor.",
        )
      }
      val useShizuku = shizukuBridge.isShizukuReady()
      val activeRoot =
        if (!useShizuku) {
          rootPowerBackend?.takeIf { it.status.value.isPowerBuild && it.status.value.rootGranted }
        } else {
          null
        }
      if (!useShizuku && activeRoot == null) {
        return@withContext ShizukuDeepSystemReport(
          availableViaShizuku = false,
          statusMessage = "Autoriza Shizuku o verifica Root para consultar procesos reales de RAM, CPU y pantalla encendida.",
        )
      }

      val channelLabel = if (useShizuku) "Shizuku" else "Root (uid 0)"
      suspend fun readDump(args: Array<String>): Pair<Boolean, String>? =
        withTimeoutOrNull(PROBE_TIMEOUT_MS) {
          if (useShizuku) {
            shizukuBridge.executeSafe(args)
          } else {
            checkNotNull(activeRoot).readPrivilegedDumpsys(args)
          }
        }

      val memDump = readDump(arrayOf("dumpsys", "meminfo"))?.takeIf { it.first }?.second.orEmpty()
      val cpuDump = readDump(arrayOf("dumpsys", "cpuinfo"))?.takeIf { it.first }?.second.orEmpty()
      val checkinDump = readDump(arrayOf("dumpsys", "batterystats", "--checkin"))?.takeIf { it.first }?.second.orEmpty()

      if (memDump.isBlank() && cpuDump.isBlank() && checkinDump.isBlank()) {
        return@withContext ShizukuDeepSystemReport(
          availableViaShizuku = false,
          statusMessage = "$channelLabel no devolvió lecturas de procesos en este equipo.",
        )
      }

      val report =
        parseDeepOutputs(
          memInfoDump = memDump,
          cpuInfoDump = cpuDump,
          batteryCheckinDump = checkinDump,
        )
      report.copy(statusMessage = "${report.statusMessage} ($channelLabel)")
    }

  companion object {
    private const val PROBE_TIMEOUT_MS = 7_000L
    private const val MAX_ITEMS = 8

    private val MEMINFO_PSS_LINE_REGEX =
      Regex("""^\s*([0-9][0-9,\.]+)\s*K:\s+([a-zA-Z0-9._:/-]+)""")
    private val MEMINFO_TOTAL_RAM_REGEX =
      Regex("""Total RAM:\s*([0-9][0-9,\.]+)\s*K""", RegexOption.IGNORE_CASE)
    private val MEMINFO_FREE_RAM_REGEX =
      Regex("""Free RAM:\s*([0-9][0-9,\.]+)\s*K""", RegexOption.IGNORE_CASE)
    private val CPUINFO_PROC_REGEX =
      Regex("""^\s*([0-9]+(?:\.[0-9]+)?)%\s+\d+/([^:\s]+):""")
    private val CPUINFO_TOTAL_REGEX =
      Regex("""^([0-9]+(?:\.[0-9]+)?)%\s+TOTAL:""", RegexOption.IGNORE_CASE)

    /**
     * Analiza de forma determinista y segura las salidas de `dumpsys meminfo`, `dumpsys cpuinfo`
     * y `dumpsys batterystats --checkin`.
     */
    fun parseDeepOutputs(
      memInfoDump: String,
      cpuInfoDump: String,
      batteryCheckinDump: String,
    ): ShizukuDeepSystemReport {
      val (totalRamMb, freeRamMb, ramItems) = parseMemInfo(memInfoDump)
      val (totalCpuPct, cpuItems) = parseCpuInfo(cpuInfoDump)
      val (screenOnMinutes, drainItems) = parseBatteryCheckin(batteryCheckinDump)

      val highlights = buildList {
        if (ramItems.isNotEmpty()) add("${ramItems.size} procesos RAM")
        if (cpuItems.isNotEmpty()) add("${cpuItems.size} procesos CPU")
        if (screenOnMinutes != null) add("pantalla ${formatMinutesHuman(screenOnMinutes)}")
      }
      val status =
        if (highlights.isEmpty()) {
          "Lectura completada sin procesos destacados en este instante."
        } else {
          "Auditoría avanzada completada: ${highlights.joinToString(" • ")}."
        }

      return ShizukuDeepSystemReport(
        availableViaShizuku = true,
        screenOnTimeMinutes = screenOnMinutes,
        totalRamMb = totalRamMb,
        freeRamMb = freeRamMb,
        cpuLoadTotalPercent = totalCpuPct,
        topRamProcesses = ramItems,
        topCpuProcesses = cpuItems,
        topBatteryApps = drainItems,
        statusMessage = status,
      )
    }

    internal fun parseMemInfo(dump: String): Triple<Long?, Long?, List<ShizukuProcessRamItem>> {
      if (dump.isBlank()) return Triple(null, null, emptyList())
      var totalMb: Long? = null
      var freeMb: Long? = null
      var inPssByProcess = false
      val seen = LinkedHashMap<String, Float>()

      dump.lineSequence().forEach { line ->
        val trimmed = line.trim()
        if (trimmed.startsWith("Total PSS by process:", ignoreCase = true)) {
          inPssByProcess = true
          return@forEach
        }
        if (inPssByProcess && trimmed.startsWith("Total PSS by", ignoreCase = true)) {
          inPssByProcess = false
        }

        if (totalMb == null) {
          MEMINFO_TOTAL_RAM_REGEX.find(trimmed)?.groupValues?.getOrNull(1)?.let { kbText ->
            parseNumberKbToMb(kbText)?.let { totalMb = it }
          }
        }
        if (freeMb == null) {
          MEMINFO_FREE_RAM_REGEX.find(trimmed)?.groupValues?.getOrNull(1)?.let { kbText ->
            parseNumberKbToMb(kbText)?.let { freeMb = it }
          }
        }

        if (inPssByProcess) {
          val match = MEMINFO_PSS_LINE_REGEX.find(line) ?: return@forEach
          val kb = parseCleanLong(match.groupValues[1]) ?: return@forEach
          val proc = match.groupValues[2].trim()
          if (proc.isNotBlank() && kb > 0L) {
            val mb = kb / 1024f
            val prev = seen[proc]
            if (prev == null || mb > prev) seen[proc] = mb
          }
        }
      }

      val top =
        seen.entries
          .sortedByDescending { it.value }
          .take(MAX_ITEMS)
          .map { ShizukuProcessRamItem(processName = it.key, pssMb = it.value) }
      return Triple(totalMb, freeMb, top)
    }

    internal fun parseCpuInfo(dump: String): Pair<Float?, List<ShizukuCpuConsumerItem>> {
      if (dump.isBlank()) return null to emptyList()
      var totalPct: Float? = null
      val items = mutableListOf<ShizukuCpuConsumerItem>()

      dump.lineSequence().forEach { line ->
        val trimmed = line.trim()
        CPUINFO_TOTAL_REGEX.find(trimmed)?.groupValues?.getOrNull(1)?.toFloatOrNull()?.let {
          totalPct = it.coerceIn(0f, 800f)
        }
        val procMatch = CPUINFO_PROC_REGEX.find(line) ?: return@forEach
        val pct = procMatch.groupValues[1].toFloatOrNull() ?: return@forEach
        val proc = procMatch.groupValues[2].trim()
        if (proc.isNotBlank() && pct >= 0.1f) {
          items.add(ShizukuCpuConsumerItem(processName = proc, cpuPercent = pct))
        }
      }

      val top =
        items
          .groupBy { it.processName }
          .map { (name, group) -> ShizukuCpuConsumerItem(name, group.sumOf { it.cpuPercent.toDouble() }.toFloat()) }
          .sortedByDescending { it.cpuPercent }
          .take(MAX_ITEMS)
      return totalPct to top
    }

    /**
     * Extrae tiempo de pantalla encendida (`m` -> `screenOnTimeMs`) y consumo estimado por UID (`pwi`)
     * del formato CSV compacto `dumpsys batterystats --checkin`.
     */
    internal fun parseBatteryCheckin(dump: String): Pair<Long?, List<ShizukuBatteryDrainApp>> {
      if (dump.isBlank()) return null to emptyList()
      var screenOnMinutes: Long? = null
      val uidToPkg = HashMap<String, String>()
      val uidToMahSinceCharge = LinkedHashMap<String, Float>()
      val uidToMahFallback = LinkedHashMap<String, Float>()

      dump.lineSequence().forEach { rawLine ->
        val cols = rawLine.trim().split(',')
        if (cols.size < 6) return@forEach
        val uid = cols[1]
        val aggType = cols[2]
        val section = cols[3]
        when (section) {
          "uid" -> {
            // Formato: 9,0,i,uid,10214,com.example.app
            val targetUid = cols.getOrNull(4).orEmpty()
            val pkg = cols.getOrNull(5).orEmpty()
            if (targetUid.isNotBlank() && pkg.isNotBlank() && !uidToPkg.containsKey(targetUid)) {
              uidToPkg[targetUid] = pkg
            }
          }
          "m" -> {
            // Formato: 9,0,l,m,screenOnTimeMs,...
            if (aggType == "l" || screenOnMinutes == null) {
              val ms = cols.getOrNull(4)?.toLongOrNull()
              if (ms != null && ms >= 0L) {
                screenOnMinutes = ms / 60_000L
              }
            }
          }
          "pwi" -> {
            // Formato: 9,10214,l,pwi,uid,124.5,... (evita sumar filas 'l' y 'u' duplicadas)
            val itemType = cols.getOrNull(4).orEmpty()
            val mah = cols.getOrNull(5)?.toFloatOrNull()
            if (itemType == "uid" && mah != null && mah >= 1.0f) {
              if (aggType == "l") {
                uidToMahSinceCharge[uid] = (uidToMahSinceCharge[uid] ?: 0f) + mah
              } else if (aggType == "u") {
                uidToMahFallback[uid] = (uidToMahFallback[uid] ?: 0f) + mah
              }
            }
          }
        }
      }

      val selectedMah = if (uidToMahSinceCharge.isNotEmpty()) uidToMahSinceCharge else uidToMahFallback
      val topApps =
        selectedMah.entries
          .sortedByDescending { it.value }
          .take(MAX_ITEMS)
          .map { (uid, mah) ->
            val pkg = uidToPkg[uid] ?: "Servicio UID $uid"
            ShizukuBatteryDrainApp(uidLabel = uid, appLabel = pkg, estimatedMah = mah)
          }
      return screenOnMinutes to topApps
    }

    fun formatMinutesHuman(totalMinutes: Long): String {
      val safe = totalMinutes.coerceAtLeast(0L)
      val hours = safe / 60L
      val mins = safe % 60L
      return if (hours > 0L) "${hours} h ${mins} min" else "${mins} min"
    }

    private fun parseNumberKbToMb(text: String): Long? = parseCleanLong(text)?.div(1024L)

    private fun parseCleanLong(text: String): Long? =
      text.replace(",", "").replace(".", "").trim().toLongOrNull()
  }
}
