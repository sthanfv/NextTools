package com.nexttools.app.data.storage

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import androidx.compose.runtime.Immutable
import androidx.core.content.FileProvider
import com.nexttools.app.data.scanner.QrImageDecodeSupport
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import kotlin.math.roundToInt

/**
 * Formato de exportación admitido por el compresor offline de fotografías.
 */
enum class PhotoExportFormat(
  val label: String,
  val fileExtension: String,
  val mimeType: String,
) {
  WEBP(label = "WebP (más liviano)", fileExtension = "webp", mimeType = "image/webp"),
  JPEG(label = "JPEG (universal)", fileExtension = "jpg", mimeType = "image/jpeg"),
}

/**
 * Preajustes claros de calidad visual para reducir peso sin jerga técnica.
 */
enum class PhotoCompressionPreset(
  val label: String,
  val quality: Int,
) {
  ALTA(label = "Alta (90%)", quality = 90),
  EQUILIBRADA(label = "Equilibrada (78%)", quality = 78),
  LIGERA(label = "Ligera (62%)", quality = 62),
}

/**
 * Límite máximo opcional del lado mayor al exportar la fotografía comprimida.
 */
enum class PhotoMaxDimensionOption(
  val label: String,
  val maxSidePx: Int,
) {
  ORIGINAL(label = "Original", maxSidePx = 3200),
  HD_1920(label = "1920 px", maxSidePx = 1920),
  COMPACT_1280(label = "1280 px", maxSidePx = 1280),
}

/**
 * Resultado inmutable de compresión local con métricas reales de ahorro y dimensiones.
 */
@Immutable
data class PhotoCompressionResult(
  val originalBytes: Long,
  val compressedBytes: Long,
  val savedBytes: Long,
  val savedPercent: Int,
  val outputWidth: Int,
  val outputHeight: Int,
  val formatLabel: String,
  val fileExtension: String,
  val mimeType: String,
)

/**
 * Motor 100 % offline y sin dependencias externas para comprimir y convertir fotos a WebP o JPEG
 * eliminando por completo EXIF/GPS/XMP y horneando la orientación visual de forma segura anti-OOM.
 */
object PhotoCompressionEngine {

  private const val SHARED_MEDIA_DIR = "shared_media"
  private const val MAX_SHARE_FILES = 8

  /**
   * Calcula el porcentaje de espacio ahorrado (0..99) entre el peso original y el resultado comprimido.
   */
  fun calculateSavingsPercent(originalBytes: Long, compressedBytes: Long): Int {
    if (originalBytes <= 0L || compressedBytes >= originalBytes) return 0
    val saved = originalBytes - compressedBytes
    return ((saved.toDouble() / originalBytes.toDouble()) * 100.0).roundToInt().coerceIn(0, 99)
  }

  /**
   * Calcula dimensiones escaladas proporcionalmente respetando [maxSidePx] sin ampliar imágenes pequeñas.
   */
  fun computeScaledDimensions(width: Int, height: Int, maxSidePx: Int): Pair<Int, Int> {
    if (width <= 0 || height <= 0) return 1 to 1
    if (maxSidePx <= 0) return width to height
    val maxCurrent = maxOf(width, height)
    if (maxCurrent <= maxSidePx) return width to height
    val ratio = maxSidePx.toDouble() / maxCurrent.toDouble()
    val newW = (width * ratio).roundToInt().coerceAtLeast(1)
    val newH = (height * ratio).roundToInt().coerceAtLeast(1)
    return newW to newH
  }

  /**
   * Sugiere un nombre limpio para guardar la foto comprimida en SAF.
   */
  fun suggestCompressedFileName(
    format: PhotoExportFormat,
    preset: PhotoCompressionPreset,
    timestampMs: Long = System.currentTimeMillis(),
  ): String {
    val presetTag = preset.name.lowercase()
    return "foto_${presetTag}_$timestampMs.${format.fileExtension}"
  }

  /**
   * Comprime la foto seleccionada en memoria devolviendo los bytes limpios (sin EXIF/GPS)
   * junto con el resumen exacto de ahorro respecto al tamaño original.
   */
  fun compressPhotoToBytes(
    context: Context,
    sourceUri: Uri,
    report: PhotoExifAuditReport,
    format: PhotoExportFormat,
    preset: PhotoCompressionPreset,
    maxDimension: PhotoMaxDimensionOption,
  ): Pair<ByteArray, PhotoCompressionResult>? =
    runCatching {
      val decoded =
        QrImageDecodeSupport.decodeGalleryBitmapSafely(
          contentResolver = context.contentResolver,
          uri = sourceUri,
          maxSide = maxDimension.maxSidePx,
        ) ?: return@runCatching null

      var oriented: Bitmap = decoded
      try {
        // En API 28+ ImageDecoder suele aplicar orientación EXIF; solo aplicamos matriz si API < 28.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
          val matrix = buildOrientationMatrix(report.orientation)
          if (matrix != null) {
            oriented = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
          }
        }
        val (targetW, targetH) = computeScaledDimensions(oriented.width, oriented.height, maxDimension.maxSidePx)
        val finalBitmap =
          if (targetW < oriented.width || targetH < oriented.height) {
            QrImageDecodeSupport.scaleDownIfNeeded(oriented, maxDimension.maxSidePx)
          } else {
            oriented
          }
        try {
          val out = ByteArrayOutputStream()
          val compressFormat = resolveCompressFormat(format)
          val ok = finalBitmap.compress(compressFormat, preset.quality.coerceIn(40, 100), out)
          if (!ok) return@runCatching null
          val bytes = out.toByteArray()
          val compressedBytes = bytes.size.toLong()
          val originalBytes = if (report.fileSizeBytes > 0L) report.fileSizeBytes else compressedBytes
          val savedBytes = (originalBytes - compressedBytes).coerceAtLeast(0L)
          val result =
            PhotoCompressionResult(
              originalBytes = originalBytes,
              compressedBytes = compressedBytes,
              savedBytes = savedBytes,
              savedPercent = calculateSavingsPercent(originalBytes, compressedBytes),
              outputWidth = finalBitmap.width,
              outputHeight = finalBitmap.height,
              formatLabel = format.label,
              fileExtension = format.fileExtension,
              mimeType = format.mimeType,
            )
          bytes to result
        } finally {
          if (finalBitmap !== oriented && !finalBitmap.isRecycled) finalBitmap.recycle()
        }
      } finally {
        if (oriented !== decoded && !oriented.isRecycled) oriented.recycle()
        if (!decoded.isRecycled) decoded.recycle()
      }
    }.getOrNull()

  /**
   * Comprime y escribe la foto directamente a un flujo SAF de destino.
   */
  fun writeCompressedPhotoToStream(
    context: Context,
    sourceUri: Uri,
    report: PhotoExifAuditReport,
    format: PhotoExportFormat,
    preset: PhotoCompressionPreset,
    maxDimension: PhotoMaxDimensionOption,
    outputStream: OutputStream,
  ): PhotoCompressionResult? {
    val pair = compressPhotoToBytes(context, sourceUri, report, format, preset, maxDimension) ?: return null
    val (bytes, result) = pair
    val ok =
      runCatching {
        outputStream.write(bytes)
        outputStream.flush()
        true
      }.getOrDefault(false)
    return if (ok) result else null
  }

  /**
   * Guarda la foto comprimida en `cacheDir/shared_media` y devuelve su URI `FileProvider` para compartir.
   */
  fun writeShareableCompressedPhoto(
    context: Context,
    sourceUri: Uri,
    report: PhotoExifAuditReport,
    format: PhotoExportFormat,
    preset: PhotoCompressionPreset,
    maxDimension: PhotoMaxDimensionOption,
  ): Pair<Uri, PhotoCompressionResult>? =
    runCatching {
      val pair = compressPhotoToBytes(context, sourceUri, report, format, preset, maxDimension) ?: return@runCatching null
      val (bytes, result) = pair
      val dir = File(context.cacheDir, SHARED_MEDIA_DIR).apply { if (!exists()) mkdirs() }
      pruneOldFiles(dir)
      val outFile = File(dir, suggestCompressedFileName(format, preset))
      FileOutputStream(outFile).use { fos ->
        fos.write(bytes)
        fos.flush()
      }
      val authority = "${context.packageName}.fileprovider"
      val shareUri = FileProvider.getUriForFile(context, authority, outFile)
      shareUri to result
    }.getOrNull()

  private fun resolveCompressFormat(format: PhotoExportFormat): Bitmap.CompressFormat =
    when (format) {
      PhotoExportFormat.JPEG -> Bitmap.CompressFormat.JPEG
      PhotoExportFormat.WEBP ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
          Bitmap.CompressFormat.WEBP_LOSSY
        } else {
          @Suppress("DEPRECATION")
          Bitmap.CompressFormat.WEBP
        }
    }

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

  private fun pruneOldFiles(dir: File) {
    val files = dir.listFiles()?.filter { it.isFile } ?: return
    if (files.size < MAX_SHARE_FILES) return
    files.sortedBy { it.lastModified() }.take(files.size - MAX_SHARE_FILES + 1).forEach { runCatching { it.delete() } }
  }
}
