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

  /** Traduce el ruido ambiental (dB) a un veredicto con margen de seguridad auditiva. */
  fun describeSoundLevelStatus(currentDb: Float, isRunning: Boolean): String =
    when {
      !isRunning -> "En pausa • sin grabar"
      currentDb < 55f -> "Tranquilo • Bien (< 55 dB)"
      currentDb < 75f -> "Normal • 55–75 dB"
      currentDb < 85f -> "Alto • 75–85 dB"
      else -> "Muy alto • Protege oídos"
    }

  /** Explica el campo magnético (µT) frente al rango natural de la Tierra (25–65 µT). */
  fun describeMagneticFieldVerdict(deltaMicroTesla: Float): String =
    when {
      deltaMicroTesla < 15f -> "Normal (tierra: 25–65 µT)"
      deltaMicroTesla < 45f -> "Metal cercano (+${deltaMicroTesla.toInt()} µT)"
      else -> "Imán fuerte (+${deltaMicroTesla.toInt()} µT)"
    }

  /** Traduce la luminosidad (lux) a un contexto cotidiano legible. */
  fun describeLightLevel(lightLux: Float?): String =
    when {
      lightLux == null -> "Sin sensor"
      lightLux < 30f -> "Oscuro (< 30)"
      lightLux < 400f -> "Interior cómodo"
      lightLux < 1000f -> "Muy iluminado"
      else -> "Luz solar fuerte"
    }

  /** Traduce la presión atmosférica (hPa) frente al valor normal a nivel del mar (~1013 hPa). */
  fun describeAtmosphericPressure(pressureHpa: Float?, altitudeM: Float?): String =
    when {
      pressureHpa == null -> "Sin barómetro"
      altitudeM != null -> "Altitud ≈ ${altitudeM.toInt()} m • Ref. 1013"
      pressureHpa < 1000f -> "Baja (clima variable)"
      pressureHpa <= 1025f -> "Normal (~1013 hPa)"
      else -> "Alta (clima estable)"
    }

  /** Evalúa la latencia de red (ms) contra rangos cómodos de navegación y juegos. */
  fun describeLatencyVerdict(latencyMs: Long): String =
    when {
      latencyMs <= 0L -> "Toca Probar calidad"
      latencyMs <= 45L -> "Excelente (< 45 ms)"
      latencyMs <= 110L -> "Buena (46–110 ms)"
      else -> "Lenta (> 110 ms)"
    }

  /** Evalúa la estabilidad de conexión (variación ms y pérdida de paquetes). */
  fun describeJitterVerdict(jitterMs: Long, packetLossPercent: Int): String =
    when {
      packetLossPercent >= 5 -> "Con cortes ($packetLossPercent%)"
      jitterMs <= 15L && packetLossPercent == 0 -> "Muy estable (< 15 ms)"
      jitterMs <= 35L -> "Estable • Cortes $packetLossPercent%"
      else -> "Irregular • Cortes $packetLossPercent%"
    }

  /** Evalúa la velocidad de descarga (Mbps) frente a usos cotidianos. */
  fun describeDownloadSpeedVerdict(mbps: Double): String =
    when {
      mbps >= 50.0 -> "Excelente (4K y descargas)"
      mbps >= 25.0 -> "Muy buena (video 4K)"
      mbps >= 10.0 -> "Buena (HD y llamadas)"
      else -> "Básica (< 10 Mbps)"
    }

  /** Califica la vida útil restante de la batería frente al umbral sano del 80 %. */
  fun describeBatteryHealthVerdict(healthPercent: Int): String =
    when {
      healthPercent >= 85 -> "Excelente (85–100%)"
      healthPercent >= 80 -> "Buena (80–84%)"
      healthPercent >= 70 -> "Desgaste medio (< 80%)"
      else -> "Desgaste alto (< 70%)"
    }

  /** Califica la temperatura de la batería frente al margen seguro (< 41 °C). */
  fun describeBatteryTemperatureVerdict(tempCelsius: Float): String =
    when {
      tempCelsius < 36f -> "Fresca (< 36 °C)"
      tempCelsius < 41f -> "Normal (36–40 °C)"
      tempCelsius < 44f -> "Tibia (41–43 °C)"
      else -> "Caliente (44+ °C)"
    }

  /** Califica el uso de memoria RAM frente al rango cómodo (< 75 %). */
  fun describeRamUsageVerdict(usagePercent: Float): String =
    when {
      usagePercent < 70f -> "Holgada (< 70%)"
      usagePercent < 85f -> "Normal (70–84%)"
      else -> "Exigida (85%+)"
    }

  /** Califica la carga del procesador en lenguaje cotidiano. */
  fun describeCpuLoadVerdict(loadPercent: Float): String =
    when {
      loadPercent < 40f -> "Tranquilo (< 40%)"
      loadPercent < 75f -> "Normal (40–74%)"
      else -> "Exigido (75%+)"
    }

  /** Califica el porcentaje de reposo profundo del teléfono. */
  fun describeDeepSleepVerdict(deepSleepPercent: Int): String =
    when {
      deepSleepPercent >= 70 -> "Muy bueno (70%+)"
      deepSleepPercent >= 45 -> "Normal (45–69%)"
      else -> "Bajo (< 45% • revisar)"
    }

  /** Traduce el certificado Widevine DRM a calidad real en plataformas de video. */
  fun describeWidevineStreamingQuality(rawLevel: String): String =
    when {
      rawLevel.contains("L1", ignoreCase = true) -> "Máxima HD / 4K (L1)"
      rawLevel.contains("L3", ignoreCase = true) -> "Estándar SD (L3)"
      rawLevel.isBlank() -> "Estándar"
      else -> rawLevel
    }

  /** Explica los hercios (Hz) de la pantalla como fluidez visual. */
  fun describeRefreshRateFriendly(hz: Int): String =
    when {
      hz >= 120 -> "Ultra fluida ($hz Hz)"
      hz >= 90 -> "Muy fluida ($hz Hz)"
      else -> "Estándar ($hz Hz)"
    }

  /** Califica el margen de error del GPS en metros. */
  fun describeGpsAccuracyVerdict(accuracyMeters: Float?): String =
    when {
      accuracyMeters == null -> "Sin señal aún"
      accuracyMeters <= 15f -> "Muy exacta (≤ 15 m)"
      accuracyMeters <= 40f -> "Buena (16–40 m)"
      else -> "Aproximada (> 40 m)"
    }
}
