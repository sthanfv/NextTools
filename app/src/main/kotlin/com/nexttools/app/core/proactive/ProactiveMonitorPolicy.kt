package com.nexttools.app.core.proactive

import com.nexttools.app.core.notification.NotificationDestination
import java.security.MessageDigest
import java.util.Locale

/**
 * Aviso proactivo inmutable listo para entregarse mediante notificaciones nativas de NextTools.
 */
data class ProactiveAlertMessage(
  val alertKey: String,
  val title: String,
  val body: String,
  val isCritical: Boolean,
  val destination: NotificationDestination,
  val networkFingerprint: String? = null,
  val canTrustNetwork: Boolean = false,
)

/**
 * Nivel de riesgo resumido para presentar de forma clara el diálogo de auditoría Wi-Fi.
 */
enum class WifiAuditRiskLevel(val label: String) {
  LOW("Riesgo bajo"),
  MEDIUM("Riesgo medio"),
  HIGH("Riesgo alto"),
}

/**
 * Solicitud inmutable para el diálogo interno de auditoría de seguridad Wi-Fi al conectarse a una red nueva, abierta o reconectada.
 */
data class WifiSecurityAuditPrompt(
  val alertKey: String,
  val networkFingerprint: String?,
  val title: String,
  val body: String,
  val isOpenNetwork: Boolean,
  val isWeakSignal: Boolean,
  val rssiDbm: Int,
  val canTrustNetwork: Boolean,
  val isCritical: Boolean,
  val timestampMs: Long,
  val riskLevel: WifiAuditRiskLevel = WifiAuditRiskLevel.LOW,
  val recommendation: String = "Verifica que no haya equipos desconocidos antes de compartir archivos en la red local.",
)

/**
 * Políticas puras (100 % verificables en JVM) para el asistente proactivo ligero de NextTools:
 * - Detecta conexiones a redes Wi-Fi nuevas (incluso cuando Android 10–17 oculta SSID/BSSID en segundo plano,
 *   usando huella SHA-256 de propiedades de enlace de red sin guardar IPs ni nombres en disco).
 * - Ofrece analizar redes nuevas y permite recordar redes de confianza ("Confiar en esta red").
 * - Evalúa periódicamente espacio libre, temperatura y apps recién instaladas con permisos delicados.
 */
object ProactiveMonitorPolicy {

  const val WEAK_WIFI_RSSI_THRESHOLD_DBM = -75
  const val LOW_STORAGE_FREE_PERCENT = 12
  const val HIGH_BATTERY_TEMP_CELSIUS = 42.0f
  const val WIFI_ALERT_COOLDOWN_MS = 30L * 60L * 1000L
  const val OPEN_TRUSTED_WIFI_COOLDOWN_MS = 6L * 60L * 60L * 1000L
  const val HEALTH_ALERT_COOLDOWN_MS = 6L * 60L * 60L * 1000L
  const val PERIODIC_HEALTH_INTERVAL_MS = 12L * 60L * 60L * 1000L
  const val PERIODIC_HEALTH_FLEX_MS = 60L * 60L * 1000L

  /**
   * Piso obligatorio para `JobInfo.Builder.setMinimumLatency` al reprogramar el chequeo Wi-Fi:
   * impide que `JobScheduler` re-ejecute el trabajo en bucle inmediato mientras el Wi-Fi sigue activo.
   */
  const val WIFI_JOB_MIN_LATENCY_MS = 15L * 60L * 1000L
  const val MAX_TRUSTED_WIFI_FINGERPRINTS = 32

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

  /** Genera una huella corta SHA-256 (12 hex) a partir de BSSID o SSID válido, descartando valores ocultos del SDK. */
  fun computeWifiFingerprint(rawIdentifier: String?): String? {
    val clean = rawIdentifier?.trim()?.removeSurrounding("\"")?.trim().orEmpty()
    if (clean.isEmpty()) return null
    val lower = clean.lowercase(Locale.ROOT)
    if (lower == "<unknown ssid>" || lower == "02:00:00:00:00:00" || lower == "00:00:00:00:00:00") {
      return null
    }
    return sha256Short("wifi:$lower")
  }

  /**
   * Genera una huella SHA-256 de respaldo a partir de parámetros de enlace (`LinkProperties`: puerta de enlace,
   * prefijos de ruta y servidores DNS) para distinguir cambios de red en Android 10–17 sin permiso de ubicación en 2º plano.
   */
  fun computeLinkPropertiesFingerprint(
    gateways: List<String>,
    dnsServers: List<String>,
    routePrefixes: List<String> = emptyList(),
  ): String? {
    val cleanGateways = gateways.map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotEmpty() }.sorted()
    val cleanDns = dnsServers.map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotEmpty() }.sorted()
    val cleanRoutes = routePrefixes.map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotEmpty() }.sorted()
    if (cleanGateways.isEmpty() && cleanDns.isEmpty() && cleanRoutes.isEmpty()) return null
    val canonical = "gw=${cleanGateways.joinToString(",")}|dns=${cleanDns.joinToString(",")}|rt=${cleanRoutes.joinToString(",")}"
    return sha256Short(canonical)
  }

  /** Elige la mejor huella disponible priorizando BSSID/SSID y cayendo a `LinkProperties` si el sistema los oculta. */
  fun resolveBestNetworkFingerprint(
    rawWifiIdentifier: String?,
    gateways: List<String> = emptyList(),
    dnsServers: List<String> = emptyList(),
    routePrefixes: List<String> = emptyList(),
  ): String? =
    computeWifiFingerprint(rawWifiIdentifier)
      ?: computeLinkPropertiesFingerprint(gateways = gateways, dnsServers = dnsServers, routePrefixes = routePrefixes)

  /** Deserializa el conjunto acotado de huellas SHA-256 de redes Wi-Fi marcadas como confiables por el usuario. */
  fun parseTrustedFingerprints(serialized: String?): Set<String> =
    serialized
      ?.split(',')
      ?.map { it.trim().lowercase(Locale.ROOT) }
      ?.filter { it.length == 12 && it.all { ch -> ch in '0'..'9' || ch in 'a'..'f' } }
      ?.toSet()
      .orEmpty()

  /** Agrega una huella SHA-256 a la lista acotada LRU de redes confiables (máximo [MAX_TRUSTED_WIFI_FINGERPRINTS]). */
  fun appendTrustedFingerprint(serialized: String?, newFingerprint: String?): String {
    val cleanNew = newFingerprint?.trim()?.lowercase(Locale.ROOT).orEmpty()
    val existing =
      serialized
        ?.split(',')
        ?.map { it.trim().lowercase(Locale.ROOT) }
        ?.filter { it.length == 12 && it.all { ch -> ch in '0'..'9' || ch in 'a'..'f' } && it != cleanNew }
        .orEmpty()
    val updated =
      if (cleanNew.length == 12 && cleanNew.all { ch -> ch in '0'..'9' || ch in 'a'..'f' }) {
        (existing + cleanNew).takeLast(MAX_TRUSTED_WIFI_FINGERPRINTS)
      } else {
        existing.takeLast(MAX_TRUSTED_WIFI_FINGERPRINTS)
      }
    return updated.joinToString(",")
  }

  /** Elimina una huella SHA-256 específica de la lista persistida de redes confiables. */
  fun removeTrustedFingerprint(serialized: String?, fingerprintToRemove: String?): String {
    val cleanTarget = fingerprintToRemove?.trim()?.lowercase(Locale.ROOT).orEmpty()
    val updated =
      parseTrustedFingerprints(serialized)
        .filter { it != cleanTarget }
    return updated.joinToString(",")
  }

  /** Formatea una huella SHA-256 de forma compacta y legible sin exponer el nombre ni la IP de la red. */
  fun formatTrustedFingerprintLabel(fingerprint: String): String {
    val clean = fingerprint.trim().lowercase(Locale.ROOT)
    return if (clean.length >= 8) "${clean.take(4)}…${clean.takeLast(4)}" else clean
  }

  /**
   * Evalúa una conexión Wi-Fi activa y decide si ofrecer análisis de vulnerabilidades/dispositivos o emitir advertencia:
   * 1) Si la red es abierta (sin cifrado), advierte siempre (con enfriamiento para evitar repeticiones).
   * 2) Si la red ya fue marcada como confiable, solo sugiere análisis cuando [promptOnKnownNetworks] está activo
   *    y ocurrió una desconexión o cambio de red respetando la ventana de enfriamiento.
   * 3) Si es una red Wi-Fi nueva o reconectada, ofrece discretamente analizar vulnerabilidades y dispositivos cercanos.
   */
  fun evaluateWifiConnection(
    networkFingerprint: String?,
    lastFingerprint: String?,
    rssiDbm: Int,
    isOpenNetwork: Boolean?,
    lastAlertAtMs: Long,
    nowMs: Long,
    trustedFingerprints: Set<String> = emptySet(),
    promptOnKnownNetworks: Boolean = false,
    wasPreviouslyDisconnected: Boolean = false,
  ): ProactiveAlertMessage? {
    val isTrusted = networkFingerprint != null && networkFingerprint in trustedFingerprints
    val isSameAsLast = networkFingerprint != null && networkFingerprint == lastFingerprint

    if (isOpenNetwork == true) {
      val openCooldown = if (isTrusted) OPEN_TRUSTED_WIFI_COOLDOWN_MS else WIFI_ALERT_COOLDOWN_MS
      val recentlyAlerted = lastAlertAtMs > 0L && nowMs - lastAlertAtMs < openCooldown
      val rapidReconnect = lastAlertAtMs > 0L && nowMs - lastAlertAtMs < 45_000L
      val blockedByOpenCooldown = (!wasPreviouslyDisconnected && recentlyAlerted) || rapidReconnect
      if (isSameAsLast && blockedByOpenCooldown) return null
      return ProactiveAlertMessage(
        alertKey = "proactive_wifi_open_${networkFingerprint ?: "unknown"}",
        title = "Red Wi-Fi abierta detectada",
        body = "Esta red pública no usa contraseña. ¿Quieres analizar vulnerabilidades y dispositivos cercanos antes de navegar?",
        isCritical = true,
        destination = NotificationDestination.RED_ESTADO,
        networkFingerprint = networkFingerprint,
        canTrustNetwork = false,
      )
    }

    if (networkFingerprint == null) return null
    val inRegularCooldown = lastAlertAtMs > 0L && nowMs - lastAlertAtMs < WIFI_ALERT_COOLDOWN_MS
    val inBurstCooldown = lastAlertAtMs > 0L && nowMs - lastAlertAtMs < 45_000L
    if (isTrusted) {
      if (!promptOnKnownNetworks) return null
      val isFreshArrival = !isSameAsLast || wasPreviouslyDisconnected
      if (!isFreshArrival || inRegularCooldown) return null
      return ProactiveAlertMessage(
        alertKey = "proactive_wifi_known_$networkFingerprint",
        title = "Conectado a red Wi-Fi conocida",
        body = "¿Quieres revisar de forma rápida si hay vulnerabilidades o dispositivos nuevos en esta red?",
        isCritical = false,
        destination = NotificationDestination.RED_ESTADO,
        networkFingerprint = networkFingerprint,
        canTrustNetwork = false,
      )
    }

    val isFreshReconnectOnSame = isSameAsLast && wasPreviouslyDisconnected && promptOnKnownNetworks
    if (isSameAsLast && !isFreshReconnectOnSame && inRegularCooldown) return null
    if ((!isSameAsLast || isFreshReconnectOnSame) && inBurstCooldown) return null

    val hasValidRssi = rssiDbm in -120..-1
    val isWeakSignal = hasValidRssi && rssiDbm <= WEAK_WIFI_RSSI_THRESHOLD_DBM

    return when {
      isWeakSignal ->
        ProactiveAlertMessage(
          alertKey = "proactive_wifi_weak_$networkFingerprint",
          title = "Red Wi-Fi con señal débil",
          body = "Intensidad actual de $rssiDbm dBm. ¿Quieres analizar el mejor canal, la seguridad y los dispositivos cercanos?",
          isCritical = false,
          destination = NotificationDestination.RED_ESTADO,
          networkFingerprint = networkFingerprint,
          canTrustNetwork = true,
        )
      isFreshReconnectOnSame ->
        ProactiveAlertMessage(
          alertKey = "proactive_wifi_reconnect_$networkFingerprint",
          title = "Conectado a red Wi-Fi",
          body = "¿Quieres analizar vulnerabilidades y dispositivos cercanos en esta red?",
          isCritical = false,
          destination = NotificationDestination.RED_ESTADO,
          networkFingerprint = networkFingerprint,
          canTrustNetwork = true,
        )
      else ->
        ProactiveAlertMessage(
          alertKey = "proactive_wifi_new_$networkFingerprint",
          title = "Conectado a una red Wi-Fi nueva",
          body = "¿Quieres analizar vulnerabilidades, seguridad y dispositivos cercanos en esta red?",
          isCritical = false,
          destination = NotificationDestination.RED_ESTADO,
          networkFingerprint = networkFingerprint,
          canTrustNetwork = true,
        )
    }
  }

  /**
   * Construye la solicitud inmutable para el diálogo de auditoría Wi-Fi dentro de la aplicación a partir de un aviso proactivo.
   */
  fun buildInAppAuditPrompt(
    alert: ProactiveAlertMessage,
    rssiDbm: Int,
    isOpenNetwork: Boolean?,
    nowMs: Long,
  ): WifiSecurityAuditPrompt {
    val openFlag = isOpenNetwork == true || alert.alertKey.startsWith("proactive_wifi_open_")
    val hasValidRssi = rssiDbm in -120..-1
    val weakFlag = hasValidRssi && rssiDbm <= WEAK_WIFI_RSSI_THRESHOLD_DBM
    val riskLevel =
      when {
        openFlag -> WifiAuditRiskLevel.HIGH
        weakFlag -> WifiAuditRiskLevel.MEDIUM
        else -> WifiAuditRiskLevel.LOW
      }
    val recommendation =
      when (riskLevel) {
        WifiAuditRiskLevel.HIGH ->
          "Evita iniciar sesión en bancos o apps sensibles; usa datos móviles o una VPN confiable."
        WifiAuditRiskLevel.MEDIUM ->
          "Señal inestable: revisa el mejor canal y comprueba qué dispositivos comparten esta red."
        WifiAuditRiskLevel.LOW ->
          "Verifica que no haya equipos desconocidos antes de compartir archivos en la red local."
      }
    return WifiSecurityAuditPrompt(
      alertKey = alert.alertKey,
      networkFingerprint = alert.networkFingerprint,
      title = alert.title,
      body = alert.body,
      isOpenNetwork = openFlag,
      isWeakSignal = weakFlag,
      rssiDbm = if (hasValidRssi) rssiDbm else -127,
      canTrustNetwork = alert.canTrustNetwork && !alert.networkFingerprint.isNullOrBlank(),
      isCritical = alert.isCritical,
      timestampMs = nowMs,
      riskLevel = riskLevel,
      recommendation = recommendation,
    )
  }

  /**
   * Evalúa el estado puntual del equipo durante el chequeo periódico de `JobScheduler` y propone acciones útiles.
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
      findings += "poco espacio libre ($freeStoragePercent %)"
    }
    if (batteryTempCelsius >= HIGH_BATTERY_TEMP_CELSIUS) {
      critical = true
      findings += "temperatura elevada (${batteryTempCelsius.toInt()} °C)"
    }

    if (findings.isEmpty()) return null
    val dest =
      when {
        riskyNewAppLabels.isNotEmpty() -> NotificationDestination.ESCUDO
        freeStoragePercent in 0 until LOW_STORAGE_FREE_PERCENT -> NotificationDestination.LIMPIEZA
        else -> NotificationDestination.SALUD
      }
    val actionQuestion =
      when (dest) {
        NotificationDestination.ESCUDO -> "¿Quieres revisar sus permisos en el Escudo APK?"
        NotificationDestination.LIMPIEZA -> "¿Quieres abrir Limpieza para recuperar espacio?"
        else -> "¿Quieres revisar el estado térmico y consumo ahora?"
      }
    return ProactiveAlertMessage(
      alertKey = "proactive_health_digest",
      title = if (critical) "Sugerencia de seguridad y salud" else "Sugerencia de mantenimiento",
      body = "Detectamos ${findings.joinToString(" • ")}. $actionQuestion",
      isCritical = critical,
      destination = dest,
    )
  }

  /**
   * Identifica si un conjunto de permisos solicitados por una app recién instalada amerita revisión
   * preventiva (combinaciones de espionaje, lectura de SMS/llamadas o accesibilidad + superposición).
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

  private fun sha256Short(input: String): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
    return digest.take(6).joinToString("") { byte -> "%02x".format(byte) }
  }
}
