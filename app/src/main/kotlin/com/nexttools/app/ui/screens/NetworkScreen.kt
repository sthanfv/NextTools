package com.nexttools.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexttools.app.domain.insights.HealthMood
import com.nexttools.app.domain.insights.HumanFriendlyLabels
import com.nexttools.app.domain.insights.HumanInsightsEngine
import com.nexttools.app.domain.model.LanHostItem
import com.nexttools.app.domain.model.NetworkDiagnosticResult
import com.nexttools.app.domain.model.NetworkSnapshot
import com.nexttools.app.ui.components.AdaptiveActionRow
import com.nexttools.app.ui.components.AdaptiveScreenContainer
import com.nexttools.app.ui.components.AdaptiveTwoColumnCardPair
import com.nexttools.app.ui.components.BentoGlassTile
import com.nexttools.app.ui.components.CircularRevealPolicy
import com.nexttools.app.ui.components.CompactButtonPadding
import com.nexttools.app.ui.components.EqualHeightBentoRow
import com.nexttools.app.ui.components.ExpandableTechnicalSection
import com.nexttools.app.ui.components.GlassCard
import com.nexttools.app.ui.components.GlassSegmentedControl
import com.nexttools.app.ui.components.LiveSparklineCanvas
import com.nexttools.app.ui.components.MetricKeyValueRow
import com.nexttools.app.ui.components.TactileButton
import com.nexttools.app.ui.components.TactileFilledTonalButton
import com.nexttools.app.ui.components.TactileOutlinedButton
import com.nexttools.app.ui.components.adaptiveListContentPadding
import com.nexttools.app.ui.components.circularRevealOnKeyChange
import com.nexttools.app.ui.theme.NextToolsSpacing
import com.nexttools.app.ui.theme.nextToolsSemanticColors
import java.util.Locale

private val NetworkSubTabs = listOf("Estado", "Pruebas", "Red Local", "Bloqueo")

/**
 * Pestaña 3 (Red) diseñada bajo Material Design 3 y revelación progresiva:
 * 0 = Estado Wi-Fi / Celular + Espectro/4G-5G | 1 = Pruebas | 2 = Red Local | 3 = Cortafuegos VPN.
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
  advancedTools: NetworkAdvancedToolsBindings = NetworkAdvancedToolsBindings(),
  onToggleOfflineMode: (Boolean) -> Unit = {},
  onRunQuickCheck: () -> Unit,
  onRunSpeedTest: () -> Unit = {},
  onRunLanScan: () -> Unit = {},
  onSaveDiagnosticToHistory: () -> Unit = {},
  onQueryPublicIp: () -> Unit,
  onRunLatency: (String) -> Unit,
  onRunDns: (String) -> Unit,
  onRunHttps: (String) -> Unit,
  onSubTabChanged: (Int) -> Unit = {},
  onNotifyMessage: (String) -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val lanPermissionState = rememberLanPermissionUiState(context = context, onRunLanScan = onRunLanScan, onNotify = onNotifyMessage)
  var subTab by rememberSaveable { mutableIntStateOf(0) }
  LaunchedEffect(requestedSubTabNonce) {
    if (requestedSubTab != null && requestedSubTabNonce > 0L) subTab = requestedSubTab.coerceIn(0, 3)
  }
  var targetHost by rememberSaveable { mutableStateOf("cloudflare.com") }
  var firewallSearchQuery by rememberSaveable { mutableStateOf("") }
  val listState = rememberLazyListState()
  LaunchedEffect(subTab) {
    onSubTabChanged(subTab)
    if (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0) {
      listState.scrollToItem(0)
    }
  }
  val verdict =
    remember(network, lastDiagnostic) {
      HumanInsightsEngine.evaluateNetwork(network, lastDiagnostic)
    }
  val filteredFirewallApps =
    remember(advancedTools.firewallApps, firewallSearchQuery, advancedTools.firewallState.blockedPackages) {
      filterFirewallApps(advancedTools.firewallApps, firewallSearchQuery, advancedTools.firewallState.blockedPackages)
    }

  AdaptiveScreenContainer(modifier = modifier) { isTablet ->
    LazyColumn(
      state = listState,
      modifier =
        Modifier
          .fillMaxSize()
          .circularRevealOnKeyChange(
            revealKey = subTab,
            origin = CircularRevealPolicy.resolveTabOrigin(subTab, NetworkSubTabs.size, yFraction = 0.04f),
          ),
      contentPadding = adaptiveListContentPadding(),
      verticalArrangement = Arrangement.spacedBy(NextToolsSpacing.sectionGap),
    ) {
      item(key = "net_subtabs", contentType = "segmented_control") {
        GlassSegmentedControl(
          options = NetworkSubTabs,
          selectedIndex = subTab,
          onSelect = { subTab = it },
        )
      }

      if (offlineModeEnabled) {
        item(key = "net_offline_banner", contentType = "offline_banner") {
          GlassCard(
            title = "Modo 100 % Offline Activado",
            subtitle = "Tráfico externo bloqueado por software",
          ) {
            TactileOutlinedButton(onClick = { onToggleOfflineMode(false) }, modifier = Modifier.fillMaxWidth()) {
              Text("Desactivar Modo Offline", style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }
          }
        }
      }

      when (subTab) {
        0 -> {
          item(key = "net_status_main", contentType = "status_card") {
            val shortSignal =
              when {
                !network.isConnected -> "Sin señal"
                network.wifiFrequencyMhz > 0 -> HumanFriendlyLabels.describeWifiSignal(network.wifiRssiDbm)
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
                val cleanGen = HumanFriendlyLabels.describeCellularGeneration(network.mobileGeneration)
                MetricKeyValueRow(
                  "Operador",
                  if (network.mobileGeneration.isNotBlank()) "${network.mobileCarrier} • $cleanGen"
                  else network.mobileCarrier,
                )
              }
              MetricKeyValueRow("Dirección en tu red", network.localIpv4)

              val isWeakWifi = network.wifiFrequencyMhz > 0 && network.wifiRssiDbm < -70
              if (!network.isConnected || isWeakWifi || verdict.mood != HealthMood.OPTIMO) {
                NetworkStatusCureActionRow(
                  isConnected = network.isConnected,
                  isWeakWifi = isWeakWifi,
                  offlineModeEnabled = offlineModeEnabled,
                  onOpenWifiSettings = { openAndroidWifiSettings(context) },
                  onOpenMobileSettings = { openAndroidWirelessSettings(context) },
                  onRunQualityProbe = {
                    subTab = 1
                    if (!offlineModeEnabled) onRunQuickCheck()
                  },
                  onOpenFirewallTab = { subTab = 3 },
                )
              }

              Spacer(modifier = Modifier.height(10.dp))
              ExpandableTechnicalSection(toggleTitle = "Detalles avanzados de red") {
                if (network.wifiBssid.isNotBlank()) {
                  MetricKeyValueRow("Identificador Wi-Fi", network.wifiBssid.uppercase(Locale.ROOT))
                }
                if (network.localIpv6.isNotBlank() && network.localIpv6 != "No asignada") {
                  MetricKeyValueRow("Dirección IPv6", network.localIpv6)
                }
                if (network.gatewayIp.isNotBlank()) {
                  MetricKeyValueRow("Módem / router", network.gatewayIp)
                }
                if (network.dnsServers.isNotBlank()) {
                  MetricKeyValueRow("Servidores de nombres", network.dnsServers)
                }
                MetricKeyValueRow("IP pública", network.publicIp ?: "Manual")
                Spacer(modifier = Modifier.height(10.dp))
                TactileFilledTonalButton(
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
            item(key = "net_wifi_bento", contentType = "bento_row") {
              EqualHeightBentoRow {
                val needsLanPermForPing =
                  lanPermissionState.requiresRuntimePermission && !lanPermissionState.hasPermission
                val routerNote =
                  when {
                    network.routerLatencyMs != null -> "Ping router: ${network.routerLatencyMs} ms"
                    needsLanPermForPing -> "Ping router: permiso Red Local"
                    else -> "${network.wifiStandard.ifBlank { "Wi-Fi" }} (local)"
                  }
                BentoGlassTile(
                  label = "Enlace al router",
                  mainValue = "${network.wifiLinkSpeedMbps} Mbps",
                  humanNote = routerNote,
                  modifier = Modifier.weight(1f),
                  onClick = { subTab = if (needsLanPermForPing) 2 else 1 },
                )
                BentoGlassTile(
                  label = "Tipo y canal Wi-Fi",
                  mainValue = HumanFriendlyLabels.describeWifiBandFriendly(
                    HumanInsightsEngine.describeWifiBand(network.wifiFrequencyMhz),
                  ),
                  humanNote = "Canal ${network.wifiChannel}",
                  modifier = Modifier.weight(1f),
                  onClick = { openAndroidWifiSettings(context) },
                )
              }
            }

            item(key = "net_wifi_sparkline", contentType = "sparkline_card") {
              GlassCard(title = "Cobertura Wi-Fi") {
                LiveSparklineCanvas(
                  label = "Estabilidad de señal",
                  samples = if (wifiRssiHistory.size >= 2) wifiRssiHistory else listOf(network.wifiRssiDbm.toFloat(), network.wifiRssiDbm.toFloat()),
                  unit = "",
                  lineColor = nextToolsSemanticColors().success,
                  minBound = -95f,
                  maxBound = -30f,
                )
              }
            }
          } else {
            item(key = "net_mobile_bento", contentType = "bento_row") {
              EqualHeightBentoRow {
                BentoGlassTile(
                  label = "Red móvil",
                  mainValue = HumanFriendlyLabels.describeCellularGeneration(
                    network.mobileGeneration.ifBlank { network.transportType },
                  ),
                  humanNote = network.mobileCarrier.ifBlank { "Activa" },
                  modifier = Modifier.weight(1f),
                )
                BentoGlassTile(
                  label = "Señal",
                  mainValue =
                    network.mobileSignalDbm?.let { HumanFriendlyLabels.describeWifiSignal(it) }
                      ?: if (network.mobileDownstreamMbps > 0) "${network.mobileDownstreamMbps} Mbps" else "Estable",
                  humanNote =
                    if (network.mobileDownstreamMbps > 0) "Hasta ${network.mobileDownstreamMbps} Mbps"
                    else "Sin tráfico",
                  modifier = Modifier.weight(1f),
                )
              }
            }
          }

          networkStateAdvancedCards(advancedTools, isTablet = isTablet)
        }

        1 -> {
          val latMain = lastDiagnostic?.takeIf { it.averageLatencyMs > 0 }?.let { "${it.averageLatencyMs} ms" } ?: "—"
          val latNote = lastDiagnostic?.let { HumanFriendlyLabels.describeLatencyVerdict(it.averageLatencyMs) } ?: "Ideal: < 45 ms"
          val jitMain = lastDiagnostic?.let { "${it.jitterMs} ms" } ?: "—"
          val jitNote = lastDiagnostic?.let { HumanFriendlyLabels.describeJitterVerdict(it.jitterMs, it.packetLossPercent) } ?: "Ideal: 0% cortes"
          val spdMain = lastDiagnostic?.downloadSpeedMbps?.let { String.format(Locale.getDefault(), "%.1f Mbps", it) } ?: "—"
          val spdNote = lastDiagnostic?.downloadSpeedMbps?.let { HumanFriendlyLabels.describeDownloadSpeedVerdict(it.toDouble()) } ?: "Ideal: 25+ Mbps"
          val tlsMain = lastDiagnostic?.tlsCertDaysRemaining?.let { "$it días" } ?: "—"
          val tlsNote = lastDiagnostic?.tlsCertIssuer?.let { "Válido • $it" } ?: "Certificado HTTPS vigente"

          if (isTablet) {
            item(key = "net_probes_bento_tablet", contentType = "bento_row") {
              EqualHeightBentoRow {
                BentoGlassTile("Tiempo de respuesta", latMain, latNote, Modifier.weight(1f))
                BentoGlassTile("Estabilidad", jitMain, jitNote, Modifier.weight(1f))
                BentoGlassTile("Velocidad", spdMain, spdNote, Modifier.weight(1f))
                BentoGlassTile("Sitio seguro", tlsMain, tlsNote, Modifier.weight(1f))
              }
            }
          } else {
            item(key = "net_probes_bento_1", contentType = "bento_row") {
              EqualHeightBentoRow {
                BentoGlassTile("Tiempo de respuesta", latMain, latNote, Modifier.weight(1f))
                BentoGlassTile("Estabilidad", jitMain, jitNote, Modifier.weight(1f))
              }
            }
            item(key = "net_probes_bento_2", contentType = "bento_row") {
              EqualHeightBentoRow {
                BentoGlassTile("Velocidad", spdMain, spdNote, Modifier.weight(1f))
                BentoGlassTile("Sitio seguro", tlsMain, tlsNote, Modifier.weight(1f))
              }
            }
          }

          item(key = "net_probes_workspace_pair", contentType = "probes_card") {
            AdaptiveTwoColumnCardPair(
              isTablet = isTablet,
              first = {
                GlassCard(
                  title = "Pruebas de Red",
                  subtitle = "Ping = rapidez • DNS = nombres web • Seguridad = candado",
                ) {
                  AdaptiveActionRow(
                    primary = { mod ->
                      TactileButton(
                        onClick = onRunQuickCheck, enabled = !isRunningDiagnostic && !offlineModeEnabled,
                        modifier = mod, contentPadding = CompactButtonPadding,
                      ) {
                        Text(
                          text = if (isRunningDiagnostic) "Midiendo..." else "Probar calidad",
                          style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
                        )
                      }
                    },
                    secondary = { mod ->
                      TactileFilledTonalButton(
                        onClick = onRunSpeedTest, enabled = !isRunningDiagnostic && !offlineModeEnabled,
                        modifier = mod, contentPadding = CompactButtonPadding,
                      ) {
                        Text("Velocidad", style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                      }
                    },
                  )
                  Spacer(modifier = Modifier.height(12.dp))
                  OutlinedTextField(
                    value = targetHost, onValueChange = { targetHost = it },
                    label = { Text("Dominio o IP (ej. cloudflare.com)") }, singleLine = true,
                    shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth(),
                  )
                  Spacer(modifier = Modifier.height(NextToolsSpacing.inlineGap))
                  NetworkProbeServerChipsRow(selectedHost = targetHost, onSelectHost = { targetHost = it })
                  Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))
                  Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(NextToolsSpacing.inlineGap)) {
                    TactileFilledTonalButton(
                      onClick = { onRunLatency(targetHost) }, enabled = !isRunningDiagnostic && !offlineModeEnabled,
                      modifier = Modifier.weight(1f), contentPadding = CompactButtonPadding,
                    ) { Text("Ping", style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
                    TactileFilledTonalButton(
                      onClick = { onRunDns(targetHost) }, enabled = !isRunningDiagnostic && !offlineModeEnabled,
                      modifier = Modifier.weight(1f), contentPadding = CompactButtonPadding,
                    ) { Text("DNS", style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
                    TactileFilledTonalButton(
                      onClick = { onRunHttps(targetHost) }, enabled = !isRunningDiagnostic && !offlineModeEnabled,
                      modifier = Modifier.weight(1f), contentPadding = CompactButtonPadding,
                    ) { Text("Seguridad", style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
                  }
                }
              },
              second = {
                if (lastDiagnostic != null) {
                  GlassCard(title = "Resultado: ${lastDiagnostic.toolName} → ${lastDiagnostic.targetHost}") {
                    Surface(
                      color = MaterialTheme.colorScheme.surfaceContainerHighest,
                      contentColor = MaterialTheme.colorScheme.onSurface,
                      shape = MaterialTheme.shapes.small,
                      modifier = Modifier.fillMaxWidth(),
                    ) {
                      Text(
                        text = lastDiagnostic.reportLog, style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(NextToolsSpacing.consolePadding),
                      )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    TactileOutlinedButton(onClick = onSaveDiagnosticToHistory, modifier = Modifier.fillMaxWidth()) {
                      Text("Guardar en Historial", style = MaterialTheme.typography.labelLarge)
                    }
                  }
                } else {
                  NetworkProbesQualityGuideCard(isTablet = isTablet)
                }
              },
            )
          }
        }

        2 ->
          networkLanTabItems(
            context = context,
            isTablet = isTablet,
            network = network,
            lanHosts = lanHosts,
            isScanningLan = isScanningLan,
            offlineModeEnabled = offlineModeEnabled,
            lanPermission = lanPermissionState,
            onNotify = onNotifyMessage,
          )

        else ->
          networkFirewallTabItems(
            firewallState = advancedTools.firewallState,
            installedApps = advancedTools.firewallApps,
            filteredApps = filteredFirewallApps,
            searchQuery = firewallSearchQuery,
            onSearchQueryChange = { firewallSearchQuery = it },
            onLoadApps = advancedTools.onLoadFirewallApps,
            onTogglePackage = advancedTools.onToggleFirewallPackage,
            onPrepareVpnIntent = advancedTools.onPrepareFirewallVpnIntent,
            onStartFirewall = advancedTools.onStartFirewall,
            onStopFirewall = advancedTools.onStopFirewall,
            onClearAllRules = advancedTools.onClearFirewallRules,
          )
      }
    }
  }
}
