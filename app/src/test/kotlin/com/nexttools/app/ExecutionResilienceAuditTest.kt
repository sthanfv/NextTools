package com.nexttools.app

import com.nexttools.app.core.execution.CircuitBreakerOpenException
import com.nexttools.app.core.execution.ExecutionFailureKind
import com.nexttools.app.core.execution.FailureClassifier
import com.nexttools.app.core.execution.PathUnavailableException
import com.nexttools.app.core.execution.ProcessWatchdogExecutor
import com.nexttools.app.core.execution.ServiceInterruptedException
import com.nexttools.app.core.execution.TaskLane
import com.nexttools.app.core.execution.TaskLifecyclePhase
import com.nexttools.app.core.execution.TaskOrchestrator
import com.nexttools.app.core.notification.NotificationPolicy
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Suite forense de resiliencia, watchdog de procesos, cola de reintentos y auto-recuperación.
 * Valida con pruebas deterministas cada defecto detectado durante la auditoría del motor central.
 */
class ExecutionResilienceAuditTest {

  @Test
  fun timeoutEnLaunchTrackedSiReintentaEInvocaOnTimeoutOrError() = runBlocking {
    val orchestrator = TaskOrchestrator()
    val attempts = AtomicInteger(0)
    val capturedError = AtomicReference<Throwable?>(null)

    val job =
      orchestrator.launchTracked(
        scope = this,
        lane = TaskLane.PRIVILEGE,
        timeoutMs = 350L,
        maxRetries = 1,
        operationLabel = "Operación bloqueada",
        onTimeoutOrError = { err -> capturedError.set(err) },
      ) {
        attempts.incrementAndGet()
        delay(2_000L)
      }
    job.join()

    assertEquals("Debe ejecutar intento inicial + 1 reintento ante timeout", 2, attempts.get())
    assertNotNull("TimeoutCancellationException debe llegar a onTimeoutOrError", capturedError.get())
    val health = orchestrator.laneHealth.value[TaskLane.PRIVILEGE]
    assertNotNull(health)
    assertEquals(ExecutionFailureKind.TIMEOUT, health?.lastFailureKind)
    assertTrue(
      "El mensaje traducido debe estar en español",
      NotificationPolicy.translateThrowableToSpanish(capturedError.get()).contains("tiempo"),
    )
  }

  @Test
  fun autoRecuperacionConOnBeforeRetryResuelveFalloDeServicioEnSegundoIntento() = runBlocking {
    val orchestrator = TaskOrchestrator()
    val attempts = AtomicInteger(0)
    val selfHealCalls = AtomicInteger(0)

    val result =
      orchestrator.execute(
        lane = TaskLane.PRIVILEGE,
        timeoutMs = 1_500L,
        maxRetries = 2,
        initialBackoffMs = 40L,
        operationLabel = "Reconexión Shizuku",
        onBeforeRetry = { _, failure, _ ->
          if (failure.requiresSelfHealing) {
            selfHealCalls.incrementAndGet()
          }
        },
      ) {
        val current = attempts.incrementAndGet()
        if (current == 1) {
          throw ServiceInterruptedException("Binder cerrado por ahorro de batería OEM")
        }
        "RECUPERADO"
      }

    assertEquals("RECUPERADO", result)
    assertEquals(2, attempts.get())
    assertEquals(1, selfHealCalls.get())
    val health = orchestrator.laneHealth.value[TaskLane.PRIVILEGE]
    assertEquals(TaskLifecyclePhase.COMPLETED, health?.phase)
    assertEquals(0, health?.consecutiveFailures)
    assertTrue(
      "Debe registrar el incidente auto-recuperado en la bitácora forense",
      orchestrator.recentIncidents.value.any { it.recovered && it.lane == TaskLane.PRIVILEGE },
    )
  }

  @Test
  fun rutaFaltanteOPermisoBloqueadoNoDesperdicianReintentos() = runBlocking {
    val orchestrator = TaskOrchestrator()
    val attempts = AtomicInteger(0)

    var thrown: Throwable? = null
    try {
      orchestrator.execute(
        lane = TaskLane.STORAGE,
        timeoutMs = 1_000L,
        maxRetries = 3,
        initialBackoffMs = 30L,
        operationLabel = "Leer carpeta SAF revocada",
      ) {
        attempts.incrementAndGet()
        throw PathUnavailableException("La carpeta autorizada desapareció o perdió permiso SAF.")
      }
    } catch (e: Throwable) {
      thrown = e
    }

    assertTrue(thrown is PathUnavailableException)
    assertEquals("Un error no transitorio de ruta faltante no debe reintentarse", 1, attempts.get())
    assertEquals(
      ExecutionFailureKind.PATH_MISSING_OR_CORRUPT,
      orchestrator.laneHealth.value[TaskLane.STORAGE]?.lastFailureKind,
    )
  }

  @Test
  fun circuitBreakerSeAbreTrasFallosConsecutivosYSeRestableceConReset() = runBlocking {
    var fakeNow = 10_000L
    val orchestrator =
      TaskOrchestrator(
        circuitFailureThreshold = 2,
        circuitCooldownMs = 15_000L,
        nowMsProvider = { fakeNow },
      )

    repeat(2) {
      runCatching {
        orchestrator.execute(
          lane = TaskLane.NETWORK,
          timeoutMs = 1_000L,
          maxRetries = 0,
          operationLabel = "Sonda fallida",
        ) {
          throw IOException("Fallo repetido de socket")
        }
      }
    }

    assertEquals(TaskLifecyclePhase.CIRCUIT_OPEN, orchestrator.laneHealth.value[TaskLane.NETWORK]?.phase)

    var breakerTriggered = false
    try {
      orchestrator.execute(lane = TaskLane.NETWORK, timeoutMs = 1_000L) { "NO_DEBE_CORRER" }
    } catch (_: CircuitBreakerOpenException) {
      breakerTriggered = true
    }
    assertTrue("El disyuntor debe bloquear ejecuciones mientras está abierto", breakerTriggered)

    orchestrator.resetCircuit(TaskLane.NETWORK)
    val afterReset = orchestrator.execute(lane = TaskLane.NETWORK, timeoutMs = 1_000L) { "OK_TRAS_RESET" }
    assertEquals("OK_TRAS_RESET", afterReset)
    assertEquals(TaskLifecyclePhase.COMPLETED, orchestrator.laneHealth.value[TaskLane.NETWORK]?.phase)
  }

  @Test
  fun cancelacionExternaNoReintentaNiDisparaOnTimeoutOrError() = runBlocking {
    val orchestrator = TaskOrchestrator()
    val errorCalled = AtomicInteger(0)

    val job =
      orchestrator.launchTracked(
        scope = this,
        lane = TaskLane.GOVERNANCE,
        timeoutMs = 5_000L,
        maxRetries = 2,
        onTimeoutOrError = { errorCalled.incrementAndGet() },
      ) {
        delay(4_000L)
      }

    delay(120L)
    orchestrator.cancelLane(TaskLane.GOVERNANCE)
    job.join()

    assertEquals("La cancelación manual del usuario nunca debe reportarse como fallo", 0, errorCalled.get())
    assertEquals(TaskLifecyclePhase.CANCELLED, orchestrator.laneHealth.value[TaskLane.GOVERNANCE]?.phase)
  }

  @Test
  fun processWatchdogExecutorMataSubprocesoColgadoConStdoutAbiertoSinDeadlock() = runBlocking {
    val isWindows = System.getProperty("os.name").orEmpty().lowercase().contains("win")
    val cmd =
      if (isWindows) listOf("cmd", "/c", "echo inicio & set /p _nexttools_wait=")
      else listOf("sh", "-c", "echo inicio; sleep 15; echo fin")
    val startedAt = System.currentTimeMillis()
    val result =
      ProcessWatchdogExecutor.execute(
        command = cmd,
        timeoutMs = if (isWindows) 2_500L else 650L,
      )
    val elapsed = System.currentTimeMillis() - startedAt

    assertFalse("El proceso colgado debe fallar por watchdog", result.succeeded)
    assertEquals(ExecutionFailureKind.TIMEOUT, result.failureKind)
    assertTrue("El watchdog debe liberar readLine() rápido (tardó ${elapsed} ms)", elapsed < 5_000L)
    assertTrue(result.output.contains("inicio"))
  }

  @Test
  fun processWatchdogExecutorDetectaBinarioInexistenteYSalidaExitosa() = runBlocking {
    val isWindows = System.getProperty("os.name").orEmpty().lowercase().contains("win")
    val okCmd = if (isWindows) listOf("cmd", "/c", "echo listo") else listOf("sh", "-c", "echo listo")
    val ok = ProcessWatchdogExecutor.execute(command = okCmd, timeoutMs = 5_000L)
    assertTrue(ok.succeeded)
    assertEquals("listo", ok.output.trim())

    val missing =
      ProcessWatchdogExecutor.execute(
        command = listOf("/ruta/inexistente/binario_nexttools_test"),
        timeoutMs = 2_000L,
      )
    assertFalse(missing.succeeded)
    assertEquals(ExecutionFailureKind.PATH_MISSING_OR_CORRUPT, missing.failureKind)
  }

  @Test
  fun clasificadorForenseDistingueTodosLosTiposDeFallo() {
    val sec = FailureClassifier.classify(SecurityException("SELinux blocked"))
    assertEquals(ExecutionFailureKind.PERMISSION_OR_POLICY_BLOCKED, sec.kind)
    assertFalse(sec.retryable)

    val io = FailureClassifier.classify(IOException("Broken pipe"))
    assertEquals(ExecutionFailureKind.TRANSIENT_IO, io.kind)
    assertTrue(io.retryable)

    val killed = FailureClassifier.classify(ServiceInterruptedException("Proceso matado por OEM"))
    assertEquals(ExecutionFailureKind.IPC_OR_SERVICE_KILLED, killed.kind)
    assertTrue(killed.retryable)
    assertTrue(killed.requiresSelfHealing)
  }
}
