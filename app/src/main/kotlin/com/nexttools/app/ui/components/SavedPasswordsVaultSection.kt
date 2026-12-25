package com.nexttools.app.ui.components

import android.app.Activity
import android.os.Build
import android.os.CancellationSignal
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nexttools.app.data.security.DeviceLockAuthenticator
import com.nexttools.app.data.security.LocalPasswordVaultStore
import com.nexttools.app.data.security.SavedPasswordEntry
import com.nexttools.app.data.security.VaultReadResult
import com.nexttools.app.ui.theme.NextToolsSpacing
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Pestaña «Guardadas» de *Claves y Mensajes*: bóveda 100 % local cifrada con `AndroidKeyStore`
 * (`AES-256-GCM + RSA-2048 OAEP`) protegida por el mismo desbloqueo del teléfono (huella, rostro, PIN o patrón).
 */
@Composable
internal fun SavedPasswordsVaultSection(
  onNotify: (String) -> Unit,
  onCopySensitive: (String, String) -> Unit,
  autoUnlockNonce: Long = 0L,
) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  val scope = rememberCoroutineScope()
  val lockEpoch = remember { AtomicLong(0L) }
  var activeVaultJob by remember { mutableStateOf<Job?>(null) }
  var isMutating by remember { mutableStateOf(false) }
  var isDeviceSecure by remember { mutableStateOf(DeviceLockAuthenticator.isDeviceSecure(context)) }
  var isUnlocked by remember { mutableStateOf(false) }
  var entries by remember { mutableStateOf<List<SavedPasswordEntry>>(emptyList()) }
  var vaultReadError by remember { mutableStateOf<String?>(null) }
  var searchQuery by remember { mutableStateOf("") }
  var revealedId by remember { mutableStateOf<String?>(null) }
  var editingId by remember { mutableStateOf<String?>(null) }
  var editingLabel by remember { mutableStateOf("") }
  var showClearAllConfirm by remember { mutableStateOf(false) }
  var activeSignal by remember { mutableStateOf<CancellationSignal?>(null) }
  var isLegacyAuthPending by remember { mutableStateOf(false) }
  var lastHandledAutoUnlockNonce by remember { mutableLongStateOf(0L) }

  fun lockVaultInMemory() {
    lockEpoch.incrementAndGet()
    activeVaultJob?.cancel()
    activeVaultJob = null
    isMutating = false
    isUnlocked = false
    entries = emptyList()
    vaultReadError = null
    searchQuery = ""
    revealedId = null
    editingId = null
    editingLabel = ""
    showClearAllConfirm = false
  }

  fun applyVaultResult(result: VaultReadResult, onSuccessExtra: () -> Unit = {}) {
    when (result) {
      is VaultReadResult.Success -> {
        vaultReadError = null
        entries = result.entries
        isUnlocked = true
        onSuccessExtra()
      }
      is VaultReadResult.AuthRequired -> {
        lockVaultInMemory()
        onNotify(result.reason)
      }
      is VaultReadResult.ReadError -> {
        vaultReadError = result.reason
        entries = emptyList()
        isUnlocked = true
      }
    }
  }

  fun loadUnlockedEntries() {
    if (isMutating) return
    val opEpoch = lockEpoch.get()
    activeVaultJob?.cancel()
    activeVaultJob =
      scope.launch {
        val result = withContext(Dispatchers.IO) { LocalPasswordVaultStore.loadEntriesResult(context) }
        if (lockEpoch.get() != opEpoch) return@launch
        applyVaultResult(result)
      }
  }

  fun runVaultMutation(action: () -> VaultReadResult, onSuccessExtra: () -> Unit = {}) {
    if (isMutating) return
    val opEpoch = lockEpoch.get()
    isMutating = true
    activeVaultJob?.cancel()
    activeVaultJob =
      scope.launch {
        try {
          val result = withContext(Dispatchers.IO) { action() }
          if (lockEpoch.get() != opEpoch) return@launch
          applyVaultResult(result, onSuccessExtra)
        } finally {
          if (lockEpoch.get() == opEpoch) {
            isMutating = false
          }
        }
      }
  }

  val legacyAuthLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
      isLegacyAuthPending = false
      if (result.resultCode == Activity.RESULT_OK) {
        loadUnlockedEntries()
      } else {
        onNotify("Desbloqueo cancelado.")
      }
    }

  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      when (event) {
        Lifecycle.Event.ON_RESUME -> isDeviceSecure = DeviceLockAuthenticator.isDeviceSecure(context)
        Lifecycle.Event.ON_PAUSE -> {
          // Solo bloquea una bóveda ya abierta o con carga activa; evita cancelar BiometricPrompt en MIUI/HyperOS
          if (isUnlocked || activeVaultJob?.isActive == true) lockVaultInMemory()
        }
        Lifecycle.Event.ON_STOP -> {
          activeSignal?.cancel()
          activeSignal = null
          lockVaultInMemory()
        }
        else -> Unit
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      activeSignal?.cancel()
      activeSignal = null
      isLegacyAuthPending = false
      lockVaultInMemory()
      lifecycleOwner.lifecycle.removeObserver(observer)
    }
  }

  fun requestUnlock() {
    if (activeSignal != null || isLegacyAuthPending) return
    val secureNow = DeviceLockAuthenticator.isDeviceSecure(context)
    isDeviceSecure = secureNow
    if (!secureNow) {
      onNotify("Activa primero una huella, PIN o patrón en los ajustes de tu teléfono.")
      return
    }
    val title = "Bóveda de claves guardadas"
    val subtitle = "Usa tu huella, rostro, PIN o patrón del teléfono"
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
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
      isLegacyAuthPending = true
      if (runCatching { legacyAuthLauncher.launch(intent) }.isFailure) {
        isLegacyAuthPending = false
        onNotify("No se pudo abrir el desbloqueo del sistema.")
      }
    } else {
      onNotify("No se pudo abrir el desbloqueo del sistema.")
    }
  }

  // Disparo automático único por intención explícita al tocar «Guardadas» (sin bucles al cancelar ni saltos al rotar/reanudar)
  LaunchedEffect(autoUnlockNonce) {
    if (autoUnlockNonce <= 0L || autoUnlockNonce == lastHandledAutoUnlockNonce) return@LaunchedEffect
    lastHandledAutoUnlockNonce = autoUnlockNonce
    if (isUnlocked || activeSignal != null || isLegacyAuthPending) return@LaunchedEffect
    val secureNow = DeviceLockAuthenticator.isDeviceSecure(context)
    isDeviceSecure = secureNow
    if (!secureNow) return@LaunchedEffect
    delay(140L)
    if (
      lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
        !isUnlocked &&
        activeSignal == null &&
        !isLegacyAuthPending
    ) {
      requestUnlock()
    }
  }

  if (showClearAllConfirm) {
    AlertDialog(
      onDismissRequest = { showClearAllConfirm = false },
      title = { Text("¿Vaciar toda la bóveda?") },
      text = {
        Text(
          "Se eliminarán permanentemente todas las claves guardadas en este teléfono. Esta acción no se puede deshacer.",
          style = MaterialTheme.typography.bodyMedium,
        )
      },
      confirmButton = {
        TactileButton(
          enabled = !isMutating,
          onClick = {
            if (isMutating) return@TactileButton
            showClearAllConfirm = false
            runVaultMutation(
              action = {
                LocalPasswordVaultStore.clearAll(context)
                if (LocalPasswordVaultStore.hasSavedFile(context)) {
                  VaultReadResult.ReadError("No se pudo eliminar el archivo cifrado de la bóveda.")
                } else {
                  VaultReadResult.Success(emptyList())
                }
              },
              onSuccessExtra = {
                revealedId = null
                editingId = null
                editingLabel = ""
                onNotify("Bóveda local vaciada por completo.")
              },
            )
          },
        ) {
          Text("Sí, vaciar")
        }
      },
      dismissButton = {
        TactileTextButton(onClick = { showClearAllConfirm = false }) { Text("Cancelar") }
      },
    )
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

    if (vaultReadError != null) {
      Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            text = vaultReadError.orEmpty(),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onErrorContainer,
          )
          TactileOutlinedButton(
            onClick = { showClearAllConfirm = true },
            modifier = Modifier.fillMaxWidth(),
            contentPadding = CompactButtonPadding,
          ) {
            Text("Restablecer bóveda cifrada", maxLines = 1, overflow = TextOverflow.Ellipsis)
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
        val q = LocalPasswordVaultStore.normalizeSearchText(searchQuery)
        if (q.isEmpty()) entries
        else {
          entries.filter {
            LocalPasswordVaultStore.normalizeSearchText(it.label).contains(q) ||
              LocalPasswordVaultStore.normalizeSearchText(it.modeLabel).contains(q)
          }
        }
      }

    filtered.forEach { entry ->
      SavedPasswordEntryCard(
        entry = entry,
        isRevealed = revealedId == entry.id,
        isEditing = editingId == entry.id,
        isMutating = isMutating,
        editingLabel = editingLabel,
        onToggleReveal = { revealedId = if (revealedId == entry.id) null else entry.id },
        onCopy = {
          onCopySensitive(entry.secret, entry.label)
          onNotify("Copiada. Se borrará sola del portapapeles en 45 s.")
        },
        onStartEdit = {
          editingId = entry.id
          editingLabel = entry.label
        },
        onEditingLabelChange = { editingLabel = it.take(48) },
        onSaveEdit = {
          val labelSnap = editingLabel
          runVaultMutation(
            action = { LocalPasswordVaultStore.renameEntryResult(context, entry.id, labelSnap) },
            onSuccessExtra = { editingId = null },
          )
        },
        onCancelEdit = { editingId = null },
        onDelete = {
          runVaultMutation(
            action = { LocalPasswordVaultStore.deleteEntryResult(context, entry.id) },
            onSuccessExtra = {
              if (revealedId == entry.id) revealedId = null
              onNotify("Clave eliminada de la bóveda.")
            },
          )
        },
      )
    }

    Spacer(modifier = Modifier.height(NextToolsSpacing.microGap))
    TactileOutlinedButton(
      enabled = !isMutating,
      onClick = { showClearAllConfirm = true },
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
