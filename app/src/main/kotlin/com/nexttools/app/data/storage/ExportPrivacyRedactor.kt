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
  private val IPV6_REGEX = Regex("\\b(?:[0-9a-fA-F]{1,4}:){2,7}[0-9a-fA-F]{1,4}\\b")
  private val GPS_PAIR_REGEX = Regex("-?\\d{1,2}\\.\\d{3,}\\s*,\\s*-?\\d{1,3}\\.\\d{3,}")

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
   * Oculta direcciones MAC/BSSID, IPv4, IPv6 y pares de coordenadas decimales dentro de textos planos.
   */
  fun redactSummaryText(text: String): String =
    text
      .replace(GPS_PAIR_REGEX, REDACTED_PLACEHOLDER)
      .replace(MAC_BSSID_REGEX, REDACTED_PLACEHOLDER)
      .replace(IPV4_REGEX, REDACTED_PLACEHOLDER)
      .replace(IPV6_REGEX, REDACTED_PLACEHOLDER)

  /**
   * Devuelve una copia del registro diagnóstico lista para exportación privada.
   */
  fun redactRecord(record: DiagnosticRecord): DiagnosticRecord =
    record.copy(
      summary = redactSummaryText(record.summary),
      payloadJson = redactPayloadJson(record.payloadJson),
    )
}
