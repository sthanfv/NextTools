package com.nexttools.app.ui.components

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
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
import com.nexttools.app.ui.theme.LocalSystemAnimatorsEnabled
import com.nexttools.app.ui.theme.nextToolsSemanticColors
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

private data class CompassCardinalVector(val letter: String, val cos: Float, val sin: Float, val isNorth: Boolean)

private val CompassCardinalVectors =
  listOf(0f to "N", 90f to "E", 180f to "S", 270f to "O").map { (deg, letter) ->
    val rad = Math.toRadians((deg - 90f).toDouble())
    CompassCardinalVector(
      letter = letter,
      cos = cos(rad).toFloat(),
      sin = sin(rad).toFloat(),
      isNorth = letter == "N",
    )
  }

private val CompassRingStroke = Stroke(width = 4.5f)
private val LevelOuterStroke = Stroke(width = 4f)
private val LevelInnerStroke = Stroke(width = 2.5f)

/**
 * Brújula Liquid Glass con interpolación angular continua (sin salto 359°→0°),
 * `drawWithCache` con lectura diferida en fase Draw (0 recomposiciones y 0 GC por frame)
 * y micro-háptica en Norte.
 */
@Composable
fun CompassDialCanvas(
  azimuthDegrees: Float,
  modifier: Modifier = Modifier,
) {
  val animatorsOn = LocalSystemAnimatorsEnabled.current
  val northColor = nextToolsSemanticColors().danger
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

  val smoothRotationState =
    animateFloatAsState(
      targetValue = -unwrappedTarget,
      animationSpec = if (animatorsOn) spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow) else snap(),
      label = "RotacionBrujulaFluida",
    )

  val cardinalPaint =
    remember(textColor) {
      Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
      }
    }
  val northArgb = remember(northColor) { northColor.toArgb() }
  val textArgb = remember(textColor) { textColor.toArgb() }
  val outerRingColor = ringColor.copy(alpha = 0.55f)

  Box(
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
        .drawWithCache {
          val radius = size.minDimension / 2f
          val center = Offset(size.width / 2f, size.height / 2f)
          val textSizePx = 13.dp.toPx()
          cardinalPaint.textSize = textSizePx
          val labelRadius = radius - 38f
          val textBaselineOffset = textSizePx * 0.35f
          val northNeedleEnd = Offset(center.x, center.y - radius * 0.45f)
          val southNeedleEnd = Offset(center.x, center.y + radius * 0.38f)

          onDrawBehind {
            drawLine(
              color = northColor,
              start = Offset(center.x, 2f),
              end = Offset(center.x, 15f),
              strokeWidth = 6f,
              cap = StrokeCap.Round,
            )
            drawCircle(
              color = outerRingColor,
              radius = radius - 10f,
              center = center,
              style = CompassRingStroke,
            )

            rotate(degrees = smoothRotationState.value, pivot = center) {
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

              CompassCardinalVectors.forEach { vec ->
                val lx = center.x + labelRadius * vec.cos
                val ly = center.y + labelRadius * vec.sin + textBaselineOffset
                cardinalPaint.color = if (vec.isNorth) northArgb else textArgb
                drawContext.canvas.nativeCanvas.drawText(vec.letter, lx, ly, cardinalPaint)
              }

              drawLine(
                color = northColor,
                start = center,
                end = northNeedleEnd,
                strokeWidth = 8.5f,
                cap = StrokeCap.Round,
              )
              drawLine(
                color = southColor,
                start = center,
                end = southNeedleEnd,
                strokeWidth = 6.5f,
                cap = StrokeCap.Round,
              )
            }

            drawCircle(color = textColor, radius = 7.5f, center = center)
          }
        },
  )
}

/**
 * Nivel de burbuja 2D con física de resorte diferida a fase Draw (0 recomposiciones y 0 GC por frame)
 * y micro-vibración háptica al nivelarse.
 */
@Composable
fun BubbleLevelCanvas(
  pitchDegrees: Float,
  rollDegrees: Float,
  isLevel: Boolean,
  modifier: Modifier = Modifier,
) {
  val animatorsOn = LocalSystemAnimatorsEnabled.current
  val haptic = LocalHapticFeedback.current
  var wasLevel by remember { mutableStateOf(isLevel) }

  LaunchedEffect(isLevel) {
    if (isLevel && !wasLevel) {
      runCatching { haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
    }
    wasLevel = isLevel
  }

  val animSpec = if (animatorsOn) spring<Float>(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow) else snap()
  val smoothRollState =
    animateFloatAsState(
      targetValue = rollDegrees,
      animationSpec = animSpec,
      label = "BurbujaRoll",
    )
  val smoothPitchState =
    animateFloatAsState(
      targetValue = pitchDegrees,
      animationSpec = animSpec,
      label = "BurbujaPitch",
    )

  val matchedGreen = nextToolsSemanticColors().success
  val ringColor = if (isLevel) matchedGreen else MaterialTheme.colorScheme.outlineVariant
  val innerRingColor = ringColor.copy(alpha = 0.4f)
  val bubbleColor = if (isLevel) matchedGreen else MaterialTheme.colorScheme.primary

  Box(
    modifier =
      modifier
        .size(106.dp)
        .semantics {
          contentDescription =
            if (isLevel) "Superficie recta y nivelada" else "Nivel de burbuja activo"
        }
        .drawWithCache {
          val radius = size.minDimension / 2f
          val center = Offset(size.width / 2f, size.height / 2f)
          val maxOffset = radius * 0.6f

          onDrawBehind {
            drawCircle(color = ringColor, radius = radius - 4f, center = center, style = LevelOuterStroke)
            drawCircle(
              color = innerRingColor,
              radius = radius * 0.35f,
              center = center,
              style = LevelInnerStroke,
            )

            val dx = (-smoothRollState.value / 45f).coerceIn(-1f, 1f) * maxOffset
            val dy = (smoothPitchState.value / 45f).coerceIn(-1f, 1f) * maxOffset
            drawCircle(color = bubbleColor, radius = 14f, center = Offset(center.x + dx, center.y + dy))
          }
        },
  )
}
