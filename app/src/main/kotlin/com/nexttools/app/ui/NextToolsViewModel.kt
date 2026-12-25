package com.nexttools.app.ui

import android.app.Application
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nexttools.app.BuildConfig
import com.nexttools.app.NextToolsApplication
import com.nexttools.app.core.di.AppContainer
import com.nexttools.app.core.share.IncomingShareTarget
import com.nexttools.app.core.share.PendingSharePayload
import com.nexttools.app.domain.model.LocalAlertConfig
import com.nexttools.app.domain.model.ThemePreference
import com.nexttools.app.domain.update.AppUpdatePolicy
import com.nexttools.app.domain.update.AppUpdateState
import com.nexttools.app.service.ProactiveScheduler
import com.nexttools.app.ui.viewmodel.AppUpdateCoordinator
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Secciones principales de navegación de NextTools.
 */
enum class NextToolsTab(val label: String) {
  HARDWARE("Mi Equipo"),
  SENSORES("Herramientas"),
  RED("Internet"),
  ARCHIVOS("Historial"),
}

/**
 * Solicitud puntual para enfocar una sub-pestaña específica desde el buscador global superior.
 */
@Immutable
data class SubTabRequest(
  val tab: NextToolsTab,
  val subTab: Int,
  val nonce: Long,
)

/**
 * ViewModel ligero de navegación global, buscador rápido, Modo 100 % Offline y accesos directos.
 * Toda la lógica de dominio reside en ViewModels dedicados por pestaña (estándar Android UDF).
 */
class NextToolsViewModel(application: Application) : AndroidViewModel(application) {

  val container: AppContainer =
    (application as? NextToolsApplication)?.container ?: AppContainer(application)

  private val _selectedTab = MutableStateFlow(NextToolsTab.HARDWARE)
  val selectedTab: StateFlow<NextToolsTab> = _selectedTab.asStateFlow()

  private val _subTabRequest = MutableStateFlow<SubTabRequest?>(null)
  val subTabRequest: StateFlow<SubTabRequest?> = _subTabRequest.asStateFlow()

  private val _hardwareCheckModalOpen = MutableStateFlow(false)
  val hardwareCheckModalOpen: StateFlow<Boolean> = _hardwareCheckModalOpen.asStateFlow()

  private val _powerMonitorOpen = MutableStateFlow(false)
  val powerMonitorOpen: StateFlow<Boolean> = _powerMonitorOpen.asStateFlow()

  private val _pendingSharePayload = MutableStateFlow<PendingSharePayload?>(null)
  val pendingSharePayload: StateFlow<PendingSharePayload?> = _pendingSharePayload.asStateFlow()

  private val _statusBanner = MutableStateFlow<String?>(null)
  val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

  private val _isStartupReady = MutableStateFlow(false)

  /**
   * Indica que las preferencias iniciales (como Material 3 Dynamic Color y Modo Offline)
   * finalizaron su carga en Dispatchers.IO y la interfaz está lista para despedir el SplashScreen.
   */
  val isStartupReady: StateFlow<Boolean> = _isStartupReady.asStateFlow()

  val alertConfig: StateFlow<LocalAlertConfig> = container.alertPreferencesRepository.configFlow

  private val appUpdateCoordinator =
    AppUpdateCoordinator(getApplication(), viewModelScope, container.appUpdateBackend)
  val appUpdateState: StateFlow<AppUpdateState> = appUpdateCoordinator.state

  init {
    viewModelScope.launch {
      val loaded =
        try {
          val cfg = container.alertPreferencesRepository.ensureLoaded()
          ProactiveScheduler.syncSchedules(getApplication(), cfg)
          cfg
        } finally {
          _isStartupReady.value = true
        }
      scheduleDeferredAutoUpdateCheck(loaded)
    }
  }

  private fun scheduleDeferredAutoUpdateCheck(config: LocalAlertConfig) {
    val shouldCheck =
      AppUpdatePolicy.shouldRunAutoCheckOnLaunch(
        selfUpdaterEnabled = BuildConfig.SELF_UPDATER_ENABLED && container.appUpdateBackend.isSupportedInBuild,
        autoCheckEnabled = config.autoCheckUpdatesOnLaunch,
        offlineModeEnabled = config.offlineModeEnabled,
        storeOrigin = appUpdateState.value.storeOrigin,
        lastCheckMs = config.lastUpdateCheckMs,
        nowMs = System.currentTimeMillis(),
      )
    if (!shouldCheck) return
    viewModelScope.launch {
      delay(AUTO_UPDATE_STARTUP_DELAY_MS)
      val current = alertConfig.value
      if (!current.offlineModeEnabled && current.autoCheckUpdatesOnLaunch) {
        checkForUpdates(manual = false)
      }
    }
  }

  fun selectTab(tab: NextToolsTab) {
    if (_selectedTab.value != tab) {
      _selectedTab.value = tab
    }
  }

  fun navigateToTool(
    tab: NextToolsTab,
    subTab: Int,
    opensHardwareCheck: Boolean = false,
    opensPowerMonitor: Boolean = false,
  ) {
    setPowerMonitorOpen(opensPowerMonitor)
    setHardwareCheckModalOpen(opensHardwareCheck)
    _selectedTab.value = tab
    _subTabRequest.value = SubTabRequest(tab = tab, subTab = subTab, nonce = System.nanoTime())
  }

  fun setHardwareCheckModalOpen(open: Boolean) {
    _hardwareCheckModalOpen.value = open
  }

  fun setPowerMonitorOpen(open: Boolean) {
    _powerMonitorOpen.value = open
  }

  /** Registra una carga útil entrante de la hoja de compartir y navega a la herramienta exacta. */
  fun submitIncomingShare(payload: PendingSharePayload) {
    _pendingSharePayload.value = payload
    val route =
      when (payload.target) {
        IncomingShareTarget.PHOTO_EXIF -> ROUTE_SHARE_PHOTO
        IncomingShareTarget.PDF_TOOLBOX -> ROUTE_SHARE_PDF
        IncomingShareTarget.APK_ARCHIVE -> ROUTE_SHARE_APK
        IncomingShareTarget.VAULT_OPEN_MESSAGE -> ROUTE_SHARE_VAULT
        IncomingShareTarget.QR_TEXT_REVIEW -> ROUTE_SHARE_QR
      }
    applyLaunchShortcut(route)
  }

  /** Libera la carga útil únicamente si coincide su identificador (`nonce`), evitando descartar una más nueva. */
  fun consumePendingShare(nonce: Long) {
    if (_pendingSharePayload.value?.nonce == nonce) {
      _pendingSharePayload.value = null
    }
  }

  fun showBannerMessage(message: String) {
    _statusBanner.value = message
  }

  fun clearBanner() {
    _statusBanner.value = null
  }

  fun updateAlertConfig(newConfig: LocalAlertConfig) {
    if (container.alertPreferencesRepository.currentConfig == newConfig) return
    val sanitized = container.alertPreferencesRepository.updateInMemory { newConfig }
    ProactiveScheduler.syncSchedules(getApplication(), sanitized)
    viewModelScope.launch { container.alertPreferencesRepository.persistToDisk(sanitized) }
  }

  /**
   * Persiste los cambios emitidos por [com.nexttools.app.ui.theme.ThemeStateHolder]:
   * actualiza RAM síncronamente en el mismo frame y escribe en SharedPreferences sobre Dispatchers.IO.
   */
  fun persistThemeSettings(preference: ThemePreference, dynamicColorEnabled: Boolean) {
    val sanitized =
      container.alertPreferencesRepository.updateInMemory {
        it.copy(themePreference = preference, dynamicColorEnabled = dynamicColorEnabled)
      }
    viewModelScope.launch { container.alertPreferencesRepository.persistToDisk(sanitized) }
  }

  /** Persiste el interruptor de negro puro AMOLED (#000000) actualizando RAM al instante y disco en IO. */
  fun persistAmoledBlackEnabled(enabled: Boolean) {
    val sanitized =
      container.alertPreferencesRepository.updateInMemory {
        it.copy(amoledBlackEnabled = enabled)
      }
    viewModelScope.launch { container.alertPreferencesRepository.persistToDisk(sanitized) }
  }

  fun setThemePreference(preference: ThemePreference) {
    persistThemeSettings(preference, alertConfig.value.dynamicColorEnabled)
  }

  fun cycleThemePreference() {
    val next = alertConfig.value.themePreference.next()
    setThemePreference(next)
    notifyThemeSwitched(next)
  }

  fun notifyThemeSwitched(preference: ThemePreference) {
    showBannerMessage("Tema cambiado a: ${preference.label}")
  }

  fun toggleOfflineMode(enabled: Boolean) {
    viewModelScope.launch {
      container.alertPreferencesRepository.updateAndSave { it.copy(offlineModeEnabled = enabled) }
    }
    if (enabled) {
      appUpdateCoordinator.cancelActiveOperations()
      container.taskOrchestrator.cancelLane(com.nexttools.app.core.execution.TaskLane.NETWORK)
      showBannerMessage("Modo 100 % Offline activado: ninguna acción saldrá a Internet.")
    } else {
      showBannerMessage("Modo Offline desactivado: pruebas manuales de red habilitadas.")
    }
  }

  fun checkForUpdates(manual: Boolean = true) {
    val cfg = alertConfig.value
    appUpdateCoordinator.checkForUpdates(
      manual = manual,
      offlineModeEnabled = cfg.offlineModeEnabled,
      cachedEtag = cfg.lastUpdateEtag,
      onCheckRecorded = { timestampMs, etag ->
        val updated =
          container.alertPreferencesRepository.updateInMemory {
            it.copy(lastUpdateCheckMs = timestampMs, lastUpdateEtag = etag)
          }
        viewModelScope.launch { container.alertPreferencesRepository.persistToDisk(updated) }
      },
      onNotify = ::showBannerMessage,
    )
  }

  fun downloadAndInstallUpdate() {
    appUpdateCoordinator.downloadAndInstall(
      offlineModeEnabled = alertConfig.value.offlineModeEnabled,
      onNotify = ::showBannerMessage,
    )
  }

  fun openUnknownSourcesForUpdate() = appUpdateCoordinator.openUnknownSourcesSettings(::showBannerMessage)

  fun openUpdateDownloadInBrowser() = appUpdateCoordinator.openDownloadInBrowser(::showBannerMessage)

  fun refreshUpdateInstallPermission() = appUpdateCoordinator.refreshInstallPermission()

  fun toggleAutoCheckUpdates(enabled: Boolean) {
    val updated =
      container.alertPreferencesRepository.updateInMemory {
        it.copy(autoCheckUpdatesOnLaunch = enabled)
      }
    viewModelScope.launch { container.alertPreferencesRepository.persistToDisk(updated) }
    showBannerMessage(
      if (enabled) "Aviso de actualizaciones activado: revisará 1 vez al día si no estás en Modo Offline."
      else "Aviso automático desactivado: NextTools solo buscará actualizaciones cuando tú lo toques.",
    )
  }

  fun triggerSoftHaptic() {
    runCatching {
      val app = getApplication<Application>()
      val vibrator =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
          (app.getSystemService(Application.VIBRATOR_MANAGER_SERVICE) as VibratorManager)
            .defaultVibrator
        } else {
          @Suppress("DEPRECATION")
          app.getSystemService(Application.VIBRATOR_SERVICE) as Vibrator
        }
      vibrator.vibrate(VibrationEffect.createOneShot(25L, VibrationEffect.DEFAULT_AMPLITUDE))
    }
  }

  /**
   * Resuelve accesos directos nativos (App Shortcuts) y rutas profundas de notificaciones sin disparar
   * actuadores físicos sin confirmación para impedir abusos desde Intents externos (OWASP MASVS-PLATFORM).
   */
  fun applyLaunchShortcut(shortcutAction: String?) {
    when (sanitizeLaunchShortcut(shortcutAction)) {
      SHORTCUT_FLASHLIGHT_SOS -> {
        navigateToTool(NextToolsTab.SENSORES, subTab = 0)
        showBannerMessage("Acceso rápido: toca SOS para activar la señal luminosa.")
      }
      SHORTCUT_HARDWARE_CHECK ->
        navigateToTool(NextToolsTab.HARDWARE, subTab = 0, opensHardwareCheck = true)
      SHORTCUT_POWER_MONITOR ->
        navigateToTool(NextToolsTab.HARDWARE, subTab = 0, opensPowerMonitor = true)
      SHORTCUT_NETWORK_TEST -> navigateToTool(NextToolsTab.RED, subTab = 1)
      SHORTCUT_SOUND_METER -> navigateToTool(NextToolsTab.SENSORES, subTab = 0)
      SHORTCUT_QR_SCANNER -> navigateToTool(NextToolsTab.SENSORES, subTab = 1)
      SHORTCUT_FIREWALL -> navigateToTool(NextToolsTab.RED, subTab = 3)
      ROUTE_NOTIF_HEALTH -> navigateToTool(NextToolsTab.HARDWARE, subTab = 0)
      ROUTE_NOTIF_SECURITY_SHIELD -> navigateToTool(NextToolsTab.HARDWARE, subTab = 1)
      ROUTE_NOTIF_MAINTENANCE -> navigateToTool(NextToolsTab.HARDWARE, subTab = 2)
      ROUTE_NOTIF_NETWORK_STATUS -> navigateToTool(NextToolsTab.RED, subTab = 0)
      ROUTE_NOTIF_NETWORK_LAN -> navigateToTool(NextToolsTab.RED, subTab = 2)
      ROUTE_NOTIF_RECORDS -> navigateToTool(NextToolsTab.ARCHIVOS, subTab = 0)
      ROUTE_SHARE_PHOTO -> {
        navigateToTool(NextToolsTab.SENSORES, subTab = 0)
        showBannerMessage("Imagen recibida: analizando metadatos en «Privacidad de Fotos».")
      }
      ROUTE_SHARE_PDF -> {
        navigateToTool(NextToolsTab.SENSORES, subTab = 0)
        showBannerMessage("PDF recibido: abriendo visor local y auditoría de metadatos.")
      }
      ROUTE_SHARE_APK -> {
        navigateToTool(NextToolsTab.HARDWARE, subTab = 1)
        showBannerMessage("Instalador APK recibido: analizando permisos, firmas y rastreadores sin instalarlo.")
      }
      ROUTE_SHARE_VAULT -> {
        navigateToTool(NextToolsTab.SENSORES, subTab = 0)
        showBannerMessage("Mensaje cifrado detectado: precargado en «Claves y Mensajes».")
      }
      ROUTE_SHARE_QR -> {
        navigateToTool(NextToolsTab.SENSORES, subTab = 1)
        showBannerMessage("Texto o enlace recibido: revisando su seguridad en el escáner QR.")
      }
    }
  }

  override fun onCleared() {
    container.releaseActiveHardwareResources(preserveStorageWrites = true)
  }

  companion object {
    private const val AUTO_UPDATE_STARTUP_DELAY_MS = 2_800L
    const val EXTRA_SHORTCUT_ACTION = "com.nexttools.app.SHORTCUT_ACTION"
    const val SHORTCUT_FLASHLIGHT_SOS = "shortcut_flashlight_sos"
    const val SHORTCUT_HARDWARE_CHECK = "shortcut_hardware_check"
    const val SHORTCUT_POWER_MONITOR = "shortcut_power_monitor"
    const val SHORTCUT_NETWORK_TEST = "shortcut_network_test"
    const val SHORTCUT_SOUND_METER = "shortcut_sound_meter"
    const val SHORTCUT_QR_SCANNER = "shortcut_qr_scanner"
    const val SHORTCUT_FIREWALL = "shortcut_firewall"

    // Rutas de navegación profunda al pulsar una notificación nativa de NextTools
    const val ROUTE_NOTIF_HEALTH = "notif_route_health"
    const val ROUTE_NOTIF_SECURITY_SHIELD = "notif_route_security_shield"
    const val ROUTE_NOTIF_MAINTENANCE = "notif_route_maintenance"
    const val ROUTE_NOTIF_NETWORK_STATUS = "notif_route_network_status"
    const val ROUTE_NOTIF_NETWORK_LAN = "notif_route_network_lan"
    const val ROUTE_NOTIF_RECORDS = "notif_route_records"

    // Rutas de navegación desde Compartir y "Abrir con..." de Android (ACTION_SEND / ACTION_VIEW)
    const val ROUTE_SHARE_PHOTO = "share_route_photo"
    const val ROUTE_SHARE_PDF = "share_route_pdf"
    const val ROUTE_SHARE_APK = "share_route_apk"
    const val ROUTE_SHARE_VAULT = "share_route_vault"
    const val ROUTE_SHARE_QR = "share_route_qr"

    val ALLOWED_LAUNCH_SHORTCUTS: Set<String> =
      setOf(
        SHORTCUT_FLASHLIGHT_SOS,
        SHORTCUT_HARDWARE_CHECK,
        SHORTCUT_POWER_MONITOR,
        SHORTCUT_NETWORK_TEST,
        SHORTCUT_SOUND_METER,
        SHORTCUT_QR_SCANNER,
        SHORTCUT_FIREWALL,
        ROUTE_NOTIF_HEALTH,
        ROUTE_NOTIF_SECURITY_SHIELD,
        ROUTE_NOTIF_MAINTENANCE,
        ROUTE_NOTIF_NETWORK_STATUS,
        ROUTE_NOTIF_NETWORK_LAN,
        ROUTE_NOTIF_RECORDS,
        ROUTE_SHARE_PHOTO,
        ROUTE_SHARE_PDF,
        ROUTE_SHARE_APK,
        ROUTE_SHARE_VAULT,
        ROUTE_SHARE_QR,
      )

    /**
     * Valida contra lista blanca estricta el extra de acceso directo proveniente de un [android.content.Intent]
     * externo para descartar valores manipulados o fuera de contrato.
     */
    fun sanitizeLaunchShortcut(rawAction: String?): String? {
      val trimmed = rawAction?.trim().orEmpty()
      return if (trimmed in ALLOWED_LAUNCH_SHORTCUTS) trimmed else null
    }
  }
}
