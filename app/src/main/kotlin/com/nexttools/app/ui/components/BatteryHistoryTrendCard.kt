package com.nexttools.app.ui.components

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalLocale
import com.nexttools.app.data.hardware.BatteryHistoryRepository
import com.nexttools.app.data.hardware.BatteryHistorySample
import com.nexttools.app.ui.theme.NextToolsSpacing
import com.nexttools.app.ui.theme.nextToolsSemanticColors

private val BatteryWindowOptions = listOf("7 días", "30 días")

/**
 * Tarjeta Material 3 de tendencias históricas de batería a 7 y 30 días (100 % offline,
 * sin servicios persistentes en segundo plano), montada dentro del Monitor de Energía.
 */
@Composable
fun BatteryHistoryTrendCard(
  samples: List<BatteryHistorySample>,
  onRecordNow: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var selectedWindowIndex by rememberSaveable { mutableIntStateOf(0) }
  val windowDays = if (selectedWindowIndex == 0) 7 else 30
  val summary =
    remember(samples, windowDays) {
      BatteryHistoryRepository.summarizeWindow(samples = samples, windowDays = windowDays)
    }

  GlassCard(
    title = "Historial de batería ($windowDays días)",
    subtitle = summary.healthTrendVerdict,
    modifier = modifier,
  ) {
    GlassSegmentedControl(
      options = BatteryWindowOptions,
      selectedIndex = selectedWindowIndex,
      onSelect = { selectedWindowIndex = it },
    )

    Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))
    MetricKeyValueRow(
      "Muestras registradas",
      if (summary.sampleCount > 0) "${summary.sampleCount} lecturas (${summary.coveredDays} día(s))"
      else "Sin muestras aún",
    )
    val locale = LocalLocale.current.platformLocale
    summary.avgTempCelsius?.let { avg ->
      val peakLabel = summary.peakTempCelsius?.let { String.format(locale, " • Pico %.1f °C", it) }.orEmpty()
      MetricKeyValueRow(
        "Temperatura histórica",
        String.format(locale, "%.1f °C media%s", avg, peakLabel),
      )
    }
    if (summary.sampleCount > 0) {
      MetricKeyValueRow(
        "Picos de calor (≥ 41 °C)",
        if (summary.overheatEvents == 0) "Ninguno (excelente)" else "${summary.overheatEvents} evento(s)",
      )
      MetricKeyValueRow("Sesiones de carga detectadas", "${summary.chargeSessions}")
      if (summary.minPercent != null && summary.maxPercent != null) {
        MetricKeyValueRow("Rango de carga visto", "${summary.minPercent}% – ${summary.maxPercent}%")
      }
      summary.latestEstimatedMah?.let { mah ->
        MetricKeyValueRow("Capacidad estimada reciente", "$mah mAh")
      }
    }

    val semantic = nextToolsSemanticColors()
    if (summary.tempSeries.size >= 2) {
      Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))
      LiveSparklineCanvas(
        label = "Temperatura histórica ($windowDays d)",
        samples = summary.tempSeries,
        unit = "°C",
        lineColor = semantic.warning,
        minBound = 20f,
        maxBound = 48f,
      )
    }
    if (summary.levelSeries.size >= 2) {
      Spacer(modifier = Modifier.height(10.dp))
      LiveSparklineCanvas(
        label = "Nivel de batería ($windowDays d)",
        samples = summary.levelSeries,
        unit = "%",
        lineColor = semantic.success,
        minBound = 0f,
        maxBound = 100f,
      )
    }

    Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))
    TactileFilledTonalButton(
      onClick = onRecordNow,
      modifier = Modifier.fillMaxWidth(),
      contentPadding = CompactButtonPadding,
    ) {
      Text(
        text = "Registrar lectura actual en historial",
        style = MaterialTheme.typography.labelLarge,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}
