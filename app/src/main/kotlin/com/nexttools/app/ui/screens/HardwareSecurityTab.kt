package com.nexttools.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexttools.app.data.security.AppSecurityScannerRepository
import com.nexttools.app.domain.model.AppSecurityAuditItem
import com.nexttools.app.domain.model.SecurityAuditReport
import com.nexttools.app.domain.model.SecurityRiskLevel
import com.nexttools.app.ui.components.AdaptiveActionRow
import com.nexttools.app.ui.components.CompactButtonPadding
import com.nexttools.app.ui.components.ExpandableTechnicalSection
import com.nexttools.app.ui.components.ExternalApkAuditResultCard
import com.nexttools.app.ui.components.GlassCard
import com.nexttools.app.ui.components.MetricKeyValueRow
import com.nexttools.app.ui.components.TactileButton
import com.nexttools.app.ui.components.TactileFilledTonalButton
import com.nexttools.app.ui.components.TactileFilterChip
import com.nexttools.app.ui.components.TactileOutlinedButton
import androidx.compose.ui.platform.LocalLocale
import com.nexttools.app.ui.theme.NextToolsSpacing
import com.nexttools.app.ui.theme.nextToolsSemanticColors

/**
 * Sub-pestaña 1 de Equipo: Auditor de Privacidad y Permisos APK (100 % Offline),
 * con tarjetas limpias, insignias de riesgo y detalles técnicos bajo acordeón progresivo.
 */
@OptIn(ExperimentalLayoutApi::class)
fun LazyListScope.hardwareSecurityItems(
  context: Context,
  report: SecurityAuditReport,
  findingsList: List<AppSecurityAuditItem> =
    report.items.filter { it.riskLevel != SecurityRiskLevel.SEGURO || it.riskReasons.isNotEmpty() },
  offlineModeEnabled: Boolean,
  onlyFindings: Boolean = false,
  onToggleOnlyFindings: (Boolean) -> Unit = {},
  onStartSecurityAudit: (includeSystemApps: Boolean) -> Unit,
  onCancelSecurityAudit: () -> Unit,
  onOpenAppDetailsClick: (String) -> Unit,
  onUninstallAppClick: (String) -> Unit,
  onPickExternalApkClick: () -> Unit = {},
  onInstallExternalApkClick: () -> Unit = {},
  onClearExternalApkAudit: () -> Unit = {},
  privilegedReady: Boolean = false,
  onRestrictBackgroundClick: (String) -> Unit = {},
  onRestrictBackgroundBatchClick: (com.nexttools.app.data.security.SafeBatchRestrictionPlan) -> Unit = {},
  onNotify: (String) -> Unit,
) {
  if (report.isInspectingExternalApk || report.externalApkAudit != null) {
    item(key = "sec_external_apk_card", contentType = "sec_external_apk") {
      ExternalApkAuditResultCard(
        context = context,
        isInspecting = report.isInspectingExternalApk,
        summary = report.externalApkAudit,
        offlineModeEnabled = offlineModeEnabled,
        onInstallClick = onInstallExternalApkClick,
        onUninstallExistingClick = onUninstallAppClick,
        onClear = onClearExternalApkAudit,
        onNotify = onNotify,
      )
    }
  }

  item(key = "sec_header", contentType = "sec_header") {
    GlassCard(
      title = "Seguridad de tus apps",
      subtitle = "Revisa permisos delicados, apps externas y rastreadores sin usar Internet",
    ) {
      if (report.isScanning) {
        val progress =
          if (report.totalToScan > 0) report.scannedCount.toFloat() / report.totalToScan.toFloat()
          else 0f
        Text(
          text = "Revisando ${report.scannedCount} de ${report.totalToScan} apps...",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurface,
          fontWeight = FontWeight.SemiBold,
        )
        Spacer(modifier = Modifier.height(8.dp))
        LinearProgressIndicator(
          progress = { progress.coerceIn(0f, 1f) },
          modifier = Modifier.fillMaxWidth().height(8.dp),
          strokeCap = StrokeCap.Round,
        )
        Spacer(modifier = Modifier.height(12.dp))
        TactileOutlinedButton(onClick = onCancelSecurityAudit, modifier = Modifier.fillMaxWidth()) {
          Text("Cancelar", style = MaterialTheme.typography.labelLarge)
        }
      } else {
        AdaptiveActionRow(
          primary = { mod ->
            TactileButton(
              onClick = { onStartSecurityAudit(false) },
              modifier = mod,
              contentPadding = CompactButtonPadding,
            ) {
              Text(
                text = "Revisar Mis Apps",
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
              )
            }
          },
          secondary = { mod ->
            TactileFilledTonalButton(
              onClick = { onStartSecurityAudit(true) },
              modifier = mod,
              contentPadding = CompactButtonPadding,
            ) {
              Text(
                text = "Incluir del sistema",
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
              )
            }
          },
        )
        Spacer(modifier = Modifier.height(8.dp))
        TactileOutlinedButton(
          onClick = onPickExternalApkClick,
          enabled = !report.isInspectingExternalApk,
          modifier = Modifier.fillMaxWidth(),
          contentPadding = CompactButtonPadding,
        ) {
          Text(
            text =
              if (report.isInspectingExternalApk) "Verificando paquete..."
              else "Analizar e instalar .apk / .apks / .xapk",
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }

      if (report.items.isNotEmpty()) {
        Spacer(modifier = Modifier.height(12.dp))
        MetricKeyValueRow("Revisadas", "${report.items.size} apps")
        MetricKeyValueRow(
          "Avisos",
          "${report.highRiskCount} importantes • ${report.reviewCount} por revisar",
        )
        MetricKeyValueRow("Rastreadores", "${report.totalTrackersDetected} encontrados")
      }
    }
  }

  item(key = "sec_autostart_radar", contentType = "autostart_radar") {
    HardwareAutostartRadarCard(
      privilegedReady = privilegedReady,
      onOpenAppDetailsClick = onOpenAppDetailsClick,
      onRestrictBackgroundClick = onRestrictBackgroundClick,
      onRestrictBackgroundBatchClick = onRestrictBackgroundBatchClick,
      onNotify = onNotify,
    )
  }

  if (report.items.isNotEmpty()) {
    val visibleItems = if (onlyFindings) findingsList else report.items

    item(key = "sec_filters", contentType = "sec_filters") {
      GlassCard(title = "Resultados (${visibleItems.size})") {
        FlowRow(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(NextToolsSpacing.chipHorizontalGap),
          verticalArrangement = Arrangement.spacedBy(NextToolsSpacing.chipVerticalGap),
        ) {
          TactileFilterChip(
            selected = !onlyFindings,
            onClick = { onToggleOnlyFindings(false) },
            label = { Text("Todas (${report.items.size})", maxLines = 1) },
          )
          TactileFilterChip(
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
            color = nextToolsSemanticColors().success,
          )
        }
      }
    }

    items(
      items = visibleItems,
      key = { "sec_item_${it.packageName}" },
      contentType = { "security_app_card" },
    ) { app ->
      val semantic = nextToolsSemanticColors()
      val riskColor =
        when (app.riskLevel) {
          SecurityRiskLevel.ALTO -> MaterialTheme.colorScheme.error
          SecurityRiskLevel.REVISION -> semantic.warning
          SecurityRiskLevel.SEGURO -> semantic.success
        }
      val locale = LocalLocale.current.platformLocale
      val metaLine =
        buildString {
          append(app.installerLabel)
          if (app.totalApkSizeMb > 0f) {
            append(String.format(locale, " • %.1f MB", app.totalApkSizeMb))
          }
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
            shape = MaterialTheme.shapes.small,
            color = riskColor.copy(alpha = 0.14f),
            contentColor = riskColor,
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
            app.riskReasons.isNotEmpty() -> "Ver avisos (${app.riskReasons.size}) y opciones"
            app.detectedTrackers.isNotEmpty() -> "Ver rastreadores (${app.detectedTrackers.size}) y opciones"
            else -> "Ver verificación y opciones"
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
              text = "Permisos delicados: ${app.dangerousPermissions.take(4).joinToString(", ")}",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(4.dp))
          }
          if (app.detectedTrackers.isNotEmpty()) {
            Text(
              text = "Rastreadores (${app.detectedTrackers.size}): ${app.detectedTrackers.take(3).joinToString(", ")}",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.tertiary,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(6.dp))
          }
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
                    cb.setPrimaryClip(ClipData.newPlainText("Código de verificación", app.apkSha256))
                    onNotify("Código de verificación copiado: ${app.apkSha256.take(16)}...")
                  }
                },
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
              ) {
                Text("Copiar código", style = MaterialTheme.typography.labelMedium, maxLines = 1)
              }
              if (!offlineModeEnabled) {
                TactileOutlinedButton(
                  onClick = {
                    val url = AppSecurityScannerRepository.buildHashLookupUrl(app.apkSha256)
                    if (url != null) {
                      val intent = Intent(Intent.ACTION_VIEW, url.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                      runCatching { context.startActivity(intent) }.onFailure {
                        onNotify("No se encontró un navegador para verificar esta aplicación.")
                      }
                    }
                  },
                  contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                ) {
                  Text("Verificar en línea", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                }
              }
            }
            if (!app.isSystemApp) {
              TactileFilledTonalButton(
                onClick = { onUninstallAppClick(app.packageName) },
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
              ) {
                Text("Desinstalar", style = MaterialTheme.typography.labelMedium, maxLines = 1)
              }
            } else {
              TactileFilledTonalButton(
                onClick = { onOpenAppDetailsClick(app.packageName) },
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
