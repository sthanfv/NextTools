package com.nexttools.app.core.notification

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.nexttools.app.R

/**
 * Coordinador central de agrupación inteligente de notificaciones (estándar Android 14–16):
 * - Agrupa alertas preventivas/proactivas bajo [GROUP_KEY_ALERTS] y resultados/reportes bajo [GROUP_KEY_RESULTS].
 * - Usa `InboxStyle` con hasta 5 líneas recientes y `GROUP_ALERT_CHILDREN` para evitar doble sonido/vibración.
 * - Limpia automáticamente resúmenes huérfanos cuando quedan menos de 2 notificaciones hijas activas.
 */
object NotificationGroupCoordinator {

  const val GROUP_KEY_ALERTS = "com.nexttools.app.GROUP_ALERTS"
  const val GROUP_KEY_RESULTS = "com.nexttools.app.GROUP_RESULTS"
  const val ID_ALERTS_GROUP_SUMMARY = 1198
  const val ID_RESULTS_GROUP_SUMMARY = 1199

  private const val MAX_INBOX_LINES = 5
  private const val COLOR_BRAND_CYAN = 0xFF0EA5E9.toInt()
  private const val COLOR_WARNING_AMBER = 0xFFF59E0B.toInt()

  /** Devuelve la clave de grupo oficial correspondiente a cada categoría. */
  fun resolveGroupKey(category: NotificationGroupCategory): String =
    when (category) {
      NotificationGroupCategory.ALERTS -> GROUP_KEY_ALERTS
      NotificationGroupCategory.RESULTS -> GROUP_KEY_RESULTS
    }

  /** Devuelve el identificador fijo del resumen de grupo correspondiente a cada categoría. */
  fun resolveSummaryId(category: NotificationGroupCategory): Int =
    when (category) {
      NotificationGroupCategory.ALERTS -> ID_ALERTS_GROUP_SUMMARY
      NotificationGroupCategory.RESULTS -> ID_RESULTS_GROUP_SUMMARY
    }

  /**
   * Evalúa de forma pura si debe publicarse un resumen agrupado `InboxStyle` (≥ 2 activas)
   * o cancelarse un resumen huérfano (< 2 activas).
   */
  fun evaluateSummaryPlan(
    category: NotificationGroupCategory,
    activeChildTitles: List<String>,
  ): NotificationSummaryPlan {
    val cleanedTitles = activeChildTitles.map { it.trim() }.filter { it.isNotBlank() }
    val groupKey = resolveGroupKey(category)
    val summaryId = resolveSummaryId(category)
    val isAlerts = category == NotificationGroupCategory.ALERTS
    val channelId =
      if (isAlerts) SystemNotificationHelper.CHANNEL_HEALTH_ALERTS
      else SystemNotificationHelper.CHANNEL_SCAN_REPORTS
    val destination = if (isAlerts) NotificationDestination.SALUD else NotificationDestination.HISTORIAL
    val title = if (isAlerts) "Alertas de NextTools" else "Resultados de NextTools"

    if (cleanedTitles.size < 2) {
      return NotificationSummaryPlan(
        shouldPost = false,
        shouldCancelSummary = true,
        groupKey = groupKey,
        summaryId = summaryId,
        channelId = channelId,
        title = title,
        contentText = "",
        inboxLines = emptyList(),
        destination = destination,
      )
    }

    val contentText =
      if (isAlerts) "${cleanedTitles.size} avisos recientes agrupados"
      else "${cleanedTitles.size} resúmenes recientes listos para revisar"

    return NotificationSummaryPlan(
      shouldPost = true,
      shouldCancelSummary = false,
      groupKey = groupKey,
      summaryId = summaryId,
      channelId = channelId,
      title = title,
      contentText = contentText,
      inboxLines = cleanedTitles.take(MAX_INBOX_LINES),
      destination = destination,
    )
  }

  /** Sincroniza el resumen de un grupo consultando las notificaciones activas reales en el sistema. */
  @SuppressLint("MissingPermission")
  fun syncGroupSummary(context: Context, category: NotificationGroupCategory) {
    runCatching {
      val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
      val groupKey = resolveGroupKey(category)
      val summaryId = resolveSummaryId(category)
      val activeChildren =
        manager.activeNotifications
          .filter { it.notification.group == groupKey && it.id != summaryId }
          .sortedByDescending { it.postTime }
      val childTitles =
        activeChildren.mapNotNull { item ->
          item.notification.extras
            ?.getCharSequence(Notification.EXTRA_TITLE)
            ?.toString()
            ?.takeIf { it.isNotBlank() }
            ?: "Aviso de NextTools"
        }
      val plan = evaluateSummaryPlan(category, childTitles)
      val compatManager = NotificationManagerCompat.from(context)
      if (plan.shouldCancelSummary) {
        compatManager.cancel(plan.summaryId)
        return
      }
      if (!plan.shouldPost) return

      ensureSummaryChannel(manager, category)
      val accent =
        if (category == NotificationGroupCategory.ALERTS) COLOR_WARNING_AMBER else COLOR_BRAND_CYAN
      val publicVersion =
        NotificationCompat.Builder(context, plan.channelId)
          .setSmallIcon(R.drawable.ic_stat_nexttools)
          .setColor(accent)
          .setContentTitle("NextTools")
          .setContentText("Resumen de notificaciones disponible")
          .build()
      val inbox =
        NotificationCompat.InboxStyle()
          .setBigContentTitle(plan.title)
          .setSummaryText(plan.contentText)
      plan.inboxLines.forEach { inbox.addLine(it) }

      val summary =
        NotificationCompat.Builder(context, plan.channelId)
          .setSmallIcon(R.drawable.ic_stat_nexttools)
          .setColor(accent)
          .setContentTitle(plan.title)
          .setContentText(plan.contentText)
          .setStyle(inbox)
          .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
          .setPublicVersion(publicVersion)
          .setGroup(plan.groupKey)
          .setGroupSummary(true)
          .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
          .setAutoCancel(true)
          .setSilent(true)
          .setContentIntent(
            NotificationPendingIntentFactory.buildDeepLinkPendingIntent(
              context = context,
              requestCode = plan.summaryId,
              destination = plan.destination,
            ),
          )
          .build()
      compatManager.notify(plan.summaryId, summary)
    }
  }

  /** Revisa ambos grupos para retirar de inmediato cualquier resumen huérfano tras cancelar una alerta. */
  fun syncAllGroupSummaries(context: Context) {
    syncGroupSummary(context, NotificationGroupCategory.ALERTS)
    syncGroupSummary(context, NotificationGroupCategory.RESULTS)
  }

  private fun ensureSummaryChannel(manager: NotificationManager, category: NotificationGroupCategory) {
    val channel =
      if (category == NotificationGroupCategory.ALERTS) {
        NotificationChannel(
          SystemNotificationHelper.CHANNEL_HEALTH_ALERTS,
          "Alertas de seguridad y batería",
          NotificationManager.IMPORTANCE_HIGH,
        )
      } else {
        NotificationChannel(
          SystemNotificationHelper.CHANNEL_SCAN_REPORTS,
          "Resultados y reportes",
          NotificationManager.IMPORTANCE_DEFAULT,
        )
      }
    manager.createNotificationChannel(channel)
  }
}

/**
 * Categoría de agrupación inteligente para mantener la bandeja de notificaciones ordenada
 * sin saturar al usuario (alertas preventivas/proactivas separadas de resultados y reportes).
 */
enum class NotificationGroupCategory {
  ALERTS,
  RESULTS,
}

/**
 * Plan determinista para publicar o limpiar un resumen de grupo de notificaciones (100 % JVM testeable).
 */
data class NotificationSummaryPlan(
  val shouldPost: Boolean,
  val shouldCancelSummary: Boolean,
  val groupKey: String,
  val summaryId: Int,
  val channelId: String,
  val title: String,
  val contentText: String,
  val inboxLines: List<String>,
  val destination: NotificationDestination,
)
