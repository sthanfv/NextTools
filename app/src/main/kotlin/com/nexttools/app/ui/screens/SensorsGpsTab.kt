package com.nexttools.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexttools.app.domain.insights.HumanFriendlyLabels
import com.nexttools.app.domain.model.GpsWeatherSnapshot
import com.nexttools.app.domain.model.SensorsSnapshot
import com.nexttools.app.ui.components.AdaptiveActionRow
import com.nexttools.app.ui.components.BentoGlassTile
import com.nexttools.app.ui.components.CollapsibleGlassCard
import com.nexttools.app.ui.components.CompactButtonPadding
import com.nexttools.app.ui.components.EqualHeightBentoRow
import com.nexttools.app.ui.components.GlassCard
import com.nexttools.app.ui.components.MetricKeyValueRow
import com.nexttools.app.ui.components.TactileButton
import com.nexttools.app.ui.components.TactileFilledTonalButton
import com.nexttools.app.ui.components.TactileOutlinedButton
import java.util.Locale

/**
 * Sub-pestaña GPS GNSS, Telemetría Satelital en Bento 2×2 e inventario técnico de chips
 * colapsado en acordeón Material 3 para mantener la pantalla despejada.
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

  item(key = "gps_main_card", contentType = "gps_card") {
    GlassCard(
      title = "GPS y Clima",
      subtitle = if (offlineModeEnabled) "Modo Offline activo" else null,
    ) {
      if (!gps.hasLocationPermission) {
        TactileButton(onClick = onRequestLocationPermission, modifier = Modifier.fillMaxWidth()) {
          Text("Permitir ubicación GPS", style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
      } else {
        val fixSource =
          when {
            lat == null -> "Buscando satélites..."
            gps.fixedSatellites > 0 -> "Satélites GPS (${gps.fixedSatellites} conectados)"
            else -> "Red / Wi-Fi"
          }
        MetricKeyValueRow("Señal", fixSource)
        if (lat != null && lon != null) {
          MetricKeyValueRow("Coordenadas", String.format(Locale.US, "%.5f, %.5f", lat, lon))
        }
        if (gps.weatherSummary != null) {
          val windTxt = gps.weatherWindKmh?.let { String.format(Locale.getDefault(), " • %.0f km/h", it) }.orEmpty()
          MetricKeyValueRow(
            "Clima",
            "${gps.weatherSummary} (${String.format(Locale.getDefault(), "%.1f °C", gps.weatherTempCelsius ?: 0.0)})$windTxt",
          )
        }

        Spacer(modifier = Modifier.height(12.dp))
        AdaptiveActionRow(
          primary = { mod ->
            TactileFilledTonalButton(
              onClick = onFetchWeatherClick,
              enabled = !gps.isFetchingWeather && lat != null && !offlineModeEnabled,
              modifier = mod,
              contentPadding = CompactButtonPadding,
            ) {
              Text(
                text = if (offlineModeEnabled) "Offline" else if (gps.isFetchingWeather) "Consultando..." else "Clima",
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
              )
            }
          },
          secondary = { mod ->
            TactileButton(
              onClick = onSaveWaypointClick,
              modifier = mod,
              contentPadding = CompactButtonPadding,
            ) {
              Text(
                text = "Guardar",
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
              )
            }
          },
        )

        if (lat != null && lon != null) {
          Spacer(modifier = Modifier.height(10.dp))
          AdaptiveActionRow(
            primary = { mod ->
              TactileOutlinedButton(
                onClick = {
                  val coords = String.format(Locale.US, "%.6f, %.6f", lat, lon)
                  runCatching {
                    val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cb.setPrimaryClip(ClipData.newPlainText("Coordenadas GPS", coords))
                    onNotifyMessage("Coordenadas copiadas: $coords")
                  }
                },
                modifier = mod,
                contentPadding = CompactButtonPadding,
              ) {
                Text(
                  text = "Copiar",
                  style = MaterialTheme.typography.labelLarge,
                  maxLines = 1,
                  softWrap = false,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            },
            secondary = { mod ->
              TactileOutlinedButton(
                onClick = {
                  if (offlineModeEnabled) {
                    onNotifyMessage("Modo 100 % Offline activo: apertura de mapas externos bloqueada.")
                    return@TactileOutlinedButton
                  }
                  if (!lat.isFinite() || !lon.isFinite()) {
                    onNotifyMessage("Coordenadas aún no disponibles para abrir mapas.")
                    return@TactileOutlinedButton
                  }
                  val geoUri =
                    Uri.parse(String.format(Locale.US, "geo:%.6f,%.6f?q=%.6f,%.6f(Mi%%20Ubicacion)", lat, lon, lat, lon))
                  val geoIntent = Intent(Intent.ACTION_VIEW, geoUri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                  val targetIntent =
                    if (geoIntent.resolveActivity(context.packageManager) != null) {
                      geoIntent
                    } else {
                      val webUri = Uri.parse(String.format(Locale.US, "https://maps.google.com/?q=%.6f,%.6f", lat, lon))
                      Intent(Intent.ACTION_VIEW, webUri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                  runCatching { context.startActivity(targetIntent) }.onFailure {
                    onNotifyMessage("No se encontró una aplicación de mapas o navegador compatible.")
                  }
                },
                enabled = !offlineModeEnabled,
                modifier = mod,
                contentPadding = CompactButtonPadding,
              ) {
                Text(
                  text = if (offlineModeEnabled) "Offline" else "Mapas",
                  style = MaterialTheme.typography.labelLarge,
                  maxLines = 1,
                  softWrap = false,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            },
          )
        }
      }
    }
  }

  val satMain = "${gps.fixedSatellites} / ${gps.visibleSatellites}"
  val satNote = if (gps.visibleSatellites > 0) "Fijados / Visibles" else "Exterior recomendado"
  val accMain = gps.accuracyMeters?.let { "±${it.toInt()} m" } ?: "—"
  val accNote = HumanFriendlyLabels.describeGpsAccuracyVerdict(gps.accuracyMeters)
  val altMain =
    gps.altitudeMeters?.let { "${it.toInt()} m" }
      ?: sensors.estimatedBarometricAltitudeM?.let { "${it.toInt()} m" }
      ?: "—"
  val altNote = String.format(Locale.getDefault(), "%.0f km/h • %s", gps.speedKmh, sensors.cardinalDirection)
  val weatherMain =
    gps.weatherTempCelsius?.let { String.format(Locale.getDefault(), "%.1f °C", it) } ?: "Manual"
  val weatherNote = gps.weatherSummary ?: "Bajo demanda"

  if (isTablet) {
    item(key = "gps_bento_tablet", contentType = "bento_row") {
      EqualHeightBentoRow {
        BentoGlassTile("Satélites", satMain, satNote, Modifier.weight(1f))
        BentoGlassTile("Precisión", accMain, accNote, Modifier.weight(1f))
        BentoGlassTile("Altitud", altMain, altNote, Modifier.weight(1f))
        BentoGlassTile("Clima", weatherMain, weatherNote, Modifier.weight(1f))
      }
    }
  } else {
    item(key = "gps_bento_1", contentType = "bento_row") {
      EqualHeightBentoRow {
        BentoGlassTile("Satélites", satMain, satNote, Modifier.weight(1f))
        BentoGlassTile("Precisión", accMain, accNote, Modifier.weight(1f))
      }
    }
    item(key = "gps_bento_2", contentType = "bento_row") {
      EqualHeightBentoRow {
        BentoGlassTile("Altitud", altMain, altNote, Modifier.weight(1f))
        BentoGlassTile("Clima", weatherMain, weatherNote, Modifier.weight(1f))
      }
    }
  }

  // Inventario crudo de sensores agrupado en acordeón limpio (cero ruido técnico en portada)
  item(key = "gps_sensor_inventory", contentType = "collapsible_card") {
    CollapsibleGlassCard(
      title = "Sensores físicos",
      subtitle = "Chips detectados en la placa del dispositivo",
      summaryBadge = "${sensors.detectedSensorsCount} chips",
      initialExpanded = false,
    ) {
      sensors.sensorNamesSummary.forEach { chip ->
        Text(
          text = "• $chip",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(4.dp))
      }
    }
  }
}
