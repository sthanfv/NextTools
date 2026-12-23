package com.nexttools.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import android.content.Intent
import androidx.compose.foundation.lazy.LazyListScope
import com.nexttools.app.data.network.WifiSpectrumAnalyzer
import com.nexttools.app.domain.insights.HumanFriendlyLabels
import com.nexttools.app.domain.model.CellularCellSnapshot
import com.nexttools.app.domain.model.CellularInspectorReport
import com.nexttools.app.domain.model.LocalFirewallState
import com.nexttools.app.domain.model.ManagedAppItem
import com.nexttools.app.domain.model.NetworkDataUsageReport
import com.nexttools.app.domain.model.WifiAccessPointInfo
import com.nexttools.app.domain.model.WifiSpectrumReport
import com.nexttools.app.ui.components.AdaptiveTwoColumnCardPair
import com.nexttools.app.ui.components.CollapsibleGlassCard
import com.nexttools.app.ui.components.GuidedEmptyStateInlineHint
import com.nexttools.app.ui.components.MetricKeyValueRow
import com.nexttools.app.ui.components.NextToolsIcons
import com.nexttools.app.ui.components.TactileFilledTonalButton
import com.nexttools.app.ui.components.TactileOutlinedButton
import com.nexttools.app.ui.theme.NextToolsSpacing
import com.nexttools.app.ui.theme.nextToolsSemanticColors

/**
 * Contenedor de archivo para las tarjetas avanzadas de espectro Wi-Fi y señal celular.
 */
internal object NetworkSpectrumAndCellCards

/**
 * Contenedor inmutable de estado y acciones para las herramientas avanzadas de red (Capas 2, 3 y 4).
 */
@Immutable
data class NetworkAdvancedToolsBindings(
  val wifiSpectrumReport: WifiSpectrumReport = WifiSpectrumReport(),
  val isScanningSpectrum: Boolean = false,
  val cellularReport: CellularInspectorReport = CellularInspectorReport(),
  val isInspectingCellular: Boolean = false,
  val firewallState: LocalFirewallState = LocalFirewallState(),
  val firewallApps: List<ManagedAppItem> = emptyList(),
  val appDataUsageReport: NetworkDataUsageReport = NetworkDataUsageReport(),
  val isLoadingDataUsage: Boolean = false,
  val onRequestLocationPermission: () -> Unit = {},
  val onScanWifiSpectrum: () -> Unit = {},
  val onRefreshCellular: () -> Unit = {},
  val onRefreshAppDataUsage: () -> Unit = {},
  val onOpenUsageAccessSettings: () -> Unit = {},
  val onLoadFirewallApps: () -> Unit = {},
  val onToggleFirewallPackage: (String) -> Unit = {},
  val onPrepareFirewallVpnIntent: () -> Intent? = { null },
  val onStartFirewall: () -> Unit = {},
  val onStopFirewall: () -> Unit = {},
  val onClearFirewallRules: () -> Unit = {},
)

/**
 * Monta en Internet → Estado las tarjetas colapsables de espectro Wi-Fi, señal móvil y consumo de datos por app.
 */
internal fun LazyListScope.networkStateAdvancedCards(
  advancedTools: NetworkAdvancedToolsBindings,
  isTablet: Boolean = false,
) {
  item(key = "wifi_cell_advanced_pair", contentType = "collapsible_card") {
    AdaptiveTwoColumnCardPair(
      isTablet = isTablet,
      first = {
        WifiSpectrumCard(
          report = advancedTools.wifiSpectrumReport,
          isScanning = advancedTools.isScanningSpectrum,
          onRequestLocationPermission = advancedTools.onRequestLocationPermission,
          onScanSpectrum = advancedTools.onScanWifiSpectrum,
        )
      },
      second = {
        CellularInspectorCard(
          report = advancedTools.cellularReport,
          isInspecting = advancedTools.isInspectingCellular,
          onRequestLocationPermission = advancedTools.onRequestLocationPermission,
          onRefreshCellular = advancedTools.onRefreshCellular,
        )
      },
    )
  }
  item(key = "app_data_usage_card", contentType = "collapsible_card") {
    AppNetworkDataUsageCard(
      report = advancedTools.appDataUsageReport,
      isLoading = advancedTools.isLoadingDataUsage,
      onOpenUsageAccessSettings = advancedTools.onOpenUsageAccessSettings,
      onRefreshDataUsage = advancedTools.onRefreshAppDataUsage,
    )
  }
}

/**
 * Tarjeta colapsable de Capa 2: Analizador real de espectro Wi-Fi 2.4 / 5 / 6 GHz con gráfica Zero-GC
 * y recomendación del canal más limpio para el router.
 */
@Composable
internal fun WifiSpectrumCard(
  report: WifiSpectrumReport,
  isScanning: Boolean,
  onRequestLocationPermission: () -> Unit,
  onScanSpectrum: () -> Unit,
) {
  val aps24 =
    remember(report.accessPoints) {
      report.accessPoints.filter { it.bandLabel == WifiSpectrumAnalyzer.BAND_2_4_GHZ }
    }
  val badge =
    report.recommendations.firstOrNull()?.let { "Canal ${it.bestChannel}" }
      ?: if (report.accessPoints.isNotEmpty()) "${report.accessPoints.size} redes" else "Wi-Fi"

  CollapsibleGlassCard(
    title = "Saturación de tu Wi-Fi y mejor canal",
    subtitle = report.statusMessage,
    summaryBadge = badge,
    initialExpanded = report.accessPoints.isNotEmpty(),
  ) {
    if (!report.hasLocationPermission) {
      TactileOutlinedButton(
        onClick = onRequestLocationPermission,
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
      ) {
        Text(
          "Permitir ubicación para revisar tu Wi-Fi",
          style = MaterialTheme.typography.labelLarge,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    } else {
      TactileFilledTonalButton(
        onClick = onScanSpectrum,
        enabled = !isScanning,
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
      ) {
        Text(
          if (isScanning) "Revisando redes cercanas..." else "Buscar mejor canal Wi-Fi",
          style = MaterialTheme.typography.labelLarge,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }

    if (report.accessPoints.isEmpty() && !isScanning) {
      Spacer(modifier = Modifier.height(NextToolsSpacing.inlineGap))
      GuidedEmptyStateInlineHint(
        icon = NextToolsIcons.NetworkRadar,
        text = "Verás qué tan saturado está tu Wi-Fi frente a redes vecinas y cuál es el canal más libre para mejorar la velocidad.",
      )
    }

    if (report.recommendations.isNotEmpty()) {
      Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))
      report.recommendations.forEach { rec ->
        MetricKeyValueRow(
          label = "Recomendado en ${HumanFriendlyLabels.describeWifiBandFriendly(rec.bandLabel)}",
          value = "Canal ${rec.bestChannel} (${rec.overlappingNetworks} vecinas)",
        )
      }
    }

    if (aps24.isNotEmpty()) {
      Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))
      Text(
        text = "Redes vecinas compitiendo en Wi-Fi normal (canales 1 al 14)",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Spacer(modifier = Modifier.height(NextToolsSpacing.microGap))
      WifiChannelSpectrumChart(accessPoints = aps24)
    }

    if (report.accessPoints.isNotEmpty()) {
      Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))
      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
      Spacer(modifier = Modifier.height(NextToolsSpacing.inlineGap))
      report.accessPoints.take(6).forEach { ap ->
        Row(
          modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(
              text = ap.ssid,
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = "${ap.bandLabel} • Canal ${ap.channel} • ${HumanFriendlyLabels.describeWifiSecurityFriendly(ap.securityLabel)}",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          Text(
            text = HumanFriendlyLabels.describeWifiSignal(ap.rssiDbm),
            style = MaterialTheme.typography.labelLarge,
            color = signalColorForRssi(ap.rssiDbm),
            maxLines = 1,
          )
        }
      }
    }
  }
}

private val WifiReferenceChannels = intArrayOf(1, 6, 11)

/**
 * Gráfica vectorial Zero-GC (drawWithCache) que dibuja curvas de solapamiento por canal Wi-Fi 2.4 GHz
 * sin asignaciones de listas ni trazos dentro de `onDrawBehind`.
 */
@Composable
private fun WifiChannelSpectrumChart(accessPoints: List<WifiAccessPointInfo>) {
  val gridColor = MaterialTheme.colorScheme.outlineVariant
  val primary = MaterialTheme.colorScheme.primary
  val secondary = MaterialTheme.colorScheme.secondary
  val tertiary = MaterialTheme.colorScheme.tertiary
  val semantic = nextToolsSemanticColors()
  val palette =
    remember(primary, secondary, tertiary, semantic) {
      listOf(primary, secondary, tertiary, semantic.success, semantic.warning)
    }

  Box(
    modifier =
      Modifier.fillMaxWidth().height(108.dp).drawWithCache {
        val w = size.width
        val h = size.height
        val baseY = h - 10.dp.toPx()
        val topY = 8.dp.toPx()
        val usableH = (baseY - topY).coerceAtLeast(1f)
        val gridStrokePx = 1.dp.toPx()
        val curveStroke = Stroke(width = 2.dp.toPx())
        val gridMinorColor = gridColor.copy(alpha = 0.55f)
        val refChannelXs = FloatArray(WifiReferenceChannels.size) { idx ->
          ((WifiReferenceChannels[idx] - 1) / 13f) * w
        }
        val curves =
          accessPoints.take(8).mapIndexed { index, ap ->
            val centerX = ((ap.channel.coerceIn(1, 14) - 1) / 13f) * w
            val halfWidth = (w / 13f) * if (ap.channelWidthMhz >= 40) 3.4f else 2.0f
            val strengthRatio = ((ap.rssiDbm + 100f) / 65f).coerceIn(0.12f, 1f)
            val peakY = baseY - (usableH * strengthRatio)
            val strokePath =
              Path().apply {
                moveTo((centerX - halfWidth).coerceAtLeast(0f), baseY)
                cubicTo(
                  centerX - halfWidth * 0.45f,
                  baseY,
                  centerX - halfWidth * 0.35f,
                  peakY,
                  centerX,
                  peakY,
                )
                cubicTo(
                  centerX + halfWidth * 0.35f,
                  peakY,
                  centerX + halfWidth * 0.45f,
                  baseY,
                  (centerX + halfWidth).coerceAtMost(w),
                  baseY,
                )
              }
            val color = palette[index % palette.size]
            Triple(strokePath, color, color.copy(alpha = 0.22f))
          }

        onDrawBehind {
          drawLine(
            color = gridColor,
            start = Offset(0f, baseY),
            end = Offset(w, baseY),
            strokeWidth = gridStrokePx,
          )
          for (i in refChannelXs.indices) {
            val x = refChannelXs[i]
            drawLine(
              color = gridMinorColor,
              start = Offset(x, topY),
              end = Offset(x, baseY),
              strokeWidth = gridStrokePx,
            )
          }
          curves.forEach { (path, strokeColor, fillColor) ->
            drawPath(path = path, color = fillColor)
            drawPath(path = path, color = strokeColor, style = curveStroke)
          }
        }
      },
  )
}

/**
 * Tarjeta colapsable de Capa 3: Inspector real de torres celulares 4G LTE / 5G NR (RSRP, RSRQ, SINR, banda y PCI).
 */
@Composable
internal fun CellularInspectorCard(
  report: CellularInspectorReport,
  isInspecting: Boolean,
  onRequestLocationPermission: () -> Unit,
  onRefreshCellular: () -> Unit,
) {
  val badge =
    when {
      report.isAirplaneModeEnabled -> "Modo avión"
      report.servingCell != null ->
        "${HumanFriendlyLabels.describeCellularGeneration(report.servingCell.generation)} • ${report.servingCell.qualityLabel}"
      else -> "4G / 5G"
    }

  CollapsibleGlassCard(
    title = "Calidad de tu señal móvil",
    subtitle = report.statusMessage,
    summaryBadge = badge,
    initialExpanded = report.servingCell != null,
  ) {
    if (!report.hasLocationPermission) {
      TactileOutlinedButton(
        onClick = onRequestLocationPermission,
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
      ) {
        Text(
          "Permitir ubicación para medir señal móvil",
          style = MaterialTheme.typography.labelLarge,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    } else {
      TactileFilledTonalButton(
        onClick = onRefreshCellular,
        enabled = !isInspecting,
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
      ) {
        Text(
          if (isInspecting) "Midiendo señal..." else "Revisar señal móvil",
          style = MaterialTheme.typography.labelLarge,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }

    Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))
    if (report.isAirplaneModeEnabled) {
      MetricKeyValueRow("Estado", "Modo avión activado")
      MetricKeyValueRow("Radio móvil", "Apagada por el sistema")
    } else {
      MetricKeyValueRow("Compañía", report.operatorName)
    }

    val serving = report.servingCell
    if (serving != null) {
      MetricKeyValueRow(
        "Red conectada",
        HumanFriendlyLabels.describeCellularGeneration(serving.generation),
      )
      MetricKeyValueRow("Fuerza de señal", serving.qualityLabel)
      serving.rsrqDb?.let {
        MetricKeyValueRow("Estabilidad de línea", HumanFriendlyLabels.describeCellularStability(it))
      }
      serving.sinrDb?.let {
        MetricKeyValueRow("Claridad sin ruido", HumanFriendlyLabels.describeCellularClarity(it))
      }
    }

    if (report.neighborCells.isNotEmpty()) {
      Spacer(modifier = Modifier.height(NextToolsSpacing.inlineGap))
      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
      Spacer(modifier = Modifier.height(NextToolsSpacing.inlineGap))
      Text(
        text = "Antenas cercanas disponibles (${report.neighborCells.size})",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      report.neighborCells.take(4).forEach { cell ->
        NeighborCellRow(cell = cell)
      }
    }
  }
}

@Composable
private fun NeighborCellRow(cell: CellularCellSnapshot) {
  Row(
    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Text(
      text = "Antena ${HumanFriendlyLabels.describeCellularGeneration(cell.generation)}",
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurface,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.weight(1f).padding(end = 8.dp),
    )
    Text(
      text = cell.qualityLabel,
      style = MaterialTheme.typography.labelMedium,
      color = cell.rsrpDbm?.let { signalColorForRssi(it) } ?: MaterialTheme.colorScheme.onSurfaceVariant,
      maxLines = 1,
    )
  }
}

@Composable
private fun signalColorForRssi(dbm: Int): Color {
  val semantic = nextToolsSemanticColors()
  return when {
    dbm >= -70 -> semantic.success
    dbm >= -90 -> MaterialTheme.colorScheme.primary
    dbm >= -105 -> semantic.warning
    else -> MaterialTheme.colorScheme.error
  }
}
