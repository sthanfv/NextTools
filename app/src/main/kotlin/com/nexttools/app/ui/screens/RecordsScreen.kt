package com.nexttools.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nexttools.app.data.storage.DiagnosticDatabase
import com.nexttools.app.domain.model.DiagnosticRecord
import com.nexttools.app.ui.components.AdaptiveScreenContainer
import com.nexttools.app.ui.components.ExpandableTechnicalSection
import com.nexttools.app.ui.components.GlassCard
import com.nexttools.app.ui.components.LiquidGlassBackground
import com.nexttools.app.ui.components.MetricKeyValueRow
import com.nexttools.app.ui.theme.NextToolsTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Pestaña 4 (Historial — v1.5.0): Exportación PDF técnica nativa, CSV seguro, JSON,
 * filtros por categoría (incluyendo Chequeos), comparador Antes vs. Después y compartir nativo.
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
      title = { Text("¿Vaciar todo el Historial?") },
      text = {
        Text(
          "Se eliminarán de forma permanente los ${records.size} registros guardados en este dispositivo. Esta acción no se puede deshacer."
        )
      },
      confirmButton = {
        Button(
          onClick = {
            showClearConfirmDialog = false
            onClearAllRecords()
          }
        ) {
          Text("Sí, vaciar")
        }
      },
      dismissButton = {
        TextButton(onClick = { showClearConfirmDialog = false }) {
          Text("Cancelar")
        }
      },
    )
  }

  AdaptiveScreenContainer(modifier = modifier) { _ ->
    LazyColumn(
      modifier = Modifier.fillMaxSize(),
      contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 104.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      // 1. Panel de acciones y exportación (PDF Técnico + CSV + JSON)
      item {
        GlassCard(
          title = "Mi Historial Privado",
          subtitle =
            if (records.isEmpty()) "Guarda el estado actual de tu equipo o genera un reporte técnico PDF"
            else "${records.size} registros guardados en la memoria privada de tu equipo",
        ) {
          Button(onClick = onCaptureNewSnapshot, modifier = Modifier.fillMaxWidth()) {
            Text("Guardar Estado de mi Equipo Ahora")
          }
          Spacer(modifier = Modifier.height(8.dp))
          FilledTonalButton(onClick = onExportPdfReport, modifier = Modifier.fillMaxWidth()) {
            Text("Exportar Reporte Técnico (PDF)")
          }
          Spacer(modifier = Modifier.height(8.dp))
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            OutlinedButton(onClick = onExportCsvFile, modifier = Modifier.weight(1f)) {
              Text("Excel (CSV)")
            }
            OutlinedButton(onClick = onExportJsonFile, modifier = Modifier.weight(1f)) {
              Text("Respaldo JSON")
            }
          }
          if (records.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(
              onClick = { showClearConfirmDialog = true },
              modifier = Modifier.fillMaxWidth(),
            ) {
              Text("Vaciar Todo el Historial")
            }
          }
        }
      }

      // 2. Comparador Automático Antes vs. Después (cuando hay >= 2 revisiones)
      if (comparisonPair != null) {
        val (latest, previous) = comparisonPair
        val batDelta = latest.batteryPercent - previous.batteryPercent
        val tempDelta = latest.batteryTempCelsius - previous.batteryTempCelsius
        val ramDelta = latest.ramUsagePercent - previous.ramUsagePercent
        val storageDelta = latest.freeStorageGb - previous.freeStorageGb

        item {
          GlassCard(
            title = "Comparador: Última vs. Anterior",
            subtitle = "Evolución rápida entre tus dos revisiones generales más recientes",
          ) {
            MetricKeyValueRow(
              "Cambio de Batería",
              String.format(Locale.getDefault(), "%d%% (%+d%%)", latest.batteryPercent, batDelta),
            )
            MetricKeyValueRow(
              "Cambio de Temperatura",
              String.format(Locale.getDefault(), "%.1f °C (%+.1f °C)", latest.batteryTempCelsius, tempDelta),
            )
            MetricKeyValueRow(
              "Uso de RAM",
              String.format(Locale.getDefault(), "%.0f%% (%+.0f%%)", latest.ramUsagePercent, ramDelta),
            )
            MetricKeyValueRow(
              "Espacio Libre",
              String.format(Locale.getDefault(), "%.1f GB (%+.2f GB)", latest.freeStorageGb, storageDelta),
            )
          }
        }
      }

      // 3. Filtros por Categoría (incluye Chequeo Técnico)
      if (records.isNotEmpty()) {
        item {
          val categories =
            listOf(
              "TODAS" to "Todas",
              "REVISIÓN" to "Equipo",
              "CHEQUEO" to "Chequeos",
              "RED" to "Internet",
              "UBICACIÓN" to "GPS",
            )
          LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            items(categories) { (key, label) ->
              FilterChip(
                selected = selectedCategory == key,
                onClick = { selectedCategory = key },
                label = { Text(label) },
              )
            }
          }
        }
      }

      // 4. Listado de Registros con Detalle Desplegable y Compartir
      if (filteredRecords.isEmpty()) {
        item {
          GlassCard(
            title = if (records.isEmpty()) "Sin revisiones guardadas todavía" else "Sin registros en esta categoría",
            subtitle = "Ningún dato sale a Internet: todo permanece en tu dispositivo",
          ) {
            Text(
              text =
                if (records.isEmpty()) {
                  "Pulsa 'Guardar Estado de mi Equipo Ahora', realiza un 'Chequeo Técnico', guarda un punto GPS o una prueba de Internet para crear tu bitácora."
                } else {
                  "Selecciona 'Todas' arriba para volver a ver todo tu historial."
                },
              style = MaterialTheme.typography.bodyMedium,
            )
          }
        }
      } else {
        items(filteredRecords, key = { it.id }) { record ->
          GlassCard(
            title = record.title,
            subtitle = "${record.category} • ${dateFormat.format(Date(record.createdAtMs))}",
          ) {
            Text(
              text = record.summary,
              style = MaterialTheme.typography.bodyMedium,
              fontWeight = FontWeight.Medium,
            )
            Spacer(modifier = Modifier.height(8.dp))
            ExpandableTechnicalSection(toggleTitle = "Ver datos completos del registro") {
              Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.7f),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth(),
              ) {
                Text(
                  text = record.payloadJson,
                  style = MaterialTheme.typography.bodySmall,
                  fontFamily = FontFamily.Monospace,
                  modifier = Modifier.fillMaxWidth().padding(10.dp),
                )
              }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.End,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              TextButton(onClick = { onShareRecord(record) }) {
                Text("Compartir")
              }
              TextButton(onClick = { onDeleteRecord(record.id) }) {
                Text("Eliminar", color = MaterialTheme.colorScheme.error)
              }
            }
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
