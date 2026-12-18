package com.nexttools.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexttools.app.domain.model.NetworkDataUsageReport
import com.nexttools.app.ui.components.CollapsibleGlassCard
import com.nexttools.app.ui.components.MetricKeyValueRow
import com.nexttools.app.ui.components.TactileFilledTonalButton
import com.nexttools.app.ui.components.TactileOutlinedButton
import com.nexttools.app.ui.components.formatBytesReadable
import com.nexttools.app.ui.theme.NextToolsSpacing

/**
 * Tarjeta colapsable Nivel 1 (100 % API pública `NetworkStatsManager`, sin Root ni Shizuku):
 * muestra qué aplicaciones consumieron más Wi-Fi y datos móviles en los últimos días.
 */
@Composable
internal fun AppNetworkDataUsageCard(
  report: NetworkDataUsageReport,
  isLoading: Boolean,
  onOpenUsageAccessSettings: () -> Unit,
  onRefreshDataUsage: () -> Unit,
) {
  val totalBytes = report.totalWifiBytes + report.totalMobileBytes
  val badge =
    if (totalBytes > 0L) formatBytesReadable(totalBytes)
    else "${report.periodDays} días"

  CollapsibleGlassCard(
    title = "Consumo de Internet por aplicación",
    subtitle = report.statusMessage,
    summaryBadge = badge,
    initialExpanded = report.topApps.isNotEmpty(),
  ) {
    if (!report.hasUsageAccessPermission) {
      TactileOutlinedButton(
        onClick = onOpenUsageAccessSettings,
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
      ) {
        Text(
          text = "Activar Acceso de Uso en Android",
          style = MaterialTheme.typography.labelLarge,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      Spacer(modifier = Modifier.height(NextToolsSpacing.inlineGap))
    }

    TactileFilledTonalButton(
      onClick = onRefreshDataUsage,
      enabled = !isLoading,
      modifier = Modifier.fillMaxWidth(),
      contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
    ) {
      Text(
        text = if (isLoading) "Consultando consumo..." else "Ver consumo últimos ${report.periodDays} días",
        style = MaterialTheme.typography.labelLarge,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }

    if (report.hasUsageAccessPermission && totalBytes > 0L) {
      Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))
      MetricKeyValueRow("Total usado en Wi-Fi", formatBytesReadable(report.totalWifiBytes))
      MetricKeyValueRow("Total usado en datos móviles", formatBytesReadable(report.totalMobileBytes))
    }

    if (report.topApps.isNotEmpty()) {
      Spacer(modifier = Modifier.height(NextToolsSpacing.inlineGap))
      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
      Spacer(modifier = Modifier.height(NextToolsSpacing.inlineGap))
      Text(
        text = "Apps con mayor consumo (${report.periodDays} días)",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      report.topApps.take(8).forEach { app ->
        Row(
          modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(
              text = app.appName,
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = "Wi-Fi ${formatBytesReadable(app.wifiBytes)} • Móvil ${formatBytesReadable(app.mobileBytes)}",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          Text(
            text = formatBytesReadable(app.totalBytes),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
          )
        }
      }
    }
  }
}
