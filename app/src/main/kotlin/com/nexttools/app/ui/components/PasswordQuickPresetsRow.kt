package com.nexttools.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nexttools.app.data.security.PasswordGeneratorConfig
import com.nexttools.app.data.security.PasswordGeneratorMode
import kotlin.math.roundToInt

/**
 * Perfiles rápidos en 1 toque para generar claves seguras sin ajustar cada casilla manualmente.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PasswordQuickPresetsRow(
  currentConfig: PasswordGeneratorConfig,
  onSelectPreset: (PasswordGeneratorConfig) -> Unit,
  modifier: Modifier = Modifier,
) {
  val presets =
    listOf(
      "Estándar 16" to
        PasswordGeneratorConfig(
          mode = PasswordGeneratorMode.ALEATORIA,
          length = 16,
          includeUppercase = true,
          includeLowercase = true,
          includeDigits = true,
          includeSymbols = true,
        ),
      "Alta 24" to
        PasswordGeneratorConfig(
          mode = PasswordGeneratorMode.ALEATORIA,
          length = 24,
          includeUppercase = true,
          includeLowercase = true,
          includeDigits = true,
          includeSymbols = true,
        ),
      "Máxima 32" to
        PasswordGeneratorConfig(
          mode = PasswordGeneratorMode.ALEATORIA,
          length = 32,
          includeUppercase = true,
          includeLowercase = true,
          includeDigits = true,
          includeSymbols = true,
          avoidAmbiguous = false,
        ),
      "Poscuántica 44" to
        PasswordGeneratorConfig(
          mode = PasswordGeneratorMode.ALEATORIA,
          length = 44,
          includeUppercase = true,
          includeLowercase = true,
          includeDigits = true,
          includeSymbols = true,
          avoidAmbiguous = false,
        ),
      "Frase 6" to
        PasswordGeneratorConfig(
          mode = PasswordGeneratorMode.FRASE_MEMORABLE,
          wordCount = 6,
          capitalizeWords = true,
          appendNumberToPassphrase = true,
        ),
    )

  Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Text(
      text = "Estándares de seguridad (mayúscula, número y símbolo)",
      style = MaterialTheme.typography.labelSmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    FlowRow(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
      verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      presets.forEach { (label, preset) ->
        val isSelected =
          currentConfig.mode == preset.mode &&
            when (preset.mode) {
              PasswordGeneratorMode.FRASE_MEMORABLE -> currentConfig.wordCount == preset.wordCount
              PasswordGeneratorMode.PIN -> currentConfig.length == preset.length
              PasswordGeneratorMode.ALEATORIA ->
                currentConfig.length == preset.length && currentConfig.includeSymbols == preset.includeSymbols
            }
        TactileFilterChip(
          selected = isSelected,
          onClick = { onSelectPreset(preset) },
          label = { Text(label, maxLines = 1, softWrap = false) },
        )
      }
    }
  }
}

/**
 * Control deslizante Material 3 actualizado a [SliderState] sin APIs obsoletas.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PasswordLengthSlider(
  value: Int,
  range: IntRange,
  onValueChange: (Int) -> Unit,
  modifier: Modifier = Modifier,
) {
  val sliderState =
    remember(range) {
      SliderState(value = value.toFloat(), steps = 0, trackRange = range.first.toFloat()..range.last.toFloat())
    }
  if (sliderState.value.roundToInt() != value) {
    sliderState.value = value.toFloat()
  }
  Slider(
    state = sliderState,
    onValueChange = { raw ->
      sliderState.value = raw
      val next = raw.roundToInt().coerceIn(range.first, range.last)
      if (next != value) onValueChange(next)
    },
    modifier = modifier.fillMaxWidth(),
  )
}
