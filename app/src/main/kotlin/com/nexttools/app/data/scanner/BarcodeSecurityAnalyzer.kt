package com.nexttools.app.data.scanner

import android.graphics.Bitmap
import androidx.compose.runtime.Immutable
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.nexttools.app.domain.model.SecurityRiskLevel
import java.net.URI
import java.util.Locale

/**
 * Resultado enriquecido y auditado de un código QR o código de barras leído 100 % offline.
 */
@Immutable
data class QrBarcodeAuditResult(
  val rawValue: String,
  val formatLabel: String,
  val semanticCategory: String,
  val securityRisk: SecurityRiskLevel,
  val securitySummary: String,
  val securityWarnings: List<String> = emptyList(),
  val wifiSsid: String? = null,
  val wifiPassword: String? = null,
  val wifiSecurityType: String? = null,
  val actionableUrl: String? = null,
  val timestampMs: Long = System.currentTimeMillis(),
)

/**
 * Motor decodificador ZXing 100 % offline + Auditor instantáneo anti-phishing para códigos QR y barras.
 * No requiere Google Play Services ni conexión de red.
 */
object BarcodeSecurityAnalyzer {

  private val SHORTENER_HOSTS =
    setOf(
      "bit.ly",
      "tinyurl.com",
      "t.co",
      "cutt.ly",
      "shorturl.at",
      "rb.gy",
      "is.gd",
      "ow.ly",
      "goo.gl",
      "tiny.cc",
    )

  private val EXECUTABLE_EXTENSIONS =
    listOf(".apk", ".apks", ".xapk", ".exe", ".msi", ".bat", ".cmd", ".ps1", ".sh")

  private val IP_LITERAL_REGEX = Regex("^(\\d{1,3}\\.){3}\\d{1,3}$")

  private fun createReader(): MultiFormatReader =
    MultiFormatReader().apply {
      setHints(
        mapOf(
          DecodeHintType.TRY_HARDER to true,
          DecodeHintType.POSSIBLE_FORMATS to
            listOf(
              BarcodeFormat.QR_CODE,
              BarcodeFormat.EAN_13,
              BarcodeFormat.EAN_8,
              BarcodeFormat.UPC_A,
              BarcodeFormat.UPC_E,
              BarcodeFormat.CODE_128,
              BarcodeFormat.CODE_39,
              BarcodeFormat.ITF,
              BarcodeFormat.DATA_MATRIX,
              BarcodeFormat.PDF_417,
              BarcodeFormat.AZTEC,
            ),
        )
      )
    }

  /**
   * Decodifica el plano Y de un fotograma YUV_420_888 de CameraX rotándolo si hace falta e intentando inversión.
   */
  fun decodeYuvFrame(
    yBytes: ByteArray,
    width: Int,
    height: Int,
    rowStride: Int,
    rotationDegrees: Int,
  ): QrBarcodeAuditResult? {
    if (width <= 0 || height <= 0 || yBytes.isEmpty()) return null
    val normalizedY = compactYPlane(yBytes, width, height, rowStride)
    val (rotData, rotW, rotH) = rotateYPlane(normalizedY, width, height, rotationDegrees)
    val cropW = (rotW * 0.85f).toInt().coerceAtLeast(1)
    val cropH = (rotH * 0.85f).toInt().coerceAtLeast(1)
    val left = (rotW - cropW) / 2
    val top = (rotH - cropH) / 2

    val source =
      PlanarYUVLuminanceSource(rotData, rotW, rotH, left, top, cropW, cropH, false)
    return decodeLuminanceSource(source)
  }

  /**
   * Decodifica una imagen Bitmap seleccionada desde la galería del dispositivo.
   */
  fun decodeBitmap(bitmap: Bitmap): QrBarcodeAuditResult? {
    val scaled = scaleDownIfNeeded(bitmap, maxSide = 1400)
    val width = scaled.width
    val height = scaled.height
    val pixels = IntArray(width * height)
    scaled.getPixels(pixels, 0, width, 0, 0, width, height)
    if (scaled !== bitmap) scaled.recycle()
    val source = RGBLuminanceSource(width, height, pixels)
    return decodeLuminanceSource(source)
  }

  private fun decodeLuminanceSource(source: LuminanceSource): QrBarcodeAuditResult? {
    val reader = createReader()
    val direct = runCatching { reader.decodeWithState(BinaryBitmap(HybridBinarizer(source))) }.getOrNull()
    if (direct != null) {
      reader.reset()
      return inspectAndClassify(direct.text, formatToSpanishLabel(direct.barcodeFormat))
    }
    reader.reset()
    val inverted =
      runCatching { reader.decodeWithState(BinaryBitmap(HybridBinarizer(source.invert()))) }.getOrNull()
    reader.reset()
    return inverted?.let { inspectAndClassify(it.text, formatToSpanishLabel(it.barcodeFormat)) }
  }

  /**
   * Clasifica semánticamente el contenido leído y ejecuta la auditoría de seguridad local anti-phishing.
   */
  fun inspectAndClassify(rawText: String, formatLabel: String): QrBarcodeAuditResult {
    val text = rawText.trim()
    val lower = text.lowercase(Locale.ROOT)

    return when {
      lower.startsWith("wifi:") -> parseAndAuditWifiQr(text, formatLabel)
      lower.startsWith("http://") || lower.startsWith("https://") -> auditWebUrl(text, formatLabel)
      lower.startsWith("javascript:") || lower.startsWith("intent:") || lower.startsWith("file://") ->
        QrBarcodeAuditResult(
          rawValue = text,
          formatLabel = formatLabel,
          semanticCategory = "Esquema de sistema potencialmente riesgoso",
          securityRisk = SecurityRiskLevel.ALTO,
          securitySummary = "Riesgo alto: el código intenta ejecutar un esquema local o script no seguro.",
          securityWarnings = listOf("Esquema bloqueado para apertura automática (${text.substringBefore(':')})."),
        )
      lower.startsWith("begin:vcard") ->
        QrBarcodeAuditResult(
          rawValue = text,
          formatLabel = formatLabel,
          semanticCategory = "Tarjeta de contacto (vCard)",
          securityRisk = SecurityRiskLevel.SEGURO,
          securitySummary = "Contacto estructurado legible sin enlaces ejecutables.",
        )
      lower.startsWith("geo:") ->
        QrBarcodeAuditResult(
          rawValue = text,
          formatLabel = formatLabel,
          semanticCategory = "Coordenadas geográficas",
          securityRisk = SecurityRiskLevel.SEGURO,
          securitySummary = "Ubicación geográfica segura lista para mapas.",
          actionableUrl = text,
        )
      lower.startsWith("mailto:") || lower.startsWith("tel:") || lower.startsWith("smsto:") ->
        QrBarcodeAuditResult(
          rawValue = text,
          formatLabel = formatLabel,
          semanticCategory = "Acción de comunicación",
          securityRisk = SecurityRiskLevel.SEGURO,
          securitySummary = "Acceso directo de correo, llamada o SMS sin redirecciones web.",
          actionableUrl = text,
        )
      isProductBarcodeFormat(formatLabel) ->
        QrBarcodeAuditResult(
          rawValue = text,
          formatLabel = formatLabel,
          semanticCategory = "Código de producto / inventario",
          securityRisk = SecurityRiskLevel.SEGURO,
          securitySummary = "Código comercial válido de producto ($formatLabel).",
        )
      else ->
        QrBarcodeAuditResult(
          rawValue = text,
          formatLabel = formatLabel,
          semanticCategory = "Texto plano / identificador",
          securityRisk = SecurityRiskLevel.SEGURO,
          securitySummary = "Texto verificado localmente sin enlaces ni comandos ocultos.",
        )
    }
  }

  private fun auditWebUrl(urlText: String, formatLabel: String): QrBarcodeAuditResult {
    val warnings = mutableListOf<String>()
    val parsed = runCatching { URI(urlText) }.getOrNull()
    val scheme = parsed?.scheme?.lowercase(Locale.ROOT).orEmpty()
    val host =
      parsed?.host?.lowercase(Locale.ROOT)?.ifBlank { parsed.rawAuthority?.substringAfter('@')?.substringBefore(':') }
        ?: urlText.substringAfter("://", "").substringBefore('/').substringBefore(':').lowercase(Locale.ROOT)
    val path = parsed?.path?.lowercase(Locale.ROOT).orEmpty()
    val authority = parsed?.rawAuthority.orEmpty()

    if (scheme == "http") {
      warnings.add("Conexión sin cifrado TLS (http://): el tráfico puede ser interceptado.")
    }
    if (host.contains("xn--")) {
      warnings.add("Dominio internacionalizado Punycode (xn--): posible suplantación homográfica (phishing).")
    }
    if (authority.contains("@")) {
      warnings.add("URL con usuario/credenciales incrustadas (@): técnica frecuente de engaño de destino.")
    }
    if (IP_LITERAL_REGEX.matches(host)) {
      warnings.add("Apunta a una dirección IP literal ($host) en lugar de un dominio verificado.")
    }
    if (SHORTENER_HOSTS.any { host == it || host.endsWith(".$it") }) {
      warnings.add("Acortador de enlace ($host): oculta el dominio final real hasta abrirlo.")
    }
    if (EXECUTABLE_EXTENSIONS.any { path.endsWith(it) }) {
      warnings.add("Apunta a una descarga directa de paquete o ejecutable ($path).")
    }

    val riskLevel =
      when {
        host.contains("xn--") ||
          authority.contains("@") ||
          EXECUTABLE_EXTENSIONS.any { path.endsWith(it) } ||
          (scheme == "http" && IP_LITERAL_REGEX.matches(host)) -> SecurityRiskLevel.ALTO
        warnings.isNotEmpty() -> SecurityRiskLevel.REVISION
        else -> SecurityRiskLevel.SEGURO
      }

    val summary =
      when (riskLevel) {
        SecurityRiskLevel.ALTO ->
          "Riesgo alto detectado en el enlace (${warnings.size} alertas críticas). No se recomienda abrirlo."
        SecurityRiskLevel.REVISION ->
          "Precaución: revisa el destino real ($host) antes de continuar."
        SecurityRiskLevel.SEGURO ->
          "Enlace HTTPS limpio hacia $host sin señales locales de phishing."
      }

    return QrBarcodeAuditResult(
      rawValue = urlText,
      formatLabel = formatLabel,
      semanticCategory = "Enlace Web ($host)",
      securityRisk = riskLevel,
      securitySummary = summary,
      securityWarnings = warnings,
      actionableUrl = urlText,
    )
  }

  private fun parseAndAuditWifiQr(raw: String, formatLabel: String): QrBarcodeAuditResult {
    val body = raw.removePrefix("WIFI:").removePrefix("wifi:")
    val fields = mutableMapOf<String, String>()
    body.split(';').forEach { part ->
      val idx = part.indexOf(':')
      if (idx > 0) {
        val k = part.substring(0, idx).uppercase(Locale.ROOT)
        val v = part.substring(idx + 1)
        fields[k] = v
      }
    }
    val ssid = fields["S"].orEmpty().ifBlank { "Red sin nombre" }
    val security = fields["T"].orEmpty().ifBlank { "WPA" }.uppercase(Locale.ROOT)
    val password = fields["P"]

    val warnings = mutableListOf<String>()
    val risk =
      when {
        security == "NOPASS" || password.isNullOrBlank() -> {
          warnings.add("Red Wi-Fi abierta sin contraseña: evita enviar datos sensibles.")
          SecurityRiskLevel.REVISION
        }
        security == "WEP" -> {
          warnings.add("Cifrado WEP obsoleto y fácilmente vulnerado.")
          SecurityRiskLevel.REVISION
        }
        else -> SecurityRiskLevel.SEGURO
      }

    val summary =
      if (warnings.isEmpty()) "Credenciales Wi-Fi ($security) listas para copiar de forma segura."
      else warnings.first()

    return QrBarcodeAuditResult(
      rawValue = raw,
      formatLabel = formatLabel,
      semanticCategory = "Red Wi-Fi ($ssid)",
      securityRisk = risk,
      securitySummary = summary,
      securityWarnings = warnings,
      wifiSsid = ssid,
      wifiPassword = password,
      wifiSecurityType = security,
    )
  }

  private fun isProductBarcodeFormat(formatLabel: String): Boolean =
    formatLabel in setOf("EAN-13", "EAN-8", "UPC-A", "UPC-E", "Code 128", "Code 39", "ITF")

  fun formatToSpanishLabel(format: BarcodeFormat): String =
    when (format) {
      BarcodeFormat.QR_CODE -> "Código QR"
      BarcodeFormat.EAN_13 -> "EAN-13"
      BarcodeFormat.EAN_8 -> "EAN-8"
      BarcodeFormat.UPC_A -> "UPC-A"
      BarcodeFormat.UPC_E -> "UPC-E"
      BarcodeFormat.CODE_128 -> "Code 128"
      BarcodeFormat.CODE_39 -> "Code 39"
      BarcodeFormat.ITF -> "ITF"
      BarcodeFormat.DATA_MATRIX -> "DataMatrix"
      BarcodeFormat.PDF_417 -> "PDF-417"
      BarcodeFormat.AZTEC -> "Aztec"
      else -> format.name
    }

  private fun compactYPlane(yBytes: ByteArray, width: Int, height: Int, rowStride: Int): ByteArray {
    if (rowStride == width && yBytes.size >= width * height) return yBytes
    val out = ByteArray(width * height)
    for (row in 0 until height) {
      val srcOffset = row * rowStride
      val copyLen = minOf(width, yBytes.size - srcOffset)
      if (copyLen > 0) System.arraycopy(yBytes, srcOffset, out, row * width, copyLen)
    }
    return out
  }

  private fun rotateYPlane(data: ByteArray, width: Int, height: Int, degrees: Int): Triple<ByteArray, Int, Int> =
    when ((degrees % 360 + 360) % 360) {
      90 -> {
        val out = ByteArray(width * height)
        var i = 0
        for (x in 0 until width) {
          for (y in height - 1 downTo 0) {
            out[i++] = data[y * width + x]
          }
        }
        Triple(out, height, width)
      }
      180 -> {
        val out = ByteArray(width * height)
        for (idx in data.indices) out[data.size - 1 - idx] = data[idx]
        Triple(out, width, height)
      }
      270 -> {
        val out = ByteArray(width * height)
        var i = 0
        for (x in width - 1 downTo 0) {
          for (y in 0 until height) {
            out[i++] = data[y * width + x]
          }
        }
        Triple(out, height, width)
      }
      else -> Triple(data, width, height)
    }

  private fun scaleDownIfNeeded(bitmap: Bitmap, maxSide: Int): Bitmap {
    val maxCurrent = maxOf(bitmap.width, bitmap.height)
    if (maxCurrent <= maxSide) return bitmap
    val ratio = maxSide.toFloat() / maxCurrent.toFloat()
    val newW = (bitmap.width * ratio).toInt().coerceAtLeast(1)
    val newH = (bitmap.height * ratio).toInt().coerceAtLeast(1)
    return Bitmap.createScaledBitmap(bitmap, newW, newH, true)
  }
}
