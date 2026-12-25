package com.nexttools.app.ui.screens

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nexttools.app.domain.insights.HumanFriendlyLabels
import com.nexttools.app.domain.model.DeviceCapabilitiesSnapshot
import com.nexttools.app.domain.model.HardwareSnapshot
import com.nexttools.app.ui.components.AboutAndLegalCard
import com.nexttools.app.ui.components.AdaptiveTwoColumnCardPair
import com.nexttools.app.ui.components.BentoGlassTile
import com.nexttools.app.ui.components.CollapsibleGlassCard
import com.nexttools.app.ui.components.EqualHeightBentoRow
import com.nexttools.app.ui.components.ExpandableTechnicalSection
import com.nexttools.app.ui.components.MetricKeyValueRow
import androidx.compose.ui.platform.LocalLocale
import com.nexttools.app.ui.components.QuickToolCatalogItem
import com.nexttools.app.ui.viewmodel.AppUpdateBindings

/**
 * Sub-pestaña 3 de Equipo: Ficha Técnica organizada en resumen Bento 2×2
 * y 3 acordeones colapsables Material 3 para evitar muros extensos de especificaciones.
 */
fun LazyListScope.hardwareSpecsItems(
  isTablet: Boolean,
  snapshot: HardwareSnapshot,
  deviceCapabilities: DeviceCapabilitiesSnapshot,
  deepTelemetry: DeepTelemetryBindings = DeepTelemetryBindings(),
  appUpdate: AppUpdateBindings = AppUpdateBindings(),
  onNavigateToTool: ((QuickToolCatalogItem) -> Unit)? = null,
  onNotifyMessage: (String) -> Unit = {},
) {
  val refreshHzInt = deviceCapabilities.currentRefreshRateHz.toInt()
  val refreshHz = "$refreshHzInt Hz"
  val resolutionShort = deviceCapabilities.resolutionLabel.ifBlank { "${deviceCapabilities.densityDpi} ppp" }
  val drmShort = HumanFriendlyLabels.describeWidevineStreamingQuality(deviceCapabilities.widevineSecurityLevel)
  val socShort = "${snapshot.totalCores} núcleos"
  val socNote = snapshot.socHardware.ifBlank { snapshot.supportedAbis.ifBlank { "ARM64" } }
  val osShort = "Android ${snapshot.androidVersion}"
  val osNote = "Parche ${snapshot.securityPatch.ifBlank { "Actual" }}"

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

  // 2. Acordeones principales: Pantalla/DRM y Procesador/ZRAM emparejados en 2 columnas en tablet
  item(key = "hw_specs_display_cpu_pair", contentType = "collapsible_card") {
    AdaptiveTwoColumnCardPair(
      isTablet = isTablet,
      first = {
        CollapsibleGlassCard(
          title = "Pantalla, Códecs y DRM",
          subtitle = "Nitidez, fluidez visual y calidad de video (Netflix / YouTube)",
          summaryBadge = HumanFriendlyLabels.describeRefreshRateFriendly(refreshHzInt),
          initialExpanded = false,
        ) {
          MetricKeyValueRow("Resolución física", deviceCapabilities.resolutionLabel.ifBlank { "Estándar" })
          MetricKeyValueRow("Nitidez de pantalla", "${deviceCapabilities.densityDpi} ppp (más alto = más nítido)")
          val hzList =
            if (deviceCapabilities.supportedRefreshRatesHz.isNotEmpty()) {
              " • Modos: ${deviceCapabilities.supportedRefreshRatesHz.joinToString("/")} Hz"
            } else ""
          MetricKeyValueRow(
            "Fluidez de pantalla",
            "${HumanFriendlyLabels.describeRefreshRateFriendly(refreshHzInt)}$hzList",
          )
          MetricKeyValueRow("Alto rango (HDR)", deviceCapabilities.hdrCapabilities)
          MetricKeyValueRow(
            "Riqueza de colores",
            if (deviceCapabilities.wideColorGamutSupported) "Colores ampliados (mejor)" else "Colores estándar",
          )
          MetricKeyValueRow(
            "Video acelerado",
            deviceCapabilities.hardwareVideoCodecs.ifEmpty { listOf("Estándar") }.joinToString(" • "),
          )
          MetricKeyValueRow("Calidad en streaming", drmShort)
          deviceCapabilities.thermalStatus.headroomPercent?.let { headroom ->
            MetricKeyValueRow("Margen antes de calentarse", "$headroom% usado (ideal < 75%)")
          }
        }
      },
      second = {
        CollapsibleGlassCard(
          title = "Procesador y Memoria de Apoyo",
          subtitle = snapshot.deviceModel.ifBlank { snapshot.socHardware },
          summaryBadge = socShort,
          initialExpanded = false,
        ) {
          MetricKeyValueRow("Modelo técnico", snapshot.deviceModel)
          MetricKeyValueRow("Sistema Android", "${snapshot.androidVersion} (nivel ${snapshot.sdkInt})")
          MetricKeyValueRow("Parche seguridad", snapshot.securityPatch)
          MetricKeyValueRow("Tipo de chip", snapshot.supportedAbis.ifBlank { "64 bits (ARM64)" })
          if (snapshot.swapTotalMb > 0L) {
            MetricKeyValueRow(
              "Memoria comprimida",
              "${snapshot.swapTotalMb - snapshot.swapFreeMb} / ${snapshot.swapTotalMb} MB (apoyo)",
            )
          }
          MetricKeyValueRow("Modo de energía", HumanFriendlyLabels.describeCpuGovernor(snapshot.governor))

          Spacer(modifier = Modifier.height(10.dp))
          ExpandableTechnicalSection(toggleTitle = "Velocidad por núcleo (${snapshot.totalCores})") {
            snapshot.coreFrequenciesMhz.forEachIndexed { idx, curMhz ->
              val maxMhz = snapshot.coreMaxFrequenciesMhz.getOrElse(idx) { 0L }
              val pct = if (maxMhz > 0L) ((curMhz * 100L) / maxMhz).coerceIn(0L, 100L) else 0L
              MetricKeyValueRow(
                label = "Núcleo #${idx + 1}",
                value = if (maxMhz > 0L) "$curMhz / $maxMhz MHz ($pct%)" else "$curMhz MHz",
              )
            }
          }
        }
      },
    )
  }

  // 3. Acordeón: Cámaras Reales (Camera2)
  if (deviceCapabilities.cameraLenses.isNotEmpty()) {
    item(key = "hw_specs_cameras", contentType = "collapsible_card") {
      CollapsibleGlassCard(
        title = "Cámaras Reales (Camera2)",
        subtitle = "Lentes físicos y estabilización óptica (OIS = menos fotos movidas)",
        summaryBadge = "${deviceCapabilities.cameraLenses.size} lentes",
        initialExpanded = false,
      ) {
        val locale = LocalLocale.current.platformLocale
        deviceCapabilities.cameraLenses.forEachIndexed { idx, lens ->
          if (idx > 0) HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
          val mpText =
            if (lens.megapixels >= 1f) String.format(locale, "%.1f MP", lens.megapixels)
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

  // 4. Telemetría extendida Nivel 1 (GPU/Vulkan, almacenamiento y velocidad, periféricos y seguridad)
  hardwareExtendedSpecsItems(deepTelemetry, isTablet = isTablet)

  // 5. Acerca de NextTools, versión oficial (SemVer + Compilación) y documentos legales 100 % offline
  item(key = "hw_specs_about_legal", contentType = "about_legal_card") {
    AboutAndLegalCard(appUpdate = appUpdate, onNotify = onNotifyMessage, onOpenTool = onNavigateToTool)
  }
}
