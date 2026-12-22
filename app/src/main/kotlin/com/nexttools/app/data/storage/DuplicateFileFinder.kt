package com.nexttools.app.data.storage

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.nexttools.app.core.execution.PathUnavailableException
import com.nexttools.app.core.execution.ResourceBudget
import com.nexttools.app.core.execution.ResourceBudgetGovernor
import com.nexttools.app.core.execution.ResourceProtectionException
import com.nexttools.app.domain.model.DuplicateFileGroup
import com.nexttools.app.domain.model.DuplicateScanReport
import com.nexttools.app.domain.model.FolderUsageSummary
import com.nexttools.app.domain.model.StorageCleanCandidate
import com.nexttools.app.domain.model.StorageCleanCategory
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Buscador de archivos duplicados exactos nivel SD Maid SE y mapa de carpetas pesadas sobre SAF.
 *
 * Algoritmo de 3 fases de bajo consumo:
 * 1. Agrupación por tamaño exacto en bytes (0 lecturas de disco para archivos de tamaño único).
 * 2. Hash parcial rápido de los primeros 8 KB para descartar falsos positivos en milisegundos.
 * 3. Hash SHA-256 completo en streaming solo cuando hay colisión real de tamaño + cabecera.
 */
class DuplicateFileFinder(
  private val context: Context,
  private val budgetProvider: () -> ResourceBudget = { ResourceBudget.normal() },
) {

  private data class IndexedFile(
    val uri: Uri,
    val displayName: String,
    val relativePath: String,
    val topFolder: String,
    val sizeBytes: Long,
  )

  suspend fun scanDuplicatesAndFolderUsage(treeUri: Uri): DuplicateScanReport =
    withContext(Dispatchers.IO) {
      val effectiveMaxFiles = budgetProvider().maxSafFiles.coerceIn(200, MAX_FILES)
      val rootDocId =
        try {
          DocumentsContract.getTreeDocumentId(treeUri)
        } catch (cancelled: CancellationException) {
          throw cancelled
        } catch (e: Throwable) {
          throw PathUnavailableException(
            "La carpeta elegida para buscar repetidos ya no está disponible o perdió el permiso.",
            e,
          )
        }

      val allFiles = mutableListOf<IndexedFile>()
      val folderAccumulator = LinkedHashMap<String, Pair<Int, Long>>()

      suspend fun walk(docId: String, prefix: String, topFolder: String, depth: Int) {
        currentCoroutineContext().ensureActive()
        if (depth > MAX_DEPTH || allFiles.size >= effectiveMaxFiles) return
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
        val projection =
          arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
          )
        try {
          context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
            val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)

            while (cursor.moveToNext() && allFiles.size < effectiveMaxFiles) {
              ResourceBudgetGovernor.cooperativeThrottleCheck(allFiles.size + 1, budgetProvider)
              val childId = if (idIdx >= 0) cursor.getString(idIdx) else continue
              val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else continue
              val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx).orEmpty() else ""
              val size = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx) else 0L
              if (name.isBlank()) continue

              val relPath = if (prefix.isBlank()) name else "$prefix/$name"
              val effectiveTop = if (topFolder.isBlank()) name else topFolder
              if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                walk(childId, relPath, effectiveTop, depth + 1)
              } else if (size > 0L) {
                val bucketKey = if (topFolder.isBlank()) "(Raíz)" else topFolder
                val prev = folderAccumulator[bucketKey] ?: (0 to 0L)
                folderAccumulator[bucketKey] = (prev.first + 1) to (prev.second + size)
                allFiles.add(
                  IndexedFile(
                    uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId),
                    displayName = name,
                    relativePath = relPath,
                    topFolder = bucketKey,
                    sizeBytes = size,
                  )
                )
              }
            }
          }
        } catch (cancelled: CancellationException) {
          throw cancelled
        } catch (protected: ResourceProtectionException) {
          throw protected
        } catch (_: Throwable) {
          // Subcarpeta inaccesible o eliminada durante el escaneo; continuar con el resto
        }
      }

      walk(rootDocId, "", "", 0)

      val topFolders =
        folderAccumulator.entries
          .map { (folder, stats) -> FolderUsageSummary(folder, stats.first, stats.second) }
          .sortedByDescending { it.totalBytes }
          .take(6)

      // Fase 1: agrupar por tamaño exacto (64 B..256 MB) para no omitir ni documentos ni vídeos duplicados
      val sameSizeBuckets =
        allFiles
          .filter { it.sizeBytes in MIN_DUPLICATE_BYTES..MAX_HASHABLE_FILE_BYTES }
          .groupBy { it.sizeBytes }
          .values
          .filter { it.size > 1 }

      val duplicateGroups = mutableListOf<DuplicateFileGroup>()

      for ((groupIdx, sizeGroup) in sameSizeBuckets.withIndex()) {
        ResourceBudgetGovernor.cooperativeThrottleCheck(groupIdx + 1, budgetProvider)
        // Fase 2: hash parcial de los primeros 8 KB
        val partialBuckets =
          sizeGroup
            .mapNotNull { file -> computeUriHash(file.uri, maxBytes = PARTIAL_HASH_BYTES)?.let { it to file } }
            .groupBy({ it.first }, { it.second })
            .values
            .filter { it.size > 1 }

        // Fase 3: SHA-256 completo solo sobre colisiones reales
        for (partialGroup in partialBuckets) {
          ResourceBudgetGovernor.cooperativeThrottleCheck(groupIdx + 1, budgetProvider)
          val fullBuckets =
            partialGroup
              .mapNotNull { file -> computeUriHash(file.uri, maxBytes = Long.MAX_VALUE)?.let { it to file } }
              .groupBy({ it.first }, { it.second })
              .filterValues { it.size > 1 }

          for ((fullHash, exactMatches) in fullBuckets) {
            duplicateGroups.add(
              DuplicateFileGroup(
                sha256Short = fullHash.take(12),
                fileSizeBytes = exactMatches.first().sizeBytes,
                files =
                  exactMatches.map { item ->
                    val detectedCategory =
                      StorageCleanerRepository.classifyFileCandidate(item.displayName, item.sizeBytes)
                        ?.takeUnless { it == StorageCleanCategory.ARCHIVO_GRANDE }
                        ?: StorageCleanCategory.DUPLICADO
                    StorageCleanCandidate(
                      uriString = item.uri.toString(),
                      displayName = item.displayName,
                      relativePath = item.relativePath,
                      sizeBytes = item.sizeBytes,
                      category = detectedCategory,
                    )
                  },
              )
            )
          }
        }
      }

      val sortedDuplicates = duplicateGroups.sortedByDescending { it.wastedBytes }
      DuplicateScanReport(
        isScanning = false,
        duplicateGroups = sortedDuplicates,
        topFolders = topFolders,
        totalWastedBytes = sortedDuplicates.sumOf { it.wastedBytes },
      )
    }

  private suspend fun computeUriHash(uri: Uri, maxBytes: Long): String? =
    withTimeoutOrNull(PER_FILE_HASH_TIMEOUT_MS) {
      try {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(8 * 1024)
        var remaining = maxBytes
        context.contentResolver.openInputStream(uri)?.use { input ->
          var blocks = 0
          while (remaining > 0L) {
            currentCoroutineContext().ensureActive()
            val toRead = minOf(buffer.size.toLong(), remaining).toInt()
            val read = input.read(buffer, 0, toRead)
            if (read <= 0) break
            digest.update(buffer, 0, read)
            remaining -= read.toLong()
            blocks++
            if (blocks % 64 == 0) {
              ResourceBudgetGovernor.cooperativeThrottleCheck(blocks / 64, budgetProvider)
            }
          }
        } ?: return@withTimeoutOrNull null
        digest.digest().joinToString("") { "%02x".format(it) }
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (protected: ResourceProtectionException) {
        throw protected
      } catch (_: Throwable) {
        null
      }
    }

  companion object {
    const val PER_FILE_HASH_TIMEOUT_MS = 12_000L
    private const val MAX_DEPTH = 4
    private const val MAX_FILES = 1200
    private const val MIN_DUPLICATE_BYTES = 64L
    private const val PARTIAL_HASH_BYTES = 8L * 1024L
    private const val MAX_HASHABLE_FILE_BYTES = 256L * 1024L * 1024L

    /**
     * Calcula el espacio real desperdiciado por una lista de grupos duplicados (deja 1 copia original).
     */
    fun calculateTotalWastedBytes(groups: List<DuplicateFileGroup>): Long =
      groups.sumOf { it.wastedBytes }
  }
}
