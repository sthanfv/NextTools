package com.nexttools.app.data.hardware

import com.nexttools.app.core.privilege.ShizukuPrivilegeBridge
import com.nexttools.app.data.privilege.RootPowerBackend
import com.nexttools.app.domain.model.BatteryDrainerItem
import com.nexttools.app.domain.model.DeepBatteryReport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Motor de diagnóstico profundo de batería, ciclos y despertadores en reposo
 * (Capa 7 · Nivel 2 Shizuku o respaldo Nivel 3 Root en modo solo lectura).
 * Parsea `dumpsys battery` y `dumpsys alarm` con algoritmos puros y deterministas.
 */
class DeepBatteryDiagnosticsEngine(
  private val shizukuBridge: ShizukuPrivilegeBridge,
  private val rootPowerBackend: RootPowerBackend? = null,
) {

  /**
   * Ejecuta lectura profunda de batería y despertadores usando Shizuku (`uid 2000`) o Root (`uid 0`).
   */
  suspend fun runDeepBatteryAudit(fallbackDesignMah: Int = 0): DeepBatteryReport =
    withContext(Dispatchers.IO) {
      val useShizuku = shizukuBridge.isShizukuReady()
      val activeRoot =
        if (!useShizuku) {
          rootPowerBackend?.takeIf { it.status.value.isPowerBuild && it.status.value.rootGranted }
        } else {
          null
        }
      if (!useShizuku && activeRoot == null) {
        return@withContext DeepBatteryReport(
          availableViaShizuku = false,
          designCapacityMah = fallbackDesignMah.takeIf { it > 0 },
          statusMessage = "Activa Shizuku o verifica Root en Funciones avanzadas para ver el desgaste real de tu batería.",
        )
      }

      val (batteryResult, alarmResult, channelLabel) =
        if (useShizuku) {
          shizukuBridge.grantBatteryStatsPermission()
          Triple(shizukuBridge.readDumpsysBattery(), shizukuBridge.readDumpsysAlarm(), "Shizuku")
        } else {
          val backend = checkNotNull(activeRoot)
          Triple(
            backend.readPrivilegedDumpsys(arrayOf("dumpsys", "battery")),
            backend.readPrivilegedDumpsys(arrayOf("dumpsys", "alarm")),
            "Root (uid 0)",
          )
        }

      if (!batteryResult.first && !alarmResult.first) {
        return@withContext DeepBatteryReport(
          availableViaShizuku = false,
          designCapacityMah = fallbackDesignMah.takeIf { it > 0 },
          sourceLabel = "Lectura interrumpida ($channelLabel)",
          statusMessage =
            "No se pudieron leer los datos avanzados de batería vía $channelLabel (${batteryResult.second.take(120)}).",
        )
      }

      val parsed =
        parseDeepBatteryOutputs(
          batteryDump = if (batteryResult.first) batteryResult.second else "",
          alarmDump = if (alarmResult.first) alarmResult.second else "",
          fallbackDesignMah = fallbackDesignMah,
        )
      val sourceWithChannel = "${parsed.sourceLabel} • $channelLabel"
      if (!batteryResult.first || !alarmResult.first) {
        val partialNote =
          if (!batteryResult.first) " (sin datos de desgaste)"
          else " (sin lista de consumo en reposo)"
        parsed.copy(
          sourceLabel = sourceWithChannel,
          statusMessage = "${parsed.statusMessage}$partialNote",
        )
      } else {
        parsed.copy(sourceLabel = sourceWithChannel)
      }
    }

  companion object {
    private val CYCLE_REGEX =
      Regex("(?:cycle\\s*count|mCycleCount|charge\\s*cycle)\\s*[:=]\\s*(\\d+)", RegexOption.IGNORE_CASE)
    private val CHARGE_COUNTER_REGEX =
      Regex("Charge\\s+counter\\s*[:=]\\s*(\\d+)", RegexOption.IGNORE_CASE)
    private val FULL_CHARGE_REGEX =
      Regex("(?:full\\s*charge|charge\\s*full|mChargeFull)\\s*[:=]\\s*(\\d+)", RegexOption.IGNORE_CASE)
    private val DESIGN_CAPACITY_REGEX =
      Regex("(?:design\\s*capacity|charge\\s*full\\s*design)\\s*[:=]\\s*(\\d+)", RegexOption.IGNORE_CASE)
    private val LEVEL_REGEX = Regex("^\\s*level\\s*:\\s*(\\d+)", RegexOption.MULTILINE)
    private val ALARM_WAKEUP_REGEX =
      Regex(
        "(?:u0a\\d+|\\d+):([a-zA-Z0-9_.]+)(?:[^\\n]*(?:\\n(?![ \\t]*(?:u0a\\d+|\\d+):)[^\\n]*){0,2}?)?\\b(\\d+)\\s+wakeups",
        RegexOption.IGNORE_CASE,
      )

    /**
     * Función pura para extraer ciclos, salud estimada y drenadores de reposo desde dumpsys.
     */
    fun parseDeepBatteryOutputs(
      batteryDump: String,
      alarmDump: String,
      fallbackDesignMah: Int = 0,
    ): DeepBatteryReport {
      val cycles = CYCLE_REGEX.find(batteryDump)?.groupValues?.getOrNull(1)?.toIntOrNull()
      val rawChargeCounter = CHARGE_COUNTER_REGEX.find(batteryDump)?.groupValues?.getOrNull(1)?.toIntOrNull()
      val chargeCounterMah = rawChargeCounter?.let { normalizeMicroToMah(it) }
      val levelPercent = LEVEL_REGEX.find(batteryDump)?.groupValues?.getOrNull(1)?.toIntOrNull()

      val rawFull = FULL_CHARGE_REGEX.find(batteryDump)?.groupValues?.getOrNull(1)?.toIntOrNull()
      val explicitFullMah = rawFull?.let { normalizeMicroToMah(it) }
      val inferredFullMah =
        explicitFullMah
          ?: if (chargeCounterMah != null && levelPercent != null && levelPercent in 25..100) {
            ((chargeCounterMah * 100f) / levelPercent.toFloat()).toInt().takeIf { it in 1200..12000 }
          } else {
            null
          }

      val rawDesign = DESIGN_CAPACITY_REGEX.find(batteryDump)?.groupValues?.getOrNull(1)?.toIntOrNull()
      val designMah =
        rawDesign?.let { normalizeMicroToMah(it) }
          ?: fallbackDesignMah.takeIf { it in 1200..12000 }

      val healthPercent =
        if (inferredFullMah != null && designMah != null && designMah > 0) {
          ((inferredFullMah * 100f) / designMah.toFloat()).toInt().coerceIn(1, 100)
        } else {
          null
        }

      val drainers = parseTopAlarmWakeupDrainers(alarmDump)
      val sourceLabel =
        when {
          cycles != null && healthPercent != null -> "Lectura avanzada de batería (ciclos y desgaste)"
          cycles != null -> "Lectura avanzada de batería (ciclos de carga)"
          drainers.isNotEmpty() -> "Lectura avanzada de batería y gasto en reposo"
          batteryDump.isNotBlank() -> "Lectura avanzada de batería"
          else -> "Este modelo no entrega datos de desgaste"
        }

      val summary =
        buildString {
          append("Revisión de batería lista")
          cycles?.let { append(" • $it ciclos") }
          healthPercent?.let { append(" • Vida útil ~$it %") }
          if (drainers.isNotEmpty()) append(" • ${drainers.size} apps activan el equipo en reposo")
        }

      return DeepBatteryReport(
        availableViaShizuku = true,
        cycleCount = cycles,
        designCapacityMah = designMah,
        fullChargeCapacityMah = inferredFullMah,
        estimatedHealthPercent = healthPercent,
        chargeCounterMah = chargeCounterMah,
        sourceLabel = sourceLabel,
        topWakeupDrainers = drainers,
        statusMessage = summary,
      )
    }

    /**
     * Extrae el top de aplicaciones con mayor cantidad de despertadores en reposo desde `dumpsys alarm`.
     */
    fun parseTopAlarmWakeupDrainers(alarmDump: String): List<BatteryDrainerItem> {
      if (alarmDump.isBlank()) return emptyList()
      val counts = LinkedHashMap<String, Int>()
      ALARM_WAKEUP_REGEX.findAll(alarmDump).forEach { match ->
        val pkg = match.groupValues.getOrNull(1).orEmpty()
        val wakeups = match.groupValues.getOrNull(2)?.toIntOrNull() ?: 0
        if (pkg.isNotBlank() && wakeups > 0 && pkg != "android") {
          val prev = counts[pkg] ?: 0
          if (wakeups > prev) counts[pkg] = wakeups
        }
      }

      return counts.entries
        .sortedByDescending { it.value }
        .take(6)
        .map { (pkg, wakeups) ->
          val level =
            when {
              wakeups >= 50 -> "Alto drenaje en reposo"
              wakeups >= 15 -> "Actividad moderada"
              else -> "Actividad baja"
            }
          BatteryDrainerItem(
            packageName = pkg,
            wakeupsCount = wakeups,
            detailLabel = "$wakeups activaciones • $level",
          )
        }
    }

    private fun normalizeMicroToMah(raw: Int): Int =
      if (raw > 20_000) raw / 1_000 else raw
  }
}
