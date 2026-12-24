package com.nexttools.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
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
import com.nexttools.app.domain.insights.HealthCureAction
import com.nexttools.app.domain.insights.HealthCureItem
import com.nexttools.app.domain.insights.HealthCurePlan
import com.nexttools.app.domain.insights.HealthCureSeverity
import com.nexttools.app.ui.theme.LocalSystemAnimatorsEnabled
import com.nexttools.app.ui.theme.NextToolsMotion

/**
 * Banda interactiva compacta dentro de la tarjeta principal de Salud que muestra exactamente
 * cuántos puntos faltan para llegar al 100 % y despliega las curas reales en un toque.
 */
@Composable
fun HealthCurePlanInlinePanel(
  plan: HealthCurePlan,
  expanded: Boolean,
  onToggleExpanded: () -> Unit,
  onExecuteAction: (HealthCureAction) -> Unit,
  modifier: Modifier = Modifier,
  isExecutingOptimization: Boolean = false,
) {
  val view = LocalView.current
  val animatorsOn = LocalSystemAnimatorsEnabled.current
  val bannerInteraction = remember { MutableInteractionSource() }
  val allItems = plan.scoreReducers + plan.advisoryItems

  val bannerTitle =
    when {
      plan.pointsMissing > 0 -> "¿Cómo llegar al 100 %? (+${plan.pointsMissing} pts)"
      allItems.isNotEmpty() -> "Recomendaciones preventivas (${allItems.size})"
      else -> "Equipo al 100 % · Todo en rango óptimo"
    }
  val accentColor =
    when {
      plan.scoreReducers.any { it.severity == HealthCureSeverity.CRITICA } -> MaterialTheme.colorScheme.error
      plan.pointsMissing > 0 || allItems.isNotEmpty() -> MaterialTheme.colorScheme.primary
      else -> MaterialTheme.colorScheme.tertiary
    }

  Column(modifier = modifier.fillMaxWidth()) {
    Surface(
      shape = MaterialTheme.shapes.medium,
      color = accentColor.copy(alpha = 0.09f),
      border = BorderStroke(1.dp, accentColor.copy(alpha = 0.24f)),
      modifier =
        Modifier
          .fillMaxWidth()
          .tactilePressScale(bannerInteraction, pressedScale = 0.985f, enabled = allItems.isNotEmpty())
          .clip(MaterialTheme.shapes.medium)
          .semantics { stateDescription = if (expanded) "Expandido" else "Contraído" }
          .clickable(
            enabled = allItems.isNotEmpty(),
            interactionSource = bannerInteraction,
            indication = null,
            role = Role.Button,
          ) {
            view.performTactileFeedback(TactileFeedbackType.SEGMENT)
            onToggleExpanded()
          },
    ) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = bannerTitle,
            style = MaterialTheme.typography.labelLarge,
            color = accentColor,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          if (!expanded) {
            Text(
              text = plan.summaryNote,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
        if (allItems.isNotEmpty()) {
          val chevronRotationState =
            animateFloatAsState(
              targetValue = if (expanded) 180f else 0f,
              animationSpec = NextToolsMotion.chevronRotationSpec(animatorsOn),
              label = "cure_plan_chevron",
            )
          Spacer(modifier = Modifier.width(8.dp))
          Icon(
            imageVector = NextToolsIcons.ExpandMore,
            contentDescription = if (expanded) "Ocultar plan de mejora" else "Ver plan de mejora",
            tint = accentColor,
            modifier =
              Modifier
                .size(20.dp)
                .graphicsLayer { rotationZ = chevronRotationState.value },
          )
        }
      }
    }

    AnimatedVisibility(
      visible = expanded && allItems.isNotEmpty(),
      enter = NextToolsMotion.nestedAccordionExpandTransition(animatorsOn),
      exit = NextToolsMotion.nestedAccordionCollapseTransition(animatorsOn),
    ) {
      Column(
        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text(
          text = plan.summaryNote,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        allItems.forEach { item ->
          HealthCureItemRow(
            item = item,
            isExecutingOptimization = isExecutingOptimization,
            onExecuteAction = onExecuteAction,
          )
        }
      }
    }
  }
}

@Composable
private fun HealthCureItemRow(
  item: HealthCureItem,
  isExecutingOptimization: Boolean,
  onExecuteAction: (HealthCureAction) -> Unit,
) {
  val badgeColor =
    when (item.severity) {
      HealthCureSeverity.CRITICA -> MaterialTheme.colorScheme.error
      HealthCureSeverity.MEDIA -> MaterialTheme.colorScheme.primary
      HealthCureSeverity.PREVENTIVA -> MaterialTheme.colorScheme.tertiary
    }
  val badgeText = if (item.pointsLost > 0) "-${item.pointsLost} pts" else "Aviso"

  Surface(
    shape = MaterialTheme.shapes.medium,
    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(11.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = item.title,
          style = MaterialTheme.typography.labelLarge,
          color = MaterialTheme.colorScheme.onSurface,
          fontWeight = FontWeight.SemiBold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f).padding(end = 8.dp),
        )
        Surface(
          shape = MaterialTheme.shapes.small,
          color = badgeColor.copy(alpha = 0.14f),
        ) {
          Text(
            text = badgeText,
            style = MaterialTheme.typography.labelSmall,
            color = badgeColor,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
          )
        }
      }
      Text(
        text = item.explanation,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        val primaryBusy = isExecutingOptimization && item.primaryAction == HealthCureAction.OPTIMIZE_MEMORY
        TactileFilledTonalButton(
          onClick = { onExecuteAction(item.primaryAction) },
          enabled = !primaryBusy,
          modifier = Modifier.weight(1f),
          contentPadding = CompactButtonPadding,
        ) {
          Text(
            text = if (primaryBusy) "Limpiando..." else item.primaryActionLabel,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
          )
        }
        val secondaryAction = item.secondaryAction
        val secondaryLabel = item.secondaryActionLabel
        if (secondaryAction != null && !secondaryLabel.isNullOrBlank()) {
          TactileOutlinedButton(
            onClick = { onExecuteAction(secondaryAction) },
            modifier = Modifier.weight(0.9f),
            contentPadding = CompactButtonPadding,
          ) {
            Text(
              text = secondaryLabel,
              style = MaterialTheme.typography.labelMedium,
              maxLines = 1,
              softWrap = false,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }
    }
  }
}
