package com.nexttools.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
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
import com.nexttools.app.ui.components.AdaptiveTwoColumnCardPair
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
import com.nexttools.app.ui.theme.nextToolsSemanticColors

/**
 * Sub-pestaña 2 de Equipo: Modo Juegos, Limpiador SAF + Duplicados SHA-256
 * con listas agrupadas en acordeones colapsables y Gestor UAD-NG aireado.
 */
fun LazyListScope.hardwareMaintenanceItems(
  isTablet: Boolean = false,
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
  // 1 y 2. Modo Juegos + Limpiador SAF y Duplicados Exactos SHA-256 (2 columnas en pantallas grandes)
  item(key = "mgr_game_and_cleaner_pair", contentType = "storage_cleaner") {
    AdaptiveTwoColumnCardPair(
      isTablet = isTablet,
      first = {
        GameBoosterCard(
          gameBoosterState = gameBoosterState,
          onToggleWifiLowLatency = onToggleWifiLowLatency,
          onOpenDoNotDisturb = onOpenDoNotDisturb,
        )
      },
      second = {
        StorageCleanerAndDuplicatesCard(
          storageCleanReport = storageCleanReport,
          duplicateScanReport = duplicateScanReport,
          onPickStorageFolderClick = onPickStorageFolderClick,
          onCancelStorageScan = onCancelStorageScan,
          onDeleteStorageCandidate = onDeleteStorageCandidate,
          onCleanSafeJunkClick = onCleanSafeJunkClick,
        )
      },
    )
  }

  // 2.5 Desglose real de caché y almacenamiento por apps (Capa 1 · StorageStatsManager)
  item(key = "app_storage_summary_banner", contentType = "storage_summary") {
    AppStorageSummaryBannerCard(
      summary = appStorageSummary,
      onOpenUsageAccessSettings = onOpenUsageAccessSettings,
    )
  }

  // 3. Aplicaciones con fila horizontal deslizable de filtros (Instaladas, Sistema, Todas, Temporales)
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
      LazyRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(NextToolsSpacing.chipHorizontalGap),
      ) {
        item(key = "filter_installed") {
          TactileFilterChip(
            selected = appFilterMode == 0,
            onClick = { onAppFilterChange(0) },
            label = { Text("Instaladas", maxLines = 1, softWrap = false) },
          )
        }
        item(key = "filter_system") {
          TactileFilterChip(
            selected = appFilterMode == 1,
            onClick = { onAppFilterChange(1) },
            label = { Text("Sistema", maxLines = 1, softWrap = false) },
          )
        }
        item(key = "filter_all") {
          TactileFilterChip(
            selected = appFilterMode == 2,
            onClick = { onAppFilterChange(2) },
            label = { Text("Todas", maxLines = 1, softWrap = false) },
          )
        }
        item(key = "filter_temp") {
          TactileFilterChip(
            selected = appFilterMode == 3,
            onClick = { onAppFilterChange(3) },
            label = { Text("Temporales", maxLines = 1, softWrap = false) },
          )
        }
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

@Composable
private fun GameBoosterCard(
  gameBoosterState: GameBoosterState,
  onToggleWifiLowLatency: (Boolean) -> Unit,
  onOpenDoNotDisturb: () -> Unit,
) {
  GlassCard(title = "Modo Juegos") {
    Text(
      text =
        "Reduce la latencia Wi-Fi mientras juegas (se libera al minimizar) y abre No Molestar para evitar interrupciones.",
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))
    AdaptiveActionRow(
      primary = {
        TactileFilledTonalButton(
          onClick = { onToggleWifiLowLatency(!gameBoosterState.isWifiLowLatencyActive) },
          modifier = Modifier.fillMaxWidth(),
          contentPadding = CompactButtonPadding,
        ) {
          Text(
            text = if (gameBoosterState.isWifiLowLatencyActive) "Desactivar Wi-Fi Baja Latencia" else "Wi-Fi Baja Latencia",
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      },
      secondary = {
        TactileOutlinedButton(
          onClick = onOpenDoNotDisturb,
          modifier = Modifier.fillMaxWidth(),
          contentPadding = CompactButtonPadding,
        ) { Text("No Molestar", maxLines = 1, overflow = TextOverflow.Ellipsis) }
      },
    )
    gameBoosterState.lastBoostSummary?.let { summary ->
      Spacer(modifier = Modifier.height(8.dp))
      Text(text = summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
    }
  }
}

@Composable
private fun StorageCleanerAndDuplicatesCard(
  storageCleanReport: StorageCleanReport,
  duplicateScanReport: DuplicateScanReport,
  onPickStorageFolderClick: () -> Unit,
  onCancelStorageScan: () -> Unit,
  onDeleteStorageCandidate: (StorageCleanCandidate) -> Unit,
  onCleanSafeJunkClick: () -> Unit,
) {
  GlassCard(title = "Limpiador y Duplicados") {
    val scanningAny = storageCleanReport.isScanning || duplicateScanReport.isScanning
    AdaptiveActionRow(
      primary = {
        TactileButton(
          onClick = onPickStorageFolderClick,
          enabled = !scanningAny && !storageCleanReport.isDeleting,
          modifier = Modifier.fillMaxWidth(),
          contentPadding = CompactButtonPadding,
        ) {
          Text(
            text = if (scanningAny) "Analizando..." else "Analizar carpeta",
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      },
      secondary = {
        if (scanningAny) {
          TactileOutlinedButton(
            onClick = onCancelStorageScan,
            modifier = Modifier.fillMaxWidth(),
            contentPadding = CompactButtonPadding,
            hapticType = TactileFeedbackType.REJECT,
          ) { Text("Cancelar", maxLines = 1, overflow = TextOverflow.Ellipsis) }
        } else if (storageCleanReport.candidates.isNotEmpty()) {
          TactileFilledTonalButton(
            onClick = onCleanSafeJunkClick,
            enabled = !storageCleanReport.isDeleting,
            modifier = Modifier.fillMaxWidth(),
            contentPadding = CompactButtonPadding,
            hapticType = TactileFeedbackType.REJECT,
          ) { Text("Limpiar basura", maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
      },
    )

    if (storageCleanReport.folderLabel.isNotBlank()) {
      Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))
      MetricKeyValueRow("Carpeta analizada", storageCleanReport.folderLabel)
      MetricKeyValueRow("Archivos revisados", "${storageCleanReport.scannedFilesCount}")
      MetricKeyValueRow("Espacio recuperable", formatBytesReadable(storageCleanReport.totalReclaimableBytes))
      if (duplicateScanReport.totalWastedBytes > 0L) {
        MetricKeyValueRow("Duplicados exactos", formatBytesReadable(duplicateScanReport.totalWastedBytes))
      }
    }

    storageCleanReport.lastDeletedSummary?.let { msg ->
      Spacer(modifier = Modifier.height(6.dp))
      Text(msg, style = MaterialTheme.typography.bodySmall, color = nextToolsSemanticColors().success)
    }

    if (duplicateScanReport.topFolders.isNotEmpty()) {
      Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))
      ExpandableTechnicalSection(
        toggleTitle = "Carpetas que más ocupan (${duplicateScanReport.topFolders.size})",
        initialExpanded = false,
      ) {
        duplicateScanReport.topFolders.take(6).forEach { folder ->
          MetricKeyValueRow("${folder.folderName} (${folder.fileCount})", formatBytesReadable(folder.totalBytes))
        }
      }
    }

    if (duplicateScanReport.duplicateGroups.isNotEmpty()) {
      Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))
      ExpandableTechnicalSection(
        toggleTitle = "Archivos duplicados (${duplicateScanReport.duplicateGroups.size} grupos • ${formatBytesReadable(duplicateScanReport.totalWastedBytes)})",
        initialExpanded = false,
      ) {
        duplicateScanReport.duplicateGroups.take(6).forEach { group ->
          Text(
            text =
              "${group.files.size} copias exactas • ${formatBytesReadable(group.fileSizeBytes)} c/u (${group.sha256Short})",
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
          )
          group.files.drop(1).take(2).forEach { dup ->
            Row(
              modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text(
                text = dup.displayName,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
              )
              TactileTextButton(
                onClick = { onDeleteStorageCandidate(dup) },
                hapticType = TactileFeedbackType.REJECT,
              ) { Text("Borrar copia") }
            }
          }
          HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
        }
      }
    }

    if (storageCleanReport.candidates.isNotEmpty()) {
      Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))
      ExpandableTechnicalSection(
        toggleTitle =
          "Archivos sugeridos para limpiar (${storageCleanReport.candidates.size} • " +
            "${formatBytesReadable(storageCleanReport.totalReclaimableBytes)})",
        initialExpanded = false,
      ) {
        storageCleanReport.candidates.take(10).forEach { item ->
          val categoryColor =
            if (item.category == StorageCleanCategory.APK_OBSOLETO || item.category == StorageCleanCategory.TEMPORAL) {
              nextToolsSemanticColors().success
            } else {
              MaterialTheme.colorScheme.onSurfaceVariant
            }
          Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(
              text = "${item.displayName} • ${item.category.label} (${formatBytesReadable(item.sizeBytes)})",
              style = MaterialTheme.typography.bodySmall,
              color = categoryColor,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f),
            )
            TactileTextButton(
              onClick = { onDeleteStorageCandidate(item) },
              enabled = !storageCleanReport.isDeleting,
              hapticType = TactileFeedbackType.REJECT,
            ) { Text("Borrar") }
          }
        }
      }
    }
  }
}

