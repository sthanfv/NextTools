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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.nexttools.app.data.storage.PhotoExifAuditReport
import com.nexttools.app.data.storage.PhotoExifPrivacyEngine
import com.nexttools.app.ui.theme.NextToolsSpacing
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Tarjeta interactiva de Privacidad de Fotos (EXIF) 100 % offline:
 * inspecciona ubicación GPS, modelo de cámara, fecha y bloques XMP/IPTC ocultos y permite
 * guardar o compartir una copia limpia sin pérdida de calidad visual.
 */
@Composable
fun PhotoExifPrivacyCard(
  onNotify: (String) -> Unit,
) {
  val context = LocalContext.current
  val coroutineScope = rememberCoroutineScope()

  var selectedPhotoUri by remember { mutableStateOf<Uri?>(null) }
  var auditReport by remember { mutableStateOf<PhotoExifAuditReport?>(null) }
  var isProcessing by remember { mutableStateOf(false) }

  val pickPhotoLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
      if (uri == null || isProcessing) return@rememberLauncherForActivityResult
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

  val saveCleanLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/*")) { destUri ->
      val src = selectedPhotoUri
      val rep = auditReport
      if (destUri == null || src == null || rep == null || isProcessing) return@rememberLauncherForActivityResult
      isProcessing = true
      coroutineScope.launch {
        try {
          val ok =
            withContext(Dispatchers.IO) {
              runCatching {
                context.contentResolver.openOutputStream(destUri)?.use { out ->
                  PhotoExifPrivacyEngine.writeCleanPhotoToStream(context, src, rep, out)
                } ?: false
              }.getOrDefault(false)
            }
          onNotify(
            if (ok) "Copia limpia guardada sin GPS ni metadatos EXIF."
            else "No se pudo guardar la copia limpia en esa ubicación."
          )
        } catch (ce: CancellationException) {
          throw ce
        } catch (_: Exception) {
          onNotify("No se pudo completar el guardado de la foto limpia.")
        } finally {
          isProcessing = false
        }
      }
    }

  GlassCard(
    title = "Privacidad de Fotos (EXIF)",
    subtitle = "Revisa y borra GPS, cámara y fecha ocultos antes de compartir una foto",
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
      val verdictColor =
        when {
          report.hasGpsLocation -> MaterialTheme.colorScheme.error
          report.hasSensitiveMetadata -> Color(0xFFF59E0B)
          else -> Color(0xFF34D399)
        }
      Text(
        text = report.privacyVerdict,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.SemiBold,
        color = verdictColor,
      )
      Spacer(modifier = Modifier.height(6.dp))

      val sizeKb = (report.fileSizeBytes / 1024L).coerceAtLeast(1L)
      MetricKeyValueRow("Formato y tamaño", "${report.formatLabel} • $sizeKb KB")
      val gpsLabel =
        if (report.hasGpsLocation && report.gpsLatitude != null && report.gpsLongitude != null) {
          String.format(Locale.US, "%.5f, %.5f (EXPUESTA)", report.gpsLatitude, report.gpsLongitude)
        } else {
          "Sin coordenadas GPS"
        }
      MetricKeyValueRow("Ubicación GPS", gpsLabel)
      report.cameraMakeModel?.let { MetricKeyValueRow("Cámara / Equipo", it) }
      report.dateTimeOriginal?.let { MetricKeyValueRow("Fecha de captura", it) }
      report.software?.let { MetricKeyValueRow("Software / Editor", it) }
      if (report.metadataSegmentsFound.isNotEmpty()) {
        MetricKeyValueRow("Bloques ocultos", report.metadataSegmentsFound.joinToString(", "))
      }

      Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))
      AdaptiveActionRow(
        primary = { mod ->
          TactileButton(
            enabled = !isProcessing,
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
            enabled = !isProcessing,
            onClick = {
              isProcessing = true
              coroutineScope.launch {
                try {
                  val shared = shareCleanPhotoFile(context, srcUri, report)
                  if (!shared) onNotify("No se pudo compartir la foto limpia en este momento.")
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
    }
  }
}

private suspend fun shareCleanPhotoFile(
  context: Context,
  sourceUri: Uri,
  report: PhotoExifAuditReport,
): Boolean =
  withContext(Dispatchers.IO) {
    val file = PhotoExifPrivacyEngine.writeShareableCleanPhoto(context, sourceUri, report) ?: return@withContext false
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
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
      context.startActivity(chooser)
      true
    }.getOrDefault(false)
  }
