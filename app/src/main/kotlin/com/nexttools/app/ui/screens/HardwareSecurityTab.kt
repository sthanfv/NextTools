package com.nexttools.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import com.nexttools.app.ui.components.GlassCard
import com.nexttools.app.ui.components.MetricKeyValueRow
import java.util.Locale

/**
 * Sub-pestaña 1 de Mi Equipo (v2.1.0): Escudo y Antivirus Offline con vista limpia,
 * filtro de hallazgos, soporte Split APKs y consulta privada por hash SHA-256.
 */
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
  item {
    GlassCard(
      title = "Escudo de APKs (Offline)",
      subtitle = "Permisos sensibles, origen, Split APKs, SDKs rastreadores y huella SHA-256 local",
    ) {
      if (report.isScanning) {
        val progress =
          if (report.totalToScan > 0) report.scannedCount.toFloat() / report.totalToScan.toFloat()
          else 0f
        Text(
          text = "Analizando ${report.scannedCount}/${report.totalToScan} aplicaciones...",
          style = MaterialTheme.typography.bodyMedium,
          fontWeight = FontWeight.SemiBold,
        )
        Spacer(modifier = Modifier.height(6.dp))
        LinearProgressIndicator(
          progress = { progress.coerceIn(0f, 1f) },
          modifier = Modifier.fillMaxWidth().height(8.dp),
          strokeCap = StrokeCap.Round,
        )
        Spacer(modifier = Modifier.height(10.dp))
        OutlinedButton(onClick = onCancelSecurityAudit, modifier = Modifier.fillMaxWidth()) {
          Text("Cancelar")
        }
      } else {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Button(onClick = { onStartSecurityAudit(false) }, modifier = Modifier.weight(1.2f)) {
            Text("Auditar Mis Apps")
          }
          FilledTonalButton(onClick = { onStartSecurityAudit(true) }, modifier = Modifier.weight(1f)) {
            Text("Incluir Sistema")
          }
        }
      }

      if (report.items.isNotEmpty()) {
        Spacer(modifier = Modifier.height(10.dp))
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

    item {
      GlassCard(title = "Resultados (${visibleItems.size})") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          FilterChip(
            selected = !onlyFindings,
            onClick = { onToggleOnlyFindings(false) },
            label = { Text("Todas (${report.items.size})") },
          )
          FilterChip(
            selected = onlyFindings,
            onClick = { onToggleOnlyFindings(true) },
            label = { Text("Con avisos (${findingsList.size})") },
          )
        }

        Spacer(modifier = Modifier.height(8.dp))
        if (visibleItems.isEmpty()) {
          Text(
            text = "Ninguna aplicación presenta alertas de riesgo.",
            style = MaterialTheme.typography.bodyMedium,
            color = Color(0xFF34D399),
          )
        } else {
          visibleItems.take(30).forEachIndexed { idx, app ->
            if (idx > 0) HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            val riskColor =
              when (app.riskLevel) {
                SecurityRiskLevel.ALTO -> MaterialTheme.colorScheme.error
                SecurityRiskLevel.REVISION -> Color(0xFFF59E0B)
                SecurityRiskLevel.SEGURO -> Color(0xFF34D399)
              }
            Column(modifier = Modifier.fillMaxWidth()) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = app.appName,
                  style = MaterialTheme.typography.bodyLarge,
                  fontWeight = FontWeight.Bold,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.weight(1f).padding(end = 8.dp),
                )
                Text(
                  text =
                    if (app.riskScore > 0) "${app.riskLevel.label} (${app.riskScore})"
                    else app.riskLevel.label,
                  style = MaterialTheme.typography.labelMedium,
                  color = riskColor,
                  fontWeight = FontWeight.Bold,
                )
              }

              val metaLine =
                buildString {
                  append(app.installerLabel)
                  if (app.totalApkSizeMb > 0f) {
                    append(String.format(Locale.getDefault(), " • %.1f MB", app.totalApkSizeMb))
                  }
                  if (app.targetSdk > 0) append(" • API ${app.targetSdk}")
                }
              Text(
                text = metaLine,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )

              if (app.riskReasons.isNotEmpty()) {
                Spacer(modifier = Modifier.height(3.dp))
                app.riskReasons.forEach { reason ->
                  Text(
                    text = "• $reason",
                    style = MaterialTheme.typography.bodySmall,
                    color = riskColor,
                  )
                }
              }

              if (app.riskLevel != SecurityRiskLevel.SEGURO && app.dangerousPermissions.isNotEmpty()) {
                Text(
                  text = "Permisos: ${app.dangerousPermissions.take(4).joinToString(", ")}",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              if (app.detectedTrackers.isNotEmpty()) {
                Text(
                  text = "SDKs (${app.detectedTrackers.size}): ${app.detectedTrackers.take(3).joinToString(", ")}",
                  style = MaterialTheme.typography.labelSmall,
                  color = Color(0xFFA78BFA),
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }

              Spacer(modifier = Modifier.height(6.dp))
              Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (app.apkSha256.isNotBlank()) {
                  OutlinedButton(
                    onClick = {
                      runCatching {
                        val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cb.setPrimaryClip(ClipData.newPlainText("SHA-256 APK", app.apkSha256))
                        onNotify("SHA-256 copiado: ${app.apkSha256.take(16)}...")
                      }
                    },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                  ) {
                    Text("SHA-256", style = MaterialTheme.typography.labelSmall)
                  }
                  if (!offlineModeEnabled) {
                    OutlinedButton(
                      onClick = {
                        val url = AppSecurityScannerRepository.buildHashLookupUrl(app.apkSha256)
                        if (url != null) {
                          val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                          runCatching { context.startActivity(intent) }.onFailure {
                            onNotify("No se encontró navegador para abrir VirusTotal.")
                          }
                        }
                      },
                      contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                      Text("VirusTotal", style = MaterialTheme.typography.labelSmall)
                    }
                  }
                }
                if (!app.isSystemApp) {
                  FilledTonalButton(
                    onClick = { onUninstallAppClick(app.packageName) },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                  ) {
                    Text("Desinstalar", style = MaterialTheme.typography.labelSmall)
                  }
                } else {
                  FilledTonalButton(
                    onClick = { onStopAppClick(app.packageName) },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                  ) {
                    Text("Detener", style = MaterialTheme.typography.labelSmall)
                  }
                }
              }
            }
          }
        }
      }
    }
  }
}
