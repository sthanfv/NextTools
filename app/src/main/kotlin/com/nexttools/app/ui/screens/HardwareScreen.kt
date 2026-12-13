package com.nexttools.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nexttools.app.domain.insights.HumanInsightsEngine
import com.nexttools.app.domain.model.HardwareSnapshot
import com.nexttools.app.ui.components.BentoGlassTile
import com.nexttools.app.ui.components.ExpandableTechnicalSection
import com.nexttools.app.ui.components.GlassCard
import com.nexttools.app.ui.components.HealthScoreRing
import com.nexttools.app.ui.components.LabeledProgressMeter
import com.nexttools.app.ui.components.LiquidGlassBackground
import com.nexttools.app.ui.components.MetricKeyValueRow
import com.nexttools.app.ui.components.formatBytesReadable
import com.nexttools.app.ui.theme.NextToolsTheme
import java.util.Locale

/**
 * Pestaña 1 (Mi Equipo): Resumen de bienestar estilo HyperOS / iOS Liquid Glass con mosaicos Bento
 * y secciones desplegables para usuarios expertos.
 */
@Composable
fun HardwareScreen(
  snapshot: HardwareSnapshot,
  onSaveSnapshotClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val summary = remember(snapshot) { HumanInsightsEngine.evaluateDevice(snapshot) }

  LazyColumn(
    modifier = modifier.fillMaxSize(),
    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    // Tarjeta Hero de Salud General (Prueba de los 2 segundos)
    item {
      GlassCard {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          HealthScoreRing(score = summary.score, mood = summary.mood)
          Spacer(modifier = Modifier.width(16.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "${snapshot.deviceManufacturer} ${snapshot.deviceModel}".trim().ifEmpty { "Mi Teléfono" },
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.primary,
              fontWeight = FontWeight.SemiBold,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
              text = summary.headline,
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.Bold,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
              text = summary.subtitle,
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
        Spacer(modifier = Modifier.height(14.dp))
        Button(onClick = onSaveSnapshotClick, modifier = Modifier.fillMaxWidth()) {
          Text("Guardar Revisión en mi Historial")
        }
      }
    }

    // Cuadrícula Bento (2x2) fácil de entender de un vistazo
    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        BentoGlassTile(
          label = "Batería",
          mainValue = "${snapshot.batteryPercent}%",
          humanNote = summary.batteryBadge,
          modifier = Modifier.weight(1f),
        )
        BentoGlassTile(
          label = "Temperatura",
          mainValue = String.format(Locale.getDefault(), "%.1f °C", snapshot.batteryTempCelsius),
          humanNote =
            if (snapshot.batteryTempCelsius < 38f) "Fresca y segura" else "Templada en uso",
          modifier = Modifier.weight(1f),
        )
      }
    }

    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        BentoGlassTile(
          label = "Memoria Ágil",
          mainValue = String.format(Locale.getDefault(), "%.0f%% en uso", snapshot.ramUsagePercent),
          humanNote = summary.memoryBadge,
          modifier = Modifier.weight(1f),
        )
        BentoGlassTile(
          label = "Espacio Libre",
          mainValue = formatBytesReadable(snapshot.internalFreeBytes),
          humanNote =
            if (snapshot.internalUsagePercent < 85f) "De sobra para fotos y apps" else "Conviene liberar",
          modifier = Modifier.weight(1f),
        )
      }
    }

    // Almacenamiento y Memoria con barras suaves amigables
    item {
      GlassCard(
        title = "Capacidad y Rendimiento",
        subtitle = "Cómo está repartido el espacio y la agilidad de tu teléfono",
      ) {
        LabeledProgressMeter(
          label = "Espacio ocupado en el teléfono",
          detailText =
            "${formatBytesReadable(snapshot.internalUsedBytes)} de ${formatBytesReadable(snapshot.internalTotalBytes)}",
          percent = snapshot.internalUsagePercent,
        )
        Spacer(modifier = Modifier.height(6.dp))
        LabeledProgressMeter(
          label = "Memoria de trabajo (multitarea)",
          detailText = "${snapshot.availableRamMb} MB libres ahora",
          percent = snapshot.ramUsagePercent,
        )
        Spacer(modifier = Modifier.height(6.dp))
        LabeledProgressMeter(
          label = "Esfuerzo actual del procesador",
          detailText = summary.cpuBadge,
          percent = snapshot.estimatedCpuLoadPercent,
        )

        Spacer(modifier = Modifier.height(12.dp))

        // Revelación Progresiva: Todo el poder técnico oculto a un toque
        ExpandableTechnicalSection(toggleTitle = "Ver datos técnicos (Núcleos, Voltaje, Chip)") {
          MetricKeyValueRow("Sistema Android", "${snapshot.androidVersion} (API ${snapshot.sdkInt})")
          MetricKeyValueRow("Parche de Seguridad", snapshot.securityPatch)
          MetricKeyValueRow("Procesador (SoC)", snapshot.socHardware)
          MetricKeyValueRow("Arquitectura", snapshot.supportedAbis)
          MetricKeyValueRow("Gobernador CPU", snapshot.governor)
          MetricKeyValueRow("Voltaje / Corriente Batería", "${snapshot.batteryVoltageMv} mV • ${snapshot.batteryCurrentMa} mA")
          MetricKeyValueRow("Salud / Tecnología Batería", "${snapshot.batteryHealth} (${snapshot.batteryTechnology})")
          if (snapshot.swapTotalMb > 0L) {
            MetricKeyValueRow(
              "Memoria Virtual (Swap/ZRAM)",
              "${snapshot.swapTotalMb - snapshot.swapFreeMb} / ${snapshot.swapTotalMb} MB",
            )
          }

          Spacer(modifier = Modifier.height(8.dp))
          HorizontalDivider()
          Spacer(modifier = Modifier.height(8.dp))

          snapshot.coreFrequenciesMhz.forEachIndexed { idx, curMhz ->
            val maxMhz = snapshot.coreMaxFrequenciesMhz.getOrElse(idx) { 0L }
            val freqText =
              if (curMhz > 0L && maxMhz > 0L) "$curMhz / $maxMhz MHz"
              else if (curMhz > 0L) "$curMhz MHz"
              else "En ahorro de energía"
            MetricKeyValueRow(label = "Núcleo CPU #${idx + 1}", value = freqText)
          }
        }
      }
    }
  }
}

@Preview(showBackground = true)
@Composable
private fun HardwareScreenPreview() {
  NextToolsTheme(dynamicColor = false) {
    LiquidGlassBackground {
      HardwareScreen(
        snapshot =
          HardwareSnapshot(
            deviceManufacturer = "Xiaomi",
            deviceModel = "M2101K6R",
            androidVersion = "17",
            sdkInt = 37,
            securityPatch = "2026-12-01",
            socHardware = "QTI SM7150",
            supportedAbis = "arm64-v8a",
            totalCores = 8,
            governor = "schedutil",
            coreFrequenciesMhz = listOf(1804, 1804, 576, 576),
            coreMaxFrequenciesMhz = listOf(1804, 1804, 1804, 1804),
            estimatedCpuLoadPercent = 32f,
            totalRamMb = 7820,
            usedRamMb = 4100,
            availableRamMb = 3720,
            ramUsagePercent = 52f,
            internalTotalBytes = 118_000_000_000L,
            internalUsedBytes = 58_000_000_000L,
            internalFreeBytes = 60_000_000_000L,
            internalUsagePercent = 49f,
            batteryPercent = 84,
            batteryTempCelsius = 35.2f,
            batteryVoltageMv = 4120,
            batteryCurrentMa = -210,
            batteryHealth = "Óptima",
            batteryTechnology = "Li-poly",
          ),
        onSaveSnapshotClick = {},
      )
    }
  }
}
