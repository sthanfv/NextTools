package com.nexttools.app.ui.components

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nexttools.app.data.security.PasswordAndVaultCryptoEngine
import com.nexttools.app.data.security.PasswordGeneratorConfig
import com.nexttools.app.data.security.PasswordGeneratorMode
import com.nexttools.app.data.security.PasswordStrengthReport
import com.nexttools.app.ui.theme.NextToolsSpacing
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt

private const val CLIPBOARD_CLEAR_DELAY_MS = 45_000L
private const val MAX_VAULT_TEXT_CHARS = 32_768
private const val MAX_MASTER_KEY_CHARS = 256
private const val MAX_EXTRA_KEY_CHARS = 128

/**
 * Tarjeta intuitiva sin conexión para crear contraseñas seguras y proteger o abrir mensajes
 * privados con doble candado criptográfico local.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PasswordAndVaultCard(
  onNotify: (String) -> Unit,
  modifier: Modifier = Modifier,
  initialExpanded: Boolean = false,
) {
  val context = LocalContext.current
  var activeSection by rememberSaveable { mutableIntStateOf(0) }
  var config by remember { mutableStateOf(PasswordGeneratorConfig()) }
  var generatedSecret by remember { mutableStateOf(PasswordAndVaultCryptoEngine.generate(config)) }
  val strength = remember(generatedSecret, config) { PasswordAndVaultCryptoEngine.evaluateStrength(generatedSecret, config) }

  fun updateConfigAndRegenerate(next: PasswordGeneratorConfig) {
    config = next
    generatedSecret = PasswordAndVaultCryptoEngine.generate(next)
  }

  CollapsibleGlassCard(
    title = "Claves y Mensajes",
    subtitle = "Generador y cifrado local",
    summaryBadge = "Doble candado",
    initialExpanded = initialExpanded,
    modifier = modifier,
  ) {
    // Selector limpio de 2 pestañas para no mezclar generador y bóveda en una sola torre vertical
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      listOf("Crear clave", "Proteger texto").forEachIndexed { index, label ->
        val selected = activeSection == index
        val mod = Modifier.weight(1f)
        if (selected) {
          TactileButton(onClick = { activeSection = index }, modifier = mod, contentPadding = CompactButtonPadding) {
            Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
          }
        } else {
          TactileOutlinedButton(onClick = { activeSection = index }, modifier = mod, contentPadding = CompactButtonPadding) {
            Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
          }
        }
      }
    }
    Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))

    if (activeSection == 0) {
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        PasswordGeneratorMode.entries.forEach { mode ->
          TactileFilterChip(
            selected = config.mode == mode,
            onClick = { updateConfigAndRegenerate(config.copy(mode = mode)) },
            label = { Text(mode.label, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) },
            modifier = Modifier.weight(1f),
          )
        }
      }
      Spacer(modifier = Modifier.height(NextToolsSpacing.inlineGap))
      GeneratedSecretDisplayBox(secret = generatedSecret, strength = strength)
      Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TactileButton(
          onClick = { generatedSecret = PasswordAndVaultCryptoEngine.generate(config) },
          modifier = Modifier.weight(1.1f),
          contentPadding = CompactButtonPadding,
          hapticType = TactileFeedbackType.CONFIRM,
        ) {
          Icon(NextToolsIcons.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text("Nueva clave", style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
        }
        TactileFilledTonalButton(
          onClick = {
            copySecretWithAutoClear(context, generatedSecret, "Clave NextTools")
            onNotify("Copiada. Se borrará sola del portapapeles en 45 s.")
          },
          modifier = Modifier.weight(0.9f),
          contentPadding = CompactButtonPadding,
        ) {
          Icon(NextToolsIcons.Copy, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text("Copiar", style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
        }
      }
      Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))
      GeneratorOptionsBlock(config = config, onUpdate = ::updateConfigAndRegenerate)
    } else {
      PrivateMessageVaultSection(
        onNotify = onNotify,
        onCopySensitive = { text, label -> copySecretWithAutoClear(context, text, label) },
        onShareText = { text -> shareProtectedText(context, text, onNotify) },
      )
    }
  }
}

@Composable
private fun GeneratedSecretDisplayBox(secret: String, strength: PasswordStrengthReport) {
  val strengthColor = when {
    strength.entropyBits < 45 -> Color(0xFFEF4444)
    strength.entropyBits < 65 -> Color(0xFFF59E0B)
    else -> Color(0xFF10B981)
  }
  Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), modifier = Modifier.fillMaxWidth()) {
    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Text(
        secret,
        style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold),
        color = MaterialTheme.colorScheme.onSurface,
      )
      LinearProgressIndicator(
        progress = { strength.progressFraction }, modifier = Modifier.fillMaxWidth().height(6.dp),
        strokeCap = StrokeCap.Round, color = strengthColor,
      )
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          strength.strengthLabel, style = MaterialTheme.typography.labelMedium, color = strengthColor,
          fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false,
        )
        Text(
          strength.crackTimeLabel, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
          textAlign = TextAlign.End, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
        )
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GeneratorOptionsBlock(config: PasswordGeneratorConfig, onUpdate: (PasswordGeneratorConfig) -> Unit) {
  when (config.mode) {
    PasswordGeneratorMode.ALEATORIA -> {
      MetricKeyValueRow("Largo", "${config.length} caracteres")
      Slider(value = config.length.toFloat(), onValueChange = { onUpdate(config.copy(length = it.roundToInt().coerceIn(8, 64))) }, valueRange = 8f..64f)
      ExpandableTechnicalSection(toggleTitle = "Personalizar caracteres") {
        FlowRow(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
          TactileFilterChip(
            config.includeUppercase,
            { onUpdate(config.copy(includeUppercase = !config.includeUppercase)) },
            { Text("Mayúsculas", maxLines = 1) },
          )
          TactileFilterChip(
            config.includeLowercase,
            { onUpdate(config.copy(includeLowercase = !config.includeLowercase)) },
            { Text("Minúsculas", maxLines = 1) },
          )
          TactileFilterChip(config.includeDigits, { onUpdate(config.copy(includeDigits = !config.includeDigits)) }, { Text("Números", maxLines = 1) })
          TactileFilterChip(config.includeSymbols, { onUpdate(config.copy(includeSymbols = !config.includeSymbols)) }, { Text("Símbolos", maxLines = 1) })
          TactileFilterChip(config.avoidAmbiguous, { onUpdate(config.copy(avoidAmbiguous = !config.avoidAmbiguous)) }, { Text("Sin confusas", maxLines = 1) })
        }
      }
    }
    PasswordGeneratorMode.FRASE_MEMORABLE -> {
      MetricKeyValueRow("Cantidad", "${config.wordCount} palabras")
      Slider(value = config.wordCount.toFloat(), onValueChange = { onUpdate(config.copy(wordCount = it.roundToInt().coerceIn(3, 8))) }, valueRange = 3f..8f)
      ExpandableTechnicalSection(toggleTitle = "Personalizar frase") {
        FlowRow(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
          TactileFilterChip(config.capitalizeWords, { onUpdate(config.copy(capitalizeWords = !config.capitalizeWords)) }, { Text("Mayúsculas", maxLines = 1) })
          TactileFilterChip(
            config.appendNumberToPassphrase,
            { onUpdate(config.copy(appendNumberToPassphrase = !config.appendNumberToPassphrase)) },
            { Text("Con número", maxLines = 1) },
          )
          listOf("-" to "Guion (-)", "." to "Punto (.)", " " to "Espacio").forEach { (sep, label) ->
            TactileFilterChip(config.passphraseSeparator == sep, { onUpdate(config.copy(passphraseSeparator = sep)) }, { Text(label, maxLines = 1) })
          }
        }
      }
    }
    PasswordGeneratorMode.PIN -> {
      val pinLen = config.length.coerceIn(4, 12)
      MetricKeyValueRow("Largo del PIN", "$pinLen dígitos")
      Slider(value = pinLen.toFloat(), onValueChange = { onUpdate(config.copy(length = it.roundToInt().coerceIn(4, 12))) }, valueRange = 4f..12f)
    }
  }
}

@Composable
private fun PrivateMessageVaultSection(
  onNotify: (String) -> Unit,
  onCopySensitive: (String, String) -> Unit,
  onShareText: (String) -> Unit,
) {
  val scope = rememberCoroutineScope()
  val lifecycleOwner = LocalLifecycleOwner.current
  val cryptoLock = remember { AtomicBoolean(false) }
  var inputText by remember { mutableStateOf("") }
  var masterKey by remember { mutableStateOf("") }
  var useExtraKey by remember { mutableStateOf(false) }
  var extraKey by remember { mutableStateOf("") }
  var showKey by remember { mutableStateOf(false) }
  var resultText by remember { mutableStateOf("") }
  var statusNote by remember { mutableStateOf<String?>(null) }
  var isWorking by remember { mutableStateOf(false) }
  val looksProtected = remember(inputText) { PasswordAndVaultCryptoEngine.isProtectedMessage(inputText) }

  fun wipeSensitiveState() {
    inputText = ""; masterKey = ""; extraKey = ""; useExtraKey = false
    resultText = ""; showKey = false; statusNote = null
  }

  // Borra claves y mensajes al salir de la pantalla para proteger la memoria y la vista de Recientes
  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) wipeSensitiveState() }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  fun runVaultOp(openMessage: Boolean) {
    if (!cryptoLock.compareAndSet(false, true)) return
    val textSnap = inputText
    val keySnap = masterKey
    val extraSnap = if (useExtraKey) extraKey else ""
    isWorking = true
    scope.launch {
      try {
        val res = withContext(Dispatchers.Default) {
          if (openMessage) PasswordAndVaultCryptoEngine.decryptLocalText(textSnap, keySnap, extraSnap)
          else PasswordAndVaultCryptoEngine.encryptLocalText(textSnap, keySnap, extraSnap)
        }
        if (res.success) resultText = res.outputText
        statusNote = res.message
        onNotify(res.message)
      } catch (ce: CancellationException) {
        throw ce
      } catch (_: Exception) {
        statusNote = "No se pudo completar la operación en este momento."
        onNotify("No se pudo completar la operación en este momento.")
      } finally {
        cryptoLock.set(false)
        isWorking = false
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
    OutlinedTextField(
      value = masterKey,
      onValueChange = { masterKey = it.take(MAX_MASTER_KEY_CHARS) },
      label = { Text("2. Clave secreta (mínimo 6 caracteres)") },
      singleLine = true,
      visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
      shape = MaterialTheme.shapes.small,
      modifier = Modifier.fillMaxWidth(),
    )
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
      TactileFilterChip(
        selected = useExtraKey,
        onClick = { useExtraKey = !useExtraKey; if (!useExtraKey) extraKey = "" },
        label = { Text("Doble llave (extra)", maxLines = 1) },
      )
      Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        TactileTextButton(onClick = { showKey = !showKey }) { Text(if (showKey) "Ocultar" else "Ver", style = MaterialTheme.typography.labelMedium) }
        if (inputText.isNotEmpty() || resultText.isNotEmpty() || masterKey.isNotEmpty()) {
          TactileTextButton(onClick = ::wipeSensitiveState) { Text("Borrar todo", style = MaterialTheme.typography.labelMedium) }
        }
      }
    }
    if (useExtraKey) {
      OutlinedTextField(
        value = extraKey,
        onValueChange = { extraKey = it.take(MAX_EXTRA_KEY_CHARS) },
        label = { Text("Segunda llave o código acordado aparte") },
        singleLine = true,
        visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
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
      Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f), modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(resultText, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), color = MaterialTheme.colorScheme.onSurface)
          AdaptiveActionRow(
            primary = { mod ->
              TactileFilledTonalButton(
                onClick = {
                  onCopySensitive(resultText, "Mensaje privado NextTools")
                  onNotify("Copiado. Se borrará solo del portapapeles en 45 s.")
                },
                modifier = mod,
                contentPadding = CompactButtonPadding,
              ) { Text("Copiar", maxLines = 1) }
            },
            secondary = { mod ->
              TactileOutlinedButton(
                onClick = { onShareText(resultText) },
                modifier = mod,
                contentPadding = CompactButtonPadding,
              ) { Text("Compartir", maxLines = 1) }
            },
          )
        }
      }
    }
  }
}

private fun shareProtectedText(context: Context, text: String, onNotify: (String) -> Unit) {
  val sendIntent = Intent(Intent.ACTION_SEND).apply {
    type = "text/plain"
    putExtra(Intent.EXTRA_TEXT, text)
  }
  val chooser = Intent.createChooser(sendIntent, "Enviar mensaje protegido").apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
  runCatching { context.startActivity(chooser) }
    .onFailure { onNotify("No hay apps disponibles para compartir el mensaje.") }
}

private fun copySecretWithAutoClear(context: Context, secret: String, label: String) {
  val appCtx = context.applicationContext
  val clipboard = appCtx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
  val clip = ClipData.newPlainText(label, secret)
  if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
    clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
  }
  runCatching { clipboard.setPrimaryClip(clip) }
  Handler(Looper.getMainLooper()).postDelayed(
    {
      runCatching {
        val current = clipboard.primaryClip?.getItemAt(0)?.coerceToText(appCtx)?.toString()
        if (current == secret) {
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) clipboard.clearPrimaryClip()
          else clipboard.setPrimaryClip(ClipData.newPlainText("", ""))
        }
      }
    },
    CLIPBOARD_CLEAR_DELAY_MS,
  )
}
