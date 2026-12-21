package com.nexttools.app.core.notification

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.nexttools.app.MainActivity
import com.nexttools.app.R
import com.nexttools.app.core.proactive.ProactiveAlertMessage
import com.nexttools.app.ui.NextToolsViewModel

/**
 * Publicador dedicado para avisos y sugerencias del asistente proactivo de NextTools.
 *
 * Mantiene `SystemNotificationHelper.kt` por debajo del límite estricto de 450 líneas y añade la acción
 * interactiva **"Confiar en esta red"** para recordar redes Wi-Fi habituales sin volver a preguntar.
 */
object ProactiveNotificationPublisher {

  private const val CHANNEL_HEALTH_ALERTS = "nexttools_health_alerts_v2"
  private const val CHANNEL_PROACTIVE_SUGGESTIONS = "nexttools_scan_reports_v2"
  private const val COLOR_CRITICAL_RED = 0xFFDC2626.toInt()
  private const val COLOR_BRAND_CYAN = 0xFF0284C7.toInt()

  fun canPostNotifications(context: Context): Boolean =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED
    } else {
      NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

  @SuppressLint("MissingPermission")
  fun publish(context: Context, alert: ProactiveAlertMessage): Boolean {
    val appCtx = context.applicationContext
    if (!canPostNotifications(appCtx)) return false

    return runCatching {
      ensureChannels(appCtx)
      val notificationId = (alert.alertKey.hashCode() and 0x0FFFFFFF).coerceAtLeast(3500)
      val openPending = buildDeepLinkPendingIntent(appCtx, notificationId, alert.destination)
      val snoozePending =
        buildReceiverPendingIntent(
          context = appCtx,
          requestCode = notificationId + 11_000,
          action = NotificationActionReceiver.ACTION_SNOOZE_ALERT,
          notificationId = notificationId,
          extraKey = NotificationActionReceiver.EXTRA_ALERT_KEY,
          extraValue = alert.alertKey,
        )

      val channelId = if (alert.isCritical) CHANNEL_HEALTH_ALERTS else CHANNEL_PROACTIVE_SUGGESTIONS
      val accent = if (alert.isCritical) COLOR_CRITICAL_RED else COLOR_BRAND_CYAN

      val publicLockScreen =
        NotificationCompat.Builder(appCtx, channelId)
          .setSmallIcon(R.drawable.ic_stat_nexttools)
          .setContentTitle("NextTools")
          .setContentText("Sugerencia de diagnóstico disponible")
          .setColor(accent)
          .build()

      val builder =
        NotificationCompat.Builder(appCtx, channelId)
          .setSmallIcon(R.drawable.ic_stat_nexttools)
          .setContentTitle(alert.title)
          .setContentText(alert.body)
          .setSubText(alert.destination.subTextEs)
          .setStyle(NotificationCompat.BigTextStyle().bigText(alert.body))
          .setColor(accent)
          .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
          .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
          .setPublicVersion(publicLockScreen)
          .setContentIntent(openPending)
          .setPriority(
            if (alert.isCritical) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT,
          )
          .setOnlyAlertOnce(true)
          .setAutoCancel(true)
          .setGroup(NotificationGroupCoordinator.GROUP_KEY_ALERTS)
          .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
          .addAction(0, alert.destination.actionLabelEs, openPending)

      val wifiFp = alert.networkFingerprint
      if (alert.canTrustNetwork && !wifiFp.isNullOrBlank()) {
        val trustPending =
          buildReceiverPendingIntent(
            context = appCtx,
            requestCode = notificationId + 12_000,
            action = NotificationActionReceiver.ACTION_TRUST_WIFI_NETWORK,
            notificationId = notificationId,
            extraKey = NotificationActionReceiver.EXTRA_WIFI_FINGERPRINT,
            extraValue = wifiFp,
          )
        builder.addAction(0, "Confiar en esta red", trustPending)
      } else {
        builder.addAction(0, "Silenciar 1 h", snoozePending)
      }

      NotificationManagerCompat.from(appCtx).notify(notificationId, builder.build())
      NotificationGroupCoordinator.syncGroupSummary(appCtx, NotificationGroupCategory.ALERTS)
      true
    }.getOrDefault(false)
  }

  /** Respaldo seguro cuando Android 12–16 impide lanzar la ventana de confirmación en segundo plano. */
  @SuppressLint("MissingPermission")
  fun notifyInstallPromptFallback(context: Context, title: String, body: String) {
    val appCtx = context.applicationContext
    if (!canPostNotifications(appCtx)) return
    runCatching {
      ensureChannels(appCtx)
      val openPending = buildDeepLinkPendingIntent(appCtx, 4899, NotificationDestination.ESCUDO)
      val notif =
        NotificationCompat.Builder(appCtx, CHANNEL_PROACTIVE_SUGGESTIONS)
          .setSmallIcon(R.drawable.ic_stat_nexttools)
          .setContentTitle(title)
          .setContentText(body)
          .setStyle(NotificationCompat.BigTextStyle().bigText(body))
          .setColor(COLOR_BRAND_CYAN)
          .setContentIntent(openPending)
          .setAutoCancel(true)
          .setGroup(NotificationGroupCoordinator.GROUP_KEY_RESULTS)
          .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
          .build()
      NotificationManagerCompat.from(appCtx).notify(4899, notif)
      NotificationGroupCoordinator.syncGroupSummary(appCtx, NotificationGroupCategory.RESULTS)
    }
  }

  private fun ensureChannels(context: Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
    val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
    val critical =
      NotificationChannel(CHANNEL_HEALTH_ALERTS, "Alertas de seguridad y batería", NotificationManager.IMPORTANCE_HIGH)
        .apply { description = "Avisos de sobrecalentamiento, redes abiertas y aplicaciones con riesgo alto." }
    val suggestions =
      NotificationChannel(
          CHANNEL_PROACTIVE_SUGGESTIONS,
          "Resultados y reportes",
          NotificationManager.IMPORTANCE_DEFAULT,
        )
        .apply { description = "Sugerencias proactivas de análisis de red, mantenimiento y reportes finalizados." }
    manager.createNotificationChannels(listOf(critical, suggestions))
  }

  private fun buildDeepLinkPendingIntent(
    context: Context,
    requestCode: Int,
    destination: NotificationDestination,
  ): PendingIntent {
    val intent =
      Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        putExtra(NextToolsViewModel.EXTRA_SHORTCUT_ACTION, destination.routeExtra)
      }
    return PendingIntent.getActivity(
      context,
      requestCode,
      intent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
  }

  private fun buildReceiverPendingIntent(
    context: Context,
    requestCode: Int,
    action: String,
    notificationId: Int,
    extraKey: String,
    extraValue: String,
  ): PendingIntent {
    val intent =
      Intent(context, NotificationActionReceiver::class.java).apply {
        this.action = action
        putExtra(NotificationActionReceiver.EXTRA_NOTIFICATION_ID, notificationId)
        putExtra(extraKey, extraValue)
      }
    return PendingIntent.getBroadcast(
      context,
      requestCode,
      intent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
  }
}
