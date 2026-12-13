package com.nexttools.app.data.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.ScanResult
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.telephony.TelephonyManager
import com.nexttools.app.domain.model.NetworkDiagnosticResult
import com.nexttools.app.domain.model.NetworkSnapshot
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import kotlin.math.roundToLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext

/**
 * Repositorio de red y diagnóstico activo con protección OWASP contra inyección de argumentos
 * y medición real de sockets TCP/TLS (corrigiendo el falso positivo offline de 0ms en CoreV).
 */
class NetworkRepository(private val context: Context) {

  private val connectivityManager by lazy {
    context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
  }

  private val wifiManager by lazy {
    context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
  }

  private val telephonyManager by lazy {
    context.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
  }

  /**
   * Emite el estado actualizado de conectividad e interfaces locales cada 3 segundos.
   */
  fun observeNetwork(intervalMs: Long = 3000L): Flow<NetworkSnapshot> =
    flow {
        while (true) {
          emit(captureNetworkSnapshot())
          delay(intervalMs)
        }
      }
      .flowOn(Dispatchers.IO)

  /**
   * Captura la configuración actual de las interfaces de red del teléfono.
   */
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

    val carrierName =
      try {
        telephonyManager.networkOperatorName.orEmpty()
      } catch (_: Exception) {
        ""
      }

    return NetworkSnapshot(
      transportType = transportLabel,
      isConnected = isConnected,
      localIpv4 = ipv4.ifEmpty { "No asignada" },
      localIpv6 = ipv6.ifEmpty { "No asignada" },
      wifiSsid = wifiDetails?.ssid.orEmpty(),
      wifiStandard = wifiDetails?.standard.orEmpty(),
      wifiRssiDbm = wifiDetails?.rssi ?: 0,
      wifiLinkSpeedMbps = wifiDetails?.linkSpeedMbps ?: 0,
      wifiFrequencyMhz = wifiDetails?.frequencyMhz ?: 0,
      wifiChannel = frequencyToWifiChannel(wifiDetails?.frequencyMhz ?: 0),
      gatewayIp = gateway.ifEmpty { wifiDetails?.dhcpGateway.orEmpty() },
      dnsServers = dnsList,
      mobileCarrier = carrierName,
      mobileGeneration = if (isCellular) "Red Celular Activa" else "",
    )
  }

  /**
   * Obtiene la dirección IP pública real mediante conexión HTTPS cifrada bajo solicitud explícita.
   */
  suspend fun fetchPublicIp(): String =
    withContext(Dispatchers.IO) {
      val conn = (URL("https://api.ipify.org").openConnection() as HttpsURLConnection).apply {
        requestMethod = "GET"
        connectTimeout = 5000
        readTimeout = 5000
      }
      try {
        if (conn.responseCode == 200) {
          conn.inputStream.bufferedReader().use { it.readText().trim() }
        } else {
          "Error HTTP ${conn.responseCode}"
        }
      } catch (e: Exception) {
        "No disponible (${e.javaClass.simpleName})"
      } finally {
        conn.disconnect()
      }
    }

  /**
   * Mide la latencia TCP/ICMP real abriendo sockets reales contra el puerto 443 (o eco ICMP).
   */
  suspend fun runLatencyProbe(rawHost: String, attempts: Int = 4): NetworkDiagnosticResult =
    withContext(Dispatchers.IO) {
      val host = sanitizeHostInput(rawHost)
      if (!isValidHost(host)) {
        return@withContext NetworkDiagnosticResult(
          toolName = "Latencia TCP",
          targetHost = rawHost,
          success = false,
          reportLog = "Host rechazado por validación de seguridad OWASP. Usa un dominio o IP válida (ej. 1.1.1.1 o google.com).",
        )
      }

      val samples = mutableListOf<Long>()
      val log = StringBuilder("Prueba de latencia real hacia $host (TCP:443 / ICMP)\n\n")

      repeat(attempts) { index ->
        val startNs = System.nanoTime()
        val reached =
          try {
            Socket().use { socket ->
              socket.connect(InetSocketAddress(host, 443), 2500)
              true
            }
          } catch (_: Exception) {
            try {
              InetAddress.getByName(host).isReachable(2500)
            } catch (_: Exception) {
              false
            }
          }
        val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000.0).roundToLong()

        if (reached) {
          samples.add(elapsedMs)
          log.appendLine("Intento #${index + 1}: Respuesta en ${elapsedMs} ms")
        } else {
          log.appendLine("Intento #${index + 1}: Tiempo agotado (>2500 ms)")
        }
      }

      val avg = if (samples.isNotEmpty()) samples.average().roundToLong() else 0L
      if (samples.isNotEmpty()) {
        log.appendLine("\n--- Resumen Estadístico ---")
        log.appendLine("Recibidos: ${samples.size}/$attempts")
        log.appendLine("Mín: ${samples.min()} ms | Prom: $avg ms | Máx: ${samples.max()} ms")
      }

      NetworkDiagnosticResult(
        toolName = "Latencia TCP",
        targetHost = host,
        success = samples.isNotEmpty(),
        averageLatencyMs = avg,
        reportLog = log.toString().trim(),
      )
    }

  /**
   * Resuelve todos los registros IPv4/IPv6 asociados a un nombre de dominio validado.
   */
  suspend fun runDnsLookup(rawHost: String): NetworkDiagnosticResult =
    withContext(Dispatchers.IO) {
      val host = sanitizeHostInput(rawHost)
      if (!isValidHost(host)) {
        return@withContext NetworkDiagnosticResult(
          toolName = "Resolución DNS",
          targetHost = rawHost,
          success = false,
          reportLog = "Dominio inválido. Ingresa un nombre de host válido sin rutas ni símbolos especiales.",
        )
      }

      try {
        val startNs = System.nanoTime()
        val records = InetAddress.getAllByName(host)
        val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000.0).roundToLong()
        val log = StringBuilder("Registros DNS resueltos para $host (${elapsedMs} ms):\n\n")
        records.forEachIndexed { i, addr ->
          val family = if (addr is Inet6Address) "IPv6" else "IPv4"
          log.appendLine("${i + 1}. [$family] ${addr.hostAddress}")
        }

        NetworkDiagnosticResult(
          toolName = "Resolución DNS",
          targetHost = host,
          success = records.isNotEmpty(),
          averageLatencyMs = elapsedMs,
          reportLog = log.toString().trim(),
        )
      } catch (e: Exception) {
        NetworkDiagnosticResult(
          toolName = "Resolución DNS",
          targetHost = host,
          success = false,
          reportLog = "No fue posible resolver $host: ${e.message}",
        )
      }
    }

  /**
   * Audita cabeceras y tiempos de respuesta TLS/HTTPS contra un dominio permitido.
   */
  suspend fun runHttpsAudit(rawHost: String): NetworkDiagnosticResult =
    withContext(Dispatchers.IO) {
      val host = sanitizeHostInput(rawHost)
      if (!isValidHost(host)) {
        return@withContext NetworkDiagnosticResult(
          toolName = "Auditoría HTTPS",
          targetHost = rawHost,
          success = false,
          reportLog = "Dominio inválido para auditoría HTTPS. Usa un dominio limpio como cloudflare.com.",
        )
      }

      val targetUrl = "https://$host"
      var conn: HttpsURLConnection? = null
      try {
        val startNs = System.nanoTime()
        conn = (URL(targetUrl).openConnection() as HttpsURLConnection).apply {
          requestMethod = "HEAD"
          connectTimeout = 6000
          readTimeout = 6000
          instanceFollowRedirects = true
        }
        val statusCode = conn.responseCode
        val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000.0).roundToLong()
        val cipher = runCatching { conn.cipherSuite }.getOrDefault("TLS Activo")
        val serverHeader = conn.getHeaderField("Server") ?: "Oculto por endurecimiento"
        val hsts = if (conn.getHeaderField("Strict-Transport-Security") != null) "Activo (HSTS)" else "No declarado"

        val log = buildString {
          appendLine("Endpoint: $targetUrl")
          appendLine("Estado HTTP: $statusCode ${conn.responseMessage.orEmpty()}")
          appendLine("Tiempo TLS + Respuesta: $elapsedMs ms")
          appendLine("Suite Cifrada: $cipher")
          appendLine("Política HSTS: $hsts")
          append("Servidor reportado: $serverHeader")
        }

        NetworkDiagnosticResult(
          toolName = "Auditoría HTTPS",
          targetHost = host,
          success = statusCode in 200..399,
          averageLatencyMs = elapsedMs,
          reportLog = log,
        )
      } catch (e: Exception) {
        NetworkDiagnosticResult(
          toolName = "Auditoría HTTPS",
          targetHost = host,
          success = false,
          reportLog = "Fallo en negociación HTTPS con $targetUrl: ${e.message}",
        )
      } finally {
        conn?.disconnect()
      }
    }

  private data class WifiSnapshotInternal(
    val ssid: String,
    val standard: String,
    val rssi: Int,
    val linkSpeedMbps: Int,
    val frequencyMhz: Int,
    val dhcpGateway: String,
  )

  @Suppress("DEPRECATION")
  private fun extractWifiDetails(caps: NetworkCapabilities?): WifiSnapshotInternal? =
    try {
      val info: WifiInfo =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
          (caps?.transportInfo as? WifiInfo) ?: wifiManager.connectionInfo ?: return null
        } else {
          wifiManager.connectionInfo ?: return null
        }

      val cleanSsid =
        info.ssid
          ?.removePrefix("\"")
          ?.removeSuffix("\"")
          ?.takeIf { it != "<unknown ssid>" }
          ?: "Wi-Fi Activo (SSID protegido por ubicación)"

      val standardStr =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
          when (info.wifiStandard) {
            ScanResult.WIFI_STANDARD_11AX -> "Wi-Fi 6 (802.11ax)"
            ScanResult.WIFI_STANDARD_11AC -> "Wi-Fi 5 (802.11ac)"
            ScanResult.WIFI_STANDARD_11N -> "Wi-Fi 4 (802.11n)"
            ScanResult.WIFI_STANDARD_LEGACY -> "802.11a/b/g"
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

      WifiSnapshotInternal(
        ssid = cleanSsid,
        standard = standardStr,
        rssi = info.rssi,
        linkSpeedMbps = info.linkSpeed.coerceAtLeast(0),
        frequencyMhz = info.frequency.coerceAtLeast(0),
        dhcpGateway = gwIp,
      )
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
    private val HOST_ALLOWLIST_REGEX = Regex("^[a-zA-Z0-9]([a-zA-Z0-9.-]{0,251}[a-zA-Z0-9])?$")

    /**
     * Limpia prefijos http/https y barras residuales ingresadas por el usuario.
     */
    fun sanitizeHostInput(input: String): String {
      return input
        .trim()
        .removePrefix("https://")
        .removePrefix("http://")
        .substringBefore("/")
        .substringBefore(":")
        .trim()
    }

    /**
     * Valida estrictamente un nombre de dominio o IPv4 para prevenir inyección de comandos o SSRF malformado.
     */
    fun isValidHost(sanitizedHost: String): Boolean {
      if (sanitizedHost.isBlank() || sanitizedHost.length > 253) return false
      if (sanitizedHost.startsWith("-") || sanitizedHost.contains("..")) return false
      return HOST_ALLOWLIST_REGEX.matches(sanitizedHost)
    }

    /**
     * Calcula el canal Wi-Fi correspondiente a la frecuencia en MHz (bandas 2.4 GHz, 5 GHz y 6 GHz).
     */
    fun frequencyToWifiChannel(freqMhz: Int): Int =
      when {
        freqMhz == 2484 -> 14
        freqMhz in 2412..2472 -> (freqMhz - 2412) / 5 + 1
        freqMhz in 5170..5825 -> (freqMhz - 5180) / 5 + 36
        freqMhz in 5955..7115 -> (freqMhz - 5955) / 5 + 1
        else -> 0
      }
  }
}
