package com.nexttools.app.data.storage

import com.nexttools.app.domain.model.DiagnosticRecord
import org.json.JSONArray
import org.json.JSONObject

/**
 * Redactor local de telemetría sensible (Privacidad por Diseño) para exportaciones JSON, CSV y PDF.
 *
 * Oculta coordenadas GPS exactas, nombres de red Wi-Fi (SSID) y direcciones IP locales/públicas
 * cuando el usuario activa la exportación privada antes de compartir reportes técnicos.
 */
object ExportPrivacyRedactor {

  const val REDACTED_PLACEHOLDER = "[Oculto por privacidad]"

  private val SENSITIVE_JSON_KEYS =
    setOf(
      "latitud",
      "longitud",
      "altitudM",
      "wifiSsid",
      "wifiBssid",
      "wifiPassword",
      "password",
      "secret",
      "token",
      "accessToken",
      "apiKey",
      "email",
      "phone",
      "hostname",
      "ipv4Local",
      "ipPublica",
      "gatewayIp",
      "dnsServers",
      "bssid",
      "mac",
      "macAddress",
    )

  private val IPV4_REGEX = Regex("\\b(?:\\d{1,3}\\.){3}\\d{1,3}\\b")
  private val MAC_BSSID_REGEX = Regex("\\b(?:[0-9a-fA-F]{2}:){5}[0-9a-fA-F]{2}\\b")
  // Cubre direcciones IPv6 completas y comprimidas RFC 5952 (ej. fe80::1a2b:3c4d, 2001:db8::1)
  private val IPV6_REGEX =
    Regex(
      "(?i)(?<![0-9a-f:])(?:(?:[0-9a-f]{1,4}:){1,7}:[0-9a-f:]{0,30}|::(?:[0-9a-f]{1,4}:){0,6}[0-9a-f]{1,4}|(?:[0-9a-f]{1,4}:){2,7}[0-9a-f]{1,4})(?![0-9a-f:])",
    )
  private val GPS_PAIR_REGEX = Regex("-?\\d{1,2}\\.\\d{3,}\\s*,\\s*-?\\d{1,3}\\.\\d{3,}")
  private val WIFI_PASS_INLINE_REGEX = Regex("(?i)(;P:)([^;\\r\\n]+)")
  private val URL_CREDENTIALS_REGEX = Regex("(?i)(https?://)([^/\\s@]+@)")
  private val BEARER_TOKEN_REGEX = Regex("(?i)(Bearer\\s+)([A-Za-z0-9._~+/=-]{8,})")
  private val QUERY_SECRET_REGEX = Regex("(?i)([?&](?:token|access_token|api_key|apikey|key|secret|password|auth)=)([^&#\\s]+)")

  /**
   * Devuelve una copia de [obj] con los campos de ubicación y topología de red sustituidos por
   * [REDACTED_PLACEHOLDER], sin mutar el objeto original.
   */
  fun redactJsonObject(obj: JSONObject): JSONObject {
    val out = JSONObject()
    val keys = obj.keys()
    while (keys.hasNext()) {
      val key = keys.next()
      val value = obj.opt(key)
      when {
        key in SENSITIVE_JSON_KEYS -> out.put(key, REDACTED_PLACEHOLDER)
        value is JSONObject -> out.put(key, redactJsonObject(value))
        value is JSONArray -> out.put(key, redactJsonArray(value))
        value is String -> out.put(key, redactSummaryText(value))
        else -> out.put(key, value)
      }
    }
    return out
  }

  private fun redactJsonArray(array: JSONArray): JSONArray {
    val out = JSONArray()
    for (i in 0 until array.length()) {
      val value = array.opt(i)
      when (value) {
        is JSONObject -> out.put(redactJsonObject(value))
        is JSONArray -> out.put(redactJsonArray(value))
        is String -> out.put(redactSummaryText(value))
        else -> out.put(value)
      }
    }
    return out
  }

  /**
   * Aplica redacción de privacidad sobre un payload JSON serializado; si no es JSON válido,
   * aplica saneamiento textual por patrones de IP y coordenadas.
   */
  fun redactPayloadJson(payloadJson: String): String =
    runCatching { redactJsonObject(JSONObject(payloadJson)).toString(2) }
      .getOrElse { redactSummaryText(payloadJson) }

  /**
   * Oculta contraseñas Wi-Fi embebidas, direcciones MAC/BSSID, IPv4, IPv6 (completas o comprimidas)
   * y pares de coordenadas decimales dentro de textos planos.
   */
  fun redactSummaryText(text: String): String =
    text
      .replace(WIFI_PASS_INLINE_REGEX, "$1$REDACTED_PLACEHOLDER")
      .replace(URL_CREDENTIALS_REGEX, "$1$REDACTED_PLACEHOLDER@")
      .replace(BEARER_TOKEN_REGEX, "$1$REDACTED_PLACEHOLDER")
      .replace(QUERY_SECRET_REGEX, "$1$REDACTED_PLACEHOLDER")
      .replace(GPS_PAIR_REGEX, REDACTED_PLACEHOLDER)
      .replace(MAC_BSSID_REGEX, REDACTED_PLACEHOLDER)
      .replace(IPV4_REGEX, REDACTED_PLACEHOLDER)
      .replace(IPV6_REGEX, REDACTED_PLACEHOLDER)

  /**
   * Devuelve una copia del registro diagnóstico (incluyendo título, resumen y JSON) lista para
   * exportación privada.
   */
  fun redactRecord(record: DiagnosticRecord): DiagnosticRecord =
    record.copy(
      title = redactSummaryText(record.title),
      summary = redactSummaryText(record.summary),
      payloadJson = redactPayloadJson(record.payloadJson),
    )
}
