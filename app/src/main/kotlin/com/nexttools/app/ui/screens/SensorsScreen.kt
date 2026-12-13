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
import com.nexttools.app.domain.model.GpsWeatherSnapshot
import com.nexttools.app.domain.model.SensorsSnapshot
import com.nexttools.app.ui.components.BubbleLevelCanvas
import com.nexttools.app.ui.components.CompassDialCanvas
import com.nexttools.app.ui.components.MetricKeyValueRow
import com.nexttools.app.ui.components.SectionCard
import com.nexttools.app.ui.theme.NextToolsTheme
import java.util.Locale

/**
 * Pantalla del Módulo 2: Brújula magnética 3D compensada, nivel de precisión, barómetro, GPS GNSS y clima en campo.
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
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    item {
      SectionCard(
        title = "Brújula Magnética 3D Compensada",
        subtitle = "Fusión de vectores gravitacional y geomagnético",
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceAround,
        ) {
          CompassDialCanvas(azimuthDegrees = sensors.azimuthDegrees)
          Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
              text = String.format(Locale.getDefault(), "%.0f° %s", sensors.azimuthDegrees, sensors.cardinalDirection),
              style = MaterialTheme.typography.titleLarge,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.primary,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
              text =
                String.format(
                  Locale.getDefault(),
                  "Campo: %.1f µT",
                  sensors.magneticFieldMicroTesla,
                ),
              style = MaterialTheme.typography.bodyMedium,
            )
            Text(
              text =
                if (sensors.hasCompass) "Sensor magnético activo" else "Sin magnetómetro físico",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }

    item {
      SectionCard(
        title = "Nivel de Superficie y Vibración",
        subtitle = "Inclinómetro de doble eje y fuerzas G dinámicas",
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          BubbleLevelCanvas(
            pitchDegrees = sensors.pitchDegrees,
            rollDegrees = sensors.rollDegrees,
            isLevel = sensors.isSurfaceLevel,
          )
          Spacer(modifier = Modifier.width(16.dp))
          Column(modifier = Modifier.weight(1f)) {
            MetricKeyValueRow(
              "Estado",
              if (sensors.isSurfaceLevel) "NIVELADO (<1.5°)" else "Inclinado",
            )
            MetricKeyValueRow(
              "Cabeceo (Pitch)",
              String.format(Locale.getDefault(), "%.1f°", sensors.pitchDegrees),
            )
            MetricKeyValueRow(
              "Alabeo (Roll)",
              String.format(Locale.getDefault(), "%.1f°", sensors.rollDegrees),
            )
            MetricKeyValueRow(
              "Vibración / Pico",
              String.format(
                Locale.getDefault(),
                "%.2f / %.2f m/s²",
                sensors.netVibrationMs2,
                sensors.peakVibrationMs2,
              ),
            )
          }
        }
      }
    }

    item {
      SectionCard(
        title = "Radar GPS GNSS y Clima Hiperlocal",
        subtitle = "Navegación satelital + consulta HTTPS Open-Meteo",
      ) {
        if (!gps.hasLocationPermission) {
          Text(
            text = "Concede acceso a la ubicación para activar coordenadas GPS reales, satélites GNSS y clima hiperlocal.",
            style = MaterialTheme.typography.bodyMedium,
          )
          Spacer(modifier = Modifier.height(10.dp))
          Button(onClick = onRequestLocationPermission, modifier = Modifier.fillMaxWidth()) {
            Text("Activar Permiso de Radar GPS")
          }
        } else {
          MetricKeyValueRow(
            "Proveedor GPS",
            if (gps.isGpsProviderEnabled) "Habilitado" else "Desactivado en Ajustes",
          )
          MetricKeyValueRow(
            "Latitud / Longitud",
            if (gps.latitude != null && gps.longitude != null) {
              String.format(Locale.US, "%.5f, %.5f", gps.latitude, gps.longitude)
            } else {
              "Buscando señal satelital..."
            },
          )
          MetricKeyValueRow(
            "Altitud GPS / Velocidad",
            String.format(
              Locale.getDefault(),
              "%.1f m | %.1f km/h",
              gps.altitudeMeters ?: 0.0,
              gps.speedKmh,
            ),
          )
          MetricKeyValueRow(
            "Satélites GNSS (Usados / Visibles)",
            "${gps.fixedSatellites} / ${gps.visibleSatellites}",
          )
          if (gps.accuracyMeters != null) {
            MetricKeyValueRow(
              "Margen de Precisión",
              String.format(Locale.getDefault(), "±%.1f m", gps.accuracyMeters),
            )
          }

          if (gps.weatherSummary != null) {
            Spacer(modifier = Modifier.height(8.dp))
            MetricKeyValueRow("Clima en tu Posición", gps.weatherSummary)
            if (gps.weatherTempCelsius != null) {
              MetricKeyValueRow(
                "Temperatura / Viento Exterior",
                String.format(
                  Locale.getDefault(),
                  "%.1f °C | %.1f km/h",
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
              Text(if (gps.isFetchingWeather) "Consultando..." else "Clima por Red")
            }
            Button(
              onClick = onSaveWaypointClick,
              modifier = Modifier.weight(1f),
            ) {
              Text("Guardar Punto")
            }
          }
        }
      }
    }

    item {
      SectionCard(
        title = "Sensores Ambientales e Inventario",
        subtitle = "${sensors.detectedSensorsCount} sensores físicos detectados en placa",
      ) {
        MetricKeyValueRow(
          "Barómetro / Altitud Est.",
          if (sensors.pressureHpa != null) {
            String.format(
              Locale.getDefault(),
              "%.1f hPa (≈ %.0f m)",
              sensors.pressureHpa,
              sensors.estimatedBarometricAltitudeM ?: 0f,
            )
          } else {
            "No integrado en este modelo"
          },
        )
        MetricKeyValueRow(
          "Luminosidad Ambiental",
          sensors.lightLux?.let { String.format(Locale.getDefault(), "%.0f lux", it) }
            ?: "No disponible",
        )
        MetricKeyValueRow(
          "Proximidad",
          sensors.proximityCm?.let { String.format(Locale.getDefault(), "%.1f cm", it) }
            ?: "No disponible",
        )

        if (sensors.sensorNamesSummary.isNotEmpty()) {
          Spacer(modifier = Modifier.height(8.dp))
          Text(
            text = "Chips detectados (primeros ${sensors.sensorNamesSummary.size}):",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
          )
          sensors.sensorNamesSummary.forEach { name ->
            Text(
              text = "• $name",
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
    SensorsScreen(
      sensors =
        SensorsSnapshot(
          hasCompass = true,
          azimuthDegrees = 42f,
          cardinalDirection = "NE",
          pitchDegrees = 0.8f,
          rollDegrees = -0.5f,
          isSurfaceLevel = true,
          magneticFieldMicroTesla = 46.2f,
          pressureHpa = 1012.4f,
          estimatedBarometricAltitudeM = 12f,
          lightLux = 340f,
          detectedSensorsCount = 24,
        ),
      gps =
        GpsWeatherSnapshot(
          hasLocationPermission = true,
          isGpsProviderEnabled = true,
          latitude = 4.7110,
          longitude = -74.0721,
          altitudeMeters = 2600.0,
          fixedSatellites = 14,
          visibleSatellites = 26,
        ),
      onRequestLocationPermission = {},
      onFetchWeatherClick = {},
      onSaveWaypointClick = {},
    )
  }
}
