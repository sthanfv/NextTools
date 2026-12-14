package com.nexttools.app.ui.components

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexttools.app.data.scanner.QrBarcodeAuditResult
import com.nexttools.app.domain.model.SecurityRiskLevel
import org.json.JSONObject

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
  val riskColor =
    when (current.securityRisk) {
      SecurityRiskLevel.ALTO -> MaterialTheme.colorScheme.error
      SecurityRiskLevel.REVISION -> Color(0xFFF59E0B)
      SecurityRiskLevel.SEGURO -> Color(0xFF34D399)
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

    Spacer(modifier = Modifier.height(10.dp))
    Surface(
      shape = RoundedCornerShape(14.dp),
      color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Text(
        text = current.rawValue,
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.padding(12.dp),
      )
    }

    if (!current.wifiSsid.isNullOrBlank()) {
      Spacer(modifier = Modifier.height(8.dp))
      MetricKeyValueRow("Red Wi-Fi (SSID)", current.wifiSsid)
      current.wifiSecurityType?.let { MetricKeyValueRow("Seguridad", it) }
      current.wifiPassword?.let { MetricKeyValueRow("Contraseña", it) }
    }

    Spacer(modifier = Modifier.height(10.dp))
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      FilledTonalButton(
        onClick = {
          val toCopy = current.wifiPassword?.ifBlank { null } ?: current.rawValue
          copyQrToClipboard(context, toCopy)
          onNotify(
            if (current.wifiPassword != null) "Clave Wi-Fi copiada al portapapeles."
            else "Contenido del código copiado."
          )
        },
        modifier = Modifier.weight(1f),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
      ) {
        Icon(NextToolsIcons.Copy, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(4.dp))
        Text(if (current.wifiPassword != null) "Copiar Clave" else "Copiar", maxLines = 1)
      }

      if (current.actionableUrl != null) {
        OutlinedButton(
          onClick = {
            if (offlineModeEnabled && current.actionableUrl.startsWith("http")) {
              onNotify("Modo 100 % Offline activo: enlace bloqueado por seguridad.")
            } else {
              runCatching {
                val intent =
                  Intent(Intent.ACTION_VIEW, Uri.parse(current.actionableUrl))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
              }.onFailure { onNotify("No se encontró aplicación para abrir este enlace.") }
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

      OutlinedButton(
        onClick = {
          val json =
            JSONObject()
              .put("format", current.formatLabel)
              .put("category", current.semanticCategory)
              .put("risk", current.securityRisk.name)
              .put("value", current.rawValue)
              .toString()
          onSaveScanToHistory(
            "${current.formatLabel} • ${current.semanticCategory}",
            "${current.securityRisk.label} • ${current.rawValue.take(90)}",
            json,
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
            text = past.rawValue,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        OutlinedButton(
          onClick = { onSelectPastResult(past) },
          contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
        ) {
          Text("Ver", style = MaterialTheme.typography.labelSmall)
        }
      }
    }
  }
}

private fun copyQrToClipboard(context: Context, text: String) {
  runCatching {
    val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cb.setPrimaryClip(ClipData.newPlainText("Código NextTools", text))
  }
}
