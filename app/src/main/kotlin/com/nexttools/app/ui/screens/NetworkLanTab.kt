package com.nexttools.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexttools.app.data.network.LanDeviceDiscoveryEngine
import com.nexttools.app.data.network.NetworkRepository
import com.nexttools.app.domain.model.LanHostItem
import com.nexttools.app.domain.model.NetworkSnapshot
import com.nexttools.app.ui.components.BentoGlassTile
import com.nexttools.app.ui.components.BleRadarCard
import com.nexttools.app.ui.components.CollapsibleGlassCard
import com.nexttools.app.ui.components.EqualHeightBentoRow
import com.nexttools.app.ui.components.GlassCard
import com.nexttools.app.ui.components.GuidedEmptyStateCard
import com.nexttools.app.ui.components.MetricKeyValueRow
import com.nexttools.app.ui.components.NextToolsIcons
import com.nexttools.app.ui.components.TactileButton
import com.nexttools.app.ui.components.TactileFeedbackType
import com.nexttools.app.ui.components.performTactileFeedback

/**
 * Sub-pestaña 2 de Red: Escáner LAN enriquecido con resumen Bento 2×2,
 * inventario virtualizado de dispositivos (`items` + `key` + `contentType`) y protocolos colapsables.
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
  item(key = "lan_radar_controls", contentType = "lan_controls") {
    GlassCard(
      title = "Radar de Red Local (LAN)",
      subtitle = "Encuentra los dispositivos conectados a tu mismo Wi-Fi",
    ) {
      MetricKeyValueRow("Subred", subnetCidr)
      if (network.wifiSsid.isNotBlank() && !network.wifiSsid.contains("concede Ubicación")) {
        MetricKeyValueRow("Wi-Fi", network.wifiSsid)
      }
      if (isScanningLan) {
        Spacer(modifier = Modifier.height(10.dp))
        Text(
          text = "Escaneando red local...",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.primary,
          fontWeight = FontWeight.SemiBold,
        )
        Spacer(modifier = Modifier.height(8.dp))
        LinearProgressIndicator(
          modifier = Modifier.fillMaxWidth().height(8.dp),
          strokeCap = StrokeCap.Round,
        )
      } else {
        Spacer(modifier = Modifier.height(12.dp))
        TactileButton(
          onClick = onRunLanScan,
          enabled = !offlineModeEnabled && subnetPrefix != null,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            text = if (lanHosts.isEmpty()) "Escanear red local" else "Volver a escanear",
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
          )
        }
      }
    }
  }

  // Bloque 2: Mosaicos Bento 2x2 de topología local
  val countMain = if (lanHosts.isNotEmpty()) "${lanHosts.size} equipos" else "Listo"
  val countNote =
    if (lanHosts.isNotEmpty()) {
      val withServices = lanHosts.count { it.openPorts.isNotEmpty() }
      "$withServices con servicios activos"
    } else "Rango $subnetCidr"

  val gwMain = network.gatewayIp.ifBlank { "No detectado" }
  val gwVendor =
    if (network.wifiBssid.isNotBlank()) LanDeviceDiscoveryEngine.resolveVendorFromMac(network.wifiBssid)
    else ""
  val gwNote =
    when {
      network.wifiBssid.isNotBlank() && gwVendor.isNotBlank() -> "${network.wifiBssid} • $gwVendor"
      network.wifiBssid.isNotBlank() -> "MAC ${network.wifiBssid}"
      else -> "Router de tu red"
    }

  val ownIpMain = network.localIpv4
  val ownIpNote = "${network.wifiStandard.ifBlank { network.transportType }} • Canal ${network.wifiChannel}"
  val dnsMain = network.dnsServers.substringBefore(",").trim().ifBlank { "Automático" }
  val dnsNote = "Servidor de nombres"

  if (isTablet) {
    item(key = "lan_bento_tablet", contentType = "bento_row") {
      EqualHeightBentoRow {
        BentoGlassTile("Equipos activos", countMain, countNote, Modifier.weight(1f))
        BentoGlassTile("Router principal", gwMain, gwNote, Modifier.weight(1f))
        BentoGlassTile("Este teléfono", ownIpMain, ownIpNote, Modifier.weight(1f))
        BentoGlassTile("DNS", dnsMain, dnsNote, Modifier.weight(1f))
      }
    }
  } else {
    item(key = "lan_bento_row_1", contentType = "bento_row") {
      EqualHeightBentoRow {
        BentoGlassTile("Equipos activos", countMain, countNote, Modifier.weight(1f))
        BentoGlassTile("Router principal", gwMain, gwNote, Modifier.weight(1f))
      }
    }
    item(key = "lan_bento_row_2", contentType = "bento_row") {
      EqualHeightBentoRow {
        BentoGlassTile("Este teléfono", ownIpMain, ownIpNote, Modifier.weight(1f))
        BentoGlassTile("DNS", dnsMain, dnsNote, Modifier.weight(1f))
      }
    }
  }

  // Bloque 3: Lista virtualizada de dispositivos descubiertos o protocolos colapsables
  if (lanHosts.isNotEmpty()) {
    item(key = "lan_hosts_summary", contentType = "lan_header") {
      GlassCard(
        title = "Dispositivos (${lanHosts.size})",
        subtitle = "Toca cualquier equipo para copiar su ficha completa",
      ) {}
    }
    items(
      items = lanHosts,
      key = { "lan_host_${it.ipAddress}" },
      contentType = { "lan_host_card" },
    ) { host ->
      LanHostItemCard(context = context, host = host, onNotify = onNotify)
    }
  } else {
    if (!isScanningLan) {
      item(key = "lan_guided_empty", contentType = "empty_card") {
        GuidedEmptyStateCard(
          icon = NextToolsIcons.RouterDevice,
          title = "Descubre quién comparte tu Wi-Fi",
          description =
            if (subnetPrefix == null) {
              "Conéctate a una red Wi-Fi privada para detectar teléfonos, televisores, computadoras o intrusos cercanos."
            } else {
              "Pulsa escanear para ver todos los equipos conectados a tu router ahora mismo, sin salir de tu teléfono."
            },
          hints =
            listOf(
              "Identifica marcas, nombres de equipo y dirección IP local",
              "Detecta Smart TVs, consolas, computadoras y routers",
              "Toca cualquier dispositivo para copiar su ficha completa",
            ),
          actionLabel = if (subnetPrefix != null) "Escanear mi Wi-Fi ahora" else null,
          actionEnabled = !offlineModeEnabled && subnetPrefix != null,
          onAction = if (subnetPrefix != null) onRunLanScan else null,
        )
      }
    }
    item(key = "lan_protocols_card", contentType = "collapsible_card") {
      CollapsibleGlassCard(
        title = "Protocolos de descubrimiento",
        subtitle = "Cómo identifica equipos en tu red local",
        summaryBadge = "4 motores",
        initialExpanded = false,
      ) {
        MetricKeyValueRow("Computadoras", "Detecta PCs Windows y carpetas compartidas")
        MetricKeyValueRow("TV y Router", "Identifica Smart TV, consolas y tu módem")
        MetricKeyValueRow("Apple e Impresoras", "Descubre Mac, iPhone, Linux e impresoras")
        MetricKeyValueRow("Servicios y Marca", "Reconoce fabricante y accesos activos")
      }
    }
  }

  // Bloque 4: Radar Bluetooth BLE Cercano (100 % local, acotado a 8 s)
  item(key = "lan_ble_radar_card", contentType = "ble_radar_card") {
    BleRadarCard(onNotify = onNotify)
  }
}

@Composable
private fun LanHostItemCard(
  context: Context,
  host: LanHostItem,
  onNotify: (String) -> Unit,
) {
  val view = LocalView.current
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

  GlassCard {
    Column(
      modifier =
        Modifier
          .fillMaxWidth()
          .clip(MaterialTheme.shapes.small)
          .clickable {
            view.performTactileFeedback(TactileFeedbackType.CLICK)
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
          .padding(vertical = 2.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = primaryTitle,
          style = MaterialTheme.typography.titleSmall,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f).padding(end = 10.dp),
        )
        Surface(
          shape = CircleShape,
          color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
          contentColor = MaterialTheme.colorScheme.primary,
        ) {
          Text(
            text = latencyBadge,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
          )
        }
      }

      Spacer(modifier = Modifier.height(4.dp))
      Text(
        text = macAndVendorLine,
        style = MaterialTheme.typography.bodySmall,
        fontFamily = FontFamily.Monospace,
        color = Color(0xFF059669),
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )

      if (host.servicesSummary.isNotBlank()) {
        Spacer(modifier = Modifier.height(4.dp))
        Text(
          text = "Servicios: ${host.servicesSummary}",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}
