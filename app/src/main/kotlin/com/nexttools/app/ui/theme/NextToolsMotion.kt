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
   * Transición de entrada Material 3 para tarjetas colapsables principales (`CollapsibleGlassCard`):
   * expansión vertical EmphasizedDecelerate acompañada de deslizamiento sutil y fundido diferido
   * para evitar compresión visual del texto.
   */
  fun accordionExpandTransition(animatorsEnabled: Boolean): EnterTransition {
    if (!animatorsEnabled) return EnterTransition.None
    return expandVertically(
      animationSpec = tween(durationMillis = DURATION_MEDIUM_4, easing = EmphasizedDecelerate),
      expandFrom = Alignment.Top,
    ) +
      fadeIn(
        animationSpec =
          tween(
            durationMillis = DURATION_MEDIUM_2,
            delayMillis = 55,
            easing = StandardDecelerate,
          ),
      ) +
      slideInVertically(
        animationSpec = tween(durationMillis = DURATION_MEDIUM_4, easing = EmphasizedDecelerate),
      ) { fullHeight -> -(fullHeight / 10).coerceAtMost(28) }
  }

  /**
   * Transición de salida Material 3 para tarjetas colapsables principales:
   * el fundido de salida concluye antes de terminar el colapso vertical para eliminar cortes bruscos.
   */
  fun accordionCollapseTransition(animatorsEnabled: Boolean): ExitTransition {
    if (!animatorsEnabled) return ExitTransition.None
    return shrinkVertically(
      animationSpec = tween(durationMillis = DURATION_MEDIUM_1, easing = EmphasizedAccelerate),
      shrinkTowards = Alignment.Top,
    ) +
      fadeOut(
        animationSpec = tween(durationMillis = DURATION_SHORT_2, easing = EmphasizedAccelerate),
      ) +
      slideOutVertically(
        animationSpec = tween(durationMillis = DURATION_MEDIUM_1, easing = EmphasizedAccelerate),
      ) { fullHeight -> -(fullHeight / 12).coerceAtMost(20) }
  }

  /** Transición de entrada ágil Material 3 para acordeones internos (`ExpandableTechnicalSection`). */
  fun nestedAccordionExpandTransition(animatorsEnabled: Boolean): EnterTransition {
    if (!animatorsEnabled) return EnterTransition.None
    return expandVertically(
      animationSpec = tween(durationMillis = DURATION_MEDIUM_3, easing = EmphasizedDecelerate),
      expandFrom = Alignment.Top,
    ) +
      fadeIn(
        animationSpec =
          tween(
            durationMillis = DURATION_MEDIUM_1,
            delayMillis = 40,
            easing = StandardDecelerate,
          ),
      ) +
      slideInVertically(
        animationSpec = tween(durationMillis = DURATION_MEDIUM_3, easing = EmphasizedDecelerate),
      ) { fullHeight -> -(fullHeight / 12).coerceAtMost(20) }
  }

  /** Transición de salida ágil Material 3 para acordeones internos. */
  fun nestedAccordionCollapseTransition(animatorsEnabled: Boolean): ExitTransition {
    if (!animatorsEnabled) return ExitTransition.None
    return shrinkVertically(
      animationSpec = tween(durationMillis = DURATION_SHORT_4, easing = EmphasizedAccelerate),
      shrinkTowards = Alignment.Top,
    ) +
      fadeOut(
        animationSpec = tween(durationMillis = DURATION_SHORT_2, easing = EmphasizedAccelerate),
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

  /**
   * Resorte sin rebote para transiciones cromáticas suaves de la barra de privilegios
   * (Ámbar apagado ↔ Azul listo ↔ Esmeralda Nivel 2 ↔ Violeta Root).
   */
  fun privilegeColorSpec(animatorsEnabled: Boolean): FiniteAnimationSpec<Color> =
    if (!animatorsEnabled) {
      tween(durationMillis = 0)
    } else {
      spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 420f)
    }

  /**
   * Entrada fluida de la franja superior de privilegios con expansión vertical suave,
   * deslizamiento desde el borde superior y fundido diferido para no comprimir el texto.
   */
  fun privilegeStripEnter(animatorsEnabled: Boolean): EnterTransition {
    if (!animatorsEnabled) return EnterTransition.None
    return expandVertically(
      animationSpec = tween(durationMillis = DURATION_MEDIUM_3, easing = EmphasizedDecelerate),
      expandFrom = Alignment.Top,
    ) +
      slideInVertically(
        animationSpec = tween(durationMillis = DURATION_MEDIUM_3, easing = EmphasizedDecelerate),
      ) { fullHeight -> -(fullHeight / 2).coerceIn(8, 28) } +
      fadeIn(
        animationSpec =
          tween(
            durationMillis = DURATION_MEDIUM_1,
            delayMillis = 45,
            easing = StandardDecelerate,
          ),
      )
  }

  /**
   * Salida limpia de la franja superior de privilegios: el fundido concluye antes del colapso
   * vertical para evitar cortes bruscos al desconectar Shizuku o volver a modo normal.
   */
  fun privilegeStripExit(animatorsEnabled: Boolean): ExitTransition {
    if (!animatorsEnabled) return ExitTransition.None
    return shrinkVertically(
      animationSpec = tween(durationMillis = DURATION_MEDIUM_1, easing = EmphasizedAccelerate),
      shrinkTowards = Alignment.Top,
    ) +
      slideOutVertically(
        animationSpec = tween(durationMillis = DURATION_MEDIUM_1, easing = EmphasizedAccelerate),
      ) { fullHeight -> -(fullHeight / 3).coerceIn(6, 20) } +
      fadeOut(
        animationSpec = tween(durationMillis = DURATION_SHORT_2, easing = EmphasizedAccelerate),
      )
  }

  /**
   * Transición de contenido en línea (título, descripción y etiqueta) al conectar o desconectar
   * privilegios avanzados, con desplazamiento vertical sutil según dirección y morphing de tamaño.
   */
  fun privilegeContentSwapSpec(animatorsEnabled: Boolean): ContentTransform {
    if (!animatorsEnabled) {
      return ContentTransform(
        targetContentEnter = EnterTransition.None,
        initialContentExit = ExitTransition.None,
        sizeTransform = SizeTransform(clip = false) { _, _ -> tween(durationMillis = 0) },
      )
    }
    val enter =
      fadeIn(tween(durationMillis = DURATION_MEDIUM_1, delayMillis = 35, easing = StandardDecelerate)) +
        slideInVertically(
          animationSpec = spring(dampingRatio = 0.86f, stiffness = 460f),
        ) { fullHeight -> (fullHeight / 3).coerceIn(6, 18) }
    val exit =
      fadeOut(tween(durationMillis = DURATION_SHORT_2, easing = EmphasizedAccelerate)) +
        slideOutVertically(
          animationSpec = tween(durationMillis = DURATION_SHORT_4, easing = EmphasizedAccelerate),
        ) { fullHeight -> -(fullHeight / 3).coerceIn(6, 16) }
    return ContentTransform(
      targetContentEnter = enter,
      initialContentExit = exit,
      sizeTransform = SizeTransform(clip = true) { _, _ -> containerSizeSpec(animatorsEnabled = true) },
    )
  }

  /**
   * Transición ágil de escala y fundido para el icono y la insignia lateral al cambiar el estado de privilegio.
   */
  fun privilegeIconSwapSpec(animatorsEnabled: Boolean): ContentTransform =
    if (!animatorsEnabled) {
      EnterTransition.None togetherWith ExitTransition.None
    } else {
      (
        fadeIn(tween(durationMillis = DURATION_SHORT_4, easing = EmphasizedDecelerate)) +
          scaleIn(
            initialScale = 0.68f,
            animationSpec = spring(dampingRatio = 0.72f, stiffness = 540f),
          )
      ) togetherWith
        (
          fadeOut(tween(durationMillis = DURATION_SHORT_2, easing = EmphasizedAccelerate)) +
            scaleOut(
              targetScale = 0.68f,
              animationSpec = tween(durationMillis = DURATION_SHORT_2, easing = EmphasizedAccelerate),
            )
        )
    }

  /**
   * Pulso sutil de confirmación aplicado exclusivamente en fase Draw (`graphicsLayer`) al conectar
   * o desconectar Shizuku / Root.
   */
  fun privilegePulseScaleSpec(animatorsEnabled: Boolean): FiniteAnimationSpec<Float> =
    if (!animatorsEnabled) {
      tween(durationMillis = 0)
    } else {
      spring(dampingRatio = 0.58f, stiffness = 520f)
    }
}
