package com.nexttools.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexttools.app.data.network.DnsBenchmarkEntry
import com.nexttools.app.data.network.DnsComparisonReport
import com.nexttools.app.data.network.NetworkDnsAndStabilityProbes
import com.nexttools.app.ui.components.AdaptiveActionRow
import com.nexttools.app.ui.components.CalmGroupDivider
import com.nexttools.app.ui.components.CalmGroupedCard
import com.nexttools.app.ui.components.CompactButtonPadding
import com.nexttools.app.ui.components.NextToolsIcons
import com.nexttools.app.ui.components.TactileFilledTonalButton
import com.nexttools.app.ui.components.TactileOutlinedButton
import com.nexttools.app.ui.theme.NextToolsSpacing
import com.nexttools.app.ui.theme.nextToolsSemanticColors
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Tarjeta calma de comparativa real de velocidad DNS (Sistema vs Cloudflare, Google y Quad9)
 * con clasificación más-rápido-primero y acceso directo a los ajustes de DNS privado de Android.
 */
@Composable
internal fun NetworkDnsComparatorCard(
  targetDomain: String,
  offlineModeEnabled: Boolean,
  onNotify: (String) -> Unit,
) {
  val context = LocalContext.current
  val coroutineScope = rememberCoroutineScope()
  val semantic = nextToolsSemanticColors()
  val opLock = remember { AtomicBoolean(false) }

  var isComparing by remember { mutableStateOf(false) }
  var report by remember { mutableStateOf<DnsComparisonReport?>(null) }

  CalmGroupedCard {
    Column(
      modifier =
        Modifier
          .fillMaxWidth()
          .padding(horizontal = NextToolsSpacing.cardHorizontal, vertical = NextToolsSpacing.cardVertical),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "Comparador de velocidad DNS",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text = "Compara tu DNS actual frente a Cloudflare, Google y Quad9 (HTTPS)",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        report?.let { current ->
          Spacer(modifier = Modifier.width(8.dp))
          Surface(
            shape = MaterialTheme.shapes.small,
            color = semantic.success.copy(alpha = 0.14f),
          ) {
            Text(
              text = current.fastestProviderLabel,
              style = MaterialTheme.typography.labelSmall,
              fontWeight = FontWeight.SemiBold,
              color = semantic.success,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            )
          }
        }
      }

      Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))
      AdaptiveActionRow(
        primary = { mod ->
          TactileFilledTonalButton(
            enabled = !isComparing && !offlineModeEnabled,
            onClick = {
              if (offlineModeEnabled) {
                onNotify("Modo 100 % Offline activo: bloqueada cualquier consulta DNS externa.")
                return@TactileFilledTonalButton
              }
              if (!opLock.compareAndSet(false, true)) return@TactileFilledTonalButton
              isComparing = true
              coroutineScope.launch {
                try {
                  val res = NetworkDnsAndStabilityProbes.runDnsSpeedComparison(targetDomain)
                  report = res
                  onNotify("DNS más rápido: ${res.fastestProviderLabel}.")
                } catch (ce: CancellationException) {
                  throw ce
                } catch (_: Exception) {
                  onNotify("No se pudo completar la comparativa DNS en este momento.")
                } finally {
                  opLock.set(false)
                  isComparing = false
                }
              }
            },
            modifier = mod.testTag("network_compare_dns_button"),
            contentPadding = CompactButtonPadding,
          ) {
            Icon(NextToolsIcons.NetworkRadar, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = if (isComparing) "Comparando..." else "Comparar DNS",
              style = MaterialTheme.typography.labelLarge,
              maxLines = 1,
              softWrap = false,
              overflow = TextOverflow.Ellipsis,
            )
          }
        },
        secondary = { mod ->
          TactileOutlinedButton(
            onClick = { openAndroidWirelessSettings(context) },
            modifier = mod.testTag("network_private_dns_settings_button"),
            contentPadding = CompactButtonPadding,
          ) {
            Text(
              text = "Ajustes DNS privado",
              style = MaterialTheme.typography.labelLarge,
              maxLines = 1,
              softWrap = false,
              overflow = TextOverflow.Ellipsis,
            )
          }
        },
      )

      report?.let { current ->
        Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))
        current.entries.forEachIndexed { index, entry ->
          if (index > 0) CalmGroupDivider()
          DnsBenchmarkEntryRow(entry = entry)
        }
        Spacer(modifier = Modifier.height(NextToolsSpacing.inlineGap))
        Surface(
          shape = MaterialTheme.shapes.small,
          color = MaterialTheme.colorScheme.surfaceContainerHighest,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            text = current.recommendation,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
          )
        }
      }
    }
  }
}

@Composable
private fun DnsBenchmarkEntryRow(entry: DnsBenchmarkEntry) {
  val semantic = nextToolsSemanticColors()
  Row(
    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = entry.providerName,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = if (entry.fastest) FontWeight.SemiBold else FontWeight.Medium,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        text = entry.endpointLabel,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
    Spacer(modifier = Modifier.width(10.dp))
    val badgeBg =
      when {
        !entry.reachable -> MaterialTheme.colorScheme.error.copy(alpha = 0.12f)
        entry.fastest -> semantic.success.copy(alpha = 0.16f)
        else -> MaterialTheme.colorScheme.surfaceContainerHighest
      }
    val badgeFg =
      when {
        !entry.reachable -> MaterialTheme.colorScheme.error
        entry.fastest -> semantic.success
        else -> MaterialTheme.colorScheme.onSurfaceVariant
      }
    val label =
      when {
        !entry.reachable || entry.latencyMs == null -> "Sin respuesta"
        entry.fastest -> "${entry.latencyMs} ms • Más rápido"
        else -> "${entry.latencyMs} ms"
      }
    Surface(shape = MaterialTheme.shapes.small, color = badgeBg) {
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
        color = badgeFg,
        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
      )
    }
  }
}
