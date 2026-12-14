package com.nexttools.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexttools.app.data.network.LanDeviceDiscoveryEngine
import com.nexttools.app.data.network.NetworkRepository
import com.nexttools.app.domain.model.LanHostItem
import com.nexttools.app.domain.model.NetworkSnapshot
import com.nexttools.app.ui.components.BentoGlassTile
import com.nexttools.app.ui.components.EqualHeightBentoRow
import com.nexttools.app.ui.components.GlassCard
import com.nexttools.app.ui.components.MetricKeyValueRow

/**
 * Sub-pestaña 2 de Internet (v2.2.0): Escáner LAN enriquecido estilo WiFiman / Fing
 * con estructura en 3 bloques (cero espacios vacíos), nombre real, tipo de equipo, MAC, fabricante y servicios.
 */
internal fun LazyListScope.networkLanTabItems(
  context: Context,
  isTablet: Boolean,
  network: NetworkSnapshot,
  lanHosts: List<LanHostItem>,
  isScanningLan: Boolean,
  offlineModeEnabled: Boolean,
  onRunLanScan: () -> Unit,
  onNotify: (String) -> Unit,
) {
  val subnetPrefix = NetworkRepository.extractPrivateSubnetPrefix(network.localIpv4)
  val subnetCidr = if (subnetPrefix != null) "$subnetPrefix.0/24" else "Conecta Wi-Fi privado"

  // Bloque 1: Acción principal y progreso
  item {
    GlassCard(
      title = "Radar de Red Local (LAN)",
      subtitle = "Identifica nombre, tipo de equipo, MAC/fabricante y servicios (NetBIOS, UPnP, mDNS y TCP)",
    ) {
      MetricKeyValueRow("Subred activa", subnetCidr)
      if (network.wifiSsid.isNotBlank() && !network.wifiSsid.contains("concede Ubicación")) {
        MetricKeyValueRow("Red Wi-Fi", network.wifiSsid)
      }
      if (isScanningLan) {
        Spacer(modifier = Modifier.height(8.dp))
        Text(
          text = "Sondeando 254 direcciones con NetBIOS, UPnP, mDNS y 16 puertos...",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.primary,
          fontWeight = FontWeight.SemiBold,
        )
        Spacer(modifier = Modifier.height(6.dp))
        LinearProgressIndicator(
          modifier = Modifier.fillMaxWidth().height(8.dp),
          strokeCap = StrokeCap.Round,
        )
      } else {
        Spacer(modifier = Modifier.height(10.dp))
        Button(
          onClick = onRunLanScan,
          enabled = !offlineModeEnabled && subnetPrefix != null,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(if (lanHosts.isEmpty()) "Escanear Equipos en mi Wi-Fi" else "Volver a Escanear Red Local")
        }
      }
    }
  }

  // Bloque 2: Mosaicos Bento 2x2 de topología local
  val countMain = if (lanHosts.isNotEmpty()) "${lanHosts.size} equipos" else "Listo"
  val countNote =
    if (lanHosts.isNotEmpty()) {
      val withServices = lanHosts.count { it.openPorts.isNotEmpty() }
      "$withServices con puertos o servicios abiertos"
    } else "Rango $subnetCidr"

  val gwMain = network.gatewayIp.ifBlank { "No detectado" }
  val gwVendor =
    if (network.wifiBssid.isNotBlank()) LanDeviceDiscoveryEngine.resolveVendorFromMac(network.wifiBssid)
    else ""
  val gwNote =
    when {
      network.wifiBssid.isNotBlank() && gwVendor.isNotBlank() -> "${network.wifiBssid} • $gwVendor"
      network.wifiBssid.isNotBlank() -> "MAC Router ${network.wifiBssid}"
      else -> "Puerta de enlace predeterminada"
    }

  val ownIpMain = network.localIpv4
  val ownIpNote = "${network.wifiStandard.ifBlank { network.transportType }} • Canal ${network.wifiChannel}"
  val dnsMain = network.dnsServers.substringBefore(",").trim().ifBlank { "Automático" }
  val dnsNote = "Servidor DNS primario"

  if (isTablet) {
    item {
      EqualHeightBentoRow {
        BentoGlassTile("Nodos Activos", countMain, countNote, Modifier.weight(1f))
        BentoGlassTile("Router / Gateway", gwMain, gwNote, Modifier.weight(1f))
        BentoGlassTile("Este Equipo", ownIpMain, ownIpNote, Modifier.weight(1f))
        BentoGlassTile("DNS Primario", dnsMain, dnsNote, Modifier.weight(1f))
      }
    }
  } else {
    item {
      EqualHeightBentoRow {
        BentoGlassTile("Nodos Activos", countMain, countNote, Modifier.weight(1f))
        BentoGlassTile("Router / Gateway", gwMain, gwNote, Modifier.weight(1f))
      }
    }
    item {
      EqualHeightBentoRow {
        BentoGlassTile("Este Equipo", ownIpMain, ownIpNote, Modifier.weight(1f))
        BentoGlassTile("DNS Primario", dnsMain, dnsNote, Modifier.weight(1f))
      }
    }
  }

  // Bloque 3: Lista enriquecida de dispositivos o guía técnica de motores (cero pantalla vacía)
  if (lanHosts.isNotEmpty()) {
    item {
      GlassCard(
        title = "Inventario de Dispositivos (${lanHosts.size})",
        subtitle = "Toca cualquier equipo para copiar su IP, nombre, MAC y servicios",
      ) {
        lanHosts.forEachIndexed { idx, host ->
          if (idx > 0) HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
          val primaryTitle =
            if (host.hostName.isNotBlank()) "${host.hostName} • ${host.deviceType}"
            else host.deviceType

          val latencyBadge = if (host.latencyMs == 0L) "Local" else "${host.latencyMs} ms"
          val macAndVendorLine =
            buildString {
              append(host.ipAddress)
              if (host.macAddress.isNotBlank()) append(" • MAC ${host.macAddress}")
              if (host.vendorName.isNotBlank()) append(" • ${host.vendorName}")
            }

          Column(
            modifier =
              Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable {
                  val clipText =
                    "$primaryTitle | IP: ${host.ipAddress}" +
                      (if (host.macAddress.isNotBlank()) " | MAC: ${host.macAddress}" else "") +
                      (if (host.vendorName.isNotBlank()) " | Fabricante: ${host.vendorName}" else "") +
                      " | Servicios: ${host.servicesSummary}"
                  runCatching {
                    val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cb.setPrimaryClip(ClipData.newPlainText("Dispositivo LAN", clipText))
                    onNotify("Ficha copiada: ${host.ipAddress}")
                  }
                }
                .padding(vertical = 4.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = primaryTitle,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(end = 8.dp),
              )
              Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
              ) {
                Text(
                  text = latencyBadge,
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.primary,
                  fontWeight = FontWeight.Bold,
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                )
              }
            }

            Spacer(modifier = Modifier.height(2.dp))
            Text(
              text = macAndVendorLine,
              style = MaterialTheme.typography.labelMedium,
              fontFamily = FontFamily.Monospace,
              color = Color(0xFF34D399),
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )

            if (host.servicesSummary.isNotBlank()) {
              Spacer(modifier = Modifier.height(2.dp))
              Text(
                text = "Servicios: ${host.servicesSummary}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }
      }
    }
  } else {
    item {
      GlassCard(
        title = "Motores de Identificación Activos",
        subtitle = "Descubrimiento profundo compatible con Android 17 sin Root",
      ) {
        MetricKeyValueRow("NetBIOS NBSTAT (UDP 137)", "Nombre PC Windows/NAS + MAC física real")
        MetricKeyValueRow("SSDP / UPnP (UDP 1900)", "Modelo exacto de Smart TV, Router y Consola")
        MetricKeyValueRow("mDNS Bonjour (UDP 5353)", "Equipos Apple iPhone/Mac, Linux e impresoras")
        MetricKeyValueRow("Huella TCP (16 puertos)", "SSH, SMB, RDP, RTSP, Chromecast, HTTP/TLS y OUI")
      }
    }
  }
}
