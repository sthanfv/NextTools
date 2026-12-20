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
import com.nexttools.app.core.notification.ProactiveNotificationPublisher
import com.nexttools.app.data.storage.AlertPreferencesRepository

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
  private const val KEY_LAST_HEALTH_CHECK_MS = "last_health_check_ms"
  private const val KEY_LAST_HEALTH_ALERT_MS = "last_health_alert_ms"

  private val checkLock = Any()

  /** Registra una huella SHA-256 de red Wi-Fi como confiable para no volver a preguntar en ella. */
  fun trustWifiFingerprint(context: Context, fingerprint: String) {
    val clean = fingerprint.trim()
    if (clean.isEmpty()) return
    synchronized(checkLock) {
      val prefs = context.applicationContext.getSharedPreferences(PROACTIVE_PREFS, Context.MODE_PRIVATE)
      val updated = ProactiveMonitorPolicy.appendTrustedFingerprint(prefs.getString(KEY_TRUSTED_WIFI_FPS, null), clean)
      prefs.edit().putString(KEY_TRUSTED_WIFI_FPS, updated).apply()
    }
  }

  /** Evalúa la red Wi-Fi activa y ofrece analizarla si es nueva, débil o abierta. */
  fun runWifiCheck(context: Context) {
    val appCtx = context.applicationContext
    val config = AlertPreferencesRepository(appCtx).loadConfig()
    if (!config.proactiveWifiCheckEnabled) return
    if (!ProactiveNotificationPublisher.canPostNotifications(appCtx)) return

    val snapshot = readCurrentWifiSnapshot(appCtx) ?: return
    synchronized(checkLock) {
      val prefs = appCtx.getSharedPreferences(PROACTIVE_PREFS, Context.MODE_PRIVATE)
      val now = System.currentTimeMillis()
      val lastFp = prefs.getString(KEY_LAST_WIFI_FP, null)
      val lastAlert = prefs.getLong(KEY_LAST_WIFI_ALERT_MS, 0L)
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
        )

      if (snapshot.fingerprint != null) {
        prefs.edit().putString(KEY_LAST_WIFI_FP, snapshot.fingerprint).apply()
      }
      if (alert != null && ProactiveNotificationPublisher.publish(appCtx, alert)) {
        prefs.edit().putLong(KEY_LAST_WIFI_ALERT_MS, now).apply()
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
      prefs.edit().putLong(KEY_LAST_HEALTH_CHECK_MS, now).apply()
      if (alert != null && ProactiveNotificationPublisher.publish(appCtx, alert)) {
        prefs.edit().putLong(KEY_LAST_HEALTH_ALERT_MS, now).apply()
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
