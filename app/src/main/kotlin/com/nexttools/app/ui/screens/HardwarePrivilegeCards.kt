package com.nexttools.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.lazy.LazyListScope
import com.nexttools.app.core.privilege.PowerRootGuard
import com.nexttools.app.domain.insights.HumanFriendlyLabels
import com.nexttools.app.domain.model.DeepBatteryReport
import com.nexttools.app.domain.model.PowerRootStatus
import com.nexttools.app.domain.model.PrivilegeBridgeState
import com.nexttools.app.ui.components.AdaptiveActionRow
import com.nexttools.app.ui.components.CollapsibleGlassCard
import com.nexttools.app.ui.components.CompactButtonPadding
import com.nexttools.app.ui.components.ExpandableTechnicalSection
import com.nexttools.app.ui.components.MetricKeyValueRow
import com.nexttools.app.ui.components.PrivilegeStatusBanner
import com.nexttools.app.ui.components.TactileButton
import com.nexttools.app.ui.components.TactileFilledTonalButton
import com.nexttools.app.ui.components.TactileFilterChip
import com.nexttools.app.ui.components.TactileOutlinedButton
import com.nexttools.app.ui.theme.NextToolsSpacing
import kotlin.math.roundToInt

/**
 * Agrupa en LazyListScope las tarjetas colapsables de herramientas avanzadas y cuidado de batería.
 */
internal fun LazyListScope.hardwarePrivilegeSectionItems(
  privilegeState: PrivilegeBridgeState,
  deepBatteryReport: DeepBatteryReport,
  isRunningDeepBattery: Boolean,
  powerRootStatus: PowerRootStatus,
  isRunningPowerRoot: Boolean,
  onRequestShizukuPermission: () -> Unit,
  onRefreshPrivilegeState: () -> Unit,
  onRunDeepBatteryAudit: () -> Unit,
  onRefreshRootStatus: () -> Unit,
  onApplyChargeLimit: (Int) -> Unit,
  onScanRootOrphans: () -> Unit,
  onDeleteRootOrphan: (String) -> Unit,
  onApplyRootGovernor: (String) -> Unit,
) {
  item(key = "privilege_center_card", contentType = "collapsible_card") {
    PrivilegeCenterCard(
      privilegeState = privilegeState,
      onRequestShizukuPermission = onRequestShizukuPermission,
      onRefreshPrivilegeState = onRefreshPrivilegeState,
      onRefreshRootStatus = onRefreshRootStatus,
    )
  }
  item(key = "deep_battery_card", contentType = "collapsible_card") {
    DeepBatteryDiagnosticsCard(
      report = deepBatteryReport,
      isRunningAudit = isRunningDeepBattery,
      shizukuReady = privilegeState.shizukuBinderAlive && privilegeState.shizukuPermissionGranted,
      onRunDeepBatteryAudit = onRunDeepBatteryAudit,
    )
  }
  if (powerRootStatus.isPowerBuild) {
    item(key = "power_root_card", contentType = "collapsible_card") {
      PowerRootControlCard(
        status = powerRootStatus,
        isBusy = isRunningPowerRoot,
        onRefreshRoot = onRefreshRootStatus,
        onApplyChargeLimit = onApplyChargeLimit,
        onScanOrphans = onScanRootOrphans,
        onDeleteOrphan = onDeleteRootOrphan,
        onApplyGovernor = onApplyRootGovernor,
      )
    }
  }
}

/**
 * Tarjeta colapsable de funciones según los permisos activos del teléfono.
 */
@Composable
internal fun PrivilegeCenterCard(
  privilegeState: PrivilegeBridgeState,
  onRequestShizukuPermission: () -> Unit,
  onRefreshPrivilegeState: () -> Unit,
  onRefreshRootStatus: () -> Unit = {},
) {
  CollapsibleGlassCard(
    title = "Funciones avanzadas",
    subtitle = privilegeState.statusSummary,
    summaryBadge = privilegeState.activeTier.label,
    initialExpanded = privilegeState.shizukuBinderAlive && !privilegeState.shizukuPermissionGranted,
  ) {
    PrivilegeStatusBanner(privilegeState = privilegeState)
    Spacer(modifier = Modifier.height(NextToolsSpacing.inlineGap))
    MetricKeyValueRow("Modo normal", "Listo (espacio por app, Wi-Fi, señal móvil y bloqueo de Internet)")
    val shizukuStatusText =
      when {
        privilegeState.shizukuBinderAlive && privilegeState.shizukuPermissionGranted -> "Activo y listo (Nivel 2)"
        privilegeState.shizukuBinderAlive -> "Encendido, listo para autorizar"
        privilegeState.shizukuInstalled -> "Instalado, falta encenderlo"
        else -> "No instalado (opcional)"
      }
    MetricKeyValueRow("Modo avanzado (Shizuku)", shizukuStatusText)
    if (privilegeState.rootBuildEnabled) {
      MetricKeyValueRow("Control total (Root)", if (privilegeState.rootGranted) "Activo (Nivel 3)" else "Disponible sin permiso")
    }

    Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))
    if (privilegeState.shizukuBinderAlive && !privilegeState.shizukuPermissionGranted) {
      AdaptiveActionRow(
        primary = { mod ->
          TactileButton(
            onClick = onRequestShizukuPermission,
            modifier = mod,
            contentPadding = CompactButtonPadding,
          ) {
            Text(
              "Activar permiso",
              style = MaterialTheme.typography.labelLarge,
              maxLines = 1,
              softWrap = false,
              overflow = TextOverflow.Ellipsis,
            )
          }
        },
        secondary = { mod ->
          TactileOutlinedButton(
            onClick = onRefreshPrivilegeState,
            modifier = mod,
            contentPadding = CompactButtonPadding,
          ) {
            Text(
              "Comprobar estado",
              style = MaterialTheme.typography.labelLarge,
              maxLines = 1,
              softWrap = false,
              overflow = TextOverflow.Ellipsis,
            )
          }
        },
      )
    } else {
      TactileOutlinedButton(
        onClick = onRefreshPrivilegeState,
        modifier = Modifier.fillMaxWidth(),
        contentPadding = CompactButtonPadding,
      ) {
        Text(
          "Comprobar estado",
          style = MaterialTheme.typography.labelLarge,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }

    if (!privilegeState.shizukuPermissionGranted) {
      Spacer(modifier = Modifier.height(NextToolsSpacing.inlineGap))
      ExpandableTechnicalSection(toggleTitle = "Guía rápida: cómo activar Shizuku en 3 pasos") {
        Text(
          text =
            "1. Instala Shizuku (Play Store o GitHub) y abre Opciones de desarrollador en tu teléfono.\n" +
              "2. Activa «Depuración inalámbrica», entra en Shizuku → Emparejar e inicia el servicio con Wi-Fi.\n" +
              "3. Regresa aquí, pulsa «Comprobar estado» y toca «Activar permiso» para conceder acceso seguro sin Root.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }

    Spacer(modifier = Modifier.height(NextToolsSpacing.inlineGap))
    ExpandableTechnicalSection(toggleTitle = "Configuración avanzada: permisos y UID en vivo") {
      val appUidText = if (privilegeState.appProcessUid >= 0) "uid ${privilegeState.appProcessUid} (app normal)" else "Pendiente"
      val shizukuUidText =
        when (privilegeState.shizukuUid) {
          0 -> "uid 0 (Shizuku sobre Root)"
          2000 -> "uid 2000 (Shizuku ADB)"
          null -> "Sin conexión"
          else -> "uid ${privilegeState.shizukuUid}"
        }
      val rootUidText =
        when {
          !privilegeState.rootBuildEnabled -> "Excluido en Estándar (Play / F-Droid)"
          privilegeState.rootProbeUid == 0 -> "uid 0 (su verificado)"
          else -> "No concedido"
        }
      MetricKeyValueRow("UID de NextTools", appUidText)
      MetricKeyValueRow("UID de Shizuku", shizukuUidText)
      MetricKeyValueRow("UID de Root (su)", rootUidText)
      Spacer(modifier = Modifier.height(NextToolsSpacing.inlineGap))
      TactileFilledTonalButton(
        onClick = {
          onRefreshPrivilegeState()
          if (privilegeState.rootBuildEnabled) onRefreshRootStatus()
        },
        modifier = Modifier.fillMaxWidth(),
        contentPadding = CompactButtonPadding,
      ) {
        Text("Verificar UID ahora", style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
    }
  }
}

/**
 * Tarjeta colapsable de desgaste real de batería y apps que la gastan con la pantalla apagada.
 */
@Composable
internal fun DeepBatteryDiagnosticsCard(
  report: DeepBatteryReport,
  isRunningAudit: Boolean,
  shizukuReady: Boolean,
  onRunDeepBatteryAudit: () -> Unit,
) {
  val badge =
    report.estimatedHealthPercent?.let { "Vida ~$it %" }
      ?: report.cycleCount?.let { "$it cargas" }
      ?: if (shizukuReady) "Listo" else "Opcional"

  CollapsibleGlassCard(
    title = "Desgaste de batería y gasto en reposo",
    subtitle = report.statusMessage,
    summaryBadge = badge,
    initialExpanded = report.availableViaShizuku,
  ) {
    TactileFilledTonalButton(
      onClick = onRunDeepBatteryAudit,
      enabled = shizukuReady && !isRunningAudit,
      modifier = Modifier.fillMaxWidth(),
      contentPadding = CompactButtonPadding,
    ) {
      Text(
        if (isRunningAudit) "Revisando batería..." else "Revisar desgaste y gasto en reposo",
        style = MaterialTheme.typography.labelLarge,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }

    if (report.availableViaShizuku) {
      Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))
      report.cycleCount?.let { MetricKeyValueRow("Cargas completas registradas", "$it ciclos") }
      report.estimatedHealthPercent?.let { pct ->
        MetricKeyValueRow(
          "Vida útil estimada",
          "$pct % • ${HumanFriendlyLabels.describeBatteryHealthVerdict(pct)}",
        )
      }
      if (report.fullChargeCapacityMah != null && report.designCapacityMah != null) {
        MetricKeyValueRow(
          "Capacidad actual / nueva",
          "${report.fullChargeCapacityMah} / ${report.designCapacityMah} mAh",
        )
      }
      MetricKeyValueRow("Lectura", report.sourceLabel)
    }

    if (report.topWakeupDrainers.isNotEmpty()) {
      Spacer(modifier = Modifier.height(NextToolsSpacing.inlineGap))
      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
      Spacer(modifier = Modifier.height(NextToolsSpacing.inlineGap))
      Text(
        text = "Apps que más encienden el teléfono en reposo",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      report.topWakeupDrainers.forEach { drainer ->
        Row(
          modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(
            text = drainer.packageName.substringAfterLast('.').replaceFirstChar { it.uppercase() },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(end = 8.dp),
          )
          Text(
            text = drainer.detailLabel,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
          )
        }
      }
    }
  }
}

/**
 * Tarjeta colapsable de control total (visible únicamente en compilaciones -PenablePowerRoot=true).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PowerRootControlCard(
  status: PowerRootStatus,
  isBusy: Boolean,
  onRefreshRoot: () -> Unit,
  onApplyChargeLimit: (Int) -> Unit,
  onScanOrphans: () -> Unit,
  onDeleteOrphan: (String) -> Unit,
  onApplyGovernor: (String) -> Unit,
) {
  if (!status.isPowerBuild) return

  var sliderLimit by remember(status.activeChargeLimitPercent) {
    mutableFloatStateOf(status.activeChargeLimitPercent.toFloat())
  }

  CollapsibleGlassCard(
    title = "Control total del equipo (Root)",
    subtitle = status.lastActionReport,
    summaryBadge = if (status.rootGranted) "Activo" else "Opcional",
    initialExpanded = false,
  ) {
    TactileOutlinedButton(
      onClick = onRefreshRoot,
      enabled = !isBusy,
      modifier = Modifier.fillMaxWidth(),
    ) {
      Text(
        if (status.rootGranted) "Volver a comprobar permiso" else "Comprobar permiso Root",
        style = MaterialTheme.typography.labelLarge,
        maxLines = 1,
      )
    }

    if (status.rootGranted && status.chargeLimitSupported) {
      Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))
      val roundedLimit =
        sliderLimit.roundToInt().coerceIn(
          PowerRootGuard.MIN_CHARGE_LIMIT_PERCENT,
          PowerRootGuard.MAX_CHARGE_LIMIT_PERCENT,
        )
      MetricKeyValueRow("Cuidar batería al cargar", "Detener al $roundedLimit %")
      Slider(
        value = sliderLimit,
        onValueChange = { sliderLimit = it },
        valueRange =
          PowerRootGuard.MIN_CHARGE_LIMIT_PERCENT.toFloat()..PowerRootGuard.MAX_CHARGE_LIMIT_PERCENT.toFloat(),
        steps = 7,
      )
      TactileFilledTonalButton(
        onClick = { onApplyChargeLimit(roundedLimit) },
        enabled = !isBusy,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Text("Guardar límite del $roundedLimit %", style = MaterialTheme.typography.labelLarge, maxLines = 1)
      }
    }

    if (status.rootGranted && status.availableGovernors.isNotEmpty()) {
      Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))
      Text(
        text = "Ritmo del procesador (${HumanFriendlyLabels.describeCpuGovernor(status.currentGovernor)})",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Spacer(modifier = Modifier.height(NextToolsSpacing.chipVerticalGap))
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(NextToolsSpacing.chipHorizontalGap),
        verticalArrangement = Arrangement.spacedBy(NextToolsSpacing.chipVerticalGap),
      ) {
        status.availableGovernors.forEach { gov ->
          TactileFilterChip(
            selected = gov == status.currentGovernor,
            onClick = { onApplyGovernor(gov) },
            label = { Text(HumanFriendlyLabels.describeCpuGovernor(gov), maxLines = 1) },
          )
        }
      }
    }

    if (status.rootGranted) {
      Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))
      TactileOutlinedButton(
        onClick = onScanOrphans,
        enabled = !isBusy,
        modifier = Modifier.fillMaxWidth(),
        contentPadding = CompactButtonPadding,
      ) {
        Text(
          "Buscar archivos sobrantes del sistema",
          style = MaterialTheme.typography.labelLarge,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }

      if (status.orphanCandidates.isNotEmpty()) {
        Spacer(modifier = Modifier.height(NextToolsSpacing.inlineGap))
        status.orphanCandidates.take(6).forEach { candidate ->
          val sizeKb = (candidate.sizeBytes / 1024L).coerceAtLeast(1L)
          Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
              Text(
                text = candidate.path.substringAfterLast('/'),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Text(
                text = "${candidate.categoryLabel} • $sizeKb KB",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
              )
            }
            TactileOutlinedButton(
              onClick = { onDeleteOrphan(candidate.path) },
              enabled = !isBusy,
              contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
            ) {
              Text("Borrar", style = MaterialTheme.typography.labelSmall)
            }
          }
        }
      }
    }
  }
}
