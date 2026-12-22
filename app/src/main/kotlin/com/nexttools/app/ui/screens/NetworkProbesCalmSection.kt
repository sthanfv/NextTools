package com.nexttools.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexttools.app.domain.model.NetworkDiagnosticResult
import com.nexttools.app.ui.components.AdaptiveActionRow
import com.nexttools.app.ui.components.AdaptiveTwoColumnCardPair
import com.nexttools.app.ui.components.CalmGroupedCard
import com.nexttools.app.ui.components.CalmSectionHeader
import com.nexttools.app.ui.components.CompactButtonPadding
import com.nexttools.app.ui.components.TactileButton
import com.nexttools.app.ui.components.TactileFilledTonalButton
import com.nexttools.app.ui.components.TactileOutlinedButton
import com.nexttools.app.ui.theme.NextToolsSpacing

/**
 * Sección Material 3 Calma para la pestaña Internet → Pruebas (calidad 8×, velocidad, Ping, DNS y HTTPS).
 */
@Composable
internal fun NetworkProbesCalmWorkspace(
  isTablet: Boolean,
  targetHost: String,
  onTargetHostChange: (String) -> Unit,
  isRunningDiagnostic: Boolean,
  offlineModeEnabled: Boolean,
  lastDiagnostic: NetworkDiagnosticResult?,
  onRunQuickCheck: () -> Unit,
  onRunSpeedTest: () -> Unit,
  onRunLatency: (String) -> Unit,
  onRunDns: (String) -> Unit,
  onRunHttps: (String) -> Unit,
  onSaveDiagnosticToHistory: () -> Unit,
) {
  Column(modifier = Modifier.fillMaxWidth()) {
    CalmSectionHeader("Calidad y pruebas de red")
    Spacer(modifier = Modifier.height(6.dp))
    AdaptiveTwoColumnCardPair(
      isTablet = isTablet,
      first = {
        CalmGroupedCard {
          Column(
            modifier =
              Modifier
                .fillMaxWidth()
                .padding(horizontal = NextToolsSpacing.cardHorizontal, vertical = NextToolsSpacing.cardVertical),
          ) {
            Text(
              text = "Pruebas de Red",
              style = MaterialTheme.typography.titleSmall,
              color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
              text = "Ping = rapidez • DNS = nombres web • Seguridad = candado",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))
            AdaptiveActionRow(
              primary = { mod ->
                TactileButton(
                  onClick = onRunQuickCheck,
                  enabled = !isRunningDiagnostic && !offlineModeEnabled,
                  modifier = mod,
                  contentPadding = CompactButtonPadding,
                ) {
                  Text(
                    text = if (isRunningDiagnostic) "Midiendo..." else "Probar calidad",
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
              },
              secondary = { mod ->
                TactileFilledTonalButton(
                  onClick = onRunSpeedTest,
                  enabled = !isRunningDiagnostic && !offlineModeEnabled,
                  modifier = mod,
                  contentPadding = CompactButtonPadding,
                ) {
                  Text(
                    text = "Velocidad",
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
              },
            )
            Spacer(modifier = Modifier.height(12.dp))
            OutlinedTextField(
              value = targetHost,
              onValueChange = onTargetHostChange,
              label = { Text("Dominio o IP (ej. cloudflare.com)") },
              singleLine = true,
              shape = MaterialTheme.shapes.small,
              modifier = Modifier.fillMaxWidth(),
            )
            Spacer(modifier = Modifier.height(NextToolsSpacing.inlineGap))
            NetworkProbeServerChipsRow(selectedHost = targetHost, onSelectHost = onTargetHostChange)
            Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(NextToolsSpacing.inlineGap),
            ) {
              TactileFilledTonalButton(
                onClick = { onRunLatency(targetHost) },
                enabled = !isRunningDiagnostic && !offlineModeEnabled,
                modifier = Modifier.weight(1f),
                contentPadding = CompactButtonPadding,
              ) {
                Text("Ping", style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
              }
              TactileFilledTonalButton(
                onClick = { onRunDns(targetHost) },
                enabled = !isRunningDiagnostic && !offlineModeEnabled,
                modifier = Modifier.weight(1f),
                contentPadding = CompactButtonPadding,
              ) {
                Text("DNS", style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
              }
              TactileFilledTonalButton(
                onClick = { onRunHttps(targetHost) },
                enabled = !isRunningDiagnostic && !offlineModeEnabled,
                modifier = Modifier.weight(1f),
                contentPadding = CompactButtonPadding,
              ) {
                Text("Seguridad", style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
              }
            }
          }
        }
      },
      second = {
        if (lastDiagnostic != null) {
          CalmGroupedCard {
            Column(
              modifier =
                Modifier
                  .fillMaxWidth()
                  .padding(horizontal = NextToolsSpacing.cardHorizontal, vertical = NextToolsSpacing.cardVertical),
            ) {
              Text(
                text = "Resultado: ${lastDiagnostic.toolName} → ${lastDiagnostic.targetHost}",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
              )
              Spacer(modifier = Modifier.height(10.dp))
              Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                contentColor = MaterialTheme.colorScheme.onSurface,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth(),
              ) {
                Text(
                  text = lastDiagnostic.reportLog,
                  style = MaterialTheme.typography.bodySmall,
                  fontFamily = FontFamily.Monospace,
                  color = MaterialTheme.colorScheme.onSurface,
                  modifier = Modifier.padding(NextToolsSpacing.consolePadding),
                )
              }
              Spacer(modifier = Modifier.height(12.dp))
              TactileOutlinedButton(onClick = onSaveDiagnosticToHistory, modifier = Modifier.fillMaxWidth()) {
                Text("Guardar en Historial", style = MaterialTheme.typography.labelLarge)
              }
            }
          }
        } else {
          NetworkProbesQualityGuideCard(isTablet = isTablet)
        }
      },
    )
  }
}
