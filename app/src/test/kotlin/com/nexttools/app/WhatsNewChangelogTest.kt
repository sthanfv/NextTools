package com.nexttools.app

import com.nexttools.app.core.legal.WhatsNewChangelogCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pruebas unitarias JVM del changelog integrado «¿Qué hay de nuevo?» (v2.9.3 / Compilación 32).
 */
class WhatsNewChangelogTest {

  @Test
  fun muestraNovedadesSoloCuandoVersionActualEsMayorALaVista() {
    assertTrue(WhatsNewChangelogCatalog.shouldShowWhatsNew(lastSeenVersionCode = 0, currentVersionCode = 32))
    assertTrue(WhatsNewChangelogCatalog.shouldShowWhatsNew(lastSeenVersionCode = 31, currentVersionCode = 32))
    assertFalse(WhatsNewChangelogCatalog.shouldShowWhatsNew(lastSeenVersionCode = 32, currentVersionCode = 32))
    assertFalse(WhatsNewChangelogCatalog.shouldShowWhatsNew(lastSeenVersionCode = 33, currentVersionCode = 32))
    assertFalse(WhatsNewChangelogCatalog.shouldShowWhatsNew(lastSeenVersionCode = 0, currentVersionCode = 0))
  }

  @Test
  fun resuelveEntradaExactaConFallbackALaMasReciente() {
    val v293 = WhatsNewChangelogCatalog.resolveForVersion(32)
    assertEquals("2.9.3", v293.versionName)
    assertTrue(v293.highlights.isNotEmpty())

    val v292 = WhatsNewChangelogCatalog.resolveForVersion(31)
    assertEquals("2.9.2", v292.versionName)

    val fallback = WhatsNewChangelogCatalog.resolveForVersion(999)
    assertEquals(WhatsNewChangelogCatalog.ENTRIES.first().versionCode, fallback.versionCode)
  }

  @Test
  fun todasLasEntradasTienenTituloYElementosCompletos() {
    assertTrue(WhatsNewChangelogCatalog.ENTRIES.isNotEmpty())
    WhatsNewChangelogCatalog.ENTRIES.forEach { entry ->
      assertTrue(entry.versionCode > 0)
      assertTrue(entry.versionName.isNotBlank())
      assertTrue(entry.headline.isNotBlank())
      assertTrue(entry.highlights.isNotEmpty())
    }
  }
}
