package com.nexttools.app.core.privilege

import android.os.DeadObjectException
import android.os.RemoteException
import com.nexttools.app.domain.model.ActivePrivilegeTier
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Resultado interno de una invocación remota Binder hacia [ShizukuShellUserService].
 */
internal data class RemoteCallOutcome(
  val succeeded: Boolean,
  val message: String,
  val shouldReconnectAndRetry: Boolean = false,
)

/**
 * Auxiliares de protocolo Binder, traducción de errores IPC y resumen de estado para [ShizukuPrivilegeBridge].
 */
internal object ShizukuBridgeProtocol {

  private const val BINDER_POLL_SLICE_MS = 150L

  fun buildStatusSummary(
    activeTier: ActivePrivilegeTier,
    binderAlive: Boolean,
    granted: Boolean,
    installed: Boolean,
    rootBuildEnabled: Boolean = false,
  ): String =
    when {
      activeTier == ActivePrivilegeTier.LEVEL_3_ROOT ->
        "Acceso Root activo: diagnóstico profundo y cierre seguro de apps listos."
      activeTier == ActivePrivilegeTier.LEVEL_2_SHIZUKU ->
        "Acceso avanzado activo (Shizuku): limpieza de temporales, pausa de apps y desgaste real listos."
      binderAlive && !granted ->
        "Shizuku está encendido. Acepta el permiso para activar las funciones avanzadas."
      installed ->
        "Shizuku está instalado pero apagado. Ábrelo primero para activar las funciones avanzadas."
      rootBuildEnabled ->
        "Modo básico activo. Puedes pedir permiso Root (Magisk) o usar Shizuku si deseas funciones extra."
      else ->
        "Modo básico activo. Instala Shizuku si quieres activar las funciones avanzadas opcionales."
    }

  suspend fun awaitBinderFuture(
    future: Future<String>,
    timeoutMs: Long,
  ): String {
    val deadlineNanos = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs)
    while (true) {
      currentCoroutineContext().ensureActive()
      val remainingMs = TimeUnit.NANOSECONDS.toMillis(deadlineNanos - System.nanoTime())
      if (remainingMs <= 0L) throw TimeoutException("Timeout de llamada Binder")
      val sliceMs = minOf(BINDER_POLL_SLICE_MS, remainingMs)
      try {
        return future.get(sliceMs, TimeUnit.MILLISECONDS)
      } catch (_: TimeoutException) {
        // Reevalúa cancelación cooperativa en el siguiente ciclo corto
      }
    }
  }

  fun classifyRemoteFailure(error: Throwable): RemoteCallOutcome =
    when (error) {
      is DeadObjectException ->
        RemoteCallOutcome(
          succeeded = false,
          message = "El ahorro de batería cerró Shizuku; reconectando automáticamente.",
          shouldReconnectAndRetry = true,
        )
      is RemoteException ->
        RemoteCallOutcome(
          succeeded = false,
          message = "Se interrumpió la conexión con Shizuku; intentando reconectar.",
          shouldReconnectAndRetry = true,
        )
      else ->
        RemoteCallOutcome(
          succeeded = false,
          message = error.message ?: "No se pudo completar la acción con el modo avanzado.",
        )
    }

  fun parseRemoteOutput(raw: String): RemoteCallOutcome =
    when {
      raw.startsWith(ShizukuShellUserService.ERROR_TIMEOUT_PREFIX) ->
        RemoteCallOutcome(false, raw.removePrefix(ShizukuShellUserService.ERROR_TIMEOUT_PREFIX).trim(), true)
      raw.startsWith(ShizukuShellUserService.ERROR_KILLED_PREFIX) ->
        RemoteCallOutcome(false, raw.removePrefix(ShizukuShellUserService.ERROR_KILLED_PREFIX).trim(), true)
      raw.startsWith(ShizukuShellUserService.ERROR_DENIED_PREFIX) ->
        RemoteCallOutcome(false, raw.removePrefix(ShizukuShellUserService.ERROR_DENIED_PREFIX).trim())
      raw.startsWith(ShizukuShellUserService.ERROR_MISSING_PREFIX) ->
        RemoteCallOutcome(false, raw.removePrefix(ShizukuShellUserService.ERROR_MISSING_PREFIX).trim())
      raw.startsWith(ShizukuShellUserService.ERROR_PREFIX) ->
        RemoteCallOutcome(false, raw.removePrefix(ShizukuShellUserService.ERROR_PREFIX).trim())
      else -> RemoteCallOutcome(succeeded = true, message = raw)
    }
}
