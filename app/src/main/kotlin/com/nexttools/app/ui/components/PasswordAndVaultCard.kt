package com.nexttools.app.ui.components

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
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

/**
 * Tarjeta interactiva 100 % offline estilo Proton Pass:
 * 1) Generador criptográfico (Contraseña aleatoria, Frase memorable en español y PIN) con entropía real.
 * 2) Cifrador y descifrador local de mensajes/notas con AES-256-GCM + PBKDF2-HMAC-SHA256.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PasswordAndVaultCard(
  onNotify: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  var config by remember { mutableStateOf(PasswordGeneratorConfig()) }
  var generatedSecret by remember { mutableStateOf(PasswordAndVaultCryptoEngine.generate(config)) }
  val strength = remember(generatedSecret, config) { PasswordAndVaultCryptoEngine.evaluateStrength(generatedSecret, config) }

  fun updateConfigAndRegenerate(next: PasswordGeneratorConfig) {
    config = next
    generatedSecret = PasswordAndVaultCryptoEngine.generate(next)
  }

  GlassCard(
    title = "Contraseñas y Cifrado (Offline)",
    subtitle = "Generador criptográfico estilo Proton Pass y cifrado local AES-256-GCM sin nube.",
    modifier = modifier,
  ) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      PasswordGeneratorMode.entries.forEach { mode ->
        TactileFilterChip(
          selected = config.mode == mode,
          onClick = { updateConfigAndRegenerate(config.copy(mode = mode)) },
          label = { Text(mode.label, maxLines = 1, softWrap = false) },
          modifier = Modifier.weight(1f),
        )
      }
    }

    Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))
    GeneratedSecretDisplayBox(secret = generatedSecret, strength = strength)
    Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))

    AdaptiveActionRow(
      primary = { mod ->
        TactileButton(
          onClick = { generatedSecret = PasswordAndVaultCryptoEngine.generate(config) },
          modifier = mod,
          contentPadding = CompactButtonPadding,
          hapticType = TactileFeedbackType.PRIMARY_ACTION,
        ) {
          Icon(imageVector = NextToolsIcons.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text("Regenerar", style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
        }
      },
      secondary = { mod ->
        TactileFilledTonalButton(
          onClick = {
            copySecretWithAutoClear(context, generatedSecret, "Contraseña NextTools")
            onNotify("Copiada al portapapeles privado (se borrará sola en 45 s).")
          },
          modifier = mod,
          contentPadding = CompactButtonPadding,
        ) {
          Icon(imageVector = NextToolsIcons.Copy, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text("Copiar (45 s)", style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
        }
      },
    )

    Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))
    GeneratorOptionsBlock(config = config, onUpdate = ::updateConfigAndRegenerate)

    Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    Spacer(modifier = Modifier.height(NextToolsSpacing.inlineGap))

    ExpandableTechnicalSection(toggleTitle = "Cifrar o descifrar nota / mensaje (AES-256-GCM)") {
      LocalAesVaultSection(
        onNotify = onNotify,
        onCopySensitive = { text, label ->
          copySecretWithAutoClear(context, text, label)
        },
      )
    }
  }
}

@Composable
private fun GeneratedSecretDisplayBox(
  secret: String,
  strength: PasswordStrengthReport,
) {
  val strengthColor =
    when {
      strength.entropyBits < 45 -> Color(0xFFEF4444)
      strength.entropyBits < 65 -> Color(0xFFF59E0B)
      else -> Color(0xFF10B981)
    }

  Surface(
    shape = MaterialTheme.shapes.medium,
    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Text(
        text = secret,
        style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold),
        color = MaterialTheme.colorScheme.onSurface,
      )
      LinearProgressIndicator(
        progress = { strength.progressFraction },
        modifier = Modifier.fillMaxWidth().height(6.dp),
        strokeCap = StrokeCap.Round,
        color = strengthColor,
      )
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(
          text = "${strength.strengthLabel} (${strength.entropyBits} bits)",
          style = MaterialTheme.typography.labelMedium,
          color = strengthColor,
          fontWeight = FontWeight.SemiBold,
        )
        Text(
          text = "Fuerza bruta: ${strength.crackTimeLabel}",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GeneratorOptionsBlock(
  config: PasswordGeneratorConfig,
  onUpdate: (PasswordGeneratorConfig) -> Unit,
) {
  when (config.mode) {
    PasswordGeneratorMode.ALEATORIA -> {
      MetricKeyValueRow("Longitud", "${config.length} caracteres")
      Slider(
        value = config.length.toFloat(),
        onValueChange = { onUpdate(config.copy(length = it.roundToInt().coerceIn(8, 64))) },
        valueRange = 8f..64f,
        steps = 55,
      )
      FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        TactileFilterChip(config.includeUppercase, { onUpdate(config.copy(includeUppercase = !config.includeUppercase)) }, { Text("A-Z", maxLines = 1) })
        TactileFilterChip(config.includeLowercase, { onUpdate(config.copy(includeLowercase = !config.includeLowercase)) }, { Text("a-z", maxLines = 1) })
        TactileFilterChip(config.includeDigits, { onUpdate(config.copy(includeDigits = !config.includeDigits)) }, { Text("0-9", maxLines = 1) })
        TactileFilterChip(config.includeSymbols, { onUpdate(config.copy(includeSymbols = !config.includeSymbols)) }, { Text("!@#", maxLines = 1) })
        TactileFilterChip(config.avoidAmbiguous, { onUpdate(config.copy(avoidAmbiguous = !config.avoidAmbiguous)) }, { Text("Sin 0/O/l/1", maxLines = 1) })
      }
    }
    PasswordGeneratorMode.FRASE_MEMORABLE -> {
      MetricKeyValueRow("Palabras en español", "${config.wordCount} palabras")
      Slider(
        value = config.wordCount.toFloat(),
        onValueChange = { onUpdate(config.copy(wordCount = it.roundToInt().coerceIn(3, 8))) },
        valueRange = 3f..8f,
        steps = 4,
      )
      FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        TactileFilterChip(
          selected = config.capitalizeWords,
          onClick = { onUpdate(config.copy(capitalizeWords = !config.capitalizeWords)) },
          label = { Text("Mayúsculas", maxLines = 1) },
        )
        TactileFilterChip(
          selected = config.appendNumberToPassphrase,
          onClick = { onUpdate(config.copy(appendNumberToPassphrase = !config.appendNumberToPassphrase)) },
          label = { Text("+ Número", maxLines = 1) },
        )
        listOf("-" to "Guion (-)", "." to "Punto (.)", "_" to "Bajo (_)").forEach { (sep, label) ->
          TactileFilterChip(
            selected = config.passphraseSeparator == sep,
            onClick = { onUpdate(config.copy(passphraseSeparator = sep)) },
            label = { Text(label, maxLines = 1) },
          )
        }
      }
    }
    PasswordGeneratorMode.PIN -> {
      val pinLen = config.length.coerceIn(4, 12)
      MetricKeyValueRow("Dígitos del PIN", "$pinLen dígitos")
      Slider(
        value = pinLen.toFloat(),
        onValueChange = { onUpdate(config.copy(length = it.roundToInt().coerceIn(4, 12))) },
        valueRange = 4f..12f,
        steps = 7,
      )
    }
  }
}

@Composable
private fun LocalAesVaultSection(
  onNotify: (String) -> Unit,
  onCopySensitive: (String, String) -> Unit,
) {
  val scope = rememberCoroutineScope()
  val lifecycleOwner = LocalLifecycleOwner.current
  val cryptoLock = remember { AtomicBoolean(false) }
  var inputText by remember { mutableStateOf("") }
  var masterKey by remember { mutableStateOf("") }
  var showKey by remember { mutableStateOf(false) }
  var resultText by remember { mutableStateOf("") }
  var statusNote by remember { mutableStateOf<String?>(null) }
  var isWorking by remember { mutableStateOf(false) }

  fun wipeSensitiveState() {
    inputText = ""
    masterKey = ""
    resultText = ""
    showKey = false
    statusNote = null
  }

  // Limpia texto, clave maestra y salida descifrada al pasar a segundo plano (protege RAM y Recientes)
  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_STOP) wipeSensitiveState()
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  fun runVaultCrypto(decrypt: Boolean) {
    if (!cryptoLock.compareAndSet(false, true)) return
    val textSnap = inputText
    val keySnap = masterKey
    isWorking = true
    scope.launch {
      try {
        val res =
          withContext(Dispatchers.Default) {
            if (decrypt) PasswordAndVaultCryptoEngine.decryptLocalText(textSnap, keySnap)
            else PasswordAndVaultCryptoEngine.encryptLocalText(textSnap, keySnap)
          }
        if (res.success) resultText = res.outputText
        statusNote = res.message
        onNotify(res.message)
      } catch (ce: CancellationException) {
        throw ce
      } catch (_: Exception) {
        statusNote = "Error al procesar la operación criptográfica local."
        onNotify("Error al procesar la operación criptográfica local.")
      } finally {
        cryptoLock.set(false)
        isWorking = false
      }
    }
  }

  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Text(
      text = "Cifra una nota o contraseña antes de enviarla por chat o correo. Quien la reciba solo podrá leerla con la misma clave.",
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    OutlinedTextField(
      value = inputText,
      onValueChange = { inputText = it.take(MAX_VAULT_TEXT_CHARS) },
      label = { Text("Texto a cifrar o bloque NT1:... a descifrar") },
      minLines = 2,
      maxLines = 4,
      shape = MaterialTheme.shapes.small,
      modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
      value = masterKey,
      onValueChange = { masterKey = it.take(MAX_MASTER_KEY_CHARS) },
      label = { Text("Clave secreta (mínimo 6 caracteres)") },
      singleLine = true,
      visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
      shape = MaterialTheme.shapes.small,
      modifier = Modifier.fillMaxWidth(),
    )
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
      TactileTextButton(onClick = { showKey = !showKey }) {
        Text(if (showKey) "Ocultar clave" else "Mostrar clave", style = MaterialTheme.typography.labelMedium)
      }
      if (inputText.isNotEmpty() || resultText.isNotEmpty() || masterKey.isNotEmpty()) {
        TactileTextButton(onClick = ::wipeSensitiveState) {
          Text("Limpiar RAM", style = MaterialTheme.typography.labelMedium)
        }
      }
    }

    AdaptiveActionRow(
      primary = { mod ->
        TactileButton(
          onClick = { runVaultCrypto(decrypt = false) },
          enabled = !isWorking,
          modifier = mod,
          contentPadding = CompactButtonPadding,
        ) {
          Text(if (isWorking) "Procesando..." else "Cifrar AES-256", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
        }
      },
      secondary = { mod ->
        TactileOutlinedButton(
          onClick = { runVaultCrypto(decrypt = true) },
          enabled = !isWorking,
          modifier = mod,
          contentPadding = CompactButtonPadding,
        ) {
          Text("Descifrar", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
        }
      },
    )

    statusNote?.let { note ->
      Text(text = note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
    }

    if (resultText.isNotEmpty()) {
      Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text(
            text = resultText,
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
            color = MaterialTheme.colorScheme.onSurface,
          )
          TactileFilledTonalButton(
            onClick = {
              onCopySensitive(resultText, "Resultado cifrado NextTools")
              onNotify("Resultado copiado al portapapeles (se borrará en 45 s).")
            },
            modifier = Modifier.fillMaxWidth(),
            contentPadding = CompactButtonPadding,
          ) {
            Text("Copiar resultado (45 s)", style = MaterialTheme.typography.labelLarge, maxLines = 1)
          }
        }
      }
    }
  }
}

private fun copySecretWithAutoClear(
  context: Context,
  secret: String,
  label: String,
) {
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
