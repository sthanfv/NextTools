package com.nexttools.app.data.storage

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.Immutable
import androidx.core.content.FileProvider
import androidx.core.graphics.createBitmap
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.nio.charset.StandardCharsets

/**
 * Informe de auditoría local de metadatos ocultos en un documento PDF.
 */
@Immutable
data class PdfMetadataAuditReport(
  val isValidPdf: Boolean = false,
  val fileName: String = "documento.pdf",
  val fileSizeBytes: Long = 0L,
  val pageCount: Int = 0,
  val isPasswordProtected: Boolean = false,
  val pdfVersion: String? = null,
  val title: String? = null,
  val author: String? = null,
  val subject: String? = null,
  val keywords: String? = null,
  val creator: String? = null,
  val producer: String? = null,
  val creationDate: String? = null,
  val modDate: String? = null,
  val hasXmpMetadata: Boolean = false,
  val summaryLabel: String = "Selecciona un PDF para inspeccionarlo localmente.",
) {
  val detectedFieldsCount: Int
    get() =
      listOfNotNull(title, author, subject, keywords, creator, producer, creationDate, modDate).size +
        if (hasXmpMetadata) 1 else 0

  val hasAnyMetadata: Boolean
    get() = detectedFieldsCount > 0
}

/**
 * Resultado verificado localmente (antes y después) tras limpiar metadatos de un PDF.
 */
@Immutable
class PdfCleanVerificationResult(
  val cleanedBytes: ByteArray,
  val beforeReport: PdfMetadataAuditReport,
  val afterReport: PdfMetadataAuditReport,
  val wipedFieldsCount: Int,
  val xmpWiped: Boolean,
  val verificationSummary: String,
)

/**
 * Motor 100 % local y sin dependencias externas para abrir documentos PDF con [PdfRenderer] nativo
 * de Android, auditar metadatos ocultos (`/Info` y paquetes XMP) y eliminarlos sin alterar offsets `xref`.
 *
 * Seguridad y privacidad:
 * - Límite estricto de lectura (`32 MB`) para evitar OOM con archivos maliciosos.
 * - Sobrescritura en el lugar preservando longitudes exactas para mantener el PDF vectorial intacto
 *   y evitar la recuperación hexadecimal de autor, programa o fechas.
 */
object PdfPrivacyToolboxEngine {

  private const val MAX_PDF_BYTES = 32 * 1024 * 1024
  private const val MAX_PREVIEW_DIM_PX = 1600
  private const val MAX_META_VALUE_LEN = 240
  private const val MAX_DISPLAY_NAME_LEN = 80
  private const val SHARE_CACHE_TTL_MS = 15L * 60L * 1000L
  private val SAFE_NAME_REGEX = Regex("[^A-Za-z0-9._ -]")
  private val INFO_KEYS = listOf("/Title", "/Author", "/Subject", "/Keywords", "/Creator", "/Producer", "/CreationDate", "/ModDate")

  /** Inspecciona un PDF desde [uri] leyendo sus metadatos ocultos y contando páginas con [PdfRenderer]. */
  fun inspectUri(context: Context, uri: Uri): PdfMetadataAuditReport {
    val fileName = sanitizeDisplayFileName(resolveDisplayName(context, uri))
    val rawBytes = readBoundedBytes(context, uri)
      ?: return PdfMetadataAuditReport(false, fileName, summaryLabel = "No se pudo leer el archivo (máximo admitido: 32 MB).")
    val base = inspectBytes(rawBytes, fileName)
    if (!base.isValidPdf) return base

    var pages = 0
    var locked = base.isPasswordProtected
    runCatching {
      context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
        PdfRenderer(pfd).use { renderer -> pages = renderer.pageCount }
      }
    }.onFailure { err ->
      val msg = err.message.orEmpty()
      if (err is SecurityException || msg.contains("password", true) || msg.contains("encrypt", true)) locked = true
    }
    val finalSummary = if (locked) "Este PDF está protegido con contraseña. Por privacidad, NextTools no almacena ni prueba claves." else base.summaryLabel
    return base.copy(pageCount = pages, isPasswordProtected = locked, summaryLabel = finalSummary)
  }

  /** Audita en memoria los metadatos `/Info` y XMP de un PDF sin requerir APIs de Android (testeable en JVM). */
  fun inspectBytes(bytes: ByteArray, fileName: String = "documento.pdf"): PdfMetadataAuditReport {
    val safeName = sanitizeDisplayFileName(fileName)
    if (!isPdfHeader(bytes)) {
      return PdfMetadataAuditReport(false, safeName, bytes.size.toLong(), summaryLabel = "El archivo no es un PDF válido.")
    }
    val latin: CharSequence = Latin1ByteCharSequence(bytes)
    val values = HashMap<String, String?>()
    INFO_KEYS.forEach { key -> values[key] = extractInfoKeyValue(latin, key) }
    val xmpRange = findXmpPayloadRange(latin)
    val hasXmp = xmpRange != null && (xmpRange.first until xmpRange.second).any { idx -> latin[idx] > ' ' }
    val report = PdfMetadataAuditReport(
      isValidPdf = true, fileName = safeName, fileSizeBytes = bytes.size.toLong(),
      isPasswordProtected = latin.indexOf("/Encrypt") >= 0, pdfVersion = extractPdfVersion(latin),
      title = values["/Title"], author = values["/Author"], subject = values["/Subject"],
      keywords = values["/Keywords"], creator = values["/Creator"], producer = values["/Producer"],
      creationDate = values["/CreationDate"]?.let(::formatPdfDateReadable),
      modDate = values["/ModDate"]?.let(::formatPdfDateReadable), hasXmpMetadata = hasXmp,
    )
    val summary = when {
      report.isPasswordProtected -> "PDF protegido con contraseña. Por privacidad, NextTools no almacena ni prueba claves."
      report.hasAnyMetadata -> "Detectamos ${report.detectedFieldsCount} metadato(s) oculto(s) de autoría, software o fechas."
      else -> "Sin metadatos de autoría ni XMP detectados en texto claro."
    }
    return report.copy(summaryLabel = summary)
  }

  /**
   * Limpia en el lugar los metadatos `/Info` y XMP preservando exactamente los offsets `xref` del PDF,
   * y re-audita el resultado en memoria para confirmar la eliminación.
   */
  fun cleanAndVerifyBytes(rawBytes: ByteArray, fileName: String = "documento.pdf"): PdfCleanVerificationResult? {
    if (!isPdfHeader(rawBytes)) return null
    val before = inspectBytes(rawBytes, fileName)
    val cleaned = rawBytes.copyOf()
    val latin: CharSequence = Latin1ByteCharSequence(cleaned)

    var wipedCount = 0
    INFO_KEYS.forEach { key -> wipedCount += wipeInfoKeyOccurrences(cleaned, latin, key) }
    val xmpWiped = wipeXmpPacketsInPlace(cleaned, latin)

    val after = inspectBytes(cleaned, fileName)
    val summary = when {
      !before.hasAnyMetadata -> "El PDF ya estaba libre de metadatos ocultos detectables."
      !after.hasAnyMetadata -> "Verificado localmente: ${before.detectedFieldsCount} metadato(s) borrados sin alterar las páginas."
      else -> "Verificado localmente: metadatos en texto claro eliminados (pueden existir flujos comprimidos internos)."
    }
    return PdfCleanVerificationResult(cleaned, before, after, wipedCount, xmpWiped, summary)
  }

  /**
   * Renderiza una página específica del PDF sobre un [Bitmap] blanco usando [PdfRenderer] nativo.
   */
  fun renderPdfPageBitmap(
    context: Context,
    uri: Uri,
    pageIndex: Int,
    targetWidthPx: Int = 1080,
  ): Bitmap? =
    runCatching {
      context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
        PdfRenderer(pfd).use { renderer ->
          if (renderer.pageCount <= 0) return@runCatching null
          val safeIndex = pageIndex.coerceIn(0, renderer.pageCount - 1)
          renderer.openPage(safeIndex).use { page ->
            val srcW = page.width.coerceAtLeast(1)
            val srcH = page.height.coerceAtLeast(1)
            val desiredW = targetWidthPx.coerceIn(320, MAX_PREVIEW_DIM_PX)
            val scale = desiredW.toFloat() / srcW.toFloat()
            val outW = desiredW
            val outH = (srcH * scale).toInt().coerceIn(320, MAX_PREVIEW_DIM_PX * 2)
            val bitmap = createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.WHITE)
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            bitmap
          }
        }
      }
    }.getOrNull()

  /** Limpia el PDF seleccionado y lo guarda en [outputStream] devolviendo la verificación local. */
  fun writeCleanPdfToStream(context: Context, sourceUri: Uri, fileName: String, outputStream: OutputStream): PdfCleanVerificationResult? {
    val rawBytes = readBoundedBytes(context, sourceUri) ?: return null
    val verified = cleanAndVerifyBytes(rawBytes, fileName) ?: return null
    val ok = runCatching { outputStream.write(verified.cleanedBytes); outputStream.flush(); true }.getOrDefault(false)
    return if (ok) verified else null
  }

  /** Genera un PDF limpio temporal dentro de `cacheDir/shared_media/` listo para compartir por [FileProvider]. */
  fun writeShareableCleanPdf(
    context: Context,
    sourceUri: Uri,
    fileName: String,
  ): Pair<Uri, PdfCleanVerificationResult>? {
    val rawBytes = readBoundedBytes(context, sourceUri) ?: return null
    val verified = cleanAndVerifyBytes(rawBytes, fileName) ?: return null
    val shareDir = File(context.cacheDir, "shared_media").apply { mkdirs() }
    val cutoff = System.currentTimeMillis() - SHARE_CACHE_TTL_MS
    shareDir.listFiles()?.forEach { f -> if (f.isFile && f.lastModified() < cutoff) runCatching { f.delete() } }
    val outFile = File(shareDir, "nexttools_pdf_limpio.pdf")
    val canonicalDir = runCatching { shareDir.canonicalPath }.getOrNull() ?: return null
    val canonicalOut = runCatching { outFile.canonicalPath }.getOrNull() ?: return null
    if (!canonicalOut.startsWith("$canonicalDir${File.separator}")) return null
    val ok = runCatching { outFile.outputStream().use { out -> out.write(verified.cleanedBytes); out.flush() }; true }.getOrDefault(false)
    if (!ok) return null
    val shareUri = runCatching { FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile) }.getOrNull() ?: return null
    return shareUri to verified
  }

  /**
   * Sanitiza `OpenableColumns.DISPLAY_NAME` de proveedores externos contra secuencias de salto de ruta
   * (`../`, `/`, `\`), caracteres de control y nombres desbordados.
   */
  fun sanitizeDisplayFileName(rawName: String?): String {
    if (rawName.isNullOrBlank()) return "documento.pdf"
    val baseOnly = rawName.substringAfterLast('/').substringAfterLast('\\')
    val clean = baseOnly.replace("..", "").replace(SAFE_NAME_REGEX, "_").trim().trim('.').take(MAX_DISPLAY_NAME_LEN)
    if (clean.isBlank()) return "documento.pdf"
    return if (clean.endsWith(".pdf", ignoreCase = true)) clean else "$clean.pdf"
  }

  fun suggestCleanFileName(originalName: String): String {
    val safe = sanitizeDisplayFileName(originalName)
    val base = safe.substringBeforeLast('.').ifBlank { "documento" }
    return "${base}_sin_metadatos.pdf"
  }

  private fun isPdfHeader(bytes: ByteArray): Boolean {
    if (bytes.size < 8) return false
    val head = String(bytes, 0, bytes.size.coerceAtMost(1024), StandardCharsets.ISO_8859_1)
    return head.contains("%PDF-")
  }

  private fun extractPdfVersion(latin: CharSequence): String? {
    val idx = latin.indexOf("%PDF-")
    if (idx < 0 || idx + 8 > latin.length) return null
    val ver = latin.subSequence(idx + 5, idx + 8).toString()
    return if (Regex("\\d\\.\\d").matches(ver)) "PDF $ver" else null
  }

  private fun extractInfoKeyValue(latin: CharSequence, key: String): String? {
    var searchPos = 0
    while (searchPos < latin.length) {
      val keyIdx = latin.indexOf(key, searchPos)
      if (keyIdx < 0) return null
      val afterKey = keyIdx + key.length
      if (afterKey < latin.length && isPdfDelimiter(latin[afterKey])) {
        val valueSpan = locatePdfValueSpan(latin, afterKey)
        if (valueSpan != null) {
          val decoded = decodePdfString(latin, valueSpan)
          if (!decoded.isNullOrBlank()) return decoded
        }
      }
      searchPos = afterKey
    }
    return null
  }

  private fun wipeInfoKeyOccurrences(target: ByteArray, latin: CharSequence, key: String): Int {
    var wiped = 0
    var searchPos = 0
    while (searchPos < latin.length) {
      val keyIdx = latin.indexOf(key, searchPos)
      if (keyIdx < 0) break
      val afterKey = keyIdx + key.length
      if (afterKey < latin.length && isPdfDelimiter(latin[afterKey])) {
        val span = locatePdfValueSpan(latin, afterKey)
        if (span != null && span.innerEnd > span.innerStart) {
          val fillByte = if (span.isHex) '0'.code.toByte() else ' '.code.toByte()
          for (i in span.innerStart until span.innerEnd) {
            target[i] = fillByte
          }
          wiped++
          searchPos = span.outerEnd
          continue
        }
      }
      searchPos = afterKey
    }
    return wiped
  }

  private fun wipeXmpPacketsInPlace(target: ByteArray, latin: CharSequence): Boolean {
    var wipedAny = false
    var searchPos = 0
    while (searchPos < latin.length) {
      val range = findXmpPayloadRange(latin, searchPos) ?: break
      for (i in range.first until range.second) {
        target[i] = ' '.code.toByte()
      }
      wipedAny = true
      searchPos = range.second
    }
    return wipedAny
  }

  private fun findXmpPayloadRange(latin: CharSequence, fromIndex: Int = 0): Pair<Int, Int>? {
    val startTag = latin.indexOf("<x:xmpmeta", fromIndex)
    if (startTag < 0) return null
    val openEnd = latin.indexOf('>', startTag)
    if (openEnd < 0) return null
    val closeTag = latin.indexOf("</x:xmpmeta>", openEnd + 1)
    if (closeTag < 0 || closeTag <= openEnd + 1) return null
    return (openEnd + 1) to closeTag
  }

  private data class PdfValueSpan(val innerStart: Int, val innerEnd: Int, val outerEnd: Int, val isHex: Boolean)

  private fun locatePdfValueSpan(latin: CharSequence, startOffset: Int): PdfValueSpan? {
    var i = startOffset
    while (i < latin.length && latin[i].isWhitespace()) i++
    if (i >= latin.length) return null
    return when (latin[i]) {
      '(' -> locateLiteralStringSpan(latin, i)
      '<' -> locateHexStringSpan(latin, i)
      else -> null
    }
  }

  private fun locateLiteralStringSpan(latin: CharSequence, openParen: Int): PdfValueSpan? {
    var depth = 1
    var i = openParen + 1
    val maxEnd = (openParen + 2048).coerceAtMost(latin.length)
    while (i < maxEnd && depth > 0) {
      val ch = latin[i]
      if (ch == '\\') {
        i += 2
        continue
      }
      if (ch == '(') depth++
      else if (ch == ')') depth--
      i++
    }
    if (depth != 0) return null
    return PdfValueSpan(innerStart = openParen + 1, innerEnd = i - 1, outerEnd = i, isHex = false)
  }

  private fun locateHexStringSpan(latin: CharSequence, openAngle: Int): PdfValueSpan? {
    if (openAngle + 1 < latin.length && latin[openAngle + 1] == '<') return null
    val close = latin.indexOf('>', openAngle + 1)
    if (close < 0 || close - openAngle > 2048) return null
    return PdfValueSpan(innerStart = openAngle + 1, innerEnd = close, outerEnd = close + 1, isHex = true)
  }

  private fun decodePdfString(latin: CharSequence, span: PdfValueSpan): String? {
    val raw = latin.subSequence(span.innerStart, span.innerEnd).toString()
    val text =
      if (span.isHex) decodePdfHex(raw)
      else raw.replace("\\(", "(").replace("\\)", ")").replace("\\\\", "\\")
    val clean = text.filter { it >= ' ' }.trim().take(MAX_META_VALUE_LEN)
    return clean.ifBlank { null }
  }

  private fun decodePdfHex(hexRaw: String): String {
    val hex = hexRaw.filter { !it.isWhitespace() }
    if (hex.length < 2 || hex.all { it == '0' }) return ""
    val padded = if (hex.length % 2 == 1) "${hex}0" else hex
    val bytes = ByteArray(padded.length / 2)
    for (i in bytes.indices) {
      val hi = Character.digit(padded[i * 2], 16)
      val lo = Character.digit(padded[i * 2 + 1], 16)
      if (hi < 0 || lo < 0) return ""
      bytes[i] = ((hi shl 4) or lo).toByte()
    }
    val hasUtf16BeBom = bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()
    return if (hasUtf16BeBom) String(bytes, 2, bytes.size - 2, StandardCharsets.UTF_16BE)
    else String(bytes, StandardCharsets.ISO_8859_1)
  }

  private fun formatPdfDateReadable(raw: String): String {
    val trimmed = raw.removePrefix("D:").trim()
    if (trimmed.length >= 14 && trimmed.substring(0, 14).all { it.isDigit() }) {
      val y = trimmed.substring(0, 4)
      val m = trimmed.substring(4, 6)
      val d = trimmed.substring(6, 8)
      val hh = trimmed.substring(8, 10)
      val mm = trimmed.substring(10, 12)
      return "$y-$m-$d $hh:$mm"
    }
    return raw
  }

  private fun isPdfDelimiter(c: Char): Boolean = c.isWhitespace() || c == '(' || c == '<'

  private fun resolveDisplayName(context: Context, uri: Uri): String? =
    runCatching {
      context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0) else null
      }
    }.getOrNull()

  private fun readBoundedBytes(context: Context, uri: Uri): ByteArray? =
    runCatching {
      context.contentResolver.openInputStream(uri)?.use { input ->
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0
        while (true) {
          val read = input.read(buf)
          if (read <= 0) break
          total += read
          if (total > MAX_PDF_BYTES) return null
          out.write(buf, 0, read)
        }
        out.toByteArray()
      }
    }.getOrNull()

  /** Vista `CharSequence` ISO-8859-1 de copia cero sobre [bytes] para PDFs grandes sin duplicar memoria. */
  private class Latin1ByteCharSequence(
    private val bytes: ByteArray,
    private val start: Int = 0,
    override val length: Int = bytes.size - start,
  ) : CharSequence {
    override fun get(index: Int): Char {
      if (index !in 0 until length) throw IndexOutOfBoundsException("Índice fuera de rango: $index")
      return (bytes[start + index].toInt() and 0xFF).toChar()
    }

    override fun subSequence(startIndex: Int, endIndex: Int): CharSequence {
      if (startIndex < 0 || endIndex > length || startIndex > endIndex) throw IndexOutOfBoundsException("Rango inválido")
      return Latin1ByteCharSequence(bytes, start + startIndex, endIndex - startIndex)
    }

    override fun toString(): String = String(bytes, start, length, StandardCharsets.ISO_8859_1)
  }
}
