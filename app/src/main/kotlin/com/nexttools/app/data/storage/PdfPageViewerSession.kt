package com.nexttools.app.data.storage

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor

/**
 * Políticas puras (testeables en JVM) para precarga adyacente y escalado liviano de páginas PDF
 * orientado a 60 FPS fluidos con bajo consumo de RAM y ancho de banda gráfico.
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
}

/**
 * Sesión persistente y sincronizada sobre [PdfRenderer] con caché LRU de hasta 3 páginas
 * (`RGB_565` opaco, mitad de RAM y carga GPU que `ARGB_8888`) y precarga de páginas adyacentes
 * para pasar de página al instante sin reabrir el documento ni provocar parpadeos visuales.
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

  /**
   * Renderiza (o devuelve desde caché) la página [pageIndex] reutilizando el [PdfRenderer] abierto.
   * Debe invocarse desde un hilo de E/S (`Dispatchers.IO`).
   */
  fun renderPage(
    pageIndex: Int,
    targetWidthPx: Int = PdfPageCachePolicy.DEFAULT_VIEWER_WIDTH_PX,
  ): Bitmap? =
    synchronized(renderLock) {
      if (isClosed) return null
      pageCache[pageIndex]?.takeUnless { it.isRecycled }?.let { return it }

      val activeRenderer = ensureRendererLocked() ?: return null
      if (activeRenderer.pageCount <= 0) return null
      val safeIndex = pageIndex.coerceIn(0, activeRenderer.pageCount - 1)
      pageCache[safeIndex]?.takeUnless { it.isRecycled }?.let { return it }

      runCatching {
        activeRenderer.openPage(safeIndex).use { page ->
          val (outW, outH) = PdfPageCachePolicy.computeScaledDimensions(page.width, page.height, targetWidthPx)
          val bitmap = Bitmap.createBitmap(outW, outH, Bitmap.Config.RGB_565)
          val canvas = Canvas(bitmap)
          canvas.drawColor(Color.WHITE)
          page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
          pageCache[safeIndex] = bitmap
          bitmap
        }
      }.getOrNull()
    }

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

  private fun ensureRendererLocked(): PdfRenderer? {
    renderer?.let { return it }
    val pfd = runCatching { context.contentResolver.openFileDescriptor(uri, "r") }.getOrNull() ?: return null
    val created = runCatching { PdfRenderer(pfd) }.getOrNull()
    if (created == null) {
      runCatching { pfd.close() }
      return null
    }
    fileDescriptor = pfd
    renderer = created
    return created
  }
}
