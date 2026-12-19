package com.nexttools.app.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexttools.app.domain.model.DiagnosticRecord
import com.nexttools.app.domain.model.RecordDatePreset
import com.nexttools.app.domain.model.RecordsHistoryFilter
import com.nexttools.app.ui.theme.LocalSystemAnimatorsEnabled
import com.nexttools.app.ui.theme.NextToolsSpacing
import com.nexttools.app.ui.theme.nextToolsSurfaceColors
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.util.Date

/**
 * Controles reutilizables del Historial: búsqueda por texto/fecha/hora,
 * filtros rápidos de fecha con selector acotado y encabezados de cajón por día.
 */
@Composable
fun RecordsSearchField(
  query: String,
  onQueryChange: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  OutlinedTextField(
    value = query,
    onValueChange = onQueryChange,
    placeholder = { Text("Buscar por nombre, hora o fecha (ej: 14:30, ayer)") },
    leadingIcon = { Icon(NextToolsIcons.Search, contentDescription = null) },
    trailingIcon = {
      if (query.isNotEmpty()) {
        TactileIconButton(onClick = { onQueryChange("") }) {
          Icon(NextToolsIcons.Close, contentDescription = "Limpiar búsqueda")
        }
      }
    },
    singleLine = true,
    shape = MaterialTheme.shapes.small,
    modifier = modifier.fillMaxWidth(),
  )
}

/**
 * Fila horizontal de accesos rápidos de fecha (Todas, Hoy, Ayer, 7 días y selector exacto).
 */
@Composable
fun RecordsDatePresetRow(
  selectedPreset: RecordDatePreset,
  exactEpochDay: Long?,
  todayEpochDay: Long,
  onSelectPreset: (RecordDatePreset) -> Unit,
  onOpenDatePicker: () -> Unit,
  modifier: Modifier = Modifier,
) {
  LazyRow(
    modifier = modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(NextToolsSpacing.chipHorizontalGap),
  ) {
    items(items = RecordDatePreset.entries, key = { it.name }, contentType = { "date_preset_chip" }) { preset ->
      val chipLabel =
        if (preset == RecordDatePreset.FECHA_EXACTA && exactEpochDay != null) {
          RecordsHistoryFilter.formatDayLabel(exactEpochDay, todayEpochDay)
        } else {
          preset.label
        }
      TactileFilterChip(
        selected = selectedPreset == preset,
        onClick = {
          if (preset == RecordDatePreset.FECHA_EXACTA) onOpenDatePicker()
          else onSelectPreset(preset)
        },
        label = { Text(chipLabel, style = MaterialTheme.typography.labelMedium) },
      )
    }
  }
}

/**
 * Selector de fecha Material 3 blindado: solo permite elegir días entre el registro más antiguo
 * y hoy (evita años absurdos como 1940 o 2050).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecordsSafeDatePickerDialog(
  validDateRange: LongRange,
  currentEpochDay: Long?,
  onConfirmEpochDay: (Long) -> Unit,
  onDismiss: () -> Unit,
) {
  val minYear = remember(validDateRange) { LocalDate.ofEpochDay(validDateRange.first).year }
  val maxYear = remember(validDateRange) { LocalDate.ofEpochDay(validDateRange.last).year }
  val initialDay = remember(currentEpochDay, validDateRange) {
    RecordsHistoryFilter.clampDateToValidRange(currentEpochDay ?: validDateRange.last, validDateRange)
  }
  val selectableDates =
    remember(validDateRange, minYear, maxYear) {
      object : SelectableDates {
        override fun isSelectableDate(utcTimeMillis: Long): Boolean =
          RecordsHistoryFilter.isSelectableUtcDate(utcTimeMillis, validDateRange)

        override fun isSelectableYear(year: Int): Boolean = year in minYear..maxYear
      }
    }
  val pickerState =
    rememberDatePickerState(
      initialSelectedDateMillis = RecordsHistoryFilter.epochDayToUtcMillis(initialDay),
      yearRange = minYear..maxYear,
      selectableDates = selectableDates,
    )
  val rangeHint =
    remember(validDateRange) {
      val firstLabel = RecordsHistoryFilter.formatDayLabel(validDateRange.first, validDateRange.last)
      val lastLabel = RecordsHistoryFilter.formatDayLabel(validDateRange.last, validDateRange.last)
      "Disponible desde $firstLabel hasta $lastLabel"
    }

  DatePickerDialog(
    onDismissRequest = onDismiss,
    shape = MaterialTheme.shapes.extraLarge,
    confirmButton = {
      TactileButton(
        onClick = {
          val pickedMillis = pickerState.selectedDateMillis
          if (pickedMillis != null) {
            val rawDay = RecordsHistoryFilter.utcMillisToEpochDay(pickedMillis)
            onConfirmEpochDay(RecordsHistoryFilter.clampDateToValidRange(rawDay, validDateRange))
          }
          onDismiss()
        },
      ) {
        Text("Elegir día", style = MaterialTheme.typography.labelLarge)
      }
    },
    dismissButton = {
      TactileTextButton(onClick = onDismiss) {
        Text("Cancelar", style = MaterialTheme.typography.labelLarge)
      }
    },
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      DatePicker(
        state = pickerState,
        title = {
          Text(
            text = "Filtrar por fecha guardada",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(start = 24.dp, top = 16.dp, end = 24.dp),
          )
        },
        headline = {
          Text(
            text = rangeHint,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp),
          )
        },
      )
    }
  }
}

/**
 * Encabezado plegable tipo cajón para agrupar todos los registros de una misma fecha
 * y evitar que el Historial se convierta en una lista infinita.
 */
@Composable
fun RecordDateGroupHeader(
  label: String,
  count: Int,
  expanded: Boolean,
  onToggle: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val animatorsOn = LocalSystemAnimatorsEnabled.current
  val surfaces = nextToolsSurfaceColors()
  val border = remember(surfaces.cardBorder) { BorderStroke(1.dp, surfaces.cardBorder) }
  val rotationState =
    animateFloatAsState(
      targetValue = if (expanded) 180f else 0f,
      animationSpec = tween(durationMillis = if (animatorsOn) 240 else 140, easing = FastOutSlowInEasing),
      label = "RotacionCajonFecha",
    )
  val countText = if (count == 1) "1 registro" else "$count registros"
  val hintText = if (expanded) "Toca para plegar" else "Toca para abrir"

  Surface(
    shape = MaterialTheme.shapes.medium,
    color = MaterialTheme.colorScheme.surfaceContainerHigh,
    contentColor = MaterialTheme.colorScheme.onSurface,
    border = border,
    modifier = modifier.fillMaxWidth().clickable(onClick = onToggle),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
        Text(
          text = label,
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = "$countText • $hintText",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      Icon(
        imageVector = NextToolsIcons.ExpandMore,
        contentDescription = if (expanded) "Plegar $label" else "Abrir $label",
        tint = MaterialTheme.colorScheme.primary,
        modifier =
          Modifier
            .size(22.dp)
            .graphicsLayer { rotationZ = rotationState.value },
      )
    }
  }
}

/**
 * Tarjeta individual de un registro del Historial con detalle técnico desplegable y acciones.
 */
@Composable
fun DiagnosticRecordCard(
  record: DiagnosticRecord,
  dateFormat: SimpleDateFormat,
  onShareRecord: (DiagnosticRecord) -> Unit,
  onDeleteRecord: (Long) -> Unit,
) {
  val formattedDate = remember(record.createdAtMs) { dateFormat.format(Date(record.createdAtMs)) }
  GlassCard(title = record.title, subtitle = "${record.category} • $formattedDate") {
    Text(
      text = record.summary,
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurface,
      fontWeight = FontWeight.Medium,
    )
    Spacer(modifier = Modifier.height(10.dp))
    ExpandableTechnicalSection(toggleTitle = "Datos completos del registro") {
      Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = MaterialTheme.shapes.small,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Text(
          text = record.payloadJson,
          style = MaterialTheme.typography.bodySmall,
          fontFamily = FontFamily.Monospace,
          color = MaterialTheme.colorScheme.onSurface,
          modifier = Modifier.fillMaxWidth().padding(NextToolsSpacing.consolePadding),
        )
      }
    }
    Spacer(modifier = Modifier.height(6.dp))
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.End,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      TactileTextButton(onClick = { onShareRecord(record) }) {
        Text("Compartir", style = MaterialTheme.typography.labelLarge)
      }
      TactileTextButton(onClick = { onDeleteRecord(record.id) }, hapticType = TactileFeedbackType.REJECT) {
        Text("Eliminar", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.error)
      }
    }
  }
}
