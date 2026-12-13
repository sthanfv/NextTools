package com.nexttools.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nexttools.app.domain.model.NetworkDiagnosticResult
import com.nexttools.app.domain.model.NetworkSnapshot
import com.nexttools.app.ui.components.MetricKeyValueRow
import com.nexttools.app.ui.components.SectionCard
import com.nexttools.app.ui.theme.NextToolsTheme

/**
 * Pantalla del Módulo 3: Estado de interfaces Wi-Fi/Celular, IP pública bajo demanda y pruebas activas TCP/DNS/HTTPS.
 */
@Composable
fun NetworkScreen(
  network: NetworkSnapshot,
  isRunningDiagnostic: Boolean,
  lastDiagnostic: NetworkDiagnosticResult?,
  onQueryPublicIp: () -> Unit,
  onRunLatency: (String) -> Unit,
  onRunDns: (String) -> Unit,
  onRunHttps: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  var targetHost by rememberSaveable { mutableStateOf("cloudflare.com") }

  LazyColumn(
    modifier = modifier.fillMaxSize(),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    item {
      SectionCard(
        title = "Estado del Enlace de Red",
        subtitle = "Transporte activo: ${network.transportType}",
      ) {
        MetricKeyValueRow(
          "Conectividad a Internet",
          if (network.isConnected) "Activa y verificada" else "Sin acceso externo",
        )
        MetricKeyValueRow("Dirección IPv4 Local", network.localIpv4)
        MetricKeyValueRow("Dirección IPv6 Global", network.localIpv6)
        if (network.gatewayIp.isNotBlank()) {
          MetricKeyValueRow("Puerta de Enlace (Gateway)", network.gatewayIp)
        }
        if (network.dnsServers.isNotBlank()) {
          MetricKeyValueRow("Servidores DNS", network.dnsServers)
        }
        MetricKeyValueRow(
          "Dirección IP Pública",
          network.publicIp ?: "Oculta (consultar bajo demanda)",
        )
        Spacer(modifier = Modifier.height(8.dp))
        FilledTonalButton(
          onClick = onQueryPublicIp,
          enabled = !network.isFetchingPublicIp,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            if (network.isFetchingPublicIp) {
              "Consultando IP Pública por HTTPS..."
            } else {
              "Consultar mi IP Pública Real"
            }
          )
        }
      }
    }

    if (network.wifiFrequencyMhz > 0 || network.mobileCarrier.isNotBlank()) {
      item {
        SectionCard(
          title = "Radio Inalámbrica (Wi-Fi / Celular)",
          subtitle = "Parámetros físicos de la interfaz activa",
        ) {
          if (network.wifiFrequencyMhz > 0) {
            MetricKeyValueRow("Red Wi-Fi", network.wifiSsid)
            MetricKeyValueRow("Estándar", network.wifiStandard)
            MetricKeyValueRow("Intensidad de Señal", "${network.wifiRssiDbm} dBm")
            MetricKeyValueRow("Velocidad de Enlace", "${network.wifiLinkSpeedMbps} Mbps")
            MetricKeyValueRow(
              "Frecuencia / Canal",
              "${network.wifiFrequencyMhz} MHz (Canal ${network.wifiChannel})",
            )
          }
          if (network.mobileCarrier.isNotBlank()) {
            MetricKeyValueRow("Operador Móvil", network.mobileCarrier)
          }
        }
      }
    }

    item {
      SectionCard(
        title = "Laboratorio Activo de Red",
        subtitle = "Pruebas reales con sockets TCP, resolución DNS y negociación TLS",
      ) {
        OutlinedTextField(
          value = targetHost,
          onValueChange = { targetHost = it },
          label = { Text("Dominio o IP objetivo (ej. 1.1.1.1 o google.com)") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        Spacer(modifier = Modifier.height(10.dp))

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Button(
            onClick = { onRunLatency(targetHost) },
            enabled = !isRunningDiagnostic,
            modifier = Modifier.weight(1f),
          ) {
            Text("Ping TCP")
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

        if (isRunningDiagnostic) {
          Spacer(modifier = Modifier.height(10.dp))
          Text(
            text = "Ejecutando sonda de red en tiempo real...",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
          )
        }

        if (lastDiagnostic != null) {
          Spacer(modifier = Modifier.height(12.dp))
          Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text(
              text = "[${lastDiagnostic.toolName} -> ${lastDiagnostic.targetHost}]\n${lastDiagnostic.reportLog}",
              style = MaterialTheme.typography.bodyMedium,
              fontFamily = FontFamily.Monospace,
              modifier = Modifier.fillMaxWidth().height(175.dp),
            )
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
    NetworkScreen(
      network =
        NetworkSnapshot(
          transportType = "Wi-Fi",
          isConnected = true,
          localIpv4 = "192.168.1.45",
          wifiSsid = "Fibra_5G",
          wifiStandard = "Wi-Fi 6 (802.11ax)",
          wifiRssiDbm = -51,
          wifiLinkSpeedMbps = 866,
          wifiFrequencyMhz = 5240,
          wifiChannel = 48,
          gatewayIp = "192.168.1.1",
          dnsServers = "1.1.1.1, 8.8.8.8",
        ),
      isRunningDiagnostic = false,
      lastDiagnostic =
        NetworkDiagnosticResult(
          toolName = "Latencia TCP",
          targetHost = "cloudflare.com",
          success = true,
          averageLatencyMs = 24,
          reportLog = "Intento #1: Respuesta en 24 ms\nPromedio: 24 ms",
        ),
      onQueryPublicIp = {},
      onRunLatency = {},
      onRunDns = {},
      onRunHttps = {},
    )
  }
}
