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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nexttools.app.domain.insights.HumanInsightsEngine
import com.nexttools.app.domain.model.NetworkDiagnosticResult
import com.nexttools.app.domain.model.NetworkSnapshot
import com.nexttools.app.ui.components.BentoGlassTile
import com.nexttools.app.ui.components.ExpandableTechnicalSection
import com.nexttools.app.ui.components.GlassCard
import com.nexttools.app.ui.components.LiquidGlassBackground
import com.nexttools.app.ui.components.MetricKeyValueRow
import com.nexttools.app.ui.theme.NextToolsTheme

/**
 * Pestaña 3 (Internet): Diagnóstico claro de un solo toque ("¿Sirve para juegos, llamadas y 4K?")
 * con laboratorio técnico oculto en sección desplegable.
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
  val verdict = remember(network, lastDiagnostic) {
    HumanInsightsEngine.evaluateNetwork(network, lastDiagnostic)
  }

  LazyColumn(
    modifier = modifier.fillMaxSize(),
    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    // Tarjeta Hero de Internet en español cotidiano
    item {
      GlassCard(
        title = verdict.headline,
        subtitle = verdict.recommendation,
      ) {
        MetricKeyValueRow("Calidad de recepción", verdict.signalQualityLabel)
        if (network.wifiSsid.isNotBlank()) {
          MetricKeyValueRow("Red conectada", network.wifiSsid)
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
            if (isRunningDiagnostic) "Midiendo tu conexión ahora..."
            else "Probar Calidad de mi Internet"
          )
        }
      }
    }

    // Mosaicos Bento rápidos
    if (network.wifiFrequencyMhz > 0) {
      item {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          BentoGlassTile(
            label = "Velocidad Wi-Fi",
            mainValue = "${network.wifiLinkSpeedMbps} Mbps",
            humanNote = network.wifiStandard.ifBlank { "Enlace local con tu router" },
            modifier = Modifier.weight(1f),
          )
          BentoGlassTile(
            label = "Banda de Señal",
            mainValue = if (network.wifiFrequencyMhz >= 5000) "5 GHz Rápida" else "2.4 GHz Largo alcance",
            humanNote = "Canal Wi-Fi ${network.wifiChannel}",
            modifier = Modifier.weight(1f),
          )
        }
      }
    }

    // Sección Desplegable para usuarios avanzados (IP, DNS, Ping personalizado, HTTPS)
    item {
      GlassCard(
        title = "Privacidad y Diagnóstico Avanzado",
        subtitle = "Direcciones IP y pruebas hacia servidores específicos",
      ) {
        MetricKeyValueRow("Tu IP dentro de casa", network.localIpv4)
        MetricKeyValueRow(
          "Tu IP pública en Internet",
          network.publicIp ?: "Protegida (toca abajo para consultar)",
        )
        Spacer(modifier = Modifier.height(8.dp))
        FilledTonalButton(
          onClick = onQueryPublicIp,
          enabled = !network.isFetchingPublicIp,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            if (network.isFetchingPublicIp) "Consultando de forma segura..."
            else "Ver mi IP Pública"
          )
        }

        Spacer(modifier = Modifier.height(12.dp))
        ExpandableTechnicalSection(toggleTitle = "Abrir herramientas avanzadas (Ping, DNS, HTTPS)") {
          if (network.gatewayIp.isNotBlank()) {
            MetricKeyValueRow("Router (Puerta de enlace)", network.gatewayIp)
          }
          if (network.dnsServers.isNotBlank()) {
            MetricKeyValueRow("Servidores DNS", network.dnsServers)
          }
          if (network.wifiFrequencyMhz > 0) {
            MetricKeyValueRow("Potencia exacta RSSI", "${network.wifiRssiDbm} dBm (${network.wifiFrequencyMhz} MHz)")
          }

          Spacer(modifier = Modifier.height(10.dp))
          OutlinedTextField(
            value = targetHost,
            onValueChange = { targetHost = it },
            label = { Text("Página o IP a probar (ej. google.com)") },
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
              Text("Seguridad")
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
            wifiSsid = "Casa_5G",
            wifiStandard = "Wi-Fi 6",
            wifiRssiDbm = -52,
            wifiLinkSpeedMbps = 866,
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
