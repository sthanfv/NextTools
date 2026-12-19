package com.nexttools.app.core.resilience

import androidx.compose.runtime.Immutable
import java.util.Locale

/**
 * Grupo de sensores físicos o virtuales del teléfono presentado en español cotidiano.
 */
@Immutable
data class SensorInventoryGroup(
  val title: String,
  val explanation: String,
  val chips: List<String>,
)

/**
 * Clasificador puro (100 % testeable en JVM) para agrupar y explicar el inventario completo
 * de sensores reportados por Android (`SensorManager.getSensorList(TYPE_ALL)`), evitando
 * listas técnicas crudas sin explicación para el usuario.
 */
object SensorInventoryCatalog {

  private val movementKeywords =
    listOf(
      "accel",
      "gyro",
      "gravity",
      "linear",
      "rotation",
      "tilt",
      "step",
      "pedometer",
      "motion",
      "stationary",
      "smd",
      "pickup",
      "gesture",
      "shake",
      "flip",
      "glanc",
      "wrist",
      "tap",
      "icm",
      "bmi",
      "lsm",
    )

  private val magneticKeywords =
    listOf(
      "magnet",
      "compass",
      "orient",
      "ak09",
      "akm",
      "mmc",
      "qmc",
      "yas",
      "geomag",
    )

  private val environmentKeywords =
    listOf(
      "light",
      "als",
      "lux",
      "prox",
      "pressure",
      "baro",
      "temp",
      "humid",
      "rgb",
      "flicker",
      "color",
      "cct",
      "rohm",
      "tcs",
      "stk",
      "bh17",
    )

  private val radioAndSystemKeywords =
    listOf(
      "sar",
      "adux",
      "sx93",
      "hall",
      "hinge",
      "fold",
      "pocket",
      "nonui",
      "palm",
      "heart",
      "spo2",
      "pose",
      "device_orient",
    )

  /**
   * Agrupa todos los chips/sensores detectados en categorías comprensibles con su explicación.
   */
  fun groupChips(rawChips: List<String>): List<SensorInventoryGroup> {
    if (rawChips.isEmpty()) return emptyList()
    val movement = mutableListOf<String>()
    val magnetic = mutableListOf<String>()
    val environment = mutableListOf<String>()
    val systemAndSafety = mutableListOf<String>()
    val other = mutableListOf<String>()

    rawChips.forEach { chip ->
      val lower = chip.lowercase(Locale.ROOT)
      when {
        magneticKeywords.any { lower.contains(it) } -> magnetic.add(chip)
        environmentKeywords.any { lower.contains(it) } -> environment.add(chip)
        radioAndSystemKeywords.any { lower.contains(it) } -> systemAndSafety.add(chip)
        movementKeywords.any { lower.contains(it) } -> movement.add(chip)
        else -> other.add(chip)
      }
    }

    return buildList {
      if (movement.isNotEmpty()) {
        add(
          SensorInventoryGroup(
            title = "Movimiento, pasos y giro",
            explanation = "Detectan inclinación, giros, pasos y sacudidas para rotar la pantalla, nivel y juegos.",
            chips = movement,
          ),
        )
      }
      if (magnetic.isNotEmpty()) {
        add(
          SensorInventoryGroup(
            title = "Brújula y magnetismo",
            explanation = "Miden el campo magnético terrestre para orientar mapas, brújula 3D y detectar metales.",
            chips = magnetic,
          ),
        )
      }
      if (environment.isNotEmpty()) {
        add(
          SensorInventoryGroup(
            title = "Luz, proximidad y entorno",
            explanation = "Ajustan el brillo automático, apagan la pantalla en llamadas o miden presión atmosférica.",
            chips = environment,
          ),
        )
      }
      if (systemAndSafety.isNotEmpty()) {
        add(
          SensorInventoryGroup(
            title = "Bolsillo, funda y señal (SAR)",
            explanation = "Evitan toques accidentales en el bolsillo, detectan fundas y regulan la potencia de antena.",
            chips = systemAndSafety,
          ),
        )
      }
      if (other.isNotEmpty()) {
        add(
          SensorInventoryGroup(
            title = "Ayudantes internos del fabricante",
            explanation = "Sensores virtuales del procesador para ahorrar batería y coordinar gestos del sistema.",
            chips = other,
          ),
        )
      }
    }
  }
}
