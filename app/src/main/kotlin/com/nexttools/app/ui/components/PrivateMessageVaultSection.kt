package com.nexttools.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.maxLengthTrim
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nexttools.app.data.security.PasswordAndVaultCryptoEngine
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val MAX_VAULT_TEXT_CHARS = 32_768
private const val MAX_MASTER_KEY_CHARS = 256
private const val MAX_EXTRA_KEY_CHARS = 128

/**
 * Sección «Cifrar» de *Claves y Mensajes*: cifra y abre mensajes privados localmente con doble
 * candado (`NX2`), bloqueo `FLAG_SECURE` y borrado automático al pausar o salir de la pantalla.
 */
@Composable
internal fun PrivateMessageVaultSection(
  onNotify: (String) -> Unit,
  onCopySensitive: (String, String) -> Unit,
  onShareText: (String) -> Unit,
  preloadedText: String? = null,
  preloadNonce: Long = 0L,
) {
  val scope = rememberCoroutineScope()
  val lifecycleOwner = LocalLifecycleOwner.current
  val cryptoLock = remember { AtomicBoolean(false) }
  val wipeEpoch = remember { AtomicLong(0L) }
  var activeCryptoJob by remember { mutableStateOf<Job?>(null) }
  var inputText by remember { mutableStateOf("") }
  // Llaves estrictamente en RAM (sin Saver ni serialización en Bundle de Activity)
  val masterKeyState = remember { TextFieldState() }
  var useExtraKey by remember { mutableStateOf(false) }
  val extraKeyState = remember { TextFieldState() }
  var showKey by remember { mutableStateOf(false) }
  var resultText by remember { mutableStateOf("") }
  var statusNote by remember { mutableStateOf<String?>(null) }
  var isWorking by remember { mutableStateOf(false) }
  val looksProtected = remember(inputText) { PasswordAndVaultCryptoEngine.isProtectedMessage(inputText) }

  LaunchedEffect(preloadNonce) {
    if (preloadNonce > 0L && !preloadedText.isNullOrBlank()) {
      inputText = preloadedText.take(MAX_VAULT_TEXT_CHARS)
      resultText = ""
      statusNote = "Mensaje cifrado precargado. Escribe tu clave y toca «Abrir mensaje»."
    }
  }

  fun wipeSensitiveState() {
    wipeEpoch.incrementAndGet()
    activeCryptoJob?.cancel()
    activeCryptoJob = null
    inputText = ""
    masterKeyState.clearText()
    extraKeyState.clearText()
    useExtraKey = false
    resultText = ""
    showKey = false
    statusNote = null
    cryptoLock.set(false)
    isWorking = false
  }

  val hostActivity = LocalContext.current.findHostActivity()
  val hostWindow = hostActivity?.window
  val hasSensitiveContent =
    inputText.isNotEmpty() ||
      resultText.isNotEmpty() ||
      masterKeyState.text.isNotEmpty() ||
      extraKeyState.text.isNotEmpty()
  // Bloqueo FLAG_SECURE coordinado por token mientras existan secretos en la pestaña Cifrar
  DisposableEffect(hostWindow, hostActivity, hasSensitiveContent) {
    if (hasSensitiveContent) {
      WindowSecureFlagCoordinator.acquire(hostWindow, "private_message_vault", hostActivity)
    }
    onDispose {
      if (hasSensitiveContent) {
        WindowSecureFlagCoordinator.release(hostWindow, "private_message_vault", hostActivity)
      }
    }
  }

  // Borra claves y mensajes al pausar/salir e invalida cualquier operación PBKDF2 en vuelo
  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) wipeSensitiveState()
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      wipeSensitiveState()
      lifecycleOwner.lifecycle.removeObserver(observer)
    }
  }

  fun runVaultOp(openMessage: Boolean) {
    if (!cryptoLock.compareAndSet(false, true)) return
    val opEpoch = wipeEpoch.get()
    val textSnap = inputText
    val keySnap = masterKeyState.text.toString()
    val extraSnap = if (useExtraKey) extraKeyState.text.toString() else ""
    isWorking = true
    activeCryptoJob =
      scope.launch {
        try {
          val res =
            withContext(Dispatchers.Default) {
              if (openMessage) PasswordAndVaultCryptoEngine.decryptLocalText(textSnap, keySnap, extraSnap)
              else PasswordAndVaultCryptoEngine.encryptLocalText(textSnap, keySnap, extraSnap)
            }
          // Descarta el resultado si ocurrió un borrado por ciclo de vida mientras se calculaba PBKDF2
          if (wipeEpoch.get() != opEpoch) return@launch
          if (res.success) resultText = res.outputText
          statusNote = res.message
          onNotify(res.message)
        } catch (ce: CancellationException) {
          throw ce
        } catch (_: Exception) {
          if (wipeEpoch.get() == opEpoch) {
            statusNote = "No se pudo completar la operación en este momento."
            onNotify("No se pudo completar la operación en este momento.")
          }
        } finally {
          if (wipeEpoch.get() == opEpoch) {
            cryptoLock.set(false)
            isWorking = false
            activeCryptoJob = null
          }
        }
      }
  }

  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Text(
      text = "Escribe un mensaje y protégelo con una clave antes de enviarlo. Solo quien conozca la clave podrá leerlo.",
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    OutlinedTextField(
      value = inputText,
      onValueChange = { inputText = it.take(MAX_VAULT_TEXT_CHARS) },
      label = { Text("1. Escribe tu mensaje o pega uno protegido") },
      minLines = 2,
      maxLines = 4,
      shape = MaterialTheme.shapes.small,
      modifier = Modifier.fillMaxWidth(),
    )
    if (looksProtected) {
      Text(
        text = "Mensaje protegido detectado: escribe tu clave y toca «Abrir mensaje».",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
      )
    }
    OutlinedSecureTextField(
      state = masterKeyState,
      label = { Text("2. Clave secreta (mínimo 6 caracteres)") },
      textObfuscationMode = if (showKey) TextObfuscationMode.Visible else TextObfuscationMode.RevealLastTyped,
      inputTransformation = InputTransformation.maxLengthTrim(MAX_MASTER_KEY_CHARS),
      shape = MaterialTheme.shapes.small,
      modifier = Modifier.fillMaxWidth(),
    )
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
      TactileFilterChip(
        selected = useExtraKey,
        onClick = { useExtraKey = !useExtraKey; if (!useExtraKey) extraKeyState.clearText() },
        label = { Text("Doble llave (extra)", maxLines = 1) },
      )
      Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        TactileTextButton(onClick = { showKey = !showKey }) { Text(if (showKey) "Ocultar" else "Ver", style = MaterialTheme.typography.labelMedium) }
        if (inputText.isNotEmpty() || resultText.isNotEmpty() || masterKeyState.text.isNotEmpty()) {
          TactileTextButton(onClick = ::wipeSensitiveState) { Text("Borrar todo", style = MaterialTheme.typography.labelMedium) }
        }
      }
    }
    if (useExtraKey) {
      OutlinedSecureTextField(
        state = extraKeyState,
        label = { Text("Segunda llave o código acordado aparte") },
        textObfuscationMode = if (showKey) TextObfuscationMode.Visible else TextObfuscationMode.RevealLastTyped,
        inputTransformation = InputTransformation.maxLengthTrim(MAX_EXTRA_KEY_CHARS),
        shape = MaterialTheme.shapes.small,
        modifier = Modifier.fillMaxWidth(),
      )
    }
    AdaptiveActionRow(
      primary = { mod ->
        TactileButton(onClick = { runVaultOp(openMessage = looksProtected) }, enabled = !isWorking, modifier = mod, contentPadding = CompactButtonPadding) {
          val label = when { isWorking -> "Procesando..."; looksProtected -> "Abrir mensaje"; else -> "Proteger mensaje" }
          Text(label, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
        }
      },
      secondary = { mod ->
        TactileOutlinedButton(
          onClick = { runVaultOp(openMessage = !looksProtected) },
          enabled = !isWorking,
          modifier = mod,
          contentPadding = CompactButtonPadding,
        ) {
          Text(if (looksProtected) "Proteger de nuevo" else "Abrir mensaje", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
        }
      },
    )
    statusNote?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
    if (resultText.isNotEmpty()) {
      val resultIsEncrypted = PasswordAndVaultCryptoEngine.isProtectedMessage(resultText)
      Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f), modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(resultText, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), color = MaterialTheme.colorScheme.onSurface)
          if (resultIsEncrypted) {
            AdaptiveActionRow(
              primary = { mod ->
                TactileFilledTonalButton(
                  onClick = { onCopySensitive(resultText, "Mensaje protegido NextTools"); onNotify("Copiado. Se borrará solo del portapapeles en 45 s.") },
                  modifier = mod, contentPadding = CompactButtonPadding,
                ) { Text("Copiar", maxLines = 1) }
              },
              secondary = { mod ->
                TactileOutlinedButton(onClick = { onShareText(resultText) }, modifier = mod, contentPadding = CompactButtonPadding) {
                  Text("Compartir", maxLines = 1)
                }
              },
            )
          } else {
            val plainCopyMsg = "Texto abierto copiado. Se borrará solo del portapapeles en 45 s."
            TactileFilledTonalButton(
              onClick = { onCopySensitive(resultText, "Mensaje privado NextTools"); onNotify(plainCopyMsg) },
              modifier = Modifier.fillMaxWidth(), contentPadding = CompactButtonPadding,
            ) { Text("Copiar texto abierto (sin compartir por fuera)", maxLines = 1, overflow = TextOverflow.Ellipsis) }
          }
        }
      }
    }
  }
}
