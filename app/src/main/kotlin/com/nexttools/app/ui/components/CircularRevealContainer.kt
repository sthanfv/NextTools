package com.nexttools.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.dp
import com.nexttools.app.ui.theme.LocalSystemAnimatorsEnabled
import com.nexttools.app.ui.theme.NextToolsMotion
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Origen normalizado (`0f..1f`) desde el cual se expande una animación de revelado circular.
 */
@Immutable
data class CircularRevealOrigin(
  val xFraction: Float = 0.5f,
  val yFraction: Float = 0f,
)

/**
 * Política geométrica pura (100 % verificable en JVM) para calcular radios, opacidad de borde
 * y cadencia bloqueada exactamente a 60 FPS (`16.67 ms`) en revelados circulares Material 3.
 */
object CircularRevealPolicy {
  /** Cadencia objetivo fija para garantizar estabilidad térmica y de GPU incluso en paneles 90/120 Hz. */
  const val TARGET_FPS = 60
  const val FRAME_INTERVAL_MS = 1000f / TARGET_FPS
  const val FRAME_INTERVAL_NS = 1_000_000_000L / TARGET_FPS

  /** Duraciones alineadas a múltiplos exactos de 60 FPS (21, 18 y 15 fotogramas respectivamente). */
  const val DEFAULT_DURATION_MS = NextToolsMotion.DURATION_MEDIUM_3
  const val SECTION_DURATION_MS = NextToolsMotion.DURATION_MEDIUM_2
  const val SUBTAB_DURATION_MS = NextToolsMotion.DURATION_MEDIUM_1
  private const val MAX_WAVE_ALPHA = 0.30f

  /** Devuelve el índice discreto de fotograma a 60 FPS para un tiempo transcurrido en nanosegundos. */
  fun resolveFrameBucket60Fps(elapsedNs: Long): Int =
    (elapsedNs.coerceAtLeast(0L) / FRAME_INTERVAL_NS).toInt()

  /**
   * Cuantiza el progreso normalizado (`0f..1f`) a una rejilla determinista de [TARGET_FPS] (60 FPS)
   * para evitar recalcular `Path` y máscaras de recorte en fotogramas intermedios de 90/120 Hz.
   */
  fun quantizeProgressTo60Fps(
    progress: Float,
    durationMs: Int = DEFAULT_DURATION_MS,
  ): Float {
    val clamped = progress.coerceIn(0f, 1f)
    if (clamped <= 0f) return 0f
    if (clamped >= 1f) return 1f
    val totalSteps = (durationMs.coerceAtLeast(16) / FRAME_INTERVAL_MS).roundToInt().coerceAtLeast(1)
    return (clamped * totalSteps).roundToInt().toFloat() / totalSteps.toFloat()
  }

  /** Calcula el origen horizontal exacto sobre la barra superior para una opción o pestaña tocada. */
  fun resolveTabOrigin(tabIndex: Int, tabCount: Int, yFraction: Float = 0f): CircularRevealOrigin {
    val safeCount = tabCount.coerceAtLeast(1)
    val safeIndex = tabIndex.coerceIn(0, safeCount - 1)
    val xFraction = (safeIndex + 0.5f) / safeCount.toFloat()
    return CircularRevealOrigin(
      xFraction = xFraction.coerceIn(0f, 1f),
      yFraction = yFraction.coerceIn(0f, 1f),
    )
  }

  /** Calcula el radio máximo en píxeles desde el origen hasta la esquina más lejana del contenedor. */
  fun computeMaxRadius(widthPx: Float, heightPx: Float, origin: CircularRevealOrigin): Float {
    if (widthPx <= 0f || heightPx <= 0f) return 0f
    val ox = widthPx * origin.xFraction.coerceIn(0f, 1f)
    val oy = heightPx * origin.yFraction.coerceIn(0f, 1f)
    val dTopLeft = hypot(ox.toDouble(), oy.toDouble()).toFloat()
    val dTopRight = hypot((widthPx - ox).toDouble(), oy.toDouble()).toFloat()
    val dBottomLeft = hypot(ox.toDouble(), (heightPx - oy).toDouble()).toFloat()
    val dBottomRight = hypot((widthPx - ox).toDouble(), (heightPx - oy).toDouble()).toFloat()
    return max(max(dTopLeft, dTopRight), max(dBottomLeft, dBottomRight))
  }

  /** Devuelve el radio actual en píxeles para un progreso normalizado (`0f..1f`). */
  fun resolveRadius(
    widthPx: Float,
    heightPx: Float,
    origin: CircularRevealOrigin,
    progress: Float,
  ): Float {
    val p = progress.coerceIn(0f, 1f)
    if (p <= 0f) return 0f
    return computeMaxRadius(widthPx, heightPx, origin) * p
  }

  /** Opacidad suave del halo de onda en el borde circular (`0f` en reposo, pico sutil a mitad de recorrido). */
  fun resolveWaveRingAlpha(progress: Float): Float {
    val p = progress.coerceIn(0f, 1f)
    return 4f * p * (1f - p) * MAX_WAVE_ALPHA
  }
}

/**
 * Conduce el progreso de revelado bloqueado exactamente a 60 FPS (`16.67 ms` por paso):
 * en paneles de 90/120 Hz omite escribir en [progressState] durante los ticks intermedios de VSync,
 * evitando invalidaciones Draw redundantes y recortes GPU extra.
 */
private suspend fun animateProgressLockedAt60Fps(
  progressState: MutableFloatState,
  from: Float,
  to: Float,
  durationMs: Int,
  easing: Easing = NextToolsMotion.EmphasizedDecelerate,
) {
  val safeDurationNs = durationMs.coerceAtLeast(16) * 1_000_000L
  progressState.floatValue = from
  var startFrameNanos = -1L
  var lastFrameBucket = -1

  while (true) {
    val finished =
      withFrameNanos { frameNanos ->
        if (startFrameNanos < 0L) startFrameNanos = frameNanos
        val elapsedNs = (frameNanos - startFrameNanos).coerceAtLeast(0L)
        if (elapsedNs >= safeDurationNs) {
          progressState.floatValue = to
          true
        } else {
          val bucket = CircularRevealPolicy.resolveFrameBucket60Fps(elapsedNs)
          if (bucket > lastFrameBucket) {
            lastFrameBucket = bucket
            val rawFraction = (elapsedNs.toFloat() / safeDurationNs.toFloat()).coerceIn(0f, 1f)
            val eased = easing.transform(rawFraction)
            val next = from + (to - from) * eased
            progressState.floatValue = CircularRevealPolicy.quantizeProgressTo60Fps(next, durationMs)
          }
          false
        }
      }
    if (finished) break
  }
}

private fun isRevealGeometryCached(
  cache: FloatArray,
  progress: Float,
  width: Float,
  height: Float,
  originX: Float,
  originY: Float,
): Boolean {
  if (cache[0] != progress) return false
  if (cache[1] != width || cache[2] != height) return false
  return cache[3] == originX && cache[4] == originY
}

/**
 * Modificador de recorte por revelado circular diferido estrictamente a la fase Draw (`drawWithContent`):
 * bloqueado a 60 FPS exactos, reutiliza un único [Path] con caché geométrica (Zero-GC), omite recorte
 * en reposo (`progress >= 0.999f`) y dibuja un halo sutil en el frente de la onda circular.
 */
@Composable
fun Modifier.circularRevealClip(
  progressProvider: () -> Float,
  origin: CircularRevealOrigin,
  durationMs: Int = CircularRevealPolicy.DEFAULT_DURATION_MS,
  waveColor: Color = Color.Unspecified,
): Modifier {
  val reusablePath = remember { Path() }
  // [0]=progresoCuantizado, [1]=ancho, [2]=alto, [3]=origenX, [4]=origenY, [5]=radio
  val geometryCache = remember { FloatArray(6) { Float.NaN } }
  return this.drawWithContent {
    val rawProgress = progressProvider().coerceIn(0f, 1f)
    if (rawProgress >= 0.999f) {
      drawContent()
      return@drawWithContent
    }
    if (rawProgress <= 0.001f) return@drawWithContent

    val progress = CircularRevealPolicy.quantizeProgressTo60Fps(rawProgress, durationMs)
    if (progress >= 0.999f) {
      drawContent()
      return@drawWithContent
    }
    if (progress <= 0.001f) return@drawWithContent

    val originX = origin.xFraction.coerceIn(0f, 1f)
    val originY = origin.yFraction.coerceIn(0f, 1f)
    val cx = size.width * originX
    val cy = size.height * originY
    val radius =
      if (isRevealGeometryCached(geometryCache, progress, size.width, size.height, originX, originY)) {
        geometryCache[5]
      } else {
        val computed = CircularRevealPolicy.resolveRadius(size.width, size.height, origin, progress)
        reusablePath.reset()
        reusablePath.addOval(Rect(center = Offset(cx, cy), radius = computed))
        geometryCache[0] = progress
        geometryCache[1] = size.width
        geometryCache[2] = size.height
        geometryCache[3] = originX
        geometryCache[4] = originY
        geometryCache[5] = computed
        computed
      }

    clipPath(reusablePath) {
      this@drawWithContent.drawContent()
    }
    if (waveColor != Color.Unspecified) {
      val ringAlpha = CircularRevealPolicy.resolveWaveRingAlpha(progress)
      if (ringAlpha > 0.005f) {
        drawCircle(
          color = waveColor.copy(alpha = ringAlpha),
          radius = radius,
          center = Offset(cx, cy),
          style = Stroke(width = 1.5.dp.toPx()),
        )
      }
    }
  }
}

/**
 * Contenedor de revelado circular Material 3 bloqueado a 60 FPS para cambios entre vistas o categorías:
 * mantiene la vista saliente debajo mientras la vista entrante se expande en círculo desde [origin]
 * sobre [backdropColor] (sin transparencias fantasma) y respetando [LocalSystemAnimatorsEnabled].
 */
@Composable
fun <T> CircularRevealContainer(
  targetState: T,
  origin: CircularRevealOrigin,
  modifier: Modifier = Modifier,
  durationMs: Int = CircularRevealPolicy.DEFAULT_DURATION_MS,
  backdropColor: Color = Color.Unspecified,
  waveColor: Color = MaterialTheme.colorScheme.primary,
  content: @Composable (T) -> Unit,
) {
  val animatorsEnabled = LocalSystemAnimatorsEnabled.current
  var displayedState by remember { mutableStateOf(targetState) }
  var outgoingState by remember { mutableStateOf<T?>(null) }
  var activeOrigin by remember { mutableStateOf(origin) }
  val revealProgress = remember { mutableFloatStateOf(1f) }

  LaunchedEffect(targetState, animatorsEnabled) {
    if (targetState != displayedState) {
      if (animatorsEnabled) {
        outgoingState = displayedState
        displayedState = targetState
        activeOrigin = origin
        animateProgressLockedAt60Fps(revealProgress, from = 0f, to = 1f, durationMs = durationMs)
        outgoingState = null
      } else {
        outgoingState = null
        displayedState = targetState
        revealProgress.floatValue = 1f
      }
    } else if (!animatorsEnabled && (outgoingState != null || revealProgress.floatValue < 1f)) {
      outgoingState = null
      revealProgress.floatValue = 1f
    }
  }

  val incomingBackdropModifier =
    if (outgoingState != null && backdropColor != Color.Unspecified) {
      Modifier.background(backdropColor)
    } else {
      Modifier
    }

  Box(modifier = modifier) {
    val previous = outgoingState
    if (previous != null) {
      Box(modifier = Modifier.fillMaxWidth()) {
        content(previous)
      }
    }
    Box(
      modifier =
        Modifier
          .fillMaxWidth()
          .circularRevealClip(
            progressProvider = { revealProgress.floatValue },
            origin = activeOrigin,
            durationMs = durationMs,
            waveColor = waveColor,
          )
          .then(incomingBackdropModifier),
    ) {
      content(displayedState)
    }
  }
}

/**
 * Sección desplegable con revelado circular bloqueado a 60 FPS desde [origin] sincronizado con
 * expansión vertical limpia (sin fundidos ni desplazamientos duplicados) y degradación a 0 ms.
 */
@Composable
fun CircularRevealSection(
  visible: Boolean,
  origin: CircularRevealOrigin = CircularRevealOrigin(xFraction = 0.92f, yFraction = 0f),
  modifier: Modifier = Modifier,
  durationMs: Int = CircularRevealPolicy.SECTION_DURATION_MS,
  waveColor: Color = MaterialTheme.colorScheme.primary,
  content: @Composable () -> Unit,
) {
  val animatorsEnabled = LocalSystemAnimatorsEnabled.current
  val revealProgress = remember { mutableFloatStateOf(if (visible) 1f else 0f) }

  LaunchedEffect(visible, animatorsEnabled) {
    if (!animatorsEnabled) {
      revealProgress.floatValue = if (visible) 1f else 0f
    } else if (visible) {
      animateProgressLockedAt60Fps(revealProgress, from = 0f, to = 1f, durationMs = durationMs)
    } else {
      revealProgress.floatValue = 0f
    }
  }

  val enterTransition =
    remember(animatorsEnabled, durationMs) {
      if (!animatorsEnabled) {
        EnterTransition.None
      } else {
        expandVertically(
          animationSpec = tween(durationMillis = durationMs, easing = NextToolsMotion.EmphasizedDecelerate),
          expandFrom = Alignment.Top,
        )
      }
    }
  val exitTransition =
    remember(animatorsEnabled) {
      if (!animatorsEnabled) {
        ExitTransition.None
      } else {
        shrinkVertically(
          animationSpec =
            tween(
              durationMillis = CircularRevealPolicy.SUBTAB_DURATION_MS,
              easing = NextToolsMotion.EmphasizedAccelerate,
            ),
          shrinkTowards = Alignment.Top,
        )
      }
    }

  AnimatedVisibility(
    visible = visible,
    enter = enterTransition,
    exit = exitTransition,
    modifier = modifier,
  ) {
    Box(
      modifier =
        Modifier
          .fillMaxWidth()
          .circularRevealClip(
            progressProvider = { revealProgress.floatValue },
            origin = origin,
            durationMs = durationMs,
            waveColor = waveColor,
          ),
    ) {
      content()
    }
  }
}

/**
 * Revelado circular de una sola capa en fase Draw bloqueado a 60 FPS para pantallas con `LazyColumn`:
 * no duplica el árbol de la lista, no recorta en el primer fotograma ni en reposo, respeta
 * [LocalSystemAnimatorsEnabled] y dispara una onda sutil desde [origin] al cambiar [revealKey].
 */
@Composable
fun Modifier.circularRevealOnKeyChange(
  revealKey: Any,
  origin: CircularRevealOrigin,
  durationMs: Int = CircularRevealPolicy.SUBTAB_DURATION_MS,
  waveColor: Color = MaterialTheme.colorScheme.primary,
): Modifier {
  val animatorsEnabled = LocalSystemAnimatorsEnabled.current
  var previousKey by remember { mutableStateOf(revealKey) }
  var activeOrigin by remember { mutableStateOf(origin) }
  val progress = remember { mutableFloatStateOf(1f) }

  LaunchedEffect(revealKey, animatorsEnabled) {
    if (revealKey != previousKey) {
      previousKey = revealKey
      activeOrigin = origin
      if (animatorsEnabled) {
        animateProgressLockedAt60Fps(progress, from = 0.08f, to = 1f, durationMs = durationMs)
      } else {
        progress.floatValue = 1f
      }
    } else if (!animatorsEnabled && progress.floatValue < 1f) {
      progress.floatValue = 1f
    }
  }

  return this.circularRevealClip(
    progressProvider = { progress.floatValue },
    origin = activeOrigin,
    durationMs = durationMs,
    waveColor = waveColor,
  )
}
