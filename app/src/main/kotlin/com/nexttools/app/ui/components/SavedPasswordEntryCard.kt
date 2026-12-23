package com.nexttools.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexttools.app.data.security.SavedPasswordEntry
import java.text.SimpleDateFormat
import java.util.Date

/**
 * Tarjeta individual de una clave guardada en la bóveda local cifrada, con controles protegidos
 * contra pulsaciones repetidas mientras se ejecuta una mutación en segundo plano.
 */
@Composable
internal fun SavedPasswordEntryCard(
  entry: SavedPasswordEntry,
  isRevealed: Boolean,
  isEditing: Boolean,
  isMutating: Boolean,
  editingLabel: String,
  onToggleReveal: () -> Unit,
  onCopy: () -> Unit,
  onStartEdit: () -> Unit,
  onEditingLabelChange: (String) -> Unit,
  onSaveEdit: () -> Unit,
  onCancelEdit: () -> Unit,
  onDelete: () -> Unit,
) {
  val locale = LocalLocale.current.platformLocale
  val dateText =
    remember(entry.createdAtMs, locale) {
      SimpleDateFormat("d MMM yyyy • HH:mm", locale).format(Date(entry.createdAtMs))
    }
  Surface(
    shape = MaterialTheme.shapes.small,
    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
      if (isEditing) {
        OutlinedTextField(
          value = editingLabel,
          onValueChange = onEditingLabelChange,
          label = { Text("Nombre (ej. Correo, Banco)") },
          singleLine = true,
          shape = MaterialTheme.shapes.small,
          modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          TactileFilledTonalButton(
            enabled = !isMutating,
            onClick = onSaveEdit,
            contentPadding = CompactButtonPadding,
          ) {
            Text("Guardar", maxLines = 1)
          }
          TactileTextButton(enabled = !isMutating, onClick = onCancelEdit) {
            Text("Cancelar", maxLines = 1)
          }
        }
      } else {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              entry.label,
              style = MaterialTheme.typography.labelLarge,
              fontWeight = FontWeight.SemiBold,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              "${entry.modeLabel} • ${entry.entropyBits} bits • $dateText",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          TactileTextButton(enabled = !isMutating, onClick = onStartEdit) {
            Text("Nombre", style = MaterialTheme.typography.labelSmall)
          }
        }
      }
      Text(
        text = if (isRevealed) entry.secret else "•".repeat(entry.secret.length.coerceIn(10, 20)),
        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
        color = MaterialTheme.colorScheme.onSurface,
      )
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        TactileFilledTonalButton(
          onClick = onCopy,
          modifier = Modifier.weight(1f),
          contentPadding = CompactButtonPadding,
        ) {
          Icon(NextToolsIcons.Copy, contentDescription = null, modifier = Modifier.size(14.dp))
          Spacer(modifier = Modifier.width(4.dp))
          Text("Copiar", style = MaterialTheme.typography.labelSmall, maxLines = 1)
        }
        TactileOutlinedButton(
          onClick = onToggleReveal,
          modifier = Modifier.weight(1f),
          contentPadding = CompactButtonPadding,
        ) {
          Text(if (isRevealed) "Ocultar" else "Ver", style = MaterialTheme.typography.labelSmall, maxLines = 1)
        }
        TactileTextButton(enabled = !isMutating, onClick = onDelete) {
          Text("Borrar", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error, maxLines = 1)
        }
      }
    }
  }
}
