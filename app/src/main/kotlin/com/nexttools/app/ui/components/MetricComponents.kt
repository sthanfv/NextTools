package com.nexttools.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.util.Locale

/**
 * Tarjeta Material 3 reutilizable para agrupar métricas técnicas con jerarquía visual limpia.
 */
@Composable
fun SectionCard(
  title: String,
  subtitle: String? = null,
  modifier: Modifier = Modifier,
  content: @Composable ColumnScope.() -> Unit,
) {
  ElevatedCard(
    modifier = modifier.fillMaxWidth(),
    shape = RoundedCornerShape(20.dp),
    colors = CardDefaults.elevatedCardColors(
      containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ),
  ) {
    Column(modifier = Modifier.padding(16.dp)) {
      Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
      )
      if (!subtitle.isNullOrBlank()) {
        Text(
          text = subtitle,
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      Spacer(modifier = Modifier.height(12.dp))
      content()
    }
  }
}

/**
 * Fila clave-valor alineada para mostrar lecturas exactas de hardware, sensores y red.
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
 * Barra de progreso accesible con etiqueta superior y porcentaje numérico.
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
 * Brújula vectorial Material 3 renderizada en Canvas a 60/120 Hz con rotación suave.
 */
@Composable
fun CompassDialCanvas(
  azimuthDegrees: Float,
  modifier: Modifier = Modifier,
) {
  val ringColor = MaterialTheme.colorScheme.outlineVariant
  val northColor = MaterialTheme.colorScheme.error
  val southColor = MaterialTheme.colorScheme.primary
  val centerColor = MaterialTheme.colorScheme.onSurface

  Canvas(
    modifier =
      modifier
        .size(150.dp)
        .semantics {
          contentDescription =
            String.format(Locale.getDefault(), "Brújula magnética apuntando a %.0f grados", azimuthDegrees)
        }
  ) {
    val radius = size.minDimension / 2f
    val center = Offset(size.width / 2f, size.height / 2f)

    // Anillo exterior graduado
    drawCircle(
      color = ringColor,
      radius = radius - 6f,
      center = center,
      style = Stroke(width = 6f),
    )

    // Marcas cada 30 grados que giran en sentido inverso al acimut del teléfono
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

      // Aguja Norte (Rojo Material 3)
      drawLine(
        color = northColor,
        start = center,
        end = Offset(center.x, center.y - radius * 0.68f),
        strokeWidth = 9f,
        cap = StrokeCap.Round,
      )

      // Aguja Sur (Color Primario Material 3)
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
 * Nivel de burbuja 2D en Canvas que responde a Pitch y Roll reales del acelerómetro.
 */
@Composable
fun BubbleLevelCanvas(
  pitchDegrees: Float,
  rollDegrees: Float,
  isLevel: Boolean,
  modifier: Modifier = Modifier,
) {
  val ringColor =
    if (isLevel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
  val bubbleColor =
    if (isLevel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary

  Canvas(
    modifier =
      modifier
        .size(110.dp)
        .semantics {
          contentDescription =
            if (isLevel) "Superficie nivelada" else "Inclinómetro de burbuja activo"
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
 * Formatea bytes crudos en unidades legibles (MB o GB).
 */
fun formatBytesReadable(bytes: Long): String {
  val gb = bytes.toDouble() / (1024.0 * 1024.0 * 1024.0)
  return if (gb >= 1.0) {
    String.format(Locale.getDefault(), "%.2f GB", gb)
  } else {
    val mb = bytes.toDouble() / (1024.0 * 1024.0)
    String.format(Locale.getDefault(), "%.0f MB", mb)
  }
}
