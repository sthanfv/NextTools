package com.nexttools.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexttools.app.domain.insights.HealthMood
import com.nexttools.app.domain.insights.HumanDeviceSummary
import com.nexttools.app.domain.model.DeviceCapabilitiesSnapshot
import com.nexttools.app.domain.model.GovernanceStatus
import com.nexttools.app.domain.model.GovernanceTier
import com.nexttools.app.domain.model.HardwareSnapshot
import com.nexttools.app.domain.model.LocalAlertConfig
import com.nexttools.app.ui.components.AdaptiveActionRow
import com.nexttools.app.ui.components.BentoGlassTile
import com.nexttools.app.ui.components.CollapsibleGlassCard
import com.nexttools.app.ui.components.CompactButtonPadding
import com.nexttools.app.ui.components.EqualHeightBentoRow
import com.nexttools.app.ui.components.GlassCard
import com.nexttools.app.ui.components.HealthScoreRing
import com.nexttools.app.ui.components.LiveSparklineCanvas
import com.nexttools.app.ui.components.MetricKeyValueRow
import com.nexttools.app.ui.components.formatBytesReadable
import java.util.Locale

/**
 * Sub-pestaña 0 de Equipo: Tarjeta principal aireada, mosaicos Bento 2×2
 * y paneles técnicos agrupados en acordeones colapsables Material 3.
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
      GlassCard(title = "Aviso Preventivo") {
        activeAlerts.forEach { msg ->
          Text(
            text = "• $msg",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            fontWeight = FontWeight.SemiBold,
          )
          Spacer(modifier = Modifier.height(6.dp))
        }
      }
    }
  }

  // 1. Tarjeta principal limpia con jerarquía Material 3 (headlineSmall -> bodyMedium -> labelLarge)
  item {
    val tierShort =
      when (governance.activeTier) {
        GovernanceTier.NIVEL_3_ROOT -> "Root activo"
        GovernanceTier.NIVEL_2_SHIZUKU -> "Shizuku listo"
        GovernanceTier.NIVEL_1_ESTANDAR -> "Estándar"
      }
    val thermalShort =
      if (deviceCapabilities.thermalStatus.statusCode == 0) "Térmica óptima"
      else deviceCapabilities.thermalStatus.label
    val statusPhrase =
      when (summary.mood) {
        HealthMood.OPTIMO -> "Fluido y con temperatura estable"
        HealthMood.ATENCION -> "Estable, con recursos exigidos"
        HealthMood.ALERTA -> "Requiere atención térmica o de espacio"
      }

    GlassCard {
      Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        HealthScoreRing(score = summary.score, mood = summary.mood)
        Spacer(modifier = Modifier.width(18.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = friendlyDeviceName,
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Spacer(modifier = Modifier.height(4.dp))
          Text(
            text = statusPhrase,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
          Spacer(modifier = Modifier.height(10.dp))
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
          ) {
            Text(
              text = "$tierShort • $thermalShort",
              style = MaterialTheme.typography.labelMedium,
              color =
                if (deviceCapabilities.thermalStatus.statusCode >= 2) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.primary,
              fontWeight = FontWeight.SemiBold,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            )
          }
        }
      }

      Spacer(modifier = Modifier.height(16.dp))
      val compactFontScale = LocalDensity.current.fontScale >= 1.15f
      if (compactFontScale) {
        Button(
          onClick = onOptimizeMemoryClick,
          enabled = !governance.isExecutingAction,
          modifier = Modifier.fillMaxWidth(),
          contentPadding = CompactButtonPadding,
        ) {
          Text(
            text = if (governance.isExecutingAction) "Limpiando..." else "Limpieza Rápida",
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
          )
        }
        Spacer(modifier = Modifier.height(10.dp))
        AdaptiveActionRow(
          primary = { mod ->
            FilledTonalButton(
              onClick = onOpenHardwareCheck,
              modifier = mod,
              contentPadding = CompactButtonPadding,
            ) {
              Text(
                text = "Chequeo (7)",
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
              )
            }
          },
          secondary = { mod ->
            OutlinedButton(
              onClick = onSaveSnapshotClick,
              modifier = mod,
              contentPadding = CompactButtonPadding,
            ) {
              Text(
                text = "Guardar",
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
              )
            }
          },
        )
      } else {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          Button(
            onClick = onOptimizeMemoryClick,
            enabled = !governance.isExecutingAction,
            modifier = Modifier.weight(1.22f),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 11.dp),
          ) {
            Text(
              text = if (governance.isExecutingAction) "Limpiando..." else "Limpieza Rápida",
              style = MaterialTheme.typography.labelLarge,
              maxLines = 1,
              softWrap = false,
              overflow = TextOverflow.Ellipsis,
            )
          }
          FilledTonalButton(
            onClick = onOpenHardwareCheck,
            modifier = Modifier.weight(1.02f),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 11.dp),
          ) {
            Text(
              text = "Chequeo (7)",
              style = MaterialTheme.typography.labelLarge,
              maxLines = 1,
              softWrap = false,
              overflow = TextOverflow.Ellipsis,
            )
          }
          OutlinedButton(
            onClick = onSaveSnapshotClick,
            modifier = Modifier.weight(0.84f),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 11.dp),
          ) {
            Text(
              text = "Guardar",
              style = MaterialTheme.typography.labelLarge,
              maxLines = 1,
              softWrap = false,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }
    }
  }

  // 2. Cuadrícula Bento 2x2 limpia (cero cifras repetidas)
  val batteryMain = "${snapshot.batteryPercent}%"
  val wattsPart =
    if (snapshot.batteryPowerWatts >= 0.4f) {
      String.format(Locale.getDefault(), "%.1f W", snapshot.batteryPowerWatts)
    } else snapshot.batteryChargeSource
  val batteryNote =
    if (snapshot.batteryEtaLabel.isNotBlank()) "${snapshot.batteryEtaLabel} • $wattsPart"
    else "${snapshot.batteryChargeSource} • $wattsPart"

  val tempMain = String.format(Locale.getDefault(), "%.1f °C", snapshot.batteryTempCelsius)
  val cpuAndTempNote =
    String.format(
      Locale.getDefault(),
      "CPU %.0f%% • %s",
      snapshot.estimatedCpuLoadPercent,
      snapshot.governor.ifBlank { "auto" },
    )

  val ramMain =
    if (snapshot.totalRamMb > 0L) {
      String.format(Locale.getDefault(), "%.1f / %.1f GB", snapshot.usedRamMb / 1024f, snapshot.totalRamMb / 1024f)
    } else String.format(Locale.getDefault(), "%.0f%%", snapshot.ramUsagePercent)
  val ramNote =
    String.format(Locale.getDefault(), "%.0f%% en uso • %d MB libres", snapshot.ramUsagePercent, snapshot.availableRamMb)

  val storageMain = formatBytesReadable(snapshot.internalFreeBytes)
  val storageNote =
    String.format(
      Locale.getDefault(),
      "%.0f%% ocupado de %s",
      snapshot.internalUsagePercent,
      formatBytesReadable(snapshot.internalTotalBytes),
    )

  if (isTablet) {
    item {
      EqualHeightBentoRow {
        BentoGlassTile("Batería", batteryMain, batteryNote, Modifier.weight(1f))
        BentoGlassTile("Térmica y CPU", tempMain, cpuAndTempNote, Modifier.weight(1f))
        BentoGlassTile("Memoria RAM", ramMain, ramNote, Modifier.weight(1f))
        BentoGlassTile("Espacio Libre", storageMain, storageNote, Modifier.weight(1f))
      }
    }
  } else {
    item {
      EqualHeightBentoRow {
        BentoGlassTile("Batería", batteryMain, batteryNote, Modifier.weight(1f))
        BentoGlassTile("Térmica y CPU", tempMain, cpuAndTempNote, Modifier.weight(1f))
      }
    }
    item {
      EqualHeightBentoRow {
        BentoGlassTile("Memoria RAM", ramMain, ramNote, Modifier.weight(1f))
        BentoGlassTile("Espacio Libre", storageMain, storageNote, Modifier.weight(1f))
      }
    }
  }

  // 3. Salud de Batería esencial
  item {
    GlassCard(title = "Salud de Batería") {
      val capacityValue =
        when {
          snapshot.batteryEstimatedFullMah > 0 &&
            snapshot.batteryDesignCapacityMah > 0 &&
            snapshot.batteryEstimatedFullMah != snapshot.batteryDesignCapacityMah -> {
            val healthPct =
              ((snapshot.batteryEstimatedFullMah.toFloat() / snapshot.batteryDesignCapacityMah.toFloat()) * 100f)
                .toInt()
                .coerceIn(50, 105)
            "~${snapshot.batteryEstimatedFullMah} / ${snapshot.batteryDesignCapacityMah} mAh ($healthPct%)"
          }
          snapshot.batteryDesignCapacityMah > 0 -> "${snapshot.batteryDesignCapacityMah} mAh (nominal)"
          snapshot.batteryEstimatedFullMah > 0 -> "~${snapshot.batteryEstimatedFullMah} mAh"
          else -> "No reportada por kernel"
        }
      MetricKeyValueRow("Capacidad", capacityValue)

      val healthAndCycles =
        if (snapshot.batteryCycleCount != null) {
          "${snapshot.batteryHealth} • ${snapshot.batteryCycleCount} ciclos (${snapshot.batteryTechnology})"
        } else {
          "${snapshot.batteryHealth} (${snapshot.batteryTechnology})"
        }
      MetricKeyValueRow("Estado físico", healthAndCycles)

      val electricalInfo =
        buildString {
          snapshot.batteryRatePercentPerHour?.let {
            append(String.format(Locale.getDefault(), "%+.1f %%/h • ", it))
          }
          append("${snapshot.batteryVoltageMv} mV")
        }
      MetricKeyValueRow("Flujo eléctrico", electricalInfo)
    }
  }

  // 4. Acordeón independiente: Gráficas en vivo (Watts y °C)
  if (batteryTempHistory.size >= 2 || batteryPowerHistory.size >= 2) {
    item {
      CollapsibleGlassCard(
        title = "Gráficas en vivo",
        subtitle = "Evolución de potencia eléctrica y temperatura",
        summaryBadge = tempMain,
        initialExpanded = false,
      ) {
        LiveSparklineCanvas(
          label = if (snapshot.batteryCharging) "Potencia de Carga" else "Consumo Instantáneo",
          samples = batteryPowerHistory,
          unit = "W",
          lineColor = Color(0xFF22D3EE),
          minBound = 0f,
        )
        Spacer(modifier = Modifier.height(12.dp))
        LiveSparklineCanvas(
          label = "Temperatura Batería",
          samples = batteryTempHistory,
          unit = "°C",
          lineColor = Color(0xFFF59E0B),
          minBound = 20f,
          maxBound = 48f,
        )
      }
    }
  }

  // 5. Acordeón independiente: Apariencia Material 3, alertas y notificaciones
  item {
    CollapsibleGlassCard(
      title = "Apariencia y alertas",
      subtitle = "Tema Claro/Oscuro, colores Material 3 y avisos",
      summaryBadge = alertConfig.themePreference.label,
      initialExpanded = false,
    ) {
      HealthAlertsAndAppearanceSection(
        snapshot = snapshot,
        alertConfig = alertConfig,
        onUpdateAlertConfig = onUpdateAlertConfig,
      )
    }
  }
}
