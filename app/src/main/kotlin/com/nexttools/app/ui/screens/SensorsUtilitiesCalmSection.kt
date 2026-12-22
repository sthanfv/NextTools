package com.nexttools.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexttools.app.domain.model.FlashlightMode
import com.nexttools.app.domain.model.GovernanceStatus
import com.nexttools.app.ui.components.AcousticWaveCanvas
import com.nexttools.app.ui.components.CalmGroupDivider
import com.nexttools.app.ui.components.CalmGroupedCard
import com.nexttools.app.ui.components.CalmSectionHeader
import com.nexttools.app.ui.components.MissingHardwareNotice
import com.nexttools.app.ui.components.TactileButton
import com.nexttools.app.ui.components.TactileFeedbackType
import com.nexttools.app.ui.components.TactileFilledTonalButton
import com.nexttools.app.ui.components.TactileOutlinedButton
import com.nexttools.app.ui.theme.NextToolsSpacing

private val UtilitiesFlashlightModes = listOf(FlashlightMode.FIJA, FlashlightMode.SOS, FlashlightMode.ESTROBO)

/**
 * Grupo calmo Material 3 de Linterna LED y Expulsión Acústica (165 Hz) para la pestaña Utilidades.
 */
@Composable
internal fun UtilitiesQuickHardwareCalmGroup(
  governance: GovernanceStatus,
  onSetFlashlightMode: (FlashlightMode) -> Unit,
  onToggleSpeakerCleaner: () -> Unit,
) {
  Column(modifier = Modifier.fillMaxWidth()) {
    CalmSectionHeader("Linterna LED y Altavoz 165 Hz")
    Spacer(modifier = Modifier.height(6.dp))
    CalmGroupedCard {
      Column(
        modifier =
          Modifier
            .fillMaxWidth()
            .padding(horizontal = NextToolsSpacing.cardHorizontal, vertical = NextToolsSpacing.cardVertical),
      ) {
        Text(
          text = "Linterna LED",
          style = MaterialTheme.typography.titleSmall,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.height(8.dp))
        if (!governance.hasFlashlightHardware) {
          MissingHardwareNotice(
            title = "Flash LED no incluido",
            explanation =
              "Este equipo no reporta flash trasero. La limpieza de altavoz y el resto de herramientas siguen disponibles.",
          )
        } else {
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            UtilitiesFlashlightModes.forEach { mode ->
              val active = governance.flashlightMode == mode
              if (active) {
                TactileButton(
                  onClick = { onSetFlashlightMode(mode) },
                  modifier = Modifier.weight(1f),
                  contentPadding = PaddingValues(horizontal = 6.dp, vertical = 9.dp),
                  hapticType = TactileFeedbackType.TOGGLE_OFF,
                ) {
                  Text(mode.label, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }
              } else {
                TactileFilledTonalButton(
                  onClick = { onSetFlashlightMode(mode) },
                  modifier = Modifier.weight(1f),
                  contentPadding = PaddingValues(horizontal = 6.dp, vertical = 9.dp),
                  hapticType = TactileFeedbackType.TOGGLE_ON,
                ) {
                  Text(mode.label, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }
              }
            }
          }
          if (governance.flashlightMode == FlashlightMode.SOS || governance.flashlightMode == FlashlightMode.ESTROBO) {
            Spacer(modifier = Modifier.height(6.dp))
            val modeTip =
              if (governance.flashlightMode == FlashlightMode.SOS) "SOS emite auxilio en clave Morse con el flash trasero."
              else "Estrobo parpadea rápido (evita mirarlo si hay fotosensibilidad)."
            Text(modeTip, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
          }
        }
      }

      CalmGroupDivider()

      Column(
        modifier =
          Modifier
            .fillMaxWidth()
            .padding(horizontal = NextToolsSpacing.cardHorizontal, vertical = NextToolsSpacing.cardVertical),
      ) {
        Text(
          text = "Altavoz 165 Hz",
          style = MaterialTheme.typography.titleSmall,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.height(8.dp))
        if (governance.isSpeakerCleaning) {
          AcousticWaveCanvas()
          Spacer(modifier = Modifier.height(6.dp))
          Text(
            "Mantén NextTools en pantalla: Android 17 pausa el audio al pasar a segundo plano.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Spacer(modifier = Modifier.height(10.dp))
          TactileButton(
            onClick = onToggleSpeakerCleaner,
            modifier = Modifier.fillMaxWidth(),
            hapticType = TactileFeedbackType.TOGGLE_OFF,
          ) {
            Text("Detener expulsión", maxLines = 1)
          }
        } else {
          TactileOutlinedButton(
            onClick = onToggleSpeakerCleaner,
            modifier = Modifier.fillMaxWidth(),
            hapticType = TactileFeedbackType.TOGGLE_ON,
          ) {
            Text("Expulsar agua / polvo (165 Hz)", maxLines = 1, overflow = TextOverflow.Ellipsis)
          }
        }
      }
    }
  }
}
