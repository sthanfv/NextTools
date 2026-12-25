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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexttools.app.data.governance.UadSafetyCatalog
import com.nexttools.app.data.hardware.ShizukuDeepInspectorEngine
import com.nexttools.app.domain.insights.HumanFriendlyLabels
import com.nexttools.app.domain.model.IntegrityBypassCheckItem
import com.nexttools.app.domain.model.RootDeepTelemetryReport
import com.nexttools.app.domain.model.ShizukuDeepSystemReport
import com.nexttools.app.ui.components.CalmExpandableRow
import com.nexttools.app.ui.components.CollapsibleGlassCard
import com.nexttools.app.ui.components.CompactButtonPadding
import com.nexttools.app.ui.components.ExpandableTechnicalSection
import com.nexttools.app.ui.components.MetricKeyValueRow
import com.nexttools.app.ui.components.TactileFilledTonalButton
import com.nexttools.app.ui.components.TactileTextButton
import com.nexttools.app.ui.theme.NextToolsSpacing
import com.nexttools.app.ui.theme.nextToolsSemanticColors

/**
 * Verifica de forma pura si un proceso devuelto por `dumpsys` puede recibir acciones directas
 * (Detener / Limitar 2º plano) sin riesgo para el sistema operativo ni para la propia NextTools.
 */
internal fun isTelemetryProcessActionable(rawProcessName: String, ownPackageName: String): Boolean {
  val pkg = rawProcessName.substringBefore(':').trim()
  if (!pkg.contains('.')) return false
  return UadSafetyCatalog.isPackageSafeToTrim(pkg, ownPackageName)
}

/**
 * Fila expandible de procesos reales de RAM, CPU y pantalla encendida (Nivel 2 Shizuku / Nivel 3 Root),
 * ahora con acciones directas Detener y Limitar en segundo plano para paquetes seguros.
 */
@Composable
internal fun ShizukuDeepSystemCard(
  report: ShizukuDeepSystemReport,
  isRunning: Boolean,
  shizukuReady: Boolean,
  rootReady: Boolean = false,
  onRunAudit: () -> Unit,
  onStopProcess: (String) -> Unit = {},
  onRestrictProcess: (String) -> Unit = {},
  embeddedInGroup: Boolean = true,
) {
  val canRunAudit = shizukuReady || rootReady
  val ownPkg = LocalContext.current.packageName
  val badge =
    report.screenOnTimeMinutes?.let { ShizukuDeepInspectorEngine.formatMinutesHuman(it) }
      ?: when {
        report.availableViaShizuku -> "Leído"
        rootReady && !shizukuReady -> "Root"
        shizukuReady -> "Listo"
        else -> "Shizuku / Root"
      }

  val body: @Composable () -> Unit = {
    TactileFilledTonalButton(
      onClick = onRunAudit,
      enabled = canRunAudit && !isRunning,
      modifier = Modifier.fillMaxWidth().testTag("deep_processes_audit_button"),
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
          ActionableTelemetryProcessRow(
            rawProcessName = proc.processName,
            metricLabel = String.format(locale, "%.0f MB", proc.pssMb),
            canControl = canRunAudit && isTelemetryProcessActionable(proc.processName, ownPkg),
            onStop = { onStopProcess(proc.processName) },
            onRestrict = { onRestrictProcess(proc.processName) },
          )
        }
      }

      if (report.topCpuProcesses.isNotEmpty()) {
        SectionDividerLabel("Apps usando más procesador")
        report.topCpuProcesses.take(5).forEach { proc ->
          ActionableTelemetryProcessRow(
            rawProcessName = proc.processName,
            metricLabel = String.format(locale, "%.1f %%", proc.cpuPercent),
            canControl = canRunAudit && isTelemetryProcessActionable(proc.processName, ownPkg),
            onStop = { onStopProcess(proc.processName) },
            onRestrict = { onRestrictProcess(proc.processName) },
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

  if (embeddedInGroup) {
    CalmExpandableRow(
      title = "Procesos reales de RAM y CPU",
      subtitle = report.statusMessage,
      summaryBadge = badge,
      initialExpanded = report.availableViaShizuku,
    ) { body() }
  } else {
    CollapsibleGlassCard(
      title = "Procesos reales de RAM, CPU y pantalla",
      subtitle = report.statusMessage,
      summaryBadge = badge,
      initialExpanded = report.availableViaShizuku,
    ) { body() }
  }
}

/**
 * Fila expandible de telemetría profunda exclusiva de la edición Power Root:
 * sensores térmicos internos, desgaste UFS/eMMC, controlador BMS, GPU e integridad del kernel.
 */
@Composable
internal fun RootDeepTelemetryCard(
  report: RootDeepTelemetryReport,
  isRunning: Boolean,
  onRunAudit: () -> Unit,
  embeddedInGroup: Boolean = true,
) {
  val locale = LocalLocale.current.platformLocale
  val badge =
    report.storageWear.estimatedWearPercent?.let { "Flash $it%" }
      ?: if (report.thermalZones.isNotEmpty()) "${report.thermalZones.size} sensores" else "Root"

  val body: @Composable () -> Unit = {
    TactileFilledTonalButton(
      onClick = onRunAudit,
      enabled = !isRunning,
      modifier = Modifier.fillMaxWidth().testTag("root_deep_telemetry_button"),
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
      MetricKeyValueRow("Gestor de arranque / Bootloader", report.kernelIntegrity.bootloaderLockedLabel)
      if (report.kernelIntegrity.integrityVerificationNote.isNotBlank()) {
        MetricKeyValueRow("Verificación cruzada", report.kernelIntegrity.integrityVerificationNote)
      }
      if (report.kernelIntegrity.bypassAuditSummary.isNotBlank()) {
        MetricKeyValueRow("Auditoría anti-bypass", report.kernelIntegrity.bypassAuditSummary)
      }
      if (report.kernelIntegrity.bypassChecks.isNotEmpty()) {
        Spacer(modifier = Modifier.height(NextToolsSpacing.microGap))
        ExpandableTechnicalSection(
          toggleTitle = "Pruebas suhide / Magisk / Integrity (${report.kernelIntegrity.bypassChecks.size})",
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().testTag("integrity_bypass_diagnostics_list"),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            report.kernelIntegrity.bypassChecks.forEach { check ->
              IntegrityBypassCheckRow(item = check)
            }
          }
        }
      }
    }
  }

  if (embeddedInGroup) {
    CalmExpandableRow(
      title = "Sensores internos, flash y GPU",
      subtitle = report.statusMessage,
      summaryBadge = badge,
      initialExpanded = report.rootGranted && (report.thermalZones.isNotEmpty() || report.storageWear.available),
    ) { body() }
  } else {
    CollapsibleGlassCard(
      title = "Sensores internos, desgaste flash y GPU (Root)",
      subtitle = report.statusMessage,
      summaryBadge = badge,
      initialExpanded = report.rootGranted && (report.thermalZones.isNotEmpty() || report.storageWear.available),
    ) { body() }
  }
}

@Composable
private fun ActionableTelemetryProcessRow(
  rawProcessName: String,
  metricLabel: String,
  canControl: Boolean,
  onStop: () -> Unit,
  onRestrict: () -> Unit,
) {
  val isLargeFont = androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.2f
  val safeTag = rawProcessName.substringBefore(':').replace(Regex("[^A-Za-z0-9._-]"), "_")
  if (canControl && isLargeFont) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
      Text(
        text = cleanProcessLabel(rawProcessName),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(text = metricLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, maxLines = 1)
        ProcessActionButtons(safeTag = safeTag, onStop = onStop, onRestrict = onRestrict)
      }
    }
    return
  }

  Row(
    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Column(modifier = Modifier.weight(1f).padding(end = 6.dp)) {
      Text(
        text = cleanProcessLabel(rawProcessName),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        text = if (canControl) metricLabel else "$metricLabel • Sistema",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.primary,
        maxLines = 1,
      )
    }
    if (canControl) ProcessActionButtons(safeTag = safeTag, onStop = onStop, onRestrict = onRestrict)
  }
}

@Composable
private fun ProcessActionButtons(safeTag: String, onStop: () -> Unit, onRestrict: () -> Unit) {
  Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
    TactileTextButton(
      onClick = onStop,
      contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
      modifier = Modifier.testTag("telemetry_stop_$safeTag"),
    ) { Text("Detener", style = MaterialTheme.typography.labelSmall, maxLines = 1) }
    TactileTextButton(
      onClick = onRestrict,
      contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
      modifier = Modifier.testTag("telemetry_restrict_$safeTag"),
    ) { Text("Limitar", style = MaterialTheme.typography.labelSmall, maxLines = 1) }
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

@Composable
private fun IntegrityBypassCheckRow(item: IntegrityBypassCheckItem) {
  val semantic = nextToolsSemanticColors()
  val statusColor = if (item.suspicious) semantic.warning else semantic.success
  Column(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text(
        text = item.title,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f).padding(end = 8.dp),
      )
      Text(
        text = item.statusLabel,
        style = MaterialTheme.typography.labelSmall,
        color = statusColor,
        maxLines = 1,
      )
    }
    Text(
      text = item.detail,
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      maxLines = 2,
      overflow = TextOverflow.Ellipsis,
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
