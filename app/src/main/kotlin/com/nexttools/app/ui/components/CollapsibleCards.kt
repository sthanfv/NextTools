package com.nexttools.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColor
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexttools.app.ui.theme.NextToolsMotion
import com.nexttools.app.ui.theme.isNextToolsDarkTheme

/**
 * Tarjeta acordeón colapsable Material Design 3 con coreografía de movimiento Expressive:
 * - Elevación tonal/sombra, radio de esquinas y énfasis de borde sincronizados con `updateTransition`.
 * - Insignia circular animada para el chevron con física `spring` (0° → 180°).
 * - Expansión vertical `EmphasizedDecelerate` + fundido diferido y contracción limpia sin recortes.
 * - Respeta accesibilidad (TalkBack `stateDescription` y animaciones desactivadas del sistema).
 */
@Composable
fun CollapsibleGlassCard(
  title: String,
  summaryBadge: String? = null,
  subtitle: String? = null,
  initialExpanded: Boolean = false,
  modifier: Modifier = Modifier,
  content: @Composable ColumnScope.() -> Unit,
) {
  val isDark = isNextToolsDarkTheme()
  val animatorsOn = remember { NextToolsMotion.areSystemAnimatorsEnabled() }
  val colorDuration = if (animatorsOn) NextToolsMotion.DURATION_MEDIUM_1 else 0
  var expanded by rememberSaveable(title) { mutableStateOf(initialExpanded) }
  val transition = updateTransition(targetState = expanded, label = "TransicionTarjetaColapsable")

  val chevronRotation by transition.animateFloat(
    transitionSpec = { NextToolsMotion.chevronRotationSpec(animatorsOn) },
    label = "RotacionAcordeonTarjeta",
  ) { isExpanded -> if (isExpanded) 180f else 0f }

  val cornerRadius by transition.animateDp(
    transitionSpec = { tween(durationMillis = colorDuration, easing = NextToolsMotion.StandardEasing) },
    label = "RadioEsquinaAcordeon",
  ) { isExpanded -> NextToolsMotion.resolveCardCornerDp(isExpanded).dp }

  val elevation by transition.animateDp(
    transitionSpec = { tween(durationMillis = colorDuration, easing = NextToolsMotion.StandardEasing) },
    label = "ElevacionAcordeon",
  ) { isExpanded -> NextToolsMotion.resolveCardElevationDp(isExpanded, isDark).dp }

  val surfaceColor by transition.animateColor(
    transitionSpec = { tween(durationMillis = colorDuration, easing = NextToolsMotion.StandardEasing) },
    label = "SuperficieAcordeon",
  ) { isExpanded ->
    when {
      isDark && isExpanded -> Color(0xFF152035)
      isDark -> Color(0xFF111A2B)
      else -> Color(0xFFFFFFFF)
    }
  }

  val primaryAccent = MaterialTheme.colorScheme.primary
  val borderColor by transition.animateColor(
    transitionSpec = { tween(durationMillis = colorDuration, easing = NextToolsMotion.StandardEasing) },
    label = "BordeAcordeon",
  ) { isExpanded ->
    when {
      isExpanded -> primaryAccent.copy(alpha = if (isDark) 0.42f else 0.32f)
      isDark -> Color(0x26FFFFFF)
      else -> Color(0xFFE4E9F2)
    }
  }

  val chevronContainerColor by transition.animateColor(
    transitionSpec = { tween(durationMillis = colorDuration, easing = NextToolsMotion.StandardEasing) },
    label = "FondoChevronAcordeon",
  ) { isExpanded ->
    if (isExpanded) primaryAccent.copy(alpha = 0.14f)
    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (isDark) 0.45f else 0.65f)
  }

  val chevronTint by transition.animateColor(
    transitionSpec = { tween(durationMillis = colorDuration, easing = NextToolsMotion.StandardEasing) },
    label = "TinteChevronAcordeon",
  ) { isExpanded ->
    if (isExpanded) primaryAccent else MaterialTheme.colorScheme.onSurfaceVariant
  }

  val dividerColor = if (isDark) Color(0x1FFFFFFF) else Color(0xFFE8EDF5)
  val cardShape = RoundedCornerShape(cornerRadius)

  Surface(
    modifier = modifier.fillMaxWidth(),
    shape = cardShape,
    color = surfaceColor,
    border = BorderStroke(1.dp, borderColor),
    shadowElevation = elevation,
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      Row(
        modifier =
          Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .semantics { stateDescription = if (expanded) "Expandido" else "Contraído" }
            .clickable(role = Role.Button) { expanded = !expanded }
            .padding(horizontal = 18.dp, vertical = 16.dp),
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
          Spacer(modifier = Modifier.width(8.dp))
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = primaryAccent.copy(alpha = if (expanded) 0.18f else 0.11f),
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
                  .graphicsLayer { rotationZ = chevronRotation },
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
            modifier = Modifier.padding(horizontal = 18.dp),
            color = dividerColor,
          )
          Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp),
            content = content,
          )
        }
      }
    }
  }
}
