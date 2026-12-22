package com.nexttools.app.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalLocale
import com.nexttools.app.domain.insights.HealthMood
import com.nexttools.app.ui.theme.LocalSystemAnimatorsEnabled
import com.nexttools.app.ui.theme.nextToolsSemanticColors
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

private val StaticZeroFloatState = object : State<Float> { override val value: Float = 0f }

/**
 * Anillo animado de Salud General (0-100) con física `spring` y trazos cacheados en `drawWithCache`:
 * lee el ángulo estrictamente dentro de `onDrawBehind` para lograr cero recomposiciones y cero GC por frame.
 */
@Composable
fun HealthScoreRing(
  score: Int,
  mood: HealthMood,
  modifier: Modifier = Modifier,
) {
  val animatorsOn = LocalSystemAnimatorsEnabled.current
  val animatedSweepState =
    animateFloatAsState(
      targetValue = (score.coerceIn(0, 100) / 100f) * 360f,
      animationSpec = if (animatorsOn) spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessLow) else snap(),
      label = "AnimacionPuntajeSalud",
    )

  val semantic = nextToolsSemanticColors()
  val arcColors =
    when (mood) {
      HealthMood.OPTIMO -> semantic.healthOptimalGradient
      HealthMood.ATENCION -> semantic.healthAttentionGradient
      HealthMood.ALERTA -> semantic.healthAlertGradient
    }

  val trackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)

  Box(
    modifier =
      modifier
        .size(92.dp)
        .semantics { contentDescription = "Puntaje de salud del equipo: $score de 100" },
    contentAlignment = Alignment.Center,
  ) {
    Box(
      modifier =
        Modifier
          .fillMaxSize()
          .drawWithCache {
            val strokePx = 9.5.dp.toPx()
            val strokeStyle = Stroke(width = strokePx, cap = StrokeCap.Round)
            val diameter = size.minDimension - strokePx
            val topLeft = Offset(strokePx / 2f, strokePx / 2f)
            val arcSize = Size(diameter, diameter)
            val center = Offset(size.width / 2f, size.height / 2f)
            val haloBrush =
              Brush.radialGradient(
                colors = listOf(arcColors.first().copy(alpha = 0.18f), Color.Transparent),
                center = center,
                radius = size.minDimension * 0.56f,
              )
            val sweepBrush = Brush.sweepGradient(arcColors, center = center)

            onDrawBehind {
              drawCircle(brush = haloBrush, radius = size.minDimension * 0.56f, center = center)
              drawArc(
                color = trackColor,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = strokeStyle,
              )
              drawArc(
                brush = sweepBrush,
                startAngle = -90f,
                sweepAngle = animatedSweepState.value,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = strokeStyle,
              )
            }
          },
    )

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
      AnimatedMetricText(text = "$score", color = MaterialTheme.colorScheme.onSurface)
      Text(
        text = "Salud",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

/**
 * Espectro acústico nativo Zero-GC (18 barras fluidas) para el sonómetro ambiental en vivo.
 * Difiere la lectura del nivel animado estrictamente a `onDrawBehind` evitando recomposiciones por frame.
 */
@Composable
fun AudioSpectrumCanvas(
  currentDb: Float,
  isRunning: Boolean,
  modifier: Modifier = Modifier,
) {
  val animatorsOn = LocalSystemAnimatorsEnabled.current
  val norm = ((currentDb - 25f) / 75f).coerceIn(0.05f, 1f)
  val animatedLevelState =
    animateFloatAsState(
      targetValue = if (isRunning) norm else 0.06f,
      animationSpec = if (animatorsOn) spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMediumLow) else snap(),
      label = "NivelEspectroAudio",
    )
  val semantic = nextToolsSemanticColors()
  val primary = MaterialTheme.colorScheme.primary
  val accent = semantic.accentViolet
  val warn = semantic.danger
  val barAlpha = if (isRunning) 0.9f else 0.35f

  Box(
    modifier =
      modifier
        .fillMaxWidth()
        .height(54.dp)
        .clip(MaterialTheme.shapes.small)
        .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.35f))
        .semantics { contentDescription = "Espectro sonoro en tiempo real" }
        .drawWithCache {
          val bars = 18
          val gap = 4.dp.toPx()
          val totalGap = gap * (bars + 1)
          val barWidth = ((size.width - totalGap) / bars).coerceAtLeast(3f)
          val maxBarH = size.height * 0.82f
          val minBarH = 5.dp.toPx()
          val radius = CornerRadius(barWidth / 2f, barWidth / 2f)
          val primaryBar = primary.copy(alpha = barAlpha)
          val accentBar = accent.copy(alpha = barAlpha)
          val warnBar = warn.copy(alpha = barAlpha)

          onDrawBehind {
            val level = animatedLevelState.value
            for (i in 0 until bars) {
              val centerWeight = 1f - (abs(i - (bars - 1) / 2f) / (bars / 2f)) * 0.45f
              val harmonic = 0.72f + 0.28f * sin((i * 0.85 + level * 9.0)).toFloat()
              val h = (maxBarH * level * centerWeight * harmonic).coerceIn(minBarH, maxBarH)
              val x = gap + i * (barWidth + gap)
              val topY = (size.height - h) / 2f
              val barColor =
                when {
                  level > 0.78f -> warnBar
                  i % 2 == 0 -> accentBar
                  else -> primaryBar
                }
              drawRoundRect(
                color = barColor,
                topLeft = Offset(x, topY),
                size = Size(barWidth, h),
                cornerRadius = radius,
              )
            }
          }
        },
  )
}

/**
 * Visualizador animado de onda de 165 Hz reutilizando `Path` y `Stroke` con lectura diferida de fase
 * en `onDrawBehind` (cero recomposiciones infinitas y cero GC por frame).
 */
@Composable
fun AcousticWaveCanvas(modifier: Modifier = Modifier) {
  val animatorsOn = LocalSystemAnimatorsEnabled.current
  val wavePath = remember { Path() }
  val phaseState: State<Float> =
    if (animatorsOn) {
      val transition = rememberInfiniteTransition(label = "OndaAltavoz165Hz")
      transition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(850, easing = LinearEasing), RepeatMode.Restart),
        label = "FaseOnda165Hz",
      )
    } else {
      StaticZeroFloatState
    }

  val waveColor = nextToolsSemanticColors().accentCyan
  Box(
    modifier =
      modifier
        .fillMaxWidth()
        .height(48.dp)
        .clip(MaterialTheme.shapes.small)
        .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.35f))
        .semantics { contentDescription = "Onda acústica activa de 165 Hz" }
        .drawWithCache {
          val waveStroke = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
          val steps = 48
          onDrawBehind {
            val phase = phaseState.value
            val midY = size.height / 2f
            val amp = size.height * 0.34f
            wavePath.reset()
            for (i in 0..steps) {
              val x = (i.toFloat() / steps) * size.width
              val t = (i.toFloat() / steps) * 4f * PI.toFloat() + phase
              val envelope = sin((i.toFloat() / steps) * PI).toFloat()
              val y = midY + sin(t) * amp * envelope
              if (i == 0) wavePath.moveTo(x, y) else wavePath.lineTo(x, y)
            }
            drawPath(path = wavePath, color = waveColor, style = waveStroke)
          }
        },
  )
}

/**
 * Gráfica sparkline en vivo optimizada con `Path` reutilizables y gradientes cacheados en `drawWithCache`.
 */
@Composable
fun LiveSparklineCanvas(
  label: String,
  samples: List<Float>,
  unit: String,
  lineColor: Color,
  minBound: Float? = null,
  maxBound: Float? = null,
  modifier: Modifier = Modifier,
) {
  val latest = samples.lastOrNull()
  val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)
  val strokePath = remember { Path() }
  val fillPath = remember { Path() }
  val latestSamplesState = rememberUpdatedState(samples)

  Column(modifier = modifier.fillMaxWidth()) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f).padding(end = 8.dp),
      )
      val locale = LocalLocale.current.platformLocale
      Text(
        text =
          if (latest != null) String.format(locale, "%.1f %s", latest, unit)
          else "Esperando lecturas...",
        style = MaterialTheme.typography.labelMedium,
        color = lineColor,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        softWrap = false,
      )
    }
    Spacer(modifier = Modifier.height(6.dp))
    Box(
      modifier =
        Modifier
          .fillMaxWidth()
          .height(68.dp)
          .clip(MaterialTheme.shapes.small)
          .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.35f))
          .semantics { contentDescription = "Gráfica en vivo de $label" }
          .drawWithCache {
            val fillBrush = Brush.verticalGradient(listOf(lineColor.copy(alpha = 0.35f), Color.Transparent))
            val lineStroke = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            val padY = 8.dp.toPx()
            val dotRadius = 4.5.dp.toPx()

            onDrawBehind {
              val currentSamples = latestSamplesState.value
              drawLine(gridColor, Offset(0f, size.height * 0.25f), Offset(size.width, size.height * 0.25f), 1f)
              drawLine(gridColor, Offset(0f, size.height * 0.75f), Offset(size.width, size.height * 0.75f), 1f)
              if (currentSamples.size < 2) return@onDrawBehind

              val minVal = minBound ?: (currentSamples.minOrNull() ?: 0f)
              val maxVal = maxBound ?: (currentSamples.maxOrNull() ?: 1f)
              val span = (maxVal - minVal).coerceAtLeast(1f)
              val usableH = (size.height - padY * 2f).coerceAtLeast(1f)
              val stepX = size.width / (currentSamples.size - 1).coerceAtLeast(1)

              strokePath.reset()
              fillPath.reset()

              currentSamples.forEachIndexed { idx, value ->
                val x = idx * stepX
                val normalized = ((value - minVal) / span).coerceIn(0f, 1f)
                val y = size.height - padY - (normalized * usableH)
                if (idx == 0) {
                  strokePath.moveTo(x, y)
                  fillPath.moveTo(x, size.height)
                  fillPath.lineTo(x, y)
                } else {
                  strokePath.lineTo(x, y)
                  fillPath.lineTo(x, y)
                }
              }
              fillPath.lineTo(size.width, size.height)
              fillPath.close()

              drawPath(path = fillPath, brush = fillBrush)
              drawPath(path = strokePath, color = lineColor, style = lineStroke)

              val lastNorm = (((currentSamples.last()) - minVal) / span).coerceIn(0f, 1f)
              val lastY = size.height - padY - (lastNorm * usableH)
              drawCircle(color = lineColor, radius = dotRadius, center = Offset(size.width - 2f, lastY))
            }
          },
    )
  }
}
