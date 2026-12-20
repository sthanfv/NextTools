package com.nexttools.app.ui.viewmodel

import android.app.Application
import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nexttools.app.NextToolsApplication
import com.nexttools.app.core.di.AppContainer
import com.nexttools.app.core.execution.TaskLane
import com.nexttools.app.core.execution.TaskOrchestrator
import com.nexttools.app.core.notification.NotificationDestination
import com.nexttools.app.core.notification.SystemNotificationHelper
import com.nexttools.app.data.security.ApkSessionInstallerEngine
import com.nexttools.app.data.security.ExternalApkArchiveInspector
import com.nexttools.app.domain.model.DuplicateScanReport
import com.nexttools.app.domain.model.SecurityAuditReport
import com.nexttools.app.domain.model.SecurityRiskLevel
import com.nexttools.app.domain.model.StorageCleanCandidate
import com.nexttools.app.domain.model.StorageCleanCategory
import com.nexttools.app.domain.model.StorageCleanReport
import com.nexttools.app.ui.components.formatBytesReadable
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * ViewModel dedicado a Seguridad Offline (Auditor de Privacidad APK) y Almacenamiento Profundo
 * (Limpiador SAF + Buscador de Duplicados SHA-256) bajo [TaskOrchestrator] con notificaciones
 * nativas calibradas al estándar de Google Android (progreso silencioso, InboxStyle y cero spam).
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

  private var apkInstallJob: Job? = null

  /**
   * Ejecuta el Auditor de Privacidad y Permisos 100 % offline con progreso silencioso y
   * notificación rica (InboxStyle) en caso de hallazgos o al finalizar fuera de pantalla.
   */
  fun runSecurityAudit(includeSystemApps: Boolean, onNotify: (String) -> Unit) {
    val startedAtMs = SystemClock.elapsedRealtime()
    var finalNotificationPosted = false
    orchestrator.launchTracked(
      scope = viewModelScope,
      lane = TaskLane.SECURITY,
      timeoutMs = TaskOrchestrator.SCAN_TIMEOUT_MS,
      onTimeoutOrError = { err ->
        _securityAuditReport.update { it.copy(isScanning = false) }
        val reason = SystemNotificationHelper.translateThrowableToSpanish(err)
        val msg = "No se pudo completar la auditoría: $reason."
        container.notificationHelper.notifyLongTaskResult(
          notificationId = SystemNotificationHelper.ID_SECURITY_SCAN,
          title = "Auditoría de seguridad interrumpida",
          body = msg,
          destination = NotificationDestination.ESCUDO,
          isError = true,
          durationMs = SystemClock.elapsedRealtime() - startedAtMs,
        )
        finalNotificationPosted = true
        onNotify(msg)
      },
    ) {
      _securityAuditReport.update {
        it.copy(isScanning = true, scannedCount = 0, totalToScan = 0, lastScanSummary = null)
      }
      container.notificationHelper.notifyOngoingProgress(
        notificationId = SystemNotificationHelper.ID_SECURITY_SCAN,
        title = "Analizando aplicaciones instaladas",
        body = "Revisando permisos, firmas y rastreadores sin conexión...",
        destination = NotificationDestination.ESCUDO,
        cancelLane = TaskLane.SECURITY,
      )
      var lastNotifiedProgress = -1
      try {
        val audited =
          container.securityScannerRepository.scanInstalledApps(includeSystemApps) { done, total ->
            _securityAuditReport.update { it.copy(scannedCount = done, totalToScan = total) }
            if (done == 1 || done == total || done - lastNotifiedProgress >= 6) {
              lastNotifiedProgress = done
              container.notificationHelper.notifyOngoingProgress(
                notificationId = SystemNotificationHelper.ID_SECURITY_SCAN,
                title = "Analizando aplicaciones ($done de $total)",
                body = "Auditoría local 100 % sin conexión en curso",
                destination = NotificationDestination.ESCUDO,
                cancelLane = TaskLane.SECURITY,
                progressCurrent = done,
                progressMax = total,
              )
            }
          }
        val highItems = audited.filter { it.riskLevel == SecurityRiskLevel.ALTO }
        val reviewItems = audited.filter { it.riskLevel == SecurityRiskLevel.REVISION }
        val high = highItems.size
        val review = reviewItems.size
        val trackers = audited.sumOf { it.detectedTrackers.size }
        val summary =
          if (high == 0 && review == 0) {
            "Todo limpio: ${audited.size} apps revisadas sin riesgos graves ($trackers rastreadores)."
          } else {
            "${audited.size} apps revisadas: $high con riesgo alto y $review para revisar."
          }
        _securityAuditReport.update { prev ->
          prev.copy(
            isScanning = false,
            scannedCount = audited.size,
            totalToScan = audited.size,
            highRiskCount = high,
            reviewCount = review,
            totalTrackersDetected = trackers,
            items = audited,
            lastScanSummary = summary,
          )
        }
        val notifTitle =
          when {
            high > 0 -> "$high app(s) con riesgo alto detectadas"
            review > 0 -> "$review app(s) requieren tu revisión"
            else -> "Auditoría finalizada sin riesgos"
          }
        val inboxLines =
          (highItems + reviewItems).take(4).map { item ->
            val tag = if (item.riskLevel == SecurityRiskLevel.ALTO) "Riesgo alto" else "Revisar"
            "${item.appName} — $tag"
          }
        container.notificationHelper.notifyLongTaskResult(
          notificationId = SystemNotificationHelper.ID_SECURITY_SCAN,
          title = notifTitle,
          body = summary,
          destination = NotificationDestination.ESCUDO,
          hasHighRiskAlerts = high > 0,
          hasWarnings = review > 0,
          durationMs = SystemClock.elapsedRealtime() - startedAtMs,
          inboxLines = inboxLines,
        )
        finalNotificationPosted = true
        onNotify(summary)
      } finally {
        _securityAuditReport.update { it.copy(isScanning = false) }
        if (!finalNotificationPosted) {
          container.notificationHelper.cancelNotification(SystemNotificationHelper.ID_SECURITY_SCAN)
        }
      }
    }
  }

  fun cancelSecurityAudit(onNotify: (String) -> Unit) {
    orchestrator.cancelLane(TaskLane.SECURITY)
    _securityAuditReport.update { it.copy(isScanning = false, isInspectingExternalApk = false) }
    container.notificationHelper.cancelNotification(SystemNotificationHelper.ID_SECURITY_SCAN)
    onNotify("Auditoría de privacidad cancelada.")
  }

  /**
   * Analiza un archivo `.apk` externo recibido desde *Compartir*, *"Abrir con..."* o el selector de archivos,
   * sin necesidad de instalarlo y borrando la copia temporal de trabajo al terminar.
   */
  fun inspectExternalApkUri(uri: Uri, onNotify: (String) -> Unit) {
    apkInstallJob?.cancel()
    apkInstallJob = null
    ApkSessionInstallerEngine.resetSessionState()
    orchestrator.launchTracked(
      scope = viewModelScope,
      lane = TaskLane.SECURITY,
      timeoutMs = TaskOrchestrator.SCAN_TIMEOUT_MS,
      onTimeoutOrError = { err ->
        _securityAuditReport.update { it.copy(isInspectingExternalApk = false) }
        val reason = SystemNotificationHelper.translateThrowableToSpanish(err)
        onNotify("No se pudo revisar el paquete APK: $reason.")
      },
    ) {
      _securityAuditReport.update { it.copy(isInspectingExternalApk = true) }
      try {
        val result = ExternalApkArchiveInspector.inspectApkUri(
          context = getApplication(),
          uri = uri,
          budgetProvider = container.resourceBudgetGovernor::currentBudget,
        )
        val summary = result.getOrNull()
        if (summary != null) {
          _securityAuditReport.update { it.copy(externalApkAudit = summary, isInspectingExternalApk = false) }
          onNotify("Paquete verificado (${summary.auditItem.riskLevel.label}): ${summary.auditItem.appName}")
        } else {
          val msg = result.exceptionOrNull()?.message ?: "El archivo seleccionado no es un APK o Split válido."
          onNotify(msg)
        }
      } finally {
        _securityAuditReport.update { it.copy(isInspectingExternalApk = false) }
      }
    }
  }

  /** Inicia la sesión oficial `PackageInstaller.Session` para el paquete previamente auditado. */
  fun installAuditedExternalApk(onNotify: (String) -> Unit) {
    if (apkInstallJob?.isActive == true) return
    val summary = _securityAuditReport.value.externalApkAudit ?: run {
      onNotify("Selecciona primero un archivo APK o Split para verificarlo.")
      return
    }
    apkInstallJob = viewModelScope.launch {
      try {
        ApkSessionInstallerEngine.startVerifiedInstallSession(getApplication(), summary)
          .onFailure { err -> onNotify(err.message ?: "No se pudo iniciar la sesión de instalación.") }
      } finally {
        apkInstallJob = null
      }
    }
  }

  fun clearExternalApkAudit() {
    apkInstallJob?.cancel()
    apkInstallJob = null
    ExternalApkArchiveInspector.purgeStagedApks(getApplication())
    ApkSessionInstallerEngine.resetSessionState()
    _securityAuditReport.update { it.copy(externalApkAudit = null, isInspectingExternalApk = false) }
  }

  /**
   * Escanea la carpeta SAF buscando basura real + duplicados exactos SHA-256 y mapa de espacio.
   */
  fun scanAuthorizedStorageTree(treeUri: Uri, onNotify: (String) -> Unit) {
    if (_storageCleanReport.value.isDeleting) {
      onNotify("Espera a que finalice la eliminación en curso antes de volver a escanear.")
      return
    }
    val folderName =
      runCatching { treeUri.lastPathSegment?.substringAfterLast(':')?.ifBlank { "Carpeta elegida" } }
        .getOrNull() ?: "Carpeta elegida"
    val startedAtMs = SystemClock.elapsedRealtime()
    var finalNotificationPosted = false

    orchestrator.launchTracked(
      scope = viewModelScope,
      lane = TaskLane.STORAGE,
      timeoutMs = TaskOrchestrator.SCAN_TIMEOUT_MS,
      onTimeoutOrError = { err ->
        _storageCleanReport.update { it.copy(isScanning = false) }
        _duplicateScanReport.update { it.copy(isScanning = false) }
        val reason = SystemNotificationHelper.translateThrowableToSpanish(err)
        val msg = "No se pudo analizar '$folderName': $reason."
        container.notificationHelper.notifyLongTaskResult(
          notificationId = SystemNotificationHelper.ID_STORAGE_SCAN,
          title = "Análisis de almacenamiento interrumpido",
          body = msg,
          destination = NotificationDestination.LIMPIEZA,
          isError = true,
          durationMs = SystemClock.elapsedRealtime() - startedAtMs,
        )
        finalNotificationPosted = true
        onNotify(msg)
      },
    ) {
      _storageCleanReport.update { it.copy(folderLabel = folderName, isScanning = true, lastDeletedSummary = null) }
      _duplicateScanReport.update { it.copy(isScanning = true) }
      container.notificationHelper.notifyOngoingProgress(
        notificationId = SystemNotificationHelper.ID_STORAGE_SCAN,
        title = "Analizando '$folderName'",
        body = "Buscando archivos temporales y duplicados exactos...",
        destination = NotificationDestination.LIMPIEZA,
        cancelLane = TaskLane.STORAGE,
      )
      try {
        val (scanned, candidates) = container.storageCleanerRepository.scanAuthorizedTree(treeUri)
        val duplicates = container.duplicateFileFinder.scanDuplicatesAndFolderUsage(treeUri)
        _storageCleanReport.value = StorageCleanReport(
          folderLabel = folderName,
          scannedFilesCount = scanned,
          candidates = candidates,
          isScanning = false,
        )
        _duplicateScanReport.value = duplicates
        val msg =
          "$scanned archivos revisados en '$folderName': ${candidates.size} limpiables y ${duplicates.duplicateGroups.size} grupos duplicados."
        container.notificationHelper.notifyLongTaskResult(
          notificationId = SystemNotificationHelper.ID_STORAGE_SCAN,
          title = "Carpeta '$folderName' analizada",
          body = msg,
          destination = NotificationDestination.LIMPIEZA,
          durationMs = SystemClock.elapsedRealtime() - startedAtMs,
        )
        finalNotificationPosted = true
        onNotify(msg)
      } finally {
        _storageCleanReport.update { it.copy(isScanning = false) }
        _duplicateScanReport.update { it.copy(isScanning = false) }
        if (!finalNotificationPosted) {
          container.notificationHelper.cancelNotification(SystemNotificationHelper.ID_STORAGE_SCAN)
        }
      }
    }
  }

  fun cancelStorageScan(onNotify: (String) -> Unit) {
    orchestrator.cancelLane(TaskLane.STORAGE)
    _storageCleanReport.update { it.copy(isScanning = false) }
    _duplicateScanReport.update { it.copy(isScanning = false) }
    container.notificationHelper.cancelNotification(SystemNotificationHelper.ID_STORAGE_SCAN)
    onNotify("Análisis de almacenamiento cancelado.")
  }

  fun deleteStorageCandidate(
    candidate: StorageCleanCandidate,
    onHaptic: () -> Unit,
    onNotify: (String) -> Unit,
  ) {
    if (_storageCleanReport.value.isDeleting || _storageCleanReport.value.isScanning) return
    _storageCleanReport.update { it.copy(isDeleting = true) }
    orchestrator.launchTracked(
      scope = viewModelScope,
      lane = TaskLane.STORAGE_WRITE,
      replaceExisting = false,
      maxRetries = 0,
      operationLabel = "Eliminar ${candidate.displayName}",
      onTimeoutOrError = { err ->
        _storageCleanReport.update { it.copy(isDeleting = false) }
        onNotify("No se pudo eliminar '${candidate.displayName}': ${SystemNotificationHelper.translateThrowableToSpanish(err)}.")
      },
    ) {
      try {
        val (deletedUris, freedBytes) = container.storageCleanerRepository.deleteCandidates(listOf(candidate))
        val wasDeleted = candidate.uriString in deletedUris
        val summary =
          if (wasDeleted) "Eliminado '${candidate.displayName}' (${formatBytesReadable(freedBytes)} liberados)."
          else "Android impidió eliminar '${candidate.displayName}'."
        _storageCleanReport.update { cur ->
          cur.copy(candidates = filterRemainingCandidates(cur.candidates, deletedUris), isDeleting = false, lastDeletedSummary = summary)
        }
        if (wasDeleted) {
          pruneDuplicateGroupsByDeletedUris(deletedUris)
          onHaptic()
        }
        onNotify(summary)
      } finally {
        _storageCleanReport.update { it.copy(isDeleting = false) }
      }
    }
  }

  fun cleanSafeJunkCategories(onHaptic: () -> Unit, onNotify: (String) -> Unit) {
    if (_storageCleanReport.value.isDeleting || _storageCleanReport.value.isScanning) return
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
    _storageCleanReport.update { it.copy(isDeleting = true) }
    orchestrator.launchTracked(
      scope = viewModelScope,
      lane = TaskLane.STORAGE_WRITE,
      replaceExisting = false,
      maxRetries = 0,
      operationLabel = "Limpiar elementos seguros",
      onTimeoutOrError = { err ->
        _storageCleanReport.update { it.copy(isDeleting = false) }
        onNotify("Limpieza detenida: ${SystemNotificationHelper.translateThrowableToSpanish(err)}.")
      },
    ) {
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
          s.copy(candidates = filterRemainingCandidates(s.candidates, deletedUris), isDeleting = false, lastDeletedSummary = msg)
        }
        if (deletedUris.isNotEmpty()) {
          pruneDuplicateGroupsByDeletedUris(deletedUris)
          onHaptic()
        }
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

  /**
   * Los escaneos largos iniciados por el usuario continúan bajo notificación de progreso cancelable
   * y el gobernador de memoria (`onTrimMemory`), permitiendo entregar el aviso final al terminar.
   */
  fun onAppBackgrounded() = Unit

  override fun onCleared() {
    apkInstallJob?.cancel()
    apkInstallJob = null
    orchestrator.cancelLane(TaskLane.STORAGE)
    orchestrator.cancelLane(TaskLane.SECURITY)
    container.notificationHelper.cancelNotification(SystemNotificationHelper.ID_STORAGE_SCAN)
    container.notificationHelper.cancelNotification(SystemNotificationHelper.ID_SECURITY_SCAN)
    if (!ApkSessionInstallerEngine.sessionState.value.isInstalling) {
      ExternalApkArchiveInspector.purgeStagedApks(getApplication())
      ApkSessionInstallerEngine.resetSessionState()
    }
    _storageCleanReport.update { it.copy(isScanning = false) }
    _duplicateScanReport.update { it.copy(isScanning = false) }
    _securityAuditReport.update { it.copy(isScanning = false, isInspectingExternalApk = false, externalApkAudit = null) }
    super.onCleared()
  }
}
