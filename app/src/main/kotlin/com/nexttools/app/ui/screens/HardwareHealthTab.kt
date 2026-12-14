package com.nexttools.app.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexttools.app.NextToolsApplication
import com.nexttools.app.core.notification.SystemNotificationHelper
import com.nexttools.app.core.notification.TaskNotificationStatus
import com.nexttools.app.domain.insights.HealthMood
import com.nexttools.app.domain.insights.HumanDeviceSummary
import com.nexttools.app.domain.model.DeviceCapabilitiesSnapshot
import com.nexttools.app.domain.model.GovernanceStatus
import com.nexttools.app.domain.model.GovernanceTier
import com.nexttools.app.domain.model.HardwareSnapshot
import com.nexttools.app.domain.model.LocalAlertConfig
import com.nexttools.app.ui.components.BentoGlassTile
import com.nexttools.app.ui.components.EqualHeightBentoRow
import com.nexttools.app.ui.components.ExpandableTechnicalSection
import com.nexttools.app.ui.components.GlassCard
import com.nexttools.app.ui.components.HealthScoreRing
import com.nexttools.app.ui.components.LiveSparklineCanvas
import com.nexttools.app.ui.components.MetricKeyValueRow
import com.nexttools.app.ui.components.formatBytesReadable
import java.util.Locale

/**
 * Sub-pestaña 0 de Mi Equipo (v2.1.0): Jerarquía visual limpia en 3 niveles sin duplicar datos.
 * 1) Tarjeta resumen ordenada · 2) Mosaicos Bento 2x2 · 3) Salud real de batería con gráficas colapsables.
 */
fun LazyListScope.hardwareHealthItems(
  isTablet: Boolean,
  friendlyDeviceName: String,
  snapshot: HardwareSnapshot,
  summary: HumanDeviceSummary,
  activeAlerts: List<String>,
  governance: GovernanceStatus,
  deviceCapabilities: DeviceCapabilitiesSnapshot,
  batteryTempHistory: List<Float>,
  batteryPowerHistory: List<Float>,
  alertConfig: LocalAlertConfig,
  onOptimizeMemoryClick: () -> Unit,
  onSaveSnapshotClick: () -> Unit,
  onOpenHardwareCheck: () -> Unit,
  onUpdateAlertConfig: (LocalAlertConfig) -> Unit,
) {
  if (activeAlerts.isNotEmpty()) {
    item {
      GlassCard(title = "Aviso Preventivo") {
        activeAlerts.forEach { msg ->
          Text(
            text = "• $msg",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            fontWeight = FontWeight.SemiBold,
          )
          Spacer(modifier = Modifier.height(4.dp))
        }
      }
    }
  }

  // 1. Tarjeta principal con jerarquía clara: Anillo + Modelo + Estado breve + 1 sola fila de acciones
  item {
    val tierShort =
      when (governance.activeTier) {
        GovernanceTier.NIVEL_3_ROOT -> "Root activo"
        GovernanceTier.NIVEL_2_SHIZUKU -> "Shizuku listo"
        GovernanceTier.NIVEL_1_ESTANDAR -> "Modo Estándar"
      }
    val thermalShort =
      if (deviceCapabilities.thermalStatus.statusCode == 0) "Sin freno térmico"
      else deviceCapabilities.thermalStatus.label
    val statusPhrase =
      when (summary.mood) {
        HealthMood.OPTIMO -> "Rendimiento fluido y temperatura estable"
        HealthMood.ATENCION -> "Estable, con recursos exigidos"
        HealthMood.ALERTA -> "Requiere atención térmica o de espacio"
      }

    GlassCard {
      Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        HealthScoreRing(score = summary.score, mood = summary.mood)
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = friendlyDeviceName,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Spacer(modifier = Modifier.height(4.dp))
          Text(
            text = statusPhrase,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
          Spacer(modifier = Modifier.height(8.dp))
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
          ) {
            Text(
              text = "$tierShort • $thermalShort",
              style = MaterialTheme.typography.labelSmall,
              color =
                if (deviceCapabilities.thermalStatus.statusCode >= 2) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.primary,
              fontWeight = FontWeight.SemiBold,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            )
          }
        }
      }

      Spacer(modifier = Modifier.height(14.dp))
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
          onClick = onOptimizeMemoryClick,
          enabled = !governance.isExecutingAction,
          modifier = Modifier.weight(1.18f),
          contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
        ) {
          Text(if (governance.isExecutingAction) "Limpiando..." else "Limpieza Rápida", maxLines = 1)
        }
        FilledTonalButton(
          onClick = onOpenHardwareCheck,
          modifier = Modifier.weight(1.05f),
          contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
        ) {
          Text("Chequeo (7)", maxLines = 1)
        }
        OutlinedButton(
          onClick = onSaveSnapshotClick,
          modifier = Modifier.weight(0.85f),
          contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
        ) {
          Text("Guardar", maxLines = 1)
        }
      }
    }
  }

  // 2. Cuadrícula Bento 2x2 limpia (cero cifras repetidas entre título y nota)
  val batteryMain = "${snapshot.batteryPercent}%"
  val wattsPart =
    if (snapshot.batteryPowerWatts >= 0.4f) {
      String.format(Locale.getDefault(), "%.1f W", snapshot.batteryPowerWatts)
    } else snapshot.batteryChargeSource
  val batteryNote =
    if (snapshot.batteryEtaLabel.isNotBlank()) "${snapshot.batteryEtaLabel} • $wattsPart"
    else "${snapshot.batteryChargeSource} • $wattsPart"

  val tempMain = String.format(Locale.getDefault(), "%.1f °C", snapshot.batteryTempCelsius)
  val cpuAndTempNote =
    String.format(
      Locale.getDefault(),
      "CPU %.0f%% • %s",
      snapshot.estimatedCpuLoadPercent,
      snapshot.governor.ifBlank { "auto" },
    )

  val ramMain =
    if (snapshot.totalRamMb > 0L) {
      String.format(Locale.getDefault(), "%.1f / %.1f GB", snapshot.usedRamMb / 1024f, snapshot.totalRamMb / 1024f)
    } else String.format(Locale.getDefault(), "%.0f%%", snapshot.ramUsagePercent)
  val ramNote =
    String.format(Locale.getDefault(), "%.0f%% en uso • %d MB libres", snapshot.ramUsagePercent, snapshot.availableRamMb)

  val storageMain = formatBytesReadable(snapshot.internalFreeBytes)
  val storageNote =
    String.format(
      Locale.getDefault(),
      "%.0f%% ocupado de %s",
      snapshot.internalUsagePercent,
      formatBytesReadable(snapshot.internalTotalBytes),
    )

  if (isTablet) {
    item {
      EqualHeightBentoRow {
        BentoGlassTile("Batería", batteryMain, batteryNote, Modifier.weight(1f))
        BentoGlassTile("Térmica y CPU", tempMain, cpuAndTempNote, Modifier.weight(1f))
        BentoGlassTile("Memoria RAM", ramMain, ramNote, Modifier.weight(1f))
        BentoGlassTile("Espacio Libre", storageMain, storageNote, Modifier.weight(1f))
      }
    }
  } else {
    item {
      EqualHeightBentoRow {
        BentoGlassTile("Batería", batteryMain, batteryNote, Modifier.weight(1f))
        BentoGlassTile("Térmica y CPU", tempMain, cpuAndTempNote, Modifier.weight(1f))
      }
    }
    item {
      EqualHeightBentoRow {
        BentoGlassTile("Memoria RAM", ramMain, ramNote, Modifier.weight(1f))
        BentoGlassTile("Espacio Libre", storageMain, storageNote, Modifier.weight(1f))
      }
    }
  }

  // 3. Salud de Batería concisa con gráficas y alertas bajo revelación progresiva
  item {
    GlassCard(title = "Salud de Batería") {
      val capacityValue =
        when {
          snapshot.batteryEstimatedFullMah > 0 &&
            snapshot.batteryDesignCapacityMah > 0 &&
            snapshot.batteryEstimatedFullMah != snapshot.batteryDesignCapacityMah -> {
            val healthPct =
              ((snapshot.batteryEstimatedFullMah.toFloat() / snapshot.batteryDesignCapacityMah.toFloat()) * 100f)
                .toInt()
                .coerceIn(50, 105)
            "~${snapshot.batteryEstimatedFullMah} / ${snapshot.batteryDesignCapacityMah} mAh ($healthPct%)"
          }
          snapshot.batteryDesignCapacityMah > 0 -> "${snapshot.batteryDesignCapacityMah} mAh (nominal)"
          snapshot.batteryEstimatedFullMah > 0 -> "~${snapshot.batteryEstimatedFullMah} mAh"
          else -> "No reportada por kernel"
        }
      MetricKeyValueRow("Capacidad", capacityValue)

      val healthAndCycles =
        if (snapshot.batteryCycleCount != null) {
          "${snapshot.batteryHealth} • ${snapshot.batteryCycleCount} ciclos (${snapshot.batteryTechnology})"
        } else {
          "${snapshot.batteryHealth} (${snapshot.batteryTechnology})"
        }
      MetricKeyValueRow("Estado físico", healthAndCycles)

      val electricalInfo =
        buildString {
          snapshot.batteryRatePercentPerHour?.let {
            append(String.format(Locale.getDefault(), "%+.1f %%/h • ", it))
          }
          append("${snapshot.batteryVoltageMv} mV")
        }
      MetricKeyValueRow(" Flujo eléctrico".trim(), electricalInfo)

      if (batteryTempHistory.size >= 2 || batteryPowerHistory.size >= 2) {
        Spacer(modifier = Modifier.height(10.dp))
        ExpandableTechnicalSection(toggleTitle = "Ver gráficas en vivo (Watts y °C)") {
          LiveSparklineCanvas(
            label = if (snapshot.batteryCharging) "Potencia de Carga" else "Consumo Instantáneo",
            samples = batteryPowerHistory,
            unit = "W",
            lineColor = Color(0xFF22D3EE),
            minBound = 0f,
          )
          Spacer(modifier = Modifier.height(10.dp))
          LiveSparklineCanvas(
            label = "Temperatura Batería",
            samples = batteryTempHistory,
            unit = "°C",
            lineColor = Color(0xFFF59E0B),
            minBound = 20f,
            maxBound = 48f,
          )
        }
      }

      Spacer(modifier = Modifier.height(8.dp))
      ExpandableTechnicalSection(toggleTitle = "Colores Material 3, alertas y notificaciones") {
        val ctx = LocalContext.current
        val notifHelper =
          androidx.compose.runtime.remember(ctx) {
            (ctx.applicationContext as? NextToolsApplication)?.container?.notificationHelper
              ?: SystemNotificationHelper(ctx.applicationContext)
          }
        val notifLauncher =
          rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
              notifHelper.notifyTaskStatus(
                notificationId = SystemNotificationHelper.ID_TEST_ALERT,
                taskTitle = "Notificaciones de NextTools",
                status = TaskNotificationStatus.COMPLETADA,
                detail = "Canal en español activo: recibirás el estado real de tus auditorías, limpiezas, pruebas de red y alertas de batería.",
              )
            }
          }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
              Text("Colores dinámicos (Material 3)", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
              Text(
                "Adapta la interfaz a tu fondo de pantalla en Android 12+",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Switch(
              checked = alertConfig.dynamicColorEnabled,
              onCheckedChange = { onUpdateAlertConfig(alertConfig.copy(dynamicColorEnabled = it)) },
            )
          }
          Spacer(modifier = Modifier.height(6.dp))
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text("Avisos preventivos locales", style = MaterialTheme.typography.bodyMedium)
          Switch(
            checked = alertConfig.alertsEnabled,
            onCheckedChange = { onUpdateAlertConfig(alertConfig.copy(alertsEnabled = it)) },
          )
        }
        Spacer(modifier = Modifier.height(6.dp))
        OutlinedButton(
          onClick = {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notifHelper.hasNotificationPermission()) {
              notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
              notifHelper.notifyTaskStatus(
                notificationId = SystemNotificationHelper.ID_TEST_ALERT,
                taskTitle = "Prueba de Notificación",
                status = TaskNotificationStatus.COMPLETADA,
                detail = "Canal nativo en español operativo • Batería a ${snapshot.batteryTempCelsius} °C (${snapshot.batteryPercent}%).",
              )
            }
          },
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text("Probar / Activar Notificación en Barra Android")
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text("Umbral de temperatura:", style = MaterialTheme.typography.labelMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          listOf(39f, 42f, 45f).forEach { temp ->
            FilterChip(
              selected = alertConfig.thermalThresholdCelsius == temp,
              onClick = { onUpdateAlertConfig(alertConfig.copy(thermalThresholdCelsius = temp)) },
              label = { Text("${temp.toInt()} °C") },
            )
          }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text("Mínimo de carga rápida:", style = MaterialTheme.typography.labelMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          listOf(5f, 8f, 15f).forEach { watts ->
            FilterChip(
              selected = alertConfig.minChargerWattsThreshold == watts,
              onClick = { onUpdateAlertConfig(alertConfig.copy(minChargerWattsThreshold = watts)) },
              label = { Text("${watts.toInt()} W") },
            )
          }
        }
      }
    }
  }
}
