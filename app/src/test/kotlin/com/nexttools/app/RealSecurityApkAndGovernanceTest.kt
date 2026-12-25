package com.nexttools.app

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.nexttools.app.core.privilege.PowerRootGuard
import com.nexttools.app.data.network.LocalFirewallRepository
import com.nexttools.app.data.security.AutostartAppFinding
import com.nexttools.app.data.security.AutostartBatchRestrictionPolicy
import com.nexttools.app.data.security.ExternalApkArchiveInspector
import com.nexttools.app.data.security.HiddenBgRiskFlag
import com.nexttools.app.data.security.MultiLayerVaultCipher
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Pruebas reales de integración y concurrencia para bóveda NX2, inspector APK/ZIP bajo carga
 * paralela, políticas Root/lote seguro y persistencia real del cortafuegos local.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RealSecurityApkAndGovernanceTest {

  @get:Rule val tempFolder = TemporaryFolder()

  @Test
  fun bovedaNx2CifraDescifraYDetectaAlteracion() {
    val secretText = "ClaveMaestra-NextTools-314!"
    val password = "mi-password-fuerte-2026"
    val encrypted = MultiLayerVaultCipher.encryptV2(secretText, password)
    assertTrue(encrypted.success)
    assertTrue(MultiLayerVaultCipher.isProtectedMessage(encrypted.outputText))
    assertFalse(encrypted.outputText.contains(secretText))

    val decrypted = MultiLayerVaultCipher.decryptAny(encrypted.outputText, password)
    assertTrue(decrypted.success)
    assertEquals(secretText, decrypted.outputText)

    // Alteración de 1 carácter en el cuerpo cifrado (evitando bits de relleno Base64) debe fallar HMAC/GCM
    val mid = encrypted.outputText.length / 2
    val replacement = if (encrypted.outputText[mid] == 'A') 'B' else 'A'
    val tampered = encrypted.outputText.substring(0, mid) + replacement + encrypted.outputText.substring(mid + 1)
    val tamperedRes = MultiLayerVaultCipher.decryptAny(tampered, password)
    assertFalse(tamperedRes.success)
    assertNotEquals(secretText, tamperedRes.outputText)
    assertTrue(tamperedRes.message.isNotBlank())
  }

  @Test
  fun inspectorApkRealResisteConcurrenciaParalelaSinDejarTemporales() = runBlocking {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    val fakeApk1 = createFakeZipApk(tempFolder.newFile("muestra1.apk"), "com.example.uno")
    val fakeApk2 = createFakeZipApk(tempFolder.newFile("muestra2.apk"), "com.example.dos")

    // Inspección concurrente simultánea (doble carga paralela)
    val results =
      listOf(Uri.fromFile(fakeApk1), Uri.fromFile(fakeApk2))
        .map { uri -> async { ExternalApkArchiveInspector.inspectApkUri(ctx, uri) } }
        .awaitAll()

    assertEquals(2, results.size)
    // Aunque no tenga AndroidManifest binario compilado, debe manejarse limpiamente sin excepciones ni dejar stage sucio
    val stageDir = File(ctx.cacheDir, "apk_stage")
    val leftoverDirs = stageDir.listFiles()?.count { it.isDirectory && it.name.startsWith("job_") } ?: 0
    assertEquals("Las subcarpetas temporales job_* deben limpiarse tras inspeccionar", 0, leftoverDirs)
  }

  @Test
  fun firewallLocalYLoteSeguroBloqueanCriticosYPersistenReglas() = runBlocking {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    val fwRepo = LocalFirewallRepository(ctx)
    fwRepo.ensureLoaded()
    fwRepo.togglePackageBlocked("com.example.tracker")
    fwRepo.togglePackageBlocked("com.example.ads")
    assertTrue(LocalFirewallRepository.loadPersistedBlockedPackages(ctx).contains("com.example.tracker"))
    assertTrue(LocalFirewallRepository.loadPersistedBlockedPackages(ctx).contains("com.example.ads"))
    fwRepo.clearAllBlockedPackages()
    assertTrue(LocalFirewallRepository.loadPersistedBlockedPackages(ctx).isEmpty())

    // Lote seguro debe filtrar paquete propio, Shizuku, sistema y respetar tope de 8
    val items =
      listOf(
        AutostartAppFinding("com.nexttools.app", "NextTools", listOf(HiddenBgRiskFlag.AUTOSTART_BOOT), 90, true),
        AutostartAppFinding("moe.shizuku.privileged.api", "Shizuku", listOf(HiddenBgRiskFlag.AUTOSTART_BOOT), 90, true),
        AutostartAppFinding("com.android.systemui", "SystemUI", listOf(HiddenBgRiskFlag.AUTOSTART_BOOT), 90, false),
      ) +
        (1..12).map { i ->
          AutostartAppFinding("com.user.app$i", "App $i", listOf(HiddenBgRiskFlag.AUTOSTART_BOOT), 80 - i, true)
        }
    val plan = AutostartBatchRestrictionPolicy.buildSafeBatchPlan(items, ownPackage = "com.nexttools.app")
    assertEquals(AutostartBatchRestrictionPolicy.MAX_SAFE_BATCH_SIZE, plan.approvedTargets.size)
    assertFalse(plan.approvedTargets.any { it.packageName == "com.nexttools.app" })
    assertFalse(plan.approvedTargets.any { it.packageName == "com.android.systemui" })

    // PowerRootGuard rechaza traversal y nodos no autorizados
    assertFalse(PowerRootGuard.isSafeOrphanPath("/data/local/tmp/../system"))
    assertTrue(PowerRootGuard.isSafeOrphanPath("/data/local/tmp/archivo_seguro.tmp"))
  }

  private fun createFakeZipApk(target: File, pkgName: String): File {
    ZipOutputStream(FileOutputStream(target)).use { zos ->
      zos.putNextEntry(ZipEntry("META-INF/MANIFEST.MF"))
      zos.write("Manifest-Version: 1.0\nX-Package: $pkgName\n".toByteArray())
      zos.closeEntry()
    }
    return target
  }
}
