package com.nexttools.app.ui.components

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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexttools.app.core.share.IncomingShareTarget
import com.nexttools.app.core.share.PendingSharePayload
import com.nexttools.app.data.security.DeviceLockAuthenticator
import com.nexttools.app.data.security.LocalPasswordVaultStore
import com.nexttools.app.data.security.PasswordAndVaultCryptoEngine
import com.nexttools.app.data.security.PasswordGeneratorConfig
import com.nexttools.app.data.security.PasswordGeneratorMode
import com.nexttools.app.data.security.PasswordStrengthReport
import com.nexttools.app.ui.theme.NextToolsSpacing
import com.nexttools.app.ui.theme.nextToolsSemanticColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val MAX_VAULT_TEXT_CHARS = 32_768

/**
 * Tarjeta local para crear claves de estándar poscuántico, guardarlas cifradas con el bloqueo del
 * propio teléfono y proteger o abrir mensajes privados con doble candado.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PasswordAndVaultCard(
  onNotify: (String) -> Unit,
  modifier: Modifier = Modifier,
  initialExpanded: Boolean = false,
  pendingSharePayload: PendingSharePayload? = null,
  onConsumeSharePayload: (Long) -> Unit = {},
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var activeSection by rememberSaveable { mutableIntStateOf(0) }
  var guardadasAutoUnlockNonce by remember { mutableLongStateOf(0L) }
  var config by remember { mutableStateOf(PasswordGeneratorConfig()) }
  var generatedSecret by remember { mutableStateOf(PasswordAndVaultCryptoEngine.generate(config)) }
  var externalExpandNonce by remember { mutableLongStateOf(0L) }
  var preloadedMessage by remember { mutableStateOf<String?>(null) }
  var preloadNonce by remember { mutableLongStateOf(0L) }
  val strength = remember(generatedSecret, config) { PasswordAndVaultCryptoEngine.evaluateStrength(generatedSecret, config) }

  LaunchedEffect(pendingSharePayload?.nonce) {
    val payload = pendingSharePayload ?: return@LaunchedEffect
    if (payload.target != IncomingShareTarget.VAULT_OPEN_MESSAGE) return@LaunchedEffect
    val shared = payload.text?.take(MAX_VAULT_TEXT_CHARS)
    onConsumeSharePayload(payload.nonce)
    externalExpandNonce = payload.nonce
    activeSection = 1
    if (!shared.isNullOrBlank()) {
      preloadedMessage = shared
      preloadNonce = payload.nonce
      onNotify("Mensaje cifrado precargado: escribe tu clave y toca «Abrir mensaje».")
    }
  }

  fun updateConfigAndRegenerate(next: PasswordGeneratorConfig) {
    config = next
    generatedSecret = PasswordAndVaultCryptoEngine.generate(next)
  }

  CollapsibleGlassCard(
    title = "Claves y Mensajes",
    subtitle = "Generador poscuántico, bóveda y cifrado local",
    summaryBadge = "Bóveda",
    initialExpanded = initialExpanded,
    externalExpandNonce = externalExpandNonce,
    modifier = modifier,
  ) {
    val hostActivity = context.findHostActivity()
    val hostWindow = hostActivity?.window
    val applyCardSecureFlag = activeSection == 0 || activeSection == 2
    // Bloqueo anti-capturas FLAG_SECURE coordinado solo mientras la tarjeta está desplegada en Crear o Guardadas
    DisposableEffect(hostWindow, hostActivity, applyCardSecureFlag) {
      if (applyCardSecureFlag) {
        WindowSecureFlagCoordinator.acquire(hostWindow, "password_vault_card", hostActivity)
      }
      onDispose {
        if (applyCardSecureFlag) {
          WindowSecureFlagCoordinator.release(hostWindow, "password_vault_card", hostActivity)
        }
      }
    }

    val sectionLabels = listOf("Crear", "Cifrar", "Guardadas")
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      sectionLabels.forEachIndexed { index, label ->
        val selected = activeSection == index
        val mod = Modifier.weight(1f)
        val onSelectSection: () -> Unit = {
          activeSection = index
          if (index == 2) guardadasAutoUnlockNonce += 1L
        }
        if (selected) {
          TactileButton(onClick = onSelectSection, modifier = mod, contentPadding = CompactButtonPadding) {
            Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
          }
        } else {
          TactileOutlinedButton(onClick = onSelectSection, modifier = mod, contentPadding = CompactButtonPadding) {
            Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
          }
        }
      }
    }
    Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))

    when (activeSection) {
      0 -> {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          PasswordGeneratorMode.entries.forEach { mode ->
            TactileFilterChip(
              selected = config.mode == mode,
              onClick = { updateConfigAndRegenerate(PasswordAndVaultCryptoEngine.normalizeConfigForMode(config, mode)) },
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
              val secretSnap = generatedSecret
              val modeLabelSnap = config.mode.label
              val entropySnap = strength.entropyBits
              copyVaultSecretWithAutoClear(context, secretSnap, "Clave NextTools")
              scope.launch {
                val (saved, vaultNeedsReview) =
                  withContext(Dispatchers.IO) {
                    if (DeviceLockAuthenticator.isDeviceSecure(context)) {
                      val stored = LocalPasswordVaultStore.saveEntry(context, secretSnap, modeLabelSnap, entropySnap) != null
                      stored to (!stored && LocalPasswordVaultStore.hasSavedFile(context))
                    } else false to false
                  }
                onNotify(
                  when {
                    saved -> "Copiada y guardada cifrada en «Guardadas» (portapapeles se borra en 45 s)."
                    vaultNeedsReview -> "Copiada (se borra en 45 s). Revisa «Guardadas» antes de añadir nuevas claves."
                    else -> "Copiada. Se borrará sola del portapapeles en 45 s."
                  },
                )
              }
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
        PasswordQuickPresetsRow(currentConfig = config, onSelectPreset = ::updateConfigAndRegenerate)
        GeneratorOptionsBlock(config = config, onUpdate = ::updateConfigAndRegenerate)
      }
      1 -> {
        PrivateMessageVaultSection(
          onNotify = onNotify,
          onCopySensitive = { text, label -> copyVaultSecretWithAutoClear(context, text, label) },
          onShareText = { text -> shareProtectedVaultText(context, text, onNotify) },
          preloadedText = preloadedMessage,
          preloadNonce = preloadNonce,
        )
      }
      else -> {
        SavedPasswordsVaultSection(
          autoUnlockNonce = guardadasAutoUnlockNonce,
          onNotify = onNotify,
          onCopySensitive = { text, label -> copyVaultSecretWithAutoClear(context, text, label) },
        )
      }
    }
  }
}

@Composable
private fun GeneratedSecretDisplayBox(secret: String, strength: PasswordStrengthReport) {
  val semantic = nextToolsSemanticColors()
  val strengthColor = when {
    strength.entropyBits < 45 -> semantic.danger
    strength.entropyBits < 65 -> semantic.warning
    else -> semantic.success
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
          "${strength.strengthLabel} • ${strength.entropyBits} bits",
          style = MaterialTheme.typography.labelMedium, color = strengthColor,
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
      PasswordLengthSlider(value = config.length, range = 12..64, onValueChange = { onUpdate(config.copy(length = it)) })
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
      PasswordLengthSlider(value = config.wordCount, range = 4..10, onValueChange = { onUpdate(config.copy(wordCount = it)) })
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
      PasswordLengthSlider(value = pinLen, range = 4..12, onValueChange = { onUpdate(config.copy(length = it)) })
      Text(
        text = "Solo para bloqueo de pantalla o cajero. No uses un PIN para cuentas en internet.",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.error,
      )
    }
  }
}
