package com.nexttools.app.ui.components

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexttools.app.data.storage.PdfComposeResult
import com.nexttools.app.data.storage.PdfComposerAndMergerEngine
import com.nexttools.app.data.storage.SafVerifiedDocumentWriter
import com.nexttools.app.data.storage.SafWriteResult
import com.nexttools.app.ui.theme.NextToolsSpacing
import com.nexttools.app.ui.theme.nextToolsSemanticColors
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Herramientas complementarias 100 % locales dentro de la Caja PDF:
 * - Fotos a PDF limpio (usando el Selector de Fotos sin permisos de galería).
 * - Unir varios PDFs en un único documento (SAF multi-archivo con tope seguro anti-OOM).
 */
@Composable
internal fun PdfComposeToolsSection(
  isParentBusy: Boolean,
  onNotify: (String) -> Unit,
) {
  val context = LocalContext.current
  val coroutineScope = rememberCoroutineScope()
  val semantic = nextToolsSemanticColors()
  val opLock = remember { AtomicBoolean(false) }

  var isWorking by remember { mutableStateOf(false) }
  var isPickerOpen by remember { mutableStateOf(false) }
  var selectedPhotoUris by remember { mutableStateOf<List<Uri>>(emptyList()) }
  var selectedMergeUris by remember { mutableStateOf<List<Uri>>(emptyList()) }
  var lastComposeSummary by remember { mutableStateOf<String?>(null) }

  val pickPhotosLauncher =
    rememberLauncherForActivityResult(
      ActivityResultContracts.PickMultipleVisualMedia(PdfComposerAndMergerEngine.MAX_IMAGES_TO_PDF),
    ) { uris ->
      isPickerOpen = false
      if (uris.isNotEmpty()) {
        selectedPhotoUris = uris.take(PdfComposerAndMergerEngine.MAX_IMAGES_TO_PDF)
        lastComposeSummary = null
        val capNote =
          if (uris.size > PdfComposerAndMergerEngine.MAX_IMAGES_TO_PDF) {
            " (se usarán las primeras ${PdfComposerAndMergerEngine.MAX_IMAGES_TO_PDF})"
          } else {
            ""
          }
        onNotify("${selectedPhotoUris.size} fotos listas para crear un PDF limpio$capNote.")
      }
    }

  val savePhotosPdfLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { destUri ->
      isPickerOpen = false
      val safeDest = destUri ?: return@rememberLauncherForActivityResult
      val uris = selectedPhotoUris
      if (uris.isEmpty() || !opLock.compareAndSet(false, true)) return@rememberLauncherForActivityResult
      isWorking = true
      coroutineScope.launch {
        val cancelledFlag = AtomicBoolean(false)
        try {
          val outcome =
            SafVerifiedDocumentWriter.writeAndVerifyWithTimeoutFlag(
              context = context,
              destUri = safeDest,
              operationName = "crear el PDF desde las fotos",
              timeoutMs = SafVerifiedDocumentWriter.HEAVY_PDF_TIMEOUT_MS,
              onTimeoutTriggered = { cancelledFlag.set(true) },
            ) { out ->
              PdfComposerAndMergerEngine.createPdfFromImageUrisToStream(
                context = context,
                imageUris = uris,
                outputStream = out,
                isCancelled = { cancelledFlag.get() },
              )
            }
          when (outcome) {
            is SafWriteResult.Verified ->
              handleComposeOutcome(outcome.payload, onSummary = { lastComposeSummary = it }, onNotify = onNotify)
            is SafWriteResult.TimedOut -> onNotify(outcome.userMessage)
            is SafWriteResult.Failed -> onNotify(outcome.userMessage)
          }
        } catch (ce: CancellationException) {
          cancelledFlag.set(true)
          throw ce
        } catch (_: Exception) {
          onNotify("No se pudo crear el PDF desde las fotos seleccionadas.")
        } finally {
          cancelledFlag.set(true)
          opLock.set(false)
          isWorking = false
        }
      }
    }

  val pickMergePdfsLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
      isPickerOpen = false
      if (uris.size >= 2) {
        selectedMergeUris = uris.take(PdfComposerAndMergerEngine.MAX_MERGE_FILES)
        lastComposeSummary = null
        val capNote =
          if (uris.size > PdfComposerAndMergerEngine.MAX_MERGE_FILES) {
            " (se usarán los primeros ${PdfComposerAndMergerEngine.MAX_MERGE_FILES})"
          } else {
            ""
          }
        onNotify("${selectedMergeUris.size} PDFs seleccionados para unir$capNote.")
      } else if (uris.size == 1) {
        onNotify("Elige al menos 2 archivos PDF para unirlos.")
      }
    }

  val saveMergedPdfLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { destUri ->
      isPickerOpen = false
      val safeDest = destUri ?: return@rememberLauncherForActivityResult
      val uris = selectedMergeUris
      if (uris.size < 2 || !opLock.compareAndSet(false, true)) return@rememberLauncherForActivityResult
      isWorking = true
      coroutineScope.launch {
        val cancelledFlag = AtomicBoolean(false)
        try {
          val outcome =
            SafVerifiedDocumentWriter.writeAndVerifyWithTimeoutFlag(
              context = context,
              destUri = safeDest,
              operationName = "unir los PDFs seleccionados",
              timeoutMs = SafVerifiedDocumentWriter.HEAVY_PDF_TIMEOUT_MS,
              onTimeoutTriggered = { cancelledFlag.set(true) },
            ) { out ->
              PdfComposerAndMergerEngine.mergePdfUrisToStream(
                context = context,
                pdfUris = uris,
                outputStream = out,
                isCancelled = { cancelledFlag.get() },
              )
            }
          when (outcome) {
            is SafWriteResult.Verified ->
              handleComposeOutcome(outcome.payload, onSummary = { lastComposeSummary = it }, onNotify = onNotify)
            is SafWriteResult.TimedOut -> onNotify(outcome.userMessage)
            is SafWriteResult.Failed ->
              onNotify("${outcome.userMessage} Revisa si alguno tiene contraseña o está dañado.")
          }
        } catch (ce: CancellationException) {
          cancelledFlag.set(true)
          throw ce
        } catch (_: Exception) {
          onNotify("No se pudieron unir los archivos PDF seleccionados.")
        } finally {
          cancelledFlag.set(true)
          opLock.set(false)
          isWorking = false
        }
      }
    }

  val busy = isParentBusy || isWorking || isPickerOpen
  fun launchGuardedPicker(errorMsg: String, trigger: () -> Unit) {
    if (busy) return
    isPickerOpen = true
    runCatching(trigger).onFailure { isPickerOpen = false; onNotify(errorMsg) }
  }

  CalmGroupDivider(modifier = Modifier.padding(vertical = NextToolsSpacing.controlGap))
  CalmExpandableRow(
    title = "Fotos a PDF limpio",
    subtitle = "Convierte hasta ${PdfComposerAndMergerEngine.MAX_IMAGES_TO_PDF} fotos en un PDF A4 sin EXIF ni GPS",
    summaryBadge = if (selectedPhotoUris.isNotEmpty()) "${selectedPhotoUris.size} fotos" else "A4",
    initialExpanded = false,
    modifier = Modifier.testTag("pdf_from_photos_expand_row"),
  ) {
    TactileFilledTonalButton(
      enabled = !busy,
      onClick = {
        launchGuardedPicker("No se encontró un selector de fotos disponible.") {
          pickPhotosLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
      },
      modifier = Modifier.fillMaxWidth().testTag("pdf_from_photos_button"),
      contentPadding = CompactButtonPadding,
    ) {
      Icon(NextToolsIcons.PhotoGallery, contentDescription = null, modifier = Modifier.size(18.dp))
      Spacer(modifier = Modifier.width(6.dp))
      Text(
        text = if (selectedPhotoUris.isEmpty()) "Elegir fotos" else "Cambiar fotos (${selectedPhotoUris.size})",
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }

    if (selectedPhotoUris.isNotEmpty()) {
      Spacer(modifier = Modifier.height(NextToolsSpacing.inlineGap))
      AdaptiveActionRow(
        primary = { mod ->
          TactileButton(
            enabled = !busy,
            onClick = {
              launchGuardedPicker("No hay selector de archivos disponible para guardar el PDF.") {
                savePhotosPdfLauncher.launch(PdfComposerAndMergerEngine.suggestOutputFileName("fotos"))
              }
            },
            modifier = mod,
            contentPadding = CompactButtonPadding,
          ) {
            Text(if (isWorking) "Creando..." else "Guardar PDF", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
          }
        },
        secondary = { mod ->
          TactileOutlinedButton(
            enabled = !busy,
            onClick = {
              if (!opLock.compareAndSet(false, true)) return@TactileOutlinedButton
              isWorking = true
              coroutineScope.launch {
                val cancelledFlag = AtomicBoolean(false)
                try {
                  var finished = false
                  val pair =
                    withTimeoutOrNull(SafVerifiedDocumentWriter.HEAVY_PDF_TIMEOUT_MS) {
                      withContext(Dispatchers.IO) {
                        PdfComposerAndMergerEngine.writeShareablePdfFromImages(
                          context = context,
                          imageUris = selectedPhotoUris,
                          isCancelled = { cancelledFlag.get() },
                        )
                      }.also { finished = true }
                    }
                  if (!finished) {
                    cancelledFlag.set(true)
                    onNotify("Tiempo de espera agotado al crear el PDF desde las fotos.")
                  } else if (pair != null) {
                    val (shareUri, res) = pair
                    lastComposeSummary = "${res.summaryLabel} (${formatBytesReadable(res.outputBytes)})"
                    launchPdfShareChooser(context, shareUri, "Compartir PDF creado", onNotify)
                  } else {
                    onNotify("No se pudo generar el PDF para compartir.")
                  }
                } catch (ce: CancellationException) {
                  cancelledFlag.set(true)
                  throw ce
                } catch (_: Exception) {
                  onNotify("Error al compartir el PDF generado.")
                } finally {
                  cancelledFlag.set(true)
                  opLock.set(false)
                  isWorking = false
                }
              }
            },
            modifier = mod,
            contentPadding = CompactButtonPadding,
          ) {
            Text("Compartir", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
          }
        },
      )
    }
  }

  CalmGroupDivider(modifier = Modifier.padding(vertical = NextToolsSpacing.inlineGap))
  CalmExpandableRow(
    title = "Unir varios PDFs",
    subtitle = "Combina entre 2 y ${PdfComposerAndMergerEngine.MAX_MERGE_FILES} PDFs (hasta ${PdfComposerAndMergerEngine.MAX_MERGED_PAGES} páginas)",
    summaryBadge = if (selectedMergeUris.size >= 2) "${selectedMergeUris.size} PDFs" else "Unir",
    initialExpanded = false,
    modifier = Modifier.testTag("pdf_merge_expand_row"),
  ) {
    TactileFilledTonalButton(
      enabled = !busy,
      onClick = {
        launchGuardedPicker("No se encontró un selector de archivos PDF disponible.") {
          pickMergePdfsLauncher.launch(arrayOf("application/pdf"))
        }
      },
      modifier = Modifier.fillMaxWidth().testTag("pdf_merge_button"),
      contentPadding = CompactButtonPadding,
    ) {
      Icon(NextToolsIcons.PdfExport, contentDescription = null, modifier = Modifier.size(18.dp))
      Spacer(modifier = Modifier.width(6.dp))
      Text(
        text = if (selectedMergeUris.size < 2) "Elegir 2 o más PDFs" else "Cambiar PDFs (${selectedMergeUris.size})",
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }

    if (selectedMergeUris.size >= 2) {
      Spacer(modifier = Modifier.height(NextToolsSpacing.inlineGap))
      AdaptiveActionRow(
        primary = { mod ->
          TactileButton(
            enabled = !busy,
            onClick = {
              launchGuardedPicker("No hay selector de archivos disponible para guardar el PDF.") {
                saveMergedPdfLauncher.launch(PdfComposerAndMergerEngine.suggestOutputFileName("unido"))
              }
            },
            modifier = mod,
            contentPadding = CompactButtonPadding,
          ) {
            Text(if (isWorking) "Uniendo..." else "Guardar unido", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
          }
        },
        secondary = { mod ->
          TactileOutlinedButton(
            enabled = !busy,
            onClick = {
              if (!opLock.compareAndSet(false, true)) return@TactileOutlinedButton
              isWorking = true
              coroutineScope.launch {
                val cancelledFlag = AtomicBoolean(false)
                try {
                  var finished = false
                  val pair =
                    withTimeoutOrNull(SafVerifiedDocumentWriter.HEAVY_PDF_TIMEOUT_MS) {
                      withContext(Dispatchers.IO) {
                        PdfComposerAndMergerEngine.writeShareableMergedPdf(
                          context = context,
                          pdfUris = selectedMergeUris,
                          isCancelled = { cancelledFlag.get() },
                        )
                      }.also { finished = true }
                    }
                  if (!finished) {
                    cancelledFlag.set(true)
                    onNotify("Tiempo de espera agotado al unir los PDFs seleccionados.")
                  } else if (pair != null) {
                    val (shareUri, res) = pair
                    lastComposeSummary = "${res.summaryLabel} (${formatBytesReadable(res.outputBytes)})"
                    launchPdfShareChooser(context, shareUri, "Compartir PDF unido", onNotify)
                  } else {
                    onNotify("No se pudieron unir los PDFs (revisa si alguno tiene contraseña o está dañado).")
                  }
                } catch (ce: CancellationException) {
                  cancelledFlag.set(true)
                  throw ce
                } catch (_: Exception) {
                  onNotify("Error al compartir el PDF unido.")
                } finally {
                  cancelledFlag.set(true)
                  opLock.set(false)
                  isWorking = false
                }
              }
            },
            modifier = mod,
            contentPadding = CompactButtonPadding,
          ) {
            Text("Compartir", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
          }
        },
      )
    }
  }

  lastComposeSummary?.let { summary ->
    Spacer(modifier = Modifier.height(NextToolsSpacing.inlineGap))
    Surface(
      shape = MaterialTheme.shapes.small,
      color = semantic.success.copy(alpha = 0.14f),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Text(
        text = summary,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
      )
    }
  }
}

private fun handleComposeOutcome(
  result: PdfComposeResult?,
  emptyFailureMessage: String = "No se pudo guardar el PDF generado.",
  onSummary: (String) -> Unit,
  onNotify: (String) -> Unit,
) {
  if (result != null) {
    val label = "${result.summaryLabel} (${formatBytesReadable(result.outputBytes)})"
    onSummary(label)
    onNotify(label)
  } else {
    onNotify(emptyFailureMessage)
  }
}

private fun launchPdfShareChooser(
  context: Context,
  shareUri: Uri,
  title: String,
  onNotify: (String) -> Unit,
) {
  val shareIntent =
    Intent(Intent.ACTION_SEND).apply {
      type = "application/pdf"
      putExtra(Intent.EXTRA_STREAM, shareUri)
      clipData = ClipData.newRawUri(title, shareUri)
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
  val chooser =
    Intent.createChooser(shareIntent, title).apply {
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
  runCatching { context.startActivity(chooser) }
    .onFailure { onNotify("No hay apps disponibles para compartir el PDF.") }
}
