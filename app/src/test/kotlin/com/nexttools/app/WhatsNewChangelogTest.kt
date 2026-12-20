package com.nexttools.app

import com.nexttools.app.core.legal.WhatsNewCategory
import com.nexttools.app.core.legal.WhatsNewChangelogCatalog
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pruebas unitarias JVM del changelog integrado e índice de funciones (v2.9.8 / Compilación 38).
 */
class WhatsNewChangelogTest {

  @Test
  fun muestraNovedadesSoloCuandoVersionActualEsMayorALaVista() {
    assertTrue(WhatsNewChangelogCatalog.shouldShowWhatsNew(lastSeenVersionCode = 0, currentVersionCode = 38))
    assertTrue(WhatsNewChangelogCatalog.shouldShowWhatsNew(lastSeenVersionCode = 37, currentVersionCode = 38))
    assertTrue(WhatsNewChangelogCatalog.shouldShowWhatsNew(lastSeenVersionCode = 31, currentVersionCode = 32))
    assertFalse(WhatsNewChangelogCatalog.shouldShowWhatsNew(lastSeenVersionCode = 38, currentVersionCode = 38))
    assertFalse(WhatsNewChangelogCatalog.shouldShowWhatsNew(lastSeenVersionCode = 39, currentVersionCode = 38))
    assertFalse(WhatsNewChangelogCatalog.shouldShowWhatsNew(lastSeenVersionCode = 0, currentVersionCode = 0))
  }

  @Test
  fun resuelveEntradaExactaConFallbackALaMasReciente() {
    val v298 = WhatsNewChangelogCatalog.resolveForVersion(38)
    assertEquals("2.9.8", v298.versionName)
    assertTrue(v298.highlights.size >= 5)

    val v293 = WhatsNewChangelogCatalog.resolveForVersion(32)
    assertEquals("2.9.3", v293.versionName)
    assertTrue(v293.highlights.isNotEmpty())

    val v292 = WhatsNewChangelogCatalog.resolveForVersion(31)
    assertEquals("2.9.2", v292.versionName)

    val fallback = WhatsNewChangelogCatalog.resolveForVersion(999)
    assertEquals(WhatsNewChangelogCatalog.ENTRIES.first().versionCode, fallback.versionCode)
  }

  @Test
  fun entriesSinceAgrupaVersionesSaltadasYRespaldaInstalacionNuevaOReapertura() {
    // Instalación nueva: solo versión actual
    val fresh = WhatsNewChangelogCatalog.entriesSince(lastSeenVersionCode = 0, currentVersionCode = 38)
    assertEquals(listOf(38), fresh.map { it.versionCode })

    // Reapertura manual: solo versión actual
    val reopened = WhatsNewChangelogCatalog.entriesSince(lastSeenVersionCode = 38, currentVersionCode = 38)
    assertEquals(listOf(38), reopened.map { it.versionCode })

    // Salto desde compilación 37 local del usuario a 38 unificada
    val fromLocal37 = WhatsNewChangelogCatalog.entriesSince(lastSeenVersionCode = 37, currentVersionCode = 38)
    assertEquals(listOf(38), fromLocal37.map { it.versionCode })

    // Salto multi-versión desde 34 hasta 38: devuelve 38, 36, 35 en orden descendente
    val missed = WhatsNewChangelogCatalog.entriesSince(lastSeenVersionCode = 34, currentVersionCode = 38)
    assertEquals(listOf(38, 36, 35), missed.map { it.versionCode })
  }

  @Test
  fun todasLasEntradasTienenTituloElementosYCategoriaValida() {
    assertTrue(WhatsNewChangelogCatalog.ENTRIES.isNotEmpty())
    val allowedCategories = WhatsNewCategory.entries.toSet()
    WhatsNewChangelogCatalog.ENTRIES.forEach { entry ->
      assertTrue(entry.versionCode > 0)
      assertTrue(entry.versionName.isNotBlank())
      assertTrue(entry.headline.isNotBlank())
      assertTrue(entry.highlights.isNotEmpty())
      entry.highlights.forEach { item ->
        assertTrue(item.badge.isNotBlank())
        assertTrue(item.title.isNotBlank())
        assertTrue(item.detail.isNotBlank())
        assertTrue(item.category in allowedCategories)
      }
    }
  }

  @Test
  fun cableadoDialogoTresPestanasYAccesoPermanenteEstaConectado() {
    val root = locateProjectRoot()
    val dialog = File(root, "app/src/main/kotlin/com/nexttools/app/ui/components/WhatsNewChangelogDialog.kt").readText()
    val tabs = File(root, "app/src/main/kotlin/com/nexttools/app/ui/components/WhatsNewTabsContent.kt").readText()
    val about = File(root, "app/src/main/kotlin/com/nexttools/app/ui/components/AboutAndLegalSection.kt").readText()
    val main = File(root, "app/src/main/kotlin/com/nexttools/app/MainActivity.kt").readText()

    assertTrue(dialog.contains("GlassSegmentedControl("))
    assertTrue(dialog.contains("WhatsNewHighlightsTabContent("))
    assertTrue(dialog.contains("WhatsNewFeaturesIndexTabContent("))
    assertTrue(dialog.contains("WhatsNewHistoryTabContent("))
    assertFalse("No debe usar RoundedCornerShape directo", dialog.contains("RoundedCornerShape("))
    assertFalse("No debe usar RoundedCornerShape directo", tabs.contains("RoundedCornerShape("))
    assertTrue("Índice debe reutilizar QuickToolSearchCatalog", tabs.contains("QuickToolSearchCatalog.items"))
    assertTrue("Acerca de debe ofrecer reapertura permanente", about.contains("Novedades e índice de funciones"))
    assertTrue("MainActivity debe usar entriesSince", main.contains("WhatsNewChangelogCatalog.entriesSince("))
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
