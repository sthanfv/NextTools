package com.nexttools.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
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
import com.nexttools.app.ui.components.AdaptiveScreenContainer
import com.nexttools.app.ui.components.GlassCard
import com.nexttools.app.ui.components.LiquidGlassBackground
import com.nexttools.app.ui.theme.NextToolsTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Pestaña 4 (Historial): Revisiones guardadas localmente con contenedor adaptativo para Celular y Tablet.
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
  val dateFormat = remember { SimpleDateFormat("dd/MM/yyyy • h:mm a", Locale.getDefault()) }

  AdaptiveScreenContainer(modifier = modifier) { _ ->
    LazyColumn(
      modifier = Modifier.fillMaxSize(),
      contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      item {
        GlassCard(
          title = "Mi Historial Privado",
          subtitle =
            if (records.isEmpty()) "Guarda el estado actual de tu equipo para compararlo con el tiempo"
            else "${records.size} registros guardados en la memoria privada de tu equipo",
        ) {
          Button(onClick = onCaptureNewSnapshot, modifier = Modifier.fillMaxWidth()) {
            Text("Guardar Estado de mi Equipo Ahora")
          }
          Spacer(modifier = Modifier.height(10.dp))
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            FilledTonalButton(onClick = onExportCsvFile, modifier = Modifier.weight(1f)) {
              Text("Guardar para Excel")
            }
            FilledTonalButton(onClick = onExportJsonFile, modifier = Modifier.weight(1f)) {
              Text("Respaldo Completo")
            }
          }
          if (records.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(onClick = onClearAllRecords, modifier = Modifier.fillMaxWidth()) {
              Text("Vaciar Todo el Historial")
            }
          }
        }
      }

      if (records.isEmpty()) {
        item {
          GlassCard(
            title = "Sin revisiones guardadas todavía",
            subtitle = "Ningún dato sale a Internet: todo permanece en tu dispositivo",
          ) {
            Text(
              text = "Pulsa 'Guardar Estado de mi Equipo Ahora' o 'Guardar Lugar' en la sección Herramientas para crear tu bitácora y exportarla cuando quieras.",
              style = MaterialTheme.typography.bodyMedium,
            )
          }
        }
      } else {
        items(records, key = { it.id }) { record ->
          GlassCard(
            title = record.title,
            subtitle = "${record.category} • ${dateFormat.format(Date(record.createdAtMs))}",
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
