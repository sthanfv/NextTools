package com.nexttools.app.ui.navigation

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nexttools.app.ui.screens.RecordsScreen
import com.nexttools.app.ui.viewmodel.NetworkDiagnosticsViewModel
import com.nexttools.app.ui.viewmodel.RecordsHistoryViewModel
import com.nexttools.app.ui.viewmodel.ToolsSensorsViewModel

/**
 * Página aislada para la pestaña Historial: solo observa registros SQLite y lee estados puntuales al exportar.
 * Extraída de `NavigationTabPages.kt` para mantener todos los archivos de navegación con margen amplio.
 */
@Composable
internal fun RecordsTabPage(
  toolsVm: ToolsSensorsViewModel,
  networkVm: NetworkDiagnosticsViewModel,
  recordsVm: RecordsHistoryViewModel,
  notify: (String) -> Unit,
) {
  val records by recordsVm.savedRecords.collectAsStateWithLifecycle()
  val hasMore by recordsVm.hasMoreRecords.collectAsStateWithLifecycle()
  val isLoadingMore by recordsVm.isLoadingMoreRecords.collectAsStateWithLifecycle()
  val redactOnExport by recordsVm.redactSensitiveOnExport.collectAsStateWithLifecycle()
  val exportJsonLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
    if (uri != null) recordsVm.exportRecordsToStorageUri(uri, false, toolsVm.sensorsState.value, toolsVm.gpsWeatherState.value, notify)
  }
  val exportCsvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
    if (uri != null) recordsVm.exportRecordsToStorageUri(uri, true, toolsVm.sensorsState.value, toolsVm.gpsWeatherState.value, notify)
  }
  val exportPdfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
    if (uri != null) recordsVm.exportPdfReportToStorageUri(uri, networkVm.lastNetworkDiagnostic.value, notify)
  }
  RecordsScreen(
    records = records,
    onCaptureNewSnapshot = { recordsVm.saveFullSystemSnapshotToDb(toolsVm.sensorsState.value, toolsVm.gpsWeatherState.value, notify) },
    onExportPdfReport = { exportPdfLauncher.launch("nexttools_reporte_${System.currentTimeMillis()}.pdf") },
    onExportJsonFile = { exportJsonLauncher.launch("nexttools_respaldo_${System.currentTimeMillis()}.json") },
    onExportCsvFile = { exportCsvLauncher.launch("nexttools_historial_${System.currentTimeMillis()}.csv") },
    onShareRecord = recordsVm::shareRecord, onDeleteRecord = recordsVm::deleteRecord,
    onClearAllRecords = { recordsVm.clearAllRecords(notify) },
    redactSensitiveOnExport = redactOnExport, onToggleRedactSensitiveOnExport = recordsVm::setRedactSensitiveOnExport,
    hasMoreRecords = hasMore, isLoadingMoreRecords = isLoadingMore, onLoadMoreRecords = recordsVm::loadMoreRecords,
  )
}
