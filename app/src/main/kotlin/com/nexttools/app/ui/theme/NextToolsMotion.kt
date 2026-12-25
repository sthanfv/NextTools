package com.nexttools.app.ui.theme

import android.animation.ValueAnimator
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize

/**
 * Tokens oficiales de movimiento Material Design 3 Expressive para NextTools.
 * Centraliza curvas cúbicas Emphasized/Standard, duraciones oficiales y resortes espaciales
 * optimizados para 60/120 FPS respetando la accesibilidad del sistema (animaciones desactivadas).
 */
object NextToolsMotion {
  /** Desaceleración enfatizada Material 3 para entradas y expansiones suaves. */
  val EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)

  /** Aceleración enfatizada Material 3 para salidas y contracciones limpias. */
  val EmphasizedAccelerate = CubicBezierEasing(0.3f, 0.0f, 0.8f, 0.15f)

  /** Curva estándar Material 3 para transiciones de color, borde y elevación. */
  val StandardEasing = CubicBezierEasing(0.2f, 0.0f, 0.0f, 1.0f)

  /** Desaceleración estándar Material 3 para fundidos de opacidad. */
  val StandardDecelerate = CubicBezierEasing(0.0f, 0.0f, 0.0f, 1.0f)

  const val DURATION_SHORT_2 = 110
  const val DURATION_SHORT_4 = 200
  const val DURATION_MEDIUM_1 = 250
  const val DURATION_MEDIUM_2 = 300
  const val DURATION_MEDIUM_3 = 350
  const val DURATION_MEDIUM_4 = 400

  /** Escalas sutiles de compresión táctil aplicadas exclusivamente en fase Draw (`graphicsLayer`). */
  const val TACTILE_PRESSED_SCALE_BUTTON = 0.96f
  const val TACTILE_PRESSED_SCALE_CHIP = 0.95f
  const val TACTILE_PRESSED_SCALE_ICON = 0.90f
  const val TACTILE_PRESSED_SCALE_TEXT = 0.97f

  /** Escala expresiva para iconos de navegación seleccionados (fase Draw, sin recomponer hijos). */
  const val TACTILE_SELECTED_SCALE_NAV_ICON = 1.10f

  /** Escalas iniciales/finales y pivote superior para expansión y contracción suave de tarjetas. */
  const val CARD_EXPAND_INITIAL_SCALE = 0.96f
  const val NESTED_EXPAND_INITIAL_SCALE = 0.97f
  val CardExpandTransformOrigin = TransformOrigin(pivotFractionX = 0.5f, pivotFractionY = 0f)

  /** Verifica de forma segura si el usuario mantiene activas las animaciones del sistema. */
  fun areSystemAnimatorsEnabled(): Boolean =
    runCatching { ValueAnimator.areAnimatorsEnabled() }.getOrDefault(true)

  /** Resorte táctil de baja latencia para micro-animación de pulsación en botones, chips y selectores. */
  fun tactilePressScaleSpec(animatorsEnabled: Boolean): FiniteAnimationSpec<Float> =
    if (!animatorsEnabled) {
      tween(durationMillis = 0)
    } else {
      spring(dampingRatio = 0.62f, stiffness = 920f)
    }

  /**
   * Física táctil asimétrica Material 3 Expressive:
   * - Al presionar (`isPressed = true`): compresión inmediata y firme sin oscilación bajo el dedo.
   * - Al soltar (`isPressed = false`): rebote elástico suave e interrumpible que transmite respuesta viva.
   */
  fun tactileScaleSpec(isPressed: Boolean, animatorsEnabled: Boolean): FiniteAnimationSpec<Float> =
    when {
      !animatorsEnabled -> tween(durationMillis = 0)
      isPressed -> spring(dampingRatio = 0.92f, stiffness = 1400f)
      else -> spring(dampingRatio = 0.60f, stiffness = 620f)
    }

  /**
   * Resorte espacial Material 3 Expressive (Android 16) para transiciones físicas interrumpibles
   * en controles táctiles y reacomodo fluido de ventanas adaptativas sin rigidez artificial.
   */
  fun expressiveSpatialSpec(animatorsEnabled: Boolean): FiniteAnimationSpec<Float> =
    if (!animatorsEnabled) {
      tween(durationMillis = 0)
    } else {
      spring(dampingRatio = 0.78f, stiffness = 540f)
    }

  /**
   * Resorte espacial rápido Material 3 Expressive para píldoras deslizantes de segmentos,
   * transiciones de chips y micro-desplazamientos táctiles de alta respuesta a 60/120 Hz.
   */
  fun expressiveFastSpatialSpec(animatorsEnabled: Boolean): FiniteAnimationSpec<Float> =
    if (!animatorsEnabled) {
      tween(durationMillis = 0)
    } else {
      spring(dampingRatio = 0.74f, stiffness = 760f)
    }

  /**
   * Resorte de efectos Material 3 Expressive (sin rebote) para transiciones cromáticas de fondos,
   * textos y bordes sin sobreimpulso visual.
   */
  fun expressiveEffectsColorSpec(animatorsEnabled: Boolean): FiniteAnimationSpec<Color> =
    if (!animatorsEnabled) {
      tween(durationMillis = 0)
    } else {
      spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 560f)
    }

  /**
   * Calcula de forma pura la escala objetivo para iconos de navegación (dock inferior y riel lateral)
   * combinando compresión al presionar y énfasis suave en la pestaña activa.
   */
  fun resolveNavIconTargetScale(isPressed: Boolean, isSelected: Boolean): Float =
    when {
      isPressed -> TACTILE_PRESSED_SCALE_ICON
      isSelected -> TACTILE_SELECTED_SCALE_NAV_ICON
      else -> 1.0f
    }

  /** Giro completo exacto en grados para garantizar que el icono de tema descanse siempre recto (0° mod 360°). */
  const val THEME_TOGGLE_FULL_TURN_DEGREES = 360f

  /**
   * Calcula el ángulo objetivo para el botón superior de tema: siempre un múltiplo exacto de 360°
   * para evitar iconos torcidos (120°/240°) al alternar entre Sistema, Claro y Oscuro.
   */
  fun resolveThemeToggleTargetRotation(toggleCount: Int, animatorsEnabled: Boolean): Float =
    if (animatorsEnabled && toggleCount > 0) toggleCount * THEME_TOGGLE_FULL_TURN_DEGREES else 0f

  /** Resorte expresivo para rotación del icono en el conmutador dinámico de tema. */
  fun themeToggleRotationSpec(animatorsEnabled: Boolean): FiniteAnimationSpec<Float> =
    if (!animatorsEnabled) {
      tween(durationMillis = 0)
    } else {
      spring(dampingRatio = 0.72f, stiffness = 480f)
    }

  /** Transición fluida de escala y fundido para el cambio de icono Sistema / Claro / Oscuro. */
  fun themeIconTransitionSpec(animatorsEnabled: Boolean): ContentTransform =
    if (!animatorsEnabled) {
      EnterTransition.None togetherWith ExitTransition.None
    } else {
      (
        fadeIn(tween(durationMillis = DURATION_SHORT_4, easing = EmphasizedDecelerate)) +
          scaleIn(
            initialScale = 0.72f,
            animationSpec = tween(durationMillis = DURATION_SHORT_4, easing = EmphasizedDecelerate),
          )
      ) togetherWith
        (
          fadeOut(tween(durationMillis = DURATION_SHORT_2, easing = EmphasizedAccelerate)) +
            scaleOut(
              targetScale = 0.72f,
              animationSpec = tween(durationMillis = DURATION_SHORT_2, easing = EmphasizedAccelerate),
            )
        )
    }

  /** Especificación espacial Material 3 para rotación táctil del chevron indicador. */
  fun chevronRotationSpec(animatorsEnabled: Boolean): FiniteAnimationSpec<Float> =
    if (!animatorsEnabled) {
      tween(durationMillis = 0)
    } else {
      spring(dampingRatio = 0.72f, stiffness = 420f)
    }

  /** Especificación suave para cambio de tamaño de tarjetas contenedor (`animateContentSize`). */
  fun containerSizeSpec(animatorsEnabled: Boolean): FiniteAnimationSpec<IntSize> =
    if (!animatorsEnabled) {
      tween(durationMillis = 0)
    } else {
      spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = 420f,
      )
    }

  /**
   * Transición de entrada Material 3 Expressive para tarjetas colapsables principales (`CollapsibleGlassCard`):
   * combina expansión vertical por resorte espacial, escala suave desde el borde superior (0.96 → 1.0),
   * deslizamiento sutil y desvanecimiento progresivo para evitar saltos o compresión del contenido.
   */
  fun accordionExpandTransition(animatorsEnabled: Boolean): EnterTransition {
    if (!animatorsEnabled) return EnterTransition.None
    val sizeSpring: FiniteAnimationSpec<IntSize> = spring(dampingRatio = 0.86f, stiffness = 420f)
    val offsetSpring: FiniteAnimationSpec<IntOffset> = spring(dampingRatio = 0.86f, stiffness = 440f)
    val scaleSpring: FiniteAnimationSpec<Float> = spring(dampingRatio = 0.84f, stiffness = 460f)
    return expandVertically(
      animationSpec = sizeSpring,
      expandFrom = Alignment.Top,
    ) +
      fadeIn(
        animationSpec =
          tween(
            durationMillis = DURATION_MEDIUM_2,
            delayMillis = 35,
            easing = StandardDecelerate,
          ),
      ) +
      scaleIn(
        initialScale = CARD_EXPAND_INITIAL_SCALE,
        transformOrigin = CardExpandTransformOrigin,
        animationSpec = scaleSpring,
      ) +
      slideInVertically(
        animationSpec = offsetSpring,
      ) { fullHeight -> -(fullHeight / 12).coerceAtMost(24) }
  }

  /**
   * Transición de salida Material 3 para tarjetas colapsables principales:
   * combina desvanecimiento progresivo, contracción de escala hacia el encabezado (1.0 → 0.96)
   * y colapso vertical limpio sin cortes bruscos.
   */
  fun accordionCollapseTransition(animatorsEnabled: Boolean): ExitTransition {
    if (!animatorsEnabled) return ExitTransition.None
    return shrinkVertically(
      animationSpec = tween(durationMillis = DURATION_MEDIUM_1, easing = EmphasizedAccelerate),
      shrinkTowards = Alignment.Top,
    ) +
      fadeOut(
        animationSpec = tween(durationMillis = DURATION_SHORT_4, easing = EmphasizedAccelerate),
      ) +
      scaleOut(
        targetScale = CARD_EXPAND_INITIAL_SCALE,
        transformOrigin = CardExpandTransformOrigin,
        animationSpec = tween(durationMillis = DURATION_SHORT_4, easing = EmphasizedAccelerate),
      ) +
      slideOutVertically(
        animationSpec = tween(durationMillis = DURATION_MEDIUM_1, easing = EmphasizedAccelerate),
      ) { fullHeight -> -(fullHeight / 14).coerceAtMost(18) }
  }

  /**
   * Transición de entrada ágil Material 3 Expressive para acordeones internos (`ExpandableTechnicalSection`)
   * con escala suave (0.97 → 1.0) y fundido limpio anclados al encabezado superior.
   */
  fun nestedAccordionExpandTransition(animatorsEnabled: Boolean): EnterTransition {
    if (!animatorsEnabled) return EnterTransition.None
    val sizeSpring: FiniteAnimationSpec<IntSize> = spring(dampingRatio = 0.86f, stiffness = 480f)
    val offsetSpring: FiniteAnimationSpec<IntOffset> = spring(dampingRatio = 0.86f, stiffness = 500f)
    val scaleSpring: FiniteAnimationSpec<Float> = spring(dampingRatio = 0.86f, stiffness = 520f)
    return expandVertically(
      animationSpec = sizeSpring,
      expandFrom = Alignment.Top,
    ) +
      fadeIn(
        animationSpec =
          tween(
            durationMillis = DURATION_MEDIUM_1,
            delayMillis = 30,
            easing = StandardDecelerate,
          ),
      ) +
      scaleIn(
        initialScale = NESTED_EXPAND_INITIAL_SCALE,
        transformOrigin = CardExpandTransformOrigin,
        animationSpec = scaleSpring,
      ) +
      slideInVertically(
        animationSpec = offsetSpring,
      ) { fullHeight -> -(fullHeight / 12).coerceAtMost(20) }
  }

  /** Transición de salida ágil Material 3 con escala sutil y desvanecimiento para acordeones internos. */
  fun nestedAccordionCollapseTransition(animatorsEnabled: Boolean): ExitTransition {
    if (!animatorsEnabled) return ExitTransition.None
    return shrinkVertically(
      animationSpec = tween(durationMillis = DURATION_SHORT_4, easing = EmphasizedAccelerate),
      shrinkTowards = Alignment.Top,
    ) +
      fadeOut(
        animationSpec = tween(durationMillis = DURATION_SHORT_2, easing = EmphasizedAccelerate),
      ) +
      scaleOut(
        targetScale = NESTED_EXPAND_INITIAL_SCALE,
        transformOrigin = CardExpandTransformOrigin,
        animationSpec = tween(durationMillis = DURATION_SHORT_4, easing = EmphasizedAccelerate),
      )
  }

  /** Elevación sutil en dp para reforzar jerarquía de profundidad al expandir una tarjeta. */
  fun resolveCardElevationDp(expanded: Boolean, isDark: Boolean): Float =
    when {
      isDark -> 0f
      expanded -> 3f
      else -> 1f
    }

  /** Radio de esquina uniforme en dp alineado con MaterialTheme.shapes.large (sin reasignar Shape por frame). */
  fun resolveCardCornerDp(expanded: Boolean): Float = if (expanded) 24f else 24f

  /**
   * Clave determinista para [androidx.compose.animation.AnimatedContent] de tarjetas de resultados QR:
   * garantiza transiciones limpias al escanear un nuevo código o abrir otro registro del historial sin
   * disparar animaciones ante recomposiciones no relacionadas.
   */
  fun resolveQrResultTransitionKey(
    rawValue: String?,
    formatLabel: String?,
    timestampMs: Long?,
  ): String =
    if (rawValue.isNullOrBlank()) "qr_result_empty"
    else "${formatLabel.orEmpty()}|${timestampMs ?: 0L}|${rawValue.hashCode()}"

  /**
   * Resorte de efecto Material 3 Expressive (sin rebote) para transiciones de color de riesgo QR
   * (`SEGURO` ↔ `REVISION` ↔ `ALTO`) sin sobrepasar los límites cromáticos.
   */
  fun qrRiskColorSpec(animatorsEnabled: Boolean): FiniteAnimationSpec<Color> =
    if (!animatorsEnabled) {
      tween(durationMillis = 0)
    } else {
      spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 520f)
    }

  /**
   * Transición física Material 3 Expressive para la tarjeta principal de resultado QR (`AnimatedContent`):
   * combina resortes espaciales interrumpibles (desplazamiento + escala sutil + morphing de tamaño)
   * con fundidos de efecto sin rebote, degradando a `None` cuando el usuario desactiva animaciones.
   */
  fun qrResultCardTransitionSpec(
    animatorsEnabled: Boolean,
    hasTargetResult: Boolean = true,
  ): ContentTransform {
    if (!animatorsEnabled) {
      return ContentTransform(
        targetContentEnter = EnterTransition.None,
        initialContentExit = ExitTransition.None,
        sizeTransform = SizeTransform(clip = false) { _, _ -> tween(durationMillis = 0) },
      )
    }
    val spatialOffsetSpec: FiniteAnimationSpec<IntOffset> =
      spring(dampingRatio = 0.84f, stiffness = 420f)
    val spatialScaleSpec: FiniteAnimationSpec<Float> =
      spring(dampingRatio = 0.84f, stiffness = 460f)
    val enter =
      if (hasTargetResult) {
        fadeIn(tween(durationMillis = DURATION_MEDIUM_1, delayMillis = 35, easing = StandardDecelerate)) +
          slideInVertically(animationSpec = spatialOffsetSpec) { fullHeight ->
            (fullHeight / 9).coerceIn(18, 44)
          } +
          scaleIn(initialScale = 0.96f, animationSpec = spatialScaleSpec)
      } else {
        fadeIn(tween(durationMillis = DURATION_SHORT_4, easing = StandardDecelerate))
      }
    val exit =
      fadeOut(tween(durationMillis = DURATION_SHORT_2, easing = EmphasizedAccelerate)) +
        slideOutVertically(
          animationSpec = tween(durationMillis = DURATION_SHORT_4, easing = EmphasizedAccelerate),
        ) { fullHeight -> -(fullHeight / 14).coerceIn(10, 24) } +
        scaleOut(
          targetScale = 0.98f,
          animationSpec = tween(durationMillis = DURATION_SHORT_4, easing = EmphasizedAccelerate),
        )
    return ContentTransform(
      targetContentEnter = enter,
      initialContentExit = exit,
      sizeTransform = SizeTransform(clip = false) { _, _ -> containerSizeSpec(animatorsEnabled = true) },
    )
  }

  /**
   * Entrada Material 3 Expressive para sub-bloques dinámicos dentro de la tarjeta QR
   * (destino real de acortador, aviso preventivo, miniatura de galería o generador QR).
   */
  fun qrDetailRevealEnter(animatorsEnabled: Boolean): EnterTransition {
    if (!animatorsEnabled) return EnterTransition.None
    return expandVertically(
      animationSpec = spring(dampingRatio = 0.86f, stiffness = 440f),
      expandFrom = Alignment.Top,
    ) +
      fadeIn(
        animationSpec = tween(durationMillis = DURATION_MEDIUM_1, delayMillis = 30, easing = StandardDecelerate),
      ) +
      slideInVertically(
        animationSpec = spring(dampingRatio = 0.86f, stiffness = 440f),
      ) { fullHeight -> -(fullHeight / 12).coerceIn(8, 22) }
  }

  /** Salida Material 3 Expressive para sub-bloques dinámicos de la tarjeta QR. */
  fun qrDetailRevealExit(animatorsEnabled: Boolean): ExitTransition {
    if (!animatorsEnabled) return ExitTransition.None
    return shrinkVertically(
      animationSpec = tween(durationMillis = DURATION_SHORT_4, easing = EmphasizedAccelerate),
      shrinkTowards = Alignment.Top,
    ) +
      fadeOut(animationSpec = tween(durationMillis = DURATION_SHORT_2, easing = EmphasizedAccelerate))
  }

  /**
   * Transición ligera de efecto (sin rebote) para cambios en línea dentro de tarjetas QR
   * (revelar/ocultar contraseña Wi-Fi, aparición de miniatura cargada en IO o confirmación de borrado).
   */
  fun qrInlineSwapTransitionSpec(animatorsEnabled: Boolean): ContentTransform =
    if (!animatorsEnabled) {
      EnterTransition.None togetherWith ExitTransition.None
    } else {
      (
        fadeIn(tween(durationMillis = DURATION_SHORT_4, easing = StandardDecelerate)) +
          scaleIn(
            initialScale = 0.97f,
            animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 560f),
          )
      ) togetherWith
        fadeOut(tween(durationMillis = DURATION_SHORT_2, easing = EmphasizedAccelerate))
    }
}
