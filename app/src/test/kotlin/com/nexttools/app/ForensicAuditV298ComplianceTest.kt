package com.nexttools.app

import com.nexttools.app.core.legal.AppLegalAndVersionCatalog
import com.nexttools.app.core.share.IncomingShareIntentResolver
import com.nexttools.app.ui.components.QuickToolSearchCatalog
import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pruebas forenses de regresión para NextTools v2.9.8 (Android 17 / API 37):
 * validan blindaje de URIs compartidas (OWASP MASVS-PLATFORM), escritura fuera del hilo principal,
 * cierre de trazas Swappy, eliminación de `NonObservableLocale` y `LocalConfiguration.current.screen*Dp`,
 * coherencia de textos informativos y transparencia real de permisos en `PRIVACY_POLICY.md`.
 */
class ForensicAuditV298ComplianceTest {

  @Test
  fun incomingShareUri_bloqueaReflexionPropiaTraversalYCaracteresDeControl() {
    // URIs legítimas de proveedores externos deben ser aceptadas
    assertTrue(
      IncomingShareIntentResolver.isSafeShareUri(
        "content://com.android.providers.media.documents/document/image%3A1042",
      ),
    )
    assertTrue(
      IncomingShareIntentResolver.isSafeShareUri(
        "content://com.google.android.apps.docs.storage/document/acc%3D1%3Bdoc%3D55",
      ),
    )

    // Reflexión hacia proveedores propios de NextTools debe bloquearse siempre
    assertFalse(
      IncomingShareIntentResolver.isSafeShareUri(
        "content://com.nexttools.app.fileprovider/shared/reporte.pdf",
      ),
    )
    assertFalse(
      IncomingShareIntentResolver.isSafeShareUri(
        "content://com.nexttools.app/private/db",
      ),
    )
    assertFalse(
      IncomingShareIntentResolver.isSafeShareUri(
        "content://COM.NEXTTOOLS.APP.shizuku/bridge",
      ),
    )

    // Esquemas inseguros, traversal, autoridad con '@' y caracteres de control deben rechazarse
    val maliciousUris =
      listOf(
        "file:///data/user/0/com.nexttools.app/shared_prefs/secret.xml",
        "content://com.evil.app/../../etc/passwd",
        "content://com.evil.app/%2e%2e/secret",
        "content://com.evil.app/.%2e/secret",
        "content://com.evil.app/%2e./secret",
        "content://com.evil.app/path\\secret",
        "content://user@com.evil.app/doc/1",
        "content:///sin_autoridad/doc",
        "content://com.evil.app/doc\r\nX-Injected: 1",
        "content://com.evil.app/doc\u0000.pdf",
        "content://com.evil.app/doc\u007F.pdf",
        "content://com.evil.app/" + "a".repeat(2_100),
      )
    maliciousUris.forEach { badUri ->
      assertFalse("URI maliciosa debía rechazarse: $badUri", IncomingShareIntentResolver.isSafeShareUri(badUri))
    }

    // resolvePayload debe sanear (anular) una URI maliciosa dirigida a FileProvider propio
    val payload =
      IncomingShareIntentResolver.resolvePayload(
        action = IncomingShareIntentResolver.ACTION_VIEW,
        mimeType = "application/pdf",
        sharedUriString = "content://com.nexttools.app.fileprovider/cache/privado.pdf",
      )
    assertNull("La carga útil no debe retener una URI reflejada propia", payload?.uriString)
  }

  @Test
  fun quickToolUsageStoreYSwappy_cumplenConcurrenciaYTrazaCerrada() {
    val root = locateProjectRoot()
    val usageStore =
      File(root, "app/src/main/kotlin/com/nexttools/app/ui/components/QuickToolUsageStore.kt").readText()
    assertTrue("QuickToolUsageStore debe despachar escrituras en Dispatchers.IO", usageStore.contains("Dispatchers.IO"))
    assertTrue("QuickToolUsageStore debe usar .apply() no bloqueante", usageStore.contains(".apply()"))
    assertFalse("QuickToolUsageStore no debe usar .commit()", usageStore.contains(".commit()"))

    val swappy =
      File(root, "app/src/main/kotlin/com/nexttools/app/data/scanner/SwappyFramePacingController.kt").readText()
    assertTrue("Swappy debe iniciar Trace.beginSection directamente", swappy.contains("Trace.beginSection("))
    assertTrue(
      "Swappy debe cerrar Trace.endSection() en finally",
      Regex("""finally\s*\{\s*Trace\.endSection\(\)\s*\}""").containsMatchIn(swappy),
    )
  }

  @Test
  fun archivosComposeRemediados_noUsanLocaleGetDefaultNiScreenWidthDp() {
    val root = locateProjectRoot()
    val remediatedLocaleFiles =
      listOf(
        "ui/components/BatteryHistoryTrendCard.kt",
        "ui/components/BleRadarCard.kt",
        "ui/components/ChartsAndWaves.kt",
        "ui/components/ExternalApkAuditCard.kt",
        "ui/components/HardwareCheckAudioOverlay.kt",
        "ui/components/HardwareCheckExtraModes.kt",
        "ui/components/PhotoExifPrivacyCard.kt",
        "ui/components/QuickDeviceCheckCard.kt",
        "ui/screens/BatteryPowerMonitorTabs.kt",
        "ui/screens/HardwareDeepTelemetryCards.kt",
        "ui/screens/HardwareMaintenanceCards.kt",
        "ui/screens/HardwarePrivilegedTelemetryCards.kt",
        "ui/screens/HardwareSecurityTab.kt",
        "ui/screens/HardwareSpecsTab.kt",
        "ui/screens/RecordsScreen.kt",
        "ui/screens/SensorsGpsTab.kt",
        "ui/screens/SensorsTabsContent.kt",
      )
    remediatedLocaleFiles.forEach { relPath ->
      val code = File(root, "app/src/main/kotlin/com/nexttools/app/$relPath").readText()
      assertTrue(
        "$relPath debe observar LocalLocale.current.platformLocale en Compose",
        code.contains("LocalLocale.current.platformLocale"),
      )
    }

    val strictlyZeroLocaleGetDefaultFiles =
      remediatedLocaleFiles -
        setOf(
          "ui/components/QuickDeviceCheckCard.kt",
          "ui/screens/BatteryPowerMonitorTabs.kt",
          "ui/screens/SensorsGpsTab.kt",
          "ui/screens/SensorsTabsContent.kt",
        )
    strictlyZeroLocaleGetDefaultFiles.forEach { relPath ->
      val code = File(root, "app/src/main/kotlin/com/nexttools/app/$relPath").readText()
      assertFalse(
        "$relPath no debe invocar Locale.getDefault() (NonObservableLocale)",
        code.contains("Locale.getDefault()"),
      )
    }

    val remediatedWindowFiles =
      listOf(
        "Navigation.kt",
        "ui/components/GlassPrimitives.kt",
        "ui/components/MetricControls.kt",
        "ui/components/WhatsNewChangelogDialog.kt",
      )
    remediatedWindowFiles.forEach { relPath ->
      val code = File(root, "app/src/main/kotlin/com/nexttools/app/$relPath").readText()
      assertFalse(
        "$relPath no debe leer LocalConfiguration.current.screenWidthDp",
        code.contains("LocalConfiguration.current.screenWidthDp"),
      )
      assertFalse(
        "$relPath no debe leer LocalConfiguration.current.screenHeightDp",
        code.contains("LocalConfiguration.current.screenHeightDp"),
      )
      assertTrue(
        "$relPath debe usar LocalWindowInfo.current.containerSize",
        code.contains("LocalWindowInfo.current.containerSize"),
      )
    }
  }

  @Test
  fun textosInformativosPrivacidadYCatalogoDependencias_sonCoherentesConAndroid17() {
    val root = locateProjectRoot()

    // 1. Acceso directo de Chequeo Técnico actualizado a 10 pruebas
    val stringsXml = File(root, "app/src/main/res/values/strings.xml").readText()
    assertTrue("shortcut_check_long debe anunciar 10 pruebas", stringsXml.contains("Chequeo Técnico (10 pruebas)"))

    // 2. Buscador Rápido refleja mejoras recientes (AMOLED, Android 17, MB/s, Red local)
    val healthItem = QuickToolSearchCatalog.items.first { it.id == "health" }
    val probesItem = QuickToolSearchCatalog.items.first { it.id == "net_probes" }
    val lanItem = QuickToolSearchCatalog.items.first { it.id == "lan_scanner" }
    assertTrue(healthItem.subtitle.contains("AMOLED", ignoreCase = true))
    assertTrue(probesItem.subtitle.contains("MB/s") && probesItem.subtitle.contains("Android 17"))
    assertTrue(lanItem.subtitle.contains("Android 17"))

    // 3. Transparencia honesta de permisos (PickVisualMedia + <queries> sin QUERY_ALL_PACKAGES)
    val permisosTexto = AppLegalAndVersionCatalog.permissionsTransparencySections.joinToString("\n") { "${it.title}: ${it.body}" }
    assertTrue("Permisos in-app debe mencionar PickVisualMedia", permisosTexto.contains("PickVisualMedia"))
    assertTrue("Permisos in-app debe aclarar <queries> sin QUERY_ALL_PACKAGES", permisosTexto.contains("sin QUERY_ALL_PACKAGES"))
    assertTrue("Permisos in-app debe documentar REQUEST_INSTALL_PACKAGES opcional", permisosTexto.contains("REQUEST_INSTALL_PACKAGES"))

    val privacyMd = File(root, "PRIVACY_POLICY.md").readText()
    assertFalse(
      "PRIVACY_POLICY.md no debe declarar erróneamente Lista de Aplicaciones (QUERY_ALL_PACKAGES)",
      privacyMd.contains("**Lista de Aplicaciones (`QUERY_ALL_PACKAGES`)**"),
    )
    assertTrue("PRIVACY_POLICY.md debe documentar <queries> sin QUERY_ALL_PACKAGES", privacyMd.contains("sin `QUERY_ALL_PACKAGES`"))
    assertTrue("PRIVACY_POLICY.md debe documentar PickVisualMedia", privacyMd.contains("PickVisualMedia"))

    // 4. Catálogo gradle/libs.versions.toml verificado para SDK 37 + Detekt
    val libsToml = File(root, "gradle/libs.versions.toml").readText()
    assertTrue(libsToml.contains("androidGradlePlugin = \"9.1.1\""))
    assertTrue(libsToml.contains("kotlin = \"2.3.20\""))
    assertTrue(libsToml.contains("detekt = \"2.0.0-alpha.8\""))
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
