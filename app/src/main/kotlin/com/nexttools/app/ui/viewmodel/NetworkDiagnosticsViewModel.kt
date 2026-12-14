package com.nexttools.app.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nexttools.app.NextToolsApplication
import com.nexttools.app.core.di.AppContainer
import com.nexttools.app.core.execution.TaskLane
import com.nexttools.app.core.execution.TaskOrchestrator
import com.nexttools.app.data.network.NetworkRepository
import com.nexttools.app.data.storage.DiagnosticDatabase
import com.nexttools.app.domain.model.LanHostItem
import com.nexttools.app.domain.model.NetworkDiagnosticResult
import com.nexttools.app.domain.model.NetworkSnapshot
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * ViewModel dedicado a la pestaña Internet:
 * Conectividad reactiva, sondas con reintento exponencial/timeout y escáner LAN cancelable.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class NetworkDiagnosticsViewModel(application: Application) : AndroidViewModel(application) {

  private val container: AppContainer =
    (application as? NextToolsApplication)?.container ?: AppContainer(application)
  private val orchestrator = container.taskOrchestrator

  private val isTabActive = MutableStateFlow(false)
  private var lastNetworkSnapshot = NetworkSnapshot()

  private val _publicIpOverlay = MutableStateFlow<String?>(null)
  private val _fetchingPublicIp = MutableStateFlow(false)
  private val _wifiRssiHistory = MutableStateFlow<List<Float>>(emptyList())
  val wifiRssiHistory: StateFlow<List<Float>> = _wifiRssiHistory.asStateFlow()

  private val _diagnosticRunning = MutableStateFlow(false)
  val diagnosticRunning: StateFlow<Boolean> = _diagnosticRunning.asStateFlow()

  private val _lastNetworkDiagnostic = MutableStateFlow<NetworkDiagnosticResult?>(null)
  val lastNetworkDiagnostic: StateFlow<NetworkDiagnosticResult?> = _lastNetworkDiagnostic.asStateFlow()

  private val _lanHosts = MutableStateFlow<List<LanHostItem>>(emptyList())
  val lanHosts: StateFlow<List<LanHostItem>> = _lanHosts.asStateFlow()

  private val _isScanningLan = MutableStateFlow(false)
  val isScanningLan: StateFlow<Boolean> = _isScanningLan.asStateFlow()

  val networkState: StateFlow<NetworkSnapshot> =
    isTabActive
      .flatMapLatest { active ->
        if (active) container.networkRepository.observeNetwork(3500L)
        else flowOf(lastNetworkSnapshot)
      }
      .combine(_publicIpOverlay) { net, pubIp -> net.copy(publicIp = pubIp) }
      .combine(_fetchingPublicIp) { net, loadingIp -> net.copy(isFetchingPublicIp = loadingIp) }
      .onEach { net ->
        lastNetworkSnapshot = net
        if (net.wifiFrequencyMhz > 0 && net.wifiRssiDbm < 0) {
          _wifiRssiHistory.update { list -> (list + net.wifiRssiDbm.toFloat()).takeLast(24) }
        }
      }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(3000L), lastNetworkSnapshot)

  fun setTabActive(active: Boolean) {
    isTabActive.value = active
  }

  private fun blockIfOffline(offlineMode: Boolean, onNotify: (String) -> Unit): Boolean {
    if (offlineMode) {
      onNotify("Modo 100 % Offline activo: bloqueada cualquier salida a red.")
      return true
    }
    return false
  }

  fun queryPublicIp(offlineMode: Boolean, onNotify: (String) -> Unit) {
    if (_fetchingPublicIp.value || blockIfOffline(offlineMode, onNotify)) return
    orchestrator.launchTracked(
      scope = viewModelScope,
      lane = TaskLane.NETWORK,
      timeoutMs = 10_000L,
      maxRetries = 1,
      onTimeoutOrError = { _fetchingPublicIp.value = false },
    ) {
      _fetchingPublicIp.value = true
      try {
        _publicIpOverlay.value = container.networkRepository.fetchPublicIp()
      } finally {
        _fetchingPublicIp.value = false
      }
    }
  }

  fun runQuickInternetCheck(offlineMode: Boolean, onNotify: (String) -> Unit) =
    runDiagnosticProbe(offlineMode, onNotify, retries = 1) {
      container.networkRepository.runLatencyProbe("cloudflare.com", attempts = 5)
    }

  fun runSpeedTest(offlineMode: Boolean, onNotify: (String) -> Unit) =
    runDiagnosticProbe(offlineMode, onNotify, retries = 0) {
      container.networkRepository.runDownloadSpeedTest()
    }

  fun runLatencyTest(targetHost: String, offlineMode: Boolean, onNotify: (String) -> Unit) =
    runDiagnosticProbe(offlineMode, onNotify, retries = 1) {
      container.networkRepository.runLatencyProbe(targetHost)
    }

  fun runDnsTest(targetHost: String, offlineMode: Boolean, onNotify: (String) -> Unit) =
    runDiagnosticProbe(offlineMode, onNotify, retries = 1) {
      container.networkRepository.runDnsLookup(targetHost)
    }

  fun runHttpsTest(targetHost: String, offlineMode: Boolean, onNotify: (String) -> Unit) =
    runDiagnosticProbe(offlineMode, onNotify, retries = 1) {
      container.networkRepository.runHttpsAudit(targetHost)
    }

  private fun runDiagnosticProbe(
    offlineMode: Boolean,
    onNotify: (String) -> Unit,
    retries: Int,
    probe: suspend () -> NetworkDiagnosticResult,
  ) {
    if (_diagnosticRunning.value || blockIfOffline(offlineMode, onNotify)) return
    orchestrator.launchTracked(
      scope = viewModelScope,
      lane = TaskLane.NETWORK,
      timeoutMs = 20_000L,
      maxRetries = retries,
      onTimeoutOrError = { err ->
        _diagnosticRunning.value = false
        onNotify("Prueba de red detenida: ${err.message ?: "tiempo agotado"}")
      },
    ) {
      _diagnosticRunning.value = true
      try {
        _lastNetworkDiagnostic.value = probe()
      } finally {
        _diagnosticRunning.value = false
      }
    }
  }

  fun runLanScan(offlineMode: Boolean, onNotify: (String) -> Unit) {
    if (_isScanningLan.value || blockIfOffline(offlineMode, onNotify)) return
    val net = networkState.value
    if (!net.isConnected || NetworkRepository.extractPrivateSubnetPrefix(net.localIpv4) == null) {
      onNotify("Conéctate a una red Wi-Fi privada para escanear dispositivos locales.")
      return
    }
    orchestrator.launchTracked(
      scope = viewModelScope,
      lane = TaskLane.NETWORK,
      timeoutMs = TaskOrchestrator.SCAN_TIMEOUT_MS,
      onTimeoutOrError = {
        _isScanningLan.value = false
        onNotify("Escaneo LAN finalizado por límite de tiempo.")
      },
    ) {
      _isScanningLan.value = true
      try {
        val hosts = container.networkRepository.scanLocalNetwork(net.localIpv4, net.gatewayIp, net.wifiBssid)
        _lanHosts.value = hosts
        val msg = "Red Local analizada: ${hosts.size} dispositivos identificados."
        container.notificationHelper.notifyDiagnosticReport(
          notificationId = com.nexttools.app.core.notification.SystemNotificationHelper.ID_LAN_SCAN,
          title = "Escaneo LAN completado (${hosts.size} equipos)",
          body = hosts.take(3).joinToString(" • ") { h -> h.hostName.ifBlank { h.deviceType } },
        )
        onNotify(msg)
      } finally {
        _isScanningLan.value = false
      }
    }
  }

  fun saveLastNetworkDiagnosticToDb(onSaved: () -> Unit, onNotify: (String) -> Unit) {
    val diag = _lastNetworkDiagnostic.value
    if (diag == null) {
      onNotify("Ejecuta primero una prueba de calidad, velocidad o HTTPS para guardarla.")
      return
    }
    viewModelScope.launch {
      val net = withContext(Dispatchers.IO) { container.networkRepository.captureNetworkSnapshot() }
      val payload = DiagnosticDatabase.buildNetworkDiagnosticJson(net, diag)
      val summary =
        when {
          diag.downloadSpeedMbps != null ->
            String.format(
              Locale.getDefault(),
              "%s • Descarga %.1f Mbps (%d ms)",
              net.transportType,
              diag.downloadSpeedMbps,
              diag.averageLatencyMs,
            )
          diag.tlsCertDaysRemaining != null ->
            String.format(
              Locale.getDefault(),
              "HTTPS %s • Certificado %d días (%d ms)",
              diag.targetHost,
              diag.tlsCertDaysRemaining,
              diag.averageLatencyMs,
            )
          else ->
            String.format(
              Locale.getDefault(),
              "%s → %s | Prom %d ms | Jitter %d ms | Pérdida %d%%",
              diag.toolName,
              diag.targetHost,
              diag.averageLatencyMs,
              diag.jitterMs,
              diag.packetLossPercent,
            )
        }
      container.diagnosticDatabase.insertRecord("RED", "Prueba de Internet (${diag.toolName})", summary, payload)
      onSaved()
      onNotify("Prueba de red guardada en tu Historial.")
    }
  }

  fun onAppBackgrounded() {
    orchestrator.cancelLane(TaskLane.NETWORK)
    _isScanningLan.value = false
    _diagnosticRunning.value = false
  }
}
