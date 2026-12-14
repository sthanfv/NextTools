package com.nexttools.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nexttools.app.domain.insights.HumanInsightsEngine
import com.nexttools.app.domain.model.GovernanceStatus
import com.nexttools.app.domain.model.HardwareSnapshot
import com.nexttools.app.ui.components.AdaptiveScreenContainer
import com.nexttools.app.ui.components.BentoGlassTile
import com.nexttools.app.ui.components.EqualHeightBentoRow
import com.nexttools.app.ui.components.ExpandableTechnicalSection
import com.nexttools.app.ui.components.GlassCard
import com.nexttools.app.ui.components.HealthScoreRing
import com.nexttools.app.ui.components.LabeledProgressMeter
import com.nexttools.app.ui.components.LiquidGlassBackground
import com.nexttools.app.ui.components.MetricKeyValueRow
import com.nexttools.app.ui.components.ToolHintPill
import com.nexttools.app.ui.components.formatBytesReadable
import com.nexttools.app.ui.theme.NextToolsTheme
import java.util.Locale

/**
 * Pestaña 1 (Mi Equipo): Nombre comercial real, acciones de gobernanza seguras (3 niveles),
 * mosaicos Bento de altura idéntica y soporte adaptativo para Celular y Tablet.
 */
@Composable
fun HardwareScreen(
  snapshot: HardwareSnapshot,
  governance: GovernanceStatus,
  onOptimizeMemoryClick: () -> Unit,
  onSelectCpuProfile: (String) -> Unit,
  onSaveSnapshotClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val summary = remember(snapshot) { HumanInsightsEngine.evaluateDevice(snapshot) }
  val friendlyDeviceName =
    snapshot.commercialName.ifBlank {
      "${snapshot.deviceManufacturer} ${snapshot.deviceModel}".trim().ifEmpty { "Mi Dispositivo Android" }
    }

  AdaptiveScreenContainer(modifier = modifier) { isTablet ->
    LazyColumn(
      modifier = Modifier.fillMaxSize(),
      contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      // 1. Tarjeta Principal de Bienestar + Acción Directa de Optimización
      item {
        GlassCard {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            HealthScoreRing(score = summary.score, mood = summary.mood)
            Spacer(modifier = Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = friendlyDeviceName,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
              )
              Spacer(modifier = Modifier.height(4.dp))
              Text(
                text = summary.headline,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
              )
              Spacer(modifier = Modifier.height(4.dp))
              Text(
                text = summary.subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }

          Spacer(modifier = Modifier.height(14.dp))
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Button(
              onClick = onOptimizeMemoryClick,
              enabled = !governance.isExecutingAction,
              modifier = Modifier.weight(1.3f),
            ) {
              Text(
                if (governance.isExecutingAction) "Optimizando..."
                else "Liberar Memoria Ahora"
              )
            }
            FilledTonalButton(
              onClick = onSaveSnapshotClick,
              modifier = Modifier.weight(1f),
            ) {
              Text("Guardar Estado")
            }
          }

          if (!governance.lastActionReport.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(10.dp))
            ToolHintPill(text = governance.lastActionReport)
          }
        }
      }

      // 2. Cuadrícula Bento 100% Simétrica (4 columnas en Tablet, 2x2 de igual alto en Celular)
      if (isTablet) {
        item {
          EqualHeightBentoRow {
            BentoGlassTile(
              label = "Batería",
              mainValue = "${snapshot.batteryPercent}%",
              humanNote = summary.batteryBadge,
              modifier = Modifier.weight(1f),
            )
            BentoGlassTile(
              label = "Temperatura",
              mainValue = String.format(Locale.getDefault(), "%.1f °C", snapshot.batteryTempCelsius),
              humanNote =
                if (snapshot.batteryTempCelsius < 38f) "Fresca y segura" else "Templada en uso",
              modifier = Modifier.weight(1f),
            )
            BentoGlassTile(
              label = "Memoria RAM",
              mainValue = String.format(Locale.getDefault(), "%.0f%% usada", snapshot.ramUsagePercent),
              humanNote = summary.memoryBadge,
              modifier = Modifier.weight(1f),
            )
            BentoGlassTile(
              label = "Espacio Libre",
              mainValue = formatBytesReadable(snapshot.internalFreeBytes),
              humanNote =
                if (snapshot.internalUsagePercent < 85f) "Amplio para fotos y apps"
                else "Conviene liberar espacio",
              modifier = Modifier.weight(1f),
            )
          }
        }
      } else {
        item {
          EqualHeightBentoRow {
            BentoGlassTile(
              label = "Batería",
              mainValue = "${snapshot.batteryPercent}%",
              humanNote = summary.batteryBadge,
              modifier = Modifier.weight(1f),
            )
            BentoGlassTile(
              label = "Temperatura",
              mainValue = String.format(Locale.getDefault(), "%.1f °C", snapshot.batteryTempCelsius),
              humanNote =
                if (snapshot.batteryTempCelsius < 38f) "Fresca y segura" else "Templada en uso",
              modifier = Modifier.weight(1f),
            )
          }
        }
        item {
          EqualHeightBentoRow {
            BentoGlassTile(
              label = "Memoria RAM",
              mainValue = String.format(Locale.getDefault(), "%.0f%% usada", snapshot.ramUsagePercent),
              humanNote = summary.memoryBadge,
              modifier = Modifier.weight(1f),
            )
            BentoGlassTile(
              label = "Espacio Libre",
              mainValue = formatBytesReadable(snapshot.internalFreeBytes),
              humanNote =
                if (snapshot.internalUsagePercent < 85f) "Amplio para fotos y apps"
                else "Conviene liberar espacio",
              modifier = Modifier.weight(1f),
            )
          }
        }
      }

      // 3. Centro de Gobernanza Adaptativa de 3 Niveles
      item {
        GlassCard(
          title = "Centro de Control y Gobernanza",
          subtitle = "${governance.activeTier.title} (${governance.activeTier.badge})",
        ) {
          val tierExplanation =
            when {
              governance.hasRootAccess ->
                "Acceso Superusuario activo: puedes cambiar el perfil real del procesador y ejecutar mantenimiento profundo de memoria UFS."
              governance.isShizukuInstalled ->
                "Shizuku detectado en el equipo: listo para puente de depuración sin Root."
              else ->
                "Protección activa para equipos sin Root: cierra apps secundarias y limpia temporales sin riesgo de bloquear el sistema. Si instalas la app en un equipo con Root/KernelSU, desbloqueará automáticamente los perfiles del procesador."
            }
          ToolHintPill(text = tierExplanation)

          Spacer(modifier = Modifier.height(12.dp))
          Text(
            text = "Perfil de Energía del Procesador (Actual: ${snapshot.governor})",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
          )
          Spacer(modifier = Modifier.height(8.dp))
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            val profiles =
              listOf(
                "powersave" to "Ahorro",
                "schedutil" to "Equilibrado",
                "performance" to "Potencia",
              )
            profiles.forEach { (govKey, label) ->
              val isCurrent = snapshot.governor.equals(govKey, ignoreCase = true)
              if (isCurrent) {
                Button(
                  onClick = { onSelectCpuProfile(govKey) },
                  enabled = governance.hasRootAccess && !governance.isExecutingAction,
                  modifier = Modifier.weight(1f),
                ) {
                  Text(label, maxLines = 1)
                }
              } else {
                OutlinedButton(
                  onClick = { onSelectCpuProfile(govKey) },
                  enabled = governance.hasRootAccess && !governance.isExecutingAction,
                  modifier = Modifier.weight(1f),
                ) {
                  Text(label, maxLines = 1)
                }
              }
            }
          }
        }
      }

      // 4. Capacidad y Acordeón Técnico
      item {
        GlassCard(
          title = "Capacidad y Rendimiento",
          subtitle = "Uso real de almacenamiento, memoria multitarea y procesador",
        ) {
          LabeledProgressMeter(
            label = "Almacenamiento interno ocupado",
            detailText =
              "${formatBytesReadable(snapshot.internalUsedBytes)} / ${formatBytesReadable(snapshot.internalTotalBytes)}",
            percent = snapshot.internalUsagePercent,
          )
          Spacer(modifier = Modifier.height(6.dp))
          LabeledProgressMeter(
            label = "Memoria multitarea activa",
            detailText = "${snapshot.availableRamMb} MB libres",
            percent = snapshot.ramUsagePercent,
          )
          Spacer(modifier = Modifier.height(6.dp))
          LabeledProgressMeter(
            label = "Actividad del procesador",
            detailText = summary.cpuBadge,
            percent = snapshot.estimatedCpuLoadPercent,
          )

          Spacer(modifier = Modifier.height(12.dp))
          ExpandableTechnicalSection(toggleTitle = "Ver ficha de ingeniería (Modelo técnico, Núcleos, Voltaje)") {
            MetricKeyValueRow("Nombre Comercial", friendlyDeviceName)
            MetricKeyValueRow("Código Técnico de Modelo", snapshot.deviceModel)
            MetricKeyValueRow("Versión de Android", "${snapshot.androidVersion} (API ${snapshot.sdkInt})")
            MetricKeyValueRow("Parche de Seguridad", snapshot.securityPatch)
            MetricKeyValueRow("Chip Procesador (SoC)", snapshot.socHardware)
            MetricKeyValueRow("Arquitecturas ABI", snapshot.supportedAbis)
            MetricKeyValueRow("Gobernador del Kernel", snapshot.governor)
            MetricKeyValueRow(
              " telemetría Batería",
              "${snapshot.batteryVoltageMv} mV • ${snapshot.batteryCurrentMa} mA • ${snapshot.batteryHealth}",
            )
            if (snapshot.swapTotalMb > 0L) {
              MetricKeyValueRow(
                "Memoria Virtual (Swap/ZRAM)",
                "${snapshot.swapTotalMb - snapshot.swapFreeMb} / ${snapshot.swapTotalMb} MB",
              )
            }

            Spacer(modifier = Modifier.height(8.dp))
            HorizontalDivider()
            Spacer(modifier = Modifier.height(8.dp))

            snapshot.coreFrequenciesMhz.forEachIndexed { idx, curMhz ->
              val maxMhz = snapshot.coreMaxFrequenciesMhz.getOrElse(idx) { 0L }
              val freqText =
                if (curMhz > 0L && maxMhz > 0L) "$curMhz / $maxMhz MHz"
                else if (curMhz > 0L) "$curMhz MHz"
                else "En ahorro de energía"
              MetricKeyValueRow(label = "Núcleo CPU #${idx + 1}", value = freqText)
            }
          }
        }
      }
    }
  }
}

@Preview(showBackground = true)
@Composable
private fun HardwareScreenPreview() {
  NextToolsTheme(dynamicColor = false) {
    LiquidGlassBackground {
      HardwareScreen(
        snapshot =
          HardwareSnapshot(
            deviceManufacturer = "Xiaomi",
            commercialName = "Xiaomi Redmi Note 10 Pro",
            deviceModel = "M2101K6R",
            androidVersion = "17",
            sdkInt = 37,
            governor = "schedutil",
            totalRamMb = 7820,
            usedRamMb = 4100,
            availableRamMb = 3720,
            ramUsagePercent = 52f,
            internalTotalBytes = 118_000_000_000L,
            internalUsedBytes = 58_000_000_000L,
            internalFreeBytes = 60_000_000_000L,
            internalUsagePercent = 49f,
            batteryPercent = 84,
            batteryTempCelsius = 35.2f,
          ),
        governance = GovernanceStatus(),
        onOptimizeMemoryClick = {},
        onSelectCpuProfile = {},
        onSaveSnapshotClick = {},
      )
    }
  }
}
