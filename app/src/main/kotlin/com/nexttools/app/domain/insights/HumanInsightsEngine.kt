package com.nexttools.app.domain.insights

import android.hardware.SensorManager
import com.nexttools.app.domain.model.HardwareSnapshot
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
 * Motor que traduce métricas físicas crudas (mV, mA, MHz, dBm, µT, ms) en explicaciones humanas claras.
 */
object HumanInsightsEngine {

  /**
   * Evalúa integralmente el teléfono y calcula un puntaje de bienestar de 0 a 100 con consejos claros.
   */
  fun evaluateDevice(hw: HardwareSnapshot): HumanDeviceSummary {
    var score = 100

    // Penalizaciones suaves por temperatura de batería
    when {
      hw.batteryTempCelsius >= 43f -> score -= 25
      hw.batteryTempCelsius >= 39.5f -> score -= 10
    }

    // Penalizaciones por saturación de memoria RAM
    when {
      hw.ramUsagePercent >= 90f -> score -= 18
      hw.ramUsagePercent >= 80f -> score -= 8
    }

    // Penalizaciones por almacenamiento casi lleno
    when {
      hw.internalUsagePercent >= 92f -> score -= 20
      hw.internalUsagePercent >= 85f -> score -= 8
    }

    // Penalización leve por batería crítica sin cargador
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
    if (hw.batteryCharging) {
      return "Cargando (${hw.batteryChargeSource})"
    }
    val absMa = abs(hw.batteryCurrentMa)
    return when {
      absMa == 0 -> "En uso normal"
      absMa < 350 -> "Consumo ligero y eficiente"
      absMa < 800 -> "Consumo moderado"
      else -> "Consumo alto en este momento"
    }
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
   * Traduce la potencia Wi-Fi (dBm) y latencia (ms) a actividades cotidianas fáciles de entender.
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
      if (net.wifiFrequencyMhz > 0) {
        when {
          net.wifiRssiDbm >= -58 -> "Señal Wi-Fi excelente (muy cerca del router)"
          net.wifiRssiDbm >= -70 -> "Señal Wi-Fi buena y estable"
          else -> "Señal Wi-Fi débil (acércate más al router)"
        }
      } else {
        "Conectado por ${net.transportType}"
      }

    if (diagnostic == null) {
      return HumanNetworkVerdict(
        mood = HealthMood.OPTIMO,
        headline = "Conectado mediante ${net.transportType}",
        recommendation = "Toca 'Probar calidad de mi Internet' para medir si sirve para juegos, llamadas y video 4K.",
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

    val ms = diagnostic.averageLatencyMs
    return when {
      ms <= 45L ->
        HumanNetworkVerdict(
          mood = HealthMood.OPTIMO,
          headline = "Internet rápido e instantáneo ($ms ms)",
          recommendation = "Ideal para juegos online competitivos, videollamadas sin cortes y películas en 4K.",
          signalQualityLabel = signalLabel,
        )
      ms <= 115L ->
        HumanNetworkVerdict(
          mood = HealthMood.OPTIMO,
          headline = "Internet fluido y estable ($ms ms)",
          recommendation = "Muy bueno para redes sociales, YouTube en HD, música y llamadas normales.",
          signalQualityLabel = signalLabel,
        )
      else ->
        HumanNetworkVerdict(
          mood = HealthMood.ATENCION,
          headline = "Respuesta algo lenta ($ms ms)",
          recommendation = "Funciona para mensajes y lectura, pero puede dar tirones en juegos o videollamadas.",
          signalQualityLabel = signalLabel,
        )
    }
  }

  /**
   * Traduce los microteslas (µT) del magnetómetro a un detector cotidiano de metales/imanes.
   */
  fun describeMagneticDetector(microTesla: Float): String =
    when {
      microTesla <= 0f -> "Sensor en espera"
      microTesla < 68f -> "Normal (solo el campo natural de la Tierra)"
      microTesla < 130f -> "Metal, cable eléctrico o imán cercano detectado"
      else -> "¡Imán o pieza metálica fuerte muy cerca del teléfono!"
    }

  /**
   * Traduce los lux del sensor de luz a una referencia visual cotidiana.
   */
  fun describeAmbientLight(lux: Float?): String =
    when {
      lux == null -> "No integrado en este teléfono"
      lux < 25f -> "Habitación oscura / noche (${lux.toInt()} lux)"
      lux < 350f -> "Iluminación interior cómoda (${lux.toInt()} lux)"
      lux < 2000f -> "Ambiente muy iluminado (${lux.toInt()} lux)"
      else -> "Luz de día intensa / sol directo (${lux.toInt()} lux)"
    }

  /**
   * Explica el estado del nivel de burbuja para colgar cuadros o nivelar muebles.
   */
  fun describeSurfaceLevel(sensors: SensorsSnapshot): String =
    if (sensors.isSurfaceLevel) {
      "¡Superficie perfectamente recta y nivelada!"
    } else {
      "Inclina suavemente el teléfono hasta llevar la burbuja al círculo central"
    }

  /**
   * Traduce la precisión del magnetómetro a una guía clara de calibración para el usuario.
   */
  fun describeCompassCalibration(accuracy: Int): String =
    when (accuracy) {
      SensorManager.SENSOR_STATUS_ACCURACY_HIGH -> "Precisión alta (orientación confiable)"
      SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM -> "Precisión buena (lista para orientarte)"
      else -> "Precisión baja: mueve el equipo dibujando un 8 en el aire para calibrar"
    }
}
