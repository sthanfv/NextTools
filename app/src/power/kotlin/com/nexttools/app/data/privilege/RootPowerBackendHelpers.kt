package com.nexttools.app.data.privilege

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import com.nexttools.app.core.execution.ExecutionFailureKind
import com.nexttools.app.core.execution.WatchedProcessResult
import com.nexttools.app.domain.model.RootOrphanCandidate

/**
 * Auxiliares puros y constructores de comandos/mensajes para [RootPowerBackend].
 * Compilado exclusivamente con `-PenablePowerRoot=true` para aislar la edición Power.
 */
internal object RootPowerBackendHelpers {

  const val ROOT_TIMEOUT_MS = 8_000L
  const val ROOT_DIAGNOSTIC_TIMEOUT_MS = 10_000L
  const val ROOT_PROBE_TIMEOUT_MS = 5_000L
  const val ROOT_FAST_TIMEOUT_MS = 3_500L
  const val ROOT_VERSION_TIMEOUT_MS = 2_000L
  const val MAX_OUTPUT_CHARS = 32_768
  const val ROOT_DIAGNOSTIC_MAX_CHARS = 196_608

  const val LOCKED_WRITES_MESSAGE =
    "Modo seguro activo. Si quieres hacer cambios profundos en el teléfono, activa «Desbloquear ajustes del sistema» en el Centro de permisos."

  private val KNOWN_ROOT_MANAGER_PACKAGES =
    listOf(
      "com.topjohnwu.magisk",
      "me.weishu.kernelsu",
      "me.bmax.kernelsu",
      "com.rifsxd.ksunext",
      "me.bmax.apatch",
    )

  private val PASSIVE_SU_CANDIDATE_PATHS =
    listOf(
      "/debug_ramdisk/su",
      "/system/bin/su",
      "/system/xbin/su",
      "/sbin/su",
      "/su/bin/su",
      "/vendor/bin/su",
      "/product/bin/su",
      "/data/adb/ksu/bin/su",
      "/data/adb/ap/bin/su",
      "/data/adb/magisk",
    )

  private const val EXIT_NOT_FOUND = 44
  private const val EXIT_SYMLINK = 45
  private const val EXIT_CANONICAL_FAIL = 46
  private const val EXIT_OUTSIDE_ALLOWLIST = 47

  fun detectInstalledRootManagerPackages(context: Context): Set<String> =
    KNOWN_ROOT_MANAGER_PACKAGES.filterTo(LinkedHashSet()) { pkg ->
      runCatching {
        context.packageManager.getPackageInfo(pkg, 0)
        true
      }.getOrDefault(false)
    }

  fun findPrimaryRootManagerPackage(installedPackages: Set<String>): String? =
    KNOWN_ROOT_MANAGER_PACKAGES.firstOrNull { installedPackages.contains(it) }

  /**
   * Comprueba de forma estrictamente pasiva (sin ejecutar procesos ni lanzar diálogos)
   * si existe un binario `su` o directorio estándar de gestor Root accesible en el sistema.
   */
  fun hasPassiveSuBinary(): Boolean =
    PASSIVE_SU_CANDIDATE_PATHS.any { path ->
      runCatching { java.io.File(path).exists() }.getOrDefault(false)
    }

  fun createOpenManagerIntent(context: Context, packageName: String?): Intent? {
    if (packageName.isNullOrBlank()) return null
    return runCatching {
      context.packageManager.getLaunchIntentForPackage(packageName)?.apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
    }.getOrNull()
  }

  fun buildDeniedRootReason(
    failureKind: ExecutionFailureKind,
    managerLabel: String = "No detectado",
  ): String =
    when {
      managerLabel == "KernelSU" || managerLabel == "APatch" ->
        "$managerLabel detectado, pero aún sin permiso para NextTools. Abre $managerLabel → Superusuario, activa NextTools y vuelve a probar."
      failureKind == ExecutionFailureKind.TIMEOUT ->
        "Tu gestor Root (Magisk, KernelSU o APatch) tardó demasiado en responder. Ábrelo y vuelve a intentarlo."
      failureKind == ExecutionFailureKind.PATH_MISSING_OR_CORRUPT ->
        "No se pudo activar el permiso Root. Si usas KernelSU o APatch, concede primero el acceso dentro del gestor."
      failureKind == ExecutionFailureKind.IPC_OR_SERVICE_KILLED ->
        "El permiso Root fue bloqueado por el sistema o por la lista oculta (DenyList) de tu gestor."
      managerLabel == "Magisk" ->
        "Magisk detectado, pero aún sin permiso. Acepta el aviso de superusuario o revisa que NextTools no esté en la lista oculta (DenyList)."
      else ->
        "Permiso Root no concedido. Revisa Magisk, KernelSU o APatch y pulsa «Probar y solicitar Root»."
    }

  fun resolveChargeControlWrite(node: String, targetPercent: Int): Pair<Boolean, String> {
    val isThresholdNode = node.endsWith("charge_control_limit_max")
    val valueToWrite =
      when {
        isThresholdNode -> targetPercent.toString()
        node.endsWith("input_suspend") || node.endsWith("batt_slate_mode") ->
          if (targetPercent < 100) "1" else "0"
        else -> if (targetPercent < 100) "0" else "1"
      }
    return isThresholdNode to valueToWrite
  }

  fun buildChargeControlMessage(
    nodeName: String,
    isThresholdNode: Boolean,
    targetPercent: Int,
    currentPercent: Int,
    result: WatchedProcessResult,
  ): String =
    when {
      !result.succeeded ->
        "El kernel rechazó la escritura en $nodeName: ${result.diagnosticMessage}"
      isThresholdNode ->
        "Límite físico de carga aplicado ($targetPercent %) en $nodeName."
      targetPercent == 100 ->
        "Carga normal reactivada (100 %) en $nodeName."
      else ->
        "Carga pausada en $nodeName (nivel actual: ${if (currentPercent >= 0) "$currentPercent %" else "ND"}, objetivo $targetPercent %)."
    }

  fun buildOrphanScanReport(sorted: List<RootOrphanCandidate>, skippedErrors: Int): String =
    when {
      sorted.isEmpty() && skippedErrors > 0 ->
        "Escaneo parcial: $skippedErrors ruta(s) omitidas por protección o bloqueo del sistema."
      sorted.isEmpty() ->
        "No se encontraron residuos seguros pendientes de limpieza."
      skippedErrors > 0 ->
        "${sorted.size} residuos seguros detectados ($skippedErrors ruta(s) omitidas por protección/timeout)."
      else ->
        "${sorted.size} elementos residuales seguros detectados listos para revisión."
    }

  fun mapOrphanDeleteOutcome(leaf: String, result: WatchedProcessResult): Triple<Boolean, Boolean, String> =
    when {
      result.succeeded -> Triple(true, true, "Residuo eliminado correctamente: $leaf.")
      result.exitCode == EXIT_NOT_FOUND ->
        Triple(true, true, "El residuo $leaf ya no existe en disco; lista actualizada.")
      result.exitCode == EXIT_SYMLINK ->
        Triple(false, false, "Enlace simbólico detectado y bloqueado por seguridad.")
      result.exitCode == EXIT_CANONICAL_FAIL || result.exitCode == EXIT_OUTSIDE_ALLOWLIST ->
        Triple(false, false, "La ruta real apunta fuera del área permitida; eliminación cancelada.")
      else ->
        Triple(false, false, "No se pudo eliminar el residuo: ${result.diagnosticMessage}")
    }

  fun buildAtomicDeleteScript(path: String): String {
    require(path.none { it == '\'' || it == '"' || it == '\n' || it == '\r' || it == '\u0000' }) {
      "Ruta rechazada por contener caracteres prohibidos."
    }
    val body =
      "TARGET=\"\$1\"; " +
        "[ -e \"\$TARGET\" ] || [ -L \"\$TARGET\" ] || exit $EXIT_NOT_FOUND; " +
        "[ ! -L \"\$TARGET\" ] || exit $EXIT_SYMLINK; " +
        "CANON=\$(readlink -f -- \"\$TARGET\" 2>/dev/null) || exit $EXIT_CANONICAL_FAIL; " +
        "case \"\$CANON\" in /data/anr/*|/data/local/tmp/*|/data/media/0/Android/data/*) ;; *) exit $EXIT_OUTSIDE_ALLOWLIST ;; esac; " +
        "[ ! -L \"\$CANON\" ] || exit $EXIT_SYMLINK; " +
        "rm -rf -- \"\$CANON\""
    return "sh -c '$body' _ '$path'"
  }

  fun buildCpuGovernorScript(governor: String): String {
    require(governor.none { it == '\'' || it == '"' || it == '\n' || it == '\r' || it == '\u0000' }) {
      "Gobernador rechazado por contener caracteres prohibidos."
    }
    val body =
      "written=0; for f in /sys/devices/system/cpu/cpu*/cpufreq/scaling_governor; do " +
        "if [ -w \"\$f\" ] && printf '%s' \"\$1\" > \"\$f\"; then written=\$((written+1)); fi; " +
        "done; echo \"\$written\"; [ \"\$written\" -gt 0 ]"
    return "sh -c '$body' _ '$governor'"
  }

  fun parseInstalledPackagesOutput(output: String): Set<String>? {
    val parsed =
      output.lineSequence()
        .map { it.trim() }
        .filter { it.startsWith("package:") }
        .map { it.removePrefix("package:").trim() }
        .filter { it.isNotBlank() }
        .toSet()
    return parsed.takeIf { it.isNotEmpty() }
  }

  fun readCurrentBatteryPercent(context: Context): Int {
    val manager = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
    val prop = runCatching { manager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) }.getOrNull()
    if (prop != null && prop in 0..100) return prop
    val sticky = runCatching { context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) }.getOrNull()
    val level = sticky?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
    val scale = sticky?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
    return if (level >= 0 && scale > 0) ((level * 100) / scale).coerceIn(0, 100) else -1
  }

  /**
   * Construye el comando fijo de solo lectura para `dumpsys` ya validado por [PrivilegeCommandPolicy].
   * Filtra en tubería las salidas masivas (`batterystats --checkin` y `alarm`) para evitar truncamiento.
   */
  fun buildReadOnlyDumpsysShellCommand(args: Array<String>): String =
    when {
      args.size == 3 && args[0] == "dumpsys" && args[1] == "batterystats" && args[2] == "--checkin" ->
        "dumpsys batterystats --checkin 2>/dev/null | grep -E ',(uid|m|pwi),' || true"
      args.size == 2 && args[0] == "dumpsys" && args[1] == "alarm" ->
        "dumpsys alarm 2>/dev/null | sed -n '/Alarm Stats:/,\$p'"
      else -> args.joinToString(" ") { token -> "'$token'" }
    }
}
