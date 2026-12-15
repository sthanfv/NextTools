package com.nexttools.app.domain.insights

import java.util.Locale

/**
 * Traductor de métricas técnicas de radio, batería y procesador a lenguaje cotidiano y natural
 * en español para que cualquier persona comprenda su teléfono sin conocimientos de ingeniería.
 */
object HumanFriendlyLabels {

  /**
   * Traduce la potencia de señal Wi-Fi (dBm) a una etiqueta clara para el usuario común.
   */
  fun describeWifiSignal(rssiDbm: Int): String =
    when {
      rssiDbm >= -55 -> "Excelente"
      rssiDbm >= -67 -> "Muy buena"
      rssiDbm >= -78 -> "Regular"
      else -> "Débil"
    }

  /**
   * Explica qué significa cada banda Wi-Fi en términos prácticos de alcance y velocidad.
   */
  fun describeWifiBandFriendly(bandLabel: String): String =
    when {
      bandLabel.contains("6") -> "6 GHz (ultra rápida)"
      bandLabel.contains("5") -> "5 GHz (más rápida)"
      bandLabel.contains("2.4") -> "2.4 GHz (mayor alcance)"
      else -> bandLabel.ifBlank { "Wi-Fi" }
    }

  /**
   * Traduce el cifrado técnico de una red Wi-Fi a un nivel de seguridad comprensible.
   */
  fun describeWifiSecurityFriendly(rawSecurity: String): String {
    val upper = rawSecurity.uppercase(Locale.ROOT)
    return when {
      upper.contains("WPA3") -> "Muy segura"
      upper.contains("WPA2") -> "Segura"
      upper.contains("WPA") -> "Seguridad básica"
      upper.contains("WEP") -> "Poco segura"
      else -> "Sin contraseña"
    }
  }

  /**
   * Traduce la calidad de conexión celular (RSRQ en dB) a estabilidad cotidiana.
   */
  fun describeCellularStability(rsrqDb: Int?): String =
    when {
      rsrqDb == null -> "Sin datos"
      rsrqDb >= -10 -> "Muy estable"
      rsrqDb >= -15 -> "Estable"
      rsrqDb >= -20 -> "Algo saturada"
      else -> "Muy saturada"
    }

  /**
   * Traduce la relación señal-ruido celular (SINR en dB) a claridad de llamada y datos.
   */
  fun describeCellularClarity(sinrDb: Int?): String =
    when {
      sinrDb == null -> "Sin datos"
      sinrDb >= 20 -> "Muy limpia"
      sinrDb >= 13 -> "Buena"
      sinrDb >= 0 -> "Con algo de interferencia"
      else -> "Mucha interferencia"
    }

  /**
   * Simplifica etiquetas técnicas de red móvil (p. ej. "5G NR" → "5G", "4G LTE" → "4G").
   */
  fun describeCellularGeneration(rawGeneration: String): String {
    val upper = rawGeneration.uppercase(Locale.ROOT)
    return when {
      upper.contains("5G") -> "5G"
      upper.contains("4G") || upper.contains("LTE") -> "4G"
      upper.contains("3G") || upper.contains("WCDMA") || upper.contains("HSPA") -> "3G"
      upper.contains("2G") || upper.contains("GSM") || upper.contains("EDGE") -> "2G"
      else -> rawGeneration.ifBlank { "Red móvil" }
    }
  }

  /**
   * Traduce nombres técnicos de gobernadores del kernel Linux a modos cotidianos de energía.
   */
  fun describeCpuGovernor(rawGovernor: String?): String {
    val clean = rawGovernor.orEmpty().trim().lowercase(Locale.ROOT)
    return when {
      clean.isBlank() || clean == "auto" || clean == "desconocido" -> "Automático"
      clean.contains("schedutil") || clean.contains("walt") -> "Equilibrado"
      clean.contains("powersave") || clean.contains("conservative") -> "Ahorro de batería"
      clean.contains("performance") -> "Máxima potencia"
      clean.contains("interactive") || clean.contains("ondemand") -> "Respuesta rápida"
      clean.contains("userspace") -> "Control manual"
      else -> "Equilibrado"
    }
  }
}
