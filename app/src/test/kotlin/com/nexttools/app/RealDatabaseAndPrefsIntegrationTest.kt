package com.nexttools.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.nexttools.app.data.hardware.BatteryHistoryRepository
import com.nexttools.app.data.storage.AlertPreferencesRepository
import com.nexttools.app.data.storage.DiagnosticDatabase
import com.nexttools.app.domain.model.HardwareSnapshot
import com.nexttools.app.domain.model.LocalAlertConfig
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Pruebas reales de integración con SQLite WAL y almacenamiento persistente sobre Robolectric.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RealDatabaseAndPrefsIntegrationTest {

  @Test
  fun sqliteWalInsertaPaginaFiltraBorraYExportaConRedaccion() = runBlocking {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    val db = DiagnosticDatabase(ctx)
    db.clearAllRecords()

    val id1 = db.insertRecord("RED", "Prueba Wi-Fi", "IP 192.168.1.44 estable", "{\"ip\":\"192.168.1.44\",\"ssid\":\"MiCasa\"}")
    val id2 = db.insertRecord("SALUD", "Chequeo Salud", "Salud 100/100", "{\"score\":100}")
    val id3 = db.insertRecord("RED", "Escaneo LAN", "Router 192.168.1.1", "{\"gateway\":\"192.168.1.1\"}")

    assertTrue(id1 > 0 && id2 > 0 && id3 > 0)
    assertEquals(3, db.getAllRecords(limit = 10, offset = 0).size)
    assertEquals(2, db.getRecordsByCategory("RED", limit = 10, offset = 0).size)
    assertEquals(1, db.getAllRecords(limit = 1, offset = 1).size)

    val all = db.getAllRecordsForExport()
    val csvRedacted = DiagnosticDatabase.exportRecordsAsCsv(all, redactSensitiveData = true)
    assertFalse("El CSV redactado no debe exponer IP local", csvRedacted.contains("192.168.1.44"))
    assertFalse("El CSV redactado no debe exponer SSID", csvRedacted.contains("MiCasa"))

    val jsonRedacted = DiagnosticDatabase.exportRecordsAsJson(all, redactSensitiveData = true)
    assertFalse("El JSON redactado no debe exponer IP local", jsonRedacted.contains("192.168.1.44"))

    db.deleteRecord(id2)
    assertEquals(2, db.getAllRecords(limit = 10, offset = 0).size)

    db.clearAllRecords()
    assertTrue(db.getAllRecords(limit = 10, offset = 0).isEmpty())
    db.close()
  }

  @Test
  fun preferenciasYHistorialBateriaPersistenEnDiscoReal() = runBlocking {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    val prefs = AlertPreferencesRepository(ctx)
    val config =
      LocalAlertConfig(
        smartChargeAlertEnabled = true,
        smartChargeTargetPercent = 85,
        proactiveWifiCheckEnabled = true,
      )
    prefs.saveConfig(config)
    val loaded = prefs.loadConfig()
    assertTrue(loaded.smartChargeAlertEnabled)
    assertEquals(85, loaded.smartChargeTargetPercent)
    assertTrue(loaded.proactiveWifiCheckEnabled)

    val historyRepo = BatteryHistoryRepository(ctx)
    historyRepo.clearHistory()
    val now = System.currentTimeMillis()
    val recorded =
      historyRepo.recordFromSnapshot(
        snapshot =
          HardwareSnapshot(
            batteryPercent = 72,
            batteryTempCelsius = 34.5f,
            batteryVoltageMv = 3950,
            batteryCharging = false,
            batteryEstimatedFullMah = 4500,
          ),
        force = true,
        nowMs = now,
      )
    assertTrue("Debe persistir muestra en disco", recorded)

    // Nueva instancia leyendo directamente desde disco TSV atómico
    val reloadedRepo = BatteryHistoryRepository(ctx)
    reloadedRepo.ensureLoaded()
    val summary = BatteryHistoryRepository.summarizeWindow(reloadedRepo.samples.value, windowDays = 7, nowMs = now)
    assertEquals(1, summary.sampleCount)
  }
}
