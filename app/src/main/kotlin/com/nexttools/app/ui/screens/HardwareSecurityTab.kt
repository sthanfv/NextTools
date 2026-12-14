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

/**
 * Sub-pestaña 1 de Mi Equipo: Escudo y Antivirus Real 100 % Offline.
 * Audita permisos tóxicos combinados, sideloading, firmas de depuración, rastreadores embebidos
 * y huellas SHA-256 con caché inteligente y botón Cancelar real.
 */
fun LazyListScope.hardwareSecurityItems(
  context: Context,
  report: SecurityAuditReport,
  offlineModeEnabled: Boolean,
  onStartSecurityAudit: (includeSystemApps: Boolean) -> Unit,
  onCancelSecurityAudit: () -> Unit,
  onStopAppClick: (String) -> Unit,
  onUninstallAppClick: (String) -> Unit,
  onNotify: (String) -> Unit,
) {
  item {
    GlassCard(
      title = "Escudo y Antivirus de APKs (Offline)",
      subtitle = "Analiza permisos tóxicos, apps fuera de tienda, SDKs rastreadores y huella SHA-256 sin subir archivos",
    ) {
      if (report.isScanning) {
        val progress =
          if (report.totalToScan > 0) report.scannedCount.toFloat() / report.totalToScan.toFloat()
          else 0f
        Text(
          text = "Auditando ${report.scannedCount}/${report.totalToScan} aplicaciones...",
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
          Text("Cancelar Escaneo")
        }
      } else {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Button(
            onClick = { onStartSecurityAudit(false) },
            modifier = Modifier.weight(1.25f),
          ) {
            Text("Auditar Mis Apps")
          }
          FilledTonalButton(
            onClick = { onStartSecurityAudit(true) },
            modifier = Modifier.weight(1f),
          ) {
            Text("Análisis Total")
          }
        }
      }

      report.lastScanSummary?.let { summary ->
        Spacer(modifier = Modifier.height(10.dp))
        MetricKeyValueRow("Apps analizadas", "${report.items.size}")
        MetricKeyValueRow("Riesgo alto / Revisar", "${report.highRiskCount} alto • ${report.reviewCount} revisar")
        MetricKeyValueRow("Rastreadores detectados", "${report.totalTrackersDetected} SDKs")
        Text(
          text = summary,
          style = MaterialTheme.typography.labelMedium,
          color = if (report.highRiskCount > 0) MaterialTheme.colorScheme.error else Color(0xFF10B981),
          fontWeight = FontWeight.SemiBold,
        )
      }
    }
  }

  if (report.items.isNotEmpty()) {
    item {
      GlassCard(
        title = "Resultados del Escáner (${report.items.size})",
        subtitle = "Ordenados de mayor a menor riesgo • Toca Copiar SHA-256 o comprobar solo el hash",
      ) {
        report.items.take(20).forEachIndexed { idx, app ->
          if (idx > 0) HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
          val riskColor =
            when (app.riskLevel) {
              SecurityRiskLevel.ALTO -> MaterialTheme.colorScheme.error
              SecurityRiskLevel.REVISION -> Color(0xFFF59E0B)
              SecurityRiskLevel.SEGURO -> Color(0xFF10B981)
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
                text = "${app.riskLevel.label} (${app.riskScore})",
                style = MaterialTheme.typography.labelMedium,
                color = riskColor,
                fontWeight = FontWeight.Bold,
              )
            }
            Text(
              text = "${app.installerLabel} • ${app.packageName}",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            if (app.riskReasons.isNotEmpty()) {
              Spacer(modifier = Modifier.height(4.dp))
              app.riskReasons.forEach { reason ->
                Text(
                  text = "• $reason",
                  style = MaterialTheme.typography.bodySmall,
                  color = riskColor,
                )
              }
            }
            if (app.dangerousPermissions.isNotEmpty()) {
              Text(
                text = "Permisos sensibles: ${app.dangerousPermissions.take(4).joinToString(", ")}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            if (app.detectedTrackers.isNotEmpty()) {
              Text(
                text = "Rastreadores (${app.detectedTrackers.size}): ${app.detectedTrackers.take(4).joinToString(", ")}",
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFFA78BFA),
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
                  contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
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
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                  ) {
                    Text("VirusTotal", style = MaterialTheme.typography.labelSmall)
                  }
                }
              }
              if (!app.isSystemApp) {
                FilledTonalButton(
                  onClick = { onUninstallAppClick(app.packageName) },
                  contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                ) {
                  Text("Desinstalar", style = MaterialTheme.typography.labelSmall)
                }
              } else {
                FilledTonalButton(
                  onClick = { onStopAppClick(app.packageName) },
                  contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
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
