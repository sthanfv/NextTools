package com.nexttools.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexttools.app.domain.model.DuplicateScanReport
import com.nexttools.app.domain.model.GameBoosterState
import com.nexttools.app.domain.model.StorageCleanCandidate
import com.nexttools.app.domain.model.StorageCleanCategory
import com.nexttools.app.domain.model.StorageCleanReport
import com.nexttools.app.ui.components.AdaptiveActionRow
import com.nexttools.app.ui.components.CalmGroupDivider
import com.nexttools.app.ui.components.CalmGroupedCard
import com.nexttools.app.ui.components.CalmSectionHeader
import com.nexttools.app.ui.components.CompactButtonPadding
import com.nexttools.app.ui.components.ExpandableTechnicalSection
import com.nexttools.app.ui.components.MetricKeyValueRow
import com.nexttools.app.ui.components.TactileButton
import com.nexttools.app.ui.components.TactileFeedbackType
import com.nexttools.app.ui.components.TactileFilledTonalButton
import com.nexttools.app.ui.components.TactileOutlinedButton
import com.nexttools.app.ui.components.TactileTextButton
import com.nexttools.app.ui.components.formatBytesReadable
import com.nexttools.app.ui.theme.NextToolsSpacing
import com.nexttools.app.ui.theme.nextToolsSemanticColors

/**
 * Tarjeta Material 3 Calma para el Modo Juegos nativo dentro de Limpieza y Juegos.
 */
@Composable
internal fun GameBoosterCalmCard(
  gameBoosterState: GameBoosterState,
  onToggleWifiLowLatency: (Boolean) -> Unit,
  onOpenDoNotDisturb: () -> Unit,
) {
  Column(modifier = Modifier.fillMaxWidth()) {
    CalmSectionHeader("Modo Juegos")
    Spacer(modifier = Modifier.height(6.dp))
    CalmGroupedCard {
      Column(
        modifier =
          Modifier
            .fillMaxWidth()
            .padding(horizontal = NextToolsSpacing.cardHorizontal, vertical = NextToolsSpacing.cardVertical),
      ) {
        Text(
          text =
            "Reduce la latencia Wi-Fi mientras juegas (se libera al minimizar) y abre No Molestar para evitar interrupciones.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))
        AdaptiveActionRow(
          primary = {
            TactileFilledTonalButton(
              onClick = { onToggleWifiLowLatency(!gameBoosterState.isWifiLowLatencyActive) },
              modifier = Modifier.fillMaxWidth(),
              contentPadding = CompactButtonPadding,
            ) {
              Text(
                text =
                  if (gameBoosterState.isWifiLowLatencyActive) "Desactivar Wi-Fi Baja Latencia"
                  else "Wi-Fi Baja Latencia",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          },
          secondary = {
            TactileOutlinedButton(
              onClick = onOpenDoNotDisturb,
              modifier = Modifier.fillMaxWidth(),
              contentPadding = CompactButtonPadding,
            ) { Text("No Molestar", maxLines = 1, overflow = TextOverflow.Ellipsis) }
          },
        )
        gameBoosterState.lastBoostSummary?.let { summary ->
          Spacer(modifier = Modifier.height(8.dp))
          Text(text = summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        }
      }
    }
  }
}

/**
 * Tarjeta Material 3 Calma para el Limpiador SAF y detector de duplicados exactos SHA-256.
 */
@Composable
internal fun StorageCleanerCalmCard(
  storageCleanReport: StorageCleanReport,
  duplicateScanReport: DuplicateScanReport,
  onPickStorageFolderClick: () -> Unit,
  onCancelStorageScan: () -> Unit,
  onDeleteStorageCandidate: (StorageCleanCandidate) -> Unit,
  onCleanSafeJunkClick: () -> Unit,
) {
  val scanningAny = storageCleanReport.isScanning || duplicateScanReport.isScanning
  Column(modifier = Modifier.fillMaxWidth()) {
    CalmSectionHeader("Limpiador y duplicados")
    Spacer(modifier = Modifier.height(6.dp))
    CalmGroupedCard {
      Column(
        modifier =
          Modifier
            .fillMaxWidth()
            .padding(horizontal = NextToolsSpacing.cardHorizontal, vertical = NextToolsSpacing.cardVertical),
      ) {
        AdaptiveActionRow(
          primary = {
            TactileButton(
              onClick = onPickStorageFolderClick,
              enabled = !scanningAny && !storageCleanReport.isDeleting,
              modifier = Modifier.fillMaxWidth(),
              contentPadding = CompactButtonPadding,
            ) {
              Text(
                text = if (scanningAny) "Analizando..." else "Analizar carpeta",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          },
          secondary = {
            if (scanningAny) {
              TactileOutlinedButton(
                onClick = onCancelStorageScan,
                modifier = Modifier.fillMaxWidth(),
                contentPadding = CompactButtonPadding,
                hapticType = TactileFeedbackType.REJECT,
              ) { Text("Cancelar", maxLines = 1, overflow = TextOverflow.Ellipsis) }
            } else if (storageCleanReport.candidates.isNotEmpty()) {
              TactileFilledTonalButton(
                onClick = onCleanSafeJunkClick,
                enabled = !storageCleanReport.isDeleting,
                modifier = Modifier.fillMaxWidth(),
                contentPadding = CompactButtonPadding,
                hapticType = TactileFeedbackType.REJECT,
              ) { Text("Limpiar basura", maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
          },
        )

        if (storageCleanReport.folderLabel.isNotBlank()) {
          Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))
          MetricKeyValueRow("Carpeta analizada", storageCleanReport.folderLabel)
          MetricKeyValueRow("Archivos revisados", "${storageCleanReport.scannedFilesCount}")
          MetricKeyValueRow("Espacio recuperable", formatBytesReadable(storageCleanReport.totalReclaimableBytes))
          if (duplicateScanReport.totalWastedBytes > 0L) {
            MetricKeyValueRow("Duplicados exactos", formatBytesReadable(duplicateScanReport.totalWastedBytes))
          }
        }

        storageCleanReport.lastDeletedSummary?.let { msg ->
          Spacer(modifier = Modifier.height(6.dp))
          Text(msg, style = MaterialTheme.typography.bodySmall, color = nextToolsSemanticColors().success)
        }
      }

      if (duplicateScanReport.topFolders.isNotEmpty()) {
        CalmGroupDivider()
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = NextToolsSpacing.cardHorizontal, vertical = 10.dp)) {
          ExpandableTechnicalSection(
            toggleTitle = "Carpetas que más ocupan (${duplicateScanReport.topFolders.size})",
            initialExpanded = false,
          ) {
            duplicateScanReport.topFolders.take(6).forEach { folder ->
              MetricKeyValueRow("${folder.folderName} (${folder.fileCount})", formatBytesReadable(folder.totalBytes))
            }
          }
        }
      }

      if (duplicateScanReport.duplicateGroups.isNotEmpty()) {
        CalmGroupDivider()
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = NextToolsSpacing.cardHorizontal, vertical = 10.dp)) {
          ExpandableTechnicalSection(
            toggleTitle =
              "Archivos duplicados (${duplicateScanReport.duplicateGroups.size} grupos • " +
                "${formatBytesReadable(duplicateScanReport.totalWastedBytes)})",
            initialExpanded = false,
          ) {
            duplicateScanReport.duplicateGroups.take(6).forEach { group ->
              Text(
                text =
                  "${group.files.size} copias exactas • ${formatBytesReadable(group.fileSizeBytes)} c/u (${group.sha256Short})",
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
              )
              group.files.drop(1).take(2).forEach { dup ->
                Row(
                  modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  Text(
                    text = dup.displayName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                  )
                  TactileTextButton(
                    onClick = { onDeleteStorageCandidate(dup) },
                    hapticType = TactileFeedbackType.REJECT,
                  ) { Text("Borrar copia") }
                }
              }
              HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
            }
          }
        }
      }

      if (storageCleanReport.candidates.isNotEmpty()) {
        CalmGroupDivider()
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = NextToolsSpacing.cardHorizontal, vertical = 10.dp)) {
          ExpandableTechnicalSection(
            toggleTitle =
              "Archivos sugeridos para limpiar (${storageCleanReport.candidates.size} • " +
                "${formatBytesReadable(storageCleanReport.totalReclaimableBytes)})",
            initialExpanded = false,
          ) {
            storageCleanReport.candidates.take(10).forEach { item ->
              val categoryColor =
                if (item.category == StorageCleanCategory.APK_OBSOLETO || item.category == StorageCleanCategory.TEMPORAL) {
                  nextToolsSemanticColors().success
                } else {
                  MaterialTheme.colorScheme.onSurfaceVariant
                }
              Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Text(
                  text = "${item.displayName} • ${item.category.label} (${formatBytesReadable(item.sizeBytes)})",
                  style = MaterialTheme.typography.bodySmall,
                  color = categoryColor,
                  maxLines = 2,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.weight(1f),
                )
                TactileTextButton(
                  onClick = { onDeleteStorageCandidate(item) },
                  enabled = !storageCleanReport.isDeleting,
                  hapticType = TactileFeedbackType.REJECT,
                ) { Text("Borrar") }
              }
            }
          }
        }
      }
    }
  }
}
