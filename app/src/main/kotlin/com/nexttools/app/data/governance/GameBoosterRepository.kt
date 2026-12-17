package com.nexttools.app.data.governance

import android.content.Context
import android.content.Intent
import android.net.wifi.WifiManager
import android.os.Build
import android.provider.Settings
import com.nexttools.app.core.privilege.ShizukuPrivilegeBridge
import com.nexttools.app.data.privilege.RootPowerBackend
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Motor nativo de Modo Juegos escalonado (Nivel 1 SDK público, Nivel 2 Shizuku y Nivel 3 Root):
 * - Activa WifiLock oficial de baja latencia (`WIFI_MODE_FULL_LOW_LATENCY`).
 * - Si Shizuku o Root están autorizados, ejecuta compilación AOT (`speed-profile`) y Game Mode Rendimiento.
 * - En Nivel 1, genera y copia comandos ADB oficiales validados contra bootloop.
 */
class GameBoosterRepository(
  private val context: Context,
  private val shizukuBridge: ShizukuPrivilegeBridge? = null,
  private val rootPowerBackend: RootPowerBackend? = null,
) {

  private val wifiManager by lazy {
    context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
  }

  private val wifiLockGuard = Any()
  @Volatile private var activeWifiLock: WifiManager.WifiLock? = null

  /**
   * Activa o libera el bloqueo Wi-Fi de baja latencia de Android (API 29+ WIFI_MODE_FULL_LOW_LATENCY).
   */
  fun setWifiLowLatencyEnabled(enable: Boolean): Boolean {
    if (!enable) {
      releaseAll()
      return false
    }
    val wm = wifiManager ?: return false
    return synchronized(wifiLockGuard) {
      runCatching {
          if (activeWifiLock?.isHeld == true) return@synchronized true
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
  }

  fun isWifiLowLatencyHeld(): Boolean =
    synchronized(wifiLockGuard) { activeWifiLock?.isHeld == true }

  /**
   * Libera el WifiLock de forma garantizada al pasar a segundo plano o cerrar la app.
   */
  fun releaseAll() {
    synchronized(wifiLockGuard) {
      val lock = activeWifiLock
      activeWifiLock = null
      runCatching {
        if (lock?.isHeld == true) {
          lock.release()
        }
      }
    }
  }

  /**
   * Ejecuta compilación AOT (`speed-profile`) + Game Mode directamente con Shizuku Nivel 2 o Root Nivel 3,
   * o prepara el script ADB oficial como respaldo seguro en Nivel 1.
   */
  suspend fun optimizeGamePackage(packageName: String): Pair<Boolean, String> =
    withContext(Dispatchers.IO) {
      ensureActive()
      if (!UadSafetyCatalog.isPackageSafeToTrim(packageName, context.packageName)) {
        return@withContext false to "Paquete protegido del sistema: optimización bloqueada por seguridad."
      }
      if (shizukuBridge?.isShizukuReady() == true) {
        val (applied, msg) = shizukuBridge.optimizeGameAotAndMode(packageName)
        if (applied) return@withContext true to msg
      }
      val rootStatus = rootPowerBackend?.status?.value
      if (rootStatus != null && rootStatus.isPowerBuild && rootStatus.rootGranted) {
        val aot =
          rootPowerBackend.executeGovernanceCommand(
            arrayOf("cmd", "package", "compile", "-m", "speed-profile", "-f", packageName),
          )
        val gameMode =
          rootPowerBackend.executeGovernanceCommand(
            arrayOf("cmd", "game", "mode", "performance", packageName),
          )
        if (aot.first || gameMode.first) {
          return@withContext true to
            "Modo Juegos aplicado con acceso Root en $packageName (AOT + perfil de rendimiento)."
        }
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
