package com.nexttools.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nexttools.app.domain.model.HardwareSnapshot
import com.nexttools.app.ui.components.LabeledProgressMeter
import com.nexttools.app.ui.components.MetricKeyValueRow
import com.nexttools.app.ui.components.SectionCard
import com.nexttools.app.ui.components.formatBytesReadable
import com.nexttools.app.ui.theme.NextToolsTheme
import java.util.Locale

/**
 * Pantalla del Módulo 1: Identidad de hardware, frecuencias de núcleos CPU, memoria RAM, almacenamiento y energía.
 */
@Composable
fun HardwareScreen(
  snapshot: HardwareSnapshot,
  onSaveSnapshotClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  LazyColumn(
    modifier = modifier.fillMaxSize(),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    item {
      SectionCard(
        title = "${snapshot.deviceManufacturer} ${snapshot.deviceModel}".trim().ifEmpty { "Dispositivo Android" },
        subtitle = "Identificación del sistema y procesador SoC",
      ) {
        MetricKeyValueRow("Versión de Android", "${snapshot.androidVersion} (API ${snapshot.sdkInt})")
        MetricKeyValueRow("Parche de Seguridad", snapshot.securityPatch)
        MetricKeyValueRow("Plataforma / SoC", snapshot.socHardware)
        MetricKeyValueRow("Arquitecturas ABI", snapshot.supportedAbis)
        Spacer(modifier = Modifier.height(8.dp))
        Button(onClick = onSaveSnapshotClick, modifier = Modifier.fillMaxWidth()) {
          Text("Guardar Auditoría Actual en SQLite")
        }
      }
    }

    item {
      SectionCard(
        title = "Telemetría Eléctrica de Batería",
        subtitle = "Lectura física directa desde BatteryManager",
      ) {
        LabeledProgressMeter(
          label = "Nivel de Carga (${snapshot.batteryChargeSource})",
          detailText = "${snapshot.batteryPercent}%",
          percent = snapshot.batteryPercent.toFloat(),
        )
        Spacer(modifier = Modifier.height(8.dp))
        MetricKeyValueRow(
          "Temperatura",
          String.format(Locale.getDefault(), "%.1f °C", snapshot.batteryTempCelsius),
        )
        MetricKeyValueRow("Voltaje Actual", "${snapshot.batteryVoltageMv} mV")
        MetricKeyValueRow("Corriente Instantánea", "${snapshot.batteryCurrentMa} mA")
        MetricKeyValueRow("Salud y Química", "${snapshot.batteryHealth} (${snapshot.batteryTechnology})")
      }
    }

    item {
      SectionCard(
        title = "Procesador (CPU) en Tiempo Real",
        subtitle = "${snapshot.totalCores} núcleos | Gobernador: ${snapshot.governor}",
      ) {
        LabeledProgressMeter(
          label = "Escalado Global de Frecuencia",
          detailText = String.format(Locale.getDefault(), "%.1f%%", snapshot.estimatedCpuLoadPercent),
          percent = snapshot.estimatedCpuLoadPercent,
        )
        Spacer(modifier = Modifier.height(8.dp))
        HorizontalDivider()
        Spacer(modifier = Modifier.height(8.dp))

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
          snapshot.coreFrequenciesMhz.forEachIndexed { idx, curMhz ->
            val maxMhz = snapshot.coreMaxFrequenciesMhz.getOrElse(idx) { 0L }
            val valueText =
              if (curMhz > 0L && maxMhz > 0L) {
                "$curMhz / $maxMhz MHz"
              } else if (curMhz > 0L) {
                "$curMhz MHz"
              } else {
                "En reposo / Protegido"
              }
            MetricKeyValueRow(label = "Núcleo #$idx", value = valueText)
          }
        }
      }
    }

    item {
      SectionCard(
        title = "Memoria RAM y Almacenamiento Interno",
        subtitle = "Particiones reales de ejecución y datos",
      ) {
        LabeledProgressMeter(
          label = "Memoria RAM Activa",
          detailText =
            String.format(
              Locale.getDefault(),
              "%d / %d MB (%.0f%%)",
              snapshot.usedRamMb,
              snapshot.totalRamMb,
              snapshot.ramUsagePercent,
            ),
          percent = snapshot.ramUsagePercent,
        )
        MetricKeyValueRow("RAM Disponible", "${snapshot.availableRamMb} MB")
        if (snapshot.swapTotalMb > 0L) {
          MetricKeyValueRow(
            "Swap / ZRAM",
            "${snapshot.swapTotalMb - snapshot.swapFreeMb} / ${snapshot.swapTotalMb} MB",
          )
        }

        Spacer(modifier = Modifier.height(10.dp))
        HorizontalDivider()
        Spacer(modifier = Modifier.height(10.dp))

        LabeledProgressMeter(
          label = "Almacenamiento Interno (/data)",
          detailText =
            String.format(
              Locale.getDefault(),
              "%s / %s (%.0f%%)",
              formatBytesReadable(snapshot.internalUsedBytes),
              formatBytesReadable(snapshot.internalTotalBytes),
              snapshot.internalUsagePercent,
            ),
          percent = snapshot.internalUsagePercent,
        )
        MetricKeyValueRow("Espacio Libre Real", formatBytesReadable(snapshot.internalFreeBytes))
      }
    }
  }
}

@Preview(showBackground = true)
@Composable
private fun HardwareScreenPreview() {
  NextToolsTheme(dynamicColor = false) {
    HardwareScreen(
      snapshot =
        HardwareSnapshot(
          deviceManufacturer = "Xiaomi",
          deviceModel = "Redmi Note 10 Pro",
          androidVersion = "15",
          sdkInt = 35,
          securityPatch = "2026-11-01",
          socHardware = "Qualcomm SM7150",
          supportedAbis = "arm64-v8a",
          totalCores = 4,
          governor = "schedutil",
          coreFrequenciesMhz = listOf(1804, 1804, 2208, 2304),
          coreMaxFrequenciesMhz = listOf(1804, 1804, 2304, 2304),
          estimatedCpuLoadPercent = 68.5f,
          totalRamMb = 7820,
          usedRamMb = 4210,
          availableRamMb = 3610,
          ramUsagePercent = 53.8f,
          internalTotalBytes = 118_000_000_000L,
          internalUsedBytes = 64_000_000_000L,
          internalFreeBytes = 54_000_000_000L,
          internalUsagePercent = 54.2f,
          batteryPercent = 84,
          batteryChargeSource = "En batería",
          batteryTempCelsius = 31.4f,
          batteryVoltageMv = 4120,
          batteryCurrentMa = -340,
          batteryHealth = "Óptima",
          batteryTechnology = "Li-poly",
        ),
      onSaveSnapshotClick = {},
    )
  }
}
