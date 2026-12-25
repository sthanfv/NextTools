package com.nexttools.app.ui.components

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.net.toUri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexttools.app.core.share.IncomingShareTarget
import com.nexttools.app.core.share.PendingSharePayload
import com.nexttools.app.data.storage.PdfMetadataAuditReport
import com.nexttools.app.data.storage.PdfPrivacyToolboxEngine
import com.nexttools.app.data.storage.SafVerifiedDocumentWriter
import com.nexttools.app.data.storage.SafWriteResult
import com.nexttools.app.ui.theme.NextToolsSpacing
import com.nexttools.app.ui.theme.nextToolsSemanticColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Caja de herramientas PDF 100 % local (sin librerías externas ni conexión a Internet):
 * - Visor nativo ligero con [android.graphics.pdf.PdfRenderer] sin publicidad.
 * - Auditor y limpiador seguro de metadatos ocultos (Autor, Programa, Fechas, XMP) con verificación local.
 * - Soporta precarga automática desde la hoja de compartir nativa (`PendingSharePayload`).
 */
@Composable
fun PdfPrivacyToolboxCard(
  onNotify: (String) -> Unit,
  modifier: Modifier = Modifier,
  initialExpanded: Boolean = false,
  pendingSharePayload: PendingSharePayload? = null,
  onConsumeSharePayload: (Long) -> Unit = {},
) {
  val context = LocalContext.current
  val coroutineScope = rememberCoroutineScope()
  val opLock = remember { AtomicBoolean(false) }
  var selectedUri by remember { mutableStateOf<Uri?>(null) }
  var report by remember { mutableStateOf<PdfMetadataAuditReport?>(null) }
  var isBusy by remember { mutableStateOf(false) }
  var isPickerOpen by remember { mutableStateOf(false) }
  var pendingSaveSnapshot by remember { mutableStateOf<Pair<Uri, PdfMetadataAuditReport>?>(null) }
  var lastVerification by remember { mutableStateOf<String?>(null) }
  var showViewerDialog by remember { mutableStateOf(false) }
  var externalExpandNonce by remember { mutableLongStateOf(0L) }

  fun inspectSelectedPdf(uri: Uri, autoOpenViewer: Boolean) {
    if (!opLock.compareAndSet(false, true)) return
    selectedUri = uri
    report = null
    lastVerification = null
    showViewerDialog = false
    isBusy = true
    coroutineScope.launch {
      try {
        val inspected =
          withTimeoutOrNull(SafVerifiedDocumentWriter.INSPECT_TIMEOUT_MS) {
            withContext(Dispatchers.IO) { PdfPrivacyToolboxEngine.inspectUri(context, uri) }
          }
        if (inspected == null) {
          onNotify("Tiempo de espera agotado al leer el PDF seleccionado.")
        } else if (selectedUri == uri) {
          report = inspected
          when {
            inspected.isPasswordProtected ->
              onNotify("Este PDF está protegido con contraseña. NextTools no almacena ni prueba claves.")
            autoOpenViewer && inspected.isValidPdf && inspected.pageCount > 0 -> {
              showViewerDialog = true
              onNotify(inspected.summaryLabel)
            }
            else -> onNotify(inspected.summaryLabel)
          }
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

  LaunchedEffect(pendingSharePayload?.nonce) {
    val payload = pendingSharePayload ?: return@LaunchedEffect
    if (payload.target != IncomingShareTarget.PDF_TOOLBOX) return@LaunchedEffect
    val uriStr = payload.uriString
    onConsumeSharePayload(payload.nonce)
    externalExpandNonce = payload.nonce
    if (!uriStr.isNullOrBlank()) {
      runCatching { uriStr.toUri() }.getOrNull()?.let { inspectSelectedPdf(it, autoOpenViewer = true) }
    }
  }

  val pickPdfLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
      isPickerOpen = false
      if (uri != null) inspectSelectedPdf(uri, autoOpenViewer = false)
    }

  val saveCleanLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { destUri ->
      isPickerOpen = false
      val snap = pendingSaveSnapshot
      pendingSaveSnapshot = null
      val safeDest = destUri ?: return@rememberLauncherForActivityResult
      val safeSrc = snap?.first ?: selectedUri ?: return@rememberLauncherForActivityResult
      val safeRep = snap?.second ?: report ?: return@rememberLauncherForActivityResult
      if (!opLock.compareAndSet(false, true)) return@rememberLauncherForActivityResult
      isBusy = true
      coroutineScope.launch {
        try {
          val outcome =
            SafVerifiedDocumentWriter.writeAndVerifyWithTimeoutFlag(
              context = context,
              destUri = safeDest,
              operationName = "guardar el PDF limpio",
              timeoutMs = SafVerifiedDocumentWriter.DEFAULT_WRITE_TIMEOUT_MS,
            ) { out ->
              PdfPrivacyToolboxEngine.writeCleanPdfToStream(context, safeSrc, safeRep.fileName, out)
            }
          when (outcome) {
            is SafWriteResult.Verified -> {
              lastVerification = outcome.payload.verificationSummary
              onNotify("PDF limpio guardado y verificado: ${outcome.payload.verificationSummary}")
            }
            is SafWriteResult.TimedOut -> onNotify(outcome.userMessage)
            is SafWriteResult.Failed -> onNotify(outcome.userMessage)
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
    subtitle = "Visor, limpieza, fotos a PDF y unir",
    summaryBadge = report?.let { if (it.isValidPdf) "${it.pageCount} pág." else "PDF" } ?: "PDF",
    initialExpanded = initialExpanded,
    externalExpandNonce = externalExpandNonce,
    modifier = modifier,
  ) {
    TactileFilledTonalButton(
      onClick = {
        if (isBusy || isPickerOpen) return@TactileFilledTonalButton
        isPickerOpen = true
        runCatching { pickPdfLauncher.launch(arrayOf("application/pdf")) }.onFailure {
          isPickerOpen = false
          onNotify("No se encontró un selector de archivos PDF disponible en el sistema.")
        }
      },
      enabled = !isBusy && !isPickerOpen,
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
              onClick = {
                if (isBusy || isPickerOpen) return@TactileButton
                pendingSaveSnapshot = currentUri to current
                isPickerOpen = true
                runCatching {
                  saveCleanLauncher.launch(PdfPrivacyToolboxEngine.suggestCleanFileName(current.fileName))
                }.onFailure {
                  isPickerOpen = false
                  pendingSaveSnapshot = null
                  onNotify("No hay selector de archivos disponible para guardar el PDF.")
                }
              },
              enabled = !isBusy && !isPickerOpen,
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
                    var finished = false
                    val result =
                      withTimeoutOrNull(SafVerifiedDocumentWriter.DEFAULT_WRITE_TIMEOUT_MS) {
                        withContext(Dispatchers.IO) {
                          PdfPrivacyToolboxEngine.writeShareableCleanPdf(context, currentUri, current.fileName)
                        }.also { finished = true }
                      }
                    if (!finished) {
                      onNotify("Tiempo de espera agotado al preparar el PDF limpio.")
                    } else if (result != null) {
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
        val successColor = nextToolsSemanticColors().success
        Spacer(modifier = Modifier.height(NextToolsSpacing.inlineGap))
        Surface(
          shape = MaterialTheme.shapes.small,
          color = successColor.copy(alpha = 0.14f),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(imageVector = NextToolsIcons.Verified, contentDescription = null, tint = successColor, modifier = Modifier.size(18.dp))
            Text(text = verifiedText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
          }
        }
      }
    }
    PdfComposeToolsSection(
      isParentBusy = isBusy,
      onNotify = onNotify,
    )
  }

  val activeUri = selectedUri
  val activeReport = report?.takeIf { it.pageCount > 0 }
  if (showViewerDialog && activeUri != null && activeReport != null) {
    NativePdfPageViewerDialog(activeUri, activeReport.fileName, activeReport.pageCount) { showViewerDialog = false }
  }
}

@Composable
private fun PdfAuditStatusBanner(report: PdfMetadataAuditReport) {
  val semantic = nextToolsSemanticColors()
  val accent = when {
    !report.isValidPdf -> MaterialTheme.colorScheme.error
    report.hasAnyMetadata -> semantic.warning
    else -> semantic.success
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
