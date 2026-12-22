package com.nexttools.app.data.storage

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.net.toUri
import com.nexttools.app.core.execution.PathUnavailableException
import com.nexttools.app.core.execution.ResourceBudget
import com.nexttools.app.core.execution.ResourceBudgetGovernor
import com.nexttools.app.core.execution.ResourceProtectionException
import com.nexttools.app.domain.model.StorageCleanCandidate
import com.nexttools.app.domain.model.StorageCleanCategory
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Escáner y limpiador real de almacenamiento mediante Storage Access Framework (SAF / DocumentsContract).
 *
 * - Funciona en cualquier Android 8–16 sin Root ni permisos invasivos de almacenamiento total.
 * - Solo accede a la carpeta explícitamente autorizada por el usuario (ej. Descargas o Documentos).
 * - Detecta instaladores APK sobrantes, temporales/logs, archivos pesados (>= 25 MB) y carpetas
 *   verificadamente vacías (nunca marca como vacía una carpeta con error de lectura o truncada).
 * - Permite eliminación real y verificada bajo confirmación explícita del usuario.
 */
class StorageCleanerRepository(
  private val context: Context,
  private val budgetProvider: () -> ResourceBudget = { ResourceBudget.normal() },
) {

  private class TreeWalkState(
    val treeUri: Uri,
    val effectiveMaxFiles: Int,
    val candidates: MutableList<StorageCleanCandidate> = mutableListOf(),
    var scannedCount: Int = 0,
  )

  /**
   * Escanea recursivamente adaptando el tope de archivos y pausas a la memoria disponible del teléfono.
   */
  suspend fun scanAuthorizedTree(treeUri: Uri): Pair<Int, List<StorageCleanCandidate>> =
    withContext(Dispatchers.IO) {
      val initialBudget = budgetProvider()
      val effectiveMaxFiles = initialBudget.maxSafFiles.coerceIn(200, MAX_FILES_TO_SCAN)
      val rootDocId =
        try {
          DocumentsContract.getTreeDocumentId(treeUri)
        } catch (cancelled: CancellationException) {
          throw cancelled
        } catch (e: Throwable) {
          throw PathUnavailableException(
            "La carpeta elegida ya no está disponible o perdió el permiso. Selecciónala nuevamente.",
            e,
          )
        }

      val walkState = TreeWalkState(treeUri = treeUri, effectiveMaxFiles = effectiveMaxFiles)
      val rootOutcome = walkDirectory(walkState, rootDocId, "", 0)
      if (rootOutcome == WALK_INCOMPLETE_OR_UNREADABLE && walkState.scannedCount == 0) {
        throw PathUnavailableException(
          "No se pudo abrir la carpeta seleccionada (puede haber sido borrada, desmontada o revocada por Android).",
        )
      }

      val sorted =
        walkState.candidates.sortedWith(
          compareBy<StorageCleanCandidate> { it.category.ordinal }
            .thenByDescending { it.sizeBytes },
        )
      walkState.scannedCount to sorted
    }

  private suspend fun walkDirectory(
    state: TreeWalkState,
    docId: String,
    relativePrefix: String,
    depth: Int,
  ): Int {
    currentCoroutineContext().ensureActive()
    if (depth > MAX_SCAN_DEPTH || state.scannedCount >= state.effectiveMaxFiles) {
      return WALK_INCOMPLETE_OR_UNREADABLE
    }

    val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(state.treeUri, docId)
    val projection =
      arrayOf(
        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        DocumentsContract.Document.COLUMN_MIME_TYPE,
        DocumentsContract.Document.COLUMN_SIZE,
      )

    var childrenSeen = 0
    var cursorOpened = false
    var hitCapDuringWalk = false
    var querySucceeded = false

    try {
      val cursor = context.contentResolver.query(childrenUri, projection, null, null, null)
        ?: return WALK_INCOMPLETE_OR_UNREADABLE
      cursorOpened = true
      cursor.use { c ->
        val idIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
        val nameIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
        val mimeIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
        val sizeIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)

        while (c.moveToNext()) {
          ResourceBudgetGovernor.cooperativeThrottleCheck(state.scannedCount + 1, budgetProvider)
          if (state.scannedCount >= state.effectiveMaxFiles) {
            hitCapDuringWalk = true
            break
          }
          val childId = if (idIdx >= 0) c.getString(idIdx) else null
          val name = if (nameIdx >= 0) c.getString(nameIdx).orEmpty() else ""
          val mime = if (mimeIdx >= 0) c.getString(mimeIdx).orEmpty() else ""
          val size = if (sizeIdx >= 0 && !c.isNull(sizeIdx)) c.getLong(sizeIdx) else 0L

          childrenSeen++
          state.scannedCount++
          if (childId.isNullOrBlank() || name.isBlank()) continue

          val relPath = if (relativePrefix.isBlank()) name else "$relativePrefix/$name"
          val childUri = DocumentsContract.buildDocumentUriUsingTree(state.treeUri, childId)
          handleDirectoryEntry(state, childId, childUri, name, mime, size, relPath, depth)
        }
      }
      querySucceeded = true
    } catch (cancelled: CancellationException) {
      throw cancelled
    } catch (protected: ResourceProtectionException) {
      throw protected
    } catch (_: Throwable) {
      return WALK_INCOMPLETE_OR_UNREADABLE
    }

    return when {
      isDirectoryVerifiedEmpty(querySucceeded, cursorOpened, hitCapDuringWalk, childrenSeen) -> 0
      !querySucceeded || !cursorOpened || hitCapDuringWalk -> WALK_INCOMPLETE_OR_UNREADABLE
      else -> childrenSeen
    }
  }

  @Suppress("LongParameterList")
  private suspend fun handleDirectoryEntry(
    state: TreeWalkState,
    childId: String,
    childUri: Uri,
    name: String,
    mime: String,
    size: Long,
    relPath: String,
    depth: Int,
  ) {
    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
      val subChildren = walkDirectory(state, childId, relPath, depth + 1)
      if (subChildren == 0 && depth >= 0 && !name.startsWith(".")) {
        state.candidates.add(
          StorageCleanCandidate(
            uriString = childUri.toString(),
            displayName = name,
            relativePath = relPath,
            sizeBytes = 0L,
            category = StorageCleanCategory.CARPETA_VACIA,
          ),
        )
      }
    } else {
      val category = classifyFileCandidate(name, size)
      if (category != null) {
        state.candidates.add(
          StorageCleanCandidate(
            uriString = childUri.toString(),
            displayName = name,
            relativePath = relPath,
            sizeBytes = size.coerceAtLeast(0L),
            category = category,
          ),
        )
      }
    }
  }

  /**
   * Elimina de forma real y segura los documentos seleccionados dentro del árbol autorizado por SAF.
   * Devuelve el par (conjunto exacto de URIs eliminadas, bytes reales liberados).
   */
  suspend fun deleteCandidates(items: List<StorageCleanCandidate>): Pair<Set<String>, Long> =
    withContext(Dispatchers.IO) {
      val deletedUris = LinkedHashSet<String>()
      var freedBytes = 0L
      for (item in items) {
        ensureActive()
        val deleted =
          try {
            val uri = item.uriString.toUri()
            DocumentsContract.deleteDocument(context.contentResolver, uri)
          } catch (cancelled: CancellationException) {
            throw cancelled
          } catch (_: Throwable) {
            false
          }
        if (deleted) {
          deletedUris.add(item.uriString)
          freedBytes += item.sizeBytes
        }
      }
      deletedUris to freedBytes
    }

  companion object {
    const val LARGE_FILE_THRESHOLD_BYTES = SafHeavyFilesAnalyzer.HEAVY_THRESHOLD_BYTES // 20 MB
    const val WALK_INCOMPLETE_OR_UNREADABLE = -1
    private const val MAX_SCAN_DEPTH = 4
    private const val MAX_FILES_TO_SCAN = 1200

    private val APK_EXTENSIONS = setOf(".apk", ".apks", ".xapk", ".apkm")
    private val TEMP_EXTENSIONS = setOf(".tmp", ".temp", ".log", ".bak", ".old", ".cache", ".crdownload")

    /**
     * Regla estricta anti-pérdida de datos: una carpeta solo se considera vacía cuando el cursor
     * se abrió sin excepciones, recorrió todas sus entradas sin alcanzar topes y confirmó 0 hijos.
     */
    fun isDirectoryVerifiedEmpty(
      querySucceeded: Boolean,
      cursorOpened: Boolean,
      hitCapOrDepth: Boolean,
      childrenSeen: Int,
    ): Boolean = querySucceeded && cursorOpened && !hitCapOrDepth && childrenSeen == 0

    /**
     * Clasifica un archivo por nombre y tamaño en una categoría segura de limpieza.
     */
    fun classifyFileCandidate(fileName: String, sizeBytes: Long): StorageCleanCategory? {
      val lower = fileName.trim().lowercase(Locale.ROOT)
      if (lower.isBlank()) return null
      return when {
        APK_EXTENSIONS.any { lower.endsWith(it) } -> StorageCleanCategory.APK_OBSOLETO
        TEMP_EXTENSIONS.any { lower.endsWith(it) } || lower == "thumbs.db" -> StorageCleanCategory.TEMPORAL
        sizeBytes >= LARGE_FILE_THRESHOLD_BYTES -> StorageCleanCategory.ARCHIVO_GRANDE
        else -> null
      }
    }
  }
}
