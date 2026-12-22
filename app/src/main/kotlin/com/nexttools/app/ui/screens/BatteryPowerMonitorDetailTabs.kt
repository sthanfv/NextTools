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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexttools.app.domain.insights.HumanFriendlyLabels
import com.nexttools.app.domain.model.BackgroundWakeupItem
import com.nexttools.app.domain.model.CpuCoreSnapshot
import com.nexttools.app.domain.model.HardwareSnapshot
import com.nexttools.app.domain.model.PowerConsumptionReport
import com.nexttools.app.ui.components.AdaptiveActionRow
import com.nexttools.app.ui.components.CompactButtonPadding
import com.nexttools.app.ui.components.GlassCard
import com.nexttools.app.ui.components.LabeledProgressMeter
import com.nexttools.app.ui.components.LiveSparklineCanvas
import com.nexttools.app.ui.components.MetricKeyValueRow
import com.nexttools.app.ui.components.TactileButton
import com.nexttools.app.ui.components.TactileFilledTonalButton
import com.nexttools.app.ui.components.TactileFilterChip
import com.nexttools.app.ui.components.TactileOutlinedButton
import com.nexttools.app.ui.theme.NextToolsSpacing
import com.nexttools.app.ui.theme.nextToolsSemanticColors

/**
 * Pestaña 1 del Monitor de Energía: lista filtrable de aplicaciones que mantienen despierto el equipo
 * o registran actividad exigente, con botones seguros para detener o limitar en segundo plano.
 */
@OptIn(ExperimentalLayoutApi::class)
internal fun LazyListScope.powerMonitorBackgroundItems(
  report: PowerConsumptionReport,
  filteredItems: List<BackgroundWakeupItem>,
  selectedFilter: Int,
  shizukuReady: Boolean,
  stoppedPackages: Set<String> = emptySet(),
  restrictedPackages: Set<String> = emptySet(),
  onSelectFilter: (Int) -> Unit,
  onRunAudit: () -> Unit,
  onOpenUsageAccessSettings: () -> Unit,
  onRequestShizukuPermission: () -> Unit,
  onOpenBatteryOptimizationSettings: () -> Unit,
  onStopAppClick: (String) -> Unit,
  onRestrictBackgroundClick: (String) -> Unit,
) {
  item(key = "power_bg_header", contentType = "power_bg_header") {
    GlassCard(
      title = "Actividad que impide el reposo",
      subtitle = report.auditStatusNote,
    ) {
      val modeBadge =
        when {
          report.usedShizukuDeepAudit -> "Modo avanzado activo: bloqueos y despertadores en vivo"
          report.hasUsageAccessPermission -> "Modo estándar activo: actividad de las últimas 24 horas"
          else -> "Concede Acceso de Uso para listar apps activas"
        }
      Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
        contentColor = MaterialTheme.colorScheme.primary,
      ) {
        Text(
          text = modeBadge,
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.primary,
          fontWeight = FontWeight.SemiBold,
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
        )
      }
      Spacer(modifier = Modifier.height(12.dp))
      AdaptiveActionRow(
        primary = { mod ->
          if (!report.hasUsageAccessPermission) {
            TactileButton(
              onClick = onOpenUsageAccessSettings,
              modifier = mod,
              contentPadding = CompactButtonPadding,
            ) {
              Text("Dar acceso de uso", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
          } else {
            TactileButton(
              onClick = onRunAudit,
              enabled = !report.isAuditing,
              modifier = mod,
              contentPadding = CompactButtonPadding,
            ) {
              Text(
                text = if (report.isAuditing) "Auditando..." else "Volver a auditar",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        },
        secondary = { mod ->
          if (!shizukuReady && !report.usedShizukuDeepAudit) {
            TactileOutlinedButton(
              onClick = onRequestShizukuPermission,
              modifier = mod,
              contentPadding = CompactButtonPadding,
            ) {
              Text("Modo avanzado", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
          } else {
            TactileOutlinedButton(
              onClick = onOpenBatteryOptimizationSettings,
              modifier = mod,
              contentPadding = CompactButtonPadding,
            ) {
              Text("Ajustes Android", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
          }
        },
      )
    }
  }

  item(key = "power_bg_filters", contentType = "filter_chips") {
    FlowRow(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(NextToolsSpacing.chipHorizontalGap),
      verticalArrangement = Arrangement.spacedBy(NextToolsSpacing.chipVerticalGap),
    ) {
      TactileFilterChip(
        selected = selectedFilter == 0,
        onClick = { onSelectFilter(0) },
        shape = MaterialTheme.shapes.small,
        label = { Text("Todos (${report.wakeupItems.size})", maxLines = 1) },
      )
      TactileFilterChip(
        selected = selectedFilter == 1,
        onClick = { onSelectFilter(1) },
        shape = MaterialTheme.shapes.small,
        label = { Text("Alto", maxLines = 1) },
      )
      TactileFilterChip(
        selected = selectedFilter == 2,
        onClick = { onSelectFilter(2) },
        shape = MaterialTheme.shapes.small,
        label = { Text("Impiden reposo", maxLines = 1) },
      )
    }
  }

  if (filteredItems.isEmpty()) {
    item(key = "power_bg_empty", contentType = "empty_card") {
      GlassCard(title = "Sin hallazgos para este filtro") {
        Text(
          text =
            if (report.wakeupItems.isEmpty()) {
              "No detectamos aplicaciones impidiendo el reposo del teléfono en este momento."
            } else {
              "Ninguna aplicación coincide con el filtro actual. Prueba tocar Todos."
            },
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  } else {
    items(
      items = filteredItems,
      key = { "${it.packageName}_${it.sourceKind.name}" },
      contentType = { "wakeup_item_card" },
    ) { item ->
      WakeupItemCard(
        item = item,
        isStopped = item.packageName in stoppedPackages,
        isRestricted = item.packageName in restrictedPackages,
        onStopAppClick = { onStopAppClick(item.packageName) },
        onRestrictBackgroundClick = { onRestrictBackgroundClick(item.packageName) },
      )
    }
  }
}

/**
 * Pestaña 2 del Monitor de Energía: esfuerzo global del procesador, modo ahorro y desglose en vivo
 * núcleo por núcleo clasificado por clústeres de Eficiencia, Rendimiento y Principal.
 */
internal fun LazyListScope.powerMonitorCpuItems(
  snapshot: HardwareSnapshot,
  report: PowerConsumptionReport,
  cpuCores: List<CpuCoreSnapshot>,
  cpuLoadHistory: List<Float>,
) {
  item(key = "power_cpu_summary", contentType = "cpu_summary") {
    val cpuPercent = snapshot.estimatedCpuLoadPercent.coerceIn(0f, 100f)
    GlassCard(
      title = "Actividad del procesador",
      subtitle = "Carga estimada y distribución energética en tiempo real",
    ) {
      LabeledProgressMeter(
        label = "Esfuerzo total del procesador",
        detailText = "${cpuPercent.toInt()}% • ${HumanFriendlyLabels.describeCpuLoadVerdict(cpuPercent)}",
        percent = cpuPercent,
      )
      Spacer(modifier = Modifier.height(8.dp))
      MetricKeyValueRow("Ritmo de energía", report.cpuProfileLabel)
      MetricKeyValueRow("Ahorro de batería Android", if (report.isPowerSaveMode) "Activado" else "Desactivado")
      MetricKeyValueRow(
        "Núcleos detectados",
        "${snapshot.totalCores.coerceAtLeast(cpuCores.size)} núcleos físicos",
      )
      if (cpuLoadHistory.size >= 2) {
        Spacer(modifier = Modifier.height(10.dp))
        LiveSparklineCanvas(
          label = "Historial reciente de carga",
          samples = cpuLoadHistory,
          unit = "%",
          lineColor = nextToolsSemanticColors().accentIndigo,
          minBound = 0f,
          maxBound = 100f,
        )
      }
    }
  }

  item(key = "power_cpu_cores", contentType = "cpu_cores") {
    GlassCard(
      title = "Núcleos del procesador",
      subtitle = "Frecuencia en vivo y reparto entre núcleos de ahorro y potencia",
    ) {
      if (cpuCores.isEmpty()) {
        Text(
          text = "Este fabricante restringe la lectura individual por núcleo; seguimos mostrando la carga global.",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      } else {
        cpuCores.forEachIndexed { idx, core ->
          val freqLabel =
            when {
              core.currentMhz > 0L && core.maxMhz > 0L -> "${core.currentMhz} / ${core.maxMhz} MHz"
              core.maxMhz > 0L -> "Máx. ${core.maxMhz} MHz"
              else -> "En reposo"
            }
          LabeledProgressMeter(
            label = "Núcleo ${core.coreIndex + 1} • ${core.clusterLabel}",
            detailText = freqLabel,
            percent = core.usagePercent,
          )
          if (idx < cpuCores.lastIndex) {
            HorizontalDivider(
              modifier = Modifier.padding(vertical = 4.dp),
              color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f),
            )
          }
        }
      }
    }
  }
}

@Composable
private fun WakeupItemCard(
  item: BackgroundWakeupItem,
  isStopped: Boolean = false,
  isRestricted: Boolean = false,
  onStopAppClick: () -> Unit,
  onRestrictBackgroundClick: () -> Unit,
) {
  val isHandled = isStopped || isRestricted
  val accent = if (isHandled) nextToolsSemanticColors().success else powerSeverityColor(item.severity)
  val badgeText =
    when {
      isStopped && isRestricted -> "Optimizada"
      isStopped -> "Detenida"
      isRestricted -> "Limitada"
      else -> item.sourceKind.badgeLabel
    }
  GlassCard(modifier = Modifier.graphicsLayer { alpha = if (isHandled) 0.58f else 1f }) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
        Text(
          text = item.appName,
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = item.countOrDurationLabel,
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.primary,
          fontWeight = FontWeight.SemiBold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      Surface(
        shape = MaterialTheme.shapes.small,
        color = accent.copy(alpha = 0.14f),
        contentColor = accent,
      ) {
        Text(
          text = badgeText,
          style = MaterialTheme.typography.labelSmall,
          color = accent,
          fontWeight = FontWeight.SemiBold,
          modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
      }
    }
    Spacer(modifier = Modifier.height(6.dp))
    Text(
      text =
        if (isHandled) {
          "Ya optimizaste esta app en esta revisión. Vuelve a auditar cuando quieras comprobarla de nuevo."
        } else {
          item.impactSummary
        },
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (item.canRestrictOrStop) {
      Spacer(modifier = Modifier.height(10.dp))
      AdaptiveActionRow(
        primary = { mod ->
          TactileFilledTonalButton(
            onClick = onStopAppClick,
            enabled = !isStopped,
            modifier = mod,
            contentPadding = CompactButtonPadding,
          ) {
            Text(if (isStopped) "Detenida" else "Detener", maxLines = 1, overflow = TextOverflow.Ellipsis)
          }
        },
        secondary = { mod ->
          TactileOutlinedButton(
            onClick = onRestrictBackgroundClick,
            enabled = !isRestricted,
            modifier = mod,
            contentPadding = CompactButtonPadding,
          ) {
            Text(if (isRestricted) "Limitada" else "Limitar 2º plano", maxLines = 1, overflow = TextOverflow.Ellipsis)
          }
        },
      )
    }
  }
}
