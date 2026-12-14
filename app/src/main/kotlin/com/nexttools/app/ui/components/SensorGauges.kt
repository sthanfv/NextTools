package com.nexttools.app.ui.components

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

/**
 * Regla física real calibrada con los DPI físicos de la pantalla (cm o pulgadas), 100 % offline.
 */
@Composable
fun PhysicalRulerCanvas(
  useInches: Boolean,
  modifier: Modifier = Modifier,
) {
  val resources = LocalResources.current
  val xdpi = remember(resources) { resources.displayMetrics.xdpi.coerceAtLeast(120f) }
  val tickColor = MaterialTheme.colorScheme.onSurface
  val accentColor = MaterialTheme.colorScheme.primary

  val labelPaint =
    remember(tickColor) {
      Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
      }
    }

  Canvas(
    modifier =
      modifier
        .fillMaxWidth()
        .height(78.dp)
        .clip(RoundedCornerShape(14.dp))
        .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.45f))
        .semantics {
          contentDescription =
            if (useInches) "Regla física calibrada en pulgadas" else "Regla física calibrada en centímetros"
        }
  ) {
    labelPaint.textSize = 11.dp.toPx()
    labelPaint.color = tickColor.toArgb()

    val pxPerMajor = if (useInches) xdpi else (xdpi / 2.54f)
    val subdivisions = if (useInches) 8 else 10
    val pxPerMinor = pxPerMajor / subdivisions
    val maxSteps = (size.width / pxPerMinor).toInt()

    for (step in 0..maxSteps) {
      val x = step * pxPerMinor
      val isMajor = step % subdivisions == 0
      val isHalf = !isMajor && step % (subdivisions / 2) == 0
      val tickHeight =
        when {
          isMajor -> size.height * 0.56f
          isHalf -> size.height * 0.38f
          else -> size.height * 0.22f
        }
      drawLine(
        color = if (isMajor) accentColor else tickColor.copy(alpha = 0.65f),
        start = Offset(x, 0f),
        end = Offset(x, tickHeight),
        strokeWidth = if (isMajor) 2.5f else 1.3f,
      )
      if (isMajor) {
        val unitNumber = step / subdivisions
        val label = if (unitNumber == 0) (if (useInches) "0 in" else "0 cm") else "$unitNumber"
        val drawX = x.coerceIn(18f, size.width - 14f)
        drawContext.canvas.nativeCanvas.drawText(label, drawX, size.height - 10.dp.toPx(), labelPaint)
      }
    }
  }
}

/**
 * Brújula Liquid Glass con interpolación angular continua (sin salto 359°→0°) y micro-háptica en Norte.
 */
@Composable
fun CompassDialCanvas(
  azimuthDegrees: Float,
  modifier: Modifier = Modifier,
) {
  val ringColor = MaterialTheme.colorScheme.outlineVariant
  val northColor = Color(0xFFEF4444)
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
        }
  ) {
    val radius = size.minDimension / 2f
    val center = Offset(size.width / 2f, size.height / 2f)

    drawLine(
      color = northColor,
      start = Offset(center.x, 2f),
      end = Offset(center.x, 15f),
      strokeWidth = 6f,
      cap = StrokeCap.Round,
    )
    drawCircle(
      color = ringColor.copy(alpha = 0.55f),
      radius = radius - 10f,
      center = center,
      style = Stroke(width = 4.5f),
    )

    rotate(degrees = smoothRotation, pivot = center) {
      for (angle in 0 until 360 step 30) {
        rotate(degrees = angle.toFloat(), pivot = center) {
          val isCardinal = angle % 90 == 0
          val tickLength = if (isCardinal) 14f else 8f
          drawLine(
            color = if (angle == 0) northColor else ringColor,
            start = Offset(center.x, center.y - radius + 14f),
            end = Offset(center.x, center.y - radius + 14f + tickLength),
            strokeWidth = if (isCardinal) 5f else 2.2f,
            cap = StrokeCap.Round,
          )
        }
      }

      cardinalPaint.textSize = 13.dp.toPx()
      val labelRadius = radius - 38f
      listOf(0f to "N", 90f to "E", 180f to "S", 270f to "O").forEach { (deg, letter) ->
        val rad = Math.toRadians((deg - 90f).toDouble())
        val lx = center.x + (labelRadius * cos(rad)).toFloat()
        val ly = center.y + (labelRadius * sin(rad)).toFloat() + (cardinalPaint.textSize * 0.35f)
        cardinalPaint.color = if (letter == "N") northColor.toArgb() else textColor.toArgb()
        drawContext.canvas.nativeCanvas.drawText(letter, lx, ly, cardinalPaint)
      }

      drawLine(
        color = northColor,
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
 * Nivel de burbuja 2D con física de resorte y micro-vibración háptica al quedar 100 % plano.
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

  val ringColor by animateColorAsState(
    targetValue = if (isLevel) Color(0xFF10B981) else MaterialTheme.colorScheme.outlineVariant,
    animationSpec = tween(220),
    label = "ColorAnilloNivel",
  )
  val bubbleColor by animateColorAsState(
    targetValue = if (isLevel) Color(0xFF10B981) else MaterialTheme.colorScheme.primary,
    animationSpec = tween(220),
    label = "ColorBurbujaNivel",
  )

  Canvas(
    modifier =
      modifier
        .size(106.dp)
        .semantics {
          contentDescription =
            if (isLevel) "Superficie recta y nivelada" else "Nivel de burbuja activo"
        }
  ) {
    val radius = size.minDimension / 2f
    val center = Offset(size.width / 2f, size.height / 2f)

    drawCircle(color = ringColor, radius = radius - 4f, center = center, style = Stroke(width = 4f))
    drawCircle(
      color = ringColor.copy(alpha = 0.4f),
      radius = radius * 0.35f,
      center = center,
      style = Stroke(width = 2.5f),
    )

    val maxOffset = radius * 0.6f
    val dx = (-smoothRoll / 45f).coerceIn(-1f, 1f) * maxOffset
    val dy = (smoothPitch / 45f).coerceIn(-1f, 1f) * maxOffset
    drawCircle(color = bubbleColor, radius = 14f, center = Offset(center.x + dx, center.y + dy))
  }
}
