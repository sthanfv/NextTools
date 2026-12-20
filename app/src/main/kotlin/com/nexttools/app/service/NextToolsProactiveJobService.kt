package com.nexttools.app.service

import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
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
import com.nexttools.app.core.notification.SystemNotificationHelper
import com.nexttools.app.core.proactive.ProactiveMonitorPolicy
import com.nexttools.app.data.storage.AlertPreferencesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Servicio ultra-ligero basado en [JobService] nativo que implementa el principio:
 * "despertar, revisar, avisar si hace falta y apagarse inmediatamente".
 *
 * Respeta el consentimiento explícito del usuario (opt-in) y jamás almacena nombres ni MAC de redes Wi-Fi.
 */
class NextToolsProactiveJobService : JobService() {

  private var serviceScope: CoroutineScope? = null

  override fun onStartJob(params: JobParameters): Boolean {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    serviceScope = scope
    scope.launch {
      try {
        withTimeoutOrNull(JOB_TIMEOUT_MS) {
          when (params.jobId) {
            ProactiveScheduler.JOB_ID_WIFI_CHECK -> handleWifiCheck()
            ProactiveScheduler.JOB_ID_PERIODIC_HEALTH -> handlePeriodicHealthCheck()
          }
        }
      } finally {
        jobFinished(params, false)
      }
    }
    return true
  }

  override fun onStopJob(params: JobParameters): Boolean {
    serviceScope?.cancel()
    serviceScope = null
    return false
  }

  private fun handleWifiCheck() {
    val config = AlertPreferencesRepository(applicationContext).loadConfig()
    if (!config.proactiveWifiCheckEnabled) return

    val notifHelper = SystemNotificationHelper(applicationContext)
    if (!notifHelper.hasNotificationPermission()) return

    val prefs = getSharedPreferences(PROACTIVE_PREFS, Context.MODE_PRIVATE)
    val now = System.currentTimeMillis()
    val wifiDetails = readCurrentWifiSnapshot()
    if (wifiDetails != null) {
      val (fingerprint, rssiDbm, isOpen) = wifiDetails
      val lastFp = prefs.getString(KEY_LAST_WIFI_FP, null)
      val lastAlert = prefs.getLong(KEY_LAST_WIFI_ALERT_MS, 0L)
      val alert =
        ProactiveMonitorPolicy.evaluateWifiConnection(
          networkFingerprint = fingerprint,
          lastFingerprint = lastFp,
          rssiDbm = rssiDbm,
          isOpenNetwork = isOpen,
          lastAlertAtMs = lastAlert,
          nowMs = now,
        )
      if (fingerprint != null) {
        prefs.edit().putString(KEY_LAST_WIFI_FP, fingerprint).apply()
      }
      if (alert != null) {
        val sent = notifHelper.notifyPreventiveAlert(
          alertKey = alert.alertKey,
          title = alert.title,
          body = alert.body,
          isCritical = alert.isCritical,
          cooldownMs = ProactiveMonitorPolicy.WIFI_ALERT_COOLDOWN_MS,
          destination = alert.destination,
        )
        if (sent) {
          prefs.edit().putLong(KEY_LAST_WIFI_ALERT_MS, now).apply()
        }
      }
    }
  }

  private fun handlePeriodicHealthCheck() {
    val config = AlertPreferencesRepository(applicationContext).loadConfig()
    if (!config.proactiveHealthCheckEnabled) return

    val notifHelper = SystemNotificationHelper(applicationContext)
    if (!notifHelper.hasNotificationPermission()) return

    val prefs = getSharedPreferences(PROACTIVE_PREFS, Context.MODE_PRIVATE)
    val now = System.currentTimeMillis()
    val lastCheck = prefs.getLong(KEY_LAST_HEALTH_CHECK_MS, now - ProactiveMonitorPolicy.PERIODIC_HEALTH_INTERVAL_MS)
    val lastAlert = prefs.getLong(KEY_LAST_HEALTH_ALERT_MS, 0L)

    val freeStoragePct = readFreeStoragePercent()
    val batteryTempC = readBatteryTempCelsius()
    val riskyNewApps = findRiskyAppsInstalledSince(lastCheck)

    val alert =
      ProactiveMonitorPolicy.evaluatePeriodicHealth(
        freeStoragePercent = freeStoragePct,
        batteryTempCelsius = batteryTempC,
        riskyNewAppLabels = riskyNewApps,
        lastAlertAtMs = lastAlert,
        nowMs = now,
      )
    prefs.edit().putLong(KEY_LAST_HEALTH_CHECK_MS, now).apply()
    if (alert != null) {
      val sent = notifHelper.notifyPreventiveAlert(
        alertKey = alert.alertKey,
        title = alert.title,
        body = alert.body,
        isCritical = alert.isCritical,
        cooldownMs = ProactiveMonitorPolicy.HEALTH_ALERT_COOLDOWN_MS,
        destination = alert.destination,
      )
      if (sent) {
        prefs.edit().putLong(KEY_LAST_HEALTH_ALERT_MS, now).apply()
      }
    }
    if (config.proactiveWifiCheckEnabled) {
      val scheduler = getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler
      if (scheduler != null) {
        ProactiveScheduler.scheduleNextWifiCheck(scheduler, ComponentName(this, javaClass))
      }
    }
  }

  private fun readCurrentWifiSnapshot(): Triple<String?, Int, Boolean?>? {
    val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return null
    val active = cm.activeNetwork ?: return null
    val caps = cm.getNetworkCapabilities(active) ?: return null
    if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return null

    val wifiInfo =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        caps.transportInfo as? WifiInfo
      } else {
        @Suppress("DEPRECATION")
        (applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager)?.connectionInfo
      }
    val rssi = wifiInfo?.rssi ?: -127
    @Suppress("DEPRECATION")
    val rawId = wifiInfo?.bssid?.takeIf { it != "02:00:00:00:00:00" } ?: wifiInfo?.ssid
    val fingerprint = ProactiveMonitorPolicy.computeWifiFingerprint(rawId)
    val isOpen =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && wifiInfo != null) {
        when (wifiInfo.currentSecurityType) {
          WifiInfo.SECURITY_TYPE_OPEN, WifiInfo.SECURITY_TYPE_OWE ->
            wifiInfo.currentSecurityType == WifiInfo.SECURITY_TYPE_OPEN
          WifiInfo.SECURITY_TYPE_UNKNOWN -> null
          else -> false
        }
      } else {
        null
      }
    return Triple(fingerprint, rssi, isOpen)
  }

  private fun readFreeStoragePercent(): Int =
    runCatching {
      val stat = StatFs(Environment.getDataDirectory().path)
      val total = stat.totalBytes
      if (total <= 0L) -1 else ((stat.availableBytes * 100L) / total).toInt()
    }.getOrDefault(-1)

  private fun readBatteryTempCelsius(): Float =
    runCatching {
      val intent = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
      val tenths = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
      tenths / 10f
    }.getOrDefault(0f)

  private fun findRiskyAppsInstalledSince(sinceMs: Long): List<String> =
    runCatching {
      val pm = packageManager
      val flags = PackageManager.GET_PERMISSIONS
      @Suppress("DEPRECATION")
      val packages = pm.getInstalledPackages(flags)
      val results = mutableListOf<String>()
      for (pkg in packages) {
        val appInfo = pkg.applicationInfo ?: continue
        val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
        if (isSystem || pkg.packageName == packageName) continue
        if (pkg.firstInstallTime <= sinceMs) continue
        val perms = pkg.requestedPermissions?.toSet().orEmpty()
        if (ProactiveMonitorPolicy.isNewAppRisky(perms)) {
          results += pm.getApplicationLabel(appInfo).toString()
        }
      }
      results
    }.getOrDefault(emptyList())

  private companion object {
    const val JOB_TIMEOUT_MS = 8_000L
    const val PROACTIVE_PREFS = "nexttools_proactive_state"
    const val KEY_LAST_WIFI_FP = "last_wifi_fp"
    const val KEY_LAST_WIFI_ALERT_MS = "last_wifi_alert_ms"
    const val KEY_LAST_HEALTH_CHECK_MS = "last_health_check_ms"
    const val KEY_LAST_HEALTH_ALERT_MS = "last_health_alert_ms"
  }
}
