package com.nexttools.app.ui.viewmodel

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nexttools.app.NextToolsApplication
import com.nexttools.app.core.di.AppContainer
import com.nexttools.app.core.execution.TaskLane
import com.nexttools.app.core.notification.NotificationDestination
import com.nexttools.app.core.notification.SystemNotificationHelper
import com.nexttools.app.data.scanner.QrBarcodeAuditResult
import com.nexttools.app.data.scanner.QrHistoryEntry
import com.nexttools.app.data.storage.DiagnosticDatabase
import com.nexttools.app.data.storage.ExportPrivacyRedactor
import com.nexttools.app.data.storage.PdfReportGenerator
import com.nexttools.app.data.storage.SafVerifiedDocumentWriter
import com.nexttools.app.data.storage.SafWriteResult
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

  private val _hasMoreRecords = MutableStateFlow(false)
  val hasMoreRecords: StateFlow<Boolean> = _hasMoreRecords.asStateFlow()

  private val _isLoadingMoreRecords = MutableStateFlow(false)
  val isLoadingMoreRecords: StateFlow<Boolean> = _isLoadingMoreRecords.asStateFlow()

  private val _qrHistory = MutableStateFlow<List<QrHistoryEntry>>(emptyList())
  val qrHistory: StateFlow<List<QrHistoryEntry>> = _qrHistory.asStateFlow()

  private val _redactSensitiveOnExport = MutableStateFlow(true)
  val redactSensitiveOnExport: StateFlow<Boolean> = _redactSensitiveOnExport.asStateFlow()

  fun setRedactSensitiveOnExport(enabled: Boolean) {
    _redactSensitiveOnExport.value = enabled
  }

  init {
    refreshRecords()
  }

  /**
   * Recarga únicamente la ventana visible (mínimo [RECORDS_PAGE_SIZE]) solicitando +1 fila
   * para saber si existen registros más antiguos sin ejecutar una consulta COUNT(*) adicional.
   */
  fun refreshRecords() {
    viewModelScope.launch {
      val windowSize = maxOf(_savedRecords.value.size, RECORDS_PAGE_SIZE)
      val fetchLimit = (windowSize + 1).coerceAtMost(DiagnosticDatabase.MAX_RETAINED_RECORDS)
      val rows = container.diagnosticDatabase.getAllRecords(limit = fetchLimit, offset = 0)
      val hasMore = rows.size > windowSize
      _savedRecords.value = if (hasMore) rows.take(windowSize) else rows
      _hasMoreRecords.value = hasMore
      _isLoadingMoreRecords.value = false
      _qrHistory.value = container.qrScanHistoryRepository.loadHistory()
    }
  }

  /** Carga de forma perezosa la siguiente página desde SQLite al acercarse al final del scroll. */
  fun loadMoreRecords() {
    if (!_hasMoreRecords.value) return
    if (!_isLoadingMoreRecords.compareAndSet(expect = false, update = true)) return
    val current = _savedRecords.value
    if (current.size >= DiagnosticDatabase.MAX_RETAINED_RECORDS) {
      _hasMoreRecords.value = false
      _isLoadingMoreRecords.value = false
      return
    }
    viewModelScope.launch {
      try {
        val pageLimit = (RECORDS_PAGE_SIZE + 1).coerceAtMost(DiagnosticDatabase.MAX_RETAINED_RECORDS)
        val rows = container.diagnosticDatabase.getAllRecords(limit = pageLimit, offset = current.size)
        val hasMore = rows.size > RECORDS_PAGE_SIZE
        val nextPage = if (hasMore) rows.take(RECORDS_PAGE_SIZE) else rows
        val existingIds = _savedRecords.value.asSequence().map { it.id }.toHashSet()
        val uniqueNew = nextPage.filter { it.id !in existingIds }
        if (uniqueNew.isNotEmpty()) {
          _savedRecords.value = _savedRecords.value + uniqueNew
        }
        _hasMoreRecords.value = hasMore && nextPage.isNotEmpty()
      } finally {
        _isLoadingMoreRecords.value = false
      }
    }
  }

  companion object {
    /** Cantidad inicial e incremental de registros que se solicitan a SQLite por página. */
    const val RECORDS_PAGE_SIZE = 25
  }

  fun saveFullSystemSnapshotToDb(
    sensors: SensorsSnapshot,
    gps: GpsWeatherSnapshot,
    onNotify: (String) -> Unit,
  ) {
    container.taskOrchestrator.launchTracked(
      scope = viewModelScope,
      lane = TaskLane.REPORTS,
      replaceExisting = false,
      timeoutMs = 15_000L,
      operationLabel = "Guardar revisión general",
      onTimeoutOrError = { err ->
        onNotify("No se pudo guardar la revisión: ${SystemNotificationHelper.translateThrowableToSpanish(err)}.")
      },
    ) {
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
      val redact = _redactSensitiveOnExport.value
      val safeTitle = if (redact) ExportPrivacyRedactor.redactSummaryText(record.title) else record.title
      val safeSummary = if (redact) ExportPrivacyRedactor.redactSummaryText(record.summary) else record.summary
      val shareText =
        buildString {
          appendLine("NextTools • $safeTitle")
          appendLine("Categoría: ${record.category}")
          appendLine("Resumen: $safeSummary")
        }
      val sendIntent =
        Intent(Intent.ACTION_SEND).apply {
          type = "text/plain"
          putExtra(Intent.EXTRA_SUBJECT, "NextTools • $safeTitle")
          putExtra(Intent.EXTRA_TEXT, shareText)
        }
      val chooser =
        Intent.createChooser(sendIntent, "Compartir reporte de NextTools").apply {
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
      getApplication<Application>().startActivity(chooser)
    }
  }

  fun recordQrScanAutomatically(
    audit: QrBarcodeAuditResult,
    sourceLabel: String,
    thumbnailFileName: String?,
  ) {
    viewModelScope.launch {
      container.qrScanHistoryRepository.recordScan(audit, sourceLabel, thumbnailFileName)
      refreshRecords()
    }
  }

  fun deleteQrHistoryEntry(entry: QrHistoryEntry, onNotify: (String) -> Unit) {
    viewModelScope.launch {
      container.qrScanHistoryRepository.deleteEntry(entry)
      refreshRecords()
      onNotify("Escaneo eliminado del historial QR.")
    }
  }

  fun clearQrHistory(onNotify: (String) -> Unit) {
    viewModelScope.launch {
      container.qrScanHistoryRepository.clearAllQrHistory()
      refreshRecords()
      onNotify("Historial del escáner QR vaciado.")
    }
  }

  fun deleteRecord(id: Long) {
    viewModelScope.launch {
      val existing = _savedRecords.value.firstOrNull { it.id == id }
      container.qrScanHistoryRepository.cleanupThumbnailForRecord(existing)
      container.diagnosticDatabase.deleteRecord(id)
      refreshRecords()
    }
  }

  fun clearAllRecords(onNotify: (String) -> Unit) {
    viewModelScope.launch {
      container.diagnosticDatabase.clearAllRecords()
      container.qrScanHistoryRepository.clearAllThumbnailsOnly()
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
    val mimeType = if (asCsv) "text/csv" else "application/json"
    container.taskOrchestrator.launchTracked(
      scope = viewModelScope,
      lane = TaskLane.REPORTS,
      replaceExisting = false,
      timeoutMs = 20_000L,
      onTimeoutOrError = { err ->
        val msg = "Exportación $formatLabel detenida: ${SystemNotificationHelper.translateThrowableToSpanish(err)}."
        container.notificationHelper.notifyLongTaskResult(
          notificationId = SystemNotificationHelper.ID_REPORT_EXPORT,
          title = "No se pudo exportar el respaldo $formatLabel",
          body = msg,
          destination = NotificationDestination.HISTORIAL,
          isError = true,
        )
        onNotify(msg)
      },
    ) {
      val currentRecords = container.diagnosticDatabase.getAllRecordsForExport()
      val redact = _redactSensitiveOnExport.value
      val content =
        if (asCsv) {
          DiagnosticDatabase.exportRecordsAsCsv(currentRecords, redactSensitiveData = redact)
        } else if (currentRecords.isNotEmpty()) {
          DiagnosticDatabase.exportRecordsAsJson(currentRecords, redactSensitiveData = redact)
        } else {
          val hw = withContext(Dispatchers.IO) { container.hardwareRepository.captureSnapshot() }
          val net = withContext(Dispatchers.IO) { container.networkRepository.captureNetworkSnapshot() }
          DiagnosticDatabase.buildFullSnapshotJson(hw, sensors, gps, net, redactSensitiveData = redact)
        }

      val writeResult =
        SafVerifiedDocumentWriter.writeAndVerifyWithTimeoutFlag(
          context = getApplication(),
          destUri = uri,
          operationName = "exportar el respaldo $formatLabel",
          timeoutMs = 18_000L,
        ) { out ->
          out.write(content.toByteArray(Charsets.UTF_8))
          out.flush()
          true
        }
      when (writeResult) {
        is SafWriteResult.Verified -> {
          val msg = "Respaldo $formatLabel guardado y verificado (${currentRecords.size} registros)."
          container.notificationHelper.notifyExportedReport(
            title = "Respaldo $formatLabel guardado",
            body = msg,
            fileUri = uri,
            mimeType = mimeType,
          )
          onNotify(msg)
        }
        is SafWriteResult.TimedOut,
        is SafWriteResult.Failed,
        -> {
          val msg =
            when (writeResult) {
              is SafWriteResult.TimedOut -> writeResult.userMessage
              is SafWriteResult.Failed -> writeResult.userMessage
            }
          container.notificationHelper.notifyLongTaskResult(
            notificationId = SystemNotificationHelper.ID_REPORT_EXPORT,
            title = "Error al guardar respaldo $formatLabel",
            body = msg,
            destination = NotificationDestination.HISTORIAL,
            isError = true,
          )
          onNotify(msg)
        }
      }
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
      replaceExisting = false,
      timeoutMs = 25_000L,
      onTimeoutOrError = { err ->
        val msg = "Generación de PDF detenida: ${SystemNotificationHelper.translateThrowableToSpanish(err)}."
        container.notificationHelper.notifyLongTaskResult(
          notificationId = SystemNotificationHelper.ID_REPORT_EXPORT,
          title = "No se pudo generar el reporte PDF",
          body = msg,
          destination = NotificationDestination.HISTORIAL,
          isError = true,
        )
        onNotify(msg)
      },
    ) {
      val (hw, net, currentRecords) =
        withContext(Dispatchers.IO) {
          Triple(
            container.hardwareRepository.captureSnapshot(),
            container.networkRepository.captureNetworkSnapshot(),
            container.diagnosticDatabase.getAllRecordsForExport(),
          )
        }
      val writeResult =
        SafVerifiedDocumentWriter.writeAndVerifyWithTimeoutFlag(
          context = getApplication(),
          destUri = uri,
          operationName = "generar el reporte técnico PDF",
          timeoutMs = 22_000L,
        ) { out ->
          PdfReportGenerator.writeTechnicalReportPdf(
            outputStream = out,
            hardware = hw,
            network = net,
            lastNetworkDiagnostic = lastNetworkDiagnostic,
            recentRecords = currentRecords,
            redactSensitiveData = _redactSensitiveOnExport.value,
          )
          true
        }
      when (writeResult) {
        is SafWriteResult.Verified -> {
          val msg = "Reporte técnico PDF guardado y verificado."
          container.notificationHelper.notifyExportedReport(
            title = "Reporte técnico PDF guardado",
            body = msg,
            fileUri = uri,
            mimeType = "application/pdf",
          )
          onNotify(msg)
        }
        is SafWriteResult.TimedOut,
        is SafWriteResult.Failed,
        -> {
          val msg =
            when (writeResult) {
              is SafWriteResult.TimedOut -> writeResult.userMessage
              is SafWriteResult.Failed -> writeResult.userMessage
            }
          container.notificationHelper.notifyLongTaskResult(
            notificationId = SystemNotificationHelper.ID_REPORT_EXPORT,
            title = "Error al generar reporte PDF",
            body = msg,
            destination = NotificationDestination.HISTORIAL,
            isError = true,
          )
          onNotify(msg)
        }
      }
    }
  }
}
