package com.nexttools.app.data.storage

import android.content.Context
import com.nexttools.app.domain.model.LocalAlertConfig
import com.nexttools.app.domain.model.ThemePreference
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/**
 * Almacén privado local (SharedPreferences MODE_PRIVATE) para alertas térmicas, cargador lento
 * y el interruptor de Modo 100 % Offline (cortafuegos interno).
 *
 * Mantiene un StateFlow reactivo en memoria como única fuente de verdad para evitar lecturas
 * repetidas en disco sobre el hilo principal y prevenir carreras entre la carga inicial y cambios del usuario.
 */
class AlertPreferencesRepository(context: Context) {

  private val appContext = context.applicationContext
  private val prefs by lazy { appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }

  private val stateLock = Any()
  private val userMutatedBeforeInitialLoad = AtomicBoolean(false)
  private val initialLoadCompleted = AtomicBoolean(false)

  private val _configFlow = MutableStateFlow(LocalAlertConfig())
  val configFlow: StateFlow<LocalAlertConfig> = _configFlow.asStateFlow()

  /** Lectura instantánea en RAM sin tocar disco (segura desde cualquier hilo). */
  val currentConfig: LocalAlertConfig
    get() = _configFlow.value

  /**
   * Hidrata la configuración desde disco en Dispatchers.IO sin pisar cambios hechos por el usuario
   * durante la ventana de arranque.
   */
  suspend fun ensureLoaded(): LocalAlertConfig =
    withContext(Dispatchers.IO) {
      if (initialLoadCompleted.get()) return@withContext _configFlow.value
      val diskConfig = loadConfig()
      synchronized(stateLock) {
        if (!userMutatedBeforeInitialLoad.get()) {
          _configFlow.value = diskConfig
        }
        initialLoadCompleted.set(true)
        _configFlow.value
      }
    }

  /**
   * Actualiza de forma síncrona y atómica el estado en RAM (sin tocar disco) para reflejar cambios
   * de apariencia en el mismo fotograma de la pulsación del usuario.
   */
  fun updateInMemory(transform: (LocalAlertConfig) -> LocalAlertConfig): LocalAlertConfig =
    synchronized(stateLock) {
      userMutatedBeforeInitialLoad.set(true)
      val next = sanitizeConfig(transform(_configFlow.value))
      _configFlow.value = next
      next
    }

  /**
   * Persiste una configuración previamente sanitizada fuera del hilo principal.
   */
  suspend fun persistToDisk(config: LocalAlertConfig) {
    withContext(Dispatchers.IO) { saveConfig(config) }
  }

  /**
   * Aplica una actualización atómica en memoria y la persiste en Dispatchers.IO.
   */
  suspend fun updateAndSave(transform: (LocalAlertConfig) -> LocalAlertConfig): LocalAlertConfig {
    val sanitized = updateInMemory(transform)
    persistToDisk(sanitized)
    return sanitized
  }

  fun loadConfig(): LocalAlertConfig {
    val enabled = prefs.getBoolean(KEY_ENABLED, true)
    val thermal = prefs.getFloat(KEY_THERMAL_C, 42.0f).coerceIn(MIN_THERMAL_C, MAX_THERMAL_C)
    val minWatts = prefs.getFloat(KEY_MIN_WATTS, 8.0f).coerceIn(MIN_CHARGER_W, MAX_CHARGER_W)
    val offlineMode = prefs.getBoolean(KEY_OFFLINE_MODE, false)
    val dynamicColor = prefs.getBoolean(KEY_DYNAMIC_COLOR, true)
    val themePreference = ThemePreference.fromStoredName(prefs.getString(KEY_THEME_PREFERENCE, null))
    return LocalAlertConfig(
      alertsEnabled = enabled,
      thermalThresholdCelsius = thermal,
      minChargerWattsThreshold = minWatts,
      offlineModeEnabled = offlineMode,
      dynamicColorEnabled = dynamicColor,
      themePreference = themePreference,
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
      .putString(KEY_THEME_PREFERENCE, sanitized.themePreference.name)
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
    private const val KEY_THEME_PREFERENCE = "theme_preference"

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
