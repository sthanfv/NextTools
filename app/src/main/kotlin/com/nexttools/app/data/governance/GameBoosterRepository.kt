package com.nexttools.app.data.governance

import android.content.Context
import android.content.Intent
import android.net.wifi.WifiManager
import android.os.Build
import android.provider.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Motor nativo de Modo Juegos compatible con políticas de Google Play Store (100 % APIs públicas):
 * - Activa WifiLock oficial de baja latencia (WIFI_MODE_FULL_LOW_LATENCY) para estabilizar el ping
 *   en partidas online, liberándose de forma determinística en ON_STOP.
 * - Facilita acceso directo a No Molestar oficial del sistema.
 * - Genera comandos ADB oficiales (AOT speed-profile + GameManager) validados contra bootloop
 *   listos para copiar por acción voluntaria del usuario.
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
   * Prepara el script oficial ADB de precompilación AOT (speed-profile) y GameManager API
   * validando previamente que el paquete sea seguro mediante [UadSafetyCatalog].
   */
  suspend fun optimizeGamePackage(
    packageName: String,
    @Suppress("UNUSED_PARAMETER") hasRoot: Boolean,
  ): Pair<Boolean, String> =
    withContext(Dispatchers.IO) {
      ensureActive()
      if (!UadSafetyCatalog.isPackageSafeToTrim(packageName, context.packageName)) {
        return@withContext false to "Paquete protegido del sistema: optimización bloqueada por seguridad."
      }
      val adbScript =
        buildAdbGameBoostScript(packageName)
          ?: return@withContext false to "Paquete inválido o protegido del sistema."
      false to adbScript
    }

  /**
   * Abre los ajustes nativos de No Molestar para evitar notificaciones durante sesiones de juego.
   */
  fun createDoNotDisturbIntent(): Intent =
    Intent(Settings.ACTION_ZEN_MODE_PRIORITY_SETTINGS).apply {
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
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
