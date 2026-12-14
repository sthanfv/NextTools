package com.nexttools.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nexttools.app.domain.insights.HumanInsightsEngine
import com.nexttools.app.domain.model.GovernanceStatus
import com.nexttools.app.domain.model.GpsWeatherSnapshot
import com.nexttools.app.domain.model.SensorsSnapshot
import com.nexttools.app.ui.components.AdaptiveScreenContainer
import com.nexttools.app.ui.components.BentoGlassTile
import com.nexttools.app.ui.components.BubbleLevelCanvas
import com.nexttools.app.ui.components.CompassDialCanvas
import com.nexttools.app.ui.components.EqualHeightBentoRow
import com.nexttools.app.ui.components.ExpandableTechnicalSection
import com.nexttools.app.ui.components.GlassCard
import com.nexttools.app.ui.components.LiquidGlassBackground
import com.nexttools.app.ui.components.MetricKeyValueRow
import com.nexttools.app.ui.theme.NextToolsTheme
import java.util.Locale

/**
 * Pestaña 2 (Herramientas): Diseño limpio sin párrafos largos, con acciones físicas directas
 * (Linterna + Altavoz 165 Hz audible), tarjetas Bento visibles para Acelerómetro, Luz,
 * Detector Magnético y Presión, más Brújula N/E/S/O, Nivel y GPS.
 */
@Composable
fun SensorsScreen(
  sensors: SensorsSnapshot,
  gps: GpsWeatherSnapshot,
  governance: GovernanceStatus,
  onToggleFlashlight: () -> Unit,
  onToggleSpeakerCleaner: () -> Unit,
  onRequestLocationPermission: () -> Unit,
  onFetchWeatherClick: () -> Unit,
  onSaveWaypointClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  AdaptiveScreenContainer(modifier = modifier) { isTablet ->
    LazyColumn(
      modifier = Modifier.fillMaxSize(),
      contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      // 1. Acciones Físicas Rápidas (1 toque, sin muros de texto)
      item {
        GlassCard(
          title = "Utilidades Físicas",
          subtitle = "Control directo de flash LED y expulsión sonora de agua/polvo",
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            if (governance.isTorchOn) {
              Button(onClick = onToggleFlashlight, modifier = Modifier.weight(1f)) {
                Text("Apagar Linterna")
              }
            } else {
              FilledTonalButton(onClick = onToggleFlashlight, modifier = Modifier.weight(1f)) {
                Text("Linterna LED")
              }
            }

            if (governance.isSpeakerCleaning) {
              Button(onClick = onToggleSpeakerCleaner, modifier = Modifier.weight(1f)) {
                Text("Detener Sonido")
              }
            } else {
              FilledTonalButton(onClick = onToggleSpeakerCleaner, modifier = Modifier.weight(1f)) {
                Text("Limpiar Altavoz")
              }
            }
          }
        }
      }

      // 2. Sensores Físicos Visibles al Instante (Acelerómetro, Luz, Magnetómetro, Proximidad/Barómetro)
      val accelValue = String.format(Locale.getDefault(), "%.2f m/s²", sensors.netVibrationMs2)
      val accelNote =
        when {
          sensors.netVibrationMs2 < 0.4f -> "En reposo (Pico ${String.format(Locale.getDefault(), "%.1f", sensors.peakVibrationMs2)})"
          sensors.netVibrationMs2 < 2.5f -> "Movimiento suave"
          else -> "Agitación / fuerza activa"
        }

      val lightValue =
        sensors.lightLux?.let { "${it.toInt()} lux" } ?: "Sin sensor"
      val lightNote =
        when {
          sensors.lightLux == null -> "No disponible"
          sensors.lightLux < 30f -> "Ambiente oscuro"
          sensors.lightLux < 400f -> "Luz interior normal"
          else -> "Luz intensa / día"
        }

      val magValue = String.format(Locale.getDefault(), "%.0f µT", sensors.magneticFieldMicroTesla)
      val magNote =
        when {
          sensors.magneticFieldMicroTesla < 68f -> "Sin metales cerca"
          sensors.magneticFieldMicroTesla < 130f -> "¡Metal o cable cerca!"
          else -> "¡Imán fuerte detectado!"
        }

      val envValue =
        when {
          sensors.pressureHpa != null ->
            String.format(Locale.getDefault(), "%.0f hPa", sensors.pressureHpa)
          sensors.proximityCm != null ->
            String.format(Locale.getDefault(), "%.0f cm", sensors.proximityCm)
          else -> "${sensors.detectedSensorsCount} chips"
        }
      val envNote =
        when {
          sensors.estimatedBarometricAltitudeM != null ->
            String.format(Locale.getDefault(), "Altitud ≈ %.0f m", sensors.estimatedBarometricAltitudeM)
          sensors.proximityCm != null ->
            if (sensors.proximityCm < 2f) "Objeto pegado arriba" else "Sensor frontal libre"
          else -> "Sensores activos"
        }

      if (isTablet) {
        item {
          EqualHeightBentoRow {
            BentoGlassTile("Acelerómetro", accelValue, accelNote, Modifier.weight(1f))
            BentoGlassTile("Sensor de Luz", lightValue, lightNote, Modifier.weight(1f))
            BentoGlassTile("Detector Metal", magValue, magNote, Modifier.weight(1f))
            BentoGlassTile("Proximidad / Aire", envValue, envNote, Modifier.weight(1f))
          }
        }
      } else {
        item {
          EqualHeightBentoRow {
            BentoGlassTile("Acelerómetro", accelValue, accelNote, Modifier.weight(1f))
            BentoGlassTile("Sensor de Luz", lightValue, lightNote, Modifier.weight(1f))
          }
        }
        item {
          EqualHeightBentoRow {
            BentoGlassTile("Detector Metal", magValue, magNote, Modifier.weight(1f))
            BentoGlassTile("Proximidad / Aire", envValue, envNote, Modifier.weight(1f))
          }
        }
      }

      // 3. Brújula 3D con N · E · S · O claros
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

      // 4. Nivel de Burbuja Compacto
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
              MetricKeyValueRow(
                "Vertical (Pitch)",
                String.format(Locale.getDefault(), "%.1f°", sensors.pitchDegrees),
              )
              MetricKeyValueRow(
                "Lateral (Roll)",
                String.format(Locale.getDefault(), "%.1f°", sensors.rollDegrees),
              )
            }
          }
        }
      }

      // 5. GPS y Clima Compacto
      item {
        GlassCard(title = "GPS y Clima Exterior") {
          if (!gps.hasLocationPermission) {
            Button(onClick = onRequestLocationPermission, modifier = Modifier.fillMaxWidth()) {
              Text("Activar GPS y Clima")
            }
          } else {
            MetricKeyValueRow(
              "Estado GPS",
              if (gps.latitude != null) "${gps.fixedSatellites} satélites • ${String.format(Locale.getDefault(), "%.0f km/h", gps.speedKmh)}"
              else "Buscando satélites...",
            )
            if (gps.weatherSummary != null) {
              MetricKeyValueRow(
                "Clima local",
                "${gps.weatherSummary} (${String.format(Locale.getDefault(), "%.1f °C", gps.weatherTempCelsius ?: 0.0)})",
              )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              FilledTonalButton(
                onClick = onFetchWeatherClick,
                enabled = !gps.isFetchingWeather && gps.latitude != null,
                modifier = Modifier.weight(1f),
              ) {
                Text(if (gps.isFetchingWeather) "Consultando..." else "Clima")
              }
              Button(onClick = onSaveWaypointClick, modifier = Modifier.weight(1f)) {
                Text("Guardar GPS")
              }
            }
          }

          Spacer(modifier = Modifier.height(10.dp))
          ExpandableTechnicalSection(
            toggleTitle = "Lista de chips físicos (${sensors.detectedSensorsCount} sensores)"
          ) {
            sensors.sensorNamesSummary.forEach { chip ->
              Text(
                text = "• $chip",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      }
    }
  }
}

@Preview(showBackground = true)
@Composable
private fun SensorsScreenPreview() {
  NextToolsTheme(dynamicColor = false) {
    LiquidGlassBackground {
      SensorsScreen(
        sensors =
          SensorsSnapshot(
            hasCompass = true,
            azimuthDegrees = 18f,
            cardinalDirection = "N",
            isSurfaceLevel = true,
            magneticFieldMicroTesla = 47f,
            lightLux = 250f,
            proximityCm = 5f,
            detectedSensorsCount = 24,
          ),
        gps = GpsWeatherSnapshot(hasLocationPermission = false),
        governance = GovernanceStatus(hasFlashlightHardware = true),
        onToggleFlashlight = {},
        onToggleSpeakerCleaner = {},
        onRequestLocationPermission = {},
        onFetchWeatherClick = {},
        onSaveWaypointClick = {},
      )
    }
  }
}
