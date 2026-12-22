package com.nexttools.app

import com.nexttools.app.core.legal.WhatsNewChangelogCatalog
import com.nexttools.app.data.governance.SystemGovernanceRepository
import com.nexttools.app.data.network.NetworkDnsAndStabilityProbes
import com.nexttools.app.data.storage.SafBatchDeleteOutcome
import com.nexttools.app.data.storage.SafDeleteFailureKind
import com.nexttools.app.data.storage.SafVerifiedDocumentWriter
import com.nexttools.app.data.storage.StorageCleanerRepository
import com.nexttools.app.data.storage.WriteVerificationDecision
import com.nexttools.app.domain.model.StorageCleanCandidate
import com.nexttools.app.domain.model.StorageCleanCategory
import com.nexttools.app.service.LocalFirewallVpnService
import com.nexttools.app.ui.viewmodel.StorageAndSecurityFormatters
import java.io.File
import java.net.InetAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Auditoría exhaustiva del Parche v3.1.1 (Compilación 41):
 * valida escenarios adversos de borrado SAF, rollback de documentos de 0 B, formato MIME WebP/JPEG,
 * verificación de appops RUN_ANY_IN_BACKGROUND, delta real StatFs, DNS con timeout acotado,
 * cortafuegos con apps desinstaladas y consistencia estricta de versionado 3.1.1.
 */
class Patch311HardeningAuditTest {

  @Test
  fun safOrdenamientoYVerificacionPostBorrado_evitanFalsosExitosYFallosEnCascada() {
    val candidates =
      listOf(
        StorageCleanCandidate("content://a", "raiz_vacia", "Descargas/vacia", 0L, StorageCleanCategory.CARPETA_VACIA),
        StorageCleanCandidate("content://b", "app.apk", "Descargas/app.apk", 5_000_000L, StorageCleanCategory.APK_OBSOLETO),
        StorageCleanCandidate("content://c", "nieto", "Descargas/vacia/hijo/nieto", 0L, StorageCleanCategory.CARPETA_VACIA),
        StorageCleanCandidate("content://d", "hijo", "Descargas/vacia/hijo", 0L, StorageCleanCategory.CARPETA_VACIA),
        StorageCleanCandidate("content://e", "cache.tmp", "Descargas/cache.tmp", 4096L, StorageCleanCategory.TEMPORAL),
      )

    // 1. Archivos siempre primero; carpetas vacías anidadas strictly de adentro hacia afuera (hojas -> padres)
    val ordered = StorageCleanerRepository.orderCandidatesForSafeDeletion(candidates)
    assertEquals(listOf("content://b", "content://e", "content://c", "content://d", "content://a"), ordered.map { it.uriString })

    // 2. Matriz estricta de evaluación post-borrado
    assertNull(
      StorageCleanerRepository.evaluateVerifiedDelete(
        deleteReturnedTrue = true,
        stillExistsAfterDelete = false,
        timedOut = false,
        permissionDenied = false,
        alreadyMissing = false,
      ),
    )
    assertNull(
      StorageCleanerRepository.evaluateVerifiedDelete(
        deleteReturnedTrue = false,
        stillExistsAfterDelete = false,
        timedOut = false,
        permissionDenied = false,
        alreadyMissing = true,
      ),
    )
    assertEquals(
      SafDeleteFailureKind.STILL_PRESENT,
      StorageCleanerRepository.evaluateVerifiedDelete(
        deleteReturnedTrue = true,
        stillExistsAfterDelete = true,
        timedOut = false,
        permissionDenied = false,
        alreadyMissing = false,
      ),
    )
    assertEquals(
      SafDeleteFailureKind.PERMISSION_DENIED,
      StorageCleanerRepository.evaluateVerifiedDelete(
        deleteReturnedTrue = false,
        stillExistsAfterDelete = true,
        timedOut = false,
        permissionDenied = true,
        alreadyMissing = false,
      ),
    )
    assertEquals(
      SafDeleteFailureKind.TIMEOUT,
      StorageCleanerRepository.evaluateVerifiedDelete(
        deleteReturnedTrue = false,
        stillExistsAfterDelete = true,
        timedOut = true,
        permissionDenied = false,
        alreadyMissing = false,
      ),
    )

    // 3. Mensajes honestos para borrado individual y por lotes
    val blockedOutcome =
      SafBatchDeleteOutcome(
        deletedUris = emptySet(),
        failedReasons = mapOf("content://x" to SafDeleteFailureKind.STILL_PRESENT),
      )
    val singleMsg = StorageAndSecurityFormatters.formatSingleDeleteSummary("foto.jpg", "content://x", blockedOutcome)
    assertTrue(singleMsg.contains("No se pudo eliminar"))
    assertTrue(singleMsg.contains("sigue presente"))

    val partialBatch =
      SafBatchDeleteOutcome(
        deletedUris = setOf("content://1"),
        alreadyMissingUris = setOf("content://2"),
        failedReasons = mapOf("content://3" to SafDeleteFailureKind.TIMEOUT),
        freedBytes = 2L * 1024L * 1024L,
      )
    val batchMsg = StorageAndSecurityFormatters.formatVerifiedBatchCleanupSummary(3, partialBatch)
    assertTrue(batchMsg.contains("Limpieza parcial: 1/3"))
    assertTrue(batchMsg.contains("1 por espera agotada"))
    assertEquals(setOf("content://1", "content://2"), partialBatch.removableFromUiUris)
  }

  @Test
  fun safVerifiedDocumentWriter_revierteArchivosVaciosFallosYTimeouts() {
    assertEquals(
      WriteVerificationDecision.VERIFIED,
      SafVerifiedDocumentWriter.evaluateWriteVerification(true, 1024L, timedOut = false),
    )
    // Proveedor SAF sin tamaño reportado (-1) pero escritura limpia sin timeout -> aceptado
    assertEquals(
      WriteVerificationDecision.VERIFIED,
      SafVerifiedDocumentWriter.evaluateWriteVerification(true, SafVerifiedDocumentWriter.SIZE_UNKNOWN, timedOut = false),
    )
    // Archivo de 0 B explícito -> rollback obligatorio
    assertEquals(
      WriteVerificationDecision.ROLLBACK_EMPTY_FILE,
      SafVerifiedDocumentWriter.evaluateWriteVerification(true, 0L, timedOut = false),
    )
    assertEquals(
      WriteVerificationDecision.ROLLBACK_TIMEOUT,
      SafVerifiedDocumentWriter.evaluateWriteVerification(false, 0L, timedOut = true),
    )
    assertEquals(
      WriteVerificationDecision.ROLLBACK_WRITE_FAILED,
      SafVerifiedDocumentWriter.evaluateWriteVerification(false, 512L, timedOut = false),
    )

    val emptyMsg =
      SafVerifiedDocumentWriter.formatFailureMessage(
        operationName = "guardar el PDF limpio",
        decision = WriteVerificationDecision.ROLLBACK_EMPTY_FILE,
        rollbackDeleted = true,
      )
    assertTrue(emptyMsg.contains("0 B"))
    assertTrue(emptyMsg.contains("eliminó el archivo vacío"))
  }

  @Test
  fun gobernanzaYLimpiezaRapida_verificanAppOpsApi28YDeltaRealDeAlmacenamiento() {
    // En Android 9+ (API 28+), si RUN_ANY_IN_BACKGROUND falla, JAMÁS debe reportar éxito aunque RUN_IN_BACKGROUND haya dado ok
    val partialReject =
      SystemGovernanceRepository.resolveBackgroundRestrictionResult(
        sdkInt = 34,
        packageName = "com.demo.app",
        restrict = true,
        runInBgOk = true,
        runInBgDetail = "",
        runAnyInBgOk = false,
        runAnyInBgDetail = "SecurityException OEM",
      )
    assertFalse(partialReject.first)
    assertTrue(partialReject.second.contains("RUN_ANY_IN_BACKGROUND"))

    // En Android 9+ (API 28+), si RUN_ANY_IN_BACKGROUND se confirma -> éxito real
    val verifiedModern =
      SystemGovernanceRepository.resolveBackgroundRestrictionResult(
        sdkInt = 35,
        packageName = "com.demo.app",
        restrict = true,
        runInBgOk = false,
        runInBgDetail = "deprecated",
        runAnyInBgOk = true,
        runAnyInBgDetail = "",
      )
    assertTrue(verifiedModern.first)
    assertTrue(verifiedModern.second.contains("verificado"))

    // En Android 8 (API 26–27) basta RUN_IN_BACKGROUND
    val legacyOk =
      SystemGovernanceRepository.resolveBackgroundRestrictionResult(
        sdkInt = 27,
        packageName = "com.demo.app",
        restrict = true,
        runInBgOk = true,
        runInBgDetail = "",
        runAnyInBgOk = false,
        runAnyInBgDetail = "",
      )
    assertTrue(legacyOk.first)

    // Limpieza rápida: diferencia delta real StatFs > 0 vs cachés conservadas vs modo estándar
    val freedMsg =
      SystemGovernanceRepository.formatSystemOptimizationSummary(
        ownCacheBytes = 512L * 1024L,
        storageDeltaBytes = 42L * 1024L * 1024L,
        globalTrimAttempted = true,
        globalTrimSucceeded = true,
        availRamMb = 3200L,
        androidRelease = "15",
      )
    assertTrue(freedMsg.contains("+42 MB liberados en almacenamiento"))

    val keptMsg =
      SystemGovernanceRepository.formatSystemOptimizationSummary(
        ownCacheBytes = 64L * 1024L,
        storageDeltaBytes = 0L,
        globalTrimAttempted = true,
        globalTrimSucceeded = true,
        availRamMb = 2800L,
        androidRelease = "15",
      )
    assertTrue(keptMsg.contains("conservó las cachés activas"))

    val standardMsg =
      SystemGovernanceRepository.formatSystemOptimizationSummary(
        ownCacheBytes = 128L * 1024L,
        storageDeltaBytes = 0L,
        globalTrimAttempted = false,
        globalTrimSucceeded = false,
        availRamMb = 2400L,
        androidRelease = "14",
      )
    assertTrue(standardMsg.contains("temporales de NextTools"))
  }

  @Test
  fun redDnsAcotadoYCortafuegosTransparente_noSeCuelganNiOcultanAppsOmitidas() {
    // 1. Consulta DNS que se queda colgada debe abortar con null cerca del timeout sin colgar la app
    val startMs = System.currentTimeMillis()
    val stalled =
      NetworkDnsAndStabilityProbes.measureBoundedDnsLookup(timeoutMs = 150L) {
        Thread.sleep(2_000L)
        arrayOf(InetAddress.getLoopbackAddress())
      }
    val elapsed = System.currentTimeMillis() - startMs
    assertNull("Un DNS colgado debe devolver null tras agotar el timeout", stalled)
    assertTrue("El timeout DNS debe retornar rápido (< 1200 ms), tomó $elapsed ms", elapsed < 1_200L)

    // 2. Consulta DNS rápida válida devuelve latencia >= 1 ms
    val fast =
      NetworkDnsAndStabilityProbes.measureBoundedDnsLookup(timeoutMs = 1_000L) {
        arrayOf(InetAddress.getLoopbackAddress())
      }
    assertNotNull(fast)
    assertTrue((fast ?: 0L) >= 1L)

    // 3. Cortafuegos reporta con exactitud apps activas frente a desinstaladas/omitidas
    val exactMsg = LocalFirewallVpnService.formatFirewallActiveMessage(appliedCount = 3, requestedCount = 3)
    assertTrue(exactMsg.contains("3 app(s) sin acceso"))
    assertFalse(exactMsg.contains("omitidas"))

    val partialMsg = LocalFirewallVpnService.formatFirewallActiveMessage(appliedCount = 2, requestedCount = 4)
    assertTrue(partialMsg.contains("2 de 4 app(s)"))
    assertTrue(partialMsg.contains("2 desinstaladas u omitidas"))
  }

  @Test
  fun auditoriaEstaticaYVersionadoParche311_estanSincronizadosYBlindados() {
    val root = locateProjectRoot()
    val gradle = File(root, "app/build.gradle.kts").readText()
    val codeMatch = Regex("""versionCode\s*=\s*(\d+)""").find(gradle)?.groupValues?.get(1)?.toIntOrNull() ?: 0
    assertTrue("app/build.gradle.kts debe mantener versionCode >= 41 (actual: $codeMatch)", codeMatch >= 41)
    assertTrue("app/build.gradle.kts debe permanecer en la serie de parches 3.1.x", gradle.contains("versionName = \"3.1."))

    val entry41 = WhatsNewChangelogCatalog.resolveForVersion(41)
    assertEquals(41, entry41.versionCode)
    assertEquals("3.1.1", entry41.versionName)

    val changelogMd = File(root, "CHANGELOG.md").readText()
    assertTrue("CHANGELOG.md debe encabezar [3.1.1]", changelogMd.contains("## [3.1.1] — Compilación `41`"))

    val fastlane41 = File(root, "fastlane/metadata/android/es-ES/changelogs/41.txt")
    assertTrue("Debe existir changelog Fastlane 41.txt", fastlane41.exists())
    val fastlaneLen = fastlane41.readText().length
    assertTrue("Fastlane 41.txt debe tener <= 500 caracteres (tiene $fastlaneLen)", fastlaneLen in 80..500)

    // Contratos estáticos WebP y JPEG separados en PhotoCompressionPanel
    val compressionCode = File(root, "app/src/main/kotlin/com/nexttools/app/ui/components/PhotoCompressionPanel.kt").readText()
    assertTrue(compressionCode.contains("CreateDocument(PhotoExportFormat.WEBP.mimeType)"))
    assertTrue(compressionCode.contains("CreateDocument(PhotoExportFormat.JPEG.mimeType)"))
    assertTrue(compressionCode.contains("SafVerifiedDocumentWriter.writeAndVerifyWithTimeoutFlag("))

    // Guardado verificado y timeouts presentes en Fotos y PDF
    val exifCode = File(root, "app/src/main/kotlin/com/nexttools/app/ui/components/PhotoExifPrivacyCard.kt").readText()
    assertTrue(exifCode.contains("AtomicBoolean(false)"))
    assertTrue(exifCode.contains("SafVerifiedDocumentWriter.writeAndVerifyWithTimeoutFlag("))

    val pdfCardCode = File(root, "app/src/main/kotlin/com/nexttools/app/ui/components/PdfPrivacyToolboxCard.kt").readText()
    assertTrue(pdfCardCode.contains("SafVerifiedDocumentWriter.writeAndVerifyWithTimeoutFlag("))

    val pdfComposeCode = File(root, "app/src/main/kotlin/com/nexttools/app/ui/components/PdfComposeToolsSection.kt").readText()
    assertTrue(pdfComposeCode.contains("SafVerifiedDocumentWriter.writeAndVerifyWithTimeoutFlag("))
    assertTrue(pdfComposeCode.contains("onTimeoutTriggered"))
  }

  private fun locateProjectRoot(): File {
    var dir = File(System.getProperty("user.dir") ?: ".").absoluteFile
    repeat(4) {
      if (File(dir, "app/src/main/kotlin").exists()) return dir
      dir = dir.parentFile ?: return dir
    }
    return File(".").absoluteFile
  }
}
