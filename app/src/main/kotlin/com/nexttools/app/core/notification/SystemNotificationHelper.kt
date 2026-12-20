package com.nexttools.app.core.notification

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.nexttools.app.MainActivity
import com.nexttools.app.R
import com.nexttools.app.core.execution.TaskLane
import com.nexttools.app.ui.NextToolsViewModel
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Gestor central de Notificaciones Nativas de Android para NextTools conforme al estándar oficial
 * de Google (Material 3 / Android 14–16), 100 % en español:
 * - Ícono monocromo oficial 24dp ([R.drawable.ic_stat_nexttools]) + acento semántico por severidad.
 * - 3 canales calibrados: Alertas críticas (HIGH), Tareas en curso (LOW silencioso) y Resultados (DEFAULT).
 * - Privacidad en pantalla bloqueada (VISIBILITY_PRIVATE + versión pública neutra).
 * - Deep-linking exacto por sub-pestaña y acciones directas (Ver, Abrir, Compartir, Silenciar 1 h, Cancelar).
 */
class SystemNotificationHelper(private val context: Context) {

  private val lastAlertTimestampByKey = ConcurrentHashMap<String, Long>()
  private val snoozedUntilByKey = ConcurrentHashMap<String, Long>()
  private val appInForeground = AtomicBoolean(true)

  init {
    ensureChannelsCreated()
  }

  fun setAppInForeground(inForeground: Boolean) {
    appInForeground.set(inForeground)
  }

  fun hasNotificationPermission(): Boolean =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED
    } else {
      NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

  /** Silencia temporalmente una alerta preventiva concreta (ej. "Silenciar 1 h" desde la notificación). */
  fun snoozeAlert(alertKey: String, durationMs: Long = NotificationActionReceiver.SNOOZE_DURATION_MS) {
    snoozedUntilByKey[alertKey] = SystemClock.elapsedRealtime() + durationMs.coerceAtLeast(60_000L)
  }

  fun cancelNotification(notificationId: Int) {
    runCatching { NotificationManagerCompat.from(context).cancel(notificationId) }
  }

  private fun ensureChannelsCreated() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
    val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
    val critical =
      NotificationChannel(CHANNEL_HEALTH_ALERTS, "Alertas de seguridad y batería", NotificationManager.IMPORTANCE_HIGH)
        .apply { description = "Avisos de sobrecalentamiento, cargador lento y aplicaciones con riesgo alto." }
    val ongoing =
      NotificationChannel(CHANNEL_ONGOING_PROGRESS, "Tareas en curso", NotificationManager.IMPORTANCE_LOW).apply {
        description = "Progreso silencioso de escaneos prolongados de seguridad, red local y almacenamiento."
        setShowBadge(false)
      }
    val results =
      NotificationChannel(CHANNEL_SCAN_REPORTS, "Resultados y reportes", NotificationManager.IMPORTANCE_DEFAULT).apply {
        description = "Resumen de escaneos largos finalizados y acceso directo a reportes exportados."
      }
    manager.createNotificationChannels(listOf(critical, ongoing, results))
  }

  /** Emite alerta preventiva (térmica o cargador lento) con enfriamiento, Silenciar 1 h y deep-link a Salud. */
  @SuppressLint("MissingPermission")
  fun notifyPreventiveAlert(
    alertKey: String,
    title: String,
    body: String,
    isCritical: Boolean = true,
    cooldownMs: Long = NotificationPolicy.DEFAULT_ALERT_COOLDOWN_MS,
    destination: NotificationDestination = NotificationDestination.SALUD,
  ): Boolean {
    if (!hasNotificationPermission()) return false
    val now = SystemClock.elapsedRealtime()
    if (!shouldEmitPreventiveAlert(lastAlertTimestampByKey[alertKey], snoozedUntilByKey[alertKey], now, cooldownMs)) {
      return false
    }
    val notificationId = (alertKey.hashCode() and 0x0FFFFFFF).coerceAtLeast(2000)

    return runCatching {
        ensureChannelsCreated()
        val openPending = buildDeepLinkPendingIntent(notificationId, destination)
        val snoozePending =
          buildReceiverPendingIntent(
            notificationId + 10_000, NotificationActionReceiver.ACTION_SNOOZE_ALERT,
            notificationId, NotificationActionReceiver.EXTRA_ALERT_KEY, alertKey,
          )
        val notification =
          baseBuilder(
              CHANNEL_HEALTH_ALERTS, title, body, destination.subTextEs,
              if (isCritical) COLOR_CRITICAL_RED else COLOR_WARNING_AMBER,
              NotificationCompat.CATEGORY_STATUS, openPending, "Alerta preventiva disponible en NextTools",
            )
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setOnlyAlertOnce(true)
            .setSilent(appInForeground.get())
            .setAutoCancel(true)
            .addAction(0, destination.actionLabelEs, openPending)
            .addAction(0, "Silenciar 1 h", snoozePending)
            .build()
        NotificationManagerCompat.from(context).notify(notificationId, notification)
        lastAlertTimestampByKey[alertKey] = now
        true
      }
      .getOrDefault(false)
  }

  /** Publica o actualiza una notificación silenciosa de progreso con botón "Cancelar" en línea. */
  @SuppressLint("MissingPermission")
  fun notifyOngoingProgress(
    notificationId: Int,
    title: String,
    body: String,
    destination: NotificationDestination,
    cancelLane: TaskLane,
    progressCurrent: Int = 0,
    progressMax: Int = 0,
  ): Boolean {
    if (!hasNotificationPermission()) return false
    return runCatching {
        ensureChannelsCreated()
        val openPending = buildDeepLinkPendingIntent(notificationId, destination)
        val cancelPending =
          buildReceiverPendingIntent(
            notificationId + 20_000, NotificationActionReceiver.ACTION_CANCEL_LANE,
            notificationId, NotificationActionReceiver.EXTRA_TASK_LANE, cancelLane.name,
          )
        val notification =
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
            Android16ProgressNotificationBuilder.build(
              context, CHANNEL_ONGOING_PROGRESS, title, body, destination.subTextEs,
              COLOR_BRAND_CYAN, openPending, cancelPending, progressCurrent, progressMax,
            )
          } else {
            baseBuilder(
                CHANNEL_ONGOING_PROGRESS, title, body, destination.subTextEs,
                COLOR_BRAND_CYAN, NotificationCompat.CATEGORY_PROGRESS, openPending, "Análisis en curso en NextTools",
              )
              .setProgress(progressMax.coerceAtLeast(0), progressCurrent.coerceAtLeast(0), progressMax <= 0)
              .setOngoing(true)
              .setOnlyAlertOnce(true)
              .setSilent(true)
              .setPriority(NotificationCompat.PRIORITY_LOW)
              .addAction(0, "Cancelar", cancelPending)
              .build()
          }
        NotificationManagerCompat.from(context).notify(notificationId, notification)
        true
      }
      .getOrDefault(false)
  }

  /** Reemplaza o cierra el progreso de una tarea larga aplicando la política de primer/segundo plano de Google. */
  @SuppressLint("MissingPermission")
  fun notifyLongTaskResult(
    notificationId: Int,
    title: String,
    body: String,
    destination: NotificationDestination,
    hasHighRiskAlerts: Boolean = false,
    hasWarnings: Boolean = false,
    isError: Boolean = false,
    durationMs: Long = 0L,
    inboxLines: List<String> = emptyList(),
  ): Boolean {
    val decision = evaluateDeliveryPolicy(hasHighRiskAlerts || hasWarnings, isError, appInForeground.get(), durationMs)
    if (decision == NotificationDeliveryDecision.SKIP_FOREGROUND) {
      cancelNotification(notificationId)
      return false
    }
    if (!hasNotificationPermission()) return false

    return runCatching {
        ensureChannelsCreated()
        val openPending = buildDeepLinkPendingIntent(notificationId, destination)
        val channelId = if (hasHighRiskAlerts) CHANNEL_HEALTH_ALERTS else CHANNEL_SCAN_REPORTS
        val accent =
          when {
            hasHighRiskAlerts || isError -> COLOR_CRITICAL_RED
            hasWarnings -> COLOR_WARNING_AMBER
            else -> COLOR_BRAND_CYAN
          }
        val builder =
          baseBuilder(
              channelId,
              title,
              body,
              destination.subTextEs,
              accent,
              if (isError) NotificationCompat.CATEGORY_ERROR else NotificationCompat.CATEGORY_STATUS,
              openPending,
              "Nuevo resultado disponible en NextTools",
            )
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setSilent(decision == NotificationDeliveryDecision.EMIT_SILENT)
            .setPriority(if (hasHighRiskAlerts) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .setTimeoutAfter(if (hasHighRiskAlerts) 0L else RESULT_TIMEOUT_MS)
            .setGroup(GROUP_KEY_RESULTS)
            .addAction(0, destination.actionLabelEs, openPending)

        if (inboxLines.isNotEmpty()) {
          val inbox = NotificationCompat.InboxStyle().setBigContentTitle(title).setSummaryText(destination.subTextEs)
          inboxLines.take(5).forEach { inbox.addLine(it) }
          builder.setStyle(inbox)
        } else {
          builder.setStyle(NotificationCompat.BigTextStyle().bigText(body))
        }

        NotificationManagerCompat.from(context).notify(notificationId, builder.build())
        postGroupSummaryIfNeeded()
        true
      }
      .getOrDefault(false)
  }

  /** Notifica exportación PDF/CSV/JSON con botones nativos "Abrir" y "Compartir". */
  @SuppressLint("MissingPermission")
  fun notifyExportedReport(title: String, body: String, fileUri: Uri, mimeType: String): Boolean {
    if (!hasNotificationPermission()) return false
    return runCatching {
        ensureChannelsCreated()
        val openAppPending = buildDeepLinkPendingIntent(ID_REPORT_EXPORT, NotificationDestination.HISTORIAL)
        val viewIntent =
          Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(fileUri, mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
          }
        val shareIntent =
          Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, fileUri)
            putExtra(Intent.EXTRA_SUBJECT, title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
          }
        val notification =
          baseBuilder(
              CHANNEL_SCAN_REPORTS,
              title,
              body,
              NotificationDestination.HISTORIAL.subTextEs,
              COLOR_BRAND_CYAN,
              NotificationCompat.CATEGORY_STATUS,
              openAppPending,
              "Reporte exportado en NextTools",
            )
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setTimeoutAfter(RESULT_TIMEOUT_MS)
            .setGroup(GROUP_KEY_RESULTS)
            .addAction(0, "Abrir", buildChooserPendingIntent(ID_REPORT_EXPORT + 30_000, viewIntent, "Abrir reporte", fileUri))
            .addAction(0, "Compartir", buildChooserPendingIntent(ID_REPORT_EXPORT + 40_000, shareIntent, "Compartir", fileUri))
            .build()
        NotificationManagerCompat.from(context).notify(ID_REPORT_EXPORT, notification)
        postGroupSummaryIfNeeded()
        true
      }
      .getOrDefault(false)
  }

  /** Notificación limpia de verificación manual desde los ajustes de Salud del equipo. */
  @SuppressLint("MissingPermission")
  fun notifyTestVerification(batteryTempCelsius: Float, batteryPercent: Int): Boolean {
    if (!hasNotificationPermission()) return false
    return runCatching {
        ensureChannelsCreated()
        val openPending = buildDeepLinkPendingIntent(ID_TEST_ALERT, NotificationDestination.SALUD)
        val body =
          if (batteryTempCelsius > 0f) {
            val temp = String.format(Locale.getDefault(), "%.1f", batteryTempCelsius)
            "Batería al $batteryPercent% ($temp °C). Solo recibirás alertas útiles de salud, seguridad y reportes."
          } else {
            "Canal nativo configurado. Solo recibirás alertas útiles de salud, seguridad y reportes."
          }
        val notification =
          baseBuilder(
              CHANNEL_SCAN_REPORTS,
              "Notificaciones de NextTools activas",
              body,
              NotificationDestination.SALUD.subTextEs,
              COLOR_BRAND_CYAN,
              NotificationCompat.CATEGORY_STATUS,
              openPending,
              "Notificaciones activas en NextTools",
            )
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setTimeoutAfter(RESULT_TIMEOUT_MS)
            .addAction(0, NotificationDestination.SALUD.actionLabelEs, openPending)
            .build()
        NotificationManagerCompat.from(context).notify(ID_TEST_ALERT, notification)
        true
      }
      .getOrDefault(false)
  }

  private fun baseBuilder(
    channelId: String,
    title: String,
    body: String,
    subText: String,
    accentColor: Int,
    category: String,
    contentIntent: PendingIntent,
    publicFallbackText: String,
  ): NotificationCompat.Builder {
    val publicVersion: Notification =
      NotificationCompat.Builder(context, channelId)
        .setSmallIcon(R.drawable.ic_stat_nexttools)
        .setColor(accentColor)
        .setContentTitle("NextTools")
        .setContentText(publicFallbackText)
        .build()
    return NotificationCompat.Builder(context, channelId)
      .setSmallIcon(R.drawable.ic_stat_nexttools)
      .setColor(accentColor)
      .setSubText(subText)
      .setContentTitle(title)
      .setContentText(body)
      .setCategory(category)
      .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
      .setPublicVersion(publicVersion)
      .setContentIntent(contentIntent)
  }

  private fun buildDeepLinkPendingIntent(requestCode: Int, destination: NotificationDestination): PendingIntent {
    val intent =
      Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        putExtra(NextToolsViewModel.EXTRA_SHORTCUT_ACTION, destination.routeExtra)
      }
    return PendingIntent.getActivity(context, requestCode, intent, PENDING_FLAGS)
  }

  private fun buildChooserPendingIntent(
    requestCode: Int,
    target: Intent,
    chooserTitle: String,
    fileUri: Uri? = null,
  ): PendingIntent {
    val chooser =
      Intent.createChooser(target, chooserTitle).apply {
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (fileUri != null) clipData = ClipData.newRawUri("", fileUri)
      }
    return PendingIntent.getActivity(context, requestCode, chooser, PENDING_FLAGS)
  }

  private fun buildReceiverPendingIntent(
    requestCode: Int,
    action: String,
    notificationId: Int,
    extraKey: String,
    extraValue: String,
  ): PendingIntent {
    val intent =
      Intent(context, NotificationActionReceiver::class.java).apply {
        this.action = action
        putExtra(extraKey, extraValue)
        putExtra(NotificationActionReceiver.EXTRA_NOTIFICATION_ID, notificationId)
      }
    return PendingIntent.getBroadcast(context, requestCode, intent, PENDING_FLAGS)
  }

  @SuppressLint("MissingPermission")
  private fun postGroupSummaryIfNeeded() {
    val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
    val activeGrouped =
      manager.activeNotifications.count { it.notification.group == GROUP_KEY_RESULTS && it.id != ID_RESULTS_GROUP_SUMMARY }
    if (activeGrouped < 2) return
    val summary =
      NotificationCompat.Builder(context, CHANNEL_SCAN_REPORTS)
        .setSmallIcon(R.drawable.ic_stat_nexttools)
        .setColor(COLOR_BRAND_CYAN)
        .setContentTitle("Resultados de NextTools")
        .setContentText("$activeGrouped resúmenes recientes listos para revisar")
        .setGroup(GROUP_KEY_RESULTS)
        .setGroupSummary(true)
        .setAutoCancel(true)
        .setSilent(true)
        .setContentIntent(buildDeepLinkPendingIntent(ID_RESULTS_GROUP_SUMMARY, NotificationDestination.HISTORIAL))
        .build()
    NotificationManagerCompat.from(context).notify(ID_RESULTS_GROUP_SUMMARY, summary)
  }

  companion object {
    const val CHANNEL_HEALTH_ALERTS = "nexttools_health_alerts"
    const val CHANNEL_ONGOING_PROGRESS = "nexttools_ongoing_progress"
    const val CHANNEL_SCAN_REPORTS = "nexttools_scan_reports"

    private const val GROUP_KEY_RESULTS = "com.nexttools.app.GROUP_RESULTS"
    private const val ID_RESULTS_GROUP_SUMMARY = 1199
    private const val PENDING_FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

    const val ID_SECURITY_SCAN = 1101
    const val ID_LAN_SCAN = 1102
    const val ID_TEST_ALERT = 1103
    const val ID_STORAGE_SCAN = 1104
    const val ID_REPORT_EXPORT = 1108

    private const val RESULT_TIMEOUT_MS = 6L * 60L * 60L * 1000L
    private const val COLOR_BRAND_CYAN = 0xFF0EA5E9.toInt()
    private const val COLOR_WARNING_AMBER = 0xFFF59E0B.toInt()
    private const val COLOR_CRITICAL_RED = 0xFFEF4444.toInt()

    fun evaluateDeliveryPolicy(
      hasAlerts: Boolean,
      isError: Boolean,
      appInForeground: Boolean,
      durationMs: Long,
      forceNotify: Boolean = false,
    ): NotificationDeliveryDecision =
      NotificationPolicy.evaluateDeliveryPolicy(hasAlerts, isError, appInForeground, durationMs, forceNotify)

    fun shouldEmitPreventiveAlert(
      lastAlertElapsedMs: Long?,
      snoozedUntilElapsedMs: Long?,
      nowElapsedMs: Long,
      cooldownMs: Long = NotificationPolicy.DEFAULT_ALERT_COOLDOWN_MS,
    ): Boolean =
      NotificationPolicy.shouldEmitPreventiveAlert(lastAlertElapsedMs, snoozedUntilElapsedMs, nowElapsedMs, cooldownMs)

    fun translateThrowableToSpanish(error: Throwable?): String =
      NotificationPolicy.translateThrowableToSpanish(error)
  }
}
