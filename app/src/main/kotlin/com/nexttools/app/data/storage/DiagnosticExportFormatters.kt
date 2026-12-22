package com.nexttools.app.data.storage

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
import org.json.JSONArray
import org.json.JSONObject

/**
 * Formateadores puros de serialización JSON/CSV, saneamiento de carga útil y extracción de
 * métricas comparables para [DiagnosticDatabase].
 *
 * Separados del motor SQLite para mantener cada módulo compacto y facilitar pruebas unitarias JVM.
 */
internal object DiagnosticExportFormatters {

  /**
   * Acota el tamaño máximo del payload almacenado garantizando que la salida JSON final
   * (ya escapada) jamás supere [maxChars], evitando `SQLiteBlobTooBigException`.
   */
  fun sanitizePayloadForStorage(rawPayload: String, maxChars: Int): String {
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

  /** Construye un documento JSON estructurado con la instantánea integral del dispositivo. */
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

  /** Construye un JSON limpio para guardar diagnósticos de red (Ping, Velocidad, DNS, HTTPS TLS). */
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

  /** Serializa la lista de verificación física de hardware (modo compra/venta o servicio técnico). */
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

  /** Extrae métricas comparables de una revisión guardada para el comparador Antes vs. Después. */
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

  /** Escapa RFC 4180 y neutraliza fórmulas CSV (`=`, `+`, `-`, `@`, tabulador, retorno de carro). */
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
