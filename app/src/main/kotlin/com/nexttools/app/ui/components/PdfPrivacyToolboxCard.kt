package com.nexttools.app.ui.components

import android.content.ClipData
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.rememberCoroutineScope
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
import com.nexttools.app.data.storage.PdfMetadataAuditReport
import com.nexttools.app.data.storage.PdfPageViewerSession
import com.nexttools.app.data.storage.PdfPrivacyToolboxEngine
import com.nexttools.app.ui.theme.NextToolsSpacing
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Caja de herramientas PDF 100 % local (sin librerías externas ni conexión a Internet):
 * - Visor nativo ligero con [android.graphics.pdf.PdfRenderer] sin publicidad.
 * - Auditor y limpiador seguro de metadatos ocultos (Autor, Programa, Fechas, XMP) con verificación local.
 */
@Composable
fun PdfPrivacyToolboxCard(
  onNotify: (String) -> Unit,
  modifier: Modifier = Modifier,
  initialExpanded: Boolean = false,
) {
  val context = LocalContext.current
  val coroutineScope = rememberCoroutineScope()
  val opLock = remember { AtomicBoolean(false) }
  var selectedUri by remember { mutableStateOf<Uri?>(null) }
  var report by remember { mutableStateOf<PdfMetadataAuditReport?>(null) }
  var isBusy by remember { mutableStateOf(false) }
  var lastVerification by remember { mutableStateOf<String?>(null) }
  var showViewerDialog by remember { mutableStateOf(false) }

  val pickPdfLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
      if (uri == null || !opLock.compareAndSet(false, true)) return@rememberLauncherForActivityResult
      selectedUri = uri
      report = null
      lastVerification = null
      isBusy = true
      coroutineScope.launch {
        try {
          val inspected = withContext(Dispatchers.IO) { PdfPrivacyToolboxEngine.inspectUri(context, uri) }
          if (selectedUri == uri) {
            report = inspected
            onNotify(inspected.summaryLabel)
          }
        } catch (ce: CancellationException) {
          throw ce
        } catch (_: Exception) {
          onNotify("No se pudo abrir ni analizar el PDF seleccionado.")
        } finally {
          opLock.set(false)
          isBusy = false
        }
      }
    }

  val saveCleanLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { destUri ->
      val safeDest = destUri ?: return@rememberLauncherForActivityResult
      val safeSrc = selectedUri ?: return@rememberLauncherForActivityResult
      val safeRep = report ?: return@rememberLauncherForActivityResult
      if (!opLock.compareAndSet(false, true)) return@rememberLauncherForActivityResult
      isBusy = true
      coroutineScope.launch {
        try {
          val verified =
            withContext(Dispatchers.IO) {
              runCatching {
                context.contentResolver.openOutputStream(safeDest)?.use { out ->
                  PdfPrivacyToolboxEngine.writeCleanPdfToStream(context, safeSrc, safeRep.fileName, out)
                }
              }.getOrNull()
            }
          if (verified != null) {
            lastVerification = verified.verificationSummary
            onNotify("PDF limpio guardado: ${verified.verificationSummary}")
          } else {
            onNotify("No se pudo guardar la copia limpia del PDF.")
          }
        } catch (ce: CancellationException) {
          throw ce
        } catch (_: Exception) {
          onNotify("Error al guardar el PDF sin metadatos.")
        } finally {
          opLock.set(false)
          isBusy = false
        }
      }
    }

  CollapsibleGlassCard(
    title = "Caja PDF local",
    subtitle = "Visor y limpieza sin anuncios",
    summaryBadge = report?.let { if (it.isValidPdf) "${it.pageCount} pág." else "PDF" } ?: "Visor",
    initialExpanded = initialExpanded,
    modifier = modifier,
  ) {
    TactileFilledTonalButton(
      onClick = { pickPdfLauncher.launch(arrayOf("application/pdf")) },
      enabled = !isBusy,
      modifier = Modifier.fillMaxWidth(),
      contentPadding = CompactButtonPadding,
      hapticType = TactileFeedbackType.CONFIRM,
    ) {
      Icon(imageVector = NextToolsIcons.PdfExport, contentDescription = null, modifier = Modifier.size(18.dp))
      Spacer(modifier = Modifier.width(6.dp))
      Text(
        text = if (isBusy) "Procesando PDF..." else if (report == null) "Elegir PDF" else "Elegir otro PDF",
        style = MaterialTheme.typography.labelLarge,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }

    val current = report
    val currentUri = selectedUri
    if (current != null && currentUri != null) {
      Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))
      PdfAuditStatusBanner(report = current)
      Spacer(modifier = Modifier.height(NextToolsSpacing.inlineGap))
      PdfAuditMetricsBlock(report = current)

      if (current.isValidPdf) {
        Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))
        if (!current.isPasswordProtected && current.pageCount > 0) {
          TactileOutlinedButton(
            onClick = { showViewerDialog = true },
            enabled = !isBusy,
            modifier = Modifier.fillMaxWidth(),
            contentPadding = CompactButtonPadding,
          ) {
            Text(
              text = "Ver documento (${current.pageCount} pág.)",
              style = MaterialTheme.typography.labelLarge,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          Spacer(modifier = Modifier.height(NextToolsSpacing.inlineGap))
        }

        AdaptiveActionRow(
          primary = { mod ->
            TactileButton(
              onClick = { saveCleanLauncher.launch(PdfPrivacyToolboxEngine.suggestCleanFileName(current.fileName)) },
              enabled = !isBusy,
              modifier = mod,
              contentPadding = CompactButtonPadding,
            ) {
              Text("Guardar limpio", style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            }
          },
          secondary = { mod ->
            TactileOutlinedButton(
              onClick = {
                if (!opLock.compareAndSet(false, true)) return@TactileOutlinedButton
                isBusy = true
                coroutineScope.launch {
                  try {
                    val result = withContext(Dispatchers.IO) { PdfPrivacyToolboxEngine.writeShareableCleanPdf(context, currentUri, current.fileName) }
                    if (result != null) {
                      val (shareUri, verified) = result
                      lastVerification = verified.verificationSummary
                      val shareIntent =
                        Intent(Intent.ACTION_SEND).apply {
                          type = "application/pdf"
                          putExtra(Intent.EXTRA_STREAM, shareUri)
                          clipData = ClipData.newRawUri("PDF sin metadatos", shareUri)
                          addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                      val chooser = Intent.createChooser(shareIntent, "Compartir PDF limpio").apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                      }
                      runCatching { context.startActivity(chooser) }
                        .onFailure { onNotify("No hay apps disponibles para compartir el PDF.") }
                    } else {
                      onNotify("No se pudo preparar el PDF limpio para compartir.")
                    }
                  } catch (ce: CancellationException) {
                    throw ce
                  } catch (_: Exception) {
                    onNotify("Error al compartir el PDF sin metadatos.")
                  } finally {
                    opLock.set(false)
                    isBusy = false
                  }
                }
              },
              enabled = !isBusy,
              modifier = mod,
              contentPadding = CompactButtonPadding,
            ) {
              Text("Compartir limpio", style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            }
          },
        )
      }

      lastVerification?.let { verifiedText ->
        Spacer(modifier = Modifier.height(NextToolsSpacing.inlineGap))
        Surface(
          shape = MaterialTheme.shapes.small,
          color = Color(0xFF10B981).copy(alpha = 0.14f),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(imageVector = NextToolsIcons.Verified, contentDescription = null, tint = Color(0xFF10B981), modifier = Modifier.size(18.dp))
            Text(text = verifiedText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
          }
        }
      }
    }
  }

  val activeUri = selectedUri
  val activeReport = report?.takeIf { it.pageCount > 0 }
  if (showViewerDialog && activeUri != null && activeReport != null) {
    NativePdfPageViewerDialog(activeUri, activeReport.fileName, activeReport.pageCount) { showViewerDialog = false }
  }
}

@Composable
private fun PdfAuditStatusBanner(report: PdfMetadataAuditReport) {
  val accent = when {
    !report.isValidPdf -> MaterialTheme.colorScheme.error
    report.hasAnyMetadata -> Color(0xFFF59E0B)
    else -> Color(0xFF10B981)
  }
  Surface(shape = MaterialTheme.shapes.small, color = accent.copy(alpha = 0.14f), modifier = Modifier.fillMaxWidth()) {
    Text(report.summaryLabel, style = MaterialTheme.typography.bodySmall, color = accent, modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp))
  }
}

@Composable
private fun PdfAuditMetricsBlock(report: PdfMetadataAuditReport) {
  MetricKeyValueRow("Archivo", report.fileName)
  if (report.fileSizeBytes > 0L) {
    val pagesLabel = when {
      report.isPasswordProtected -> "Protegido con contraseña"
      report.pageCount > 0 -> "${report.pageCount} pág."
      else -> "PDF"
    }
    MetricKeyValueRow("Tamaño y páginas", "${formatBytesReadable(report.fileSizeBytes)} • $pagesLabel")
  }
  report.pdfVersion?.let { MetricKeyValueRow("Versión", it) }
  report.author?.let { MetricKeyValueRow("Autor oculto", it) }
  report.title?.let { MetricKeyValueRow("Título interno", it) }
  report.creator?.let { MetricKeyValueRow("Creado con", it) }
  report.producer?.let { MetricKeyValueRow("Motor PDF", it) }
  report.creationDate?.let { MetricKeyValueRow("Fecha creación", it) }
  report.modDate?.let { MetricKeyValueRow("Última edición", it) }
  if (report.hasXmpMetadata) MetricKeyValueRow("Paquete XMP", "Presente (se borrará al limpiar)")
}

@Composable
private fun NativePdfPageViewerDialog(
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
                  Surface(color = Color.White, shape = MaterialTheme.shapes.small, shadowElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
                    Image(
                      bitmap = bmp.asImageBitmap(),
                      contentDescription = "Página ${currentPage + 1} de $fileName",
                      contentScale = ContentScale.FillWidth,
                      modifier = Modifier.fillMaxWidth(),
                    )
                  }
                }
              }
              renderFailed -> Column(modifier = Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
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
