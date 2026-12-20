package com.nexttools.app.core.proactive

import com.nexttools.app.core.notification.NotificationDestination
import java.security.MessageDigest

/**
 * Aviso proactivo inmutable listo para enviarse mediante [com.nexttools.app.core.notification.SystemNotificationHelper].
 */
data class ProactiveAlertMessage(
  val alertKey: String,
  val title: String,
  val body: String,
  val isCritical: Boolean,
  val destination: NotificationDestination,
)

/**
 * Políticas puras (100 % testables en JVM) para el modo proactivo ligero de NextTools:
 * "despertar, revisar, avisar si hace falta y apagarse".
 *
 * Privacidad por diseño: las redes Wi-Fi se comparan únicamente mediante huellas SHA-256 truncadas,
 * nunca se guardan nombres de red (SSID) ni direcciones MAC (BSSID) en disco.
 */
object ProactiveMonitorPolicy {

  const val WEAK_WIFI_RSSI_THRESHOLD_DBM = -75
  const val LOW_STORAGE_FREE_PERCENT = 12
  const val HIGH_BATTERY_TEMP_CELSIUS = 42.0f
  const val WIFI_ALERT_COOLDOWN_MS = 30L * 60L * 1000L
  const val HEALTH_ALERT_COOLDOWN_MS = 6L * 60L * 60L * 1000L
  const val PERIODIC_HEALTH_INTERVAL_MS = 12L * 60L * 60L * 1000L
  const val PERIODIC_HEALTH_FLEX_MS = 60L * 60L * 1000L

  private val RISKY_COMBO_PERMISSIONS =
    setOf(
      "android.permission.RECEIVE_SMS",
      "android.permission.READ_SMS",
      "android.permission.READ_CALL_LOG",
      "android.permission.ACCESS_BACKGROUND_LOCATION",
      "android.permission.BIND_ACCESSIBILITY_SERVICE",
      "android.permission.SYSTEM_ALERT_WINDOW",
      "android.permission.REQUEST_INSTALL_PACKAGES",
    )

  /** Genera una huella corta SHA-256 para identificar un cambio de red sin almacenar datos personales. */
  fun computeWifiFingerprint(rawIdentifier: String?): String? {
    val clean = rawIdentifier?.trim().orEmpty()
    if (clean.isEmpty() || clean == "<unknown ssid>" || clean == "02:00:00:00:00:00") return null
    val digest = MessageDigest.getInstance("SHA-256").digest(clean.toByteArray(Charsets.UTF_8))
    return digest.take(6).joinToString("") { byte -> "%02x".format(byte) }
  }

  /**
   * Evalúa si conviene emitir un aviso discreto al conectarse a una red Wi-Fi nueva.
   * Devuelve `null` si la red es segura con buena señal o si se encuentra dentro del enfriamiento.
   */
  fun evaluateWifiConnection(
    networkFingerprint: String?,
    lastFingerprint: String?,
    rssiDbm: Int,
    isOpenNetwork: Boolean?,
    lastAlertAtMs: Long,
    nowMs: Long,
  ): ProactiveAlertMessage? {
    val isSameNetwork = networkFingerprint != null && networkFingerprint == lastFingerprint
    if (isSameNetwork && nowMs - lastAlertAtMs < WIFI_ALERT_COOLDOWN_MS) return null
    if (lastAlertAtMs > 0L && nowMs - lastAlertAtMs < 60_000L) return null

    val hasValidRssi = rssiDbm in -120..-1
    val isWeakSignal = hasValidRssi && rssiDbm <= WEAK_WIFI_RSSI_THRESHOLD_DBM

    return when {
      isOpenNetwork == true ->
        ProactiveAlertMessage(
          alertKey = "proactive_wifi_open_${networkFingerprint ?: "unknown"}",
          title = "Red Wi-Fi sin contraseña detectada",
          body = "Te conectaste a una red abierta (sin cifrado). Evita entrar a bancos o enviar claves mientras estés aquí.",
          isCritical = true,
          destination = NotificationDestination.RED_LOCAL,
        )

      isWeakSignal && !isSameNetwork ->
        ProactiveAlertMessage(
          alertKey = "proactive_wifi_weak_${networkFingerprint ?: "unknown"}",
          title = "Señal Wi-Fi débil en esta red",
          body = "La intensidad actual es de $rssiDbm dBm. Acércate al módem o revisa el mejor canal en NextTools.",
          isCritical = false,
          destination = NotificationDestination.RED_LOCAL,
        )

      else -> null
    }
  }

  /**
   * Evalúa el estado puntual del equipo durante el chequeo periódico acotado de `JobScheduler`.
   */
  fun evaluatePeriodicHealth(
    freeStoragePercent: Int,
    batteryTempCelsius: Float,
    riskyNewAppLabels: List<String>,
    lastAlertAtMs: Long,
    nowMs: Long,
  ): ProactiveAlertMessage? {
    if (lastAlertAtMs > 0L && nowMs - lastAlertAtMs < HEALTH_ALERT_COOLDOWN_MS) return null

    val findings = mutableListOf<String>()
    var critical = false

    if (riskyNewAppLabels.isNotEmpty()) {
      critical = true
      val sample = riskyNewAppLabels.take(2).joinToString(", ")
      findings += "${riskyNewAppLabels.size} app(s) nueva(s) con permisos delicados ($sample)"
    }
    if (freeStoragePercent in 0 until LOW_STORAGE_FREE_PERCENT) {
      findings += "espacio libre bajo ($freeStoragePercent %)"
    }
    if (batteryTempCelsius >= HIGH_BATTERY_TEMP_CELSIUS) {
      critical = true
      findings += "batería caliente (${batteryTempCelsius.toInt()} °C)"
    }

    if (findings.isEmpty()) return null
    val dest =
      when {
        riskyNewAppLabels.isNotEmpty() -> NotificationDestination.ESCUDO
        freeStoragePercent in 0 until LOW_STORAGE_FREE_PERCENT -> NotificationDestination.LIMPIEZA
        else -> NotificationDestination.SALUD
      }
    return ProactiveAlertMessage(
      alertKey = "proactive_health_digest",
      title = if (critical) "Revisión rápida: atención recomendada" else "Resumen rápido de tu equipo",
      body = "Detectamos ${findings.joinToString(" • ")}. Toca para revisarlo de forma segura.",
      isCritical = critical,
      destination = dest,
    )
  }

  /**
   * Identifica si un conjunto de permisos solicitados por una app recién instalada amerita alerta
   * preventiva (combinaciones típicas de espionaje o superposición peligrosa).
   */
  fun isNewAppRisky(requestedPermissions: Set<String>): Boolean {
    val relevant = requestedPermissions.intersect(RISKY_COMBO_PERMISSIONS)
    val hasSms = "android.permission.RECEIVE_SMS" in relevant || "android.permission.READ_SMS" in relevant
    val hasCallLog = "android.permission.READ_CALL_LOG" in relevant
    val hasBgLocation = "android.permission.ACCESS_BACKGROUND_LOCATION" in relevant
    val hasAccessibility = "android.permission.BIND_ACCESSIBILITY_SERVICE" in relevant
    val hasOverlay = "android.permission.SYSTEM_ALERT_WINDOW" in relevant
    val hasInstall = "android.permission.REQUEST_INSTALL_PACKAGES" in relevant
    return (hasSms && hasCallLog && hasBgLocation) || (hasAccessibility && (hasOverlay || hasInstall || hasSms))
  }
}
