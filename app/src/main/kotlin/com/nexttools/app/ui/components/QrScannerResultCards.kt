package com.nexttools.app.ui.components

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PersistableBundle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexttools.app.data.scanner.QrBarcodeAuditResult
import com.nexttools.app.domain.model.SecurityRiskLevel
import com.nexttools.app.ui.theme.NextToolsSpacing
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Tarjeta enriquecida con el resultado del escáner QR/Barras y su veredicto anti-phishing.
 */
@Composable
fun QrAuditResultCard(
  context: Context,
  current: QrBarcodeAuditResult,
  offlineModeEnabled: Boolean,
  onSaveScanToHistory: (title: String, summary: String, payloadJson: String) -> Unit,
  onNotify: (String) -> Unit,
) {
  var showHighRiskDialog by remember(current.rawValue, current.timestampMs) { mutableStateOf(false) }
  var revealWifiPassword by remember(current.rawValue, current.timestampMs) { mutableStateOf(false) }
  val clipboardScope = rememberCoroutineScope()

  val riskColor =
    when (current.securityRisk) {
      SecurityRiskLevel.ALTO -> MaterialTheme.colorScheme.error
      SecurityRiskLevel.REVISION -> Color(0xFFF59E0B)
      SecurityRiskLevel.SEGURO -> Color(0xFF34D399)
    }

  val openActionableUrl: (String) -> Unit = { targetUrl ->
    val uri = runCatching { Uri.parse(targetUrl) }.getOrNull()
    val scheme = uri?.scheme?.lowercase(Locale.ROOT)
    if (uri == null || scheme == null || scheme !in ALLOWED_EXTERNAL_SCHEMES) {
      onNotify("Esquema bloqueado por la política de seguridad de NextTools.")
    } else {
      runCatching {
        val intent = Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
      }.onFailure { onNotify("No se encontró aplicación para abrir este enlace.") }
    }
  }

  if (showHighRiskDialog && current.actionableUrl != null) {
    AlertDialog(
      onDismissRequest = { showHighRiskDialog = false },
      shape = MaterialTheme.shapes.extraLarge,
      title = { Text("Enlace de Riesgo Alto", color = MaterialTheme.colorScheme.error) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(NextToolsSpacing.chipVerticalGap)) {
          Text(
            text = "Este código presenta señales críticas de seguridad y no se recomienda abrirlo:",
            style = MaterialTheme.typography.bodyMedium,
          )
          current.securityWarnings.forEach { warn ->
            Text(text = "• $warn", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
          }
          Text(
            text = current.actionableUrl,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      },
      confirmButton = {
        TactileTextButton(
          onClick = {
            showHighRiskDialog = false
            openActionableUrl(current.actionableUrl)
          },
          colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
          hapticType = TactileFeedbackType.REJECT,
        ) {
          Text("Abrir bajo mi riesgo")
        }
      },
      dismissButton = {
        TactileFilledTonalButton(onClick = { showHighRiskDialog = false }) { Text("Cancelar") }
      },
    )
  }

  val hasWifiSecret = !current.wifiPassword.isNullOrBlank()
  val displayRawText =
    if (hasWifiSecret && !revealWifiPassword) {
      "WIFI:S:${current.wifiSsid.orEmpty()};T:${current.wifiSecurityType.orEmpty()};P:••••••••;;"
    } else {
      current.rawValue
    }

  GlassCard(title = "${current.semanticCategory} • ${current.formatLabel}") {
    Text(
      text = current.securitySummary,
      style = MaterialTheme.typography.bodyMedium,
      fontWeight = FontWeight.SemiBold,
      color = riskColor,
    )
    current.securityWarnings.forEach { warn ->
      Spacer(modifier = Modifier.height(3.dp))
      Text(text = "• $warn", style = MaterialTheme.typography.bodySmall, color = riskColor)
    }

    Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))
    Surface(
      shape = MaterialTheme.shapes.small,
      color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Text(
        text = displayRawText,
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.padding(NextToolsSpacing.consolePadding),
      )
    }

    if (!current.wifiSsid.isNullOrBlank()) {
      Spacer(modifier = Modifier.height(8.dp))
      MetricKeyValueRow("Red Wi-Fi (SSID)", current.wifiSsid)
      current.wifiSecurityType?.let { MetricKeyValueRow("Seguridad", it) }
      if (hasWifiSecret) {
        MetricKeyValueRow("Contraseña", if (revealWifiPassword) current.wifiPassword.orEmpty() else "••••••••")
        TactileTextButton(
          onClick = { revealWifiPassword = !revealWifiPassword },
          contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
        ) {
          Text(if (revealWifiPassword) "Ocultar contraseña" else "Mostrar contraseña")
        }
      }
    }

    Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(NextToolsSpacing.inlineGap)) {
      TactileFilledTonalButton(
        onClick = {
          val toCopy = current.wifiPassword?.ifBlank { null } ?: current.rawValue
          copyQrToClipboard(context, toCopy, isSensitive = hasWifiSecret)
          if (hasWifiSecret) {
            clipboardScope.launch {
              delay(CLIPBOARD_SENSITIVE_TTL_MS)
              clearClipboardIfMatches(context, toCopy)
            }
          }
          onNotify(
            if (hasWifiSecret) "Clave Wi-Fi copiada (se limpiará automáticamente en 45 s)."
            else "Contenido del código copiado."
          )
        },
        modifier = Modifier.weight(1f),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
      ) {
        Icon(NextToolsIcons.Copy, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(4.dp))
        Text(if (hasWifiSecret) "Copiar Clave" else "Copiar", maxLines = 1)
      }

      if (current.actionableUrl != null) {
        TactileOutlinedButton(
          onClick = {
            if (offlineModeEnabled) {
              onNotify("Modo 100 % Offline activo: apertura de enlaces y acciones externas bloqueada.")
            } else if (current.securityRisk == SecurityRiskLevel.ALTO) {
              showHighRiskDialog = true
            } else {
              openActionableUrl(current.actionableUrl)
            }
          },
          modifier = Modifier.weight(1f),
          contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
        ) {
          Icon(NextToolsIcons.OpenExternal, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(4.dp))
          Text("Abrir", maxLines = 1)
        }
      }

      TactileOutlinedButton(
        onClick = {
          val (safeSummary, safeJson) = BarcodeSecurityAnalyzer.sanitizeQrForHistoryPersistence(current)
          onSaveScanToHistory(
            "${current.formatLabel} • ${current.semanticCategory}",
            safeSummary,
            safeJson,
          )
        },
        modifier = Modifier.weight(1f),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
      ) {
        Icon(NextToolsIcons.SaveRecord, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(4.dp))
        Text("Guardar", maxLines = 1)
      }
    }
  }
}

/**
 * Historial breve de lecturas recientes durante la sesión del escáner QR/Barras.
 */
@Composable
fun QrRecentSessionCard(
  recentResults: List<QrBarcodeAuditResult>,
  onSelectPastResult: (QrBarcodeAuditResult) -> Unit,
) {
  if (recentResults.size <= 1) return
  GlassCard(title = "Lecturas Recientes de la Sesión (${recentResults.size})") {
    recentResults.drop(1).forEachIndexed { idx, past ->
      if (idx > 0) HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
      val safePreview =
        if (!past.wifiPassword.isNullOrBlank()) "Red Wi-Fi protegida (${past.wifiSsid.orEmpty()})"
        else past.rawValue
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
          Text(
            text = past.semanticCategory,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = safePreview,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        TactileOutlinedButton(
          onClick = { onSelectPastResult(past) },
          contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
        ) {
          Text("Ver", style = MaterialTheme.typography.labelSmall)
        }
      }
    }
  }
}

private val ALLOWED_EXTERNAL_SCHEMES = setOf("http", "https", "tel", "mailto", "sms", "smsto", "geo")
private const val CLIPBOARD_SENSITIVE_TTL_MS = 45_000L

private fun copyQrToClipboard(context: Context, text: String, isSensitive: Boolean) {
  runCatching {
    val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    val clip = ClipData.newPlainText("Código NextTools", text)
    if (isSensitive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      clip.description.extras =
        PersistableBundle().apply {
          putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
        }
    }
    cb.setPrimaryClip(clip)
  }
}

private fun clearClipboardIfMatches(context: Context, secretText: String) {
  runCatching {
    val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    val currentText = cb.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()
    if (currentText == secretText) {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        cb.clearPrimaryClip()
      } else {
        cb.setPrimaryClip(ClipData.newPlainText("", ""))
      }
    }
  }
}
