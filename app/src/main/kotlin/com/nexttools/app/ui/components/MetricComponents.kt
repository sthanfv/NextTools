package com.nexttools.app.ui.components

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexttools.app.domain.insights.HealthMood
import java.util.Locale

/**
 * Fondo ambiental Liquid Glass con transición de color sedosa de 900 ms (evita cambios bruscos).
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
 * Contenedor adaptativo Celular / Tablet: centra el contenido hasta 920dp en pantallas grandes
 * e informa si el dispositivo tiene ancho de Tablet (>= 600dp) para organizar cuadrículas de 4 columnas.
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
    Box(modifier = Modifier.widthIn(max = 920.dp).fillMaxSize()) {
      content(isTablet)
    }
  }
}

/**
 * Fila Bento que fuerza exactamente la misma altura al milímetro en todas sus tarjetas hijas.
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
 * Tarjeta translúcida Liquid Glass con brillo especular diagonal y borde luminoso fino.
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
    if (isDark) {
      Brush.linearGradient(
        colors = listOf(Color(0xBD162032), Color(0x98101725)),
      )
    } else {
      Brush.linearGradient(
        colors = listOf(Color(0xEBFFFFFF), Color(0xC8EEF5FC)),
      )
    }

  val borderBrush =
    if (isDark) {
      Brush.linearGradient(
        colors = listOf(Color(0x55FFFFFF), Color(0x16FFFFFF)),
      )
    } else {
      Brush.linearGradient(
        colors = listOf(Color(0xFFFFFFFF), Color(0x5594A3B8)),
      )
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
 * Mosaico Bento simétrico de altura uniforme y textos auto-ajustados sin desbordes.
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

/**
 * Cápsula informativa breve ("¿Para qué sirve?") para explicar herramientas cotidianas.
 */
@Composable
fun ToolHintPill(text: String, modifier: Modifier = Modifier) {
  Box(
    modifier =
      modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(12.dp))
        .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f))
        .padding(horizontal = 12.dp, vertical = 8.dp)
  ) {
    Text(
      text = text,
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}

/**
 * Anillo animado de Salud General (0-100).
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
        .size(92.dp)
        .semantics { contentDescription = "Puntaje de salud del equipo: $score de 100" },
    contentAlignment = Alignment.Center,
  ) {
    Canvas(modifier = Modifier.fillMaxSize()) {
      val stroke = 9.5.dp.toPx()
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
 * Acordeón de Revelación Progresiva para detalles técnicos avanzados.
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
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f),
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
 * Fila clave-valor alineada con prevención de truncado desordenado.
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
      modifier = Modifier.weight(1f).padding(end = 8.dp),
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
 * Barra de progreso estilizada con esquinas suaves.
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
      Text(
        text = label,
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.weight(1f).padding(end = 8.dp),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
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
 * Brújula Liquid Glass con letras cardinales N, E, S, O dibujadas dentro del dial
 * y marca fija superior de referencia para orientación inequívoca.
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

    // Indicador fijo superior (hacia donde apunta la parte alta de tu teléfono)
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

    // Rosa de los vientos que gira con el campo magnético terrestre
    rotate(degrees = -azimuthDegrees, pivot = center) {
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

      // Letras cardinales N (Rojo), E, S, O dibujadas dentro del dial
      cardinalPaint.textSize = 13.dp.toPx()
      val labelRadius = radius - 38f
      val labels = listOf(0f to "N", 90f to "E", 180f to "S", 270f to "O")
      labels.forEach { (deg, letter) ->
        val rad = Math.toRadians((deg - 90f).toDouble())
        val lx = center.x + (labelRadius * kotlin.math.cos(rad)).toFloat()
        val ly = center.y + (labelRadius * kotlin.math.sin(rad)).toFloat() + (cardinalPaint.textSize * 0.35f)
        cardinalPaint.color = if (letter == "N") northColor.toArgb() else textColor.toArgb()
        drawContext.canvas.nativeCanvas.drawText(letter, lx, ly, cardinalPaint)
      }

      // Aguja Norte (Roja)
      drawLine(
        color = northColor,
        start = center,
        end = Offset(center.x, center.y - radius * 0.45f),
        strokeWidth = 8.5f,
        cap = StrokeCap.Round,
      )

      // Aguja Sur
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
 * Nivel de burbuja 2D interactivo para nivelar muebles, cuadros o superficies.
 */
@Composable
fun BubbleLevelCanvas(
  pitchDegrees: Float,
  rollDegrees: Float,
  isLevel: Boolean,
  modifier: Modifier = Modifier,
) {
  val ringColor = if (isLevel) Color(0xFF10B981) else MaterialTheme.colorScheme.outlineVariant
  val bubbleColor = if (isLevel) Color(0xFF10B981) else MaterialTheme.colorScheme.primary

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
