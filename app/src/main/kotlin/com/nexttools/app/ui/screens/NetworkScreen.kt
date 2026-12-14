package com.nexttools.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nexttools.app.domain.insights.HumanInsightsEngine
import com.nexttools.app.domain.model.LanHostItem
import com.nexttools.app.domain.model.NetworkDiagnosticResult
import com.nexttools.app.domain.model.NetworkSnapshot
import com.nexttools.app.ui.components.AdaptiveScreenContainer
import com.nexttools.app.ui.components.BentoGlassTile
import com.nexttools.app.ui.components.EqualHeightBentoRow
import com.nexttools.app.ui.components.GlassCard
import com.nexttools.app.ui.components.GlassSegmentedControl
import com.nexttools.app.ui.components.LiquidGlassBackground
import com.nexttools.app.ui.components.LiveSparklineCanvas
import com.nexttools.app.ui.components.MetricKeyValueRow
import com.nexttools.app.ui.theme.NextToolsTheme
import java.util.Locale

/**
 * Pestaña 3 (Internet — v2.2.0) diseñada bajo UI_DESIGN_STANDARDS.md (3 bloques equilibrados sin zonas muertas):
 * 0 = Estado Wi-Fi / Celular | 1 = Pruebas Activas + Bento Telemetría | 2 = Red Local Enriquecida (NetworkLanTab).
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
      contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 104.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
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
            subtitle = "Salidas a red bloqueadas por software. Cero tráfico externo.",
          ) {
            OutlinedButton(onClick = { onToggleOfflineMode(false) }, modifier = Modifier.fillMaxWidth()) {
              Text("Desactivar Modo Offline")
            }
          }
        }
      }

      when (subTab) {
        0 -> {
          item {
            GlassCard(title = verdict.headline, subtitle = verdict.recommendation) {
              MetricKeyValueRow("Calidad de señal", verdict.signalQualityLabel)
              if (network.wifiSsid.isNotBlank()) {
                MetricKeyValueRow("Red Wi-Fi", network.wifiSsid)
              } else if (network.mobileCarrier.isNotBlank()) {
                MetricKeyValueRow(
                  "Operador móvil",
                  if (network.mobileGeneration.isNotBlank()) "${network.mobileCarrier} • ${network.mobileGeneration}"
                  else network.mobileCarrier,
                )
              }
              if (network.wifiBssid.isNotBlank()) {
                MetricKeyValueRow("MAC Router (BSSID)", network.wifiBssid.uppercase(Locale.ROOT))
              }
              MetricKeyValueRow("IPv4 local", network.localIpv4)
              if (network.localIpv6.isNotBlank() && network.localIpv6 != "No asignada") {
                MetricKeyValueRow("IPv6 global", network.localIpv6)
              }
              if (network.gatewayIp.isNotBlank()) {
                MetricKeyValueRow("Puerta de enlace", network.gatewayIp)
              }
              if (network.dnsServers.isNotBlank()) {
                MetricKeyValueRow("Servidores DNS", network.dnsServers)
              }
              MetricKeyValueRow("IP pública", network.publicIp ?: "Protegida (consulta manual)")
              Spacer(modifier = Modifier.height(10.dp))
              FilledTonalButton(
                onClick = onQueryPublicIp,
                enabled = !network.isFetchingPublicIp && !offlineModeEnabled,
                modifier = Modifier.fillMaxWidth(),
              ) {
                Text(if (network.isFetchingPublicIp) "Consultando..." else "Consultar Mi IP Pública")
              }
            }
          }

          if (network.wifiFrequencyMhz > 0) {
            item {
              EqualHeightBentoRow {
                BentoGlassTile(
                  label = "Enlace Físico",
                  mainValue = "${network.wifiLinkSpeedMbps} Mbps",
                  humanNote = network.wifiStandard.ifBlank { "Enlace Wi-Fi activo" },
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
              GlassCard(
                title = "Cobertura Wi-Fi en Tiempo Real",
                subtitle = "Camina por tu espacio para detectar zonas débiles (-50 dBm óptimo)",
              ) {
                LiveSparklineCanvas(
                  label = "Intensidad RSSI",
                  samples = if (wifiRssiHistory.size >= 2) wifiRssiHistory else listOf(network.wifiRssiDbm.toFloat(), network.wifiRssiDbm.toFloat()),
                  unit = "dBm",
                  lineColor = Color(0xFF34D399),
                  minBound = -95f,
                  maxBound = -30f,
                )
              }
            }
          } else {
            item {
              EqualHeightBentoRow {
                BentoGlassTile(
                  label = "Transporte",
                  mainValue = network.mobileGeneration.ifBlank { network.transportType },
                  humanNote = network.mobileCarrier.ifBlank { "Interfaz activa" },
                  modifier = Modifier.weight(1f),
                )
                BentoGlassTile(
                  label = "Señal / Caudal",
                  mainValue =
                    network.mobileSignalDbm?.let { "$it dBm" }
                      ?: if (network.mobileDownstreamMbps > 0) "${network.mobileDownstreamMbps} Mbps" else "Estable",
                  humanNote =
                    if (network.mobileDownstreamMbps > 0) "Capacidad estimada: ${network.mobileDownstreamMbps} Mbps"
                    else "Monitoreo pasivo sin tráfico",
                  modifier = Modifier.weight(1f),
                )
              }
            }
          }
        }

        1 -> {
          // Bloque 1: Panel de ejecución de sondas
          item {
            GlassCard(
              title = "Laboratorio de Calidad y Seguridad",
              subtitle = "Latencia TCP, descarga HTTPS en RAM (2 MB), resolución DNS y certificados X.509",
            ) {
              Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                  onClick = onRunQuickCheck,
                  enabled = !isRunningDiagnostic && !offlineModeEnabled,
                  modifier = Modifier.weight(1.1f),
                ) {
                  Text(if (isRunningDiagnostic) "Midiendo..." else "Probar Calidad")
                }
                FilledTonalButton(
                  onClick = onRunSpeedTest,
                  enabled = !isRunningDiagnostic && !offlineModeEnabled,
                  modifier = Modifier.weight(1f),
                ) {
                  Text("Velocidad Mbps")
                }
              }

              Spacer(modifier = Modifier.height(10.dp))
              OutlinedTextField(
                value = targetHost,
                onValueChange = { targetHost = it },
                label = { Text("Dominio o IP (ej. cloudflare.com)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
              )
              Spacer(modifier = Modifier.height(8.dp))
              Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(
                  onClick = { onRunLatency(targetHost) },
                  enabled = !isRunningDiagnostic && !offlineModeEnabled,
                  modifier = Modifier.weight(1f),
                ) {
                  Text("Ping")
                }
                FilledTonalButton(
                  onClick = { onRunDns(targetHost) },
                  enabled = !isRunningDiagnostic && !offlineModeEnabled,
                  modifier = Modifier.weight(1f),
                ) {
                  Text("DNS")
                }
                FilledTonalButton(
                  onClick = { onRunHttps(targetHost) },
                  enabled = !isRunningDiagnostic && !offlineModeEnabled,
                  modifier = Modifier.weight(1f),
                ) {
                  Text("TLS")
                }
              }
            }
          }

          // Bloque 2: Mosaicos Bento 2x2 de métricas de red (elimina espacios vacíos)
          val latMain = lastDiagnostic?.takeIf { it.averageLatencyMs > 0 }?.let { "${it.averageLatencyMs} ms" } ?: "—"
          val latNote = lastDiagnostic?.targetHost?.ifBlank { "Host objetivo" } ?: "Ejecuta Ping o Calidad"
          val jitMain =
            lastDiagnostic?.let { "${it.jitterMs} ms" } ?: "—"
          val jitNote =
            lastDiagnostic?.let { "Pérdida ${it.packetLossPercent}%" } ?: "Variación y pérdida"
          val spdMain =
            lastDiagnostic?.downloadSpeedMbps?.let { String.format(Locale.getDefault(), "%.1f Mbps", it) } ?: "—"
          val spdNote = if (lastDiagnostic?.downloadSpeedMbps != null) "Cloudflare HTTPS Edge" else "Toca Velocidad Mbps"
          val tlsMain =
            lastDiagnostic?.tlsCertDaysRemaining?.let { "$it días" } ?: "—"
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

          // Bloque 3: Consola detallada o guía de aptitud
          item {
            GlassCard(
              title = lastDiagnostic?.let { "Detalle: ${it.toolName} → ${it.targetHost}" } ?: "Referencia de Calidad",
            ) {
              if (lastDiagnostic != null) {
                Surface(
                  color = Color(0x66000000),
                  shape = MaterialTheme.shapes.medium,
                  modifier = Modifier.fillMaxWidth(),
                ) {
                  Text(
                    text = lastDiagnostic.reportLog,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(12.dp),
                  )
                }
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(onClick = onSaveDiagnosticToHistory, modifier = Modifier.fillMaxWidth()) {
                  Text("Guardar Resultado en Historial")
                }
              } else {
                MetricKeyValueRow("≤ 45 ms • Jitter < 10 ms", "Óptimo para juegos competitivos y 4K")
                MetricKeyValueRow("46 – 110 ms", "Fluido para videollamadas HD y streaming")
                MetricKeyValueRow("≥ 25 Mbps descarga", "Recomendado para video 4K HDR estable")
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
