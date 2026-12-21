package com.nexttools.app.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexttools.app.core.legal.WhatsNewEntry
import com.nexttools.app.ui.theme.LocalSystemAnimatorsEnabled
import com.nexttools.app.ui.theme.NextToolsMotion

/**
 * Contenido de la pestaña «Historial»: todas las versiones registradas en acordeón desplegable
 * con **revelado circular** desde el chevron superior derecho, respuesta háptica y realce de borde.
 */
@Composable
internal fun WhatsNewHistoryTabContent(
  entries: List<WhatsNewEntry>,
  currentVersionCode: Int,
) {
  val view = LocalView.current
  val animatorsEnabled = LocalSystemAnimatorsEnabled.current
  var expandedVersionCode by rememberSaveable(entries.firstOrNull()?.versionCode) {
    mutableIntStateOf(entries.firstOrNull()?.versionCode ?: -1)
  }

  Column(
    modifier = Modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    entries.forEach { versionEntry ->
      val isExpanded = expandedVersionCode == versionEntry.versionCode
      val isCurrent = versionEntry.versionCode == currentVersionCode
      val headerInteraction = remember(versionEntry.versionCode) { MutableInteractionSource() }
      val chevronSpec =
        remember(animatorsEnabled) {
          tween<Float>(
            durationMillis = if (animatorsEnabled) CircularRevealPolicy.SUBTAB_DURATION_MS else 0,
            easing = NextToolsMotion.EmphasizedDecelerate,
          )
        }
      val chevronRotationState =
        animateFloatAsState(
          targetValue = if (isExpanded) 180f else 0f,
          animationSpec = chevronSpec,
          label = "ChevronHistorialVersion",
        )
      val borderColor =
        if (isExpanded) MaterialTheme.colorScheme.primary.copy(alpha = 0.36f)
        else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
      Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.fillMaxWidth()) {
          Row(
            modifier =
              Modifier
                .fillMaxWidth()
                .tactilePressScale(headerInteraction, pressedScale = 0.985f)
                .semantics { stateDescription = if (isExpanded) "Expandido" else "Contraído" }
                .clickable(
                  interactionSource = headerInteraction,
                  indication = null,
                  role = Role.Button,
                ) {
                  view.performTactileFeedback(TactileFeedbackType.CLICK)
                  expandedVersionCode = if (isExpanded) -1 else versionEntry.versionCode
                }
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
              Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = "v${versionEntry.versionName} (Comp. ${versionEntry.versionCode})",
                  style = MaterialTheme.typography.titleSmall,
                  fontWeight = FontWeight.Bold,
                  color = MaterialTheme.colorScheme.onSurface,
                )
                if (isCurrent) {
                  Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                  ) {
                    Text(
                      text = "Instalada",
                      style = MaterialTheme.typography.labelSmall,
                      modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                    )
                  }
                }
              }
              Text(
                text = versionEntry.headline,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = if (isExpanded) 3 else 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
            Icon(
              imageVector = NextToolsIcons.ExpandMore,
              contentDescription = if (isExpanded) "Contraer versión" else "Expandir versión",
              tint = if (isExpanded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
              modifier =
                Modifier
                  .size(20.dp)
                  .graphicsLayer { rotationZ = chevronRotationState.value },
            )
          }

          CircularRevealSection(
            visible = isExpanded,
            origin = CircularRevealOrigin(xFraction = 0.92f, yFraction = 0f),
          ) {
            Column(
              modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              HorizontalDivider()
              versionEntry.highlights.forEach { item ->
                WhatsNewHighlightRow(item = item)
              }
            }
          }
        }
      }
    }
  }
}
