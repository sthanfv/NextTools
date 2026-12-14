package com.nexttools.app.data.storage

import android.content.Context
import com.nexttools.app.domain.model.LocalAlertConfig

/**
 * Almacén privado local (SharedPreferences MODE_PRIVATE) para alertas térmicas, cargador lento
 * y el interruptor de Modo 100 % Offline (cortafuegos interno).
 */
class AlertPreferencesRepository(context: Context) {

  private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

  fun loadConfig(): LocalAlertConfig {
    val enabled = prefs.getBoolean(KEY_ENABLED, true)
    val thermal = prefs.getFloat(KEY_THERMAL_C, 42.0f).coerceIn(MIN_THERMAL_C, MAX_THERMAL_C)
    val minWatts = prefs.getFloat(KEY_MIN_WATTS, 8.0f).coerceIn(MIN_CHARGER_W, MAX_CHARGER_W)
    val offlineMode = prefs.getBoolean(KEY_OFFLINE_MODE, false)
    val dynamicColor = prefs.getBoolean(KEY_DYNAMIC_COLOR, true)
    return LocalAlertConfig(
      alertsEnabled = enabled,
      thermalThresholdCelsius = thermal,
      minChargerWattsThreshold = minWatts,
      offlineModeEnabled = offlineMode,
      dynamicColorEnabled = dynamicColor,
    )
  }

  fun saveConfig(config: LocalAlertConfig): LocalAlertConfig {
    val sanitized = sanitizeConfig(config)
    prefs
      .edit()
      .putBoolean(KEY_ENABLED, sanitized.alertsEnabled)
      .putFloat(KEY_THERMAL_C, sanitized.thermalThresholdCelsius)
      .putFloat(KEY_MIN_WATTS, sanitized.minChargerWattsThreshold)
      .putBoolean(KEY_OFFLINE_MODE, sanitized.offlineModeEnabled)
      .putBoolean(KEY_DYNAMIC_COLOR, sanitized.dynamicColorEnabled)
      .apply()
    return sanitized
  }

  companion object {
    private const val PREFS_NAME = "nexttools_local_alerts"
    private const val KEY_ENABLED = "alerts_enabled"
    private const val KEY_THERMAL_C = "thermal_threshold_c"
    private const val KEY_MIN_WATTS = "min_charger_watts"
    private const val KEY_OFFLINE_MODE = "offline_mode_enabled"
    private const val KEY_DYNAMIC_COLOR = "dynamic_color_enabled"

    const val MIN_THERMAL_C = 36.0f
    const val MAX_THERMAL_C = 50.0f
    const val MIN_CHARGER_W = 3.0f
    const val MAX_CHARGER_W = 30.0f

    /**
     * Acota los umbrales de alertas locales a rangos físicamente seguros y útiles.
     */
    fun sanitizeConfig(config: LocalAlertConfig): LocalAlertConfig =
      config.copy(
        thermalThresholdCelsius = config.thermalThresholdCelsius.coerceIn(MIN_THERMAL_C, MAX_THERMAL_C),
        minChargerWattsThreshold = config.minChargerWattsThreshold.coerceIn(MIN_CHARGER_W, MAX_CHARGER_W),
      )
  }
}
