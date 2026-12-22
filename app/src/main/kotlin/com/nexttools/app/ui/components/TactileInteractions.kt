package com.nexttools.app.ui.components

import android.annotation.SuppressLint
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonColors
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import com.nexttools.app.ui.theme.LocalSystemAnimatorsEnabled
import com.nexttools.app.ui.theme.NextToolsMotion

/**
 * Constantes de diagnóstico para las micro-animaciones táctiles de NextTools.
 */
object TactileInteractions {
  const val PRESS_SCALE_ANIMATION_LABEL = "EscalaTactilPulsacion"
}

/**
 * Perfiles hápticos nativos de Android calibrados para respuesta táctil nítida sin sobrecargar el motor.
 */
enum class TactileFeedbackType {
  CLICK,
  CONFIRM,
  TOGGLE_ON,
  TOGGLE_OFF,
  SEGMENT,
  REJECT,
}

/**
 * Resuelve la constante nativa `HapticFeedbackConstants` óptima para cada nivel de API Android (26–37).
 */
@SuppressLint("InlinedApi")
fun resolveNativeHapticConstant(
  type: TactileFeedbackType,
  sdkInt: Int = Build.VERSION.SDK_INT,
): Int =
  when (type) {
    TactileFeedbackType.CLICK -> HapticFeedbackConstants.CLOCK_TICK
    TactileFeedbackType.CONFIRM ->
      if (sdkInt >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM
      else HapticFeedbackConstants.CONTEXT_CLICK
    TactileFeedbackType.TOGGLE_ON ->
      if (sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) HapticFeedbackConstants.TOGGLE_ON
      else HapticFeedbackConstants.CONTEXT_CLICK
    TactileFeedbackType.TOGGLE_OFF ->
      if (sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) HapticFeedbackConstants.TOGGLE_OFF
      else HapticFeedbackConstants.CLOCK_TICK
    TactileFeedbackType.SEGMENT ->
      if (sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) HapticFeedbackConstants.SEGMENT_TICK
      else HapticFeedbackConstants.CLOCK_TICK
    TactileFeedbackType.REJECT ->
      if (sdkInt >= Build.VERSION_CODES.R) HapticFeedbackConstants.REJECT
      else HapticFeedbackConstants.LONG_PRESS
  }

/**
 * Dispara respuesta háptica nativa respetando la configuración táctil del sistema operativo.
 */
fun View.performTactileFeedback(type: TactileFeedbackType) {
  runCatching {
    performHapticFeedback(resolveNativeHapticConstant(type, Build.VERSION.SDK_INT))
  }
}

/**
 * Micro-animación de pulsación diferida estrictamente a la fase Draw (`graphicsLayer`) con física
 * asimétrica Material 3 Expressive (compresión firme al tocar, rebote elástico al soltar).
 * Lee el estado animado dentro de `graphicsLayer` (cero recomposiciones de hijos durante el toque)
 * y omite por completo las corrutinas cuando el control está deshabilitado o las animaciones están apagadas.
 */
@Composable
fun Modifier.tactilePressScale(
  interactionSource: InteractionSource,
  pressedScale: Float = NextToolsMotion.TACTILE_PRESSED_SCALE_BUTTON,
  enabled: Boolean = true,
): Modifier {
  val animatorsOn = LocalSystemAnimatorsEnabled.current
  if (!enabled || !animatorsOn) return this
  val isPressed by interactionSource.collectIsPressedAsState()
  val scaleState =
    animateFloatAsState(
      targetValue = if (isPressed) pressedScale else 1f,
      animationSpec = NextToolsMotion.tactileScaleSpec(isPressed = isPressed, animatorsEnabled = true),
      label = TactileInteractions.PRESS_SCALE_ANIMATION_LABEL,
    )
  return this.graphicsLayer {
    val scale = scaleState.value
    scaleX = scale
    scaleY = scale
  }
}

/** Botón primario Material 3 con respuesta háptica nativa y compresión táctil `spring` en fase Draw. */
@Composable
fun TactileButton(
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  shape: Shape = ButtonDefaults.shape,
  colors: ButtonColors = ButtonDefaults.buttonColors(),
  contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
  hapticType: TactileFeedbackType = TactileFeedbackType.CONFIRM,
  content: @Composable RowScope.() -> Unit,
) {
  val view = LocalView.current
  val interactionSource = remember { MutableInteractionSource() }
  Button(
    onClick = {
      view.performTactileFeedback(hapticType)
      onClick()
    },
    modifier = modifier.tactilePressScale(interactionSource, NextToolsMotion.TACTILE_PRESSED_SCALE_BUTTON, enabled),
    enabled = enabled,
    shape = shape,
    colors = colors,
    contentPadding = contentPadding,
    interactionSource = interactionSource,
    content = content,
  )
}

/** Botón tonal Material 3 con respuesta háptica nativa y compresión táctil `spring`. */
@Composable
fun TactileFilledTonalButton(
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  shape: Shape = ButtonDefaults.filledTonalShape,
  colors: ButtonColors = ButtonDefaults.filledTonalButtonColors(),
  contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
  hapticType: TactileFeedbackType = TactileFeedbackType.CLICK,
  content: @Composable RowScope.() -> Unit,
) {
  val view = LocalView.current
  val interactionSource = remember { MutableInteractionSource() }
  FilledTonalButton(
    onClick = {
      view.performTactileFeedback(hapticType)
      onClick()
    },
    modifier = modifier.tactilePressScale(interactionSource, NextToolsMotion.TACTILE_PRESSED_SCALE_BUTTON, enabled),
    enabled = enabled,
    shape = shape,
    colors = colors,
    contentPadding = contentPadding,
    interactionSource = interactionSource,
    content = content,
  )
}

/** Botón delineado Material 3 con respuesta háptica nativa y compresión táctil `spring`. */
@Composable
fun TactileOutlinedButton(
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  shape: Shape = ButtonDefaults.outlinedShape,
  colors: ButtonColors = ButtonDefaults.outlinedButtonColors(),
  border: BorderStroke? = ButtonDefaults.outlinedButtonBorder(enabled),
  contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
  hapticType: TactileFeedbackType = TactileFeedbackType.CLICK,
  content: @Composable RowScope.() -> Unit,
) {
  val view = LocalView.current
  val interactionSource = remember { MutableInteractionSource() }
  OutlinedButton(
    onClick = {
      view.performTactileFeedback(hapticType)
      onClick()
    },
    modifier = modifier.tactilePressScale(interactionSource, NextToolsMotion.TACTILE_PRESSED_SCALE_BUTTON, enabled),
    enabled = enabled,
    shape = shape,
    colors = colors,
    border = border,
    contentPadding = contentPadding,
    interactionSource = interactionSource,
    content = content,
  )
}

/** Botón de texto Material 3 con respuesta háptica ligera y compresión táctil sutil. */
@Composable
fun TactileTextButton(
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  shape: Shape = ButtonDefaults.textShape,
  colors: ButtonColors = ButtonDefaults.textButtonColors(),
  contentPadding: PaddingValues = ButtonDefaults.TextButtonContentPadding,
  hapticType: TactileFeedbackType = TactileFeedbackType.CLICK,
  content: @Composable RowScope.() -> Unit,
) {
  val view = LocalView.current
  val interactionSource = remember { MutableInteractionSource() }
  TextButton(
    onClick = {
      view.performTactileFeedback(hapticType)
      onClick()
    },
    modifier = modifier.tactilePressScale(interactionSource, NextToolsMotion.TACTILE_PRESSED_SCALE_TEXT, enabled),
    enabled = enabled,
    shape = shape,
    colors = colors,
    contentPadding = contentPadding,
    interactionSource = interactionSource,
    content = content,
  )
}

/** Botón de icono Material 3 con respuesta háptica nítida y micro-compresión en fase Draw. */
@Composable
fun TactileIconButton(
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  colors: IconButtonColors = IconButtonDefaults.iconButtonColors(),
  hapticType: TactileFeedbackType = TactileFeedbackType.CLICK,
  content: @Composable () -> Unit,
) {
  val view = LocalView.current
  val interactionSource = remember { MutableInteractionSource() }
  IconButton(
    onClick = {
      view.performTactileFeedback(hapticType)
      onClick()
    },
    modifier = modifier.tactilePressScale(interactionSource, NextToolsMotion.TACTILE_PRESSED_SCALE_ICON, enabled),
    enabled = enabled,
    colors = colors,
    interactionSource = interactionSource,
    content = content,
  )
}

/** Chip filtrable Material 3 con respuesta háptica diferenciada al activar/desactivar y compresión `spring`. */
@Composable
fun TactileFilterChip(
  selected: Boolean,
  onClick: () -> Unit,
  label: @Composable () -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  shape: Shape = FilterChipDefaults.shape,
) {
  val view = LocalView.current
  val interactionSource = remember { MutableInteractionSource() }
  FilterChip(
    selected = selected,
    onClick = {
      view.performTactileFeedback(if (!selected) TactileFeedbackType.TOGGLE_ON else TactileFeedbackType.TOGGLE_OFF)
      onClick()
    },
    label = label,
    modifier = modifier.tactilePressScale(interactionSource, NextToolsMotion.TACTILE_PRESSED_SCALE_CHIP, enabled),
    enabled = enabled,
    shape = shape,
    interactionSource = interactionSource,
  )
}

/**
 * Interruptor Material 3 Expressive con respuesta háptica nativa `TOGGLE_ON` / `TOGGLE_OFF`,
 * micro-escala táctil en fase Draw e indicador visual de confirmación (`Check`) en el tirador activo.
 */
@Composable
fun TactileSwitch(
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
) {
  val view = LocalView.current
  val interactionSource = remember { MutableInteractionSource() }
  Switch(
    checked = checked,
    onCheckedChange = { next ->
      view.performTactileFeedback(if (next) TactileFeedbackType.TOGGLE_ON else TactileFeedbackType.TOGGLE_OFF)
      onCheckedChange(next)
    },
    thumbContent =
      if (checked) {
        {
          Icon(
            imageVector = NextToolsIcons.Check,
            contentDescription = null,
            modifier = Modifier.size(SwitchDefaults.IconSize),
          )
        }
      } else {
        null
      },
    modifier = modifier.tactilePressScale(interactionSource, NextToolsMotion.TACTILE_PRESSED_SCALE_CHIP, enabled),
    enabled = enabled,
    interactionSource = interactionSource,
  )
}
