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
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.nexttools.app.MainActivity
import com.nexttools.app.R
import java.util.concurrent.ConcurrentHashMap

/**
 * Gestor central de Notificaciones Nativas de Android para NextTools:
 * - Registra canales oficiales en español (Alertas de Salud y Reportes de Diagnóstico).
 * - Aplica enfriamiento (cooldown) de 15 minutos en alertas automáticas para evitar spam.
 * - Verifica estrictamente POST_NOTIFICATIONS en Android 13+ (API 33+).
 */
class SystemNotificationHelper(private val context: Context) {

  private val lastAlertTimestampByKey = ConcurrentHashMap<String, Long>()

  init {
    ensureChannelsCreated()
  }

  fun hasNotificationPermission(): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED
    } else {
      NotificationManagerCompat.from(context).areNotificationsEnabled()
    }
  }

  private fun ensureChannelsCreated() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
    val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

    val healthChannel =
      NotificationChannel(
          CHANNEL_HEALTH_ALERTS,
          "Alertas de Temperatura y Salud",
          NotificationManager.IMPORTANCE_HIGH,
        )
        .apply {
          description = "Avisos preventivos locales de sobrecalentamiento de batería y seguridad."
        }

    val reportsChannel =
      NotificationChannel(
          CHANNEL_SCAN_REPORTS,
          "Reportes de Escaneo y Red",
          NotificationManager.IMPORTANCE_DEFAULT,
        )
        .apply {
          description = "Resultados al finalizar auditorías del Escudo APK y escaneos de Red Local."
        }

    manager.createNotificationChannels(listOf(healthChannel, reportsChannel))
  }

  /**
   * Emite una alerta preventiva nativa respetando enfriamiento mínimo para no saturar la barra de estado.
   */
  fun notifyPreventiveAlert(
    alertKey: String,
    title: String,
    body: String,
    cooldownMs: Long = DEFAULT_ALERT_COOLDOWN_MS,
  ): Boolean {
    if (!hasNotificationPermission()) return false
    val now = SystemClock.elapsedRealtime()
    val prev = lastAlertTimestampByKey[alertKey]
    if (prev != null && now - prev < cooldownMs) return false
    lastAlertTimestampByKey[alertKey] = now
    return postNotification(
      notificationId = (alertKey.hashCode() and 0x7FFFFFFF).coerceAtLeast(2000),
      channelId = CHANNEL_HEALTH_ALERTS,
      title = title,
      body = body,
      highPriority = true,
    )
  }

  /**
   * Emite una notificación nativa inmediata al finalizar un escaneo o al pulsar prueba manual.
   */
  fun notifyDiagnosticReport(notificationId: Int, title: String, body: String): Boolean {
    if (!hasNotificationPermission()) return false
    return postNotification(
      notificationId = notificationId,
      channelId = CHANNEL_SCAN_REPORTS,
      title = title,
      body = body,
      highPriority = false,
    )
  }

  @SuppressLint("MissingPermission")
  private fun postNotification(
    notificationId: Int,
    channelId: String,
    title: String,
    body: String,
    highPriority: Boolean,
  ): Boolean =
    runCatching {
        ensureChannelsCreated()
        val openIntent =
          Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
          }
        val pendingIntent =
          PendingIntent.getActivity(
            context,
            notificationId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
          )

        val notification =
          NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_tile_sos)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(
              if (highPriority) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT
            )
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        NotificationManagerCompat.from(context).notify(notificationId, notification)
        true
      }
      .getOrDefault(false)

  companion object {
    const val CHANNEL_HEALTH_ALERTS = "nexttools_health_alerts"
    const val CHANNEL_SCAN_REPORTS = "nexttools_scan_reports"
    const val ID_SECURITY_SCAN = 1101
    const val ID_LAN_SCAN = 1102
    const val ID_TEST_ALERT = 1103
    private const val DEFAULT_ALERT_COOLDOWN_MS = 15L * 60L * 1000L
  }
}
