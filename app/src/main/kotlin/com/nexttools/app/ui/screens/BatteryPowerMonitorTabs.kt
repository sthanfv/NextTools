package com.nexttools.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexttools.app.data.hardware.BatteryHistorySample
import com.nexttools.app.domain.insights.HumanFriendlyLabels
import com.nexttools.app.domain.model.HardwareSnapshot
import com.nexttools.app.domain.model.PowerConsumptionReport
import com.nexttools.app.domain.model.PowerDrainSeverity
import com.nexttools.app.ui.components.AdaptiveActionRow
import com.nexttools.app.ui.components.BatteryHistoryTrendCard
import com.nexttools.app.ui.components.BentoGlassTile
import com.nexttools.app.ui.components.CompactButtonPadding
import com.nexttools.app.ui.components.EqualHeightBentoRow
import com.nexttools.app.ui.components.GlassCard
import com.nexttools.app.ui.components.LiveSparklineCanvas
import com.nexttools.app.ui.components.TactileButton
import com.nexttools.app.ui.components.TactileFilledTonalButton
import com.nexttools.app.ui.components.TactileOutlinedButton
import com.nexttools.app.ui.theme.nextToolsSemanticColors
import java.util.Locale
import kotlin.math.abs

/**
 * Pestaña 0 del Monitor de Energía: veredicto instantáneo, cuadrícula Bento 2×2 de reposo/consumo/procesador,
 * gráficas en vivo y recomendaciones prácticas en español cotidiano.
 */
internal fun LazyListScope.powerMonitorOverviewItems(
  isTablet: Boolean,
  snapshot: HardwareSnapshot,
  report: PowerConsumptionReport,
  batteryPowerHistory: List<Float>,
  batteryTempHistory: List<Float>,
  cpuLoadHistory: List<Float>,
  batteryHistorySamples: List<BatteryHistorySample> = emptyList(),
  onRunAudit: () -> Unit,
  onRecordBatterySampleNow: () -> Unit = {},
  onOpenBatterySaverSettings: () -> Unit,
  onGoToBackgroundTab: () -> Unit,
  onGoToCpuTab: () -> Unit = {},
) {
  item(key = "power_overview_hero", contentType = "power_hero") {
    PowerOverviewHeroCard(
      snapshot = snapshot,
      report = report,
      onRunAudit = onRunAudit,
      onOpenBatterySaverSettings = onOpenBatterySaverSettings,
    )
  }

  val deepSleepMain = "${report.deepSleepStats.deepSleepPercent}%"
  val deepSleepNote = HumanFriendlyLabels.describeDeepSleepVerdict(report.deepSleepStats.deepSleepPercent)
  val powerMain =
    if (snapshot.batteryPowerWatts >= 0.2f) {
      String.format(Locale.getDefault(), "%.1f W", snapshot.batteryPowerWatts)
    } else "${abs(snapshot.batteryCurrentMa)} mA"
  val powerNote =
    if (snapshot.batteryCharging) "Cargando • ${abs(snapshot.batteryCurrentMa)} mA"
    else "Gasto actual • ${abs(snapshot.batteryCurrentMa)} mA"
  val cpuMain = "${snapshot.estimatedCpuLoadPercent.toInt()}%"
  val cpuNote = HumanFriendlyLabels.describeCpuLoadVerdict(snapshot.estimatedCpuLoadPercent)
  val bgMain = if (report.wakeupItems.isEmpty()) "Tranquilo" else "${report.wakeupItems.size} apps"
  val bgNote =
    when {
      report.activeWakelocksCount > 0 -> "${report.activeWakelocksCount} impiden reposo ahora"
      report.wakeupItems.isNotEmpty() -> "Toca Segundo plano para revisar"
      else -> "Sin bloqueos activos"
    }

  val onPowerTileTap = { if (!report.isAuditing) onRunAudit() }

  if (isTablet) {
    item(key = "power_overview_bento_tablet", contentType = "bento_row") {
      EqualHeightBentoRow {
        BentoGlassTile("Reposo profundo", deepSleepMain, deepSleepNote, Modifier.weight(1f), onClick = onGoToBackgroundTab)
        BentoGlassTile("Consumo actual", powerMain, powerNote, Modifier.weight(1f), onClick = onPowerTileTap)
        BentoGlassTile("Procesador", cpuMain, cpuNote, Modifier.weight(1f), onClick = onGoToCpuTab)
        BentoGlassTile("Apps en 2º plano", bgMain, bgNote, Modifier.weight(1f), onClick = onGoToBackgroundTab)
      }
    }
  } else {
    item(key = "power_overview_bento_1", contentType = "bento_row") {
      EqualHeightBentoRow {
        BentoGlassTile("Reposo profundo", deepSleepMain, deepSleepNote, Modifier.weight(1f), onClick = onGoToBackgroundTab)
        BentoGlassTile("Consumo actual", powerMain, powerNote, Modifier.weight(1f), onClick = onPowerTileTap)
      }
    }
    item(key = "power_overview_bento_2", contentType = "bento_row") {
      EqualHeightBentoRow {
        BentoGlassTile("Procesador", cpuMain, cpuNote, Modifier.weight(1f), onClick = onGoToCpuTab)
        BentoGlassTile("Apps en 2º plano", bgMain, bgNote, Modifier.weight(1f), onClick = onGoToBackgroundTab)
      }
    }
  }

  if (batteryPowerHistory.size >= 2 || cpuLoadHistory.size >= 2 || batteryTempHistory.size >= 2) {
    item(key = "power_overview_trends", contentType = "sparkline_card") {
      GlassCard(
        title = "Tendencia en tiempo real",
        subtitle = "Evolución reciente de potencia, procesador y temperatura",
      ) {
        val semantic = nextToolsSemanticColors()
        if (batteryPowerHistory.size >= 2) {
          LiveSparklineCanvas(
            label = if (snapshot.batteryCharging) "Potencia de carga" else "Consumo eléctrico",
            samples = batteryPowerHistory,
            unit = "W",
            lineColor = semantic.accentCyan,
            minBound = 0f,
          )
          Spacer(modifier = Modifier.height(12.dp))
        }
        if (cpuLoadHistory.size >= 2) {
          LiveSparklineCanvas(
            label = "Uso del procesador",
            samples = cpuLoadHistory,
            unit = "%",
            lineColor = semantic.accentIndigo,
            minBound = 0f,
            maxBound = 100f,
          )
          Spacer(modifier = Modifier.height(12.dp))
        }
        if (batteryTempHistory.size >= 2) {
          LiveSparklineCanvas(
            label = "Temperatura de batería",
            samples = batteryTempHistory,
            unit = "°C",
            lineColor = semantic.warning,
            minBound = 20f,
            maxBound = 48f,
          )
        }
      }
    }
  }

  item(key = "power_overview_history_7_30", contentType = "battery_history_trend_card") {
    BatteryHistoryTrendCard(
      samples = batteryHistorySamples,
      onRecordNow = onRecordBatterySampleNow,
    )
  }

  item(key = "power_overview_tips", contentType = "tips_card") {
    GlassCard(
      title = "Consejos para alargar tu batería",
      subtitle = report.auditStatusNote,
    ) {
      val tips =
        report.recommendations.ifEmpty {
          listOf("Toca Auditar ahora para obtener consejos adaptados al uso real de tu teléfono.")
        }
      tips.forEach { tip ->
        Text(
          text = "• $tip",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.height(6.dp))
      }
      if (report.wakeupItems.isNotEmpty()) {
        Spacer(modifier = Modifier.height(6.dp))
        TactileFilledTonalButton(
          onClick = onGoToBackgroundTab,
          modifier = Modifier.fillMaxWidth(),
          contentPadding = CompactButtonPadding,
        ) {
          Text(
            text = "Ver apps en segundo plano (${report.wakeupItems.size})",
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }
  }
}

@Composable
private fun PowerOverviewHeroCard(
  snapshot: HardwareSnapshot,
  report: PowerConsumptionReport,
  onRunAudit: () -> Unit,
  onOpenBatterySaverSettings: () -> Unit,
) {
  val severityColor = powerSeverityColor(report.drainSeverity)
  GlassCard {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = "${snapshot.batteryPercent}% de carga",
          style = MaterialTheme.typography.headlineSmall,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.height(4.dp))
        val locale = LocalLocale.current.platformLocale
        Text(
          text =
            buildString {
              append(String.format(locale, "%.1f °C", snapshot.batteryTempCelsius))
              if (snapshot.batteryEtaLabel.isNotBlank()) append(" • ${snapshot.batteryEtaLabel}")
            },
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      }
      Surface(
        shape = MaterialTheme.shapes.small,
        color = severityColor.copy(alpha = 0.14f),
        contentColor = severityColor,
      ) {
        Text(
          text = report.drainSeverity.label,
          style = MaterialTheme.typography.labelMedium,
          color = severityColor,
          fontWeight = FontWeight.SemiBold,
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
        )
      }
    }

    Spacer(modifier = Modifier.height(14.dp))
    AdaptiveActionRow(
      primary = { mod ->
        TactileButton(
          onClick = onRunAudit,
          enabled = !report.isAuditing,
          modifier = mod,
          contentPadding = CompactButtonPadding,
        ) {
          Text(
            text = if (report.isAuditing) "Auditando..." else "Auditar ahora",
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
          )
        }
      },
      secondary = { mod ->
        TactileOutlinedButton(
          onClick = onOpenBatterySaverSettings,
          modifier = mod,
          contentPadding = CompactButtonPadding,
        ) {
          Text(
            text = "Ahorro Android",
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
          )
        }
      },
    )
  }
}

@Composable
internal fun powerSeverityColor(severity: PowerDrainSeverity): Color =
  when (severity) {
    PowerDrainSeverity.NORMAL -> MaterialTheme.colorScheme.primary
    PowerDrainSeverity.MODERADO -> nextToolsSemanticColors().warning
    PowerDrainSeverity.ALTO -> MaterialTheme.colorScheme.error
  }
