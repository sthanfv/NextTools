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
    setOf("bit.ly", "tinyurl.com", "t.co", "cutt.ly", "shorturl.at", "rb.gy", "is.gd", "ow.ly", "goo.gl", "tiny.cc")

  private val EXECUTABLE_EXTENSIONS =
    listOf(".apk", ".apks", ".xapk", ".exe", ".msi", ".bat", ".cmd", ".ps1", ".sh")

  private val BLOCKED_SCHEMES =
    listOf("javascript:", "intent:", "file://", "data:", "content:", "vbscript:")

  private fun createReader(): MultiFormatReader =
    MultiFormatReader().apply {
      setHints(
        mapOf(
          DecodeHintType.TRY_HARDER to true,
          DecodeHintType.POSSIBLE_FORMATS to
            listOf(
              BarcodeFormat.QR_CODE, BarcodeFormat.EAN_13, BarcodeFormat.EAN_8,
              BarcodeFormat.UPC_A, BarcodeFormat.UPC_E, BarcodeFormat.CODE_128,
              BarcodeFormat.CODE_39, BarcodeFormat.ITF, BarcodeFormat.DATA_MATRIX,
              BarcodeFormat.PDF_417, BarcodeFormat.AZTEC,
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
    val normalizedY = QrImageDecodeSupport.compactYPlane(yBytes, width, height, rowStride)
    val (rotData, rotW, rotH) = QrImageDecodeSupport.rotateYPlane(normalizedY, width, height, rotationDegrees)
    val cropW = (rotW * 0.85f).toInt().coerceAtLeast(1)
    val cropH = (rotH * 0.85f).toInt().coerceAtLeast(1)
    val left = (rotW - cropW) / 2
    val top = (rotH - cropH) / 2
    return decodeLuminanceSource(PlanarYUVLuminanceSource(rotData, rotW, rotH, left, top, cropW, cropH, false))
  }

  /**
   * Decodifica una imagen Bitmap seleccionada desde la galería del dispositivo.
   */
  fun decodeBitmap(bitmap: Bitmap): QrBarcodeAuditResult? {
    val scaled = QrImageDecodeSupport.scaleDownIfNeeded(bitmap, maxSide = QrImageDecodeSupport.DEFAULT_MAX_GALLERY_SIDE)
    val width = scaled.width
    val height = scaled.height
    val pixels = IntArray(width * height)
    scaled.getPixels(pixels, 0, width, 0, 0, width, height)
    if (scaled !== bitmap) scaled.recycle()
    return decodeLuminanceSource(RGBLuminanceSource(width, height, pixels))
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
   * Determina sin distinción de mayúsculas si el enlace corresponde a tráfico web HTTP/HTTPS.
   */
  fun isWebUrl(url: String?): Boolean {
    val clean = url?.trim()?.lowercase(Locale.ROOT) ?: return false
    return clean.startsWith("http://") || clean.startsWith("https://")
  }

  /**
   * Genera resumen y JSON seguros para persistir en SQLite sin almacenar contraseñas Wi-Fi en texto plano.
   */
  fun sanitizeQrForHistoryPersistence(result: QrBarcodeAuditResult): Pair<String, String> {
    val hasWifiSecret = !result.wifiPassword.isNullOrBlank()
    val safeRawValue =
      if (hasWifiSecret) {
        "WIFI:S:${result.wifiSsid.orEmpty()};T:${result.wifiSecurityType.orEmpty()};P:[OCULTA];;"
      } else {
        result.rawValue
      }
    val summary = "${result.securityRisk.label} • ${safeRawValue.take(90)}"
    val secretField = if (hasWifiSecret) ",\"credencialesProtegidas\":true" else ""
    val json =
      "{\"format\":\"${QrPayloadParsers.escapeJsonText(result.formatLabel)}\"," +
        "\"category\":\"${QrPayloadParsers.escapeJsonText(result.semanticCategory)}\"," +
        "\"risk\":\"${QrPayloadParsers.escapeJsonText(result.securityRisk.name)}\"," +
        "\"value\":\"${QrPayloadParsers.escapeJsonText(safeRawValue)}\"$secretField}"
    return summary to json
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
      BLOCKED_SCHEMES.any { lower.startsWith(it) } ->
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
        auditExternalUriScheme(text, "geo", formatLabel, "Coordenadas geográficas", "Ubicación geográfica segura lista para mapas.")
      lower.startsWith("tel:") -> auditTelScheme(text, formatLabel)
      lower.startsWith("smsto:") || lower.startsWith("sms:") -> auditSmsScheme(text, formatLabel)
      lower.startsWith("mailto:") ->
        auditExternalUriScheme(text, "mailto", formatLabel, "Acción de correo", "Acceso directo de correo electrónico sin redirecciones web.")
      isProductBarcodeFormat(formatLabel) ->
        QrBarcodeAuditResult(
          rawValue = text, formatLabel = formatLabel, semanticCategory = "Código de producto / inventario",
          securityRisk = SecurityRiskLevel.SEGURO, securitySummary = "Código comercial válido de producto ($formatLabel).",
        )
      else ->
        QrBarcodeAuditResult(
          rawValue = text, formatLabel = formatLabel, semanticCategory = "Texto plano / identificador",
          securityRisk = SecurityRiskLevel.SEGURO, securitySummary = "Texto verificado localmente sin enlaces ni comandos ocultos.",
        )
    }
  }

  private fun auditExternalUriScheme(
    raw: String,
    expectedScheme: String,
    formatLabel: String,
    safeCategory: String,
    safeSummary: String,
  ): QrBarcodeAuditResult {
    val hasControl = QrPayloadParsers.hasDecodedControlChars(raw) || raw.contains('\\')
    val suspiciousMailto = expectedScheme == "mailto" && QrPayloadParsers.hasSuspiciousMailtoQuery(raw)
    val parsed = runCatching { URI(raw) }.getOrNull()
    val payload = raw.substringAfter(':', "").substringBefore('?').trim()
    val valid =
      !hasControl && !suspiciousMailto && parsed != null &&
        parsed.scheme.equals(expectedScheme, ignoreCase = true) && payload.isNotEmpty()
    return if (!valid) {
      QrBarcodeAuditResult(
        rawValue = raw, formatLabel = formatLabel, semanticCategory = "$safeCategory (URI inválido)",
        securityRisk = SecurityRiskLevel.ALTO,
        securitySummary = "Riesgo alto: el esquema $expectedScheme: contiene inyección de cabeceras, adjuntos o formato inválido.",
        securityWarnings = listOf("Contenido bloqueado para evitar inyección o acceso indebido a archivos locales."),
        actionableUrl = null,
      )
    } else {
      QrBarcodeAuditResult(
        rawValue = raw, formatLabel = formatLabel, semanticCategory = safeCategory,
        securityRisk = SecurityRiskLevel.SEGURO, securitySummary = safeSummary, actionableUrl = raw,
      )
    }
  }

  private fun auditTelScheme(raw: String, formatLabel: String): QrBarcodeAuditResult {
    val rawNumber = raw.substringAfter(':', "").trim()
    val onceDecoded = QrPayloadParsers.decodePercentBasic(rawNumber)
    val fullyDecoded = QrPayloadParsers.decodePercentIteratively(rawNumber)
    val isDoubleEncoded = onceDecoded != fullyDecoded
    val hasControl = QrPayloadParsers.hasControlChars(raw) || QrPayloadParsers.hasControlChars(fullyDecoded)
    val isUssdOrMmi =
      fullyDecoded.contains('*') || fullyDecoded.contains('#') || rawNumber.contains('*') || rawNumber.contains('#')
    val hasDialerInjection = fullyDecoded.contains(';') || fullyDecoded.contains(',')
    return when {
      isUssdOrMmi || isDoubleEncoded || hasControl ->
        QrBarcodeAuditResult(
          rawValue = raw, formatLabel = formatLabel, semanticCategory = "Código USSD / servicio telefónico",
          securityRisk = SecurityRiskLevel.ALTO,
          securitySummary = "Riesgo alto: bloqueado código USSD/MMI, doble codificación o caracteres de control.",
          securityWarnings = listOf("Contiene símbolos de servicio (* o #), codificación anidada o caracteres no permitidos."),
          actionableUrl = null,
        )
      hasDialerInjection ->
        QrBarcodeAuditResult(
          rawValue = raw, formatLabel = formatLabel, semanticCategory = "Llamada con tonos DTMF/pausa",
          securityRisk = SecurityRiskLevel.REVISION,
          securitySummary = "Precaución: el número contiene pausas o tonos DTMF automáticos tras marcar.",
          securityWarnings = listOf("Revisa el número completo antes de marcar (contiene ',' o ';')."),
          actionableUrl = raw,
        )
      !QrPayloadParsers.isSafePhoneRecipient(fullyDecoded) ->
        QrBarcodeAuditResult(
          rawValue = raw, formatLabel = formatLabel, semanticCategory = "Teléfono con formato inusual",
          securityRisk = SecurityRiskLevel.REVISION,
          securitySummary = "Precaución: el número contiene caracteres ajenos a un teléfono estándar.",
          securityWarnings = listOf("Se bloqueó la apertura directa; verifica el número manualmente."),
          actionableUrl = null,
        )
      else ->
        QrBarcodeAuditResult(
          rawValue = raw, formatLabel = formatLabel, semanticCategory = "Acción de llamada",
          securityRisk = SecurityRiskLevel.SEGURO,
          securitySummary = "Acceso directo de llamada telefónica sin códigos ocultos.",
          actionableUrl = "tel:${fullyDecoded.filter { it.isDigit() || it == '+' }}",
        )
    }
  }

  private fun auditSmsScheme(raw: String, formatLabel: String): QrBarcodeAuditResult {
    val payload = raw.substringAfter(':', "")
    val recipientRaw = payload.substringBefore(':').substringBefore('?').trim()
    val onceDecoded = QrPayloadParsers.decodePercentBasic(recipientRaw)
    val fullyDecoded = QrPayloadParsers.decodePercentIteratively(recipientRaw)
    val isDoubleEncoded = onceDecoded != fullyDecoded
    val hasControl = QrPayloadParsers.hasDecodedControlChars(raw) || QrPayloadParsers.hasControlChars(fullyDecoded)
    val hasUssd =
      fullyDecoded.contains('*') || fullyDecoded.contains('#') || recipientRaw.contains('*') || recipientRaw.contains('#')
    if (hasUssd || isDoubleEncoded || hasControl) {
      return QrBarcodeAuditResult(
        rawValue = raw, formatLabel = formatLabel, semanticCategory = "Código USSD / servicio en esquema SMS",
        securityRisk = SecurityRiskLevel.ALTO,
        securitySummary = "Riesgo alto: bloqueado destinatario con símbolos de servicio, doble codificación o caracteres de control.",
        securityWarnings = listOf("El destinatario contiene símbolos USSD/MMI (* o #) o codificación sospechosa."),
        actionableUrl = null,
      )
    }
    if (recipientRaw.isEmpty() || !QrPayloadParsers.isSafePhoneRecipient(fullyDecoded)) {
      return QrBarcodeAuditResult(
        rawValue = raw, formatLabel = formatLabel, semanticCategory = "SMS con destinatario inválido",
        securityRisk = SecurityRiskLevel.REVISION,
        securitySummary = "Precaución: el destinatario SMS está vacío o contiene caracteres no telefónicos.",
        securityWarnings = listOf("Se bloqueó la apertura directa; verifica el número manualmente."),
        actionableUrl = null,
      )
    }
    val hasPrefilledBody = payload.contains(':') || payload.contains("body=", ignoreCase = true)
    return if (hasPrefilledBody) {
      QrBarcodeAuditResult(
        rawValue = raw, formatLabel = formatLabel, semanticCategory = "Mensaje SMS prellenado",
        securityRisk = SecurityRiskLevel.REVISION,
        securitySummary = "Precaución: el código incluye destinatario y texto SMS prellenado.",
        securityWarnings = listOf("Verifica el número y el contenido antes de enviar el SMS."),
        actionableUrl = raw,
      )
    } else {
      QrBarcodeAuditResult(
        rawValue = raw, formatLabel = formatLabel, semanticCategory = "Acción de SMS",
        securityRisk = SecurityRiskLevel.SEGURO,
        securitySummary = "Acceso directo de mensaje SMS sin texto prellenado.",
        actionableUrl = raw,
      )
    }
  }

  private fun auditWebUrl(urlText: String, formatLabel: String): QrBarcodeAuditResult {
    val warnings = mutableListOf<String>()
    val parsed = runCatching { URI(urlText) }.getOrNull()
    val scheme = parsed?.scheme?.lowercase(Locale.ROOT) ?: urlText.substringBefore("://", "").lowercase(Locale.ROOT)
    val afterScheme = urlText.substringAfter("://", "")
    val authorityRaw =
      parsed?.rawAuthority ?: afterScheme.substringBefore('/').substringBefore('?').substringBefore('#')
    val hasBackslashTrick = authorityRaw.contains('\\') || urlText.contains('\\')
    val authorityHead = authorityRaw.replace('\\', '/').substringBefore('/')
    val hasEmbeddedCredentials = authorityRaw.contains('@') || authorityHead.contains('@')
    val hostCandidate =
      parsed?.host?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() }
        ?: authorityHead.substringAfterLast('@').substringBefore(':').lowercase(Locale.ROOT)
    val rawPath =
      parsed?.path?.lowercase(Locale.ROOT)
        ?: afterScheme
          .replace('\\', '/')
          .substringAfter('/', "")
          .substringBefore('?')
          .substringBefore('#')
          .lowercase(Locale.ROOT)

    val hasControlOrSpace = urlText.any { it.isWhitespace() || it.code < 0x20 || it.code == 0x7F }
    val isMalformed = parsed == null || hostCandidate.isBlank() || hasBackslashTrick || hasControlOrSpace
    val hasNonAsciiHost = hostCandidate.any { it.code > 127 }
    val isIpLiteral = QrPayloadParsers.isObfuscatedOrLiteralIpHost(hostCandidate)
    val pointsToExecutable = EXECUTABLE_EXTENSIONS.any { rawPath.endsWith(it) }

    if (isMalformed) {
      warnings.add("URL malformada o con barras invertidas/caracteres de evasión: posible engaño de destino.")
    }
    if (scheme == "http") {
      warnings.add("Conexión sin cifrado TLS (http://): el tráfico puede ser interceptado.")
    }
    if (hostCandidate.contains("xn--") || hasNonAsciiHost) {
      warnings.add("Dominio internacionalizado o Unicode sospechoso: posible suplantación homográfica (phishing).")
    }
    if (hasEmbeddedCredentials) {
      warnings.add("URL con usuario/credenciales incrustadas (@): técnica frecuente de engaño de destino.")
    }
    if (isIpLiteral) {
      warnings.add("Apunta a una dirección IP literal u ofuscada ($hostCandidate) en lugar de un dominio verificado.")
    }
    if (SHORTENER_HOSTS.any { hostCandidate == it || hostCandidate.endsWith(".$it") }) {
      warnings.add("Acortador de enlace ($hostCandidate): oculta el dominio final real hasta abrirlo.")
    }
    if (pointsToExecutable) {
      warnings.add("Apunta a una descarga directa de paquete o ejecutable ($rawPath).")
    }

    val riskLevel =
      when {
        isMalformed ||
          hostCandidate.contains("xn--") ||
          hasNonAsciiHost ||
          hasEmbeddedCredentials ||
          pointsToExecutable ||
          (scheme == "http" && isIpLiteral) -> SecurityRiskLevel.ALTO
        warnings.isNotEmpty() -> SecurityRiskLevel.REVISION
        else -> SecurityRiskLevel.SEGURO
      }

    val displayHost = hostCandidate.ifBlank { "destino inválido" }
    val summary =
      when (riskLevel) {
        SecurityRiskLevel.ALTO ->
          "Riesgo alto detectado en el enlace (${warnings.size} alertas críticas). No se recomienda abrirlo."
        SecurityRiskLevel.REVISION ->
          "Precaución: revisa el destino real ($displayHost) antes de continuar."
        SecurityRiskLevel.SEGURO ->
          "Enlace HTTPS limpio hacia $displayHost sin señales locales de phishing."
      }

    return QrBarcodeAuditResult(
      rawValue = urlText,
      formatLabel = formatLabel,
      semanticCategory = "Enlace Web ($displayHost)",
      securityRisk = riskLevel,
      securitySummary = summary,
      securityWarnings = warnings,
      actionableUrl = if (isMalformed || riskLevel == SecurityRiskLevel.ALTO) null else urlText,
    )
  }

  private fun parseAndAuditWifiQr(raw: String, formatLabel: String): QrBarcodeAuditResult {
    val fields = QrPayloadParsers.parseEscapedWifiFields(raw.drop(5))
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

    return QrBarcodeAuditResult(
      rawValue = raw,
      formatLabel = formatLabel,
      semanticCategory = "Red Wi-Fi ($ssid)",
      securityRisk = risk,
      securitySummary =
        if (warnings.isEmpty()) "Credenciales Wi-Fi ($security) listas para copiar de forma segura."
        else warnings.first(),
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
}
