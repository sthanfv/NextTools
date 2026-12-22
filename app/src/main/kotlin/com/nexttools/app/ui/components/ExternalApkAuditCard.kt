package com.nexttools.app.ui.components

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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexttools.app.data.security.AppSecurityScannerRepository
import com.nexttools.app.data.security.SignatureTrustStatus
import com.nexttools.app.domain.model.ExternalApkAuditSummary
import com.nexttools.app.domain.model.SecurityRiskLevel
import androidx.compose.ui.platform.LocalLocale
import com.nexttools.app.ui.theme.NextToolsSpacing
import com.nexttools.app.ui.theme.nextToolsSemanticColors

/**
 * Tarjeta dedicada del Instalador y Auditor Pre-Vuelo en *Mi Equipo → Escudo*:
 * exhibe autenticidad X.509 frente a la versión instalada, compatibilidad ABI/SDK, permisos nuevos
 * en actualizaciones, módulos Split APK (`.apks` / `.apkm` / `.xapk`), rastreadores y sesión `PackageInstaller`.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExternalApkAuditResultCard(
  context: Context,
  isInspecting: Boolean,
  summary: ExternalApkAuditSummary?,
  offlineModeEnabled: Boolean,
  onInstallClick: () -> Unit,
  onUninstallExistingClick: (String) -> Unit,
  onClear: () -> Unit,
  onNotify: (String) -> Unit,
) {
  if (!isInspecting && summary == null) return

  GlassCard(
    title = "Instalador y Auditor APK Verificado",
    subtitle = "Comprobación criptográfica X.509, compatibilidad física y sesión oficial Android",
  ) {
    if (isInspecting) {
      Text(
        text = "Verificando firma X.509, procesador ABI, módulos Split, permisos y huella SHA-256...",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface,
      )
      Spacer(modifier = Modifier.height(8.dp))
      LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
      return@GlassCard
    }

    val current = summary ?: return@GlassCard
    val app = current.auditItem
    val semantic = nextToolsSemanticColors()
    val riskColor =
      when (app.riskLevel) {
        SecurityRiskLevel.ALTO -> MaterialTheme.colorScheme.error
        SecurityRiskLevel.REVISION -> semantic.warning
        SecurityRiskLevel.SEGURO -> semantic.success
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
    val locale = LocalLocale.current.platformLocale
    val pkgType = if (current.isSplitBundle) "Split APK (${current.splitCount} partes)" else "APK único"
    val sizeText = String.format(locale, "%.1f MB", app.totalApkSizeMb)
    val versionLine =
      if (current.alreadyInstalledOnDevice && !current.installedVersionName.isNullOrBlank()) {
        "${current.versionTransition.label}: v${current.installedVersionName} → v${current.versionName}"
      } else {
        "${current.versionTransition.label}: v${current.versionName} (código ${current.versionCode})"
      }

    MetricKeyValueRow("Archivo", "${current.fileName} • $pkgType • $sizeText")
    MetricKeyValueRow("Paquete", app.packageName)
    MetricKeyValueRow("Operación", versionLine)
    MetricKeyValueRow("Firma X.509", current.signatureTrust.label)
    MetricKeyValueRow("Procesador (ABI)", current.compatibility.abiSummary)
    MetricKeyValueRow("Sistema Android", current.compatibility.sdkSummary)

    if (current.newlyAddedPermissions.isNotEmpty()) {
      Spacer(modifier = Modifier.height(6.dp))
      Text(
        text = "Permisos nuevos en esta versión: ${current.newlyAddedPermissions.joinToString(", ")}",
        style = MaterialTheme.typography.bodySmall,
        fontWeight = FontWeight.SemiBold,
        color = semantic.warning,
      )
    }

    if (app.riskReasons.isNotEmpty()) {
      Spacer(modifier = Modifier.height(6.dp))
      app.riskReasons.forEach { reason ->
        Text(text = "• $reason", style = MaterialTheme.typography.bodySmall, color = riskColor)
      }
    }

    ExpandableTechnicalSection(
      toggleTitle = "Ver certificado, permisos y rastreadores",
      initialExpanded = current.signatureTrust == SignatureTrustStatus.FIRMA_DIFERENTE_PELIGRO,
    ) {
      if (current.certificateSubject.isNotBlank()) {
        MetricKeyValueRow("Autor del certificado", current.certificateSubject)
      }
      if (current.certificateSha256.isNotBlank()) {
        MetricKeyValueRow("Huella X.509", "${current.certificateSha256.take(23)}...")
      }
      if (app.dangerousPermissions.isNotEmpty()) {
        Text(
          text = "Permisos sensibles: ${app.dangerousPermissions.joinToString(", ")}",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(4.dp))
      }
      if (app.detectedTrackers.isNotEmpty()) {
        Text(
          text = "Rastreadores (${app.detectedTrackers.size}): ${app.detectedTrackers.take(5).joinToString(", ")}",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.tertiary,
        )
        Spacer(modifier = Modifier.height(4.dp))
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
                val cb = context.applicationContext.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                  ?: return@runCatching
                cb.setPrimaryClip(ClipData.newPlainText("SHA-256 APK", app.apkSha256))
                onNotify("SHA-256 del paquete copiado: ${app.apkSha256.take(16)}...")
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
                  val intent = Intent(Intent.ACTION_VIEW, url.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                  runCatching { context.startActivity(intent) }.onFailure {
                    onNotify("No se encontró un navegador disponible.")
                  }
                }
              },
              contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            ) {
              Text("VirusTotal (Hash)", style = MaterialTheme.typography.labelMedium, maxLines = 1)
            }
          }
        }
        if (current.certificateSha256.isNotBlank()) {
          TactileOutlinedButton(
            onClick = {
              runCatching {
                val cb = context.applicationContext.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                  ?: return@runCatching
                cb.setPrimaryClip(ClipData.newPlainText("Huella X.509", current.certificateSha256))
                onNotify("Huella X.509 del firmante copiada.")
              }
            },
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
          ) {
            Text("Copiar firma X.509", style = MaterialTheme.typography.labelMedium, maxLines = 1)
          }
        }
      }
      if (app.apkSha256.isNotBlank() && !offlineModeEnabled) {
        Spacer(modifier = Modifier.height(6.dp))
        Text(
          text = ExternalApkSystemHandoffPolicy.VIRUSTOTAL_PRIVACY_NOTE,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }

    Spacer(modifier = Modifier.height(10.dp))
    ExternalApkInstallerActionBlock(
      context = context,
      summary = current,
      onStartInstallSession = onInstallClick,
      onUninstallExistingClick = onUninstallExistingClick,
      onNotify = onNotify,
    )

    Spacer(modifier = Modifier.height(8.dp))
    ExternalApkSystemInstallerEscapeSection(
      context = context,
      summary = current,
      onNotify = onNotify,
    )

    Spacer(modifier = Modifier.height(4.dp))
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
      TactileTextButton(onClick = onClear) {
        Text("Cerrar y limpiar temporal", style = MaterialTheme.typography.labelMedium, maxLines = 1)
      }
    }
  }
}
