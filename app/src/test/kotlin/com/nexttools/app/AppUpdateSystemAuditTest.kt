package com.nexttools.app

import com.nexttools.app.domain.model.LocalAlertConfig
import com.nexttools.app.domain.update.AppUpdatePolicy
import com.nexttools.app.domain.update.ExternalStoreOrigin
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pruebas unitarias deterministas del sistema de actualizaciones bajo demanda de NextTools:
 * - Promesa 100 % offline por defecto (interruptor apagado, pausa en Modo Offline y cooldown 24 h).
 * - Lista blanca estricta HTTPS de GitHub, comparación versionCode/SemVer y parseo version.json + fallback.
 * - Verificación fail-closed de SHA-256, paquete, anti-downgrade y firma X.509.
 * - Aislamiento real en tiempo de compilación para Google Play (`-PplayStoreStrict=true`) y F-Droid.
 */
class AppUpdateSystemAuditTest {

  private fun projectFile(relativePath: String): File {
    val direct = File(relativePath)
    if (direct.exists()) return direct
    val fromApp = File("..", relativePath)
    if (fromApp.exists()) return fromApp
    error("No se encontró el archivo del proyecto: $relativePath")
  }

  @Test
  fun listaBlancaHttpsYComparacionVersionCodeOSemVerFuncionanCorrectamente() {
    assertTrue(AppUpdatePolicy.isAllowedHttpsUpdateUrl(AppUpdatePolicy.OFFICIAL_MANIFEST_URL))
    assertTrue(
      AppUpdatePolicy.isAllowedHttpsUpdateUrl(
        "https://objects.githubusercontent.com/github-production-release-asset/nexttools.apk",
      ),
    )
    assertFalse(AppUpdatePolicy.isAllowedHttpsUpdateUrl("http://github.com/sthanfv/NextTools"))
    assertFalse(AppUpdatePolicy.isAllowedHttpsUpdateUrl("https://evil.example.com/NextTools.apk"))
    assertFalse(AppUpdatePolicy.isAllowedHttpsUpdateUrl("https://github.com@evil.example.com/a.apk"))

    // versionCode entero detecta revisiones del mismo versionName (ej. 51 > 50)
    assertTrue(AppUpdatePolicy.isNewerRelease(50, "3.1.10", 51, "3.1.10"))
    assertFalse(AppUpdatePolicy.isNewerRelease(50, "3.1.10", 50, "3.1.11"))
    // Respaldo SemVer cuando el endpoint fallback no expone versionCode
    assertTrue(AppUpdatePolicy.isNewerRelease(50, "3.1.10", 0, "3.1.11"))
    assertFalse(AppUpdatePolicy.isNewerRelease(50, "3.1.10", 0, "3.1.10"))
  }

  @Test
  fun parseoVersionJsonYFallbackGitHubSeleccionanVarianteDeEdicionCorrecta() {
    val shaPower = "a".repeat(64)
    val shaStandard = "b".repeat(64)
    val manifestJson =
      """
      {
        "versionCode": 51,
        "versionName": "3.1.11",
        "releaseTag": "v3.1.11",
        "releasePageUrl": "https://github.com/sthanfv/NextTools/releases/tag/v3.1.11",
        "changelogEs": ["Mejoras de fluidez", "Correcciones de seguridad"],
        "variants": {
          "power": {
            "apkUrl": "https://github.com/sthanfv/NextTools/releases/download/v3.1.11/NextTools-R8-instalable.apk",
            "sha256": "$shaPower",
            "sizeBytes": 3000000
          },
          "standard": {
            "apkUrl": "https://github.com/sthanfv/NextTools/releases/download/v3.1.11/NextTools-Estandar-R8-instalable.apk",
            "sha256": "$shaStandard",
            "sizeBytes": 2900000
          }
        }
      }
      """.trimIndent()

    val parsed = AppUpdatePolicy.parseVersionManifestJson(manifestJson)
    assertNotNull(parsed)
    assertEquals(51, parsed!!.versionCode)
    assertEquals(2, parsed.changelogEs.size)
    assertEquals(shaPower, AppUpdatePolicy.selectVariantForEdition(parsed, isPowerRootBuild = true)?.sha256)
    assertEquals(shaStandard, AppUpdatePolicy.selectVariantForEdition(parsed, isPowerRootBuild = false)?.sha256)

    val githubFallbackJson =
      """
      {
        "tag_name": "v3.1.12",
        "html_url": "https://github.com/sthanfv/NextTools/releases/tag/v3.1.12",
        "body": "- Nueva interfaz más clara\n- SHA256: $shaPower",
        "assets": [
          {
            "name": "NextTools-R8-instalable.apk",
            "size": 3100000,
            "browser_download_url": "https://github.com/sthanfv/NextTools/releases/download/v3.1.12/NextTools-R8-instalable.apk"
          }
        ]
      }
      """.trimIndent()
    val fallbackParsed = AppUpdatePolicy.parseGitHubLatestReleaseJson(githubFallbackJson)
    assertNotNull(fallbackParsed)
    assertEquals("3.1.12", fallbackParsed!!.versionName)
    assertEquals(shaPower, fallbackParsed.powerVariant?.sha256)
  }

  @Test
  fun verificacionIntegridadBloqueaShaDistintoPaqueteDistintoDowngradeYFirmaInvalida() {
    val validSha = "c".repeat(64)
    val certOk = setOf("AA:BB:CC:DD")
    val certBad = setOf("11:22:33:44")

    val ok =
      AppUpdatePolicy.verifyDownloadedIntegrity(
        expectedSha256 = validSha,
        actualSha256 = validSha,
        expectedPackage = "com.nexttools.app",
        actualPackage = "com.nexttools.app",
        installedVersionCode = 50L,
        candidateVersionCode = 51L,
        installedCertFingerprints = certOk,
        candidateCertFingerprints = certOk,
      )
    assertTrue(ok.isTrusted)

    val badSha =
      AppUpdatePolicy.verifyDownloadedIntegrity(
        expectedSha256 = validSha,
        actualSha256 = "d".repeat(64),
        expectedPackage = "com.nexttools.app",
        actualPackage = "com.nexttools.app",
        installedVersionCode = 50L,
        candidateVersionCode = 51L,
        installedCertFingerprints = certOk,
        candidateCertFingerprints = certOk,
      )
    assertFalse(badSha.isTrusted)

    val badPkg =
      AppUpdatePolicy.verifyDownloadedIntegrity(
        expectedSha256 = validSha,
        actualSha256 = validSha,
        expectedPackage = "com.nexttools.app",
        actualPackage = "com.fake.app",
        installedVersionCode = 50L,
        candidateVersionCode = 51L,
        installedCertFingerprints = certOk,
        candidateCertFingerprints = certOk,
      )
    assertFalse(badPkg.isTrusted)

    val downgrade =
      AppUpdatePolicy.verifyDownloadedIntegrity(
        expectedSha256 = validSha,
        actualSha256 = validSha,
        expectedPackage = "com.nexttools.app",
        actualPackage = "com.nexttools.app",
        installedVersionCode = 50L,
        candidateVersionCode = 50L,
        installedCertFingerprints = certOk,
        candidateCertFingerprints = certOk,
      )
    assertFalse(downgrade.isTrusted)

    val badCert =
      AppUpdatePolicy.verifyDownloadedIntegrity(
        expectedSha256 = validSha,
        actualSha256 = validSha,
        expectedPackage = "com.nexttools.app",
        actualPackage = "com.nexttools.app",
        installedVersionCode = 50L,
        candidateVersionCode = 51L,
        installedCertFingerprints = certOk,
        candidateCertFingerprints = certBad,
      )
    assertFalse(badCert.isTrusted)
  }

  @Test
  fun promesaOfflinePorDefectoYPlayStoreStrictAislanActualizadorEnCompilacion() {
    assertFalse("El aviso automático al abrir debe venir apagado por defecto", LocalAlertConfig().autoCheckUpdatesOnLaunch)

    val now = 2_000_000_000L
    assertFalse(
      AppUpdatePolicy.shouldRunAutoCheckOnLaunch(
        selfUpdaterEnabled = true,
        autoCheckEnabled = false,
        offlineModeEnabled = false,
        storeOrigin = ExternalStoreOrigin.DIRECT_OR_GITHUB,
        lastCheckMs = 0L,
        nowMs = now,
      ),
    )
    assertFalse(
      AppUpdatePolicy.shouldRunAutoCheckOnLaunch(
        selfUpdaterEnabled = true,
        autoCheckEnabled = true,
        offlineModeEnabled = true,
        storeOrigin = ExternalStoreOrigin.DIRECT_OR_GITHUB,
        lastCheckMs = 0L,
        nowMs = now,
      ),
    )
    assertFalse(
      AppUpdatePolicy.shouldRunAutoCheckOnLaunch(
        selfUpdaterEnabled = true,
        autoCheckEnabled = true,
        offlineModeEnabled = false,
        storeOrigin = ExternalStoreOrigin.GOOGLE_PLAY,
        lastCheckMs = 0L,
        nowMs = now,
      ),
    )
    assertTrue(
      AppUpdatePolicy.shouldRunAutoCheckOnLaunch(
        selfUpdaterEnabled = true,
        autoCheckEnabled = true,
        offlineModeEnabled = false,
        storeOrigin = ExternalStoreOrigin.DIRECT_OR_GITHUB,
        lastCheckMs = now - AppUpdatePolicy.AUTO_CHECK_COOLDOWN_MS - 1_000L,
        nowMs = now,
      ),
    )
    assertEquals(ExternalStoreOrigin.OBTAINIUM, AppUpdatePolicy.classifyInstallerOrigin("dev.imranr.obtainium"))
    assertEquals(ExternalStoreOrigin.FDROID, AppUpdatePolicy.classifyInstallerOrigin("org.fdroid.fdroid"))

    val gradle = projectFile("app/build.gradle.kts").readText()
    assertTrue("playStoreStrict debe desactivar enableSelfUpdater", gradle.contains("enableSelfUpdater"))
    assertTrue("Debe existir sourceSet src/noupdater/kotlin", gradle.contains("src/noupdater/kotlin"))

    val stubCode = projectFile("app/src/noupdater/kotlin/com/nexttools/app/data/update/AppUpdateBackend.kt").readText()
    assertFalse("El stub Play/F-Droid no debe incluir HttpURLConnection", stubCode.contains("HttpURLConnection"))
    assertFalse("El stub Play/F-Droid no debe incluir URLs de GitHub", stubCode.contains("github.com"))
    assertFalse("El stub Play/F-Droid no debe invocar PackageInstaller", stubCode.contains("ApkSessionInstallerEngine"))
  }
}
