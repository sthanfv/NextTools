package com.nexttools.app.domain.insights

import android.hardware.SensorManager
import com.nexttools.app.domain.model.HardwareSnapshot
import com.nexttools.app.domain.model.LocalAlertConfig
import com.nexttools.app.domain.model.NetworkDiagnosticResult
import com.nexttools.app.domain.model.NetworkSnapshot
import com.nexttools.app.domain.model.SensorsSnapshot
import java.util.Locale
import kotlin.math.abs

/**
 * Nivel semántico de bienestar para colorear las luces ambientales Liquid Glass.
 */
enum class HealthMood {
  OPTIMO,
  ATENCION,
  ALERTA,
}

/**
 * Resumen ejecutivo amigable para la tarjeta principal de estado del dispositivo.
 */
data class HumanDeviceSummary(
  val score: Int,
  val mood: HealthMood,
  val headline: String,
  val subtitle: String,
  val batteryBadge: String,
  val memoryBadge: String,
  val storageBadge: String,
  val cpuBadge: String,
)

/**
 * Diagnóstico humano de calidad de conexión a internet.
 */
data class HumanNetworkVerdict(
  val mood: HealthMood,
  val headline: String,
  val recommendation: String,
  val signalQualityLabel: String,
)

/**
 * Motor que traduce métricas físicas crudas (mV, mA, W, mAh, dB, MHz, dBm, µT, ms) en explicaciones humanas claras.
 */
object HumanInsightsEngine {

  /**
   * Calcula la potencia eléctrica instantánea en Watts a partir de milivoltios y miliamperios.
   */
  fun calculateChargingWatts(voltageMv: Int, currentMa: Int): Float {
    if (voltageMv <= 0 || currentMa == 0) return 0f
    return (voltageMv.toFloat() * abs(currentMa).toFloat()) / 1_000_000f
  }

  /**
   * Clasifica el nivel sonoro ambiental (dB SPL estimados) en lenguaje cotidiano.
   */
  fun describeSoundEnvironment(db: Float): String =
    when {
      db <= 1f -> "En pausa"
      db < 40f -> "Muy silencioso (biblioteca)"
      db < 60f -> "Ambiente tranquilo / hogar"
      db < 75f -> "Conversación o calle normal"
      db < 90f -> "Ruido alto (tráfico / música fuerte)"
      else -> "Nivel muy alto (protege tus oídos)"
    }

  /**
   * Evalúa alertas locales configurables por el usuario (temperatura alta o cargador lento).
   */
  fun evaluateLocalAlerts(hw: HardwareSnapshot, config: LocalAlertConfig): List<String> {
    if (!config.alertsEnabled) return emptyList()
    val alerts = mutableListOf<String>()
    if (hw.batteryTempCelsius >= config.thermalThresholdCelsius) {
      alerts.add(
        String.format(
          Locale.getDefault(),
          "Alerta térmica: batería en %.1f °C (umbral %.0f °C). Evita carga rápida o juegos intensos.",
          hw.batteryTempCelsius,
          config.thermalThresholdCelsius,
        )
      )
    }
    if (
      hw.batteryCharging &&
        hw.batteryPercent < 90 &&
        hw.batteryPowerWatts in 0.4f..config.minChargerWattsThreshold
    ) {
      alerts.add(
        String.format(
          Locale.getDefault(),
          "Cargador lento detectado: %.1f W (por debajo de tu mínimo de %.0f W). Revisa cable o adaptador.",
          hw.batteryPowerWatts,
          config.minChargerWattsThreshold,
        )
      )
    }
    return alerts
  }

  /**
   * Clasifica la banda Wi-Fi de operación (2.4 GHz, 5 GHz o 6 GHz).
   */
  fun describeWifiBand(frequencyMhz: Int): String =
    when {
      frequencyMhz >= 5955 -> "6 GHz Ultra"
      frequencyMhz >= 5000 -> "5 GHz Rápida"
      frequencyMhz >= 2400 -> "2.4 GHz Estable"
      else -> "Sin banda"
    }

  /**
   * Evalúa integralmente el teléfono y calcula un puntaje de bienestar de 0 a 100 con consejos claros.
   */
  fun evaluateDevice(hw: HardwareSnapshot): HumanDeviceSummary {
    var score = 100

    when {
      hw.batteryTempCelsius >= 43f -> score -= 25
      hw.batteryTempCelsius >= 39.5f -> score -= 10
    }

    when {
      hw.ramUsagePercent >= 90f -> score -= 18
      hw.ramUsagePercent >= 80f -> score -= 8
    }

    when {
      hw.internalUsagePercent >= 92f -> score -= 20
      hw.internalUsagePercent >= 85f -> score -= 8
    }

    if (hw.batteryPercent in 1..15 && !hw.batteryCharging) {
      score -= 10
    }

    val finalScore = score.coerceIn(35, 100)
    val mood =
      when {
        finalScore >= 85 -> HealthMood.OPTIMO
        finalScore >= 68 -> HealthMood.ATENCION
        else -> HealthMood.ALERTA
      }

    val deviceName =
      hw.commercialName
        .removePrefix(hw.deviceManufacturer)
        .trim()
        .ifBlank { hw.deviceManufacturer.ifBlank { "teléfono" } }
    val headline =
      when {
        hw.batteryTempCelsius >= 43f -> "Tu $deviceName está caliente, déjalo reposar unos minutos"
        hw.internalUsagePercent >= 92f -> "Queda muy poco espacio libre en tu $deviceName"
        hw.ramUsagePercent >= 90f -> "Memoria muy exigida por varias apps abiertas"
        finalScore >= 88 -> "Tu $deviceName funciona fluido y a buena temperatura"
        else -> "Tu $deviceName funciona bien, con detalles por cuidar"
      }

    val subtitle =
      buildString {
        append(describeTemperatureShort(hw.batteryTempCelsius))
        append(" • ")
        append(describeCpuShort(hw.estimatedCpuLoadPercent))
      }

    return HumanDeviceSummary(
      score = finalScore,
      mood = mood,
      headline = headline,
      subtitle = subtitle,
      batteryBadge = describeBatteryHuman(hw),
      memoryBadge = describeRamHuman(hw),
      storageBadge = describeStorageHuman(hw),
      cpuBadge = describeCpuShort(hw.estimatedCpuLoadPercent),
    )
  }

  fun describeTemperatureShort(tempC: Float): String =
    when {
      tempC <= 0f -> "Temperatura normal"
      tempC < 37.5f -> String.format(Locale.getDefault(), "Fresco (%.1f °C)", tempC)
      tempC < 41f -> String.format(Locale.getDefault(), "Tibio normal (%.1f °C)", tempC)
      else -> String.format(Locale.getDefault(), "Caliente (%.1f °C)", tempC)
    }

  fun describeBatteryHuman(hw: HardwareSnapshot): String {
    val watts =
      if (hw.batteryPowerWatts > 0f) hw.batteryPowerWatts
      else calculateChargingWatts(hw.batteryVoltageMv, hw.batteryCurrentMa)
    val wattsSuffix =
      if (watts >= 0.4f) String.format(Locale.getDefault(), " • %.1f W", watts) else ""

    if (hw.batteryCharging) {
      val speedLabel =
        when {
          watts >= 18f -> "Carga rápida"
          watts >= 8f -> "Carga normal"
          else -> "Cargando"
        }
      return "$speedLabel$wattsSuffix (${hw.batteryChargeSource})"
    }

    val absMa = abs(hw.batteryCurrentMa)
    val base =
      when {
        absMa == 0 -> "En uso normal"
        absMa < 350 -> "Consumo ligero"
        absMa < 800 -> "Consumo moderado"
        else -> "Consumo alto"
      }
    return "$base$wattsSuffix"
  }

  fun describeCpuShort(loadPct: Float): String =
    when {
      loadPct < 35f -> "Procesador relajado"
      loadPct < 75f -> "Rendimiento ágil"
      else -> "Máxima potencia activa"
    }

  fun describeRamHuman(hw: HardwareSnapshot): String =
    when {
      hw.ramUsagePercent < 65f -> "Holgada para multitarea"
      hw.ramUsagePercent < 85f -> "Uso normal equilibrado"
      else -> "Casi llena (cierra apps pesadas)"
    }

  fun describeStorageHuman(hw: HardwareSnapshot): String {
    val freeGb = hw.internalFreeBytes.toDouble() / (1024.0 * 1024.0 * 1024.0)
    return when {
      hw.internalUsagePercent < 75f ->
        String.format(Locale.getDefault(), "Espacio amplio (%.1f GB libres)", freeGb)
      hw.internalUsagePercent < 90f ->
        String.format(Locale.getDefault(), "Espacio moderado (%.1f GB libres)", freeGb)
      else ->
        String.format(Locale.getDefault(), "¡Poco espacio! (%.1f GB libres)", freeGb)
    }
  }

  /**
   * Traduce potencia Wi-Fi (dBm), red móvil, latencia (ms), jitter, velocidad y vigencia TLS a lenguaje claro.
   */
  fun evaluateNetwork(
    net: NetworkSnapshot,
    diagnostic: NetworkDiagnosticResult?,
  ): HumanNetworkVerdict {
    if (!net.isConnected) {
      return HumanNetworkVerdict(
        mood = HealthMood.ALERTA,
        headline = "Sin conexión a Internet",
        recommendation = "Revisa que tu Wi-Fi o tus datos móviles estén encendidos.",
        signalQualityLabel = "Desconectado",
      )
    }

    val signalLabel =
      when {
        net.wifiFrequencyMhz > 0 ->
          when {
            net.wifiRssiDbm >= -58 -> "Señal Wi-Fi excelente (muy cerca del router)"
            net.wifiRssiDbm >= -70 -> "Señal Wi-Fi buena y estable"
            else -> "Señal Wi-Fi débil (acércate más al router)"
          }
        net.mobileSignalDbm != null -> {
          val dbm = net.mobileSignalDbm
          val gen = net.mobileGeneration.ifBlank { "Red móvil" }
          when {
            dbm >= -85 -> "$gen excelente ($dbm dBm)"
            dbm >= -105 -> "$gen estable ($dbm dBm)"
            else -> "$gen débil ($dbm dBm)"
          }
        }
        net.mobileGeneration.isNotBlank() -> net.mobileGeneration
        else -> "Conectado por ${net.transportType}"
      }

    if (diagnostic == null) {
      return HumanNetworkVerdict(
        mood = HealthMood.OPTIMO,
        headline = "Conectado mediante ${net.transportType}",
        recommendation = "Toca 'Probar Calidad' o 'Velocidad Mbps' para evaluar juegos, llamadas y 4K.",
        signalQualityLabel = signalLabel,
      )
    }

    if (!diagnostic.success) {
      return HumanNetworkVerdict(
        mood = HealthMood.ALERTA,
        headline = "Conectado al router, pero falló la prueba hacia ${diagnostic.targetHost}",
        recommendation = "Puede haber un corte de tu proveedor o bloqueo en la red.",
        signalQualityLabel = signalLabel,
      )
    }

    if (diagnostic.tlsCertDaysRemaining != null) {
      val days = diagnostic.tlsCertDaysRemaining
      val issuer = diagnostic.tlsCertIssuer?.let { " • $it" }.orEmpty()
      return when {
        days < 0L ->
          HumanNetworkVerdict(
            mood = HealthMood.ALERTA,
            headline = "Certificado TLS vencido en ${diagnostic.targetHost}",
            recommendation = "Evita enviar información sensible a este sitio hasta que renueve su certificado.",
            signalQualityLabel = signalLabel,
          )
        days <= 20L ->
          HumanNetworkVerdict(
            mood = HealthMood.ATENCION,
            headline = "Certificado TLS por vencer ($days días)$issuer",
            recommendation = "El cifrado es válido ahora, pero conviene renovarlo pronto.",
            signalQualityLabel = signalLabel,
          )
        else ->
          HumanNetworkVerdict(
            mood = HealthMood.OPTIMO,
            headline = "HTTPS seguro • Certificado válido ($days días)$issuer",
            recommendation = "Negociación TLS verificada en ${diagnostic.averageLatencyMs} ms.",
            signalQualityLabel = signalLabel,
          )
      }
    }

    if (diagnostic.downloadSpeedMbps != null) {
      val mbps = diagnostic.downloadSpeedMbps
      return when {
        mbps >= 45f ->
          HumanNetworkVerdict(
            mood = HealthMood.OPTIMO,
            headline = String.format(Locale.getDefault(), "Descarga rápida: %.1f Mbps", mbps),
            recommendation = "Sobra ancho de banda para streaming 4K simultáneo, descargas grandes y videollamadas.",
            signalQualityLabel = signalLabel,
          )
        mbps >= 12f ->
          HumanNetworkVerdict(
            mood = HealthMood.OPTIMO,
            headline = String.format(Locale.getDefault(), "Descarga estable: %.1f Mbps", mbps),
            recommendation = "Adecuada para video HD, videollamadas fluidas y uso diario.",
            signalQualityLabel = signalLabel,
          )
        else ->
          HumanNetworkVerdict(
            mood = HealthMood.ATENCION,
            headline = String.format(Locale.getDefault(), "Descarga limitada: %.1f Mbps", mbps),
            recommendation = "Suficiente para mensajería y audio, pero puede pausar videos en alta calidad.",
            signalQualityLabel = signalLabel,
          )
      }
    }

    val ms = diagnostic.averageLatencyMs
    val jitter = diagnostic.jitterMs
    val loss = diagnostic.packetLossPercent
    val stabilitySuffix =
      if (loss > 0 || jitter > 0L) " • Jitter ${jitter}ms • Pérdida $loss%" else ""

    if (loss >= 25 || jitter >= 45L) {
      return HumanNetworkVerdict(
        mood = HealthMood.ATENCION,
        headline = "Red inestable ($ms ms$stabilitySuffix)",
        recommendation = "La variación o pérdida de paquetes puede causar cortes en juegos y videollamadas.",
        signalQualityLabel = signalLabel,
      )
    }

    return when {
      ms <= 45L ->
        HumanNetworkVerdict(
          mood = HealthMood.OPTIMO,
          headline = "Internet rápido e instantáneo ($ms ms$stabilitySuffix)",
          recommendation = "Ideal para juegos online competitivos, videollamadas sin cortes y películas en 4K.",
          signalQualityLabel = signalLabel,
        )
      ms <= 115L ->
        HumanNetworkVerdict(
          mood = HealthMood.OPTIMO,
          headline = "Internet fluido y estable ($ms ms$stabilitySuffix)",
          recommendation = "Muy bueno para redes sociales, YouTube en HD, música y llamadas normales.",
          signalQualityLabel = signalLabel,
        )
      else ->
        HumanNetworkVerdict(
          mood = HealthMood.ATENCION,
          headline = "Respuesta algo lenta ($ms ms$stabilitySuffix)",
          recommendation = "Funciona para mensajes y lectura, pero puede dar tirones en juegos o videollamadas.",
          signalQualityLabel = signalLabel,
        )
    }
  }

  fun describeMagneticDetector(microTesla: Float): String =
    when {
      microTesla <= 0f -> "Sensor en espera"
      microTesla < 68f -> "Normal (solo el campo natural de la Tierra)"
      microTesla < 130f -> "Metal, cable eléctrico o imán cercano detectado"
      else -> "¡Imán o pieza metálica fuerte muy cerca del teléfono!"
    }

  fun describeAmbientLight(lux: Float?): String =
    when {
      lux == null -> "No integrado en este teléfono"
      lux < 25f -> "Habitación oscura / noche (${lux.toInt()} lux)"
      lux < 350f -> "Iluminación interior cómoda (${lux.toInt()} lux)"
      lux < 2000f -> "Ambiente muy iluminado (${lux.toInt()} lux)"
      else -> "Luz de día intensa / sol directo (${lux.toInt()} lux)"
    }

  fun describeSurfaceLevel(sensors: SensorsSnapshot): String =
    if (sensors.isSurfaceLevel) {
      "¡Superficie perfectamente recta y nivelada!"
    } else {
      "Inclina suavemente el teléfono hasta llevar la burbuja al círculo central"
    }

  fun describeCompassCalibration(accuracy: Int): String =
    when (accuracy) {
      SensorManager.SENSOR_STATUS_ACCURACY_HIGH -> "Precisión alta (orientación confiable)"
      SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM -> "Precisión buena (lista para orientarte)"
      else -> "Precisión baja: mueve el equipo dibujando un 8 en el aire para calibrar"
    }
}
