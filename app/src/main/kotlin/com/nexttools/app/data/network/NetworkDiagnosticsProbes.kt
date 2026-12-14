package com.nexttools.app.data.network

import android.os.Build
import com.nexttools.app.core.execution.runSuspendCatching
import com.nexttools.app.domain.model.LanHostItem
import com.nexttools.app.domain.model.NetworkDiagnosticResult
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Locale
import javax.net.ssl.HttpsURLConnection
import kotlin.math.roundToLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Sondas activas de red con cancelación cooperativa real y timeouts estrictos por socket/HTTPS:
 * IP pública bajo demanda, latencia TCP/ICMP, velocidad HTTPS, escáner LAN RFC 1918, DNS y TLS X.509.
 */
object NetworkDiagnosticsProbes {

  suspend fun fetchPublicIp(): String =
    withContext(Dispatchers.IO) {
      val conn =
        (URL("https://api.ipify.org").openConnection() as HttpsURLConnection).apply {
          requestMethod = "GET"
          connectTimeout = 5000
          readTimeout = 5000
        }
      try {
        ensureActive()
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

  suspend fun runLatencyProbe(rawHost: String, attempts: Int = 5): NetworkDiagnosticResult =
    withContext(Dispatchers.IO) {
      val host = NetworkRepository.sanitizeHostInput(rawHost)
      if (!NetworkRepository.isValidHost(host)) {
        return@withContext NetworkDiagnosticResult(
          toolName = "Latencia TCP",
          targetHost = rawHost,
          success = false,
          packetLossPercent = 100,
          reportLog = "Host rechazado por validación de seguridad. Usa un dominio o IP válida.",
        )
      }

      val samples = mutableListOf<Long>()
      val log = StringBuilder("Prueba de latencia real hacia $host (TCP:443 / ICMP)\n\n")

      repeat(attempts) { index ->
        ensureActive()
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
          log.appendLine("Intento #${index + 1}: Respuesta en $elapsedMs ms")
        } else {
          log.appendLine("Intento #${index + 1}: Tiempo agotado (>2500 ms)")
        }
      }

      val avg = if (samples.isNotEmpty()) samples.average().roundToLong() else 0L
      val jitter = NetworkRepository.calculateJitterMs(samples)
      val packetLoss = NetworkRepository.calculatePacketLossPercent(attempts, samples.size)

      log.appendLine("\n--- Resumen Estadístico ---")
      log.appendLine("Recibidos: ${samples.size}/$attempts (Pérdida: $packetLoss%)")
      if (samples.isNotEmpty()) {
        log.appendLine("Mín: ${samples.min()} ms | Prom: $avg ms | Máx: ${samples.max()} ms")
        log.appendLine("Estabilidad (Jitter): $jitter ms")
      }

      NetworkDiagnosticResult(
        toolName = "Latencia TCP",
        targetHost = host,
        success = samples.isNotEmpty(),
        averageLatencyMs = avg,
        jitterMs = jitter,
        packetLossPercent = packetLoss,
        reportLog = log.toString().trim(),
      )
    }

  suspend fun runDownloadSpeedTest(): NetworkDiagnosticResult =
    withContext(Dispatchers.IO) {
      val testUrl = "https://speed.cloudflare.com/__down?bytes=2000000"
      var conn: HttpsURLConnection? = null
      try {
        ensureActive()
        val startNs = System.nanoTime()
        conn =
          (URL(testUrl).openConnection() as HttpsURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 6000
            readTimeout = 8000
            setRequestProperty("Cache-Control", "no-cache")
          }
        val code = conn.responseCode
        if (code != 200) {
          return@withContext NetworkDiagnosticResult(
            toolName = "Velocidad HTTPS",
            targetHost = "speed.cloudflare.com",
            success = false,
            reportLog = "Servidor de prueba respondió HTTP $code.",
          )
        }

        val buffer = ByteArray(16 * 1024)
        var totalBytes = 0L
        val maxBytes = 3_000_000L
        conn.inputStream.use { input ->
          while (totalBytes < maxBytes) {
            ensureActive()
            val read = input.read(buffer)
            if (read == -1) break
            totalBytes += read
          }
        }
        val elapsedSec = ((System.nanoTime() - startNs) / 1_000_000_000.0).coerceAtLeast(0.05)
        val mbps = ((totalBytes * 8.0) / (elapsedSec * 1_000_000.0)).toFloat()
        val elapsedMs = (elapsedSec * 1000.0).roundToLong()

        val log = buildString {
          appendLine("Prueba de descarga cifrada HTTPS (Cloudflare Edge)")
          appendLine(
            "Datos descargados: ${String.format(Locale.getDefault(), "%.2f MB", totalBytes / (1024.0 * 1024.0))}"
          )
          appendLine("Tiempo total: $elapsedMs ms")
          append("Velocidad real medida: ${String.format(Locale.getDefault(), "%.1f Mbps", mbps)}")
        }

        NetworkDiagnosticResult(
          toolName = "Velocidad HTTPS",
          targetHost = "speed.cloudflare.com",
          success = totalBytes > 0L,
          averageLatencyMs = elapsedMs,
          downloadSpeedMbps = mbps,
          reportLog = log,
        )
      } catch (e: Exception) {
        NetworkDiagnosticResult(
          toolName = "Velocidad HTTPS",
          targetHost = "speed.cloudflare.com",
          success = false,
          reportLog = "No fue posible completar la medición de descarga: ${e.message}",
        )
      } finally {
        conn?.disconnect()
      }
    }

  suspend fun scanLocalNetwork(localIpv4: String, gatewayIp: String): List<LanHostItem> =
    withContext(Dispatchers.IO) {
      val prefix = NetworkRepository.extractPrivateSubnetPrefix(localIpv4) ?: return@withContext emptyList()
      val discovered = mutableListOf<LanHostItem>()
      val candidateSuffixes = (1..254).toList()

      coroutineScope {
        for (batch in candidateSuffixes.chunked(32)) {
          ensureActive()
          val batchResults =
            batch
              .map { hostOctet ->
                async(Dispatchers.IO) {
                  ensureActive()
                  val ip = "$prefix.$hostOctet"
                  if (ip == localIpv4) {
                    return@async LanHostItem(ip, 0L, "Este equipo", Build.MODEL)
                  }
                  val startNs = System.nanoTime()
                  val (reachable, openPorts) = probeLanHostWithPorts(ip)
                  if (!reachable) return@async null

                  val ms = ((System.nanoTime() - startNs) / 1_000_000.0).roundToLong().coerceAtLeast(1L)
                  val resolvedName =
                    withTimeoutOrNull(450L) {
                        runSuspendCatching {
                            val candidate = InetAddress.getByName(ip).canonicalHostName.orEmpty()
                            if (candidate != ip) candidate.substringBefore(".local") else ""
                          }
                          .getOrDefault("")
                      }
                      .orEmpty()
                  val role =
                    when {
                      ip == gatewayIp -> "Router / Puerta de enlace"
                      openPorts.contains(22) -> "Servidor / Dispositivo SSH"
                      openPorts.contains(80) || openPorts.contains(443) || openPorts.contains(8080) ->
                        "Panel Web / IoT"
                      else -> "Dispositivo activo"
                    }
                  LanHostItem(ip, ms, role, resolvedName, openPorts)
                }
              }
              .awaitAll()
              .filterNotNull()
          discovered.addAll(batchResults)
        }
      }

      discovered.sortedBy { it.ipAddress.substringAfterLast(".").toIntOrNull() ?: 999 }
    }

  private fun probeLanHostWithPorts(ip: String): Pair<Boolean, List<Int>> {
    val icmpOk = runCatching { InetAddress.getByName(ip).isReachable(160) }.getOrDefault(false)
    val openPorts = mutableListOf<Int>()
    for (port in intArrayOf(22, 80, 443, 8080)) {
      val connected =
        runCatching {
            Socket().use { s ->
              s.connect(InetSocketAddress(ip, port), 120)
              true
            }
          }
          .getOrDefault(false)
      if (connected) openPorts.add(port)
    }
    return (icmpOk || openPorts.isNotEmpty()) to openPorts
  }

  suspend fun runDnsLookup(rawHost: String): NetworkDiagnosticResult =
    withContext(Dispatchers.IO) {
      val host = NetworkRepository.sanitizeHostInput(rawHost)
      if (!NetworkRepository.isValidHost(host)) {
        return@withContext NetworkDiagnosticResult(
          toolName = "Resolución DNS",
          targetHost = rawHost,
          success = false,
          reportLog = "Dominio inválido. Ingresa un host válido sin rutas ni símbolos especiales.",
        )
      }
      try {
        ensureActive()
        val startNs = System.nanoTime()
        val records = InetAddress.getAllByName(host)
        val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000.0).roundToLong()
        val log = StringBuilder("Registros DNS resueltos para $host ($elapsedMs ms):\n\n")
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

  suspend fun runHttpsAudit(rawHost: String): NetworkDiagnosticResult =
    withContext(Dispatchers.IO) {
      val host = NetworkRepository.sanitizeHostInput(rawHost)
      if (!NetworkRepository.isValidHost(host)) {
        return@withContext NetworkDiagnosticResult(
          toolName = "Auditoría HTTPS",
          targetHost = rawHost,
          success = false,
          reportLog = "Dominio inválido para auditoría HTTPS.",
        )
      }
      val targetUrl = "https://$host"
      var conn: HttpsURLConnection? = null
      try {
        ensureActive()
        val startNs = System.nanoTime()
        conn =
          (URL(targetUrl).openConnection() as HttpsURLConnection).apply {
            requestMethod = "HEAD"
            connectTimeout = 6000
            readTimeout = 6000
            instanceFollowRedirects = true
          }
        val statusCode = conn.responseCode
        val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000.0).roundToLong()
        val cipher = runCatching { conn.cipherSuite }.getOrDefault("TLS Activo")
        val serverHeader = conn.getHeaderField("Server") ?: "Oculto por endurecimiento"
        val hsts =
          if (conn.getHeaderField("Strict-Transport-Security") != null) "Activo (HSTS)"
          else "No declarado"

        val x509 =
          runCatching { conn.serverCertificates.firstOrNull() as? X509Certificate }.getOrNull()
        val certIssuer =
          x509?.issuerX500Principal?.name?.let { NetworkRepository.extractCommonName(it) }
        val certExpiryDate = x509?.notAfter
        val daysRemaining =
          certExpiryDate?.let { NetworkRepository.calculateCertificateDaysRemaining(it.time) }
        val expiryFormatted =
          certExpiryDate?.let { SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(it) }

        val log = buildString {
          appendLine("Endpoint: $targetUrl")
          appendLine("Estado HTTP: $statusCode ${conn.responseMessage.orEmpty()}")
          appendLine("Tiempo TLS + Respuesta: $elapsedMs ms")
          appendLine("Suite Cifrada: $cipher")
          appendLine("Política HSTS: $hsts")
          if (certIssuer != null) appendLine("Emisor Certificado: $certIssuer")
          if (expiryFormatted != null && daysRemaining != null) {
            val statusCert =
              when {
                daysRemaining < 0L -> "VENCIDO"
                daysRemaining <= 20L -> "Próximo a vencer"
                else -> "Vigente"
              }
            appendLine("Vigencia TLS: $expiryFormatted ($daysRemaining días • $statusCert)")
          }
          append("Servidor reportado: $serverHeader")
        }

        NetworkDiagnosticResult(
          toolName = "Auditoría HTTPS",
          targetHost = host,
          success = statusCode in 200..399,
          averageLatencyMs = elapsedMs,
          tlsCertDaysRemaining = daysRemaining,
          tlsCertIssuer = certIssuer,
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
}
