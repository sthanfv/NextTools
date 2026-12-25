package com.nexttools.app.ui.viewmodel

import android.content.Context
import androidx.compose.runtime.Immutable
import com.nexttools.app.BuildConfig
import com.nexttools.app.data.update.AppUpdateBackend
import com.nexttools.app.domain.model.ExternalApkAuditSummary
import com.nexttools.app.domain.update.AppUpdateCheckOutcome
import com.nexttools.app.domain.update.AppUpdatePhase
import com.nexttools.app.domain.update.AppUpdatePolicy
import com.nexttools.app.domain.update.AppUpdateState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Agrupa el estado y las acciones del verificador de actualizaciones para la interfaz sin prop-drilling. */
@Immutable
data class AppUpdateBindings(
  val state: AppUpdateState = AppUpdateState(),
  val autoCheckEnabled: Boolean = false,
  val offlineModeEnabled: Boolean = false,
  val onCheckForUpdates: () -> Unit = {},
  val onDownloadAndInstall: () -> Unit = {},
  val onOpenUnknownSources: () -> Unit = {},
  val onOpenInBrowser: () -> Unit = {},
  val onToggleAutoCheck: (Boolean) -> Unit = {},
  val onRefreshPermission: () -> Unit = {},
)

/**
 * Coordinador reactivo de actualizaciones bajo demanda para NextTools.
 * Respeta el Modo 100 % Offline, evita consultas simultáneas y verifica firma X.509 + SHA-256 antes de instalar.
 */
class AppUpdateCoordinator(
  private val appContext: Context,
  private val scope: CoroutineScope,
  private val backend: AppUpdateBackend,
) {

  private val _state =
    MutableStateFlow(
      AppUpdateState(
        isSupportedInBuild = BuildConfig.SELF_UPDATER_ENABLED && backend.isSupportedInBuild,
        storeOrigin = backend.detectInstallerOrigin(),
        canInstallDirectly = backend.canInstallDirectly(),
      ),
    )
  val state: StateFlow<AppUpdateState> = _state.asStateFlow()

  private var activeJob: Job? = null
  private var verifiedSummary: ExternalApkAuditSummary? = null

  /** Actualiza si el usuario ya activó «Instalar aplicaciones desconocidas» al regresar desde Ajustes. */
  fun refreshInstallPermission() {
    if (!_state.value.isSupportedInBuild) return
    _state.update {
      it.copy(
        canInstallDirectly = backend.canInstallDirectly(),
        storeOrigin = backend.detectInstallerOrigin(),
      )
    }
  }

  /** Consulta si existe una nueva versión oficial en GitHub sin descargar nada automáticamente. */
  fun checkForUpdates(
    manual: Boolean,
    offlineModeEnabled: Boolean,
    cachedEtag: String,
    onCheckRecorded: (timestampMs: Long, etag: String) -> Unit,
    onNotify: (String) -> Unit,
  ) {
    if (!_state.value.isSupportedInBuild) return
    if (activeJob?.isActive == true) {
      if (manual) onNotify("Ya estamos comprobando si hay una versión nueva.")
      return
    }
    if (offlineModeEnabled) {
      if (manual) {
        val msg = "Modo 100 % Offline activo: desactívalo un momento para buscar actualizaciones."
        _state.update { it.copy(phase = AppUpdatePhase.ERROR, statusMessage = msg) }
        onNotify(msg)
      }
      return
    }
    activeJob =
      scope.launch {
        verifiedSummary = null
        _state.update {
          it.copy(
            phase = AppUpdatePhase.CHECKING,
            downloadProgressPercent = 0,
            statusMessage = "Comprobando si hay una versión más nueva…",
            canInstallDirectly = backend.canInstallDirectly(),
            storeOrigin = backend.detectInstallerOrigin(),
          )
        }
        val outcome = backend.checkForUpdates(offlineModeEnabled = false, cachedEtag = cachedEtag.ifBlank { null })
        val now = System.currentTimeMillis()
        when (outcome) {
          is AppUpdateCheckOutcome.AlreadyUpToDate -> {
            onCheckRecorded(now, outcome.etag.orEmpty())
            val msg = "Tienes la última versión disponible (${outcome.latestTag})."
            _state.update {
              it.copy(
                phase = AppUpdatePhase.UP_TO_DATE,
                manifest = null,
                selectedVariant = null,
                statusMessage = msg,
                lastCheckedAtMs = now,
              )
            }
            if (manual) onNotify(msg)
          }
          is AppUpdateCheckOutcome.UpdateAvailable -> {
            onCheckRecorded(now, outcome.etag.orEmpty())
            val msg = "Nueva versión disponible: ${outcome.manifest.releaseTag}."
            _state.update {
              it.copy(
                phase = AppUpdatePhase.UPDATE_AVAILABLE,
                manifest = outcome.manifest,
                selectedVariant = outcome.variant,
                statusMessage = msg,
                canInstallDirectly = backend.canInstallDirectly(),
                lastCheckedAtMs = now,
              )
            }
            onNotify(
              if (manual) msg else "Hay una actualización disponible (${outcome.manifest.releaseTag}). Revísala en Mi Equipo → Ficha.",
            )
          }
          is AppUpdateCheckOutcome.Failed -> {
            _state.update {
              it.copy(
                phase = if (manual) AppUpdatePhase.ERROR else AppUpdatePhase.IDLE,
                statusMessage = if (manual) outcome.spanishMessage else null,
              )
            }
            if (manual) onNotify(outcome.spanishMessage)
          }
        }
      }
  }

  /** Descarga el APK oficial, comprueba SHA-256 + firma X.509 y abre la ventana nativa de actualización. */
  fun downloadAndInstall(
    offlineModeEnabled: Boolean,
    onNotify: (String) -> Unit,
  ) {
    val current = _state.value
    if (!current.isSupportedInBuild || activeJob?.isActive == true) return
    val manifest = current.manifest ?: return
    val variant = current.selectedVariant
    if (variant == null) {
      openDownloadInBrowser(onNotify)
      return
    }
    if (!backend.canInstallDirectly()) {
      _state.update { it.copy(canInstallDirectly = false) }
      onNotify("Activa primero «Instalar apps desconocidas» para actualizar en 1 toque o descárgalo en el navegador.")
      return
    }

    activeJob =
      scope.launch {
        val readySummary =
          verifiedSummary ?: run {
            _state.update {
              it.copy(
                phase = AppUpdatePhase.DOWNLOADING,
                downloadProgressPercent = 0,
                statusMessage = "Descargando ${manifest.releaseTag}…",
              )
            }
            val result =
              backend.downloadAndVerifyUpdateApk(
                manifest = manifest,
                variant = variant,
                offlineModeEnabled = offlineModeEnabled,
                onProgress = { pct ->
                  _state.update { st ->
                    st.copy(
                      phase = if (pct >= 100) AppUpdatePhase.VERIFYING else AppUpdatePhase.DOWNLOADING,
                      downloadProgressPercent = pct,
                      statusMessage =
                        if (pct >= 100) "Verificando seguridad y firma oficial…"
                        else "Descargando actualización ($pct %)…",
                    )
                  }
                },
              )
            result.getOrElse { err ->
              val msg = err.message?.takeIf { it.isNotBlank() } ?: "No se pudo descargar ni verificar la actualización."
              _state.update { it.copy(phase = AppUpdatePhase.ERROR, statusMessage = msg, downloadProgressPercent = 0) }
              onNotify(msg)
              return@launch
            }
          }

        verifiedSummary = readySummary
        _state.update {
          it.copy(
            phase = AppUpdatePhase.READY_TO_INSTALL,
            downloadProgressPercent = 100,
            statusMessage = "Archivo verificado. Abriendo ventana de actualización de Android…",
          )
        }
        backend.launchVerifiedInstall(readySummary)
          .onFailure { err ->
            val msg = err.message?.takeIf { it.isNotBlank() } ?: "No se pudo iniciar la actualización."
            _state.update { it.copy(phase = AppUpdatePhase.ERROR, statusMessage = msg) }
            onNotify(msg)
          }
      }
  }

  /** Abre la pantalla exacta del sistema para permitir actualización directa de NextTools. */
  fun openUnknownSourcesSettings(onNotify: (String) -> Unit) {
    if (!_state.value.isSupportedInBuild) return
    val ok = runCatching { appContext.startActivity(backend.createUnknownSourcesIntent()) }.isSuccess
    if (!ok) {
      onNotify("No se pudo abrir el ajuste de instalación. Puedes descargar la actualización en el navegador.")
    }
  }

  /** Modo simple (cero permisos extra): abre el enlace seguro de GitHub en el navegador. */
  fun openDownloadInBrowser(onNotify: (String) -> Unit) {
    if (!_state.value.isSupportedInBuild) return
    val current = _state.value
    val targetUrl =
      current.selectedVariant?.apkUrl
        ?: current.manifest?.releasePageUrl
        ?: AppUpdatePolicy.OFFICIAL_RELEASES_PAGE_URL
    val intent = backend.createOpenInBrowserIntent(targetUrl)
    val ok = intent != null && runCatching { appContext.startActivity(intent) }.isSuccess
    if (!ok) {
      onNotify("No se encontró un navegador disponible para abrir la página de descarga.")
    }
  }

  /** Cancela cualquier consulta o descarga en curso (por ejemplo al activar Modo 100 % Offline). */
  fun cancelActiveOperations() {
    activeJob?.cancel()
    activeJob = null
    if (_state.value.phase == AppUpdatePhase.CHECKING || _state.value.phase == AppUpdatePhase.DOWNLOADING) {
      _state.update { it.copy(phase = AppUpdatePhase.IDLE, downloadProgressPercent = 0, statusMessage = null) }
    }
  }
}
