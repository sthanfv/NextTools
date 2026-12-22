package com.nexttools.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nexttools.app.data.storage.SafHeavyFilesAnalyzer
import com.nexttools.app.domain.model.AppStorageSummary
import com.nexttools.app.domain.model.DuplicateScanReport
import com.nexttools.app.domain.model.GameBoosterState
import com.nexttools.app.domain.model.GovernanceStatus
import com.nexttools.app.domain.model.ManagedAppItem
import com.nexttools.app.domain.model.StorageCleanCandidate
import com.nexttools.app.domain.model.StorageCleanReport
import com.nexttools.app.ui.components.AdaptiveTwoColumnCardPair
import com.nexttools.app.ui.components.CalmGroupedCard
import com.nexttools.app.ui.components.CalmSectionHeader
import com.nexttools.app.ui.components.QuickOptimizationProfilesSection
import com.nexttools.app.domain.governance.QuickProfileBindings
import com.nexttools.app.ui.components.TactileFilterChip
import com.nexttools.app.ui.components.TactileTextButton
import com.nexttools.app.ui.theme.NextToolsSpacing

/**
 * Sub-pestaña 2 de Equipo: Perfiles rápidos, Modo Juegos, Limpiador SAF + Duplicados SHA-256
 * y Gestor de aplicaciones con jerarquía Material 3 Calma.
 */
fun LazyListScope.hardwareMaintenanceItems(
  isTablet: Boolean = false,
  governance: GovernanceStatus,
  gameBoosterState: GameBoosterState,
  quickProfile: QuickProfileBindings = QuickProfileBindings(),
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
  // 0. Perfiles rápidos de optimización sincronizados con Salud
  item(key = "mgr_quick_profiles", contentType = "quick_profiles") {
    QuickOptimizationProfilesSection(
      bindings = quickProfile,
      embeddedInGroup = false,
      sectionHeaderTitle = "Perfiles rápidos",
    )
  }

  // 1 y 2. Modo Juegos + Limpiador SAF y Duplicados Exactos SHA-256 (2 columnas en pantallas grandes)
  item(key = "mgr_game_and_cleaner_pair", contentType = "storage_cleaner") {
    AdaptiveTwoColumnCardPair(
      isTablet = isTablet,
      first = {
        GameBoosterCalmCard(
          gameBoosterState = gameBoosterState,
          onToggleWifiLowLatency = onToggleWifiLowLatency,
          onOpenDoNotDisturb = onOpenDoNotDisturb,
        )
      },
      second = {
        StorageCleanerCalmCard(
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

  // 2.2 Radar de archivos pesados (>= 20 MB) agrupados por categoría (Videos, APKs, Comprimidos, Docs)
  if (storageCleanReport.candidates.isNotEmpty()) {
    item(key = "saf_heavy_files_radar", contentType = "heavy_files_radar") {
      val heavyReport =
        remember(storageCleanReport.candidates) {
          SafHeavyFilesAnalyzer.analyzeCandidates(storageCleanReport.candidates)
        }
      HardwareHeavyFilesRadarCard(
        report = heavyReport,
        folderLabel = storageCleanReport.folderLabel,
        isDeleting = storageCleanReport.isDeleting,
        onDeleteCandidate = onDeleteStorageCandidate,
      )
    }
  }

  // 2.5 Desglose real de caché y almacenamiento por apps (Capa 1 · StorageStatsManager)
  item(key = "app_storage_summary_banner", contentType = "storage_summary") {
    AppStorageSummaryBannerCard(
      summary = appStorageSummary,
      onOpenUsageAccessSettings = onOpenUsageAccessSettings,
    )
  }

  // 3. Aplicaciones con fila horizontal deslizable de filtros en contenedor calmo
  item(key = "mgr_filter_header", contentType = "mgr_filter_header") {
    Column(modifier = Modifier.fillMaxWidth()) {
      CalmSectionHeader("Aplicaciones (${filteredApps.size})")
      Spacer(modifier = Modifier.height(6.dp))
      CalmGroupedCard {
        Column(
          modifier =
            Modifier
              .fillMaxWidth()
              .padding(horizontal = NextToolsSpacing.cardHorizontal, vertical = NextToolsSpacing.cardVertical),
        ) {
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
            Text(
              "Sin coincidencias.",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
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
