package com.nexttools.app.core.proactive

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import androidx.core.content.edit
import com.nexttools.app.core.notification.ProactiveNotificationPublisher
import com.nexttools.app.data.storage.AlertPreferencesRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Ejecutor compartido y atómico para las comprobaciones proactivas de Wi-Fi y salud del dispositivo.
 *
 * Puede ser invocado tanto por [com.nexttools.app.service.NextToolsProactiveJobService] en segundo plano
 * como por el monitor ligero en caliente cuando el proceso ya reside en memoria, evitando duplicar lógica
 * y protegiendo contra condiciones de carrera mediante un candado interno.
 */
object ProactiveCheckRunner {

  private const val PROACTIVE_PREFS = "nexttools_proactive_state"
  private const val KEY_LAST_WIFI_FP = "last_wifi_fp"
  private const val KEY_LAST_WIFI_ALERT_MS = "last_wifi_alert_ms"
  private const val KEY_TRUSTED_WIFI_FPS = "trusted_wifi_fps"
  private const val KEY_WIFI_WAS_DISCONNECTED = "wifi_was_disconnected"
  private const val KEY_LAST_HEALTH_CHECK_MS = "last_health_check_ms"
  private const val KEY_LAST_HEALTH_ALERT_MS = "last_health_alert_ms"

  private val checkLock = Any()
  private val _pendingInAppPrompt = MutableStateFlow<WifiSecurityAuditPrompt?>(null)
  private val _trustedWifiFingerprints = MutableStateFlow<List<String>>(emptyList())

  /** Solicitud pendiente para mostrar el diálogo interno de auditoría Wi-Fi dentro de la aplicación. */
  val pendingInAppPrompt: StateFlow<WifiSecurityAuditPrompt?> = _pendingInAppPrompt.asStateFlow()

  /** Lista ordenada de huellas SHA-256 de redes marcadas como confiables por el usuario. */
  val trustedWifiFingerprints: StateFlow<List<String>> = _trustedWifiFingerprints.asStateFlow()

  /** Descarta el diálogo interno de auditoría Wi-Fi si coincide con [alertKey] (o de forma incondicional si es null). */
  fun dismissInAppPrompt(alertKey: String? = null) {
    synchronized(checkLock) {
      val current = _pendingInAppPrompt.value ?: return
      if (alertKey == null || current.alertKey == alertKey) {
        _pendingInAppPrompt.value = null
      }
    }
  }

  /** Sincroniza en memoria la lista de huellas Wi-Fi confiables desde preferencias locales. */
  fun refreshTrustedWifiFingerprints(context: Context) {
    synchronized(checkLock) {
      val prefs = context.applicationContext.getSharedPreferences(PROACTIVE_PREFS, Context.MODE_PRIVATE)
      val parsed = ProactiveMonitorPolicy.parseTrustedFingerprints(prefs.getString(KEY_TRUSTED_WIFI_FPS, null))
      _trustedWifiFingerprints.value = parsed.toList().sorted()
    }
  }

  /** Registra una huella SHA-256 de red Wi-Fi como confiable para no volver a preguntar en ella. */
  fun trustWifiFingerprint(context: Context, fingerprint: String) {
    val clean = fingerprint.trim().lowercase()
    if (clean.isEmpty()) return
    synchronized(checkLock) {
      val prefs = context.applicationContext.getSharedPreferences(PROACTIVE_PREFS, Context.MODE_PRIVATE)
      val updated = ProactiveMonitorPolicy.appendTrustedFingerprint(prefs.getString(KEY_TRUSTED_WIFI_FPS, null), clean)
      prefs.edit { putString(KEY_TRUSTED_WIFI_FPS, updated) }
      _trustedWifiFingerprints.value = ProactiveMonitorPolicy.parseTrustedFingerprints(updated).toList().sorted()
      if (_pendingInAppPrompt.value?.networkFingerprint?.lowercase() == clean) {
        _pendingInAppPrompt.value = null
      }
    }
  }

  /** Elimina una huella SHA-256 específica de la lista de redes confiables para volver a evaluarla al conectarse. */
  fun forgetWifiFingerprint(context: Context, fingerprint: String) {
    val clean = fingerprint.trim().lowercase()
    if (clean.isEmpty()) return
    synchronized(checkLock) {
      val prefs = context.applicationContext.getSharedPreferences(PROACTIVE_PREFS, Context.MODE_PRIVATE)
      val updated = ProactiveMonitorPolicy.removeTrustedFingerprint(prefs.getString(KEY_TRUSTED_WIFI_FPS, null), clean)
      prefs.edit { putString(KEY_TRUSTED_WIFI_FPS, updated) }
      _trustedWifiFingerprints.value = ProactiveMonitorPolicy.parseTrustedFingerprints(updated).toList().sorted()
    }
  }

  /** Limpia por completo las redes Wi-Fi marcadas como confiables. */
  fun clearAllTrustedWifiFingerprints(context: Context) {
    synchronized(checkLock) {
      val prefs = context.applicationContext.getSharedPreferences(PROACTIVE_PREFS, Context.MODE_PRIVATE)
      prefs.edit { remove(KEY_TRUSTED_WIFI_FPS) }
      _trustedWifiFingerprints.value = emptyList()
    }
  }

  /** Marca que el dispositivo se desconectó del Wi-Fi para distinguir una reconexión fresca y descartar avisos obsoletos. */
  fun markWifiDisconnected(context: Context) {
    synchronized(checkLock) {
      _pendingInAppPrompt.value = null
      val prefs = context.applicationContext.getSharedPreferences(PROACTIVE_PREFS, Context.MODE_PRIVATE)
      prefs.edit { putBoolean(KEY_WIFI_WAS_DISCONNECTED, true) }
    }
  }

  /**
   * Evalúa la red Wi-Fi activa y genera el aviso de auditoría (diálogo interno y, si hay permiso, notificación nativa)
   * cuando la red es nueva, abierta o reconectada según las preferencias del usuario.
   */
  fun runWifiCheck(context: Context) {
    val appCtx = context.applicationContext
    val config = AlertPreferencesRepository(appCtx).loadConfig()
    if (!config.proactiveWifiCheckEnabled) return

    val snapshot = readCurrentWifiSnapshot(appCtx) ?: return
    val canPostNotification = ProactiveNotificationPublisher.canPostNotifications(appCtx)
    synchronized(checkLock) {
      val prefs = appCtx.getSharedPreferences(PROACTIVE_PREFS, Context.MODE_PRIVATE)
      val now = System.currentTimeMillis()
      val lastFp = prefs.getString(KEY_LAST_WIFI_FP, null)
      val lastAlert = prefs.getLong(KEY_LAST_WIFI_ALERT_MS, 0L)
      val wasDisconnected = prefs.getBoolean(KEY_WIFI_WAS_DISCONNECTED, false)
      val trusted = ProactiveMonitorPolicy.parseTrustedFingerprints(prefs.getString(KEY_TRUSTED_WIFI_FPS, null))

      val alert =
        ProactiveMonitorPolicy.evaluateWifiConnection(
          networkFingerprint = snapshot.fingerprint,
          lastFingerprint = lastFp,
          rssiDbm = snapshot.rssiDbm,
          isOpenNetwork = snapshot.isOpenNetwork,
          lastAlertAtMs = lastAlert,
          nowMs = now,
          trustedFingerprints = trusted,
          promptOnKnownNetworks = config.proactiveWifiPromptKnownNetworks,
          wasPreviouslyDisconnected = wasDisconnected,
        )

      prefs.edit {
        putBoolean(KEY_WIFI_WAS_DISCONNECTED, false)
        if (snapshot.fingerprint != null) {
          putString(KEY_LAST_WIFI_FP, snapshot.fingerprint)
        }
        if (alert != null) {
          _pendingInAppPrompt.value =
            ProactiveMonitorPolicy.buildInAppAuditPrompt(
              alert = alert,
              rssiDbm = snapshot.rssiDbm,
              isOpenNetwork = snapshot.isOpenNetwork,
              nowMs = now,
            )
          if (canPostNotification) {
            ProactiveNotificationPublisher.publish(appCtx, alert)
          }
          putLong(KEY_LAST_WIFI_ALERT_MS, now)
        }
      }
    }
  }

  /** Ejecuta el chequeo periódico acotado de espacio libre, temperatura y apps nuevas con permisos riesgosos. */
  fun runPeriodicHealthCheck(context: Context) {
    val appCtx = context.applicationContext
    val config = AlertPreferencesRepository(appCtx).loadConfig()
    if (!config.proactiveHealthCheckEnabled) return
    if (!ProactiveNotificationPublisher.canPostNotifications(appCtx)) return

    synchronized(checkLock) {
      val prefs = appCtx.getSharedPreferences(PROACTIVE_PREFS, Context.MODE_PRIVATE)
      val now = System.currentTimeMillis()
      val hasPreviousBaseline = prefs.contains(KEY_LAST_HEALTH_CHECK_MS)
      val sinceMs =
        if (hasPreviousBaseline) {
          prefs.getLong(KEY_LAST_HEALTH_CHECK_MS, now)
        } else {
          // En la primera corrida solo revisa instalaciones de las últimas 24 h para no alertar por apps antiguas
          now - 24L * 60L * 60L * 1000L
        }
      val lastAlert = prefs.getLong(KEY_LAST_HEALTH_ALERT_MS, 0L)

      val freeStoragePct = readFreeStoragePercent()
      val batteryTempC = readBatteryTempCelsius(appCtx)
      val riskyNewApps = findRiskyAppsInstalledSince(appCtx, sinceMs)

      val alert =
        ProactiveMonitorPolicy.evaluatePeriodicHealth(
          freeStoragePercent = freeStoragePct,
          batteryTempCelsius = batteryTempC,
          riskyNewAppLabels = riskyNewApps,
          lastAlertAtMs = lastAlert,
          nowMs = now,
        )
      prefs.edit { putLong(KEY_LAST_HEALTH_CHECK_MS, now) }
      if (alert != null && ProactiveNotificationPublisher.publish(appCtx, alert)) {
        prefs.edit { putLong(KEY_LAST_HEALTH_ALERT_MS, now) }
      }
    }
  }

  private data class WifiSnapshot(
    val fingerprint: String?,
    val rssiDbm: Int,
    val isOpenNetwork: Boolean?,
  )

  private fun readCurrentWifiSnapshot(appCtx: Context): WifiSnapshot? {
    val cm = appCtx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return null
    val active = cm.activeNetwork ?: return null
    val caps = cm.getNetworkCapabilities(active) ?: return null
    if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return null

    val linkProps = runCatching { cm.getLinkProperties(active) }.getOrNull()
    val gateways =
      linkProps
        ?.routes
        ?.mapNotNull { route -> route.gateway?.hostAddress?.takeIf { it != "0.0.0.0" && it != "::" } }
        .orEmpty()
    val dnsServers = linkProps?.dnsServers?.mapNotNull { it.hostAddress }.orEmpty()
    val routePrefixes = linkProps?.routes?.map { it.destination.toString() }.orEmpty()

    val wifiMgr = appCtx.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    val transportWifi = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) caps.transportInfo as? WifiInfo else null
    @Suppress("DEPRECATION")
    val fallbackWifi = runCatching { wifiMgr?.connectionInfo }.getOrNull()
    val wifiInfo = transportWifi ?: fallbackWifi

    val rssi =
      listOfNotNull(transportWifi?.rssi, fallbackWifi?.rssi).firstOrNull { it in -120..-1 } ?: -127
    @Suppress("DEPRECATION")
    val rawWifiId =
      listOfNotNull(transportWifi?.bssid, fallbackWifi?.bssid, transportWifi?.ssid, fallbackWifi?.ssid)
        .firstOrNull { ProactiveMonitorPolicy.computeWifiFingerprint(it) != null }

    val fingerprint =
      ProactiveMonitorPolicy.resolveBestNetworkFingerprint(
        rawWifiIdentifier = rawWifiId,
        gateways = gateways,
        dnsServers = dnsServers,
        routePrefixes = routePrefixes,
      )

    val isOpen =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && wifiInfo != null) {
        when (wifiInfo.currentSecurityType) {
          WifiInfo.SECURITY_TYPE_OPEN -> true
          WifiInfo.SECURITY_TYPE_UNKNOWN -> null
          else -> false
        }
      } else {
        null
      }
    return WifiSnapshot(fingerprint = fingerprint, rssiDbm = rssi, isOpenNetwork = isOpen)
  }

  private fun readFreeStoragePercent(): Int =
    runCatching {
      val stat = StatFs(Environment.getDataDirectory().path)
      val total = stat.totalBytes
      if (total <= 0L) -1 else ((stat.availableBytes * 100L) / total).toInt()
    }.getOrDefault(-1)

  private fun readBatteryTempCelsius(appCtx: Context): Float =
    runCatching {
      val intent = appCtx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
      val tenths = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
      tenths / 10f
    }.getOrDefault(0f)

  @android.annotation.SuppressLint("QueryPermissionsNeeded")
  private fun findRiskyAppsInstalledSince(appCtx: Context, sinceMs: Long): List<String> =
    runCatching {
      val pm = appCtx.packageManager
      @Suppress("DEPRECATION")
      val packages = pm.getInstalledPackages(PackageManager.GET_PERMISSIONS)
      val results = mutableListOf<String>()
      for (pkg in packages) {
        val appInfo = pkg.applicationInfo ?: continue
        val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
        if (isSystem || pkg.packageName == appCtx.packageName) continue
        if (pkg.firstInstallTime <= sinceMs) continue
        val perms = pkg.requestedPermissions?.toSet().orEmpty()
        if (ProactiveMonitorPolicy.isNewAppRisky(perms)) {
          results += pm.getApplicationLabel(appInfo).toString()
        }
      }
      results
    }.getOrDefault(emptyList())
}
