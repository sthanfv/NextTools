package com.nexttools.app

import com.nexttools.app.core.legal.AppLegalAndVersionCatalog
import com.nexttools.app.core.legal.WhatsNewChangelogCatalog
import com.nexttools.app.data.network.LocalNetworkPermissionPolicy
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Suite de cumplimiento oficial para Android 17 (API 37 / `compileSdk = 37` y `targetSdk = 37`):
 * - Política de permiso en tiempo de ejecución `ACCESS_LOCAL_NETWORK` (solo API 37+, jamás en API <= 36),
 *   detección de direcciones de red local (`isLocalNetworkHost`), mensaje rápido ante bloqueo y estrategia `shouldShowRationale`.
 * - Declaraciones del manifiesto (permiso LAN, `resizeableActivity=true`, cero bloqueos `screenOrientation`,
 *   y `network_security_config` sin `usesCleartextTraffic` obsoleto).
 * - Detectores oficiales `StrictMode` de Android 17 (`detectNonSdkApiUsage` y `detectImplicitUriPermissionGrant`).
 * - Endurecimiento de audio en segundo plano (`HardwareActuatorController`: `writeFailed` en los 3 modos y verificación de volumen).
 * - Aislamiento de memoria del Widget (`RemoteViews` sin bitmaps pesados para evitar `IllegalArgumentException` en API 37).
 * - Propagación explícita de `FLAG_GRANT_READ_URI_PERMISSION` + `ClipData` en todos los flujos de compartir `FileProvider`.
 * - Sincronización de textos informativos y legales en la app y en `PRIVACY_POLICY.md` para Android 17.
 * - Cero llamadas prohibidas por endurecimiento de Android 17 (`System.load`, `setContentCaptureEnabled`).
 */
class Android17Sdk37ComplianceTest {

  @Test
  fun politicaPermisoRedLocalExigeRuntimeSoloEnAndroid17OMayor() {
    assertEquals(37, LocalNetworkPermissionPolicy.API_LEVEL_ANDROID_17)
    assertEquals("android.permission.ACCESS_LOCAL_NETWORK", LocalNetworkPermissionPolicy.PERMISSION_ACCESS_LOCAL_NETWORK)

    for (legacyApi in 26..36) {
      assertFalse(
        "En API $legacyApi (< 37) no debe solicitarse ACCESS_LOCAL_NETWORK en tiempo de ejecución",
        LocalNetworkPermissionPolicy.requiresRuntimePermission(legacyApi),
      )
    }

    assertTrue(LocalNetworkPermissionPolicy.requiresRuntimePermission(37))
    assertTrue(LocalNetworkPermissionPolicy.requiresRuntimePermission(38))
    assertTrue(LocalNetworkPermissionPolicy.RATIONALE_MESSAGE_ES.contains("Android 17"))
    assertTrue(LocalNetworkPermissionPolicy.RATIONALE_MESSAGE_ES.contains("Dispositivos cercanos"))
    assertTrue(LocalNetworkPermissionPolicy.DENIED_MESSAGE_ES.contains("red local", ignoreCase = true))
    assertTrue(LocalNetworkPermissionPolicy.BLOCKED_SCAN_MESSAGE_ES.contains("red local", ignoreCase = true))
    assertTrue(LocalNetworkPermissionPolicy.BLOCKED_LOCAL_PROBE_MESSAGE_ES.contains("Dispositivos cercanos"))
  }

  @Test
  fun clasificadorDeDireccionesLocalesProtegeSondasManualesSinBloquearInternetNiLoopback() {
    val localTargets =
      listOf(
        "192.168.1.1",
        "192.168.0.105:8080",
        "10.0.0.1",
        "172.16.5.2",
        "172.31.255.254",
        "169.254.1.1",
        "mirouter.local",
        "https://impresora.local/status",
        "[fe80::1]",
        "fd12:3456::1",
        "fc00::1",
      )
    localTargets.forEach { target ->
      assertTrue("'$target' debe detectarse como dirección de red local en Android 17", LocalNetworkPermissionPolicy.isLocalNetworkHost(target))
    }

    val nonLocalTargets =
      listOf(
        "cloudflare.com",
        "https://1.1.1.1",
        "8.8.8.8",
        "172.15.0.1",
        "172.32.0.1",
        "127.0.0.1",
        "localhost",
        "::1",
        "",
        "   ",
      )
    nonLocalTargets.forEach { target ->
      assertFalse("'$target' NO debe exigir permiso de red local", LocalNetworkPermissionPolicy.isLocalNetworkHost(target))
    }

    val blockedResult = LocalNetworkPermissionPolicy.buildBlockedLocalProbeResult("Latencia", "192.168.1.1")
    assertFalse("El resultado bloqueado debe marcar success=false", blockedResult.success)
    assertEquals(100, blockedResult.packetLossPercent)
    assertTrue("El reporte debe mencionar Red local", blockedResult.reportLog.contains("Red local", ignoreCase = true))
    assertTrue("El reporte debe mencionar Dispositivos cercanos", blockedResult.reportLog.contains("Dispositivos cercanos"))
  }

  @Test
  fun configuracionGradleAlineaCompileSdkYTargetSdk37PreservandoMinSdk26() {
    val appGradle = locateFile("app/build.gradle.kts", "build.gradle.kts")
    assertNotNull("Debe existir app/build.gradle.kts", appGradle)
    val appText = appGradle!!.readText()
    assertTrue("app/build.gradle.kts debe compilar con compileSdk = 37", appText.contains("compileSdk = 37"))
    assertTrue("app/build.gradle.kts debe apuntar a targetSdk = 37", appText.contains("targetSdk = 37"))
    assertTrue("app/build.gradle.kts debe preservar minSdk = 26", appText.contains("minSdk = 26"))

    val baselineGradle = locateFile("baselineprofile/build.gradle.kts", "../baselineprofile/build.gradle.kts")
    assertNotNull("Debe existir baselineprofile/build.gradle.kts", baselineGradle)
    val baselineText = baselineGradle!!.readText()
    assertTrue("baselineprofile debe compilar con compileSdk = 37", baselineText.contains("compileSdk = 37"))
    assertTrue("baselineprofile debe apuntar a targetSdk = 37", baselineText.contains("targetSdk = 37"))
  }

  @Test
  fun manifiestoCumplePermisoLanRedSeguraYPantallasGrandesSinOptOutsAndroid17() {
    val manifestFile = locateFile("app/src/main/AndroidManifest.xml", "src/main/AndroidManifest.xml")
    assertNotNull("Debe existir AndroidManifest.xml", manifestFile)
    val xml = manifestFile!!.readText()

    assertTrue(
      "AndroidManifest.xml debe declarar android.permission.ACCESS_LOCAL_NETWORK para targetSdk 37",
      xml.contains("android.permission.ACCESS_LOCAL_NETWORK"),
    )
    assertTrue(
      "MainActivity debe declarar resizeableActivity=\"true\" para ventanas flexibles Android 17",
      xml.contains("android:resizeableActivity=\"true\""),
    )
    assertTrue(
      "El manifiesto debe usar networkSecurityConfig en lugar del atributo obsoleto usesCleartextTraffic",
      xml.contains("android:networkSecurityConfig=\"@xml/network_security_config\""),
    )
    assertFalse(
      "No debe declararse android:usesCleartextTraffic (obsoleto en la hoja de ruta Android 17)",
      xml.contains("android:usesCleartextTraffic="),
    )
    assertFalse(
      "No deben existir bloqueos de orientación (screenOrientation) ignorados en pantallas grandes API 37",
      xml.contains("android:screenOrientation="),
    )
    assertFalse(
      "No debe existir resizeableActivity=\"false\" incompatible con Android 17",
      xml.contains("android:resizeableActivity=\"false\""),
    )
  }

  @Test
  fun strictModeAudioEnSegundoPlanoYFlujoPermisosCumplenGuiasOficialesAndroid17() {
    val appFile = locateMainKotlin("NextToolsApplication.kt")
    val appText = appFile.readText()
    assertTrue("NextToolsApplication debe activar detectNonSdkApiUsage() en debug", appText.contains("detectNonSdkApiUsage()"))
    assertTrue(
      "NextToolsApplication debe activar detectImplicitUriPermissionGrant() en API 37+",
      appText.contains("detectImplicitUriPermissionGrant()"),
    )

    val actuatorText = locateMainKotlin("data/governance/HardwareActuatorController.kt").readText()
    assertTrue(
      "HardwareActuatorController debe verificar el volumen real tras setStreamVolume (bg-audio Android 17)",
      actuatorText.contains("am.getStreamVolume(AudioManager.STREAM_MUSIC)"),
    )
    assertEquals(
      "Los 3 modos de reproducción PCM deben propagar writeFailed si AudioTrack.write() falla",
      3,
      Regex("var writeFailed = false").findAll(actuatorText).count(),
    )

    val lanTabText = locateMainKotlin("ui/screens/NetworkLanTab.kt").readText()
    assertTrue(
      "NetworkLanTab debe consultar shouldShowRationale siguiendo la guía oficial de permisos de Android 17",
      lanTabText.contains("shouldShowRationale"),
    )

    val netVmText = locateMainKotlin("ui/viewmodel/NetworkDiagnosticsViewModel.kt").readText()
    assertTrue(
      "NetworkDiagnosticsViewModel debe proteger sondas manuales hacia IPs locales sin ACCESS_LOCAL_NETWORK",
      netVmText.contains("blockIfMissingLocalNetworkForHost"),
    )
  }

  @Test
  fun textosInformativosYLegalesReflejanCambiosDeAndroid17() {
    val privacyJoined = AppLegalAndVersionCatalog.privacyPolicySections.joinToString("\n") { "${it.title} ${it.body}" }
    assertTrue("La Política de Privacidad en la app debe explicar ACCESS_LOCAL_NETWORK", privacyJoined.contains("ACCESS_LOCAL_NETWORK"))

    val permsJoined = AppLegalAndVersionCatalog.permissionsTransparencySections.joinToString("\n") { "${it.title} ${it.body}" }
    assertTrue("Transparencia de Permisos debe incluir sección Red Local (Android 17+)", permsJoined.contains("Red Local (Android 17+)"))
    assertTrue("Transparencia de Permisos debe mencionar Dispositivos cercanos", permsJoined.contains("Dispositivos cercanos"))

    val currentWhatsNew = WhatsNewChangelogCatalog.resolveForVersion(39)
    assertTrue("El titular v2.9.8 (39) debe reflejar Android 17 (API 37)", currentWhatsNew.headline.contains("Android 17"))
    assertTrue(
      "Las novedades v2.9.8 deben destacar el permiso Red local",
      currentWhatsNew.highlights.any { it.detail.contains("Red local", ignoreCase = true) },
    )

    val restrictedGuide = locateMainKotlin("ui/components/RestrictedPermissionGuideCard.kt").readText()
    assertFalse("RestrictedPermissionGuideCard no debe quedar anclada en 'Android 13–16'", restrictedGuide.contains("Android 13–16"))
    assertTrue("RestrictedPermissionGuideCard debe mencionar Android 13–17", restrictedGuide.contains("Android 13–17"))

    val audioOverlay = locateMainKotlin("ui/components/HardwareCheckAudioOverlay.kt").readText()
    assertTrue("HardwareCheckAudioOverlay debe avisar de mantener la app en primer plano en Android 17", audioOverlay.contains("primer plano"))

    val sensorsTab =
      locateMainKotlin("ui/screens/SensorsTabsContent.kt").readText() +
        "\n" +
        locateMainKotlin("ui/screens/SensorsUtilitiesCalmSection.kt").readText()
    assertTrue("Utilidades debe avisar de pausa de audio en segundo plano en Android 17", sensorsTab.contains("Android 17"))

    val privacyMd = locateFile("PRIVACY_POLICY.md", "../PRIVACY_POLICY.md")
    assertNotNull("Debe existir PRIVACY_POLICY.md", privacyMd)
    assertTrue("PRIVACY_POLICY.md debe documentar ACCESS_LOCAL_NETWORK", privacyMd!!.readText().contains("ACCESS_LOCAL_NETWORK"))
  }

  @Test
  fun widgetRemoteViewsNoIncluyeBitmapsPesadosYProtegeActualizacion() {
    val layoutFile = locateFile("app/src/main/res/layout/widget_nexttools.xml", "src/main/res/layout/widget_nexttools.xml")
    assertNotNull("Debe existir widget_nexttools.xml", layoutFile)
    val layoutXml = layoutFile!!.readText()
    assertFalse(
      "El layout del widget debe mantenerse ultraligero sin ImageView con bitmaps para el límite estricto RemoteViews de API 37",
      layoutXml.contains("<ImageView"),
    )

    val providerCode = locateMainKotlin("widget/NextToolsWidgetProvider.kt").readText()
    assertTrue(
      "NextToolsWidgetProvider debe encapsular updateAppWidget con runCatching",
      providerCode.contains("runCatching { appWidgetManager.updateAppWidget("),
    )
  }

  @Test
  fun flujosDeCompartirFileProviderDeclaranFlagGrantReadUriPermissionYClipData() {
    val shareSources =
      listOf(
        "ui/components/PdfPrivacyToolboxCard.kt",
        "ui/components/QrGeneratorCard.kt",
        "ui/components/PhotoExifPrivacyCard.kt",
        "core/notification/SystemNotificationHelper.kt",
      )
    shareSources.forEach { relPath ->
      val text = locateMainKotlin(relPath).readText()
      assertTrue(
        "$relPath debe incluir Intent.FLAG_GRANT_READ_URI_PERMISSION explícito (requisito Android 17)",
        text.contains("FLAG_GRANT_READ_URI_PERMISSION"),
      )
      assertTrue(
        "$relPath debe adjuntar ClipData.newRawUri al compartir URIs por ACTION_SEND",
        text.contains("ClipData.newRawUri("),
      )
    }
  }

  @Test
  fun codigoFuenteLibreDePatronesBloqueadosPorEndurecimientoAndroid17() {
    val mainDir = locateFile("app/src/main/kotlin", "src/main/kotlin")
    assertNotNull("Debe existir directorio fuente principal", mainDir)
    val violations = mutableListOf<String>()
    mainDir!!.walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { file ->
      val text = file.readText()
      if (text.contains("System.load(")) {
        violations += "${file.name}: usa System.load() (carga dinámica nativa endurecida en API 37)"
      }
      if (text.contains("setContentCaptureEnabled(")) {
        violations += "${file.name}: usa setContentCaptureEnabled() (obsoleto/no-op en API 37; usar FLAG_SECURE)"
      }
    }
    assertTrue("Se detectaron patrones incompatibles con Android 17: $violations", violations.isEmpty())
  }

  private fun locateMainKotlin(relPath: String): File {
    val file = locateFile("app/src/main/kotlin/com/nexttools/app/$relPath", "src/main/kotlin/com/nexttools/app/$relPath")
    assertNotNull("Debe existir $relPath", file)
    return file!!
  }

  private fun locateFile(vararg candidates: String): File? =
    candidates.map { File(it) }.firstOrNull { it.exists() }
}
