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
    val captureMode = resolveCaptureMode(args)
    val accumulator = BoundedOutputAccumulator(captureMode)
    val readerThread =
      Thread(
        {
          try {
            BufferedReader(InputStreamReader(process.inputStream)).use { reader ->
              while (!Thread.currentThread().isInterrupted) {
                val line = reader.readLine() ?: break
                synchronized(outputLock) {
                  accumulator.appendLine(line)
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
      val text = synchronized(outputLock) { accumulator.build() }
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
      if (process.isAlive || readerThread.isAlive) {
        terminateCleanly(process, readerThread)
      } else {
        runCatching { process.outputStream.close() }
        runCatching { process.inputStream.close() }
        runCatching { process.errorStream.close() }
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

  internal enum class OutputCaptureMode(val maxChars: Int) {
    STANDARD_HEAD(MAX_OUTPUT_CHARS),
    DUMPSYS_POWER_BOUNDED(MAX_POWER_OUTPUT_CHARS),
    DUMPSYS_BATTERYSTATS_CHECKIN(MAX_POWER_OUTPUT_CHARS),
    DUMPSYS_ALARM_TAIL_STATS(MAX_ALARM_OUTPUT_CHARS),
  }

  /**
   * Acumulador acotado para respuestas Binder IPC (< 192 KB) que impide el truncado silencioso
   * de `Alarm Stats:` en `dumpsys alarm` y filtra en streaming secciones útiles de `batterystats --checkin`.
   */
  internal class BoundedOutputAccumulator(private val mode: OutputCaptureMode) {
    private val buffer = StringBuilder()
    private var foundAlarmStatsHeader = false

    fun appendLine(rawLine: String) {
      val line = if (rawLine.length <= MAX_SINGLE_LINE_CHARS) rawLine else rawLine.take(MAX_SINGLE_LINE_CHARS)
      when (mode) {
        OutputCaptureMode.DUMPSYS_ALARM_TAIL_STATS -> {
          if (!foundAlarmStatsHeader && line.trimStart().startsWith(ALARM_STATS_MARKER, ignoreCase = true)) {
            foundAlarmStatsHeader = true
            buffer.setLength(0)
          }
          if (foundAlarmStatsHeader) appendWithinCap(line) else appendRollingTail(line)
        }
        OutputCaptureMode.DUMPSYS_BATTERYSTATS_CHECKIN -> {
          if (isRelevantBatteryCheckinLine(line)) {
            appendWithinCap(line)
          }
        }
        else -> appendWithinCap(line)
      }
    }

    fun build(): String = buffer.toString()

    private fun appendWithinCap(line: String) {
      if (buffer.length >= mode.maxChars) return
      if (buffer.isNotEmpty()) buffer.append('\n')
      val remaining = mode.maxChars - buffer.length
      if (remaining <= 0) return
      buffer.append(if (line.length <= remaining) line else line.take(remaining))
    }

    private fun appendRollingTail(line: String) {
      if (buffer.isNotEmpty()) buffer.append('\n')
      buffer.append(line)
      val overflow = buffer.length - mode.maxChars
      if (overflow > 0) {
        buffer.delete(0, overflow)
      }
    }
  }

  companion object {
    const val ERROR_PREFIX = "ERR:"
    const val ERROR_TIMEOUT_PREFIX = "ERR_TIMEOUT:"
    const val ERROR_KILLED_PREFIX = "ERR_KILLED:"
    const val ERROR_DENIED_PREFIX = "ERR_DENIED:"
    const val ERROR_MISSING_PREFIX = "ERR_MISSING:"
    private const val ALARM_STATS_MARKER = "Alarm Stats:"
    private const val COMMAND_TIMEOUT_SECONDS = 12L
    private const val READER_JOIN_MS = 350L
    private const val MAX_SINGLE_LINE_CHARS = 2048
    private const val MAX_OUTPUT_CHARS = 65_536
    private const val MAX_POWER_OUTPUT_CHARS = 131_072
    private const val MAX_ALARM_OUTPUT_CHARS = 196_608

    internal fun resolveCaptureMode(args: Array<String>): OutputCaptureMode {
      if (args.firstOrNull() != "dumpsys") return OutputCaptureMode.STANDARD_HEAD
      return when {
        args.size == 2 && args[1] == "alarm" -> OutputCaptureMode.DUMPSYS_ALARM_TAIL_STATS
        args.size == 2 && (args[1] == "power" || args[1] == "meminfo") -> OutputCaptureMode.DUMPSYS_POWER_BOUNDED
        args.size == 3 && args[1] == "batterystats" && args[2] == "--checkin" ->
          OutputCaptureMode.DUMPSYS_BATTERYSTATS_CHECKIN
        else -> OutputCaptureMode.STANDARD_HEAD
      }
    }

    /**
     * Conserva solo las filas CSV útiles (`uid`, `m`, `pwi`) durante el streaming de `batterystats --checkin`,
     * evitando que cientos de KB de historial innecesario trunquen el consumo real al final del volcado.
     */
    internal fun isRelevantBatteryCheckinLine(line: String): Boolean {
      val trimmed = line.trim()
      if (trimmed.isEmpty()) return false
      var commaCount = 0
      var sectionStart = -1
      var sectionEnd = trimmed.length
      for (idx in trimmed.indices) {
        if (trimmed[idx] == ',') {
          commaCount++
          if (commaCount == 3) {
            sectionStart = idx + 1
          } else if (commaCount == 4) {
            sectionEnd = idx
            break
          }
        }
      }
      if (sectionStart < 0 || sectionEnd <= sectionStart) return false
      val section = trimmed.substring(sectionStart, sectionEnd)
      return section == "uid" || section == "m" || section == "pwi"
    }
  }
}
