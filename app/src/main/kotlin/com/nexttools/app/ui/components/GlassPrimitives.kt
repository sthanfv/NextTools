package com.nexttools.app.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexttools.app.domain.insights.HealthMood
import com.nexttools.app.ui.navigation.AdaptiveLayoutPolicy
import com.nexttools.app.ui.theme.LocalSystemAnimatorsEnabled
import com.nexttools.app.ui.theme.NextToolsMotion
import com.nexttools.app.ui.theme.NextToolsSpacing
import com.nexttools.app.ui.theme.nextToolsSemanticColors
import com.nexttools.app.ui.theme.nextToolsSurfaceColors

/**
 * Fondo ambiental limpio estilo Material 3 / Liquid Glass optimizado a 120 FPS (drawWithCache).
 * Lee los tokens inmutables del tema activo para cambiar de forma 100 % atómica en un solo frame
 * sin animadores redundantes ni reconstrucciones repetidas de gradientes radiales.
 */
@Composable
fun LiquidGlassBackground(
  modifier: Modifier = Modifier,
  mood: HealthMood = HealthMood.OPTIMO,
  content: @Composable () -> Unit,
) {
  val semantic = nextToolsSemanticColors()
  val surfaces = nextToolsSurfaceColors()
  val scheme = MaterialTheme.colorScheme

  val primaryOrb =
    when (mood) {
      HealthMood.OPTIMO -> scheme.primary.copy(alpha = surfaces.primaryOrbAlpha)
      HealthMood.ATENCION -> semantic.moodWarningGlow
      HealthMood.ALERTA -> semantic.moodAlertGlow
    }
  val secondaryOrb = scheme.tertiary.copy(alpha = surfaces.secondaryOrbAlpha)

  Box(
    modifier =
      modifier
        .fillMaxSize()
        .background(surfaces.canvasBase)
        .drawWithCache {
          val c1 = Offset(size.width * 0.15f, size.height * 0.10f)
          val r1 = size.minDimension * 0.65f
          val b1 = Brush.radialGradient(listOf(primaryOrb, Color.Transparent), center = c1, radius = r1)

          val c2 = Offset(size.width * 0.90f, size.height * 0.42f)
          val r2 = size.minDimension * 0.58f
          val b2 = Brush.radialGradient(listOf(secondaryOrb, Color.Transparent), center = c2, radius = r2)

          onDrawBehind {
            drawCircle(brush = b1, radius = r1, center = c1)
            drawCircle(brush = b2, radius = r2, center = c2)
          }
        },
  ) {
    content()
  }
}

/**
 * Márgenes adaptativos con aire respiratorio que protegen pantallas curvas (20 dp horizontales)
 * y respetan la altura real de la barra de navegación del sistema (gestos o 3 botones clásicos).
 */
@Composable
fun adaptiveListContentPadding(): PaddingValues {
  val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
  val density = LocalDensity.current
  val windowPx = LocalWindowInfo.current.containerSize
  val spec =
    AdaptiveLayoutPolicy.resolve(
      with(density) { windowPx.width.toDp().value.toInt() },
      with(density) { windowPx.height.toDp().value.toInt() },
    )
  val topPadding = if (spec.isCompactHeight) NextToolsSpacing.controlGap else NextToolsSpacing.screenTop
  val bottomClearance =
    if (spec.useNavigationRail) NextToolsSpacing.sectionGap else NextToolsSpacing.bottomDockClearance
  return remember(navBarBottom, topPadding, bottomClearance) {
    PaddingValues(
      start = NextToolsSpacing.screenHorizontal,
      top = topPadding,
      end = NextToolsSpacing.screenHorizontal,
      bottom = navBarBottom + bottomClearance,
    )
  }
}

/**
 * Contenedor adaptativo Android 16 (teléfono, plegable, tablet y ventana libre de escritorio)
 * que escala el ancho máximo hasta 1240 dp sin `SubcomposeLayout` (cero jank a 120 FPS).
 */
@Composable
fun AdaptiveScreenContainer(
  modifier: Modifier = Modifier,
  content: @Composable (isTablet: Boolean) -> Unit,
) {
  val density = LocalDensity.current
  val windowPx = LocalWindowInfo.current.containerSize
  val spec =
    AdaptiveLayoutPolicy.resolve(
      with(density) { windowPx.width.toDp().value.toInt() },
      with(density) { windowPx.height.toDp().value.toInt() },
    )
  Box(
    modifier = modifier.fillMaxSize(),
    contentAlignment = Alignment.TopCenter,
  ) {
    Box(modifier = Modifier.widthIn(max = spec.maxContentWidthDp.dp).fillMaxSize()) {
      content(spec.useTwoColumns)
    }
  }
}

/**
 * Distribuye dos tarjetas relacionadas en 2 columnas equilibradas en pantallas ≥ 600 dp
 * (tablets, plegables, horizontal) y apiladas verticalmente en celulares compactos.
 */
@Composable
fun AdaptiveTwoColumnCardPair(
  isTablet: Boolean,
  modifier: Modifier = Modifier,
  first: @Composable () -> Unit,
  second: @Composable () -> Unit,
) {
  if (isTablet) {
    Row(
      modifier = modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(NextToolsSpacing.sectionGap),
      verticalAlignment = Alignment.Top,
    ) {
      Box(modifier = Modifier.weight(1f)) { first() }
      Box(modifier = Modifier.weight(1f)) { second() }
    }
  } else {
    Column(
      modifier = modifier.fillMaxWidth(),
      verticalArrangement = Arrangement.spacedBy(NextToolsSpacing.sectionGap),
    ) {
      first()
      second()
    }
  }
}

/**
 * Fila Bento que iguala la altura exacta entre sus tarjetas hijas con separación holgada.
 */
@Composable
fun EqualHeightBentoRow(
  modifier: Modifier = Modifier,
  content: @Composable RowScope.() -> Unit,
) {
  Row(
    modifier = modifier.fillMaxWidth().height(IntrinsicSize.Max),
    horizontalArrangement = Arrangement.spacedBy(NextToolsSpacing.bentoGap),
    content = content,
  )
}

/**
 * Tarjeta limpia de alta legibilidad inspirada en Material Design 3.
 * Reutiliza tokens inmutables de superficie y `MaterialTheme.shapes.large` (24 dp) sin animadores
 * de color por instancia para garantizar cambios de tema instantáneos y scroll fluido a 120 FPS.
 */
@Composable
fun GlassCard(
  modifier: Modifier = Modifier,
  title: String? = null,
  subtitle: String? = null,
  fillHeight: Boolean = false,
  animateSizeChanges: Boolean = false,
  content: @Composable ColumnScope.() -> Unit,
) {
  val surfaces = nextToolsSurfaceColors()
  val border = remember(surfaces.cardBorder) { BorderStroke(0.75.dp, surfaces.cardBorder) }
  val animatorsOn = if (animateSizeChanges) LocalSystemAnimatorsEnabled.current else false

  val cardModifier =
    when {
      fillHeight -> modifier.fillMaxWidth().fillMaxHeight()
      animateSizeChanges ->
        modifier
          .fillMaxWidth()
          .animateContentSize(animationSpec = NextToolsMotion.containerSizeSpec(animatorsOn))
      else -> modifier.fillMaxWidth()
    }

  Surface(
    modifier = cardModifier,
    shape = MaterialTheme.shapes.large,
    color = surfaces.cardSurface,
    contentColor = MaterialTheme.colorScheme.onSurface,
    border = border,
    shadowElevation = surfaces.cardShadowElevation,
  ) {
    Column(
      modifier =
        (if (fillHeight) Modifier.fillMaxHeight() else Modifier)
          .padding(horizontal = NextToolsSpacing.cardHorizontal, vertical = NextToolsSpacing.cardVertical),
      verticalArrangement = if (fillHeight) Arrangement.SpaceBetween else Arrangement.Top,
    ) {
      if (!title.isNullOrBlank() || !subtitle.isNullOrBlank()) {
        Column {
          if (!title.isNullOrBlank()) {
            Text(
              text = title,
              style = MaterialTheme.typography.titleMedium,
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
          }
          if (!subtitle.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(NextToolsSpacing.microGap))
            Text(
              text = subtitle,
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
          }
          Spacer(modifier = Modifier.height(NextToolsSpacing.sectionGap))
        }
      }
      content()
    }
  }
}

/**
 * Mosaico Bento compacto de lectura instantánea ("Dato primero") opcionalmente accionable:
 * etiqueta breve, cifra dominante y nota de una sola línea que escala con seguridad en fuentes grandes.
 */
@Composable
fun BentoGlassTile(
  label: String,
  mainValue: String,
  humanNote: String,
  modifier: Modifier = Modifier,
  onClick: (() -> Unit)? = null,
) {
  val view = LocalView.current
  val fontScale = LocalDensity.current.fontScale
  val valueStyle =
    if (fontScale >= 1.2f || mainValue.length > 10) MaterialTheme.typography.titleMedium
    else MaterialTheme.typography.headlineSmall

  val animatorsOn = LocalSystemAnimatorsEnabled.current
  val tileInteraction = remember { MutableInteractionSource() }
  val isPressed by tileInteraction.collectIsPressedAsState()
  val chevronShiftState =
    animateFloatAsState(
      targetValue = if (onClick != null && isPressed) 3f else 0f,
      animationSpec = NextToolsMotion.tactileScaleSpec(isPressed = isPressed, animatorsEnabled = animatorsOn),
      label = "DesplazamientoChevronBento",
    )

  val interactiveModifier =
    if (onClick != null) {
      modifier
        .tactilePressScale(tileInteraction, NextToolsMotion.TACTILE_PRESSED_SCALE_TEXT)
        .clip(MaterialTheme.shapes.large)
        .clickable(
          interactionSource = tileInteraction,
          indication = ripple(color = MaterialTheme.colorScheme.primary),
          role = Role.Button,
        ) {
          view.performTactileFeedback(TactileFeedbackType.CONFIRM)
          onClick()
        }
    } else {
      modifier
    }

  GlassCard(fillHeight = true, modifier = interactiveModifier) {
    Column {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = label,
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f),
        )
        if (onClick != null) {
          Icon(
            imageVector = NextToolsIcons.ExpandMore,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.72f),
            modifier =
              Modifier
                .size(16.dp)
                .graphicsLayer {
                  rotationZ = -90f
                  translationX = chevronShiftState.value * density
                },
          )
        }
      }
      Spacer(modifier = Modifier.height(6.dp))
      Text(
        text = mainValue,
        style = valueStyle,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
    Spacer(modifier = Modifier.height(8.dp))
    Text(
      text = humanNote,
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}
