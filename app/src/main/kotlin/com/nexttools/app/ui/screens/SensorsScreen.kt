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
import com.nexttools.app.domain.model.GpsWeatherSnapshot
import com.nexttools.app.domain.model.SensorsSnapshot
import com.nexttools.app.ui.components.BubbleLevelCanvas
import com.nexttools.app.ui.components.CompassDialCanvas
import com.nexttools.app.ui.components.ExpandableTechnicalSection
import com.nexttools.app.ui.components.GlassCard
import com.nexttools.app.ui.components.LiquidGlassBackground
import com.nexttools.app.ui.components.MetricKeyValueRow
import com.nexttools.app.ui.theme.NextToolsTheme
import java.util.Locale

/**
 * Pestaña 2 (Herramientas): Utilidades prácticas de bolsillo (Brújula, Nivelar muebles/cuadros,
 * Detector de metales/cables, Clima y Ubicación GPS) con lenguaje cercano.
 */
@Composable
fun SensorsScreen(
  sensors: SensorsSnapshot,
  gps: GpsWeatherSnapshot,
  onRequestLocationPermission: () -> Unit,
  onFetchWeatherClick: () -> Unit,
  onSaveWaypointClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  LazyColumn(
    modifier = modifier.fillMaxSize(),
    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    // 1. Brújula y Detector de Metales Cercanos
    item {
      GlassCard(
        title = "Brújula de Orientación",
        subtitle = "Funciona incluso si sostienes el teléfono inclinado en la mano",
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
              fontWeight = FontWeight.ExtraBold,
              color = MaterialTheme.colorScheme.primary,
            )
            Text(
              text = String.format(Locale.getDefault(), "%.0f°", sensors.azimuthDegrees),
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.SemiBold,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
              text = if (sensors.hasCompass) "Lista y calibrada" else "Sin brújula en este equipo",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }

    // 2. Nivel de Burbuja para el hogar
    item {
      GlassCard(
        title = "Nivelar Mesa o Cuadro",
        subtitle = HumanInsightsEngine.describeSurfaceLevel(sensors),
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
            Text(
              text = if (sensors.isSurfaceLevel) "¡Está recto!" else "Ajustando inclinación...",
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.Bold,
              color =
                if (sensors.isSurfaceLevel) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurface,
            )
            Spacer(modifier = Modifier.height(6.dp))
            MetricKeyValueRow(
              "Adelante / Atrás",
              String.format(Locale.getDefault(), "%.1f°", sensors.pitchDegrees),
            )
            MetricKeyValueRow(
              "Izquierda / Derecha",
              String.format(Locale.getDefault(), "%.1f°", sensors.rollDegrees),
            )
          }
        }
      }
    }

    // 3. Detector de Metales / Imanes y Ambiente
    item {
      GlassCard(
        title = "Detector de Metales y Ambiente",
        subtitle = "Acerca la parte trasera del teléfono a una pared o superficie",
      ) {
        MetricKeyValueRow(
          "Detector magnético",
          HumanInsightsEngine.describeMagneticDetector(sensors.magneticFieldMicroTesla),
        )
        MetricKeyValueRow(
          "Luz a tu alrededor",
          HumanInsightsEngine.describeAmbientLight(sensors.lightLux),
        )
        if (sensors.pressureHpa != null) {
          MetricKeyValueRow(
            "Altitud estimada por aire",
            String.format(Locale.getDefault(), "≈ %.0f metros", sensors.estimatedBarometricAltitudeM ?: 0f),
          )
        }
      }
    }

    // 4. Mi Ubicación GPS y Clima Exterior
    item {
      GlassCard(
        title = "Mi Ubicación y Clima Actual",
        subtitle = "Consulta satelital y pronóstico local sin rastreo publicitario",
      ) {
        if (!gps.hasLocationPermission) {
          Text(
            text = "Activa el permiso de ubicación si quieres ver tu altitud, velocidad en ruta y el clima exacto donde estás parado.",
            style = MaterialTheme.typography.bodyMedium,
          )
          Spacer(modifier = Modifier.height(10.dp))
          Button(onClick = onRequestLocationPermission, modifier = Modifier.fillMaxWidth()) {
            Text("Permitir Ubicación GPS")
          }
        } else {
          MetricKeyValueRow(
            "Estado de señal GPS",
            when {
              !gps.isGpsProviderEnabled -> "Ubicación apagada en tu teléfono"
              gps.latitude != null -> "Ubicación encontrada (${gps.fixedSatellites} satélites)"
              else -> "Buscando cielo despejado..."
            },
          )
          if (gps.latitude != null && gps.longitude != null) {
            MetricKeyValueRow(
              "Velocidad de movimiento",
              String.format(Locale.getDefault(), "%.1f km/h", gps.speedKmh),
            )
            MetricKeyValueRow(
              "Altura sobre el mar",
              String.format(Locale.getDefault(), "%.0f metros", gps.altitudeMeters ?: 0.0),
            )
          }

          if (gps.weatherSummary != null) {
            Spacer(modifier = Modifier.height(6.dp))
            MetricKeyValueRow("Clima afuera", gps.weatherSummary)
            if (gps.weatherTempCelsius != null) {
              MetricKeyValueRow(
                "Temperatura y viento",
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
              Text(if (gps.isFetchingWeather) "Buscando..." else "Ver Clima Aquí")
            }
            Button(
              onClick = onSaveWaypointClick,
              modifier = Modifier.weight(1f),
            ) {
              Text("Guardar Lugar")
            }
          }
        }

        Spacer(modifier = Modifier.height(12.dp))
        ExpandableTechnicalSection(
          toggleTitle = "Ver lecturas científicas (${sensors.detectedSensorsCount} sensores en placa)"
        ) {
          MetricKeyValueRow(
            "Intensidad Magnética",
            String.format(Locale.getDefault(), "%.1f µT", sensors.magneticFieldMicroTesla),
          )
          MetricKeyValueRow(
            "Vibración / Pico G",
            String.format(
              Locale.getDefault(),
              "%.2f / %.2f m/s²",
              sensors.netVibrationMs2,
              sensors.peakVibrationMs2,
            ),
          )
          if (sensors.pressureHpa != null) {
            MetricKeyValueRow(
              "Presión Barométrica",
              String.format(Locale.getDefault(), "%.1f hPa", sensors.pressureHpa),
            )
          }
          if (gps.latitude != null && gps.longitude != null) {
            MetricKeyValueRow(
              "Coordenadas Exactas",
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

@Preview(showBackground = true)
@Composable
private fun SensorsScreenPreview() {
  NextToolsTheme(dynamicColor = false) {
    LiquidGlassBackground {
      SensorsScreen(
        sensors =
          SensorsSnapshot(
            hasCompass = true,
            azimuthDegrees = 45f,
            cardinalDirection = "NE",
            isSurfaceLevel = true,
            magneticFieldMicroTesla = 46f,
            lightLux = 280f,
            detectedSensorsCount = 24,
          ),
        gps = GpsWeatherSnapshot(hasLocationPermission = false),
        onRequestLocationPermission = {},
        onFetchWeatherClick = {},
        onSaveWaypointClick = {},
      )
    }
  }
}
