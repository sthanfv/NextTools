package com.nexttools.app

import com.nexttools.app.core.legal.WhatsNewCategory
import com.nexttools.app.core.legal.WhatsNewChangelogCatalog
import com.nexttools.app.ui.components.CircularRevealOrigin
import com.nexttools.app.ui.components.CircularRevealPolicy
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pruebas unitarias JVM del changelog integrado e índice de funciones (v3.1.3 / Compilación 43).
 */
class WhatsNewChangelogTest {

  @Test
  fun muestraNovedadesSoloCuandoVersionActualEsMayorALaVista() {
    assertTrue(WhatsNewChangelogCatalog.shouldShowWhatsNew(lastSeenVersionCode = 0, currentVersionCode = 43))
    assertTrue(WhatsNewChangelogCatalog.shouldShowWhatsNew(lastSeenVersionCode = 42, currentVersionCode = 43))
    assertTrue(WhatsNewChangelogCatalog.shouldShowWhatsNew(lastSeenVersionCode = 41, currentVersionCode = 42))
    assertTrue(WhatsNewChangelogCatalog.shouldShowWhatsNew(lastSeenVersionCode = 40, currentVersionCode = 41))
    assertTrue(WhatsNewChangelogCatalog.shouldShowWhatsNew(lastSeenVersionCode = 39, currentVersionCode = 40))
    assertTrue(WhatsNewChangelogCatalog.shouldShowWhatsNew(lastSeenVersionCode = 38, currentVersionCode = 39))
    assertTrue(WhatsNewChangelogCatalog.shouldShowWhatsNew(lastSeenVersionCode = 31, currentVersionCode = 32))
    assertFalse(WhatsNewChangelogCatalog.shouldShowWhatsNew(lastSeenVersionCode = 50, currentVersionCode = 50))
    assertFalse(WhatsNewChangelogCatalog.shouldShowWhatsNew(lastSeenVersionCode = 51, currentVersionCode = 50))
    assertFalse(WhatsNewChangelogCatalog.shouldShowWhatsNew(lastSeenVersionCode = 0, currentVersionCode = 0))
  }

  @Test
  fun resuelveEntradaExactaConFallbackALaMasReciente() {
    val comp50 = WhatsNewChangelogCatalog.resolveForVersion(50)
    assertEquals("3.1.10", comp50.versionName)
    assertTrue(comp50.highlights.size >= 4)

    val comp49 = WhatsNewChangelogCatalog.resolveForVersion(49)
    assertEquals("3.1.9", comp49.versionName)
    assertTrue(comp49.highlights.size >= 4)

    val comp48 = WhatsNewChangelogCatalog.resolveForVersion(48)
    assertEquals("3.1.8", comp48.versionName)
    assertTrue(comp48.highlights.isNotEmpty())

    val comp47 = WhatsNewChangelogCatalog.resolveForVersion(47)
    assertEquals("3.1.7", comp47.versionName)
    assertTrue(comp47.highlights.isNotEmpty())

    val comp46 = WhatsNewChangelogCatalog.resolveForVersion(46)
    assertEquals("3.1.6", comp46.versionName)
    assertTrue(comp46.highlights.size >= 3)

    val comp45 = WhatsNewChangelogCatalog.resolveForVersion(45)
    assertEquals("3.1.5", comp45.versionName)
    assertTrue(comp45.highlights.size >= 4)

    val comp44 = WhatsNewChangelogCatalog.resolveForVersion(44)
    assertEquals("3.1.4", comp44.versionName)
    assertTrue(comp44.highlights.size >= 3)

    val comp43 = WhatsNewChangelogCatalog.resolveForVersion(43)
    assertEquals("3.1.3", comp43.versionName)
    assertTrue(comp43.highlights.size >= 4)

    val comp42 = WhatsNewChangelogCatalog.resolveForVersion(42)
    assertEquals("3.1.2", comp42.versionName)
    assertTrue(comp42.highlights.size >= 4)

    val comp41 = WhatsNewChangelogCatalog.resolveForVersion(41)
    assertEquals("3.1.1", comp41.versionName)
    assertTrue(comp41.highlights.size >= 4)

    val comp40 = WhatsNewChangelogCatalog.resolveForVersion(40)
    assertEquals("3.0.0", comp40.versionName)
    assertTrue(comp40.highlights.size >= 4)

    val comp39 = WhatsNewChangelogCatalog.resolveForVersion(39)
    assertEquals("2.9.8", comp39.versionName)
    assertTrue(comp39.highlights.size >= 4)

    val comp38 = WhatsNewChangelogCatalog.resolveForVersion(38)
    assertEquals("2.9.8", comp38.versionName)
    assertTrue(comp38.highlights.size >= 4)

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
    // Instalación nueva: solo compilación actual
    val fresh = WhatsNewChangelogCatalog.entriesSince(lastSeenVersionCode = 0, currentVersionCode = 43)
    assertEquals(listOf(43), fresh.map { it.versionCode })

    // Reapertura manual: solo compilación actual
    val reopened = WhatsNewChangelogCatalog.entriesSince(lastSeenVersionCode = 43, currentVersionCode = 43)
    assertEquals(listOf(43), reopened.map { it.versionCode })

    // Actualización desde compilación 42 instalada a compilación 43 (v3.1.3)
    val fromComp42 = WhatsNewChangelogCatalog.entriesSince(lastSeenVersionCode = 42, currentVersionCode = 43)
    assertEquals(listOf(43), fromComp42.map { it.versionCode })

    // Salto multi-versión desde 34 hasta 43: devuelve 43, 42, 41, 40, 39, 38, 36, 35 en orden descendente
    val missed = WhatsNewChangelogCatalog.entriesSince(lastSeenVersionCode = 34, currentVersionCode = 43)
    assertEquals(listOf(43, 42, 41, 40, 39, 38, 36, 35), missed.map { it.versionCode })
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
  fun politicaDeReveladoCircularCalculaOrigenRadioYHaloConPrecision() {
    val first = CircularRevealPolicy.resolveTabOrigin(tabIndex = 0, tabCount = 3)
    val middle = CircularRevealPolicy.resolveTabOrigin(tabIndex = 1, tabCount = 3)
    val last = CircularRevealPolicy.resolveTabOrigin(tabIndex = 2, tabCount = 3, yFraction = 1f)
    assertEquals(1f / 6f, first.xFraction, 0.001f)
    assertEquals(0.5f, middle.xFraction, 0.001f)
    assertEquals(5f / 6f, last.xFraction, 0.001f)
    assertEquals(1f, last.yFraction, 0.001f)

    // Protección ante índices y conteos fuera de rango
    val clamped = CircularRevealPolicy.resolveTabOrigin(tabIndex = 99, tabCount = 0, yFraction = 2f)
    assertEquals(0.5f, clamped.xFraction, 0.001f)
    assertEquals(1f, clamped.yFraction, 0.001f)

    // Triángulo 3-4-5 desde esquina superior izquierda: radio máximo exacto = 500 px
    val cornerOrigin = CircularRevealOrigin(xFraction = 0f, yFraction = 0f)
    assertEquals(500f, CircularRevealPolicy.computeMaxRadius(300f, 400f, cornerOrigin), 0.01f)
    assertEquals(0f, CircularRevealPolicy.computeMaxRadius(0f, 400f, cornerOrigin), 0.001f)
    assertEquals(0f, CircularRevealPolicy.resolveRadius(300f, 400f, cornerOrigin, 0f), 0.001f)
    assertEquals(250f, CircularRevealPolicy.resolveRadius(300f, 400f, cornerOrigin, 0.5f), 0.01f)
    assertEquals(500f, CircularRevealPolicy.resolveRadius(300f, 400f, cornerOrigin, 1f), 0.01f)

    // Halo de borde apagado en los extremos y visible a mitad de la onda
    assertEquals(0f, CircularRevealPolicy.resolveWaveRingAlpha(0f), 0.001f)
    assertEquals(0f, CircularRevealPolicy.resolveWaveRingAlpha(1f), 0.001f)
    assertTrue(CircularRevealPolicy.resolveWaveRingAlpha(0.5f) > 0.25f)

    // Cadencia bloqueada a 60 FPS: constantes, cubetas de fotograma y cuantización monotónica
    assertEquals(60, CircularRevealPolicy.TARGET_FPS)
    assertEquals(16_666_666L, CircularRevealPolicy.FRAME_INTERVAL_NS)
    assertEquals(350, CircularRevealPolicy.DEFAULT_DURATION_MS)
    assertEquals(300, CircularRevealPolicy.SECTION_DURATION_MS)
    assertEquals(250, CircularRevealPolicy.SUBTAB_DURATION_MS)
    assertEquals(0, CircularRevealPolicy.resolveFrameBucket60Fps(0L))
    assertEquals(0, CircularRevealPolicy.resolveFrameBucket60Fps(8_333_333L))
    assertEquals(1, CircularRevealPolicy.resolveFrameBucket60Fps(16_666_667L))
    assertEquals(60, CircularRevealPolicy.resolveFrameBucket60Fps(1_000_000_000L))
    assertEquals(0f, CircularRevealPolicy.quantizeProgressTo60Fps(-0.4f, 300), 0.0001f)
    assertEquals(0f, CircularRevealPolicy.quantizeProgressTo60Fps(0f, 300), 0.0001f)
    assertEquals(1f, CircularRevealPolicy.quantizeProgressTo60Fps(1f, 300), 0.0001f)
    assertEquals(1f, CircularRevealPolicy.quantizeProgressTo60Fps(1.8f, 300), 0.0001f)

    // 300 ms a 60 FPS produce exactamente 18 escalones (19 valores distintos en 0..1) y nunca retrocede
    var previous = 0f
    val distinctSteps = mutableSetOf<Float>()
    for (i in 0..360) {
      val q = CircularRevealPolicy.quantizeProgressTo60Fps(i / 360f, durationMs = 300)
      assertTrue("La cuantización a 60 FPS debe ser monotónica", q >= previous)
      previous = q
      distinctSteps.add(q)
    }
    assertEquals(19, distinctSteps.size)
  }

  @Test
  fun cableadoDialogoTresPestanasYAccesoPermanenteEstaConectado() {
    val root = locateProjectRoot()
    val reveal = File(root, "app/src/main/kotlin/com/nexttools/app/ui/components/CircularRevealContainer.kt").readText()
    val dialog = File(root, "app/src/main/kotlin/com/nexttools/app/ui/components/WhatsNewChangelogDialog.kt").readText()
    val tabs = File(root, "app/src/main/kotlin/com/nexttools/app/ui/components/WhatsNewTabsContent.kt").readText()
    val history = File(root, "app/src/main/kotlin/com/nexttools/app/ui/components/WhatsNewHistoryTab.kt").readText()
    val about = File(root, "app/src/main/kotlin/com/nexttools/app/ui/components/AboutAndLegalSection.kt").readText()
    val main = File(root, "app/src/main/kotlin/com/nexttools/app/MainActivity.kt").readText()

    assertTrue(dialog.contains("GlassSegmentedControl("))
    assertTrue(dialog.contains("WhatsNewHighlightsTabContent("))
    assertTrue(dialog.contains("WhatsNewFeaturesIndexTabContent("))
    assertTrue(dialog.contains("WhatsNewHistoryTabContent("))
    assertTrue("El diálogo debe usar CircularRevealContainer", dialog.contains("CircularRevealContainer("))
    assertTrue("El diálogo debe calcular el origen táctil por pestaña", dialog.contains("CircularRevealPolicy.resolveTabOrigin("))
    assertTrue(
      "Abrir herramientas desde Funciones debe registrarlas en recientes",
      dialog.contains("QuickToolUsageStore.recordRecentAccess("),
    )
    assertTrue("El índice de funciones debe filtrar secciones con revelado circular", tabs.contains("CircularRevealContainer("))
    assertTrue("El índice de funciones debe usar TactileFilterChip", tabs.contains("TactileFilterChip("))
    assertTrue("El historial debe desplegar tarjetas con CircularRevealSection", history.contains("CircularRevealSection("))
    assertTrue("El recorte circular debe usar drawWithContent sin recomponer", reveal.contains("drawWithContent"))
    assertTrue("El revelado circular debe bloquear fotogramas con withFrameNanos", reveal.contains("withFrameNanos"))
    assertTrue("El recorte circular debe cuantizar a 60 FPS", reveal.contains("quantizeProgressTo60Fps("))
    assertFalse("No debe usar RoundedCornerShape directo", reveal.contains("RoundedCornerShape("))
    assertFalse("No debe usar RoundedCornerShape directo", dialog.contains("RoundedCornerShape("))
    assertFalse("No debe usar RoundedCornerShape directo", tabs.contains("RoundedCornerShape("))
    assertFalse("No debe usar RoundedCornerShape directo", history.contains("RoundedCornerShape("))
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
