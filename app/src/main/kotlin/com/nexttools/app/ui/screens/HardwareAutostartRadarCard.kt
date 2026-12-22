package com.nexttools.app.ui.screens

import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexttools.app.data.security.AutostartAndHiddenPermsAuditor
import com.nexttools.app.data.security.AutostartAppFinding
import com.nexttools.app.data.security.AutostartBatchRestrictionPolicy
import com.nexttools.app.data.security.AutostartRadarReport
import com.nexttools.app.data.security.HiddenBgRiskFlag
import com.nexttools.app.data.security.SafeBatchRestrictionPlan
import com.nexttools.app.ui.components.CalmExpandableRow
import com.nexttools.app.ui.components.CalmGroupDivider
import com.nexttools.app.ui.components.CalmGroupedCard
import com.nexttools.app.ui.components.CalmSectionHeader
import com.nexttools.app.ui.components.CompactButtonPadding
import com.nexttools.app.ui.components.TactileButton
import com.nexttools.app.ui.components.TactileFilledTonalButton
import com.nexttools.app.ui.components.TactileFilterChip
import com.nexttools.app.ui.components.TactileOutlinedButton
import com.nexttools.app.ui.components.TactileTextButton
import com.nexttools.app.ui.theme.NextToolsSpacing
import com.nexttools.app.ui.theme.nextToolsSemanticColors
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Tarjeta Material 3 calma del Radar de Inicio Automático y Permisos Ocultos en 2º plano.
 * Opera 100 % offline con APIs públicas de Android, ofrece control individual en 1 toque y
 * restricción segura por lote (tope máx. 8) con confirmación explícita de la lista exacta.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HardwareAutostartRadarCard(
  privilegedReady: Boolean,
  onOpenAppDetailsClick: (String) -> Unit,
  onRestrictBackgroundClick: (String) -> Unit,
  onRestrictBackgroundBatchClick: (SafeBatchRestrictionPlan) -> Unit = {},
  onNotify: (String) -> Unit,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val scanLock = remember { AtomicBoolean(false) }

  var isScanning by remember { mutableStateOf(false) }
  var report by remember { mutableStateOf<AutostartRadarReport?>(null) }
  var activeFilter by remember { mutableStateOf<HiddenBgRiskFlag?>(null) }
  var pendingBatchPlan by remember { mutableStateOf<SafeBatchRestrictionPlan?>(null) }
  var lastControlActionMs by remember { mutableLongStateOf(0L) }

  fun guardedAction(block: () -> Unit) {
    val now = SystemClock.elapsedRealtime()
    if (now - lastControlActionMs < AUTOSTART_ACTION_DEBOUNCE_MS) return
    lastControlActionMs = now
    block()
  }

  val filteredAllFindings =
    remember(report, activeFilter) {
      val list = report?.findings.orEmpty()
      if (activeFilter == null) list else list.filter { activeFilter in it.flags }
    }
  val filteredFindings = remember(filteredAllFindings) { filteredAllFindings.take(12) }
  val safeBatchPlan =
    remember(filteredAllFindings, context.packageName) {
      AutostartBatchRestrictionPolicy.buildSafeBatchPlan(
        candidates = filteredAllFindings,
        ownPackage = context.packageName,
      )
    }

  pendingBatchPlan?.let { plan ->
    AutostartBatchConfirmDialog(
      plan = plan,
      onConfirm = {
        pendingBatchPlan = null
        guardedAction { onRestrictBackgroundBatchClick(plan) }
      },
      onDismiss = { pendingBatchPlan = null },
    )
  }

  val badgeText =
    when {
      isScanning -> "Analizando..."
      report != null -> "${report?.findings?.size ?: 0} apps"
      else -> "2º plano"
    }

  Column(modifier = Modifier.fillMaxWidth()) {
    CalmSectionHeader(title = "Inicio y segundo plano")
    CalmGroupedCard(modifier = Modifier.testTag("autostart_radar_card")) {
      CalmExpandableRow(
        title = "Radar de inicio y permisos ocultos",
        subtitle = report?.statusMessage ?: "Detecta apps con arranque automático, sin ahorro de batería o sobre pantalla",
        summaryBadge = badgeText,
        initialExpanded = false,
        modifier = Modifier.testTag("autostart_radar_expand_row"),
      ) {
        TactileFilledTonalButton(
          enabled = !isScanning,
          onClick = {
            if (!scanLock.compareAndSet(false, true)) return@TactileFilledTonalButton
            isScanning = true
            scope.launch {
              try {
                val result = AutostartAndHiddenPermsAuditor.scanInstalledUserApps(context)
                report = result
                result.statusMessage?.let(onNotify)
              } catch (ce: CancellationException) {
                throw ce
              } catch (_: Exception) {
                onNotify("No se pudo completar el análisis de segundo plano.")
              } finally {
                scanLock.set(false)
                isScanning = false
              }
            }
          },
          modifier = Modifier.fillMaxWidth().testTag("autostart_radar_scan_button"),
          contentPadding = CompactButtonPadding,
        ) {
          Text(
            text =
              when {
                isScanning -> "Revisando apps instaladas..."
                report == null -> "Analizar inicio y 2º plano"
                else -> "Volver a analizar (${report?.scannedUserApps ?: 0} apps)"
              },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }

        val currentReport = report
        if (currentReport != null && currentReport.findings.isNotEmpty()) {
          Spacer(modifier = Modifier.height(NextToolsSpacing.inlineGap))
          FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(NextToolsSpacing.chipHorizontalGap),
            verticalArrangement = Arrangement.spacedBy(NextToolsSpacing.chipVerticalGap),
          ) {
            TactileFilterChip(
              selected = activeFilter == null,
              onClick = { activeFilter = null },
              label = { Text("Todas (${currentReport.findings.size})", maxLines = 1) },
            )
            listOf(
              HiddenBgRiskFlag.AUTOSTART_BOOT,
              HiddenBgRiskFlag.BATTERY_UNRESTRICTED,
              HiddenBgRiskFlag.OVERLAY_WINDOWS,
            ).forEach { flag ->
              val count = currentReport.findings.count { flag in it.flags }
              if (count > 0) {
                TactileFilterChip(
                  selected = activeFilter == flag,
                  onClick = { activeFilter = if (activeFilter == flag) null else flag },
                  label = { Text("${flag.shortLabel} ($count)", maxLines = 1) },
                )
              }
            }
          }

          if (privilegedReady && safeBatchPlan.hasTargets) {
            Spacer(modifier = Modifier.height(NextToolsSpacing.inlineGap))
            TactileOutlinedButton(
              onClick = { pendingBatchPlan = safeBatchPlan },
              modifier = Modifier.fillMaxWidth().testTag("autostart_batch_restrict_button"),
              contentPadding = CompactButtonPadding,
            ) {
              Text(
                text =
                  "Limitar lote seguro (${safeBatchPlan.approvedTargets.size} • máx. " +
                    "${AutostartBatchRestrictionPolicy.MAX_SAFE_BATCH_SIZE})",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }

          CalmGroupDivider(modifier = Modifier.padding(vertical = NextToolsSpacing.inlineGap))
          filteredFindings.forEach { finding ->
            AutostartFindingRow(
              finding = finding,
              privilegedReady = privilegedReady,
              onOpenAppDetailsClick = onOpenAppDetailsClick,
              onRestrictBackgroundClick = { pkg -> guardedAction { onRestrictBackgroundClick(pkg) } },
            )
          }
        }
      }
    }
  }
}

@Composable
private fun AutostartFindingRow(
  finding: AutostartAppFinding,
  privilegedReady: Boolean,
  onOpenAppDetailsClick: (String) -> Unit,
  onRestrictBackgroundClick: (String) -> Unit,
) {
  val semantic = nextToolsSemanticColors()
  val accent =
    when {
      finding.riskScore >= 55 -> MaterialTheme.colorScheme.error
      finding.riskScore >= 30 -> semantic.warning
      else -> MaterialTheme.colorScheme.primary
    }
  Row(
    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Text(
          text = finding.appLabel,
          style = MaterialTheme.typography.bodySmall,
          fontWeight = FontWeight.SemiBold,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f, fill = false),
        )
        Surface(
          shape = MaterialTheme.shapes.small,
          color = accent.copy(alpha = 0.14f),
          contentColor = accent,
        ) {
          Text(
            text = "${finding.riskScore} pts",
            style = MaterialTheme.typography.labelSmall,
            color = accent,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
          )
        }
      }
      Text(
        text = finding.flags.joinToString(" • ") { it.shortLabel },
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
    }

    if (privilegedReady && finding.isSafeToControl) {
      TactileOutlinedButton(
        onClick = { onRestrictBackgroundClick(finding.packageName) },
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
      ) {
        Text("Limitar", style = MaterialTheme.typography.labelSmall, maxLines = 1)
      }
    } else {
      TactileOutlinedButton(
        onClick = { onOpenAppDetailsClick(finding.packageName) },
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
      ) {
        Text("Ajustes", style = MaterialTheme.typography.labelSmall, maxLines = 1)
      }
    }
  }
}

/**
 * Diálogo de confirmación explícita que enumera exactamente las aplicaciones incluidas en el lote seguro
 * antes de limitar su ejecución en segundo plano (reversible desde Ajustes o NextTools).
 */
@Composable
private fun AutostartBatchConfirmDialog(
  plan: SafeBatchRestrictionPlan,
  onConfirm: () -> Unit,
  onDismiss: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Confirmar lote seguro (${plan.approvedTargets.size})") },
    text = {
      Column(
        modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Text(
          text =
            "Se limitará el funcionamiento en segundo plano de estas aplicaciones de usuario. " +
              "Las apps críticas del sistema quedan excluidas automáticamente.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        plan.approvedTargets.forEachIndexed { index, target ->
          Surface(
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.65f),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
              Text(
                text = "${index + 1}. ${target.appLabel} (${target.riskScore} pts)",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Text(
                text = target.packageName,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }
        if (plan.truncatedByCapCount > 0) {
          Text(
            text =
              "Por seguridad se aplica un tope máximo de ${AutostartBatchRestrictionPolicy.MAX_SAFE_BATCH_SIZE} " +
                "apps por lote (${plan.truncatedByCapCount} quedaron para una siguiente revisión).",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
          )
        }
        if (plan.excludedProtectedCount > 0) {
          Text(
            text = "${plan.excludedProtectedCount} apps protegidas del sistema fueron omitidas.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    },
    confirmButton = {
      TactileButton(
        onClick = onConfirm,
        modifier = Modifier.testTag("autostart_batch_confirm_button"),
      ) {
        Text("Limitar ${plan.approvedTargets.size}")
      }
    },
    dismissButton = {
      TactileTextButton(onClick = onDismiss) { Text("Cancelar") }
    },
  )
}

private const val AUTOSTART_ACTION_DEBOUNCE_MS = 800L
