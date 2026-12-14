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
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap
import javax.net.ssl.SSLException
import javax.net.ssl.SSLHandshakeException
import kotlinx.coroutines.TimeoutCancellationException

/**
 * Estado normalizado en español para toda notificación nativa de resultado de tarea en NextTools.
 */
enum class TaskNotificationStatus(val labelEs: String) {
  COMPLETADA("Completado"),
  CON_ALERTAS("Atención requerida"),
  CANCELADA("Cancelado"),
  ERROR("Error"),
}

/**
 * Gestor central de Notificaciones Nativas de Android para NextTools (100 % en español):
 * - Registra canales oficiales en español (Alertas de Salud y Reportes de Tareas/Diagnóstico).
 * - Aplica enfriamiento (cooldown) de 15 minutos en alertas automáticas para evitar spam.
 * - Verifica estrictamente POST_NOTIFICATIONS en Android 13+ (API 33+).
 * - Traduce excepciones técnicas JVM/Android al español para no filtrar textos en inglés al usuario.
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
          "Alertas de Temperatura, Carga y Salud",
          NotificationManager.IMPORTANCE_HIGH,
        )
        .apply {
          description = "Avisos preventivos locales de sobrecalentamiento de batería, cargador lento y seguridad."
        }

    val reportsChannel =
      NotificationChannel(
          CHANNEL_SCAN_REPORTS,
          "Estado de Tareas y Diagnósticos",
          NotificationManager.IMPORTANCE_DEFAULT,
        )
        .apply {
          description =
            "Informa en español el estado final de auditorías, limpiezas, pruebas de red, escaneos LAN y reportes."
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
   * Emite una notificación nativa inmediata al finalizar una tarea informando acción y estado en español.
   */
  fun notifyTaskStatus(
    notificationId: Int,
    taskTitle: String,
    status: TaskNotificationStatus,
    detail: String,
  ): Boolean {
    if (!hasNotificationPermission()) return false
    val safeDetail = detail.trim().ifBlank { "Tarea procesada correctamente en NextTools." }
    return postNotification(
      notificationId = notificationId,
      channelId = CHANNEL_SCAN_REPORTS,
      title = formatTaskNotificationTitle(taskTitle, status),
      body = safeDetail,
      highPriority = status == TaskNotificationStatus.CON_ALERTAS || status == TaskNotificationStatus.ERROR,
    )
  }

  /**
   * Emite una notificación nativa inmediata al finalizar un escaneo o al pulsar prueba manual.
   */
  fun notifyDiagnosticReport(notificationId: Int, title: String, body: String): Boolean {
    if (!hasNotificationPermission()) return false
    val safeBody = body.trim().ifBlank { "Operación finalizada en NextTools." }
    return postNotification(
      notificationId = notificationId,
      channelId = CHANNEL_SCAN_REPORTS,
      title = title,
      body = safeBody,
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
    const val ID_STORAGE_SCAN = 1104
    const val ID_STORAGE_CLEAN = 1105
    const val ID_NETWORK_PROBE = 1106
    const val ID_OPTIMIZATION = 1107
    const val ID_REPORT_EXPORT = 1108

    private const val DEFAULT_ALERT_COOLDOWN_MS = 15L * 60L * 1000L

    /**
     * Formatea de forma consistente y 100 % en español el encabezado de una notificación de tarea.
     */
    fun formatTaskNotificationTitle(taskTitle: String, status: TaskNotificationStatus): String =
      "${taskTitle.trim()} • ${status.labelEs}"

    /**
     * Traduce cualquier excepción técnica de Java/Kotlin/Android a un mensaje claro en español,
     * impidiendo que textos en inglés ("Timed out waiting for...", "UnknownHostException") lleguen al usuario.
     */
    fun translateThrowableToSpanish(error: Throwable?): String =
      when (error) {
        null -> "tiempo de espera agotado"
        is TimeoutCancellationException,
        is SocketTimeoutException -> "tiempo de espera agotado"
        is UnknownHostException -> "no se pudo resolver el servidor o dominio"
        is ConnectException -> "conexión rechazada por el destino"
        is SSLHandshakeException -> "error al verificar el certificado seguro TLS"
        is SSLException -> "fallo en la negociación cifrada HTTPS"
        is SecurityException -> "permiso denegado por Android"
        is IOException -> "error de conexión o lectura de almacenamiento"
        else -> {
          val msg = error.message.orEmpty()
          when {
            msg.contains("Timed out", ignoreCase = true) -> "tiempo de espera agotado"
            msg.contains("Unable to resolve host", ignoreCase = true) -> "sin resolución DNS del servidor"
            msg.contains("Connection refused", ignoreCase = true) -> "conexión rechazada por el destino"
            msg.contains("Network is unreachable", ignoreCase = true) -> "red no disponible en este momento"
            msg.contains("Permission denied", ignoreCase = true) -> "permiso denegado por el sistema"
            else -> "interrupción inesperada durante la operación"
          }
        }
      }
  }
}
