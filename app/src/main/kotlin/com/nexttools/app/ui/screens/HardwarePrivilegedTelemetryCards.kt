package com.nexttools.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexttools.app.data.hardware.ShizukuDeepInspectorEngine
import com.nexttools.app.domain.insights.HumanFriendlyLabels
import com.nexttools.app.domain.model.RootDeepTelemetryReport
import com.nexttools.app.domain.model.ShizukuDeepSystemReport
import com.nexttools.app.ui.components.CollapsibleGlassCard
import com.nexttools.app.ui.components.CompactButtonPadding
import com.nexttools.app.ui.components.MetricKeyValueRow
import com.nexttools.app.ui.components.TactileFilledTonalButton
import androidx.compose.ui.platform.LocalLocale
import com.nexttools.app.ui.theme.NextToolsSpacing

/**
 * Monta en Mi Equipo → Salud las tarjetas de telemetría profunda:
 * - Nivel 2 (Shizuku): procesos reales de RAM, CPU y pantalla encendida / drenaje histórico.
 * - Nivel 3 (Root aislado, solo visible en edición Power): mapa térmico interno, desgaste flash
 *   UFS/eMMC, datos eléctricos BMS, GPU en vivo e integridad del núcleo/SELinux.
 */
internal fun LazyListScope.hardwarePrivilegedTelemetryItems(
  shizukuReady: Boolean,
  bindings: DeepTelemetryBindings,
  rootReady: Boolean = false,
) {
  item(key = "shizuku_deep_system_card", contentType = "collapsible_card") {
    ShizukuDeepSystemCard(
      report = bindings.shizukuDeepReport,
      isRunning = bindings.isRunningShizukuDeep,
      shizukuReady = shizukuReady,
      rootReady = rootReady,
      onRunAudit = bindings.onRunShizukuDeepAudit,
    )
  }

  if (bindings.rootDeepTelemetryReport.isPowerBuild) {
    item(key = "root_deep_telemetry_card", contentType = "collapsible_card") {
      RootDeepTelemetryCard(
        report = bindings.rootDeepTelemetryReport,
        isRunning = bindings.isRunningRootDeep,
        onRunAudit = bindings.onRunRootDeepTelemetry,
      )
    }
  }
}

@Composable
private fun ShizukuDeepSystemCard(
  report: ShizukuDeepSystemReport,
  isRunning: Boolean,
  shizukuReady: Boolean,
  rootReady: Boolean = false,
  onRunAudit: () -> Unit,
) {
  val canRunAudit = shizukuReady || rootReady
  val badge =
    report.screenOnTimeMinutes?.let { ShizukuDeepInspectorEngine.formatMinutesHuman(it) }
      ?: when {
        report.availableViaShizuku -> "Leído"
        rootReady && !shizukuReady -> "Root"
        shizukuReady -> "Listo"
        else -> "Shizuku / Root"
      }

  CollapsibleGlassCard(
    title = "Procesos reales de RAM, CPU y pantalla",
    subtitle = report.statusMessage,
    summaryBadge = badge,
    initialExpanded = report.availableViaShizuku,
  ) {
    TactileFilledTonalButton(
      onClick = onRunAudit,
      enabled = canRunAudit && !isRunning,
      modifier = Modifier.fillMaxWidth(),
      contentPadding = CompactButtonPadding,
    ) {
      Text(
        text = if (isRunning) "Analizando procesos..." else "Ver qué apps usan más memoria y CPU",
        style = MaterialTheme.typography.labelLarge,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }

    if (report.availableViaShizuku) {
      val locale = LocalLocale.current.platformLocale
      Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))
      report.screenOnTimeMinutes?.let { mins ->
        MetricKeyValueRow("Pantalla encendida acumulada", ShizukuDeepInspectorEngine.formatMinutesHuman(mins))
      }
      if (report.totalRamMb != null && report.freeRamMb != null) {
        MetricKeyValueRow("Memoria libre / total (sistema)", "${report.freeRamMb} / ${report.totalRamMb} MB")
      }
      report.cpuLoadTotalPercent?.let { cpu ->
        MetricKeyValueRow("Carga total reciente de CPU", String.format(locale, "%.1f %%", cpu))
      }

      if (report.topRamProcesses.isNotEmpty()) {
        SectionDividerLabel("Apps usando más memoria RAM ahora")
        report.topRamProcesses.take(6).forEach { proc ->
          TelemetryPairRow(
            left = cleanProcessLabel(proc.processName),
            right = String.format(locale, "%.0f MB", proc.pssMb),
          )
        }
      }

      if (report.topCpuProcesses.isNotEmpty()) {
        SectionDividerLabel("Apps usando más procesador")
        report.topCpuProcesses.take(5).forEach { proc ->
          TelemetryPairRow(
            left = cleanProcessLabel(proc.processName),
            right = String.format(locale, "%.1f %%", proc.cpuPercent),
          )
        }
      }

      if (report.topBatteryApps.isNotEmpty()) {
        SectionDividerLabel("Mayor gasto estimado de batería")
        report.topBatteryApps.take(5).forEach { app ->
          TelemetryPairRow(
            left = cleanProcessLabel(app.appLabel),
            right = String.format(locale, "%.0f mAh", app.estimatedMah),
          )
        }
      }
    }
  }
}

@Composable
private fun RootDeepTelemetryCard(
  report: RootDeepTelemetryReport,
  isRunning: Boolean,
  onRunAudit: () -> Unit,
) {
  val locale = LocalLocale.current.platformLocale
  val badge =
    report.storageWear.estimatedWearPercent?.let { "Flash $it%" }
      ?: if (report.thermalZones.isNotEmpty()) "${report.thermalZones.size} sensores" else "Root"

  CollapsibleGlassCard(
    title = "Sensores internos, desgaste flash y GPU (Root)",
    subtitle = report.statusMessage,
    summaryBadge = badge,
    initialExpanded = report.rootGranted && (report.thermalZones.isNotEmpty() || report.storageWear.available),
  ) {
    TactileFilledTonalButton(
      onClick = onRunAudit,
      enabled = !isRunning,
      modifier = Modifier.fillMaxWidth(),
      contentPadding = CompactButtonPadding,
    ) {
      Text(
        text = if (isRunning) "Leyendo sensores profundos..." else "Leer sensores internos y desgaste",
        style = MaterialTheme.typography.labelLarge,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }

    if (report.storageWear.available) {
      SectionDividerLabel("Desgaste físico de la memoria interna (UFS/eMMC)")
      MetricKeyValueRow("Desgaste estimado A", report.storageWear.lifeTimeEstALabel)
      MetricKeyValueRow("Desgaste estimado B", report.storageWear.lifeTimeEstBLabel)
      MetricKeyValueRow("Estado general de vida útil", report.storageWear.preEolVerdict)
    }

    if (report.bmsElectrical.available) {
      SectionDividerLabel("Controlador eléctrico de batería (BMS)")
      report.bmsElectrical.cycleCount?.let { MetricKeyValueRow("Ciclos de carga reales", "$it ciclos") }
      report.bmsElectrical.healthPercent?.let { pct ->
        MetricKeyValueRow("Vida real de celda", "$pct % • ${HumanFriendlyLabels.describeBatteryHealthVerdict(pct)}")
      }
      if (report.bmsElectrical.chargeFullMah != null && report.bmsElectrical.chargeFullDesignMah != null) {
        MetricKeyValueRow(
          "Capacidad real / fábrica",
          "${report.bmsElectrical.chargeFullMah} / ${report.bmsElectrical.chargeFullDesignMah} mAh",
        )
      }
      MetricKeyValueRow("Tipo de carga USB", report.bmsElectrical.usbChargeType)
      if (report.bmsElectrical.maxVoltageMv != null && report.bmsElectrical.maxCurrentMa != null) {
        MetricKeyValueRow(
          "Máximo negociado del cargador",
          String.format(
            locale,
            "%.1f V • %d mA",
            report.bmsElectrical.maxVoltageMv / 1000f,
            report.bmsElectrical.maxCurrentMa,
          ),
        )
      }
    }

    if (report.gpuLive.available) {
      SectionDividerLabel("Chip gráfico (GPU) en vivo")
      if (report.gpuLive.currentFreqMhz != null) {
        val freqText =
          report.gpuLive.maxFreqMhz?.let { "${report.gpuLive.currentFreqMhz} / $it MHz" }
            ?: "${report.gpuLive.currentFreqMhz} MHz"
        MetricKeyValueRow("Frecuencia actual", freqText)
      }
      report.gpuLive.busyPercent?.let { MetricKeyValueRow("Carga real de GPU", "$it %") }
    }

    if (report.thermalZones.isNotEmpty()) {
      SectionDividerLabel("Temperaturas internas por zona")
      report.thermalZones.take(8).forEach { zone ->
        TelemetryPairRow(
          left = zone.friendlyLabel,
          right = String.format(locale, "%.1f °C • %s", zone.tempCelsius, zone.verdictLabel),
        )
      }
    }

    if (report.kernelIntegrity.available) {
      SectionDividerLabel("Integridad del núcleo y arranque")
      MetricKeyValueRow("Núcleo Linux", report.kernelIntegrity.kernelRelease)
      MetricKeyValueRow("Protección SELinux", report.kernelIntegrity.selinuxMode)
      MetricKeyValueRow("Arranque verificado", report.kernelIntegrity.verifiedBootState)
      MetricKeyValueRow("Gestor de arranque", report.kernelIntegrity.bootloaderLockedLabel)
    }
  }
}

@Composable
private fun SectionDividerLabel(title: String) {
  Spacer(modifier = Modifier.height(NextToolsSpacing.inlineGap))
  HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
  Spacer(modifier = Modifier.height(NextToolsSpacing.inlineGap))
  Text(
    text = title,
    style = MaterialTheme.typography.labelMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
  )
}

@Composable
private fun TelemetryPairRow(left: String, right: String) {
  Row(
    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Text(
      text = left,
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurface,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.weight(1f).padding(end = 8.dp),
    )
    Text(
      text = right,
      style = MaterialTheme.typography.labelMedium,
      color = MaterialTheme.colorScheme.primary,
      maxLines = 1,
    )
  }
}

private fun cleanProcessLabel(raw: String): String {
  val base = raw.substringBefore(':')
  return if (base.contains('.')) {
    base.substringAfterLast('.').replaceFirstChar { it.uppercase() }
  } else {
    base
  }
}
