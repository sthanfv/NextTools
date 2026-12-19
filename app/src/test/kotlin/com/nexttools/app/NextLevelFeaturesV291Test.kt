package com.nexttools.app

import com.nexttools.app.core.share.IncomingShareIntentResolver
import com.nexttools.app.core.share.IncomingShareTarget
import com.nexttools.app.data.security.AppSecurityScannerRepository
import com.nexttools.app.domain.model.LocalFirewallState
import com.nexttools.app.domain.model.PrivilegeBridgeState
import com.nexttools.app.domain.model.SecurityRiskLevel
import com.nexttools.app.ui.NextToolsViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pruebas unitarias JVM para las mejoras de integración nativa y seguridad de v2.9.1 (Compilación 30):
 * - Hoja de compartir nativa (`ACTION_SEND` / `ACTION_VIEW`).
 * - Reglas anti-stalkerware / perfil espía en `AppSecurityScannerRepository`.
 * - Contador en memoria de paquetes bloqueados en `LocalFirewallState`.
 */
class NextLevelFeaturesV291Test {

  @Test
  fun resolutorShareSheetEnrutaTiposSoportadosYRechazaDesconocidos() {
    val photo = IncomingShareIntentResolver.resolve(IncomingShareIntentResolver.ACTION_SEND, "image/jpeg")
    assertEquals(IncomingShareTarget.PHOTO_EXIF, photo?.target)

    val pdfView = IncomingShareIntentResolver.resolve(IncomingShareIntentResolver.ACTION_VIEW, "application/pdf")
    assertEquals(IncomingShareTarget.PDF_TOOLBOX, pdfView?.target)

    val vaultNx2 =
      IncomingShareIntentResolver.resolve(
        action = IncomingShareIntentResolver.ACTION_SEND,
        mimeType = "text/plain",
        sharedText = "NX2:payload-cifrado",
      )
    assertEquals(IncomingShareTarget.VAULT_OPEN_MESSAGE, vaultNx2?.target)

    val vaultNt1 =
      IncomingShareIntentResolver.resolve(
        action = IncomingShareIntentResolver.ACTION_SEND,
        mimeType = "text/plain",
        sharedText = "NT1:legacy-payload",
      )
    assertEquals(IncomingShareTarget.VAULT_OPEN_MESSAGE, vaultNt1?.target)

    val urlShare =
      IncomingShareIntentResolver.resolve(
        action = IncomingShareIntentResolver.ACTION_SEND,
        mimeType = "text/plain",
        sharedText = "https://example.org",
      )
    assertEquals(IncomingShareTarget.QR_TEXT_REVIEW, urlShare?.target)

    assertNull(IncomingShareIntentResolver.resolve("android.intent.action.MAIN", "image/png"))
    assertNull(IncomingShareIntentResolver.resolve(IncomingShareIntentResolver.ACTION_SEND, "application/octet-stream"))
  }

  @Test
  fun rutasDeCompartirEstanRegistradasEnListaBlancaDeViewModel() {
    val expectedRoutes =
      listOf(
        NextToolsViewModel.ROUTE_SHARE_PHOTO,
        NextToolsViewModel.ROUTE_SHARE_PDF,
        NextToolsViewModel.ROUTE_SHARE_VAULT,
        NextToolsViewModel.ROUTE_SHARE_QR,
      )
    expectedRoutes.forEach { route ->
      assertTrue(
        "La ruta $route debe estar permitida en NextToolsViewModel.ALLOWED_LAUNCH_SHORTCUTS",
        route in NextToolsViewModel.ALLOWED_LAUNCH_SHORTCUTS,
      )
    }
  }

  @Test
  fun escudoApkDetectaPerfilRastreadorSinFalsosPositivosEnAppsNormales() {
    val stalkerware =
      AppSecurityScannerRepository.evaluateRiskProfile(
        isSystemApp = false,
        isSideloaded = true,
        isDebugSigned = false,
        dangerousPerms =
          listOf(
            "Leer SMS / códigos OTP",
            "Historial de llamadas",
            "Ubicación en segundo plano",
          ),
        trackers = emptyList(),
        sha256 = "",
        targetSdk = 34,
      )
    assertEquals(SecurityRiskLevel.ALTO, stalkerware.level)
    assertTrue(stalkerware.reasons.any { it.contains("rastreador/espía") })

    val sideloadMicBg =
      AppSecurityScannerRepository.evaluateRiskProfile(
        isSystemApp = false,
        isSideloaded = true,
        isDebugSigned = false,
        dangerousPerms = listOf("Micrófono", "Ubicación en segundo plano"),
        trackers = emptyList(),
        sha256 = "",
        targetSdk = 34,
      )
    assertEquals(SecurityRiskLevel.ALTO, sideloadMicBg.level)
    assertTrue(sideloadMicBg.reasons.any { it.contains("micrófono y ubicación") })

    val normalPlayApp =
      AppSecurityScannerRepository.evaluateRiskProfile(
        isSystemApp = false,
        isSideloaded = false,
        isDebugSigned = false,
        dangerousPerms = listOf("Micrófono"),
        trackers = listOf("Firebase"),
        sha256 = "",
        targetSdk = 35,
      )
    assertEquals(SecurityRiskLevel.SEGURO, normalPlayApp.level)
    assertTrue(normalPlayApp.reasons.isEmpty())
  }

  @Test
  fun estadoCortafuegosIncluyeContadorDePaquetesBloqueados() {
    val initial = LocalFirewallState()
    assertEquals(0L, initial.blockedPacketsCount)

    val active = initial.copy(isActive = true, blockedPacketsCount = 42L)
    assertNotNull(active)
    assertEquals(42L, active.blockedPacketsCount)
  }

  @Test
  fun resumenDeUidEnTiempoDeEjecucionDistingueEstandarShizukuYRoot() {
    val standard =
      PrivilegeBridgeState(
        rootBuildEnabled = false,
        appProcessUid = 10243,
        shizukuUid = 2000,
      )
    assertEquals(
      "App: uid 10243 • Shizuku: uid 2000 (ADB) • Root: excluido (Estándar)",
      standard.runtimeUidSummary(),
    )

    val powerRoot =
      PrivilegeBridgeState(
        rootBuildEnabled = true,
        rootGranted = true,
        appProcessUid = 10243,
        shizukuUid = 0,
        rootProbeUid = 0,
      )
    assertEquals(
      "App: uid 10243 • Shizuku: uid 0 (Root) • Root: uid 0",
      powerRoot.runtimeUidSummary(),
    )
  }
}
