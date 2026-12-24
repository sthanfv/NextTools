package com.nexttools.app.data.privilege

import android.content.Context
import android.content.Intent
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
 * - Todos los subprocesos `su` corren bajo [ProcessWatchdogExecutor] con temporizador daemon.
 * - Verifica paquetes instalados globalmente (`pm list packages -a`) antes de clasificar carpetas
 *   huérfanas en `/data/media/0/Android/data` (evitando falsos positivos en Android 11–16).
 * - Erradica ventanas TOCTOU con verificación canónica, bloqueo de symlinks y borrado atómico.
 */
class RootPowerBackend(private val context: Context) {

  private val _status =
    MutableStateFlow(
      PowerRootStatus(
        isPowerBuild = true,
        lastActionReport = "Acceso Root disponible. Buscando Magisk, KernelSU o APatch sin abrir ventanas.",
      ),
    )
  val status: StateFlow<PowerRootStatus> = _status.asStateFlow()

  /** Detecta gestor Root y presencia de `su` sin ejecutar procesos ni lanzar diálogos. */
  fun detectRootEnvironmentPassively(): PowerRootStatus {
    val installed = RootPowerBackendHelpers.detectInstalledRootManagerPackages(context)
    val pkg = RootPowerBackendHelpers.findPrimaryRootManagerPackage(installed)
    val label = PowerRootGuard.classifyRootManagerLabel(installed)
    val suVisible = RootPowerBackendHelpers.hasPassiveSuBinary()
    _status.update { cur ->
      val effectiveLabel = if (cur.rootGranted && cur.detectedRootManagerLabel != "Sin comprobar") cur.detectedRootManagerLabel else label
      cur.copy(
        isPowerBuild = true,
        detectedRootManagerLabel = effectiveLabel,
        detectedRootManagerPackage = pkg ?: cur.detectedRootManagerPackage,
        passiveSuBinaryDetected = suVisible || cur.rootGranted,
        passiveDetectionChecked = true,
        lastActionReport =
          if (cur.rootGranted) cur.lastActionReport
          else PowerRootGuard.buildPassiveRootStatusMessage(effectiveLabel, suVisible, rootGranted = false),
      )
    }
    return _status.value
  }

  fun createOpenRootManagerIntent(): Intent? =
    RootPowerBackendHelpers.createOpenManagerIntent(context, _status.value.detectedRootManagerPackage)

  fun setAdvancedSystemWritesUnlocked(unlocked: Boolean): PowerRootStatus {
    val msg =
      if (unlocked) "Ajustes profundos desbloqueados: ya puedes limitar la carga, cambiar el ritmo del procesador y limpiar archivos sobrantes."
      else "Modo seguro activado: Root solo consulta datos y detiene apps sin tocar ajustes del sistema."
    _status.update { it.copy(advancedSystemWritesUnlocked = unlocked, lastActionReport = msg) }
    return _status.value
  }

  suspend fun refreshRootStatus(): PowerRootStatus =
    withContext(Dispatchers.IO) {
      currentCoroutineContext().ensureActive()
      val installedManagers = RootPowerBackendHelpers.detectInstalledRootManagerPackages(context)
      val managerPkg = RootPowerBackendHelpers.findPrimaryRootManagerPackage(installedManagers)
      val suVisible = RootPowerBackendHelpers.hasPassiveSuBinary()
      val identity = runRootCommand("id", timeoutMs = RootPowerBackendHelpers.ROOT_PROBE_TIMEOUT_MS)
      val hasRoot = identity.succeeded && identity.output.contains("uid=0")
      if (!hasRoot) {
        val managerLabel = PowerRootGuard.classifyRootManagerLabel(installedManagers)
        val denied =
          PowerRootStatus(
            isPowerBuild = true,
            rootGranted = false,
            detectedRootManagerLabel = managerLabel,
            detectedRootManagerPackage = managerPkg,
            passiveSuBinaryDetected = suVisible,
            passiveDetectionChecked = true,
            advancedSystemWritesUnlocked = false,
            lastActionReport =
              RootPowerBackendHelpers.buildDeniedRootReason(
                failureKind = identity.failureKind ?: ExecutionFailureKind.UNKNOWN,
                managerLabel = managerLabel,
              ),
          )
        _status.value = denied
        return@withContext denied
      }

      val suVersion =
        ProcessWatchdogExecutor.execute(
          listOf("su", "-v"),
          RootPowerBackendHelpers.ROOT_VERSION_TIMEOUT_MS,
          512,
        )
      val managerLabel =
        PowerRootGuard.classifyRootManagerLabel(
          installedPackages = installedManagers,
          suVersionOutput = if (suVersion.succeeded) suVersion.output else "",
        )
      val chargeNode = detectSupportedChargeNode()
      val governors = readRootGovernors()
      val currentGov = readCurrentGovernor()
      val updated =
        _status.value.copy(
          isPowerBuild = true,
          rootGranted = true,
          detectedRootManagerLabel = managerLabel,
          detectedRootManagerPackage = managerPkg,
          passiveSuBinaryDetected = true,
          passiveDetectionChecked = true,
          chargeLimitSupported = chargeNode != null,
          detectedChargeNode = chargeNode,
          availableGovernors = governors,
          currentGovernor = currentGov,
          lastActionReport =
            "Root verificado (uid 0 • $managerLabel) • Diagnóstico profundo y detención segura de apps activos.",
        )
      _status.value = updated
      updated
    }

  suspend fun applyChargeLimit(targetPercent: Int): Pair<Boolean, String> =
    withContext(Dispatchers.IO) {
      currentCoroutineContext().ensureActive()
      if (!_status.value.advancedSystemWritesUnlocked) {
        return@withContext false to RootPowerBackendHelpers.LOCKED_WRITES_MESSAGE
      }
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

      val (isThresholdNode, valueToWrite) = RootPowerBackendHelpers.resolveChargeControlWrite(node, targetPercent)
      val currentPercent = RootPowerBackendHelpers.readCurrentBatteryPercent(context)
      if (!isThresholdNode && targetPercent < 100 && currentPercent in 0 until targetPercent) {
        val msg =
          "Batería actual en $currentPercent % (< $targetPercent %). El nodo ${node.substringAfterLast('/')} " +
            "solo pausa la carga de inmediato; aplícalo al alcanzar $targetPercent %."
        _status.update { it.copy(lastActionReport = msg) }
        return@withContext false to msg
      }

      val result = runRootCommand("printf '%s' '$valueToWrite' > '$node'")
      val message =
        RootPowerBackendHelpers.buildChargeControlMessage(
          nodeName = node.substringAfterLast('/'),
          isThresholdNode = isThresholdNode,
          targetPercent = targetPercent,
          currentPercent = currentPercent,
          result = result,
        )
      _status.update {
        it.copy(
          activeChargeLimitPercent = if (result.succeeded) targetPercent else it.activeChargeLimitPercent,
          lastActionReport = message,
        )
      }
      result.succeeded to message
    }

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
        skippedErrors += scanOrphanAndroidData(rootInstalledPackages, candidates)
      }

      val sorted = candidates.sortedByDescending { it.sizeBytes }.take(30)
      val report = RootPowerBackendHelpers.buildOrphanScanReport(sorted, skippedErrors)
      val updated = _status.value.copy(orphanCandidates = sorted, lastActionReport = report)
      _status.value = updated
      updated
    }

  @android.annotation.SuppressLint("QueryPermissionsNeeded") private suspend fun scanOrphanAndroidData(
    rootInstalledPackages: Set<String>,
    candidates: MutableList<RootOrphanCandidate>,
  ): Int {
    val pmPackages =
      runCatching {
        context.packageManager.getInstalledPackages(0).map { it.packageName }.toSet()
      }.getOrDefault(emptySet())
    val installedPackages = rootInstalledPackages + pmPackages
    val dataResult = runRootCommand("ls -1 /data/media/0/Android/data 2>/dev/null")
    if (!dataResult.succeeded) {
      return if (dataResult.failureKind == ExecutionFailureKind.PERMISSION_OR_POLICY_BLOCKED ||
        dataResult.failureKind == ExecutionFailureKind.TIMEOUT
      ) 1 else 0
    }
    dataResult.output.lineSequence()
      .map { it.trim() }
      .filter { it.isNotBlank() && !installedPackages.contains(it) }
      .take(25)
      .forEach { orphanPkg ->
        currentCoroutineContext().ensureActive()
        val fullPath = "/data/media/0/Android/data/$orphanPkg"
        if (PowerRootGuard.isSafeOrphanPath(fullPath) && isNotSymbolicLink(fullPath)) {
          candidates.add(
            RootOrphanCandidate(
              path = fullPath,
              categoryLabel = "Carpeta huérfana ($orphanPkg)",
              sizeBytes = readSizeKb(fullPath) * 1024L,
            ),
          )
        }
      }
    return 0
  }

  suspend fun deleteSafeOrphan(path: String): Pair<Boolean, String> =
    withContext(Dispatchers.IO) {
      currentCoroutineContext().ensureActive()
      if (!_status.value.advancedSystemWritesUnlocked) {
        return@withContext false to RootPowerBackendHelpers.LOCKED_WRITES_MESSAGE
      }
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

      val result = runRootCommand(RootPowerBackendHelpers.buildAtomicDeleteScript(path))
      val (ok, removeFromList, message) =
        RootPowerBackendHelpers.mapOrphanDeleteOutcome(path.substringAfterLast('/'), result)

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

  suspend fun applyCpuGovernor(governor: String): Pair<Boolean, String> =
    withContext(Dispatchers.IO) {
      currentCoroutineContext().ensureActive()
      if (!_status.value.advancedSystemWritesUnlocked) {
        return@withContext false to RootPowerBackendHelpers.LOCKED_WRITES_MESSAGE
      }
      if (!PowerRootGuard.isAllowedCpuGovernor(governor)) {
        return@withContext false to "Gobernador '$governor' rechazado por lista blanca de seguridad."
      }
      if (!_status.value.rootGranted && !refreshRootStatus().rootGranted) {
        return@withContext false to "Se requiere acceso Root para modificar el gobernador de CPU."
      }
      val result = runRootCommand(RootPowerBackendHelpers.buildCpuGovernorScript(governor))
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
   * Ejecuta lecturas de diagnóstico `dumpsys` estrictamente permitidas por [PrivilegeCommandPolicy]
   * solo cuando Root ya fue concedido por el usuario (nunca abre ventanas emergentes inesperadas).
   */
  suspend fun readPrivilegedDumpsys(args: Array<String>): Pair<Boolean, String> =
    withContext(Dispatchers.IO) {
      currentCoroutineContext().ensureActive()
      if (args.firstOrNull() != "dumpsys" || !PrivilegeCommandPolicy.isAllowedCommand(args, context.packageName)) {
        return@withContext false to "Lectura dumpsys bloqueada por la política de seguridad de NextTools."
      }
      if (!_status.value.rootGranted) {
        return@withContext false to "Verifica primero el acceso Root para habilitar diagnósticos profundos."
      }
      val shellCommand = RootPowerBackendHelpers.buildReadOnlyDumpsysShellCommand(args)
      val result =
        ProcessWatchdogExecutor.execute(
          listOf("su", "-c", shellCommand),
          RootPowerBackendHelpers.ROOT_DIAGNOSTIC_TIMEOUT_MS,
          RootPowerBackendHelpers.ROOT_DIAGNOSTIC_MAX_CHARS,
        )
      if (result.succeeded) {
        true to PowerRootGuard.filterPrivilegedDumpsysOutput(args, result.output)
      } else {
        false to result.diagnosticMessage
      }
    }

  suspend fun executeGovernanceCommand(args: Array<String>): Pair<Boolean, String> =
    withContext(Dispatchers.IO) {
      currentCoroutineContext().ensureActive()
      if (!PrivilegeCommandPolicy.isAllowedCommand(args, context.packageName)) {
        return@withContext false to "Comando bloqueado por la política de seguridad de NextTools."
      }
      if (!_status.value.rootGranted && !refreshRootStatus().rootGranted) {
        return@withContext false to "Se requiere acceso Root verificado para esta acción."
      }
      if (args.any { it.contains('\'') || it.contains('"') }) {
        return@withContext false to "Comando bloqueado por contener comillas no permitidas."
      }
      val commandLine = args.joinToString(" ") { token -> "'$token'" }
      val result = runRootCommand(commandLine)
      if (result.succeeded) true to result.output.ifBlank { "OK" }
      else false to result.diagnosticMessage
    }

  private suspend fun queryInstalledPackagesViaRoot(): Set<String>? {
    val result = runRootCommand("pm list packages -a 2>/dev/null", RootPowerBackendHelpers.ROOT_TIMEOUT_MS)
    if (!result.succeeded) return null
    return RootPowerBackendHelpers.parseInstalledPackagesOutput(result.output)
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
          target.add(RootOrphanCandidate(fullPath, category, readSizeKb(fullPath) * 1024L))
        }
      }
    return 0
  }

  private suspend fun isNotSymbolicLink(path: String): Boolean =
    runRootCommand("test ! -L '$path'", RootPowerBackendHelpers.ROOT_FAST_TIMEOUT_MS).succeeded

  private suspend fun readSizeKb(path: String): Long {
    val result = runRootCommand("du -sk -- '$path' 2>/dev/null", RootPowerBackendHelpers.ROOT_FAST_TIMEOUT_MS)
    if (!result.succeeded) return 0L
    return result.output.trim().split(Regex("\\s+")).firstOrNull()?.toLongOrNull() ?: 0L
  }

  private suspend fun detectSupportedChargeNode(): String? {
    for (node in PowerRootGuard.ALLOWED_CHARGE_CONTROL_NODES) {
      currentCoroutineContext().ensureActive()
      if (runRootCommand("test -w '$node'", RootPowerBackendHelpers.ROOT_FAST_TIMEOUT_MS).succeeded) return node
    }
    return null
  }

  private suspend fun readRootGovernors(): List<String> {
    val result =
      runRootCommand(
        "cat /sys/devices/system/cpu/cpu0/cpufreq/scaling_available_governors 2>/dev/null",
        RootPowerBackendHelpers.ROOT_FAST_TIMEOUT_MS,
      )
    if (!result.succeeded) return emptyList()
    return result.output.trim().split(Regex("\\s+")).filter { PowerRootGuard.isAllowedCpuGovernor(it) }
  }

  private suspend fun readCurrentGovernor(): String? {
    val result =
      runRootCommand(
        "cat /sys/devices/system/cpu/cpu0/cpufreq/scaling_governor 2>/dev/null",
        RootPowerBackendHelpers.ROOT_FAST_TIMEOUT_MS,
      )
    return if (result.succeeded) result.output.trim().ifBlank { null } else null
  }

  private suspend fun runRootCommand(
    command: String,
    timeoutMs: Long = RootPowerBackendHelpers.ROOT_TIMEOUT_MS,
  ): WatchedProcessResult =
    ProcessWatchdogExecutor.execute(
      listOf("su", "-c", command),
      timeoutMs,
      RootPowerBackendHelpers.MAX_OUTPUT_CHARS,
    )
}
