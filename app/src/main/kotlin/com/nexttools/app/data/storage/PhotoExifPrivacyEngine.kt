package com.nexttools.app.data.storage

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.net.Uri
import androidx.compose.runtime.Immutable
import com.nexttools.app.data.scanner.QrImageDecodeSupport
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets

/**
 * Reporte inmutable de privacidad tras inspeccionar los metadatos ocultos (EXIF/GPS/XMP/IPTC) de una foto.
 */
@Immutable
data class PhotoExifAuditReport(
  val formatLabel: String = "Imagen",
  val mimeType: String = "image/jpeg",
  val fileExtension: String = "jpg",
  val fileSizeBytes: Long = 0L,
  val hasGpsLocation: Boolean = false,
  val gpsLatitude: Double? = null,
  val gpsLongitude: Double? = null,
  val gpsAltitudeMeters: Double? = null,
  val gpsDateTimeUtc: String? = null,
  val cameraMakeModel: String? = null,
  val cameraSerialOrOwner: String? = null,
  val dateTimeOriginal: String? = null,
  val software: String? = null,
  val xmpCreatorTool: String? = null,
  val authorOrCopyright: String? = null,
  val captureDetails: String? = null,
  val imageDimensions: String? = null,
  val embeddedCommentPreview: String? = null,
  val estimatedStrippableBytes: Long = 0L,
  val orientation: Int = 1,
  val metadataSegmentsFound: List<String> = emptyList(),
  val hasSensitiveMetadata: Boolean = false,
  val privacyVerdict: String = "",
)

/**
 * Motor 100 % offline para inspeccionar y eliminar metadatos EXIF, GPS, XMP, IPTC y comentarios
 * de fotografías sin dependencias externas.
 *
 * - En JPEG con orientación normal (`1`) y PNG realiza limpieza binaria **sin pérdida de calidad visual**.
 * - En JPEG rotados (`orientation 2..8`) o WebP hornea la orientación en los píxeles y re-exporta sin metadatos.
 */
object PhotoExifPrivacyEngine {

  private const val MAX_PHOTO_BYTES = 16 * 1024 * 1024
  private const val MAX_SHARE_FILES = 8
  private const val SHARED_MEDIA_DIR = "shared_media"

  private val PNG_SIGNATURE = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
  private val PNG_PRIVACY_CHUNKS = setOf("eXIf", "tEXt", "iTXt", "zTXt", "tIME")
  private val JPEG_PRIVATE_MARKERS = setOf(0xE1, 0xEC, 0xED, 0xFE)

  /**
   * Lee los bytes de una foto seleccionada vía SAF/`PickVisualMedia` con tope estricto anti-OOM (16 MB).
   */
  fun readBoundedBytes(context: Context, uri: Uri): ByteArray? =
    runCatching {
      context.contentResolver.openInputStream(uri)?.use { input ->
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0
        while (true) {
          val read = input.read(buf)
          if (read <= 0) break
          total += read
          if (total > MAX_PHOTO_BYTES) return@use null
          out.write(buf, 0, read)
        }
        out.toByteArray()
      }
    }.getOrNull()

  /**
   * Inspecciona metadatos EXIF/GPS/XMP/IPTC/comentarios desde un arreglo de bytes (100 % JVM testeable).
   */
  fun inspectBytes(bytes: ByteArray): PhotoExifAuditReport {
    if (bytes.size < 12) {
      return PhotoExifAuditReport(
        fileSizeBytes = bytes.size.toLong(),
        privacyVerdict = "Archivo demasiado pequeño o no reconocido como fotografía.",
      )
    }
    return when {
      isJpeg(bytes) -> inspectJpeg(bytes)
      isPng(bytes) -> inspectPng(bytes)
      isWebp(bytes) -> inspectWebp(bytes)
      else ->
        PhotoExifAuditReport(
          fileSizeBytes = bytes.size.toLong(),
          privacyVerdict = "Formato de imagen genérico: al guardar copia se eliminará cualquier metadato.",
        )
    }
  }

  /**
   * Elimina de forma binaria sin pérdida todos los bloques de privacidad JPEG (APP1 EXIF/XMP, APP12, APP13 IPTC, COM).
   * Conserva intactos SOI, APP0 (JFIF), APP2 (perfil de color ICC) y los datos de imagen.
   */
  fun stripJpegMetadataLossless(bytes: ByteArray): ByteArray? {
    if (!PhotoExifSelectiveSanitizer.isJpeg(bytes)) return null
    val out = ByteArrayOutputStream(bytes.size).apply { write(0xFF); write(0xD8) }
    var pos = 2
    while (pos + 1 < bytes.size) {
      if ((bytes[pos].toInt() and 0xFF) != 0xFF) return null
      while (pos < bytes.size && (bytes[pos].toInt() and 0xFF) == 0xFF) pos++
      if (pos >= bytes.size) break
      val marker = bytes[pos++].toInt() and 0xFF
      if (marker == 0xD9) { out.write(0xFF); out.write(0xD9); return out.toByteArray() }
      if (marker == 0xDA) { out.write(0xFF); out.write(0xDA); out.write(bytes, pos, bytes.size - pos); return out.toByteArray() }
      if (marker == 0x01 || marker in 0xD0..0xD7) { out.write(0xFF); out.write(marker); continue }
      if (pos + 1 >= bytes.size) return null
      val segLen = PhotoExifTiffParser.readU16Be(bytes, pos)
      if (segLen < 2 || pos + segLen > bytes.size) return null
      if (marker !in JPEG_PRIVATE_MARKERS) { out.write(0xFF); out.write(marker); out.write(bytes, pos, segLen) }
      pos += segLen
    }
    return out.toByteArray()
  }

  /**
   * Elimina de forma binaria sin pérdida los chunks de privacidad PNG (`eXIf`, `tEXt`, `iTXt`, `zTXt`, `tIME`).
   */
  fun stripPngMetadataLossless(bytes: ByteArray): ByteArray? {
    if (!PhotoExifSelectiveSanitizer.isPng(bytes)) return null
    val out = ByteArrayOutputStream(bytes.size).apply { write(PNG_SIGNATURE) }
    var pos = 8
    while (pos + 12 <= bytes.size) {
      val len = PhotoExifTiffParser.readI32Be(bytes, pos)
      if (len < 0 || pos.toLong() + 12L + len.toLong() > bytes.size.toLong()) return null
      val type = String(bytes, pos + 4, 4, StandardCharsets.US_ASCII)
      val totalChunk = 12 + len
      if (type !in PNG_PRIVACY_CHUNKS) out.write(bytes, pos, totalChunk)
      pos += totalChunk
      if (type == "IEND") break
    }
    return out.toByteArray()
  }

  /**
   * Genera una copia limpia sin metadatos (total o selectiva según [options]) hacia un flujo de salida (SAF)
   * preservando la orientación visual y devuelve el resultado verificado localmente.
   */
  fun writeCleanPhotoToStream(
    context: Context,
    sourceUri: Uri,
    report: PhotoExifAuditReport,
    outputStream: OutputStream,
    options: PhotoMetadataCleanOptions = PhotoMetadataCleanOptions(),
  ): Boolean = writeCleanPhotoAndVerifyToStream(context, sourceUri, report, outputStream, options) != null

  /**
   * Limpia la foto en el dispositivo, verifica el resultado antes/después y escribe el archivo al flujo destino.
   */
  fun writeCleanPhotoAndVerifyToStream(
    context: Context,
    sourceUri: Uri,
    report: PhotoExifAuditReport,
    outputStream: OutputStream,
    options: PhotoMetadataCleanOptions = PhotoMetadataCleanOptions(),
  ): PhotoCleanVerificationResult? {
    val rawBytes = readBoundedBytes(context, sourceUri) ?: return null
    val jpegLosslessEligible = isJpeg(rawBytes) && (report.orientation == 1 || !options.removeAll)
    val canRunLossless = jpegLosslessEligible || isPng(rawBytes)
    if (canRunLossless) {
      val verified = PhotoExifSelectiveSanitizer.cleanAndVerifyBytes(rawBytes, options)
      if (verified != null) {
        val written =
          runCatching {
            outputStream.write(verified.cleanedBytes)
            outputStream.flush()
            true
          }.getOrDefault(false)
        if (written) return verified
      }
    }
    val memOut = ByteArrayOutputStream()
    if (!reencodeOrientedCleanBitmap(context, sourceUri, report, memOut)) return null
    val cleanBytes = memOut.toByteArray()
    val written = runCatching { outputStream.write(cleanBytes); outputStream.flush(); true }.getOrDefault(false)
    if (!written) return null
    val after = inspectBytes(cleanBytes)
    return PhotoCleanVerificationResult(
      cleanedBytes = cleanBytes,
      beforeReport = report,
      afterReport = after,
      bytesRemoved = (rawBytes.size.toLong() - cleanBytes.size.toLong()).coerceAtLeast(0L),
      verificationSummary = "GPS, cámara, fecha y metadatos ocultos borrados",
    )
  }

  /**
   * Guarda una copia temporal limpia en `cacheDir/shared_media` para compartir vía `FileProvider`.
   */
  fun writeShareableCleanPhoto(
    context: Context,
    sourceUri: Uri,
    report: PhotoExifAuditReport,
    options: PhotoMetadataCleanOptions = PhotoMetadataCleanOptions(),
  ): File? = writeShareableCleanPhotoVerified(context, sourceUri, report, options)?.first

  /**
   * Guarda una copia temporal limpia y devuelve el archivo listo para compartir junto a su verificación local.
   */
  fun writeShareableCleanPhotoVerified(
    context: Context,
    sourceUri: Uri,
    report: PhotoExifAuditReport,
    options: PhotoMetadataCleanOptions = PhotoMetadataCleanOptions(),
  ): Pair<File, PhotoCleanVerificationResult>? =
    runCatching {
      val dir = File(context.cacheDir, SHARED_MEDIA_DIR).apply { if (!exists()) mkdirs() }
      pruneOldShareFiles(dir)
      val ext = if (report.fileExtension == "png") "png" else "jpg"
      val outFile = File(dir, "nexttools_limpia_${System.currentTimeMillis()}.$ext")
      val verified = FileOutputStream(outFile).use { fos -> writeCleanPhotoAndVerifyToStream(context, sourceUri, report, fos, options) }
      if (verified != null) outFile to verified else {
        runCatching { outFile.delete() }
        null
      }
    }.getOrNull()

  private fun reencodeOrientedCleanBitmap(
    context: Context,
    sourceUri: Uri,
    report: PhotoExifAuditReport,
    outputStream: OutputStream,
  ): Boolean =
    runCatching {
      val decoded = QrImageDecodeSupport.decodeGalleryBitmapSafely(context.contentResolver, sourceUri) ?: return@runCatching false
      var oriented: Bitmap = decoded
      try {
        val matrix = buildOrientationMatrix(report.orientation)
        if (matrix != null) oriented = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
        val format = if (report.fileExtension == "png") Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
        oriented.compress(format, if (format == Bitmap.CompressFormat.PNG) 100 else 95, outputStream)
      } finally {
        if (oriented !== decoded && !oriented.isRecycled) oriented.recycle()
        if (!decoded.isRecycled) decoded.recycle()
      }
    }.getOrDefault(false)

  private fun buildOrientationMatrix(orientation: Int): Matrix? =
    when (orientation) {
      2 -> Matrix().apply { setScale(-1f, 1f) }
      3 -> Matrix().apply { setRotate(180f) }
      4 -> Matrix().apply { setRotate(180f); postScale(-1f, 1f) }
      5 -> Matrix().apply { setRotate(90f); postScale(-1f, 1f) }
      6 -> Matrix().apply { setRotate(90f) }
      7 -> Matrix().apply { setRotate(270f); postScale(-1f, 1f) }
      8 -> Matrix().apply { setRotate(270f) }
      else -> null
    }

  private fun inspectJpeg(bytes: ByteArray): PhotoExifAuditReport {
    val segments = LinkedHashSet<String>()
    var parsedTiff: ParsedTiffMetadata? = null
    var parsedXmp: ParsedXmpMetadata? = null
    var commentPreview: String? = null
    var strippableBytes = 0L
    var pos = 2
    while (pos + 1 < bytes.size) {
      if ((bytes[pos].toInt() and 0xFF) != 0xFF) break
      while (pos < bytes.size && (bytes[pos].toInt() and 0xFF) == 0xFF) pos++
      if (pos >= bytes.size) break
      val marker = bytes[pos].toInt() and 0xFF
      pos++
      if (marker == 0xD9 || marker == 0xDA) break
      if (marker == 0x01 || marker in 0xD0..0xD7) continue
      if (pos + 1 >= bytes.size) break
      val segLen = PhotoExifTiffParser.readU16Be(bytes, pos)
      if (segLen < 2 || pos + segLen > bytes.size) break
      val dataStart = pos + 2
      val dataLen = segLen - 2
      when (marker) {
        0xE1 -> {
          strippableBytes += segLen + 2
          if (dataLen >= 6 && matchesAscii(bytes, dataStart, "Exif\u0000\u0000")) {
            segments.add("EXIF (cámara/fecha/GPS)")
            if (parsedTiff == null) parsedTiff = PhotoExifTiffParser.parseTiffBlock(bytes, dataStart + 6, dataLen - 6)
          } else if (dataLen >= 28 && matchesAscii(bytes, dataStart, "http://ns.adobe.com/xap/")) {
            segments.add("XMP (historial de edición)")
            if (parsedXmp == null) parsedXmp = PhotoExifTiffParser.parseXmpSnippet(bytes, dataStart + 28, dataLen - 28)
          } else {
            segments.add("Metadatos APP1")
          }
        }
        0xED -> { strippableBytes += segLen + 2; segments.add("IPTC / Photoshop") }
        0xEC -> { strippableBytes += segLen + 2; segments.add("Datos del fabricante (APP12)") }
        0xFE -> {
          strippableBytes += segLen + 2
          segments.add("Comentarios incrustados")
          if (commentPreview == null && dataLen > 0) commentPreview = extractSafeTextPreview(bytes, dataStart, dataLen)
        }
      }
      pos += segLen
    }
    return buildAuditReport("JPEG", "image/jpeg", "jpg", bytes.size.toLong(), segments.toList(), parsedTiff, parsedXmp, commentPreview, strippableBytes)
  }

  private fun inspectPng(bytes: ByteArray): PhotoExifAuditReport {
    val segments = LinkedHashSet<String>()
    var parsedTiff: ParsedTiffMetadata? = null
    var commentPreview: String? = null
    var strippableBytes = 0L
    var pos = 8
    while (pos + 12 <= bytes.size) {
      val len = PhotoExifTiffParser.readI32Be(bytes, pos)
      if (len < 0 || pos.toLong() + 12L + len.toLong() > bytes.size.toLong()) break
      val type = String(bytes, pos + 4, 4, StandardCharsets.US_ASCII)
      when (type) {
        "eXIf" -> {
          strippableBytes += 12 + len
          segments.add("EXIF incrustado (PNG)")
          if (parsedTiff == null) parsedTiff = PhotoExifTiffParser.parseTiffBlock(bytes, pos + 8, len)
        }
        "tEXt", "iTXt", "zTXt" -> {
          strippableBytes += 12 + len
          segments.add("Texto/metadatos PNG ($type)")
          if (type == "tEXt" && commentPreview == null && len > 0) commentPreview = extractSafeTextPreview(bytes, pos + 8, len)
        }
        "tIME" -> { strippableBytes += 12 + len; segments.add("Marca temporal PNG") }
      }
      pos += 12 + len
      if (type == "IEND") break
    }
    return buildAuditReport("PNG", "image/png", "png", bytes.size.toLong(), segments.toList(), parsedTiff, null, commentPreview, strippableBytes)
  }

  private fun inspectWebp(bytes: ByteArray): PhotoExifAuditReport {
    val segments = LinkedHashSet<String>()
    var parsedTiff: ParsedTiffMetadata? = null
    var parsedXmp: ParsedXmpMetadata? = null
    var strippableBytes = 0L
    var pos = 12
    while (pos + 8 <= bytes.size) {
      val chunkId = String(bytes, pos, 4, StandardCharsets.US_ASCII)
      val chunkLen = PhotoExifTiffParser.readI32Le(bytes, pos + 4)
      if (chunkLen < 0 || pos.toLong() + 8L + chunkLen.toLong() > bytes.size.toLong()) break
      if (chunkId == "EXIF") {
        strippableBytes += 8 + chunkLen
        segments.add("EXIF incrustado (WebP)")
        val tiffOffset = if (chunkLen >= 6 && matchesAscii(bytes, pos + 8, "Exif\u0000\u0000")) 6 else 0
        if (parsedTiff == null) parsedTiff = PhotoExifTiffParser.parseTiffBlock(bytes, pos + 8 + tiffOffset, chunkLen - tiffOffset)
      } else if (chunkId == "XMP ") {
        strippableBytes += 8 + chunkLen
        segments.add("XMP (historial de edición)")
        if (parsedXmp == null) parsedXmp = PhotoExifTiffParser.parseXmpSnippet(bytes, pos + 8, chunkLen)
      }
      pos += 8 + chunkLen + (chunkLen and 1)
    }
    val baseReport =
      buildAuditReport("WebP", "image/jpeg", "jpg", bytes.size.toLong(), segments.toList(), parsedTiff, parsedXmp, null, strippableBytes)
    return baseReport.copy(
      privacyVerdict = "${baseReport.privacyVerdict} Al guardar copia limpia se exportará en formato JPEG sin metadatos.",
    )
  }

  private fun buildAuditReport(
    format: String,
    mime: String,
    ext: String,
    sizeBytes: Long,
    segments: List<String>,
    tiff: ParsedTiffMetadata?,
    xmp: ParsedXmpMetadata?,
    commentPreview: String?,
    strippableBytes: Long,
  ): PhotoExifAuditReport {
    val hasGps = tiff?.latitude != null && tiff.longitude != null
    val makeModel = listOfNotNull(tiff?.make, tiff?.model).distinct().joinToString(" ").ifBlank { xmp?.cameraMakeModel }
    val dateResolved = tiff?.dateTime ?: xmp?.createDate
    val authorCopy = listOfNotNull(tiff?.artist, tiff?.copyright, xmp?.creator).distinct().joinToString(" • ").ifBlank { null }
    val captureFull = listOfNotNull(tiff?.captureSummary, tiff?.lensModel).joinToString(" • ").ifBlank { null }
    val commentFull = commentPreview ?: tiff?.userComment
    val hasMetaFields =
      listOfNotNull(makeModel, dateResolved, tiff?.software, authorCopy, xmp?.creatorTool).isNotEmpty()
    val hasSensitive = hasGps || hasMetaFields || segments.isNotEmpty()
    val verdict =
      when {
        hasGps -> "Alerta de privacidad: esta foto contiene tu ubicación GPS exacta."
        hasSensitive -> "Contiene metadatos ocultos de cámara, fecha o edición."
        else -> "Foto limpia: no se detectaron coordenadas GPS ni metadatos ocultos."
      }
    return PhotoExifAuditReport(
      formatLabel = format,
      mimeType = mime,
      fileExtension = ext,
      fileSizeBytes = sizeBytes,
      hasGpsLocation = hasGps,
      gpsLatitude = tiff?.latitude,
      gpsLongitude = tiff?.longitude,
      gpsAltitudeMeters = tiff?.altitudeMeters,
      gpsDateTimeUtc = tiff?.gpsDateTimeUtc,
      cameraMakeModel = makeModel,
      cameraSerialOrOwner = tiff?.cameraSerialOrOwner,
      dateTimeOriginal = dateResolved,
      software = tiff?.software,
      xmpCreatorTool = xmp?.creatorTool,
      authorOrCopyright = authorCopy,
      captureDetails = captureFull,
      imageDimensions = tiff?.pixelDimensions,
      embeddedCommentPreview = commentFull,
      estimatedStrippableBytes = strippableBytes,
      orientation = tiff?.orientation ?: 1,
      metadataSegmentsFound = segments,
      hasSensitiveMetadata = hasSensitive,
      privacyVerdict = verdict,
    )
  }

  private fun extractSafeTextPreview(bytes: ByteArray, offset: Int, len: Int): String? {
    val raw = String(bytes, offset, len.coerceAtMost(96), StandardCharsets.UTF_8)
    return raw.map { if (it == '\u0000') ':' else if (it.code < 0x20) ' ' else it }.joinToString("").trim().take(80).ifBlank { null }
  }

  private fun isJpeg(bytes: ByteArray): Boolean = PhotoExifSelectiveSanitizer.isJpeg(bytes)
  private fun isPng(bytes: ByteArray): Boolean = PhotoExifSelectiveSanitizer.isPng(bytes)
  private fun isWebp(bytes: ByteArray): Boolean =
    bytes.size >= 12 && matchesAscii(bytes, 0, "RIFF") && matchesAscii(bytes, 8, "WEBP")
  private fun matchesAscii(bytes: ByteArray, offset: Int, target: String): Boolean =
    PhotoExifSelectiveSanitizer.matchesAscii(bytes, offset, target)

  private fun pruneOldShareFiles(dir: File) {
    val files = dir.listFiles()?.filter { it.isFile } ?: return
    if (files.size < MAX_SHARE_FILES) return
    files.sortedBy { it.lastModified() }.take(files.size - MAX_SHARE_FILES + 1).forEach { runCatching { it.delete() } }
  }
}
