package com.nexttools.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nexttools.app.domain.insights.HumanInsightsEngine
import com.nexttools.app.domain.model.LanHostItem
import com.nexttools.app.domain.model.NetworkDiagnosticResult
import com.nexttools.app.domain.model.NetworkSnapshot
import com.nexttools.app.ui.components.AdaptiveActionRow
import com.nexttools.app.ui.components.AdaptiveScreenContainer
import com.nexttools.app.ui.components.BentoGlassTile
import com.nexttools.app.ui.components.CollapsibleGlassCard
import com.nexttools.app.ui.components.CompactButtonPadding
import com.nexttools.app.ui.components.EqualHeightBentoRow
import com.nexttools.app.ui.components.ExpandableTechnicalSection
import com.nexttools.app.ui.components.GlassCard
import com.nexttools.app.ui.components.GlassSegmentedControl
import com.nexttools.app.ui.components.LiquidGlassBackground
import com.nexttools.app.ui.components.LiveSparklineCanvas
import com.nexttools.app.ui.components.MetricKeyValueRow
import com.nexttools.app.ui.components.adaptiveListContentPadding
import com.nexttools.app.ui.theme.NextToolsTheme
import java.util.Locale

/**
 * Pestaña 3 (Red) diseñada bajo Material Design 3 y revelación progresiva:
 * 0 = Estado Wi-Fi / Celular | 1 = Pruebas Activas + Bento | 2 = Red Local Enriquecida.
 */
@Composable
fun NetworkScreen(
  network: NetworkSnapshot,
  isRunningDiagnostic: Boolean,
  lastDiagnostic: NetworkDiagnosticResult?,
  wifiRssiHistory: List<Float> = emptyList(),
  lanHosts: List<LanHostItem> = emptyList(),
  isScanningLan: Boolean = false,
  offlineModeEnabled: Boolean = false,
  requestedSubTab: Int? = null,
  requestedSubTabNonce: Long = 0L,
  onToggleOfflineMode: (Boolean) -> Unit = {},
  onRunQuickCheck: () -> Unit,
  onRunSpeedTest: () -> Unit = {},
  onRunLanScan: () -> Unit = {},
  onSaveDiagnosticToHistory: () -> Unit = {},
  onQueryPublicIp: () -> Unit,
  onRunLatency: (String) -> Unit,
  onRunDns: (String) -> Unit,
  onRunHttps: (String) -> Unit,
  onNotifyMessage: (String) -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  var subTab by rememberSaveable { mutableIntStateOf(0) }
  LaunchedEffect(requestedSubTabNonce) {
    if (requestedSubTab != null && requestedSubTabNonce > 0L) {
      subTab = requestedSubTab.coerceIn(0, 2)
    }
  }
  var targetHost by rememberSaveable { mutableStateOf("cloudflare.com") }
  val verdict =
    remember(network, lastDiagnostic) {
      HumanInsightsEngine.evaluateNetwork(network, lastDiagnostic)
    }

  AdaptiveScreenContainer(modifier = modifier) { isTablet ->
    LazyColumn(
      modifier = Modifier.fillMaxSize(),
      contentPadding = adaptiveListContentPadding(),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      item {
        GlassSegmentedControl(
          options = listOf("Estado", "Pruebas", "Red Local"),
          selectedIndex = subTab,
          onSelect = { subTab = it },
        )
      }

      if (offlineModeEnabled) {
        item {
          GlassCard(
            title = "Modo 100 % Offline Activado",
            subtitle = "Tráfico externo bloqueado por software",
          ) {
            OutlinedButton(onClick = { onToggleOfflineMode(false) }, modifier = Modifier.fillMaxWidth()) {
              Text("Desactivar Modo Offline", style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }
          }
        }
      }

      when (subTab) {
        0 -> {
          item {
            val shortSignal =
              when {
                !network.isConnected -> "Sin señal"
                network.wifiFrequencyMhz > 0 && network.wifiRssiDbm >= -58 -> "Excelente (${network.wifiRssiDbm} dBm)"
                network.wifiFrequencyMhz > 0 && network.wifiRssiDbm >= -70 -> "Buena (${network.wifiRssiDbm} dBm)"
                network.wifiFrequencyMhz > 0 -> "Débil (${network.wifiRssiDbm} dBm)"
                else -> verdict.signalQualityLabel
              }
            val cleanSsid =
              if (network.wifiSsid.contains("concede Ubicación", ignoreCase = true)) {
                "Sin permiso ubicación"
              } else network.wifiSsid

            GlassCard(
              title = verdict.headline,
              subtitle = if (lastDiagnostic != null) verdict.recommendation else null,
            ) {
              MetricKeyValueRow("Señal", shortSignal)
              if (cleanSsid.isNotBlank()) {
                MetricKeyValueRow("Wi-Fi", cleanSsid)
              } else if (network.mobileCarrier.isNotBlank()) {
                MetricKeyValueRow(
                  "Operador",
                  if (network.mobileGeneration.isNotBlank()) "${network.mobileCarrier} • ${network.mobileGeneration}"
                  else network.mobileCarrier,
                )
              }
              MetricKeyValueRow("IPv4 local", network.localIpv4)

              Spacer(modifier = Modifier.height(10.dp))
              ExpandableTechnicalSection(toggleTitle = "Detalles de red (DNS, Gateway, IP)") {
                if (network.wifiBssid.isNotBlank()) {
                  MetricKeyValueRow("BSSID", network.wifiBssid.uppercase(Locale.ROOT))
                }
                if (network.localIpv6.isNotBlank() && network.localIpv6 != "No asignada") {
                  MetricKeyValueRow("IPv6", network.localIpv6)
                }
                if (network.gatewayIp.isNotBlank()) {
                  MetricKeyValueRow("Gateway", network.gatewayIp)
                }
                if (network.dnsServers.isNotBlank()) {
                  MetricKeyValueRow("DNS", network.dnsServers)
                }
                MetricKeyValueRow("IP pública", network.publicIp ?: "Manual")
                Spacer(modifier = Modifier.height(10.dp))
                FilledTonalButton(
                  onClick = onQueryPublicIp,
                  enabled = !network.isFetchingPublicIp && !offlineModeEnabled,
                  modifier = Modifier.fillMaxWidth(),
                ) {
                  Text(
                    text = if (network.isFetchingPublicIp) "Consultando..." else "Consultar Mi IP Pública",
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                  )
                }
              }
            }
          }

          if (network.wifiFrequencyMhz > 0) {
            item {
              EqualHeightBentoRow {
                BentoGlassTile(
                  label = "Enlace Físico",
                  mainValue = "${network.wifiLinkSpeedMbps} Mbps",
                  humanNote = network.wifiStandard.ifBlank { "Wi-Fi activo" },
                  modifier = Modifier.weight(1f),
                )
                BentoGlassTile(
                  label = "Banda y Canal",
                  mainValue = HumanInsightsEngine.describeWifiBand(network.wifiFrequencyMhz),
                  humanNote = "Canal ${network.wifiChannel} (${network.wifiFrequencyMhz} MHz)",
                  modifier = Modifier.weight(1f),
                )
              }
            }

            item {
              GlassCard(title = "Cobertura Wi-Fi") {
                LiveSparklineCanvas(
                  label = "Intensidad RSSI",
                  samples = if (wifiRssiHistory.size >= 2) wifiRssiHistory else listOf(network.wifiRssiDbm.toFloat(), network.wifiRssiDbm.toFloat()),
                  unit = "dBm",
                  lineColor = Color(0xFF059669),
                  minBound = -95f,
                  maxBound = -30f,
                )
              }
            }
          } else {
            item {
              EqualHeightBentoRow {
                BentoGlassTile(
                  label = "Red",
                  mainValue = network.mobileGeneration.ifBlank { network.transportType },
                  humanNote = network.mobileCarrier.ifBlank { "Activa" },
                  modifier = Modifier.weight(1f),
                )
                BentoGlassTile(
                  label = "Señal",
                  mainValue =
                    network.mobileSignalDbm?.let { "$it dBm" }
                      ?: if (network.mobileDownstreamMbps > 0) "${network.mobileDownstreamMbps} Mbps" else "Estable",
                  humanNote =
                    if (network.mobileDownstreamMbps > 0) "${network.mobileDownstreamMbps} Mbps est."
                    else "Sin tráfico",
                  modifier = Modifier.weight(1f),
                )
              }
            }
          }
        }

        1 -> {
          // Bloque 1: Panel de ejecución de sondas
          item {
            GlassCard(title = "Pruebas de Red") {
              AdaptiveActionRow(
                primary = { mod ->
                  Button(
                    onClick = onRunQuickCheck,
                    enabled = !isRunningDiagnostic && !offlineModeEnabled,
                    modifier = mod,
                    contentPadding = CompactButtonPadding,
                  ) {
                    Text(
                      text = if (isRunningDiagnostic) "Midiendo..." else "Probar calidad",
                      style = MaterialTheme.typography.labelLarge,
                      maxLines = 1,
                      softWrap = false,
                      overflow = TextOverflow.Ellipsis,
                    )
                  }
                },
                secondary = { mod ->
                  FilledTonalButton(
                    onClick = onRunSpeedTest,
                    enabled = !isRunningDiagnostic && !offlineModeEnabled,
                    modifier = mod,
                    contentPadding = CompactButtonPadding,
                  ) {
                    Text(
                      text = "Velocidad",
                      style = MaterialTheme.typography.labelLarge,
                      maxLines = 1,
                      softWrap = false,
                      overflow = TextOverflow.Ellipsis,
                    )
                  }
                },
              )

              Spacer(modifier = Modifier.height(12.dp))
              OutlinedTextField(
                value = targetHost,
                onValueChange = { targetHost = it },
                label = { Text("Dominio o IP (ej. cloudflare.com)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
              )
              Spacer(modifier = Modifier.height(10.dp))
              Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(
                  onClick = { onRunLatency(targetHost) },
                  enabled = !isRunningDiagnostic && !offlineModeEnabled,
                  modifier = Modifier.weight(1f),
                  contentPadding = CompactButtonPadding,
                ) {
                  Text("Ping", style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
                FilledTonalButton(
                  onClick = { onRunDns(targetHost) },
                  enabled = !isRunningDiagnostic && !offlineModeEnabled,
                  modifier = Modifier.weight(1f),
                  contentPadding = CompactButtonPadding,
                ) {
                  Text("DNS", style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
                FilledTonalButton(
                  onClick = { onRunHttps(targetHost) },
                  enabled = !isRunningDiagnostic && !offlineModeEnabled,
                  modifier = Modifier.weight(1f),
                  contentPadding = CompactButtonPadding,
                ) {
                  Text("TLS", style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
              }
            }
          }

          // Bloque 2: Mosaicos Bento 2x2 de métricas de red
          val latMain = lastDiagnostic?.takeIf { it.averageLatencyMs > 0 }?.let { "${it.averageLatencyMs} ms" } ?: "—"
          val latNote = lastDiagnostic?.targetHost?.ifBlank { "Host objetivo" } ?: "Ejecuta Ping o Calidad"
          val jitMain = lastDiagnostic?.let { "${it.jitterMs} ms" } ?: "—"
          val jitNote = lastDiagnostic?.let { "Pérdida ${it.packetLossPercent}%" } ?: "Variación y pérdida"
          val spdMain =
            lastDiagnostic?.downloadSpeedMbps?.let { String.format(Locale.getDefault(), "%.1f Mbps", it) } ?: "—"
          val spdNote = if (lastDiagnostic?.downloadSpeedMbps != null) "Cloudflare HTTPS Edge" else "Toca Velocidad"
          val tlsMain = lastDiagnostic?.tlsCertDaysRemaining?.let { "$it días" } ?: "—"
          val tlsNote = lastDiagnostic?.tlsCertIssuer ?: "Vigencia certificado TLS"

          if (isTablet) {
            item {
              EqualHeightBentoRow {
                BentoGlassTile("Latencia", latMain, latNote, Modifier.weight(1f))
                BentoGlassTile("Estabilidad", jitMain, jitNote, Modifier.weight(1f))
                BentoGlassTile("Descarga", spdMain, spdNote, Modifier.weight(1f))
                BentoGlassTile("Certificado TLS", tlsMain, tlsNote, Modifier.weight(1f))
              }
            }
          } else {
            item {
              EqualHeightBentoRow {
                BentoGlassTile("Latencia", latMain, latNote, Modifier.weight(1f))
                BentoGlassTile("Estabilidad", jitMain, jitNote, Modifier.weight(1f))
              }
            }
            item {
              EqualHeightBentoRow {
                BentoGlassTile("Descarga", spdMain, spdNote, Modifier.weight(1f))
                BentoGlassTile("Certificado TLS", tlsMain, tlsNote, Modifier.weight(1f))
              }
            }
          }

          // Bloque 3: Resultado de sonda o guía colapsable de referencia
          if (lastDiagnostic != null) {
            item {
              GlassCard(title = "Detalle: ${lastDiagnostic.toolName} → ${lastDiagnostic.targetHost}") {
                Surface(
                  color = MaterialTheme.colorScheme.surfaceContainerHighest,
                  shape = MaterialTheme.shapes.medium,
                  modifier = Modifier.fillMaxWidth(),
                ) {
                  Text(
                    text = lastDiagnostic.reportLog,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(14.dp),
                  )
                }
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedButton(onClick = onSaveDiagnosticToHistory, modifier = Modifier.fillMaxWidth()) {
                  Text("Guardar en Historial", style = MaterialTheme.typography.labelLarge)
                }
              }
            }
          } else {
            item {
              CollapsibleGlassCard(
                title = "Referencia de calidad",
                subtitle = "Valores recomendados para juegos, llamadas y 4K",
                summaryBadge = "Guía",
                initialExpanded = false,
              ) {
                MetricKeyValueRow("≤ 45 ms • Jitter < 10 ms", "Óptimo para juegos y 4K")
                MetricKeyValueRow("46 – 110 ms", "Fluido para videollamadas HD")
                MetricKeyValueRow("≥ 25 Mbps descarga", "Recomendado para video 4K HDR")
              }
            }
          }
        }

        else ->
          networkLanTabItems(
            context = context,
            isTablet = isTablet,
            network = network,
            lanHosts = lanHosts,
            isScanningLan = isScanningLan,
            offlineModeEnabled = offlineModeEnabled,
            onRunLanScan = onRunLanScan,
            onNotify = onNotifyMessage,
          )
      }
    }
  }
}

@Preview(showBackground = true)
@Composable
private fun NetworkScreenPreview() {
  NextToolsTheme(dynamicColor = false) {
    LiquidGlassBackground {
      NetworkScreen(
        network = NetworkSnapshot(transportType = "Wi-Fi", isConnected = true, localIpv4 = "192.168.1.35"),
        isRunningDiagnostic = false,
        lastDiagnostic = null,
        onRunQuickCheck = {},
        onQueryPublicIp = {},
        onRunLatency = {},
        onRunDns = {},
        onRunHttps = {},
      )
    }
  }
}
