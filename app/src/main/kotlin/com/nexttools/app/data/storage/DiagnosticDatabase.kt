package com.nexttools.app.data.storage

import android.content.ContentValues
import android.content.Context
import android.database.DatabaseUtils
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.nexttools.app.domain.model.ComparableSnapshotMetrics
import com.nexttools.app.domain.model.DiagnosticRecord
import com.nexttools.app.domain.model.GpsWeatherSnapshot
import com.nexttools.app.domain.model.HardwareChecklistReport
import com.nexttools.app.domain.model.HardwareSnapshot
import com.nexttools.app.domain.model.NetworkDiagnosticResult
import com.nexttools.app.domain.model.NetworkSnapshot
import com.nexttools.app.domain.model.SensorsSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Motor local de persistencia SQLite transaccional (v3) con migraciones no destructivas,
 * índices optimizados para consultas globales y por categoría, retención condicional acotada
 * y delegación limpia de exportación (.json / .csv) hacia [DiagnosticExportFormatters].
 */
class DiagnosticDatabase(context: Context) :
  SQLiteOpenHelper(context, DATABASE_NAME, null, DATABASE_VERSION) {

  init {
    runCatching { setWriteAheadLoggingEnabled(true) }
  }

  override fun onCreate(db: SQLiteDatabase) {
    db.execSQL(
      """
      CREATE TABLE IF NOT EXISTS $TABLE_RECORDS (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        created_at INTEGER NOT NULL,
        category TEXT NOT NULL,
        title TEXT NOT NULL,
        summary TEXT NOT NULL,
        payload_json TEXT NOT NULL
      )
      """.trimIndent()
    )
    db.execSQL(
      "CREATE INDEX IF NOT EXISTS $INDEX_CATEGORY_CREATED ON $TABLE_RECORDS (category, created_at DESC)"
    )
    db.execSQL(
      "CREATE INDEX IF NOT EXISTS $INDEX_CREATED_AT ON $TABLE_RECORDS (created_at DESC)"
    )
  }

  override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
    // Migración incremental no destructiva: conserva intacto todo el historial del usuario
    if (oldVersion < 2) {
      db.execSQL(
        "CREATE INDEX IF NOT EXISTS $INDEX_CATEGORY_CREATED ON $TABLE_RECORDS (category, created_at DESC)"
      )
    }
    if (oldVersion < 3) {
      db.execSQL(
        "CREATE INDEX IF NOT EXISTS $INDEX_CREATED_AT ON $TABLE_RECORDS (created_at DESC)"
      )
    }
  }

  /**
   * Inserta un nuevo registro de auditoría o punto de campo en SQLite con tope de payload y
   * poda condicional de retención únicamente cuando el volumen supera [MAX_RETAINED_RECORDS].
   */
  suspend fun insertRecord(
    category: String,
    title: String,
    summary: String,
    payloadJson: String,
  ): Long =
    withContext(Dispatchers.IO) {
      val db = writableDatabase
      val safePayload = sanitizePayloadForStorage(payloadJson)
      val values =
        ContentValues().apply {
          put("created_at", System.currentTimeMillis())
          put("category", category.take(64))
          put("title", title.take(160))
          put("summary", summary.take(400))
          put("payload_json", safePayload)
        }
      db.beginTransaction()
      try {
        val rowId = db.insert(TABLE_RECORDS, null, values)
        // Poda condicional: evita subconsultas innecesarias cuando la tabla está por debajo del tope
        val totalRows = DatabaseUtils.queryNumEntries(db, TABLE_RECORDS)
        if (totalRows > MAX_RETAINED_RECORDS) {
          db.execSQL(
            """
            DELETE FROM $TABLE_RECORDS
            WHERE id NOT IN (
              SELECT id FROM $TABLE_RECORDS ORDER BY created_at DESC LIMIT $MAX_RETAINED_RECORDS
            )
            """.trimIndent()
          )
        }
        db.setTransactionSuccessful()
        rowId
      } finally {
        db.endTransaction()
      }
    }

  /** Recupera registros del más reciente al más antiguo con límite y desplazamiento seguros. */
  suspend fun getAllRecords(
    limit: Int = DEFAULT_QUERY_LIMIT,
    offset: Int = 0,
  ): List<DiagnosticRecord> =
    queryRecords(selection = null, selectionArgs = null, limit = limit, offset = offset)

  /** Consulta parametrizada por categoría con índice compuesto, límite y desplazamiento. */
  suspend fun getRecordsByCategory(
    category: String,
    limit: Int = DEFAULT_QUERY_LIMIT,
    offset: Int = 0,
  ): List<DiagnosticRecord> =
    queryRecords("category = ?", arrayOf(category), limit = limit, offset = offset)

  private suspend fun queryRecords(
    selection: String?,
    selectionArgs: Array<String>?,
    limit: Int,
    offset: Int = 0,
  ): List<DiagnosticRecord> =
    withContext(Dispatchers.IO) {
      val safeLimit = limit.coerceIn(1, MAX_RETAINED_RECORDS)
      val safeOffset = offset.coerceIn(0, MAX_RETAINED_RECORDS)
      val limitClause = if (safeOffset > 0) "$safeOffset,$safeLimit" else safeLimit.toString()
      val list = mutableListOf<DiagnosticRecord>()
      readableDatabase
        .query(
          TABLE_RECORDS,
          arrayOf("id", "created_at", "category", "title", "summary", "payload_json"),
          selection,
          selectionArgs,
          null,
          null,
          "created_at DESC",
          limitClause,
        )
        .use { cursor ->
          while (cursor.moveToNext()) {
            list.add(
              DiagnosticRecord(
                id = cursor.getLong(0),
                createdAtMs = cursor.getLong(1),
                category = cursor.getString(2),
                title = cursor.getString(3),
                summary = cursor.getString(4),
                payloadJson = cursor.getString(5),
              )
            )
          }
        }
      list
    }

  /** Recupera todos los registros retenidos (hasta [MAX_RETAINED_RECORDS]) para exportaciones completas. */
  suspend fun getAllRecordsForExport(): List<DiagnosticRecord> = getAllRecords(limit = MAX_RETAINED_RECORDS)

  /** Elimina un registro específico por identificador primario usando parámetros seguros. */
  suspend fun deleteRecord(id: Long) =
    withContext(Dispatchers.IO) {
      writableDatabase.delete(TABLE_RECORDS, "id = ?", arrayOf(id.toString()))
    }

  /** Elimina únicamente los registros pertenecientes a una categoría específica (ej. historial QR). */
  suspend fun deleteRecordsByCategory(category: String) =
    withContext(Dispatchers.IO) {
      writableDatabase.delete(TABLE_RECORDS, "category = ?", arrayOf(category))
    }

  /** Limpia todo el historial local bajo confirmación explícita del usuario. */
  suspend fun clearAllRecords() =
    withContext(Dispatchers.IO) { writableDatabase.delete(TABLE_RECORDS, null, null) }

  companion object {
    private const val DATABASE_NAME = "nexttools_diagnostics.db"
    private const val DATABASE_VERSION = 3
    private const val TABLE_RECORDS = "diagnostic_records"
    private const val INDEX_CATEGORY_CREATED = "idx_diagnostic_category_created"
    private const val INDEX_CREATED_AT = "idx_diagnostic_created_at"
    const val DEFAULT_QUERY_LIMIT = 200
    const val MAX_RETAINED_RECORDS = 500
    const val MAX_PAYLOAD_CHARS = 128_000

    /** Acota el tamaño máximo del payload JSON antes de persistirlo en SQLite. */
    fun sanitizePayloadForStorage(rawPayload: String, maxChars: Int = MAX_PAYLOAD_CHARS): String =
      DiagnosticExportFormatters.sanitizePayloadForStorage(rawPayload, maxChars)

    /** Construye un documento JSON estructurado con la instantánea integral del dispositivo. */
    fun buildFullSnapshotJson(
      hardware: HardwareSnapshot,
      sensors: SensorsSnapshot,
      gps: GpsWeatherSnapshot,
      network: NetworkSnapshot,
      redactSensitiveData: Boolean = false,
    ): String = DiagnosticExportFormatters.buildFullSnapshotJson(hardware, sensors, gps, network, redactSensitiveData)

    /** Construye un JSON limpio para guardar diagnósticos de red (Ping, Velocidad, DNS, HTTPS TLS). */
    fun buildNetworkDiagnosticJson(
      network: NetworkSnapshot,
      diagnostic: NetworkDiagnosticResult,
      redactSensitiveData: Boolean = false,
    ): String = DiagnosticExportFormatters.buildNetworkDiagnosticJson(network, diagnostic, redactSensitiveData)

    /** Serializa la lista de verificación física de hardware (modo compra/venta o servicio técnico). */
    fun buildHardwareChecklistJson(
      checklist: HardwareChecklistReport,
      hardware: HardwareSnapshot,
    ): String = DiagnosticExportFormatters.buildHardwareChecklistJson(checklist, hardware)

    /** Extrae métricas comparables de una revisión guardada para el comparador Antes vs. Después. */
    fun extractComparableMetrics(record: DiagnosticRecord): ComparableSnapshotMetrics? =
      DiagnosticExportFormatters.extractComparableMetrics(record)

    /** Serializa registros SQLite a JSON aplicando redacción de privacidad opcional. */
    fun exportRecordsAsJson(records: List<DiagnosticRecord>, redactSensitiveData: Boolean = false): String =
      DiagnosticExportFormatters.exportRecordsAsJson(records, redactSensitiveData)

    /** Serializa registros SQLite a CSV compatible con hojas de cálculo (con redacción opcional). */
    fun exportRecordsAsCsv(records: List<DiagnosticRecord>, redactSensitiveData: Boolean = false): String =
      DiagnosticExportFormatters.exportRecordsAsCsv(records, redactSensitiveData)

    /** Escapa RFC 4180 y neutraliza fórmulas CSV (`=`, `+`, `-`, `@`, tabulador, retorno de carro). */
    fun escapeCsvField(raw: String): String = DiagnosticExportFormatters.escapeCsvField(raw)
  }
}
