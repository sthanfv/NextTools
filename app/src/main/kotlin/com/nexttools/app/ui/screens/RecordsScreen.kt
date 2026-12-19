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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nexttools.app.data.storage.DiagnosticDatabase
import com.nexttools.app.domain.model.DiagnosticRecord
import com.nexttools.app.ui.components.AdaptiveActionRow
import com.nexttools.app.ui.components.AdaptiveScreenContainer
import com.nexttools.app.ui.components.AdaptiveTwoColumnCardPair
import com.nexttools.app.ui.components.CollapsibleGlassCard
import com.nexttools.app.ui.components.CompactButtonPadding
import com.nexttools.app.ui.components.ExpandableTechnicalSection
import com.nexttools.app.ui.components.GlassCard
import com.nexttools.app.ui.components.LiquidGlassBackground
import com.nexttools.app.ui.components.MetricKeyValueRow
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
import java.util.Date
import java.util.Locale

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
 * Pestaña 4 (Historial): Exportación PDF/CSV/JSON agrupada bajo acordeón limpio,
 * comparador colapsable Antes vs. Después y registros con espacios en blanco optimizados.
 */
@Composable
fun RecordsScreen(
  records: List<DiagnosticRecord>,
  onCaptureNewSnapshot: () -> Unit,
  onExportPdfReport: () -> Unit = {},
  onExportJsonFile: () -> Unit,
  onExportCsvFile: () -> Unit,
  onShareRecord: (DiagnosticRecord) -> Unit = {},
  onDeleteRecord: (Long) -> Unit,
  onClearAllRecords: () -> Unit,
  redactSensitiveOnExport: Boolean = true,
  onToggleRedactSensitiveOnExport: (Boolean) -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val dateFormat = remember { SimpleDateFormat("dd/MM/yyyy • h:mm a", Locale.getDefault()) }
  var selectedCategory by rememberSaveable { mutableStateOf("TODAS") }
  var showClearConfirmDialog by rememberSaveable { mutableStateOf(false) }

  val filteredRecords =
    remember(records, selectedCategory) {
      if (selectedCategory == "TODAS") records
      else records.filter { it.category.equals(selectedCategory, ignoreCase = true) }
    }
  val recordPairs = remember(filteredRecords) { filteredRecords.chunked(2) }

  val comparisonPair =
    remember(records) {
      val comparable =
        records
          .filter { it.category.equals("REVISIÓN", ignoreCase = true) }
          .mapNotNull { DiagnosticDatabase.extractComparableMetrics(it) }
      if (comparable.size >= 2) comparable[0] to comparable[1] else null
    }

  if (showClearConfirmDialog) {
    AlertDialog(
      onDismissRequest = { showClearConfirmDialog = false },
      shape = MaterialTheme.shapes.extraLarge,
      title = { Text("¿Vaciar todo el Historial?", style = MaterialTheme.typography.titleLarge) },
      text = {
        Text(
          text = "Se eliminarán permanentemente los ${records.size} registros guardados en este dispositivo.",
          style = MaterialTheme.typography.bodyMedium,
        )
      },
      confirmButton = {
        TactileButton(
          onClick = {
            showClearConfirmDialog = false
            onClearAllRecords()
          },
          hapticType = TactileFeedbackType.REJECT,
        ) {
          Text("Sí, vaciar", style = MaterialTheme.typography.labelLarge)
        }
      },
      dismissButton = {
        TactileTextButton(onClick = { showClearConfirmDialog = false }) {
          Text("Cancelar", style = MaterialTheme.typography.labelLarge)
        }
      },
    )
  }

  AdaptiveScreenContainer(modifier = modifier) { isTablet ->
    val headerCard: @Composable () -> Unit = {
      GlassCard(
        title = "Mi Historial Privado",
        subtitle = if (records.isEmpty()) "Almacenamiento 100 % local" else "${records.size} registros guardados",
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
          TactileFilledTonalButton(onClick = onExportPdfReport, modifier = Modifier.fillMaxWidth()) {
            Text("Exportar informe PDF", style = MaterialTheme.typography.labelLarge, maxLines = 1)
          }
          Spacer(modifier = Modifier.height(10.dp))
          AdaptiveActionRow(
            primary = { mod ->
              TactileOutlinedButton(onClick = onExportCsvFile, modifier = mod, contentPadding = CompactButtonPadding) {
                Text("Excel (CSV)", style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
              }
            },
            secondary = { mod ->
              TactileOutlinedButton(onClick = onExportJsonFile, modifier = mod, contentPadding = CompactButtonPadding) {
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
      modifier = Modifier.fillMaxSize(),
      contentPadding = adaptiveListContentPadding(),
      verticalArrangement = Arrangement.spacedBy(NextToolsSpacing.sectionGap),
    ) {
      // 1 y 2. Panel principal + Comparador Antes vs. Después (en 2 columnas en pantallas grandes)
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
                summaryBadge = String.format(Locale.getDefault(), "%+d%% bat", batDelta),
                initialExpanded = isTablet,
              ) {
                MetricKeyValueRow("Batería", String.format(Locale.getDefault(), "%d%% (%+d%%)", latest.batteryPercent, batDelta))
                MetricKeyValueRow("Temperatura", String.format(Locale.getDefault(), "%.1f °C (%+.1f °C)", latest.batteryTempCelsius, tempDelta))
                MetricKeyValueRow("Uso de RAM", String.format(Locale.getDefault(), "%.0f%% (%+.0f%%)", latest.ramUsagePercent, ramDelta))
                MetricKeyValueRow("Espacio Libre", String.format(Locale.getDefault(), "%.1f GB (%+.2f GB)", latest.freeStorageGb, storageDelta))
              }
            },
          )
        }
      } else {
        item(key = "records_header", contentType = "records_header") { headerCard() }
      }

      // 3. Filtros por Categoría
      if (records.isNotEmpty()) {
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
      }

      // 4. Listado de Registros con Detalle Desplegable y Compartir
      if (filteredRecords.isEmpty()) {
        item(key = "records_empty", contentType = "empty_card") {
          GlassCard(
            title = if (records.isEmpty()) "Sin revisiones todavía" else "Sin registros en esta categoría",
            subtitle = "Tus datos permanecen siempre en este dispositivo",
          ) {
            Text(
              text =
                if (records.isEmpty()) {
                  "Guarda una captura de tu equipo, un chequeo técnico, un punto GPS o una prueba de red para iniciar tu bitácora."
                } else {
                  "Selecciona «Todas» arriba para ver todo tu historial."
                },
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      } else if (isTablet) {
        items(
          items = recordPairs,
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
        items(items = filteredRecords, key = { it.id }, contentType = { "diagnostic_record_card" }) { record ->
          DiagnosticRecordCard(record, dateFormat, onShareRecord, onDeleteRecord)
        }
      }
    }
  }
}

@Composable
private fun DiagnosticRecordCard(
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

@Preview(showBackground = true)
@Composable
private fun RecordsScreenPreview() {
  NextToolsTheme(dynamicColor = false) {
    LiquidGlassBackground {
      RecordsScreen(
        records = emptyList(),
        onCaptureNewSnapshot = {},
        onExportJsonFile = {},
        onExportCsvFile = {},
        onDeleteRecord = {},
        onClearAllRecords = {},
      )
    }
  }
}
