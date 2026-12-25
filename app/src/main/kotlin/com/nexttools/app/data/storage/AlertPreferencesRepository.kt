package com.nexttools.app.data.storage

import android.content.Context
import androidx.core.content.edit
import com.nexttools.app.domain.model.LocalAlertConfig
import com.nexttools.app.domain.model.ThemePreference
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Almacén privado local (`SharedPreferences MODE_PRIVATE`) para alertas térmicas, cargador lento
 * y el interruptor de Modo 100 % Offline (cortafuegos interno).
 *
 * - Si el usuario modifica una preferencia antes de concluir la hidratación inicial, dicha
 *   transformación se reaplica sobre la configuración leída de disco para no perder preferencias previas.
 * - Serializa escrituras a disco con [Mutex] escribiendo siempre la versión más reciente en memoria.
 */
class AlertPreferencesRepository(context: Context) {

  private val appContext = context.applicationContext
  private val prefs by lazy { appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }

  private val stateLock = Any()
  private val diskWriteMutex = Mutex()
  private val pendingPreLoadTransforms = mutableListOf<(LocalAlertConfig) -> LocalAlertConfig>()
  private val initialLoadCompleted = AtomicBoolean(false)

  private val _configFlow = MutableStateFlow(LocalAlertConfig())
  val configFlow: StateFlow<LocalAlertConfig> = _configFlow.asStateFlow()

  /** Lectura instantánea en RAM sin tocar disco (segura desde cualquier hilo). */
  val currentConfig: LocalAlertConfig
    get() = _configFlow.value

  /**
   * Hidrata la configuración desde disco en `Dispatchers.IO` preservando y fusionando cualquier
   * cambio realizado por el usuario durante la ventana de arranque.
   */
  suspend fun ensureLoaded(): LocalAlertConfig =
    withContext(Dispatchers.IO) {
      if (initialLoadCompleted.get()) return@withContext _configFlow.value
      val diskConfig = loadConfig()
      val merged =
        synchronized(stateLock) {
          var resolved = diskConfig
          for (transform in pendingPreLoadTransforms) {
            resolved = sanitizeConfig(transform(resolved))
          }
          val hadPending = pendingPreLoadTransforms.isNotEmpty()
          pendingPreLoadTransforms.clear()
          _configFlow.value = resolved
          initialLoadCompleted.set(true)
          resolved to hadPending
        }
      if (merged.second) {
        persistLatestToDisk()
      }
      merged.first
    }

  /**
   * Actualiza de forma síncrona y atómica el estado en RAM (sin tocar disco) para reflejar cambios
   * de apariencia en el mismo fotograma de la pulsación del usuario.
   */
  fun updateInMemory(transform: (LocalAlertConfig) -> LocalAlertConfig): LocalAlertConfig =
    synchronized(stateLock) {
      if (!initialLoadCompleted.get()) {
        pendingPreLoadTransforms.add(transform)
      }
      val next = sanitizeConfig(transform(_configFlow.value))
      _configFlow.value = next
      next
    }

  /**
   * Persiste en orden estricto la última configuración vigente fuera del hilo principal.
   */
  suspend fun persistToDisk(@Suppress("UNUSED_PARAMETER") config: LocalAlertConfig) {
    persistLatestToDisk()
  }

  /**
   * Aplica una actualización atómica en memoria y la persiste serializadamente en `Dispatchers.IO`.
   */
  suspend fun updateAndSave(transform: (LocalAlertConfig) -> LocalAlertConfig): LocalAlertConfig {
    val sanitized = updateInMemory(transform)
    persistLatestToDisk()
    return sanitized
  }

  private suspend fun persistLatestToDisk() {
    diskWriteMutex.withLock {
      val latest = synchronized(stateLock) { _configFlow.value }
      withContext(Dispatchers.IO) { saveConfig(latest) }
    }
  }

  fun loadConfig(): LocalAlertConfig {
    val enabled = prefs.getBoolean(KEY_ENABLED, true)
    val thermal = prefs.getFloat(KEY_THERMAL_C, 42.0f).coerceIn(MIN_THERMAL_C, MAX_THERMAL_C)
    val minWatts = prefs.getFloat(KEY_MIN_WATTS, 8.0f).coerceIn(MIN_CHARGER_W, MAX_CHARGER_W)
    val offlineMode = prefs.getBoolean(KEY_OFFLINE_MODE, false)
    val dynamicColor = prefs.getBoolean(KEY_DYNAMIC_COLOR, true)
    val themePreference = ThemePreference.fromStoredName(prefs.getString(KEY_THEME_PREFERENCE, null))
    val proactiveWifi = prefs.getBoolean(KEY_PROACTIVE_WIFI, false)
    val proactiveWifiKnown = prefs.getBoolean(KEY_PROACTIVE_WIFI_KNOWN, false)
    val proactiveHealth = prefs.getBoolean(KEY_PROACTIVE_HEALTH, false)
    val amoledBlack = prefs.getBoolean(KEY_AMOLED_BLACK, false)
    val smartChargeEnabled = prefs.getBoolean(KEY_SMART_CHARGE_ENABLED, false)
    val smartChargeTarget = prefs.getInt(KEY_SMART_CHARGE_TARGET, DEFAULT_SMART_CHARGE_PCT)
      .coerceIn(MIN_SMART_CHARGE_PCT, MAX_SMART_CHARGE_PCT)
    val autoCheckUpdates = prefs.getBoolean(KEY_AUTO_CHECK_UPDATES, false)
    val lastUpdateCheckMs = prefs.getLong(KEY_LAST_UPDATE_CHECK_MS, 0L).coerceAtLeast(0L)
    val lastUpdateEtag = prefs.getString(KEY_LAST_UPDATE_ETAG, "").orEmpty()
    return LocalAlertConfig(
      alertsEnabled = enabled,
      thermalThresholdCelsius = thermal,
      minChargerWattsThreshold = minWatts,
      offlineModeEnabled = offlineMode,
      dynamicColorEnabled = dynamicColor,
      themePreference = themePreference,
      proactiveWifiCheckEnabled = proactiveWifi,
      proactiveWifiPromptKnownNetworks = proactiveWifiKnown,
      proactiveHealthCheckEnabled = proactiveHealth,
      amoledBlackEnabled = amoledBlack,
      smartChargeAlertEnabled = smartChargeEnabled,
      smartChargeTargetPercent = smartChargeTarget,
      autoCheckUpdatesOnLaunch = autoCheckUpdates,
      lastUpdateCheckMs = lastUpdateCheckMs,
      lastUpdateEtag = lastUpdateEtag,
    )
  }

  fun saveConfig(config: LocalAlertConfig): LocalAlertConfig {
    val sanitized = sanitizeConfig(config)
    prefs.edit {
      putBoolean(KEY_ENABLED, sanitized.alertsEnabled)
      putFloat(KEY_THERMAL_C, sanitized.thermalThresholdCelsius)
      putFloat(KEY_MIN_WATTS, sanitized.minChargerWattsThreshold)
      putBoolean(KEY_OFFLINE_MODE, sanitized.offlineModeEnabled)
      putBoolean(KEY_DYNAMIC_COLOR, sanitized.dynamicColorEnabled)
      putString(KEY_THEME_PREFERENCE, sanitized.themePreference.name)
      putBoolean(KEY_PROACTIVE_WIFI, sanitized.proactiveWifiCheckEnabled)
      putBoolean(KEY_PROACTIVE_WIFI_KNOWN, sanitized.proactiveWifiPromptKnownNetworks)
      putBoolean(KEY_PROACTIVE_HEALTH, sanitized.proactiveHealthCheckEnabled)
      putBoolean(KEY_AMOLED_BLACK, sanitized.amoledBlackEnabled)
      putBoolean(KEY_SMART_CHARGE_ENABLED, sanitized.smartChargeAlertEnabled)
      putInt(KEY_SMART_CHARGE_TARGET, sanitized.smartChargeTargetPercent)
      putBoolean(KEY_AUTO_CHECK_UPDATES, sanitized.autoCheckUpdatesOnLaunch)
      putLong(KEY_LAST_UPDATE_CHECK_MS, sanitized.lastUpdateCheckMs)
      putString(KEY_LAST_UPDATE_ETAG, sanitized.lastUpdateEtag)
    }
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
    private const val KEY_PROACTIVE_WIFI = "proactive_wifi_check_enabled"
    private const val KEY_PROACTIVE_WIFI_KNOWN = "proactive_wifi_prompt_known_networks"
    private const val KEY_PROACTIVE_HEALTH = "proactive_health_check_enabled"
    private const val KEY_AMOLED_BLACK = "amoled_black_enabled"
    private const val KEY_SMART_CHARGE_ENABLED = "smart_charge_alert_enabled"
    private const val KEY_SMART_CHARGE_TARGET = "smart_charge_target_percent"
    private const val KEY_AUTO_CHECK_UPDATES = "auto_check_updates_on_launch"
    private const val KEY_LAST_UPDATE_CHECK_MS = "last_update_check_ms"
    private const val KEY_LAST_UPDATE_ETAG = "last_update_etag"

    const val MIN_THERMAL_C = 36.0f
    const val MAX_THERMAL_C = 50.0f
    const val MIN_CHARGER_W = 3.0f
    const val MAX_CHARGER_W = 30.0f
    const val MIN_SMART_CHARGE_PCT = 75
    const val MAX_SMART_CHARGE_PCT = 95
    const val DEFAULT_SMART_CHARGE_PCT = 80

    fun sanitizeConfig(config: LocalAlertConfig): LocalAlertConfig =
      config.copy(
        thermalThresholdCelsius = config.thermalThresholdCelsius.coerceIn(MIN_THERMAL_C, MAX_THERMAL_C),
        minChargerWattsThreshold = config.minChargerWattsThreshold.coerceIn(MIN_CHARGER_W, MAX_CHARGER_W),
        smartChargeTargetPercent = config.smartChargeTargetPercent.coerceIn(MIN_SMART_CHARGE_PCT, MAX_SMART_CHARGE_PCT),
      )
  }
}
