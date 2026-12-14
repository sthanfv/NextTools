package com.nexttools.app.core.execution

import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout

/**
 * Carriles exclusivos de ejecución para evitar que dos procesos pesados del mismo recurso
 * compitan entre sí o queden colgados en memoria.
 */
enum class TaskLane {
  STORAGE,
  SECURITY,
  NETWORK,
  GOVERNANCE,
  REPORTS,
}

/**
 * Alternativa segura a [runCatching] dentro de corrutinas: nunca silencia [CancellationException],
 * garantizando que toda cancelación cooperativa detenga los procesos al instante.
 */
suspend inline fun <T> runSuspendCatching(crossinline block: suspend () -> T): Result<T> =
  try {
    Result.success(block())
  } catch (cancelled: CancellationException) {
    throw cancelled
  } catch (t: Throwable) {
    Result.failure(t)
  }

/**
 * Motor central de concurrencia estructurada de NextTools:
 * - Serializa colas por carril ([Mutex]) para impedir colisiones de disco, red o shell.
 * - Aplica watchdog de timeout obligatorio ([withTimeout]) para que nada quede colgado.
 * - Implementa reintentos con backoff exponencial acotado para fallos transitorios.
 * - Expone estado reactivo de carriles activos y cancelación determinística por carril o global.
 */
class TaskOrchestrator {

  private val laneMutexes = ConcurrentHashMap<TaskLane, Mutex>()
  private val activeJobs = ConcurrentHashMap<TaskLane, Job>()

  private val _activeLanes = MutableStateFlow<Set<TaskLane>>(emptySet())
  val activeLanes: StateFlow<Set<TaskLane>> = _activeLanes.asStateFlow()

  /**
   * Ejecuta una tarea con cola serializada en [lane], techo duro [timeoutMs] y reintentos
   * con backoff exponencial si el fallo cumple [shouldRetry].
   */
  suspend fun <T> execute(
    lane: TaskLane,
    timeoutMs: Long = DEFAULT_TIMEOUT_MS,
    maxRetries: Int = 0,
    initialBackoffMs: Long = 350L,
    shouldRetry: (Throwable) -> Boolean = { true },
    block: suspend () -> T,
  ): T {
    val mutex = laneMutexes.computeIfAbsent(lane) { Mutex() }
    val safeTimeout = timeoutMs.coerceAtLeast(500L)
    val safeRetries = maxRetries.coerceIn(0, MAX_ALLOWED_RETRIES)

    return mutex.withLock {
      _activeLanes.update { it + lane }
      try {
        var attempt = 0
        var lastError: Throwable? = null
        while (attempt <= safeRetries) {
          currentCoroutineContext().ensureActive()
          try {
            return@withLock withTimeout(safeTimeout) { block() }
          } catch (cancelled: CancellationException) {
            throw cancelled
          } catch (error: Throwable) {
            lastError = error
            if (attempt >= safeRetries || !shouldRetry(error)) {
              throw error
            }
            val backoff = (initialBackoffMs shl attempt).coerceAtMost(MAX_BACKOFF_MS)
            delay(backoff)
            attempt++
          }
        }
        throw lastError ?: IllegalStateException("Fallo inesperado en carril $lane")
      } finally {
        _activeLanes.update { it - lane }
      }
    }
  }

  /**
   * Lanza una tarea rastreada en [scope] asociada a [lane]. Si [replaceExisting] es verdadero,
   * cancela limpiamente el trabajo previo del mismo carril antes de encolar el nuevo.
   */
  fun launchTracked(
    scope: CoroutineScope,
    lane: TaskLane,
    replaceExisting: Boolean = true,
    timeoutMs: Long = DEFAULT_TIMEOUT_MS,
    maxRetries: Int = 0,
    onTimeoutOrError: ((Throwable) -> Unit)? = null,
    block: suspend () -> Unit,
  ): Job {
    if (replaceExisting) {
      activeJobs.remove(lane)?.cancel()
    }
    lateinit var trackedJob: Job
    trackedJob =
      scope.launch {
        try {
          execute(
            lane = lane,
            timeoutMs = timeoutMs,
            maxRetries = maxRetries,
          ) {
            block()
          }
        } catch (cancelled: CancellationException) {
          throw cancelled
        } catch (error: Throwable) {
          onTimeoutOrError?.invoke(error)
        } finally {
          activeJobs.remove(lane, trackedJob)
        }
      }
    activeJobs[lane] = trackedJob
    return trackedJob
  }

  /**
   * Cancela inmediatamente cualquier tarea en ejecución dentro del carril indicado.
   */
  fun cancelLane(lane: TaskLane) {
    activeJobs.remove(lane)?.cancel()
    _activeLanes.update { it - lane }
  }

  /**
   * Cancela todos los trabajos rastreados (por ejemplo en ON_STOP o cierre del ViewModel).
   */
  fun cancelAll() {
    val snapshot = activeJobs.values.toList()
    activeJobs.clear()
    snapshot.forEach { it.cancel() }
    _activeLanes.value = emptySet()
  }

  companion object {
    const val DEFAULT_TIMEOUT_MS = 25_000L
    const val SCAN_TIMEOUT_MS = 45_000L
    const val SHELL_TIMEOUT_MS = 6_000L
    private const val MAX_ALLOWED_RETRIES = 3
    private const val MAX_BACKOFF_MS = 3_000L
  }
}
