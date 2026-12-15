package com.nexttools.app.core.execution

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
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
enum class TaskLane(val isHeavy: Boolean) {
  STORAGE(true),
  SECURITY(true),
  NETWORK(true),
  GOVERNANCE(false),
  PRIVILEGE(true),
  REPORTS(false),
}

/**
 * Alternativa segura a [runCatching] dentro de corrutinas:
 * nunca silencia una cancelación externa ([CancellationException]) y permite recuperar timeouts.
 */
suspend inline fun <T> runSuspendCatching(crossinline block: suspend () -> T): Result<T> =
  try {
    Result.success(block())
  } catch (timeout: TimeoutCancellationException) {
    currentCoroutineContext().ensureActive()
    Result.failure(timeout)
  } catch (cancelled: CancellationException) {
    throw cancelled
  } catch (t: Throwable) {
    Result.failure(t)
  }

/**
 * Motor central resiliente, anti-bloqueo y consciente de RAM/temperatura de NextTools:
 * serializa colas por carril ([Mutex]), limita la concurrencia global de tareas pesadas según
 * [ResourceBudgetGovernor], aplica timeout, reintentos con auto-reparación, disyuntor y
 * contención segura de [OutOfMemoryError] + [CoroutineExceptionHandler].
 */
class TaskOrchestrator(
  private val circuitFailureThreshold: Int = DEFAULT_CIRCUIT_FAILURE_THRESHOLD,
  private val circuitCooldownMs: Long = DEFAULT_CIRCUIT_COOLDOWN_MS,
  private val nowMsProvider: () -> Long = System::currentTimeMillis,
  private val budgetProvider: () -> ResourceBudget = { ResourceBudget.normal() },
  private val onEmergencyMemoryCleanup: (() -> Unit)? = null,
) {

  private val laneMutexes = ConcurrentHashMap<TaskLane, Mutex>()
  private val activeJobsByLane = ConcurrentHashMap<TaskLane, MutableSet<Job>>()
  private val registryLock = Any()
  private val globalSlotLock = Any()
  private val activeHeavyCount = AtomicInteger(0)

  private val _activeLanes = MutableStateFlow<Set<TaskLane>>(emptySet())
  val activeLanes: StateFlow<Set<TaskLane>> = _activeLanes.asStateFlow()

  private val _laneHealth = MutableStateFlow(TaskLane.entries.associateWith { LaneHealthSnapshot(lane = it) })
  val laneHealth: StateFlow<Map<TaskLane, LaneHealthSnapshot>> = _laneHealth.asStateFlow()

  private val _recentIncidents = MutableStateFlow<List<ExecutionIncident>>(emptyList())
  val recentIncidents: StateFlow<List<ExecutionIncident>> = _recentIncidents.asStateFlow()

  /**
   * Ejecuta una tarea en [lane] respetando límite global de memoria/concurrencia, timeout duro,
   * disyuntor automático, reintentos con auto-reparación y contención segura de [OutOfMemoryError].
   */
  @Suppress("LongParameterList", "CyclomaticComplexMethod")
  suspend fun <T> execute(
    lane: TaskLane,
    timeoutMs: Long = DEFAULT_TIMEOUT_MS,
    maxRetries: Int = 0,
    initialBackoffMs: Long = 350L,
    operationLabel: String = lane.name,
    shouldRetry: (Throwable) -> Boolean = { FailureClassifier.classify(it).retryable },
    onBeforeRetry: (suspend (attempt: Int, failure: ClassifiedFailure, error: Throwable) -> Unit)? = null,
    block: suspend () -> T,
  ): T {
    val mutex = laneMutexes.computeIfAbsent(lane) { Mutex() }
    val safeTimeout = timeoutMs.coerceAtLeast(300L)
    val safeRetries = maxRetries.coerceIn(0, MAX_ALLOWED_RETRIES)
    val totalAttempts = safeRetries + 1

    return mutex.withLock {
      checkCircuitBreaker(lane, operationLabel)
      val acquiredHeavySlot = if (lane.isHeavy) acquireHeavySlot(safeTimeout) else false

      _activeLanes.update { it + lane }
      var attempt = 0
      var lastError: Throwable? = null
      var lastClassified: ClassifiedFailure? = null

      try {
        while (attempt <= safeRetries) {
          currentCoroutineContext().ensureActive()
          updateLaneHealth(lane) { current ->
            current.copy(
              phase = if (attempt == 0) TaskLifecyclePhase.RUNNING else TaskLifecyclePhase.RETRYING,
              operationLabel = operationLabel,
              currentAttempt = attempt + 1,
              maxAttempts = totalAttempts,
              lastUpdatedEpochMs = nowMsProvider(),
            )
          }

          val attemptError: Throwable? =
            try {
              val value = withTimeout(safeTimeout) { block() }
              recordLaneSuccess(lane, operationLabel, attempt, lastClassified)
              return@withLock value
            } catch (timeout: TimeoutCancellationException) {
              currentCoroutineContext().ensureActive()
              timeout
            } catch (cancelled: CancellationException) {
              recordLaneCancellation(lane, operationLabel)
              throw cancelled
            } catch (oom: OutOfMemoryError) {
              runCatching { onEmergencyMemoryCleanup?.invoke() }
              oom
            } catch (error: Throwable) {
              error
            }

          if (attemptError != null) {
            val classified = FailureClassifier.classify(attemptError)
            lastError = attemptError
            lastClassified = classified
            if (attempt >= safeRetries || !shouldRetry(attemptError)) {
              recordLaneFailure(lane, operationLabel, attempt + 1, classified)
              throw attemptError
            }
            updateLaneHealth(lane) { current ->
              current.copy(
                phase = TaskLifecyclePhase.RECOVERING,
                operationLabel = operationLabel,
                currentAttempt = attempt + 1,
                maxAttempts = totalAttempts,
                lastFailureKind = classified.kind,
                lastMessage = "Reintento ${attempt + 1}/$safeRetries: ${classified.userMessage}",
                lastUpdatedEpochMs = nowMsProvider(),
              )
            }
            if (onBeforeRetry != null) {
              runSuspendCatching { onBeforeRetry(attempt + 1, classified, attemptError) }
            }
            delay((initialBackoffMs shl attempt).coerceAtMost(MAX_BACKOFF_MS))
            attempt++
          }
        }

        val finalError = lastError ?: IllegalStateException("No pudimos completar esta acción.")
        recordLaneFailure(lane, operationLabel, attempt + 1, lastClassified ?: FailureClassifier.classify(finalError))
        throw finalError
      } finally {
        if (acquiredHeavySlot) releaseHeavySlot()
        _activeLanes.update { it - lane }
      }
    }
  }

  /**
   * Lanza una tarea rastreada en [scope] protegida con [CoroutineExceptionHandler] para evitar
   * cierres inesperados de la app y con entrega garantizada de fallos a [onTimeoutOrError].
   */
  @Suppress("LongParameterList")
  fun launchTracked(
    scope: CoroutineScope,
    lane: TaskLane,
    replaceExisting: Boolean = true,
    timeoutMs: Long = DEFAULT_TIMEOUT_MS,
    maxRetries: Int = 0,
    operationLabel: String = lane.name,
    shouldRetry: (Throwable) -> Boolean = { FailureClassifier.classify(it).retryable },
    onBeforeRetry: (suspend (attempt: Int, failure: ClassifiedFailure, error: Throwable) -> Unit)? = null,
    onTimeoutOrError: ((Throwable) -> Unit)? = null,
    block: suspend () -> Unit,
  ): Job {
    val safeHandler =
      CoroutineExceptionHandler { _, throwable ->
        if (throwable is OutOfMemoryError) runCatching { onEmergencyMemoryCleanup?.invoke() }
        runCatching { onTimeoutOrError?.invoke(throwable) }
      }

    val jobsToCancel = mutableListOf<Job>()
    val trackedJob =
      scope.launch(context = safeHandler, start = CoroutineStart.LAZY) {
        try {
          execute(lane, timeoutMs, maxRetries, operationLabel = operationLabel, shouldRetry = shouldRetry, onBeforeRetry = onBeforeRetry) {
            block()
          }
        } catch (timeout: TimeoutCancellationException) {
          currentCoroutineContext().ensureActive()
          onTimeoutOrError?.invoke(timeout)
        } catch (cancelled: CancellationException) {
          throw cancelled
        } catch (oom: OutOfMemoryError) {
          runCatching { onEmergencyMemoryCleanup?.invoke() }
          onTimeoutOrError?.invoke(oom)
        } catch (error: Throwable) {
          onTimeoutOrError?.invoke(error)
        }
      }

    synchronized(registryLock) {
      val laneSet = activeJobsByLane.computeIfAbsent(lane) { ConcurrentHashMap.newKeySet() }
      if (replaceExisting) {
        jobsToCancel.addAll(laneSet)
        laneSet.clear()
      }
      laneSet.add(trackedJob)
    }

    trackedJob.invokeOnCompletion {
      synchronized(registryLock) {
        val laneSet = activeJobsByLane[lane]
        laneSet?.remove(trackedJob)
        if (laneSet != null && laneSet.isEmpty()) activeJobsByLane.remove(lane, laneSet)
      }
    }

    jobsToCancel.forEach { it.cancel() }
    trackedJob.start()
    return trackedJob
  }

  /** Restablece manualmente la pausa preventiva de [lane] tras corregir un problema externo. */
  fun resetCircuit(lane: TaskLane) {
    updateLaneHealth(lane) { current ->
      current.copy(
        phase = TaskLifecyclePhase.IDLE,
        consecutiveFailures = 0,
        circuitOpenUntilEpochMs = 0L,
        lastMessage = "Listo para volver a intentar.",
        lastUpdatedEpochMs = nowMsProvider(),
      )
    }
  }

  /** Cancela inmediatamente todas las tareas en ejecución o en cola dentro del carril indicado. */
  fun cancelLane(lane: TaskLane) {
    val toCancel =
      synchronized(registryLock) {
        val laneSet = activeJobsByLane.remove(lane) ?: return
        laneSet.toList().also { laneSet.clear() }
      }
    toCancel.forEach { it.cancel() }
  }

  /** Detiene escaneos pesados no esenciales cuando Android solicita liberar memoria de emergencia. */
  fun cancelHeavyBackgroundLanes() {
    cancelLane(TaskLane.STORAGE)
    cancelLane(TaskLane.SECURITY)
    cancelLane(TaskLane.NETWORK)
  }

  /** Cancela todos los trabajos rastreados en todos los carriles (en ON_STOP o cierre). */
  fun cancelAll() {
    val snapshot =
      synchronized(registryLock) {
        val all = activeJobsByLane.values.flatten()
        activeJobsByLane.clear()
        all
      }
    snapshot.forEach { it.cancel() }
  }

  internal fun trackedJobCount(lane: TaskLane): Int =
    synchronized(registryLock) { activeJobsByLane[lane]?.size ?: 0 }

  internal fun activeHeavyTaskCount(): Int = activeHeavyCount.get()

  private suspend fun acquireHeavySlot(maxWaitMs: Long): Boolean {
    val deadline = nowMsProvider() + maxWaitMs.coerceAtMost(MAX_SLOT_WAIT_MS)
    while (true) {
      currentCoroutineContext().ensureActive()
      val budget = budgetProvider()
      if (!budget.allowHeavyTasks || budget.maxGlobalConcurrentTasks <= 0) {
        throw ResourceProtectionException(budget.humanReason, budget.tier)
      }
      val granted =
        synchronized(globalSlotLock) {
          if (activeHeavyCount.get() < budget.maxGlobalConcurrentTasks) {
            activeHeavyCount.incrementAndGet()
            true
          } else {
            false
          }
        }
      if (granted) return true
      if (nowMsProvider() >= deadline) {
        throw ResourceProtectionException(
          "Ya hay otras tareas pesadas trabajando ahora mismo; espera a que terminen para no saturar tu teléfono.",
          budget.tier,
        )
      }
      delay(SLOT_POLL_INTERVAL_MS)
    }
  }

  private fun releaseHeavySlot() {
    synchronized(globalSlotLock) {
      if (activeHeavyCount.get() > 0) activeHeavyCount.decrementAndGet()
    }
  }

  private fun checkCircuitBreaker(lane: TaskLane, operationLabel: String) {
    val now = nowMsProvider()
    val snapshot = _laneHealth.value[lane] ?: return
    if (snapshot.circuitOpenUntilEpochMs > now) {
      val remainingMs = snapshot.circuitOpenUntilEpochMs - now
      recordIncident(
        ExecutionIncident(
          lane = lane,
          operationLabel = operationLabel,
          failureKind = ExecutionFailureKind.CIRCUIT_OPEN,
          recovered = false,
          attemptsUsed = 0,
          message = "Pausa preventiva activa (${(remainingMs / 1000L).coerceAtLeast(1L)} s).",
          timestampEpochMs = now,
        ),
      )
      throw CircuitBreakerOpenException(lane, remainingMs)
    }
  }

  private fun recordLaneSuccess(
    lane: TaskLane,
    operationLabel: String,
    retriesUsed: Int,
    previousFailure: ClassifiedFailure?,
  ) {
    val now = nowMsProvider()
    updateLaneHealth(lane) { current ->
      current.copy(
        phase = TaskLifecyclePhase.COMPLETED,
        operationLabel = operationLabel,
        consecutiveFailures = 0,
        circuitOpenUntilEpochMs = 0L,
        lastFailureKind = if (retriesUsed > 0) previousFailure?.kind else null,
        lastMessage = if (retriesUsed > 0) "Se recuperó automáticamente y finalizó bien." else "Completado correctamente.",
        lastUpdatedEpochMs = now,
      )
    }
    if (retriesUsed > 0 && previousFailure != null) {
      recordIncident(
        ExecutionIncident(
          lane = lane,
          operationLabel = operationLabel,
          failureKind = previousFailure.kind,
          recovered = true,
          attemptsUsed = retriesUsed + 1,
          message = "Recuperado automáticamente tras $retriesUsed reintento(s).",
          timestampEpochMs = now,
        ),
      )
    }
  }

  private fun recordLaneFailure(
    lane: TaskLane,
    operationLabel: String,
    attemptsUsed: Int,
    classified: ClassifiedFailure,
  ) {
    val now = nowMsProvider()
    val countForCircuit =
      classified.kind == ExecutionFailureKind.TIMEOUT ||
        classified.kind == ExecutionFailureKind.IPC_OR_SERVICE_KILLED ||
        classified.kind == ExecutionFailureKind.TRANSIENT_IO ||
        classified.kind == ExecutionFailureKind.UNKNOWN

    updateLaneHealth(lane) { current ->
      val nextFailures = if (countForCircuit) current.consecutiveFailures + 1 else current.consecutiveFailures
      val openCircuit = nextFailures >= circuitFailureThreshold
      current.copy(
        phase = if (openCircuit) TaskLifecyclePhase.CIRCUIT_OPEN else TaskLifecyclePhase.FAILED,
        operationLabel = operationLabel,
        consecutiveFailures = nextFailures,
        circuitOpenUntilEpochMs = if (openCircuit) now + circuitCooldownMs else 0L,
        lastFailureKind = classified.kind,
        lastMessage = classified.userMessage,
        lastUpdatedEpochMs = now,
      )
    }
    recordIncident(
      ExecutionIncident(lane, operationLabel, classified.kind, false, attemptsUsed, classified.userMessage, now),
    )
  }

  private fun recordLaneCancellation(lane: TaskLane, operationLabel: String) {
    updateLaneHealth(lane) { current ->
      current.copy(
        phase = TaskLifecyclePhase.CANCELLED,
        operationLabel = operationLabel,
        lastMessage = "Operación detenida de forma limpia.",
        lastUpdatedEpochMs = nowMsProvider(),
      )
    }
  }

  private fun updateLaneHealth(lane: TaskLane, transform: (LaneHealthSnapshot) -> LaneHealthSnapshot) {
    _laneHealth.update { currentMap ->
      val existing = currentMap[lane] ?: LaneHealthSnapshot(lane = lane)
      currentMap + (lane to transform(existing))
    }
  }

  private fun recordIncident(incident: ExecutionIncident) {
    _recentIncidents.update { current -> (listOf(incident) + current).take(MAX_INCIDENT_HISTORY) }
  }

  companion object {
    const val DEFAULT_TIMEOUT_MS = 25_000L
    const val SCAN_TIMEOUT_MS = 45_000L
    const val SHELL_TIMEOUT_MS = 10_000L
    const val PRIVILEGE_TIMEOUT_MS = 18_000L
    private const val MAX_ALLOWED_RETRIES = 3
    private const val MAX_BACKOFF_MS = 3_000L
    private const val DEFAULT_CIRCUIT_FAILURE_THRESHOLD = 3
    private const val DEFAULT_CIRCUIT_COOLDOWN_MS = 15_000L
    private const val MAX_INCIDENT_HISTORY = 20
    private const val MAX_SLOT_WAIT_MS = 12_000L
    private const val SLOT_POLL_INTERVAL_MS = 45L
  }
}
