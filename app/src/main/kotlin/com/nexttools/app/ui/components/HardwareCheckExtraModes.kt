@file:Suppress("MatchingDeclarationName")

package com.nexttools.app.ui.components

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nexttools.app.ui.theme.DarkSemanticColors
import com.nexttools.app.ui.theme.NextToolsSpacing
import com.nexttools.app.ui.theme.nextToolsSemanticColors
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Lógica pura y determinista para las pruebas físicas ampliadas del Chequeo Técnico
 * (Rejilla táctil de zonas muertas 4×6 y verificación rápida de sensores).
 */
object HardwareCheckGridMath {
  const val TOUCH_GRID_COLS = 4
  const val TOUCH_GRID_ROWS = 6
  const val TOUCH_GRID_TOTAL = TOUCH_GRID_COLS * TOUCH_GRID_ROWS
  const val TOUCH_GRID_PASS_THRESHOLD = 22
  const val ACCEL_MOTION_PASS_DELTA_MS2 = 1.5f

  /**
   * Mapea una coordenada táctil `(x, y)` al índice `[0..23]` de la rejilla `4×6`.
   */
  fun resolveGridCellIndex(x: Float, y: Float, widthPx: Float, heightPx: Float): Int? {
    if (widthPx <= 0f || heightPx <= 0f) return null
    if (!x.isFinite() || !y.isFinite()) return null
    val col = ((x / widthPx) * TOUCH_GRID_COLS).toInt().coerceIn(0, TOUCH_GRID_COLS - 1)
    val row = ((y / heightPx) * TOUCH_GRID_ROWS).toInt().coerceIn(0, TOUCH_GRID_ROWS - 1)
    return (row * TOUCH_GRID_COLS) + col
  }

  /** Indica si la cobertura táctil de pantalla completa cumple el umbral de aprobación. */
  fun isTouchGridPassed(coveredCount: Int): Boolean =
    coveredCount.coerceIn(0, TOUCH_GRID_TOTAL) >= TOUCH_GRID_PASS_THRESHOLD

  /** Indica si los sensores físicos (acelerómetro o luz ambiental) respondieron a estímulos reales. */
  fun isSensorCheckPassed(maxAccelDeltaMs2: Float, lightLuxSampled: Boolean): Boolean =
    (maxAccelDeltaMs2.isFinite() && maxAccelDeltaMs2 >= ACCEL_MOTION_PASS_DELTA_MS2) || lightLuxSampled
}

/**
 * Prueba interactiva a pantalla completa de Rejilla Táctil (4×6 = 24 zonas) para detectar
 * áreas muertas del panel táctil en bordes y esquinas antes de comprar o reparar un equipo.
 */
@Composable
internal fun TouchGridCheckOverlay(
  onPassed: () -> Unit,
  onClose: () -> Unit,
) {
  val view = LocalView.current
  val semantic = nextToolsSemanticColors()
  var touchedCells by remember { mutableStateOf(emptySet<Int>()) }
  var alreadyNotifiedPass by remember { mutableStateOf(false) }

  LaunchedEffect(touchedCells.size) {
    if (!alreadyNotifiedPass && HardwareCheckGridMath.isTouchGridPassed(touchedCells.size)) {
      alreadyNotifiedPass = true
      onPassed()
    }
  }

  Box(
    modifier =
      Modifier
        .fillMaxSize()
        .background(semantic.diagnosticCanvasDeep)
        .pointerInput(Unit) {
          awaitPointerEventScope {
            while (true) {
              val event = awaitPointerEvent()
              var updated = touchedCells
              event.changes.filter { it.pressed }.forEach { change ->
                val idx =
                  HardwareCheckGridMath.resolveGridCellIndex(
                    x = change.position.x,
                    y = change.position.y,
                    widthPx = size.width.toFloat(),
                    heightPx = size.height.toFloat(),
                  )
                if (idx != null && idx !in updated) {
                  updated = updated + idx
                  view.performTactileFeedback(TactileFeedbackType.SEGMENT)
                }
              }
              if (updated !== touchedCells) {
                touchedCells = updated
              }
            }
          }
        },
  ) {
    Canvas(modifier = Modifier.fillMaxSize()) {
      val cellW = size.width / HardwareCheckGridMath.TOUCH_GRID_COLS
      val cellH = size.height / HardwareCheckGridMath.TOUCH_GRID_ROWS
      for (row in 0 until HardwareCheckGridMath.TOUCH_GRID_ROWS) {
        for (col in 0 until HardwareCheckGridMath.TOUCH_GRID_COLS) {
          val index = (row * HardwareCheckGridMath.TOUCH_GRID_COLS) + col
          val topLeft = Offset(col * cellW, row * cellH)
          val cellSize = Size(cellW, cellH)
          val active = index in touchedCells
          if (active) {
            drawRect(color = DarkSemanticColors.success.copy(alpha = 0.34f), topLeft = topLeft, size = cellSize)
          }
          drawRect(
            color = if (active) DarkSemanticColors.success else semantic.diagnosticGridMuted,
            topLeft = topLeft,
            size = cellSize,
            style = Stroke(width = 2.dp.toPx()),
          )
        }
      }
    }

    Column(
      modifier = Modifier.align(Alignment.TopCenter).padding(top = 42.dp, start = 16.dp, end = 16.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Text(
        text = "Rejilla Táctil (${touchedCells.size}/${HardwareCheckGridMath.TOUCH_GRID_TOTAL})",
        style = MaterialTheme.typography.titleLarge,
        color = Color.White,
        fontWeight = FontWeight.Bold,
      )
      Text(
        text =
          if (alreadyNotifiedPass) "¡Cobertura táctil aprobada sin zonas muertas!"
          else "Desliza tu dedo por bordes y esquinas para pintar los cuadros",
        style = MaterialTheme.typography.bodyMedium,
        color = if (alreadyNotifiedPass) DarkSemanticColors.success else semantic.diagnosticOnDarkText,
      )
    }

    TactileButton(
      onClick = onClose,
      modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 36.dp),
    ) {
      Text(if (alreadyNotifiedPass) "Aprobado ✓ • Volver" else "Volver al menú")
    }
  }
}

/**
 * Verificación física directa de Linterna Flash LED, Acelerómetro y Sensor de Luz ambiental,
 * con liberación garantizada de hardware y sensores en `onDispose`.
 */
@Composable
internal fun SensorsAndFlashCheckOverlay(
  onFlashPassed: () -> Unit,
  onSensorsPassed: () -> Unit,
  onClose: () -> Unit,
) {
  val context = LocalContext.current
  val locale = LocalLocale.current.platformLocale
  var torchOn by remember { mutableStateOf(false) }
  var torchAvailable by remember { mutableStateOf(true) }
  var maxAccelDelta by remember { mutableFloatStateOf(0f) }
  var currentLux by remember { mutableStateOf<Float?>(null) }
  var hasAccelSensor by remember { mutableStateOf(true) }
  var hasLightSensor by remember { mutableStateOf(true) }
  var sensorPassDispatched by remember { mutableStateOf(false) }

  val toggleFlash: (Boolean) -> Unit = remember(context) {
    { enable ->
      val success = toggleRearCameraFlash(context, enable)
      if (!success && enable) {
        torchAvailable = false
      } else {
        torchOn = enable
        if (enable) onFlashPassed()
      }
    }
  }

  DisposableEffect(context) {
    val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    val accel = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    val light = sensorManager?.getDefaultSensor(Sensor.TYPE_LIGHT)
    hasAccelSensor = accel != null
    hasLightSensor = light != null
    val listener =
      object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
          when (event.sensor.type) {
            Sensor.TYPE_ACCELEROMETER -> {
              if (event.values.size >= 3) {
                val mag = sqrt(
                  (event.values[0] * event.values[0]) +
                    (event.values[1] * event.values[1]) +
                    (event.values[2] * event.values[2]),
                )
                val delta = abs(mag - SensorManager.GRAVITY_EARTH)
                if (delta > maxAccelDelta) maxAccelDelta = delta
              }
            }
            Sensor.TYPE_LIGHT -> {
              if (event.values.isNotEmpty() && event.values[0].isFinite()) {
                currentLux = event.values[0]
              }
            }
          }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
      }
    if (accel != null) sensorManager.registerListener(listener, accel, SensorManager.SENSOR_DELAY_UI)
    if (light != null) sensorManager.registerListener(listener, light, SensorManager.SENSOR_DELAY_UI)
    onDispose {
      runCatching { sensorManager?.unregisterListener(listener) }
      runCatching { toggleRearCameraFlash(context, false) }
    }
  }

  LaunchedEffect(maxAccelDelta, currentLux) {
    if (!sensorPassDispatched && HardwareCheckGridMath.isSensorCheckPassed(maxAccelDelta, currentLux != null)) {
      sensorPassDispatched = true
      onSensorsPassed()
    }
  }

  Box(
    modifier =
      Modifier
        .fillMaxSize()
        .background(nextToolsSemanticColors().scrimOverlay)
        .padding(NextToolsSpacing.screenHorizontal),
    contentAlignment = Alignment.Center,
  ) {
    GlassCard(
      title = "Flash LED y Sensores Físicos",
      subtitle = "Enciende el flash y mueve suavemente el teléfono para validar sensores",
      modifier = Modifier.widthIn(max = 520.dp),
    ) {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        MetricKeyValueRow(
          "Linterna Flash LED",
          when {
            !torchAvailable -> "No disponible o en uso"
            torchOn -> "Encendida ✓"
            else -> "Lista para probar"
          },
        )
        TactileFilledTonalButton(
          onClick = { toggleFlash(!torchOn) },
          enabled = torchAvailable,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(if (torchOn) "Apagar Flash LED" else "Encender Flash LED")
        }

        Spacer(modifier = Modifier.height(4.dp))
        MetricKeyValueRow(
          "Acelerómetro (movimiento)",
          if (!hasAccelSensor) "No presente en este equipo"
          else String.format(locale, "Pico %.2f m/s²", maxAccelDelta),
        )
        MetricKeyValueRow(
          "Sensor de luz ambiental",
          when {
            !hasLightSensor -> "No presente en este equipo"
            currentLux != null -> String.format(locale, "%.0f lux ✓", currentLux)
            else -> "Esperando lectura..."
          },
        )
        LinearProgressIndicator(
          progress = { (maxAccelDelta / 3f).coerceIn(0f, 1f) },
          modifier = Modifier.fillMaxWidth().height(8.dp),
          strokeCap = StrokeCap.Round,
        )
        MetricKeyValueRow(
          "Estado de sensores",
          when {
            sensorPassDispatched -> "Aprobado ✓"
            !hasAccelSensor && !hasLightSensor -> "Sensores no disponibles"
            else -> "Agita o inclina el teléfono"
          },
        )

        Spacer(modifier = Modifier.height(6.dp))
        TactileButton(
          onClick = {
            if (torchOn) toggleFlash(false)
            onClose()
          },
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text("Volver al Chequeo Técnico")
        }
      }
    }
  }
}

private fun toggleRearCameraFlash(context: Context, enable: Boolean): Boolean =
  runCatching {
    val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return false
    val rearId =
      cm.cameraIdList.firstOrNull { id ->
        val chars = cm.getCameraCharacteristics(id)
        val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        val facingBack = chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
        hasFlash && facingBack
      } ?: cm.cameraIdList.firstOrNull { id ->
        cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
      } ?: return false
    cm.setTorchMode(rearId, enable)
    true
  }.getOrDefault(false)
