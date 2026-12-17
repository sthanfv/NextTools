package com.nexttools.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexttools.app.domain.model.AppStorageSummary
import com.nexttools.app.domain.model.DuplicateScanReport
import com.nexttools.app.domain.model.GameBoosterState
import com.nexttools.app.domain.model.GovernanceStatus
import com.nexttools.app.domain.model.ManagedAppItem
import com.nexttools.app.domain.model.StorageCleanCandidate
import com.nexttools.app.domain.model.StorageCleanCategory
import com.nexttools.app.domain.model.StorageCleanReport
import com.nexttools.app.ui.components.AdaptiveActionRow
import com.nexttools.app.ui.components.CompactButtonPadding
import com.nexttools.app.ui.components.ExpandableTechnicalSection
import com.nexttools.app.ui.components.GlassCard
import com.nexttools.app.ui.components.MetricKeyValueRow
import com.nexttools.app.ui.components.TactileButton
import com.nexttools.app.ui.components.TactileFeedbackType
import com.nexttools.app.ui.components.TactileFilledTonalButton
import com.nexttools.app.ui.components.TactileFilterChip
import com.nexttools.app.ui.components.TactileOutlinedButton
import com.nexttools.app.ui.components.TactileTextButton
import com.nexttools.app.ui.components.formatBytesReadable
import com.nexttools.app.ui.theme.NextToolsSpacing

/**
 * Sub-pestaña 2 de Equipo: Modo Juegos, Limpiador SAF + Duplicados SHA-256
 * con listas agrupadas en acordeones colapsables y Gestor UAD-NG aireado.
 */
@OptIn(ExperimentalLayoutApi::class)
fun LazyListScope.hardwareMaintenanceItems(
  governance: GovernanceStatus,
  gameBoosterState: GameBoosterState,
  storageCleanReport: StorageCleanReport,
  duplicateScanReport: DuplicateScanReport,
  appStorageSummary: AppStorageSummary = AppStorageSummary(),
  privilegedReady: Boolean = false,
  installedApps: List<ManagedAppItem>,
  filteredApps: List<ManagedAppItem>,
  appSearchQuery: String,
  appFilterMode: Int,
  showAllApps: Boolean,
  onAppSearchChange: (String) -> Unit,
  onAppFilterChange: (Int) -> Unit,
  onToggleShowAllApps: () -> Unit,
  onToggleWifiLowLatency: (Boolean) -> Unit,
  onOpenDoNotDisturb: () -> Unit,
  onOptimizeGamePackage: (String) -> Unit,
  onOpenUsageAccessSettings: () -> Unit = {},
  onPickStorageFolderClick: () -> Unit,
  onCancelStorageScan: () -> Unit,
  onDeleteStorageCandidate: (StorageCleanCandidate) -> Unit,
  onCleanSafeJunkClick: () -> Unit,
  onStopAppClick: (String) -> Unit,
  onOpenAppDetailsClick: (String) -> Unit = onStopAppClick,
  onFreezeOrAdbAppClick: (String) -> Unit,
  onRestrictBackgroundClick: (String) -> Unit = {},
  onRestoreAppClick: (String) -> Unit = {},
  onUninstallAppClick: (String) -> Unit,
  onRefreshAppsClick: () -> Unit,
) {
  // 1. Modo Juegos
  item(key = "mgr_game_mode", contentType = "game_mode") {
    GlassCard(title = "Modo Juegos") {
      AdaptiveActionRow(
        primary = { mod ->
          if (gameBoosterState.isWifiLowLatencyActive) {
            TactileButton(
              onClick = { onToggleWifiLowLatency(false) },
              modifier = mod,
              contentPadding = CompactButtonPadding,
              hapticType = TactileFeedbackType.TOGGLE_OFF,
            ) {
              Text(
                text = "Wi-Fi rápido activo",
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
              )
            }
          } else {
            TactileFilledTonalButton(
              onClick = { onToggleWifiLowLatency(true) },
              modifier = mod,
              contentPadding = CompactButtonPadding,
              hapticType = TactileFeedbackType.TOGGLE_ON,
            ) {
              Text(
                text = "Acelerar Wi-Fi",
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        },
        secondary = { mod ->
          TactileOutlinedButton(
            onClick = onOpenDoNotDisturb,
            modifier = mod,
            contentPadding = CompactButtonPadding,
          ) {
            Text(
              text = "No molestar",
              style = MaterialTheme.typography.labelLarge,
              maxLines = 1,
              softWrap = false,
              overflow = TextOverflow.Ellipsis,
            )
          }
        },
      )
      gameBoosterState.lastBoostSummary?.let { msg ->
        Spacer(modifier = Modifier.height(8.dp))
        Text(
          text = msg,
          style = MaterialTheme.typography.bodySmall,
          color = Color(0xFF059669),
          fontWeight = FontWeight.SemiBold,
        )
      }
    }
  }

  // 2. Limpiador SAF y Duplicados Exactos SHA-256 con acordeones limpios
  item(key = "mgr_storage_cleaner", contentType = "storage_cleaner") {
    GlassCard(title = "Limpiador y Duplicados") {
      if (storageCleanReport.isScanning || duplicateScanReport.isScanning) {
        Text("Analizando archivos y duplicados...", style = MaterialTheme.typography.bodyMedium)
        Spacer(modifier = Modifier.height(10.dp))
        TactileOutlinedButton(onClick = onCancelStorageScan, modifier = Modifier.fillMaxWidth()) {
          Text("Cancelar", style = MaterialTheme.typography.labelLarge)
        }
      } else {
        val safeJunkCount =
          storageCleanReport.candidates.count { it.category != StorageCleanCategory.ARCHIVO_GRANDE }
        if (safeJunkCount > 0) {
          AdaptiveActionRow(
            primary = { mod ->
              TactileButton(
                onClick = onPickStorageFolderClick,
                enabled = !storageCleanReport.isDeleting,
                modifier = mod,
                contentPadding = CompactButtonPadding,
              ) {
                Text(
                  text = "Elegir carpeta",
                  style = MaterialTheme.typography.labelLarge,
                  maxLines = 1,
                  softWrap = false,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            },
            secondary = { mod ->
              TactileFilledTonalButton(
                onClick = onCleanSafeJunkClick,
                enabled = !storageCleanReport.isDeleting,
                modifier = mod,
                contentPadding = CompactButtonPadding,
                hapticType = TactileFeedbackType.CONFIRM,
              ) {
                Text(
                  text = "Limpiar ($safeJunkCount)",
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
            onClick = onPickStorageFolderClick,
            enabled = !storageCleanReport.isDeleting,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text("Elegir carpeta", style = MaterialTheme.typography.labelLarge)
          }
        }
      }

      if (storageCleanReport.folderLabel.isNotBlank()) {
        Spacer(modifier = Modifier.height(10.dp))
        MetricKeyValueRow(
          "Carpeta",
          "${storageCleanReport.folderLabel} (${storageCleanReport.scannedFilesCount})",
        )
        MetricKeyValueRow("Recuperable", formatBytesReadable(storageCleanReport.totalReclaimableBytes))
        MetricKeyValueRow(
          "Duplicados",
          "${duplicateScanReport.duplicateGroups.size} grupos • ${formatBytesReadable(duplicateScanReport.totalWastedBytes)}",
        )
      }

      storageCleanReport.lastDeletedSummary?.let { msg ->
        Spacer(modifier = Modifier.height(6.dp))
        Text(msg, style = MaterialTheme.typography.bodySmall, color = Color(0xFF059669), fontWeight = FontWeight.SemiBold)
      }

      if (duplicateScanReport.topFolders.isNotEmpty()) {
        Spacer(modifier = Modifier.height(10.dp))
        ExpandableTechnicalSection(toggleTitle = "Carpetas pesadas (${duplicateScanReport.topFolders.size})") {
          duplicateScanReport.topFolders.take(5).forEach { folder ->
            MetricKeyValueRow("${folder.folderName} (${folder.fileCount})", formatBytesReadable(folder.totalBytes))
          }
        }
      }

      if (duplicateScanReport.duplicateGroups.isNotEmpty()) {
        Spacer(modifier = Modifier.height(10.dp))
        ExpandableTechnicalSection(toggleTitle = "Duplicados exactos (${duplicateScanReport.duplicateGroups.size})") {
          duplicateScanReport.duplicateGroups.take(6).forEachIndexed { idx, group ->
            val extraCopy = group.files.lastOrNull() ?: return@forEachIndexed
            if (idx > 0) HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            CleanableFileRow(
              name = extraCopy.displayName,
              meta = "${group.files.size} copias • ${formatBytesReadable(group.wastedBytes)}",
              enabled = !storageCleanReport.isDeleting,
              onDelete = { onDeleteStorageCandidate(extraCopy) },
            )
          }
        }
      }

      if (storageCleanReport.candidates.isNotEmpty()) {
        Spacer(modifier = Modifier.height(10.dp))
        ExpandableTechnicalSection(toggleTitle = "Archivos sugeridos (${storageCleanReport.candidates.size})") {
          storageCleanReport.candidates.take(10).forEachIndexed { idx, item ->
            if (idx > 0) HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            CleanableFileRow(
              name = item.displayName,
              meta = "${item.category.label} • ${if (item.sizeBytes > 0L) formatBytesReadable(item.sizeBytes) else "Vacía"}",
              enabled = !storageCleanReport.isDeleting,
              onDelete = { onDeleteStorageCandidate(item) },
            )
          }
        }
      }
    }
  }

  // 2.5 Desglose real de caché y almacenamiento por apps (Capa 1 · StorageStatsManager)
  item(key = "app_storage_summary_banner", contentType = "storage_summary") {
    AppStorageSummaryBannerCard(
      summary = appStorageSummary,
      onOpenUsageAccessSettings = onOpenUsageAccessSettings,
    )
  }

  // 3. Aplicaciones con FlowRow anti-truncado para chips y acciones
  item(key = "mgr_filter_header", contentType = "mgr_filter_header") {
    GlassCard(title = "Aplicaciones (${filteredApps.size})") {
      OutlinedTextField(
        value = appSearchQuery,
        onValueChange = onAppSearchChange,
        label = { Text("Buscar una app") },
        singleLine = true,
        shape = MaterialTheme.shapes.small,
        modifier = Modifier.fillMaxWidth(),
      )
      Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))
      FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(NextToolsSpacing.chipHorizontalGap),
        verticalArrangement = Arrangement.spacedBy(NextToolsSpacing.chipVerticalGap),
      ) {
        TactileFilterChip(
          selected = appFilterMode == 0,
          onClick = { onAppFilterChange(0) },
          label = { Text("Instaladas", maxLines = 1, softWrap = false) },
        )
        TactileFilterChip(
          selected = appFilterMode == 1,
          onClick = { onAppFilterChange(1) },
          label = { Text("Sistema", maxLines = 1, softWrap = false) },
        )
        TactileFilterChip(
          selected = appFilterMode == 2,
          onClick = { onAppFilterChange(2) },
          label = { Text("Todas", maxLines = 1, softWrap = false) },
        )
        TactileFilterChip(
          selected = appFilterMode == 3,
          onClick = { onAppFilterChange(3) },
          label = { Text("Más temporales", maxLines = 1, softWrap = false) },
        )
      }
      if (installedApps.isEmpty()) {
        Spacer(modifier = Modifier.height(10.dp))
        Text("Cargando...", style = MaterialTheme.typography.bodyMedium)
      } else if (filteredApps.isEmpty()) {
        Spacer(modifier = Modifier.height(10.dp))
        Text("Sin coincidencias.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
    }
  }

  val displayedApps = if (showAllApps) filteredApps else filteredApps.take(12)
  items(
    items = displayedApps,
    key = { "mgr_app_${it.packageName}" },
    contentType = { "managed_app_card" },
  ) { app ->
    ManagedAppItemCard(
      app = app,
      isOptimizingGame = gameBoosterState.isOptimizingGame,
      privilegedReady = privilegedReady,
      onStopAppClick = onStopAppClick,
      onOpenAppDetailsClick = onOpenAppDetailsClick,
      onOptimizeGamePackage = onOptimizeGamePackage,
      onFreezeOrAdbAppClick = onFreezeOrAdbAppClick,
      onRestrictBackgroundClick = onRestrictBackgroundClick,
      onRestoreAppClick = onRestoreAppClick,
      onUninstallAppClick = onUninstallAppClick,
    )
  }

  if (installedApps.isNotEmpty()) {
    item(key = "mgr_footer_actions", contentType = "mgr_footer") {
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        if (filteredApps.size > 12) {
          TactileTextButton(onClick = onToggleShowAllApps) {
            Text(
              text = if (showAllApps) "Ver menos" else "Ver todas (${filteredApps.size})",
              style = MaterialTheme.typography.labelLarge,
            )
          }
        }
        TactileTextButton(onClick = onRefreshAppsClick) {
          Text("Actualizar", style = MaterialTheme.typography.labelLarge)
        }
      }
    }
  }
}
