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
import com.nexttools.app.ui.components.ExpandableTechnicalSection
import com.nexttools.app.ui.components.GlassCard
import com.nexttools.app.ui.components.MetricKeyValueRow
import java.util.Locale

/**
 * Sub-pestaña GPS GNSS, Clima Hiperlocal e inventario de chips físicos.
 */
internal fun LazyListScope.sensorsGpsTabItems(
  context: Context,
  sensors: SensorsSnapshot,
  gps: GpsWeatherSnapshot,
  offlineModeEnabled: Boolean,
  onRequestLocationPermission: () -> Unit,
  onFetchWeatherClick: () -> Unit,
  onSaveWaypointClick: () -> Unit,
  onNotifyMessage: (String) -> Unit,
) {
  item {
    GlassCard(
      title = "GPS GNSS y Clima Hiperlocal",
      subtitle =
        if (offlineModeEnabled) "Modo 100 % Offline activo: GPS funciona sin conexión; clima bloqueado"
        else "Coordenadas satelitales en vivo, copiar y abrir en mapas",
    ) {
      if (!gps.hasLocationPermission) {
        Button(onClick = onRequestLocationPermission, modifier = Modifier.fillMaxWidth()) {
          Text("Activar GPS y Clima")
        }
      } else {
        val lat = gps.latitude
        val lon = gps.longitude
        MetricKeyValueRow(
          "Estado GPS",
          if (lat != null) {
            "${gps.fixedSatellites} satélites • ${String.format(Locale.getDefault(), "%.0f km/h", gps.speedKmh)}"
          } else {
            "Buscando satélites..."
          },
        )
        if (lat != null && lon != null) {
          val coordsText = String.format(Locale.US, "%.5f, %.5f", lat, lon)
          val accText = gps.accuracyMeters?.let { String.format(Locale.getDefault(), " (±%.0f m)", it) }.orEmpty()
          MetricKeyValueRow("Coordenadas", "$coordsText$accText")
        }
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
            enabled = !gps.isFetchingWeather && lat != null && !offlineModeEnabled,
            modifier = Modifier.weight(1f),
          ) {
            Text(if (offlineModeEnabled) "Offline" else if (gps.isFetchingWeather) "Consultando..." else "Clima")
          }
          Button(onClick = onSaveWaypointClick, modifier = Modifier.weight(1f)) {
            Text("Guardar GPS")
          }
        }

        if (lat != null && lon != null) {
          Spacer(modifier = Modifier.height(8.dp))
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            OutlinedButton(
              onClick = {
                val coords = String.format(Locale.US, "%.6f, %.6f", lat, lon)
                runCatching {
                  val clipboard =
                    context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                  clipboard.setPrimaryClip(ClipData.newPlainText("Coordenadas GPS", coords))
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
                  Uri.parse(
                    String.format(Locale.US, "geo:%.6f,%.6f?q=%.6f,%.6f(Mi%%20Ubicacion)", lat, lon, lat, lon)
                  )
                val intent = Intent(Intent.ACTION_VIEW, geoUri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { context.startActivity(intent) }.onFailure {
                  onNotifyMessage("No se encontró una app de mapas instalada.")
                }
              },
              modifier = Modifier.weight(1f),
            ) {
              Text("Abrir en Mapas")
            }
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
