package com.nexttools.app.core.privilege

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.DeadObjectException
import android.os.IBinder
import android.os.RemoteException
import com.nexttools.app.BuildConfig
import com.nexttools.app.data.governance.SystemGovernanceRepository
import com.nexttools.app.domain.model.ActivePrivilegeTier
import com.nexttools.app.domain.model.PrivilegeBridgeState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku

/**
 * Puente de ejecución Nivel 2 mediante Shizuku (`uid 2000`) con auto-reparación ante caídas
 * del Binder/OEM, watchdog duro en llamadas remotas y degradación transparente a Nivel 1.
 */
class ShizukuPrivilegeBridge(private val context: Context) {

  private val _state = MutableStateFlow(PrivilegeBridgeState(rootBuildEnabled = BuildConfig.POWER_ROOT_ENABLED))
  val state: StateFlow<PrivilegeBridgeState> = _state.asStateFlow()

  private val bindMutex = Mutex()
  @Volatile private var remoteService: IShellUserService? = null
  @Volatile private var pendingConnection: CompletableDeferred<IShellUserService?>? = null

  private val userServiceArgs by lazy {
    Shizuku.UserServiceArgs(ComponentName(context.packageName, ShizukuShellUserService::class.java.name))
      .daemon(false)
      .processNameSuffix("shizuku_shell")
      .debuggable(BuildConfig.DEBUG)
      .version(BuildConfig.VERSION_CODE)
  }

  private val serviceConnection =
    object : ServiceConnection {
      override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
        val bound = if (service != null && service.pingBinder()) IShellUserService.Stub.asInterface(service) else null
        remoteService = bound
        pendingConnection?.complete(bound)
        pendingConnection = null
        refreshState()
      }

      override fun onServiceDisconnected(name: ComponentName?) {
        remoteService = null
        pendingConnection?.complete(null)
        pendingConnection = null
        refreshState()
      }
    }

  private val binderReceivedListener = Shizuku.OnBinderReceivedListener { refreshState() }
  private val binderDeadListener =
    Shizuku.OnBinderDeadListener {
      remoteService = null
      pendingConnection?.complete(null)
      pendingConnection = null
      refreshState()
    }
  private val permissionResultListener =
    Shizuku.OnRequestPermissionResultListener { requestCode, _ ->
      if (requestCode == SHIZUKU_PERMISSION_REQUEST_CODE) {
        refreshState()
      }
    }

  init {
    runCatching {
      Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
      Shizuku.addBinderDeadListener(binderDeadListener)
      Shizuku.addRequestPermissionResultListener(permissionResultListener)
    }
    refreshState()
  }

  /**
   * Actualiza el estado de disponibilidad de Shizuku y del nivel activo (Nivel 1 / 2 / 3).
   */
  fun refreshState(rootGranted: Boolean = _state.value.rootGranted): PrivilegeBridgeState {
    val installed = isShizukuInstalled()
    val binderAlive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
    val granted =
      if (binderAlive) {
        runCatching {
          !Shizuku.isPreV11() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
      } else {
        false
      }
    val bound = remoteService?.asBinder()?.pingBinder() == true
    val activeTier =
      when {
        BuildConfig.POWER_ROOT_ENABLED && rootGranted -> ActivePrivilegeTier.LEVEL_3_ROOT
        binderAlive && granted -> ActivePrivilegeTier.LEVEL_2_SHIZUKU
        else -> ActivePrivilegeTier.LEVEL_1_PUBLIC_SDK
      }
    val summary =
      when {
        activeTier == ActivePrivilegeTier.LEVEL_3_ROOT ->
          "Control total activo: límite de carga, modo de energía y limpieza profunda disponibles."
        activeTier == ActivePrivilegeTier.LEVEL_2_SHIZUKU ->
          "Modo avanzado activo: limpieza de temporales, pausa de apps y desgaste real de batería listos."
        binderAlive && !granted ->
          "Shizuku está listo. Acepta el permiso para activar las funciones avanzadas."
        installed ->
          "Shizuku está instalado pero apagado. Ábrelo primero para activar las funciones avanzadas."
        else ->
          "Funcionando en modo normal. Instala Shizuku si quieres activar las funciones avanzadas opcionales."
      }

    val snapshot =
      PrivilegeBridgeState(
        shizukuInstalled = installed,
        shizukuBinderAlive = binderAlive,
        shizukuPermissionGranted = granted,
        shizukuServiceBound = bound,
        rootBuildEnabled = BuildConfig.POWER_ROOT_ENABLED,
        rootGranted = rootGranted,
        activeTier = activeTier,
        statusSummary = summary,
      )
    _state.value = snapshot
    return snapshot
  }

  fun requestShizukuPermission(): Boolean {
    val current = refreshState()
    if (!current.shizukuBinderAlive) return false
    if (current.shizukuPermissionGranted) return true
    return runCatching {
      Shizuku.requestPermission(SHIZUKU_PERMISSION_REQUEST_CODE)
      true
    }.getOrDefault(false)
  }

  fun isShizukuReady(): Boolean {
    val current = refreshState()
    return current.shizukuBinderAlive && current.shizukuPermissionGranted
  }

  /**
   * Fuerza el cierre limpio y reconexión del UserService remoto (usado como auto-reparación).
   */
  suspend fun resetConnection() {
    bindMutex.withLock {
      invalidateAndUnbindLocked()
    }
    refreshState()
  }

  suspend fun trimAllAppCaches(): Pair<Boolean, String> =
    executeSafe(arrayOf("pm", "trim-caches", "4096G"))

  suspend fun forceStopPackage(packageName: String): Pair<Boolean, String> =
    executeSafe(arrayOf("am", "force-stop", packageName))

  suspend fun setBackgroundRestricted(packageName: String, restricted: Boolean): Pair<Boolean, String> {
    val mode = if (restricted) "ignore" else "allow"
    return executeSafe(arrayOf("cmd", "appops", "set", packageName, "RUN_IN_BACKGROUND", mode))
  }

  suspend fun freezeOrUninstallForUser0(
    packageName: String,
    uninstallForUser0: Boolean = false,
  ): Pair<Boolean, String> {
    val args =
      if (uninstallForUser0) {
        arrayOf("pm", "uninstall", "-k", "--user", "0", packageName)
      } else {
        arrayOf("pm", "disable-user", "--user", "0", packageName)
      }
    return executeSafe(args)
  }

  suspend fun restorePackage(packageName: String): Pair<Boolean, String> {
    val installResult = executeSafe(arrayOf("cmd", "package", "install-existing", packageName))
    val enableResult = executeSafe(arrayOf("pm", "enable", packageName))
    return if (installResult.first || enableResult.first) {
      true to "Aplicación restaurada y activada correctamente."
    } else {
      false to enableResult.second
    }
  }

  suspend fun optimizeGameAotAndMode(packageName: String): Pair<Boolean, String> {
    val aot = executeSafe(arrayOf("cmd", "package", "compile", "-m", "speed-profile", "-f", packageName))
    val game = executeSafe(arrayOf("cmd", "game", "mode", "performance", packageName))
    return if (aot.first) {
      val gameNote = if (game.first) " con modo rendimiento" else ""
      true to "Aplicación optimizada para abrir más rápido$gameNote."
    } else {
      false to aot.second
    }
  }

  suspend fun grantBatteryStatsPermission(): Pair<Boolean, String> =
    executeSafe(arrayOf("pm", "grant", context.packageName, "android.permission.BATTERY_STATS"))

  suspend fun readDumpsysBattery(): Pair<Boolean, String> =
    executeSafe(arrayOf("dumpsys", "battery"))

  suspend fun readDumpsysAlarm(): Pair<Boolean, String> =
    executeSafe(arrayOf("dumpsys", "alarm"))

  suspend fun readDumpsysPower(): Pair<Boolean, String> =
    executeSafe(arrayOf("dumpsys", "power"))

  /**
   * Ejecuta un comando validado por [PrivilegeCommandPolicy] con watchdog de llamada Binder
   * y auto-reconexión automática (hasta 2 intentos) si el sistema/OEM mató el UserService.
   */
  suspend fun executeSafe(args: Array<String>): Pair<Boolean, String> =
    withContext(Dispatchers.IO) {
      if (!PrivilegeCommandPolicy.isAllowedCommand(args, context.packageName)) {
        return@withContext false to "Comando bloqueado por el escudo de seguridad de NextTools."
      }
      if (!isShizukuReady()) {
        return@withContext false to "Shizuku no está activo o autorizado en este momento."
      }

      var lastFailure = "No se pudo completar la operación en Shizuku."
      for (attempt in 0..MAX_RECONNECT_RETRIES) {
        currentCoroutineContext().ensureActive()
        val service = getOrBindService()
        if (service == null) {
          lastFailure = "No se pudo enlazar el servicio Shizuku. Comprueba que Shizuku siga activo."
          if (attempt < MAX_RECONNECT_RETRIES) {
            resetConnection()
            delay(RECONNECT_BACKOFF_MS)
            continue
          }
          return@withContext false to lastFailure
        }

        val callOutcome = invokeRemoteWithTimeout(service, args)
        when {
          callOutcome.succeeded -> return@withContext true to callOutcome.message
          callOutcome.shouldReconnectAndRetry && attempt < MAX_RECONNECT_RETRIES -> {
            lastFailure = callOutcome.message
            resetConnection()
            delay(RECONNECT_BACKOFF_MS)
          }
          else -> return@withContext false to callOutcome.message
        }
      }
      false to lastFailure
    }

  private data class RemoteCallOutcome(
    val succeeded: Boolean,
    val message: String,
    val shouldReconnectAndRetry: Boolean = false,
  )

  private suspend fun invokeRemoteWithTimeout(
    service: IShellUserService,
    args: Array<String>,
  ): RemoteCallOutcome {
    val raw =
      try {
        withTimeout(REMOTE_CALL_TIMEOUT_MS) { service.executeCommand(args) }
      } catch (timeout: TimeoutCancellationException) {
        currentCoroutineContext().ensureActive()
        return RemoteCallOutcome(
          succeeded = false,
          message = "El modo avanzado tardó demasiado (${REMOTE_CALL_TIMEOUT_MS / 1000L} s) y se reinició para proteger el equipo.",
          shouldReconnectAndRetry = true,
        )
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (_: DeadObjectException) {
        return RemoteCallOutcome(
          succeeded = false,
          message = "El ahorro de batería cerró Shizuku; reconectando automáticamente.",
          shouldReconnectAndRetry = true,
        )
      } catch (_: RemoteException) {
        return RemoteCallOutcome(
          succeeded = false,
          message = "Se interrumpió la conexión con Shizuku; intentando reconectar.",
          shouldReconnectAndRetry = true,
        )
      } catch (error: Throwable) {
        return RemoteCallOutcome(
          succeeded = false,
          message = error.message ?: "No se pudo completar la acción con el modo avanzado.",
        )
      }

    return when {
      raw.startsWith(ShizukuShellUserService.ERROR_TIMEOUT_PREFIX) ->
        RemoteCallOutcome(
          succeeded = false,
          message = raw.removePrefix(ShizukuShellUserService.ERROR_TIMEOUT_PREFIX).trim(),
          shouldReconnectAndRetry = true,
        )
      raw.startsWith(ShizukuShellUserService.ERROR_KILLED_PREFIX) ->
        RemoteCallOutcome(
          succeeded = false,
          message = raw.removePrefix(ShizukuShellUserService.ERROR_KILLED_PREFIX).trim(),
          shouldReconnectAndRetry = true,
        )
      raw.startsWith(ShizukuShellUserService.ERROR_DENIED_PREFIX) ->
        RemoteCallOutcome(
          succeeded = false,
          message = raw.removePrefix(ShizukuShellUserService.ERROR_DENIED_PREFIX).trim(),
        )
      raw.startsWith(ShizukuShellUserService.ERROR_MISSING_PREFIX) ->
        RemoteCallOutcome(
          succeeded = false,
          message = raw.removePrefix(ShizukuShellUserService.ERROR_MISSING_PREFIX).trim(),
        )
      raw.startsWith(ShizukuShellUserService.ERROR_PREFIX) ->
        RemoteCallOutcome(
          succeeded = false,
          message = raw.removePrefix(ShizukuShellUserService.ERROR_PREFIX).trim(),
        )
      else -> RemoteCallOutcome(succeeded = true, message = raw)
    }
  }

  private suspend fun getOrBindService(): IShellUserService? =
    bindMutex.withLock {
      val existing = remoteService
      if (existing != null && runCatching { existing.asBinder().pingBinder() }.getOrDefault(false)) {
        return@withLock existing
      }

      invalidateAndUnbindLocked()
      val deferred = CompletableDeferred<IShellUserService?>()
      pendingConnection = deferred
      val boundAttempt =
        runCatching {
          Shizuku.bindUserService(userServiceArgs, serviceConnection)
          true
        }.getOrDefault(false)

      if (!boundAttempt) {
        pendingConnection = null
        return@withLock null
      }

      val resolved = withTimeoutOrNull(SERVICE_BIND_TIMEOUT_MS) { deferred.await() }
      if (resolved == null) {
        invalidateAndUnbindLocked()
      }
      resolved
    }

  private fun invalidateAndUnbindLocked() {
    remoteService = null
    pendingConnection?.complete(null)
    pendingConnection = null
    runCatching { Shizuku.unbindUserService(userServiceArgs, serviceConnection, true) }
  }

  private fun isShizukuInstalled(): Boolean =
    runCatching {
      context.packageManager.getPackageInfo(SystemGovernanceRepository.SHIZUKU_PACKAGE, 0)
      true
    }.getOrDefault(false)

  companion object {
    private const val SHIZUKU_PERMISSION_REQUEST_CODE = 2026
    private const val SERVICE_BIND_TIMEOUT_MS = 4_500L
    private const val REMOTE_CALL_TIMEOUT_MS = 15_000L
    private const val RECONNECT_BACKOFF_MS = 350L
    private const val MAX_RECONNECT_RETRIES = 1
  }
}
