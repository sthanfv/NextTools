package com.nexttools.app.data.storage

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.core.content.FileProvider
import androidx.core.graphics.createBitmap
import com.nexttools.app.data.scanner.QrImageDecodeSupport
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import kotlin.math.roundToInt

/**
 * Rectángulo de encaje proporcional en puntos PDF (testeable en JVM sin android.graphics.Rect).
 */
@Immutable
data class PageFitRect(
  val left: Int,
  val top: Int,
  val right: Int,
  val bottom: Int,
) {
  val width: Int get() = (right - left).coerceAtLeast(0)
  val height: Int get() = (bottom - top).coerceAtLeast(0)
}

/**
 * Resultado inmutable tras generar o unir un PDF limpio localmente.
 */
@Immutable
data class PdfComposeResult(
  val pageCount: Int,
  val outputBytes: Long,
  val skippedFilesCount: Int = 0,
  val summaryLabel: String,
)

/**
 * Motor 100 % nativo y offline para crear documentos PDF limpios a partir de fotos (usando Android Photo Picker)
 * y unir varios PDFs en un único documento mediante [PdfDocument] y [PdfRenderer], sin dependencias externas.
 *
 * Medidas anti-OOM:
 * - Decodificación submuestreada foto por foto con reciclaje inmediato de cada [Bitmap].
 * - Límites estrictos: hasta [MAX_IMAGES_TO_PDF] fotos por documento, [MAX_MERGE_FILES] PDFs y [MAX_MERGED_PAGES] páginas.
 */
object PdfComposerAndMergerEngine {

  const val MAX_IMAGES_TO_PDF = 12
  const val MAX_MERGE_FILES = 5
  const val MAX_MERGED_PAGES = 40
  const val A4_WIDTH_PT = 595
  const val A4_HEIGHT_PT = 842
  const val A4_MARGIN_PT = 24

  private const val PHOTO_PDF_DECODE_MAX_SIDE = 1600
  private const val MERGE_RENDER_MAX_DIM_PX = 1240
  private const val SHARED_MEDIA_DIR = "shared_media"
  private const val MAX_SHARE_FILES = 8

  /**
   * Calcula el rectángulo centrado dentro de una página A4 (595×842 pt) manteniendo la relación de aspecto.
   */
  fun computeFitRectInA4(
    imgWidth: Int,
    imgHeight: Int,
    pageWidth: Int = A4_WIDTH_PT,
    pageHeight: Int = A4_HEIGHT_PT,
    margin: Int = A4_MARGIN_PT,
  ): PageFitRect {
    val safePageW = pageWidth.coerceAtLeast(100)
    val safePageH = pageHeight.coerceAtLeast(100)
    val safeMargin = margin.coerceIn(0, minOf(safePageW, safePageH) / 4)
    val availW = (safePageW - safeMargin * 2).coerceAtLeast(1)
    val availH = (safePageH - safeMargin * 2).coerceAtLeast(1)
    if (imgWidth <= 0 || imgHeight <= 0) {
      return PageFitRect(safeMargin, safeMargin, safeMargin + availW, safeMargin + availH)
    }
    val scale = minOf(availW.toDouble() / imgWidth.toDouble(), availH.toDouble() / imgHeight.toDouble())
    val drawnW = (imgWidth * scale).roundToInt().coerceIn(1, availW)
    val drawnH = (imgHeight * scale).roundToInt().coerceIn(1, availH)
    val left = safeMargin + (availW - drawnW) / 2
    val top = safeMargin + (availH - drawnH) / 2
    return PageFitRect(left = left, top = top, right = left + drawnW, bottom = top + drawnH)
  }

  /** Limita la lista de fotos al tope seguro anti-OOM. */
  fun clampImageCount(requestedCount: Int): Int = requestedCount.coerceIn(0, MAX_IMAGES_TO_PDF)

  /** Limita la lista de PDFs a unir al tope seguro anti-OOM. */
  fun clampMergeFileCount(requestedCount: Int): Int = requestedCount.coerceIn(0, MAX_MERGE_FILES)

  /** Sugiere un nombre de archivo seguro para el PDF generado. */
  fun suggestOutputFileName(prefix: String, timestampMs: Long = System.currentTimeMillis()): String {
    val safePrefix = prefix.lowercase().replace(Regex("[^a-z0-9_-]"), "_").ifBlank { "documento" }
    return "nexttools_${safePrefix}_$timestampMs.pdf"
  }

  /**
   * Crea un PDF limpio (sin metadatos EXIF/GPS) a partir de las fotos seleccionadas y lo escribe en [outputStream].
   */
  fun createPdfFromImageUrisToStream(
    context: Context,
    imageUris: List<Uri>,
    outputStream: OutputStream,
    isCancelled: () -> Boolean = { Thread.currentThread().isInterrupted },
  ): PdfComposeResult? {
    val pair = createPdfBytesFromImageUris(context, imageUris, isCancelled) ?: return null
    if (isCancelled()) return null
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
   * Crea un PDF limpio a partir de fotos y lo almacena temporalmente en `cacheDir/shared_media` para compartir.
   */
  fun writeShareablePdfFromImages(
    context: Context,
    imageUris: List<Uri>,
    isCancelled: () -> Boolean = { Thread.currentThread().isInterrupted },
  ): Pair<Uri, PdfComposeResult>? {
    val pair = createPdfBytesFromImageUris(context, imageUris, isCancelled) ?: return null
    if (isCancelled()) return null
    return writeShareablePdfBytes(context, pair.first, pair.second, prefix = "fotos_a_pdf")
  }

  /**
   * Une hasta [MAX_MERGE_FILES] archivos PDF (máximo [MAX_MERGED_PAGES] páginas totales) en un único PDF limpio.
   */
  fun mergePdfUrisToStream(
    context: Context,
    pdfUris: List<Uri>,
    outputStream: OutputStream,
    isCancelled: () -> Boolean = { Thread.currentThread().isInterrupted },
  ): PdfComposeResult? {
    val pair = mergePdfUrisToBytes(context, pdfUris, isCancelled) ?: return null
    if (isCancelled()) return null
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
   * Une varios PDFs y guarda el resultado temporal en `cacheDir/shared_media` listo para compartir.
   */
  fun writeShareableMergedPdf(
    context: Context,
    pdfUris: List<Uri>,
    isCancelled: () -> Boolean = { Thread.currentThread().isInterrupted },
  ): Pair<Uri, PdfComposeResult>? {
    val pair = mergePdfUrisToBytes(context, pdfUris, isCancelled) ?: return null
    if (isCancelled()) return null
    return writeShareablePdfBytes(context, pair.first, pair.second, prefix = "pdf_unido")
  }

  private fun createPdfBytesFromImageUris(
    context: Context,
    imageUris: List<Uri>,
    isCancelled: () -> Boolean,
  ): Pair<ByteArray, PdfComposeResult>? =
    runCatching {
      val bounded = imageUris.take(MAX_IMAGES_TO_PDF)
      if (bounded.isEmpty()) return@runCatching null
      val doc = PdfDocument()
      var pageNumber = 0
      var skipped = 0
      try {
        for (uri in bounded) {
          if (isCancelled()) return@runCatching null
          val bitmap =
            QrImageDecodeSupport.decodeGalleryBitmapSafely(
              contentResolver = context.contentResolver,
              uri = uri,
              maxSide = PHOTO_PDF_DECODE_MAX_SIDE,
            )
          if (bitmap == null) {
            skipped++
            continue
          }
          try {
            pageNumber++
            val pageInfo = PdfDocument.PageInfo.Builder(A4_WIDTH_PT, A4_HEIGHT_PT, pageNumber).create()
            val page = doc.startPage(pageInfo)
            page.canvas.drawColor(Color.WHITE)
            val fit = computeFitRectInA4(bitmap.width, bitmap.height)
            page.canvas.drawBitmap(bitmap, null, Rect(fit.left, fit.top, fit.right, fit.bottom), null)
            doc.finishPage(page)
          } finally {
            if (!bitmap.isRecycled) bitmap.recycle()
          }
        }
        if (pageNumber == 0 || isCancelled()) return@runCatching null
        val memOut = ByteArrayOutputStream()
        doc.writeTo(memOut)
        val bytes = memOut.toByteArray()
        val skippedNote = if (skipped > 0) " ($skipped omitidas por formato/lectura)" else ""
        val summary = "PDF limpio creado con $pageNumber páginas sin EXIF ni GPS$skippedNote."
        bytes to PdfComposeResult(pageCount = pageNumber, outputBytes = bytes.size.toLong(), skippedFilesCount = skipped, summaryLabel = summary)
      } finally {
        doc.close()
      }
    }.getOrNull()

  private fun mergePdfUrisToBytes(
    context: Context,
    pdfUris: List<Uri>,
    isCancelled: () -> Boolean,
  ): Pair<ByteArray, PdfComposeResult>? =
    runCatching {
      val bounded = pdfUris.take(MAX_MERGE_FILES)
      if (bounded.size < 2) return@runCatching null
      val outDoc = PdfDocument()
      var totalPages = 0
      var skippedFiles = 0
      try {
        for (uri in bounded) {
          if (isCancelled()) return@runCatching null
          if (totalPages >= MAX_MERGED_PAGES) break
          val added = appendPdfPagesFromUri(context, uri, outDoc, totalPages, isCancelled)
          if (isCancelled()) return@runCatching null
          if (added <= 0) {
            skippedFiles++
          } else {
            totalPages += added
          }
        }
        if (totalPages == 0 || isCancelled()) return@runCatching null
        val memOut = ByteArrayOutputStream()
        outDoc.writeTo(memOut)
        val bytes = memOut.toByteArray()
        val skippedNote = if (skippedFiles > 0) " ($skippedFiles protegidos o no legibles omitidos)" else ""
        val capNote = if (totalPages >= MAX_MERGED_PAGES) " (límite de $MAX_MERGED_PAGES pág.)" else ""
        val summary = "PDF unido con $totalPages páginas limpias$capNote$skippedNote."
        bytes to PdfComposeResult(pageCount = totalPages, outputBytes = bytes.size.toLong(), skippedFilesCount = skippedFiles, summaryLabel = summary)
      } finally {
        outDoc.close()
      }
    }.getOrNull()

  private fun appendPdfPagesFromUri(
    context: Context,
    uri: Uri,
    outDoc: PdfDocument,
    currentPageCount: Int,
    isCancelled: () -> Boolean,
  ): Int =
    runCatching {
      var added = 0
      context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
        PdfRenderer(pfd).use { renderer ->
          val remaining = (MAX_MERGED_PAGES - currentPageCount).coerceAtLeast(0)
          val countToRender = minOf(renderer.pageCount, remaining)
          for (idx in 0 until countToRender) {
            if (isCancelled()) return@runCatching 0
            renderer.openPage(idx).use { srcPage ->
              val srcW = srcPage.width.coerceAtLeast(1)
              val srcH = srcPage.height.coerceAtLeast(1)
              val scale = minOf(1.5f, MERGE_RENDER_MAX_DIM_PX.toFloat() / maxOf(srcW, srcH).toFloat()).coerceAtLeast(0.5f)
              val bmpW = (srcW * scale).roundToInt().coerceIn(64, MERGE_RENDER_MAX_DIM_PX)
              val bmpH = (srcH * scale).roundToInt().coerceIn(64, MERGE_RENDER_MAX_DIM_PX)
              val bitmap = createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
              try {
                bitmap.eraseColor(Color.WHITE)
                srcPage.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                val outPageNum = currentPageCount + added + 1
                val pageInfo = PdfDocument.PageInfo.Builder(srcW, srcH, outPageNum).create()
                val dstPage = outDoc.startPage(pageInfo)
                dstPage.canvas.drawColor(Color.WHITE)
                dstPage.canvas.drawBitmap(bitmap, null, Rect(0, 0, srcW, srcH), null)
                outDoc.finishPage(dstPage)
                added++
              } finally {
                if (!bitmap.isRecycled) bitmap.recycle()
              }
            }
          }
        }
      }
      added
    }.getOrDefault(0)

  private fun writeShareablePdfBytes(
    context: Context,
    bytes: ByteArray,
    result: PdfComposeResult,
    prefix: String,
  ): Pair<Uri, PdfComposeResult>? =
    runCatching {
      val dir = File(context.cacheDir, SHARED_MEDIA_DIR).apply { if (!exists()) mkdirs() }
      pruneOldFiles(dir)
      val outFile = File(dir, suggestOutputFileName(prefix))
      FileOutputStream(outFile).use { fos ->
        fos.write(bytes)
        fos.flush()
      }
      val authority = "${context.packageName}.fileprovider"
      val uri = FileProvider.getUriForFile(context, authority, outFile)
      uri to result
    }.getOrNull()

  private fun pruneOldFiles(dir: File) {
    val files = dir.listFiles()?.filter { it.isFile } ?: return
    if (files.size < MAX_SHARE_FILES) return
    files.sortedBy { it.lastModified() }.take(files.size - MAX_SHARE_FILES + 1).forEach { runCatching { it.delete() } }
  }
}
