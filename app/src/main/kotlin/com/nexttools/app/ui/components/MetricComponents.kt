package com.nexttools.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nexttools.app.domain.insights.HealthMood
import java.util.Locale

/**
 * Fondo ambiental Liquid Glass (estilo HyperOS 4 / iOS moderno) con orbes de luz difuminada
 * que reaccionan sutilmente al estado de bienestar del teléfono.
 */
@Composable
fun LiquidGlassBackground(
  mood: HealthMood = HealthMood.OPTIMO,
  modifier: Modifier = Modifier,
  content: @Composable () -> Unit,
) {
  val isDark = isSystemInDarkTheme()
  val baseColor = if (isDark) Color(0xFF080D16) else Color(0xFFEEF4FA)

  val primaryOrb =
    when (mood) {
      HealthMood.OPTIMO -> if (isDark) Color(0x5500C6FF) else Color(0x4438BDF8)
      HealthMood.ATENCION -> if (isDark) Color(0x55F59E0B) else Color(0x44FBBF24)
      HealthMood.ALERTA -> if (isDark) Color(0x55EF4444) else Color(0x44F87171)
    }

  val secondaryOrb = if (isDark) Color(0x447C4DFF) else Color(0x33818CF8)
  val tertiaryOrb = if (isDark) Color(0x3314B8A6) else Color(0x332DD4BF)

  Box(modifier = modifier.fillMaxSize().background(baseColor)) {
    Canvas(modifier = Modifier.fillMaxSize()) {
      drawCircle(
        brush =
          Brush.radialGradient(
            colors = listOf(primaryOrb, Color.Transparent),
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
 * Tarjeta translúcida Liquid Glass con brillo especular diagonal y borde luminoso fino de 1dp.
 */
@Composable
fun GlassCard(
  title: String? = null,
  subtitle: String? = null,
  modifier: Modifier = Modifier,
  content: @Composable ColumnScope.() -> Unit,
) {
  val isDark = isSystemInDarkTheme()
  val shape = RoundedCornerShape(26.dp)

  val glassFill =
    if (isDark) {
      Brush.linearGradient(
        colors = listOf(Color(0xB8162032), Color(0x94101725)),
      )
    } else {
      Brush.linearGradient(
        colors = listOf(Color(0xE6FFFFFF), Color(0xBFEEF5FC)),
      )
    }

  val borderBrush =
    if (isDark) {
      Brush.linearGradient(
        colors = listOf(Color(0x52FFFFFF), Color(0x14FFFFFF)),
      )
    } else {
      Brush.linearGradient(
        colors = listOf(Color(0xFFFFFFFF), Color(0x5594A3B8)),
      )
    }

  Surface(
    modifier = modifier.fillMaxWidth(),
    shape = shape,
    color = Color.Transparent,
    border = BorderStroke(1.dp, borderBrush),
  ) {
    Column(
      modifier =
        Modifier
          .background(glassFill)
          .padding(18.dp)
    ) {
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
      if (!title.isNullOrBlank() || !subtitle.isNullOrBlank()) {
        Spacer(modifier = Modifier.height(14.dp))
      }
      content()
    }
  }
}

/**
 * Mosaico compacto tipo Bento Grid (estilo Centro de Control HyperOS / iOS) para métricas clave.
 */
@Composable
fun BentoGlassTile(
  label: String,
  mainValue: String,
  humanNote: String,
  modifier: Modifier = Modifier,
) {
  GlassCard(modifier = modifier) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelMedium,
      color = MaterialTheme.colorScheme.primary,
      fontWeight = FontWeight.SemiBold,
    )
    Spacer(modifier = Modifier.height(6.dp))
    Text(
      text = mainValue,
      style = MaterialTheme.typography.titleLarge,
      fontWeight = FontWeight.Bold,
      color = MaterialTheme.colorScheme.onSurface,
    )
    Spacer(modifier = Modifier.height(4.dp))
    Text(
      text = humanNote,
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}

/**
 * Anillo animado de Salud General (0-100) con arco luminoso degradado.
 */
@Composable
fun HealthScoreRing(
  score: Int,
  mood: HealthMood,
  modifier: Modifier = Modifier,
) {
  val animatedSweep by animateFloatAsState(
    targetValue = (score.coerceIn(0, 100) / 100f) * 360f,
    animationSpec = tween(durationMillis = 700),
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
        .size(96.dp)
        .semantics { contentDescription = "Puntaje de salud del equipo: $score de 100" },
    contentAlignment = Alignment.Center,
  ) {
    Canvas(modifier = Modifier.fillMaxSize()) {
      val stroke = 10.dp.toPx()
      val diameter = size.minDimension - stroke
      val topLeft = Offset(stroke / 2f, stroke / 2f)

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
      Text(
        text = "$score",
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.ExtraBold,
        color = MaterialTheme.colorScheme.onSurface,
      )
      Text(
        text = "Salud",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

/**
 * Acordeón de Revelación Progresiva: oculta los números técnicos para usuarios cotidianos
 * y los despliega con suavidad para usuarios avanzados con un solo toque.
 */
@Composable
fun ExpandableTechnicalSection(
  toggleTitle: String = "Ver detalles técnicos avanzados",
  modifier: Modifier = Modifier,
  content: @Composable ColumnScope.() -> Unit,
) {
  var expanded by rememberSaveable { mutableStateOf(false) }

  Column(modifier = modifier.fillMaxWidth()) {
    Box(
      modifier =
        Modifier
          .fillMaxWidth()
          .clip(RoundedCornerShape(14.dp))
          .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
          .clickable { expanded = !expanded }
          .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = if (expanded) "Ocultar detalles técnicos" else toggleTitle,
          style = MaterialTheme.typography.labelMedium,
          fontWeight = FontWeight.SemiBold,
          color = MaterialTheme.colorScheme.primary,
        )
        Text(
          text = if (expanded) "▲" else "▼",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.primary,
        )
      }
    }

    AnimatedVisibility(visible = expanded) {
      Column(modifier = Modifier.padding(top = 12.dp)) { content() }
    }
  }
}

/**
 * Fila clave-valor alineada para detalles técnicos o lecturas amigables.
 */
@Composable
fun MetricKeyValueRow(label: String, value: String, modifier: Modifier = Modifier) {
  Row(
    modifier = modifier.fillMaxWidth().padding(vertical = 4.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.weight(1f),
    )
    Text(
      text = value,
      style = MaterialTheme.typography.bodyMedium,
      fontWeight = FontWeight.SemiBold,
      color = MaterialTheme.colorScheme.onSurface,
    )
  }
}

/**
 * Barra de progreso estilizada con esquinas redondeadas suaves.
 */
@Composable
fun LabeledProgressMeter(
  label: String,
  detailText: String,
  percent: Float,
  modifier: Modifier = Modifier,
) {
  Column(modifier = modifier.fillMaxWidth().padding(vertical = 4.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text(text = label, style = MaterialTheme.typography.bodyMedium)
      Text(
        text = detailText,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
      )
    }
    Spacer(modifier = Modifier.height(6.dp))
    LinearProgressIndicator(
      progress = { (percent / 100f).coerceIn(0f, 1f) },
      modifier = Modifier.fillMaxWidth().height(8.dp),
      strokeCap = StrokeCap.Round,
    )
  }
}

/**
 * Brújula vectorial Liquid Glass renderizada en Canvas a 60/120 Hz.
 */
@Composable
fun CompassDialCanvas(
  azimuthDegrees: Float,
  modifier: Modifier = Modifier,
) {
  val ringColor = MaterialTheme.colorScheme.outlineVariant
  val northColor = Color(0xFFEF4444)
  val southColor = MaterialTheme.colorScheme.primary
  val centerColor = MaterialTheme.colorScheme.onSurface

  Canvas(
    modifier =
      modifier
        .size(144.dp)
        .semantics {
          contentDescription =
            String.format(
              Locale.getDefault(),
              "Brújula apuntando a %.0f grados",
              azimuthDegrees,
            )
        }
  ) {
    val radius = size.minDimension / 2f
    val center = Offset(size.width / 2f, size.height / 2f)

    drawCircle(
      color = ringColor.copy(alpha = 0.5f),
      radius = radius - 6f,
      center = center,
      style = Stroke(width = 5f),
    )

    rotate(degrees = -azimuthDegrees, pivot = center) {
      for (angle in 0 until 360 step 30) {
        rotate(degrees = angle.toFloat(), pivot = center) {
          val tickLength = if (angle % 90 == 0) 18f else 10f
          drawLine(
            color = if (angle == 0) northColor else ringColor,
            start = Offset(center.x, center.y - radius + 10f),
            end = Offset(center.x, center.y - radius + 10f + tickLength),
            strokeWidth = if (angle % 90 == 0) 5f else 2.5f,
            cap = StrokeCap.Round,
          )
        }
      }

      drawLine(
        color = northColor,
        start = center,
        end = Offset(center.x, center.y - radius * 0.68f),
        strokeWidth = 9f,
        cap = StrokeCap.Round,
      )

      drawLine(
        color = southColor,
        start = center,
        end = Offset(center.x, center.y + radius * 0.55f),
        strokeWidth = 7f,
        cap = StrokeCap.Round,
      )
    }

    drawCircle(color = centerColor, radius = 8f, center = center)
  }
}

/**
 * Nivel de burbuja 2D interactivo para nivelar muebles, cuadros o superficies.
 */
@Composable
fun BubbleLevelCanvas(
  pitchDegrees: Float,
  rollDegrees: Float,
  isLevel: Boolean,
  modifier: Modifier = Modifier,
) {
  val ringColor =
    if (isLevel) Color(0xFF10B981) else MaterialTheme.colorScheme.outlineVariant
  val bubbleColor =
    if (isLevel) Color(0xFF10B981) else MaterialTheme.colorScheme.primary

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

    drawCircle(
      color = ringColor,
      radius = radius - 4f,
      center = center,
      style = Stroke(width = 4f),
    )
    drawCircle(
      color = ringColor.copy(alpha = 0.4f),
      radius = radius * 0.35f,
      center = center,
      style = Stroke(width = 2.5f),
    )

    val maxOffset = radius * 0.6f
    val dx = (-rollDegrees / 45f).coerceIn(-1f, 1f) * maxOffset
    val dy = (pitchDegrees / 45f).coerceIn(-1f, 1f) * maxOffset

    drawCircle(
      color = bubbleColor,
      radius = 14f,
      center = Offset(center.x + dx, center.y + dy),
    )
  }
}

/**
 * Formatea bytes crudos en unidades amigables (MB o GB).
 */
fun formatBytesReadable(bytes: Long): String {
  val gb = bytes.toDouble() / (1024.0 * 1024.0 * 1024.0)
  return if (gb >= 1.0) {
    String.format(Locale.getDefault(), "%.1f GB", gb)
  } else {
    val mb = bytes.toDouble() / (1024.0 * 1024.0)
    String.format(Locale.getDefault(), "%.0f MB", mb)
  }
}
