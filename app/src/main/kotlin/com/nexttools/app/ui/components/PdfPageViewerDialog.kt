package com.nexttools.app.ui.components

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nexttools.app.data.storage.PdfPageCachePolicy
import com.nexttools.app.data.storage.PdfPageViewerSession
import com.nexttools.app.data.storage.PdfReadingMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Visor PDF nativo ligero y sin anuncios basado en [android.graphics.pdf.PdfRenderer],
 * con zoom interactivo (pellizco, doble toque y botones − / +), re-renderizado HD nítido,
 * modos de lectura por GPU (Normal / Nocturno / Sepia) y salto rápido de página.
 */
@Composable
internal fun NativePdfPageViewerDialog(
  uri: Uri,
  fileName: String,
  pageCount: Int,
  onDismiss: () -> Unit,
) {
  val context = LocalContext.current
  val safePageCount = pageCount.coerceAtLeast(1)
  val scrollState = rememberScrollState()
  val session = remember(uri) { PdfPageViewerSession(context, uri) }
  var currentPage by remember(uri) { mutableIntStateOf(0) }
  var pageBitmap by remember(uri) { mutableStateOf<Bitmap?>(null) }
  var isLoadingPage by remember(uri) { mutableStateOf(true) }
  var renderFailed by remember(uri) { mutableStateOf(false) }
  var renderErrorDetail by remember(uri) { mutableStateOf<String?>(null) }

  var zoomScale by remember(uri) { mutableFloatStateOf(PdfPageCachePolicy.MIN_ZOOM_SCALE) }
  var panOffset by remember(uri) { mutableStateOf(Offset.Zero) }
  var viewportSize by remember { mutableStateOf(IntSize.Zero) }
  var hdRenderedForPage by remember(uri) { mutableIntStateOf(-1) }
  var readingMode by remember(uri) { mutableStateOf(PdfReadingMode.NORMAL) }
  var showJumpDialog by remember(uri) { mutableStateOf(false) }

  val pageColorFilter =
    remember(readingMode) {
      PdfPageCachePolicy.colorMatrixForReadingMode(readingMode)?.let { matrix ->
        ColorFilter.colorMatrix(ColorMatrix(matrix))
      }
    }

  fun applyZoom(nextRaw: Float) {
    val clamped = PdfPageCachePolicy.clampZoomScale(nextRaw)
    zoomScale = clamped
    panOffset = clampPanOffset(panOffset, clamped, viewportSize)
  }

  DisposableEffect(session) { onDispose { session.close() } }

  LaunchedEffect(session, currentPage) {
    zoomScale = PdfPageCachePolicy.MIN_ZOOM_SCALE
    panOffset = Offset.Zero
    hdRenderedForPage = -1

    val cached = session.getCachedPage(currentPage)
    if (cached != null) {
      pageBitmap = cached
      renderFailed = false
      renderErrorDetail = null
      isLoadingPage = false
      scrollState.scrollTo(0)
      withContext(Dispatchers.IO) { session.prefetchAdjacent(currentPage, safePageCount, targetWidthPx = 1280) }
      return@LaunchedEffect
    }
    // Mantiene visible la página previa mientras se renderiza la nueva para evitar parpadeos
    isLoadingPage = true
    val result = withContext(Dispatchers.IO) { session.renderPageWithDiagnostics(currentPage, targetWidthPx = 1280) }
    val rendered = result.bitmap
    if (rendered != null) {
      pageBitmap = rendered
      renderFailed = false
      renderErrorDetail = null
      scrollState.scrollTo(0)
    } else {
      // Limpia el bitmap previo si la página solicitada falla para no mostrar contenido desfasado
      pageBitmap = null
      renderFailed = true
      renderErrorDetail = result.errorDetail ?: "No se pudo mostrar la página ${currentPage + 1}."
    }
    isLoadingPage = false
    withContext(Dispatchers.IO) { session.prefetchAdjacent(currentPage, safePageCount, targetWidthPx = 1280) }
  }

  // Re-renderizado nítido HD puntual cuando el usuario acerca la letra para leer sin pixelado
  LaunchedEffect(session, currentPage, zoomScale) {
    if (zoomScale < PdfPageCachePolicy.HD_ZOOM_TRIGGER_SCALE || hdRenderedForPage == currentPage) return@LaunchedEffect
    val targetPage = currentPage
    delay(180L)
    val hdResult = withContext(Dispatchers.IO) { session.renderHighDetailPage(targetPage, zoomScale) }
    ensureActive()
    if (targetPage != currentPage) return@LaunchedEffect
    hdResult.bitmap?.let { crisp ->
      pageBitmap = crisp
      hdRenderedForPage = targetPage
    }
  }

  if (showJumpDialog && safePageCount > 1) {
    PdfJumpToPageDialog(
      currentPage = currentPage,
      pageCount = safePageCount,
      onJumpToZeroBasedPage = { target -> currentPage = PdfPageCachePolicy.clampPageIndex(target, safePageCount) },
      onDismiss = { showJumpDialog = false },
    )
  }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(
      shape = MaterialTheme.shapes.large,
      color = MaterialTheme.colorScheme.surface,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
      modifier = Modifier.fillMaxWidth(0.97f).fillMaxHeight(0.91f),
    ) {
      Column(modifier = Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(
              text = fileName,
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.SemiBold,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = "Página ${currentPage + 1} de $safePageCount • Pellizca o doble toque para zoom",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          TactileTextButton(onClick = onDismiss) { Text("Cerrar") }
        }

        PdfZoomControlsBar(
          zoomScale = zoomScale,
          onZoomOut = { applyZoom(zoomScale - PdfPageCachePolicy.ZOOM_STEP) },
          onResetZoom = { applyZoom(PdfPageCachePolicy.MIN_ZOOM_SCALE) },
          onZoomIn = { applyZoom(zoomScale + PdfPageCachePolicy.ZOOM_STEP) },
        )

        PdfReadingModeBar(selectedMode = readingMode, onSelectMode = { readingMode = it })

        Surface(
          shape = MaterialTheme.shapes.medium,
          color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
          modifier = Modifier.fillMaxWidth().weight(1f),
        ) {
          Box(
            modifier =
              Modifier
                .fillMaxSize()
                .clipToBounds()
                .onSizeChanged { viewportSize = it }
                .pointerInput(currentPage) {
                  detectTapGestures(
                    onDoubleTap = {
                      val target =
                        if (zoomScale > 1.15f) PdfPageCachePolicy.MIN_ZOOM_SCALE
                        else PdfPageCachePolicy.DOUBLE_TAP_ZOOM_SCALE
                      applyZoom(target)
                    },
                  )
                }
                .pointerInput(currentPage, viewportSize) {
                  detectTransformGestures { _, pan, zoom, _ ->
                    val nextScale = PdfPageCachePolicy.clampZoomScale(zoomScale * zoom)
                    zoomScale = nextScale
                    panOffset =
                      if (nextScale <= 1.01f) {
                        Offset.Zero
                      } else {
                        clampPanOffset(panOffset + pan, nextScale, viewportSize)
                      }
                  }
                },
            contentAlignment = Alignment.Center,
          ) {
            val bmp = pageBitmap
            when {
              bmp != null -> {
                val contentModifier =
                  if (zoomScale <= 1.01f) {
                    Modifier.fillMaxSize().verticalScroll(scrollState).padding(6.dp)
                  } else {
                    Modifier.fillMaxSize().padding(6.dp)
                  }
                val sheetColor =
                  if (readingMode == PdfReadingMode.NOCTURNO) MaterialTheme.colorScheme.surfaceContainerLowest
                  else Color.White
                Box(modifier = contentModifier, contentAlignment = Alignment.TopCenter) {
                  Surface(
                    color = sheetColor,
                    shape = MaterialTheme.shapes.small,
                    shadowElevation = 2.dp,
                    modifier =
                      Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                          scaleX = zoomScale
                          scaleY = zoomScale
                          translationX = panOffset.x
                          translationY = panOffset.y
                        },
                  ) {
                    Image(
                      bitmap = bmp.asImageBitmap(),
                      contentDescription = "Página ${currentPage + 1} de $fileName",
                      contentScale = ContentScale.FillWidth,
                      colorFilter = pageColorFilter,
                      modifier = Modifier.fillMaxWidth(),
                    )
                  }
                }
              }
              renderFailed -> Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
              ) {
                Text("No se pudo renderizar esta página.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                renderErrorDetail?.let { detail ->
                  Spacer(modifier = Modifier.height(6.dp))
                  Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
              }
              else -> CircularProgressIndicator(modifier = Modifier.padding(32.dp))
            }
            if (isLoadingPage && bmp != null) {
              LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(2.dp).align(Alignment.TopCenter))
            }
          }
        }

        if (safePageCount > 1) {
          PdfPageNavigationBar(
            currentPage = currentPage,
            pageCount = safePageCount,
            onPrevious = { if (currentPage > 0) currentPage -= 1 },
            onOpenJumpDialog = { showJumpDialog = true },
            onNext = { if (currentPage < safePageCount - 1) currentPage += 1 },
          )
        }
      }
    }
  }
}

private fun clampPanOffset(
  candidate: Offset,
  scale: Float,
  viewport: IntSize,
): Offset {
  if (scale <= 1.01f || viewport.width <= 0 || viewport.height <= 0) return Offset.Zero
  val maxX = ((viewport.width * (scale - 1f)) / 2f).coerceAtLeast(0f)
  val maxY = ((viewport.height * (scale - 0.65f))).coerceAtLeast(0f)
  return Offset(
    x = candidate.x.coerceIn(-maxX, maxX),
    y = candidate.y.coerceIn(-maxY, maxY),
  )
}
