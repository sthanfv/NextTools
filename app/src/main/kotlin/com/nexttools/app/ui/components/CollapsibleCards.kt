package com.nexttools.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexttools.app.ui.theme.LocalSystemAnimatorsEnabled
import com.nexttools.app.ui.theme.NextToolsMotion
import com.nexttools.app.ui.theme.NextToolsSpacing
import com.nexttools.app.ui.theme.isNextToolsDarkTheme
import com.nexttools.app.ui.theme.nextToolsSurfaceColors

/**
 * Tarjeta acordeón colapsable Material Design 3 optimizada para cero jank en 60/120 Hz:
 * - Cambio de tema 100 % atómico mediante [nextToolsSurfaceColors] y `MaterialTheme.shapes.large` (24 dp).
 * - Rotación del chevron diferida estrictamente a la fase Draw (`graphicsLayer`) con física `spring` (0° → 180°).
 * - Expansión vertical `EmphasizedDecelerate` y contracción `EmphasizedAccelerate` sin recortes.
 * - Accesibilidad TalkBack (`stateDescription`) y degradación limpia si las animaciones están desactivadas.
 */
@Composable
fun CollapsibleGlassCard(
  title: String,
  summaryBadge: String? = null,
  subtitle: String? = null,
  initialExpanded: Boolean = false,
  externalExpandNonce: Long = 0L,
  modifier: Modifier = Modifier,
  content: @Composable ColumnScope.() -> Unit,
) {
  val view = LocalView.current
  val isDark = isNextToolsDarkTheme()
  val surfaces = nextToolsSurfaceColors()
  val animatorsOn = LocalSystemAnimatorsEnabled.current
  val headerInteraction = remember { MutableInteractionSource() }
  var expanded by rememberSaveable(title) { mutableStateOf(initialExpanded) }

  LaunchedEffect(externalExpandNonce) {
    if (externalExpandNonce > 0L) expanded = true
  }

  val chevronRotationState =
    animateFloatAsState(
      targetValue = if (expanded) 180f else 0f,
      animationSpec = NextToolsMotion.chevronRotationSpec(animatorsOn),
      label = "RotacionAcordeonTarjeta",
    )

  val primaryAccent = MaterialTheme.colorScheme.primary
  val cardShape = MaterialTheme.shapes.large
  val surfaceColor = if (expanded) surfaces.cardSurfaceExpanded else surfaces.cardSurface
  val borderColor =
    if (expanded) primaryAccent.copy(alpha = if (isDark) 0.42f else 0.30f) else surfaces.cardBorder
  val border = remember(borderColor) { BorderStroke(1.dp, borderColor) }
  val elevation = NextToolsMotion.resolveCardElevationDp(expanded, isDark).dp

  val chevronContainerColor =
    if (expanded) primaryAccent.copy(alpha = 0.14f)
    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (isDark) 0.45f else 0.65f)
  val chevronTint = if (expanded) primaryAccent else MaterialTheme.colorScheme.onSurfaceVariant

  Surface(
    modifier = modifier.fillMaxWidth(),
    shape = cardShape,
    color = surfaceColor,
    contentColor = MaterialTheme.colorScheme.onSurface,
    border = border,
    shadowElevation = elevation,
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      Row(
        modifier =
          Modifier
            .fillMaxWidth()
            .tactilePressScale(headerInteraction, pressedScale = 0.985f)
            .clip(cardShape)
            .semantics { stateDescription = if (expanded) "Expandido" else "Contraído" }
            .clickable(
              interactionSource = headerInteraction,
              indication = null,
              role = Role.Button,
            ) {
              view.performTactileFeedback(TactileFeedbackType.CLICK)
              expanded = !expanded
            }
            .padding(horizontal = NextToolsSpacing.cardHorizontal, vertical = NextToolsSpacing.cardVertical),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          if (!subtitle.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(2.dp))
            Text(
              text = subtitle,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
        if (!summaryBadge.isNullOrBlank()) {
          Spacer(modifier = Modifier.width(NextToolsSpacing.inlineGap))
          Surface(
            shape = MaterialTheme.shapes.small,
            color = primaryAccent.copy(alpha = if (expanded) 0.18f else 0.11f),
            contentColor = primaryAccent,
          ) {
            Text(
              text = summaryBadge,
              style = MaterialTheme.typography.labelMedium,
              color = primaryAccent,
              fontWeight = FontWeight.SemiBold,
              maxLines = 1,
              softWrap = false,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            )
          }
        }
        Spacer(modifier = Modifier.width(10.dp))
        Surface(
          shape = CircleShape,
          color = chevronContainerColor,
          contentColor = chevronTint,
          modifier = Modifier.size(30.dp),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(
              imageVector = NextToolsIcons.ExpandMore,
              contentDescription = if (expanded) "Contraer sección" else "Expandir sección",
              tint = chevronTint,
              modifier =
                Modifier
                  .size(20.dp)
                  .graphicsLayer { rotationZ = chevronRotationState.value },
            )
          }
        }
      }

      AnimatedVisibility(
        visible = expanded,
        enter = NextToolsMotion.accordionExpandTransition(animatorsOn),
        exit = NextToolsMotion.accordionCollapseTransition(animatorsOn),
      ) {
        Column(modifier = Modifier.fillMaxWidth()) {
          HorizontalDivider(
            modifier = Modifier.padding(horizontal = NextToolsSpacing.cardHorizontal),
            color = surfaces.cardDivider,
          )
          Column(
            modifier =
              Modifier
                .fillMaxWidth()
                .padding(
                  horizontal = NextToolsSpacing.cardHorizontal,
                  vertical = NextToolsSpacing.cardExpandedBodyVertical,
                ),
            content = content,
          )
        }
      }
    }
  }
}
