package com.nexttools.app.core.privilege

import android.content.Context
import androidx.annotation.Keep
import com.nexttools.app.BuildConfig
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

/**
 * Servicio remoto ejecutado dentro del proceso Shizuku (`uid 2000`) mediante UserService AIDL.
 *
 * Blindaje forense:
 * - Cada comando pasa nuevamente por [PrivilegeCommandPolicy] dentro del proceso remoto.
 * - Desacopla la lectura de `stdout` en un hilo daemon mientras el hilo Binder espera un techo
 *   estricto de [COMMAND_TIMEOUT_SECONDS] con `process.waitFor(...)`, evitando bloqueos infinitos
 *   incluso si un comando o proceso nieto mantiene abierto `stdout`.
 */
@Keep
class ShizukuShellUserService() : IShellUserService.Stub() {

  @Suppress("UNUSED_PARAMETER")
  @Keep
  constructor(context: Context) : this()

  override fun destroy() {
    exitProcess(0)
  }

  override fun executeCommand(args: Array<String>?): String {
    if (args == null || !PrivilegeCommandPolicy.isAllowedCommand(args, BuildConfig.APPLICATION_ID)) {
      return "$ERROR_DENIED_PREFIX Comando rechazado por la política de seguridad de NextTools."
    }

    val process =
      try {
        ProcessBuilder(args.toList())
          .redirectErrorStream(true)
          .start()
      } catch (e: IOException) {
        val raw = e.message.orEmpty().lowercase()
        return when {
          raw.contains("no such file") || raw.contains("enoent") ->
            "$ERROR_MISSING_PREFIX Binario o ruta no encontrada en este dispositivo."
          raw.contains("permission denied") || raw.contains("eacces") ->
            "$ERROR_DENIED_PREFIX Permiso denegado al iniciar el proceso privilegiado."
          else -> "$ERROR_PREFIX ${e.message ?: "No se pudo iniciar el comando en Shizuku."}"
        }
      }

    val outputLock = Any()
    val output = StringBuilder()
    val readerThread =
      Thread(
        {
          try {
            BufferedReader(InputStreamReader(process.inputStream)).use { reader ->
              while (!Thread.currentThread().isInterrupted) {
                val line = reader.readLine() ?: break
                synchronized(outputLock) {
                  if (output.length < MAX_OUTPUT_CHARS) {
                    if (output.isNotEmpty()) output.append('\n')
                    val remaining = MAX_OUTPUT_CHARS - output.length
                    output.append(if (line.length <= remaining) line else line.take(remaining))
                  }
                }
              }
            }
          } catch (_: IOException) {
            // Stream cerrado al finalizar o expirar el watchdog
          }
        },
        "NextTools-ShizukuReader",
      ).apply { isDaemon = true }
    readerThread.start()

    return try {
      val finished = process.waitFor(COMMAND_TIMEOUT_SECONDS, TimeUnit.SECONDS)
      if (!finished) {
        terminateCleanly(process, readerThread)
        return "$ERROR_TIMEOUT_PREFIX Tiempo máximo (${COMMAND_TIMEOUT_SECONDS} s) agotado; proceso detenido por watchdog."
      }

      runCatching { readerThread.join(READER_JOIN_MS) }
      val exitCode = process.exitValue()
      val text = synchronized(outputLock) { output.toString() }
      when {
        exitCode == 0 -> text.ifBlank { "OK" }
        exitCode >= 128 ->
          "$ERROR_KILLED_PREFIX El proceso fue cerrado por el sistema (señal código $exitCode)."
        text.contains("SecurityException", ignoreCase = true) ||
          text.contains("Permission denied", ignoreCase = true) ->
          "$ERROR_DENIED_PREFIX ${text.take(260)}"
        text.contains("No such file", ignoreCase = true) ||
          text.contains("not found", ignoreCase = true) ->
          "$ERROR_MISSING_PREFIX ${text.take(260)}"
        else -> "$ERROR_PREFIX (código $exitCode) ${text.take(300)}"
      }
    } catch (e: Exception) {
      terminateCleanly(process, readerThread)
      "$ERROR_PREFIX ${e.message ?: "Error al ejecutar el comando privilegiado."}"
    } finally {
      if (process.isAlive) {
        terminateCleanly(process, readerThread)
      }
    }
  }

  private fun terminateCleanly(process: Process, readerThread: Thread) {
    runCatching { process.destroyForcibly() }
    runCatching { process.inputStream.close() }
    runCatching { process.errorStream.close() }
    runCatching { process.outputStream.close() }
    runCatching { readerThread.interrupt() }
    runCatching { readerThread.join(120L) }
  }

  companion object {
    const val ERROR_PREFIX = "ERR:"
    const val ERROR_TIMEOUT_PREFIX = "ERR_TIMEOUT:"
    const val ERROR_KILLED_PREFIX = "ERR_KILLED:"
    const val ERROR_DENIED_PREFIX = "ERR_DENIED:"
    const val ERROR_MISSING_PREFIX = "ERR_MISSING:"
    private const val COMMAND_TIMEOUT_SECONDS = 12L
    private const val READER_JOIN_MS = 350L
    private const val MAX_OUTPUT_CHARS = 65_536
  }
}
