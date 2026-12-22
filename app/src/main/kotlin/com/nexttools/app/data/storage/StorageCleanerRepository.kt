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
import java.io.FileNotFoundException
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Motivo verificado por el cual Android o el proveedor SAF impidió eliminar un elemento.
 */
enum class SafDeleteFailureKind(val shortReason: String) {
  PERMISSION_DENIED("permiso revocado o bloqueado por Android"),
  STILL_PRESENT("Android devolvió éxito, pero el archivo sigue presente"),
  TIMEOUT("el proveedor de archivos tardó demasiado en responder"),
  PROVIDER_REJECTED("el proveedor de archivos rechazó el borrado"),
}

/**
 * Resultado verificado de una operación de eliminación individual o por lotes sobre SAF.
 */
data class SafBatchDeleteOutcome(
  val deletedUris: Set<String> = emptySet(),
  val alreadyMissingUris: Set<String> = emptySet(),
  val failedReasons: Map<String, SafDeleteFailureKind> = emptyMap(),
  val freedBytes: Long = 0L,
) {
  /** URIs que pueden retirarse con seguridad de la interfaz (borradas o ya ausentes en disco). */
  val removableFromUiUris: Set<String>
    get() = deletedUris + alreadyMissingUris

  /** Cantidad de elementos que agotaron el tiempo de espera del proveedor SAF. */
  val timedOutCount: Int
    get() = failedReasons.values.count { it == SafDeleteFailureKind.TIMEOUT }
}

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

  private enum class RawDeleteAttempt {
    DELETED,
    ALREADY_MISSING,
    PERMISSION_DENIED,
    REJECTED,
  }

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
   * Elimina documentos con orden seguro (archivos antes que carpetas vacías anidadas de adentro hacia
   * afuera), tiempo máximo acotado por elemento y verificación real post-borrado contra el proveedor SAF.
   */
  suspend fun deleteCandidatesVerified(
    items: List<StorageCleanCandidate>,
    perItemTimeoutMs: Long = PER_ITEM_DELETE_TIMEOUT_MS,
  ): SafBatchDeleteOutcome =
    withContext(Dispatchers.IO) {
      val ordered = orderCandidatesForSafeDeletion(items)
      val deletedUris = LinkedHashSet<String>()
      val alreadyMissingUris = LinkedHashSet<String>()
      val failedReasons = LinkedHashMap<String, SafDeleteFailureKind>()
      var freedBytes = 0L

      for (item in ordered) {
        ensureActive()
        val uri = runCatching { item.uriString.toUri() }.getOrNull()
        if (uri == null) {
          failedReasons[item.uriString] = SafDeleteFailureKind.PROVIDER_REJECTED
          continue
        }
        val attempt =
          withTimeoutOrNull(perItemTimeoutMs) { executeRawDeleteAttempt(uri) }
        if (attempt == null) {
          failedReasons[item.uriString] = SafDeleteFailureKind.TIMEOUT
          continue
        }
        when (attempt) {
          RawDeleteAttempt.ALREADY_MISSING -> alreadyMissingUris.add(item.uriString)
          RawDeleteAttempt.PERMISSION_DENIED -> failedReasons[item.uriString] = SafDeleteFailureKind.PERMISSION_DENIED
          RawDeleteAttempt.REJECTED -> failedReasons[item.uriString] = SafDeleteFailureKind.PROVIDER_REJECTED
          RawDeleteAttempt.DELETED -> {
            val stillPresent = withTimeoutOrNull(VERIFY_ABSENCE_TIMEOUT_MS) { checkDocumentStillExists(uri) } ?: false
            val failure =
              evaluateVerifiedDelete(
                deleteReturnedTrue = true,
                stillExistsAfterDelete = stillPresent,
                timedOut = false,
                permissionDenied = false,
                alreadyMissing = false,
              )
            if (failure == null) {
              deletedUris.add(item.uriString)
              freedBytes += item.sizeBytes.coerceAtLeast(0L)
            } else {
              failedReasons[item.uriString] = failure
            }
          }
        }
      }

      SafBatchDeleteOutcome(
        deletedUris = deletedUris,
        alreadyMissingUris = alreadyMissingUris,
        failedReasons = failedReasons,
        freedBytes = freedBytes,
      )
    }

  /**
   * Wrapper retrocompatible que devuelve únicamente URIs confirmadas ausentes y bytes reales liberados.
   */
  suspend fun deleteCandidates(items: List<StorageCleanCandidate>): Pair<Set<String>, Long> {
    val outcome = deleteCandidatesVerified(items)
    return outcome.removableFromUiUris to outcome.freedBytes
  }

  private fun executeRawDeleteAttempt(uri: Uri): RawDeleteAttempt =
    try {
      if (DocumentsContract.deleteDocument(context.contentResolver, uri)) {
        RawDeleteAttempt.DELETED
      } else {
        RawDeleteAttempt.REJECTED
      }
    } catch (cancelled: CancellationException) {
      throw cancelled
    } catch (_: FileNotFoundException) {
      RawDeleteAttempt.ALREADY_MISSING
    } catch (_: SecurityException) {
      RawDeleteAttempt.PERMISSION_DENIED
    } catch (_: Throwable) {
      RawDeleteAttempt.REJECTED
    }

  /**
   * Comprueba mediante consulta mínima de metadatos si el documento sigue existiendo tras el borrado.
   */
  private fun checkDocumentStillExists(uri: Uri): Boolean =
    try {
      val projection = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
      context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
        cursor.moveToFirst()
      } ?: false
    } catch (_: FileNotFoundException) {
      false
    } catch (_: SecurityException) {
      false
    } catch (_: Throwable) {
      false
    }

  companion object {
    const val LARGE_FILE_THRESHOLD_BYTES = SafHeavyFilesAnalyzer.HEAVY_THRESHOLD_BYTES // 20 MB
    const val WALK_INCOMPLETE_OR_UNREADABLE = -1
    const val PER_ITEM_DELETE_TIMEOUT_MS = 6_000L
    private const val VERIFY_ABSENCE_TIMEOUT_MS = 2_500L
    private const val MAX_SCAN_DEPTH = 4
    private const val MAX_FILES_TO_SCAN = 1200

    private val APK_EXTENSIONS = setOf(".apk", ".apks", ".xapk", ".apkm")
    private val TEMP_EXTENSIONS = setOf(".tmp", ".temp", ".log", ".bak", ".old", ".cache", ".crdownload")

    /**
     * Ordena los candidatos para evitar fallos en cascada: primero archivos individuales y después
     * carpetas vacías ordenadas de mayor a menor profundidad (hojas antes que padres).
     */
    fun orderCandidatesForSafeDeletion(items: List<StorageCleanCandidate>): List<StorageCleanCandidate> {
      val files = items.filter { it.category != StorageCleanCategory.CARPETA_VACIA }
      val emptyFolders =
        items
          .filter { it.category == StorageCleanCategory.CARPETA_VACIA }
          .sortedWith(
            compareByDescending<StorageCleanCandidate> { it.relativePath.count { ch -> ch == '/' } }
              .thenByDescending { it.relativePath.length },
          )
      return files + emptyFolders
    }

    /**
     * Evalúa el resultado final del borrado tras la verificación post-acción.
     * Devuelve `null` solo cuando la ausencia del archivo está confirmada.
     */
    fun evaluateVerifiedDelete(
      deleteReturnedTrue: Boolean,
      stillExistsAfterDelete: Boolean,
      timedOut: Boolean,
      permissionDenied: Boolean,
      alreadyMissing: Boolean,
    ): SafDeleteFailureKind? =
      when {
        alreadyMissing -> null
        timedOut -> SafDeleteFailureKind.TIMEOUT
        permissionDenied -> SafDeleteFailureKind.PERMISSION_DENIED
        !deleteReturnedTrue -> SafDeleteFailureKind.PROVIDER_REJECTED
        stillExistsAfterDelete -> SafDeleteFailureKind.STILL_PRESENT
        else -> null
      }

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
