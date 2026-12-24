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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexttools.app.core.privilege.PowerRootGuard
import com.nexttools.app.domain.insights.HumanFriendlyLabels
import com.nexttools.app.domain.model.PowerRootStatus
import com.nexttools.app.ui.components.CollapsibleGlassCard
import com.nexttools.app.ui.components.CompactButtonPadding
import com.nexttools.app.ui.components.ExpandableTechnicalSection
import com.nexttools.app.ui.components.MetricKeyValueRow
import com.nexttools.app.ui.components.TactileButton
import com.nexttools.app.ui.components.TactileFilledTonalButton
import com.nexttools.app.ui.components.TactileFilterChip
import com.nexttools.app.ui.components.TactileOutlinedButton
import com.nexttools.app.ui.components.TactileSwitch
import com.nexttools.app.ui.theme.NextToolsSpacing
import kotlin.math.roundToInt

/**
 * Tarjeta colapsable de control Root restringido (visible únicamente con `-PenablePowerRoot=true`).
 *
 * Por defecto mantiene activo el modo «Solo diagnóstico + detener apps» y bloquea las escrituras
 * directas en el sistema (`sysfs` de carga, gobernador CPU y borrado de residuos) hasta que el
 * usuario desbloquee explícitamente el candado de ajustes avanzados.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PowerRootControlCard(
  status: PowerRootStatus,
  isBusy: Boolean,
  onRefreshRoot: () -> Unit,
  onOpenRootManager: () -> Unit = {},
  onToggleAdvancedWrites: (Boolean) -> Unit,
  onApplyChargeLimit: (Int) -> Unit,
  onScanOrphans: () -> Unit,
  onDeleteOrphan: (String) -> Unit,
  onApplyGovernor: (String) -> Unit,
  embeddedInGroup: Boolean = true,
) {
  if (!status.isPowerBuild) return

  var sliderLimit by remember(status.activeChargeLimitPercent) {
    mutableFloatStateOf(status.activeChargeLimitPercent.toFloat())
  }
  val modeBadge =
    when {
      status.rootGranted && status.advancedSystemWritesUnlocked -> "Completo"
      status.rootGranted -> "Modo seguro"
      status.detectedRootManagerPackage != null -> status.detectedRootManagerLabel
      status.passiveSuBinaryDetected -> "Root listo"
      status.passiveDetectionChecked -> "Sin Root"
      else -> "Sin probar"
    }

  val body: @Composable () -> Unit = {
    val passiveDetail =
      when {
        status.rootGranted -> "Autorizado con ${status.detectedRootManagerLabel}"
        status.detectedRootManagerPackage != null ->
          "${status.detectedRootManagerLabel} instalado${if (status.passiveSuBinaryDetected) " • listo para pedir permiso" else ""}"
        status.passiveSuBinaryDetected -> "Acceso Root disponible en este teléfono"
        status.passiveDetectionChecked -> "No se detectó Magisk ni otro gestor visible"
        else -> status.detectedRootManagerLabel
      }
    MetricKeyValueRow("Gestor Root", passiveDetail)
    MetricKeyValueRow(
      "Qué puede hacer ahora",
      if (status.rootGranted) {
        if (status.advancedSystemWritesUnlocked) "Diagnóstico, cerrar apps y ajustes profundos del teléfono"
        else "Diagnóstico profundo y cierre seguro de apps"
      } else {
        "No solicita permiso hasta que toques el botón"
      },
    )

    Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))
    if (status.detectedRootManagerPackage != null && !status.rootGranted) {
      com.nexttools.app.ui.components.AdaptiveActionRow(
        primary = { mod ->
          TactileButton(
            onClick = onRefreshRoot,
            enabled = !isBusy,
            modifier = mod.testTag("root_probe_button"),
            contentPadding = CompactButtonPadding,
          ) {
            Text(
              text = if (isBusy) "Comprobando..." else "Probar y solicitar Root",
              style = MaterialTheme.typography.labelLarge,
              maxLines = 1,
              softWrap = false,
              overflow = TextOverflow.Ellipsis,
            )
          }
        },
        secondary = { mod ->
          TactileOutlinedButton(
            onClick = onOpenRootManager,
            enabled = !isBusy,
            modifier = mod.testTag("root_open_manager_button"),
            contentPadding = CompactButtonPadding,
          ) {
            Text(
              text = "Abrir ${status.detectedRootManagerLabel}",
              style = MaterialTheme.typography.labelLarge,
              maxLines = 1,
              softWrap = false,
              overflow = TextOverflow.Ellipsis,
            )
          }
        },
      )
    } else {
      TactileButton(
        onClick = onRefreshRoot,
        enabled = !isBusy,
        modifier = Modifier.fillMaxWidth().testTag("root_probe_button"),
        contentPadding = CompactButtonPadding,
      ) {
        Text(
          text =
            when {
              isBusy -> "Comprobando permiso Root..."
              status.rootGranted -> "Volver a verificar acceso Root"
              else -> "Probar y solicitar acceso Root"
            },
          style = MaterialTheme.typography.labelLarge,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }

    if (!status.rootGranted) {
      Spacer(modifier = Modifier.height(NextToolsSpacing.inlineGap))
      RootManagerGuideSection()
    }

    if (status.rootGranted) {
      Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))
      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
      Spacer(modifier = Modifier.height(NextToolsSpacing.inlineGap))
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
          Text(
            text = "Desbloquear ajustes avanzados del sistema",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text =
              if (status.advancedSystemWritesUnlocked) {
                "Activo: puedes modificar límite de carga, gobernador CPU y borrar residuos."
              } else {
                "Bloqueado por seguridad: Root solo realiza lecturas de diagnóstico y detención segura de apps."
              },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        TactileSwitch(
          checked = status.advancedSystemWritesUnlocked,
          onCheckedChange = onToggleAdvancedWrites,
          modifier = Modifier.testTag("root_advanced_writes_switch"),
        )
      }

      if (status.advancedSystemWritesUnlocked) {
        PowerRootAdvancedWritesSection(
          status = status,
          isBusy = isBusy,
          sliderLimit = sliderLimit,
          onSliderLimitChange = { sliderLimit = it },
          onApplyChargeLimit = onApplyChargeLimit,
          onApplyGovernor = onApplyGovernor,
          onScanOrphans = onScanOrphans,
          onDeleteOrphan = onDeleteOrphan,
        )
      }
    }
  }

  if (embeddedInGroup) {
    com.nexttools.app.ui.components.CalmExpandableRow(
      title = "Control con Root (Magisk / KernelSU)",
      subtitle = status.lastActionReport,
      summaryBadge = modeBadge,
      initialExpanded = false,
    ) { body() }
  } else {
    CollapsibleGlassCard(
      title = "Control con Root (Magisk / KernelSU)",
      subtitle = status.lastActionReport,
      summaryBadge = modeBadge,
      initialExpanded = !status.rootGranted,
    ) { body() }
  }
}

/**
 * Guía plegable con los pasos exactos para Magisk, KernelSU y APatch en Android 14–17.
 */
@Composable
internal fun RootManagerGuideSection() {
  ExpandableTechnicalSection(toggleTitle = "Guía Root: Magisk, KernelSU y APatch") {
    PowerRootGuard.ROOT_MANAGER_GUIDE_STEPS.forEachIndexed { index, (manager, instructions) ->
      if (index > 0) Spacer(modifier = Modifier.height(6.dp))
      Text(
        text = manager,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface,
      )
      Text(
        text = instructions,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun PowerRootAdvancedWritesSection(
  status: PowerRootStatus,
  isBusy: Boolean,
  sliderLimit: Float,
  onSliderLimitChange: (Float) -> Unit,
  onApplyChargeLimit: (Int) -> Unit,
  onApplyGovernor: (String) -> Unit,
  onScanOrphans: () -> Unit,
  onDeleteOrphan: (String) -> Unit,
) {
  if (status.chargeLimitSupported) {
    Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))
    val roundedLimit =
      sliderLimit.roundToInt().coerceIn(
        PowerRootGuard.MIN_CHARGE_LIMIT_PERCENT,
        PowerRootGuard.MAX_CHARGE_LIMIT_PERCENT,
      )
    MetricKeyValueRow("Cuidar batería al cargar", "Detener al $roundedLimit %")
    val limitRange =
      PowerRootGuard.MIN_CHARGE_LIMIT_PERCENT.toFloat()..PowerRootGuard.MAX_CHARGE_LIMIT_PERCENT.toFloat()
    val chargeSliderState = remember { SliderState(value = sliderLimit, steps = 7, trackRange = limitRange) }
    if (chargeSliderState.value != sliderLimit) {
      chargeSliderState.value = sliderLimit
    }
    Slider(
      state = chargeSliderState,
      onValueChange = { raw ->
        chargeSliderState.value = raw
        onSliderLimitChange(raw)
      },
    )
    TactileFilledTonalButton(
      onClick = { onApplyChargeLimit(roundedLimit) },
      enabled = !isBusy,
      modifier = Modifier.fillMaxWidth().testTag("root_apply_charge_limit_button"),
    ) {
      Text("Guardar límite del $roundedLimit %", style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
  }

  if (status.availableGovernors.isNotEmpty()) {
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

  Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))
  TactileOutlinedButton(
    onClick = onScanOrphans,
    enabled = !isBusy,
    modifier = Modifier.fillMaxWidth().testTag("root_scan_orphans_button"),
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
