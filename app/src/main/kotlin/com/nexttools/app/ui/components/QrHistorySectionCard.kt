@file:Suppress("MatchingDeclarationName")

package com.nexttools.app.ui.components

import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexttools.app.data.scanner.BarcodeSecurityAnalyzer
import com.nexttools.app.data.scanner.QrBarcodeAuditResult
import com.nexttools.app.data.scanner.QrHistoryEntry
import com.nexttools.app.data.scanner.QrRedirectInspectionResult
import com.nexttools.app.data.scanner.QrScanHistoryRepository
import com.nexttools.app.domain.model.SecurityRiskLevel
import com.nexttools.app.ui.theme.LocalSystemAnimatorsEnabled
import com.nexttools.app.ui.theme.NextToolsMotion
import com.nexttools.app.ui.theme.NextToolsSpacing
import com.nexttools.app.ui.theme.nextToolsSemanticColors
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Enlaces inmutables entre la pestaña QR y el historial persistente SQLite + miniaturas locales.
 */
@Immutable
data class QrHistoryBindings(
  val entries: List<QrHistoryEntry> = emptyList(),
  val onAutoRecordScan: (QrBarcodeAuditResult, String, String?) -> Unit = { _, _, _ -> },
  val onDeleteEntry: (QrHistoryEntry) -> Unit = {},
  val onClearHistory: () -> Unit = {},
)

/**
 * Carga y renderiza una miniatura comprimida de un código QR escaneado desde galería en hilo IO.
 */
@Composable
fun QrThumbnailPreview(
  thumbnailPath: String?,
  sourceLabel: String = QrScanHistoryRepository.SOURCE_CAMERA,
  sizeDp: Int = 48,
  modifier: Modifier = Modifier,
) {
  val animatorsOn = LocalSystemAnimatorsEnabled.current
  val loadedBitmap by produceState<ImageBitmap?>(initialValue = null, key1 = thumbnailPath) {
    value =
      if (thumbnailPath.isNullOrBlank()) null
      else {
        withContext(Dispatchers.IO) {
          runCatching {
            val file = File(thumbnailPath)
            if (file.exists() && file.isFile) BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap()
            else null
          }.getOrNull()
        }
      }
  }

  Surface(
    shape = MaterialTheme.shapes.small,
    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = modifier.size(sizeDp.dp),
  ) {
    AnimatedContent(
      targetState = loadedBitmap,
      transitionSpec = { NextToolsMotion.qrInlineSwapTransitionSpec(animatorsOn) },
      label = "MiniaturaQrAnimada",
    ) { img ->
      if (img != null) {
        Image(
          bitmap = img,
          contentDescription = "Miniatura de imagen escaneada",
          contentScale = ContentScale.Crop,
          modifier = Modifier.fillMaxSize().clip(MaterialTheme.shapes.small),
        )
      } else {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
          val icon =
            if (sourceLabel == QrScanHistoryRepository.SOURCE_GALLERY) NextToolsIcons.PhotoGallery
            else NextToolsIcons.QrScanner
          Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size((sizeDp / 2).coerceIn(18, 28).dp),
          )
        }
      }
    }
  }
}

/**
 * Tarjeta persistente del historial de escaneos QR/Barras (conservada tras cerrar la app),
 * con miniaturas de imágenes escaneadas, nivel de riesgo, vista rápida y limpieza segura.
 */
@Composable
fun QrPersistentHistoryCard(
  entries: List<QrHistoryEntry>,
  onSelectEntry: (QrHistoryEntry) -> Unit,
  onDeleteEntry: (QrHistoryEntry) -> Unit,
  onClearHistory: () -> Unit,
) {
  val animatorsOn = LocalSystemAnimatorsEnabled.current
  var confirmClear by remember { mutableStateOf(false) }
  val dateFormatter = remember { SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()) }

  GlassCard(
    title = "Historial de escaneos QR (${entries.size})",
    subtitle = "Se guarda automáticamente en este teléfono (sin claves Wi-Fi en texto plano)",
  ) {
    if (entries.isEmpty()) {
      Text(
        text = "Aún no hay códigos guardados. Todo lo que escanees con cámara o imagen aparecerá aquí.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      return@GlassCard
    }

    AnimatedContent(
      targetState = confirmClear,
      transitionSpec = { NextToolsMotion.qrInlineSwapTransitionSpec(animatorsOn) },
      label = "ConfirmacionVaciarHistorialQr",
    ) { confirming ->
      if (confirming) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
          horizontalArrangement = Arrangement.spacedBy(NextToolsSpacing.inlineGap),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "¿Vaciar los ${entries.size} escaneos?",
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.weight(1f),
          )
          TactileOutlinedButton(
            onClick = { confirmClear = false },
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
          ) {
            Text("Cancelar", style = MaterialTheme.typography.labelSmall)
          }
          TactileFilledTonalButton(
            onClick = {
              confirmClear = false
              onClearHistory()
            },
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
          ) {
            Text("Vaciar", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
          }
        }
      } else {
        Row(
          modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
          horizontalArrangement = Arrangement.End,
        ) {
          TactileTextButton(
            onClick = { confirmClear = true },
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
          ) {
            Text("Vaciar historial QR", style = MaterialTheme.typography.labelSmall)
          }
        }
      }
    }

    entries.take(MAX_DISPLAYED_ENTRIES).forEachIndexed { idx, entry ->
      key(entry.recordId) {
        if (idx > 0) HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
        val semantic = nextToolsSemanticColors()
        val riskColor =
          when (entry.audit.securityRisk) {
            SecurityRiskLevel.ALTO -> MaterialTheme.colorScheme.error
            SecurityRiskLevel.REVISION -> semantic.warning
            SecurityRiskLevel.SEGURO -> semantic.success
          }
        val riskLabel =
          when (entry.audit.securityRisk) {
            SecurityRiskLevel.ALTO -> "Riesgo Alto"
            SecurityRiskLevel.REVISION -> "Precaución"
            SecurityRiskLevel.SEGURO -> "Seguro"
          }
        val formattedDate = remember(entry.createdAtMs) { dateFormatter.format(Date(entry.createdAtMs)) }

        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          QrThumbnailPreview(
            thumbnailPath = entry.thumbnailPath,
            sourceLabel = entry.sourceLabel,
            sizeDp = 46,
          )
          Spacer(modifier = Modifier.width(10.dp))
          Column(modifier = Modifier.weight(1f).padding(end = 6.dp)) {
            Text(
              text = entry.audit.semanticCategory,
              style = MaterialTheme.typography.labelLarge,
              fontWeight = FontWeight.SemiBold,
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = entry.audit.rawValue,
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
              text = "$riskLabel • ${entry.sourceLabel} • $formattedDate",
              style = MaterialTheme.typography.labelSmall,
              fontWeight = FontWeight.Medium,
              color = riskColor,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          TactileOutlinedButton(
            onClick = { onSelectEntry(entry) },
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
          ) {
            Text("Ver", style = MaterialTheme.typography.labelSmall, maxLines = 1)
          }
          TactileIconButton(
            onClick = { onDeleteEntry(entry) },
          ) {
            Icon(
              imageVector = NextToolsIcons.Close,
              contentDescription = "Eliminar escaneo",
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(18.dp),
            )
          }
        }
      }
    }
  }
}

private const val MAX_DISPLAYED_ENTRIES = 25

@Composable
internal fun QrRiskBadgePill(riskLevel: SecurityRiskLevel, riskColor: Color) {
  val label =
    when (riskLevel) {
      SecurityRiskLevel.SEGURO -> "Verificado local • Seguro"
      SecurityRiskLevel.REVISION -> "Precaución recomendada"
      SecurityRiskLevel.ALTO -> "Alerta • Riesgo Alto"
    }
  val icon =
    when (riskLevel) {
      SecurityRiskLevel.SEGURO -> NextToolsIcons.SecurityAudit
      SecurityRiskLevel.REVISION, SecurityRiskLevel.ALTO -> NextToolsIcons.Warning
    }
  Surface(
    shape = CircleShape,
    color = riskColor.copy(alpha = 0.14f),
    contentColor = riskColor,
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(imageVector = icon, contentDescription = null, tint = riskColor, modifier = Modifier.size(14.dp))
      Spacer(modifier = Modifier.width(5.dp))
      Text(text = label, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, color = riskColor)
    }
  }
}

@Composable
internal fun QrRedirectInspectionSection(
  resolved: QrRedirectInspectionResult,
  animatorsOn: Boolean,
  onOpenVirusTotal: (String) -> Unit,
) {
  val destAudit = resolved.resolvedAudit
  val targetDestColor =
    if (destAudit != null) resolveQrRiskColor(destAudit.securityRisk)
    else MaterialTheme.colorScheme.onSurfaceVariant
  val destColor by animateColorAsState(
    targetValue = targetDestColor,
    animationSpec = NextToolsMotion.qrRiskColorSpec(animatorsOn),
    label = "ColorDestinoQr",
  )
  Column {
    Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    Spacer(modifier = Modifier.height(NextToolsSpacing.inlineGap))
    Text(
      text = resolved.statusMessage,
      style = MaterialTheme.typography.labelLarge,
      fontWeight = FontWeight.SemiBold,
      color = destColor,
    )
    if (!resolved.resolvedUrl.isNullOrBlank()) {
      Spacer(modifier = Modifier.height(4.dp))
      Text(
        text = "Destino real: ${resolved.resolvedUrl}",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurface,
      )
    }
    if (destAudit != null) {
      Spacer(modifier = Modifier.height(2.dp))
      Text(text = destAudit.securitySummary, style = MaterialTheme.typography.bodySmall, color = destColor)
      destAudit.securityWarnings.forEach { warn ->
        Text(text = "• $warn", style = MaterialTheme.typography.labelSmall, color = destColor)
      }
      val finalUrl = resolved.resolvedUrl
      if (!finalUrl.isNullOrBlank() && BarcodeSecurityAnalyzer.isWebUrl(finalUrl)) {
        Spacer(modifier = Modifier.height(6.dp))
        TactileOutlinedButton(
          onClick = { onOpenVirusTotal(finalUrl) },
          contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
        ) {
          Icon(NextToolsIcons.SecurityAudit, contentDescription = null, modifier = Modifier.size(15.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text("Verificar destino en VirusTotal", style = MaterialTheme.typography.labelSmall, maxLines = 1)
        }
      }
    }
  }
}

@Composable
internal fun resolveQrRiskColor(risk: SecurityRiskLevel): Color {
  val semantic = nextToolsSemanticColors()
  return when (risk) {
    SecurityRiskLevel.ALTO -> MaterialTheme.colorScheme.error
    SecurityRiskLevel.REVISION -> semantic.warning
    SecurityRiskLevel.SEGURO -> semantic.success
  }
}
