package com.nexttools.app.ui.components

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexttools.app.domain.model.HardwareCheckState
import com.nexttools.app.domain.model.HardwareChecklistReport
import com.nexttools.app.domain.model.SoundMeterSnapshot
import androidx.compose.ui.platform.LocalLocale
import com.nexttools.app.ui.theme.NextToolsSpacing
import com.nexttools.app.ui.theme.nextToolsSemanticColors

/**
 * Prueba interactiva y honesta de Audio (Altavoces Estéreo + Auricular de Llamada):
 * Android no puede confirmar si el usuario oyó el sonido, por lo que esta pantalla reproduce ambos
 * canales por separado y pide confirmación humana explícita antes de marcar Aprobado, Revisar o No incluido.
 */
@Composable
internal fun AudioAndEarpieceCheckOverlay(
  isStereoTesting: Boolean,
  isEarpieceTesting: Boolean,
  onRunStereoTest: () -> Unit,
  onRunEarpieceTest: () -> Unit,
  onConfirmResult: (HardwareCheckState) -> Unit,
  onClose: () -> Unit,
) {
  val scrollState = rememberScrollState()
  Box(
    modifier =
      Modifier
        .fillMaxSize()
        .background(nextToolsSemanticColors().scrimOverlay)
        .padding(NextToolsSpacing.screenHorizontal),
    contentAlignment = Alignment.Center,
  ) {
    GlassCard(
      title = "Prueba de Audio y Auricular",
      subtitle = "Mantén NextTools en primer plano (Android 17 silencia el audio en segundo plano)",
      modifier = Modifier.widthIn(max = 520.dp),
    ) {
      Column(
        modifier = Modifier.verticalScroll(scrollState),
        verticalArrangement = Arrangement.spacedBy(NextToolsSpacing.inlineGap),
      ) {
        Text(
          text = "1. Altavoces principales (música y videos)",
          style = MaterialTheme.typography.labelLarge,
          fontWeight = FontWeight.SemiBold,
          color = MaterialTheme.colorScheme.primary,
        )
        Text(
          text = "Escucharás un tono primero del lado izquierdo y luego del derecho. Sube un poco el volumen multimedia.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TactileFilledTonalButton(
          onClick = onRunStereoTest,
          modifier = Modifier.fillMaxWidth(),
          contentPadding = CompactButtonPadding,
        ) {
          Text(
            text = if (isStereoTesting) "Detener prueba estéreo" else "Probar Altavoces (Izq. → Der.)",
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

        Text(
          text = "2. Auricular superior de llamadas",
          style = MaterialTheme.typography.labelLarge,
          fontWeight = FontWeight.SemiBold,
          color = MaterialTheme.colorScheme.primary,
        )
        Text(
          text = "Acerca la parte superior del teléfono a tu oído y pulsa el botón: emitirá dos tonos suaves por el auricular.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TactileFilledTonalButton(
          onClick = onRunEarpieceTest,
          enabled = !isEarpieceTesting,
          modifier = Modifier.fillMaxWidth(),
          contentPadding = CompactButtonPadding,
        ) {
          Text(
            text = if (isEarpieceTesting) "Reproduciendo en auricular..." else "Probar Auricular de Llamada",
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

        Text(
          text = "¿Escuchaste ambos correctamente?",
          style = MaterialTheme.typography.labelLarge,
          fontWeight = FontWeight.SemiBold,
          color = MaterialTheme.colorScheme.onSurface,
        )
        AdaptiveActionRow(
          primary = { mod ->
            TactileButton(
              onClick = {
                onConfirmResult(HardwareCheckState.APROBADO)
                onClose()
              },
              modifier = mod,
              contentPadding = CompactButtonPadding,
            ) {
              Text("Sí, sonó bien ✓", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            }
          },
          secondary = { mod ->
            TactileOutlinedButton(
              onClick = {
                onConfirmResult(HardwareCheckState.REVISAR)
                onClose()
              },
              modifier = mod,
              contentPadding = CompactButtonPadding,
            ) {
              Text("Falló / Mudo", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            }
          },
        )
        TactileTextButton(
          onClick = {
            onConfirmResult(HardwareCheckState.NO_COMPATIBLE)
            onClose()
          },
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text("Marcar como No incluido (ej. tablet sin auricular)")
        }

        Spacer(modifier = Modifier.height(2.dp))
        TactileOutlinedButton(onClick = onClose, modifier = Modifier.fillMaxWidth()) {
          Text("Volver sin cambiar")
        }
      }
    }
  }
}

/**
 * Prueba resiliente de Proximidad, Micrófono y Botones de Volumen:
 * - Si el teléfono no trae sensor de proximidad, explica por qué y permite marcarlo "No incluido" en 1 toque.
 * - Si el micrófono está mudo o bloqueado, muestra un aviso claro sin dejar la prueba colgada.
 */
@Composable
internal fun ProximityMicButtonsCheckOverlay(
  hasProximitySensor: Boolean,
  proximityCm: Float?,
  proximityTriggered: Boolean,
  volumeUpDetected: Boolean,
  volumeDownDetected: Boolean,
  soundMeter: SoundMeterSnapshot,
  checklist: HardwareChecklistReport,
  onVolumeUp: () -> Unit,
  onVolumeDown: () -> Unit,
  onToggleMicrophoneTest: () -> Unit,
  onUpdateCheckItem: (String, HardwareCheckState) -> Unit,
  onClose: () -> Unit,
) {
  val focusRequester = remember { FocusRequester() }
  val scrollState = rememberScrollState()
  val locale = LocalLocale.current.platformLocale
  LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }
  Box(
    modifier =
      Modifier
        .fillMaxSize()
        .background(nextToolsSemanticColors().scrimOverlay)
        .padding(NextToolsSpacing.screenHorizontal)
        .focusRequester(focusRequester)
        .focusable()
        .onPreviewKeyEvent { keyEvent ->
          when (keyEvent.nativeKeyEvent.keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP -> {
              onVolumeUp()
              true
            }
            KeyEvent.KEYCODE_VOLUME_DOWN -> {
              onVolumeDown()
              true
            }
            else -> false
          }
        },
    contentAlignment = Alignment.Center,
  ) {
    GlassCard(
      title = "Proximidad, Micrófono y Botones",
      subtitle = "Cada prueba se marca automáticamente o puedes marcar No incluido si tu modelo no lo trae",
      modifier = Modifier.widthIn(max = 520.dp),
    ) {
      Column(
        modifier = Modifier.verticalScroll(scrollState),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        MetricKeyValueRow(
          "Sensor de Proximidad",
          when {
            !hasProximitySensor -> "No incluido en este equipo"
            proximityCm == null -> "Esperando respuesta..."
            proximityCm < 2.5f -> "¡Cubierto! (${String.format(locale, "%.1f cm", proximityCm)})"
            else -> "Libre (${String.format(locale, "%.1f cm", proximityCm)})"
          },
        )
        if (!hasProximitySensor) {
          MissingHardwareNotice(
            title = "Sin sensor de proximidad físico",
            explanation = "Algunos teléfonos y tablets no traen este sensor y apagan la pantalla usando el táctil. Es normal.",
          )
          if (checklist.items["Sensor Proximidad"] != HardwareCheckState.NO_COMPATIBLE) {
            TactileOutlinedButton(
              onClick = { onUpdateCheckItem("Sensor Proximidad", HardwareCheckState.NO_COMPATIBLE) },
              modifier = Modifier.fillMaxWidth(),
              contentPadding = CompactButtonPadding,
            ) {
              Text("Marcar Proximidad como No incluido", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
          }
        } else {
          MetricKeyValueRow("Estado Proximidad", if (proximityTriggered) "Aprobado ✓" else "Acerca tu mano arriba")
        }

        MetricKeyValueRow("Botón Volumen +", if (volumeUpDetected) "Aprobado ✓" else "Presiona Vol +")
        MetricKeyValueRow("Botón Volumen -", if (volumeDownDetected) "Aprobado ✓" else "Presiona Vol -")
        Spacer(modifier = Modifier.height(4.dp))
        MetricKeyValueRow(
          "Nivel Micrófono",
          when {
            !soundMeter.hasMicrophoneHardware -> "No incluido"
            soundMeter.isRunning -> String.format(locale, "%.0f dB (Pico %.0f dB)", soundMeter.currentDb, soundMeter.peakDb)
            checklist.items["Micrófono"] == HardwareCheckState.APROBADO -> "Aprobado ✓"
            else -> "En pausa"
          },
        )
        SoundMeterResilientNotice(
          hasMicrophoneHardware = soundMeter.hasMicrophoneHardware,
          isSilentWarning = soundMeter.isSilentWarning,
          statusAdvice = soundMeter.statusAdvice,
        )
        if (soundMeter.isRunning) {
          LinearProgressIndicator(
            progress = { ((soundMeter.currentDb - 25f) / 85f).coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().height(8.dp),
            strokeCap = StrokeCap.Round,
          )
        }
        Spacer(modifier = Modifier.height(6.dp))
        if (soundMeter.hasMicrophoneHardware) {
          TactileFilledTonalButton(onClick = onToggleMicrophoneTest, modifier = Modifier.fillMaxWidth()) {
            Text(if (soundMeter.isRunning) "Detener Micrófono" else "Probar Micrófono en Vivo")
          }
        } else if (checklist.items["Micrófono"] != HardwareCheckState.NO_COMPATIBLE) {
          TactileOutlinedButton(
            onClick = { onUpdateCheckItem("Micrófono", HardwareCheckState.NO_COMPATIBLE) },
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text("Marcar Micrófono como No incluido")
          }
        }
        TactileButton(onClick = onClose, modifier = Modifier.fillMaxWidth()) {
          Text("Volver al Chequeo Técnico")
        }
      }
    }
  }
}

