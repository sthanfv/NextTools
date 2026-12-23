package com.nexttools.app.ui.components

import android.app.Activity
import android.os.Build
import android.os.CancellationSignal
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nexttools.app.data.security.DeviceLockAuthenticator
import com.nexttools.app.data.security.LocalPasswordVaultStore
import com.nexttools.app.data.security.SavedPasswordEntry
import com.nexttools.app.ui.theme.NextToolsSpacing
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Pestaña «Guardadas» de *Claves y Mensajes*: bóveda 100 % local cifrada con `AndroidKeyStore`
 * (`AES-256-GCM`) protegida por el mismo desbloqueo del teléfono (huella, rostro, PIN o patrón).
 */
@Composable
internal fun SavedPasswordsVaultSection(
  onNotify: (String) -> Unit,
  onCopySensitive: (String, String) -> Unit,
) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  val scope = rememberCoroutineScope()
  val isDeviceSecure = remember { DeviceLockAuthenticator.isDeviceSecure(context) }
  var isUnlocked by remember { mutableStateOf(false) }
  var entries by remember { mutableStateOf<List<SavedPasswordEntry>>(emptyList()) }
  var searchQuery by remember { mutableStateOf("") }
  var revealedId by remember { mutableStateOf<String?>(null) }
  var editingId by remember { mutableStateOf<String?>(null) }
  var editingLabel by remember { mutableStateOf("") }
  var activeSignal by remember { mutableStateOf<CancellationSignal?>(null) }

  fun loadUnlockedEntries() {
    scope.launch {
      entries = withContext(Dispatchers.IO) { LocalPasswordVaultStore.loadEntries(context) }
      isUnlocked = true
    }
  }

  val legacyAuthLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
      if (result.resultCode == Activity.RESULT_OK) {
        loadUnlockedEntries()
      } else {
        onNotify("Desbloqueo cancelado.")
      }
    }

  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
        activeSignal?.cancel()
        activeSignal = null
        isUnlocked = false
        entries = emptyList()
        revealedId = null
        editingId = null
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      activeSignal?.cancel()
      lifecycleOwner.lifecycle.removeObserver(observer)
    }
  }

  fun requestUnlock() {
    if (!DeviceLockAuthenticator.isDeviceSecure(context)) {
      onNotify("Activa primero una huella, PIN o patrón en los ajustes de tu teléfono.")
      return
    }
    val title = "Bóveda de claves guardadas"
    val subtitle = "Usa tu huella, rostro, PIN o patrón del teléfono"
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      activeSignal?.cancel()
      val signal =
        DeviceLockAuthenticator.authenticateWithBiometricPrompt(
          context = context,
          title = title,
          subtitle = subtitle,
          onAuthenticated = {
            activeSignal = null
            loadUnlockedEntries()
          },
          onFailedOrCancelled = { err ->
            activeSignal = null
            if (!err.isNullOrBlank()) onNotify(err)
          },
        )
      if (signal != null) {
        activeSignal = signal
        return
      }
    }
    val intent = DeviceLockAuthenticator.createLegacyConfirmIntent(context, title, subtitle)
    if (intent != null) {
      legacyAuthLauncher.launch(intent)
    } else {
      onNotify("No se pudo abrir el desbloqueo del sistema.")
    }
  }

  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    if (!isDeviceSecure) {
      Text(
        text = "Para guardar claves de forma segura, primero activa un bloqueo de pantalla (huella, PIN o patrón) en tu teléfono.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      TactileFilledTonalButton(
        onClick = { DeviceLockAuthenticator.openSecuritySettings(context) },
        modifier = Modifier.fillMaxWidth(),
        contentPadding = CompactButtonPadding,
      ) {
        Text("Abrir ajustes de seguridad", maxLines = 1)
      }
      return@Column
    }

    if (!isUnlocked) {
      Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(
          modifier = Modifier.padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
        ) {
          Icon(
            imageVector = NextToolsIcons.Shield,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(28.dp),
          )
          Text(
            text = "Tus claves están cifradas en este teléfono",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text = "Cada vez que copias una clave generada, se guarda protegida. Desbloquea con tu huella, rostro, PIN o patrón del teléfono.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          TactileButton(
            onClick = ::requestUnlock,
            modifier = Modifier.fillMaxWidth(),
            contentPadding = CompactButtonPadding,
          ) {
            Text("Desbloquear con tu teléfono", maxLines = 1)
          }
        }
      }
      return@Column
    }

    if (entries.isEmpty()) {
      Text(
        text = "Aún no tienes claves guardadas. Cuando generes una clave y pulses «Copiar», se guardará aquí cifrada automáticamente.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      return@Column
    }

    OutlinedTextField(
      value = searchQuery,
      onValueChange = { searchQuery = it },
      label = { Text("Buscar por nombre (ej. Correo, Banco)") },
      singleLine = true,
      shape = MaterialTheme.shapes.small,
      modifier = Modifier.fillMaxWidth(),
    )

    val filtered =
      remember(entries, searchQuery) {
        val q = searchQuery.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) entries else entries.filter { it.label.lowercase(Locale.ROOT).contains(q) || it.modeLabel.lowercase(Locale.ROOT).contains(q) }
      }

    filtered.forEach { entry ->
      SavedPasswordEntryCard(
        entry = entry,
        isRevealed = revealedId == entry.id,
        isEditing = editingId == entry.id,
        editingLabel = editingLabel,
        onToggleReveal = { revealedId = if (revealedId == entry.id) null else entry.id },
        onCopy = {
          onCopySensitive(entry.secret, entry.label)
          onNotify("Copiada. Se borrará sola del portapapeles en 45 s.")
        },
        onStartEdit = { editingId = entry.id; editingLabel = entry.label },
        onEditingLabelChange = { editingLabel = it.take(48) },
        onSaveEdit = {
          scope.launch {
            entries = withContext(Dispatchers.IO) { LocalPasswordVaultStore.renameEntry(context, entry.id, editingLabel) }
            editingId = null
          }
        },
        onCancelEdit = { editingId = null },
        onDelete = {
          scope.launch {
            entries = withContext(Dispatchers.IO) { LocalPasswordVaultStore.deleteEntry(context, entry.id) }
            if (revealedId == entry.id) revealedId = null
            onNotify("Clave eliminada de la bóveda.")
          }
        },
      )
    }

    Spacer(modifier = Modifier.height(NextToolsSpacing.microGap))
    TactileOutlinedButton(
      onClick = {
        scope.launch {
          withContext(Dispatchers.IO) { LocalPasswordVaultStore.clearAll(context) }
          entries = emptyList()
          revealedId = null
          onNotify("Bóveda local vaciada por completo.")
        }
      },
      modifier = Modifier.fillMaxWidth(),
      contentPadding = CompactButtonPadding,
    ) {
      Text("Vaciar todas las claves guardadas", maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    Text(
      text = "Solo existen cifradas en este teléfono. Si quitas o pierdes el bloqueo de pantalla, no habrá forma de recuperarlas.",
      style = MaterialTheme.typography.labelSmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}

@Composable
private fun SavedPasswordEntryCard(
  entry: SavedPasswordEntry,
  isRevealed: Boolean,
  isEditing: Boolean,
  editingLabel: String,
  onToggleReveal: () -> Unit,
  onCopy: () -> Unit,
  onStartEdit: () -> Unit,
  onEditingLabelChange: (String) -> Unit,
  onSaveEdit: () -> Unit,
  onCancelEdit: () -> Unit,
  onDelete: () -> Unit,
) {
  val dateText = remember(entry.createdAtMs) {
    SimpleDateFormat("d MMM yyyy • HH:mm", Locale.getDefault()).format(Date(entry.createdAtMs))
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
          TactileFilledTonalButton(onClick = onSaveEdit, contentPadding = CompactButtonPadding) { Text("Guardar", maxLines = 1) }
          TactileTextButton(onClick = onCancelEdit) { Text("Cancelar", maxLines = 1) }
        }
      } else {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
          Column(modifier = Modifier.weight(1f)) {
            Text(entry.label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
              "${entry.modeLabel} • ${entry.entropyBits} bits • $dateText",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          TactileTextButton(onClick = onStartEdit) { Text("Nombre", style = MaterialTheme.typography.labelSmall) }
        }
      }
      Text(
        text = if (isRevealed) entry.secret else "•".repeat(entry.secret.length.coerceIn(10, 20)),
        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
        color = MaterialTheme.colorScheme.onSurface,
      )
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        TactileFilledTonalButton(onClick = onCopy, modifier = Modifier.weight(1f), contentPadding = CompactButtonPadding) {
          Icon(NextToolsIcons.Copy, contentDescription = null, modifier = Modifier.size(14.dp))
          Spacer(modifier = Modifier.width(4.dp))
          Text("Copiar", style = MaterialTheme.typography.labelSmall, maxLines = 1)
        }
        TactileOutlinedButton(onClick = onToggleReveal, modifier = Modifier.weight(1f), contentPadding = CompactButtonPadding) {
          Text(if (isRevealed) "Ocultar" else "Ver", style = MaterialTheme.typography.labelSmall, maxLines = 1)
        }
        TactileTextButton(onClick = onDelete) {
          Text("Borrar", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error, maxLines = 1)
        }
      }
    }
  }
}
