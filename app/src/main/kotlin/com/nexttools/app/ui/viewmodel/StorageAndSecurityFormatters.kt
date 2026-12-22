package com.nexttools.app.ui.viewmodel

import android.net.Uri
import com.nexttools.app.data.storage.SafBatchDeleteOutcome
import com.nexttools.app.domain.model.AppSecurityAuditItem
import com.nexttools.app.domain.model.DuplicateScanReport
import com.nexttools.app.domain.model.SecurityRiskLevel
import com.nexttools.app.domain.model.StorageCleanCandidate
import com.nexttools.app.domain.model.StorageCleanCategory
import com.nexttools.app.ui.components.formatBytesReadable

/**
 * Resumen ya formateado del resultado de una auditoría de privacidad de aplicaciones.
 */
internal data class SecurityAuditSummary(
  val highRiskCount: Int,
  val reviewCount: Int,
  val totalTrackersDetected: Int,
  val summaryText: String,
  val notificationTitle: String,
  val inboxLines: List<String>,
)

/**
 * Funciones auxiliares puras de formateo y filtrado para [StorageAndSecurityViewModel].
 * Mantienen el ViewModel por debajo del umbral de líneas y complejidad de Detekt (`<= 450`).
 */
internal object StorageAndSecurityFormatters {

  /** Extrae una etiqueta legible para la carpeta SAF seleccionada. */
  fun extractFolderLabel(treeUri: Uri): String =
    runCatching { treeUri.lastPathSegment?.substringAfterLast(':')?.ifBlank { "Carpeta elegida" } }
      .getOrNull() ?: "Carpeta elegida"

  /** Construye conteos, resumen y líneas de notificación para los hallazgos de seguridad. */
  fun buildSecurityAuditSummary(audited: List<AppSecurityAuditItem>): SecurityAuditSummary {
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
    return SecurityAuditSummary(
      highRiskCount = high,
      reviewCount = review,
      totalTrackersDetected = trackers,
      summaryText = summary,
      notificationTitle = notifTitle,
      inboxLines = inboxLines,
    )
  }

  /** Filtra únicamente candidatos de limpieza segura (APK sobrantes, temporales y carpetas vacías). */
  fun filterSafeCleanupTargets(candidates: List<StorageCleanCandidate>): List<StorageCleanCandidate> =
    candidates.filter {
      it.category == StorageCleanCategory.APK_OBSOLETO ||
        it.category == StorageCleanCategory.TEMPORAL ||
        it.category == StorageCleanCategory.CARPETA_VACIA
    }

  /** Formatea el resultado textual de una limpieza por lotes. */
  fun formatBatchCleanupSummary(deletedCount: Int, totalCount: Int, freedBytes: Long): String {
    val readable = formatBytesReadable(freedBytes)
    return if (deletedCount == totalCount) {
      "Limpieza completada: $deletedCount elementos eliminados ($readable liberados)."
    } else {
      "Limpieza parcial: $deletedCount/$totalCount eliminados ($readable liberados)."
    }
  }

  /** Formatea con transparencia el resultado verificado al eliminar un solo archivo o carpeta SAF. */
  fun formatSingleDeleteSummary(
    displayName: String,
    uriString: String,
    outcome: SafBatchDeleteOutcome,
  ): String =
    when {
      uriString in outcome.deletedUris ->
        "Eliminado y verificado '$displayName' (${formatBytesReadable(outcome.freedBytes)} liberados)."
      uriString in outcome.alreadyMissingUris ->
        "'$displayName' ya no existía en el dispositivo y se retiró de la lista."
      else -> {
        val reason = outcome.failedReasons[uriString]?.shortReason ?: "Android impidió eliminarlo"
        "No se pudo eliminar '$displayName': $reason."
      }
    }

  /** Formatea con transparencia el resultado verificado de una limpieza segura por lotes. */
  fun formatVerifiedBatchCleanupSummary(
    totalRequested: Int,
    outcome: SafBatchDeleteOutcome,
  ): String {
    val confirmed = outcome.deletedUris.size
    val alreadyGone = outcome.alreadyMissingUris.size
    val failed = outcome.failedReasons.size
    val readable = formatBytesReadable(outcome.freedBytes)
    if (failed == 0) {
      val missingNote = if (alreadyGone > 0) " ($alreadyGone ya no existían)" else ""
      return "Limpieza verificada: $confirmed elemento(s) eliminados ($readable liberados)$missingNote."
    }
    val topReason = outcome.failedReasons.values.firstOrNull()?.shortReason ?: "bloqueado por Android"
    val timeoutNote = if (outcome.timedOutCount > 0) " (${outcome.timedOutCount} por espera agotada)" else ""
    return "Limpieza parcial: $confirmed/$totalRequested eliminados ($readable liberados). " +
      "$failed sin borrar$timeoutNote: $topReason."
  }

  /** Poda los archivos eliminados de los grupos de duplicados y recalcula el espacio desperdiciado. */
  fun pruneDuplicateGroups(report: DuplicateScanReport, deletedUris: Set<String>): DuplicateScanReport {
    val updatedGroups =
      report.duplicateGroups
        .map { group -> group.copy(files = group.files.filterNot { it.uriString in deletedUris }) }
        .filter { it.files.size > 1 }
    return report.copy(
      duplicateGroups = updatedGroups,
      totalWastedBytes = updatedGroups.sumOf { it.wastedBytes },
    )
  }
}
