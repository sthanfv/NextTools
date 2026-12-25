package com.nexttools.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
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
import java.util.Locale

/**
 * Genera la etiqueta en español natural para el estado expandido de un acordeón interno,
 * evitando dobles verbos como «Ocultar Ver detalles técnicos» o «Ocultar Personalizar caracteres».
 */
internal fun resolveExpandedAccordionTitle(toggleTitle: String): String {
  val clean = toggleTitle.trim()
  if (clean.isEmpty()) return "Ocultar sección"
  return when {
    clean.startsWith("Ver ", ignoreCase = true) ->
      "Ocultar ${clean.drop(4).trimStart().replaceFirstChar { it.lowercase(Locale.ROOT) }}"
    clean.startsWith("Personalizar ", ignoreCase = true) ->
      "Ocultar ajustes de ${clean.drop(13).trimStart().replaceFirstChar { it.lowercase(Locale.ROOT) }}"
    clean.startsWith("Exportar ", ignoreCase = true) -> "Ocultar acciones"
    clean.startsWith("¿") -> "Ocultar ayuda"
    else -> "Ocultar ${clean.replaceFirstChar { it.lowercase(Locale.ROOT) }}"
  }
}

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
  modifier: Modifier = Modifier,
  summaryBadge: String? = null,
  subtitle: String? = null,
  initialExpanded: Boolean = false,
  externalExpandNonce: Long = 0L,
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
  val colorSpec = remember(animatorsOn) { NextToolsMotion.expressiveEffectsColorSpec(animatorsOn) }
  val surfaceColor by
    animateColorAsState(
      targetValue = if (expanded) surfaces.cardSurfaceExpanded else surfaces.cardSurface,
      animationSpec = colorSpec,
      label = "SuperficieAcordeon",
    )
  val borderColor by
    animateColorAsState(
      targetValue =
        if (expanded) primaryAccent.copy(alpha = if (isDark) 0.28f else 0.22f) else surfaces.cardBorder,
      animationSpec = colorSpec,
      label = "BordeAcordeon",
    )
  val border = remember(borderColor) { BorderStroke(0.75.dp, borderColor) }
  val elevation by
    animateDpAsState(
      targetValue = NextToolsMotion.resolveCardElevationDp(expanded, isDark).dp,
      animationSpec = if (animatorsOn) spring(dampingRatio = 1f, stiffness = 520f) else tween(0),
      label = "ElevacionAcordeon",
    )

  val chevronContainerColor by
    animateColorAsState(
      targetValue =
        if (expanded) primaryAccent.copy(alpha = 0.14f)
        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (isDark) 0.28f else 0.45f),
      animationSpec = colorSpec,
      label = "FondoChevronAcordeon",
    )
  val chevronTint by
    animateColorAsState(
      targetValue = if (expanded) primaryAccent else MaterialTheme.colorScheme.onSurfaceVariant,
      animationSpec = colorSpec,
      label = "TinteChevronAcordeon",
    )
  val badgeBgColor by
    animateColorAsState(
      targetValue = primaryAccent.copy(alpha = if (expanded) 0.18f else 0.11f),
      animationSpec = colorSpec,
      label = "FondoInsigniaAcordeon",
    )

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
            .heightIn(min = 56.dp)
            .tactilePressScale(headerInteraction, pressedScale = 0.985f)
            .clip(cardShape)
            .semantics { stateDescription = if (expanded) "Expandido" else "Contraído" }
            .clickable(
              interactionSource = headerInteraction,
              indication = ripple(color = primaryAccent),
              role = Role.Button,
            ) {
              val nextExpanded = !expanded
              view.performTactileFeedback(if (nextExpanded) TactileFeedbackType.TOGGLE_ON else TactileFeedbackType.TOGGLE_OFF)
              expanded = nextExpanded
            }
            .padding(horizontal = NextToolsSpacing.cardHorizontal, vertical = NextToolsSpacing.cardVertical),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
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
            color = badgeBgColor,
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

/**
 * Acordeón interno Material Design 3 Expressive de revelación progresiva con transición por resorte,
 * chevron diferido estrictamente a la fase Draw, onda táctil `ripple` y háptica diferenciada.
 */
@Composable
fun ExpandableTechnicalSection(
  modifier: Modifier = Modifier,
  toggleTitle: String = "Ver detalles técnicos",
  initialExpanded: Boolean = false,
  content: @Composable ColumnScope.() -> Unit,
) {
  val view = LocalView.current
  val animatorsOn = LocalSystemAnimatorsEnabled.current
  val headerInteraction = remember { MutableInteractionSource() }
  var expanded by rememberSaveable(toggleTitle) { mutableStateOf(initialExpanded) }

  val chevronRotationState =
    animateFloatAsState(
      targetValue = if (expanded) 180f else 0f,
      animationSpec = NextToolsMotion.chevronRotationSpec(animatorsOn),
      label = "RotacionAcordeonInterno",
    )

  val primaryAccent = MaterialTheme.colorScheme.primary
  val colorSpec = remember(animatorsOn) { NextToolsMotion.expressiveEffectsColorSpec(animatorsOn) }
  val headerBg by
    animateColorAsState(
      targetValue = primaryAccent.copy(alpha = if (expanded) 0.15f else 0.08f),
      animationSpec = colorSpec,
      label = "FondoAcordeonInterno",
    )
  val headerBorder =
    if (expanded) remember(primaryAccent) { BorderStroke(1.dp, primaryAccent.copy(alpha = 0.28f)) }
    else null
  val headerShape = MaterialTheme.shapes.small
  val headerLabel = if (expanded) resolveExpandedAccordionTitle(toggleTitle) else toggleTitle

  Column(modifier = modifier.fillMaxWidth()) {
    Surface(
      shape = headerShape,
      color = headerBg,
      contentColor = primaryAccent,
      border = headerBorder,
      modifier =
        Modifier
          .fillMaxWidth()
          .tactilePressScale(headerInteraction, pressedScale = 0.985f),
    ) {
      Row(
        modifier =
          Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(headerShape)
            .semantics { stateDescription = if (expanded) "Expandido" else "Contraído" }
            .clickable(
              interactionSource = headerInteraction,
              indication = ripple(color = primaryAccent),
              role = Role.Button,
            ) {
              val nextExpanded = !expanded
              view.performTactileFeedback(
                if (nextExpanded) TactileFeedbackType.TOGGLE_ON else TactileFeedbackType.TOGGLE_OFF,
              )
              expanded = nextExpanded
            }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = headerLabel,
          style = MaterialTheme.typography.labelLarge,
          color = primaryAccent,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f).padding(end = 8.dp),
        )
        Icon(
          imageVector = NextToolsIcons.ExpandMore,
          contentDescription = if (expanded) "Contraer" else "Expandir",
          tint = primaryAccent,
          modifier =
            Modifier
              .size(20.dp)
              .graphicsLayer { rotationZ = chevronRotationState.value },
        )
      }
    }
    AnimatedVisibility(
      visible = expanded,
      enter = NextToolsMotion.nestedAccordionExpandTransition(animatorsOn),
      exit = NextToolsMotion.nestedAccordionCollapseTransition(animatorsOn),
    ) {
      Column(modifier = Modifier.padding(top = 12.dp)) { content() }
    }
  }
}
