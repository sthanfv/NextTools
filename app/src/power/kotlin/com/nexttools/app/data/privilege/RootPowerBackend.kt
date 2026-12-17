package com.nexttools.app.data.privilege

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import com.nexttools.app.core.execution.ExecutionFailureKind
import com.nexttools.app.core.execution.ProcessWatchdogExecutor
import com.nexttools.app.core.execution.WatchedProcessResult
import com.nexttools.app.core.privilege.PowerRootGuard
import com.nexttools.app.core.privilege.PrivilegeCommandPolicy
import com.nexttools.app.domain.model.PowerRootStatus
import com.nexttools.app.domain.model.RootOrphanCandidate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

/**
 * Motor Root aislado de Nivel 3 (Capa 8), compilado ÚNICAMENTE con `-PenablePowerRoot=true`.
 *
 * Blindaje forense:
 * - Todos los subprocesos `su` corren bajo [ProcessWatchdogExecutor] con temporizador daemon
 *   independiente para eliminar bloqueos infinitos si Magisk/KernelSU no responde.
 * - Verifica paquetes instalados globalmente (`pm list packages -a`) antes de clasificar carpetas
 *   huérfanas en `/data/media/0/Android/data` (evitando falsos positivos en Android 11–16).
 * - Elimina condiciones de carrera TOCTOU ejecutando verificación canónica, bloqueo de symlinks y
 *   borrado dentro de un único script atómico confinado por lista blanca.
 */
class RootPowerBackend(private val context: Context) {

  private val _status =
    MutableStateFlow(
      PowerRootStatus(
        isPowerBuild = true,
        lastActionReport = "Edición Power compilada. Pulsa verificar para comprobar acceso Root.",
      ),
    )
  val status: StateFlow<PowerRootStatus> = _status.asStateFlow()

  suspend fun refreshRootStatus(): PowerRootStatus =
    withContext(Dispatchers.IO) {
      currentCoroutineContext().ensureActive()
      val identity = runRootCommand("id", timeoutMs = ROOT_PROBE_TIMEOUT_MS)
      val hasRoot = identity.succeeded && identity.output.contains("uid=0")
      if (!hasRoot) {
        val reason =
          when (identity.failureKind) {
            ExecutionFailureKind.TIMEOUT ->
              "El gestor Root (Magisk/KernelSU/APatch) no respondió a tiempo; proceso detenido por watchdog."
            ExecutionFailureKind.PATH_MISSING_OR_CORRUPT ->
              "No se encontró el binario `su` en este equipo. Funciones Nivel 3 desactivadas."
            ExecutionFailureKind.IPC_OR_SERVICE_KILLED ->
              "El proceso `su` fue detenido externamente por el sistema o un bloqueador de seguridad."
            else ->
              "Acceso Root no concedido (Magisk / KernelSU / APatch). Funciones Nivel 3 en espera."
          }
        val denied = PowerRootStatus(isPowerBuild = true, rootGranted = false, lastActionReport = reason)
        _status.value = denied
        return@withContext denied
      }

      val chargeNode = detectSupportedChargeNode()
      val governors = readRootGovernors()
      val currentGov = readCurrentGovernor()
      val updated =
        _status.value.copy(
          isPowerBuild = true,
          rootGranted = true,
          chargeLimitSupported = chargeNode != null,
          detectedChargeNode = chargeNode,
          availableGovernors = governors,
          currentGovernor = currentGov,
          lastActionReport =
            if (chargeNode != null) {
              "Root verificado (uid 0) • Nodo de carga detectado: ${chargeNode.substringAfterLast('/')}."
            } else {
              "Root verificado (uid 0) • Este kernel no expone un nodo estándar de límite de carga."
            },
        )
      _status.value = updated
      updated
    }

  /**
   * Aplica un límite físico de carga (60–100 %) únicamente en un nodo sysfs de la lista blanca.
   * Distingue nodos de umbral real (`charge_control_limit_max`) de interruptores binarios de carga
   * para no cortar prematuramente la carga por debajo del objetivo elegido.
   */
  suspend fun applyChargeLimit(targetPercent: Int): Pair<Boolean, String> =
    withContext(Dispatchers.IO) {
      currentCoroutineContext().ensureActive()
      if (!PowerRootGuard.isChargeLimitValid(targetPercent)) {
        return@withContext false to
          "Límite fuera de rango seguro (${PowerRootGuard.MIN_CHARGE_LIMIT_PERCENT}–${PowerRootGuard.MAX_CHARGE_LIMIT_PERCENT} %)."
      }
      val state = if (!_status.value.rootGranted) refreshRootStatus() else _status.value
      val node = state.detectedChargeNode
      if (!state.rootGranted || node == null || !PowerRootGuard.isAllowedChargeControlNode(node)) {
        return@withContext false to "No hay un nodo sysfs seguro de control de carga disponible."
      }

      val nodeCheck = runRootCommand("test -w '$node'")
      if (!nodeCheck.succeeded) {
        val msg = "El nodo ${node.substringAfterLast('/')} ya no es escribible o cambió de permisos en el kernel."
        _status.update { it.copy(chargeLimitSupported = false, detectedChargeNode = null, lastActionReport = msg) }
        return@withContext false to msg
      }

      val isThresholdNode = node.endsWith("charge_control_limit_max")
      val currentPercent = readCurrentBatteryPercent()
      if (!isThresholdNode && targetPercent < 100 && currentPercent in 0 until targetPercent) {
        val msg =
          "Batería actual en $currentPercent % (< $targetPercent %). El nodo ${node.substringAfterLast('/')} " +
            "solo pausa la carga de inmediato; aplícalo al alcanzar $targetPercent %."
        _status.update { it.copy(lastActionReport = msg) }
        return@withContext false to msg
      }

      val valueToWrite =
        when {
          isThresholdNode -> targetPercent.toString()
          node.endsWith("input_suspend") || node.endsWith("batt_slate_mode") ->
            if (targetPercent < 100) "1" else "0"
          else -> if (targetPercent < 100) "0" else "1"
        }

      val result = runRootCommand("printf '%s' '$valueToWrite' > '$node'")
      val nodeName = node.substringAfterLast('/')
      val message =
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
      _status.update {
        it.copy(
          activeChargeLimitPercent = if (result.succeeded) targetPercent else it.activeChargeLimitPercent,
          lastActionReport = message,
        )
      }
      result.succeeded to message
    }

  /**
   * Escanea residuos seguros (ANR, `/data/local/tmp` y carpetas `Android/data` de apps realmente
   * desinstaladas en todos los usuarios mediante `pm list packages -a`).
   */
  suspend fun scanSafeOrphans(): PowerRootStatus =
    withContext(Dispatchers.IO) {
      currentCoroutineContext().ensureActive()
      if (!_status.value.rootGranted && !refreshRootStatus().rootGranted) {
        return@withContext _status.value
      }

      val candidates = mutableListOf<RootOrphanCandidate>()
      var skippedErrors = 0

      skippedErrors += scanDirectoryEntries("/data/anr", "Trazas ANR", candidates)
      currentCoroutineContext().ensureActive()
      skippedErrors += scanDirectoryEntries("/data/local/tmp", "Temporal ADB", candidates)
      currentCoroutineContext().ensureActive()

      val rootInstalledPackages = queryInstalledPackagesViaRoot()
      if (rootInstalledPackages == null) {
        skippedErrors += 1
      } else {
        val pmPackages =
          runCatching {
            context.packageManager.getInstalledPackages(0).map { it.packageName }.toSet()
          }.getOrDefault(emptySet())
        val installedPackages = rootInstalledPackages + pmPackages

        val dataResult = runRootCommand("ls -1 /data/media/0/Android/data 2>/dev/null")
        if (dataResult.succeeded) {
          dataResult.output.lineSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() && !installedPackages.contains(it) }
            .take(25)
            .forEach { orphanPkg ->
              currentCoroutineContext().ensureActive()
              val fullPath = "/data/media/0/Android/data/$orphanPkg"
              if (PowerRootGuard.isSafeOrphanPath(fullPath) && isNotSymbolicLink(fullPath)) {
                val sizeKb = readSizeKb(fullPath)
                candidates.add(
                  RootOrphanCandidate(
                    path = fullPath,
                    categoryLabel = "Carpeta huérfana ($orphanPkg)",
                    sizeBytes = sizeKb * 1024L,
                  ),
                )
              }
            }
        } else if (dataResult.failureKind == ExecutionFailureKind.PERMISSION_OR_POLICY_BLOCKED ||
          dataResult.failureKind == ExecutionFailureKind.TIMEOUT
        ) {
          skippedErrors += 1
        }
      }

      val sorted = candidates.sortedByDescending { it.sizeBytes }.take(30)
      val report =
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
      val updated = _status.value.copy(orphanCandidates = sorted, lastActionReport = report)
      _status.value = updated
      updated
    }

  /**
   * Elimina un único residuo validado por [PowerRootGuard] con doble verificación de paquete y
   * script atómico en una sola invocación `su -c` para erradicar ventanas TOCTOU.
   */
  suspend fun deleteSafeOrphan(path: String): Pair<Boolean, String> =
    withContext(Dispatchers.IO) {
      currentCoroutineContext().ensureActive()
      if (!PowerRootGuard.isSafeOrphanPath(path)) {
        return@withContext false to "Ruta bloqueada por el escudo de confinamiento de NextTools."
      }
      if (!_status.value.rootGranted && !refreshRootStatus().rootGranted) {
        return@withContext false to "Se requiere acceso Root verificado para eliminar este residuo."
      }
      val maybePkg = PowerRootGuard.extractAndroidDataPackage(path)
      if (maybePkg != null) {
        val installedLocal =
          runCatching { context.packageManager.getPackageInfo(maybePkg, 0); true }.getOrDefault(false)
        val rootInstalled = queryInstalledPackagesViaRoot()
        if (installedLocal || rootInstalled == null || rootInstalled.contains(maybePkg)) {
          val msg =
            if (rootInstalled == null) {
              "No se pudo verificar el registro global de paquetes; eliminación cancelada por seguridad."
            } else {
              "Protección activa: $maybePkg sigue instalada en el equipo."
            }
          return@withContext false to msg
        }
      }

      val atomicScript = buildAtomicDeleteScript(path)
      val result = runRootCommand(atomicScript)
      val leaf = path.substringAfterLast('/')
      val (ok, removeFromList, message) =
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

      _status.update { current ->
        current.copy(
          orphanCandidates =
            if (removeFromList) current.orphanCandidates.filterNot { it.path == path }
            else current.orphanCandidates,
          lastActionReport = message,
        )
      }
      ok to message
    }

  /**
   * Aplica un gobernador de CPU validado y verifica que al menos un núcleo aceptó la escritura.
   */
  suspend fun applyCpuGovernor(governor: String): Pair<Boolean, String> =
    withContext(Dispatchers.IO) {
      currentCoroutineContext().ensureActive()
      if (!PowerRootGuard.isAllowedCpuGovernor(governor)) {
        return@withContext false to "Gobernador '$governor' rechazado por lista blanca de seguridad."
      }
      if (!_status.value.rootGranted && !refreshRootStatus().rootGranted) {
        return@withContext false to "Se requiere acceso Root para modificar el gobernador de CPU."
      }
      val script =
        "written=0; for f in /sys/devices/system/cpu/cpu*/cpufreq/scaling_governor; do " +
          "if [ -w \"\$f\" ] && printf '%s' '$governor' > \"\$f\"; then written=\$((written+1)); fi; " +
          "done; echo \"\$written\"; [ \"\$written\" -gt 0 ]"
      val result = runRootCommand(script)
      val appliedCores = result.output.lineSequence().map { it.trim() }.lastOrNull { it.isNotEmpty() }?.toIntOrNull()
      val message =
        when {
          result.succeeded && appliedCores != null && appliedCores > 0 ->
            "Gobernador de CPU aplicado en $appliedCores núcleo(s): $governor."
          result.succeeded ->
            "Gobernador de CPU aplicado en los núcleos disponibles: $governor."
          else ->
            "Ningún núcleo aceptó el gobernador $governor: ${result.diagnosticMessage}"
        }
      _status.update {
        it.copy(
          currentGovernor = if (result.succeeded) governor else it.currentGovernor,
          lastActionReport = message,
        )
      }
      result.succeeded to message
    }

  /**
   * Ejecuta un comando de gobernanza estrictamente validado por [PrivilegeCommandPolicy] usando Root
   * cuando el usuario opera en Nivel 3 sin Shizuku activo.
   */
  suspend fun executeGovernanceCommand(args: Array<String>): Pair<Boolean, String> =
    withContext(Dispatchers.IO) {
      currentCoroutineContext().ensureActive()
      if (!PrivilegeCommandPolicy.isAllowedCommand(args, context.packageName)) {
        return@withContext false to "Comando bloqueado por la política de seguridad de NextTools."
      }
      if (!_status.value.rootGranted && !refreshRootStatus().rootGranted) {
        return@withContext false to "Se requiere acceso Root verificado para esta acción."
      }
      val commandLine = args.joinToString(" ") { token -> "'${token.replace("'", "")}'" }
      val result = runRootCommand(commandLine)
      if (result.succeeded) {
        true to result.output.ifBlank { "OK" }
      } else {
        false to result.diagnosticMessage
      }
    }

  private fun buildAtomicDeleteScript(path: String): String =
    "TARGET='$path'; " +
      "[ -e \"\$TARGET\" ] || [ -L \"\$TARGET\" ] || exit $EXIT_NOT_FOUND; " +
      "[ ! -L \"\$TARGET\" ] || exit $EXIT_SYMLINK; " +
      "CANON=\$(readlink -f -- \"\$TARGET\" 2>/dev/null) || exit $EXIT_CANONICAL_FAIL; " +
      "case \"\$CANON\" in /data/anr/*|/data/local/tmp/*|/data/media/0/Android/data/*) ;; *) exit $EXIT_OUTSIDE_ALLOWLIST ;; esac; " +
      "[ ! -L \"\$CANON\" ] || exit $EXIT_SYMLINK; " +
      "rm -rf -- \"\$CANON\""

  private suspend fun queryInstalledPackagesViaRoot(): Set<String>? {
    val result = runRootCommand("pm list packages -a 2>/dev/null", timeoutMs = ROOT_TIMEOUT_MS)
    if (!result.succeeded) return null
    val parsed =
      result.output.lineSequence()
        .map { it.trim() }
        .filter { it.startsWith("package:") }
        .map { it.removePrefix("package:").trim() }
        .filter { it.isNotBlank() }
        .toSet()
    return parsed.takeIf { it.isNotEmpty() }
  }

  private fun readCurrentBatteryPercent(): Int {
    val manager = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
    val prop = runCatching { manager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) }.getOrNull()
    if (prop != null && prop in 0..100) return prop
    val sticky = runCatching { context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) }.getOrNull()
    val level = sticky?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
    val scale = sticky?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
    return if (level >= 0 && scale > 0) ((level * 100) / scale).coerceIn(0, 100) else -1
  }

  private suspend fun scanDirectoryEntries(
    baseDir: String,
    category: String,
    target: MutableList<RootOrphanCandidate>,
  ): Int {
    val result = runRootCommand("ls -1 '$baseDir' 2>/dev/null")
    if (!result.succeeded) {
      return if (result.failureKind == ExecutionFailureKind.TIMEOUT ||
        result.failureKind == ExecutionFailureKind.PERMISSION_OR_POLICY_BLOCKED
      ) 1 else 0
    }
    result.output.lineSequence()
      .map { it.trim() }
      .filter { it.isNotBlank() }
      .take(15)
      .forEach { name ->
        currentCoroutineContext().ensureActive()
        val fullPath = "$baseDir/$name"
        if (PowerRootGuard.isSafeOrphanPath(fullPath) && isNotSymbolicLink(fullPath)) {
          target.add(
            RootOrphanCandidate(
              path = fullPath,
              categoryLabel = category,
              sizeBytes = readSizeKb(fullPath) * 1024L,
            ),
          )
        }
      }
    return 0
  }

  private suspend fun isNotSymbolicLink(path: String): Boolean =
    runRootCommand("test ! -L '$path'", timeoutMs = ROOT_FAST_TIMEOUT_MS).succeeded

  private suspend fun readSizeKb(path: String): Long {
    val result = runRootCommand("du -sk -- '$path' 2>/dev/null", timeoutMs = ROOT_FAST_TIMEOUT_MS)
    if (!result.succeeded) return 0L
    return result.output.trim().split(Regex("\\s+")).firstOrNull()?.toLongOrNull() ?: 0L
  }

  private suspend fun detectSupportedChargeNode(): String? {
    for (node in PowerRootGuard.ALLOWED_CHARGE_CONTROL_NODES) {
      currentCoroutineContext().ensureActive()
      val result = runRootCommand("test -w '$node'", timeoutMs = ROOT_FAST_TIMEOUT_MS)
      if (result.succeeded) return node
    }
    return null
  }

  private suspend fun readRootGovernors(): List<String> {
    val result = runRootCommand("cat /sys/devices/system/cpu/cpu0/cpufreq/scaling_available_governors 2>/dev/null", ROOT_FAST_TIMEOUT_MS)
    if (!result.succeeded) return emptyList()
    return result.output.trim().split(Regex("\\s+")).filter { PowerRootGuard.isAllowedCpuGovernor(it) }
  }

  private suspend fun readCurrentGovernor(): String? {
    val result = runRootCommand("cat /sys/devices/system/cpu/cpu0/cpufreq/scaling_governor 2>/dev/null", ROOT_FAST_TIMEOUT_MS)
    return if (result.succeeded) result.output.trim().ifBlank { null } else null
  }

  private suspend fun runRootCommand(command: String, timeoutMs: Long = ROOT_TIMEOUT_MS): WatchedProcessResult =
    ProcessWatchdogExecutor.execute(listOf("su", "-c", command), timeoutMs, MAX_OUTPUT_CHARS)

  companion object {
    private const val ROOT_TIMEOUT_MS = 8_000L
    private const val ROOT_PROBE_TIMEOUT_MS = 5_000L
    private const val ROOT_FAST_TIMEOUT_MS = 3_500L
    private const val MAX_OUTPUT_CHARS = 32_768
    private const val EXIT_NOT_FOUND = 44
    private const val EXIT_SYMLINK = 45
    private const val EXIT_CANONICAL_FAIL = 46
    private const val EXIT_OUTSIDE_ALLOWLIST = 47
  }
}
