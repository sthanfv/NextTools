package com.nexttools.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexttools.app.domain.insights.HealthMood

/**
 * Fondo ambiental Liquid Glass con transición de color sedosa de 900 ms.
 */
@Composable
fun LiquidGlassBackground(
  mood: HealthMood = HealthMood.OPTIMO,
  modifier: Modifier = Modifier,
  content: @Composable () -> Unit,
) {
  val isDark = isSystemInDarkTheme()
  val baseColor = if (isDark) Color(0xFF080D16) else Color(0xFFEEF4FA)

  val targetPrimaryOrb =
    when (mood) {
      HealthMood.OPTIMO -> if (isDark) Color(0x5500C6FF) else Color(0x4438BDF8)
      HealthMood.ATENCION -> if (isDark) Color(0x55F59E0B) else Color(0x44FBBF24)
      HealthMood.ALERTA -> if (isDark) Color(0x55EF4444) else Color(0x44F87171)
    }

  val animatedPrimaryOrb by animateColorAsState(
    targetValue = targetPrimaryOrb,
    animationSpec = tween(durationMillis = 900),
    label = "TransicionColorAmbiental",
  )

  val secondaryOrb = if (isDark) Color(0x447C4DFF) else Color(0x33818CF8)
  val tertiaryOrb = if (isDark) Color(0x3314B8A6) else Color(0x332DD4BF)

  Box(modifier = modifier.fillMaxSize().background(baseColor)) {
    Canvas(modifier = Modifier.fillMaxSize()) {
      drawCircle(
        brush =
          Brush.radialGradient(
            colors = listOf(animatedPrimaryOrb, Color.Transparent),
            center = Offset(size.width * 0.18f, size.height * 0.14f),
            radius = size.minDimension * 0.72f,
          ),
        radius = size.minDimension * 0.72f,
        center = Offset(size.width * 0.18f, size.height * 0.14f),
      )
      drawCircle(
        brush =
          Brush.radialGradient(
            colors = listOf(secondaryOrb, Color.Transparent),
            center = Offset(size.width * 0.88f, size.height * 0.45f),
            radius = size.minDimension * 0.65f,
          ),
        radius = size.minDimension * 0.65f,
        center = Offset(size.width * 0.88f, size.height * 0.45f),
      )
      drawCircle(
        brush =
          Brush.radialGradient(
            colors = listOf(tertiaryOrb, Color.Transparent),
            center = Offset(size.width * 0.3f, size.height * 0.88f),
            radius = size.minDimension * 0.68f,
          ),
        radius = size.minDimension * 0.68f,
        center = Offset(size.width * 0.3f, size.height * 0.88f),
      )
    }
    content()
  }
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
 * Fila Bento que iguala la altura exacta entre sus tarjetas hijas.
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
 * Tarjeta translúcida Liquid Glass con borde luminoso fino.
 */
@Composable
fun GlassCard(
  title: String? = null,
  subtitle: String? = null,
  fillHeight: Boolean = false,
  modifier: Modifier = Modifier,
  content: @Composable ColumnScope.() -> Unit,
) {
  val isDark = isSystemInDarkTheme()
  val shape = RoundedCornerShape(24.dp)

  val glassFill =
    if (isDark) Brush.linearGradient(listOf(Color(0xBD162032), Color(0x98101725)))
    else Brush.linearGradient(listOf(Color(0xEBFFFFFF), Color(0xC8EEF5FC)))

  val borderBrush =
    if (isDark) Brush.linearGradient(listOf(Color(0x55FFFFFF), Color(0x16FFFFFF)))
    else Brush.linearGradient(listOf(Color(0xFFFFFFFF), Color(0x5594A3B8)))

  val cardModifier =
    if (fillHeight) modifier.fillMaxWidth().fillMaxHeight() else modifier.fillMaxWidth()

  Surface(
    modifier = cardModifier,
    shape = shape,
    color = Color.Transparent,
    border = BorderStroke(1.dp, borderBrush),
  ) {
    Column(
      modifier =
        (if (fillHeight) Modifier.fillMaxHeight() else Modifier)
          .background(glassFill)
          .padding(16.dp),
      verticalArrangement = if (fillHeight) Arrangement.SpaceBetween else Arrangement.Top,
    ) {
      if (!title.isNullOrBlank() || !subtitle.isNullOrBlank()) {
        Column {
          if (!title.isNullOrBlank()) {
            Text(
              text = title,
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.onSurface,
            )
          }
          if (!subtitle.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(2.dp))
            Text(
              text = subtitle,
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Spacer(modifier = Modifier.height(12.dp))
        }
      }
      content()
    }
  }
}

/**
 * Mosaico Bento simétrico de altura uniforme.
 */
@Composable
fun BentoGlassTile(
  label: String,
  mainValue: String,
  humanNote: String,
  modifier: Modifier = Modifier,
) {
  GlassCard(fillHeight = true, modifier = modifier) {
    Column {
      Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Spacer(modifier = Modifier.height(6.dp))
      Text(
        text = mainValue,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
    Spacer(modifier = Modifier.height(6.dp))
    Text(
      text = humanNote,
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      minLines = 2,
      maxLines = 2,
      overflow = TextOverflow.Ellipsis,
    )
  }
}
