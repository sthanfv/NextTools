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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexttools.app.core.share.PendingSharePayload
import com.nexttools.app.domain.insights.HumanFriendlyLabels
import com.nexttools.app.domain.insights.HumanInsightsEngine
import com.nexttools.app.domain.model.FlashlightMode
import com.nexttools.app.domain.model.GovernanceStatus
import com.nexttools.app.domain.model.SensorsSnapshot
import com.nexttools.app.domain.model.SoundMeterSnapshot
import com.nexttools.app.ui.components.AcousticWaveCanvas
import com.nexttools.app.ui.components.AdaptiveActionRow
import com.nexttools.app.ui.components.AdaptiveTwoColumnCardPair
import com.nexttools.app.ui.components.AudioSpectrumCanvas
import com.nexttools.app.ui.components.BentoGlassTile
import com.nexttools.app.ui.components.BubbleLevelCanvas
import com.nexttools.app.ui.components.CollapsibleGlassCard
import com.nexttools.app.ui.components.CompactButtonPadding
import com.nexttools.app.ui.components.CompassDialCanvas
import com.nexttools.app.ui.components.EqualHeightBentoRow
import com.nexttools.app.ui.components.ExpandableTechnicalSection
import com.nexttools.app.ui.components.GlassCard
import com.nexttools.app.ui.components.LiveSparklineCanvas
import com.nexttools.app.ui.components.MetricKeyValueRow
import com.nexttools.app.ui.components.MissingHardwareNotice
import com.nexttools.app.ui.components.PhotoExifPrivacyCard
import com.nexttools.app.ui.components.SensorEducationalGuideAccordion
import com.nexttools.app.ui.components.SoundMeterResilientNotice
import com.nexttools.app.ui.components.TactileButton
import com.nexttools.app.ui.components.TactileFeedbackType
import com.nexttools.app.ui.components.TactileFilledTonalButton
import com.nexttools.app.ui.components.TactileOutlinedButton
import com.nexttools.app.ui.components.TactileTextButton
import com.nexttools.app.ui.components.UnresponsiveSensorsBanner
import com.nexttools.app.ui.components.UtilitiesPdfAndVaultCardPair
import com.nexttools.app.ui.theme.nextToolsSemanticColors
import java.util.Locale
import kotlin.math.abs

private val FlashlightActionModes = listOf(FlashlightMode.FIJA, FlashlightMode.SOS, FlashlightMode.ESTROBO)

/**
 * Sub-pestaña Utilidades Físicas con diseño "Dato primero" sin texto redundante:
 * 1) Linterna LED + Altavoz 165 Hz · 2) Bento 2x2 · 3) Sonómetro Ambiental (dB).
 */
internal fun LazyListScope.sensorsUtilitiesTabItems(
  isTablet: Boolean,
  governance: GovernanceStatus,
  soundMeter: SoundMeterSnapshot,
  soundDbHistory: List<Float>,
  onSetFlashlightMode: (FlashlightMode) -> Unit,
  onToggleSpeakerCleaner: () -> Unit,
  onToggleSoundMeter: () -> Unit,
  onNotifyMessage: (String) -> Unit = {},
  pendingSharePayload: PendingSharePayload? = null,
  onConsumeSharePayload: (Long) -> Unit = {},
) {
  item(key = "util_flashlight_speaker", contentType = "flashlight_card") {
    GlassCard(title = "Linterna LED y Altavoz 165 Hz") {
      if (!governance.hasFlashlightHardware) {
        MissingHardwareNotice(
          title = "Flash LED no incluido",
          explanation = "Este equipo no reporta flash trasero. La limpieza de altavoz y el resto de herramientas siguen disponibles.",
        )
      } else {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          FlashlightActionModes.forEach { mode ->
            val active = governance.flashlightMode == mode
            if (active) {
              TactileButton(
                onClick = { onSetFlashlightMode(mode) },
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 9.dp),
                hapticType = TactileFeedbackType.TOGGLE_OFF,
              ) {
                Text(mode.label, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
              }
            } else {
              TactileFilledTonalButton(
                onClick = { onSetFlashlightMode(mode) },
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 9.dp),
                hapticType = TactileFeedbackType.TOGGLE_ON,
              ) {
                Text(mode.label, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
              }
            }
          }
        }
        if (governance.flashlightMode == FlashlightMode.SOS || governance.flashlightMode == FlashlightMode.ESTROBO) {
          Spacer(modifier = Modifier.height(6.dp))
          val modeTip =
            if (governance.flashlightMode == FlashlightMode.SOS) "SOS emite auxilio en clave Morse con el flash trasero."
            else "Estrobo parpadea rápido (evita mirarlo si hay fotosensibilidad)."
          Text(modeTip, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
      }
      Spacer(modifier = Modifier.height(10.dp))
      if (governance.isSpeakerCleaning) {
        AcousticWaveCanvas()
        Spacer(modifier = Modifier.height(6.dp))
        Text(
          "Mantén NextTools en pantalla: Android 17 pausa el audio al pasar a segundo plano.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(10.dp))
        TactileButton(onClick = onToggleSpeakerCleaner, modifier = Modifier.fillMaxWidth(), hapticType = TactileFeedbackType.TOGGLE_OFF) {
          Text("Detener expulsión", maxLines = 1)
        }
      } else {
        TactileOutlinedButton(onClick = onToggleSpeakerCleaner, modifier = Modifier.fillMaxWidth(), hapticType = TactileFeedbackType.TOGGLE_ON) {
          Text("Expulsar agua / polvo (165 Hz)", maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
      }
    }
  }

  val torchMain =
    if (governance.flashlightMode != FlashlightMode.APAGADA) governance.flashlightMode.label
    else if (governance.hasFlashlightHardware) "Lista" else "No disp."
  val torchNote = if (governance.isTorchOn) "Activa" else "Apagada"

  val speakerMain = if (governance.isSpeakerCleaning) "165 Hz ON" else "En reposo"
  val speakerNote = "165 Hz"

  val dbMain =
    if (soundMeter.isRunning) String.format(Locale.getDefault(), "%.1f dB", soundMeter.currentDb)
    else "En pausa"
  val dbNote =
    if (soundMeter.isRunning) HumanFriendlyLabels.describeSoundLevelStatus(soundMeter.currentDb, true)
    else "Sin grabar"

  val peakMain =
    if (soundMeter.peakDb > 0f) String.format(Locale.getDefault(), "%.1f dB", soundMeter.peakDb)
    else "0 dB"
  val peakNote = "Solo en RAM"

  if (isTablet) {
    item(key = "util_bento_tablet", contentType = "bento_row") {
      EqualHeightBentoRow {
        BentoGlassTile("Flash LED", torchMain, torchNote, Modifier.weight(1f))
        BentoGlassTile("Altavoz", speakerMain, speakerNote, Modifier.weight(1f))
        BentoGlassTile("Ruido", dbMain, dbNote, Modifier.weight(1f))
        BentoGlassTile("Pico", peakMain, peakNote, Modifier.weight(1f))
      }
    }
  } else {
    item(key = "util_bento_1", contentType = "bento_row") {
      EqualHeightBentoRow {
        BentoGlassTile("Flash LED", torchMain, torchNote, Modifier.weight(1f))
        BentoGlassTile("Altavoz", speakerMain, speakerNote, Modifier.weight(1f))
      }
    }
    item(key = "util_bento_2", contentType = "bento_row") {
      EqualHeightBentoRow {
        BentoGlassTile("Ruido", dbMain, dbNote, Modifier.weight(1f))
        BentoGlassTile("Pico", peakMain, peakNote, Modifier.weight(1f))
      }
    }
  }

  item(key = "util_sound_and_exif_pair", contentType = "adaptive_pair") {
    val soundBadge =
      if (soundMeter.isRunning) String.format(LocalLocale.current.platformLocale, "%.0f dB", soundMeter.currentDb)
      else "En pausa"
    AdaptiveTwoColumnCardPair(
      isTablet = isTablet,
      first = {
        CollapsibleGlassCard(
          title = "Sonómetro (dB)",
          subtitle = "Ruido ambiental sin grabar audio",
          summaryBadge = soundBadge,
          initialExpanded = soundMeter.isRunning || isTablet,
        ) {
          AudioSpectrumCanvas(currentDb = soundMeter.currentDb, isRunning = soundMeter.isRunning)

          if (soundDbHistory.size >= 2) {
            Spacer(modifier = Modifier.height(8.dp))
            LiveSparklineCanvas("Curva Acústica", soundDbHistory, "dB", nextToolsSemanticColors().accentIndigo, minBound = 25f, maxBound = 105f)
          }

          SoundMeterResilientNotice(soundMeter.hasMicrophoneHardware, soundMeter.isSilentWarning, soundMeter.statusAdvice)
          if (!soundMeter.hasMicrophoneHardware || soundMeter.isSilentWarning || !soundMeter.statusAdvice.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(8.dp))
          }
          Spacer(modifier = Modifier.height(6.dp))
          ExpandableTechnicalSection(toggleTitle = "Guía de niveles dB (OMS)") {
            MetricKeyValueRow("30–55 dB", "Hogar tranquilo")
            MetricKeyValueRow("60–75 dB", "Tráfico moderado")
            MetricKeyValueRow("85+ dB", "Riesgo auditivo (OMS)")
          }
          Spacer(modifier = Modifier.height(12.dp))
          if (soundMeter.isRunning) {
            TactileButton(onClick = onToggleSoundMeter, modifier = Modifier.fillMaxWidth(), hapticType = TactileFeedbackType.TOGGLE_OFF) {
              Text("Detener sonómetro", style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }
          } else {
            TactileFilledTonalButton(onClick = onToggleSoundMeter, modifier = Modifier.fillMaxWidth(), hapticType = TactileFeedbackType.TOGGLE_ON) {
              Text(if (soundMeter.hasAudioPermission) "Medir ruido" else "Activar micrófono", style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }
          }
        }
      },
      second = {
        PhotoExifPrivacyCard(
          onNotify = onNotifyMessage,
          initialExpanded = isTablet,
          pendingSharePayload = pendingSharePayload,
          onConsumeSharePayload = onConsumeSharePayload,
        )
      },
    )
  }

  item(key = "util_pdf_and_password_pair", contentType = "adaptive_pair") {
    UtilitiesPdfAndVaultCardPair(
      isTablet = isTablet,
      onNotifyMessage = onNotifyMessage,
      pendingSharePayload = pendingSharePayload,
      onConsumeSharePayload = onConsumeSharePayload,
    )
  }
}

/**
 * Sub-pestaña Sensores (Detector de Metales, Luxómetro, Barómetro, Brújula 3D y Nivel).
 */
internal fun LazyListScope.sensorsHardwareTabItems(
  sensors: SensorsSnapshot,
  isTablet: Boolean,
  magneticBaselineMicroTesla: Float?,
  onCalibrateMetalDetector: () -> Unit,
  onResetMetalCalibration: () -> Unit,
  onResetVibrationPeak: () -> Unit,
  onResetSensorsSubsystem: () -> Unit = {},
) {
  if (sensors.unresponsiveSensors.isNotEmpty()) {
    item(key = "sensors_unresponsive_banner", contentType = "resilient_banner") {
      UnresponsiveSensorsBanner(unresponsiveSensors = sensors.unresponsiveSensors, onResetSensors = onResetSensorsSubsystem)
    }
  }

  item(key = "sensors_metal_detector", contentType = "metal_detector_card") {
    val rawUt = sensors.magneticFieldMicroTesla
    val deltaUt =
      if (magneticBaselineMicroTesla != null) abs(rawUt - magneticBaselineMicroTesla)
      else (rawUt - 48f).coerceAtLeast(0f)
    val progress = (deltaUt / 120f).coerceIn(0f, 1f)
    val alertText = HumanFriendlyLabels.describeMagneticFieldVerdict(deltaUt)

    GlassCard(
      title = "Detector de Metales",
      subtitle = "Detecta metal o imanes en microteslas (µT). Tierra normal: 25–65 µT.",
    ) {
      if (!sensors.hasMagnetometer) {
        MissingHardwareNotice(
          title = "Sensor magnético no incluido",
          explanation =
            "Este modelo no trae magnetómetro de fábrica, por eso no puede detectar metales ni usar brújula magnética. " +
              "Es normal y no es una falla.",
        )
      } else {
        MetricKeyValueRow(
          label = "Intensidad magnética",
          value = String.format(LocalLocale.current.platformLocale, "%.1f µT (cambio +%.1f)", rawUt, deltaUt),
        )
        MetricKeyValueRow("Veredicto", alertText)
        Spacer(modifier = Modifier.height(6.dp))
        LinearProgressIndicator(
          progress = { progress },
          modifier = Modifier.fillMaxWidth().height(8.dp),
          strokeCap = StrokeCap.Round,
          color = if (deltaUt >= 45f) nextToolsSemanticColors().danger else MaterialTheme.colorScheme.primary,
        )
        Spacer(modifier = Modifier.height(10.dp))
        if (magneticBaselineMicroTesla != null) {
          AdaptiveActionRow(
            primary = { mod ->
              TactileButton(onClick = onCalibrateMetalDetector, modifier = mod, contentPadding = CompactButtonPadding) {
                Text("Calibrar 0 µT", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
              }
            },
            secondary = { mod ->
              TactileOutlinedButton(onClick = onResetMetalCalibration, modifier = mod, contentPadding = CompactButtonPadding) {
                Text("Reiniciar", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
              }
            },
          )
        } else {
          TactileButton(
            onClick = onCalibrateMetalDetector,
            modifier = Modifier.fillMaxWidth(),
            contentPadding = CompactButtonPadding,
          ) {
            Text("Calibrar 0 µT", maxLines = 1)
          }
        }
      }
    }
  }

  val accelValue =
    if (!sensors.hasAccelerometer) "No incluido"
    else String.format(Locale.getDefault(), "%.2f m/s²", sensors.netVibrationMs2)
  val accelNote =
    if (!sensors.hasAccelerometer) "Sin acelerómetro"
    else if (sensors.netVibrationMs2 < 0.4f) "Quieto • Pico ${String.format(Locale.getDefault(), "%.1f", sensors.peakVibrationMs2)}"
    else "Movimiento • Pico ${String.format(Locale.getDefault(), "%.1f", sensors.peakVibrationMs2)}"
  val lightValue =
    if (!sensors.hasLightSensor) "No incluido" else sensors.lightLux?.let { "${it.toInt()} lux" } ?: "Esperando"
  val lightNote =
    if (!sensors.hasLightSensor) "Sin sensor de luz" else HumanFriendlyLabels.describeLightLevel(sensors.lightLux)
  val baroValue =
    if (!sensors.hasPressureSensor) "No incluido"
    else sensors.pressureHpa?.let { String.format(Locale.getDefault(), "%.0f hPa", it) } ?: "Esperando"
  val baroNote =
    if (!sensors.hasPressureSensor) "No incluido en gama"
    else HumanFriendlyLabels.describeAtmosphericPressure(sensors.pressureHpa, sensors.estimatedBarometricAltitudeM)
  val proxValue =
    when {
      !sensors.hasProximitySensor -> "No incluido"
      "Proximidad" in sensors.unresponsiveSensors -> "Sin respuesta"
      sensors.proximityCm != null -> String.format(Locale.getDefault(), "%.1f cm", sensors.proximityCm)
      else -> "Esperando"
    }
  val proxNote =
    when {
      !sensors.hasProximitySensor -> "No presente en este modelo"
      "Proximidad" in sensors.unresponsiveSensors -> "Pausado por protección"
      sensors.proximityCm != null && sensors.proximityCm < 2f -> "Cubierto"
      sensors.isVirtualProximitySensor -> "Virtual (se activa en llamadas)"
      sensors.proximityCm != null -> "Libre"
      else -> "Acerca tu mano arriba"
    }

  if (isTablet) {
    item(key = "sensors_bento_tablet", contentType = "bento_row") {
      EqualHeightBentoRow {
        BentoGlassTile("Luz", lightValue, lightNote, Modifier.weight(1f))
        BentoGlassTile("Barómetro", baroValue, baroNote, Modifier.weight(1f))
        BentoGlassTile("Vibración", accelValue, accelNote, Modifier.weight(1f))
        BentoGlassTile("Proximidad", proxValue, proxNote, Modifier.weight(1f))
      }
    }
  } else {
    item(key = "sensors_bento_1", contentType = "bento_row") {
      EqualHeightBentoRow {
        BentoGlassTile("Luz", lightValue, lightNote, Modifier.weight(1f))
        BentoGlassTile("Barómetro", baroValue, baroNote, Modifier.weight(1f))
      }
    }
    item(key = "sensors_bento_2", contentType = "bento_row") {
      EqualHeightBentoRow {
        BentoGlassTile("Vibración", accelValue, accelNote, Modifier.weight(1f))
        BentoGlassTile("Proximidad", proxValue, proxNote, Modifier.weight(1f))
      }
    }
  }

  if (sensors.peakVibrationMs2 > 0.5f) {
    item(key = "sensors_reset_vibration", contentType = "action_row") {
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        TactileTextButton(onClick = onResetVibrationPeak) {
          Text("Reiniciar pico (${String.format(LocalLocale.current.platformLocale, "%.1f", sensors.peakVibrationMs2)})")
        }
      }
    }
  }

  item(key = "sensors_compass_and_level_pair", contentType = "adaptive_pair") {
    AdaptiveTwoColumnCardPair(
      isTablet = isTablet,
      first = {
        GlassCard(
          title = "Brújula 3D",
          subtitle = if (sensors.hasCompass) HumanInsightsEngine.describeCompassCalibration(sensors.compassAccuracyLevel) else null,
        ) {
          if (!sensors.hasCompass) {
            MissingHardwareNotice(
              title = "Brújula no incluida",
              explanation = "Tu teléfono no incluye brújula magnética. El GPS exterior igual puede mostrar tu dirección al caminar.",
            )
          } else {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceAround,
            ) {
              CompassDialCanvas(azimuthDegrees = sensors.azimuthDegrees)
              Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(sensors.cardinalDirection, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
                Text(
                  text = String.format(LocalLocale.current.platformLocale, "%.0f°", sensors.azimuthDegrees),
                  style = MaterialTheme.typography.titleLarge,
                  color = MaterialTheme.colorScheme.onSurface,
                )
              }
            }
          }
        }
      },
      second = {
        GlassCard(
          title = "Nivel de Burbuja",
          subtitle = if (sensors.hasAccelerometer && sensors.isSurfaceLevel) "Nivelado" else null,
        ) {
          if (!sensors.hasAccelerometer) {
            MissingHardwareNotice(
              title = "Nivel no disponible",
              explanation = "Sin acelerómetro físico no es posible medir la inclinación de superficies.",
            )
          } else {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
              BubbleLevelCanvas(sensors.pitchDegrees, sensors.rollDegrees, sensors.isSurfaceLevel)
              Spacer(modifier = Modifier.width(16.dp))
              Column(modifier = Modifier.weight(1f)) {
                val locale = LocalLocale.current.platformLocale
                MetricKeyValueRow("Vertical", String.format(locale, "%.1f°", sensors.pitchDegrees))
                MetricKeyValueRow("Lateral", String.format(locale, "%.1f°", sensors.rollDegrees))
              }
            }
          }
        }
      },
    )
  }

  item(key = "sensors_educational_guide", contentType = "guide_card") {
    SensorEducationalGuideAccordion()
  }
}
