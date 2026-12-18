package com.nexttools.app.data.scanner

import androidx.compose.runtime.Immutable
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URI
import java.net.URL
import java.security.MessageDigest
import java.util.Locale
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
  private const val VIRUSTOTAL_URL_GUI_PREFIX = "https://www.virustotal.com/gui/url/"
  private val REDIRECT_HTTP_CODES = setOf(301, 302, 303, 307, 308)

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
    val first = bytes[0].toInt() and 0xFF
    val second = bytes[1].toInt() and 0xFF
    // ULA fc00::/7 o link-local fe80::/10
    if ((first and 0xFE) == 0xFC || (first == 0xFE && (second and 0xC0) == 0x80)) return true
    // IPv4-mapped IPv6 ::ffff:a.b.c.d
    val isV4Mapped =
      (0 until 10).all { bytes[it].toInt() == 0 } &&
        (bytes[10].toInt() and 0xFF) == 0xFF &&
        (bytes[11].toInt() and 0xFF) == 0xFF
    return isV4Mapped && isBlockedIpv4(bytes[12].toInt() and 0xFF, bytes[13].toInt() and 0xFF)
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
    val host = uri.host?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() } ?: return null
    if (host == "localhost" || host.endsWith(".local") || host.endsWith(".internal")) return null
    return uri
  }

  /**
   * Resuelve de forma segura las redirecciones HTTP (`HEAD` sin descargar HTML, máx. 5 saltos)
   * y vuelve a auditar el enlace final con [BarcodeSecurityAnalyzer].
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
          val addresses = runCatching { InetAddress.getAllByName(host) }.getOrNull()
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

          visited.add(currentUrl)
          val (code, locationHeader) = probeSingleHopLocation(currentUrl)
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
        QrRedirectInspectionResult(
          originalUrl = rawUrl,
          resolvedUrl = if (hops > 0) currentUrl else null,
          redirectHops = hops,
          resolvedAudit = if (hops > 0) BarcodeSecurityAnalyzer.inspectAndClassify(currentUrl, "Enlace resuelto") else null,
          statusMessage = "No fue posible consultar el destino real sin conexión estable.",
        )
      }
    }

  private fun probeSingleHopLocation(urlText: String): Pair<Int, String?> {
    val headResult = executeNoFollowProbe(urlText, method = "HEAD", addZeroByteRange = false)
    if (headResult.first == 405 || headResult.first == 501) {
      return executeNoFollowProbe(urlText, method = "GET", addZeroByteRange = true)
    }
    return headResult
  }

  private fun executeNoFollowProbe(
    urlText: String,
    method: String,
    addZeroByteRange: Boolean,
  ): Pair<Int, String?> {
    var conn: HttpURLConnection? = null
    return try {
      conn =
        (URL(urlText).openConnection() as HttpURLConnection).apply {
          requestMethod = method
          connectTimeout = CONNECT_TIMEOUT_MS
          readTimeout = READ_TIMEOUT_MS
          instanceFollowRedirects = false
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

  internal fun sha256Hex(text: String): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
    return digest.joinToString("") { "%02x".format(it.toInt() and 0xFF) }
  }
}
