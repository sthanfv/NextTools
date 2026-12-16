package com.nexttools.app.core.privilege

import com.nexttools.app.data.governance.UadSafetyCatalog

/**
 * Guardia de seguridad compartida y verificada por pruebas unitarias para el Motor Root Nivel 3 (Capa 8).
 * Restringe estrictamente nodos `sysfs` de carga, gobernadores de CPU y rutas de limpieza residual.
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
   * Extrae el paquete de una carpeta de `Android/data/<pkg>` para confirmar que NO esté instalado.
   */
  fun extractAndroidDataPackage(path: String): String? {
    if (!SAFE_ORPHAN_ANDROID_DATA_REGEX.matches(path)) return null
    return path.substringAfterLast('/')
  }
}
