package com.nexttools.app.ui.components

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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexttools.app.data.security.AppSecurityScannerRepository
import com.nexttools.app.domain.model.ExternalApkAuditSummary
import com.nexttools.app.domain.model.SecurityRiskLevel
import com.nexttools.app.ui.theme.NextToolsSpacing
import java.util.Locale

/**
 * Tarjeta dedicada dentro de *Mi Equipo → Escudo* para mostrar el diagnóstico 100 % offline
 * de un archivo `.apk` externo antes de que el usuario decida instalarlo.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExternalApkAuditResultCard(
  context: Context,
  isInspecting: Boolean,
  summary: ExternalApkAuditSummary?,
  offlineModeEnabled: Boolean,
  onClear: () -> Unit,
  onNotify: (String) -> Unit,
) {
  if (!isInspecting && summary == null) return

  GlassCard(
    title = "Revisión de instalador APK externo",
    subtitle = "Análisis preventivo 100 % local antes de instalar en tu teléfono",
  ) {
    if (isInspecting) {
      Text(
        text = "Inspeccionando permisos, certificado, rastreadores y huella SHA-256...",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface,
      )
      Spacer(modifier = Modifier.height(8.dp))
      LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
      return@GlassCard
    }

    val current = summary ?: return@GlassCard
    val app = current.auditItem
    val riskColor =
      when (app.riskLevel) {
        SecurityRiskLevel.ALTO -> MaterialTheme.colorScheme.error
        SecurityRiskLevel.REVISION -> Color(0xFFD97706)
        SecurityRiskLevel.SEGURO -> Color(0xFF059669)
      }

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = "${app.appName} (${current.versionName})",
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f).padding(end = 10.dp),
      )
      Surface(
        shape = MaterialTheme.shapes.small,
        color = riskColor.copy(alpha = 0.14f),
        contentColor = riskColor,
      ) {
        Text(
          text = if (app.riskScore > 0) "${app.riskLevel.label} (${app.riskScore})" else app.riskLevel.label,
          style = MaterialTheme.typography.labelMedium,
          color = riskColor,
          fontWeight = FontWeight.SemiBold,
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
      }
    }

    Spacer(modifier = Modifier.height(6.dp))
    val installStatus = if (current.alreadyInstalledOnDevice) "Ya existe en el teléfono" else "No instalada"
    MetricKeyValueRow("Archivo", "${current.fileName} • ${String.format(Locale.getDefault(), "%.1f MB", app.totalApkSizeMb)}")
    MetricKeyValueRow("Paquete", "${app.packageName} ($installStatus)")
    if (app.targetSdk > 0) {
      MetricKeyValueRow("Nivel SDK destino", "Android API ${app.targetSdk}")
    }

    if (app.riskReasons.isNotEmpty()) {
      Spacer(modifier = Modifier.height(6.dp))
      app.riskReasons.forEach { reason ->
        Text(text = "• $reason", style = MaterialTheme.typography.bodySmall, color = riskColor)
      }
    }
    if (app.dangerousPermissions.isNotEmpty()) {
      Spacer(modifier = Modifier.height(4.dp))
      Text(
        text = "Permisos sensibles: ${app.dangerousPermissions.joinToString(", ")}",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    if (app.detectedTrackers.isNotEmpty()) {
      Spacer(modifier = Modifier.height(4.dp))
      Text(
        text = "Rastreadores detectados (${app.detectedTrackers.size}): ${app.detectedTrackers.take(4).joinToString(", ")}",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.tertiary,
      )
    }

    Spacer(modifier = Modifier.height(10.dp))
    FlowRow(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(NextToolsSpacing.chipHorizontalGap),
      verticalArrangement = Arrangement.spacedBy(NextToolsSpacing.chipVerticalGap),
    ) {
      if (app.apkSha256.isNotBlank()) {
        TactileOutlinedButton(
          onClick = {
            runCatching {
              val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
              cb.setPrimaryClip(ClipData.newPlainText("SHA-256 APK", app.apkSha256))
              onNotify("SHA-256 copiado: ${app.apkSha256.take(16)}...")
            }
          },
          contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        ) {
          Text("Copiar SHA-256", style = MaterialTheme.typography.labelMedium, maxLines = 1)
        }
        if (!offlineModeEnabled) {
          TactileOutlinedButton(
            onClick = {
              val url = AppSecurityScannerRepository.buildHashLookupUrl(app.apkSha256)
              if (url != null) {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { context.startActivity(intent) }.onFailure {
                  onNotify("No se encontró un navegador disponible.")
                }
              }
            },
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
          ) {
            Text("Consultar en VirusTotal", style = MaterialTheme.typography.labelMedium, maxLines = 1)
          }
        }
      }
      TactileTextButton(onClick = onClear) {
        Text("Cerrar revisión", style = MaterialTheme.typography.labelMedium, maxLines = 1)
      }
    }
  }
}
