package com.nexttools.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexttools.app.domain.insights.HealthMood

/**
 * Fondo ambiental Liquid Glass optimizado a 120 FPS con caché de brochas (drawWithCache)
 * y adaptación suave a los colores dinámicos Material 3 (Android 12+).
 */
@Composable
fun LiquidGlassBackground(
  mood: HealthMood = HealthMood.OPTIMO,
  modifier: Modifier = Modifier,
  content: @Composable () -> Unit,
) {
  val isDark = isSystemInDarkTheme()
  val scheme = MaterialTheme.colorScheme
  val baseColor = if (isDark) Color(0xFF080D16) else Color(0xFFEEF4FA)

  val targetPrimaryOrb =
    when (mood) {
      HealthMood.OPTIMO -> scheme.primary.copy(alpha = if (isDark) 0.30f else 0.24f)
      HealthMood.ATENCION -> if (isDark) Color(0x55F59E0B) else Color(0x44FBBF24)
      HealthMood.ALERTA -> if (isDark) Color(0x55EF4444) else Color(0x44F87171)
    }

  val animatedPrimaryOrb by animateColorAsState(
    targetValue = targetPrimaryOrb,
    animationSpec = tween(durationMillis = 900),
    label = "TransicionColorAmbiental",
  )

  val secondaryOrb = scheme.tertiary.copy(alpha = if (isDark) 0.24f else 0.18f)
  val tertiaryOrb = scheme.secondary.copy(alpha = if (isDark) 0.20f else 0.18f)

  Box(
    modifier =
      modifier
        .fillMaxSize()
        .background(baseColor)
        .drawWithCache {
          val c1 = Offset(size.width * 0.18f, size.height * 0.14f)
          val r1 = size.minDimension * 0.72f
          val b1 = Brush.radialGradient(listOf(animatedPrimaryOrb, Color.Transparent), center = c1, radius = r1)

          val c2 = Offset(size.width * 0.88f, size.height * 0.45f)
          val r2 = size.minDimension * 0.65f
          val b2 = Brush.radialGradient(listOf(secondaryOrb, Color.Transparent), center = c2, radius = r2)

          val c3 = Offset(size.width * 0.3f, size.height * 0.88f)
          val r3 = size.minDimension * 0.68f
          val b3 = Brush.radialGradient(listOf(tertiaryOrb, Color.Transparent), center = c3, radius = r3)

          onDrawBehind {
            drawCircle(brush = b1, radius = r1, center = c1)
            drawCircle(brush = b2, radius = r2, center = c2)
            drawCircle(brush = b3, radius = r3, center = c3)
          }
        },
  ) {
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
  val shape = remember { RoundedCornerShape(24.dp) }

  val glassFill =
    remember(isDark) {
      if (isDark) Brush.linearGradient(listOf(Color(0xBD162032), Color(0x98101725)))
      else Brush.linearGradient(listOf(Color(0xEBFFFFFF), Color(0xC8EEF5FC)))
    }

  val borderBrush =
    remember(isDark) {
      if (isDark) Brush.linearGradient(listOf(Color(0x55FFFFFF), Color(0x16FFFFFF)))
      else Brush.linearGradient(listOf(Color(0xFFFFFFFF), Color(0x5594A3B8)))
    }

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
