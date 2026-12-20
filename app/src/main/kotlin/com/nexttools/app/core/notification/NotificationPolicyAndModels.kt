package com.nexttools.app.core.notification

import com.nexttools.app.core.execution.CircuitBreakerOpenException
import com.nexttools.app.core.execution.PathUnavailableException
import com.nexttools.app.core.execution.ResourceProtectionException
import com.nexttools.app.core.execution.ServiceInterruptedException
import com.nexttools.app.ui.NextToolsViewModel
import java.io.FileNotFoundException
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
  ESCUDO(NextToolsViewModel.ROUTE_NOTIF_SECURITY_SHIELD, "Seguridad de apps", "Revisar apps"),
  LIMPIEZA(NextToolsViewModel.ROUTE_NOTIF_MAINTENANCE, "Espacio libre", "Ver limpieza"),
  RED_ESTADO(NextToolsViewModel.ROUTE_NOTIF_NETWORK_STATUS, "Estado de tu Wi-Fi", "Analizar red"),
  RED_LOCAL(NextToolsViewModel.ROUTE_NOTIF_NETWORK_LAN, "Equipos en tu Wi-Fi", "Ver equipos"),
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
   * Traduce cualquier excepción técnica de Java/Kotlin/Android a español cotidiano y comprensible,
   * evitando mensajes en inglés o tecnicismos confusos para el usuario común.
   */
  fun translateThrowableToSpanish(error: Throwable?): String =
    when (error) {
      null -> "tiempo de espera agotado"
      is ResourceProtectionException ->
        error.message?.takeIf { it.isNotBlank() }
          ?: "pausamos el análisis para cuidar la memoria y temperatura de tu teléfono"
      is OutOfMemoryError ->
        "el teléfono tenía muy poca memoria libre y detuvimos la tarea a tiempo para evitar cierres"
      is CircuitBreakerOpenException ->
        error.message ?: "pausa preventiva activa tras varios intentos fallidos"
      is TimeoutCancellationException,
      is SocketTimeoutException -> "tiempo de espera agotado"
      is PathUnavailableException,
      is FileNotFoundException ->
        error.message?.takeIf { it.isNotBlank() } ?: "la carpeta o archivo ya no está disponible o perdió permiso"
      is ServiceInterruptedException ->
        error.message?.takeIf { it.isNotBlank() } ?: "el teléfono cerró esta función en segundo plano"
      is UnknownHostException -> "no se encontró la dirección o no tienes Internet activo"
      is ConnectException -> "el sitio o dispositivo rechazó la conexión"
      is SSLHandshakeException -> "no se pudo comprobar que la conexión segura sea válida"
      is SSLException -> "se interrumpió la conexión segura con el sitio"
      is SecurityException -> "permiso denegado por tu teléfono"
      is IOException -> "hubo una interrupción al leer la memoria o la red"
      else -> {
        val msg = error.message.orEmpty()
        when {
          msg.contains("Timed out", ignoreCase = true) -> "tiempo de espera agotado"
          msg.contains("Unable to resolve host", ignoreCase = true) -> "no se encontró la dirección en Internet"
          msg.contains("Connection refused", ignoreCase = true) -> "el destino rechazó la conexión"
          msg.contains("Network is unreachable", ignoreCase = true) -> "no hay conexión de red en este momento"
          msg.contains("Permission denied", ignoreCase = true) -> "permiso denegado por el teléfono"
          else -> "la operación se detuvo de forma segura por un imprevisto"
        }
      }
    }
}
