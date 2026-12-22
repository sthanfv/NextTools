package com.nexttools.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexttools.app.data.storage.HeavyFileBucket
import com.nexttools.app.data.storage.SafHeavyFilesReport
import com.nexttools.app.domain.model.StorageCleanCandidate
import com.nexttools.app.ui.components.CalmExpandableRow
import com.nexttools.app.ui.components.CalmGroupDivider
import com.nexttools.app.ui.components.CalmGroupedCard
import com.nexttools.app.ui.components.CalmSectionHeader
import com.nexttools.app.ui.components.TactileFeedbackType
import com.nexttools.app.ui.components.TactileFilterChip
import com.nexttools.app.ui.components.TactileTextButton
import com.nexttools.app.ui.components.formatBytesReadable
import com.nexttools.app.ui.theme.NextToolsSpacing

/**
 * Tarjeta Material 3 calma del Radar de Archivos Pesados SAF (>= 20 MB), agrupada por tipo
 * (Videos, APKs, Comprimidos, Documentos, Audio y Otros) con eliminación segura vía SAF.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HardwareHeavyFilesRadarCard(
  report: SafHeavyFilesReport,
  folderLabel: String,
  isDeleting: Boolean,
  onDeleteCandidate: (StorageCleanCandidate) -> Unit,
) {
  if (report.totalHeavyCount == 0) return

  var selectedBucket by remember(report.categories) { mutableStateOf<HeavyFileBucket?>(null) }
  val visibleFiles =
    remember(report.topHeavyFiles, selectedBucket) {
      val list =
        if (selectedBucket == null) report.topHeavyFiles
        else report.topHeavyFiles.filter { it.bucket == selectedBucket }
      list.take(8)
    }

  Column(modifier = Modifier.fillMaxWidth()) {
    CalmSectionHeader(title = "Radar de archivos pesados")
    CalmGroupedCard(
      modifier = Modifier.testTag("saf_heavy_files_radar_card"),
    ) {
    CalmExpandableRow(
      title = "Archivos grandes (≥ 20 MB)",
      subtitle = "${report.totalHeavyCount} archivos en ${folderLabel.ifBlank { "carpeta analizada" }}",
      summaryBadge = formatBytesReadable(report.totalHeavyBytes),
      initialExpanded = false,
      modifier = Modifier.testTag("saf_heavy_files_expand_row"),
    ) {
      report.categories.forEach { cat ->
        val share =
          if (report.totalHeavyBytes > 0L) (cat.totalBytes.toFloat() / report.totalHeavyBytes.toFloat()).coerceIn(0.04f, 1f)
          else 0f
        Row(
          modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "${cat.bucket.label} (${cat.fileCount})",
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(end = 8.dp),
          )
          Text(
            text = formatBytesReadable(cat.totalBytes),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
          )
        }
        LinearProgressIndicator(
          progress = { share },
          modifier = Modifier.fillMaxWidth().height(5.dp),
          strokeCap = StrokeCap.Round,
        )
        Spacer(modifier = Modifier.height(6.dp))
      }

      if (report.categories.size > 1) {
        Spacer(modifier = Modifier.height(4.dp))
        FlowRow(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(NextToolsSpacing.chipHorizontalGap),
          verticalArrangement = Arrangement.spacedBy(NextToolsSpacing.chipVerticalGap),
        ) {
          TactileFilterChip(
            selected = selectedBucket == null,
            onClick = { selectedBucket = null },
            label = { Text("Todos (${report.totalHeavyCount})", maxLines = 1) },
          )
          report.categories.forEach { cat ->
            TactileFilterChip(
              selected = selectedBucket == cat.bucket,
              onClick = { selectedBucket = if (selectedBucket == cat.bucket) null else cat.bucket },
              label = { Text("${cat.bucket.label} (${cat.fileCount})", maxLines = 1) },
            )
          }
        }
      }

      CalmGroupDivider(modifier = Modifier.padding(vertical = NextToolsSpacing.inlineGap))
      visibleFiles.forEach { item ->
        Row(
          modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(
              text = item.candidate.displayName,
              style = MaterialTheme.typography.bodySmall,
              fontWeight = FontWeight.Medium,
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = "${item.bucket.label} • ${formatBytesReadable(item.candidate.sizeBytes)}",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          TactileTextButton(
            onClick = { onDeleteCandidate(item.candidate) },
            enabled = !isDeleting,
            hapticType = TactileFeedbackType.REJECT,
          ) {
            Text("Borrar", maxLines = 1)
          }
          }
        }
      }
    }
  }
}
