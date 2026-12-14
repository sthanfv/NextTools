package com.nexttools.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexttools.app.data.governance.UadSafetyCatalog
import com.nexttools.app.domain.model.DuplicateScanReport
import com.nexttools.app.domain.model.GameBoosterState
import com.nexttools.app.domain.model.GovernanceStatus
import com.nexttools.app.domain.model.ManagedAppItem
import com.nexttools.app.domain.model.StorageCleanCandidate
import com.nexttools.app.domain.model.StorageCleanCategory
import com.nexttools.app.domain.model.StorageCleanReport
import com.nexttools.app.domain.model.UadSafetyTier
import com.nexttools.app.ui.components.GlassCard
import com.nexttools.app.ui.components.MetricKeyValueRow
import com.nexttools.app.ui.components.formatBytesReadable
import java.util.Locale

/**
 * Sub-pestaña 2 de Mi Equipo (v2.1.0): Modo Juegos, Limpiador SAF + Duplicados SHA-256
 * y Gestor/Debloater UAD-NG sin textos redundantes.
 */
fun LazyListScope.hardwareMaintenanceItems(
  governance: GovernanceStatus,
  gameBoosterState: GameBoosterState,
  storageCleanReport: StorageCleanReport,
  duplicateScanReport: DuplicateScanReport,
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
  onPickStorageFolderClick: () -> Unit,
  onCancelStorageScan: () -> Unit,
  onDeleteStorageCandidate: (StorageCleanCandidate) -> Unit,
  onCleanSafeJunkClick: () -> Unit,
  onStopAppClick: (String) -> Unit,
  onFreezeOrAdbAppClick: (String) -> Unit,
  onUninstallAppClick: (String) -> Unit,
  onRefreshAppsClick: () -> Unit,
) {
  // 1. Modo Juegos
  item {
    GlassCard(
      title = "Modo Juegos",
      subtitle = "Wi-Fi de baja latencia nativo, No Molestar y precompilación AOT",
    ) {
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (gameBoosterState.isWifiLowLatencyActive) {
          Button(onClick = { onToggleWifiLowLatency(false) }, modifier = Modifier.weight(1.2f)) {
            Text("Wi-Fi Gaming: ON", maxLines = 1)
          }
        } else {
          FilledTonalButton(onClick = { onToggleWifiLowLatency(true) }, modifier = Modifier.weight(1.2f)) {
            Text("Activar Wi-Fi Gaming", maxLines = 1)
          }
        }
        OutlinedButton(onClick = onOpenDoNotDisturb, modifier = Modifier.weight(0.9f)) {
          Text("No Molestar", maxLines = 1)
        }
      }
      gameBoosterState.lastBoostSummary?.let { msg ->
        Spacer(modifier = Modifier.height(6.dp))
        Text(
          text = msg,
          style = MaterialTheme.typography.labelMedium,
          color = Color(0xFF34D399),
          fontWeight = FontWeight.SemiBold,
        )
      }
    }
  }

  // 2. Limpiador SAF y Duplicados Exactos SHA-256
  item {
    GlassCard(
      title = "Limpiador y Duplicados",
      subtitle = "APKs sobrantes, temporales, carpetas vacías y copias exactas SHA-256",
    ) {
      if (storageCleanReport.isScanning || duplicateScanReport.isScanning) {
        Text("Analizando carpeta y calculando huellas SHA-256...", style = MaterialTheme.typography.bodyMedium)
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedButton(onClick = onCancelStorageScan, modifier = Modifier.fillMaxWidth()) {
          Text("Cancelar")
        }
      } else {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Button(
            onClick = onPickStorageFolderClick,
            enabled = !storageCleanReport.isDeleting,
            modifier = Modifier.weight(1.25f),
          ) {
            Text("Elegir Carpeta")
          }
          val safeJunkCount =
            storageCleanReport.candidates.count { it.category != StorageCleanCategory.ARCHIVO_GRANDE }
          if (safeJunkCount > 0) {
            FilledTonalButton(
              onClick = onCleanSafeJunkClick,
              enabled = !storageCleanReport.isDeleting,
              modifier = Modifier.weight(0.9f),
            ) {
              Text("Limpiar ($safeJunkCount)")
            }
          }
        }
      }

      if (storageCleanReport.folderLabel.isNotBlank()) {
        Spacer(modifier = Modifier.height(8.dp))
        MetricKeyValueRow(
          "Carpeta",
          "${storageCleanReport.folderLabel} (${storageCleanReport.scannedFilesCount} arch.)",
        )
        MetricKeyValueRow("Recuperable", formatBytesReadable(storageCleanReport.totalReclaimableBytes))
        MetricKeyValueRow(
          "Duplicados",
          "${duplicateScanReport.duplicateGroups.size} grupos (${formatBytesReadable(duplicateScanReport.totalWastedBytes)})",
        )
      }

      storageCleanReport.lastDeletedSummary?.let { msg ->
        Spacer(modifier = Modifier.height(4.dp))
        Text(msg, style = MaterialTheme.typography.labelMedium, color = Color(0xFF34D399), fontWeight = FontWeight.SemiBold)
      }

      if (duplicateScanReport.topFolders.isNotEmpty()) {
        Spacer(modifier = Modifier.height(8.dp))
        Text("Subcarpetas más pesadas:", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        duplicateScanReport.topFolders.take(4).forEach { folder ->
          MetricKeyValueRow("${folder.folderName} (${folder.fileCount})", formatBytesReadable(folder.totalBytes))
        }
      }

      if (duplicateScanReport.duplicateGroups.isNotEmpty()) {
        Spacer(modifier = Modifier.height(8.dp))
        Text("Duplicados exactos:", style = MaterialTheme.typography.labelMedium, color = Color(0xFFF59E0B))
        duplicateScanReport.duplicateGroups.take(6).forEach { group ->
          val extraCopy = group.files.lastOrNull() ?: return@forEach
          HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
              Text(extraCopy.displayName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
              Text(
                "${group.files.size} copias • ${formatBytesReadable(group.wastedBytes)} (#${group.sha256Short})",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            OutlinedButton(
              onClick = { onDeleteStorageCandidate(extraCopy) },
              enabled = !storageCleanReport.isDeleting,
              contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
            ) {
              Text("Borrar copia", style = MaterialTheme.typography.labelSmall)
            }
          }
        }
      }

      if (storageCleanReport.candidates.isNotEmpty()) {
        Spacer(modifier = Modifier.height(8.dp))
        storageCleanReport.candidates.take(10).forEachIndexed { idx, item ->
          if (idx > 0) HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
              Text(item.displayName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
              Text(
                "${item.category.label} • ${if (item.sizeBytes > 0L) formatBytesReadable(item.sizeBytes) else "Vacía"}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            OutlinedButton(
              onClick = { onDeleteStorageCandidate(item) },
              enabled = !storageCleanReport.isDeleting,
              contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
            ) {
              Text("Borrar", style = MaterialTheme.typography.labelSmall)
            }
          }
        }
      }
    }
  }

  // 3. Aplicaciones, Debloater UAD-NG y Boost AOT (filas limpias sin frases repetidas)
  item {
    GlassCard(title = "Aplicaciones (${filteredApps.size})") {
      OutlinedTextField(
        value = appSearchQuery,
        onValueChange = onAppSearchChange,
        label = { Text("Buscar aplicación o paquete") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
      )
      Spacer(modifier = Modifier.height(8.dp))
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = appFilterMode == 0, onClick = { onAppFilterChange(0) }, label = { Text("Instaladas") })
        FilterChip(selected = appFilterMode == 1, onClick = { onAppFilterChange(1) }, label = { Text("Sistema / Bloat") })
        FilterChip(selected = appFilterMode == 2, onClick = { onAppFilterChange(2) }, label = { Text("Todas") })
      }
      Spacer(modifier = Modifier.height(8.dp))

      val displayedApps = if (showAllApps) filteredApps.take(35) else filteredApps.take(6)
      if (installedApps.isEmpty()) {
        Text("Cargando aplicaciones...", style = MaterialTheme.typography.bodyMedium)
      } else if (displayedApps.isEmpty()) {
        Text("Sin coincidencias.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
      } else {
        displayedApps.forEachIndexed { idx, app ->
          if (idx > 0) HorizontalDivider(modifier = Modifier.padding(vertical = 7.dp))
          val uadTier = UadSafetyCatalog.classifySafetyTier(app.packageName, app.isSystemApp)
          val specificNote = UadSafetyCatalog.describeSpecificBloatNote(app.packageName, app.isSystemApp)
          val tierColor =
            when (uadTier) {
              UadSafetyTier.RECOMENDADO -> Color(0xFF34D399)
              UadSafetyTier.PRECAUCION -> Color(0xFFF59E0B)
              UadSafetyTier.CRITICO -> MaterialTheme.colorScheme.error
            }

          Column(modifier = Modifier.fillMaxWidth()) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text(
                text = app.appName,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(end = 8.dp),
              )
              Text(
                text = String.format(Locale.getDefault(), "%.1f MB", app.sizeMb),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
              )
            }

            if (specificNote != null) {
              Text(
                text = "${uadTier.label} • $specificNote",
                style = MaterialTheme.typography.labelSmall,
                color = tierColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
              )
            } else if (app.isSystemApp) {
              Text(
                text = "${uadTier.label} • ${app.packageName}",
                style = MaterialTheme.typography.labelSmall,
                color = tierColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }

            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              FilledTonalButton(
                onClick = { onStopAppClick(app.packageName) },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
              ) {
                Text("Detener", style = MaterialTheme.typography.labelSmall)
              }
              OutlinedButton(
                onClick = { onOptimizeGamePackage(app.packageName) },
                enabled = !gameBoosterState.isOptimizingGame,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
              ) {
                Text("Boost AOT", style = MaterialTheme.typography.labelSmall)
              }
              if (app.isSystemApp) {
                OutlinedButton(
                  onClick = { onFreezeOrAdbAppClick(app.packageName) },
                  contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                ) {
                  Text(if (governance.hasRootAccess) "Congelar" else "ADB", style = MaterialTheme.typography.labelSmall)
                }
              } else {
                OutlinedButton(
                  onClick = { onUninstallAppClick(app.packageName) },
                  contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                ) {
                  Text("Borrar", style = MaterialTheme.typography.labelSmall)
                }
              }
            }
          }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
          if (filteredApps.size > 6) {
            TextButton(onClick = onToggleShowAllApps) {
              Text(if (showAllApps) "Mostrar menos" else "Ver todas (${filteredApps.size})")
            }
          }
          TextButton(onClick = onRefreshAppsClick) { Text("Actualizar") }
        }
      }
    }
  }
}
