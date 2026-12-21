package com.nexttools.app.ui.viewmodel

import com.nexttools.app.domain.model.LanHostItem
import com.nexttools.app.domain.model.NetworkDiagnosticResult
import com.nexttools.app.domain.model.NetworkSnapshot
import java.util.Locale

/**
 * Funciones puras de formato para resúmenes de red, historial y notificaciones de escaneo LAN.
 * Extraídas de [NetworkDiagnosticsViewModel] para mantener los ViewModels compactos y fáciles de probar.
 */
internal object NetworkDiagnosticsFormatters {

  fun formatProbeStatusSummary(result: NetworkDiagnosticResult): String =
    when {
      !result.success -> "${result.toolName} hacia ${result.targetHost}: sin respuesta válida."
      result.downloadSpeedMbps != null ->
        String.format(
          Locale.getDefault(),
          "Descarga real: %.1f Mbps (≈ %.1f MB/s) en %d ms.",
          result.downloadSpeedMbps,
          result.downloadSpeedMbps / 8f,
          result.averageLatencyMs,
        )
      result.tlsCertDaysRemaining != null ->
        "HTTPS ${result.targetHost}: certificado válido (${result.tlsCertDaysRemaining} días restantes, ${result.averageLatencyMs} ms)."
      else ->
        "${result.toolName} (${result.targetHost}): ${result.averageLatencyMs} ms promedio • pérdida ${result.packetLossPercent}%."
    }

  fun formatDiagnosticHistorySummary(net: NetworkSnapshot, diag: NetworkDiagnosticResult): String =
    when {
      diag.downloadSpeedMbps != null ->
        String.format(
          Locale.getDefault(),
          "%s • %.1f Mbps (%.1f MB/s reales)",
          net.transportType,
          diag.downloadSpeedMbps,
          diag.downloadSpeedMbps / 8f,
        )
      diag.tlsCertDaysRemaining != null ->
        String.format(Locale.getDefault(), "HTTPS %s • Certificado %d días (%d ms)", diag.targetHost, diag.tlsCertDaysRemaining, diag.averageLatencyMs)
      else ->
        String.format(
          Locale.getDefault(),
          "%s → %s | Promedio %d ms | Variación %d ms | Pérdida %d%%",
          diag.toolName, diag.targetHost, diag.averageLatencyMs, diag.jitterMs, diag.packetLossPercent,
        )
    }

  fun buildLanScanInboxLines(hosts: List<LanHostItem>): List<String> =
    hosts.take(4).map { host ->
      val label = host.hostName.ifBlank { host.deviceType }
      "$label (${host.ipAddress})"
    }
}
