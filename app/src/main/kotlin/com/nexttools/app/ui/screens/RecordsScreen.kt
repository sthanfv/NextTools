package com.nexttools.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nexttools.app.domain.model.DiagnosticRecord
import com.nexttools.app.ui.components.SectionCard
import com.nexttools.app.ui.theme.NextToolsTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Pantalla del Módulo 4: Base de datos SQLite local y exportación real de archivos (.json / .csv) al teléfono.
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
) {
  val dateFormat = remember { SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.getDefault()) }

  LazyColumn(
    modifier = modifier.fillMaxSize(),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    item {
      SectionCard(
        title = "Almacenamiento SQLite y Exportación",
        subtitle = "${records.size} registros persistidos en nexttools_diagnostics.db",
      ) {
        Button(onClick = onCaptureNewSnapshot, modifier = Modifier.fillMaxWidth()) {
          Text("Capturar Nueva Instantánea Completa")
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          FilledTonalButton(onClick = onExportJsonFile, modifier = Modifier.weight(1f)) {
            Text("Exportar .JSON")
          }
          FilledTonalButton(onClick = onExportCsvFile, modifier = Modifier.weight(1f)) {
            Text("Exportar .CSV")
          }
        }
        if (records.isNotEmpty()) {
          Spacer(modifier = Modifier.height(6.dp))
          OutlinedButton(onClick = onClearAllRecords, modifier = Modifier.fillMaxWidth()) {
            Text("Vaciar Historial SQLite")
          }
        }
      }
    }

    if (records.isEmpty()) {
      item {
        SectionCard(
          title = "Sin registros guardados aún",
          subtitle = "Base de datos SQLite lista para escribir",
        ) {
          Text(
            text = "Pulsa 'Capturar Nueva Instantánea Completa' o guarda un punto desde Sensores/Hardware para almacenarlo permanentemente y exportarlo a tus archivos.",
            style = MaterialTheme.typography.bodyMedium,
          )
        }
      }
    } else {
      items(records, key = { it.id }) { record ->
        SectionCard(
          title = "[${record.category}] ${record.title}",
          subtitle = "ID #${record.id} • ${dateFormat.format(Date(record.createdAtMs))}",
        ) {
          Text(
            text = record.summary,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
          )
          Spacer(modifier = Modifier.height(4.dp))
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            TextButton(onClick = { onDeleteRecord(record.id) }) {
              Text("Eliminar registro", color = MaterialTheme.colorScheme.error)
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
    Column {
      RecordsScreen(
        records =
          listOf(
            DiagnosticRecord(
              id = 1L,
              createdAtMs = 1_765_000_000_000L,
              category = "AUDITORÍA",
              title = "Instantánea Integral del Sistema",
              summary = "Xiaomi Redmi Note 10 Pro | Batería 84% (31.4°C) | Red: Wi-Fi",
              payloadJson = "{}",
            )
          ),
        onCaptureNewSnapshot = {},
        onExportJsonFile = {},
        onExportCsvFile = {},
        onDeleteRecord = {},
        onClearAllRecords = {},
      )
    }
  }
}
