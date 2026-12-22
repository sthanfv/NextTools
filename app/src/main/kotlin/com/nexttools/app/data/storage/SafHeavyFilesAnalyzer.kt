package com.nexttools.app.data.storage

import androidx.compose.runtime.Immutable
import com.nexttools.app.domain.model.StorageCleanCandidate
import com.nexttools.app.domain.model.StorageCleanCategory
import java.util.Locale

/**
 * Categoría humana de archivo pesado para entender rápidamente qué ocupa la carpeta SAF escaneada.
 */
enum class HeavyFileBucket(val label: String) {
  VIDEOS("Videos"),
  APKS("Instaladores APK"),
  ARCHIVES("Comprimidos"),
  DOCUMENTS("Documentos"),
  AUDIO("Audio"),
  OTHER("Otros"),
}

/**
 * Resumen de espacio recuperable agrupado por categoría de archivo pesado.
 */
@Immutable
data class HeavyFileCategorySummary(
  val bucket: HeavyFileBucket,
  val fileCount: Int,
  val totalBytes: Long,
)

/**
 * Archivo pesado individual enriquecido con su categoría semántica.
 */
@Immutable
data class SafHeavyFileItem(
  val candidate: StorageCleanCandidate,
  val bucket: HeavyFileBucket,
)

/**
 * Informe completo del Radar de Archivos Pesados derivado del escaneo SAF sin recorrer el disco dos veces.
 */
@Immutable
data class SafHeavyFilesReport(
  val categories: List<HeavyFileCategorySummary> = emptyList(),
  val topHeavyFiles: List<SafHeavyFileItem> = emptyList(),
  val totalHeavyBytes: Long = 0L,
  val totalHeavyCount: Int = 0,
)

/**
 * Analizador puro (100 % testeable en JVM) que agrupa archivos grandes detectados por SAF en categorías
 * claras (Videos, Instaladores APK, Comprimidos, Documentos, Audio y Otros).
 */
object SafHeavyFilesAnalyzer {

  const val HEAVY_THRESHOLD_BYTES: Long = 20L * 1024L * 1024L // 20 MB

  private val VIDEO_EXTS = setOf(".mp4", ".mkv", ".mov", ".webm", ".avi", ".3gp", ".m4v", ".ts")
  private val APK_EXTS = setOf(".apk", ".apks", ".xapk", ".apkm")
  private val ARCHIVE_EXTS = setOf(".zip", ".rar", ".7z", ".tar", ".gz", ".tgz", ".bz2", ".xz", ".iso")
  private val DOC_EXTS = setOf(".pdf", ".doc", ".docx", ".ppt", ".pptx", ".xls", ".xlsx", ".epub", ".odt", ".csv")
  private val AUDIO_EXTS = setOf(".mp3", ".flac", ".wav", ".m4a", ".ogg", ".aac", ".opus", ".wma")

  /**
   * Determina la categoría humana de un archivo únicamente a partir de su nombre/extensión.
   */
  fun classifyBucket(fileName: String): HeavyFileBucket {
    val lower = fileName.trim().lowercase(Locale.ROOT)
    return when {
      VIDEO_EXTS.any { lower.endsWith(it) } -> HeavyFileBucket.VIDEOS
      APK_EXTS.any { lower.endsWith(it) } -> HeavyFileBucket.APKS
      ARCHIVE_EXTS.any { lower.endsWith(it) } -> HeavyFileBucket.ARCHIVES
      DOC_EXTS.any { lower.endsWith(it) } -> HeavyFileBucket.DOCUMENTS
      AUDIO_EXTS.any { lower.endsWith(it) } -> HeavyFileBucket.AUDIO
      else -> HeavyFileBucket.OTHER
    }
  }

  /**
   * Construye el resumen por categorías y el ranking de archivos más pesados desde candidatos SAF.
   */
  fun analyzeCandidates(
    candidates: List<StorageCleanCandidate>,
    minBytes: Long = HEAVY_THRESHOLD_BYTES,
  ): SafHeavyFilesReport {
    val heavyItems =
      candidates
        .asSequence()
        .filter { it.category != StorageCleanCategory.CARPETA_VACIA && it.sizeBytes >= minBytes }
        .map { candidate -> SafHeavyFileItem(candidate = candidate, bucket = classifyBucket(candidate.displayName)) }
        .sortedByDescending { it.candidate.sizeBytes }
        .toList()

    if (heavyItems.isEmpty()) return SafHeavyFilesReport()

    val categories =
      heavyItems
        .groupBy { it.bucket }
        .map { (bucket, items) ->
          HeavyFileCategorySummary(
            bucket = bucket,
            fileCount = items.size,
            totalBytes = items.sumOf { it.candidate.sizeBytes },
          )
        }
        .sortedByDescending { it.totalBytes }

    return SafHeavyFilesReport(
      categories = categories,
      topHeavyFiles = heavyItems,
      totalHeavyBytes = heavyItems.sumOf { it.candidate.sizeBytes },
      totalHeavyCount = heavyItems.size,
    )
  }
}
