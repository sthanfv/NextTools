package com.nexttools.app.ui.components

import android.view.KeyEvent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nexttools.app.domain.model.HardwareCheckState
import com.nexttools.app.domain.model.HardwareChecklistReport
import com.nexttools.app.domain.model.SoundMeterSnapshot
import java.util.Locale

/**
 * Modal interactivo de Chequeo Técnico Completo (7 pruebas físicas para compra/venta o servicio técnico):
 * Píxeles muertos, Multitáctil, Vibración, Estéreo L/R, Micrófono, Proximidad y Botones de Volumen.
 */
@Composable
fun HardwareCheckDialog(
  isStereoTesting: Boolean,
  proximityCm: Float? = null,
  soundMeter: SoundMeterSnapshot = SoundMeterSnapshot(),
  checklist: HardwareChecklistReport = HardwareChecklistReport(),
  onRunStereoTest: () -> Unit,
  onTestVibration: () -> Unit,
  onToggleMicrophoneTest: () -> Unit = {},
  onUpdateCheckItem: (String, HardwareCheckState) -> Unit = { _, _ -> },
  onSaveChecklist: () -> Unit = {},
  onDismiss: () -> Unit,
) {
  var activeMode by rememberSaveable { mutableIntStateOf(0) }
  var pixelColorIndex by rememberSaveable { mutableIntStateOf(0) }
  var activeTouches by remember { mutableStateOf<Map<Long, Offset>>(emptyMap()) }
  var maxSimultaneousTouches by rememberSaveable { mutableIntStateOf(0) }
  var volumeUpDetected by rememberSaveable { mutableStateOf(false) }
  var volumeDownDetected by rememberSaveable { mutableStateOf(false) }
  var proximityTriggered by rememberSaveable { mutableStateOf(false) }

  if (proximityCm != null && proximityCm < 2.5f) proximityTriggered = true

  val pixelColors =
    listOf(
      "Rojo (busca puntos oscuros)" to Color(0xFFFF0000),
      "Verde (busca puntos atascados)" to Color(0xFF00FF00),
      "Azul (busca subpíxeles muertos)" to Color(0xFF0000FF),
      "Blanco puro (uniformidad)" to Color(0xFFFFFFFF),
      "Negro puro (fugas de luz)" to Color(0xFF000000),
    )

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    when (activeMode) {
      1 -> {
        val (desc, bg) = pixelColors[pixelColorIndex % pixelColors.size]
        val textCol = if (bg == Color.White || bg == Color(0xFF00FF00)) Color.Black else Color.White
        Box(
          modifier =
            Modifier
              .fillMaxSize()
              .background(bg)
              .clickable {
                if (pixelColorIndex + 1 < pixelColors.size) pixelColorIndex += 1
                else {
                  pixelColorIndex = 0
                  activeMode = 0
                }
              },
          contentAlignment = Alignment.BottomCenter,
        ) {
          Text(
            text = "$desc • Toca para cambiar (${pixelColorIndex + 1}/${pixelColors.size})",
            color = textCol,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(bottom = 42.dp),
          )
        }
      }

      2 -> {
        Box(
          modifier =
            Modifier
              .fillMaxSize()
              .background(Color(0xFF0B1220))
              .pointerInput(Unit) {
                awaitPointerEventScope {
                  while (true) {
                    val event = awaitPointerEvent()
                    val pressed =
                      event.changes.filter { it.pressed }.associate { it.id.value to it.position }
                    activeTouches = pressed
                    if (pressed.size > maxSimultaneousTouches) maxSimultaneousTouches = pressed.size
                  }
                }
              }
        ) {
          Canvas(modifier = Modifier.fillMaxSize()) {
            val colors =
              listOf(Color(0xFF00E5FF), Color(0xFF34D399), Color(0xFFFBBF24), Color(0xFFF472B6), Color(0xFFA78BFA))
            activeTouches.values.forEachIndexed { idx, pos ->
              val c = colors[idx % colors.size]
              drawCircle(color = c.copy(alpha = 0.28f), radius = 48.dp.toPx(), center = pos)
              drawCircle(color = c, radius = 20.dp.toPx(), center = pos)
              drawLine(c.copy(alpha = 0.5f), Offset(0f, pos.y), Offset(size.width, pos.y), 2f)
              drawLine(c.copy(alpha = 0.5f), Offset(pos.x, 0f), Offset(pos.x, size.height), 2f)
            }
          }
          Column(
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 42.dp, start = 16.dp, end = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
          ) {
            Text("Prueba Multitáctil", style = MaterialTheme.typography.titleLarge, color = Color.White, fontWeight = FontWeight.Bold)
            Text(
              "Dedos activos: ${activeTouches.size} • Máximo detectado: $maxSimultaneousTouches",
              style = MaterialTheme.typography.bodyMedium,
              color = Color(0xFF94A3B8),
            )
          }
          Button(
            onClick = { activeMode = 0 },
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 36.dp),
          ) {
            Text("Volver al menú de pruebas")
          }
        }
      }

      3 -> {
        val focusRequester = remember { FocusRequester() }
        LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }
        Box(
          modifier =
            Modifier
              .fillMaxSize()
              .background(Color(0xCC080D16))
              .padding(20.dp)
              .focusRequester(focusRequester)
              .focusable()
              .onPreviewKeyEvent { keyEvent ->
                when (keyEvent.nativeKeyEvent.keyCode) {
                  KeyEvent.KEYCODE_VOLUME_UP -> {
                    volumeUpDetected = true
                    true
                  }
                  KeyEvent.KEYCODE_VOLUME_DOWN -> {
                    volumeDownDetected = true
                    true
                  }
                  else -> false
                }
              },
          contentAlignment = Alignment.Center,
        ) {
          GlassCard(
            title = "Proximidad, Micrófono y Botones",
            subtitle = "Acerca tu mano arriba, presiona Volumen +/- o prueba el micrófono",
            modifier = Modifier.widthIn(max = 520.dp),
          ) {
            MetricKeyValueRow(
              "Sensor de Proximidad",
              when {
                proximityCm == null -> "No disponible"
                proximityCm < 2.5f -> "¡Cubierto! (${String.format(Locale.getDefault(), "%.1f cm", proximityCm)})"
                else -> "Libre (${String.format(Locale.getDefault(), "%.1f cm", proximityCm)})"
              },
            )
            MetricKeyValueRow("Activación Proximidad", if (proximityTriggered) "Verificada ✓" else "Acerca la mano")
            MetricKeyValueRow("Botón Volumen +", if (volumeUpDetected) "Detectado ✓" else "Presiona Vol +")
            MetricKeyValueRow("Botón Volumen -", if (volumeDownDetected) "Detectado ✓" else "Presiona Vol -")
            Spacer(modifier = Modifier.height(8.dp))
            MetricKeyValueRow(
              "Nivel Micrófono",
              if (soundMeter.isRunning) {
                String.format(Locale.getDefault(), "%.0f dB (Pico %.0f dB)", soundMeter.currentDb, soundMeter.peakDb)
              } else "En pausa",
            )
            if (soundMeter.isRunning) {
              LinearProgressIndicator(
                progress = { ((soundMeter.currentDb - 25f) / 85f).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(8.dp),
                strokeCap = StrokeCap.Round,
              )
            }
            Spacer(modifier = Modifier.height(10.dp))
            FilledTonalButton(onClick = onToggleMicrophoneTest, modifier = Modifier.fillMaxWidth()) {
              Text(if (soundMeter.isRunning) "Detener Micrófono" else "Probar Micrófono en Vivo")
            }
            Spacer(modifier = Modifier.height(8.dp))
            Button(onClick = { activeMode = 0 }, modifier = Modifier.fillMaxWidth()) {
              Text("Volver al Chequeo Técnico")
            }
          }
        }
      }

      else -> {
        val scrollState = rememberScrollState()
        Box(
          modifier = Modifier.fillMaxSize().background(Color(0xB3000000)).padding(16.dp),
          contentAlignment = Alignment.Center,
        ) {
          GlassCard(
            title = "Chequeo Técnico de Hardware",
            subtitle = "Revisa tu equipo o verifica un teléfono antes de comprar/vender",
            modifier = Modifier.widthIn(max = 540.dp),
          ) {
            Column(
              modifier = Modifier.verticalScroll(scrollState),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                  onClick = {
                    pixelColorIndex = 0
                    activeMode = 1
                  },
                  modifier = Modifier.weight(1f),
                ) {
                  Text("Píxeles", maxLines = 1)
                }
                FilledTonalButton(
                  onClick = {
                    maxSimultaneousTouches = 0
                    activeMode = 2
                  },
                  modifier = Modifier.weight(1f),
                ) {
                  Text("Multitáctil", maxLines = 1)
                }
              }
              Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = onTestVibration, modifier = Modifier.weight(1f)) {
                  Text("Vibración", maxLines = 1)
                }
                FilledTonalButton(onClick = onRunStereoTest, modifier = Modifier.weight(1f)) {
                  Text(if (isStereoTesting) "Detener" else "Estéreo L/R", maxLines = 1)
                }
              }
              FilledTonalButton(onClick = { activeMode = 3 }, modifier = Modifier.fillMaxWidth()) {
                Text("Probar Micrófono, Proximidad y Botones Vol +/-")
              }

              Spacer(modifier = Modifier.height(4.dp))
              Text(
                text = "Lista de verificación (toca para cambiar estado):",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold,
              )

              checklist.items.forEach { (itemName, state) ->
                val nextState =
                  when (state) {
                    HardwareCheckState.PENDIENTE -> HardwareCheckState.APROBADO
                    HardwareCheckState.APROBADO -> HardwareCheckState.REVISAR
                    HardwareCheckState.REVISAR -> HardwareCheckState.PENDIENTE
                  }
                val badgeColor =
                  when (state) {
                    HardwareCheckState.APROBADO -> Color(0xFF10B981)
                    HardwareCheckState.REVISAR -> Color(0xFFEF4444)
                    HardwareCheckState.PENDIENTE -> MaterialTheme.colorScheme.onSurfaceVariant
                  }
                Row(
                  modifier =
                    Modifier
                      .fillMaxWidth()
                      .clip(RoundedCornerShape(10.dp))
                      .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.4f))
                      .clickable { onUpdateCheckItem(itemName, nextState) }
                      .padding(horizontal = 12.dp, vertical = 8.dp),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Text(itemName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                  Text(state.label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = badgeColor)
                }
              }

              Spacer(modifier = Modifier.height(6.dp))
              Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                  onClick = {
                    onSaveChecklist()
                    onDismiss()
                  },
                  modifier = Modifier.weight(1.3f),
                ) {
                  Text("Guardar Chequeo")
                }
                OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("Cerrar") }
              }
            }
          }
        }
      }
    }
  }
}
