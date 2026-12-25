package com.nexttools.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexttools.app.ui.theme.LocalSystemAnimatorsEnabled
import com.nexttools.app.ui.theme.NextToolsMotion
import com.nexttools.app.ui.theme.NextToolsSpacing
import com.nexttools.app.ui.theme.nextToolsSurfaceColors

/**
 * Encabezado de sección calmo Material Design 3 que flota sobre un contenedor agrupado,
 * reduciendo el ruido visual de múltiples tarjetas con borde independiente.
 */
@Composable
fun CalmSectionHeader(
  title: String,
  modifier: Modifier = Modifier,
) {
  Text(
    text = title,
    style = MaterialTheme.typography.labelLarge,
    fontWeight = FontWeight.SemiBold,
    color = MaterialTheme.colorScheme.primary,
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
    modifier = modifier.fillMaxWidth().padding(start = 6.dp, top = 4.dp, bottom = 2.dp),
  )
}

/**
 * Contenedor tonal agrupado Material Design 3 con borde ultra-sutil y separación limpia entre filas.
 * Ideal para agrupar ajustes, diagnósticos y accesos sin apilar decenas de cajas independientes.
 */
@Composable
fun CalmGroupedCard(
  modifier: Modifier = Modifier,
  content: @Composable ColumnScope.() -> Unit,
) {
  val surfaces = nextToolsSurfaceColors()
  val border = remember(surfaces.cardBorder) { BorderStroke(0.75.dp, surfaces.cardBorder) }
  Surface(
    modifier = modifier.fillMaxWidth(),
    shape = MaterialTheme.shapes.large,
    color = surfaces.cardSurface,
    contentColor = MaterialTheme.colorScheme.onSurface,
    border = border,
    shadowElevation = surfaces.cardShadowElevation,
  ) {
    Column(modifier = Modifier.fillMaxWidth(), content = content)
  }
}

/**
 * Divisor interno sutil entre filas dentro de un [CalmGroupedCard].
 */
@Composable
fun CalmGroupDivider(modifier: Modifier = Modifier) {
  val surfaces = nextToolsSurfaceColors()
  HorizontalDivider(
    modifier = modifier.padding(horizontal = NextToolsSpacing.cardHorizontal),
    thickness = 0.75.dp,
    color = surfaces.cardDivider,
  )
}

/**
 * Fila interactiva serena de al menos 56 dp dentro de un [CalmGroupedCard].
 * Presenta título claro, subtítulo descansado, insignia tonal opcional y chevron o acción final.
 */
@Composable
fun CalmActionRow(
  title: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  subtitle: String? = null,
  badge: String? = null,
  testTagName: String? = null,
  trailingContent: (@Composable () -> Unit)? = null,
) {
  val view = LocalView.current
  val interaction = remember { MutableInteractionSource() }
  val primaryAccent = MaterialTheme.colorScheme.primary
  val baseModifier =
    if (testTagName != null) modifier.testTag(testTagName) else modifier

  Row(
    modifier =
      baseModifier
        .fillMaxWidth()
        .heightIn(min = 56.dp)
        .clickable(
          interactionSource = interaction,
          indication = ripple(color = primaryAccent),
          role = Role.Button,
        ) {
          view.performTactileFeedback(TactileFeedbackType.CONFIRM)
          onClick()
        }
        .padding(horizontal = NextToolsSpacing.cardHorizontal, vertical = 14.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
      if (!subtitle.isNullOrBlank()) {
        Spacer(modifier = Modifier.height(2.dp))
        Text(
          text = subtitle,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }

    if (!badge.isNullOrBlank()) {
      Spacer(modifier = Modifier.width(NextToolsSpacing.inlineGap))
      Surface(
        shape = MaterialTheme.shapes.small,
        color = primaryAccent.copy(alpha = 0.11f),
        contentColor = primaryAccent,
      ) {
        Text(
          text = badge,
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

    Spacer(modifier = Modifier.width(8.dp))
    if (trailingContent != null) {
      trailingContent()
    } else {
      Icon(
        imageVector = NextToolsIcons.ExpandMore,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(20.dp).graphicsLayer { rotationZ = -90f },
      )
    }
  }
}

/**
 * Fila expandible en línea para agrupar herramientas o diagnósticos dentro de un solo [CalmGroupedCard]
 * sin generar múltiples tarjetas con borde independiente.
 */
@Composable
fun CalmExpandableRow(
  title: String,
  modifier: Modifier = Modifier,
  subtitle: String? = null,
  summaryBadge: String? = null,
  initialExpanded: Boolean = false,
  content: @Composable ColumnScope.() -> Unit,
) {
  val view = LocalView.current
  val animatorsOn = LocalSystemAnimatorsEnabled.current
  val interaction = remember { MutableInteractionSource() }
  var expanded by rememberSaveable(title) { mutableStateOf(initialExpanded) }
  val chevronRotationState =
    animateFloatAsState(
      targetValue = if (expanded) 180f else 0f,
      animationSpec = NextToolsMotion.chevronRotationSpec(animatorsOn),
      label = "RotacionFilaExpandibleCalma",
    )
  val primaryAccent = MaterialTheme.colorScheme.primary
  val colorSpec = remember(animatorsOn) { NextToolsMotion.expressiveEffectsColorSpec(animatorsOn) }
  val badgeColor by
    animateColorAsState(
      targetValue = primaryAccent.copy(alpha = if (expanded) 0.16f else 0.10f),
      animationSpec = colorSpec,
      label = "FondoInsigniaFilaCalma",
    )
  val chevronTint by
    animateColorAsState(
      targetValue = if (expanded) primaryAccent else MaterialTheme.colorScheme.onSurfaceVariant,
      animationSpec = colorSpec,
      label = "TinteChevronFilaCalma",
    )

  Column(modifier = modifier.fillMaxWidth()) {
    Row(
      modifier =
        Modifier
          .fillMaxWidth()
          .heightIn(min = 56.dp)
          .tactilePressScale(interaction, pressedScale = 0.988f)
          .semantics { stateDescription = if (expanded) "Expandido" else "Contraído" }
          .clickable(
            interactionSource = interaction,
            indication = ripple(color = primaryAccent),
            role = Role.Button,
          ) {
            val next = !expanded
            view.performTactileFeedback(
              if (next) TactileFeedbackType.TOGGLE_ON else TactileFeedbackType.TOGGLE_OFF,
            )
            expanded = next
          }
          .padding(horizontal = NextToolsSpacing.cardHorizontal, vertical = 14.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = title,
          style = MaterialTheme.typography.titleSmall,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
        if (!subtitle.isNullOrBlank()) {
          Spacer(modifier = Modifier.height(2.dp))
          Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
      if (!summaryBadge.isNullOrBlank()) {
        Spacer(modifier = Modifier.width(NextToolsSpacing.inlineGap))
        Surface(
          shape = MaterialTheme.shapes.small,
          color = badgeColor,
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
      Spacer(modifier = Modifier.width(8.dp))
      Box(contentAlignment = Alignment.Center, modifier = Modifier.size(28.dp)) {
        Icon(
          imageVector = NextToolsIcons.ExpandMore,
          contentDescription = if (expanded) "Contraer sección" else "Expandir sección",
          tint = chevronTint,
          modifier = Modifier.size(20.dp).graphicsLayer { rotationZ = chevronRotationState.value },
        )
      }
    }

    AnimatedVisibility(
      visible = expanded,
      enter = NextToolsMotion.accordionExpandTransition(animatorsOn),
      exit = NextToolsMotion.accordionCollapseTransition(animatorsOn),
    ) {
      Column(
        modifier =
          Modifier
            .fillMaxWidth()
            .padding(
              start = NextToolsSpacing.cardHorizontal,
              end = NextToolsSpacing.cardHorizontal,
              bottom = NextToolsSpacing.cardVertical,
            ),
        content = content,
      )
    }
  }
}
