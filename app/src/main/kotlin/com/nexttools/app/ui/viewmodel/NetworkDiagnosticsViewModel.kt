package com.nexttools.app.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nexttools.app.NextToolsApplication
import com.nexttools.app.core.di.AppContainer
import com.nexttools.app.core.execution.TaskLane
import com.nexttools.app.core.execution.TaskOrchestrator
import android.os.SystemClock
import com.nexttools.app.core.notification.NotificationDestination
import com.nexttools.app.core.notification.SystemNotificationHelper
import com.nexttools.app.data.network.LocalNetworkPermissionPolicy
import com.nexttools.app.data.network.NetworkRepository
import com.nexttools.app.data.storage.DiagnosticDatabase
import android.content.Intent
import com.nexttools.app.domain.model.CellularInspectorReport
import com.nexttools.app.domain.model.LanHostItem
import com.nexttools.app.domain.model.LocalFirewallState
import com.nexttools.app.domain.model.ManagedAppItem
import com.nexttools.app.domain.model.NetworkDataUsageReport
import com.nexttools.app.domain.model.NetworkDiagnosticResult
import com.nexttools.app.domain.model.NetworkSnapshot
import com.nexttools.app.domain.model.WifiSpectrumReport
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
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
 * ViewModel de la pestaña Internet: conectividad reactiva, sondas, escáner LAN y avisos en español.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class NetworkDiagnosticsViewModel(application: Application) : AndroidViewModel(application) {

  private val container: AppContainer =
    (application as? NextToolsApplication)?.container ?: AppContainer(application)
  private val orchestrator = container.taskOrchestrator

  private val isTabActive = MutableStateFlow(false)
  private val oneShotRefreshTick = MutableStateFlow(0)
  private var lastNetworkSnapshot = NetworkSnapshot()

  private val _publicIpOverlay = MutableStateFlow<String?>(null)
  private val _fetchingPublicIp = MutableStateFlow(false)
  private val _routerLatencyOverlay = MutableStateFlow<Long?>(null)
  private val _measuredDownloadMbps = MutableStateFlow<Float?>(null)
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

  private val _wifiSpectrumReport = MutableStateFlow(WifiSpectrumReport())
  val wifiSpectrumReport: StateFlow<WifiSpectrumReport> = _wifiSpectrumReport.asStateFlow()

  private val _isScanningSpectrum = MutableStateFlow(false)
  val isScanningSpectrum: StateFlow<Boolean> = _isScanningSpectrum.asStateFlow()

  private val _cellularReport = MutableStateFlow(CellularInspectorReport())
  val cellularReport: StateFlow<CellularInspectorReport> = _cellularReport.asStateFlow()

  private val _isInspectingCellular = MutableStateFlow(false)
  val isInspectingCellular: StateFlow<Boolean> = _isInspectingCellular.asStateFlow()

  val firewallState: StateFlow<LocalFirewallState> = container.localFirewallRepository.state

  private val _firewallApps = MutableStateFlow<List<ManagedAppItem>>(emptyList())
  val firewallApps: StateFlow<List<ManagedAppItem>> = _firewallApps.asStateFlow()

  private val _appDataUsageReport = MutableStateFlow(NetworkDataUsageReport())
  val appDataUsageReport: StateFlow<NetworkDataUsageReport> = _appDataUsageReport.asStateFlow()

  private val _isLoadingDataUsage = MutableStateFlow(false)
  val isLoadingDataUsage: StateFlow<Boolean> = _isLoadingDataUsage.asStateFlow()

  val networkState: StateFlow<NetworkSnapshot> =
    isTabActive
      .flatMapLatest { active ->
        if (active) {
          container.networkRepository.observeNetwork(3500L).onEach { net ->
            lastNetworkSnapshot = net
            if (net.wifiFrequencyMhz > 0 && net.wifiRssiDbm < 0) {
              _wifiRssiHistory.update { list -> (list + net.wifiRssiDbm.toFloat()).takeLast(24) }
            }
          }
        } else {
          oneShotRefreshTick.flatMapLatest { flowOf(lastNetworkSnapshot) }
        }
      }
      .combine(
        combine(_publicIpOverlay, _fetchingPublicIp, _routerLatencyOverlay, _measuredDownloadMbps) { ip, loading, rtt, mbps ->
          listOf(ip, loading, rtt, mbps)
        },
      ) { net, meta ->
        net.copy(
          publicIp = meta[0] as? String,
          isFetchingPublicIp = meta[1] as? Boolean ?: false,
          routerLatencyMs = if (net.wifiFrequencyMhz > 0) meta[2] as? Long else null,
          measuredDownloadMbps = if (net.isConnected) meta[3] as? Float else null,
        )
      }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(500L), lastNetworkSnapshot)

  fun setTabActive(active: Boolean) {
    isTabActive.value = active
    if (active) { ensureFirewallLoaded(); syncUsageAccessPermissionSilently() }
  }

  private fun syncUsageAccessPermissionSilently() {
    viewModelScope.launch {
      val granted = withContext(Dispatchers.IO) {
        container.appNetworkUsageRepository.hasUsageAccessPermission()
      }
      _appDataUsageReport.update { cur ->
        if (cur.hasUsageAccessPermission == granted) cur
        else {
          val msg =
            if (granted && cur.topApps.isEmpty()) "Permiso activo. Pulsa para ver tu consumo."
            else cur.statusMessage
          cur.copy(hasUsageAccessPermission = granted, statusMessage = msg)
        }
      }
    }
  }

  /** Captura puntual en IO + ping local al router para Chequeo Rápido sin encender el sondeo de 3.5 s. */
  fun refreshNetworkSnapshotOnce() {
    viewModelScope.launch {
      runCatching { withContext(Dispatchers.IO) { container.networkRepository.captureNetworkSnapshotWithRouterPing() } }
        .onSuccess { (snap, rtt) ->
          lastNetworkSnapshot = snap
          _routerLatencyOverlay.value = rtt
          oneShotRefreshTick.value += 1
        }
    }
  }

  /** Carga las reglas locales del cortafuegos en IO bajo demanda sin activar el sondeo periódico de red. */
  fun ensureFirewallLoaded() {
    viewModelScope.launch { container.localFirewallRepository.ensureLoaded() }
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
    _fetchingPublicIp.value = true
    orchestrator.launchTracked(
      scope = viewModelScope, lane = TaskLane.NETWORK, replaceExisting = false, timeoutMs = 10_000L, maxRetries = 1,
      onTimeoutOrError = { err ->
        _fetchingPublicIp.value = false
        onNotify("Consulta de IP pública interrumpida: ${SystemNotificationHelper.translateThrowableToSpanish(err)}.")
      },
    ) {
      try { _publicIpOverlay.value = container.networkRepository.fetchPublicIp() } finally { _fetchingPublicIp.value = false }
    }
  }

  fun runQuickInternetCheck(offlineMode: Boolean, onNotify: (String) -> Unit) =
    runDiagnosticProbe("Prueba de Estabilidad", offlineMode, onNotify, 1) { container.networkRepository.runLatencyProbe("cloudflare.com", 8) }

  fun runSpeedTest(offlineMode: Boolean, onNotify: (String) -> Unit) =
    runDiagnosticProbe("Prueba de Velocidad", offlineMode, onNotify, 0) { container.networkRepository.runDownloadSpeedTest() }

  fun runLatencyTest(targetHost: String, offlineMode: Boolean, onNotify: (String) -> Unit) {
    if (blockIfMissingLocalNetworkForHost("Latencia TCP", targetHost, onNotify)) return
    runDiagnosticProbe("Prueba de Latencia", offlineMode, onNotify, 1) { container.networkRepository.runLatencyProbe(targetHost) }
  }

  fun runDnsTest(targetHost: String, offlineMode: Boolean, onNotify: (String) -> Unit) =
    runDiagnosticProbe("Resolución DNS", offlineMode, onNotify, 1) { container.networkRepository.runDnsLookup(targetHost) }

  fun runHttpsTest(targetHost: String, offlineMode: Boolean, onNotify: (String) -> Unit) {
    if (blockIfMissingLocalNetworkForHost("Auditoría HTTPS", targetHost, onNotify)) return
    runDiagnosticProbe("Auditoría HTTPS", offlineMode, onNotify, 1) { container.networkRepository.runHttpsAudit(targetHost) }
  }

  private fun blockIfMissingLocalNetworkForHost(toolName: String, targetHost: String, onNotify: (String) -> Unit): Boolean {
    if (!LocalNetworkPermissionPolicy.isLocalNetworkHost(targetHost) || LocalNetworkPermissionPolicy.hasPermission(getApplication())) return false
    _lastNetworkDiagnostic.value = LocalNetworkPermissionPolicy.buildBlockedLocalProbeResult(toolName, targetHost)
    onNotify(LocalNetworkPermissionPolicy.BLOCKED_LOCAL_PROBE_MESSAGE_ES)
    return true
  }

  private fun runDiagnosticProbe(
    taskTitle: String,
    offlineMode: Boolean,
    onNotify: (String) -> Unit,
    retries: Int,
    probe: suspend () -> NetworkDiagnosticResult,
  ) {
    if (_diagnosticRunning.value || blockIfOffline(offlineMode, onNotify)) return
    _diagnosticRunning.value = true
    orchestrator.launchTracked(
      scope = viewModelScope, lane = TaskLane.NETWORK, replaceExisting = false, timeoutMs = 20_000L, maxRetries = retries,
      onTimeoutOrError = { err ->
        _diagnosticRunning.value = false
        onNotify("$taskTitle detenida: ${SystemNotificationHelper.translateThrowableToSpanish(err)}.")
      },
    ) {
      try {
        val result = probe()
        _lastNetworkDiagnostic.value = result
        if (result.success && result.downloadSpeedMbps != null) {
          _measuredDownloadMbps.value = result.downloadSpeedMbps
        }
        onNotify(NetworkDiagnosticsFormatters.formatProbeStatusSummary(result))
      } finally { _diagnosticRunning.value = false }
    }
  }

  private val isRefreshingForLanScan = AtomicBoolean(false)

  /** Refresca la instantánea de red en IO e inicia de inmediato el escaneo LAN evitando datos obsoletos o doble toque. */
  fun runLanScanAfterRefresh(offlineMode: Boolean, onNotify: (String) -> Unit) {
    if (_isScanningLan.value || blockIfOffline(offlineMode, onNotify)) return
    if (!isRefreshingForLanScan.compareAndSet(false, true)) return
    viewModelScope.launch {
      try {
        val fresh = withContext(Dispatchers.IO) { container.networkRepository.captureNetworkSnapshot() }
        lastNetworkSnapshot = fresh
        oneShotRefreshTick.value += 1
        startLanScanWithSnapshot(fresh, offlineMode, onNotify)
      } catch (cancel: CancellationException) {
        throw cancel
      } catch (err: Throwable) {
        onNotify("No se pudo actualizar la red antes de escanear: ${SystemNotificationHelper.translateThrowableToSpanish(err)}.")
      } finally {
        isRefreshingForLanScan.set(false)
      }
    }
  }

  fun runLanScan(offlineMode: Boolean, onNotify: (String) -> Unit) {
    if (_isScanningLan.value || blockIfOffline(offlineMode, onNotify)) return
    startLanScanWithSnapshot(networkState.value, offlineMode, onNotify)
  }

  private fun startLanScanWithSnapshot(net: NetworkSnapshot, offlineMode: Boolean, onNotify: (String) -> Unit) {
    if (_isScanningLan.value || blockIfOffline(offlineMode, onNotify)) return
    if (!net.isConnected || NetworkRepository.extractPrivateSubnetPrefix(net.localIpv4) == null) {
      onNotify("Conéctate a una red Wi-Fi privada para escanear dispositivos locales.")
      return
    }
    if (!LocalNetworkPermissionPolicy.hasPermission(getApplication())) {
      onNotify(LocalNetworkPermissionPolicy.BLOCKED_SCAN_MESSAGE_ES)
      return
    }
    val startedAtMs = SystemClock.elapsedRealtime()
    var finalNotificationPosted = false
    _isScanningLan.value = true
    orchestrator.launchTracked(
      scope = viewModelScope,
      lane = TaskLane.NETWORK,
      replaceExisting = false,
      timeoutMs = TaskOrchestrator.SCAN_TIMEOUT_MS,
      onTimeoutOrError = { err ->
        _isScanningLan.value = false
        val msg = "No se pudo completar el escaneo LAN: ${SystemNotificationHelper.translateThrowableToSpanish(err)}."
        container.notificationHelper.notifyLongTaskResult(
          notificationId = SystemNotificationHelper.ID_LAN_SCAN,
          title = "Escaneo de red local interrumpido",
          body = msg,
          destination = NotificationDestination.RED_LOCAL,
          isError = true,
          durationMs = SystemClock.elapsedRealtime() - startedAtMs,
        )
        finalNotificationPosted = true
        onNotify(msg)
      },
    ) {
      container.notificationHelper.notifyOngoingProgress(
        notificationId = SystemNotificationHelper.ID_LAN_SCAN,
        title = "Escaneando red local Wi-Fi",
        body = "Buscando dispositivos conectados en la subred...",
        destination = NotificationDestination.RED_LOCAL,
        cancelLane = TaskLane.NETWORK,
      )
      try {
        val hosts = container.networkRepository.scanLocalNetwork(net.localIpv4, net.gatewayIp, net.wifiBssid)
        _lanHosts.value = hosts
        val inboxLines = NetworkDiagnosticsFormatters.buildLanScanInboxLines(hosts)
        val body =
          if (hosts.isEmpty()) "No se detectaron otros equipos activos en tu subred Wi-Fi."
          else "${hosts.size} dispositivos detectados en tu red local."
        container.notificationHelper.notifyLongTaskResult(
          notificationId = SystemNotificationHelper.ID_LAN_SCAN,
          title = if (hosts.isEmpty()) "Escaneo de red local finalizado" else "${hosts.size} equipos encontrados en tu Wi-Fi",
          body = body,
          destination = NotificationDestination.RED_LOCAL,
          durationMs = SystemClock.elapsedRealtime() - startedAtMs,
          inboxLines = inboxLines,
        )
        finalNotificationPosted = true
        onNotify(body)
      } finally {
        _isScanningLan.value = false
        if (!finalNotificationPosted) {
          container.notificationHelper.cancelNotification(SystemNotificationHelper.ID_LAN_SCAN)
        }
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
      val summary = NetworkDiagnosticsFormatters.formatDiagnosticHistorySummary(net, diag)
      container.diagnosticDatabase.insertRecord("RED", "Prueba de Internet (${diag.toolName})", summary, payload)
      onSaved()
      onNotify("Prueba de red guardada en tu Historial.")
    }
  }

  fun scanWifiSpectrum(onNotify: (String) -> Unit) {
    if (_isScanningSpectrum.value) return
    _isScanningSpectrum.value = true
    orchestrator.launchTracked(
      scope = viewModelScope, lane = TaskLane.NETWORK, replaceExisting = false, timeoutMs = 12_000L, maxRetries = 1,
      operationLabel = "Escaneo de espectro Wi-Fi",
      onTimeoutOrError = { err ->
        _isScanningSpectrum.value = false
        val msg = "Escaneo Wi-Fi interrumpido: ${SystemNotificationHelper.translateThrowableToSpanish(err)}."
        _wifiSpectrumReport.update { it.copy(statusMessage = msg) }
        onNotify(msg)
      },
    ) {
      try {
        val report = container.wifiSpectrumAnalyzer.scanSpectrum(triggerActiveScan = true)
        _wifiSpectrumReport.value = report
        onNotify(report.statusMessage)
      } finally { _isScanningSpectrum.value = false }
    }
  }

  fun inspectCellularCells(onNotify: (String) -> Unit) {
    if (_isInspectingCellular.value) return
    _isInspectingCellular.value = true
    orchestrator.launchTracked(
      scope = viewModelScope, lane = TaskLane.NETWORK, replaceExisting = false, timeoutMs = 10_000L, maxRetries = 1,
      operationLabel = "Inspección de celdas 4G/5G",
      onTimeoutOrError = { err ->
        _isInspectingCellular.value = false
        val msg = "Inspección celular interrumpida: ${SystemNotificationHelper.translateThrowableToSpanish(err)}."
        _cellularReport.update { it.copy(statusMessage = msg) }
        onNotify(msg)
      },
    ) {
      try {
        val report = container.cellularInspector.inspectCells()
        _cellularReport.value = report
        onNotify(report.statusMessage)
      } finally { _isInspectingCellular.value = false }
    }
  }

  fun refreshAppDataUsage(onNotify: (String) -> Unit) {
    if (_isLoadingDataUsage.value) return
    _isLoadingDataUsage.value = true
    orchestrator.launchTracked(
      scope = viewModelScope, lane = TaskLane.NETWORK, replaceExisting = false, timeoutMs = 12_000L, maxRetries = 0,
      operationLabel = "Consumo de datos por app",
      onTimeoutOrError = { err ->
        _isLoadingDataUsage.value = false
        val msg = "No se pudo consultar el consumo de datos: ${SystemNotificationHelper.translateThrowableToSpanish(err)}."
        _appDataUsageReport.update { it.copy(statusMessage = msg) }
        onNotify(msg)
      },
    ) {
      try {
        val report = container.appNetworkUsageRepository.queryRecentDataUsage()
        _appDataUsageReport.value = report
        onNotify(report.statusMessage)
      } finally { _isLoadingDataUsage.value = false }
    }
  }

  fun onNetworkLocationPermissionGranted(onNotify: (String) -> Unit) {
    scanWifiSpectrum(onNotify)
    inspectCellularCells(onNotify)
  }

  fun loadFirewallApps() {
    orchestrator.launchTracked(
      scope = viewModelScope, lane = TaskLane.GOVERNANCE, replaceExisting = false,
      timeoutMs = 12_000L, operationLabel = "Cargar apps para cortafuegos",
    ) {
      container.localFirewallRepository.ensureLoaded()
      _firewallApps.value = container.governanceRepository.loadManageableApps()
    }
  }

  fun toggleFirewallPackage(packageName: String) { viewModelScope.launch { container.localFirewallRepository.togglePackageBlocked(packageName) } }
  fun prepareFirewallVpnIntent(): Intent? = container.localFirewallRepository.createVpnConsentIntent()
  fun startFirewall(onNotify: (String) -> Unit) {
    if (!container.localFirewallRepository.startFirewall()) onNotify(container.localFirewallRepository.state.value.lastStatusMessage)
  }
  fun stopFirewall(onNotify: (String) -> Unit) {
    container.localFirewallRepository.stopFirewall(); onNotify("Cortafuegos local detenido.")
  }
  fun clearFirewallRules(onNotify: (String) -> Unit) {
    viewModelScope.launch { container.localFirewallRepository.clearAllBlockedPackages(); onNotify("Reglas del cortafuegos local restablecidas.") }
  }
  /** El flujo reactivo se detiene al quedar inactiva la pestaña; el escaneo LAN sigue con aviso cancelable. */
  fun onAppBackgrounded() = Unit
  override fun onCleared() {
    orchestrator.cancelLane(TaskLane.NETWORK)
    container.notificationHelper.cancelNotification(SystemNotificationHelper.ID_LAN_SCAN)
    isRefreshingForLanScan.set(false)
    _isScanningLan.value = false; _diagnosticRunning.value = false
    _isScanningSpectrum.value = false; _isInspectingCellular.value = false; _isLoadingDataUsage.value = false
  }
}
