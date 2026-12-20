package com.nexttools.app.core.notification

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.nexttools.app.NextToolsApplication
import com.nexttools.app.core.execution.TaskLane
import com.nexttools.app.core.proactive.ProactiveCheckRunner

/**
 * Receptor interno no exportado para acciones rápidas directamente desde las notificaciones de Android:
 * - "Silenciar 1 h" en alertas preventivas de batería/cargador sin abrir la aplicación.
 * - "Cancelar" en notificaciones silenciosas de escaneo en curso (Escudo APK, Almacenamiento o Red Local).
 * - "Detener" en la notificación del cortafuegos local VPN sin disparar restricciones FGS de Android 12–16.
 */
class NotificationActionReceiver : BroadcastReceiver() {

  override fun onReceive(context: Context, intent: Intent?) {
    if (intent == null) return
    val container = (context.applicationContext as? NextToolsApplication)?.container ?: return

    when (intent.action) {
      ACTION_SNOOZE_ALERT -> {
        val alertKey = intent.getStringExtra(EXTRA_ALERT_KEY).orEmpty()
        val notificationId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, -1)
        if (alertKey.isNotBlank()) {
          container.notificationHelper.snoozeAlert(alertKey, SNOOZE_DURATION_MS)
        }
        if (notificationId > 0) {
          container.notificationHelper.cancelNotification(notificationId)
        }
      }
      ACTION_CANCEL_LANE -> {
        val laneName = intent.getStringExtra(EXTRA_TASK_LANE).orEmpty()
        val notificationId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, -1)
        val lane = runCatching { TaskLane.valueOf(laneName) }.getOrNull()
        if (lane != null) {
          container.taskOrchestrator.cancelLane(lane)
        }
        if (notificationId > 0) {
          container.notificationHelper.cancelNotification(notificationId)
        }
      }
      ACTION_STOP_FIREWALL -> {
        runCatching { container.localFirewallRepository.stopFirewall() }
      }
      ACTION_TRUST_WIFI_NETWORK -> {
        val wifiFp = intent.getStringExtra(EXTRA_WIFI_FINGERPRINT).orEmpty()
        val notificationId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, -1)
        if (wifiFp.isNotBlank()) {
          ProactiveCheckRunner.trustWifiFingerprint(context, wifiFp)
        }
        if (notificationId > 0) {
          container.notificationHelper.cancelNotification(notificationId)
        }
      }
    }
  }

  companion object {
    const val ACTION_SNOOZE_ALERT = "com.nexttools.app.action.SNOOZE_ALERT"
    const val ACTION_CANCEL_LANE = "com.nexttools.app.action.CANCEL_LANE"
    const val ACTION_STOP_FIREWALL = "com.nexttools.app.action.STOP_FIREWALL"
    const val ACTION_TRUST_WIFI_NETWORK = "com.nexttools.app.action.TRUST_WIFI_NETWORK"
    const val EXTRA_ALERT_KEY = "extra_alert_key"
    const val EXTRA_TASK_LANE = "extra_task_lane"
    const val EXTRA_WIFI_FINGERPRINT = "extra_wifi_fingerprint"
    const val EXTRA_NOTIFICATION_ID = "extra_notification_id"
    const val SNOOZE_DURATION_MS = 60L * 60L * 1000L
  }
}
