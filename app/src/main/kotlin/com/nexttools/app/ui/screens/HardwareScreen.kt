package com.nexttools.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nexttools.app.domain.insights.HumanInsightsEngine
import com.nexttools.app.domain.model.GovernanceStatus
import com.nexttools.app.domain.model.HardwareSnapshot
import com.nexttools.app.domain.model.ManagedAppItem
import com.nexttools.app.ui.components.AdaptiveScreenContainer
import com.nexttools.app.ui.components.BentoGlassTile
import com.nexttools.app.ui.components.EqualHeightBentoRow
import com.nexttools.app.ui.components.ExpandableTechnicalSection
import com.nexttools.app.ui.components.GlassCard
import com.nexttools.app.ui.components.HealthScoreRing
import com.nexttools.app.ui.components.LabeledProgressMeter
import com.nexttools.app.ui.components.LiquidGlassBackground
import com.nexttools.app.ui.components.MetricKeyValueRow
import com.nexttools.app.ui.components.formatBytesReadable
import com.nexttools.app.ui.theme.NextToolsTheme
import java.util.Locale

/**
 * Pestaña 1 (Mi Equipo): Interfaz visual limpia, concisa (cero exceso de texto) y orientada a
 * acciones reales (Optimización + Gestor directo para Detener o Desinstalar aplicaciones).
 */
@Composable
fun HardwareScreen(
  snapshot: HardwareSnapshot,
  governance: GovernanceStatus,
  installedApps: List<ManagedAppItem>,
  onOptimizeMemoryClick: () -> Unit,
  onSelectCpuProfile: (String) -> Unit,
  onStopAppClick: (String) -> Unit,
  onUninstallAppClick: (String) -> Unit,
  onRefreshAppsClick: () -> Unit,
  onSaveSnapshotClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val summary = remember(snapshot) { HumanInsightsEngine.evaluateDevice(snapshot) }
  var showAllApps by rememberSaveable { mutableStateOf(false) }

  val friendlyDeviceName =
    snapshot.commercialName.ifBlank {
      "${snapshot.deviceManufacturer} ${snapshot.deviceModel}".trim().ifEmpty { "Mi Equipo" }
    }

  AdaptiveScreenContainer(modifier = modifier) { isTablet ->
    LazyColumn(
      modifier = Modifier.fillMaxSize(),
      contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      // 1. Resumen Visual Compacto + Acciones Rápidas
      item {
        GlassCard {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            HealthScoreRing(score = summary.score, mood = summary.mood)
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = friendlyDeviceName,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
              )
              Spacer(modifier = Modifier.height(2.dp))
              Text(
                text = summary.headline,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
              )
              Spacer(modifier = Modifier.height(2.dp))
              Text(
                text = governance.activeTier.title,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }

          Spacer(modifier = Modifier.height(12.dp))
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Button(
              onClick = onOptimizeMemoryClick,
              enabled = !governance.isExecutingAction,
              modifier = Modifier.weight(1.3f),
            ) {
              Text(if (governance.isExecutingAction) "Limpiando..." else "Limpiar Temporales")
            }
            FilledTonalButton(
              onClick = onSaveSnapshotClick,
              modifier = Modifier.weight(1f),
            ) {
              Text("Guardar")
            }
          }
        }
      }

      // 2. Cuadrícula Bento Simétrica (4 columnas en Tablet, 2x2 de igual alto en Celular)
      val ramFreeText = "${snapshot.availableRamMb} MB libres de ${snapshot.totalRamMb} MB"
      val storagePctText =
        String.format(
          Locale.getDefault(),
          "%.0f%% usado de %s",
          snapshot.internalUsagePercent,
          formatBytesReadable(snapshot.internalTotalBytes),
        )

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
              humanNote = if (snapshot.batteryTempCelsius < 38f) "Fresca" else "Templada",
              modifier = Modifier.weight(1f),
            )
            BentoGlassTile(
              label = "Memoria RAM",
              mainValue = String.format(Locale.getDefault(), "%.0f%% usada", snapshot.ramUsagePercent),
              humanNote = ramFreeText,
              modifier = Modifier.weight(1f),
            )
            BentoGlassTile(
              label = "Espacio Libre",
              mainValue = formatBytesReadable(snapshot.internalFreeBytes),
              humanNote = storagePctText,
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
              humanNote = if (snapshot.batteryTempCelsius < 38f) "Fresca y normal" else "Templada en uso",
              modifier = Modifier.weight(1f),
            )
          }
        }
        item {
          EqualHeightBentoRow {
            BentoGlassTile(
              label = "Memoria RAM",
              mainValue = String.format(Locale.getDefault(), "%.0f%% usada", snapshot.ramUsagePercent),
              humanNote = ramFreeText,
              modifier = Modifier.weight(1f),
            )
            BentoGlassTile(
              label = "Espacio Libre",
              mainValue = formatBytesReadable(snapshot.internalFreeBytes),
              humanNote = storagePctText,
              modifier = Modifier.weight(1f),
            )
          }
        }
      }

      // 3. Acción Real: Gestor Directo de Aplicaciones (Detener / Desinstalar apps pesadas)
      item {
        GlassCard(
          title = "Gestor de Aplicaciones (${installedApps.size})",
          subtitle = "Detén procesos pesados o desinstala apps que ocupan espacio",
        ) {
          val displayedApps = if (showAllApps) installedApps.take(25) else installedApps.take(5)
          if (displayedApps.isEmpty()) {
            Text(
              text = "Cargando aplicaciones instaladas...",
              style = MaterialTheme.typography.bodyMedium,
            )
          } else {
            displayedApps.forEachIndexed { idx, app ->
              if (idx > 0) {
                HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
              }
              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                  Text(
                    text = app.appName,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                  Text(
                    text =
                      String.format(
                        Locale.getDefault(),
                        "%.1f MB • %s",
                        app.sizeMb,
                        if (app.isSystemApp) "Sistema" else "Instalada",
                      ),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                  FilledTonalButton(
                    onClick = { onStopAppClick(app.packageName) },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                  ) {
                    Text("Detener", style = MaterialTheme.typography.labelMedium)
                  }
                  if (!app.isSystemApp) {
                    OutlinedButton(
                      onClick = { onUninstallAppClick(app.packageName) },
                      contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                      Text("Borrar", style = MaterialTheme.typography.labelMedium)
                    }
                  }
                }
              }
            }

            Spacer(modifier = Modifier.height(6.dp))
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              if (installedApps.size > 5) {
                TextButton(onClick = { showAllApps = !showAllApps }) {
                  Text(if (showAllApps) "Mostrar menos" else "Ver más apps (${installedApps.size})")
                }
              }
              TextButton(onClick = onRefreshAppsClick) {
                Text("Actualizar lista")
              }
            }
          }
        }
      }

      // 4. Barras Claras con Porcentaje Explícito + Perfiles CPU y Ficha Técnica
      item {
        GlassCard(title = "Uso de Recursos y Procesador") {
          LabeledProgressMeter(
            label = "Almacenamiento ocupado",
            detailText =
              String.format(
                Locale.getDefault(),
                "%.0f%% (%s libres)",
                snapshot.internalUsagePercent,
                formatBytesReadable(snapshot.internalFreeBytes),
              ),
            percent = snapshot.internalUsagePercent,
          )
          LabeledProgressMeter(
            label = "Memoria RAM ocupada",
            detailText =
              String.format(
                Locale.getDefault(),
                "%.0f%% (%d MB libres)",
                snapshot.ramUsagePercent,
                snapshot.availableRamMb,
              ),
            percent = snapshot.ramUsagePercent,
          )
          LabeledProgressMeter(
            label = "Carga del procesador",
            detailText =
              String.format(Locale.getDefault(), "%.0f%% (%s)", snapshot.estimatedCpuLoadPercent, snapshot.governor),
            percent = snapshot.estimatedCpuLoadPercent,
          )

          Spacer(modifier = Modifier.height(10.dp))
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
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
              text = "Perfiles de CPU: se activan automáticamente en equipos con Root / KernelSU.",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }

          Spacer(modifier = Modifier.height(12.dp))
          ExpandableTechnicalSection(toggleTitle = "Ver ficha técnica (8 núcleos, modelo, voltaje)") {
            MetricKeyValueRow("Modelo técnico", snapshot.deviceModel)
            MetricKeyValueRow("Android / API", "${snapshot.androidVersion} (API ${snapshot.sdkInt})")
            MetricKeyValueRow("Chip SoC", snapshot.socHardware)
            MetricKeyValueRow("Batería eléctrica", "${snapshot.batteryVoltageMv} mV • ${snapshot.batteryCurrentMa} mA")
            if (snapshot.swapTotalMb > 0L) {
              MetricKeyValueRow("ZRAM / Swap", "${snapshot.swapTotalMb - snapshot.swapFreeMb} / ${snapshot.swapTotalMb} MB")
            }
            Spacer(modifier = Modifier.height(6.dp))
            HorizontalDivider()
            Spacer(modifier = Modifier.height(6.dp))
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
            governor = "schedutil",
            totalRamMb = 5497,
            usedRamMb = 5040,
            availableRamMb = 457,
            ramUsagePercent = 92f,
            internalTotalBytes = 115_000_000_000L,
            internalUsedBytes = 26_000_000_000L,
            internalFreeBytes = 89_000_000_000L,
            internalUsagePercent = 23f,
            batteryPercent = 45,
            batteryTempCelsius = 35.0f,
          ),
        governance = GovernanceStatus(),
        installedApps =
          listOf(
            ManagedAppItem("Brave Browser", "com.brave.browser", 164.3f, false),
            ManagedAppItem("Telegram", "org.telegram.messenger", 88.2f, false),
          ),
        onOptimizeMemoryClick = {},
        onSelectCpuProfile = {},
        onStopAppClick = {},
        onUninstallAppClick = {},
        onRefreshAppsClick = {},
        onSaveSnapshotClick = {},
      )
    }
  }
}
