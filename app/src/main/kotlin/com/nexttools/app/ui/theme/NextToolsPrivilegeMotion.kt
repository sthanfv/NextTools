package com.nexttools.app.ui.theme

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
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

/**
 * Especificaciones de transición exclusivas para la franja y el panel dinámico de privilegios
 * (Shizuku Nivel 2 / Root Nivel 3). Separadas de [NextToolsMotion] para mantener margen holgado
 * bajo el límite de funciones y líneas de Detekt.
 */
object NextToolsPrivilegeMotion {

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
      animationSpec = tween(durationMillis = NextToolsMotion.DURATION_MEDIUM_3, easing = NextToolsMotion.EmphasizedDecelerate),
      expandFrom = Alignment.Top,
    ) +
      slideInVertically(
        animationSpec = tween(durationMillis = NextToolsMotion.DURATION_MEDIUM_3, easing = NextToolsMotion.EmphasizedDecelerate),
      ) { fullHeight -> -(fullHeight / 2).coerceIn(8, 28) } +
      fadeIn(
        animationSpec =
          tween(
            durationMillis = NextToolsMotion.DURATION_MEDIUM_1,
            delayMillis = 45,
            easing = NextToolsMotion.StandardDecelerate,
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
      animationSpec = tween(durationMillis = NextToolsMotion.DURATION_MEDIUM_1, easing = NextToolsMotion.EmphasizedAccelerate),
      shrinkTowards = Alignment.Top,
    ) +
      slideOutVertically(
        animationSpec = tween(durationMillis = NextToolsMotion.DURATION_MEDIUM_1, easing = NextToolsMotion.EmphasizedAccelerate),
      ) { fullHeight -> -(fullHeight / 3).coerceIn(6, 20) } +
      fadeOut(
        animationSpec = tween(durationMillis = NextToolsMotion.DURATION_SHORT_2, easing = NextToolsMotion.EmphasizedAccelerate),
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
      fadeIn(tween(durationMillis = NextToolsMotion.DURATION_MEDIUM_1, delayMillis = 35, easing = NextToolsMotion.StandardDecelerate)) +
        slideInVertically(
          animationSpec = spring(dampingRatio = 0.86f, stiffness = 460f),
        ) { fullHeight -> (fullHeight / 3).coerceIn(6, 18) }
    val exit =
      fadeOut(tween(durationMillis = NextToolsMotion.DURATION_SHORT_2, easing = NextToolsMotion.EmphasizedAccelerate)) +
        slideOutVertically(
          animationSpec = tween(durationMillis = NextToolsMotion.DURATION_SHORT_4, easing = NextToolsMotion.EmphasizedAccelerate),
        ) { fullHeight -> -(fullHeight / 3).coerceIn(6, 16) }
    return ContentTransform(
      targetContentEnter = enter,
      initialContentExit = exit,
      sizeTransform = SizeTransform(clip = true) { _, _ -> NextToolsMotion.containerSizeSpec(animatorsEnabled = true) },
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
        fadeIn(tween(durationMillis = NextToolsMotion.DURATION_SHORT_4, easing = NextToolsMotion.EmphasizedDecelerate)) +
          scaleIn(
            initialScale = 0.68f,
            animationSpec = spring(dampingRatio = 0.72f, stiffness = 540f),
          )
      ) togetherWith
        (
          fadeOut(tween(durationMillis = NextToolsMotion.DURATION_SHORT_2, easing = NextToolsMotion.EmphasizedAccelerate)) +
            scaleOut(
              targetScale = 0.68f,
              animationSpec = tween(durationMillis = NextToolsMotion.DURATION_SHORT_2, easing = NextToolsMotion.EmphasizedAccelerate),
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
