package com.nexttools.app.ui.components

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import com.nexttools.app.core.share.IncomingShareTarget
import com.nexttools.app.core.share.PendingSharePayload
import com.nexttools.app.data.storage.PhotoCleanVerificationResult
import com.nexttools.app.data.storage.PhotoExifAuditReport
import com.nexttools.app.data.storage.PhotoExifPrivacyEngine
import com.nexttools.app.data.storage.PhotoExifTiffParser
import com.nexttools.app.data.storage.PhotoMetadataCleanOptions
import com.nexttools.app.ui.theme.NextToolsSpacing
import com.nexttools.app.ui.theme.nextToolsSemanticColors
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Tarjeta interactiva de Metadatos y Privacidad de Fotos (100 % local):
 * extrae con precisión EXIF/GPS/XMP/IPTC/comentarios y permite elegir qué borrar
 * (GPS, cámara, fecha o software/comentarios) verificando el resultado antes de guardar o compartir.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PhotoExifPrivacyCard(
  onNotify: (String) -> Unit,
  initialExpanded: Boolean = false,
  pendingSharePayload: PendingSharePayload? = null,
  onConsumeSharePayload: (Long) -> Unit = {},
) {
  val context = LocalContext.current
  val coroutineScope = rememberCoroutineScope()

  var selectedPhotoUri by remember { mutableStateOf<Uri?>(null) }
  var auditReport by remember { mutableStateOf<PhotoExifAuditReport?>(null) }
  var cleanOptions by remember { mutableStateOf(PhotoMetadataCleanOptions()) }
  var lastVerificationSummary by remember { mutableStateOf<String?>(null) }
  var isProcessing by remember { mutableStateOf(false) }
  var externalExpandNonce by remember { mutableLongStateOf(0L) }

  fun inspectPhotoUri(uri: Uri) {
    if (isProcessing) return
    isProcessing = true
    coroutineScope.launch {
      try {
        val report =
          withContext(Dispatchers.IO) {
            val bytes = PhotoExifPrivacyEngine.readBoundedBytes(context, uri) ?: return@withContext null
            PhotoExifPrivacyEngine.inspectBytes(bytes)
          }
        if (report != null) {
          selectedPhotoUri = uri
          auditReport = report
          lastVerificationSummary = null
          onNotify(report.privacyVerdict)
        } else {
          onNotify("No se pudo leer la imagen (supera el límite de 16 MB o no es accesible).")
        }
      } catch (ce: CancellationException) {
        throw ce
      } catch (_: Exception) {
        onNotify("Error al analizar los metadatos de la foto seleccionada.")
      } finally {
        isProcessing = false
      }
    }
  }

  LaunchedEffect(pendingSharePayload?.nonce) {
    val payload = pendingSharePayload ?: return@LaunchedEffect
    if (payload.target != IncomingShareTarget.PHOTO_EXIF) return@LaunchedEffect
    val uriStr = payload.uriString
    onConsumeSharePayload(payload.nonce)
    externalExpandNonce = payload.nonce
    if (!uriStr.isNullOrBlank()) {
      runCatching { uriStr.toUri() }.getOrNull()?.let(::inspectPhotoUri)
    }
  }

  val pickPhotoLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
      if (uri != null) inspectPhotoUri(uri)
    }

  val saveCleanLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/*")) { destUri ->
      val src = selectedPhotoUri
      val rep = auditReport
      val hasRequiredInputs = destUri != null && src != null && rep != null
      if (!hasRequiredInputs || isProcessing) return@rememberLauncherForActivityResult
      isProcessing = true
      coroutineScope.launch {
        try {
          val verified =
            withContext(Dispatchers.IO) {
              runCatching {
                context.contentResolver.openOutputStream(destUri)?.use { out ->
                  PhotoExifPrivacyEngine.writeCleanPhotoAndVerifyToStream(context, src, rep, out, cleanOptions)
                }
              }.getOrNull()
            }
          if (verified != null) {
            lastVerificationSummary = verified.verificationSummary
            onNotify("Copia limpia guardada: ${verified.verificationSummary}.")
          } else {
            onNotify("No se pudo guardar la copia limpia en esa ubicación.")
          }
        } catch (ce: CancellationException) {
          throw ce
        } catch (_: Exception) {
          onNotify("No se pudo completar el guardado de la foto limpia.")
        } finally {
          isProcessing = false
        }
      }
    }

  CollapsibleGlassCard(
    title = "Privacidad de Fotos",
    subtitle = "Borra GPS, metadatos y comprime offline",
    summaryBadge = if (auditReport != null) "Lista" else "EXIF / WebP",
    initialExpanded = initialExpanded,
    externalExpandNonce = externalExpandNonce,
  ) {
    TactileFilledTonalButton(
      enabled = !isProcessing,
      onClick = {
        pickPhotoLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
      },
      modifier = Modifier.fillMaxWidth(),
    ) {
      Icon(NextToolsIcons.PhotoGallery, contentDescription = null, modifier = Modifier.size(18.dp))
      Spacer(modifier = Modifier.width(6.dp))
      Text(
        text = if (isProcessing) "Analizando foto..." else "Elegir foto para revisar",
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }

    val report = auditReport
    val srcUri = selectedPhotoUri
    if (report != null && srcUri != null) {
      Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))
      PhotoMetadataAuditDetails(report = report)

      Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))
      Text(
        text = "Qué borrar antes de guardar o compartir (100 % en tu teléfono):",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Spacer(modifier = Modifier.height(NextToolsSpacing.microGap))
      FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(NextToolsSpacing.chipHorizontalGap),
        verticalArrangement = Arrangement.spacedBy(NextToolsSpacing.chipVerticalGap),
      ) {
        TactileFilterChip(
          selected = cleanOptions.removeGps,
          onClick = { cleanOptions = cleanOptions.copy(removeGps = !cleanOptions.removeGps) },
          label = { Text("GPS", maxLines = 1) },
        )
        TactileFilterChip(
          selected = cleanOptions.removeCamera,
          onClick = { cleanOptions = cleanOptions.copy(removeCamera = !cleanOptions.removeCamera) },
          label = { Text("Cámara", maxLines = 1) },
        )
        TactileFilterChip(
          selected = cleanOptions.removeDate,
          onClick = { cleanOptions = cleanOptions.copy(removeDate = !cleanOptions.removeDate) },
          label = { Text("Fecha", maxLines = 1) },
        )
        TactileFilterChip(
          selected = cleanOptions.removeSoftwareAndOther,
          onClick = { cleanOptions = cleanOptions.copy(removeSoftwareAndOther = !cleanOptions.removeSoftwareAndOther) },
          label = { Text("Software y otros", maxLines = 1) },
        )
      }
      if (!cleanOptions.removeAll) {
        TactileTextButton(
          onClick = { cleanOptions = PhotoMetadataCleanOptions() },
        ) {
          Text("Borrar todo (recomendado para máxima privacidad)", style = MaterialTheme.typography.labelMedium)
        }
      }

      lastVerificationSummary?.let { summary ->
        val successColor = nextToolsSemanticColors().success
        Spacer(modifier = Modifier.height(NextToolsSpacing.microGap))
        Surface(
          modifier = Modifier.fillMaxWidth(),
          shape = MaterialTheme.shapes.small,
          color = successColor.copy(alpha = 0.14f),
          contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(NextToolsIcons.Verified, contentDescription = null, tint = successColor, modifier = Modifier.size(18.dp))
            Text(
              text = "Verificado localmente: $summary",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurface,
            )
          }
        }
      }

      Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))
      val canClean = !isProcessing && cleanOptions.hasAnySelection
      AdaptiveActionRow(
        primary = { mod ->
          TactileButton(
            enabled = canClean,
            onClick = {
              val fileName = "foto_limpia_${System.currentTimeMillis()}.${report.fileExtension}"
              saveCleanLauncher.launch(fileName)
            },
            modifier = mod,
            contentPadding = CompactButtonPadding,
          ) {
            Icon(NextToolsIcons.SaveRecord, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Guardar limpia", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
          }
        },
        secondary = { mod ->
          TactileOutlinedButton(
            enabled = canClean,
            onClick = {
              isProcessing = true
              coroutineScope.launch {
                try {
                  val verified = shareCleanPhotoFile(context, srcUri, report, cleanOptions)
                  if (verified != null) {
                    lastVerificationSummary = verified.verificationSummary
                    onNotify("Foto lista para compartir: ${verified.verificationSummary}.")
                  } else {
                    onNotify("No se pudo compartir la foto limpia en este momento.")
                  }
                } catch (ce: CancellationException) {
                  throw ce
                } catch (_: Exception) {
                  onNotify("Error al preparar la copia limpia para compartir.")
                } finally {
                  isProcessing = false
                }
              }
            },
            modifier = mod,
            contentPadding = CompactButtonPadding,
          ) {
            Icon(NextToolsIcons.OpenExternal, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Compartir limpia", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
          }
        },
      )

      PhotoCompressionPanel(
        sourceUri = srcUri,
        report = report,
        isParentProcessing = isProcessing,
        onNotify = onNotify,
      )
    }
  }
}

@Composable
private fun PhotoMetadataAuditDetails(report: PhotoExifAuditReport) {
  val semantic = nextToolsSemanticColors()
  val verdictColor =
    when {
      report.hasGpsLocation -> MaterialTheme.colorScheme.error
      report.hasSensitiveMetadata -> semantic.warning
      else -> semantic.success
    }
  Column(modifier = Modifier.fillMaxWidth()) {
    Text(
      text = report.privacyVerdict,
      style = MaterialTheme.typography.bodyMedium,
      fontWeight = FontWeight.SemiBold,
      color = verdictColor,
    )
    Spacer(modifier = Modifier.height(6.dp))
    val sizeKb = (report.fileSizeBytes / 1024L).coerceAtLeast(1L)
    val dimPart = report.imageDimensions?.let { " • $it" }.orEmpty()
    MetricKeyValueRow("Formato y tamaño", "${report.formatLabel} • $sizeKb KB$dimPart")
    val gpsLabel =
      if (report.hasGpsLocation && report.gpsLatitude != null && report.gpsLongitude != null) {
        String.format(Locale.US, "%.5f, %.5f (EXPUESTA)", report.gpsLatitude, report.gpsLongitude)
      } else {
        "Sin coordenadas GPS"
      }
    MetricKeyValueRow("Ubicación GPS", gpsLabel)
    val locale = LocalLocale.current.platformLocale
    report.gpsAltitudeMeters?.let { alt ->
      MetricKeyValueRow("Altitud GPS", String.format(locale, "%.0f m s. n. m.", alt))
    }
    report.gpsDateTimeUtc?.let { MetricKeyValueRow("Fecha/hora GPS", it) }
    report.cameraMakeModel?.let { MetricKeyValueRow("Cámara / Equipo", it) }
    report.cameraSerialOrOwner?.let { MetricKeyValueRow("Identidad de cámara", it) }
    report.captureDetails?.let { MetricKeyValueRow("Ajustes de captura", it) }
    report.dateTimeOriginal?.let { MetricKeyValueRow("Fecha de captura", it) }
    report.authorOrCopyright?.let { MetricKeyValueRow("Autor / Derechos", it) }
    report.software?.let { MetricKeyValueRow("Etiqueta de software", PhotoExifTiffParser.formatSoftwareLabel(it)) }
    if (!report.xmpCreatorTool.isNullOrBlank() && !report.xmpCreatorTool.equals(report.software, ignoreCase = true)) {
      MetricKeyValueRow("Editor XMP", report.xmpCreatorTool)
    }
    report.embeddedCommentPreview?.let { MetricKeyValueRow("Texto incrustado", it) }
    if (report.metadataSegmentsFound.isNotEmpty()) {
      MetricKeyValueRow("Bloques ocultos", report.metadataSegmentsFound.joinToString(", "))
    }
    if (report.estimatedStrippableBytes > 0L) {
      MetricKeyValueRow("Datos ocultos eliminables", formatBytesReadable(report.estimatedStrippableBytes))
    }
  }
}

private suspend fun shareCleanPhotoFile(
  context: Context,
  sourceUri: Uri,
  report: PhotoExifAuditReport,
  options: PhotoMetadataCleanOptions,
): PhotoCleanVerificationResult? =
  withContext(Dispatchers.IO) {
    val pair = PhotoExifPrivacyEngine.writeShareableCleanPhotoVerified(context, sourceUri, report, options)
      ?: return@withContext null
    val (file, verified) = pair
    val started =
      runCatching {
        val authority = "${context.packageName}.fileprovider"
        val uri = FileProvider.getUriForFile(context, authority, file)
        val shareIntent =
          Intent(Intent.ACTION_SEND).apply {
            type = report.mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri("Foto limpia NextTools", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
          }
        val chooser =
          Intent.createChooser(shareIntent, "Compartir foto sin metadatos").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
          }
        context.startActivity(chooser)
        true
      }.getOrDefault(false)
    if (started) verified else null
  }
