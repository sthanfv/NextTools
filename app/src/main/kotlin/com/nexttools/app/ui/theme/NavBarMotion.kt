package com.nexttools.app.ui.theme

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween

/**
 * Tokens puros de transición suave de escala y opacidad para ítems de la barra inferior y riel lateral.
 * Separado de [NextToolsMotion] para respetar el límite estricto de 450 líneas y la modularidad Detekt.
 */
object NavBarMotion {
  const val UNSELECTED_ICON_ALPHA = 0.72f
  const val PRESSED_ICON_ALPHA = 0.88f
  const val UNSELECTED_LABEL_ALPHA = 0.68f
  const val PRESSED_LABEL_ALPHA = 0.86f
  const val SELECTED_LABEL_SCALE = 1.04f
  const val UNSELECTED_LABEL_SCALE = 0.94f
  const val PRESSED_LABEL_SCALE = 0.92f

  /** Calcula la opacidad objetivo del icono al alternar ítems en la barra de navegación. */
  fun resolveIconAlpha(isPressed: Boolean, isSelected: Boolean): Float =
    when {
      isSelected -> 1.0f
      isPressed -> PRESSED_ICON_ALPHA
      else -> UNSELECTED_ICON_ALPHA
    }

  /** Calcula la escala objetivo de la etiqueta de cada ítem de navegación (fase Draw). */
  fun resolveLabelScale(isPressed: Boolean, isSelected: Boolean): Float =
    when {
      isPressed -> PRESSED_LABEL_SCALE
      isSelected -> SELECTED_LABEL_SCALE
      else -> UNSELECTED_LABEL_SCALE
    }

  /** Calcula la opacidad objetivo de la etiqueta al cambiar de pestaña en la barra de navegación. */
  fun resolveLabelAlpha(isPressed: Boolean, isSelected: Boolean): Float =
    when {
      isSelected -> 1.0f
      isPressed -> PRESSED_LABEL_ALPHA
      else -> UNSELECTED_LABEL_ALPHA
    }

  /** Curva suave sin rebote para transiciones de opacidad en ítems de la barra de navegación. */
  fun alphaSpec(animatorsEnabled: Boolean): FiniteAnimationSpec<Float> =
    if (!animatorsEnabled) {
      tween(durationMillis = 0)
    } else {
      tween(durationMillis = NextToolsMotion.DURATION_SHORT_4, easing = NextToolsMotion.StandardDecelerate)
    }

  /** Resorte suave para transición de escala en etiquetas de la barra de navegación. */
  fun labelScaleSpec(animatorsEnabled: Boolean): FiniteAnimationSpec<Float> =
    if (!animatorsEnabled) {
      tween(durationMillis = 0)
    } else {
      spring(dampingRatio = 0.76f, stiffness = 620f)
    }
}
