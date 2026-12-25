package com.nexttools.app.data.scanner

import java.util.Locale

/**
 * Utilidades puras de análisis y sanitización para payloads QR/barras (Wi-Fi, porcentajes,
 * detección de direcciones IP ofuscadas y escape JSON seguro).
 */
internal object QrPayloadParsers {

  private val IP_LITERAL_REGEX = Regex("^(\\d{1,3}\\.){3}\\d{1,3}$")
  private val DECIMAL_IP_REGEX = Regex("^\\d{5,10}$")
  private val HEX_IP_REGEX = Regex("^0x[0-9a-f]{1,8}$")
  private val SHORTHAND_OR_NUMERIC_IP_REGEX = Regex("^((0x[0-9a-f]+)|([0-9]+))(\\.((0x[0-9a-f]+)|([0-9]+))){1,3}$")

  fun isObfuscatedOrLiteralIpHost(host: String): Boolean {
    val clean = host.trim().lowercase(Locale.ROOT)
    if (clean.isEmpty()) return false
    if (IP_LITERAL_REGEX.matches(clean) || (clean.startsWith("[") && clean.endsWith("]"))) return true
    if (DECIMAL_IP_REGEX.matches(clean) || HEX_IP_REGEX.matches(clean)) return true
    return SHORTHAND_OR_NUMERIC_IP_REGEX.matches(clean)
  }

  private val SAFE_PHONE_RECIPIENT_REGEX = Regex("^[+0-9\\s().-]{3,24}$")

  fun hasControlChars(raw: String): Boolean =
    raw.any { it.code < 0x20 || it.code == 0x7F }

  fun isSafePhoneRecipient(raw: String): Boolean =
    SAFE_PHONE_RECIPIENT_REGEX.matches(raw.trim())

  fun decodePercentBasic(raw: String): String {
    val out = StringBuilder(raw.length)
    var i = 0
    while (i < raw.length) {
      if (raw[i] == '%' && i + 2 < raw.length) {
        val hex = raw.substring(i + 1, i + 3).toIntOrNull(16)
        if (hex != null) {
          out.append(hex.toChar())
          i += 3
          continue
        }
      }
      out.append(raw[i])
      i++
    }
    return out.toString()
  }

  /** Decodifica porcentajes iterativamente (máx. 3 rondas) para detectar doble o triple codificación. */
  fun decodePercentIteratively(raw: String, maxRounds: Int = 3): String {
    var current = raw
    repeat(maxRounds) {
      val next = decodePercentBasic(current)
      if (next == current) return current
      current = next
    }
    return current
  }

  /** Detecta caracteres de control o saltos de línea tanto en bruto como tras decodificar %XX iterativamente. */
  fun hasDecodedControlChars(raw: String): Boolean =
    hasControlChars(raw) || hasControlChars(decodePercentIteratively(raw))

  /** Bloquea parámetros de adjunto local en enlaces mailto (ej. attach= o attachment=). */
  fun hasSuspiciousMailtoQuery(raw: String): Boolean {
    val query = decodePercentIteratively(raw.substringAfter('?', "")).lowercase(Locale.ROOT)
    if (query.isBlank()) return false
    return query.split('&').any { param ->
      val key = param.substringBefore('=').trim()
      key == "attach" || key == "attachment"
    }
  }

  /** Valida que un URI externo carezca de evasiones (\, control, diferencial de esquema) antes de lanzar ACTION_VIEW. */
  fun isStrictExternalUriSafe(targetUrl: String, androidScheme: String?, allowedSchemes: Set<String>): Boolean {
    if (targetUrl.isBlank() || targetUrl.contains('\\') || hasDecodedControlChars(targetUrl)) return false
    val strictUri = runCatching { java.net.URI(targetUrl) }.getOrNull() ?: return false
    val strictScheme = strictUri.scheme?.lowercase(Locale.ROOT) ?: return false
    val normAndroidScheme = androidScheme?.lowercase(Locale.ROOT) ?: return false
    if (strictScheme != normAndroidScheme || strictScheme !in allowedSchemes) return false
    if (strictScheme == "mailto" && hasSuspiciousMailtoQuery(targetUrl)) return false
    return true
  }

  fun escapeJsonText(raw: String): String =
    buildString(raw.length + 8) {
      for (ch in raw) {
        when (ch) {
          '\\' -> append("\\\\")
          '"' -> append("\\\"")
          '\n' -> append("\\n")
          '\r' -> append("\\r")
          '\t' -> append("\\t")
          else -> if (ch.code < 0x20) append(' ') else append(ch)
        }
      }
    }

  fun parseEscapedWifiFields(body: String): Map<String, String> {
    val fields = mutableMapOf<String, String>()
    val token = StringBuilder()
    var escaped = false
    val parts = mutableListOf<String>()
    for (ch in body) {
      if (escaped) {
        token.append('\\').append(ch)
        escaped = false
      } else if (ch == '\\') {
        escaped = true
      } else if (ch == ';') {
        parts.add(token.toString())
        token.clear()
      } else {
        token.append(ch)
      }
    }
    if (token.isNotEmpty()) parts.add(token.toString())
    parts.forEach { part ->
      val idx = part.indexOf(':')
      if (idx > 0) {
        fields[part.substring(0, idx).uppercase(Locale.ROOT)] = unescapeWifiValue(part.substring(idx + 1))
      }
    }
    return fields
  }

  private fun unescapeWifiValue(raw: String): String {
    val out = StringBuilder(raw.length)
    var i = 0
    while (i < raw.length) {
      if (raw[i] == '\\' && i + 1 < raw.length) {
        out.append(raw[i + 1])
        i += 2
      } else {
        out.append(raw[i])
        i++
      }
    }
    return out.toString()
  }
}
