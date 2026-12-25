package com.nexttools.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nexttools.app.data.storage.DiagnosticDatabase
import com.nexttools.app.domain.model.DiagnosticRecord
import com.nexttools.app.domain.model.RecordDatePreset
import com.nexttools.app.domain.model.RecordsHistoryFilter
import com.nexttools.app.ui.components.AdaptiveActionRow
import com.nexttools.app.ui.components.AdaptiveScreenContainer
import com.nexttools.app.ui.components.AdaptiveTwoColumnCardPair
import com.nexttools.app.ui.components.CollapsibleGlassCard
import com.nexttools.app.ui.components.CompactButtonPadding
import com.nexttools.app.ui.components.DiagnosticRecordCard
import com.nexttools.app.ui.components.ExpandableTechnicalSection
import com.nexttools.app.ui.components.GlassCard
import com.nexttools.app.ui.components.GuidedEmptyStateCard
import com.nexttools.app.ui.components.LiquidGlassBackground
import com.nexttools.app.ui.components.MetricKeyValueRow
import com.nexttools.app.ui.components.NextToolsIcons
import com.nexttools.app.ui.components.RecordDateGroupHeader
import com.nexttools.app.ui.components.RecordsDatePresetRow
import com.nexttools.app.ui.components.RecordsSafeDatePickerDialog
import com.nexttools.app.ui.components.RecordsSearchField
import com.nexttools.app.ui.components.TactileButton
import com.nexttools.app.ui.components.TactileFeedbackType
import com.nexttools.app.ui.components.TactileFilledTonalButton
import com.nexttools.app.ui.components.TactileFilterChip
import com.nexttools.app.ui.components.TactileOutlinedButton
import com.nexttools.app.ui.components.TactileSwitch
import com.nexttools.app.ui.components.TactileTextButton
import com.nexttools.app.ui.components.adaptiveListContentPadding
import com.nexttools.app.ui.theme.NextToolsSpacing
import com.nexttools.app.ui.theme.NextToolsTheme
import java.text.SimpleDateFormat
import java.time.LocalDate
import kotlinx.coroutines.flow.distinctUntilChanged

private val RecordFilterCategories =
  listOf(
    "TODAS" to "Todas",
    "REVISIÓN" to "Equipo",
    "CHEQUEO" to "Chequeos",
    "RED" to "Red",
    "UBICACIÓN" to "GPS",
    "ESCÁNER QR" to "QR",
  )

/**
 * Pestaña 4 (Historial): Exportación PDF/CSV/JSON en acordeón, búsqueda por texto/fecha/hora,
 * selector de fecha acotado (sin años futuros o inválidos) y cajones plegables por día.
 */
@Composable
fun RecordsScreen(
  records: List<DiagnosticRecord>,
  onCaptureNewSnapshot: () -> Unit,
  onExportJsonFile: () -> Unit,
  onExportCsvFile: () -> Unit,
  onDeleteRecord: (Long) -> Unit,
  onClearAllRecords: () -> Unit,
  modifier: Modifier = Modifier,
  onExportPdfReport: () -> Unit = {},
  onShareRecord: (DiagnosticRecord) -> Unit = {},
  redactSensitiveOnExport: Boolean = true,
  onToggleRedactSensitiveOnExport: (Boolean) -> Unit = {},
  hasMoreRecords: Boolean = false,
  isLoadingMoreRecords: Boolean = false,
  onLoadMoreRecords: () -> Unit = {},
) {
  val locale = LocalLocale.current.platformLocale
  val dateFormat = remember(locale) { SimpleDateFormat("dd/MM/yyyy • h:mm a", locale) }
  val listState = rememberLazyListState()
  val todayEpochDay = remember(records) { LocalDate.now().toEpochDay() }
  val validDateRange = remember(records, todayEpochDay) {
    RecordsHistoryFilter.computeValidDateRange(records, todayEpochDay)
  }

  var selectedCategory by rememberSaveable { mutableStateOf("TODAS") }
  var selectedDatePresetName by rememberSaveable { mutableStateOf(RecordDatePreset.TODAS.name) }
  var exactEpochDay by rememberSaveable { mutableStateOf<Long?>(null) }
  var searchQuery by rememberSaveable { mutableStateOf("") }
  var showDatePicker by rememberSaveable { mutableStateOf(false) }
  var showClearConfirmDialog by rememberSaveable { mutableStateOf(false) }
  var expandedDays by remember { mutableStateOf<Set<Long>?>(null) }
  var expandedLimitDays by remember { mutableStateOf<Set<Long>>(emptySet()) }
  var lastActionAtMs by remember { mutableStateOf(0L) }
  val runDebouncedAction: (() -> Unit) -> Unit = { action ->
    val now = android.os.SystemClock.elapsedRealtime()
    if (now - lastActionAtMs >= 650L) { lastActionAtMs = now; action() }
  }

  LaunchedEffect(listState, hasMoreRecords, isLoadingMoreRecords) {
    if (!hasMoreRecords || isLoadingMoreRecords) return@LaunchedEffect
    snapshotFlow {
      val info = listState.layoutInfo
      val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: -1
      info.totalItemsCount > 0 && lastVisible >= info.totalItemsCount - 3
    }.distinctUntilChanged().collect { shouldLoad -> if (shouldLoad) onLoadMoreRecords() }
  }

  val selectedDatePreset = remember(selectedDatePresetName) {
    RecordDatePreset.entries.firstOrNull { it.name == selectedDatePresetName } ?: RecordDatePreset.TODAS
  }
  val dateGroups =
    remember(records, selectedCategory, selectedDatePreset, exactEpochDay, searchQuery, todayEpochDay) {
      RecordsHistoryFilter.filterAndGroup(
        records = records,
        selectedCategory = selectedCategory,
        datePreset = selectedDatePreset,
        exactEpochDay = exactEpochDay,
        searchQuery = searchQuery,
        todayEpochDay = todayEpochDay,
      )
    }
  val filteredRecords = remember(dateGroups) { dateGroups.flatMap { it.records } }
  val totalFilteredCount = remember(filteredRecords) { filteredRecords.size }
  val activeExpandedDays =
    remember(expandedDays, dateGroups, searchQuery, selectedDatePreset) {
      when {
        searchQuery.isNotBlank() || selectedDatePreset == RecordDatePreset.FECHA_EXACTA ->
          dateGroups.map { it.epochDay }.toSet()
        expandedDays != null -> expandedDays.orEmpty()
        else -> dateGroups.firstOrNull()?.let { setOf(it.epochDay) }.orEmpty()
      }
    }
  val hasActiveFilter =
    selectedCategory != "TODAS" || selectedDatePreset != RecordDatePreset.TODAS || searchQuery.isNotBlank()

  val comparisonPair =
    remember(records) {
      val comparable =
        records
          .filter { it.category.equals("REVISIÓN", ignoreCase = true) }
          .mapNotNull { DiagnosticDatabase.extractComparableMetrics(it) }
      if (comparable.size >= 2) comparable[0] to comparable[1] else null
    }

  if (showDatePicker && records.isNotEmpty()) {
    RecordsSafeDatePickerDialog(
      validDateRange = validDateRange,
      currentEpochDay = exactEpochDay,
      onConfirmEpochDay = { pickedDay ->
        exactEpochDay = pickedDay
        selectedDatePresetName = RecordDatePreset.FECHA_EXACTA.name
        expandedDays = null
      },
      onDismiss = { showDatePicker = false },
    )
  }

  if (showClearConfirmDialog) {
    AlertDialog(
      onDismissRequest = { showClearConfirmDialog = false },
      shape = MaterialTheme.shapes.extraLarge,
      title = { Text("¿Vaciar todo el Historial?", style = MaterialTheme.typography.titleLarge) },
      text = {
        Text(
          "Se eliminarán permanentemente los ${records.size} registros guardados en este dispositivo.",
          style = MaterialTheme.typography.bodyMedium,
        )
      },
      confirmButton = {
        TactileButton(
          onClick = { runDebouncedAction { showClearConfirmDialog = false; onClearAllRecords() } },
          hapticType = TactileFeedbackType.REJECT,
        ) { Text("Sí, vaciar", style = MaterialTheme.typography.labelLarge) }
      },
      dismissButton = { TactileTextButton(onClick = { showClearConfirmDialog = false }) { Text("Cancelar", style = MaterialTheme.typography.labelLarge) } },
    )
  }

  AdaptiveScreenContainer(modifier = modifier) { isTablet ->
    val headerCard: @Composable () -> Unit = {
      GlassCard(
        title = "Mi Historial Privado",
        subtitle = when {
          records.isEmpty() -> "Almacenamiento 100 % local"
          hasMoreRecords -> "${records.size}+ registros cargados"
          else -> "${records.size} registros guardados"
        },
      ) {
        TactileButton(onClick = onCaptureNewSnapshot, modifier = Modifier.fillMaxWidth()) {
          Text("Guardar estado actual", style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
        Spacer(modifier = Modifier.height(10.dp))
        ExpandableTechnicalSection(toggleTitle = "Exportar o vaciar historial") {
          Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = "Ocultar GPS, Wi-Fi e IPs al exportar",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.weight(1f).padding(end = 10.dp),
            )
            TactileSwitch(checked = redactSensitiveOnExport, onCheckedChange = onToggleRedactSensitiveOnExport)
          }
          TactileFilledTonalButton(onClick = { runDebouncedAction(onExportPdfReport) }, modifier = Modifier.fillMaxWidth()) {
            Text("Exportar informe PDF", style = MaterialTheme.typography.labelLarge, maxLines = 1)
          }
          Spacer(modifier = Modifier.height(10.dp))
          AdaptiveActionRow(
            primary = { mod ->
              TactileOutlinedButton(onClick = { runDebouncedAction(onExportCsvFile) }, modifier = mod, contentPadding = CompactButtonPadding) {
                Text("Excel (CSV)", style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
              }
            },
            secondary = { mod ->
              TactileOutlinedButton(onClick = { runDebouncedAction(onExportJsonFile) }, modifier = mod, contentPadding = CompactButtonPadding) {
                Text("JSON", style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
              }
            },
          )
          if (records.isNotEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
            TactileOutlinedButton(onClick = { showClearConfirmDialog = true }, modifier = Modifier.fillMaxWidth()) {
              Text("Vaciar todo el historial", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.error, maxLines = 1)
            }
          }
        }
      }
    }

    LazyColumn(
      state = listState,
      modifier = Modifier.fillMaxSize(),
      contentPadding = adaptiveListContentPadding(),
      verticalArrangement = Arrangement.spacedBy(NextToolsSpacing.sectionGap),
    ) {
      if (comparisonPair != null) {
        val (latest, previous) = comparisonPair
        val batDelta = latest.batteryPercent - previous.batteryPercent
        val tempDelta = latest.batteryTempCelsius - previous.batteryTempCelsius
        val ramDelta = latest.ramUsagePercent - previous.ramUsagePercent
        val storageDelta = latest.freeStorageGb - previous.freeStorageGb

        item(key = "records_header_comparator", contentType = "records_header") {
          AdaptiveTwoColumnCardPair(
            isTablet = isTablet,
            first = headerCard,
            second = {
              CollapsibleGlassCard(
                title = "Comparador de revisiones",
                subtitle = "Evolución entre tus dos últimas capturas",
                summaryBadge = String.format(locale, "%+d%% bat", batDelta),
                initialExpanded = isTablet,
              ) {
                MetricKeyValueRow("Batería", String.format(locale, "%d%% (%+d%%)", latest.batteryPercent, batDelta))
                MetricKeyValueRow("Temperatura", String.format(locale, "%.1f °C (%+.1f °C)", latest.batteryTempCelsius, tempDelta))
                MetricKeyValueRow("Uso de RAM", String.format(locale, "%.0f%% (%+.0f%%)", latest.ramUsagePercent, ramDelta))
                MetricKeyValueRow("Espacio Libre", String.format(locale, "%.1f GB (%+.2f GB)", latest.freeStorageGb, storageDelta))
              }
            },
          )
        }
      } else {
        item(key = "records_header", contentType = "records_header") { headerCard() }
      }

      if (records.isNotEmpty()) {
        item(key = "records_search_bar", contentType = "search_bar") {
          RecordsSearchField(query = searchQuery, onQueryChange = { searchQuery = it })
        }
        item(key = "records_filter_chips", contentType = "filter_row") {
          LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(NextToolsSpacing.chipHorizontalGap),
          ) {
            items(items = RecordFilterCategories, key = { it.first }, contentType = { "category_chip" }) { (key, label) ->
              TactileFilterChip(
                selected = selectedCategory == key,
                onClick = { selectedCategory = key },
                label = { Text(label, style = MaterialTheme.typography.labelMedium) },
              )
            }
          }
        }
        item(key = "records_date_presets", contentType = "date_filter_row") {
          RecordsDatePresetRow(
            selectedPreset = selectedDatePreset,
            exactEpochDay = exactEpochDay,
            todayEpochDay = todayEpochDay,
            onSelectPreset = { preset ->
              selectedDatePresetName = preset.name
              if (preset != RecordDatePreset.FECHA_EXACTA) exactEpochDay = null
            },
            onOpenDatePicker = { showDatePicker = true },
          )
        }
        if (dateGroups.size > 1) {
          item(key = "records_group_summary", contentType = "group_summary") {
            val allOpen = activeExpandedDays.size >= dateGroups.size
            Row(
              modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = "$totalFilteredCount resultados en ${dateGroups.size} días",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              TactileTextButton(
                onClick = {
                  expandedDays = if (allOpen) emptySet() else dateGroups.map { it.epochDay }.toSet()
                },
              ) {
                Text(if (allOpen) "Plegar días" else "Abrir todos", style = MaterialTheme.typography.labelMedium)
              }
            }
          }
        }
      }

      if (dateGroups.isEmpty()) {
        item(key = "records_empty", contentType = "empty_card") {
          GuidedEmptyStateCard(
            icon = NextToolsIcons.HistoryRecords,
            title = if (records.isEmpty()) "Tu bitácora privada está lista" else "Sin registros que coincidan",
            description =
              if (records.isEmpty()) {
                "Guarda tu primera revisión para comparar batería, temperatura, espacio y pruebas de red a lo largo del tiempo."
              } else {
                "Prueba otra fecha, cambia la categoría o limpia la búsqueda para ver tus registros guardados."
              },
            hints =
              if (records.isEmpty()) {
                listOf("Todo se guarda 100 % en tu teléfono", "Permite comparar antes vs. después y exportar a PDF o Excel")
              } else emptyList(),
            actionLabel = if (records.isEmpty()) "Guardar primera revisión" else if (hasActiveFilter) "Quitar filtros" else null,
            onAction =
              if (records.isEmpty()) {
                onCaptureNewSnapshot
              } else if (hasActiveFilter) {
                {
                  selectedCategory = "TODAS"; selectedDatePresetName = RecordDatePreset.TODAS.name
                  exactEpochDay = null; searchQuery = ""
                }
              } else null,
          )
        }
      } else {
        dateGroups.forEach { group ->
          val isExpanded = group.epochDay in activeExpandedDays
          item(key = "day_header_${group.epochDay}", contentType = "date_group_header") {
            RecordDateGroupHeader(
              label = group.label,
              count = group.records.size,
              expanded = isExpanded,
              onToggle = {
                val base = activeExpandedDays
                expandedDays = if (isExpanded) base - group.epochDay else base + group.epochDay
              },
            )
          }
          if (isExpanded) {
            val showAllForDay = group.epochDay in expandedLimitDays
            val visibleRecords =
              if (showAllForDay) group.records
              else group.records.take(RecordsHistoryFilter.DEFAULT_VISIBLE_PER_DAY)
            val remaining = group.records.size - visibleRecords.size

            if (isTablet) {
              val pairs = visibleRecords.chunked(2)
              items(
                items = pairs,
                key = { pair -> "rec_pair_${pair.first().id}_${pair.getOrNull(1)?.id ?: 0L}" },
                contentType = { "diagnostic_record_pair" },
              ) { pair ->
                AdaptiveTwoColumnCardPair(
                  isTablet = true,
                  first = { DiagnosticRecordCard(pair[0], dateFormat, onShareRecord, onDeleteRecord) },
                  second = {
                    val second = pair.getOrNull(1)
                    if (second != null) DiagnosticRecordCard(second, dateFormat, onShareRecord, onDeleteRecord)
                    else Box(modifier = Modifier.fillMaxWidth())
                  },
                )
              }
            } else {
              items(items = visibleRecords, key = { it.id }, contentType = { "diagnostic_record_card" }) { record ->
                DiagnosticRecordCard(record, dateFormat, onShareRecord, onDeleteRecord)
              }
            }

            if (remaining > 0) {
              item(key = "day_more_${group.epochDay}", contentType = "date_group_more") {
                TactileOutlinedButton(onClick = { expandedLimitDays = expandedLimitDays + group.epochDay }, modifier = Modifier.fillMaxWidth()) {
                  Text("Mostrar $remaining más de ${group.label}", style = MaterialTheme.typography.labelLarge)
                }
              }
            }
          }
        }
      }
      if (hasMoreRecords || isLoadingMoreRecords) {
        item(key = "records_load_more_footer", contentType = "load_more_footer") {
          TactileOutlinedButton(onClick = onLoadMoreRecords, enabled = !isLoadingMoreRecords, modifier = Modifier.fillMaxWidth()) {
            Text(
              text = if (isLoadingMoreRecords) "Cargando más registros..." else "Cargar registros anteriores",
              style = MaterialTheme.typography.labelLarge,
            )
          }
        }
      }
    }
  }
}

@Preview(showBackground = true)
@Composable
private fun RecordsScreenPreview() {
  NextToolsTheme(dynamicColor = false) {
    LiquidGlassBackground {
      RecordsScreen(emptyList(), {}, onExportJsonFile = {}, onExportCsvFile = {}, onDeleteRecord = {}, onClearAllRecords = {})
    }
  }
}
