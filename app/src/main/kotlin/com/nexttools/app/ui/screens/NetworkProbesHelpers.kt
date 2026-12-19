package com.nexttools.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import com.nexttools.app.ui.components.CollapsibleGlassCard
import com.nexttools.app.ui.components.MetricKeyValueRow
import com.nexttools.app.ui.components.TactileFilterChip
import com.nexttools.app.ui.theme.NextToolsSpacing

/**
 * Servidor de referencia rápido para pruebas técnicas de Ping, DNS y seguridad HTTPS/TLS.
 */
@Immutable
data class NetworkProbePreset(
  val label: String,
  val host: String,
)

/**
 * Catálogo de 5 dominios confiables de acceso rápido para diagnósticos técnicos de red.
 */
object NetworkProbePresets {
  val items: List<NetworkProbePreset> =
    listOf(
      NetworkProbePreset(label = "Cloudflare", host = "cloudflare.com"),
      NetworkProbePreset(label = "Google", host = "google.com"),
      NetworkProbePreset(label = "Quad9", host = "quad9.net"),
      NetworkProbePreset(label = "GitHub", host = "github.com"),
      NetworkProbePreset(label = "Wikipedia", host = "wikipedia.org"),
    )
}

/**
 * Fila adaptable de chips táctiles para alternar en 1 toque entre 5 dominios de prueba.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NetworkProbeServerChipsRow(
  selectedHost: String,
  onSelectHost: (String) -> Unit,
) {
  FlowRow(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(NextToolsSpacing.chipHorizontalGap),
    verticalArrangement = Arrangement.spacedBy(NextToolsSpacing.chipVerticalGap),
  ) {
    NetworkProbePresets.items.forEach { preset ->
      val active = selectedHost.trim().equals(preset.host, ignoreCase = true)
      TactileFilterChip(
        selected = active,
        onClick = { onSelectHost(preset.host) },
        label = { Text(preset.label, maxLines = 1, softWrap = false) },
      )
    }
  }
}

/**
 * Guía cotidiana de interpretación para Ping (tiempo de respuesta), Velocidad y Sitio seguro (HTTPS).
 */
@Composable
internal fun NetworkProbesQualityGuideCard(
  isTablet: Boolean,
) {
  CollapsibleGlassCard(
    title = "Guía rápida de pruebas",
    subtitle = "Qué mide cada tarjeta y qué valores son buenos",
    summaryBadge = "Guía",
    initialExpanded = isTablet,
  ) {
    MetricKeyValueRow("Tiempo de respuesta", "Rapidez de ida y vuelta (Ping)")
    MetricKeyValueRow("Menos de 45 ms", "Ideal para juegos y video en vivo")
    MetricKeyValueRow("46 a 110 ms", "Fluido para videollamadas y web")
    MetricKeyValueRow("Velocidad (25+ Mbps)", "Recomendado para video 4K sin cortes")
    MetricKeyValueRow("Sitio seguro", "Verifica el candado HTTPS del dominio")
    Spacer(modifier = Modifier.height(NextToolsSpacing.microGap))
    Text(
      text =
        "«Sitio seguro» revisa que el certificado de seguridad del sitio web esté vigente y nadie intercepte tu conexión.",
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}
