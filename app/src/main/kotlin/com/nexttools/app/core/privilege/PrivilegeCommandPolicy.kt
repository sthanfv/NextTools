package com.nexttools.app.core.privilege

import com.nexttools.app.data.governance.UadSafetyCatalog

/**
 * Política de seguridad de lista blanca estricta para el ejecutor de Nivel 2 (Shizuku uid 2000).
 *
 * Principios obligatorios:
 * - Jamás invocar intérpretes shell (`sh`, `bash`, `/system/bin/sh`) ni cadenas concatenadas.
 * - Solo aceptar arreglos `argv` exactos y verificados contra [UadSafetyCatalog] anti-bootloop.
 * - Bloquear cualquier metacaracter de inyección o argumento fuera de especificación.
 */
object PrivilegeCommandPolicy {

  private val SAFE_PACKAGE_REGEX = Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+$")
  private val FORBIDDEN_METACHARS = setOf(';', '|', '&', '$', '`', '\n', '\r', '>', '<', '\\', '\'', '"')

  /**
   * Valida que un nombre de paquete tenga formato estrictamente válido y no contenga inyección.
   */
  fun isValidPackageSyntax(packageName: String): Boolean =
    packageName.length in 3..160 &&
      SAFE_PACKAGE_REGEX.matches(packageName) &&
      packageName.none { it in FORBIDDEN_METACHARS }

  /**
   * Verifica que un arreglo de argumentos cumpla la lista blanca cerrada de comandos seguros Nivel 2.
   */
  fun isAllowedCommand(args: Array<String>, ownPackageName: String): Boolean {
    if (args.isEmpty() || args.size > 7) return false
    if (args.any { token -> token.isBlank() || token.any { it in FORBIDDEN_METACHARS } }) return false

    return when (args[0]) {
      "pm" -> validatePmCommand(args, ownPackageName)
      "cmd" -> validateCmdCommand(args, ownPackageName)
      "am" -> validateAmCommand(args, ownPackageName)
      "dumpsys" -> validateDumpsysCommand(args)
      else -> false
    }
  }

  private fun validatePmCommand(args: Array<String>, ownPackageName: String): Boolean {
    if (args.size < 2) return false
    return when (args[1]) {
      "trim-caches" -> args.size == 3 && args[2] == "4096G"
      "disable-user" ->
        args.size == 5 &&
          args[2] == "--user" &&
          args[3] == "0" &&
          isSafeManagedPackage(args[4], ownPackageName)
      "enable" -> args.size == 3 && isSafeManagedPackage(args[2], ownPackageName)
      "uninstall" ->
        args.size == 6 &&
          args[2] == "-k" &&
          args[3] == "--user" &&
          args[4] == "0" &&
          isSafeManagedPackage(args[5], ownPackageName)
      "grant" ->
        args.size == 4 &&
          args[2] == ownPackageName &&
          isValidPackageSyntax(args[2]) &&
          args[3] == "android.permission.BATTERY_STATS"
      else -> false
    }
  }

  private fun validateCmdCommand(args: Array<String>, ownPackageName: String): Boolean {
    if (args.size < 3) return false
    return when (args[1]) {
      "package" ->
        when (args[2]) {
          "install-existing" -> args.size == 4 && isSafeManagedPackage(args[3], ownPackageName)
          "compile" ->
            args.size == 7 &&
              args[3] == "-m" &&
              args[4] == "speed-profile" &&
              args[5] == "-f" &&
              isSafeManagedPackage(args[6], ownPackageName)
          else -> false
        }
      "game" ->
        args.size == 5 &&
          args[2] == "mode" &&
          (args[3] == "performance" || args[3] == "standard" || args[3] == "battery") &&
          isSafeManagedPackage(args[4], ownPackageName)
      "appops" ->
        args.size == 6 &&
          args[2] == "set" &&
          isSafeManagedPackage(args[3], ownPackageName) &&
          (
            (args[4] == "RUN_IN_BACKGROUND" && (args[5] == "ignore" || args[5] == "allow")) ||
              (args[4] == "RUN_ANY_IN_BACKGROUND" && (args[5] == "deny" || args[5] == "ignore" || args[5] == "allow"))
          )
      else -> false
    }
  }

  private fun validateAmCommand(args: Array<String>, ownPackageName: String): Boolean =
    args.size == 3 && args[1] == "force-stop" && isSafeManagedPackage(args[2], ownPackageName)

  private fun validateDumpsysCommand(args: Array<String>): Boolean =
    when {
      args.size == 2 && args[1] == "battery" -> true
      args.size == 2 && args[1] == "alarm" -> true
      args.size == 2 && args[1] == "power" -> true
      args.size == 2 && args[1] == "meminfo" -> true
      args.size == 2 && args[1] == "cpuinfo" -> true
      args.size == 3 && args[1] == "batterystats" && args[2] == "--checkin" -> true
      else -> false
    }

  private fun isSafeManagedPackage(targetPkg: String, ownPackageName: String): Boolean =
    isValidPackageSyntax(targetPkg) && UadSafetyCatalog.isPackageSafeToTrim(targetPkg, ownPackageName)
}
