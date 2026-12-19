@file:Suppress("MatchingDeclarationName")

package com.nexttools.app.ui.screens

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import com.nexttools.app.domain.model.ExtendedDeviceTelemetrySnapshot
import com.nexttools.app.domain.model.RootDeepTelemetryReport
import com.nexttools.app.domain.model.ShizukuDeepSystemReport
import com.nexttools.app.ui.components.AdaptiveTwoColumnCardPair
import com.nexttools.app.ui.components.CollapsibleGlassCard
import com.nexttools.app.ui.components.CompactButtonPadding
import com.nexttools.app.ui.components.MetricKeyValueRow
import com.nexttools.app.ui.components.TactileFilledTonalButton
import com.nexttools.app.ui.components.formatBytesReadable
import com.nexttools.app.ui.theme.NextToolsSpacing
import java.util.Locale

/**
 * Contenedor inmutable de estado y acciones para la suite de telemetría profunda
 * en los 3 niveles (Nivel 1 SDK público, Nivel 2 Shizuku y Nivel 3 Root aislado).
 */
@Immutable
data class DeepTelemetryBindings(
  val extendedTelemetry: ExtendedDeviceTelemetrySnapshot = ExtendedDeviceTelemetrySnapshot(),
  val isRunningStorageSpeedTest: Boolean = false,
  val shizukuDeepReport: ShizukuDeepSystemReport = ShizukuDeepSystemReport(),
  val isRunningShizukuDeep: Boolean = false,
  val rootDeepTelemetryReport: RootDeepTelemetryReport = RootDeepTelemetryReport(),
  val isRunningRootDeep: Boolean = false,
  val onEnsureExtendedSpecsLoaded: () -> Unit = {},
  val onRunStorageSpeedTest: () -> Unit = {},
  val onRunShizukuDeepAudit: () -> Unit = {},
  val onRunRootDeepTelemetry: () -> Unit = {},
)

/**
 * Tarjetas Nivel 1 (100 % APIs públicas Android, cero Root/Shizuku) montadas en Mi Equipo → Ficha:
 * GPU real (OpenGL ES + Vulkan), Volúmenes y velocidad de almacenamiento, Periféricos Audio/USB/BT,
 * Seguridad física y conectividad, más pronóstico térmico 10/30/60 s.
 */
internal fun LazyListScope.hardwareExtendedSpecsItems(
  bindings: DeepTelemetryBindings,
  isTablet: Boolean = false,
) {
  val ext = bindings.extendedTelemetry
  if (!ext.loaded) return

  // Par 1: Chip Gráfico (GPU/Vulkan) + Almacenamiento y velocidad
  item(key = "hw_specs_gpu_storage_pair", contentType = "collapsible_card") {
    AdaptiveTwoColumnCardPair(
      isTablet = isTablet,
      first = {
        val badge = if (ext.gpu.vulkanSupported) ext.gpu.vulkanVersionLabel else "OpenGL ES"
        CollapsibleGlassCard(
          title = "Chip gráfico (GPU) y juegos",
          subtitle = "Potencia gráfica real para juegos, animaciones y video",
          summaryBadge = badge,
          initialExpanded = false,
        ) {
          MetricKeyValueRow("Modelo de chip gráfico", ext.gpu.renderer)
          MetricKeyValueRow("Fabricante", ext.gpu.vendor)
          MetricKeyValueRow("Motor gráfico base", ext.gpu.openGlEsVersion)
          if (ext.gpu.maxTextureSizePx > 0) {
            MetricKeyValueRow("Tamaño máximo de textura", "${ext.gpu.maxTextureSizePx} px (más alto = mejor)")
          }
          MetricKeyValueRow(
            "Aceleración moderna Vulkan",
            if (ext.gpu.vulkanSupported) "${ext.gpu.vulkanVersionLabel} • ${ext.gpu.vulkanLevelLabel}" else "No soportada",
          )
        }
      },
      second = {
        val speed = ext.storageSpeed
        val badge =
          if (speed.tested) String.format(Locale.getDefault(), "%.0f MB/s", speed.readSpeedMbPerSec)
          else "${ext.storageVolumes.size.coerceAtLeast(1)} unidad"
        CollapsibleGlassCard(
          title = "Almacenamiento y velocidad",
          subtitle = "Unidades detectadas y prueba rápida segura sin tocar tus archivos",
          summaryBadge = badge,
          initialExpanded = speed.tested,
        ) {
          ext.storageVolumes.forEach { vol ->
            val spaceLabel =
              if (vol.totalBytes > 0L) "${formatBytesReadable(vol.freeBytes)} libres de ${formatBytesReadable(vol.totalBytes)}"
              else vol.stateLabel
            val tag = if (vol.isRemovable) "${vol.description} (extraíble)" else vol.description
            MetricKeyValueRow(tag, spaceLabel)
          }

          Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))
          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
          Spacer(modifier = Modifier.height(NextToolsSpacing.inlineGap))
          Text(text = speed.statusMessage, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
          if (speed.tested) {
            Spacer(modifier = Modifier.height(NextToolsSpacing.inlineGap))
            MetricKeyValueRow("Velocidad de guardado", String.format(Locale.getDefault(), "%.0f MB/s (ideal > 100 MB/s)", speed.writeSpeedMbPerSec))
            MetricKeyValueRow("Velocidad de lectura", String.format(Locale.getDefault(), "%.0f MB/s (ideal > 200 MB/s)", speed.readSpeedMbPerSec))
            MetricKeyValueRow("Evaluación", speed.verdictLabel)
          }
          Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))
          TactileFilledTonalButton(
            onClick = bindings.onRunStorageSpeedTest,
            enabled = !bindings.isRunningStorageSpeedTest,
            modifier = Modifier.fillMaxWidth(),
            contentPadding = CompactButtonPadding,
          ) {
            Text(
              text = if (bindings.isRunningStorageSpeedTest) "Midiendo velocidad..." else "Medir velocidad (8 MB seguro)",
              style = MaterialTheme.typography.labelLarge,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      },
    )
  }

  // Par 2: Periféricos Audio/USB/Bluetooth + Seguridad física y margen térmico/ADPF
  item(key = "hw_specs_peripherals_security_pair", contentType = "collapsible_card") {
    AdaptiveTwoColumnCardPair(
      isTablet = isTablet,
      first = {
        val p = ext.peripherals
        val btSummary =
          when {
            p.bluetoothLeAudioSupported -> "Bluetooth LE Audio"
            p.bluetoothLeSupported -> "Bluetooth bajo consumo (BLE)"
            p.bluetoothSupported -> "Bluetooth estándar"
            else -> "No disponible"
          }
        CollapsibleGlassCard(
          title = "Audio, USB y Bluetooth",
          subtitle = "Salidas de sonido, micrófonos y accesorios conectados",
          summaryBadge = "${p.activeOutputDevices.size} salidas",
          initialExpanded = false,
        ) {
          MetricKeyValueRow("Salidas de sonido", p.activeOutputDevices.ifEmpty { listOf("Altavoz estándar") }.joinToString(" • "))
          MetricKeyValueRow("Entradas de micrófono", p.activeInputDevices.ifEmpty { listOf("Micrófono estándar") }.joinToString(" • "))
          MetricKeyValueRow("Accesorios USB conectados", p.connectedUsbDevices.ifEmpty { listOf("Ninguno conectado ahora") }.joinToString(" • "))
          MetricKeyValueRow("Soporte Bluetooth", btSummary)
        }
      },
      second = {
        val sec = ext.securityHardware
        CollapsibleGlassCard(
          title = "Seguridad física y capacidades",
          subtitle = "Bloqueo del equipo, pagos sin contacto, eSIM y margen de calor",
          summaryBadge = if (sec.screenLockSecured) "Protegido" else "Revisar",
          initialExpanded = false,
        ) {
          MetricKeyValueRow("Bloqueo de pantalla (PIN/huella)", if (sec.screenLockSecured) "Activado (recomendado)" else "Sin bloqueo activo")
          MetricKeyValueRow("Chip de seguridad física (StrongBox)", if (sec.strongBoxKeystore) "Sí (protección bancaria por chip)" else "Estándar por sistema")
          val bioParts = buildList {
            if (sec.biometricFingerprint) add("Huella")
            if (sec.biometricFace) add("Rostro")
          }
          MetricKeyValueRow("Biometría disponible", bioParts.ifEmpty { listOf("Solo PIN / patrón") }.joinToString(" y "))
          MetricKeyValueRow(
            "Pagos sin contacto (NFC)",
            when {
              sec.nfcSupported && sec.nfcPaymentsHce -> "Compatible con pagos"
              sec.nfcSupported -> "Solo lectura NFC"
              else -> "No disponible"
            },
          )
          val radioParts = buildList {
            if (sec.esimSupported) add("eSIM digital")
            if (sec.uwbSupported) add("UWB precisión")
            if (sec.wifiDirectSupported) add("Wi-Fi Direct")
          }
          if (radioParts.isNotEmpty()) MetricKeyValueRow("Funciones inalámbricas extra", radioParts.joinToString(" • "))
          if (ext.thermalHeadroom10sPct != null || ext.thermalHeadroom30sPct != null || ext.thermalHeadroom60sPct != null) {
            val parts = buildList {
              ext.thermalHeadroom10sPct?.let { add("10 s: $it%") }
              ext.thermalHeadroom30sPct?.let { add("30 s: $it%") }
              ext.thermalHeadroom60sPct?.let { add("60 s: $it%") }
            }
            MetricKeyValueRow("Uso del margen de calor (ideal < 75%)", parts.joinToString(" • "))
          }
          val perf = ext.adaptivePerformance
          val arrLabel =
            if (perf.arrSupported) {
              val nHz = perf.suggestedNormalHz?.let { "${it.toInt()} Hz" } ?: "Auto"
              val hHz = perf.suggestedHighHz?.let { "${it.toInt()} Hz" } ?: "120 Hz"
              "Compatible ($nHz / $hHz)"
            } else {
              "Estándar del panel"
            }
          MetricKeyValueRow("Refresco adaptativo (ARR)", arrLabel)
          if (perf.cpuHeadroomPct != null || perf.gpuHeadroomPct != null) {
            val headroomParts = buildList {
              perf.cpuHeadroomPct?.let { add("CPU $it%") }
              perf.gpuHeadroomPct?.let { add("GPU $it%") }
            }
            MetricKeyValueRow("Margen disponible (ADPF)", "${headroomParts.joinToString(" • ")} — ${perf.verdictLabel}")
          }
          val envSensors = buildList {
            if (sec.ambientTempSensorPresent) add("Temperatura ambiente")
            if (sec.humiditySensorPresent) add("Humedad relativa")
          }
          MetricKeyValueRow("Sensores ambientales físicos", envSensors.ifEmpty { listOf("No incluidos en este modelo") }.joinToString(" • "))
        }
      },
    )
  }
}
