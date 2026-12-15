package com.nexttools.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexttools.app.data.security.AppSecurityScannerRepository
import com.nexttools.app.domain.model.SecurityAuditReport
import com.nexttools.app.domain.model.SecurityRiskLevel
import com.nexttools.app.ui.components.AdaptiveActionRow
import com.nexttools.app.ui.components.CompactButtonPadding
import com.nexttools.app.ui.components.ExpandableTechnicalSection
import com.nexttools.app.ui.components.GlassCard
import com.nexttools.app.ui.components.MetricKeyValueRow
import java.util.Locale

/**
 * Sub-pestaña 1 de Equipo: Auditor de Privacidad y Permisos APK (100 % Offline),
 * con tarjetas limpias, insignias de riesgo y detalles técnicos bajo acordeón progresivo.
 */
@OptIn(ExperimentalLayoutApi::class)
fun LazyListScope.hardwareSecurityItems(
  context: Context,
  report: SecurityAuditReport,
  offlineModeEnabled: Boolean,
  onlyFindings: Boolean = false,
  onToggleOnlyFindings: (Boolean) -> Unit = {},
  onStartSecurityAudit: (includeSystemApps: Boolean) -> Unit,
  onCancelSecurityAudit: () -> Unit,
  onStopAppClick: (String) -> Unit,
  onUninstallAppClick: (String) -> Unit,
  onNotify: (String) -> Unit,
) {
  item(key = "sec_header") {
    GlassCard(
      title = "Auditor de Privacidad APK",
      subtitle = "Permisos, origen externo, rastreadores y SHA-256 offline",
    ) {
      if (report.isScanning) {
        val progress =
          if (report.totalToScan > 0) report.scannedCount.toFloat() / report.totalToScan.toFloat()
          else 0f
        Text(
          text = "Auditando ${report.scannedCount}/${report.totalToScan}...",
          style = MaterialTheme.typography.bodyMedium,
          fontWeight = FontWeight.SemiBold,
        )
        Spacer(modifier = Modifier.height(8.dp))
        LinearProgressIndicator(
          progress = { progress.coerceIn(0f, 1f) },
          modifier = Modifier.fillMaxWidth().height(8.dp),
          strokeCap = StrokeCap.Round,
        )
        Spacer(modifier = Modifier.height(12.dp))
        OutlinedButton(onClick = onCancelSecurityAudit, modifier = Modifier.fillMaxWidth()) {
          Text("Cancelar", style = MaterialTheme.typography.labelLarge)
        }
      } else {
        AdaptiveActionRow(
          primary = { mod ->
            Button(
              onClick = { onStartSecurityAudit(false) },
              modifier = mod,
              contentPadding = CompactButtonPadding,
            ) {
              Text(
                text = "Auditar Mis Apps",
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
              )
            }
          },
          secondary = { mod ->
            FilledTonalButton(
              onClick = { onStartSecurityAudit(true) },
              modifier = mod,
              contentPadding = CompactButtonPadding,
            ) {
              Text(
                text = "Incluir Sistema",
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
              )
            }
          },
        )
      }

      if (report.items.isNotEmpty()) {
        Spacer(modifier = Modifier.height(12.dp))
        MetricKeyValueRow("Analizadas", "${report.items.size} apps")
        MetricKeyValueRow(
          "Hallazgos",
          "${report.highRiskCount} riesgo alto • ${report.reviewCount} por revisar",
        )
        MetricKeyValueRow("Rastreadores", "${report.totalTrackersDetected} SDKs detectados")
      }
    }
  }

  if (report.items.isNotEmpty()) {
    val findingsList =
      report.items.filter { it.riskLevel != SecurityRiskLevel.SEGURO || it.riskReasons.isNotEmpty() }
    val visibleItems = if (onlyFindings) findingsList else report.items

    item(key = "sec_filters") {
      GlassCard(title = "Resultados (${visibleItems.size})") {
        FlowRow(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          FilterChip(
            selected = !onlyFindings,
            onClick = { onToggleOnlyFindings(false) },
            label = { Text("Todas (${report.items.size})", maxLines = 1) },
          )
          FilterChip(
            selected = onlyFindings,
            onClick = { onToggleOnlyFindings(true) },
            label = { Text("Con avisos (${findingsList.size})", maxLines = 1) },
          )
        }
        if (visibleItems.isEmpty()) {
          Spacer(modifier = Modifier.height(10.dp))
          Text(
            text = "Ninguna aplicación presenta alertas de privacidad o permisos.",
            style = MaterialTheme.typography.bodyMedium,
            color = Color(0xFF059669),
          )
        }
      }
    }

    items(items = visibleItems, key = { "sec_item_${it.packageName}" }) { app ->
      val riskColor =
        when (app.riskLevel) {
          SecurityRiskLevel.ALTO -> MaterialTheme.colorScheme.error
          SecurityRiskLevel.REVISION -> Color(0xFFD97706)
          SecurityRiskLevel.SEGURO -> Color(0xFF059669)
        }
      val metaLine =
        buildString {
          append(app.installerLabel)
          if (app.totalApkSizeMb > 0f) {
            append(String.format(Locale.getDefault(), " • %.1f MB", app.totalApkSizeMb))
          }
          if (app.targetSdk > 0) append(" • API ${app.targetSdk}")
        }

      GlassCard {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = app.appName,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(end = 10.dp),
          )
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = riskColor.copy(alpha = 0.14f),
          ) {
            Text(
              text =
                if (app.riskScore > 0) "${app.riskLevel.label} (${app.riskScore})"
                else app.riskLevel.label,
              style = MaterialTheme.typography.labelMedium,
              color = riskColor,
              fontWeight = FontWeight.SemiBold,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            )
          }
        }

        Spacer(modifier = Modifier.height(4.dp))
        Text(
          text = metaLine,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )

        Spacer(modifier = Modifier.height(10.dp))
        val detailLabel =
          when {
            app.riskReasons.isNotEmpty() -> "Hallazgos (${app.riskReasons.size}) y acciones"
            app.detectedTrackers.isNotEmpty() -> "SDKs (${app.detectedTrackers.size}) y acciones"
            else -> "Huella SHA-256 y acciones"
          }
        ExpandableTechnicalSection(
          toggleTitle = detailLabel,
          initialExpanded = app.riskLevel == SecurityRiskLevel.ALTO,
        ) {
          if (app.riskReasons.isNotEmpty()) {
            app.riskReasons.forEach { reason ->
              Text(text = "• $reason", style = MaterialTheme.typography.bodyMedium, color = riskColor)
              Spacer(modifier = Modifier.height(4.dp))
            }
          }
          if (app.riskLevel != SecurityRiskLevel.SEGURO && app.dangerousPermissions.isNotEmpty()) {
            Text(
              text = "Permisos sensibles: ${app.dangerousPermissions.take(4).joinToString(", ")}",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(4.dp))
          }
          if (app.detectedTrackers.isNotEmpty()) {
            Text(
              text = "SDKs (${app.detectedTrackers.size}): ${app.detectedTrackers.take(3).joinToString(", ")}",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.tertiary,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(6.dp))
          }
          FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            if (app.apkSha256.isNotBlank()) {
              OutlinedButton(
                onClick = {
                  runCatching {
                    val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cb.setPrimaryClip(ClipData.newPlainText("SHA-256 APK", app.apkSha256))
                    onNotify("SHA-256 copiado: ${app.apkSha256.take(16)}...")
                  }
                },
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
              ) {
                Text("SHA-256", style = MaterialTheme.typography.labelMedium, maxLines = 1)
              }
              if (!offlineModeEnabled) {
                OutlinedButton(
                  onClick = {
                    val url = AppSecurityScannerRepository.buildHashLookupUrl(app.apkSha256)
                    if (url != null) {
                      val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                      runCatching { context.startActivity(intent) }.onFailure {
                        onNotify("No se encontró navegador para consultar huella SHA-256.")
                      }
                    }
                  },
                  contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                ) {
                  Text("Consultar Hash", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                }
              }
            }
            if (!app.isSystemApp) {
              FilledTonalButton(
                onClick = { onUninstallAppClick(app.packageName) },
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
              ) {
                Text("Desinstalar", style = MaterialTheme.typography.labelMedium, maxLines = 1)
              }
            } else {
              FilledTonalButton(
                onClick = { onStopAppClick(app.packageName) },
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
              ) {
                Text("Ajustes", style = MaterialTheme.typography.labelMedium, maxLines = 1)
              }
            }
          }
        }
      }
    }
  }
}
