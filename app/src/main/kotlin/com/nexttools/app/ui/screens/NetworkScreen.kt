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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nexttools.app.domain.insights.HumanInsightsEngine
import com.nexttools.app.domain.model.NetworkDiagnosticResult
import com.nexttools.app.domain.model.NetworkSnapshot
import com.nexttools.app.ui.components.AdaptiveScreenContainer
import com.nexttools.app.ui.components.BentoGlassTile
import com.nexttools.app.ui.components.EqualHeightBentoRow
import com.nexttools.app.ui.components.ExpandableTechnicalSection
import com.nexttools.app.ui.components.GlassCard
import com.nexttools.app.ui.components.LiquidGlassBackground
import com.nexttools.app.ui.components.MetricKeyValueRow
import com.nexttools.app.ui.theme.NextToolsTheme

/**
 * Pestaña 3 (Internet): Diagnóstico claro con tarjetas Bento de altura idéntica y soporte Tablet.
 */
@Composable
fun NetworkScreen(
  network: NetworkSnapshot,
  isRunningDiagnostic: Boolean,
  lastDiagnostic: NetworkDiagnosticResult?,
  onRunQuickCheck: () -> Unit,
  onQueryPublicIp: () -> Unit,
  onRunLatency: (String) -> Unit,
  onRunDns: (String) -> Unit,
  onRunHttps: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  var targetHost by rememberSaveable { mutableStateOf("cloudflare.com") }
  val verdict =
    remember(network, lastDiagnostic) {
      HumanInsightsEngine.evaluateNetwork(network, lastDiagnostic)
    }

  AdaptiveScreenContainer(modifier = modifier) { _ ->
    LazyColumn(
      modifier = Modifier.fillMaxSize(),
      contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      item {
        GlassCard(
          title = verdict.headline,
          subtitle = verdict.recommendation,
        ) {
          MetricKeyValueRow("Recepción de señal", verdict.signalQualityLabel)
          if (network.wifiSsid.isNotBlank()) {
            MetricKeyValueRow("Red Wi-Fi actual", network.wifiSsid)
          } else if (network.mobileCarrier.isNotBlank()) {
            MetricKeyValueRow("Operador móvil", network.mobileCarrier)
          }

          Spacer(modifier = Modifier.height(12.dp))
          Button(
            onClick = onRunQuickCheck,
            enabled = !isRunningDiagnostic,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text(
              if (isRunningDiagnostic) "Midiendo rapidez real de tu Internet..."
              else "Probar Calidad de mi Internet"
            )
          }
        }
      }

      if (network.wifiFrequencyMhz > 0) {
        item {
          EqualHeightBentoRow {
            BentoGlassTile(
              label = "Velocidad con el Router",
              mainValue = "${network.wifiLinkSpeedMbps} Mbps",
              humanNote = network.wifiStandard.ifBlank { "Capacidad máxima del enlace Wi-Fi" },
              modifier = Modifier.weight(1f),
            )
            BentoGlassTile(
              label = "Tipo de Frecuencia",
              mainValue = if (network.wifiFrequencyMhz >= 5000) "5 GHz Rápida" else "2.4 GHz Estable",
              humanNote = "Operando en el canal Wi-Fi ${network.wifiChannel}",
              modifier = Modifier.weight(1f),
            )
          }
        }
      }

      item {
        GlassCard(
          title = "Identidad en Red y Herramientas",
          subtitle = "Tus direcciones locales, IP pública y pruebas hacia cualquier servidor",
        ) {
          MetricKeyValueRow("Dirección dentro de tu red local", network.localIpv4)
          MetricKeyValueRow(
            "Dirección visible en Internet",
            network.publicIp ?: "Oculta por privacidad (consulta manual)",
          )
          Spacer(modifier = Modifier.height(8.dp))
          FilledTonalButton(
            onClick = onQueryPublicIp,
            enabled = !network.isFetchingPublicIp,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text(
              if (network.isFetchingPublicIp) "Consultando por canal cifrado..."
              else "Consultar mi IP Pública"
            )
          }

          Spacer(modifier = Modifier.height(12.dp))
          ExpandableTechnicalSection(toggleTitle = "Abrir herramientas avanzadas (Ping, DNS, HTTPS)") {
            if (network.gatewayIp.isNotBlank()) {
              MetricKeyValueRow("Dirección del Router (Gateway)", network.gatewayIp)
            }
            if (network.dnsServers.isNotBlank()) {
              MetricKeyValueRow("Servidores DNS activos", network.dnsServers)
            }
            if (network.wifiFrequencyMhz > 0) {
              MetricKeyValueRow(
                "Intensidad física RSSI",
                "${network.wifiRssiDbm} dBm (${network.wifiFrequencyMhz} MHz)",
              )
            }

            Spacer(modifier = Modifier.height(10.dp))
            OutlinedTextField(
              value = targetHost,
              onValueChange = { targetHost = it },
              label = { Text("Dominio o IP a verificar (ej. google.com)") },
              singleLine = true,
              modifier = Modifier.fillMaxWidth(),
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Button(
                onClick = { onRunLatency(targetHost) },
                enabled = !isRunningDiagnostic,
                modifier = Modifier.weight(1f),
              ) {
                Text("Ping")
              }
              FilledTonalButton(
                onClick = { onRunDns(targetHost) },
                enabled = !isRunningDiagnostic,
                modifier = Modifier.weight(1f),
              ) {
                Text("DNS")
              }
              FilledTonalButton(
                onClick = { onRunHttps(targetHost) },
                enabled = !isRunningDiagnostic,
                modifier = Modifier.weight(1f),
              ) {
                Text("HTTPS")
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
            wifiSsid = "Fibra_5G",
            wifiStandard = "Wi-Fi 5",
            wifiRssiDbm = -52,
            wifiLinkSpeedMbps = 433,
            wifiFrequencyMhz = 5240,
            wifiChannel = 48,
          ),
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
