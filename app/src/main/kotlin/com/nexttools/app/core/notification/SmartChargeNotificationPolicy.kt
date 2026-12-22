package com.nexttools.app.core.notification

import android.annotation.SuppressLint
import android.app.Notification
import android.content.Context
import android.os.Build
import android.os.Bundle
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.nexttools.app.R
import com.nexttools.app.domain.model.HardwareSnapshot
import com.nexttools.app.domain.model.LocalAlertConfig
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Acción recomendada por la política de carga inteligente (80 / 85 / 90 %) para cuidar la batería.
 */
enum class SmartChargeAction {
  NONE,
  CLEAR_PILL,
  SHOW_ONGOING_PILL,
  ALERT_UNPLUG_NOW,
}

/**
 * Decisión determinista (100 % JVM-testeable) sobre el estado de la píldora y aviso de desconexión.
 */
data class SmartChargeDecision(
  val action: SmartChargeAction,
  val progressPercent: Int = 0,
  val targetPercent: Int = 80,
  val shortPillText: String = "",
  val title: String = "",
  val body: String = "",
)

/**
 * Política y publicador de la Alerta Inteligente de Carga (80 % / 85 % / 90 %).
 *
 * - Funciona en el 100 % de los dispositivos Android (Edición Estándar y Power Root) sin requerir Root.
 * - Mientras carga por debajo del objetivo, muestra progreso silencioso (y en Android 16–17 solicita
 *   píldora en vivo `ProgressStyle` + `EXTRA_REQUEST_PROMOTED_ONGOING` cuando el sistema lo autoriza).
 * - Al alcanzar el objetivo, cancela la píldora y emite un aviso claro para desconectar el cargador.
 */
object SmartChargeNotificationPolicy {

  const val ALERT_KEY_SMART_CHARGE = "smart_charge_target"
  private const val MIN_TARGET = 75
  private const val MAX_TARGET = 95
  private const val COLOR_CHARGE_EMERALD = 0xFF10B981.toInt()
  private const val EXTRA_REQUEST_PROMOTED_ONGOING = "android.requestPromotedOngoing"

  private val alertedInCurrentCycle = AtomicBoolean(false)
  private val lastNotifiedPillPercent = AtomicInteger(-1)

  /**
   * Evalúa el estado de batería y decide si mostrar píldora en curso, avisar desconexión o limpiar.
   */
  fun evaluate(
    batteryPercent: Int,
    isCharging: Boolean,
    enabled: Boolean,
    targetPercent: Int,
    alreadyAlertedThisCycle: Boolean,
  ): SmartChargeDecision {
    val safeTarget = targetPercent.coerceIn(MIN_TARGET, MAX_TARGET)
    if (!enabled || !isCharging || batteryPercent !in 1..100) {
      return SmartChargeDecision(action = SmartChargeAction.CLEAR_PILL, targetPercent = safeTarget)
    }
    if (batteryPercent >= safeTarget) {
      return if (alreadyAlertedThisCycle) {
        SmartChargeDecision(action = SmartChargeAction.NONE, progressPercent = 100, targetPercent = safeTarget)
      } else {
        SmartChargeDecision(
          action = SmartChargeAction.ALERT_UNPLUG_NOW,
          progressPercent = 100,
          targetPercent = safeTarget,
          shortPillText = "$batteryPercent%",
          title = "Carga al $batteryPercent% — desconecta el cargador",
          body = "Alcanzaste tu objetivo del $safeTarget%. Desconectar ahora reduce el desgaste químico de la batería.",
        )
      }
    }
    val progressPct = ((batteryPercent * 100) / safeTarget).coerceIn(1, 99)
    return SmartChargeDecision(
      action = SmartChargeAction.SHOW_ONGOING_PILL,
      progressPercent = progressPct,
      targetPercent = safeTarget,
      shortPillText = "$batteryPercent/$safeTarget",
      title = "Cuidando carga hacia $safeTarget%",
      body = "Batería al $batteryPercent%. Te avisaremos para desconectar al llegar al $safeTarget%.",
    )
  }

  /**
   * Sincroniza la notificación/píldora de carga inteligente con el estado actual del hardware.
   */
  fun syncSmartChargeNotification(
    hw: HardwareSnapshot,
    cfg: LocalAlertConfig,
    notificationHelper: SystemNotificationHelper,
  ) {
    val safeTarget = cfg.smartChargeTargetPercent.coerceIn(MIN_TARGET, MAX_TARGET)
    if (!hw.batteryCharging || hw.batteryPercent < safeTarget - 3) {
      alertedInCurrentCycle.set(false)
    }

    val decision =
      evaluate(
        batteryPercent = hw.batteryPercent,
        isCharging = hw.batteryCharging,
        enabled = cfg.alertsEnabled && cfg.smartChargeAlertEnabled,
        targetPercent = safeTarget,
        alreadyAlertedThisCycle = alertedInCurrentCycle.get(),
      )

    when (decision.action) {
      SmartChargeAction.CLEAR_PILL -> {
        if (lastNotifiedPillPercent.getAndSet(-1) != -1) {
          notificationHelper.cancelNotification(SystemNotificationHelper.ID_SMART_CHARGE_PILL)
        }
      }
      SmartChargeAction.SHOW_ONGOING_PILL -> {
        if (!notificationHelper.hasNotificationPermission()) return
        val key = hw.batteryPercent * 100 + decision.targetPercent
        if (lastNotifiedPillPercent.get() == key) return
        if (publishChargePill(notificationHelper.appContext, decision)) {
          lastNotifiedPillPercent.set(key)
        }
      }
      SmartChargeAction.ALERT_UNPLUG_NOW -> {
        if (lastNotifiedPillPercent.getAndSet(-1) != -1) {
          notificationHelper.cancelNotification(SystemNotificationHelper.ID_SMART_CHARGE_PILL)
        }
        if (alertedInCurrentCycle.compareAndSet(false, true)) {
          notificationHelper.notifyPreventiveAlert(
            alertKey = ALERT_KEY_SMART_CHARGE,
            title = decision.title,
            body = decision.body,
            isCritical = false,
            cooldownMs = 15L * 60L * 1000L,
            destination = NotificationDestination.SALUD,
          )
        }
      }
      SmartChargeAction.NONE -> Unit
    }
  }

  @SuppressLint("MissingPermission")
  private fun publishChargePill(context: Context, decision: SmartChargeDecision): Boolean =
    runCatching {
      val openPending =
        NotificationPendingIntentFactory.buildDeepLinkPendingIntent(
          context = context,
          requestCode = SystemNotificationHelper.ID_SMART_CHARGE_PILL,
          destination = NotificationDestination.SALUD,
        )
      val notification =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
          buildAndroid16ChargeLivePill(context, decision, openPending)
        } else {
          NotificationCompat.Builder(context, SystemNotificationHelper.CHANNEL_ONGOING_PROGRESS)
            .setSmallIcon(R.drawable.ic_stat_nexttools)
            .setColor(COLOR_CHARGE_EMERALD)
            .setSubText("Cuidado de carga")
            .setContentTitle(decision.title)
            .setContentText(decision.body)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setContentIntent(openPending)
            .setProgress(100, decision.progressPercent, false)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .build()
        }
      NotificationManagerCompat.from(context).notify(SystemNotificationHelper.ID_SMART_CHARGE_PILL, notification)
      true
    }.getOrDefault(false)

  @RequiresApi(Build.VERSION_CODES.BAKLAVA)
  private fun buildAndroid16ChargeLivePill(
    context: Context,
    decision: SmartChargeDecision,
    openPending: android.app.PendingIntent,
  ): Notification {
    val style =
      Notification.ProgressStyle()
        .addProgressSegment(Notification.ProgressStyle.Segment(100).setColor(COLOR_CHARGE_EMERALD))
        .setProgress(decision.progressPercent)

    val builder =
      Notification.Builder(context, SystemNotificationHelper.CHANNEL_ONGOING_PROGRESS)
        .setSmallIcon(R.drawable.ic_stat_nexttools)
        .setColor(COLOR_CHARGE_EMERALD)
        .setSubText("Cuidado de carga")
        .setContentTitle(decision.title)
        .setContentText(decision.body)
        .setCategory(Notification.CATEGORY_PROGRESS)
        .setVisibility(Notification.VISIBILITY_PRIVATE)
        .setContentIntent(openPending)
        .setStyle(style)
        .setOngoing(true)
        .setOnlyAlertOnce(true)

    if (Android16ProgressNotificationBuilder.canPostPromotedLiveUpdates(context)) {
      builder.addExtras(Bundle().apply { putBoolean(EXTRA_REQUEST_PROMOTED_ONGOING, true) })
      builder.setShortCriticalText(decision.shortPillText.take(7))
    }
    return builder.build()
  }
}
