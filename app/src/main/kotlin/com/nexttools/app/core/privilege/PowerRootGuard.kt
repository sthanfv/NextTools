package com.nexttools.app.core.privilege

import com.nexttools.app.data.governance.UadSafetyCatalog
import com.nexttools.app.domain.model.RootBmsElectricalInfo
import com.nexttools.app.domain.model.RootGpuLiveInfo
import com.nexttools.app.domain.model.RootKernelIntegrityInfo
import com.nexttools.app.domain.model.RootStorageWearInfo
import com.nexttools.app.domain.model.RootThermalZoneReading
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Guardia de seguridad compartida y verificada por pruebas unitarias para el Motor Root Nivel 3 (Capa 8).
 * Restringe estrictamente nodos `sysfs` de carga, gobernadores de CPU, rutas de limpieza residual
 * y ofrece parsers puros de solo lectura para sensores térmicos, desgaste UFS/eMMC, BMS, GPU y kernel.
 */
object PowerRootGuard {

  const val MIN_CHARGE_LIMIT_PERCENT = 60
  const val MAX_CHARGE_LIMIT_PERCENT = 100

  /**
   * Lista cerrada de nodos del kernel Linux conocidos para control de carga física de batería.
   * Nunca se escribe en rutas dinámicas ni fuera de esta lista blanca.
   */
  val ALLOWED_CHARGE_CONTROL_NODES: List<String> =
    listOf(
      "/sys/class/power_supply/battery/charge_control_limit_max",
      "/sys/class/power_supply/battery/input_suspend",
      "/sys/class/power_supply/battery/charging_enabled",
      "/sys/class/power_supply/battery/battery_charging_enabled",
      "/sys/class/power_supply/battery/batt_slate_mode",
    )

  private val SAFE_ANR_OR_TMP_REGEX =
    Regex("^/data/(anr|local/tmp)/[a-zA-Z0-9][a-zA-Z0-9._-]{0,119}$")
  private val SAFE_ORPHAN_ANDROID_DATA_REGEX =
    Regex("^/data/media/0/Android/data/[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+$")
  private val FORBIDDEN_CHARS = setOf(';', '|', '&', '$', '`', '\n', '\r', ' ', '\t', '\'', '"', '\\', '\u0000')

  fun isChargeLimitValid(percent: Int): Boolean =
    percent in MIN_CHARGE_LIMIT_PERCENT..MAX_CHARGE_LIMIT_PERCENT

  fun isAllowedChargeControlNode(nodePath: String): Boolean =
    ALLOWED_CHARGE_CONTROL_NODES.contains(nodePath)

  fun isAllowedCpuGovernor(governor: String): Boolean =
    UadSafetyCatalog.SAFE_GOVERNOR_ALLOWLIST.contains(governor)

  /**
   * Confinamiento estricto de rutas candidatas a limpieza de residuos Root:
   * solo permite trazas ANR, temporales `/data/local/tmp` o carpetas huérfanas de `Android/data/<pkg>`,
   * bloqueando segmentos `.` / `..`, nombres ocultos y nombres con guion inicial (`-`).
   */
  fun isSafeOrphanPath(path: String): Boolean {
    if (path.isBlank() || path.contains("..") || path.any { it in FORBIDDEN_CHARS }) return false
    val leaf = path.substringAfterLast('/')
    if (leaf.isBlank() || leaf.startsWith('.') || leaf.startsWith('-')) return false
    return SAFE_ANR_OR_TMP_REGEX.matches(path) || SAFE_ORPHAN_ANDROID_DATA_REGEX.matches(path)
  }

  /**
   * Guía rápida en español para autorizar NextTools en los gestores Root modernos de Android 14–17.
   */
  val ROOT_MANAGER_GUIDE_STEPS: List<Pair<String, String>> =
    listOf(
      "Magisk" to
        "Pulsa «Probar y solicitar acceso Root» y acepta la ventana emergente. Si no aparece, revisa que NextTools no esté marcado en la DenyList de Magisk.",
      "KernelSU / KernelSU Next" to
        "Por seguridad, KernelSU no muestra aviso automático: abre KernelSU Manager → Superusuario, " +
          "activa NextTools y vuelve aquí para pulsar el botón de prueba.",
      "APatch" to
        "Abre APatch → Superusuario, concede permiso a NextTools y regresa a esta pantalla para verificar el acceso en modo diagnóstico seguro.",
    )

  /**
   * Explicación transparente para la edición Estándar (Google Play / F-Droid), libre de binarios Root.
   */
  const val STANDARD_EDITION_ROOT_NOTE: String =
    "Esta es la edición Estándar (Google Play / F-Droid): por políticas de tienda no incluye código de acceso Root directo. " +
      "Si tu equipo tiene Root, puedes usar Shizuku iniciado por Root (uid 0) ahora mismo, o instalar la edición firmada Power Root desde GitHub Releases."

  private const val MAX_DUMPSYS_ALARM_CHARS = 65_536
  private const val MAX_DUMPSYS_CHECKIN_CHARS = 98_304
  private const val MAX_DUMPSYS_DEFAULT_CHARS = 65_536

  /**
   * Extrae el paquete de una carpeta de `Android/data/<pkg>` para confirmar que NO esté instalado.
   */
  fun extractAndroidDataPackage(path: String): String? {
    if (!SAFE_ORPHAN_ANDROID_DATA_REGEX.matches(path)) return null
    return path.substringAfterLast('/')
  }

  /**
   * Identifica de forma pura el gestor Root probable según paquetes instalados y salida de versión.
   */
  fun classifyRootManagerLabel(
    installedPackages: Set<String>,
    suVersionOutput: String = "",
  ): String {
    val version = suVersionOutput.trim().lowercase(Locale.ROOT)
    return when {
      version.contains("apatch") || installedPackages.contains("me.bmax.apatch") -> "APatch"
      version.contains("magisk") || installedPackages.contains("com.topjohnwu.magisk") -> "Magisk"
      version.contains("kernelsu") || version.contains("ksu") ||
        installedPackages.any {
          it == "me.weishu.kernelsu" || it == "me.bmax.kernelsu" || it == "com.rifsxd.ksunext"
        } -> "KernelSU"
      version.isNotBlank() -> "Superusuario estándar"
      else -> "No detectado"
    }
  }

  /**
   * Construye un resumen claro en español a partir de la detección pasiva del entorno Root
   * (sin invocar `su` ni mostrar diálogos emergentes al abrir la pantalla).
   */
  fun buildPassiveRootStatusMessage(
    managerLabel: String,
    suBinaryVisible: Boolean,
    rootGranted: Boolean,
  ): String =
    when {
      rootGranted ->
        "Root verificado (uid 0 • $managerLabel) • Diagnóstico profundo y detención segura activos."
      managerLabel == "KernelSU" || managerLabel == "APatch" ->
        "$managerLabel detectado. Activa NextTools en $managerLabel → Superusuario y pulsa «Probar Root»."
      managerLabel == "Magisk" ->
        if (suBinaryVisible) {
          "Magisk y entorno su detectados. Pulsa «Probar y solicitar Root» para autorizar el modo diagnóstico."
        } else {
          "Magisk detectado. Pulsa «Probar y solicitar Root» o revisa que NextTools no esté en DenyList."
        }
      suBinaryVisible ->
        "Entorno Root detectado en el sistema. Pulsa «Probar y solicitar Root» para autorizar."
      else ->
        "No se detectó entorno Root visible en este equipo. Si usas un gestor oculto, puedes probar manualmente."
    }

  /**
   * Recorta salidas grandes de `dumpsys` preservando las secciones que consumen los analizadores
   * de batería y rendimiento en Android 14–17 sin desbordar memoria.
   */
  fun filterPrivilegedDumpsysOutput(args: Array<String>, rawOutput: String): String {
    if (rawOutput.isEmpty()) return ""
    val service = args.getOrNull(1)
    return when {
      args.firstOrNull() == "dumpsys" && service == "alarm" -> {
        val markerIdx = rawOutput.indexOf("Alarm Stats:")
        if (markerIdx >= 0) {
          rawOutput.substring(markerIdx).take(MAX_DUMPSYS_ALARM_CHARS)
        } else {
          rawOutput.take(MAX_DUMPSYS_ALARM_CHARS)
        }
      }
      args.firstOrNull() == "dumpsys" && service == "batterystats" && args.getOrNull(2) == "--checkin" -> {
        val builder = StringBuilder()
        for (line in rawOutput.lineSequence()) {
          if (line.contains(",uid,") || line.contains(",m,") || line.contains(",pwi,")) {
            if (builder.length + line.length + 1 > MAX_DUMPSYS_CHECKIN_CHARS) break
            builder.append(line).append('\n')
          }
        }
        builder.toString()
      }
      else -> rawOutput.take(MAX_DUMPSYS_DEFAULT_CHARS)
    }
  }

  /**
   * Traduce nombres técnicos de zonas térmicas del kernel a etiquetas cotidianas en español.
   */
  fun classifyThermalZoneLabel(rawType: String): String {
    val clean = rawType.trim().lowercase(Locale.ROOT)
    return when {
      clean.contains("cpu") || clean.contains("tsens") -> "Procesador ($rawType)"
      clean.contains("gpu") || clean.contains("gpuss") -> "Chip gráfico ($rawType)"
      clean.contains("batt") || clean.contains("bms") -> "Batería ($rawType)"
      clean.contains("chg") || clean.contains("pmic") || clean.contains("pm8") -> "Cargador / Energía ($rawType)"
      clean.contains("modem") || clean.contains("mdm") || clean.contains("pa_therm") -> "Antena móvil ($rawType)"
      clean.contains("skin") || clean.contains("quiet") || clean.contains("xo_therm") -> "Carcasa / Interior ($rawType)"
      clean.contains("ddr") || clean.contains("mem") -> "Memoria RAM ($rawType)"
      clean.contains("wifi") || clean.contains("wlan") -> "Chip Wi-Fi ($rawType)"
      else -> "Sensor interno ($rawType)"
    }
  }

  fun describeThermalZoneVerdict(tempCelsius: Float): String =
    when {
      tempCelsius < 42f -> "Normal"
      tempCelsius < 55f -> "Tibio"
      tempCelsius < 68f -> "Caliente"
      else -> "Muy caliente"
    }

  /**
   * Parsea pares `tipo|temp` provenientes de `/sys/class/thermal/thermal_zone*`.
   */
  fun parseRootThermalZones(rawOutput: String): List<RootThermalZoneReading> {
    val readings = mutableListOf<RootThermalZoneReading>()
    val seenTypes = HashSet<String>()
    rawOutput.lineSequence().forEach { line ->
      val parts = line.trim().split('|')
      if (parts.size != 2) return@forEach
      val rawType = parts[0].trim()
      val rawVal = parts[1].trim().toFloatOrNull() ?: return@forEach
      if (rawType.isBlank() || !seenTypes.add(rawType)) return@forEach
      val tempC = if (rawVal > 200f) rawVal / 1000f else rawVal
      if (tempC in 5f..125f) {
        readings.add(
          RootThermalZoneReading(
            rawType = rawType,
            friendlyLabel = classifyThermalZoneLabel(rawType),
            tempCelsius = tempC,
            verdictLabel = describeThermalZoneVerdict(tempC),
          ),
        )
      }
    }
    return readings.sortedByDescending { it.tempCelsius }.take(12)
  }

  /**
   * Decodifica el descriptor JEDEC UFS/eMMC de desgaste (`0x01` = 0–10 % usado ... `0x0B` = superado).
   */
  fun decodeUfsLifeTimeCode(rawCode: String?): Pair<String, Int?> {
    val parsed = parseHexOrDecimal(rawCode) ?: return ("No reportado" to null)
    return when (parsed) {
      0 -> "Sin datos del fabricante" to null
      in 1..10 -> {
        val low = (parsed - 1) * 10
        val high = parsed * 10
        val verdict =
          when {
            parsed <= 3 -> "saludable"
            parsed <= 7 -> "desgaste medio"
            else -> "desgaste alto"
          }
        "$low–$high % usado ($verdict)" to (parsed * 10)
      }
      11 -> "Más del 100 % usado (cerca del límite)" to 100
      else -> "Código $rawCode" to null
    }
  }

  fun decodeUfsPreEolCode(rawCode: String?): String =
    when (parseHexOrDecimal(rawCode)) {
      1 -> "Normal (memoria en buen estado)"
      2 -> "Aviso (80 % de bloques de reserva usados)"
      3 -> "Crítico (haz copia de seguridad pronto)"
      else -> "No reportado por el chip"
    }

  /**
   * Parsea pares `clave=valor` de salud de memoria UFS / eMMC.
   */
  fun parseRootStorageWear(rawOutput: String): RootStorageWearInfo {
    val map = parseKeyValueMap(rawOutput)
    val (labelA, pctA) = decodeUfsLifeTimeCode(map["life_a"])
    val (labelB, pctB) = decodeUfsLifeTimeCode(map["life_b"])
    val preEol = decodeUfsPreEolCode(map["pre_eol"])
    val maxPct = listOfNotNull(pctA, pctB).maxOrNull()
    val available = maxPct != null || !preEol.startsWith("No reportado")
    return RootStorageWearInfo(
      available = available,
      lifeTimeEstALabel = labelA,
      lifeTimeEstBLabel = labelB,
      preEolVerdict = preEol,
      estimatedWearPercent = maxPct,
    )
  }

  /**
   * Parsea pares `clave=valor` del controlador eléctrico de batería (`power_supply/battery` y `usb`).
   */
  fun parseRootBmsElectrical(rawOutput: String): RootBmsElectricalInfo {
    val map = parseKeyValueMap(rawOutput)
    val cycles = map["cycle_count"]?.toIntOrNull()?.takeIf { it >= 0 }
    val fullMah = normalizeMicroOrMilliToMilli(map["charge_full"]?.toLongOrNull())
    val designMah = normalizeMicroOrMilliToMilli(map["charge_full_design"]?.toLongOrNull())
    val healthPct =
      if (fullMah != null && designMah != null && designMah > 500) {
        ((fullMah.toFloat() / designMah.toFloat()) * 100f).roundToInt().coerceIn(30, 110)
      } else {
        null
      }
    val maxCurrentMa = normalizeMicroOrMilliToMilli(map["usb_current_max"]?.toLongOrNull())
    val maxVoltageMv = normalizeMicroOrMilliToMilli(map["usb_voltage_max"]?.toLongOrNull())
    val chargeType = translateChargeType(map["charge_type"])
    val available = listOfNotNull(cycles, fullMah, maxCurrentMa).isNotEmpty() || chargeType != "No reportado"

    return RootBmsElectricalInfo(
      available = available,
      cycleCount = cycles,
      chargeFullMah = fullMah,
      chargeFullDesignMah = designMah,
      healthPercent = healthPct,
      usbChargeType = chargeType,
      maxCurrentMa = maxCurrentMa,
      maxVoltageMv = maxVoltageMv,
    )
  }

  /**
   * Parsea frecuencia actual, máxima y carga (%) real de GPU desde `kgsl-3d0` o `devfreq`.
   */
  fun parseRootGpuLive(rawOutput: String): RootGpuLiveInfo {
    val map = parseKeyValueMap(rawOutput)
    val curMhz = normalizeFreqToMhz(map["gpu_cur"])
    val maxMhz = normalizeFreqToMhz(map["gpu_max"])
    val busyPct = map["gpu_busy"]?.replace("%", "")?.trim()?.toIntOrNull()?.coerceIn(0, 100)
    val available = curMhz != null || maxMhz != null || busyPct != null
    return RootGpuLiveInfo(
      available = available,
      currentFreqMhz = curMhz,
      maxFreqMhz = maxMhz,
      busyPercent = busyPct,
    )
  }

  /**
   * Parsea integridad de arranque y núcleo (`uname -r`, `getenforce`, `verifiedbootstate`, `flash.locked`).
   */
  fun parseRootKernelIntegrity(rawOutput: String): RootKernelIntegrityInfo {
    val map = parseKeyValueMap(rawOutput)
    val kernel = map["kernel"].orEmpty().ifBlank { "No disponible" }
    val selinuxRaw = map["selinux"].orEmpty()
    val selinux =
      when (selinuxRaw.lowercase(Locale.ROOT)) {
        "enforcing" -> "Activo y protegiendo (Enforcing)"
        "permissive" -> "Relajado (Permissive)"
        "disabled" -> "Desactivado"
        else -> selinuxRaw.ifBlank { "No disponible" }
      }
    val vbRaw = map["verified_boot"].orEmpty().lowercase(Locale.ROOT)
    val verifiedBoot =
      when (vbRaw) {
        "green" -> "Verificado oficial (Verde)"
        "yellow" -> "Firma personalizada (Amarillo)"
        "orange" -> "Arranque desbloqueado (Naranja)"
        "red" -> "Alterado o sin verificar (Rojo)"
        else -> vbRaw.ifBlank { "No reportado" }
      }
    val lockedLabel =
      when (map["flash_locked"]?.trim()) {
        "1" -> "Bloqueado (protegido)"
        "0" -> "Desbloqueado"
        else -> "No reportado"
      }
    val available = kernel != "No disponible" || selinux != "No disponible"
    return RootKernelIntegrityInfo(
      available = available,
      kernelRelease = kernel,
      selinuxMode = selinux,
      verifiedBootState = verifiedBoot,
      bootloaderLockedLabel = lockedLabel,
    )
  }

  private fun parseKeyValueMap(rawOutput: String): Map<String, String> {
    val map = LinkedHashMap<String, String>()
    rawOutput.lineSequence().forEach { line ->
      val idx = line.indexOf('=')
      if (idx > 0) {
        val key = line.substring(0, idx).trim()
        val value = line.substring(idx + 1).trim()
        if (key.isNotBlank() && value.isNotBlank()) map[key] = value
      }
    }
    return map
  }

  private fun parseHexOrDecimal(raw: String?): Int? {
    val clean = raw?.trim()?.lowercase(Locale.ROOT) ?: return null
    return if (clean.startsWith("0x")) {
      clean.removePrefix("0x").toIntOrNull(16)
    } else {
      clean.toIntOrNull()
    }
  }

  private fun normalizeMicroOrMilliToMilli(raw: Long?): Int? {
    if (raw == null || raw <= 0L) return null
    val normalized = if (raw > 100_000L) raw / 1000L else raw
    return normalized.toInt().takeIf { it > 0 }
  }

  private fun normalizeFreqToMhz(raw: String?): Int? {
    val value = raw?.trim()?.toLongOrNull() ?: return null
    if (value <= 0L) return null
    return when {
      value > 10_000_000L -> (value / 1_000_000L).toInt()
      value > 10_000L -> (value / 1_000L).toInt()
      else -> value.toInt()
    }
  }

  private fun translateChargeType(raw: String?): String =
    when (raw?.trim()?.lowercase(Locale.ROOT)) {
      "fast", "adaptive", "pd", "usb_pd" -> "Carga rápida"
      "standard", "trickle", "normal" -> "Carga normal"
      "n/a", "none", "unknown", "", null -> "No reportado"
      else -> raw.trim()
    }
}
