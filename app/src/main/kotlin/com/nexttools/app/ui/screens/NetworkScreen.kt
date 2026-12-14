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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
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

/**
 * Pestaña 3 (Internet — v1.6.0) organizada en 3 sub-secciones limpias:
 * 0 = Estado Wi-Fi / Celular | 1 = Pruebas (Calidad, Velocidad, Ping, DNS, TLS) | 2 = Red Local (LAN).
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
  onToggleOfflineMode: (Boolean) -> Unit = {},
  onRunQuickCheck: () -> Unit,
  onRunSpeedTest: () -> Unit = {},
  onRunLanScan: () -> Unit = {},
  onSaveDiagnosticToHistory: () -> Unit = {},
  onQueryPublicIp: () -> Unit,
  onRunLatency: (String) -> Unit,
  onRunDns: (String) -> Unit,
  onRunHttps: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  var subTab by rememberSaveable { mutableIntStateOf(0) }
  var targetHost by rememberSaveable { mutableStateOf("cloudflare.com") }
  val verdict =
    remember(network, lastDiagnostic) {
      HumanInsightsEngine.evaluateNetwork(network, lastDiagnostic)
    }

  AdaptiveScreenContainer(modifier = modifier) { _ ->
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
            subtitle = "Todas las conexiones salientes están bloqueadas por software. Cero tráfico externo.",
          ) {
            OutlinedButton(
              onClick = { onToggleOfflineMode(false) },
              modifier = Modifier.fillMaxWidth(),
            ) {
              Text("Desactivar Modo Offline para ejecutar pruebas")
            }
          }
        }
      }

      when (subTab) {
        0 -> {
          item {
            GlassCard(
              title = verdict.headline,
              subtitle = verdict.recommendation,
            ) {
              MetricKeyValueRow("Recepción de señal", verdict.signalQualityLabel)
              if (network.wifiSsid.isNotBlank()) {
                MetricKeyValueRow("Red Wi-Fi actual", network.wifiSsid)
              } else if (network.mobileCarrier.isNotBlank()) {
                MetricKeyValueRow(
                  "Operador móvil",
                  if (network.mobileGeneration.isNotBlank()) {
                    "${network.mobileCarrier} • ${network.mobileGeneration}"
                  } else {
                    network.mobileCarrier
                  },
                )
              }
              MetricKeyValueRow("IP local", network.localIpv4)
              if (network.gatewayIp.isNotBlank()) {
                MetricKeyValueRow("Router (Gateway)", network.gatewayIp)
              }
              if (network.dnsServers.isNotBlank()) {
                MetricKeyValueRow("DNS activos", network.dnsServers)
              }
              MetricKeyValueRow(
                "IP pública",
                network.publicIp ?: "Oculta por privacidad (consulta manual)",
              )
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
                  label = "Enlace Router",
                  mainValue = "${network.wifiLinkSpeedMbps} Mbps",
                  humanNote = network.wifiStandard.ifBlank { "Enlace Wi-Fi activo" },
                  modifier = Modifier.weight(1f),
                )
                BentoGlassTile(
                  label = "Banda y Canal",
                  mainValue = HumanInsightsEngine.describeWifiBand(network.wifiFrequencyMhz),
                  humanNote = "Canal Wi-Fi ${network.wifiChannel}",
                  modifier = Modifier.weight(1f),
                )
              }
            }

            if (wifiRssiHistory.size >= 2) {
              item {
                GlassCard(
                  title = "Cobertura Wi-Fi en Tiempo Real",
                  subtitle = "Camina por tu casa para ubicar zonas débiles (cerca de -50 dBm es óptimo)",
                ) {
                  LiveSparklineCanvas(
                    label = "Intensidad RSSI",
                    samples = wifiRssiHistory,
                    unit = "dBm",
                    lineColor = Color(0xFF34D399),
                    minBound = -95f,
                    maxBound = -30f,
                  )
                }
              }
            }
          } else if (network.transportType == "Datos Móviles") {
            item {
              EqualHeightBentoRow {
                BentoGlassTile(
                  label = "Red Celular",
                  mainValue = network.mobileGeneration.ifBlank { "4G / 5G" },
                  humanNote = network.mobileCarrier.ifBlank { "Operador móvil activo" },
                  modifier = Modifier.weight(1f),
                )
                BentoGlassTile(
                  label = "Señal / Enlace",
                  mainValue =
                    network.mobileSignalDbm?.let { "$it dBm" }
                      ?: if (network.mobileDownstreamMbps > 0) "${network.mobileDownstreamMbps} Mbps" else "Activa",
                  humanNote =
                    if (network.mobileDownstreamMbps > 0) "Ancho estimado: ${network.mobileDownstreamMbps} Mbps"
                    else "Conexión móvil verificada",
                  modifier = Modifier.weight(1f),
                )
              }
            }
          }
        }

        1 -> {
          item {
            GlassCard(
              title = "Pruebas de Calidad y Velocidad",
              subtitle = "Latencia real, jitter, pérdida de paquetes y descarga HTTPS (2 MB en RAM)",
            ) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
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

              Spacer(modifier = Modifier.height(12.dp))
              OutlinedTextField(
                value = targetHost,
                onValueChange = { targetHost = it },
                label = { Text("Dominio o IP (ej. cloudflare.com)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
              )
              Spacer(modifier = Modifier.height(8.dp))
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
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

              if (lastDiagnostic != null) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                  color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.75f),
                  shape = MaterialTheme.shapes.medium,
                  modifier = Modifier.fillMaxWidth(),
                ) {
                  Text(
                    text = "[${lastDiagnostic.toolName} → ${lastDiagnostic.targetHost}]\n${lastDiagnostic.reportLog}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                  )
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                  onClick = onSaveDiagnosticToHistory,
                  modifier = Modifier.fillMaxWidth(),
                ) {
                  Text("Guardar Resultado en Historial")
                }
              }
            }
          }
        }

        else -> {
          item {
            GlassCard(
              title = "Escáner de Red Local (LAN)",
              subtitle = "Descubre equipos conectados a tu Wi-Fi privado (RFC 1918), nombre y puertos abiertos (22/80/443/8080)",
            ) {
              Button(
                onClick = onRunLanScan,
                enabled = !isScanningLan && network.isConnected && !offlineModeEnabled,
                modifier = Modifier.fillMaxWidth(),
              ) {
                Text(if (isScanningLan) "Escaneando tu Wi-Fi..." else "Escanear Equipos en mi Wi-Fi")
              }

              if (lanHosts.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                HorizontalDivider()
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                  text = "Equipos detectados (${lanHosts.size}):",
                  style = MaterialTheme.typography.labelLarge,
                  fontWeight = FontWeight.Bold,
                  color = MaterialTheme.colorScheme.primary,
                )
                Spacer(modifier = Modifier.height(4.dp))
                lanHosts.take(20).forEach { host ->
                  val nameSuffix = if (host.hostName.isNotBlank()) " • ${host.hostName}" else ""
                  val portsSuffix =
                    if (host.openPorts.isNotEmpty()) " [${host.openPorts.joinToString(",")}]" else ""
                  MetricKeyValueRow(
                    label = "${host.ipAddress} (${host.roleLabel})$nameSuffix$portsSuffix",
                    value = if (host.latencyMs == 0L) "Local" else "${host.latencyMs} ms",
                  )
                }
              }
            }
          }
        }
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
        network =
          NetworkSnapshot(
            transportType = "Wi-Fi",
            isConnected = true,
            localIpv4 = "192.168.1.45",
            wifiSsid = "Fibra_6E",
            wifiStandard = "Wi-Fi 6E (6 GHz)",
            wifiRssiDbm = -52,
            wifiLinkSpeedMbps = 1200,
            wifiFrequencyMhz = 6115,
            wifiChannel = 33,
          ),
        isRunningDiagnostic = false,
        lastDiagnostic = null,
        wifiRssiHistory = listOf(-56f, -54f, -52f, -53f),
        onRunQuickCheck = {},
        onQueryPublicIp = {},
        onRunLatency = {},
        onRunDns = {},
        onRunHttps = {},
      )
    }
  }
}
