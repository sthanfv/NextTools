package com.nexttools.app.domain.model

import java.text.Normalizer
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Filtros rápidos de fecha para el historial privado de diagnósticos.
 */
enum class RecordDatePreset(val label: String) {
  TODAS("Todas"),
  HOY("Hoy"),
  AYER("Ayer"),
  ULTIMOS_7_DIAS("7 días"),
  FECHA_EXACTA("Fecha"),
}

/**
 * Bloque de registros agrupado bajo una misma fecha local (más reciente primero).
 */
data class RecordDateGroup(
  val epochDay: Long,
  val label: String,
  val records: List<DiagnosticRecord>,
)

/**
 * Lógica pura y verificable en JVM para agrupar, buscar y acotar fechas del Historial.
 *
 * Seguridad anti-errores:
 * - El selector de fecha queda estrictamente limitado entre el registro más antiguo guardado
 *   y el día actual del teléfono (impide años absurdos como 1940 o 2050).
 */
object RecordsHistoryFilter {

  const val DEFAULT_VISIBLE_PER_DAY = 8
  private const val DAYS_IN_WEEK_WINDOW = 6L
  private val COMBINING_MARKS_REGEX = Regex("\\p{Mn}+")
  private val WHITESPACE_REGEX = Regex("\\s+")
  private val SHORT_DATE_FMT = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.forLanguageTag("es"))
  private val NUMERIC_DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy")
  private val TIME_FMT = DateTimeFormatter.ofPattern("HH:mm h:mm a", Locale.forLanguageTag("es"))

  /** Convierte un instante en milisegundos al día local (`epochDay`). */
  fun toLocalEpochDay(timestampMs: Long, zoneId: ZoneId = ZoneId.systemDefault()): Long =
    Instant.ofEpochMilli(timestampMs).atZone(zoneId).toLocalDate().toEpochDay()

  /** Convierte un instante UTC devuelto por Material 3 `DatePicker` a `epochDay`. */
  fun utcMillisToEpochDay(utcMillis: Long): Long =
    Instant.ofEpochMilli(utcMillis).atZone(ZoneOffset.UTC).toLocalDate().toEpochDay()

  /** Convierte un `epochDay` al inicio del día en UTC (contrato de Material 3 `DatePicker`). */
  fun epochDayToUtcMillis(epochDay: Long): Long =
    LocalDate.ofEpochDay(epochDay).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

  /**
   * Calcula el rango válido de fechas permitidas: desde el registro más antiguo hasta hoy.
   * Nunca permite fechas futuras ni años previos al primer dato registrado.
   */
  fun computeValidDateRange(
    records: List<DiagnosticRecord>,
    todayEpochDay: Long = LocalDate.now().toEpochDay(),
    zoneId: ZoneId = ZoneId.systemDefault(),
  ): LongRange {
    if (records.isEmpty()) return todayEpochDay..todayEpochDay
    val oldest = records.minOf { toLocalEpochDay(it.createdAtMs, zoneId) }
    val safeStart = oldest.coerceAtMost(todayEpochDay)
    return safeStart..todayEpochDay
  }

  /** Ajusta cualquier día candidato al rango válido `[oldest .. today]`. */
  fun clampDateToValidRange(candidateEpochDay: Long, validRange: LongRange): Long =
    candidateEpochDay.coerceIn(validRange.first, validRange.last)

  /** Indica si una fecha UTC de `DatePicker` cae dentro de los días permitidos. */
  fun isSelectableUtcDate(utcMillis: Long, validRange: LongRange): Boolean =
    utcMillisToEpochDay(utcMillis) in validRange

  /** Etiqueta cotidiana para un día agrupado ("Hoy", "Ayer" o "19 dic 2026"). */
  fun formatDayLabel(epochDay: Long, todayEpochDay: Long = LocalDate.now().toEpochDay()): String =
    when (epochDay) {
      todayEpochDay -> "Hoy"
      todayEpochDay - 1L -> "Ayer"
      else -> LocalDate.ofEpochDay(epochDay).format(SHORT_DATE_FMT).replace(".", "")
    }

  /** Normaliza texto a minúsculas sin tildes para búsquedas rápidas tolerantes. */
  fun normalizeSearchText(raw: String): String {
    if (raw.isEmpty()) return ""
    val decomposed = Normalizer.normalize(raw, Normalizer.Form.NFD)
    return COMBINING_MARKS_REGEX.replace(decomposed, "").lowercase(Locale.ROOT)
  }

  /**
   * Filtra por categoría, rango/fecha segura y texto (incluyendo fecha y hora),
   * y agrupa los resultados por día local ordenados del más reciente al más antiguo.
   */
  fun filterAndGroup(
    records: List<DiagnosticRecord>,
    selectedCategory: String,
    datePreset: RecordDatePreset,
    exactEpochDay: Long?,
    searchQuery: String,
    todayEpochDay: Long = LocalDate.now().toEpochDay(),
    zoneId: ZoneId = ZoneId.systemDefault(),
  ): List<RecordDateGroup> {
    if (records.isEmpty()) return emptyList()
    val validRange = computeValidDateRange(records, todayEpochDay, zoneId)
    val clampedExact = exactEpochDay?.let { clampDateToValidRange(it, validRange) }
    val normalizedQuery = normalizeSearchText(searchQuery.trim())
    val tokens =
      if (normalizedQuery.isEmpty()) emptyList()
      else normalizedQuery.split(WHITESPACE_REGEX).filter { it.isNotEmpty() }

    val matching =
      records.filter { rec ->
        val catOk = selectedCategory == "TODAS" || rec.category.equals(selectedCategory, ignoreCase = true)
        if (!catOk) return@filter false

        val recDay = toLocalEpochDay(rec.createdAtMs, zoneId)
        val dateOk =
          when (datePreset) {
            RecordDatePreset.TODAS -> true
            RecordDatePreset.HOY -> recDay == todayEpochDay
            RecordDatePreset.AYER -> recDay == todayEpochDay - 1L
            RecordDatePreset.ULTIMOS_7_DIAS -> recDay in (todayEpochDay - DAYS_IN_WEEK_WINDOW)..todayEpochDay
            RecordDatePreset.FECHA_EXACTA -> clampedExact == null || recDay == clampedExact
          }
        if (!dateOk) return@filter false

        if (tokens.isEmpty()) return@filter true
        val dayLabel = formatDayLabel(recDay, todayEpochDay)
        val timeLabel = Instant.ofEpochMilli(rec.createdAtMs).atZone(zoneId).format(TIME_FMT)
        val numericDate = LocalDate.ofEpochDay(recDay).format(NUMERIC_DATE_FMT)
        val haystack =
          normalizeSearchText("${rec.title} ${rec.summary} ${rec.category} $dayLabel $numericDate $timeLabel")
        tokens.all { haystack.contains(it) }
      }

    return matching
      .groupBy { toLocalEpochDay(it.createdAtMs, zoneId) }
      .entries
      .sortedByDescending { it.key }
      .map { (day, dayRecords) ->
        RecordDateGroup(
          epochDay = day,
          label = formatDayLabel(day, todayEpochDay),
          records = dayRecords.sortedByDescending { it.createdAtMs },
        )
      }
  }
}
