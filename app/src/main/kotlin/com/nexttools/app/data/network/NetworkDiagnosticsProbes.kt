package com.nexttools.app.data.network

import android.os.Build
import com.nexttools.app.core.execution.ResourceBudget
import com.nexttools.app.core.notification.SystemNotificationHelper
import com.nexttools.app.domain.model.LanHostItem
import com.nexttools.app.domain.model.NetworkDiagnosticResult
import java.io.ByteArrayOutputStream
import java.io.InputStream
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Sondas activas de red con cancelación cooperativa real y timeouts estrictos por socket/HTTPS:
 * IP pública bajo demanda, latencia TCP/ICMP, velocidad HTTPS, escáner LAN RFC 1918, DNS y TLS X.509.
 */
object NetworkDiagnosticsProbes {

  private val IPV6_SIMPLE_REGEX = Regex("^[0-9a-fA-F:]{2,45}$")

  /**
   * Lee como máximo [maxBytes] de un flujo HTTP/HTTPS para evitar agotamiento de memoria.
   */
  internal fun readBoundedStreamText(input: InputStream, maxBytes: Int): String {
    if (maxBytes <= 0) return ""
    val out = ByteArrayOutputStream(minOf(maxBytes, 4096))
    val buffer = ByteArray(1024)
    var remaining = maxBytes
    while (remaining > 0) {
      val read = input.read(buffer, 0, minOf(buffer.size, remaining))
      if (read <= 0) break
      out.write(buffer, 0, read)
      remaining -= read
    }
    return out.toString(Charsets.UTF_8.name())
  }

  /**
   * Valida que la respuesta de IP pública corresponda estrictamente a una dirección IPv4 o IPv6.
   */
  internal fun isValidPublicIpResponse(raw: String): Boolean {
    val trimmed = raw.trim()
    if (trimmed.isEmpty() || trimmed.length > 45 || trimmed.any { it.isWhitespace() }) return false
    if (trimmed.contains('.')) {
      val parts = trimmed.split('.')
      if (parts.size != 4) return false
      return parts.all { part ->
        part.isNotEmpty() && part.length <= 3 && part.all { it.isDigit() } && (part.toIntOrNull() in 0..255)
      }
    }
    return trimmed.contains(':') && IPV6_SIMPLE_REGEX.matches(trimmed)
  }

  suspend fun fetchPublicIp(): String =
    withContext(Dispatchers.IO) {
      val conn =
        (URL("https://api.ipify.org").openConnection() as HttpsURLConnection).apply {
          requestMethod = "GET"
          connectTimeout = 5000
          readTimeout = 5000
          instanceFollowRedirects = false
        }
      try {
        ensureActive()
        if (conn.responseCode == 200) {
          val candidate = conn.inputStream.use { readBoundedStreamText(it, 64) }.trim()
          if (isValidPublicIpResponse(candidate)) candidate else "Respuesta inválida del servidor"
        } else {
          "Error HTTP ${conn.responseCode}"
        }
      } catch (e: Exception) {
        if (e is CancellationException) throw e
        "No disponible (${SystemNotificationHelper.translateThrowableToSpanish(e)})"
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
          } catch (e: Exception) {
            if (e is CancellationException) throw e
            try {
              InetAddress.getByName(host).isReachable(2500)
            } catch (inner: Exception) {
              if (inner is CancellationException) throw inner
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

  /**
   * Mide latencia real en milisegundos contra el router local (`gatewayIp`) sin tráfico externo:
   * combina `isReachable` y conexión TCP corta a puertos habituales del router (incluso RST rápido)
   * para devolver la mediana real en 100 % red local.
   */
  suspend fun probeRouterLatencyMs(gatewayIp: String, attempts: Int = 3): Long? =
    withContext(Dispatchers.IO) {
      val host = NetworkRepository.sanitizeHostInput(gatewayIp)
      if (!NetworkRepository.isValidHost(host)) return@withContext null
      val safeAttempts = attempts.coerceIn(1, 5)
      val samples = ArrayList<Long>(safeAttempts)
      repeat(safeAttempts) {
        ensureActive()
        val rtt = measureSingleRouterProbeMs(host)
        if (rtt != null) samples.add(rtt)
      }
      if (samples.isEmpty()) return@withContext null
      samples.sort()
      samples[samples.size / 2].coerceAtLeast(1L)
    }

  private fun measureSingleRouterProbeMs(host: String): Long? {
    val startNs = System.nanoTime()
    val reachable =
      runCatching { InetAddress.getByName(host).isReachable(350) }.getOrDefault(false)
    if (reachable) {
      return ((System.nanoTime() - startNs) / 1_000_000.0).roundToLong().coerceAtLeast(1L)
    }
    for (port in intArrayOf(80, 53, 443)) {
      val tcpStartNs = System.nanoTime()
      try {
        Socket().use { socket ->
          socket.connect(InetSocketAddress(host, port), 350)
          return ((System.nanoTime() - tcpStartNs) / 1_000_000.0).roundToLong().coerceAtLeast(1L)
        }
      } catch (e: java.net.ConnectException) {
        // TCP RST inmediato del router local confirma respuesta real y RTT exacto sin Root
        return ((System.nanoTime() - tcpStartNs) / 1_000_000.0).roundToLong().coerceAtLeast(1L)
      } catch (e: Exception) {
        if (e is CancellationException) throw e
      }
    }
    return null
  }

  suspend fun runDownloadSpeedTest(): NetworkDiagnosticResult =
    withContext(Dispatchers.IO) {
      val testUrl = "https://speed.cloudflare.com/__down?bytes=5000000"
      var conn: HttpsURLConnection? = null
      try {
        ensureActive()
        conn =
          (URL(testUrl).openConnection() as HttpsURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 6000
            readTimeout = 8000
            instanceFollowRedirects = false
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

        val buffer = ByteArray(32 * 1024)
        var totalBytes = 0L
        val maxBytes = 5_000_000L
        // Cronometra estrictamente la transferencia real tras HTTP 200 (excluye handshake TCP/TLS)
        val transferStartNs = System.nanoTime()
        val readDeadlineNs = transferStartNs + 6_000_000_000L
        conn.inputStream.use { input ->
          while (totalBytes < maxBytes && System.nanoTime() < readDeadlineNs) {
            ensureActive()
            val read = input.read(buffer)
            if (read == -1) break
            totalBytes += read
          }
        }
        val elapsedSec = ((System.nanoTime() - transferStartNs) / 1_000_000_000.0).coerceAtLeast(0.05)
        val mbps = ((totalBytes * 8.0) / (elapsedSec * 1_000_000.0)).toFloat()
        val megabytesPerSec = mbps / 8f
        val elapsedMs = (elapsedSec * 1000.0).roundToLong()

        val log = buildString {
          appendLine("Prueba de descarga cifrada HTTPS (Cloudflare Edge)")
          appendLine(
            "Datos descargados: ${String.format(Locale.getDefault(), "%.2f MB", totalBytes / (1024.0 * 1024.0))}"
          )
          appendLine("Tiempo de transferencia: $elapsedMs ms")
          appendLine(
            String.format(
              Locale.getDefault(),
              "Velocidad real: %.1f Mbps (≈ %.1f MB/s reales)",
              mbps,
              megabytesPerSec,
            )
          )
          append("Nota: 1 MB/s equivale a 8 Mbps contratados por tu proveedor.")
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
        if (e is CancellationException) throw e
        NetworkDiagnosticResult(
          toolName = "Velocidad HTTPS",
          targetHost = "speed.cloudflare.com",
          success = false,
          reportLog = "No fue posible completar la medición de descarga: ${SystemNotificationHelper.translateThrowableToSpanish(e)}.",
        )
      } finally {
        conn?.disconnect()
      }
    }

  suspend fun scanLocalNetwork(
    localIpv4: String,
    gatewayIp: String,
    gatewayBssid: String = "",
    localDeviceName: String = Build.MODEL,
    budgetProvider: () -> ResourceBudget = { ResourceBudget.normal() },
  ): List<LanHostItem> =
    LanDeviceDiscoveryEngine.scanEnrichedLan(
      localIpv4 = localIpv4,
      gatewayIp = gatewayIp,
      gatewayBssid = gatewayBssid,
      localDeviceName = localDeviceName,
      budgetProvider = budgetProvider,
    )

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
        if (e is CancellationException) throw e
        NetworkDiagnosticResult(
          toolName = "Resolución DNS",
          targetHost = host,
          success = false,
          reportLog = "No fue posible resolver $host: ${SystemNotificationHelper.translateThrowableToSpanish(e)}.",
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
            instanceFollowRedirects = false
          }
        val statusCode = conn.responseCode
        val redirectLocation = conn.getHeaderField("Location")?.trim()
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
          if (statusCode in 300..399 && !redirectLocation.isNullOrBlank()) {
            appendLine("Redirección HTTP: $statusCode → $redirectLocation")
          }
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
        if (e is CancellationException) throw e
        NetworkDiagnosticResult(
          toolName = "Auditoría HTTPS",
          targetHost = host,
          success = false,
          reportLog = "Fallo en negociación HTTPS con $targetUrl: ${SystemNotificationHelper.translateThrowableToSpanish(e)}.",
        )
      } finally {
        conn?.disconnect()
      }
    }
}
