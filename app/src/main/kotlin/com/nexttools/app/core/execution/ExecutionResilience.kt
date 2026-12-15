package com.nexttools.app.core.execution

import android.os.DeadObjectException
import android.os.RemoteException
import java.io.BufferedReader
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStreamReader
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.nio.file.AccessDeniedException
import java.nio.file.NoSuchFileException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Clasificación forense de fallos en ejecución de tareas de NextTools.
 * Permite al motor decidir de forma determinista si reintentar, auto-reparar o abortar.
 */
enum class ExecutionFailureKind {
  TIMEOUT,
  IPC_OR_SERVICE_KILLED,
  TRANSIENT_IO,
  PATH_MISSING_OR_CORRUPT,
  PERMISSION_OR_POLICY_BLOCKED,
  RESOURCE_PROTECTED,
  CIRCUIT_OPEN,
  UNKNOWN,
}

/**
 * Ciclo de vida observable de cada carril dentro de [TaskOrchestrator].
 */
enum class TaskLifecyclePhase {
  IDLE,
  RUNNING,
  RETRYING,
  RECOVERING,
  COMPLETED,
  FAILED,
  CANCELLED,
  CIRCUIT_OPEN,
}

/**
 * Diagnóstico clasificado de un fallo con política explícita de reintento y mensaje en español.
 */
data class ClassifiedFailure(
  val kind: ExecutionFailureKind,
  val retryable: Boolean,
  val requiresSelfHealing: Boolean,
  val userMessage: String,
  val recommendedAction: String,
)

/**
 * Estado vivo de salud y resiliencia por carril de ejecución.
 */
data class LaneHealthSnapshot(
  val lane: TaskLane,
  val phase: TaskLifecyclePhase = TaskLifecyclePhase.IDLE,
  val operationLabel: String = "",
  val currentAttempt: Int = 0,
  val maxAttempts: Int = 1,
  val consecutiveFailures: Int = 0,
  val circuitOpenUntilEpochMs: Long = 0L,
  val lastFailureKind: ExecutionFailureKind? = null,
  val lastMessage: String = "",
  val lastUpdatedEpochMs: Long = 0L,
)

/**
 * Registro forense de un incidente o auto-recuperación ejecutada por el motor.
 */
data class ExecutionIncident(
  val lane: TaskLane,
  val operationLabel: String,
  val failureKind: ExecutionFailureKind,
  val recovered: Boolean,
  val attemptsUsed: Int,
  val message: String,
  val timestampEpochMs: Long = System.currentTimeMillis(),
)

/**
 * Excepción tipada lanzada cuando un archivo, árbol SAF o nodo del sistema desapareció o se dañó.
 */
class PathUnavailableException(message: String, cause: Throwable? = null) : IOException(message, cause)

/**
 * Excepción tipada lanzada cuando un servicio IPC (Shizuku/VPN/subproceso) murió o fue detenido
 * por el gestor de energía del fabricante o un bloqueador del sistema.
 */
class ServiceInterruptedException(message: String, cause: Throwable? = null) : IOException(message, cause)

/**
 * Excepción lanzada cuando el disyuntor (Circuit Breaker) de un carril está abierto tras
 * fallos consecutivos repetidos, evitando bucles que drenen CPU o batería.
 */
class CircuitBreakerOpenException(
  val lane: TaskLane,
  val retryAfterMs: Long,
) : IllegalStateException(
  "Pausa preventiva activa: espera ${(retryAfterMs / 1000L).coerceAtLeast(1L)} s antes de volver a intentarlo.",
)

/**
 * Resultado estructurado de un subproceso ejecutado bajo vigilancia activa ([ProcessWatchdogExecutor]).
 */
data class WatchedProcessResult(
  val succeeded: Boolean,
  val exitCode: Int,
  val output: String,
  val failureKind: ExecutionFailureKind? = null,
  val diagnosticMessage: String = "",
)

/**
 * Clasificador determinista de excepciones para dotar de auto-diagnóstico al motor de NextTools.
 */
object FailureClassifier {

  /**
   * Analiza [error] y determina su categoría, si admite reintento y cómo explicarlo en español.
   */
  fun classify(error: Throwable): ClassifiedFailure =
    when (error) {
      is ResourceProtectionException ->
        ClassifiedFailure(
          kind = ExecutionFailureKind.RESOURCE_PROTECTED,
          retryable = false,
          requiresSelfHealing = false,
          userMessage = error.message ?: "Pausamos la tarea para cuidar la memoria y temperatura de tu teléfono.",
          recommendedAction = "Cierra apps pesadas o deja descansar el equipo unos segundos.",
        )

      is OutOfMemoryError ->
        ClassifiedFailure(
          kind = ExecutionFailureKind.RESOURCE_PROTECTED,
          retryable = false,
          requiresSelfHealing = true,
          userMessage = "Tu teléfono se quedó sin memoria libre. Detuvimos la tarea a tiempo para evitar que la app se cierre.",
          recommendedAction = "Libera memoria cerrando otras apps antes de volver a analizar.",
        )

      is CircuitBreakerOpenException ->
        ClassifiedFailure(
          kind = ExecutionFailureKind.CIRCUIT_OPEN,
          retryable = false,
          requiresSelfHealing = false,
          userMessage = error.message ?: "Pausa preventiva activa tras varios intentos fallidos.",
          recommendedAction = "Espera unos segundos antes de volver a intentarlo.",
        )

      is TimeoutCancellationException,
      is SocketTimeoutException,
      ->
        ClassifiedFailure(
          kind = ExecutionFailureKind.TIMEOUT,
          retryable = true,
          requiresSelfHealing = true,
          userMessage = "La acción tardó demasiado y la detuvimos automáticamente para no trabar el teléfono.",
          recommendedAction = "Vuelve a intentarlo cuando el teléfono o tu conexión respondan mejor.",
        )

      is DeadObjectException,
      is RemoteException,
      is ServiceInterruptedException,
      ->
        ClassifiedFailure(
          kind = ExecutionFailureKind.IPC_OR_SERVICE_KILLED,
          retryable = true,
          requiresSelfHealing = true,
          userMessage = error.message ?: "El teléfono cerró esta función en segundo plano para ahorrar energía.",
          recommendedAction = "Intentaremos reconectar automáticamente; si se repite, desactiva el ahorro agresivo.",
        )

      is PathUnavailableException,
      is FileNotFoundException,
      is NoSuchFileException,
      ->
        ClassifiedFailure(
          kind = ExecutionFailureKind.PATH_MISSING_OR_CORRUPT,
          retryable = false,
          requiresSelfHealing = false,
          userMessage = error.message ?: "La carpeta o archivo ya no está disponible o perdió el permiso.",
          recommendedAction = "Vuelve a elegir la carpeta o comprueba que el archivo siga ahí.",
        )

      is SecurityException,
      is AccessDeniedException,
      ->
        ClassifiedFailure(
          kind = ExecutionFailureKind.PERMISSION_OR_POLICY_BLOCKED,
          retryable = false,
          requiresSelfHealing = false,
          userMessage = "Android no permitió acceder a esta función por falta de permiso o seguridad del equipo.",
          recommendedAction = "Revisa que el permiso esté activado para esta herramienta.",
        )

      is UnknownHostException ->
        ClassifiedFailure(
          kind = ExecutionFailureKind.TRANSIENT_IO,
          retryable = true,
          requiresSelfHealing = false,
          userMessage = "No se encontró el sitio o no tienes conexión a Internet en este momento.",
          recommendedAction = "Revisa tu Wi-Fi o datos móviles e inténtalo de nuevo.",
        )

      is IOException ->
        ClassifiedFailure(
          kind = ExecutionFailureKind.TRANSIENT_IO,
          retryable = true,
          requiresSelfHealing = false,
          userMessage = "Hubo una interrupción momentánea al leer los datos del teléfono o de la red.",
          recommendedAction = "Volveremos a intentarlo automáticamente en un momento.",
        )

      else -> classifyByMessage(error)
    }

  private fun classifyByMessage(error: Throwable): ClassifiedFailure {
    val msg = error.message.orEmpty().lowercase()
    return when {
      msg.contains("timeout") || msg.contains("tiempo") ->
        ClassifiedFailure(
          kind = ExecutionFailureKind.TIMEOUT,
          retryable = true,
          requiresSelfHealing = true,
          userMessage = "La tarea tardó demasiado y fue detenida de forma segura.",
          recommendedAction = "Inténtalo de nuevo en unos segundos.",
        )
      msg.contains("permission") || msg.contains("denied") || msg.contains("eacces") || msg.contains("selinux") ->
        ClassifiedFailure(
          kind = ExecutionFailureKind.PERMISSION_OR_POLICY_BLOCKED,
          retryable = false,
          requiresSelfHealing = false,
          userMessage = "Tu teléfono bloqueó el acceso a esta función por seguridad o falta de permiso.",
          recommendedAction = "Activa el permiso necesario para continuar.",
        )
      msg.contains("no such file") || msg.contains("enoent") || msg.contains("not found") ->
        ClassifiedFailure(
          kind = ExecutionFailureKind.PATH_MISSING_OR_CORRUPT,
          retryable = false,
          requiresSelfHealing = false,
          userMessage = "Esta función o archivo no está disponible en tu modelo de teléfono.",
          recommendedAction = "Es normal que algunos fabricantes no incluyan esta opción.",
        )
      else ->
        ClassifiedFailure(
          kind = ExecutionFailureKind.UNKNOWN,
          retryable = true,
          requiresSelfHealing = false,
          userMessage = "Ocurrió un imprevisto y detuvimos la acción de forma segura sin cerrar la app.",
          recommendedAction = "Puedes intentarlo de nuevo cuando gustes.",
        )
    }
  }
}

/**
 * Ejecutor de subprocesos con Watchdog independiente y lectura desacoplada en hilo daemon.
 *
 * Elimina de raíz el bloqueo infinito de `BufferedReader.readLine()` incluso cuando un comando
 * (como `su -c ...` o un subshell) genera procesos nietos que heredan `stdout`:
 * - Un hilo daemon lector drena `stdout` hasta [maxOutputChars].
 * - El hilo controlador espera estrictamente hasta [timeoutMs] en ciclos cortos comprobando
 *   cancelación cooperativa (`ensureActive()`).
 * - Al vencer el tiempo o cancelarse, destruye descendientes + proceso padre y cierra flujos,
 *   retornando de inmediato sin jamás quedar colgado.
 */
object ProcessWatchdogExecutor {

  private const val POLL_SLICE_MS = 80L
  private const val READER_JOIN_MS = 350L

  suspend fun execute(
    command: List<String>,
    timeoutMs: Long = 8_000L,
    maxOutputChars: Int = 32_768,
  ): WatchedProcessResult {
    currentCoroutineContext().ensureActive()
    val safeTimeoutMs = timeoutMs.coerceIn(300L, 60_000L)

    val startedProcess =
      try {
        ProcessBuilder(command).redirectErrorStream(true).start()
      } catch (e: IOException) {
        val raw = e.message.orEmpty().lowercase()
        val kind =
          when {
            raw.contains("no such file") || raw.contains("enoent") || raw.contains("cannot run program") ->
              ExecutionFailureKind.PATH_MISSING_OR_CORRUPT
            raw.contains("permission denied") || raw.contains("eacces") ->
              ExecutionFailureKind.PERMISSION_OR_POLICY_BLOCKED
            else -> ExecutionFailureKind.TRANSIENT_IO
          }
        return WatchedProcessResult(
          succeeded = false,
          exitCode = -1,
          output = "",
          failureKind = kind,
          diagnosticMessage =
            when (kind) {
              ExecutionFailureKind.PATH_MISSING_OR_CORRUPT ->
                "Binario o ruta no encontrada en el sistema (${command.firstOrNull().orEmpty()})."
              ExecutionFailureKind.PERMISSION_OR_POLICY_BLOCKED ->
                "Permiso denegado al iniciar el proceso (bloqueado por Android/SELinux/antivirus)."
              else -> e.message ?: "No se pudo iniciar el proceso del sistema."
            },
        )
      }

    val outputLock = Any()
    val outputBuffer = StringBuilder()
    val truncated = AtomicBoolean(false)

    val readerThread =
      Thread(
        {
          try {
            BufferedReader(InputStreamReader(startedProcess.inputStream)).use { reader ->
              while (!Thread.currentThread().isInterrupted) {
                val line = reader.readLine() ?: break
                synchronized(outputLock) {
                  if (outputBuffer.length < maxOutputChars) {
                    if (outputBuffer.isNotEmpty()) outputBuffer.append('\n')
                    val remaining = maxOutputChars - outputBuffer.length
                    if (line.length <= remaining) {
                      outputBuffer.append(line)
                    } else {
                      outputBuffer.append(line.take(remaining))
                      truncated.set(true)
                    }
                  } else {
                    truncated.set(true)
                  }
                }
              }
            }
          } catch (_: IOException) {
            // Stream cerrado limpiamente por finalización o watchdog
          } catch (_: Throwable) {
            // Protección defensiva del hilo lector
          }
        },
        "NextTools-ProcessReader",
      ).apply { isDaemon = true }
    readerThread.start()

    val deadlineNanos = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(safeTimeoutMs)
    var finished = false

    return try {
      while (!finished) {
        currentCoroutineContext().ensureActive()
        val remainingMs = TimeUnit.NANOSECONDS.toMillis(deadlineNanos - System.nanoTime())
        if (remainingMs <= 0L) break
        val slice = minOf(POLL_SLICE_MS, remainingMs)
        finished = startedProcess.waitFor(slice, TimeUnit.MILLISECONDS)
      }

      if (!finished) {
        terminateProcessTreeCleanly(startedProcess, readerThread)
        val partial = snapshotOutput(outputLock, outputBuffer, truncated.get(), maxOutputChars)
        return WatchedProcessResult(
          succeeded = false,
          exitCode = -1,
          output = partial,
          failureKind = ExecutionFailureKind.TIMEOUT,
            diagnosticMessage = "La tarea tardó demasiado y se detuvo automáticamente para evitar bloqueos.",
          )
      }

      runCatching { readerThread.join(READER_JOIN_MS) }
      val text = snapshotOutput(outputLock, outputBuffer, truncated.get(), maxOutputChars)
      val exitCode = startedProcess.exitValue()
      when {
        exitCode == 0 ->
          WatchedProcessResult(succeeded = true, exitCode = 0, output = text, diagnosticMessage = "Listo")

        exitCode >= 128 ->
          WatchedProcessResult(
            succeeded = false,
            exitCode = exitCode,
            output = text,
            failureKind = ExecutionFailureKind.IPC_OR_SERVICE_KILLED,
            diagnosticMessage = "El teléfono cerró esta acción en segundo plano (posible ahorro de batería).",
          )

        text.contains("Permission denied", ignoreCase = true) ||
          text.contains("SecurityException", ignoreCase = true) ->
          WatchedProcessResult(
            succeeded = false,
            exitCode = exitCode,
            output = text,
            failureKind = ExecutionFailureKind.PERMISSION_OR_POLICY_BLOCKED,
            diagnosticMessage = "Tu teléfono bloqueó el permiso para ejecutar esta acción.",
          )

        text.contains("No such file", ignoreCase = true) ->
          WatchedProcessResult(
            succeeded = false,
            exitCode = exitCode,
            output = text,
            failureKind = ExecutionFailureKind.PATH_MISSING_OR_CORRUPT,
            diagnosticMessage = "Esta función o archivo no existe en tu modelo de teléfono.",
          )

        else ->
          WatchedProcessResult(
            succeeded = false,
            exitCode = exitCode,
            output = text,
            failureKind = ExecutionFailureKind.UNKNOWN,
            diagnosticMessage = "No se pudo completar la acción en este teléfono.",
          )
      }
    } catch (cancelled: CancellationException) {
      terminateProcessTreeCleanly(startedProcess, readerThread)
      throw cancelled
    } finally {
      if (!finished || startedProcess.isAlive) {
        terminateProcessTreeCleanly(startedProcess, readerThread)
      }
    }
  }

  private fun snapshotOutput(
    lock: Any,
    buffer: StringBuilder,
    wasTruncated: Boolean,
    maxOutputChars: Int,
  ): String =
    synchronized(lock) {
      if (wasTruncated) "${buffer}\n[Salida truncada a $maxOutputChars caracteres]"
      else buffer.toString()
    }

  private fun terminateProcessTreeCleanly(process: Process, readerThread: Thread) {
    // En JVM 9+ (y pruebas unitarias) destruye también procesos nietos heredando stdout
    runCatching {
      val toHandle = process.javaClass.getMethod("toHandle")
      val handle = toHandle.invoke(process)
      val descendantsMethod = handle.javaClass.getMethod("descendants")
      val stream = descendantsMethod.invoke(handle) as? java.util.stream.Stream<*>
      stream?.forEach { child ->
        runCatching { child?.javaClass?.getMethod("destroyForcibly")?.invoke(child) }
      }
    }
    runCatching { process.destroyForcibly() }
    runCatching { process.inputStream.close() }
    runCatching { process.errorStream.close() }
    runCatching { process.outputStream.close() }
    runCatching { readerThread.interrupt() }
    runCatching { readerThread.join(120L) }
  }
}
