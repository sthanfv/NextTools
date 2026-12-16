package com.nexttools.app.data.privilege

import android.content.Context
import com.nexttools.app.core.execution.ExecutionFailureKind
import com.nexttools.app.core.execution.ProcessWatchdogExecutor
import com.nexttools.app.core.execution.WatchedProcessResult
import com.nexttools.app.core.privilege.PowerRootGuard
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
 *   independiente para eliminar bloqueos infinitos en `readLine()` si Magisk/KernelSU no responde
 *   o si SELinux/antivirus bloquea la llamada.
 * - Comprueba cancelación cooperativa (`ensureActive()`) entre pasos para no quedar consumiendo
 *   recursos al salir de la pantalla o cancelar la tarea.
 * - Distingue explícitamente permiso denegado, timeout por watchdog, proceso matado por señal
 *   o nodo sysfs/ruta inexistente.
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
        val denied =
          PowerRootStatus(
            isPowerBuild = true,
            rootGranted = false,
            lastActionReport = reason,
          )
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
   * Aplica un límite físico de carga (60–100 %) únicamente en un nodo sysfs de la lista blanca
   * y valida que el nodo siga existiendo antes de escribir.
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

      val valueToWrite =
        when {
          node.endsWith("charge_control_limit_max") -> targetPercent.toString()
          node.endsWith("input_suspend") || node.endsWith("batt_slate_mode") ->
            if (targetPercent < 100) "1" else "0"
          else -> if (targetPercent < 100) "0" else "1"
        }

      val result = runRootCommand("printf '%s' '$valueToWrite' > '$node'")
      val message =
        if (result.succeeded) {
          "Límite de carga aplicado ($targetPercent %) en ${node.substringAfterLast('/')}."
        } else {
          "El kernel rechazó la escritura en ${node.substringAfterLast('/')}: ${result.diagnosticMessage}"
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
   * Escanea residuos seguros (ANR, /data/local/tmp y carpetas Android/data de apps desinstaladas)
   * respetando cancelación cooperativa y abortando si el acceso Root se revoca durante el proceso.
   */
  suspend fun scanSafeOrphans(): PowerRootStatus =
    withContext(Dispatchers.IO) {
      currentCoroutineContext().ensureActive()
      if (!_status.value.rootGranted && !refreshRootStatus().rootGranted) {
        return@withContext _status.value
      }

      val installedPackages =
        runCatching {
          context.packageManager.getInstalledPackages(0).map { it.packageName }.toSet()
        }.getOrDefault(emptySet())

      val candidates = mutableListOf<RootOrphanCandidate>()
      var skippedErrors = 0

      skippedErrors += scanDirectoryEntries("/data/anr", "Trazas ANR", candidates)
      currentCoroutineContext().ensureActive()
      skippedErrors += scanDirectoryEntries("/data/local/tmp", "Temporal ADB", candidates)
      currentCoroutineContext().ensureActive()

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

      val sorted = candidates.sortedByDescending { it.sizeBytes }.take(30)
      val report =
        when {
          sorted.isEmpty() && skippedErrors > 0 ->
            "Escaneo parcial: $skippedErrors ruta(s) no respondieron o fueron bloqueadas por el sistema."
          sorted.isEmpty() ->
            "No se encontraron residuos seguros pendientes de limpieza."
          skippedErrors > 0 ->
            "${sorted.size} residuos seguros detectados ($skippedErrors ruta(s) omitidas por bloqueo/timeout)."
          else ->
            "${sorted.size} elementos residuales seguros detectados listos para revisión."
        }
      val updated = _status.value.copy(orphanCandidates = sorted, lastActionReport = report)
      _status.value = updated
      updated
    }

  /**
   * Elimina un único residuo previamente validado por [PowerRootGuard] y verificación de paquete no instalado.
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
        val stillInstalled =
          runCatching { context.packageManager.getPackageInfo(maybePkg, 0); true }.getOrDefault(false)
        if (stillInstalled) {
          return@withContext false to "Protección activa: $maybePkg sigue instalada en el equipo."
        }
      }

      if (!isNotSymbolicLink(path)) {
        return@withContext false to "Enlace simbólico detectado y bloqueado por seguridad."
      }

      val existsCheck = runRootCommand("test -e '$path'")
      if (!existsCheck.succeeded) {
        val msg = "El residuo ${path.substringAfterLast('/')} ya no existe en disco; lista actualizada."
        _status.update { cur ->
          cur.copy(
            orphanCandidates = cur.orphanCandidates.filterNot { it.path == path },
            lastActionReport = msg,
          )
        }
        return@withContext true to msg
      }

      val canonicalCheck = runRootCommand("readlink -f -- '$path'", timeoutMs = ROOT_FAST_TIMEOUT_MS)
      val canonicalPath = canonicalCheck.output.lineSequence().firstOrNull()?.trim().orEmpty()
      if (!canonicalCheck.succeeded || !PowerRootGuard.isSafeOrphanPath(canonicalPath)) {
        return@withContext false to "La ruta real apunta fuera del área permitida; eliminación cancelada."
      }

      val result = runRootCommand("test ! -L '$canonicalPath' && rm -rf -- '$canonicalPath'")
      val message =
        if (result.succeeded) "Residuo eliminado correctamente: ${path.substringAfterLast('/')}."
        else "No se pudo eliminar el residuo: ${result.diagnosticMessage}"

      _status.update { current ->
        current.copy(
          orphanCandidates =
            if (result.succeeded) current.orphanCandidates.filterNot { it.path == path }
            else current.orphanCandidates,
          lastActionReport = message,
        )
      }
      result.succeeded to message
    }

  /**
   * Aplica un gobernador de CPU validado en todos los núcleos disponibles.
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
      val result =
        runRootCommand(
          "for f in /sys/devices/system/cpu/cpu*/cpufreq/scaling_governor; do [ -w \"\$f\" ] && printf '%s' '$governor' > \"\$f\"; done",
        )
      val message =
        if (result.succeeded) "Gobernador de CPU aplicado en todos los núcleos: $governor."
        else "No se pudo escribir el gobernador $governor: ${result.diagnosticMessage}"
      _status.update {
        it.copy(
          currentGovernor = if (result.succeeded) governor else it.currentGovernor,
          lastActionReport = message,
        )
      }
      result.succeeded to message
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
    val result =
      runRootCommand(
        "cat /sys/devices/system/cpu/cpu0/cpufreq/scaling_available_governors 2>/dev/null",
        timeoutMs = ROOT_FAST_TIMEOUT_MS,
      )
    if (!result.succeeded) return emptyList()
    return result.output.trim().split(Regex("\\s+")).filter { PowerRootGuard.isAllowedCpuGovernor(it) }
  }

  private suspend fun readCurrentGovernor(): String? {
    val result =
      runRootCommand(
        "cat /sys/devices/system/cpu/cpu0/cpufreq/scaling_governor 2>/dev/null",
        timeoutMs = ROOT_FAST_TIMEOUT_MS,
      )
    return if (result.succeeded) result.output.trim().ifBlank { null } else null
  }

  private suspend fun runRootCommand(
    command: String,
    timeoutMs: Long = ROOT_TIMEOUT_MS,
  ): WatchedProcessResult =
    ProcessWatchdogExecutor.execute(
      command = listOf("su", "-c", command),
      timeoutMs = timeoutMs,
      maxOutputChars = MAX_OUTPUT_CHARS,
    )

  companion object {
    private const val ROOT_TIMEOUT_MS = 8_000L
    private const val ROOT_PROBE_TIMEOUT_MS = 5_000L
    private const val ROOT_FAST_TIMEOUT_MS = 3_500L
    private const val MAX_OUTPUT_CHARS = 32_768
  }
}
