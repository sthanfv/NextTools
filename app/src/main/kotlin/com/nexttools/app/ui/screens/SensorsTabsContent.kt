package com.nexttools.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import com.nexttools.app.domain.insights.HumanInsightsEngine
import com.nexttools.app.domain.model.FlashlightMode
import com.nexttools.app.domain.model.GovernanceStatus
import com.nexttools.app.domain.model.SensorsSnapshot
import com.nexttools.app.domain.model.SoundMeterSnapshot
import com.nexttools.app.ui.components.AcousticWaveCanvas
import com.nexttools.app.ui.components.AudioSpectrumCanvas
import com.nexttools.app.ui.components.BentoGlassTile
import com.nexttools.app.ui.components.BubbleLevelCanvas
import com.nexttools.app.ui.components.CompassDialCanvas
import com.nexttools.app.ui.components.EqualHeightBentoRow
import com.nexttools.app.ui.components.GlassCard
import com.nexttools.app.ui.components.LiveSparklineCanvas
import com.nexttools.app.ui.components.MetricKeyValueRow
import java.util.Locale
import kotlin.math.abs

/**
 * Sub-pestaña Utilidades Físicas (v2.2.0 — sin regla innecesaria y con densidad equilibrada en 3 bloques):
 * 1) Linterna LED + Altavoz 165 Hz · 2) Bento 2x2 Óptico/Acústico · 3) Sonómetro Ambiental con escala OMS.
 */
internal fun LazyListScope.sensorsUtilitiesTabItems(
  isTablet: Boolean,
  governance: GovernanceStatus,
  soundMeter: SoundMeterSnapshot,
  soundDbHistory: List<Float>,
  onSetFlashlightMode: (FlashlightMode) -> Unit,
  onToggleSpeakerCleaner: () -> Unit,
  onToggleSoundMeter: () -> Unit,
) {
  item {
    GlassCard(
      title = "Linterna LED y Altavoz 165 Hz",
      subtitle = "Señales físicas de emergencia y expulsión acústica de agua o polvo",
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        listOf(FlashlightMode.FIJA, FlashlightMode.SOS, FlashlightMode.ESTROBO).forEach { mode ->
          val active = governance.flashlightMode == mode
          if (active) {
            Button(
              onClick = { onSetFlashlightMode(mode) },
              modifier = Modifier.weight(1f),
              contentPadding = PaddingValues(horizontal = 8.dp, vertical = 9.dp),
            ) {
              Text("${mode.label} • ON", maxLines = 1)
            }
          } else {
            FilledTonalButton(
              onClick = { onSetFlashlightMode(mode) },
              modifier = Modifier.weight(1f),
              contentPadding = PaddingValues(horizontal = 8.dp, vertical = 9.dp),
            ) {
              Text(mode.label, maxLines = 1)
            }
          }
        }
      }

      if (governance.isSpeakerCleaning) {
        Spacer(modifier = Modifier.height(10.dp))
        AcousticWaveCanvas()
      }

      Spacer(modifier = Modifier.height(10.dp))
      if (governance.isSpeakerCleaning) {
        Button(onClick = onToggleSpeakerCleaner, modifier = Modifier.fillMaxWidth()) {
          Text("Detener Expulsión Acústica")
        }
      } else {
        OutlinedButton(onClick = onToggleSpeakerCleaner, modifier = Modifier.fillMaxWidth()) {
          Text("Expulsar Agua / Polvo del Altavoz (165 Hz)")
        }
      }
    }
  }

  val torchMain =
    if (governance.flashlightMode != FlashlightMode.APAGADA) governance.flashlightMode.label
    else if (governance.hasFlashlightHardware) "Lista" else "No detectada"
  val torchNote =
    if (governance.isTorchOn) "LED trasero encendido" else "Sin permiso de cámara requerido"

  val speakerMain = if (governance.isSpeakerCleaning) "165 Hz ON" else "En reposo"
  val speakerNote = "Onda compuesta 165/330/495 Hz"

  val dbMain =
    if (soundMeter.isRunning) String.format(Locale.getDefault(), "%.1f dB", soundMeter.currentDb)
    else "En pausa"
  val dbNote = soundMeter.environmentLabel

  val peakMain =
    if (soundMeter.peakDb > 0f) String.format(Locale.getDefault(), "%.1f dB", soundMeter.peakDb)
    else "0 dB"
  val peakNote = "Procesado 100 % en RAM"

  if (isTablet) {
    item {
      EqualHeightBentoRow {
        BentoGlassTile("Flash LED", torchMain, torchNote, Modifier.weight(1f))
        BentoGlassTile("Altavoz", speakerMain, speakerNote, Modifier.weight(1f))
        BentoGlassTile("Ruido Actual", dbMain, dbNote, Modifier.weight(1f))
        BentoGlassTile("Pico Máximo", peakMain, peakNote, Modifier.weight(1f))
      }
    }
  } else {
    item {
      EqualHeightBentoRow {
        BentoGlassTile("Flash LED", torchMain, torchNote, Modifier.weight(1f))
        BentoGlassTile("Altavoz", speakerMain, speakerNote, Modifier.weight(1f))
      }
    }
    item {
      EqualHeightBentoRow {
        BentoGlassTile("Ruido Actual", dbMain, dbNote, Modifier.weight(1f))
        BentoGlassTile("Pico Sonoro", peakMain, peakNote, Modifier.weight(1f))
      }
    }
  }

  item {
    GlassCard(
      title = "Sonómetro Ambiental (dB)",
      subtitle = "Espectro acústico en tiempo real sin grabar ni guardar audio",
    ) {
      AudioSpectrumCanvas(currentDb = soundMeter.currentDb, isRunning = soundMeter.isRunning)

      if (soundDbHistory.size >= 2) {
        Spacer(modifier = Modifier.height(8.dp))
        LiveSparklineCanvas(
          label = "Curva Acústica",
          samples = soundDbHistory,
          unit = "dB",
          lineColor = Color(0xFF818CF8),
          minBound = 25f,
          maxBound = 105f,
        )
      }

      Spacer(modifier = Modifier.height(10.dp))
      MetricKeyValueRow("30 – 55 dB", "Silencioso / Hogar tranquilo")
      MetricKeyValueRow("60 – 75 dB", "Conversación / Tráfico moderado")
      MetricKeyValueRow("85+ dB (OMS)", "Exposición prolongada riesgosa")

      Spacer(modifier = Modifier.height(10.dp))
      if (soundMeter.isRunning) {
        Button(onClick = onToggleSoundMeter, modifier = Modifier.fillMaxWidth()) {
          Text("Detener Sonómetro")
        }
      } else {
        FilledTonalButton(onClick = onToggleSoundMeter, modifier = Modifier.fillMaxWidth()) {
          Text(
            if (soundMeter.hasAudioPermission) "Iniciar Medición Sonora"
            else "Permitir Micrófono y Medir Ruido"
          )
        }
      }
    }
  }
}

/**
 * Sub-pestaña Sensores (Detector de Metales, Luxómetro, Barómetro, Brújula 3D y Nivel de Burbuja).
 */
internal fun LazyListScope.sensorsHardwareTabItems(
  sensors: SensorsSnapshot,
  isTablet: Boolean,
  magneticBaselineMicroTesla: Float?,
  onCalibrateMetalDetector: () -> Unit,
  onResetMetalCalibration: () -> Unit,
  onResetVibrationPeak: () -> Unit,
) {
  item {
    val rawUt = sensors.magneticFieldMicroTesla
    val deltaUt =
      if (magneticBaselineMicroTesla != null) abs(rawUt - magneticBaselineMicroTesla)
      else (rawUt - 48f).coerceAtLeast(0f)
    val progress = (deltaUt / 120f).coerceIn(0f, 1f)
    val alertText =
      when {
        deltaUt < 15f -> "Sin anomalía metálica cercana"
        deltaUt < 45f -> "Metal o cable detectado cerca"
        else -> "¡Objeto metálico o imán fuerte!"
      }

    GlassCard(
      title = "Detector de Metales e Imanes",
      subtitle = "Calibra a cero lejos de metales para ubicar cables, tornillos o imanes",
    ) {
      MetricKeyValueRow(
        label = "Campo magnético",
        value = String.format(Locale.getDefault(), "%.1f µT (Δ %.1f µT)", rawUt, deltaUt),
      )
      MetricKeyValueRow("Lectura", alertText)
      Spacer(modifier = Modifier.height(6.dp))
      LinearProgressIndicator(
        progress = { progress },
        modifier = Modifier.fillMaxWidth().height(9.dp),
        strokeCap = StrokeCap.Round,
        color = if (deltaUt >= 45f) Color(0xFFEF4444) else MaterialTheme.colorScheme.primary,
      )
      Spacer(modifier = Modifier.height(10.dp))
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Button(onClick = onCalibrateMetalDetector, modifier = Modifier.weight(1.2f)) {
          Text("Calibrar a 0 µT")
        }
        if (magneticBaselineMicroTesla != null) {
          OutlinedButton(onClick = onResetMetalCalibration, modifier = Modifier.weight(1f)) {
            Text("Restablecer")
          }
        }
      }
    }
  }

  val accelValue = String.format(Locale.getDefault(), "%.2f m/s²", sensors.netVibrationMs2)
  val accelNote = "Pico ${String.format(Locale.getDefault(), "%.1f m/s²", sensors.peakVibrationMs2)}"
  val lightValue = sensors.lightLux?.let { "${it.toInt()} lux" } ?: "Sin sensor"
  val lightNote =
    when {
      sensors.lightLux == null -> "No disponible"
      sensors.lightLux < 30f -> "Ambiente oscuro"
      sensors.lightLux < 400f -> "Iluminación interior"
      else -> "Luz intensa / exterior"
    }
  val baroValue =
    sensors.pressureHpa?.let { String.format(Locale.getDefault(), "%.1f hPa", it) } ?: "Sin barómetro"
  val baroNote =
    sensors.estimatedBarometricAltitudeM?.let {
      String.format(Locale.getDefault(), "Altitud ≈ %.0f m", it)
    } ?: "Presión atmosférica"
  val proxValue =
    sensors.proximityCm?.let { String.format(Locale.getDefault(), "%.1f cm", it) }
      ?: "${sensors.detectedSensorsCount} chips"
  val proxNote =
    sensors.proximityCm?.let { if (it < 2f) "Cubierto" else "Sensor libre" } ?: "Sensores físicos"

  if (isTablet) {
    item {
      EqualHeightBentoRow {
        BentoGlassTile("Luxómetro (Luz)", lightValue, lightNote, Modifier.weight(1f))
        BentoGlassTile("Barómetro", baroValue, baroNote, Modifier.weight(1f))
        BentoGlassTile("Vibración", accelValue, accelNote, Modifier.weight(1f))
        BentoGlassTile("Proximidad", proxValue, proxNote, Modifier.weight(1f))
      }
    }
  } else {
    item {
      EqualHeightBentoRow {
        BentoGlassTile("Luxómetro (Luz)", lightValue, lightNote, Modifier.weight(1f))
        BentoGlassTile("Barómetro", baroValue, baroNote, Modifier.weight(1f))
      }
    }
    item {
      EqualHeightBentoRow {
        BentoGlassTile("Vibración", accelValue, accelNote, Modifier.weight(1f))
        BentoGlassTile("Proximidad", proxValue, proxNote, Modifier.weight(1f))
      }
    }
  }

  if (sensors.peakVibrationMs2 > 0.5f) {
    item {
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        TextButton(onClick = onResetVibrationPeak) {
          Text("Reiniciar pico de vibración (${String.format(Locale.getDefault(), "%.1f m/s²", sensors.peakVibrationMs2)})")
        }
      }
    }
  }

  item {
    GlassCard(
      title = "Brújula 3D (N = Norte Rojo)",
      subtitle = HumanInsightsEngine.describeCompassCalibration(sensors.compassAccuracyLevel),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceAround,
      ) {
        CompassDialCanvas(azimuthDegrees = sensors.azimuthDegrees)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
          Text(
            text = sensors.cardinalDirection,
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.primary,
          )
          Text(
            text = String.format(Locale.getDefault(), "%.0f°", sensors.azimuthDegrees),
            style = MaterialTheme.typography.titleLarge,
          )
        }
      }
    }
  }

  item {
    GlassCard(
      title = "Nivel de Superficie",
      subtitle = if (sensors.isSurfaceLevel) "¡100% Recto y plano!" else "Centra la burbuja para nivelar",
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        BubbleLevelCanvas(
          pitchDegrees = sensors.pitchDegrees,
          rollDegrees = sensors.rollDegrees,
          isLevel = sensors.isSurfaceLevel,
        )
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
          MetricKeyValueRow("Vertical (Pitch)", String.format(Locale.getDefault(), "%.1f°", sensors.pitchDegrees))
          MetricKeyValueRow("Lateral (Roll)", String.format(Locale.getDefault(), "%.1f°", sensors.rollDegrees))
        }
      }
    }
  }
}
