package com.nexttools.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nexttools.app.domain.model.DeviceCapabilitiesSnapshot
import com.nexttools.app.domain.model.GovernanceStatus
import com.nexttools.app.domain.model.HardwareSnapshot
import com.nexttools.app.ui.components.ExpandableTechnicalSection
import com.nexttools.app.ui.components.GlassCard
import com.nexttools.app.ui.components.MetricKeyValueRow
import java.util.Locale

/**
 * Sub-pestaña 3 de Mi Equipo: Ficha Técnica Profunda (Pantalla/Hz/HDR, Códecs Hardware,
 * Widevine DRM, Inspector Camera2, ZRAM y Perfiles CPU).
 */
fun LazyListScope.hardwareSpecsItems(
  snapshot: HardwareSnapshot,
  governance: GovernanceStatus,
  deviceCapabilities: DeviceCapabilitiesSnapshot,
  onSelectCpuProfile: (String) -> Unit,
) {
  item {
    GlassCard(
      title = "Pantalla, Códecs y DRM (Nativo)",
      subtitle = "Capacidades multimedia y calidad real de pantalla",
    ) {
      MetricKeyValueRow("Resolución física", deviceCapabilities.resolutionLabel.ifBlank { "Estándar" })
      MetricKeyValueRow("Densidad de pantalla", "${deviceCapabilities.densityDpi} DPI")
      val hzList =
        if (deviceCapabilities.supportedRefreshRatesHz.isNotEmpty()) {
          " (Modos: ${deviceCapabilities.supportedRefreshRatesHz.joinToString("/")} Hz)"
        } else ""
      MetricKeyValueRow("Tasa de refresco", "${deviceCapabilities.currentRefreshRateHz.toInt()} Hz$hzList")
      MetricKeyValueRow("Soporte HDR", deviceCapabilities.hdrCapabilities)
      MetricKeyValueRow(
        "Gama amplia de color",
        if (deviceCapabilities.wideColorGamutSupported) "Sí (Wide Color Gamut)" else "Estándar sRGB",
      )
      MetricKeyValueRow(
        "Códecs por hardware",
        deviceCapabilities.hardwareVideoCodecs.ifEmpty { listOf("Estándar") }.joinToString(" • "),
      )
      MetricKeyValueRow("Widevine DRM", deviceCapabilities.widevineSecurityLevel)
      deviceCapabilities.thermalStatus.headroomPercent?.let { headroom ->
        MetricKeyValueRow("Margen térmico kernel", "$headroom% de carga térmica")
      }
    }
  }

  if (deviceCapabilities.cameraLenses.isNotEmpty()) {
    item {
      GlassCard(
        title = "Inspector de Cámaras Reales (Camera2)",
        subtitle = "Leído directamente del hardware sin abrir la cámara",
      ) {
        deviceCapabilities.cameraLenses.forEachIndexed { idx, lens ->
          if (idx > 0) HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
          val mpText =
            if (lens.megapixels >= 1f) String.format(Locale.getDefault(), "%.1f MP", lens.megapixels)
            else "Sensor aux"
          val oisText = if (lens.hasOpticalStabilization) " • OIS" else ""
          MetricKeyValueRow(
            label = "${lens.facingLabel} #${lens.cameraId} ($mpText • ${lens.apertureLabel}$oisText)",
            value = lens.hardwareLevelLabel,
          )
        }
      }
    }
  }

  item {
    GlassCard(
      title = "Procesador, ZRAM y Perfiles CPU",
      subtitle = "${snapshot.socHardware} • ${snapshot.totalCores} núcleos",
    ) {
      MetricKeyValueRow("Modelo técnico", snapshot.deviceModel)
      MetricKeyValueRow("Android / API", "${snapshot.androidVersion} (API ${snapshot.sdkInt})")
      MetricKeyValueRow("Parche de seguridad", snapshot.securityPatch)
      MetricKeyValueRow("Arquitecturas ABI", snapshot.supportedAbis.ifBlank { "ARM64" })
      if (snapshot.swapTotalMb > 0L) {
        MetricKeyValueRow("ZRAM / Swap", "${snapshot.swapTotalMb - snapshot.swapFreeMb} / ${snapshot.swapTotalMb} MB")
      }

      Spacer(modifier = Modifier.height(10.dp))
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("powersave" to "Ahorro", "schedutil" to "Normal", "performance" to "Turbo")
          .forEach { (govKey, label) ->
            val active = snapshot.governor.equals(govKey, ignoreCase = true)
            if (active) {
              Button(
                onClick = { onSelectCpuProfile(govKey) },
                enabled = governance.hasRootAccess,
                modifier = Modifier.weight(1f),
              ) {
                Text(label, maxLines = 1)
              }
            } else {
              OutlinedButton(
                onClick = { onSelectCpuProfile(govKey) },
                enabled = governance.hasRootAccess,
                modifier = Modifier.weight(1f),
              ) {
                Text(label, maxLines = 1)
              }
            }
          }
      }
      if (!governance.hasRootAccess) {
        Spacer(modifier = Modifier.height(4.dp))
        Text(
          text = "Perfiles de CPU: requieren Root / KernelSU activo.",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      Spacer(modifier = Modifier.height(10.dp))
      ExpandableTechnicalSection(toggleTitle = "Frecuencias por núcleo (${snapshot.totalCores})") {
        snapshot.coreFrequenciesMhz.forEachIndexed { idx, curMhz ->
          val maxMhz = snapshot.coreMaxFrequenciesMhz.getOrElse(idx) { 0L }
          MetricKeyValueRow(
            label = "Núcleo #${idx + 1}",
            value = if (maxMhz > 0L) "$curMhz / $maxMhz MHz" else "$curMhz MHz",
          )
        }
      }
    }
  }
}
