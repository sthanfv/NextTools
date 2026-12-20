package com.nexttools.app.ui.components

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nexttools.app.data.storage.PdfPageViewerSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Visor PDF nativo ligero y sin anuncios basado en [android.graphics.pdf.PdfRenderer],
 * con caché LRU de páginas adyacentes y manejo limpio de errores de renderizado o contraseña.
 */
@Composable
internal fun NativePdfPageViewerDialog(
  uri: Uri,
  fileName: String,
  pageCount: Int,
  onDismiss: () -> Unit,
) {
  val context = LocalContext.current
  val scrollState = rememberScrollState()
  val session = remember(uri) { PdfPageViewerSession(context, uri) }
  var currentPage by remember(uri) { mutableIntStateOf(0) }
  var pageBitmap by remember(uri) { mutableStateOf<Bitmap?>(null) }
  var isLoadingPage by remember(uri) { mutableStateOf(true) }
  var renderFailed by remember(uri) { mutableStateOf(false) }
  var renderErrorDetail by remember(uri) { mutableStateOf<String?>(null) }

  DisposableEffect(session) { onDispose { session.close() } }

  LaunchedEffect(session, currentPage) {
    val cached = session.getCachedPage(currentPage)
    if (cached != null) {
      pageBitmap = cached; renderFailed = false; renderErrorDetail = null; isLoadingPage = false
      scrollState.scrollTo(0)
      withContext(Dispatchers.IO) { session.prefetchAdjacent(currentPage, pageCount) }
      return@LaunchedEffect
    }
    // Mantiene visible la página previa mientras se renderiza la nueva para evitar parpadeos
    isLoadingPage = true
    val result = withContext(Dispatchers.IO) { session.renderPageWithDiagnostics(currentPage) }
    val rendered = result.bitmap
    if (rendered != null) {
      pageBitmap = rendered; renderFailed = false; renderErrorDetail = null
      scrollState.scrollTo(0)
    } else if (pageBitmap == null) {
      renderFailed = true; renderErrorDetail = result.errorDetail
    }
    isLoadingPage = false
    withContext(Dispatchers.IO) { session.prefetchAdjacent(currentPage, pageCount) }
  }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(
      shape = MaterialTheme.shapes.large,
      color = MaterialTheme.colorScheme.surface,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
      modifier = Modifier.fillMaxWidth(0.95f).padding(vertical = 16.dp),
    ) {
      Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = fileName,
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.SemiBold,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = "Página ${currentPage + 1} de $pageCount • Visor local",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          TactileTextButton(onClick = onDismiss) { Text("Cerrar") }
        }

        Surface(
          shape = MaterialTheme.shapes.medium,
          color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
          modifier = Modifier.fillMaxWidth().height(430.dp),
        ) {
          Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val bmp = pageBitmap
            when {
              bmp != null -> {
                Box(modifier = Modifier.fillMaxSize().verticalScroll(scrollState).padding(8.dp)) {
                  Surface(
                    color = Color.White,
                    shape = MaterialTheme.shapes.small,
                    shadowElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth(),
                  ) {
                    Image(
                      bitmap = bmp.asImageBitmap(),
                      contentDescription = "Página ${currentPage + 1} de $fileName",
                      contentScale = ContentScale.FillWidth,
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

        if (pageCount > 1) {
          AdaptiveActionRow(
            primary = { mod ->
              TactileOutlinedButton(
                onClick = { if (currentPage > 0) currentPage -= 1 },
                enabled = currentPage > 0,
                modifier = mod,
                contentPadding = CompactButtonPadding,
              ) { Text("Anterior", maxLines = 1) }
            },
            secondary = { mod ->
              TactileFilledTonalButton(
                onClick = { if (currentPage < pageCount - 1) currentPage += 1 },
                enabled = currentPage < pageCount - 1,
                modifier = mod,
                contentPadding = CompactButtonPadding,
              ) { Text("Siguiente", maxLines = 1) }
            },
          )
        }
      }
    }
  }
}
