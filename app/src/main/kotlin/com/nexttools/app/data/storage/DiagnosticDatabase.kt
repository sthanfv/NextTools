package com.nexttools.app.data.storage

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.nexttools.app.BuildConfig
import com.nexttools.app.domain.model.ComparableSnapshotMetrics
import com.nexttools.app.domain.model.DiagnosticRecord
import com.nexttools.app.domain.model.GpsWeatherSnapshot
import com.nexttools.app.domain.model.HardwareChecklistReport
import com.nexttools.app.domain.model.HardwareSnapshot
import com.nexttools.app.domain.model.NetworkDiagnosticResult
import com.nexttools.app.domain.model.NetworkSnapshot
import com.nexttools.app.domain.model.SensorsSnapshot
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Motor local de persistencia SQLite transaccional (v1.5.0) con migraciones no destructivas,
 * índices optimizados, consultas parametrizadas y exportación endurecida (.json / .csv).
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
  }

  override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
    // Migración incremental no destructiva: conserva intacto todo el historial del usuario
    if (oldVersion < 2) {
      db.execSQL(
        "CREATE INDEX IF NOT EXISTS $INDEX_CATEGORY_CREATED ON $TABLE_RECORDS (category, created_at DESC)"
      )
    }
  }

  /**
   * Inserta un nuevo registro de auditoría o punto de campo en SQLite con tope de payload y retención acotada.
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
        // Retención automática: evita crecimiento infinito de SQLite y errores de CursorWindow
        db.execSQL(
          """
          DELETE FROM $TABLE_RECORDS
          WHERE id NOT IN (
            SELECT id FROM $TABLE_RECORDS ORDER BY created_at DESC LIMIT $MAX_RETAINED_RECORDS
          )
          """.trimIndent()
        )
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

  /**
   * Recupera todos los registros retenidos (hasta MAX_RETAINED_RECORDS) para exportaciones completas.
   */
  suspend fun getAllRecordsForExport(): List<DiagnosticRecord> = getAllRecords(limit = MAX_RETAINED_RECORDS)

  /**
   * Elimina un registro específico por identificador primario usando parámetros seguros.
   */
  suspend fun deleteRecord(id: Long) =
    withContext(Dispatchers.IO) {
      writableDatabase.delete(TABLE_RECORDS, "id = ?", arrayOf(id.toString()))
    }

  /**
   * Elimina únicamente los registros pertenecientes a una categoría específica (ej. historial QR).
   */
  suspend fun deleteRecordsByCategory(category: String) =
    withContext(Dispatchers.IO) {
      writableDatabase.delete(TABLE_RECORDS, "category = ?", arrayOf(category))
    }

  /**
   * Limpia todo el historial local bajo confirmación explícita del usuario.
   */
  suspend fun clearAllRecords() =
    withContext(Dispatchers.IO) { writableDatabase.delete(TABLE_RECORDS, null, null) }

  companion object {
    private const val DATABASE_NAME = "nexttools_diagnostics.db"
    private const val DATABASE_VERSION = 2
    private const val TABLE_RECORDS = "diagnostic_records"
    private const val INDEX_CATEGORY_CREATED = "idx_diagnostic_category_created"
    const val DEFAULT_QUERY_LIMIT = 200
    const val MAX_RETAINED_RECORDS = 500
    const val MAX_PAYLOAD_CHARS = 128_000

    /**
     * Acota el tamaño máximo del payload almacenado garantizando que la salida JSON final
     * (ya escapada) jamás supere [maxChars], evitando SQLiteBlobTooBigException.
     */
    fun sanitizePayloadForStorage(rawPayload: String, maxChars: Int = MAX_PAYLOAD_CHARS): String {
      if (maxChars <= 0) return "{}"
      if (rawPayload.length <= maxChars) return rawPayload
      val prefix = "{\"truncadoPorSeguridad\":true,\"tamanoOriginalCaracteres\":${rawPayload.length},\"extracto\":\""
      val suffix = "\"}"
      val overhead = prefix.length + suffix.length
      if (maxChars <= overhead) {
        return "{\"truncado\":true}".take(maxChars)
      }
      val maxEscapedExcerptChars = maxChars - overhead
      val escapedExcerpt =
        buildString(minOf(maxEscapedExcerptChars, rawPayload.length)) {
          for (ch in rawPayload) {
            val encoded =
              when (ch) {
                '\\' -> "\\\\"
                '"' -> "\\\""
                '\n' -> "\\n"
                '\r' -> "\\r"
                '\t' -> "\\t"
                else -> if (ch.code < 0x20) " " else ch.toString()
              }
            if (length + encoded.length > maxEscapedExcerptChars) break
            append(encoded)
          }
        }
      return "$prefix$escapedExcerpt$suffix"
    }

    /**
     * Construye un documento JSON estructurado con la instantánea integral del dispositivo.
     */
    fun buildFullSnapshotJson(
      hardware: HardwareSnapshot,
      sensors: SensorsSnapshot,
      gps: GpsWeatherSnapshot,
      network: NetworkSnapshot,
      redactSensitiveData: Boolean = false,
    ): String {
      val root = JSONObject()
      root.put("aplicacion", "NextTools")
      root.put("version", BuildConfig.VERSION_NAME)
      root.put("marcaTemporalMs", System.currentTimeMillis())

      root.put(
        "hardware",
        JSONObject().apply {
          put("fabricante", hardware.deviceManufacturer)
          put("nombreComercial", hardware.commercialName)
          put("modelo", hardware.deviceModel)
          put("android", hardware.androidVersion)
          put("sdk", hardware.sdkInt)
          put("soc", hardware.socHardware)
          put("nucleosCpu", hardware.totalCores)
          put("cargaCpuPorcentaje", hardware.estimatedCpuLoadPercent.finiteJsonDouble())
          put("ramUsadaMb", hardware.usedRamMb)
          put("ramTotalMb", hardware.totalRamMb)
          put("ramUsoPorcentaje", hardware.ramUsagePercent.finiteJsonDouble())
          put("almacenamientoLibreBytes", hardware.internalFreeBytes)
          put("bateriaPorcentaje", hardware.batteryPercent)
          put("bateriaTempC", hardware.batteryTempCelsius.finiteJsonDouble())
          put("bateriaVoltajeMv", hardware.batteryVoltageMv)
          put("bateriaCorrienteMa", hardware.batteryCurrentMa)
          put("bateriaPotenciaW", hardware.batteryPowerWatts.finiteJsonDouble())
          put("bateriaCapacidadEstimadaMah", hardware.batteryEstimatedFullMah)
          put("bateriaCiclos", hardware.batteryCycleCount ?: JSONObject.NULL)
        },
      )

      root.put(
        "sensores",
        JSONObject().apply {
          put("acimutGrados", sensors.azimuthDegrees.finiteJsonDouble())
          put("rumboCardinal", sensors.cardinalDirection)
          put("inclinacionPitch", sensors.pitchDegrees.finiteJsonDouble())
          put("inclinacionRoll", sensors.rollDegrees.finiteJsonDouble())
          put("campoMagneticoUt", sensors.magneticFieldMicroTesla.finiteJsonDouble())
          put("presionHpa", sensors.pressureHpa.finiteJsonOrNull())
          put("luzLux", sensors.lightLux.finiteJsonOrNull())
        },
      )

      root.put(
        "gpsClima",
        JSONObject().apply {
          put("latitud", gps.latitude.finiteJsonOrNull())
          put("longitud", gps.longitude.finiteJsonOrNull())
          put("altitudM", gps.altitudeMeters.finiteJsonOrNull())
          put("satelitesFijados", gps.fixedSatellites)
          put("climaResumen", gps.weatherSummary ?: JSONObject.NULL)
          put("climaTempC", gps.weatherTempCelsius.finiteJsonOrNull())
        },
      )

      root.put(
        "red",
        JSONObject().apply {
          put("transporte", network.transportType)
          put("conectado", network.isConnected)
          put("ipv4Local", network.localIpv4)
          put("wifiRssiDbm", network.wifiRssiDbm)
          put("wifiVelocidadMbps", network.wifiLinkSpeedMbps)
          put("wifiEstandar", network.wifiStandard)
          put("redMovil", network.mobileGeneration)
          put("ipPublica", network.publicIp ?: "No consultada")
        },
      )

      val output = if (redactSensitiveData) ExportPrivacyRedactor.redactJsonObject(root) else root
      return output.toString(2)
    }

    /**
     * Construye un JSON limpio para guardar diagnósticos de red (Ping, Velocidad, DNS, HTTPS TLS).
     */
    fun buildNetworkDiagnosticJson(
      network: NetworkSnapshot,
      diagnostic: NetworkDiagnosticResult,
      redactSensitiveData: Boolean = false,
    ): String {
      val root =
        JSONObject().apply {
          put("aplicacion", "NextTools")
          put("version", BuildConfig.VERSION_NAME)
          put("marcaTemporalMs", diagnostic.timestampMs)
          put("transporte", network.transportType)
          put("wifiSsid", network.wifiSsid)
          put("wifiRssiDbm", network.wifiRssiDbm)
          put("herramienta", diagnostic.toolName)
          put("destino", diagnostic.targetHost)
          put("exito", diagnostic.success)
          put("latenciaPromMs", diagnostic.averageLatencyMs)
          put("jitterMs", diagnostic.jitterMs)
          put("perdidaPaquetesPorcentaje", diagnostic.packetLossPercent)
          put("velocidadDescargaMbps", diagnostic.downloadSpeedMbps.finiteJsonOrNull())
          put("certificadoTlsDiasRestantes", diagnostic.tlsCertDaysRemaining ?: JSONObject.NULL)
          put("certificadoTlsEmisor", diagnostic.tlsCertIssuer ?: JSONObject.NULL)
          put("detalle", diagnostic.reportLog)
        }
      val output = if (redactSensitiveData) ExportPrivacyRedactor.redactJsonObject(root) else root
      return output.toString(2)
    }

    /**
     * Serializa la lista de verificación física de hardware (modo compra/venta o servicio técnico).
     */
    fun buildHardwareChecklistJson(
      checklist: HardwareChecklistReport,
      hardware: HardwareSnapshot,
    ): String {
      val checksObj = JSONObject()
      checklist.items.forEach { (name, state) -> checksObj.put(name, state.label) }
      return JSONObject()
        .apply {
          put("aplicacion", "NextTools")
          put("version", BuildConfig.VERSION_NAME)
          put("marcaTemporalMs", System.currentTimeMillis())
          put("equipo", hardware.commercialName.ifBlank { hardware.deviceModel })
          put("modelo", hardware.deviceModel)
          put("verificaciones", checksObj)
        }
        .toString(2)
    }

    /**
     * Extrae métricas comparables de una revisión guardada para el comparador Antes vs. Después.
     */
    fun extractComparableMetrics(record: DiagnosticRecord): ComparableSnapshotMetrics? =
      runCatching {
          val root = JSONObject(record.payloadJson)
          val hw = root.optJSONObject("hardware") ?: return null
          val ramUsed = hw.optLong("ramUsadaMb", 0L)
          val ramTotal = hw.optLong("ramTotalMb", 0L)
          val ramPct =
            if (hw.has("ramUsoPorcentaje")) {
              hw.optDouble("ramUsoPorcentaje", 0.0).toFloat()
            } else if (ramTotal > 0L) {
              (ramUsed.toFloat() / ramTotal.toFloat()) * 100f
            } else {
              0f
            }
          val freeBytes = hw.optLong("almacenamientoLibreBytes", 0L)
          ComparableSnapshotMetrics(
            recordId = record.id,
            createdAtMs = record.createdAtMs,
            batteryPercent = hw.optInt("bateriaPorcentaje", 0),
            batteryTempCelsius = hw.optDouble("bateriaTempC", 0.0).toFloat(),
            ramUsagePercent = ramPct,
            freeStorageGb = (freeBytes.toDouble() / (1024.0 * 1024.0 * 1024.0)).toFloat(),
          )
        }
        .getOrNull()

    /** Serializa registros SQLite a JSON aplicando redacción de privacidad opcional. */
    fun exportRecordsAsJson(records: List<DiagnosticRecord>, redactSensitiveData: Boolean = false): String {
      val array = JSONArray()
      records.forEach { rawRec ->
        val rec = if (redactSensitiveData) ExportPrivacyRedactor.redactRecord(rawRec) else rawRec
        array.put(
          JSONObject().apply {
            put("id", rec.id)
            put("fechaMs", rec.createdAtMs)
            put("categoria", rec.category)
            put("titulo", rec.title)
            put("resumen", rec.summary)
            put("datos", runCatching { JSONObject(rec.payloadJson) }.getOrElse { rec.payloadJson })
          }
        )
      }
      return JSONObject()
        .apply {
          put("exportadoPor", "NextTools v${BuildConfig.VERSION_NAME}")
          put("privacidadAplicada", redactSensitiveData)
          put("totalRegistros", records.size)
          put("registros", array)
        }
        .toString(2)
    }

    /** Serializa registros SQLite a CSV compatible con hojas de cálculo (con redacción opcional). */
    fun exportRecordsAsCsv(records: List<DiagnosticRecord>, redactSensitiveData: Boolean = false): String {
      val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
      val sb = StringBuilder("ID,Fecha,Categoria,Titulo,Resumen\n")
      records.forEach { rawRec ->
        val rec = if (redactSensitiveData) ExportPrivacyRedactor.redactRecord(rawRec) else rawRec
        sb.append(rec.id).append(',')
          .append(escapeCsvField(formatter.format(Date(rec.createdAtMs)))).append(',')
          .append(escapeCsvField(rec.category)).append(',')
          .append(escapeCsvField(rec.title)).append(',')
          .append(escapeCsvField(rec.summary)).append('\n')
      }
      return sb.toString()
    }

    /** Escapa RFC 4180 y neutraliza fórmulas CSV (=, +, -, @, tabulador, retorno de carro). */
    fun escapeCsvField(raw: String): String {
      val trimmed = raw.trimStart(' ', '\t', '\r', '\n')
      val trigger =
        raw.startsWith("\t") || raw.startsWith("\r") ||
          trimmed.startsWith("=") || trimmed.startsWith("+") || trimmed.startsWith("-") || trimmed.startsWith("@")
      val safe = if (trigger) "'$raw" else raw
      val escaped = safe.replace("\"", "\"\"").replace("\n", " ").replace("\r", " ").replace("\t", " ")
      return "\"$escaped\""
    }

    private fun Float.finiteJsonDouble(): Double = if (isFinite()) toDouble() else 0.0

    private fun Float?.finiteJsonOrNull(): Any = if (this != null && isFinite()) toDouble() else JSONObject.NULL

    private fun Double?.finiteJsonOrNull(): Any = if (this != null && isFinite()) this else JSONObject.NULL
  }
}
