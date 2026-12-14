package com.nexttools.app.ui.components

import android.animation.ValueAnimator
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.unit.dp
import com.nexttools.app.domain.insights.HealthMood
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/**
 * Anillo animado de Salud General (0-100) con física de resorte (spring) y halo atmosférico.
 */
@Composable
fun HealthScoreRing(
  score: Int,
  mood: HealthMood,
  modifier: Modifier = Modifier,
) {
  val animatedSweep by animateFloatAsState(
    targetValue = (score.coerceIn(0, 100) / 100f) * 360f,
    animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessLow),
    label = "AnimacionPuntajeSalud",
  )

  val arcColors =
    when (mood) {
      HealthMood.OPTIMO -> listOf(Color(0xFF00D2FF), Color(0xFF34D399))
      HealthMood.ATENCION -> listOf(Color(0xFFFBBF24), Color(0xFFF97316))
      HealthMood.ALERTA -> listOf(Color(0xFFF87171), Color(0xFFEF4444))
    }

  val trackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)

  Box(
    modifier =
      modifier
        .size(92.dp)
        .semantics { contentDescription = "Puntaje de salud del equipo: $score de 100" },
    contentAlignment = Alignment.Center,
  ) {
    Canvas(modifier = Modifier.fillMaxSize()) {
      val stroke = 9.5.dp.toPx()
      val diameter = size.minDimension - stroke
      val topLeft = Offset(stroke / 2f, stroke / 2f)

      drawCircle(
        brush = Brush.radialGradient(listOf(arcColors.first().copy(alpha = 0.18f), Color.Transparent)),
        radius = size.minDimension * 0.56f,
        center = Offset(size.width / 2f, size.height / 2f),
      )
      drawArc(
        color = trackColor,
        startAngle = -90f,
        sweepAngle = 360f,
        useCenter = false,
        topLeft = topLeft,
        size = Size(diameter, diameter),
        style = Stroke(width = stroke, cap = StrokeCap.Round),
      )
      drawArc(
        brush = Brush.sweepGradient(arcColors),
        startAngle = -90f,
        sweepAngle = animatedSweep,
        useCenter = false,
        topLeft = topLeft,
        size = Size(diameter, diameter),
        style = Stroke(width = stroke, cap = StrokeCap.Round),
      )
    }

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
 * Espectro acústico nativo en Canvas (18 barras fluidas) para el sonómetro ambiental en vivo.
 */
@Composable
fun AudioSpectrumCanvas(
  currentDb: Float,
  isRunning: Boolean,
  modifier: Modifier = Modifier,
) {
  val norm = ((currentDb - 25f) / 75f).coerceIn(0.05f, 1f)
  val animatedLevel by animateFloatAsState(
    targetValue = if (isRunning) norm else 0.06f,
    animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMediumLow),
    label = "NivelEspectroAudio",
  )
  val primary = MaterialTheme.colorScheme.primary
  val accent = Color(0xFFA78BFA)
  val warn = Color(0xFFEF4444)

  Canvas(
    modifier =
      modifier
        .fillMaxWidth()
        .height(54.dp)
        .clip(RoundedCornerShape(14.dp))
        .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.35f))
        .semantics { contentDescription = "Espectro sonoro en tiempo real" }
  ) {
    val bars = 18
    val gap = 4.dp.toPx()
    val totalGap = gap * (bars + 1)
    val barWidth = ((size.width - totalGap) / bars).coerceAtLeast(3f)
    val maxBarH = size.height * 0.82f

    for (i in 0 until bars) {
      val centerWeight = 1f - (abs(i - (bars - 1) / 2f) / (bars / 2f)) * 0.45f
      val harmonic = 0.72f + 0.28f * sin((i * 0.85 + animatedLevel * 9.0)).toFloat()
      val h = (maxBarH * animatedLevel * centerWeight * harmonic).coerceIn(5.dp.toPx(), maxBarH)
      val x = gap + i * (barWidth + gap)
      val topY = (size.height - h) / 2f
      val barColor =
        when {
          animatedLevel > 0.78f -> warn
          i % 2 == 0 -> accent
          else -> primary
        }
      drawRoundRect(
        color = barColor.copy(alpha = if (isRunning) 0.9f else 0.35f),
        topLeft = Offset(x, topY),
        size = Size(barWidth, h),
        cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
      )
    }
  }
}

/**
 * Visualizador animado de onda de 165 Hz montado exclusivamente mientras el altavoz está limpiando.
 */
@Composable
fun AcousticWaveCanvas(modifier: Modifier = Modifier) {
  val animatorsOn = remember { runCatching { ValueAnimator.areAnimatorsEnabled() }.getOrDefault(true) }
  val phase =
    if (animatorsOn) {
      val transition = rememberInfiniteTransition(label = "OndaAltavoz165Hz")
      transition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(850, easing = LinearEasing), RepeatMode.Restart),
        label = "FaseOnda165Hz",
      ).value
    } else {
      0f
    }

  val waveColor = Color(0xFF00D2FF)
  Canvas(
    modifier =
      modifier
        .fillMaxWidth()
        .height(48.dp)
        .clip(RoundedCornerShape(14.dp))
        .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.35f))
        .semantics { contentDescription = "Onda acústica activa de 165 Hz" }
  ) {
    val midY = size.height / 2f
    val amp = size.height * 0.34f
    val path = Path()
    val steps = 48
    for (i in 0..steps) {
      val x = (i.toFloat() / steps) * size.width
      val t = (i.toFloat() / steps) * 4f * PI.toFloat() + phase
      val envelope = sin((i.toFloat() / steps) * PI).toFloat()
      val y = midY + sin(t) * amp * envelope
      if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    drawPath(
      path = path,
      color = waveColor,
      style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
    )
  }
}

/**
 * Gráfica sparkline en vivo ligera para Temperatura, Potencia (W), Sonido (dB) y Señal Wi-Fi (dBm).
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
      )
      Text(
        text =
          if (latest != null) String.format(Locale.getDefault(), "%.1f %s", latest, unit)
          else "Esperando lecturas...",
        style = MaterialTheme.typography.labelMedium,
        color = lineColor,
        fontWeight = FontWeight.Bold,
      )
    }
    Spacer(modifier = Modifier.height(6.dp))
    Canvas(
      modifier =
        Modifier
          .fillMaxWidth()
          .height(68.dp)
          .clip(RoundedCornerShape(14.dp))
          .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.35f))
          .semantics { contentDescription = "Gráfica en vivo de $label" }
    ) {
      drawLine(gridColor, Offset(0f, size.height * 0.25f), Offset(size.width, size.height * 0.25f), 1f)
      drawLine(gridColor, Offset(0f, size.height * 0.75f), Offset(size.width, size.height * 0.75f), 1f)
      if (samples.size < 2) return@Canvas

      val minVal = minBound ?: (samples.minOrNull() ?: 0f)
      val maxVal = maxBound ?: (samples.maxOrNull() ?: 1f)
      val span = (maxVal - minVal).coerceAtLeast(1f)
      val padY = 8.dp.toPx()
      val usableH = (size.height - padY * 2f).coerceAtLeast(1f)
      val stepX = size.width / (samples.size - 1).coerceAtLeast(1)

      val strokePath = Path()
      val fillPath = Path()

      samples.forEachIndexed { idx, value ->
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

      drawPath(
        path = fillPath,
        brush = Brush.verticalGradient(listOf(lineColor.copy(alpha = 0.35f), Color.Transparent)),
      )
      drawPath(
        path = strokePath,
        color = lineColor,
        style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
      )

      val lastNorm = (((samples.last()) - minVal) / span).coerceIn(0f, 1f)
      val lastY = size.height - padY - (lastNorm * usableH)
      drawCircle(color = lineColor, radius = 4.5.dp.toPx(), center = Offset(size.width - 2f, lastY))
    }
  }
}
