package com.nexttools.app.data.scanner

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Immutable
import com.nexttools.app.data.storage.DiagnosticDatabase
import com.nexttools.app.domain.model.DiagnosticRecord
import com.nexttools.app.domain.model.SecurityRiskLevel
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Elemento persistente del historial del escáner QR/Barras con soporte de miniatura opcional.
 */
@Immutable
data class QrHistoryEntry(
  val recordId: Long,
  val createdAtMs: Long,
  val sourceLabel: String,
  val thumbnailPath: String? = null,
  val audit: QrBarcodeAuditResult,
)

/**
 * Repositorio del historial persistente de códigos QR/Barras y miniaturas locales privadas.
 *
 * Reglas de seguridad y privacidad:
 * - Persiste en SQLite (`ESCÁNER QR`) redactando contraseñas Wi-Fi (`[OCULTA]`).
 * - Jamás guarda miniaturas de códigos Wi-Fi con contraseña para no filtrar credenciales en disco.
 * - Almacena miniaturas comprimidas (~160 px JPEG) solo dentro de `filesDir/qr_thumbs/` con validación
 *   canónica anti-traversal y limpieza automática al borrar registros o superar el cupo máximo.
 */
class QrScanHistoryRepository(
  private val context: Context,
  private val database: DiagnosticDatabase,
) {

  private val thumbsDir: File
    get() = File(context.filesDir, THUMBS_DIR_NAME)

  /**
   * Recupera el historial persistente de escaneos QR/Barras ordenado del más reciente al más antiguo.
   */
  suspend fun loadHistory(limit: Int = MAX_VISIBLE_QR_HISTORY): List<QrHistoryEntry> =
    withContext(Dispatchers.IO) {
      val records = database.getRecordsByCategory(CATEGORY_QR_SCANNER, limit = limit)
      records.map { parseHistoryEntry(it, thumbsDir) }
    }

  /**
   * Guarda una miniatura comprimida ligera de una imagen escaneada desde galería en almacenamiento interno.
   * Devuelve únicamente el nombre seguro del archivo (`qr_*.jpg`) o `null` si contiene secreto Wi-Fi.
   */
  suspend fun saveSafeThumbnail(bitmap: Bitmap, hasSensitiveSecret: Boolean): String? =
    withContext(Dispatchers.IO) {
      if (hasSensitiveSecret || bitmap.isRecycled) return@withContext null
      runCatching {
        val dir = thumbsDir
        if (!dir.exists()) dir.mkdirs()
        val fileName = "qr_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}.jpg"
        val outFile = File(dir, fileName)
        val scaled = QrImageDecodeSupport.scaleDownIfNeeded(bitmap, maxSide = THUMBNAIL_MAX_SIDE_PX)
        try {
          FileOutputStream(outFile).use { fos ->
            scaled.compress(Bitmap.CompressFormat.JPEG, THUMBNAIL_JPEG_QUALITY, fos)
          }
        } finally {
          if (scaled !== bitmap && !scaled.isRecycled) scaled.recycle()
        }
        pruneExcessThumbnails(dir)
        fileName
      }.getOrNull()
    }

  /**
   * Persiste automáticamente una lectura en SQLite evitando duplicados consecutivos inmediatos (< 10 s).
   */
  suspend fun recordScan(
    audit: QrBarcodeAuditResult,
    sourceLabel: String,
    thumbnailFileName: String?,
  ): QrHistoryEntry =
    withContext(Dispatchers.IO) {
      val safeThumbName = sanitizeThumbnailFileName(thumbnailFileName)
      val hasWifiSecret = !audit.wifiPassword.isNullOrBlank()
      val effectiveThumbName = if (hasWifiSecret) null else safeThumbName
      if (hasWifiSecret && safeThumbName != null) {
        deleteThumbnailFileName(safeThumbName)
      }

      val (safeSummary, payloadJson) = buildHistoryPayload(audit, sourceLabel, effectiveThumbName)
      val title = "${audit.formatLabel} • ${audit.semanticCategory}"
      val latest = database.getRecordsByCategory(CATEGORY_QR_SCANNER, limit = 1).firstOrNull()
      val latestEntry = latest?.let { parseHistoryEntry(it, thumbsDir) }
      val redactedValue = redactRawValue(audit)
      val matchesRecentDuplicate =
        latestEntry != null &&
          latestEntry.audit.rawValue == redactedValue &&
          latestEntry.sourceLabel == sourceLabel &&
          kotlin.math.abs(System.currentTimeMillis() - latestEntry.createdAtMs) < DEDUP_WINDOW_MS
      val duplicatePair = if (latest != null && latestEntry != null && matchesRecentDuplicate) latest to latestEntry else null

      val recordId =
        if (duplicatePair != null) {
          if (effectiveThumbName != null) {
            deleteThumbnailFileName(effectiveThumbName)
          }
          duplicatePair.first.id
        } else {
          database.insertRecord(CATEGORY_QR_SCANNER, title, safeSummary, payloadJson)
        }

      val resolvedPath =
        duplicatePair?.second?.thumbnailPath ?: resolveSafeThumbnailPath(thumbsDir, effectiveThumbName)

      QrHistoryEntry(
        recordId = recordId,
        createdAtMs = duplicatePair?.second?.createdAtMs ?: audit.timestampMs,
        sourceLabel = sourceLabel,
        thumbnailPath = resolvedPath,
        audit = audit.copy(rawValue = redactedValue, wifiPassword = null),
      )
    }

  /**
   * Elimina un elemento individual del historial QR junto con su miniatura local en disco.
   */
  suspend fun deleteEntry(entry: QrHistoryEntry) =
    withContext(Dispatchers.IO) {
      database.deleteRecord(entry.recordId)
      deleteThumbnailByPath(entry.thumbnailPath)
    }

  /**
   * Elimina la miniatura asociada si un registro general de SQLite se borra desde la pestaña Historial.
   */
  suspend fun cleanupThumbnailForRecord(record: DiagnosticRecord?) =
    withContext(Dispatchers.IO) {
      if (record == null || record.category != CATEGORY_QR_SCANNER) return@withContext
      val entry = parseHistoryEntry(record, thumbsDir)
      deleteThumbnailByPath(entry.thumbnailPath)
    }

  /**
   * Vacía todo el historial QR en SQLite y elimina todas las miniaturas almacenadas en disco.
   */
  suspend fun clearAllQrHistory() =
    withContext(Dispatchers.IO) {
      database.deleteRecordsByCategory(CATEGORY_QR_SCANNER)
      clearAllThumbnailsOnly()
    }

  /**
   * Elimina todas las miniaturas almacenadas en disco (usado al vaciar el historial global).
   */
  suspend fun clearAllThumbnailsOnly() =
    withContext(Dispatchers.IO) {
      runCatching {
        val dir = thumbsDir
        if (dir.exists() && dir.isDirectory) {
          dir.listFiles()?.forEach { runCatching { it.delete() } }
        }
      }
    }

  /**
   * Resuelve la ruta absoluta segura dentro de `qr_thumbs` para una miniatura recién creada.
   */
  fun resolveThumbnailPath(fileName: String?): String? = resolveSafeThumbnailPath(thumbsDir, fileName)

  private fun deleteThumbnailFileName(fileName: String) {
    val safePath = resolveSafeThumbnailPath(thumbsDir, fileName)
    deleteThumbnailByPath(safePath)
  }

  private fun deleteThumbnailByPath(path: String?) {
    if (path.isNullOrBlank()) return
    runCatching {
      val file = File(path)
      if (isFileInsideDir(file, thumbsDir) && file.exists()) {
        file.delete()
      }
    }
  }

  private fun pruneExcessThumbnails(dir: File) {
    val files = dir.listFiles()?.filter { it.isFile } ?: return
    if (files.size <= MAX_STORED_THUMBS) return
    files.sortedBy { it.lastModified() }.take(files.size - MAX_STORED_THUMBS).forEach {
      runCatching { it.delete() }
    }
  }

  companion object {
    const val CATEGORY_QR_SCANNER = "ESCÁNER QR"
    const val SOURCE_CAMERA = "Cámara"
    const val SOURCE_GALLERY = "Imagen"
    const val MAX_VISIBLE_QR_HISTORY = 40
    private const val MAX_STORED_THUMBS = 40
    private const val THUMBS_DIR_NAME = "qr_thumbs"
    private const val THUMBNAIL_MAX_SIDE_PX = 160
    private const val THUMBNAIL_JPEG_QUALITY = 78
    private const val DEDUP_WINDOW_MS = 10_000L
    private val SAFE_THUMB_NAME_REGEX = Regex("^qr_[0-9]{8,16}_[a-f0-9]{6,12}\\.jpg$")

    internal fun sanitizeThumbnailFileName(raw: String?): String? {
      val clean = raw?.trim().orEmpty()
      return if (SAFE_THUMB_NAME_REGEX.matches(clean)) clean else null
    }

    internal fun isFileInsideDir(candidate: File, parentDir: File): Boolean =
      runCatching {
        val parentCanon = parentDir.canonicalPath
        val childCanon = candidate.canonicalPath
        childCanon.startsWith(parentCanon + File.separator)
      }.getOrDefault(false)

    internal fun resolveSafeThumbnailPath(thumbsDir: File?, fileName: String?): String? {
      if (thumbsDir == null) return null
      val safeName = sanitizeThumbnailFileName(fileName) ?: return null
      val candidate = File(thumbsDir, safeName)
      return if (isFileInsideDir(candidate, thumbsDir) && candidate.exists()) candidate.absolutePath else null
    }

    internal fun redactRawValue(audit: QrBarcodeAuditResult): String =
      if (!audit.wifiPassword.isNullOrBlank()) {
        "WIFI:S:${audit.wifiSsid.orEmpty()};T:${audit.wifiSecurityType.orEmpty()};P:[OCULTA];;"
      } else {
        audit.rawValue
      }

    /**
     * Construye el resumen y JSON seguro del historial QR (compatible con SQLite y exportación privada).
     */
    internal fun buildHistoryPayload(
      audit: QrBarcodeAuditResult,
      sourceLabel: String,
      thumbnailFileName: String?,
    ): Pair<String, String> {
      val hasWifiSecret = !audit.wifiPassword.isNullOrBlank()
      val safeRawValue = redactRawValue(audit)
      val safeThumb = if (hasWifiSecret) null else sanitizeThumbnailFileName(thumbnailFileName)
      val summary = "${audit.securityRisk.label} • $sourceLabel • ${safeRawValue.take(80)}"
      val obj =
        JSONObject().apply {
          put("format", audit.formatLabel)
          put("category", audit.semanticCategory)
          put("risk", audit.securityRisk.name)
          put("summary", audit.securitySummary)
          put("value", safeRawValue)
          put("source", sourceLabel)
          if (hasWifiSecret) put("credencialesProtegidas", true)
          if (!audit.wifiSsid.isNullOrBlank()) put("wifiSsid", audit.wifiSsid)
          if (!audit.wifiSecurityType.isNullOrBlank()) put("wifiSecurity", audit.wifiSecurityType)
          if (!audit.actionableUrl.isNullOrBlank()) put("actionableUrl", audit.actionableUrl)
          if (safeThumb != null) put("thumbnailFile", safeThumb)
          if (audit.securityWarnings.isNotEmpty()) {
            val arr = JSONArray()
            audit.securityWarnings.forEach { arr.put(it) }
            put("warnings", arr)
          }
        }
      return summary to obj.toString()
    }

    private fun JSONObject.optNonBlankString(key: String): String? =
      if (isNull(key)) null else optString(key, "").trim().ifBlank { null }

    private fun riskSeverity(level: SecurityRiskLevel): Int =
      when (level) {
        SecurityRiskLevel.SEGURO -> 0
        SecurityRiskLevel.REVISION -> 1
        SecurityRiskLevel.ALTO -> 2
      }

    private fun strictestRisk(first: SecurityRiskLevel, second: SecurityRiskLevel): SecurityRiskLevel =
      if (riskSeverity(first) >= riskSeverity(second)) first else second

    /**
     * Reconstruye un [QrHistoryEntry] desde un registro SQLite (compatible con registros anteriores).
     */
    internal fun parseHistoryEntry(record: DiagnosticRecord, thumbsDir: File?): QrHistoryEntry {
      val json = runCatching { JSONObject(record.payloadJson) }.getOrNull()
      val rawValue = json?.optNonBlankString("value") ?: record.summary
      val formatLabel = json?.optNonBlankString("format") ?: "Código QR"
      val sourceLabel = json?.optNonBlankString("source") ?: SOURCE_CAMERA
      val thumbFile = json?.optNonBlankString("thumbnailFile")
      val reAudited = BarcodeSecurityAnalyzer.inspectAndClassify(rawValue, formatLabel)

      val riskName = json?.optNonBlankString("risk").orEmpty()
      val storedRisk = runCatching { SecurityRiskLevel.valueOf(riskName) }.getOrNull() ?: reAudited.securityRisk
      // Política fail-closed: siempre prevalece el veredicto más estricto entre la re-auditoría actual y lo guardado
      val effectiveRisk = strictestRisk(reAudited.securityRisk, storedRisk)
      val reAuditEscalated = riskSeverity(reAudited.securityRisk) > riskSeverity(storedRisk)
      val storedCategory =
        if (reAuditEscalated) reAudited.semanticCategory
        else json?.optNonBlankString("category") ?: reAudited.semanticCategory
      val storedSummary =
        if (reAuditEscalated) reAudited.securitySummary
        else json?.optNonBlankString("summary") ?: reAudited.securitySummary
      val storedWarnings =
        json?.optJSONArray("warnings")?.let { arr ->
          (0 until arr.length()).mapNotNull { idx ->
            if (arr.isNull(idx)) null else arr.optString(idx, "").trim().ifBlank { null }
          }
        }.orEmpty()
      val effectiveWarnings = (reAudited.securityWarnings + storedWarnings).distinct()

      val storedSsid = json?.optNonBlankString("wifiSsid") ?: reAudited.wifiSsid
      val storedWifiSec = json?.optNonBlankString("wifiSecurity") ?: reAudited.wifiSecurityType
      // Jamás confiar en un actionableUrl arbitrario del JSON: siempre derivarlo de la re-auditoría en vivo
      val verifiedActionableUrl = reAudited.actionableUrl?.takeIf { effectiveRisk != SecurityRiskLevel.ALTO }

      val audit =
        QrBarcodeAuditResult(
          rawValue = rawValue,
          formatLabel = formatLabel,
          semanticCategory = storedCategory,
          securityRisk = effectiveRisk,
          securitySummary = storedSummary,
          securityWarnings = effectiveWarnings,
          wifiSsid = storedSsid,
          wifiPassword = null,
          wifiSecurityType = storedWifiSec,
          actionableUrl = verifiedActionableUrl,
          timestampMs = record.createdAtMs,
        )

      return QrHistoryEntry(
        recordId = record.id,
        createdAtMs = record.createdAtMs,
        sourceLabel = sourceLabel,
        thumbnailPath = resolveSafeThumbnailPath(thumbsDir, thumbFile),
        audit = audit,
      )
    }
  }
}
