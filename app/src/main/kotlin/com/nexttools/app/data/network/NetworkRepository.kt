package com.nexttools.app.data.network

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.ScanResult
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.SystemClock
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import com.nexttools.app.core.execution.ResourceBudget
import com.nexttools.app.domain.model.LanHostItem
import com.nexttools.app.domain.model.NetworkDiagnosticResult
import com.nexttools.app.domain.model.NetworkSnapshot
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.NetworkInterface
import kotlin.math.abs
import kotlin.math.roundToLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Repositorio reactivo de conectividad (NetworkCallback + Channel.CONFLATED en Dispatchers.IO).
 * Delega las sondas activas (Latencia, Velocidad, LAN, DNS, HTTPS TLS) a [NetworkDiagnosticsProbes].
 */
class NetworkRepository(
  private val context: Context,
  private val budgetProvider: () -> ResourceBudget = { ResourceBudget.normal() },
) {

  private val connectivityManager by lazy {
    context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
  }
  private val wifiManager by lazy {
    context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
  }
  private val telephonyManager by lazy {
    context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
  }

  /**
   * Observa cambios de conectividad instantáneamente vía NetworkCallback sin bloquear ConnectivityThread.
   */
  fun observeNetwork(signalRefreshMs: Long = 3500L): Flow<NetworkSnapshot> =
    callbackFlow {
        val refreshTriggers = Channel<Unit>(Channel.CONFLATED)
        refreshTriggers.trySend(Unit)

        val callback =
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            object : ConnectivityManager.NetworkCallback(FLAG_INCLUDE_LOCATION_INFO) {
              override fun onAvailable(network: Network) {
                refreshTriggers.trySend(Unit)
              }

              override fun onLost(network: Network) {
                refreshTriggers.trySend(Unit)
              }

              override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                refreshTriggers.trySend(Unit)
              }

              override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
                refreshTriggers.trySend(Unit)
              }
            }
          } else {
            object : ConnectivityManager.NetworkCallback() {
              override fun onAvailable(network: Network) {
                refreshTriggers.trySend(Unit)
              }

              override fun onLost(network: Network) {
                refreshTriggers.trySend(Unit)
              }

              override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                refreshTriggers.trySend(Unit)
              }

              override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
                refreshTriggers.trySend(Unit)
              }
            }
          }

        val registered =
          runCatching {
              connectivityManager.registerDefaultNetworkCallback(callback)
              true
            }
            .getOrDefault(false)

        val processorJob =
          launch(Dispatchers.IO) {
            var lastEmitMs = 0L
            while (isActive) {
              refreshTriggers.receiveCatching().getOrNull() ?: break
              val now = SystemClock.elapsedRealtime()
              val waitMs = MIN_NETWORK_EMIT_INTERVAL_MS - (now - lastEmitMs)
              if (waitMs > 0L) delay(waitMs)
              lastEmitMs = SystemClock.elapsedRealtime()
              trySend(captureNetworkSnapshot())
            }
          }

        val tickerJob =
          launch(Dispatchers.IO) {
            while (isActive) {
              delay(signalRefreshMs)
              refreshTriggers.trySend(Unit)
            }
          }

        awaitClose {
          tickerJob.cancel()
          processorJob.cancel()
          refreshTriggers.close()
          if (registered) {
            runCatching { connectivityManager.unregisterNetworkCallback(callback) }
          }
        }
      }
      .flowOn(Dispatchers.IO)

  fun captureNetworkSnapshot(): NetworkSnapshot {
    val activeNet = connectivityManager.activeNetwork
    val caps = connectivityManager.getNetworkCapabilities(activeNet)
    val linkProps = connectivityManager.getLinkProperties(activeNet)

    val isWifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
    val isCellular = caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
    val isEthernet = caps?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true
    val isConnected =
      caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true &&
        (isWifi || isCellular || isEthernet)

    val transportLabel =
      when {
        isWifi -> "Wi-Fi"
        isCellular -> "Datos Móviles"
        isEthernet -> "Ethernet"
        else -> "Sin conexión"
      }

    val (ipv4, ipv6) = readLocalIpAddresses()
    val dnsList =
      linkProps?.dnsServers?.mapNotNull { it.hostAddress }?.joinToString(", ").orEmpty()
    val gateway =
      linkProps
        ?.routes
        ?.firstOrNull { it.isDefaultRoute && it.gateway != null }
        ?.gateway
        ?.hostAddress
        .orEmpty()

    val wifiDetails = if (isWifi) extractWifiDetails(caps) else null
    val carrierName = runCatching { telephonyManager?.networkOperatorName.orEmpty() }.getOrDefault("")
    val mobileSignal = extractMobileSignalDbm(caps, isCellular)
    val downstreamMbps =
      if (isCellular) (caps.linkDownstreamBandwidthKbps / 1000).coerceAtLeast(0) else 0
    val mobileGen = if (isCellular) detectMobileGenerationSafe(downstreamMbps) else ""

    return NetworkSnapshot(
      transportType = transportLabel,
      isConnected = isConnected,
      localIpv4 = ipv4.ifEmpty { "No asignada" },
      localIpv6 = ipv6.ifEmpty { "No asignada" },
      wifiSsid = wifiDetails?.ssid.orEmpty(),
      wifiBssid = wifiDetails?.bssid.orEmpty(),
      wifiStandard = wifiDetails?.standard.orEmpty(),
      wifiRssiDbm = wifiDetails?.rssi ?: 0,
      wifiLinkSpeedMbps = wifiDetails?.linkSpeedMbps ?: 0,
      wifiFrequencyMhz = wifiDetails?.frequencyMhz ?: 0,
      wifiChannel = frequencyToWifiChannel(wifiDetails?.frequencyMhz ?: 0),
      gatewayIp = gateway.ifEmpty { wifiDetails?.dhcpGateway.orEmpty() },
      dnsServers = dnsList,
      mobileCarrier = carrierName,
      mobileGeneration = mobileGen,
      mobileSignalDbm = mobileSignal,
      mobileDownstreamMbps = downstreamMbps,
    )
  }

  suspend fun fetchPublicIp(): String = NetworkDiagnosticsProbes.fetchPublicIp()

  suspend fun runLatencyProbe(
    rawHost: String,
    attempts: Int = NetworkDnsAndStabilityProbes.STABILITY_BURST_ATTEMPTS,
  ): NetworkDiagnosticResult =
    NetworkDnsAndStabilityProbes.runStabilityProbe(rawHost, attempts)

  suspend fun runDownloadSpeedTest(): NetworkDiagnosticResult =
    NetworkDiagnosticsProbes.runDownloadSpeedTest()

  suspend fun probeRouterLatencyMs(gatewayIp: String): Long? =
    NetworkDiagnosticsProbes.probeRouterLatencyMs(gatewayIp)

  /** Captura estado de red y mide latencia real local al router Wi-Fi en IO sin tráfico externo. */
  suspend fun captureNetworkSnapshotWithRouterPing(): Pair<NetworkSnapshot, Long?> {
    val snap = captureNetworkSnapshot()
    val canProbeLocalRouter = LocalNetworkPermissionPolicy.hasPermission(context)
    val rtt =
      if (canProbeLocalRouter && snap.isConnected && snap.wifiFrequencyMhz > 0 && snap.gatewayIp.isNotBlank()) {
        NetworkDiagnosticsProbes.probeRouterLatencyMs(snap.gatewayIp)
      } else {
        null
      }
    return snap to rtt
  }

  suspend fun scanLocalNetwork(localIpv4: String, gatewayIp: String, gatewayBssid: String = ""): List<LanHostItem> =
    NetworkDiagnosticsProbes.scanLocalNetwork(
      localIpv4 = localIpv4,
      gatewayIp = gatewayIp,
      gatewayBssid = gatewayBssid,
      budgetProvider = budgetProvider,
    )

  suspend fun runDnsLookup(rawHost: String): NetworkDiagnosticResult =
    NetworkDiagnosticsProbes.runDnsLookup(rawHost)

  suspend fun runHttpsAudit(rawHost: String): NetworkDiagnosticResult =
    NetworkDiagnosticsProbes.runHttpsAudit(rawHost)

  private fun extractMobileSignalDbm(caps: NetworkCapabilities?, isCellular: Boolean): Int? {
    if (!isCellular || caps == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
    val strength = caps.signalStrength
    return if (strength != NetworkCapabilities.SIGNAL_STRENGTH_UNSPECIFIED && strength in -140..-40) {
      strength
    } else {
      null
    }
  }

  @SuppressLint("MissingPermission")
  private fun detectMobileGenerationSafe(downstreamMbps: Int): String {
    val hasPhonePermission =
      ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) ==
        PackageManager.PERMISSION_GRANTED

    if (hasPhonePermission) {
      val networkType =
        runCatching { telephonyManager?.dataNetworkType ?: TelephonyManager.NETWORK_TYPE_UNKNOWN }
          .getOrDefault(TelephonyManager.NETWORK_TYPE_UNKNOWN)
      val exactLabel = mapTelephonyNetworkType(networkType)
      if (exactLabel.isNotBlank()) return exactLabel
    }

    return when {
      downstreamMbps >= 150 -> "5G NR / 4G+ Alta Velocidad"
      downstreamMbps >= 20 -> "4G LTE Activa"
      downstreamMbps > 0 -> "Datos Móviles Activos"
      else -> "Red Celular Activa"
    }
  }

  private data class WifiSnapshotInternal(
    val ssid: String,
    val bssid: String,
    val standard: String,
    val rssi: Int,
    val linkSpeedMbps: Int,
    val frequencyMhz: Int,
    val dhcpGateway: String,
  )

  @Suppress("DEPRECATION")
  private fun extractWifiDetails(caps: NetworkCapabilities?): WifiSnapshotInternal? =
    try {
      val transportWifi = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) caps?.transportInfo as? WifiInfo else null
      val legacyWifi = runCatching { wifiManager.connectionInfo }.getOrNull()
      val info: WifiInfo =
        when {
          transportWifi != null && transportWifi.ssid != null && transportWifi.ssid != "<unknown ssid>" -> transportWifi
          legacyWifi != null && legacyWifi.ssid != null && legacyWifi.ssid != "<unknown ssid>" -> legacyWifi
          else -> transportWifi ?: legacyWifi ?: return null
        }

      val cleanSsid =
        info.ssid?.removePrefix("\"")?.removeSuffix("\"")?.takeIf { it.isNotBlank() && it != "<unknown ssid>" }
          ?: "Red Wi-Fi conectada (concede Ubicación para ver SSID)"
      val rawBssid =
        info.bssid?.takeIf { it.isNotBlank() && it != "02:00:00:00:00:00" }
          ?: legacyWifi?.bssid?.takeIf { it.isNotBlank() && it != "02:00:00:00:00:00" }
          .orEmpty()
      val freqMhz = info.frequency.coerceAtLeast(0)
      val standardStr =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
          when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
              info.wifiStandard == ScanResult.WIFI_STANDARD_11BE -> "Wi-Fi 7 (802.11be)"
            info.wifiStandard == ScanResult.WIFI_STANDARD_11AX && freqMhz >= 5955 ->
              "Wi-Fi 6E (6 GHz)"
            info.wifiStandard == ScanResult.WIFI_STANDARD_11AX -> "Wi-Fi 6 (802.11ax)"
            info.wifiStandard == ScanResult.WIFI_STANDARD_11AC -> "Wi-Fi 5 (802.11ac)"
            info.wifiStandard == ScanResult.WIFI_STANDARD_11N -> "Wi-Fi 4 (802.11n)"
            info.wifiStandard == ScanResult.WIFI_STANDARD_LEGACY -> "802.11a/b/g"
            else -> "Estándar Wi-Fi"
          }
        } else {
          "802.11"
        }

      val gwInt = wifiManager.dhcpInfo?.gateway ?: 0
      val gwIp =
        if (gwInt != 0) {
          "${gwInt and 0xFF}.${gwInt shr 8 and 0xFF}.${gwInt shr 16 and 0xFF}.${gwInt shr 24 and 0xFF}"
        } else {
          ""
        }

      WifiSnapshotInternal(cleanSsid, rawBssid, standardStr, info.rssi, info.linkSpeed.coerceAtLeast(0), freqMhz, gwIp)
    } catch (_: Exception) {
      null
    }

  private fun readLocalIpAddresses(): Pair<String, String> =
    try {
      var ipv4 = ""
      var ipv6 = ""
      NetworkInterface.getNetworkInterfaces()?.toList()?.forEach { iface ->
        if (!iface.isLoopback && iface.isUp) {
          iface.inetAddresses.toList().forEach { addr ->
            when (addr) {
              is Inet4Address -> if (ipv4.isEmpty()) ipv4 = addr.hostAddress.orEmpty()
              is Inet6Address ->
                if (ipv6.isEmpty() && !addr.isLinkLocalAddress) {
                  ipv6 = addr.hostAddress?.substringBefore("%").orEmpty()
                }
            }
          }
        }
      }
      ipv4 to ipv6
    } catch (_: Exception) {
      "" to ""
    }

  companion object {
    private const val MIN_NETWORK_EMIT_INTERVAL_MS = 1000L
    private val HOST_ALLOWLIST_REGEX = Regex("^[a-zA-Z0-9]([a-zA-Z0-9.-]{0,251}[a-zA-Z0-9])?$")

    fun sanitizeHostInput(input: String): String =
      input
        .trim()
        .removePrefix("https://")
        .removePrefix("http://")
        .substringBefore("/")
        .substringBefore(":")
        .trim()

    fun isValidHost(sanitizedHost: String): Boolean {
      if (sanitizedHost.isBlank() || sanitizedHost.length > 253) return false
      if (sanitizedHost.startsWith("-") || sanitizedHost.contains("..")) return false
      if (!HOST_ALLOWLIST_REGEX.matches(sanitizedHost)) return false
      val labels = sanitizedHost.split('.')
      if (labels.all { label -> label.isNotEmpty() && label.all { it.isDigit() } }) {
        return labels.size == 4 && labels.all { it.toIntOrNull() in 0..255 }
      }
      return true
    }

    fun calculateCertificateDaysRemaining(
      expiryEpochMs: Long,
      nowEpochMs: Long = System.currentTimeMillis(),
    ): Long = (expiryEpochMs - nowEpochMs) / (1000L * 60L * 60L * 24L)

    fun extractCommonName(x500PrincipalName: String): String {
      val parts = x500PrincipalName.split(",")
      parts.firstOrNull { it.trim().startsWith("CN=", ignoreCase = true) }?.let {
        return it.trim().substringAfter("=")
      }
      parts.firstOrNull { it.trim().startsWith("O=", ignoreCase = true) }?.let {
        return it.trim().substringAfter("=")
      }
      return x500PrincipalName.take(48)
    }

    fun mapTelephonyNetworkType(networkType: Int): String =
      when (networkType) {
        TelephonyManager.NETWORK_TYPE_NR -> "5G NR"
        TelephonyManager.NETWORK_TYPE_LTE -> "4G LTE"
        TelephonyManager.NETWORK_TYPE_HSPAP,
        TelephonyManager.NETWORK_TYPE_HSPA,
        TelephonyManager.NETWORK_TYPE_HSDPA,
        TelephonyManager.NETWORK_TYPE_HSUPA,
        TelephonyManager.NETWORK_TYPE_UMTS -> "3G HSPA+"
        TelephonyManager.NETWORK_TYPE_EDGE,
        TelephonyManager.NETWORK_TYPE_GPRS -> "2G EDGE"
        else -> ""
      }

    fun calculateJitterMs(samples: List<Long>): Long {
      if (samples.size < 2) return 0L
      var totalDiff = 0L
      for (i in 1 until samples.size) totalDiff += abs(samples[i] - samples[i - 1])
      return (totalDiff.toDouble() / (samples.size - 1).toDouble()).roundToLong()
    }

    fun calculatePacketLossPercent(attempts: Int, received: Int): Int {
      if (attempts <= 0) return 0
      return ((attempts - received).coerceIn(0, attempts) * 100) / attempts
    }

    fun extractPrivateSubnetPrefix(ipv4: String): String? {
      val parts = ipv4.trim().split(".")
      if (parts.size != 4) return null
      val octets = parts.map { it.toIntOrNull() ?: return null }
      if (octets.any { it !in 0..255 }) return null
      val isPrivate =
        octets[0] == 10 ||
          (octets[0] == 192 && octets[1] == 168) ||
          (octets[0] == 172 && octets[1] in 16..31)
      return if (isPrivate) "${octets[0]}.${octets[1]}.${octets[2]}" else null
    }

    /**
     * Convierte una frecuencia Wi-Fi en MHz a su número de canal IEEE 802.11 (2.4 GHz, 5 GHz incl. UNII-4 y 6 GHz incl. canal 2).
     */
    fun frequencyToWifiChannel(freqMhz: Int): Int = WifiSpectrumAnalyzer.frequencyToChannel(freqMhz)
  }
}
