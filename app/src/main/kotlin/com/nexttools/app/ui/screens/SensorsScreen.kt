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
import com.nexttools.app.ui.components.BubbleLevelCanvas
import com.nexttools.app.ui.components.CompassDialCanvas
import com.nexttools.app.ui.components.ExpandableTechnicalSection
import com.nexttools.app.ui.components.GlassCard
import com.nexttools.app.ui.components.LiquidGlassBackground
import com.nexttools.app.ui.components.MetricKeyValueRow
import com.nexttools.app.ui.components.ToolHintPill
import com.nexttools.app.ui.theme.NextToolsTheme
import java.util.Locale

/**
 * Pestaña 2 (Herramientas): Acciones físicas reales sobre el hardware (Linterna LED y Limpiador
 * Acústico de Altavoz 165 Hz) + Brújula con puntos N/E/S/O, Nivel y Detector explicados claramente.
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
  AdaptiveScreenContainer(modifier = modifier) { _ ->
    LazyColumn(
      modifier = Modifier.fillMaxSize(),
      contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      // 1. Acciones Físicas Directas sobre el Teléfono
      item {
        GlassCard(
          title = "Acciones Físicas Rápidas",
          subtitle = "Herramientas que actúan directamente sobre el hardware de tu equipo",
        ) {
          ToolHintPill(
            text = "El limpiador de altavoz emite pulsos sonoros reales de 165 Hz (como en HyperOS) que hacen vibrar la rejilla para expulsar gotas de agua o polvo."
          )
          Spacer(modifier = Modifier.height(12.dp))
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
                Text("Encender Linterna")
              }
            }

            if (governance.isSpeakerCleaning) {
              Button(onClick = onToggleSpeakerCleaner, modifier = Modifier.weight(1f)) {
                Text("Detener 165 Hz")
              }
            } else {
              FilledTonalButton(onClick = onToggleSpeakerCleaner, modifier = Modifier.weight(1f)) {
                Text("Limpiar Altavoz")
              }
            }
          }
        }
      }

      // 2. Brújula 3D con N, E, S, O visibles y estado de calibración
      item {
        GlassCard(
          title = "Brújula Magnética 3D",
          subtitle = HumanInsightsEngine.describeCompassCalibration(sensors.compassAccuracyLevel),
        ) {
          ToolHintPill(
            text = "Cómo leerla: la aguja roja y la letra N roja señalan el Norte real. Gira sobre ti mismo hasta alinear la N roja con la marca fija de arriba."
          )
          Spacer(modifier = Modifier.height(12.dp))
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
              Spacer(modifier = Modifier.height(6.dp))
              Text(
                text = if (sensors.hasCompass) "Compensación 3D activa" else "Sin magnetómetro",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      }

      // 3. Nivel de Burbuja explicado
      item {
        GlassCard(
          title = "Nivel de Burbuja (Mesas y Cuadros)",
          subtitle = HumanInsightsEngine.describeSurfaceLevel(sensors),
        ) {
          ToolHintPill(
            text = "¿Para qué sirve? Apoya el teléfono sobre una repisa, lavadora o marco de cuadro: cuando la burbuja entre al círculo central y se ponga verde, está 100% recto."
          )
          Spacer(modifier = Modifier.height(12.dp))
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
              Text(
                text = if (sensors.isSurfaceLevel) "¡Totalmente plano (0°)!" else "Inclinado",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color =
                  if (sensors.isSurfaceLevel) MaterialTheme.colorScheme.primary
                  else MaterialTheme.colorScheme.onSurface,
              )
              Spacer(modifier = Modifier.height(6.dp))
              MetricKeyValueRow(
                "Inclinación vertical",
                String.format(Locale.getDefault(), "%.1f°", sensors.pitchDegrees),
              )
              MetricKeyValueRow(
                "Inclinación lateral",
                String.format(Locale.getDefault(), "%.1f°", sensors.rollDegrees),
              )
            }
          }
        }
      }

      // 4. Detector de Metales / Cables en Pared y Luz
      item {
        GlassCard(
          title = "Detector de Metales en Pared y Luz",
          subtitle = "Usa el sensor magnético interno para hallar hierro, imanes o tuberías",
        ) {
          ToolHintPill(
            text = "¿Para qué sirve? Desliza la parte trasera del teléfono por una pared antes de taladrar: si pasa cerca de una viga metálica, tornillo o imán, la lectura subirá."
          )
          Spacer(modifier = Modifier.height(10.dp))
          MetricKeyValueRow(
            "Lectura del detector",
            HumanInsightsEngine.describeMagneticDetector(sensors.magneticFieldMicroTesla),
          )
          MetricKeyValueRow(
            "Iluminación del lugar",
            HumanInsightsEngine.describeAmbientLight(sensors.lightLux),
          )
          if (sensors.pressureHpa != null) {
            MetricKeyValueRow(
              "Altitud barométrica",
              String.format(
                Locale.getDefault(),
                "≈ %.0f metros",
                sensors.estimatedBarometricAltitudeM ?: 0f,
              ),
            )
          }
        }
      }

      // 5. Ubicación GPS y Clima Exterior
      item {
        GlassCard(
          title = "Ubicación GPS y Clima Local",
          subtitle = "Datos satelitales directos y clima cifrado sin publicidad",
        ) {
          if (!gps.hasLocationPermission) {
            Text(
              text = "Permite el acceso a ubicación únicamente si deseas consultar tu altitud satelital, velocidad de viaje y el clima actual de tu zona.",
              style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(modifier = Modifier.height(10.dp))
            Button(onClick = onRequestLocationPermission, modifier = Modifier.fillMaxWidth()) {
              Text("Activar Ubicación GPS")
            }
          } else {
            MetricKeyValueRow(
              "Señal satelital",
              when {
                !gps.isGpsProviderEnabled -> "Desactivada en ajustes del sistema"
                gps.latitude != null -> "Conectado (${gps.fixedSatellites} satélites activos)"
                else -> "Buscando señal satelital..."
              },
            )
            if (gps.latitude != null && gps.longitude != null) {
              MetricKeyValueRow(
                "Velocidad actual",
                String.format(Locale.getDefault(), "%.1f km/h", gps.speedKmh),
              )
              MetricKeyValueRow(
                "Altitud sobre el mar",
                String.format(Locale.getDefault(), "%.0f metros", gps.altitudeMeters ?: 0.0),
              )
            }
            if (gps.weatherSummary != null) {
              MetricKeyValueRow("Clima actual", gps.weatherSummary)
              if (gps.weatherTempCelsius != null) {
                MetricKeyValueRow(
                  "Temperatura exterior",
                  String.format(
                    Locale.getDefault(),
                    "%.1f °C • Viento %.0f km/h",
                    gps.weatherTempCelsius,
                    gps.weatherWindKmh ?: 0.0,
                  ),
                )
              }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              FilledTonalButton(
                onClick = onFetchWeatherClick,
                enabled = !gps.isFetchingWeather && gps.latitude != null,
                modifier = Modifier.weight(1f),
              ) {
                Text(if (gps.isFetchingWeather) "Consultando..." else "Ver Clima Aquí")
              }
              Button(onClick = onSaveWaypointClick, modifier = Modifier.weight(1f)) {
                Text("Guardar Lugar")
              }
            }
          }

          Spacer(modifier = Modifier.height(12.dp))
          ExpandableTechnicalSection(
            toggleTitle = "Ver datos crudos de sensores (${sensors.detectedSensorsCount} chips)"
          ) {
            MetricKeyValueRow(
              "Campo Magnético Exacto",
              String.format(Locale.getDefault(), "%.1f µT", sensors.magneticFieldMicroTesla),
            )
            MetricKeyValueRow(
              "Vibración Neta / Pico",
              String.format(
                Locale.getDefault(),
                "%.2f / %.2f m/s²",
                sensors.netVibrationMs2,
                sensors.peakVibrationMs2,
              ),
            )
            if (sensors.pressureHpa != null) {
              MetricKeyValueRow(
                "Presión Atmosférica",
                String.format(Locale.getDefault(), "%.1f hPa", sensors.pressureHpa),
              )
            }
            if (gps.latitude != null && gps.longitude != null) {
              MetricKeyValueRow(
                "Coordenadas GPS",
                String.format(Locale.US, "%.5f, %.5f", gps.latitude, gps.longitude),
              )
            }
            sensors.sensorNamesSummary.take(8).forEach { chip ->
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
