package com.nexttools.app

import com.nexttools.app.core.legal.WhatsNewChangelogCatalog
import com.nexttools.app.core.privilege.PowerRootGuard
import com.nexttools.app.domain.model.PrivilegeBridgeState
import com.nexttools.app.ui.components.PrivilegeVisualPolicy
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pruebas unitarias de regresión del Parche 3.1.3 (Compilación 43):
 * valida Root directo activo por defecto, exclusión estricta para Google Play,
 * detección ampliada de Magisk y redacción 100 % clara sin tecnicismos en Novedades y Permisos.
 */
class Patch313RootAndClarityAuditTest {

  private fun projectRoot(): File {
    var dir = File(System.getProperty("user.dir") ?: ".").absoluteFile
    repeat(4) {
      if (File(dir, "app/build.gradle.kts").exists()) return dir
      dir = dir.parentFile ?: return dir
    }
    return File(".").absoluteFile
  }

  @Test
  fun rootDirectoActivoPorDefectoYExcluidoEnPlayStoreStrict() {
    val root = projectRoot()
    val gradle = File(root, "app/build.gradle.kts").readText()
    assertTrue("app/build.gradle.kts debe fijar versionCode = 50", gradle.contains("versionCode = 50"))
    assertTrue("app/build.gradle.kts debe fijar versionName = \"3.1.10\"", gradle.contains("versionName = \"3.1.10\""))
    assertTrue("playStoreStrict debe apagar enablePowerRoot", gradle.contains("playStoreStrict -> false"))
    assertTrue("Por defecto enablePowerRoot debe ser true", gradle.contains("else -> true"))

    val helpers =
      File(root, "app/src/power/kotlin/com/nexttools/app/data/privilege/RootPowerBackendHelpers.kt").readText()
    assertTrue("Debe detectar ruta moderna de Magisk /debug_ramdisk/su", helpers.contains("\"/debug_ramdisk/su\""))
    assertTrue("Debe detectar ruta adicional /product/bin/su", helpers.contains("\"/product/bin/su\""))

    val fastlane43 = File(root, "fastlane/metadata/android/es-ES/changelogs/43.txt").readText().trim()
    assertTrue("Fastlane 43.txt debe tener <= 500 caracteres", fastlane43.length in 50..500)
  }

  @Test
  fun catalogoNovedadesCompletoEstaLibreDeTecnicismosDeIngenieria() {
    val forbiddenJargon =
      listOf(
        "FLAG_SECURE",
        "ON_PAUSE",
        "anti-SSRF",
        "NAT64",
        "Teredo",
        "StatFs",
        "RUN_ANY_IN_BACKGROUND",
        "JobScheduler",
        "PackageInstaller.Session",
        "fsync",
        "X.509",
        "REQUEST_INSTALL_PACKAGES",
        "-PplayStoreStrict",
        "uid 0",
        "uid 2000",
        "content://",
        "InboxStyle",
        "Live Updates API",
        "NonObservableLocale",
        "LocalWindowInfo",
        "Swappy",
        "rollback",
        "MIME",
        "D2D",
        "SAF",
      )

    val latest = WhatsNewChangelogCatalog.ENTRIES.first()
    assertEquals(50, latest.versionCode)
    assertEquals("3.1.10", latest.versionName)

    WhatsNewChangelogCatalog.ENTRIES.forEach { entry ->
      val fullText =
        buildString {
          append(entry.headline).append(' ')
          entry.highlights.forEach { h ->
            append(h.badge).append(' ').append(h.title).append(' ').append(h.detail).append(' ')
          }
        }
      forbiddenJargon.forEach { term ->
        assertFalse(
          "La entrada ${entry.versionName} (${entry.versionCode}) no debe contener tecnicismo '$term'",
          fullText.contains(term, ignoreCase = false),
        )
      }
    }
  }

  @Test
  fun centroDePermisosYTarjetaRootUsanLenguajeCotidianoClaro() {
    val root = projectRoot()
    val privCards = File(root, "app/src/main/kotlin/com/nexttools/app/ui/screens/HardwarePrivilegeCards.kt").readText()
    val rootCard = File(root, "app/src/main/kotlin/com/nexttools/app/ui/screens/HardwareRootControlCard.kt").readText()

    assertFalse("HardwarePrivilegeCards no debe mostrar 'UID de Root'", privCards.contains("UID de Root"))
    assertFalse("HardwarePrivilegeCards no debe mostrar 'Verificar UID ahora'", privCards.contains("Verificar UID ahora"))
    assertFalse("HardwarePrivilegeCards no debe mostrar 'Entorno su visible'", privCards.contains("Entorno su visible"))
    assertTrue("HardwarePrivilegeCards debe mostrar sección clara de detalle", privCards.contains("Detalle del nivel de acceso"))

    assertFalse("HardwareRootControlCard no debe mostrar 'binario su visible'", rootCard.contains("binario su visible"))
    assertFalse("HardwareRootControlCard no debe mostrar 'uid 0'", rootCard.contains("uid 0"))

    assertFalse(
      "PowerRootGuard.STANDARD_EDITION_ROOT_NOTE no debe incluir jerga uid 0",
      PowerRootGuard.STANDARD_EDITION_ROOT_NOTE.contains("uid 0"),
    )

    val normalWithRoot = PrivilegeVisualPolicy.resolve(PrivilegeBridgeState(rootBuildEnabled = true))
    assertEquals("Básico", normalWithRoot.badgeTag)
    assertTrue("El banner básico debe mencionar Magisk/Root cuando está disponible", normalWithRoot.bannerDetail.contains("Magisk"))
  }
}
