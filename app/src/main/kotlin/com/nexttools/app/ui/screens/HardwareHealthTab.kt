package com.nexttools.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nexttools.app.domain.insights.HumanDeviceSummary
import com.nexttools.app.domain.model.DeviceCapabilitiesSnapshot
import com.nexttools.app.domain.model.GovernanceStatus
import com.nexttools.app.domain.model.HardwareSnapshot
import com.nexttools.app.domain.model.LocalAlertConfig
import com.nexttools.app.ui.components.BentoGlassTile
import com.nexttools.app.ui.components.EqualHeightBentoRow
import com.nexttools.app.ui.components.ExpandableTechnicalSection
import com.nexttools.app.ui.components.GlassCard
import com.nexttools.app.ui.components.HealthScoreRing
import com.nexttools.app.ui.components.LabeledProgressMeter
import com.nexttools.app.ui.components.LiveSparklineCanvas
import com.nexttools.app.ui.components.MetricKeyValueRow
import com.nexttools.app.ui.components.formatBytesReadable
import java.util.Locale

/**
 * Sub-pestaña 0 de Mi Equipo: Salud general, estado térmico oficial, Bento, batería profunda y alertas.
 */
fun LazyListScope.hardwareHealthItems(
  isTablet: Boolean,
  friendlyDeviceName: String,
  snapshot: HardwareSnapshot,
  summary: HumanDeviceSummary,
  activeAlerts: List<String>,
  governance: GovernanceStatus,
  deviceCapabilities: DeviceCapabilitiesSnapshot,
  batteryTempHistory: List<Float>,
  batteryPowerHistory: List<Float>,
  alertConfig: LocalAlertConfig,
  onOptimizeMemoryClick: () -> Unit,
  onSaveSnapshotClick: () -> Unit,
  onOpenHardwareCheck: () -> Unit,
  onUpdateAlertConfig: (LocalAlertConfig) -> Unit,
) {
  if (activeAlerts.isNotEmpty()) {
    item {
      GlassCard(
        title = "Aviso Preventivo Local",
        subtitle = "Umbrales configurados por ti en este equipo",
      ) {
        activeAlerts.forEach { msg ->
          Text(
            text = "• $msg",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            fontWeight = FontWeight.SemiBold,
          )
          Spacer(modifier = Modifier.height(4.dp))
        }
      }
    }
  }

  item {
    GlassCard {
      Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        HealthScoreRing(score = summary.score, mood = summary.mood)
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = friendlyDeviceName,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold,
          )
          Spacer(modifier = Modifier.height(2.dp))
          Text(
            text = summary.headline,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
          )
          Spacer(modifier = Modifier.height(2.dp))
          Text(
            text = governance.activeTier.title,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Text(
            text = "Térmica: ${deviceCapabilities.thermalStatus.label}",
            style = MaterialTheme.typography.labelMedium,
            color =
              if (deviceCapabilities.thermalStatus.statusCode >= 2) MaterialTheme.colorScheme.error
              else MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      Spacer(modifier = Modifier.height(12.dp))
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
          onClick = onOptimizeMemoryClick,
          enabled = !governance.isExecutingAction,
          modifier = Modifier.weight(1.3f),
        ) {
          Text(if (governance.isExecutingAction) "Limpiando..." else "Limpiar RAM/Caché")
        }
        FilledTonalButton(onClick = onSaveSnapshotClick, modifier = Modifier.weight(1f)) {
          Text("Guardar")
        }
      }

      Spacer(modifier = Modifier.height(8.dp))
      OutlinedButton(onClick = onOpenHardwareCheck, modifier = Modifier.fillMaxWidth()) {
        Text("Chequeo Técnico Completo (7 pruebas)")
      }
    }
  }

  val ramFreeText = "${snapshot.availableRamMb} MB libres de ${snapshot.totalRamMb} MB"
  val storagePctText =
    String.format(
      Locale.getDefault(),
      "%.0f%% usado de %s",
      snapshot.internalUsagePercent,
      formatBytesReadable(snapshot.internalTotalBytes),
    )
  val batteryMainText =
    if (snapshot.batteryPowerWatts >= 0.5f) {
      String.format(Locale.getDefault(), "%d%% • %.1fW", snapshot.batteryPercent, snapshot.batteryPowerWatts)
    } else "${snapshot.batteryPercent}%"
  val batterySubNote =
    if (snapshot.batteryEtaLabel.isNotBlank()) "${snapshot.batteryEtaLabel} • ${summary.batteryBadge}"
    else summary.batteryBadge

  if (isTablet) {
    item {
      EqualHeightBentoRow {
        BentoGlassTile("Batería y Potencia", batteryMainText, batterySubNote, Modifier.weight(1f))
        BentoGlassTile(
          "Temperatura",
          String.format(Locale.getDefault(), "%.1f °C", snapshot.batteryTempCelsius),
          if (snapshot.batteryTempCelsius < 38f) "Fresca" else "Templada",
          Modifier.weight(1f),
        )
        BentoGlassTile(
          "Memoria RAM",
          String.format(Locale.getDefault(), "%.0f%% usada", snapshot.ramUsagePercent),
          ramFreeText,
          Modifier.weight(1f),
        )
        BentoGlassTile(
          "Espacio Libre",
          formatBytesReadable(snapshot.internalFreeBytes),
          storagePctText,
          Modifier.weight(1f),
        )
      }
    }
  } else {
    item {
      EqualHeightBentoRow {
        BentoGlassTile("Batería y Potencia", batteryMainText, batterySubNote, Modifier.weight(1f))
        BentoGlassTile(
          "Temperatura",
          String.format(Locale.getDefault(), "%.1f °C", snapshot.batteryTempCelsius),
          if (snapshot.batteryTempCelsius < 38f) "Fresca y normal" else "Templada en uso",
          Modifier.weight(1f),
        )
      }
    }
    item {
      EqualHeightBentoRow {
        BentoGlassTile(
          "Memoria RAM",
          String.format(Locale.getDefault(), "%.0f%% usada", snapshot.ramUsagePercent),
          ramFreeText,
          Modifier.weight(1f),
        )
        BentoGlassTile(
          "Espacio Libre",
          formatBytesReadable(snapshot.internalFreeBytes),
          storagePctText,
          Modifier.weight(1f),
        )
      }
    }
  }

  item {
    GlassCard(title = "Uso de Recursos y Procesador") {
      LabeledProgressMeter(
        label = "Almacenamiento ocupado",
        detailText =
          String.format(
            Locale.getDefault(),
            "%.0f%% (%s libres)",
            snapshot.internalUsagePercent,
            formatBytesReadable(snapshot.internalFreeBytes),
          ),
        percent = snapshot.internalUsagePercent,
      )
      LabeledProgressMeter(
        label = "Memoria RAM ocupada",
        detailText =
          String.format(
            Locale.getDefault(),
            "%.0f%% (%d MB libres)",
            snapshot.ramUsagePercent,
            snapshot.availableRamMb,
          ),
        percent = snapshot.ramUsagePercent,
      )
      LabeledProgressMeter(
        label = "Carga del procesador",
        detailText =
          String.format(Locale.getDefault(), "%.0f%% (%s)", snapshot.estimatedCpuLoadPercent, snapshot.governor),
        percent = snapshot.estimatedCpuLoadPercent,
      )
    }
  }

  item {
    GlassCard(
      title = "Salud de Batería y Monitor en Vivo",
      subtitle = "Capacidad estimada, ritmo real y alertas térmicas locales",
    ) {
      if (snapshot.batteryEstimatedFullMah > 0) {
        MetricKeyValueRow(
          "Capacidad estimada (100%)",
          "~${snapshot.batteryEstimatedFullMah} mAh (${snapshot.batteryChargeCounterMah} mAh actuales)",
        )
      }
      if (snapshot.batteryCycleCount != null) {
        MetricKeyValueRow("Ciclos de carga", "${snapshot.batteryCycleCount} ciclos")
      }
      if (snapshot.batteryRatePercentPerHour != null) {
        MetricKeyValueRow(
          if (snapshot.batteryCharging) "Ritmo de carga" else "Ritmo de descarga",
          String.format(
            Locale.getDefault(),
            "%+.1f %%/h%s",
            snapshot.batteryRatePercentPerHour,
            if (snapshot.batteryEtaLabel.isNotBlank()) " • ${snapshot.batteryEtaLabel}" else "",
          ),
        )
      }
      MetricKeyValueRow("Salud reportada", "${snapshot.batteryHealth} (${snapshot.batteryTechnology})")

      if (batteryTempHistory.size >= 2 || batteryPowerHistory.size >= 2) {
        Spacer(modifier = Modifier.height(10.dp))
        LiveSparklineCanvas(
          label = if (snapshot.batteryCharging) "Potencia de Carga" else "Consumo Instantáneo",
          samples = batteryPowerHistory,
          unit = "W",
          lineColor = Color(0xFF00D2FF),
          minBound = 0f,
        )
        Spacer(modifier = Modifier.height(10.dp))
        LiveSparklineCanvas(
          label = "Temperatura Batería",
          samples = batteryTempHistory,
          unit = "°C",
          lineColor = Color(0xFFF59E0B),
          minBound = 20f,
          maxBound = 48f,
        )
      }

      Spacer(modifier = Modifier.height(10.dp))
      ExpandableTechnicalSection(toggleTitle = "Configurar alertas térmicas y de cargador") {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text("Alertas preventivas locales", style = MaterialTheme.typography.bodyMedium)
          Switch(
            checked = alertConfig.alertsEnabled,
            onCheckedChange = { onUpdateAlertConfig(alertConfig.copy(alertsEnabled = it)) },
          )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text("Avisar si supera temperatura:", style = MaterialTheme.typography.labelMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          listOf(39f, 42f, 45f).forEach { temp ->
            FilterChip(
              selected = alertConfig.thermalThresholdCelsius == temp,
              onClick = { onUpdateAlertConfig(alertConfig.copy(thermalThresholdCelsius = temp)) },
              label = { Text("${temp.toInt()} °C") },
            )
          }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text("Avisar si cargador entrega menos de:", style = MaterialTheme.typography.labelMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          listOf(5f, 8f, 15f).forEach { watts ->
            FilterChip(
              selected = alertConfig.minChargerWattsThreshold == watts,
              onClick = { onUpdateAlertConfig(alertConfig.copy(minChargerWattsThreshold = watts)) },
              label = { Text("${watts.toInt()} W") },
            )
          }
        }
      }
    }
  }
}
