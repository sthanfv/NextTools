package com.nexttools.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nexttools.app.domain.model.GpsWeatherSnapshot
import com.nexttools.app.domain.model.SensorsSnapshot
import com.nexttools.app.ui.components.BentoGlassTile
import com.nexttools.app.ui.components.EqualHeightBentoRow
import com.nexttools.app.ui.components.ExpandableTechnicalSection
import com.nexttools.app.ui.components.GlassCard
import com.nexttools.app.ui.components.MetricKeyValueRow
import java.util.Locale

/**
 * Sub-pestaña GPS GNSS, Telemetría Satelital en Bento 2x2 e Inventario Deduplicado de Chips Físicos
 * siguiendo UI_DESIGN_STANDARDS.md (cero zonas vacías).
 */
internal fun LazyListScope.sensorsGpsTabItems(
  context: Context,
  isTablet: Boolean,
  sensors: SensorsSnapshot,
  gps: GpsWeatherSnapshot,
  offlineModeEnabled: Boolean,
  onRequestLocationPermission: () -> Unit,
  onFetchWeatherClick: () -> Unit,
  onSaveWaypointClick: () -> Unit,
  onNotifyMessage: (String) -> Unit,
) {
  val lat = gps.latitude
  val lon = gps.longitude

  item {
    GlassCard(
      title = "Posicionamiento GNSS y Clima",
      subtitle =
        if (offlineModeEnabled) "Modo Offline activo: recepción satelital activa sin tráfico externo"
        else "Coordenadas precisas, clima hiperlocal y navegación directa",
    ) {
      if (!gps.hasLocationPermission) {
        Button(onClick = onRequestLocationPermission, modifier = Modifier.fillMaxWidth()) {
          Text("Permitir Ubicación Satelital GPS")
        }
      } else {
        val fixSource =
          when {
            lat == null -> "Buscando señal satelital..."
            gps.fixedSatellites > 0 -> "Fijación Satelital GNSS (${gps.fixedSatellites} sat.)"
            else -> "Ubicación Asistida (Wi-Fi / Red en interior)"
          }
        MetricKeyValueRow("Fuente de posición", fixSource)
        if (lat != null && lon != null) {
          MetricKeyValueRow("Latitud / Longitud", String.format(Locale.US, "%.5f, %.5f", lat, lon))
        }
        if (gps.weatherSummary != null) {
          val windTxt = gps.weatherWindKmh?.let { String.format(Locale.getDefault(), " • Viento %.0f km/h", it) }.orEmpty()
          MetricKeyValueRow(
            "Clima actual",
            "${gps.weatherSummary} (${String.format(Locale.getDefault(), "%.1f °C", gps.weatherTempCelsius ?: 0.0)})$windTxt",
          )
        }

        Spacer(modifier = Modifier.height(10.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          FilledTonalButton(
            onClick = onFetchWeatherClick,
            enabled = !gps.isFetchingWeather && lat != null && !offlineModeEnabled,
            modifier = Modifier.weight(1f),
          ) {
            Text(if (offlineModeEnabled) "Offline" else if (gps.isFetchingWeather) "Consultando..." else "Clima")
          }
          Button(onClick = onSaveWaypointClick, modifier = Modifier.weight(1f)) {
            Text("Guardar Punto")
          }
        }

        if (lat != null && lon != null) {
          Spacer(modifier = Modifier.height(8.dp))
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
              onClick = {
                val coords = String.format(Locale.US, "%.6f, %.6f", lat, lon)
                runCatching {
                  val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                  cb.setPrimaryClip(ClipData.newPlainText("Coordenadas GPS", coords))
                  onNotifyMessage("Coordenadas copiadas: $coords")
                }
              },
              modifier = Modifier.weight(1f),
            ) {
              Text("Copiar Coords")
            }
            OutlinedButton(
              onClick = {
                val geoUri =
                  Uri.parse(String.format(Locale.US, "geo:%.6f,%.6f?q=%.6f,%.6f(Mi%%20Ubicacion)", lat, lon, lat, lon))
                val intent = Intent(Intent.ACTION_VIEW, geoUri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { context.startActivity(intent) }.onFailure {
                  onNotifyMessage("No se encontró una aplicación de mapas instalada.")
                }
              },
              modifier = Modifier.weight(1f),
            ) {
              Text("Abrir en Mapas")
            }
          }
        }
      }
    }
  }

  val satMain = "${gps.fixedSatellites} / ${gps.visibleSatellites}"
  val satNote = if (gps.visibleSatellites > 0) "Fijados / En cielo" else "Cielo despejado mejora GNSS"
  val accMain = gps.accuracyMeters?.let { "±${it.toInt()} m" } ?: "—"
  val accNote = if ((gps.accuracyMeters ?: 999f) <= 15f) "Alta precisión exterior" else "Radio estimado actual"
  val altMain =
    gps.altitudeMeters?.let { "${it.toInt()} m" }
      ?: sensors.estimatedBarometricAltitudeM?.let { "${it.toInt()} m" }
      ?: "—"
  val altNote = String.format(Locale.getDefault(), "%.0f km/h • Rumbo %s", gps.speedKmh, sensors.cardinalDirection)
  val weatherMain =
    gps.weatherTempCelsius?.let { String.format(Locale.getDefault(), "%.1f °C", it) } ?: "Manual"
  val weatherNote = gps.weatherSummary ?: "Cero consultas automáticas"

  if (isTablet) {
    item {
      EqualHeightBentoRow {
        BentoGlassTile("Satélites GNSS", satMain, satNote, Modifier.weight(1f))
        BentoGlassTile("Precisión", accMain, accNote, Modifier.weight(1f))
        BentoGlassTile("Altitud / Rumbo", altMain, altNote, Modifier.weight(1f))
        BentoGlassTile("Clima Local", weatherMain, weatherNote, Modifier.weight(1f))
      }
    }
  } else {
    item {
      EqualHeightBentoRow {
        BentoGlassTile("Satélites GNSS", satMain, satNote, Modifier.weight(1f))
        BentoGlassTile("Precisión", accMain, accNote, Modifier.weight(1f))
      }
    }
    item {
      EqualHeightBentoRow {
        BentoGlassTile("Altitud y Rumbo", altMain, altNote, Modifier.weight(1f))
        BentoGlassTile("Clima Local", weatherMain, weatherNote, Modifier.weight(1f))
      }
    }
  }

  item {
    GlassCard(
      title = "Hardware Sensorial (${sensors.detectedSensorsCount} registros)",
      subtitle = "Chips físicos únicos integrados en la placa base",
    ) {
      sensors.sensorNamesSummary.take(5).forEach { chip ->
        Text(
          text = "• $chip",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurface,
        )
      }
      if (sensors.sensorNamesSummary.size > 5) {
        Spacer(modifier = Modifier.height(8.dp))
        ExpandableTechnicalSection(
          toggleTitle = "Ver los ${sensors.sensorNamesSummary.size - 5} chips restantes"
        ) {
          sensors.sensorNamesSummary.drop(5).forEach { chip ->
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
