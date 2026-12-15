package com.nexttools.app.ui.components

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

private val CompassCardinalMarks = listOf(0f to "N", 90f to "E", 180f to "S", 270f to "O")
private val CompassRingStroke = Stroke(width = 4.5f)
private val LevelOuterStroke = Stroke(width = 4f)
private val LevelInnerStroke = Stroke(width = 2.5f)
private val LevelMatchedGreen = Color(0xFF10B981)
private val CompassNorthRed = Color(0xFFEF4444)

/**
 * Brújula Liquid Glass con interpolación angular continua (sin salto 359°→0°),
 * constantes de dibujo preasignadas (0 GC por frame) y micro-háptica en Norte.
 */
@Composable
fun CompassDialCanvas(
  azimuthDegrees: Float,
  modifier: Modifier = Modifier,
) {
  val ringColor = MaterialTheme.colorScheme.outlineVariant
  val southColor = MaterialTheme.colorScheme.primary
  val textColor = MaterialTheme.colorScheme.onSurface
  val haptic = LocalHapticFeedback.current

  var unwrappedTarget by remember { mutableFloatStateOf(azimuthDegrees) }
  var wasAlignedNorth by remember { mutableStateOf(false) }

  LaunchedEffect(azimuthDegrees) {
    var delta = (azimuthDegrees - (unwrappedTarget % 360f))
    if (delta > 180f) delta -= 360f
    if (delta < -180f) delta += 360f
    unwrappedTarget += delta

    val isAlignedNorth = azimuthDegrees <= 3f || azimuthDegrees >= 357f
    if (isAlignedNorth && !wasAlignedNorth) {
      runCatching { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
    }
    wasAlignedNorth = isAlignedNorth
  }

  val smoothRotation by animateFloatAsState(
    targetValue = -unwrappedTarget,
    animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow),
    label = "RotacionBrujulaFluida",
  )

  val cardinalPaint =
    remember(textColor) {
      Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
      }
    }
  val northArgb = remember { CompassNorthRed.toArgb() }
  val textArgb = remember(textColor) { textColor.toArgb() }

  Canvas(
    modifier =
      modifier
        .size(164.dp)
        .semantics {
          contentDescription =
            String.format(
              Locale.getDefault(),
              "Brújula apuntando a %.0f grados, aguja roja indica el Norte",
              azimuthDegrees,
            )
        },
  ) {
    val radius = size.minDimension / 2f
    val center = Offset(size.width / 2f, size.height / 2f)

    drawLine(
      color = CompassNorthRed,
      start = Offset(center.x, 2f),
      end = Offset(center.x, 15f),
      strokeWidth = 6f,
      cap = StrokeCap.Round,
    )
    drawCircle(
      color = ringColor.copy(alpha = 0.55f),
      radius = radius - 10f,
      center = center,
      style = CompassRingStroke,
    )

    rotate(degrees = smoothRotation, pivot = center) {
      for (angle in 0 until 360 step 30) {
        rotate(degrees = angle.toFloat(), pivot = center) {
          val isCardinal = angle % 90 == 0
          val tickLength = if (isCardinal) 14f else 8f
          drawLine(
            color = if (angle == 0) CompassNorthRed else ringColor,
            start = Offset(center.x, center.y - radius + 14f),
            end = Offset(center.x, center.y - radius + 14f + tickLength),
            strokeWidth = if (isCardinal) 5f else 2.2f,
            cap = StrokeCap.Round,
          )
        }
      }

      cardinalPaint.textSize = 13.dp.toPx()
      val labelRadius = radius - 38f
      CompassCardinalMarks.forEach { (deg, letter) ->
        val rad = Math.toRadians((deg - 90f).toDouble())
        val lx = center.x + (labelRadius * cos(rad)).toFloat()
        val ly = center.y + (labelRadius * sin(rad)).toFloat() + (cardinalPaint.textSize * 0.35f)
        cardinalPaint.color = if (letter == "N") northArgb else textArgb
        drawContext.canvas.nativeCanvas.drawText(letter, lx, ly, cardinalPaint)
      }

      drawLine(
        color = CompassNorthRed,
        start = center,
        end = Offset(center.x, center.y - radius * 0.45f),
        strokeWidth = 8.5f,
        cap = StrokeCap.Round,
      )
      drawLine(
        color = southColor,
        start = center,
        end = Offset(center.x, center.y + radius * 0.38f),
        strokeWidth = 6.5f,
        cap = StrokeCap.Round,
      )
    }

    drawCircle(color = textColor, radius = 7.5f, center = center)
  }
}

/**
 * Nivel de burbuja 2D con física de resorte, trazos estáticos (0 GC por frame) y micro-vibración háptica.
 */
@Composable
fun BubbleLevelCanvas(
  pitchDegrees: Float,
  rollDegrees: Float,
  isLevel: Boolean,
  modifier: Modifier = Modifier,
) {
  val haptic = LocalHapticFeedback.current
  var wasLevel by remember { mutableStateOf(isLevel) }

  LaunchedEffect(isLevel) {
    if (isLevel && !wasLevel) {
      runCatching { haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
    }
    wasLevel = isLevel
  }

  val smoothRoll by animateFloatAsState(
    targetValue = rollDegrees,
    animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow),
    label = "BurbujaRoll",
  )
  val smoothPitch by animateFloatAsState(
    targetValue = pitchDegrees,
    animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow),
    label = "BurbujaPitch",
  )

  val ringColor = if (isLevel) LevelMatchedGreen else MaterialTheme.colorScheme.outlineVariant
  val bubbleColor = if (isLevel) LevelMatchedGreen else MaterialTheme.colorScheme.primary

  Canvas(
    modifier =
      modifier
        .size(106.dp)
        .semantics {
          contentDescription =
            if (isLevel) "Superficie recta y nivelada" else "Nivel de burbuja activo"
        },
  ) {
    val radius = size.minDimension / 2f
    val center = Offset(size.width / 2f, size.height / 2f)

    drawCircle(color = ringColor, radius = radius - 4f, center = center, style = LevelOuterStroke)
    drawCircle(
      color = ringColor.copy(alpha = 0.4f),
      radius = radius * 0.35f,
      center = center,
      style = LevelInnerStroke,
    )

    val maxOffset = radius * 0.6f
    val dx = (-smoothRoll / 45f).coerceIn(-1f, 1f) * maxOffset
    val dy = (smoothPitch / 45f).coerceIn(-1f, 1f) * maxOffset
    drawCircle(color = bubbleColor, radius = 14f, center = Offset(center.x + dx, center.y + dy))
  }
}
