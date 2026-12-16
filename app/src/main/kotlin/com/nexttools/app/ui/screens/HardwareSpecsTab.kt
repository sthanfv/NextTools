package com.nexttools.app.ui.screens

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nexttools.app.domain.model.DeviceCapabilitiesSnapshot
import com.nexttools.app.domain.model.GovernanceStatus
import com.nexttools.app.domain.model.HardwareSnapshot
import com.nexttools.app.ui.components.BentoGlassTile
import com.nexttools.app.ui.components.CollapsibleGlassCard
import com.nexttools.app.ui.components.EqualHeightBentoRow
import com.nexttools.app.ui.components.ExpandableTechnicalSection
import com.nexttools.app.ui.components.MetricKeyValueRow
import java.util.Locale

/**
 * Sub-pestaña 3 de Equipo: Ficha Técnica organizada en resumen Bento 2×2
 * y 3 acordeones colapsables Material 3 para evitar muros extensos de especificaciones.
 */
fun LazyListScope.hardwareSpecsItems(
  isTablet: Boolean,
  snapshot: HardwareSnapshot,
  governance: GovernanceStatus,
  deviceCapabilities: DeviceCapabilitiesSnapshot,
  onSelectCpuProfile: (String) -> Unit,
) {
  val refreshHz = "${deviceCapabilities.currentRefreshRateHz.toInt()} Hz"
  val resolutionShort = deviceCapabilities.resolutionLabel.ifBlank { "${deviceCapabilities.densityDpi} DPI" }
  val drmShort =
    if (deviceCapabilities.widevineSecurityLevel.contains("L1", ignoreCase = true)) "Widevine L1"
    else deviceCapabilities.widevineSecurityLevel.ifBlank { "Estándar" }
  val socShort = "${snapshot.totalCores} núcleos"
  val socNote = snapshot.socHardware.ifBlank { snapshot.supportedAbis.ifBlank { "ARM64" } }
  val osShort = "Android ${snapshot.androidVersion}"
  val osNote = "API ${snapshot.sdkInt} • ${snapshot.securityPatch.ifBlank { "Actual" }}"

  // 1. Resumen Bento 2x2 de un vistazo
  if (isTablet) {
    item(key = "hw_specs_bento_tablet", contentType = "bento_row") {
      EqualHeightBentoRow {
        BentoGlassTile("Pantalla", refreshHz, resolutionShort, Modifier.weight(1f))
        BentoGlassTile("Multimedia", drmShort, deviceCapabilities.hdrCapabilities, Modifier.weight(1f))
        BentoGlassTile("Procesador", socShort, socNote, Modifier.weight(1f))
        BentoGlassTile("Sistema", osShort, osNote, Modifier.weight(1f))
      }
    }
  } else {
    item(key = "hw_specs_bento_1", contentType = "bento_row") {
      EqualHeightBentoRow {
        BentoGlassTile("Pantalla", refreshHz, resolutionShort, Modifier.weight(1f))
        BentoGlassTile("Multimedia", drmShort, deviceCapabilities.hdrCapabilities, Modifier.weight(1f))
      }
    }
    item(key = "hw_specs_bento_2", contentType = "bento_row") {
      EqualHeightBentoRow {
        BentoGlassTile("Procesador", socShort, socNote, Modifier.weight(1f))
        BentoGlassTile("Sistema", osShort, osNote, Modifier.weight(1f))
      }
    }
  }

  // 2. Acordeón: Pantalla, Códecs y DRM
  item(key = "hw_specs_display_drm", contentType = "collapsible_card") {
    CollapsibleGlassCard(
      title = "Pantalla, Códecs y DRM",
      subtitle = "Resolución, HDR, gama de color y decodificadores",
      summaryBadge = refreshHz,
      initialExpanded = false,
    ) {
      MetricKeyValueRow("Resolución física", deviceCapabilities.resolutionLabel.ifBlank { "Estándar" })
      MetricKeyValueRow("Densidad", "${deviceCapabilities.densityDpi} DPI")
      val hzList =
        if (deviceCapabilities.supportedRefreshRatesHz.isNotEmpty()) {
          " (${deviceCapabilities.supportedRefreshRatesHz.joinToString("/")} Hz)"
        } else ""
      MetricKeyValueRow("Refresco", "$refreshHz$hzList")
      MetricKeyValueRow("HDR", deviceCapabilities.hdrCapabilities)
      MetricKeyValueRow(
        "Color",
        if (deviceCapabilities.wideColorGamutSupported) "Gama amplia (WCG)" else "Estándar sRGB",
      )
      MetricKeyValueRow(
        "Códecs HW",
        deviceCapabilities.hardwareVideoCodecs.ifEmpty { listOf("Estándar") }.joinToString(" • "),
      )
      MetricKeyValueRow("Widevine DRM", deviceCapabilities.widevineSecurityLevel)
      deviceCapabilities.thermalStatus.headroomPercent?.let { headroom ->
        MetricKeyValueRow("Margen térmico", "$headroom% de carga")
      }
    }
  }

  // 3. Acordeón: Cámaras Reales (Camera2)
  if (deviceCapabilities.cameraLenses.isNotEmpty()) {
    item(key = "hw_specs_cameras", contentType = "collapsible_card") {
      CollapsibleGlassCard(
        title = "Cámaras Reales (Camera2)",
        subtitle = "Sensores ópticos detectados sin abrir cámara",
        summaryBadge = "${deviceCapabilities.cameraLenses.size} lentes",
        initialExpanded = false,
      ) {
        deviceCapabilities.cameraLenses.forEachIndexed { idx, lens ->
          if (idx > 0) HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
          val mpText =
            if (lens.megapixels >= 1f) String.format(Locale.getDefault(), "%.1f MP", lens.megapixels)
            else "Auxiliar"
          val oisText = if (lens.hasOpticalStabilization) " • OIS" else ""
          MetricKeyValueRow(
            label = "${lens.facingLabel} #${lens.cameraId} ($mpText • ${lens.apertureLabel}$oisText)",
            value = lens.hardwareLevelLabel,
          )
        }
      }
    }
  }

  // 4. Acordeón: Procesador, ZRAM y Frecuencias
  item(key = "hw_specs_cpu_zram", contentType = "collapsible_card") {
    CollapsibleGlassCard(
      title = "Procesador y Memoria ZRAM",
      subtitle = snapshot.deviceModel.ifBlank { snapshot.socHardware },
      summaryBadge = socShort,
      initialExpanded = false,
    ) {
      MetricKeyValueRow("Modelo técnico", snapshot.deviceModel)
      MetricKeyValueRow("Android / API", "${snapshot.androidVersion} (API ${snapshot.sdkInt})")
      MetricKeyValueRow("Parche seguridad", snapshot.securityPatch)
      MetricKeyValueRow("Arquitectura ABI", snapshot.supportedAbis.ifBlank { "ARM64" })
      if (snapshot.swapTotalMb > 0L) {
        MetricKeyValueRow("ZRAM / Swap", "${snapshot.swapTotalMb - snapshot.swapFreeMb} / ${snapshot.swapTotalMb} MB")
      }
      MetricKeyValueRow("Gobernador", snapshot.governor.ifBlank { "Automático" })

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
