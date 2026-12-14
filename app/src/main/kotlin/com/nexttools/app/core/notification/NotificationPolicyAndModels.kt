package com.nexttools.app.core.notification

import com.nexttools.app.ui.NextToolsViewModel
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException
import javax.net.ssl.SSLHandshakeException
import kotlinx.coroutines.TimeoutCancellationException

/**
 * Destino de navegación profunda (deep-link) al pulsar una notificación nativa de NextTools.
 */
enum class NotificationDestination(
  val routeExtra: String,
  val subTextEs: String,
  val actionLabelEs: String,
) {
  SALUD(NextToolsViewModel.ROUTE_NOTIF_HEALTH, "Salud del equipo", "Ver salud"),
  ESCUDO(NextToolsViewModel.ROUTE_NOTIF_SECURITY_SHIELD, "Escudo APK", "Revisar en Escudo"),
  LIMPIEZA(NextToolsViewModel.ROUTE_NOTIF_MAINTENANCE, "Almacenamiento", "Ver limpieza"),
  RED_LOCAL(NextToolsViewModel.ROUTE_NOTIF_NETWORK_LAN, "Red Local", "Ver dispositivos"),
  HISTORIAL(NextToolsViewModel.ROUTE_NOTIF_RECORDS, "Reportes", "Ver historial"),
}

/**
 * Decisión de entrega conforme al estándar de Google Android:
 * evita interrumpir o duplicar avisos cuando el usuario ya está viendo la pantalla activa.
 */
enum class NotificationDeliveryDecision {
  EMIT_NORMAL,
  EMIT_SILENT,
  SKIP_FOREGROUND,
}

/**
 * Políticas puras de entrega, enfriamiento/silenciamiento y traducción al español para notificaciones
 * de NextTools (100 % verificables en pruebas unitarias JVM sin dependencias del SDK Android).
 */
object NotificationPolicy {

  const val LONG_TASK_FOREGROUND_THRESHOLD_MS = 4_000L
  const val DEFAULT_ALERT_COOLDOWN_MS = 15L * 60L * 1000L

  /**
   * Política oficial de entrega (estándar Google Android):
   * - Alertas de seguridad, errores o notificación explícita: siempre se muestran.
   * - Si el usuario salió de la app (segundo plano): siempre avisa al terminar la tarea larga.
   * - Si el usuario mira la app en primer plano y todo salió limpio:
   *   - Si tardó >= 4 s: reemplaza la barra de progreso de forma silenciosa (sin sonido ni vibración).
   *   - Si fue rápida (< 4 s): omite notificación del sistema y deja el aviso solo dentro de la interfaz.
   */
  fun evaluateDeliveryPolicy(
    hasAlerts: Boolean,
    isError: Boolean,
    appInForeground: Boolean,
    durationMs: Long,
    forceNotify: Boolean = false,
  ): NotificationDeliveryDecision =
    when {
      forceNotify || hasAlerts || isError -> NotificationDeliveryDecision.EMIT_NORMAL
      !appInForeground -> NotificationDeliveryDecision.EMIT_NORMAL
      durationMs >= LONG_TASK_FOREGROUND_THRESHOLD_MS -> NotificationDeliveryDecision.EMIT_SILENT
      else -> NotificationDeliveryDecision.SKIP_FOREGROUND
    }

  /**
   * Evalúa conjuntamente el enfriamiento anti-spam (15 min) y el silenciamiento manual ("Silenciar 1 h").
   */
  fun shouldEmitPreventiveAlert(
    lastAlertElapsedMs: Long?,
    snoozedUntilElapsedMs: Long?,
    nowElapsedMs: Long,
    cooldownMs: Long = DEFAULT_ALERT_COOLDOWN_MS,
  ): Boolean {
    if (snoozedUntilElapsedMs != null && nowElapsedMs < snoozedUntilElapsedMs) return false
    if (lastAlertElapsedMs != null && nowElapsedMs - lastAlertElapsedMs < cooldownMs) return false
    return true
  }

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
