package com.nexttools.app.ui.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nexttools.app.NextToolsApplication
import com.nexttools.app.core.di.AppContainer
import com.nexttools.app.core.execution.TaskLane
import com.nexttools.app.core.execution.TaskOrchestrator
import com.nexttools.app.core.notification.SystemNotificationHelper
import com.nexttools.app.core.notification.TaskNotificationStatus
import com.nexttools.app.domain.model.DuplicateScanReport
import com.nexttools.app.domain.model.SecurityAuditReport
import com.nexttools.app.domain.model.SecurityRiskLevel
import com.nexttools.app.domain.model.StorageCleanCandidate
import com.nexttools.app.domain.model.StorageCleanCategory
import com.nexttools.app.domain.model.StorageCleanReport
import com.nexttools.app.ui.components.formatBytesReadable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * ViewModel dedicado a Seguridad Offline (Auditor de Privacidad APK) y Almacenamiento Profundo
 * (Limpiador SAF + Buscador de Duplicados SHA-256) bajo [TaskOrchestrator] con notificaciones
 * nativas de estado 100 % en español.
 */
class StorageAndSecurityViewModel(application: Application) : AndroidViewModel(application) {

  private val container: AppContainer =
    (application as? NextToolsApplication)?.container ?: AppContainer(application)
  private val orchestrator = container.taskOrchestrator

  private val _securityAuditReport = MutableStateFlow(SecurityAuditReport())
  val securityAuditReport: StateFlow<SecurityAuditReport> = _securityAuditReport.asStateFlow()

  private val _storageCleanReport = MutableStateFlow(StorageCleanReport())
  val storageCleanReport: StateFlow<StorageCleanReport> = _storageCleanReport.asStateFlow()

  private val _duplicateScanReport = MutableStateFlow(DuplicateScanReport())
  val duplicateScanReport: StateFlow<DuplicateScanReport> = _duplicateScanReport.asStateFlow()

  /**
   * Ejecuta el Auditor de Privacidad y Permisos 100 % offline en carril SECURITY con notificación de estado.
   */
  fun runSecurityAudit(includeSystemApps: Boolean, onNotify: (String) -> Unit) {
    orchestrator.launchTracked(
      scope = viewModelScope,
      lane = TaskLane.SECURITY,
      timeoutMs = TaskOrchestrator.SCAN_TIMEOUT_MS,
      onTimeoutOrError = { err ->
        _securityAuditReport.update { it.copy(isScanning = false) }
        val reason = SystemNotificationHelper.translateThrowableToSpanish(err)
        val msg = "Auditoría interrumpida: $reason."
        container.notificationHelper.notifyTaskStatus(
          notificationId = SystemNotificationHelper.ID_SECURITY_SCAN,
          taskTitle = "Auditoría de Privacidad APK",
          status = TaskNotificationStatus.ERROR,
          detail = msg,
        )
        onNotify(msg)
      },
    ) {
      _securityAuditReport.update {
        it.copy(isScanning = true, scannedCount = 0, totalToScan = 0, lastScanSummary = null)
      }
      try {
        val audited =
          container.securityScannerRepository.scanInstalledApps(includeSystemApps) { done, total ->
            _securityAuditReport.update { it.copy(scannedCount = done, totalToScan = total) }
          }
        val high = audited.count { it.riskLevel == SecurityRiskLevel.ALTO }
        val review = audited.count { it.riskLevel == SecurityRiskLevel.REVISION }
        val trackers = audited.sumOf { it.detectedTrackers.size }
        val summary =
          if (high == 0 && review == 0) {
            "Sin alertas: ${audited.size} apps revisadas y $trackers SDKs detectados."
          } else {
            "${audited.size} apps revisadas • $high riesgo alto • $review a revisar • $trackers SDKs."
          }
        _securityAuditReport.value =
          SecurityAuditReport(
            isScanning = false,
            scannedCount = audited.size,
            totalToScan = audited.size,
            highRiskCount = high,
            reviewCount = review,
            totalTrackersDetected = trackers,
            items = audited,
            lastScanSummary = summary,
          )
        container.notificationHelper.notifyTaskStatus(
          notificationId = SystemNotificationHelper.ID_SECURITY_SCAN,
          taskTitle = "Auditoría de Privacidad APK",
          status = if (high > 0 || review > 0) TaskNotificationStatus.CON_ALERTAS else TaskNotificationStatus.COMPLETADA,
          detail = summary,
        )
        onNotify(summary)
      } finally {
        _securityAuditReport.update { it.copy(isScanning = false) }
      }
    }
  }

  fun cancelSecurityAudit(onNotify: (String) -> Unit) {
    orchestrator.cancelLane(TaskLane.SECURITY)
    _securityAuditReport.update { it.copy(isScanning = false) }
    val msg = "Escaneo de privacidad cancelado por el usuario."
    container.notificationHelper.notifyTaskStatus(
      notificationId = SystemNotificationHelper.ID_SECURITY_SCAN,
      taskTitle = "Auditoría de Privacidad APK",
      status = TaskNotificationStatus.CANCELADA,
      detail = msg,
    )
    onNotify(msg)
  }

  /**
   * Escanea la carpeta SAF buscando basura real + duplicados exactos SHA-256 y mapa de espacio.
   */
  fun scanAuthorizedStorageTree(treeUri: Uri, onNotify: (String) -> Unit) {
    val folderName =
      runCatching { treeUri.lastPathSegment?.substringAfterLast(':')?.ifBlank { "Carpeta elegida" } }
        .getOrNull() ?: "Carpeta elegida"

    orchestrator.launchTracked(
      scope = viewModelScope,
      lane = TaskLane.STORAGE,
      timeoutMs = TaskOrchestrator.SCAN_TIMEOUT_MS,
      onTimeoutOrError = { err ->
        _storageCleanReport.update { it.copy(isScanning = false) }
        _duplicateScanReport.update { it.copy(isScanning = false) }
        val reason = SystemNotificationHelper.translateThrowableToSpanish(err)
        val msg = "Escaneo de '$folderName' detenido: $reason."
        container.notificationHelper.notifyTaskStatus(
          notificationId = SystemNotificationHelper.ID_STORAGE_SCAN,
          taskTitle = "Análisis de Almacenamiento",
          status = TaskNotificationStatus.ERROR,
          detail = msg,
        )
        onNotify(msg)
      },
    ) {
      _storageCleanReport.update {
        it.copy(folderLabel = folderName, isScanning = true, lastDeletedSummary = null)
      }
      _duplicateScanReport.update { it.copy(isScanning = true) }
      try {
        val (scanned, candidates) = container.storageCleanerRepository.scanAuthorizedTree(treeUri)
        val duplicates = container.duplicateFileFinder.scanDuplicatesAndFolderUsage(treeUri)
        _storageCleanReport.value =
          StorageCleanReport(
            folderLabel = folderName,
            scannedFilesCount = scanned,
            candidates = candidates,
            isScanning = false,
          )
        _duplicateScanReport.value = duplicates
        val msg =
          "Carpeta '$folderName': $scanned archivos analizados, ${candidates.size} limpiables y ${duplicates.duplicateGroups.size} grupos duplicados."
        container.notificationHelper.notifyTaskStatus(
          notificationId = SystemNotificationHelper.ID_STORAGE_SCAN,
          taskTitle = "Análisis de Almacenamiento",
          status = TaskNotificationStatus.COMPLETADA,
          detail = msg,
        )
        onNotify(msg)
      } finally {
        _storageCleanReport.update { it.copy(isScanning = false) }
        _duplicateScanReport.update { it.copy(isScanning = false) }
      }
    }
  }

  fun cancelStorageScan(onNotify: (String) -> Unit) {
    orchestrator.cancelLane(TaskLane.STORAGE)
    _storageCleanReport.update { it.copy(isScanning = false) }
    _duplicateScanReport.update { it.copy(isScanning = false) }
    val msg = "Escaneo de almacenamiento cancelado por el usuario."
    container.notificationHelper.notifyTaskStatus(
      notificationId = SystemNotificationHelper.ID_STORAGE_SCAN,
      taskTitle = "Análisis de Almacenamiento",
      status = TaskNotificationStatus.CANCELADA,
      detail = msg,
    )
    onNotify(msg)
  }

  fun deleteStorageCandidate(
    candidate: StorageCleanCandidate,
    onHaptic: () -> Unit,
    onNotify: (String) -> Unit,
  ) {
    if (_storageCleanReport.value.isDeleting) return
    orchestrator.launchTracked(
      scope = viewModelScope,
      lane = TaskLane.STORAGE,
      replaceExisting = false,
      onTimeoutOrError = { err ->
        _storageCleanReport.update { it.copy(isDeleting = false) }
        val msg = "No se pudo eliminar '${candidate.displayName}': ${SystemNotificationHelper.translateThrowableToSpanish(err)}."
        container.notificationHelper.notifyTaskStatus(
          notificationId = SystemNotificationHelper.ID_STORAGE_CLEAN,
          taskTitle = "Limpieza de Almacenamiento",
          status = TaskNotificationStatus.ERROR,
          detail = msg,
        )
        onNotify(msg)
      },
    ) {
      _storageCleanReport.update { it.copy(isDeleting = true) }
      try {
        val (deletedUris, freedBytes) = container.storageCleanerRepository.deleteCandidates(listOf(candidate))
        val wasDeleted = candidate.uriString in deletedUris
        val summary =
          if (wasDeleted) "Eliminado '${candidate.displayName}' (${formatBytesReadable(freedBytes)} liberados)."
          else "Android impidió eliminar '${candidate.displayName}'."
        _storageCleanReport.update { cur ->
          cur.copy(
            candidates = filterRemainingCandidates(cur.candidates, deletedUris),
            isDeleting = false,
            lastDeletedSummary = summary,
          )
        }
        if (wasDeleted) {
          pruneDuplicateGroupsByDeletedUris(deletedUris)
          onHaptic()
        }
        container.notificationHelper.notifyTaskStatus(
          notificationId = SystemNotificationHelper.ID_STORAGE_CLEAN,
          taskTitle = "Limpieza de Almacenamiento",
          status = if (wasDeleted) TaskNotificationStatus.COMPLETADA else TaskNotificationStatus.ERROR,
          detail = summary,
        )
        onNotify(summary)
      } finally {
        _storageCleanReport.update { it.copy(isDeleting = false) }
      }
    }
  }

  fun cleanSafeJunkCategories(onHaptic: () -> Unit, onNotify: (String) -> Unit) {
    val safeTargets =
      _storageCleanReport.value.candidates.filter {
        it.category == StorageCleanCategory.APK_OBSOLETO ||
          it.category == StorageCleanCategory.TEMPORAL ||
          it.category == StorageCleanCategory.CARPETA_VACIA
      }
    if (safeTargets.isEmpty()) {
      onNotify("No hay APKs sobrantes, temporales ni carpetas vacías pendientes.")
      return
    }
    orchestrator.launchTracked(
      scope = viewModelScope,
      lane = TaskLane.STORAGE,
      replaceExisting = false,
      onTimeoutOrError = { err ->
        _storageCleanReport.update { it.copy(isDeleting = false) }
        val msg = "Limpieza detenida: ${SystemNotificationHelper.translateThrowableToSpanish(err)}."
        container.notificationHelper.notifyTaskStatus(
          notificationId = SystemNotificationHelper.ID_STORAGE_CLEAN,
          taskTitle = "Limpieza de Almacenamiento",
          status = TaskNotificationStatus.ERROR,
          detail = msg,
        )
        onNotify(msg)
      },
    ) {
      _storageCleanReport.update { it.copy(isDeleting = true) }
      try {
        val (deletedUris, freedBytes) = container.storageCleanerRepository.deleteCandidates(safeTargets)
        val deletedCount = deletedUris.size
        val msg =
          if (deletedCount == safeTargets.size) {
            "Limpieza completada: $deletedCount elementos eliminados (${formatBytesReadable(freedBytes)} liberados)."
          } else {
            "Limpieza parcial: $deletedCount/${safeTargets.size} eliminados (${formatBytesReadable(freedBytes)} liberados)."
          }
        _storageCleanReport.update { s ->
          s.copy(
            candidates = filterRemainingCandidates(s.candidates, deletedUris),
            isDeleting = false,
            lastDeletedSummary = msg,
          )
        }
        if (deletedUris.isNotEmpty()) {
          pruneDuplicateGroupsByDeletedUris(deletedUris)
          onHaptic()
        }
        container.notificationHelper.notifyTaskStatus(
          notificationId = SystemNotificationHelper.ID_STORAGE_CLEAN,
          taskTitle = "Limpieza de Almacenamiento",
          status =
            when {
              deletedCount == safeTargets.size -> TaskNotificationStatus.COMPLETADA
              deletedCount > 0 -> TaskNotificationStatus.CON_ALERTAS
              else -> TaskNotificationStatus.ERROR
            },
          detail = msg,
        )
        onNotify(msg)
      } finally {
        _storageCleanReport.update { it.copy(isDeleting = false) }
      }
    }
  }

  private fun pruneDuplicateGroupsByDeletedUris(deletedUris: Set<String>) {
    if (deletedUris.isEmpty()) return
    _duplicateScanReport.update { dup ->
      val updatedGroups =
        dup.duplicateGroups
          .map { g -> g.copy(files = g.files.filterNot { it.uriString in deletedUris }) }
          .filter { it.files.size > 1 }
      dup.copy(
        duplicateGroups = updatedGroups,
        totalWastedBytes = updatedGroups.sumOf { it.wastedBytes },
      )
    }
  }

  companion object {
    /**
     * Filtra únicamente los candidatos cuyas URIs fueron eliminadas con éxito por Android SAF.
     */
    fun filterRemainingCandidates(
      candidates: List<StorageCleanCandidate>,
      deletedUris: Set<String>,
    ): List<StorageCleanCandidate> =
      if (deletedUris.isEmpty()) candidates else candidates.filterNot { it.uriString in deletedUris }
  }

  fun onAppBackgrounded() {
    orchestrator.cancelLane(TaskLane.STORAGE)
    orchestrator.cancelLane(TaskLane.SECURITY)
    _storageCleanReport.update { it.copy(isScanning = false) }
    _duplicateScanReport.update { it.copy(isScanning = false) }
    _securityAuditReport.update { it.copy(isScanning = false) }
  }
}
