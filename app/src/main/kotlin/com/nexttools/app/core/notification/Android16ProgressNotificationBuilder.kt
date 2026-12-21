package com.nexttools.app.core.notification

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.os.Build
import android.os.Bundle
import androidx.annotation.RequiresApi
import com.nexttools.app.R

/**
 * Modelo puro de segmentos de progreso y píldora en vivo (Live Update) para notificaciones
 * centradas en progreso de Android 16 (API 36).
 */
internal data class ProgressNotificationPlan(
  val segmentLengths: List<Int>,
  val segmentColors: List<Int>,
  val normalizedProgress: Int,
  val indeterminate: Boolean,
  val shortCriticalText: String = "",
  val requestPromotedLiveUpdate: Boolean = false,
)

/**
 * Constructor nativo de notificaciones centradas en progreso (`Notification.ProgressStyle`) y
 * píldoras en vivo promocionadas (Live Updates / `EXTRA_REQUEST_PROMOTED_ONGOING`) para Android 16 (API 36).
 *
 * Divide el avance de escaneos prolongados en 3 etapas semánticas con barras segmentadas de alto contraste,
 * promueve únicamente tareas activas del usuario cuando el sistema autoriza `canPostPromotedNotifications()`,
 * y preserva privacidad en pantalla bloqueada (`VISIBILITY_PRIVATE`), deep-link y botón inline "Cancelar".
 */
internal object Android16ProgressNotificationBuilder {

  private const val STAGE_PREP_UNITS = 35
  private const val STAGE_SCAN_UNITS = 40
  private const val STAGE_FINISH_UNITS = 25
  private const val TOTAL_UNITS = STAGE_PREP_UNITS + STAGE_SCAN_UNITS + STAGE_FINISH_UNITS

  private const val COLOR_STAGE_PREP = 0xFF0EA5E9.toInt()
  private const val COLOR_STAGE_SCAN = 0xFF6366F1.toInt()
  private const val COLOR_STAGE_FINISH = 0xFF10B981.toInt()
  private const val EXTRA_REQUEST_PROMOTED_ONGOING = "android.requestPromotedOngoing"

  /**
   * Genera el texto ultracorto (≤ 7 caracteres) para la píldora en vivo en la barra de estado de Android 16.
   */
  fun buildShortCriticalText(
    progressCurrent: Int,
    progressMax: Int,
    subText: String = "",
  ): String {
    if (progressMax > 0) {
      val pct =
        ((progressCurrent.coerceIn(0, progressMax).toLong() * TOTAL_UNITS.toLong()) / progressMax.toLong())
          .toInt()
          .coerceIn(0, TOTAL_UNITS)
      return "$pct%"
    }
    return when {
      subText.contains("Seguridad", ignoreCase = true) -> "Escudo"
      subText.contains("Wi-Fi", ignoreCase = true) || subText.contains("Equipos", ignoreCase = true) -> "Red LAN"
      subText.contains("Espacio", ignoreCase = true) -> "Espacio"
      else -> "Escaneo"
    }
  }

  /**
   * Calcula de forma determinista el plan de segmentos, progreso `[0..100]` y etiqueta de píldora en vivo
   * (100 % verificable en pruebas unitarias JVM sin depender del SDK Android).
   */
  fun buildPlan(
    progressCurrent: Int,
    progressMax: Int,
    subText: String = "",
    canPostPromotedLiveUpdates: Boolean = false,
  ): ProgressNotificationPlan {
    val indeterminate = progressMax <= 0
    val normalized =
      if (indeterminate) {
        0
      } else {
        ((progressCurrent.coerceIn(0, progressMax).toLong() * TOTAL_UNITS.toLong()) / progressMax.toLong())
          .toInt()
          .coerceIn(0, TOTAL_UNITS)
      }
    return ProgressNotificationPlan(
      segmentLengths = listOf(STAGE_PREP_UNITS, STAGE_SCAN_UNITS, STAGE_FINISH_UNITS),
      segmentColors = listOf(COLOR_STAGE_PREP, COLOR_STAGE_SCAN, COLOR_STAGE_FINISH),
      normalizedProgress = normalized,
      indeterminate = indeterminate,
      shortCriticalText = buildShortCriticalText(progressCurrent, progressMax, subText),
      requestPromotedLiveUpdate = canPostPromotedLiveUpdates,
    )
  }

  /**
   * Consulta en tiempo real si Android 16 permite promocionar notificaciones en curso como píldora en vivo.
   */
  @RequiresApi(Build.VERSION_CODES.BAKLAVA)
  fun canPostPromotedLiveUpdates(context: Context): Boolean =
    runCatching {
      val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
      manager?.canPostPromotedNotifications() == true
    }.getOrDefault(false)

  /**
   * Construye una [Notification] nativa con `Notification.ProgressStyle` en Android 16 (API 36+) y solicita
   * promoción a píldora en vivo (Live Update) solo cuando el usuario y el sistema lo permiten.
   */
  @RequiresApi(Build.VERSION_CODES.BAKLAVA)
  fun build(
    context: Context,
    channelId: String,
    title: String,
    body: String,
    subText: String,
    accentColor: Int,
    openPending: PendingIntent,
    cancelPending: PendingIntent,
    progressCurrent: Int,
    progressMax: Int,
  ): Notification {
    val canPromote = canPostPromotedLiveUpdates(context)
    val plan = buildPlan(progressCurrent, progressMax, subText, canPromote)
    val progressStyle =
      Notification.ProgressStyle().apply {
        plan.segmentLengths.forEachIndexed { idx, length ->
          addProgressSegment(
            Notification.ProgressStyle.Segment(length).setColor(plan.segmentColors[idx]),
          )
        }
        if (plan.indeterminate) {
          setProgressIndeterminate(true)
        } else {
          setProgress(plan.normalizedProgress)
        }
      }

    val publicVersion =
      Notification.Builder(context, channelId)
        .setSmallIcon(R.drawable.ic_stat_nexttools)
        .setColor(accentColor)
        .setContentTitle("NextTools")
        .setContentText("Análisis en curso en NextTools")
        .build()

    val cancelAction = Notification.Action.Builder(null, "Cancelar", cancelPending).build()

    val builder =
      Notification.Builder(context, channelId)
        .setSmallIcon(R.drawable.ic_stat_nexttools)
        .setColor(accentColor)
        .setColorized(false)
        .setSubText(subText)
        .setContentTitle(title)
        .setContentText(body)
        .setCategory(Notification.CATEGORY_PROGRESS)
        .setVisibility(Notification.VISIBILITY_PRIVATE)
        .setPublicVersion(publicVersion)
        .setContentIntent(openPending)
        .setStyle(progressStyle)
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .addAction(cancelAction)

    if (plan.requestPromotedLiveUpdate) {
      val promotedExtras =
        Bundle().apply {
          putBoolean(EXTRA_REQUEST_PROMOTED_ONGOING, true)
        }
      builder.addExtras(promotedExtras)
      if (plan.shortCriticalText.isNotBlank()) {
        builder.setShortCriticalText(plan.shortCriticalText)
      }
    }

    return builder.build()
  }
}
