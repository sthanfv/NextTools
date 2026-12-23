package com.nexttools.app

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.test.core.app.ApplicationProvider
import com.nexttools.app.data.storage.SafDeleteFailureKind
import com.nexttools.app.data.storage.SafVerifiedDocumentWriter
import com.nexttools.app.data.storage.SafWriteResult
import com.nexttools.app.data.storage.StorageCleanerRepository
import com.nexttools.app.domain.model.StorageCleanCandidate
import com.nexttools.app.domain.model.StorageCleanCategory
import java.io.File
import java.io.FileNotFoundException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Pruebas reales de integración SAF con proveedor simulado que inyecta fallos OEM reales
 * (falso éxito al borrar, permiso revocado y escritura de 0 bytes con rollback automático).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RealSafAndStorageChaosTest {

  @get:Rule val tempFolder = TemporaryFolder()

  private fun setupSafProvider(): Pair<Context, FakeChaosSafProvider> {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    FakeChaosSafProvider.rootDir = tempFolder.newFolder("saf_root")
    FakeChaosSafProvider.resetModes()
    val info = ProviderInfo().apply { authority = FakeChaosSafProvider.AUTHORITY }
    val controller = Robolectric.buildContentProvider(FakeChaosSafProvider::class.java).create(info)
    return ctx to controller.get()
  }

  @Test
  fun safVerificaBorradoRealDetectaFalsoExitoYPermisoRevocado() = runBlocking {
    val (ctx, provider) = setupSafProvider()
    val repo = StorageCleanerRepository(ctx)

    val realDeleteFile = provider.createDoc("cache_real.tmp", "basura".toByteArray())
    val fakeOkFile = provider.createDoc("falso_ok.tmp", "sigue_vivo".toByteArray())
    val deniedFile = provider.createDoc("sin_permiso.tmp", "protegido".toByteArray())

    FakeChaosSafProvider.fakeDeleteIds.add(fakeOkFile.name)
    FakeChaosSafProvider.denyDeleteIds.add(deniedFile.name)

    val treeUri = DocumentsContract.buildTreeDocumentUri(FakeChaosSafProvider.AUTHORITY, "root")
    val realUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, realDeleteFile.name).toString()
    val fakeUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, fakeOkFile.name).toString()
    val deniedUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, deniedFile.name).toString()
    val candidates =
      listOf(
        StorageCleanCandidate(
          uriString = realUri,
          displayName = realDeleteFile.name,
          relativePath = realDeleteFile.name,
          sizeBytes = realDeleteFile.length(),
          category = StorageCleanCategory.TEMPORAL,
        ),
        StorageCleanCandidate(
          uriString = fakeUri,
          displayName = fakeOkFile.name,
          relativePath = fakeOkFile.name,
          sizeBytes = fakeOkFile.length(),
          category = StorageCleanCategory.TEMPORAL,
        ),
        StorageCleanCandidate(
          uriString = deniedUri,
          displayName = deniedFile.name,
          relativePath = deniedFile.name,
          sizeBytes = deniedFile.length(),
          category = StorageCleanCategory.TEMPORAL,
        ),
      )

    val outcome = repo.deleteCandidatesVerified(candidates)
    assertEquals(setOf(realUri), outcome.deletedUris)
    assertFalse("El archivo borrado realmente ya no debe existir en disco", realDeleteFile.exists())
    assertTrue("El archivo con falso éxito debe seguir en disco y reportarse fallido", fakeOkFile.exists())
    assertEquals(2, outcome.failedReasons.size)
    assertEquals(SafDeleteFailureKind.STILL_PRESENT, outcome.failedReasons[fakeUri])
    assertEquals(SafDeleteFailureKind.PERMISSION_DENIED, outcome.failedReasons[deniedUri])
  }

  @Test
  fun safVerifiedWriterConfirmaBytesRealesYRevierteArchivoVacio() = runBlocking {
    val (ctx, provider) = setupSafProvider()

    val okFile = provider.createDoc("export_ok.pdf", ByteArray(0))
    val okUri = DocumentsContract.buildDocumentUri(FakeChaosSafProvider.AUTHORITY, okFile.name)
    val okResult =
      SafVerifiedDocumentWriter.writeAndVerifyWithTimeoutFlag<String>(ctx, okUri, "exportar PDF") { out ->
        out.write("PDF_CONTENIDO_REAL".toByteArray())
        "OK"
      }
    assertTrue(okResult is SafWriteResult.Verified)
    assertEquals(18L, (okResult as SafWriteResult.Verified).verifiedBytes)

    // Caso hostil: el escritor escribe 0 bytes y devuelve payload válido -> debe borrar el huérfano
    val emptyFile = provider.createDoc("export_vacio.pdf", ByteArray(0))
    val emptyUri = DocumentsContract.buildDocumentUri(FakeChaosSafProvider.AUTHORITY, emptyFile.name)
    val emptyResult =
      SafVerifiedDocumentWriter.writeAndVerifyWithTimeoutFlag<String>(ctx, emptyUri, "exportar PDF") { _ ->
        "PAYLOAD_VACIO"
      }
    assertTrue("Un archivo de 0 bytes debe fallar y revertirse", emptyResult is SafWriteResult.Failed)
    val failed = emptyResult as SafWriteResult.Failed
    assertTrue("El rollback debe eliminar el archivo vacío en el proveedor SAF", failed.rollbackDeleted)
    assertFalse("El archivo huérfano de 0 bytes no debe quedar en disco", emptyFile.exists())
  }
}

/**
 * Proveedor SAF real en memoria/disco temporal para pruebas de caos con Robolectric.
 */
class FakeChaosSafProvider : ContentProvider() {

  override fun onCreate(): Boolean = true

  fun createDoc(name: String, content: ByteArray): File {
    val f = File(rootDir, name)
    f.writeBytes(content)
    return f
  }

  private fun resolveDocFile(uri: Uri): File {
    val docId =
      runCatching { DocumentsContract.getDocumentId(uri) }.getOrNull()
        ?: uri.lastPathSegment
        ?: throw FileNotFoundException("Sin documentId")
    return File(rootDir, docId)
  }

  override fun query(
    uri: Uri,
    projection: Array<out String>?,
    selection: String?,
    selectionArgs: Array<out String>?,
    sortOrder: String?,
  ): Cursor {
    val file = resolveDocFile(uri)
    if (!file.exists()) throw FileNotFoundException(file.name)
    val cols = projection ?: arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, OpenableColumns.SIZE)
    val cursor = MatrixCursor(cols)
    val row =
      cols
        .map<String, Any?> { col ->
          when (col) {
            DocumentsContract.Document.COLUMN_DOCUMENT_ID -> file.name
            DocumentsContract.Document.COLUMN_DISPLAY_NAME -> file.name
            OpenableColumns.SIZE, DocumentsContract.Document.COLUMN_SIZE -> file.length()
            else -> null
          }
        }
        .toTypedArray()
    cursor.addRow(row)
    return cursor
  }

  override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
    val file = resolveDocFile(uri)
    val pfdMode =
      when {
        mode.contains("w") -> ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_READ_WRITE or ParcelFileDescriptor.MODE_TRUNCATE
        else -> ParcelFileDescriptor.MODE_READ_ONLY
      }
    return ParcelFileDescriptor.open(file, pfdMode)
  }

  override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
    if (method == "android:deleteDocument" && extras != null) {
      @Suppress("DEPRECATION")
      val targetUri = extras.getParcelable<Uri>("uri")
      if (targetUri != null) {
        val file = resolveDocFile(targetUri)
        if (denyDeleteIds.contains(file.name)) throw SecurityException("Permiso revocado por OEM")
        if (fakeDeleteIds.contains(file.name)) return Bundle() // Simula falso éxito dejando el archivo vivo
        if (file.exists() && file.delete()) return Bundle()
      }
    }
    return super.call(method, arg, extras)
  }

  override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int {
    val file = resolveDocFile(uri)
    if (denyDeleteIds.contains(file.name)) throw SecurityException("Permiso revocado")
    if (fakeDeleteIds.contains(file.name)) return 1
    return if (file.exists() && file.delete()) 1 else 0
  }

  override fun getType(uri: Uri): String = "application/octet-stream"
  override fun insert(uri: Uri, values: ContentValues?): Uri? = null
  override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0

  companion object {
    const val AUTHORITY = "com.nexttools.test.saf"
    lateinit var rootDir: File
    val fakeDeleteIds = mutableSetOf<String>()
    val denyDeleteIds = mutableSetOf<String>()

    fun resetModes() {
      fakeDeleteIds.clear()
      denyDeleteIds.clear()
    }
  }
}
