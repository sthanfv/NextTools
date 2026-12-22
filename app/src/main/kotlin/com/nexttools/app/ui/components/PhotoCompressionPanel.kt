package com.nexttools.app.ui.components

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexttools.app.data.storage.PhotoCompressionEngine
import com.nexttools.app.data.storage.PhotoCompressionPreset
import com.nexttools.app.data.storage.PhotoCompressionResult
import com.nexttools.app.data.storage.PhotoExifAuditReport
import com.nexttools.app.data.storage.PhotoExportFormat
import com.nexttools.app.data.storage.PhotoMaxDimensionOption
import com.nexttools.app.ui.theme.NextToolsSpacing
import com.nexttools.app.ui.theme.nextToolsSemanticColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Panel plegable y calmo de compresión y conversión offline (WebP / JPEG) integrado en Privacidad de Fotos.
 * Exporta siempre copias limpias sin EXIF ni GPS y muestra el ahorro real antes o después de guardar.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PhotoCompressionPanel(
  sourceUri: Uri,
  report: PhotoExifAuditReport,
  isParentProcessing: Boolean,
  onNotify: (String) -> Unit,
) {
  val context = LocalContext.current
  val coroutineScope = rememberCoroutineScope()
  val semantic = nextToolsSemanticColors()
  val opLock = remember { java.util.concurrent.atomic.AtomicBoolean(false) }

  var exportFormat by remember { mutableStateOf(PhotoExportFormat.WEBP) }
  var preset by remember { mutableStateOf(PhotoCompressionPreset.EQUILIBRADA) }
  var maxDim by remember { mutableStateOf(PhotoMaxDimensionOption.HD_1920) }
  var isCompressing by remember { mutableStateOf(false) }
  var lastResult by remember { mutableStateOf<PhotoCompressionResult?>(null) }

  LaunchedEffect(sourceUri, exportFormat, preset, maxDim) {
    lastResult = null
  }

  val saveCompressedLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(exportFormat.mimeType)) { destUri ->
      if (destUri == null || !opLock.compareAndSet(false, true)) return@rememberLauncherForActivityResult
      isCompressing = true
      coroutineScope.launch {
        try {
          val result =
            withContext(Dispatchers.IO) {
              runCatching {
                context.contentResolver.openOutputStream(destUri)?.use { out ->
                  PhotoCompressionEngine.writeCompressedPhotoToStream(
                    context = context,
                    sourceUri = sourceUri,
                    report = report,
                    format = exportFormat,
                    preset = preset,
                    maxDimension = maxDim,
                    outputStream = out,
                  )
                }
              }.getOrNull()
            }
          if (result != null) {
            lastResult = result
            onNotify("Foto comprimida guardada: -${result.savedPercent}% (${formatBytesReadable(result.compressedBytes)}).")
          } else {
            onNotify("No se pudo guardar la foto comprimida en esa ubicación.")
          }
        } catch (ce: CancellationException) {
          throw ce
        } catch (_: Exception) {
          onNotify("Error al guardar la copia comprimida.")
        } finally {
          opLock.set(false)
          isCompressing = false
        }
      }
    }

  val controlsBusy = isParentProcessing || isCompressing
  CalmGroupDivider(modifier = Modifier.padding(vertical = NextToolsSpacing.controlGap))
  CalmExpandableRow(
    title = "Comprimir y convertir (WebP / JPEG)",
    subtitle = "Reduce el peso sin subir nada y elimina EXIF/GPS",
    summaryBadge = lastResult?.let { "-${it.savedPercent}%" } ?: "Offline",
    initialExpanded = false,
    modifier = Modifier.testTag("photo_compression_expand_row"),
  ) {
    Text(
      text = "Formato de salida",
      style = MaterialTheme.typography.labelMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(modifier = Modifier.height(NextToolsSpacing.microGap))
    FlowRow(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(NextToolsSpacing.chipHorizontalGap),
      verticalArrangement = Arrangement.spacedBy(NextToolsSpacing.chipVerticalGap),
    ) {
      PhotoExportFormat.entries.forEach { option ->
        TactileFilterChip(
          selected = exportFormat == option,
          onClick = { exportFormat = option },
          label = { Text(option.label, maxLines = 1) },
        )
      }
    }

    Spacer(modifier = Modifier.height(NextToolsSpacing.inlineGap))
    Text(
      text = "Calidad visual",
      style = MaterialTheme.typography.labelMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(modifier = Modifier.height(NextToolsSpacing.microGap))
    FlowRow(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(NextToolsSpacing.chipHorizontalGap),
      verticalArrangement = Arrangement.spacedBy(NextToolsSpacing.chipVerticalGap),
    ) {
      PhotoCompressionPreset.entries.forEach { option ->
        TactileFilterChip(
          selected = preset == option,
          onClick = { preset = option },
          label = { Text(option.label, maxLines = 1) },
        )
      }
    }

    Spacer(modifier = Modifier.height(NextToolsSpacing.inlineGap))
    Text(
      text = "Lado máximo",
      style = MaterialTheme.typography.labelMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(modifier = Modifier.height(NextToolsSpacing.microGap))
    FlowRow(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(NextToolsSpacing.chipHorizontalGap),
      verticalArrangement = Arrangement.spacedBy(NextToolsSpacing.chipVerticalGap),
    ) {
      PhotoMaxDimensionOption.entries.forEach { option ->
        TactileFilterChip(
          selected = maxDim == option,
          onClick = { maxDim = option },
          label = { Text(option.label, maxLines = 1) },
        )
      }
    }

    lastResult?.let { res ->
      Spacer(modifier = Modifier.height(NextToolsSpacing.inlineGap))
      Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.small,
        color = semantic.success.copy(alpha = 0.14f),
      ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
          val deltaText =
            if (res.savedPercent > 0) {
              "${formatBytesReadable(res.originalBytes)} → ${formatBytesReadable(res.compressedBytes)} (-${res.savedPercent}%)"
            } else {
              "${formatBytesReadable(res.originalBytes)} → ${formatBytesReadable(res.compressedBytes)} (ya optimizada)"
            }
          Text(
            text = deltaText,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = semantic.success,
          )
          Text(
            text = "${res.outputWidth}×${res.outputHeight} px • ${res.formatLabel} • Sin EXIF ni GPS",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }

    Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))
    AdaptiveActionRow(
      primary = { mod ->
        TactileButton(
          enabled = !controlsBusy,
          onClick = {
            saveCompressedLauncher.launch(PhotoCompressionEngine.suggestCompressedFileName(exportFormat, preset))
          },
          modifier = mod.testTag("photo_compress_save_button"),
          contentPadding = CompactButtonPadding,
        ) {
          Icon(NextToolsIcons.SaveRecord, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            text = if (isCompressing) "Comprimiendo..." else "Guardar comprimida",
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
          )
        }
      },
      secondary = { mod ->
        TactileOutlinedButton(
          enabled = !controlsBusy,
          onClick = {
            if (!opLock.compareAndSet(false, true)) return@TactileOutlinedButton
            isCompressing = true
            coroutineScope.launch {
              try {
                val sharePair =
                  withContext(Dispatchers.IO) {
                    PhotoCompressionEngine.writeShareableCompressedPhoto(
                      context = context,
                      sourceUri = sourceUri,
                      report = report,
                      format = exportFormat,
                      preset = preset,
                      maxDimension = maxDim,
                    )
                  }
                if (sharePair != null) {
                  val (shareUri, res) = sharePair
                  lastResult = res
                  val shareIntent =
                    Intent(Intent.ACTION_SEND).apply {
                      type = res.mimeType
                      putExtra(Intent.EXTRA_STREAM, shareUri)
                      clipData = ClipData.newRawUri("Foto comprimida NextTools", shareUri)
                      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                  val chooser =
                    Intent.createChooser(shareIntent, "Compartir foto comprimida").apply {
                      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                  runCatching { context.startActivity(chooser) }
                    .onFailure { onNotify("No hay apps disponibles para compartir esta imagen.") }
                  val shareMsg =
                    if (res.savedPercent > 0) "Ahorro real: -${res.savedPercent}% (${formatBytesReadable(res.compressedBytes)})."
                    else "Copia limpia exportada (${formatBytesReadable(res.compressedBytes)})."
                  onNotify(shareMsg)
                } else {
                  onNotify("No se pudo comprimir la foto en este momento.")
                }
              } catch (ce: CancellationException) {
                throw ce
              } catch (_: Exception) {
                onNotify("Error al comprimir y compartir la foto.")
              } finally {
                opLock.set(false)
                isCompressing = false
              }
            }
          },
          modifier = mod.testTag("photo_compress_share_button"),
          contentPadding = CompactButtonPadding,
        ) {
          Icon(NextToolsIcons.OpenExternal, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text("Compartir", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
        }
      },
    )
  }
}
