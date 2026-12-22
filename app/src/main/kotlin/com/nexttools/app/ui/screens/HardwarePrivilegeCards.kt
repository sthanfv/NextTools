package com.nexttools.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
import com.nexttools.app.ui.components.TactileOutlinedButton
import com.nexttools.app.ui.theme.NextToolsSpacing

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
  onToggleRootAdvancedWrites: (Boolean) -> Unit = {},
  onApplyChargeLimit: (Int) -> Unit,
  onScanRootOrphans: () -> Unit,
  onDeleteRootOrphan: (String) -> Unit,
  onApplyRootGovernor: (String) -> Unit,
) {
  val rootReady = powerRootStatus.isPowerBuild && powerRootStatus.rootGranted
  val shizukuReady = privilegeState.shizukuBinderAlive && privilegeState.shizukuPermissionGranted
  item(key = "privilege_center_card", contentType = "collapsible_card") {
    PrivilegeCenterCard(
      privilegeState = privilegeState,
      powerRootStatus = powerRootStatus,
      isRunningPowerRoot = isRunningPowerRoot,
      onRequestShizukuPermission = onRequestShizukuPermission,
      onRefreshPrivilegeState = onRefreshPrivilegeState,
      onRefreshRootStatus = onRefreshRootStatus,
    )
  }
  item(key = "deep_battery_card", contentType = "collapsible_card") {
    DeepBatteryDiagnosticsCard(
      report = deepBatteryReport,
      isRunningAudit = isRunningDeepBattery,
      shizukuReady = shizukuReady,
      rootReady = rootReady,
      onRunDeepBatteryAudit = onRunDeepBatteryAudit,
    )
  }
  if (powerRootStatus.isPowerBuild) {
    item(key = "power_root_card", contentType = "collapsible_card") {
      PowerRootControlCard(
        status = powerRootStatus,
        isBusy = isRunningPowerRoot,
        onRefreshRoot = onRefreshRootStatus,
        onToggleAdvancedWrites = onToggleRootAdvancedWrites,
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
  powerRootStatus: PowerRootStatus = PowerRootStatus(),
  isRunningPowerRoot: Boolean = false,
  onRequestShizukuPermission: () -> Unit,
  onRefreshPrivilegeState: () -> Unit,
  onRefreshRootStatus: () -> Unit = {},
) {
  CollapsibleGlassCard(
    title = "Funciones avanzadas",
    subtitle = privilegeState.statusSummary,
    summaryBadge = privilegeState.activeTier.label,
    initialExpanded =
      (privilegeState.shizukuBinderAlive && !privilegeState.shizukuPermissionGranted) ||
        (privilegeState.rootBuildEnabled && !privilegeState.rootGranted),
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
      val rootModeText =
        when {
          privilegeState.rootGranted && powerRootStatus.advancedSystemWritesUnlocked ->
            "Activo (uid 0 • ${powerRootStatus.detectedRootManagerLabel} • Ajustes avanzados)"
          privilegeState.rootGranted ->
            "Activo (uid 0 • ${powerRootStatus.detectedRootManagerLabel} • Solo diagnóstico)"
          else -> "Listo para probar (${powerRootStatus.detectedRootManagerLabel})"
        }
      MetricKeyValueRow("Acceso Root (Nivel 3)", rootModeText)
    } else {
      MetricKeyValueRow("Acceso Root (Nivel 3)", "Edición Power Root (GitHub)")
    }

    Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))
    if (privilegeState.shizukuBinderAlive && !privilegeState.shizukuPermissionGranted) {
      AdaptiveActionRow(
        primary = { mod ->
          TactileButton(
            onClick = onRequestShizukuPermission,
            modifier = mod.testTag("privilege_activate_shizuku_button"),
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
            modifier = mod.testTag("privilege_refresh_button"),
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
    } else if (privilegeState.rootBuildEnabled) {
      AdaptiveActionRow(
        primary = { mod ->
          TactileButton(
            onClick = onRefreshRootStatus,
            enabled = !isRunningPowerRoot,
            modifier = mod.testTag("privilege_request_root_button"),
            contentPadding = CompactButtonPadding,
          ) {
            Text(
              text =
                if (privilegeState.rootGranted) "Verificar Root"
                else "Probar y solicitar Root",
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
            modifier = mod.testTag("privilege_refresh_button"),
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
        modifier = Modifier.fillMaxWidth().testTag("privilege_refresh_button"),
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

    if (privilegeState.rootBuildEnabled) {
      Spacer(modifier = Modifier.height(NextToolsSpacing.inlineGap))
      RootManagerGuideSection()
    } else {
      Spacer(modifier = Modifier.height(NextToolsSpacing.inlineGap))
      ExpandableTechnicalSection(toggleTitle = "¿Tu teléfono tiene Root? Opciones disponibles") {
        Text(
          text = PowerRootGuard.STANDARD_EDITION_ROOT_NOTE,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }

    if (!privilegeState.shizukuPermissionGranted && !privilegeState.rootGranted) {
      Spacer(modifier = Modifier.height(NextToolsSpacing.inlineGap))
      ExpandableTechnicalSection(toggleTitle = "Guía rápida: cómo activar Shizuku en 3 pasos") {
        Text(
          text =
            "1. Instala Shizuku (Play Store o GitHub) y abre Opciones de desarrollador en tu teléfono.\n" +
              "2. Activa «Depuración inalámbrica», entra en Shizuku → Emparejar e inicia el servicio (o inícialo con Root si tu equipo es Root).\n" +
              "3. Regresa aquí, pulsa «Comprobar estado» y toca «Activar permiso» para conceder acceso seguro.",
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
          privilegeState.rootProbeUid == 0 -> "uid 0 (${powerRootStatus.detectedRootManagerLabel})"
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
        modifier = Modifier.fillMaxWidth().testTag("privilege_verify_uid_button"),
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
  rootReady: Boolean = false,
  onRunDeepBatteryAudit: () -> Unit,
) {
  val canRunAudit = shizukuReady || rootReady
  val badge =
    report.estimatedHealthPercent?.let { "Vida ~$it %" }
      ?: report.cycleCount?.let { "$it cargas" }
      ?: when {
        rootReady && !shizukuReady -> "Root"
        shizukuReady -> "Listo"
        else -> "Opcional"
      }

  CollapsibleGlassCard(
    title = "Desgaste de batería y gasto en reposo",
    subtitle = report.statusMessage,
    summaryBadge = badge,
    initialExpanded = report.availableViaShizuku,
  ) {
    TactileFilledTonalButton(
      onClick = onRunDeepBatteryAudit,
      enabled = canRunAudit && !isRunningAudit,
      modifier = Modifier.fillMaxWidth().testTag("deep_battery_audit_button"),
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
