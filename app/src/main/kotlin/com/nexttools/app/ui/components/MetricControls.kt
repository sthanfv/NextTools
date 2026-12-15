package com.nexttools.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColor
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexttools.app.ui.theme.NextToolsMotion
import com.nexttools.app.ui.theme.isNextToolsDarkTheme
import java.util.Locale

/** Padding horizontal compacto para botones en pantallas estrechas o con fuente grande. */
val CompactButtonPadding = PaddingValues(horizontal = 14.dp, vertical = 11.dp)

/**
 * Barra segmentada limpia estilo iOS / Material 3 que adapta su tipografía ante escalas de fuente grandes
 * para evitar cortes de etiquetas en pantallas compactas de 360 dp.
 */
@Composable
fun GlassSegmentedControl(
  options: List<String>,
  selectedIndex: Int,
  onSelect: (Int) -> Unit,
  modifier: Modifier = Modifier,
) {
  val isDark = isNextToolsDarkTheme()
  val fontScale = LocalDensity.current.fontScale
  val containerBg by animateColorAsState(
    targetValue = if (isDark) Color(0xFF111A2B) else Color(0xFFFFFFFF),
    animationSpec = tween(durationMillis = 260),
    label = "FondoControlSegmentado",
  )
  val borderCol by animateColorAsState(
    targetValue = if (isDark) Color(0x26FFFFFF) else Color(0xFFE4E9F2),
    animationSpec = tween(durationMillis = 260),
    label = "BordeControlSegmentado",
  )
  val textStyle =
    if (options.size >= 4 && fontScale >= 1.15f) MaterialTheme.typography.labelSmall
    else MaterialTheme.typography.labelLarge

  Surface(
    modifier = modifier.fillMaxWidth(),
    shape = RoundedCornerShape(18.dp),
    color = containerBg,
    border = BorderStroke(1.dp, borderCol),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(4.dp),
      horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      options.forEachIndexed { index, label ->
        val selected = index == selectedIndex
        val bgColor by animateColorAsState(
          targetValue = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
          animationSpec = tween(durationMillis = 200),
          label = "FondoSegmento",
        )
        val txtColor by animateColorAsState(
          targetValue =
            if (selected) MaterialTheme.colorScheme.onPrimary
            else MaterialTheme.colorScheme.onSurfaceVariant,
          animationSpec = tween(durationMillis = 200),
          label = "TextoSegmento",
        )
        Box(
          modifier =
            Modifier
              .weight(1f)
              .clip(RoundedCornerShape(14.dp))
              .background(bgColor)
              .clickable(role = Role.Tab) { onSelect(index) }
              .padding(vertical = 9.dp, horizontal = 4.dp),
          contentAlignment = Alignment.Center,
        ) {
          Text(
            text = label,
            style = textStyle,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = txtColor,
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
 * en vertical cuando el ancho es compacto o la escala de fuente del sistema supera 1.2x.
 */
@Composable
fun AdaptiveActionRow(
  modifier: Modifier = Modifier,
  primary: @Composable (Modifier) -> Unit,
  secondary: @Composable (Modifier) -> Unit,
) {
  val fontScale = LocalDensity.current.fontScale
  BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
    val stackVertically = fontScale >= 1.22f || maxWidth < 290.dp
    if (stackVertically) {
      Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        primary(Modifier.fillMaxWidth())
        secondary(Modifier.fillMaxWidth())
      }
    } else {
      Row(
        modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        primary(Modifier.weight(1f).fillMaxHeight())
        secondary(Modifier.weight(1f).fillMaxHeight())
      }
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
  val animatorsOn = remember { NextToolsMotion.areSystemAnimatorsEnabled() }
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
 * chevron con física `spring`, fondo y borde reactivos y etiqueta con fundido cruzado.
 */
@Composable
fun ExpandableTechnicalSection(
  toggleTitle: String = "Ver detalles técnicos",
  initialExpanded: Boolean = false,
  modifier: Modifier = Modifier,
  content: @Composable ColumnScope.() -> Unit,
) {
  val animatorsOn = remember { NextToolsMotion.areSystemAnimatorsEnabled() }
  val colorDuration = if (animatorsOn) NextToolsMotion.DURATION_SHORT_4 else 0
  var expanded by rememberSaveable(toggleTitle) { mutableStateOf(initialExpanded) }
  val transition = updateTransition(targetState = expanded, label = "TransicionAcordeonInterno")

  val chevronRotation by transition.animateFloat(
    transitionSpec = { NextToolsMotion.chevronRotationSpec(animatorsOn) },
    label = "RotacionAcordeonInterno",
  ) { isExpanded -> if (isExpanded) 180f else 0f }

  val primaryAccent = MaterialTheme.colorScheme.primary
  val headerBg by transition.animateColor(
    transitionSpec = { tween(durationMillis = colorDuration, easing = NextToolsMotion.StandardEasing) },
    label = "FondoCabeceraAcordeonInterno",
  ) { isExpanded -> primaryAccent.copy(alpha = if (isExpanded) 0.15f else 0.08f) }

  val headerBorder by transition.animateColor(
    transitionSpec = { tween(durationMillis = colorDuration, easing = NextToolsMotion.StandardEasing) },
    label = "BordeCabeceraAcordeonInterno",
  ) { isExpanded -> primaryAccent.copy(alpha = if (isExpanded) 0.28f else 0.0f) }

  val headerShape = remember { RoundedCornerShape(14.dp) }
  val headerLabel =
    if (expanded) "Ocultar $toggleTitle".replaceFirstChar { it.uppercase() } else toggleTitle

  Column(modifier = modifier.fillMaxWidth()) {
    Surface(
      shape = headerShape,
      color = headerBg,
      border = BorderStroke(1.dp, headerBorder),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Row(
        modifier =
          Modifier
            .fillMaxWidth()
            .clip(headerShape)
            .semantics { stateDescription = if (expanded) "Expandido" else "Contraído" }
            .clickable(role = Role.Button) { expanded = !expanded }
            .padding(horizontal = 14.dp, vertical = 11.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        AnimatedContent(
          targetState = headerLabel,
          transitionSpec = {
            fadeIn(tween(if (animatorsOn) NextToolsMotion.DURATION_SHORT_4 else 0)) togetherWith
              fadeOut(tween(if (animatorsOn) NextToolsMotion.DURATION_SHORT_2 else 0))
          },
          label = "TextoCabeceraAcordeonInterno",
          modifier = Modifier.weight(1f).padding(end = 8.dp),
        ) { labelText ->
          Text(
            text = labelText,
            style = MaterialTheme.typography.labelLarge,
            color = primaryAccent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        Icon(
          imageVector = NextToolsIcons.ExpandMore,
          contentDescription = if (expanded) "Contraer" else "Expandir",
          tint = primaryAccent,
          modifier =
            Modifier
              .size(20.dp)
              .graphicsLayer { rotationZ = chevronRotation },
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
 * Fila clave-valor adaptativa a prueba de pantallas compactas (360 dp) y fuentes grandes (fontScale >= 1.15x).
 * Evita por diseño el colapso vertical letra por letra y ofrece espaciado limpio para lectura descansada:
 * - Si el valor es extenso o la fuente está escalada, apila en vertical (estilo iOS / Material 3).
 * - En horizontal reparte pesos explícitos (0.44 / 0.56) para que ningún texto aplaste al otro.
 */
@Composable
fun MetricKeyValueRow(label: String, value: String, modifier: Modifier = Modifier) {
  val fontScale = LocalDensity.current.fontScale
  BoxWithConstraints(modifier = modifier.fillMaxWidth().padding(vertical = 6.dp)) {
    val shouldStack =
      fontScale >= 1.18f ||
        maxWidth < 280.dp ||
        value.length > 22 ||
        (label.length + value.length) > 34

    if (shouldStack) {
      Column(modifier = Modifier.fillMaxWidth()) {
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
        modifier = Modifier.fillMaxWidth(),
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
