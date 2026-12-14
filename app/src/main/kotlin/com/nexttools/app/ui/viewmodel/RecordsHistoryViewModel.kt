package com.nexttools.app.ui.viewmodel

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nexttools.app.NextToolsApplication
import com.nexttools.app.core.di.AppContainer
import com.nexttools.app.core.execution.TaskLane
import com.nexttools.app.data.storage.DiagnosticDatabase
import com.nexttools.app.data.storage.PdfReportGenerator
import com.nexttools.app.domain.model.DiagnosticRecord
import com.nexttools.app.domain.model.GpsWeatherSnapshot
import com.nexttools.app.domain.model.NetworkDiagnosticResult
import com.nexttools.app.domain.model.SensorsSnapshot
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * ViewModel dedicado a la pestaña Historial:
 * Persistencia SQLite WAL, compartir reportes y exportación SAF en PDF A4, CSV y JSON.
 */
class RecordsHistoryViewModel(application: Application) : AndroidViewModel(application) {

  private val container: AppContainer =
    (application as? NextToolsApplication)?.container ?: AppContainer(application)

  private val _savedRecords = MutableStateFlow<List<DiagnosticRecord>>(emptyList())
  val savedRecords: StateFlow<List<DiagnosticRecord>> = _savedRecords.asStateFlow()

  init {
    refreshRecords()
  }

  fun refreshRecords() {
    viewModelScope.launch { _savedRecords.value = container.diagnosticDatabase.getAllRecords() }
  }

  fun saveFullSystemSnapshotToDb(
    sensors: SensorsSnapshot,
    gps: GpsWeatherSnapshot,
    onNotify: (String) -> Unit,
  ) {
    container.taskOrchestrator.launchTracked(scope = viewModelScope, lane = TaskLane.REPORTS, timeoutMs = 15_000L) {
      val hw = withContext(Dispatchers.IO) { container.hardwareRepository.captureSnapshot() }
      val net = withContext(Dispatchers.IO) { container.networkRepository.captureNetworkSnapshot() }
      val payload = DiagnosticDatabase.buildFullSnapshotJson(hw, sensors, gps, net)
      val displayTitle = hw.commercialName.ifBlank { "${hw.deviceManufacturer} ${hw.deviceModel}".trim() }
      val summary =
        String.format(
          Locale.getDefault(),
          "%s | Batería %d%% (%.1f°C • %.1fW) | RAM %d/%d MB | Red: %s",
          displayTitle,
          hw.batteryPercent,
          hw.batteryTempCelsius,
          hw.batteryPowerWatts,
          hw.usedRamMb,
          hw.totalRamMb,
          net.transportType,
        )
      container.diagnosticDatabase.insertRecord("REVISIÓN", "Estado general de mi equipo", summary, payload)
      refreshRecords()
      onNotify("Revisión guardada en tu Historial.")
    }
  }

  fun saveQrScanToDb(
    title: String,
    summary: String,
    payloadJson: String,
    onNotify: (String) -> Unit,
  ) {
    viewModelScope.launch {
      container.diagnosticDatabase.insertRecord("ESCÁNER QR", title, summary, payloadJson)
      refreshRecords()
      onNotify("Código guardado en tu Historial.")
    }
  }

  fun shareRecord(record: DiagnosticRecord) {
    runCatching {
      val shareText =
        buildString {
          appendLine("NextTools • ${record.title}")
          appendLine("Categoría: ${record.category}")
          appendLine("Resumen: ${record.summary}")
        }
      val sendIntent =
        Intent(Intent.ACTION_SEND).apply {
          type = "text/plain"
          putExtra(Intent.EXTRA_SUBJECT, "NextTools • ${record.title}")
          putExtra(Intent.EXTRA_TEXT, shareText)
        }
      val chooser =
        Intent.createChooser(sendIntent, "Compartir reporte de NextTools").apply {
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
      getApplication<Application>().startActivity(chooser)
    }
  }

  fun deleteRecord(id: Long) {
    viewModelScope.launch {
      container.diagnosticDatabase.deleteRecord(id)
      refreshRecords()
    }
  }

  fun clearAllRecords(onNotify: (String) -> Unit) {
    viewModelScope.launch {
      container.diagnosticDatabase.clearAllRecords()
      refreshRecords()
      onNotify("Historial vaciado correctamente.")
    }
  }

  fun exportRecordsToStorageUri(
    uri: Uri,
    asCsv: Boolean,
    sensors: SensorsSnapshot,
    gps: GpsWeatherSnapshot,
    onNotify: (String) -> Unit,
  ) {
    val formatLabel = if (asCsv) "CSV" else "JSON"
    container.taskOrchestrator.launchTracked(
      scope = viewModelScope,
      lane = TaskLane.REPORTS,
      timeoutMs = 20_000L,
      onTimeoutOrError = { err ->
        val msg =
          "Exportación $formatLabel detenida: ${com.nexttools.app.core.notification.SystemNotificationHelper.translateThrowableToSpanish(err)}."
        container.notificationHelper.notifyTaskStatus(
          notificationId = com.nexttools.app.core.notification.SystemNotificationHelper.ID_REPORT_EXPORT,
          taskTitle = "Exportación de Historial ($formatLabel)",
          status = com.nexttools.app.core.notification.TaskNotificationStatus.ERROR,
          detail = msg,
        )
        onNotify(msg)
      },
    ) {
      val currentRecords = container.diagnosticDatabase.getAllRecordsForExport()
      val content =
        if (asCsv) {
          DiagnosticDatabase.exportRecordsAsCsv(currentRecords)
        } else if (currentRecords.isNotEmpty()) {
          DiagnosticDatabase.exportRecordsAsJson(currentRecords)
        } else {
          val hw = withContext(Dispatchers.IO) { container.hardwareRepository.captureSnapshot() }
          val net = withContext(Dispatchers.IO) { container.networkRepository.captureNetworkSnapshot() }
          DiagnosticDatabase.buildFullSnapshotJson(hw, sensors, gps, net)
        }

      val written =
        withContext(Dispatchers.IO) {
          runCatching {
              val stream = getApplication<Application>().contentResolver.openOutputStream(uri) ?: return@runCatching false
              stream.use { out ->
                out.write(content.toByteArray(Charsets.UTF_8))
                out.flush()
              }
              true
            }
            .getOrDefault(false)
        }
      val msg =
        if (written) "Respaldo $formatLabel guardado correctamente (${currentRecords.size} registros)."
        else "No fue posible escribir el archivo $formatLabel en la ubicación seleccionada."
      container.notificationHelper.notifyTaskStatus(
        notificationId = com.nexttools.app.core.notification.SystemNotificationHelper.ID_REPORT_EXPORT,
        taskTitle = "Exportación de Historial ($formatLabel)",
        status =
          if (written) com.nexttools.app.core.notification.TaskNotificationStatus.COMPLETADA
          else com.nexttools.app.core.notification.TaskNotificationStatus.ERROR,
        detail = msg,
      )
      onNotify(msg)
    }
  }

  fun exportPdfReportToStorageUri(
    uri: Uri,
    lastNetworkDiagnostic: NetworkDiagnosticResult?,
    onNotify: (String) -> Unit,
  ) {
    container.taskOrchestrator.launchTracked(
      scope = viewModelScope,
      lane = TaskLane.REPORTS,
      timeoutMs = 25_000L,
      onTimeoutOrError = { err ->
        val msg =
          "Generación de PDF detenida: ${com.nexttools.app.core.notification.SystemNotificationHelper.translateThrowableToSpanish(err)}."
        container.notificationHelper.notifyTaskStatus(
          notificationId = com.nexttools.app.core.notification.SystemNotificationHelper.ID_REPORT_EXPORT,
          taskTitle = "Reporte Técnico PDF",
          status = com.nexttools.app.core.notification.TaskNotificationStatus.ERROR,
          detail = msg,
        )
        onNotify(msg)
      },
    ) {
      val written =
        withContext(Dispatchers.IO) {
          val hw = container.hardwareRepository.captureSnapshot()
          val net = container.networkRepository.captureNetworkSnapshot()
          val currentRecords = container.diagnosticDatabase.getAllRecordsForExport()
          runCatching {
              val stream = getApplication<Application>().contentResolver.openOutputStream(uri) ?: return@runCatching false
              stream.use { out ->
                PdfReportGenerator.writeTechnicalReportPdf(
                  outputStream = out,
                  hardware = hw,
                  network = net,
                  lastNetworkDiagnostic = lastNetworkDiagnostic,
                  recentRecords = currentRecords,
                )
              }
              true
            }
            .getOrDefault(false)
        }
      val msg =
        if (written) "Reporte técnico PDF generado y guardado correctamente."
        else "No fue posible generar el reporte PDF en la ubicación seleccionada."
      container.notificationHelper.notifyTaskStatus(
        notificationId = com.nexttools.app.core.notification.SystemNotificationHelper.ID_REPORT_EXPORT,
        taskTitle = "Reporte Técnico PDF",
        status =
          if (written) com.nexttools.app.core.notification.TaskNotificationStatus.COMPLETADA
          else com.nexttools.app.core.notification.TaskNotificationStatus.ERROR,
        detail = msg,
      )
      onNotify(msg)
    }
  }
}
