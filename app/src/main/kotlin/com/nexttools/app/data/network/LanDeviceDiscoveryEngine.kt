package com.nexttools.app.data.network

import android.os.Build
import com.nexttools.app.core.execution.ResourceBudget
import com.nexttools.app.core.execution.ResourceBudgetGovernor
import com.nexttools.app.core.execution.runSuspendCatching
import com.nexttools.app.domain.model.LanHostItem
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.InputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URI
import kotlin.math.roundToLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Motor avanzado de descubrimiento e identificación de dispositivos en red local (estilo WiFiman / Fing)
 * compatible con Android 8–17 sin Root: combina barrido TCP/ICMP de 16 puertos, NetBIOS NBSTAT (UDP 137
 * con nombre y MAC real), SSDP/UPnP (UDP 1900 + XML), mDNS reverso (UDP 5353), banner HTTP y catálogo OUI.
 */
object LanDeviceDiscoveryEngine {

  private val PROBE_PORTS =
    intArrayOf(22, 53, 80, 135, 139, 443, 445, 548, 554, 631, 3389, 8008, 8009, 8080, 8443, 62078)

  private data class SsdpMetadata(
    val friendlyName: String = "",
    val vendor: String = "",
    val serverBanner: String = "",
  )

  suspend fun scanEnrichedLan(
    localIpv4: String,
    gatewayIp: String,
    gatewayBssid: String = "",
    localDeviceName: String = Build.MODEL,
    budgetProvider: () -> ResourceBudget = { ResourceBudget.normal() },
  ): List<LanHostItem> =
    withContext(Dispatchers.IO) {
      val prefix = NetworkRepository.extractPrivateSubnetPrefix(localIpv4) ?: return@withContext emptyList()
      val arpTable = readSystemNeighborMacs().toMutableMap()
      val cleanBssid = normalizeMac(gatewayBssid)
      if (gatewayIp.isNotBlank() && cleanBssid.isNotBlank() && cleanBssid != "02:00:00:00:00:00") {
        arpTable[gatewayIp] = cleanBssid
      }

      val ssdpMap = discoverSsdpDevicesSafe(prefix)
      val localMac = readOwnInterfaceMac(localIpv4)
      val discovered = mutableListOf<LanHostItem>()

      coroutineScope {
        var octetCursor = 1
        var batchIndex = 0
        while (octetCursor <= 254) {
          ResourceBudgetGovernor.cooperativeThrottleCheck(batchIndex, budgetProvider)
          val step = budgetProvider().lanBatchSize.coerceIn(4, 16)
          val batchEnd = (octetCursor + step - 1).coerceAtMost(254)
          val batch = (octetCursor..batchEnd).toList()
          octetCursor = batchEnd + 1
          batchIndex++
          val results =
            batch
              .map { octet ->
                async(Dispatchers.IO) {
                  ensureActive()
                  val ip = "$prefix.$octet"
                  if (ip == localIpv4) {
                    return@async LanHostItem(
                      ipAddress = ip,
                      latencyMs = 0L,
                      roleLabel = "Este teléfono",
                      hostName = localDeviceName,
                      macAddress = localMac,
                      vendorName = Build.MANUFACTURER.replaceFirstChar { it.uppercase() },
                      deviceType = "Teléfono Android (Actual)",
                      servicesSummary = "Dispositivo local en sesión",
                    )
                  }

                  val startNs = System.nanoTime()
                  val (reachable, openPorts) = probeHostReachabilityAndPorts(ip, ip in ssdpMap || ip in arpTable)
                  if (!reachable) return@async null
                  val latencyMs = ((System.nanoTime() - startNs) / 1_000_000.0).roundToLong().coerceAtLeast(1L)

                  val (nbName, nbMac) = queryNetBiosNodeStatus(ip)
                  val mdnsName = queryReverseMdnsPtr(ip)
                  val dnsName = queryReverseDnsFast(ip)
                  val ssdp = ssdpMap[ip]
                  val httpTitle =
                    if (80 in openPorts || 8080 in openPorts) {
                      readHttpTitleOrServer(ip, if (80 in openPorts) 80 else 8080)
                    } else ""

                  val mac = listOf(nbMac, arpTable[ip].orEmpty()).firstOrNull { it.isNotBlank() }.orEmpty()
                  val vendor =
                    when {
                      ssdp != null && ssdp.vendor.isNotBlank() -> ssdp.vendor
                      mac.isNotBlank() -> resolveVendorFromMac(mac)
                      else -> LanVendorAndProtocolParser.inferVendorFromHints(nbName, mdnsName, httpTitle, ssdp?.serverBanner.orEmpty())
                    }

                  val bestName =
                    listOf(ssdp?.friendlyName.orEmpty(), nbName, mdnsName, dnsName, httpTitle)
                      .map { it.trim() }
                      .firstOrNull { it.isNotBlank() && it != ip }
                      .orEmpty()

                  val deviceType =
                    classifyDeviceType(ip, gatewayIp, openPorts, bestName, vendor, ssdp?.serverBanner.orEmpty())

                  val servicesText =
                    if (openPorts.isNotEmpty()) {
                      openPorts.map { p -> "${LanVendorAndProtocolParser.PORT_SERVICE_NAMES[p] ?: "TCP"}:$p" }.joinToString(" • ")
                    } else if (ssdp != null && ssdp.serverBanner.isNotBlank()) {
                      ssdp.serverBanner.take(42)
                    } else {
                      "Responde ICMP / Red activa"
                    }

                  LanHostItem(
                    ipAddress = ip,
                    latencyMs = latencyMs,
                    roleLabel = deviceType,
                    hostName = bestName,
                    openPorts = openPorts,
                    macAddress = mac,
                    vendorName = vendor,
                    deviceType = deviceType,
                    servicesSummary = servicesText,
                  )
                }
              }
              .awaitAll()
              .filterNotNull()
          discovered.addAll(results)
        }
      }

      discovered.sortedWith(
        compareBy<LanHostItem> {
          when {
            it.ipAddress == gatewayIp -> 0
            it.ipAddress == localIpv4 -> 1
            else -> 2
          }
        }.thenBy { it.ipAddress.substringAfterLast(".").toIntOrNull() ?: 999 }
      )
    }

  private suspend fun probeHostReachabilityAndPorts(ip: String, knownHint: Boolean): Pair<Boolean, List<Int>> {
    currentCoroutineContext().ensureActive()
    val icmpOk = runCatching { InetAddress.getByName(ip).isReachable(170) }.getOrDefault(false)
    val openPorts = mutableListOf<Int>()
    val portsToScan = if (icmpOk || knownHint) PROBE_PORTS else intArrayOf(80, 443, 445, 139, 22, 8080, 62078, 8009)
    for (port in portsToScan) {
      currentCoroutineContext().ensureActive()
      val ok =
        runCatching {
            Socket().use { s ->
              s.connect(InetSocketAddress(ip, port), 110)
              true
            }
          }
          .getOrDefault(false)
      if (ok) openPorts.add(port)
    }
    return (icmpOk || knownHint || openPorts.isNotEmpty()) to openPorts
  }

  internal fun queryNetBiosNodeStatus(ip: String): Pair<String, String> =
    runCatching {
        val request =
          byteArrayOf(
            0x13, 0x37, 0x00, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
            0x20, 0x43, 0x4B, 0x41, 0x41, 0x41, 0x41, 0x41, 0x41, 0x41, 0x41, 0x41,
            0x41, 0x41, 0x41, 0x41, 0x41, 0x41, 0x41, 0x41, 0x41, 0x41, 0x41, 0x41,
            0x41, 0x41, 0x41, 0x41, 0x41, 0x41, 0x41, 0x41, 0x41, 0x00,
            0x00, 0x21, 0x00, 0x01,
          )
        DatagramSocket().use { socket ->
          socket.soTimeout = 250
          socket.send(DatagramPacket(request, request.size, InetAddress.getByName(ip), 137))
          val buf = ByteArray(512)
          val resp = DatagramPacket(buf, buf.size)
          socket.receive(resp)
          parseNetBiosResponse(buf, resp.length)
        }
      }
      .getOrDefault("" to "")

  private fun queryReverseMdnsPtr(ip: String): String =
    runCatching {
        val reversed = ip.split(".").reversed().joinToString(".") + ".in-addr.arpa"
        val out = ByteArrayOutputStream()
        DataOutputStream(out).use { dos ->
          dos.writeShort(0x0000)
          dos.writeShort(0x0000)
          dos.writeShort(1)
          dos.writeShort(0)
          dos.writeShort(0)
          dos.writeShort(0)
          for (label in reversed.split(".")) {
            val b = label.toByteArray(Charsets.US_ASCII)
            dos.writeByte(b.size)
            dos.write(b)
          }
          dos.writeByte(0)
          dos.writeShort(12)
          // Bit QU (0x8001) solicita respuesta unicast directa al puerto efímero del socket
          dos.writeShort(0x8001)
        }
        val query = out.toByteArray()
        DatagramSocket().use { sock ->
          sock.soTimeout = 220
          sock.send(DatagramPacket(query, query.size, InetAddress.getByName("224.0.0.251"), 5353))
          val buf = ByteArray(512)
          val pkt = DatagramPacket(buf, buf.size)
          sock.receive(pkt)
          LanVendorAndProtocolParser.parseMdnsPtrResponse(buf, pkt.length)
        }
      }
      .getOrDefault("")

  private suspend fun queryReverseDnsFast(ip: String): String =
    withTimeoutOrNull(350L) {
        runSuspendCatching {
            val host = InetAddress.getByName(ip).canonicalHostName.orEmpty()
            if (host != ip) host.substringBefore(".local").substringBefore(".lan") else ""
          }
          .getOrDefault("")
      }
      .orEmpty()

  private fun discoverSsdpDevicesSafe(expectedSubnetPrefix: String): Map<String, SsdpMetadata> =
    runCatching {
        val result = mutableMapOf<String, SsdpMetadata>()
        val msg =
          ("M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\nMX: 1\r\nST: ssdp:all\r\n\r\n")
            .toByteArray(Charsets.US_ASCII)
        DatagramSocket().use { sock ->
          sock.soTimeout = 350
          sock.send(DatagramPacket(msg, msg.size, InetAddress.getByName("239.255.255.250"), 1900))
          val deadline = System.currentTimeMillis() + 900L
          val buf = ByteArray(2048)
          while (System.currentTimeMillis() < deadline && result.size < MAX_SSDP_DEVICES) {
            val pkt = DatagramPacket(buf, buf.size)
            try {
              sock.receive(pkt)
            } catch (_: SocketTimeoutException) {
              continue
            } catch (_: Exception) {
              break
            }
            val senderIp = pkt.address?.hostAddress ?: continue
            if (NetworkRepository.extractPrivateSubnetPrefix(senderIp) != expectedSubnetPrefix) continue
            val text = String(buf, 0, pkt.length, Charsets.UTF_8)
            val server =
              Regex("^SERVER:\\s*(.+)$", setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE))
                .find(text)
                ?.groupValues
                ?.get(1)
                ?.trim()
                .orEmpty()
            val location =
              Regex("^LOCATION:\\s*(https?://[^\\s]+)$", setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE))
                .find(text)
                ?.groupValues
                ?.get(1)
                ?.trim()
                .orEmpty()
            val (friendly, maker) =
              if (location.startsWith("http://", ignoreCase = true)) {
                fetchUpnpXmlOverSocket(location, senderIp)
              } else "" to ""
            val prev = result[senderIp]
            result[senderIp] =
              SsdpMetadata(
                friendlyName = friendly.ifBlank { prev?.friendlyName.orEmpty() },
                vendor = maker.ifBlank { prev?.vendor.orEmpty() },
                serverBanner = server.ifBlank { prev?.serverBanner.orEmpty() },
              )
          }
        }
        result
      }
      .getOrDefault(emptyMap())

  /**
   * Valida que la URL LOCATION de SSDP apunte estrictamente a la misma IP privada del emisor,
   * sin credenciales incrustadas ni caracteres de control (inyección CRLF).
   */
  internal fun parseSafeSsdpLocation(locationUrl: String, expectedSenderIp: String): Triple<String, Int, String>? {
    if (locationUrl.length > 512) return null
    if (locationUrl.any { it == '\r' || it == '\n' || it == '\u0000' || it.isWhitespace() }) return null
    if (NetworkRepository.extractPrivateSubnetPrefix(expectedSenderIp) == null) return null
    val uri = runCatching { URI(locationUrl) }.getOrNull() ?: return null
    if (!uri.scheme.equals("http", ignoreCase = true)) return null
    if (!uri.rawUserInfo.isNullOrEmpty()) return null
    val host = uri.host?.trim().orEmpty()
    if (host != expectedSenderIp) return null
    val port = if (uri.port == -1) 80 else uri.port
    if (port !in 1..65535) return null
    val rawPath = uri.rawPath.orEmpty().ifBlank { "/" }
    if (!rawPath.startsWith("/") || rawPath.length > 256) return null
    val rawQuery = uri.rawQuery?.takeIf { it.isNotBlank() && it.length <= 128 }
    val requestTarget = if (rawQuery != null) "$rawPath?$rawQuery" else rawPath
    if (requestTarget.any { it.code < 0x21 || it.code > 0x7E }) return null
    return Triple(host, port, requestTarget)
  }

  /**
   * Lee como máximo [maxBytes] y como máximo durante [maxDurationMs] milisegundos de reloj,
   * bloqueando tanto respuestas infinitas como envíos lentos byte a byte (slow-drip).
   */
  internal fun readBoundedUtf8(
    input: InputStream,
    maxBytes: Int,
    maxDurationMs: Long = MAX_SOCKET_READ_DURATION_MS,
  ): String {
    if (maxBytes <= 0) return ""
    val out = ByteArrayOutputStream(minOf(maxBytes, 4096))
    val buffer = ByteArray(1024)
    var remaining = maxBytes
    val deadlineNs = System.nanoTime() + maxDurationMs.coerceAtLeast(100L) * 1_000_000L
    while (remaining > 0 && System.nanoTime() < deadlineNs) {
      val read = input.read(buffer, 0, minOf(buffer.size, remaining))
      if (read <= 0) break
      out.write(buffer, 0, read)
      remaining -= read
    }
    return out.toString(Charsets.UTF_8.name())
  }

  private fun fetchUpnpXmlOverSocket(locationUrl: String, expectedSenderIp: String): Pair<String, String> =
    runCatching {
        val (host, port, path) = parseSafeSsdpLocation(locationUrl, expectedSenderIp) ?: return "" to ""
        Socket().use { s ->
          s.soTimeout = 450
          s.connect(InetSocketAddress(host, port), 350)
          val request = "GET $path HTTP/1.0\r\nHost: $host:$port\r\nConnection: close\r\n\r\n"
          s.getOutputStream().write(request.toByteArray(Charsets.US_ASCII))
          val body = readBoundedUtf8(s.getInputStream(), MAX_UPNP_XML_BYTES)
          val friendly =
            Regex("<friendlyName>([^<]{2,60})</friendlyName>", RegexOption.IGNORE_CASE).find(body)?.groupValues?.get(1)?.trim().orEmpty()
          val maker =
            Regex("<manufacturer>([^<]{2,40})</manufacturer>", RegexOption.IGNORE_CASE).find(body)?.groupValues?.get(1)?.trim().orEmpty()
          friendly to maker
        }
      }
      .getOrDefault("" to "")

  private fun readHttpTitleOrServer(ip: String, port: Int): String =
    runCatching {
        if (NetworkRepository.extractPrivateSubnetPrefix(ip) == null) return ""
        Socket().use { s ->
          s.soTimeout = 350
          s.connect(InetSocketAddress(ip, port), 260)
          val request = "GET / HTTP/1.0\r\nHost: $ip\r\nConnection: close\r\n\r\n"
          s.getOutputStream().write(request.toByteArray(Charsets.US_ASCII))
          val raw = readBoundedUtf8(s.getInputStream(), MAX_HTTP_BANNER_BYTES)
          val title =
            Regex("<title>([^<]{2,48})</title>", RegexOption.IGNORE_CASE)
              .find(raw)
              ?.groupValues
              ?.get(1)
              ?.replace(Regex("\\s+"), " ")
              ?.trim()
              .orEmpty()
          if (title.isNotBlank() && !title.contains("404") && !title.contains("Redirect", true)) return@use title
          Regex("^Server:\\s*(.+)$", setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE))
            .find(raw)
            ?.groupValues
            ?.get(1)
            ?.trim()
            ?.take(36)
            .orEmpty()
        }
      }
      .getOrDefault("")

  private const val MAX_SSDP_DEVICES = 128
  private const val MAX_UPNP_XML_BYTES = 8_192
  private const val MAX_HTTP_BANNER_BYTES = 4_096
  private const val MAX_SOCKET_READ_DURATION_MS = 900L

  private fun readSystemNeighborMacs(): Map<String, String> =
    runCatching {
        val map = mutableMapOf<String, String>()
        val arpFile = File("/proc/net/arp")
        if (arpFile.canRead()) {
          arpFile.useLines { lines ->
            lines.drop(1).forEach { line ->
              val cols = line.trim().split(Regex("\\s+"))
              if (cols.size >= 4) {
                val mac = normalizeMac(cols[3])
                if (mac.isNotBlank() && mac != "00:00:00:00:00:00") map[cols[0]] = mac
              }
            }
          }
        }
        map
      }
      .getOrDefault(emptyMap())

  private fun readOwnInterfaceMac(localIpv4: String): String =
    runCatching {
        val iface = NetworkInterface.getByInetAddress(InetAddress.getByName(localIpv4))
        val hw = iface?.hardwareAddress ?: return ""
        val mac = hw.joinToString(":") { "%02X".format(it.toInt() and 0xFF) }
        if (mac == "02:00:00:00:00:00") "" else mac
      }
      .getOrDefault("")

  internal fun parseNetBiosResponse(buf: ByteArray, length: Int): Pair<String, String> =
    LanVendorAndProtocolParser.parseNetBiosResponse(buf, length)

  internal fun normalizeMac(raw: String): String = LanVendorAndProtocolParser.normalizeMac(raw)

  internal fun resolveVendorFromMac(mac: String): String = LanVendorAndProtocolParser.resolveVendorFromMac(mac)

  internal fun classifyDeviceType(
    ip: String,
    gatewayIp: String,
    openPorts: List<Int>,
    name: String,
    vendor: String,
    serverBanner: String = "",
  ): String = LanVendorAndProtocolParser.classifyDeviceType(ip, gatewayIp, openPorts, name, vendor, serverBanner)
}
