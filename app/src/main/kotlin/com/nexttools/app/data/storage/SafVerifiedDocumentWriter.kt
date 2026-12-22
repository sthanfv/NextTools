package com.nexttools.app.data.storage

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import java.io.OutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Decisión pura de verificación post-escritura sobre un documento SAF creado con `CreateDocument`.
 */
enum class WriteVerificationDecision {
  VERIFIED,
  ROLLBACK_EMPTY_FILE,
  ROLLBACK_WRITE_FAILED,
  ROLLBACK_TIMEOUT,
}

/**
 * Resultado verificado de una operación de escritura sobre un documento SAF.
 */
sealed class SafWriteResult<out T> {
  data class Verified<T>(val payload: T, val verifiedBytes: Long) : SafWriteResult<T>()
  data class TimedOut(val rollbackDeleted: Boolean, val userMessage: String) : SafWriteResult<Nothing>()
  data class Failed(val rollbackDeleted: Boolean, val userMessage: String) : SafWriteResult<Nothing>()
}

/**
 * Escritor verificado para documentos creados con `ActivityResultContracts.CreateDocument`:
 * - Impone un tiempo máximo seguro (`withTimeoutOrNull`) para evitar bloqueos indefinidos.
 * - Comprueba tras cerrar el flujo que el documento no quedó en 0 bytes en el proveedor SAF.
 * - Si falla, devuelve `null`, queda vacío (0 B) o expira el tiempo, intenta eliminar automáticamente
 *   el archivo huérfano vacío con [DocumentsContract.deleteDocument] para no dejar basura en Descargas.
 */
object SafVerifiedDocumentWriter {

  const val INSPECT_TIMEOUT_MS = 20_000L
  const val DEFAULT_WRITE_TIMEOUT_MS = 25_000L
  const val HEAVY_PDF_TIMEOUT_MS = 40_000L
  const val SIZE_UNKNOWN = -1L

  /**
   * Ejecuta [writer] contra [destUri] bajo límite de tiempo y verifica el archivo resultante.
   */
  suspend fun <T : Any> writeAndVerifyWithTimeoutFlag(
    context: Context,
    destUri: Uri,
    operationName: String,
    timeoutMs: Long = DEFAULT_WRITE_TIMEOUT_MS,
    onTimeoutTriggered: () -> Unit = {},
    writer: (OutputStream) -> T?,
  ): SafWriteResult<T> =
    withContext(Dispatchers.IO) {
      var completedBeforeTimeout = false
      val payload =
        withTimeoutOrNull(timeoutMs) {
          try {
            val stream =
              runCatching { context.contentResolver.openOutputStream(destUri, "wt") }.getOrNull()
                ?: context.contentResolver.openOutputStream(destUri)
            val written =
              stream?.use { out ->
                val result = writer(out)
                if (result != null) out.flush()
                result
              }
            completedBeforeTimeout = true
            written
          } catch (cancelled: CancellationException) {
            throw cancelled
          } catch (_: Throwable) {
            completedBeforeTimeout = true
            null
          }
        }

      val timedOut = !completedBeforeTimeout
      if (timedOut) onTimeoutTriggered()

      val writtenBytes = if (!timedOut && payload != null) queryWrittenBytes(context, destUri) else 0L
      val decision =
        evaluateWriteVerification(
          writeReturnedPayload = payload != null,
          reportedSizeBytes = writtenBytes,
          timedOut = timedOut,
        )

      if (decision == WriteVerificationDecision.VERIFIED && payload != null) {
        return@withContext SafWriteResult.Verified(payload = payload, verifiedBytes = writtenBytes)
      }

      val rollbackOk = deleteOrphanDocument(context, destUri)
      val message = formatFailureMessage(operationName, decision, rollbackOk)
      if (decision == WriteVerificationDecision.ROLLBACK_TIMEOUT) {
        SafWriteResult.TimedOut(rollbackDeleted = rollbackOk, userMessage = message)
      } else {
        SafWriteResult.Failed(rollbackDeleted = rollbackOk, userMessage = message)
      }
    }

  /**
   * Evalúa si el documento escrito debe aceptarse o revertirse.
   * Si un proveedor SAF no reporta tamaño ([SIZE_UNKNOWN]), solo se acepta cuando la escritura
   * terminó sin timeout y devolvió carga válida; si reporta explícitamente `0L`, se revierte.
   */
  fun evaluateWriteVerification(
    writeReturnedPayload: Boolean,
    reportedSizeBytes: Long,
    timedOut: Boolean,
  ): WriteVerificationDecision =
    when {
      timedOut -> WriteVerificationDecision.ROLLBACK_TIMEOUT
      !writeReturnedPayload -> WriteVerificationDecision.ROLLBACK_WRITE_FAILED
      reportedSizeBytes == 0L -> WriteVerificationDecision.ROLLBACK_EMPTY_FILE
      else -> WriteVerificationDecision.VERIFIED
    }

  /**
   * Genera un aviso claro en español cuando el guardado falla o expira el tiempo de espera.
   */
  fun formatFailureMessage(
    operationName: String,
    decision: WriteVerificationDecision,
    rollbackDeleted: Boolean,
  ): String {
    val cleanupNote = if (rollbackDeleted) " Se eliminó el archivo vacío incompleto." else ""
    return when (decision) {
      WriteVerificationDecision.ROLLBACK_TIMEOUT ->
        "Tiempo de espera agotado al $operationName.$cleanupNote"
      WriteVerificationDecision.ROLLBACK_EMPTY_FILE ->
        "Android guardó un archivo vacío (0 B) al $operationName.$cleanupNote"
      WriteVerificationDecision.ROLLBACK_WRITE_FAILED ->
        "No se pudo completar $operationName en la carpeta elegida.$cleanupNote"
      WriteVerificationDecision.VERIFIED ->
        "Operación verificada correctamente."
    }
  }

  private fun queryWrittenBytes(context: Context, uri: Uri): Long {
    val fromColumns =
      runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
          val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
          if (idx >= 0 && cursor.moveToFirst() && !cursor.isNull(idx)) cursor.getLong(idx) else SIZE_UNKNOWN
        } ?: SIZE_UNKNOWN
      }.getOrDefault(SIZE_UNKNOWN)
    if (fromColumns >= 0L) return fromColumns

    return runCatching {
      context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
        if (afd.length >= 0L) afd.length else SIZE_UNKNOWN
      } ?: SIZE_UNKNOWN
    }.getOrDefault(SIZE_UNKNOWN)
  }

  private fun deleteOrphanDocument(context: Context, uri: Uri): Boolean =
    runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }.getOrDefault(false)
}
