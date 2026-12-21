package com.nexttools.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nexttools.app.core.proactive.WifiSecurityAuditPrompt

/**
 * Diálogo modal interno de auditoría de seguridad Wi-Fi que aparece cuando el dispositivo se conecta
 * a una red nueva, abierta o reconectada (si el usuario activó el detector de seguridad Wi-Fi).
 *
 * Respeta privacidad por diseño: nunca muestra ni almacena SSID/IP en claro; trabaja con huella SHA-256 local.
 */
@Composable
fun WifiSecurityAuditDialog(
  prompt: WifiSecurityAuditPrompt,
  offlineMode: Boolean,
  onAnalyzeNetwork: () -> Unit,
  onTrustNetwork: (String) -> Unit,
  onDismiss: () -> Unit,
) {
  val accentColor =
    when {
      prompt.isOpenNetwork -> MaterialTheme.colorScheme.error
      prompt.isWeakSignal -> PrivilegeVisualPolicy.COLOR_SHIZUKU_STOPPED_AMBER
      else -> MaterialTheme.colorScheme.primary
    }
  val containerTint =
    when {
      prompt.isOpenNetwork -> MaterialTheme.colorScheme.errorContainer
      prompt.isWeakSignal -> PrivilegeVisualPolicy.COLOR_SHIZUKU_STOPPED_AMBER.copy(alpha = 0.16f)
      else -> MaterialTheme.colorScheme.primaryContainer
    }
  val onContainerTint =
    when {
      prompt.isOpenNetwork -> MaterialTheme.colorScheme.onErrorContainer
      prompt.isWeakSignal -> PrivilegeVisualPolicy.COLOR_SHIZUKU_STOPPED_AMBER
      else -> MaterialTheme.colorScheme.onPrimaryContainer
    }
  val statusLabel =
    when {
      prompt.isOpenNetwork -> "${prompt.riskLevel.label} · Red abierta"
      prompt.isWeakSignal -> "${prompt.riskLevel.label} · Señal débil"
      else -> "${prompt.riskLevel.label} · Red nueva"
    }
  val statusIcon =
    when {
      prompt.isOpenNetwork -> NextToolsIcons.Warning
      prompt.isWeakSignal -> NextToolsIcons.NetworkRadar
      else -> NextToolsIcons.SecurityAudit
    }
  val trustFingerprint = prompt.networkFingerprint?.takeIf { prompt.canTrustNetwork && it.isNotBlank() }

  AlertDialog(
    onDismissRequest = onDismiss,
    shape = MaterialTheme.shapes.extraLarge,
    icon = {
      Surface(
        shape = MaterialTheme.shapes.large,
        color = containerTint,
        modifier = Modifier.size(50.dp),
      ) {
        Icon(
          imageVector = statusIcon,
          contentDescription = null,
          tint = onContainerTint,
          modifier = Modifier.padding(12.dp),
        )
      }
    },
    title = {
      Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Text(
          text = statusLabel,
          style = MaterialTheme.typography.labelMedium,
          fontWeight = FontWeight.SemiBold,
          color = onContainerTint,
          modifier =
            Modifier
              .background(color = containerTint, shape = MaterialTheme.shapes.small)
              .padding(horizontal = 10.dp, vertical = 4.dp),
        )
        Text(
          text = prompt.title,
          style = MaterialTheme.typography.titleLarge,
          textAlign = TextAlign.Center,
          modifier = Modifier.fillMaxWidth(),
        )
      }
    },
    text = {
      Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Text(
          text = prompt.body,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
          text = "Recomendación: ${prompt.recommendation}",
          style = MaterialTheme.typography.bodySmall,
          fontWeight = FontWeight.Medium,
          color = onContainerTint,
          modifier =
            Modifier
              .fillMaxWidth()
              .background(color = containerTint, shape = MaterialTheme.shapes.small)
              .padding(horizontal = 12.dp, vertical = 9.dp),
        )
        if (prompt.rssiDbm in -120..-1) {
          WifiAuditSignalRow(rssiDbm = prompt.rssiDbm, accentColor = accentColor)
        }
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.Top,
        ) {
          Icon(
            imageVector = NextToolsIcons.Shield,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(top = 1.dp).size(16.dp),
          )
          Text(
            text = "Privacidad local: NextTools identifica esta red mediante huella SHA-256 sin guardar su nombre ni tu IP.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        if (offlineMode) {
          Text(
            text = "Modo Sin Conexión activo: desactívalo para ejecutar el escaneo de dispositivos locales.",
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = PrivilegeVisualPolicy.COLOR_SHIZUKU_STOPPED_AMBER,
          )
        }
        if (trustFingerprint != null) {
          Spacer(modifier = Modifier.height(2.dp))
          TactileOutlinedButton(
            onClick = { onTrustNetwork(trustFingerprint) },
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            hapticType = TactileFeedbackType.TOGGLE_ON,
          ) {
            Icon(
              imageVector = NextToolsIcons.Shield,
              contentDescription = null,
              modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.size(6.dp))
            Text(
              text = "Confiar en esta red",
              style = MaterialTheme.typography.labelLarge,
              maxLines = 1,
            )
          }
        }
      }
    },
    confirmButton = {
      TactileButton(
        onClick = onAnalyzeNetwork,
        hapticType = TactileFeedbackType.CONFIRM,
      ) {
        Text(
          text = "Analizar red",
          style = MaterialTheme.typography.labelLarge,
          maxLines = 1,
        )
      }
    },
    dismissButton = {
      TactileTextButton(
        onClick = onDismiss,
        hapticType = TactileFeedbackType.CLICK,
      ) {
        Text(
          text = "Más tarde",
          style = MaterialTheme.typography.labelLarge,
          maxLines = 1,
        )
      }
    },
  )
}

@Composable
private fun WifiAuditSignalRow(
  rssiDbm: Int,
  accentColor: Color,
) {
  val qualityLabel =
    when {
      rssiDbm >= -55 -> "Excelente"
      rssiDbm >= -67 -> "Buena"
      rssiDbm >= -78 -> "Regular"
      else -> "Débil"
    }
  val normalizedStrength = ((rssiDbm + 100f) / 60f).coerceIn(0.08f, 1f)
  Column(
    modifier =
      Modifier
        .fillMaxWidth()
        .background(
          color = MaterialTheme.colorScheme.surfaceContainerHighest,
          shape = MaterialTheme.shapes.small,
        )
        .padding(horizontal = 12.dp, vertical = 9.dp),
    verticalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = "Intensidad de señal",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Text(
        text = "$qualityLabel · $rssiDbm dBm",
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        color = accentColor,
      )
    }
    LinearProgressIndicator(
      progress = { normalizedStrength },
      color = accentColor,
      trackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
      strokeCap = StrokeCap.Round,
      modifier = Modifier.fillMaxWidth().height(6.dp),
    )
  }
}
