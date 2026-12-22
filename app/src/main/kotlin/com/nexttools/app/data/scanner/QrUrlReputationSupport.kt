package com.nexttools.app.data.scanner

import androidx.compose.runtime.Immutable
import java.io.IOException
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.net.URL
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLSocketFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Resultado inmutable al destapar un enlace acortado sin abrir el navegador ni descargar HTML.
 */
@Immutable
data class QrRedirectInspectionResult(
  val originalUrl: String,
  val resolvedUrl: String? = null,
  val redirectHops: Int = 0,
  val resolvedAudit: QrBarcodeAuditResult? = null,
  val statusMessage: String = "",
  val blockedBySafety: Boolean = false,
)

/**
 * Utilidades de reputación en línea (VirusTotal sin API key) y destapado seguro de acortadores
 * para el escáner QR/Barras con defensa anti-SSRF y límite estricto de redirecciones.
 */
object QrUrlReputationSupport {

  private const val MAX_REDIRECT_HOPS = 5
  private const val CONNECT_TIMEOUT_MS = 4_000
  private const val READ_TIMEOUT_MS = 4_000
  private const val DNS_TIMEOUT_MS = 3_500L
  private const val VIRUSTOTAL_URL_GUI_PREFIX = "https://www.virustotal.com/gui/url/"
  private val REDIRECT_HTTP_CODES = setOf(301, 302, 303, 307, 308)
  private val dnsLookupExecutor =
    Executors.newCachedThreadPool { r -> Thread(r, "NextTools-QrDns").apply { isDaemon = true } }

  private val SHORTENER_DOMAINS =
    setOf(
      "bit.ly", "tinyurl.com", "t.co", "cutt.ly", "shorturl.at", "rb.gy",
      "is.gd", "ow.ly", "goo.gl", "tiny.cc", "rebrand.ly", "buff.ly",
      "shrtco.de", "s.id", "lnkd.in", "youtu.be", "fb.me", "wa.me",
    )

  /**
   * Construye el enlace oficial de consulta en VirusTotal GUI usando el SHA-256 de la URL
   * normalizada (sin API key ni envío automático en segundo plano).
   */
  fun buildVirusTotalUrlLookup(rawUrl: String): String? {
    val normalized = normalizeUrlForVirusTotal(rawUrl) ?: return null
    val hash = sha256Hex(normalized)
    return "$VIRUSTOTAL_URL_GUI_PREFIX$hash"
  }

  /**
   * Normaliza una URL web HTTP/HTTPS para el identificador SHA-256 utilizado por VirusTotal.
   * Rechaza esquemas no web, espacios, caracteres de control y barras invertidas evasivas.
   */
  internal fun normalizeUrlForVirusTotal(rawUrl: String): String? {
    val trimmed = rawUrl.trim()
    if (trimmed.isEmpty() || trimmed.length > 2048 || hasUnsafeUrlChar(trimmed)) return null
    val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
    val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return null
    if (scheme != "http" && scheme != "https") return null
    val host = uri.host?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() } ?: return null
    val portPart =
      when {
        uri.port == -1 -> ""
        scheme == "http" && uri.port == 80 -> ""
        scheme == "https" && uri.port == 443 -> ""
        else -> ":${uri.port}"
      }
    val rawPath = uri.rawPath.orEmpty().ifEmpty { "/" }
    val queryPart = uri.rawQuery?.let { "?$it" }.orEmpty()
    return "$scheme://$host$portPart$rawPath$queryPart"
  }

  /**
   * Indica si la URL pertenece a un acortador o redireccionador habitual que oculta el destino real.
   */
  fun isShortenerUrl(rawUrl: String): Boolean {
    val uri = runCatching { URI(rawUrl.trim()) }.getOrNull() ?: return false
    val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
    if (scheme != "http" && scheme != "https") return false
    val host = uri.host?.lowercase(Locale.ROOT) ?: return false
    return SHORTENER_DOMAINS.any { host == it || host.endsWith(".$it") }
  }

  /**
   * Verifica que un destino saliente sea HTTP/HTTPS válido y no apunte a direcciones privadas o locales (SSRF).
   */
  internal fun isBlockedSsrfAddress(address: InetAddress): Boolean {
    val isLocalScope = address.isAnyLocalAddress || address.isLoopbackAddress || address.isLinkLocalAddress
    if (isLocalScope || address.isSiteLocalAddress || address.isMulticastAddress) return true
    return when (address) {
      is Inet4Address -> {
        val b = address.address
        isBlockedIpv4(b[0].toInt() and 0xFF, b[1].toInt() and 0xFF)
      }
      is Inet6Address -> isBlockedIpv6(address.address)
      else -> true
    }
  }

  private fun isBlockedIpv4(first: Int, second: Int): Boolean =
    when {
      first == 0 || first == 10 || first == 127 || first >= 224 -> true
      first == 100 && second in 64..127 -> true
      first == 169 && second == 254 -> true
      first == 172 && second in 16..31 -> true
      first == 192 && second == 168 -> true
      first == 198 && second in 18..19 -> true
      else -> false
    }

  private fun isBlockedIpv6(bytes: ByteArray): Boolean {
    if (bytes.size != 16) return true
    val b0 = bytes[0].toInt() and 0xFF
    val b1 = bytes[1].toInt() and 0xFF
    val b2 = bytes[2].toInt() and 0xFF
    val b3 = bytes[3].toInt() and 0xFF
    // ULA fc00::/7, link-local fe80::/10, multicast ff00::/8 y NAT64 64:ff9b::/96 o 64:ff9b:1::/48
    if ((b0 and 0xFE) == 0xFC || (b0 == 0xFE && (b1 and 0xC0) == 0x80) || b0 == 0xFF) return true
    if (b0 == 0x00 && b1 == 0x64 && b2 == 0xFF && b3 == 0x9B) return true
    // 6to4 (2002::/16), Teredo (2001:0000::/32) y documentación (2001:0db8::/32)
    if (b0 == 0x20 && b1 == 0x02) return true
    if (b0 == 0x20 && b1 == 0x01 && b2 == 0x00 && b3 == 0x00) return true
    if (b0 == 0x20 && b1 == 0x01 && b2 == 0x0D && b3 == 0xB8) return true
    // IPv4-mapped (::ffff:a.b.c.d) e IPv4-compatible (::a.b.c.d)
    val first10Zero = (0 until 10).all { bytes[it].toInt() == 0 }
    val isV4Mapped = first10Zero && (bytes[10].toInt() and 0xFF) == 0xFF && (bytes[11].toInt() and 0xFF) == 0xFF
    val isV4Compat = first10Zero && bytes[10].toInt() == 0 && bytes[11].toInt() == 0
    return (isV4Mapped || isV4Compat) && isBlockedIpv4(bytes[12].toInt() and 0xFF, bytes[13].toInt() and 0xFF)
  }

  private fun hasUnsafeUrlChar(text: String): Boolean =
    text.any { ch -> ch.isWhitespace() || ch.code < 0x20 || ch.code == 0x7F || ch == '\\' }

  /**
   * Valida sintácticamente la URL antes de consultar DNS o abrir una conexión saliente.
   */
  internal fun validateOutboundUrlSyntax(rawUrl: String): URI? {
    val trimmed = rawUrl.trim()
    if (trimmed.isEmpty() || trimmed.length > 2048 || hasUnsafeUrlChar(trimmed)) return null
    val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
    val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return null
    if (scheme != "http" && scheme != "https") return null
    if (!uri.rawUserInfo.isNullOrEmpty()) return null
    if (uri.port != -1 && uri.port !in 1..65535) return null
    val host = uri.host?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() } ?: return null
    if (host == "localhost" || host.endsWith(".local") || host.endsWith(".internal")) return null
    return uri
  }

  /**
   * Promueve una URI `http://` válida a `https://` preservando host, ruta y parámetros cuando
   * el puerto es el estándar (`-1` u `80`), para respetar `cleartextTrafficPermitted="false"`.
   */
  internal fun upgradeHttpUriToHttps(uri: URI): String? {
    if (!uri.scheme.equals("http", ignoreCase = true)) return null
    val host = uri.host?.takeIf { it.isNotBlank() } ?: return null
    val portPart = if (uri.port == -1 || uri.port == 80) "" else ":${uri.port}"
    val rawPath = uri.rawPath.orEmpty().ifEmpty { "/" }
    val queryPart = uri.rawQuery?.let { "?$it" }.orEmpty()
    val fragmentPart = uri.rawFragment?.let { "#$it" }.orEmpty()
    return "https://$host$portPart$rawPath$queryPart$fragmentPart"
  }

  /**
   * Reescribe una URL HTTPS hacia la dirección IP ya validada ([pinnedAddress]) para impedir
   * una segunda resolución DNS interna dentro de `HttpsURLConnection`/OkHttp, conservando ruta,
   * puerto y query y devolviendo el par `(pinnedUrl, hostHeader)`.
   */
  internal fun buildPinnedHttpsUrl(httpsUrl: String, pinnedAddress: InetAddress): Pair<String, String>? {
    val uri = runCatching { URI(httpsUrl) }.getOrNull() ?: return null
    if (!uri.scheme.equals("https", ignoreCase = true)) return null
    val host = uri.host?.takeIf { it.isNotBlank() } ?: return null
    val rawIp = pinnedAddress.hostAddress?.substringBefore('%')?.takeIf { it.isNotBlank() } ?: return null
    val ipHost = if (pinnedAddress is Inet6Address) "[$rawIp]" else rawIp
    val portPart = if (uri.port == -1 || uri.port == 443) "" else ":${uri.port}"
    val rawPath = uri.rawPath.orEmpty().ifEmpty { "/" }
    val queryPart = uri.rawQuery?.let { "?$it" }.orEmpty()
    val hostHeader = if (uri.port == -1 || uri.port == 443) host else "$host:${uri.port}"
    return "https://$ipHost$portPart$rawPath$queryPart" to hostHeader
  }

  /**
   * Resuelve de forma segura las redirecciones HTTP (`HEAD` sin descargar HTML, máx. 5 saltos),
   * fijando la conexión a la IP ya validada (defensa anti-DNS-rebinding) y volviendo a auditar
   * el enlace final con [BarcodeSecurityAnalyzer].
   */
  suspend fun resolveShortenedUrlSafely(rawUrl: String): QrRedirectInspectionResult =
    withContext(Dispatchers.IO) {
      var currentUrl = rawUrl.trim()
      val visited = LinkedHashSet<String>()
      var hops = 0

      try {
        while (hops <= MAX_REDIRECT_HOPS) {
          val uri =
            validateOutboundUrlSyntax(currentUrl)
              ?: return@withContext QrRedirectInspectionResult(
                originalUrl = rawUrl,
                resolvedUrl = currentUrl,
                redirectHops = hops,
                resolvedAudit = BarcodeSecurityAnalyzer.inspectAndClassify(currentUrl, "Enlace resuelto"),
                statusMessage = "Redirección bloqueada: el destino apunta a una URL o esquema no seguro.",
                blockedBySafety = true,
              )

          val host = uri.host.orEmpty()
          val addresses = resolveAddressesBounded(host)
          if (addresses.isNullOrEmpty()) {
            return@withContext QrRedirectInspectionResult(
              originalUrl = rawUrl,
              resolvedUrl = if (hops > 0) currentUrl else null,
              redirectHops = hops,
              resolvedAudit = if (hops > 0) BarcodeSecurityAnalyzer.inspectAndClassify(currentUrl, "Enlace resuelto") else null,
              statusMessage = "No se pudo resolver el dominio $host en este momento.",
            )
          }
          if (addresses.any { isBlockedSsrfAddress(it) }) {
            return@withContext QrRedirectInspectionResult(
              originalUrl = rawUrl,
              resolvedUrl = currentUrl,
              redirectHops = hops,
              resolvedAudit = BarcodeSecurityAnalyzer.inspectAndClassify(currentUrl, "Enlace resuelto"),
              statusMessage = "Bloqueado por seguridad: el enlace redirige a una red local o privada.",
              blockedBySafety = true,
            )
          }

          val pinnedAddress = addresses.first()
          val probeUrl =
            if (uri.scheme.equals("http", ignoreCase = true)) {
              upgradeHttpUriToHttps(uri)
                ?: return@withContext QrRedirectInspectionResult(
                  originalUrl = rawUrl,
                  resolvedUrl = currentUrl,
                  redirectHops = hops,
                  resolvedAudit = BarcodeSecurityAnalyzer.inspectAndClassify(currentUrl, "Enlace resuelto"),
                  statusMessage = "Bloqueado por privacidad: NextTools no realiza consultas HTTP sin cifrar.",
                  blockedBySafety = true,
                )
            } else {
              currentUrl
            }

          visited.add(currentUrl)
          val (code, locationHeader) = probeSingleHopLocation(probeUrl, host, pinnedAddress)
          val isRedirect = code in REDIRECT_HTTP_CODES
          if (!isRedirect || locationHeader.isNullOrBlank()) {
            val audit = BarcodeSecurityAnalyzer.inspectAndClassify(currentUrl, "Enlace resuelto")
            val msg =
              if (hops == 0) {
                "El enlace no redirigió a otro dominio (HTTP $code)."
              } else {
                "Destino final descubierto tras $hops ${if (hops == 1) "salto" else "saltos"}."
              }
            return@withContext QrRedirectInspectionResult(
              originalUrl = rawUrl,
              resolvedUrl = currentUrl,
              redirectHops = hops,
              resolvedAudit = audit,
              statusMessage = msg,
            )
          }

          val nextUri = runCatching { uri.resolve(locationHeader.trim()) }.getOrNull()
          val nextUrl = nextUri?.toString().orEmpty()
          if (nextUrl.isBlank() || nextUrl in visited) {
            val audit = BarcodeSecurityAnalyzer.inspectAndClassify(currentUrl, "Enlace resuelto")
            return@withContext QrRedirectInspectionResult(
              originalUrl = rawUrl,
              resolvedUrl = currentUrl,
              redirectHops = hops,
              resolvedAudit = audit,
              statusMessage = "Se detuvo un bucle o redirección inválida tras $hops saltos.",
              blockedBySafety = true,
            )
          }
          currentUrl = nextUrl
          hops++
        }

        val audit = BarcodeSecurityAnalyzer.inspectAndClassify(currentUrl, "Enlace resuelto")
        val unsafeEnd = validateOutboundUrlSyntax(currentUrl) == null
        QrRedirectInspectionResult(
          originalUrl = rawUrl,
          resolvedUrl = currentUrl,
          redirectHops = MAX_REDIRECT_HOPS,
          resolvedAudit = audit,
          statusMessage =
            if (unsafeEnd) "Redirección bloqueada: el destino tras $MAX_REDIRECT_HOPS saltos no es seguro."
            else "Se alcanzó el límite de $MAX_REDIRECT_HOPS saltos. Revisa el destino con precaución.",
          blockedBySafety = unsafeEnd,
        )
      } catch (e: Exception) {
        if (e is CancellationException) throw e
        val cleartextBlocked = e.message?.contains("cleartext", ignoreCase = true) == true
        QrRedirectInspectionResult(
          originalUrl = rawUrl,
          resolvedUrl = if (hops > 0) currentUrl else null,
          redirectHops = hops,
          resolvedAudit = if (hops > 0) BarcodeSecurityAnalyzer.inspectAndClassify(currentUrl, "Enlace resuelto") else null,
          statusMessage =
            if (cleartextBlocked) "Bloqueado por seguridad: el servidor intentó usar HTTP sin cifrado TLS."
            else "No fue posible consultar el destino real sin conexión estable.",
          blockedBySafety = cleartextBlocked,
        )
      }
    }

  private fun probeSingleHopLocation(
    urlText: String,
    expectedHost: String,
    pinnedAddress: InetAddress,
  ): Pair<Int, String?> {
    val headResult = executeNoFollowProbe(urlText, expectedHost, pinnedAddress, method = "HEAD", addZeroByteRange = false)
    if (headResult.first == 405 || headResult.first == 501) {
      return executeNoFollowProbe(urlText, expectedHost, pinnedAddress, method = "GET", addZeroByteRange = true)
    }
    return headResult
  }

  private fun executeNoFollowProbe(
    urlText: String,
    expectedHost: String,
    pinnedAddress: InetAddress,
    method: String,
    addZeroByteRange: Boolean,
  ): Pair<Int, String?> {
    var conn: HttpURLConnection? = null
    return try {
      val (targetUrl, hostHeader) =
        buildPinnedHttpsUrl(urlText, pinnedAddress)
          ?: throw IOException("URL HTTPS inválida para conexión fijada.")
      val opened = URL(targetUrl).openConnection() as HttpURLConnection
      if (opened is HttpsURLConnection) {
        opened.sslSocketFactory = createPinnedSslSocketFactory(pinnedAddress, expectedHost)
        val defaultVerifier = HttpsURLConnection.getDefaultHostnameVerifier()
        opened.hostnameVerifier = HostnameVerifier { _, session -> defaultVerifier.verify(expectedHost, session) }
      }
      conn =
        opened.apply {
          requestMethod = method
          connectTimeout = CONNECT_TIMEOUT_MS
          readTimeout = READ_TIMEOUT_MS
          instanceFollowRedirects = false
          setRequestProperty("Host", hostHeader)
          setRequestProperty("User-Agent", "NextTools-UrlInspector/1.0")
          setRequestProperty("Accept", "*/*")
          if (addZeroByteRange) setRequestProperty("Range", "bytes=0-0")
        }
      val code = conn.responseCode
      val location = conn.getHeaderField("Location")
      code to location
    } finally {
      conn?.disconnect()
    }
  }

  /**
   * Crea un [SSLSocketFactory] que verifica que todo socket envuelto apunte estrictamente a
   * [pinnedAddress] (nunca a una IP privada o re-resuelta por DNS rebinding) y delega el
   * handshake TLS con SNI y validación X.509 contra [expectedHost].
   */
  internal fun createPinnedSslSocketFactory(
    pinnedAddress: InetAddress,
    expectedHost: String,
  ): SSLSocketFactory {
    val delegate = SSLSocketFactory.getDefault() as SSLSocketFactory
    return object : SSLSocketFactory() {
      override fun getDefaultCipherSuites(): Array<String> = delegate.defaultCipherSuites
      override fun getSupportedCipherSuites(): Array<String> = delegate.supportedCipherSuites

      override fun createSocket(s: Socket?, host: String?, port: Int, autoClose: Boolean): Socket {
        val remoteAddr = s?.inetAddress
        if (remoteAddr == null || remoteAddr != pinnedAddress || isBlockedSsrfAddress(remoteAddr)) {
          runCatching { s?.close() }
          throw SecurityException("Bloqueado por seguridad: la IP del socket no coincide con el destino validado.")
        }
        return delegate.createSocket(s, expectedHost, port, autoClose)
      }

      override fun createSocket(host: String?, port: Int): Socket = openPinnedTlsSocket(port)

      override fun createSocket(host: String?, port: Int, localHost: InetAddress?, localPort: Int): Socket =
        openPinnedTlsSocket(port)

      override fun createSocket(host: InetAddress?, port: Int): Socket = openPinnedTlsSocket(port)

      override fun createSocket(address: InetAddress?, port: Int, localAddress: InetAddress?, localPort: Int): Socket =
        openPinnedTlsSocket(port)

      private fun openPinnedTlsSocket(port: Int): Socket {
        val tcp = Socket()
        tcp.connect(InetSocketAddress(pinnedAddress, port), CONNECT_TIMEOUT_MS)
        return delegate.createSocket(tcp, expectedHost, port, true)
      }
    }
  }

  internal fun resolveAddressesBounded(host: String, timeoutMs: Long = DNS_TIMEOUT_MS): Array<InetAddress>? {
    val future = runCatching { dnsLookupExecutor.submit<Array<InetAddress>> { InetAddress.getAllByName(host) } }.getOrNull()
      ?: return null
    return try {
      future.get(timeoutMs, TimeUnit.MILLISECONDS)
    } catch (_: Exception) {
      future.cancel(true)
      null
    }
  }

  internal fun sha256Hex(text: String): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
    return digest.joinToString("") { "%02x".format(it.toInt() and 0xFF) }
  }
}
