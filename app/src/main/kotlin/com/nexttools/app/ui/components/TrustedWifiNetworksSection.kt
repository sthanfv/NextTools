package com.nexttools.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nexttools.app.core.proactive.ProactiveCheckRunner
import com.nexttools.app.core.proactive.ProactiveMonitorPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Sección compacta y desplegable para consultar y olvidar huellas SHA-256 de redes Wi-Fi marcadas
 * como confiables por el usuario. Nunca muestra nombres de red ni direcciones IP en claro.
 */
@Composable
fun TrustedWifiNetworksSection(modifier: Modifier = Modifier) {
  val appCtx = LocalContext.current.applicationContext
  val trustedList by ProactiveCheckRunner.trustedWifiFingerprints.collectAsStateWithLifecycle()
  var expanded by remember { mutableStateOf(false) }

  LaunchedEffect(appCtx) {
    withContext(Dispatchers.IO) {
      ProactiveCheckRunner.refreshTrustedWifiFingerprints(appCtx)
    }
  }

  Column(modifier = modifier.fillMaxWidth()) {
    TactileOutlinedButton(
      onClick = { expanded = !expanded },
      modifier = Modifier.fillMaxWidth(),
      shape = MaterialTheme.shapes.medium,
      hapticType = TactileFeedbackType.CLICK,
    ) {
      Icon(
        imageVector = NextToolsIcons.Shield,
        contentDescription = null,
        modifier = Modifier.size(16.dp),
      )
      Spacer(modifier = Modifier.size(6.dp))
      Text(
        text =
          if (expanded) "Ocultar redes confiables (${trustedList.size})"
          else "Redes confiables guardadas (${trustedList.size})",
        style = MaterialTheme.typography.labelLarge,
        maxLines = 1,
      )
    }

    AnimatedVisibility(visible = expanded) {
      Column(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        if (trustedList.isEmpty()) {
          Text(
            text = "Aún no hay redes marcadas como confiables.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        } else {
          trustedList.forEach { fingerprint ->
            val shortLabel = ProactiveMonitorPolicy.formatTrustedFingerprintLabel(fingerprint)
            Row(
              modifier =
                Modifier
                  .fillMaxWidth()
                  .background(
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    shape = MaterialTheme.shapes.small,
                  )
                  .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = "Huella SHA-256",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                  text = shortLabel,
                  style = MaterialTheme.typography.bodyMedium,
                  fontWeight = FontWeight.Medium,
                  color = MaterialTheme.colorScheme.onSurface,
                )
              }
              TactileTextButton(
                onClick = { ProactiveCheckRunner.forgetWifiFingerprint(appCtx, fingerprint) },
                hapticType = TactileFeedbackType.REJECT,
              ) {
                Text("Olvidar", style = MaterialTheme.typography.labelMedium, maxLines = 1)
              }
            }
          }
          if (trustedList.size >= 2) {
            Spacer(modifier = Modifier.height(2.dp))
            TactileTextButton(
              onClick = { ProactiveCheckRunner.clearAllTrustedWifiFingerprints(appCtx) },
              modifier = Modifier.align(Alignment.End),
              hapticType = TactileFeedbackType.REJECT,
            ) {
              Text(
                text = "Olvidar todas",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.error,
                maxLines = 1,
              )
            }
          }
        }
      }
    }
  }
}
