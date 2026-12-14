package com.nexttools.app.data.governance

import android.content.Context
import android.content.Intent
import android.net.wifi.WifiManager
import android.os.Build
import android.provider.Settings
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Motor real de Modo Juegos (sin placebos ni task-killers destructivos):
 * - En cualquier Android sin Root: activa WifiLock de baja latencia (WIFI_MODE_FULL_LOW_LATENCY)
 *   para estabilizar el ping en partidas online, liberándose de forma determinística en ON_STOP.
 * - Con Root: ejecuta compilación AOT real (cmd package compile -m speed-profile -f <pkg>) y
 *   GameManager mode performance con timeout duro y destroyForcibly().
 * - Sin Root: genera los comandos ADB exactos listos para copiar y ejecutar por PC/Shizuku.
 */
class GameBoosterRepository(private val context: Context) {

  private val wifiManager by lazy {
    context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
  }

  private var activeWifiLock: WifiManager.WifiLock? = null

  /**
   * Activa o libera el bloqueo Wi-Fi de baja latencia de Android (API 29+ WIFI_MODE_FULL_LOW_LATENCY).
   */
  fun setWifiLowLatencyEnabled(enable: Boolean): Boolean {
    if (!enable) {
      releaseAll()
      return false
    }
    val wm = wifiManager ?: return false
    return runCatching {
        if (activeWifiLock?.isHeld == true) return true
        val mode =
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            WifiManager.WIFI_MODE_FULL_LOW_LATENCY
          } else {
            @Suppress("DEPRECATION")
            WifiManager.WIFI_MODE_FULL_HIGH_PERF
          }
        val lock = wm.createWifiLock(mode, "NextTools:GameLowLatency").apply {
          setReferenceCounted(false)
          acquire()
        }
        activeWifiLock = lock
        lock.isHeld
      }
      .getOrDefault(false)
  }

  fun isWifiLowLatencyHeld(): Boolean = activeWifiLock?.isHeld == true

  /**
   * Libera el WifiLock de forma garantizada al pasar a segundo plano o cerrar la app.
   */
  fun releaseAll() {
    runCatching {
      if (activeWifiLock?.isHeld == true) {
        activeWifiLock?.release()
      }
    }
    activeWifiLock = null
  }

  /**
   * Optimiza un juego o app pesada usando compilación AOT real (speed-profile) y GameManager API.
   * Devuelve el par (éxito directo, reporte o comandos ADB listos para copiar).
   */
  suspend fun optimizeGamePackage(packageName: String, hasRoot: Boolean): Pair<Boolean, String> =
    withContext(Dispatchers.IO) {
      ensureActive()
      if (!UadSafetyCatalog.isPackageSafeToTrim(packageName, context.packageName)) {
        return@withContext false to "Paquete protegido del sistema: optimización bloqueada por seguridad."
      }
      if (!hasRoot) {
        val adbScript =
          buildAdbGameBoostScript(packageName)
            ?: return@withContext false to "Paquete inválido o protegido del sistema."
        return@withContext false to adbScript
      }

      val compileOk = runTimedRootCommand("cmd package compile -m speed-profile -f $packageName", 12_000L)
      ensureActive()
      val gameModeOk =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
          runTimedRootCommand("cmd game mode performance $packageName", 4_000L)
        } else {
          false
        }

      when {
        compileOk && gameModeOk ->
          true to "Compilación AOT (speed-profile) y Modo Rendimiento aplicados a $packageName."
        compileOk ->
          true to "Compilación AOT (speed-profile) completada para $packageName (menos micro-tirones)."
        else ->
          false to "El sistema rechazó la optimización privilegiada para $packageName."
      }
    }

  /**
   * Abre los ajustes nativos de No Molestar para evitar notificaciones durante sesiones de juego.
   */
  fun createDoNotDisturbIntent(): Intent =
    Intent(Settings.ACTION_ZEN_MODE_PRIORITY_SETTINGS).apply {
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

  private fun runTimedRootCommand(command: String, timeoutMs: Long): Boolean {
    var proc: Process? = null
    return try {
      proc = ProcessBuilder("su", "-c", command).redirectErrorStream(true).start()
      if (!proc.waitFor(timeoutMs, TimeUnit.MILLISECONDS)) {
        proc.destroyForcibly()
        false
      } else {
        proc.exitValue() == 0
      }
    } catch (_: Exception) {
      proc?.destroyForcibly()
      false
    }
  }

  companion object {
    /**
     * Genera los comandos ADB oficiales (Android 12+) para precompilar un juego y activar modo rendimiento.
     * Devuelve null si el nombre de paquete es inválido o pertenece a componentes críticos protegidos.
     */
    fun buildAdbGameBoostScript(packageName: String): String? {
      if (!UadSafetyCatalog.isPackageSafeToTrim(packageName, "")) return null
      return buildString {
        appendLine("# Precompilación AOT (reduce micro-tirones sin Root):")
        appendLine("adb shell cmd package compile -m speed-profile -f $packageName")
        appendLine("# Modo Rendimiento GameManager (Android 12+):")
        append("adb shell cmd game mode performance $packageName")
      }
    }
  }
}
