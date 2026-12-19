package com.nexttools.app

import com.nexttools.app.domain.model.DiagnosticRecord
import com.nexttools.app.domain.model.RecordDatePreset
import com.nexttools.app.domain.model.RecordsHistoryFilter
import com.nexttools.app.ui.components.QuickToolSearchCatalog
import java.io.File
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pruebas unitarias de pulido UX v2.8.3:
 * - Historial agrupado por fecha, búsqueda por hora/texto sin tildes y fechas anti-absurdo.
 * - Buscador rápido de herramientas pre-normalizado con orden por relevancia.
 * - Transición suave de la barra inferior incluso con animaciones reducidas.
 */
class RecordsAndSearchPolishTest {

  private val today = LocalDate.of(2026, 12, 19)
  private val todayEpochDay = today.toEpochDay()
  private val utc = ZoneOffset.UTC

  private fun sampleRecord(
    id: Long,
    dayOffset: Long,
    hour: Int,
    minute: Int,
    category: String,
    title: String,
    summary: String = "Resumen de prueba",
  ): DiagnosticRecord {
    val instant = today.minusDays(dayOffset).atTime(hour, minute).toInstant(utc)
    return DiagnosticRecord(
      id = id,
      createdAtMs = instant.toEpochMilli(),
      category = category,
      title = title,
      summary = summary,
      payloadJson = "{}",
    )
  }

  @Test
  fun rangoDeFechasBloqueaAnosAbsurdosComo1940Y2050() {
    val records =
      listOf(
        sampleRecord(1L, dayOffset = 5, hour = 9, minute = 15, category = "REVISIÓN", title = "Captura antigua"),
        sampleRecord(2L, dayOffset = 0, hour = 14, minute = 30, category = "RED", title = "Prueba Wi-Fi"),
      )
    val range = RecordsHistoryFilter.computeValidDateRange(records, todayEpochDay, utc)
    assertEquals(todayEpochDay - 5L, range.first)
    assertEquals(todayEpochDay, range.last)

    val year1940Ms = RecordsHistoryFilter.epochDayToUtcMillis(LocalDate.of(1940, 1, 1).toEpochDay())
    val year2050Ms = RecordsHistoryFilter.epochDayToUtcMillis(LocalDate.of(2050, 6, 10).toEpochDay())
    val validDayMs = RecordsHistoryFilter.epochDayToUtcMillis(todayEpochDay - 2L)

    assertFalse(RecordsHistoryFilter.isSelectableUtcDate(year1940Ms, range))
    assertFalse(RecordsHistoryFilter.isSelectableUtcDate(year2050Ms, range))
    assertTrue(RecordsHistoryFilter.isSelectableUtcDate(validDayMs, range))
    assertEquals(range.first, RecordsHistoryFilter.clampDateToValidRange(LocalDate.of(1940, 1, 1).toEpochDay(), range))
    assertEquals(range.last, RecordsHistoryFilter.clampDateToValidRange(LocalDate.of(2050, 6, 10).toEpochDay(), range))
  }

  @Test
  fun agrupaPorFechaYBuscaPorTextoSinTildesYHora() {
    val records =
      listOf(
        sampleRecord(1L, dayOffset = 0, hour = 14, minute = 30, category = "REVISIÓN", title = "Revisión diaria"),
        sampleRecord(2L, dayOffset = 1, hour = 8, minute = 5, category = "CHEQUEO", title = "Chequeo de batería"),
        sampleRecord(3L, dayOffset = 1, hour = 18, minute = 45, category = "RED", title = "Radar Wi-Fi"),
      )
    val allGroups =
      RecordsHistoryFilter.filterAndGroup(
        records = records,
        selectedCategory = "TODAS",
        datePreset = RecordDatePreset.TODAS,
        exactEpochDay = null,
        searchQuery = "",
        todayEpochDay = todayEpochDay,
        zoneId = utc,
      )
    assertEquals(2, allGroups.size)
    assertEquals("Hoy", allGroups[0].label)
    assertEquals("Ayer", allGroups[1].label)
    assertEquals(listOf(3L, 2L), allGroups[1].records.map { it.id })

    val byHour =
      RecordsHistoryFilter.filterAndGroup(
        records = records,
        selectedCategory = "TODAS",
        datePreset = RecordDatePreset.TODAS,
        exactEpochDay = null,
        searchQuery = "14:30",
        todayEpochDay = todayEpochDay,
        zoneId = utc,
      )
    assertEquals(1, byHour.size)
    assertEquals(1L, byHour[0].records.single().id)

    val byAccentInsensitive =
      RecordsHistoryFilter.filterAndGroup(
        records = records,
        selectedCategory = "TODAS",
        datePreset = RecordDatePreset.AYER,
        exactEpochDay = null,
        searchQuery = "bateria",
        todayEpochDay = todayEpochDay,
        zoneId = utc,
      )
    assertEquals(1, byAccentInsensitive.size)
    assertEquals(2L, byAccentInsensitive[0].records.single().id)
  }

  @Test
  fun buscadorRapidoIgnoraTildesYPriorizaCoincidenciasEnTitulo() {
    val batteryHits = QuickToolSearchCatalog.filter("bateria")
    assertTrue(batteryHits.isNotEmpty())
    assertTrue(batteryHits.first().title.lowercase().contains("bater"))

    val qrHits = QuickToolSearchCatalog.filter("escaner qr")
    assertTrue(qrHits.any { it.id == "qr_scanner" })

    val bluetoothHits = QuickToolSearchCatalog.filter("bluetooth")
    assertEquals("ble_radar", bluetoothHits.first().id)
  }

  @Test
  fun barraInferiorEvitaSaltoBruscoEnAnimacionesReducidasYMejoraHisteresis() {
    val root = locateProjectRoot()
    val bars = File(root, "app/src/main/kotlin/com/nexttools/app/ui/navigation/NavigationBars.kt").readText()
    assertFalse("El dock inferior no debe usar tween(0) brusco", bars.contains("else tween(0)"))
    assertTrue("Debe conservar animación suave de 180 ms con animaciones reducidas", bars.contains("else -> 180"))

    val nav = File(root, "app/src/main/kotlin/com/nexttools/app/Navigation.kt").readText()
    assertTrue("Histéresis de ocultado debe ser -56f", nav.contains("accumulatedDy < -56f"))
    assertTrue("Histéresis de reaparición debe ser +40f", nav.contains("accumulatedDy > 40f"))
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
