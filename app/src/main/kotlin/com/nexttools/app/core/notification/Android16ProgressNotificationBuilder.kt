package com.nexttools.app.core.notification

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.os.Build
import androidx.annotation.RequiresApi
import com.nexttools.app.R

/**
 * Modelo puro de segmentos de progreso para notificaciones centradas en progreso de Android 16 (API 36).
 */
internal data class ProgressNotificationPlan(
  val segmentLengths: List<Int>,
  val segmentColors: List<Int>,
  val normalizedProgress: Int,
  val indeterminate: Boolean,
)

/**
 * Constructor nativo de notificaciones centradas en progreso (`Notification.ProgressStyle`) para Android 16 (API 36).
 *
 * Divide el avance de escaneos prolongados en 3 etapas semánticas con barras segmentadas de alto contraste,
 * preservando privacidad en pantalla bloqueada (`VISIBILITY_PRIVATE`), deep-link y botón inline "Cancelar".
 */
internal object Android16ProgressNotificationBuilder {

  private const val STAGE_PREP_UNITS = 35
  private const val STAGE_SCAN_UNITS = 40
  private const val STAGE_FINISH_UNITS = 25
  private const val TOTAL_UNITS = STAGE_PREP_UNITS + STAGE_SCAN_UNITS + STAGE_FINISH_UNITS

  private const val COLOR_STAGE_PREP = 0xFF0EA5E9.toInt()
  private const val COLOR_STAGE_SCAN = 0xFF6366F1.toInt()
  private const val COLOR_STAGE_FINISH = 0xFF10B981.toInt()

  /**
   * Calcula de forma determinista el plan de segmentos y el progreso escalado `[0..100]` (100 % JVM testeable).
   */
  fun buildPlan(progressCurrent: Int, progressMax: Int): ProgressNotificationPlan {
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
    )
  }

  /**
   * Construye una [Notification] nativa con `Notification.ProgressStyle` en Android 16 (API 36+).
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
    val plan = buildPlan(progressCurrent, progressMax)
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

    return Notification.Builder(context, channelId)
      .setSmallIcon(R.drawable.ic_stat_nexttools)
      .setColor(accentColor)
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
      .build()
  }
}
