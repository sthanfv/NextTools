package com.nexttools.app.data.network

import androidx.compose.runtime.Immutable
import com.nexttools.app.domain.model.NetworkDiagnosticResult
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Nivel cualitativo de estabilidad de red para interpretar Jitter, latencia y pérdida de paquetes.
 */
enum class StabilityTier(val badgeLabel: String) {
  EXCELENTE("Excelente"),
  ESTABLE("Estable"),
  REGULAR("Regular"),
  INESTABLE("Inestable"),
}

/**
 * Veredicto humano en español derivado de latencia media, variación (Jitter) y cortes (pérdida de paquetes).
 */
@Immutable
data class StabilityVerdict(
  val tier: StabilityTier,
  val headline: String,
  val detail: String,
)

/**
 * Resultado individual de tiempo de respuesta para un proveedor DNS evaluado.
 */
@Immutable
data class DnsBenchmarkEntry(
  val providerName: String,
  val endpointLabel: String,
  val latencyMs: Long?,
  val reachable: Boolean,
  val fastest: Boolean = false,
)

/**
 * Informe ordenado de la comparativa real de velocidad entre el DNS del sistema y resolutores públicos cifrados.
 */
@Immutable
data class DnsComparisonReport(
  val targetDomain: String,
  val entries: List<DnsBenchmarkEntry>,
  val fastestProviderLabel: String,
  val recommendation: String,
  val timestampMs: Long = System.currentTimeMillis(),
)

/**
 * Sondas afinadas de estabilidad de red (ráfaga de 8 intentos con Min/Prom/Máx, Jitter, pérdida y veredicto)
 * y comparativa real de velocidad DNS (Sistema vs Cloudflare 1.1.1.1, Google 8.8.8.8 y Quad9 9.9.9.9) vía DoH HTTPS.
 */
object NetworkDnsAndStabilityProbes {

  const val STABILITY_BURST_ATTEMPTS = 8
  private const val STABILITY_PORT_HTTPS = 443
  private const val STABILITY_TIMEOUT_MS = 1800
  private const val STABILITY_GAP_MS = 110L
  const val DOH_TIMEOUT_MS = 3500
  private val dnsLookupExecutor =
    Executors.newCachedThreadPool { runnable ->
      Thread(runnable, "NextTools-SystemDnsProbe").apply { isDaemon = true }
    }

  /**
   * Evalúa latencia media, jitter y pérdida de paquetes en un veredicto humano claro (100 % JVM testeable).
   */
  fun evaluateStabilityVerdict(
    avgLatencyMs: Long,
    jitterMs: Long,
    packetLossPercent: Int,
  ): StabilityVerdict =
    when {
      packetLossPercent >= 25 || avgLatencyMs <= 0L || avgLatencyMs >= 180L || jitterMs >= 50L ->
        StabilityVerdict(
          tier = StabilityTier.INESTABLE,
          headline = "Inestable con cortes o retrasos",
          detail = "Hay pérdida de paquetes ($packetLossPercent%) o variación alta (${jitterMs} ms). Prueba acercarte al router o cambiar de banda.",
        )
      packetLossPercent > 0 || avgLatencyMs >= 100L || jitterMs >= 25L ->
        StabilityVerdict(
          tier = StabilityTier.REGULAR,
          headline = "Regular: puede haber pausas en llamadas",
          detail = "Sirve para navegar y video bajo demanda, pero juegos o videollamadas pueden notar tirones.",
        )
      avgLatencyMs <= 45L && jitterMs <= 12L ->
        StabilityVerdict(
          tier = StabilityTier.EXCELENTE,
          headline = "Excelente para videollamadas y juegos",
          detail = "Respuesta muy rápida (${avgLatencyMs} ms), casi sin variación (${jitterMs} ms) y 0 % de cortes.",
        )
      else ->
        StabilityVerdict(
          tier = StabilityTier.ESTABLE,
          headline = "Estable para uso diario y streaming",
          detail = "Conexión consistente sin cortes (0 % pérdida, ${jitterMs} ms de jitter).",
        )
    }

  /**
   * Ordena proveedores DNS del más rápido al más lento, marca el ganador y redacta una recomendación útil.
   */
  fun rankDnsEntries(
    targetDomain: String,
    rawEntries: List<DnsBenchmarkEntry>,
    timestampMs: Long = System.currentTimeMillis(),
  ): DnsComparisonReport {
    val reachableSorted =
      rawEntries
        .filter { it.reachable && it.latencyMs != null }
        .sortedBy { it.latencyMs }
    val unreachable = rawEntries.filterNot { it.reachable && it.latencyMs != null }
    val winner = reachableSorted.firstOrNull()
    val ranked =
      reachableSorted.mapIndexed { idx, entry -> entry.copy(fastest = idx == 0) } +
        unreachable.map { it.copy(fastest = false) }
    val fastestLabel = winner?.let { "${it.providerName} (${it.latencyMs} ms)" } ?: "Sin respuesta"
    val recommendation =
      when {
        winner == null ->
          "Ningún servidor DNS respondió. Verifica tu conexión a Internet o si el cortafuegos bloquea consultas."
        winner.providerName.startsWith("DNS del sistema", ignoreCase = true) ->
          "Tu DNS actual del sistema respondió más rápido (${winner.latencyMs} ms). No necesitas cambiar nada."
        else ->
          "${winner.providerName} fue el más ágil (${winner.latencyMs} ms). Puedes configurarlo en Ajustes → DNS privado usando ${winner.endpointLabel}."
      }
    return DnsComparisonReport(
      targetDomain = targetDomain,
      entries = ranked,
      fastestProviderLabel = fastestLabel,
      recommendation = recommendation,
      timestampMs = timestampMs,
    )
  }

  /**
   * Ejecuta una ráfaga de estabilidad TCP:443 ([attempts] intentos, por defecto 8) reportando
   * Mínimo, Promedio, Máximo, Jitter, % de pérdida de paquetes y veredicto humano en español.
   */
  suspend fun runStabilityProbe(
    rawHost: String,
    attempts: Int = STABILITY_BURST_ATTEMPTS,
  ): NetworkDiagnosticResult =
    withContext(Dispatchers.IO) {
      val host = NetworkRepository.sanitizeHostInput(rawHost).ifBlank { "cloudflare.com" }
      if (!NetworkRepository.isValidHost(host)) {
        return@withContext NetworkDiagnosticResult(
          toolName = "Estabilidad (${attempts}x)",
          targetHost = host,
          success = false,
          reportLog = "Dominio o dirección IP inválida. Ejemplo: cloudflare.com o 1.1.1.1",
        )
      }
      val safeAttempts = attempts.coerceIn(4, 12)
      val samples = ArrayList<Long>(safeAttempts)
      val logLines = StringBuilder("Sonda de estabilidad TCP:$STABILITY_PORT_HTTPS hacia $host ($safeAttempts intentos)\n")
      for (attempt in 1..safeAttempts) {
        coroutineContext.ensureActive()
        val sampleMs = measureSingleTcpRttMs(host)
        if (sampleMs != null) {
          samples.add(sampleMs)
          logLines.append("  #$attempt -> $sampleMs ms\n")
        } else {
          logLines.append("  #$attempt -> sin respuesta (tiempo agotado)\n")
        }
        if (attempt < safeAttempts) delay(STABILITY_GAP_MS)
      }

      val packetLoss = NetworkRepository.calculatePacketLossPercent(safeAttempts, samples.size)
      if (samples.isEmpty()) {
        val verdict = evaluateStabilityVerdict(0L, 0L, packetLoss)
        logLines.append("\nPérdida: $packetLoss% • ${verdict.headline}")
        return@withContext NetworkDiagnosticResult(
          toolName = "Estabilidad (${safeAttempts}x)",
          targetHost = host,
          success = false,
          packetLossPercent = packetLoss,
          reportLog = logLines.toString().trim(),
        )
      }

      val minMs = samples.minOrNull() ?: 0L
      val maxMs = samples.maxOrNull() ?: 0L
      val avgMs = samples.sum() / samples.size
      val jitterMs = NetworkRepository.calculateJitterMs(samples)
      val verdict = evaluateStabilityVerdict(avgMs, jitterMs, packetLoss)
      logLines.append(
        "\nMín: $minMs ms | Prom: $avgMs ms | Máx: $maxMs ms\n" +
          "Jitter: $jitterMs ms | Pérdida: $packetLoss% (${samples.size}/$safeAttempts recibidos)\n" +
          "Veredicto: ${verdict.headline}\n${verdict.detail}",
      )
      NetworkDiagnosticResult(
        toolName = "Estabilidad (${safeAttempts}x)",
        targetHost = host,
        success = true,
        averageLatencyMs = avgMs,
        jitterMs = jitterMs,
        packetLossPercent = packetLoss,
        reportLog = logLines.toString().trim(),
      )
    }

  /**
   * Mide y compara la rapidez de resolución DNS entre el DNS del sistema y 3 resolutores DoH públicos confiables.
   */
  suspend fun runDnsSpeedComparison(rawDomain: String = "cloudflare.com"): DnsComparisonReport =
    withContext(Dispatchers.IO) {
      val sanitized = NetworkRepository.sanitizeHostInput(rawDomain)
      val domain = if (NetworkRepository.isValidHost(sanitized) && !sanitized.all { it.isDigit() || it == '.' }) sanitized else "cloudflare.com"
      val encodedDomain = URLEncoder.encode(domain, StandardCharsets.UTF_8.name())

      coroutineContext.ensureActive()
      val systemLatency = measureSystemDnsMs(domain)
      coroutineContext.ensureActive()
      val cloudflareLatency = measureDohJsonMs("https://cloudflare-dns.com/dns-query?name=$encodedDomain&type=A")
      coroutineContext.ensureActive()
      val googleLatency = measureDohJsonMs("https://dns.google/resolve?name=$encodedDomain&type=A")
      coroutineContext.ensureActive()
      val quad9Latency = measureDohJsonMs("https://dns.quad9.net:5053/dns-query?name=$encodedDomain&type=A")

      val rawEntries =
        listOf(
          DnsBenchmarkEntry("DNS del sistema", "Proveedor actual", systemLatency, systemLatency != null),
          DnsBenchmarkEntry("Cloudflare (1.1.1.1)", "one.one.one.one", cloudflareLatency, cloudflareLatency != null),
          DnsBenchmarkEntry("Google (8.8.8.8)", "dns.google", googleLatency, googleLatency != null),
          DnsBenchmarkEntry("Quad9 (9.9.9.9)", "dns.quad9.net", quad9Latency, quad9Latency != null),
        )
      rankDnsEntries(targetDomain = domain, rawEntries = rawEntries)
    }

  /**
   * Comprueba que la carga útil devuelta por el servidor DoH sea JSON DNS real y no una página HTML
   * de portal cautivo devuelta con código HTTP 200.
   */
  internal fun isValidDohJsonPayload(payload: String): Boolean {
    val trimmed = payload.trimStart()
    if (!trimmed.startsWith("{")) return false
    return trimmed.contains("\"Status\"") || trimmed.contains("\"Answer\"")
  }

  private fun measureSingleTcpRttMs(host: String): Long? =
    runCatching {
      val startNs = System.nanoTime()
      Socket().use { socket ->
        socket.connect(InetSocketAddress(host, STABILITY_PORT_HTTPS), STABILITY_TIMEOUT_MS)
      }
      ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
    }.getOrNull()

  /**
   * Ejecuta una consulta DNS bloqueante acotada a [timeoutMs] milisegundos para impedir que
   * un router sin respuesta bloquee la comparativa durante decenas de segundos.
   */
  internal fun measureBoundedDnsLookup(
    timeoutMs: Long = DOH_TIMEOUT_MS.toLong(),
    lookup: () -> Array<InetAddress>,
  ): Long? {
    val safeTimeout = timeoutMs.coerceIn(100L, 10_000L)
    val startNs = System.nanoTime()
    val future =
      runCatching {
        dnsLookupExecutor.submit(Callable { lookup() })
      }.getOrNull() ?: return null
    return try {
      val resolved = future.get(safeTimeout, TimeUnit.MILLISECONDS)
      if (resolved.isEmpty()) null else ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
    } catch (_: Throwable) {
      future.cancel(true)
      null
    }
  }

  private fun measureSystemDnsMs(domain: String): Long? =
    measureBoundedDnsLookup(DOH_TIMEOUT_MS.toLong()) { InetAddress.getAllByName(domain) }

  private fun measureDohJsonMs(urlString: String): Long? =
    runCatching {
      val startNs = System.nanoTime()
      val conn =
        (URL(urlString).openConnection() as HttpURLConnection).apply {
          requestMethod = "GET"
          connectTimeout = DOH_TIMEOUT_MS
          readTimeout = DOH_TIMEOUT_MS
          useCaches = false
          setRequestProperty("Accept", "application/dns-json")
          setRequestProperty("User-Agent", "NextTools-Android")
        }
      try {
        val code = conn.responseCode
        if (code !in 200..299) return@runCatching null
        val payload =
          conn.inputStream.use { stream ->
            val buffer = ByteArray(4096)
            val readCount = stream.read(buffer)
            if (readCount <= 0) "" else String(buffer, 0, readCount, StandardCharsets.UTF_8)
          }
        if (!isValidDohJsonPayload(payload)) return@runCatching null
        ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
      } finally {
        conn.disconnect()
      }
    }.getOrNull()
}
