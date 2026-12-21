package com.nexttools.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexttools.app.core.resilience.HardwareAvailabilityStatus
import com.nexttools.app.core.resilience.SensorEducationalCatalog
import com.nexttools.app.ui.theme.NextToolsSpacing
import com.nexttools.app.ui.theme.isNextToolsDarkTheme
import com.nexttools.app.ui.theme.nextToolsSurfaceColors

/**
 * Banda Material 3 clara, amigable y accionable para comunicar cuando un sensor, radio o módulo
 * no está incluido, está apagado, tardando o se detuvo por protección, ofreciendo siempre un Plan B.
 */
@Composable
fun ResilientStatusBanner(
  status: HardwareAvailabilityStatus,
  title: String,
  explanation: String,
  modifier: Modifier = Modifier,
  primaryActionLabel: String? = null,
  onPrimaryAction: (() -> Unit)? = null,
  secondaryActionLabel: String? = null,
  onSecondaryAction: (() -> Unit)? = null,
) {
  val isWarning =
    status == HardwareAvailabilityStatus.SIN_RESPUESTA || status == HardwareAvailabilityStatus.FALLO_AISLADO
  val isInfoMissing = status == HardwareAvailabilityStatus.NO_INCLUIDO
  val isDark = isNextToolsDarkTheme()
  val baseSurface = nextToolsSurfaceColors().cardSurfaceExpanded
  val accentColor =
    when {
      isWarning -> MaterialTheme.colorScheme.error
      isInfoMissing -> MaterialTheme.colorScheme.onSurfaceVariant
      else -> MaterialTheme.colorScheme.primary
    }
  val containerColor =
    if (isInfoMissing) baseSurface
    else lerp(baseSurface, accentColor, if (isDark) 0.13f else 0.09f)
  val icon =
    when {
      isWarning -> NextToolsIcons.Warning
      isInfoMissing -> NextToolsIcons.SensorsLab
      else -> NextToolsIcons.SensorsLab
    }

  Surface(
    modifier = modifier.fillMaxWidth(),
    shape = MaterialTheme.shapes.medium,
    color = containerColor,
    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.35f)),
  ) {
    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Icon(imageVector = icon, contentDescription = status.label, tint = accentColor, modifier = Modifier.size(18.dp))
        Text(
          text = title,
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.SemiBold,
          color = MaterialTheme.colorScheme.onSurface,
        )
      }
      Text(
        text = explanation,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      if (primaryActionLabel != null && onPrimaryAction != null) {
        Spacer(modifier = Modifier.height(2.dp))
        if (secondaryActionLabel != null && onSecondaryAction != null) {
          AdaptiveActionRow(
            primary = { mod ->
              TactileFilledTonalButton(onClick = onPrimaryAction, modifier = mod, contentPadding = CompactButtonPadding) {
                Text(primaryActionLabel, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
              }
            },
            secondary = { mod ->
              TactileOutlinedButton(onClick = onSecondaryAction, modifier = mod, contentPadding = CompactButtonPadding) {
                Text(secondaryActionLabel, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
              }
            },
          )
        } else {
          TactileFilledTonalButton(
            onClick = onPrimaryAction,
            modifier = Modifier.fillMaxWidth(),
            contentPadding = CompactButtonPadding,
          ) {
            Text(primaryActionLabel, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
          }
        }
      }
    }
  }
}

/**
 * Acordeón educativo colapsable que explica en lenguaje cotidiano qué mide y para qué sirve cada sensor,
 * tranquilizando al usuario si su modelo de teléfono no incluye alguno de fábrica.
 */
@Composable
fun SensorEducationalGuideAccordion(modifier: Modifier = Modifier) {
  CollapsibleGlassCard(
    title = "¿Para qué sirve cada sensor?",
    subtitle = "Guía rápida en lenguaje sencillo (sin tecnicismos)",
    summaryBadge = "Guía",
    initialExpanded = false,
    modifier = modifier,
  ) {
    val entries = SensorEducationalCatalog.guides
    entries.forEachIndexed { idx, entry ->
      Text(
        text = entry.title,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
      )
      Spacer(modifier = Modifier.height(2.dp))
      Text(
        text = entry.plainDescription,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurface,
      )
      Spacer(modifier = Modifier.height(2.dp))
      Text(
        text = "Si no aparece: ${entry.whatIfMissing}",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      if (idx < entries.lastIndex) {
        HorizontalDivider(modifier = Modifier.padding(vertical = NextToolsSpacing.inlineGap))
      }
    }
  }
}

/**
 * Aviso resiliente para el Sonómetro cuando falta micrófono físico, llega señal muda (silencio plano 5 s)
 * o el micrófono está ocupado/bloqueado por el sistema.
 */
@Composable
fun SoundMeterResilientNotice(
  hasMicrophoneHardware: Boolean,
  isSilentWarning: Boolean,
  statusAdvice: String?,
  modifier: Modifier = Modifier,
) {
  if (hasMicrophoneHardware && !isSilentWarning && statusAdvice.isNullOrBlank()) return
  val status =
    when {
      !hasMicrophoneHardware -> HardwareAvailabilityStatus.NO_INCLUIDO
      isSilentWarning -> HardwareAvailabilityStatus.SIN_RESPUESTA
      else -> HardwareAvailabilityStatus.FALLO_AISLADO
    }
  val title =
    when {
      !hasMicrophoneHardware -> "Micrófono no detectado en este equipo"
      isSilentWarning -> "No está llegando sonido al micrófono"
      else -> "Micrófono temporalmente no disponible"
    }
  val explanation =
    statusAdvice ?: "Verifica que no esté bloqueado en Privacidad, en silencio por funda o siendo usado por una llamada."
  ResilientStatusBanner(status = status, title = title, explanation = explanation, modifier = modifier)
}

/**
 * Banda de recuperación para sensores físicos que dejaron de enviar datos tras el tiempo guardián (4 s),
 * permitiendo reiniciar únicamente el subsistema de sensores sin cerrar ni reiniciar la app.
 */
@Composable
fun UnresponsiveSensorsBanner(
  unresponsiveSensors: List<String>,
  onResetSensors: () -> Unit,
  modifier: Modifier = Modifier,
) {
  if (unresponsiveSensors.isEmpty()) return
  val joined = unresponsiveSensors.joinToString(", ")
  ResilientStatusBanner(
    status = HardwareAvailabilityStatus.SIN_RESPUESTA,
    title = "Sensores pausados por protección ($joined)",
    explanation =
      "Estos sensores no enviaron respuesta tras varios segundos, así que los pausamos para no gastar batería. " +
        "Puedes reintentar su lectura sin reiniciar la app.",
    primaryActionLabel = "Reiniciar sensores",
    onPrimaryAction = onResetSensors,
    modifier = modifier,
  )
}

/**
 * Aviso corto y tranquilizador cuando un chip (magnetómetro, acelerómetro, flash LED, brújula) no viene de fábrica.
 */
@Composable
fun MissingHardwareNotice(
  title: String,
  explanation: String,
  modifier: Modifier = Modifier,
) {
  ResilientStatusBanner(
    status = HardwareAvailabilityStatus.NO_INCLUIDO,
    title = title,
    explanation = explanation,
    modifier = modifier,
  )
}


