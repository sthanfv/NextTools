package com.nexttools.app

import com.nexttools.app.core.legal.AppLegalAndVersionCatalog
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Auditoría de Versionado Oficial (SemVer + versionCode) y Cumplimiento Legal Android / Google Play / F-Droid:
 * verifica metadatos de compilación, documentos legales en raíz y dentro de la app,
 * licencias Open Source y Divulgación Prominente obligatoria de `VpnService`.
 */
class AppVersioningAndLegalComplianceAuditTest {

  @Test
  fun catalogoVersionadoSemVerYDocumentosLegales_estanCompletosYValidos() {
    assertTrue(AppLegalAndVersionCatalog.isValidSemVer("2.5.0"))
    assertTrue(AppLegalAndVersionCatalog.isValidSemVer("2.5.1-beta.1"))
    assertFalse(AppLegalAndVersionCatalog.isValidSemVer("v2.5"))
    assertFalse(AppLegalAndVersionCatalog.isValidSemVer("2.5"))

    val meta =
      AppLegalAndVersionCatalog.buildMetadata(
        versionName = "2.5.0",
        versionCode = 20,
        applicationId = "com.nexttools.app",
        editionLabel = "Estándar (Play Store / F-Droid)",
        buildType = "release",
      )
    assertEquals("v2.5.0 (20)", meta.formatCompact())
    assertTrue(meta.formatSupportSummary().contains("Compilación 20"))
    assertTrue(meta.formatSupportSummary().contains(AppLegalAndVersionCatalog.LEGAL_REVISION))

    assertTrue(AppLegalAndVersionCatalog.privacyPolicySections.size >= 4)
    assertTrue(AppLegalAndVersionCatalog.termsOfServiceSections.size >= 3)
    assertTrue(AppLegalAndVersionCatalog.permissionsTransparencySections.size >= 4)
    assertTrue(AppLegalAndVersionCatalog.openSourceLicenses.size >= 6)
    assertTrue(AppLegalAndVersionCatalog.vpnProminentDisclosureBody.contains("VpnService"))
  }

  @Test
  fun versionadoGradleDocumentosRaizYCableadoLegalUi_cumplenEstandarGooglePlay() {
    val root = locateProjectRoot()

    // 1. Fuente única de verdad en app/build.gradle.kts (SemVer + versionCode positivo + EDITION_LABEL)
    val gradleText = File(root, "app/build.gradle.kts").readText()
    val versionNameMatch = Regex("""versionName\s*=\s*"([^"]+)"""").find(gradleText)
    val versionCodeMatch = Regex("""versionCode\s*=\s*(\d+)""").find(gradleText)
    val detectedVersionName = versionNameMatch?.groupValues?.get(1).orEmpty()
    assertTrue(
      "app/build.gradle.kts debe definir versionName SemVer válido",
      versionNameMatch != null && AppLegalAndVersionCatalog.isValidSemVer(detectedVersionName),
    )
    assertTrue(
      "app/build.gradle.kts debe definir versionCode > 0",
      (versionCodeMatch?.groupValues?.get(1)?.toIntOrNull() ?: 0) > 0,
    )
    assertTrue("app/build.gradle.kts debe exponer EDITION_LABEL en BuildConfig", gradleText.contains("EDITION_LABEL"))

    // 2. Documentos legales, licencia GPLv3, gobernanza y versionado obligatorios en la raíz
    listOf(
      "LICENSE",
      "PRIVACY_POLICY.md",
      "TERMS_OF_SERVICE.md",
      "CHANGELOG.md",
      "NOTICE.md",
      "SECURITY.md",
      "CONTRIBUTING.md",
      "CODE_OF_CONDUCT.md",
      ".github/FUNDING.yml",
    ).forEach { fileName ->
      val f = File(root, fileName)
      assertTrue("Debe existir $fileName en la raíz o .github/", f.exists() && f.readText().length > 200)
    }
    assertTrue(
      "LICENSE debe corresponder a GNU GPL v3.0",
      File(root, "LICENSE").readText().contains("GNU GENERAL PUBLIC LICENSE"),
    )

    // 3. Visor Acerca de y Legal conectado a BuildConfig y expuesto en Ficha y Buscador Rápido
    val aboutCode = File(root, "app/src/main/kotlin/com/nexttools/app/ui/components/AboutAndLegalSection.kt").readText()
    assertTrue("Acerca de debe leer BuildConfig.VERSION_NAME", aboutCode.contains("BuildConfig.VERSION_NAME"))
    assertTrue("Acerca de debe leer BuildConfig.VERSION_CODE", aboutCode.contains("BuildConfig.VERSION_CODE"))
    assertTrue("Debe existir VpnProminentDisclosureDialog", aboutCode.contains("fun VpnProminentDisclosureDialog("))

    val specsTab = File(root, "app/src/main/kotlin/com/nexttools/app/ui/screens/HardwareSpecsTab.kt").readText()
    assertTrue("Mi Equipo → Ficha debe mostrar AboutAndLegalCard", specsTab.contains("AboutAndLegalCard("))

    val searchSheet = File(root, "app/src/main/kotlin/com/nexttools/app/ui/components/QuickToolSearchSheet.kt").readText()
    assertTrue("Buscador Rápido debe indexar Acerca de y Legal", searchSheet.contains("id = \"about_legal\""))
    assertTrue("Buscador Rápido debe mostrar versión visible", searchSheet.contains("resolveRuntimeAppVersion()"))

    // 4. Política Google Play VpnService: Divulgación Prominente obligatoria antes del consentimiento del sistema
    val firewallTab = File(root, "app/src/main/kotlin/com/nexttools/app/ui/screens/NetworkFirewallTab.kt").readText()
    assertTrue(
      "Cortafuegos debe mostrar VpnProminentDisclosureDialog antes de abrir el diálogo de permiso VPN",
      firewallTab.contains("VpnProminentDisclosureDialog("),
    )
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
