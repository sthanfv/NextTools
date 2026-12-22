package com.nexttools.app.data.storage

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.core.graphics.createBitmap

/**
 * Resultado del renderizado local de una página PDF con detalle diagnóstico opcional
 * para informar al usuario directamente en pantalla si un archivo falla.
 */
data class PdfRenderResult(
  val bitmap: Bitmap?,
  val errorDetail: String? = null,
)

/**
 * Políticas puras (testeables en JVM) para precarga adyacente, escalado liviano y diagnóstico
 * de páginas PDF orientado a 60 FPS fluidos con bajo consumo de RAM y ancho de banda gráfico.
 */
object PdfPageCachePolicy {

  const val MAX_CACHED_PAGES = 3
  const val DEFAULT_VIEWER_WIDTH_PX = 1080
  private const val MIN_WIDTH_PX = 320
  private const val MAX_WIDTH_PX = 1280
  private const val MAX_HEIGHT_PX = 2400

  /**
   * Devuelve el orden prioritario de páginas vecinas a precargar en caché (siguiente primero, luego anterior).
   */
  fun computePrefetchOrder(currentPage: Int, pageCount: Int): List<Int> {
    if (pageCount <= 1) return emptyList()
    val targets = ArrayList<Int>(2)
    if (currentPage + 1 in 0 until pageCount) targets.add(currentPage + 1)
    if (currentPage - 1 in 0 until pageCount) targets.add(currentPage - 1)
    return targets
  }

  /**
   * Calcula las dimensiones de salida preservando la relación de aspecto dentro de un presupuesto seguro de GPU/RAM.
   */
  fun computeScaledDimensions(
    srcWidth: Int,
    srcHeight: Int,
    targetWidthPx: Int = DEFAULT_VIEWER_WIDTH_PX,
  ): Pair<Int, Int> {
    val safeSrcW = srcWidth.coerceAtLeast(1)
    val safeSrcH = srcHeight.coerceAtLeast(1)
    val outW = targetWidthPx.coerceIn(MIN_WIDTH_PX, MAX_WIDTH_PX)
    val scale = outW.toFloat() / safeSrcW.toFloat()
    val outH = (safeSrcH * scale).toInt().coerceIn(MIN_WIDTH_PX, MAX_HEIGHT_PX)
    return outW to outH
  }

  /** Convierte excepciones nativas de [PdfRenderer] en un diagnóstico breve legible en el teléfono. */
  fun formatRenderError(error: Throwable): String {
    val kind = error::class.java.simpleName.ifBlank { "Error" }
    val rawMsg = error.message?.replace('\n', ' ')?.trim().orEmpty().take(90)
    return if (rawMsg.isNotEmpty()) "$kind: $rawMsg" else kind
  }
}

/**
 * Sesión persistente y sincronizada sobre [PdfRenderer] con caché LRU de hasta 3 páginas
 * (`ARGB_8888`, único formato admitido oficialmente por [PdfRenderer.Page.render]) y precarga
 * de páginas adyacentes para pasar de página al instante sin reabrir el documento ni parpadear.
 */
class PdfPageViewerSession(
  private val context: Context,
  private val uri: Uri,
) {

  private val renderLock = Any()
  private var fileDescriptor: ParcelFileDescriptor? = null
  private var renderer: PdfRenderer? = null
  private var isClosed = false

  private val pageCache =
    object : LinkedHashMap<Int, Bitmap>(PdfPageCachePolicy.MAX_CACHED_PAGES + 1, 0.75f, true) {
      override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, Bitmap>?): Boolean =
        size > PdfPageCachePolicy.MAX_CACHED_PAGES
    }

  /** Consulta instantánea O(1) en memoria para cambiar de página en el mismo fotograma sin parpadeo. */
  fun getCachedPage(pageIndex: Int): Bitmap? =
    synchronized(renderLock) {
      if (isClosed) return null
      pageCache[pageIndex]?.takeUnless { it.isRecycled }
    }

  /** Renderiza la página [pageIndex] devolviendo tanto el bitmap como el motivo técnico si falla. */
  fun renderPageWithDiagnostics(
    pageIndex: Int,
    targetWidthPx: Int = PdfPageCachePolicy.DEFAULT_VIEWER_WIDTH_PX,
  ): PdfRenderResult =
    synchronized(renderLock) {
      if (isClosed) return PdfRenderResult(null, "Visor cerrado.")
      pageCache[pageIndex]?.takeUnless { it.isRecycled }?.let { return PdfRenderResult(it) }

      val (activeRenderer, openError) = ensureRendererLocked()
      if (activeRenderer == null) return PdfRenderResult(null, openError ?: "No se pudo abrir el PDF.")
      if (activeRenderer.pageCount <= 0) return PdfRenderResult(null, "El documento no contiene páginas.")
      val safeIndex = pageIndex.coerceIn(0, activeRenderer.pageCount - 1)
      pageCache[safeIndex]?.takeUnless { it.isRecycled }?.let { return PdfRenderResult(it) }

      return try {
        val rendered =
          activeRenderer.openPage(safeIndex).use { page ->
            val (outW, outH) = PdfPageCachePolicy.computeScaledDimensions(page.width, page.height, targetWidthPx)
            // Android exige ARGB_8888 en PdfRenderer.Page.render(); RGB_565 lanza IllegalArgumentException
            val bitmap = createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.WHITE)
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            pageCache[safeIndex] = bitmap
            bitmap
          }
        PdfRenderResult(rendered)
      } catch (oom: OutOfMemoryError) {
        val detail = PdfPageCachePolicy.formatRenderError(oom)
        Log.w(TAG, "Memoria insuficiente al renderizar página $safeIndex: $detail")
        PdfRenderResult(null, "Memoria insuficiente ($detail)")
      } catch (err: Exception) {
        val detail = PdfPageCachePolicy.formatRenderError(err)
        Log.w(TAG, "Error al renderizar página $safeIndex: $detail", err)
        PdfRenderResult(null, detail)
      }
    }

  /** Atajo compatible que devuelve solo el [Bitmap] renderizado (o `null` ante fallo). */
  fun renderPage(
    pageIndex: Int,
    targetWidthPx: Int = PdfPageCachePolicy.DEFAULT_VIEWER_WIDTH_PX,
  ): Bitmap? = renderPageWithDiagnostics(pageIndex, targetWidthPx).bitmap

  /** Precarga silenciosamente las páginas vecinas para que pulsar Siguiente/Anterior sea instantáneo. */
  fun prefetchAdjacent(
    currentPage: Int,
    pageCount: Int,
    targetWidthPx: Int = PdfPageCachePolicy.DEFAULT_VIEWER_WIDTH_PX,
  ) {
    PdfPageCachePolicy.computePrefetchOrder(currentPage, pageCount).forEach { neighbor ->
      if (isClosed) return
      if (getCachedPage(neighbor) == null) {
        renderPage(neighbor, targetWidthPx)
      }
    }
  }

  /** Cierra el descriptor y el renderizador nativo al cerrar la ventana del visor. */
  fun close() {
    synchronized(renderLock) {
      if (isClosed) return
      isClosed = true
      pageCache.clear()
      runCatching { renderer?.close() }
      runCatching { fileDescriptor?.close() }
      renderer = null
      fileDescriptor = null
    }
  }

  private fun ensureRendererLocked(): Pair<PdfRenderer?, String?> {
    renderer?.let { return it to null }
    val pfd =
      try {
        context.contentResolver.openFileDescriptor(uri, "r")
          ?: return null to "No se obtuvo acceso al archivo."
      } catch (err: Exception) {
        val detail = PdfPageCachePolicy.formatRenderError(err)
        Log.w(TAG, "No se pudo abrir FileDescriptor PDF: $detail", err)
        return null to detail
      }
    return try {
      val created = PdfRenderer(pfd)
      fileDescriptor = pfd
      renderer = created
      created to null
    } catch (err: Exception) {
      runCatching { pfd.close() }
      val detail = PdfPageCachePolicy.formatRenderError(err)
      Log.w(TAG, "PdfRenderer rechazó el archivo: $detail", err)
      null to detail
    }
  }

  private companion object {
    const val TAG = "NextToolsPdfViewer"
  }
}
