package com.nexttools.app.ui.screens

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexttools.app.core.resilience.HardwareAvailabilityStatus
import com.nexttools.app.core.resilience.ResilientFallbackIntents
import com.nexttools.app.core.resilience.SensorInventoryCatalog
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
import com.nexttools.app.ui.components.ResilientStatusBanner
import com.nexttools.app.ui.components.TactileButton
import com.nexttools.app.ui.components.TactileFilledTonalButton
import com.nexttools.app.ui.components.TactileOutlinedButton
import com.nexttools.app.ui.components.TactileTextButton
import com.nexttools.app.ui.theme.LocalSystemAnimatorsEnabled
import com.nexttools.app.ui.theme.NextToolsMotion
import java.util.Locale

/**
 * Sub-pestaña GPS GNSS resiliente:
 * - Detecta ubicación apagada, ausencia de chip GPS y tiempo agotado (30 s) con botones de recuperación.
 * - Cadena de respaldo para Mapas en teléfonos sin Google Maps (app mapas → OpenStreetMap → compartir → copiar).
 */
internal fun LazyListScope.sensorsGpsTabItems(
  context: Context,
  isTablet: Boolean,
  sensors: SensorsSnapshot,
  gps: GpsWeatherSnapshot,
  offlineModeEnabled: Boolean,
  onRequestLocationPermission: () -> Unit,
  onRetryGpsSearch: () -> Unit = {},
  onFetchWeatherClick: () -> Unit,
  onSaveWaypointClick: () -> Unit,
  onNotifyMessage: (String) -> Unit,
) {
  val lat = gps.latitude
  val lon = gps.longitude

  item(key = "gps_main_card", contentType = "gps_card") {
    GlassCard(
      title = "GPS y Clima",
      subtitle = if (offlineModeEnabled) "Modo Offline activo • funciona sin internet" else "Ubicación satelital en tu equipo",
    ) {
      if (!gps.hasLocationPermission) {
        Text(
          text = "El GPS solo se enciende mientras estás en esta pantalla y nunca sube tu ubicación.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(10.dp))
        TactileButton(onClick = onRequestLocationPermission, modifier = Modifier.fillMaxWidth()) {
          Text("Permitir ubicación GPS", style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
      } else {
        if (!gps.hasGpsHardware) {
          ResilientStatusBanner(
            status = HardwareAvailabilityStatus.NO_INCLUIDO,
            title = "Sin antena GPS satelital",
            explanation = "Este equipo no incluye receptor GPS físico. Intentaremos ubicar tu zona aproximada usando redes Wi-Fi.",
          )
          Spacer(modifier = Modifier.height(10.dp))
        }

        if (!gps.isGpsProviderEnabled) {
          ResilientStatusBanner(
            status = HardwareAvailabilityStatus.DESACTIVADO,
            title = "Ubicación del teléfono apagada",
            explanation = "Activa la ubicación en los ajustes de Android para recibir coordenadas exactas.",
            primaryActionLabel = "Abrir ajustes",
            onPrimaryAction = {
              if (!ResilientFallbackIntents.openLocationSourceSettings(context)) {
                onNotifyMessage("Abre Ajustes → Ubicación en tu teléfono y vuelve a tocar Reintentar.")
              }
            },
            secondaryActionLabel = "Reintentar",
            onSecondaryAction = onRetryGpsSearch,
          )
          Spacer(modifier = Modifier.height(10.dp))
        } else if (gps.isSearchTimedOut && lat == null) {
          ResilientStatusBanner(
            status = HardwareAvailabilityStatus.SIN_RESPUESTA,
            title = "Búsqueda GPS pausada (sin señal)",
            explanation =
              gps.statusMessage
                ?: "Pasaron 30 segundos sin recibir señal satelital. Detuvimos el GPS para cuidar tu batería; acércate a una ventana o sal al exterior.",
            primaryActionLabel = "Reintentar GPS",
            onPrimaryAction = onRetryGpsSearch,
            secondaryActionLabel = "Ajustes",
            onSecondaryAction = { ResilientFallbackIntents.openLocationSourceSettings(context) },
          )
          Spacer(modifier = Modifier.height(10.dp))
        } else if (gps.isTakingLong && lat == null) {
          ResilientStatusBanner(
            status = HardwareAvailabilityStatus.BUSCANDO,
            title = "Tardando en captar satélites",
            explanation =
              gps.statusMessage
                ?: "En interiores la señal satelital se debilita. Acércate a una ventana o sal al exterior.",
          )
          Spacer(modifier = Modifier.height(10.dp))
        }

        val fixSource =
          when {
            !gps.isGpsProviderEnabled -> "Ubicación apagada"
            gps.isSearchTimedOut && lat == null -> "Pausada (sin señal)"
            lat == null -> "Buscando satélites..."
            gps.fixedSatellites > 0 -> "Satélites GPS (${gps.fixedSatellites} conectados)"
            else -> "Red / Wi-Fi"
          }
        MetricKeyValueRow("Señal", fixSource)
        if (lat != null && lon != null) {
          MetricKeyValueRow("Coordenadas", String.format(Locale.US, "%.5f, %.5f", lat, lon))
        }
        if (gps.weatherSummary != null) {
          val locale = LocalLocale.current.platformLocale
          val windTxt = gps.weatherWindKmh?.let { String.format(locale, " • %.0f km/h", it) }.orEmpty()
          MetricKeyValueRow(
            "Clima",
            "${gps.weatherSummary} (${String.format(locale, "%.1f °C", gps.weatherTempCelsius ?: 0.0)})$windTxt",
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
          GpsCoordinateActionsBlock(
            context = context,
            lat = lat,
            lon = lon,
            offlineModeEnabled = offlineModeEnabled,
            onNotifyMessage = onNotifyMessage,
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
  val weatherNote = gps.weatherSummary ?: "Bajo demanda"

  if (isTablet) {
    item(key = "gps_bento_tablet", contentType = "bento_row") {
      val locale = LocalLocale.current.platformLocale
      val altNote = String.format(locale, "%.0f km/h • %s", gps.speedKmh, sensors.cardinalDirection)
      val weatherMain = gps.weatherTempCelsius?.let { String.format(locale, "%.1f °C", it) } ?: "Manual"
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
      val locale = LocalLocale.current.platformLocale
      val altNote = String.format(locale, "%.0f km/h • %s", gps.speedKmh, sensors.cardinalDirection)
      val weatherMain = gps.weatherTempCelsius?.let { String.format(locale, "%.1f °C", it) } ?: "Manual"
      EqualHeightBentoRow {
        BentoGlassTile("Altitud", altMain, altNote, Modifier.weight(1f))
        BentoGlassTile("Clima", weatherMain, weatherNote, Modifier.weight(1f))
      }
    }
  }

  item(key = "gps_sensor_inventory", contentType = "collapsible_card") {
    GpsPhysicalSensorsInventoryCard(
      detectedCount = sensors.detectedSensorsCount,
      sensorChips = sensors.sensorNamesSummary,
    )
  }
}

@Composable
private fun GpsPhysicalSensorsInventoryCard(
  detectedCount: Int,
  sensorChips: List<String>,
) {
  var showFullTechnicalList by rememberSaveable { mutableStateOf(false) }
  val grouped = remember(sensorChips) { SensorInventoryCatalog.groupChips(sensorChips) }
  val uniqueCount = sensorChips.size

  CollapsibleGlassCard(
    title = "Sensores del teléfono",
    subtitle = "Explicados por categoría (físicos y ayudantes internos de Android)",
    summaryBadge = if (detectedCount > 0) "$detectedCount en placa" else "0",
    initialExpanded = false,
  ) {
    if (sensorChips.isEmpty()) {
      Text(
        text = "No se reportaron sensores físicos en la consulta del sistema.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    } else {
      Text(
        text =
          "Android reporta $detectedCount registros ($uniqueCount distintos tras quitar duplicados de reposo). " +
            "Aquí ves para qué sirve cada grupo:",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Spacer(modifier = Modifier.height(10.dp))
      grouped.forEachIndexed { idx, group ->
        MetricKeyValueRow(group.title, "${group.chips.size}")
        Text(
          text = group.explanation,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (idx < grouped.lastIndex) {
          HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
        }
      }
      Spacer(modifier = Modifier.height(8.dp))
      TactileTextButton(
        onClick = { showFullTechnicalList = !showFullTechnicalList },
        modifier = Modifier.fillMaxWidth(),
      ) {
        Text(
          text =
            if (showFullTechnicalList) "Ocultar nombres técnicos de placa"
            else "Ver todos los nombres técnicos ($uniqueCount)",
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      val animatorsOn = LocalSystemAnimatorsEnabled.current
      AnimatedVisibility(
        visible = showFullTechnicalList,
        enter = NextToolsMotion.nestedAccordionExpandTransition(animatorsOn),
        exit = NextToolsMotion.nestedAccordionCollapseTransition(animatorsOn),
      ) {
        Column(modifier = Modifier.fillMaxWidth()) {
          Spacer(modifier = Modifier.height(4.dp))
          grouped.forEach { group ->
            Text(
              text = "${group.title} (${group.chips.size})",
              style = MaterialTheme.typography.labelMedium,
              fontWeight = FontWeight.SemiBold,
              color = MaterialTheme.colorScheme.primary,
            )
            Spacer(modifier = Modifier.height(4.dp))
            group.chips.forEach { chip ->
              Text(
                text = "• $chip",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
              )
            }
            Spacer(modifier = Modifier.height(8.dp))
          }
        }
      }
    }
  }
}

@Composable
private fun GpsCoordinateActionsBlock(
  context: Context,
  lat: Double,
  lon: Double,
  offlineModeEnabled: Boolean,
  onNotifyMessage: (String) -> Unit,
) {
  Spacer(modifier = Modifier.height(10.dp))
  AdaptiveActionRow(
    primary = { mod ->
      TactileOutlinedButton(
        onClick = {
          if (ResilientFallbackIntents.copyCoordinatesToClipboard(context, lat, lon)) {
            onNotifyMessage("Coordenadas copiadas: ${ResilientFallbackIntents.formatCoordinates(lat, lon)}")
          } else {
            onNotifyMessage("No se pudo copiar al portapapeles.")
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
          val outcome =
            ResilientFallbackIntents.openCoordinatesWithFallback(
              context = context,
              lat = lat,
              lon = lon,
              offlineModeEnabled = offlineModeEnabled,
            )
          onNotifyMessage(outcome.userMessage)
        },
        modifier = mod,
        contentPadding = CompactButtonPadding,
      ) {
        Text(
          text = if (offlineModeEnabled) "Copiar (Offline)" else "Mapas / Plan B",
          style = MaterialTheme.typography.labelLarge,
          maxLines = 1,
          softWrap = false,
          overflow = TextOverflow.Ellipsis,
        )
      }
    },
  )
  Spacer(modifier = Modifier.height(8.dp))
  TactileOutlinedButton(
    onClick = {
      if (!ResilientFallbackIntents.shareCoordinatesAsText(context, lat, lon)) {
        ResilientFallbackIntents.copyCoordinatesToClipboard(context, lat, lon)
        onNotifyMessage("No hay app para compartir instalada; coordenadas copiadas al portapapeles.")
      }
    },
    modifier = Modifier.fillMaxWidth(),
    contentPadding = CompactButtonPadding,
  ) {
    Text("Compartir ubicación por mensaje o notas", maxLines = 1, overflow = TextOverflow.Ellipsis)
  }
}
