package com.nexttools.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected as semanticSelected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexttools.app.ui.theme.LocalSystemAnimatorsEnabled
import com.nexttools.app.ui.theme.NextToolsMotion
import com.nexttools.app.ui.theme.nextToolsSurfaceColors
import java.util.Locale

/** Padding horizontal compacto para botones en pantallas estrechas o con fuente grande. */
val CompactButtonPadding = PaddingValues(horizontal = 14.dp, vertical = 11.dp)

/**
 * Barra segmentada limpia estilo iOS / Material 3 que adapta su tipografía ante escalas de fuente grandes,
 * suaviza la transición cromática de la pestaña activa y respeta animaciones reducidas.
 */
@Composable
fun GlassSegmentedControl(
  options: List<String>,
  selectedIndex: Int,
  onSelect: (Int) -> Unit,
  modifier: Modifier = Modifier,
) {
  val view = LocalView.current
  val surfaces = nextToolsSurfaceColors()
  val animatorsOn = LocalSystemAnimatorsEnabled.current
  val border = remember(surfaces.cardBorder) { BorderStroke(1.dp, surfaces.cardBorder) }
  val fontScale = LocalDensity.current.fontScale
  val textStyle =
    if (options.size >= 4 && fontScale >= 1.15f) MaterialTheme.typography.labelSmall
    else MaterialTheme.typography.labelLarge
  val primaryColor = MaterialTheme.colorScheme.primary
  val onPrimaryColor = MaterialTheme.colorScheme.onPrimary
  val unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
  val segmentShape = MaterialTheme.shapes.small
  val colorSpec =
    remember(animatorsOn) {
      tween<Color>(
        durationMillis = if (animatorsOn) NextToolsMotion.DURATION_SHORT_4 else 0,
        easing = NextToolsMotion.StandardEasing,
      )
    }

  Surface(
    modifier = modifier.fillMaxWidth(),
    shape = MaterialTheme.shapes.medium,
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    contentColor = MaterialTheme.colorScheme.onSurface,
    border = border,
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(4.dp),
      horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      options.forEachIndexed { index, label ->
        val selected = index == selectedIndex
        val interactionSource = remember { MutableInteractionSource() }
        val pillBg by
          animateColorAsState(
            targetValue = if (selected) primaryColor else Color.Transparent,
            animationSpec = colorSpec,
            label = "FondoPestanaSegmentada",
          )
        val labelColor by
          animateColorAsState(
            targetValue = if (selected) onPrimaryColor else unselectedTextColor,
            animationSpec = colorSpec,
            label = "TextoPestanaSegmentada",
          )
        Box(
          modifier =
            Modifier
              .weight(1f)
              .tactilePressScale(interactionSource, NextToolsMotion.TACTILE_PRESSED_SCALE_CHIP)
              .clip(segmentShape)
              .background(pillBg)
              .semantics { semanticSelected = selected }
              .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Tab,
              ) {
                view.performTactileFeedback(TactileFeedbackType.SEGMENT)
                onSelect(index)
              }
              .padding(vertical = 9.dp, horizontal = 4.dp),
          contentAlignment = Alignment.Center,
        ) {
          Text(
            text = label,
            style = textStyle,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = labelColor,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }
  }
}

/**
 * Par de acciones adaptativo que mantiene altura idéntica en horizontal y se apila automáticamente
 * en vertical en pantallas compactas o con escala de fuente >= 1.22x sin usar `SubcomposeLayout`.
 */
@Composable
fun AdaptiveActionRow(
  modifier: Modifier = Modifier,
  primary: @Composable (Modifier) -> Unit,
  secondary: @Composable (Modifier) -> Unit,
) {
  val fontScale = LocalDensity.current.fontScale
  val screenWidthDp = LocalConfiguration.current.screenWidthDp
  val stackVertically = fontScale >= 1.22f || screenWidthDp < 360
  if (stackVertically) {
    Column(
      modifier = modifier.fillMaxWidth(),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      primary(Modifier.fillMaxWidth())
      secondary(Modifier.fillMaxWidth())
    }
  } else {
    Row(
      modifier = modifier.fillMaxWidth().height(IntrinsicSize.Min),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      primary(Modifier.weight(1f).fillMaxHeight())
      secondary(Modifier.weight(1f).fillMaxHeight())
    }
  }
}

/**
 * Texto numérico animado con deslizamiento vertical suave (respeta animaciones del sistema).
 */
@Composable
fun AnimatedMetricText(
  text: String,
  modifier: Modifier = Modifier,
  color: Color = MaterialTheme.colorScheme.onSurface,
) {
  val animatorsOn = LocalSystemAnimatorsEnabled.current
  if (!animatorsOn) {
    Text(
      text = text,
      style = MaterialTheme.typography.headlineSmall,
      color = color,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = modifier,
    )
  } else {
    AnimatedContent(
      targetState = text,
      transitionSpec = {
        (fadeIn(tween(180)) + slideInVertically(tween(180)) { it / 3 }) togetherWith
          (fadeOut(tween(140)) + slideOutVertically(tween(140)) { -it / 3 })
      },
      label = "MetricaAnimada",
      modifier = modifier,
    ) { target ->
      Text(
        text = target,
        style = MaterialTheme.typography.headlineSmall,
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

/**
 * Acordeón interno Material Design 3 de revelación progresiva con transición fluida Expressive,
 * chevron diferido estrictamente a la fase Draw con física `spring` y cambio de tema instantáneo.
 */
@Composable
fun ExpandableTechnicalSection(
  toggleTitle: String = "Ver detalles técnicos",
  initialExpanded: Boolean = false,
  modifier: Modifier = Modifier,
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
  val headerBg = primaryAccent.copy(alpha = if (expanded) 0.15f else 0.08f)
  val headerBorder =
    if (expanded) remember(primaryAccent) { BorderStroke(1.dp, primaryAccent.copy(alpha = 0.28f)) }
    else null
  val headerShape = MaterialTheme.shapes.small
  val headerLabel =
    if (expanded) "Ocultar $toggleTitle".replaceFirstChar { it.uppercase() } else toggleTitle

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
            .clip(headerShape)
            .semantics { stateDescription = if (expanded) "Expandido" else "Contraído" }
            .clickable(
              interactionSource = headerInteraction,
              indication = null,
              role = Role.Button,
            ) {
              view.performTactileFeedback(TactileFeedbackType.CLICK)
              expanded = !expanded
            }
            .padding(horizontal = 14.dp, vertical = 11.dp),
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

/**
 * Fila clave-valor adaptativa a prueba de pantallas compactas (360 dp) y fuentes grandes (fontScale >= 1.18x)
 * sin `SubcomposeLayout` (cero subcomposición en fase Measure durante el scroll de LazyColumn).
 */
@Composable
fun MetricKeyValueRow(label: String, value: String, modifier: Modifier = Modifier) {
  val fontScale = LocalDensity.current.fontScale
  val screenWidthDp = LocalConfiguration.current.screenWidthDp
  val shouldStack =
    fontScale >= 1.18f ||
      screenWidthDp < 350 ||
      value.length > 22 ||
      (label.length + value.length) > 34

  if (shouldStack) {
    Column(modifier = modifier.fillMaxWidth().padding(vertical = 6.dp)) {
      Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Spacer(modifier = Modifier.height(3.dp))
      Text(
        text = value,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
    }
  } else {
    Row(
      modifier = modifier.fillMaxWidth().padding(vertical = 6.dp),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = label,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(0.44f),
      )
      Text(
        text = value,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface,
        textAlign = TextAlign.End,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(0.56f),
      )
    }
  }
}

/**
 * Barra de progreso etiquetada con esquinas redondeadas.
 */
@Composable
fun LabeledProgressMeter(
  label: String,
  detailText: String,
  percent: Float,
  modifier: Modifier = Modifier,
) {
  Column(modifier = modifier.fillMaxWidth().padding(vertical = 6.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = label,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.weight(1f),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        text = detailText,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        maxLines = 1,
        softWrap = false,
      )
    }
    Spacer(modifier = Modifier.height(8.dp))
    LinearProgressIndicator(
      progress = { (percent / 100f).coerceIn(0f, 1f) },
      modifier = Modifier.fillMaxWidth().height(8.dp),
      strokeCap = StrokeCap.Round,
    )
  }
}

/**
 * Formatea bytes crudos en unidades amigables (KB, MB o GB).
 */
fun formatBytesReadable(bytes: Long): String {
  val gb = bytes.toDouble() / (1024.0 * 1024.0 * 1024.0)
  return when {
    gb >= 1.0 -> String.format(Locale.getDefault(), "%.1f GB", gb)
    bytes >= 1024L * 1024L ->
      String.format(Locale.getDefault(), "%.1f MB", bytes.toDouble() / (1024.0 * 1024.0))
    else -> "${(bytes / 1024L).coerceAtLeast(0L)} KB"
  }
}
