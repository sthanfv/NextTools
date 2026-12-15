package com.nexttools.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexttools.app.domain.insights.HealthMood
import com.nexttools.app.ui.theme.NextToolsMotion
import com.nexttools.app.ui.theme.isNextToolsDarkTheme

/**
 * Fondo ambiental limpio estilo Material 3 / Liquid Glass optimizado a 120 FPS (drawWithCache).
 * Mantiene superficies neutras y descansadas en modo claro y oscuro para reducir la fatiga visual
 * incluso cuando Material You extrae tonos cálidos o intensos del fondo de pantalla.
 */
@Composable
fun LiquidGlassBackground(
  mood: HealthMood = HealthMood.OPTIMO,
  modifier: Modifier = Modifier,
  content: @Composable () -> Unit,
) {
  val isDark = isNextToolsDarkTheme()
  val scheme = MaterialTheme.colorScheme
  val baseColor by animateColorAsState(
    targetValue = if (isDark) Color(0xFF080D16) else Color(0xFFF4F6FA),
    animationSpec = tween(durationMillis = 260),
    label = "BaseFondoTema",
  )

  val targetPrimaryOrb =
    when (mood) {
      HealthMood.OPTIMO -> scheme.primary.copy(alpha = if (isDark) 0.18f else 0.06f)
      HealthMood.ATENCION -> if (isDark) Color(0x34F59E0B) else Color(0x1AF59E0B)
      HealthMood.ALERTA -> if (isDark) Color(0x34EF4444) else Color(0x1AEF4444)
    }

  val animatedPrimaryOrb by animateColorAsState(
    targetValue = targetPrimaryOrb,
    animationSpec = tween(durationMillis = 700),
    label = "TransicionColorAmbiental",
  )

  val secondaryOrb = scheme.tertiary.copy(alpha = if (isDark) 0.12f else 0.05f)

  Box(
    modifier =
      modifier
        .fillMaxSize()
        .background(baseColor)
        .drawWithCache {
          val c1 = Offset(size.width * 0.15f, size.height * 0.10f)
          val r1 = size.minDimension * 0.65f
          val b1 = Brush.radialGradient(listOf(animatedPrimaryOrb, Color.Transparent), center = c1, radius = r1)

          val c2 = Offset(size.width * 0.90f, size.height * 0.42f)
          val r2 = size.minDimension * 0.58f
          val b2 = Brush.radialGradient(listOf(secondaryOrb, Color.Transparent), center = c2, radius = r2)

          onDrawBehind {
            drawCircle(brush = b1, radius = r1, center = c1)
            drawCircle(brush = b2, radius = r2, center = c2)
          }
        },
  ) {
    content()
  }
}

/**
 * Márgenes adaptativos con aire respiratorio que protegen pantallas curvas (20 dp horizontales)
 * y respetan la altura real de la barra de navegación del sistema (gestos o 3 botones clásicos).
 */
@Composable
fun adaptiveListContentPadding(): PaddingValues {
  val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
  return PaddingValues(
    start = 20.dp,
    top = 10.dp,
    end = 20.dp,
    bottom = navBarBottom + 104.dp,
  )
}

/**
 * Contenedor adaptativo Celular / Tablet que centra el contenido hasta 920 dp.
 */
@Composable
fun AdaptiveScreenContainer(
  modifier: Modifier = Modifier,
  content: @Composable (isTablet: Boolean) -> Unit,
) {
  BoxWithConstraints(
    modifier = modifier.fillMaxSize(),
    contentAlignment = Alignment.TopCenter,
  ) {
    val isTablet = maxWidth >= 600.dp
    Box(modifier = Modifier.widthIn(max = 920.dp).fillMaxSize()) { content(isTablet) }
  }
}

/**
 * Fila Bento que iguala la altura exacta entre sus tarjetas hijas con separación holgada.
 */
@Composable
fun EqualHeightBentoRow(
  modifier: Modifier = Modifier,
  content: @Composable RowScope.() -> Unit,
) {
  Row(
    modifier = modifier.fillMaxWidth().height(IntrinsicSize.Max),
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    content = content,
  )
}

/**
 * Tarjeta limpia de alta legibilidad inspirada en Material Design 3.
 * Ofrece espacios en blanco equilibrados, borde sutil y jerarquía tipográfica clara.
 */
@Composable
fun GlassCard(
  title: String? = null,
  subtitle: String? = null,
  fillHeight: Boolean = false,
  animateSizeChanges: Boolean = false,
  modifier: Modifier = Modifier,
  content: @Composable ColumnScope.() -> Unit,
) {
  val isDark = isNextToolsDarkTheme()
  val animatorsOn = remember { NextToolsMotion.areSystemAnimatorsEnabled() }
  val shape = remember { RoundedCornerShape(24.dp) }

  val surfaceColor by animateColorAsState(
    targetValue = if (isDark) Color(0xFF111A2B) else Color(0xFFFFFFFF),
    animationSpec = tween(durationMillis = 260),
    label = "SuperficieTarjeta",
  )
  val borderColor by animateColorAsState(
    targetValue = if (isDark) Color(0x26FFFFFF) else Color(0xFFE4E9F2),
    animationSpec = tween(durationMillis = 260),
    label = "BordeTarjeta",
  )

  val cardModifier =
    when {
      fillHeight -> modifier.fillMaxWidth().fillMaxHeight()
      animateSizeChanges ->
        modifier
          .fillMaxWidth()
          .animateContentSize(animationSpec = NextToolsMotion.containerSizeSpec(animatorsOn))
      else -> modifier.fillMaxWidth()
    }

  Surface(
    modifier = cardModifier,
    shape = shape,
    color = surfaceColor,
    border = BorderStroke(1.dp, borderColor),
    shadowElevation = if (isDark) 0.dp else 1.dp,
  ) {
    Column(
      modifier =
        (if (fillHeight) Modifier.fillMaxHeight() else Modifier)
          .padding(horizontal = 18.dp, vertical = 16.dp),
      verticalArrangement = if (fillHeight) Arrangement.SpaceBetween else Arrangement.Top,
    ) {
      if (!title.isNullOrBlank() || !subtitle.isNullOrBlank()) {
        Column {
          if (!title.isNullOrBlank()) {
            Text(
              text = title,
              style = MaterialTheme.typography.titleMedium,
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
          }
          if (!subtitle.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
              text = subtitle,
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
          }
          Spacer(modifier = Modifier.height(14.dp))
        }
      }
      content()
    }
  }
}

/**
 * Mosaico Bento compacto de lectura instantánea ("Dato primero"):
 * etiqueta breve, cifra dominante y nota de una sola línea que escala con seguridad en fuentes grandes.
 */
@Composable
fun BentoGlassTile(
  label: String,
  mainValue: String,
  humanNote: String,
  modifier: Modifier = Modifier,
) {
  val fontScale = LocalDensity.current.fontScale
  val valueStyle =
    if (fontScale >= 1.2f || mainValue.length > 10) MaterialTheme.typography.titleMedium
    else MaterialTheme.typography.headlineSmall

  GlassCard(fillHeight = true, modifier = modifier) {
    Column {
      Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Spacer(modifier = Modifier.height(6.dp))
      Text(
        text = mainValue,
        style = valueStyle,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
    Spacer(modifier = Modifier.height(8.dp))
    Text(
      text = humanNote,
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}
