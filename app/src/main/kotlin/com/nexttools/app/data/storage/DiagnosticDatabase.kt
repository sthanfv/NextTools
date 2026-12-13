package com.nexttools.app.data.storage

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.nexttools.app.domain.model.DiagnosticRecord
import com.nexttools.app.domain.model.GpsWeatherSnapshot
import com.nexttools.app.domain.model.HardwareSnapshot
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
 * Motor local de persistencia SQLite transaccional y generador de reportes exportables (.json / .csv).
 * Utiliza consultas parametrizadas para prevenir cualquier vector de inyección SQL.
 */
class DiagnosticDatabase(context: Context) :
  SQLiteOpenHelper(context, DATABASE_NAME, null, DATABASE_VERSION) {

  override fun onCreate(db: SQLiteDatabase) {
    db.execSQL(
      """
      CREATE TABLE $TABLE_RECORDS (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        created_at INTEGER NOT NULL,
        category TEXT NOT NULL,
        title TEXT NOT NULL,
        summary TEXT NOT NULL,
        payload_json TEXT NOT NULL
      )
      """.trimIndent()
    )
  }

  override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
    db.execSQL("DROP TABLE IF EXISTS $TABLE_RECORDS")
    onCreate(db)
  }

  /**
   * Inserta un nuevo registro de auditoría o punto de campo en SQLite.
   */
  suspend fun insertRecord(
    category: String,
    title: String,
    summary: String,
    payloadJson: String,
  ): Long =
    withContext(Dispatchers.IO) {
      val values =
        ContentValues().apply {
          put("created_at", System.currentTimeMillis())
          put("category", category)
          put("title", title)
          put("summary", summary)
          put("payload_json", payloadJson)
        }
      writableDatabase.insert(TABLE_RECORDS, null, values)
    }

  /**
   * Recupera todos los registros almacenados ordenados del más reciente al más antiguo.
   */
  suspend fun getAllRecords(): List<DiagnosticRecord> =
    withContext(Dispatchers.IO) {
      val list = mutableListOf<DiagnosticRecord>()
      readableDatabase
        .query(
          TABLE_RECORDS,
          arrayOf("id", "created_at", "category", "title", "summary", "payload_json"),
          null,
          null,
          null,
          null,
          "created_at DESC",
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
   * Elimina un registro específico por identificador primario usando parámetros seguros.
   */
  suspend fun deleteRecord(id: Long) =
    withContext(Dispatchers.IO) {
      writableDatabase.delete(TABLE_RECORDS, "id = ?", arrayOf(id.toString()))
    }

  /**
   * Limpia todo el historial local bajo confirmación explícita del usuario.
   */
  suspend fun clearAllRecords() =
    withContext(Dispatchers.IO) { writableDatabase.delete(TABLE_RECORDS, null, null) }

  companion object {
    private const val DATABASE_NAME = "nexttools_diagnostics.db"
    private const val DATABASE_VERSION = 1
    private const val TABLE_RECORDS = "diagnostic_records"

    /**
     * Construye un documento JSON estructurado con la instantánea integral del dispositivo.
     */
    fun buildFullSnapshotJson(
      hardware: HardwareSnapshot,
      sensors: SensorsSnapshot,
      gps: GpsWeatherSnapshot,
      network: NetworkSnapshot,
    ): String {
      val root = JSONObject()
      root.put("aplicacion", "NextTools")
      root.put("marcaTemporalMs", System.currentTimeMillis())

      root.put(
        "hardware",
        JSONObject().apply {
          put("fabricante", hardware.deviceManufacturer)
          put("modelo", hardware.deviceModel)
          put("android", hardware.androidVersion)
          put("sdk", hardware.sdkInt)
          put("soc", hardware.socHardware)
          put("nucleosCpu", hardware.totalCores)
          put("cargaCpuPorcentaje", hardware.estimatedCpuLoadPercent.toDouble())
          put("ramUsadaMb", hardware.usedRamMb)
          put("ramTotalMb", hardware.totalRamMb)
          put("almacenamientoLibreBytes", hardware.internalFreeBytes)
          put("bateriaPorcentaje", hardware.batteryPercent)
          put("bateriaTempC", hardware.batteryTempCelsius.toDouble())
          put("bateriaVoltajeMv", hardware.batteryVoltageMv)
          put("bateriaCorrienteMa", hardware.batteryCurrentMa)
        },
      )

      root.put(
        "sensores",
        JSONObject().apply {
          put("acimutGrados", sensors.azimuthDegrees.toDouble())
          put("rumboCardinal", sensors.cardinalDirection)
          put("inclinacionPitch", sensors.pitchDegrees.toDouble())
          put("inclinacionRoll", sensors.rollDegrees.toDouble())
          put("campoMagneticoUt", sensors.magneticFieldMicroTesla.toDouble())
          put("presionHpa", sensors.pressureHpa?.toDouble() ?: JSONObject.NULL)
          put("luzLux", sensors.lightLux?.toDouble() ?: JSONObject.NULL)
        },
      )

      root.put(
        "gpsClima",
        JSONObject().apply {
          put("latitud", gps.latitude ?: JSONObject.NULL)
          put("longitud", gps.longitude ?: JSONObject.NULL)
          put("altitudM", gps.altitudeMeters ?: JSONObject.NULL)
          put("satelitesFijados", gps.fixedSatellites)
          put("climaResumen", gps.weatherSummary ?: JSONObject.NULL)
          put("climaTempC", gps.weatherTempCelsius ?: JSONObject.NULL)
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
          put("ipPublica", network.publicIp ?: "No consultada")
        },
      )

      return root.toString(2)
    }

    /**
     * Serializa una lista de registros SQLite en un archivo JSON completo listo para guardar en disco.
     */
    fun exportRecordsAsJson(records: List<DiagnosticRecord>): String {
      val array = JSONArray()
      records.forEach { rec ->
        array.put(
          JSONObject().apply {
            put("id", rec.id)
            put("fechaMs", rec.createdAtMs)
            put("categoria", rec.category)
            put("titulo", rec.title)
            put("resumen", rec.summary)
            put(
              "datos",
              runCatching { JSONObject(rec.payloadJson) }.getOrElse { rec.payloadJson },
            )
          }
        )
      }
      return JSONObject()
        .apply {
          put("exportadoPor", "NextTools v1.0.0")
          put("totalRegistros", records.size)
          put("registros", array)
        }
        .toString(2)
    }

    /**
     * Serializa una lista de registros SQLite en formato CSV compatible con hojas de cálculo.
     */
    fun exportRecordsAsCsv(records: List<DiagnosticRecord>): String {
      val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
      val sb = StringBuilder("ID,Fecha,Categoria,Titulo,Resumen\n")
      records.forEach { rec ->
        val dateStr = formatter.format(Date(rec.createdAtMs))
        sb.append(rec.id).append(',')
        sb.append(escapeCsvField(dateStr)).append(',')
        sb.append(escapeCsvField(rec.category)).append(',')
        sb.append(escapeCsvField(rec.title)).append(',')
        sb.append(escapeCsvField(rec.summary)).append('\n')
      }
      return sb.toString()
    }

    /**
     * Escapa comillas y saltos de línea según RFC 4180 y neutraliza fórmulas CSV (=, +, -, @).
     */
    fun escapeCsvField(raw: String): String {
      val safeFormula =
        if (raw.startsWith("=") || raw.startsWith("+") || raw.startsWith("-") || raw.startsWith("@")) {
          "'$raw"
        } else {
          raw
        }
      val escaped = safeFormula.replace("\"", "\"\"").replace("\n", " ").replace("\r", " ")
      return "\"$escaped\""
    }
  }
}
