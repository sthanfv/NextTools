package com.nexttools.app.ui.navigation

import androidx.activity.BackEventCompat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexttools.app.R
import com.nexttools.app.ui.NextToolsTab
import com.nexttools.app.ui.components.NextToolsIcons
import com.nexttools.app.ui.components.TactileFeedbackType
import com.nexttools.app.ui.components.performTactileFeedback
import com.nexttools.app.ui.theme.LocalSystemAnimatorsEnabled
import com.nexttools.app.ui.theme.NextToolsMotion
import com.nexttools.app.ui.theme.nextToolsSurfaceColors

/**
 * Clasificación oficial de tamaño de ventana Material 3 / Android 16 para diseño adaptativo
 * en teléfonos, plegables desplegados, tablets y ventanas de escritorio.
 */
enum class NextToolsWindowWidthClass {
  COMPACT,
  MEDIUM,
  EXPANDED,
}

/**
 * Especificación inmutable del layout adaptativo calculada a partir del ancho útil de la ventana.
 */
@Immutable
data class AdaptiveLayoutSpec(
  val widthClass: NextToolsWindowWidthClass,
  val useNavigationRail: Boolean,
  val useTwoColumns: Boolean,
  val maxContentWidthDp: Int,
)

/**
 * Política pura de diseño adaptativo Android 16 (100 % verificable en pruebas unitarias JVM).
 */
object AdaptiveLayoutPolicy {
  const val MEDIUM_BREAKPOINT_DP = 600
  const val EXPANDED_BREAKPOINT_DP = 840

  fun resolve(screenWidthDp: Int): AdaptiveLayoutSpec =
    when {
      screenWidthDp >= EXPANDED_BREAKPOINT_DP ->
        AdaptiveLayoutSpec(
          widthClass = NextToolsWindowWidthClass.EXPANDED,
          useNavigationRail = true,
          useTwoColumns = true,
          maxContentWidthDp = 1120,
        )
      screenWidthDp >= MEDIUM_BREAKPOINT_DP ->
        AdaptiveLayoutSpec(
          widthClass = NextToolsWindowWidthClass.MEDIUM,
          useNavigationRail = true,
          useTwoColumns = true,
          maxContentWidthDp = 920,
        )
      else ->
        AdaptiveLayoutSpec(
          widthClass = NextToolsWindowWidthClass.COMPACT,
          useNavigationRail = false,
          useTwoColumns = false,
          maxContentWidthDp = 920,
        )
    }
}

/**
 * Transformación física determinista para vista previa del gesto Atrás Predictivo (Android 14–16).
 */
@Immutable
data class PredictiveBackTransform(
  val scale: Float = 1f,
  val translationXFraction: Float = 0f,
  val alpha: Float = 1f,
) {
  companion object {
    const val EDGE_LEFT = BackEventCompat.EDGE_LEFT
    const val EDGE_RIGHT = BackEventCompat.EDGE_RIGHT

    /**
     * Calcula escala, desplazamiento lateral y opacidad proporcionales al progreso `[0f..1f]` del gesto.
     * Respeta accesibilidad: cuando las animaciones del sistema están desactivadas, mantiene identidad.
     */
    fun compute(
      progress: Float,
      swipeEdge: Int,
      animatorsEnabled: Boolean,
    ): PredictiveBackTransform {
      if (!animatorsEnabled) return PredictiveBackTransform()
      val clamped = progress.coerceIn(0f, 1f)
      if (clamped <= 0f) return PredictiveBackTransform()
      val direction = if (swipeEdge == EDGE_RIGHT) -1f else 1f
      return PredictiveBackTransform(
        scale = 1f - (clamped * 0.08f),
        translationXFraction = direction * clamped * 0.06f,
        alpha = (1f - (clamped * 0.12f)).coerceIn(0.85f, 1f),
      )
    }
  }
}

/**
 * Barra lateral adaptativa Material 3 (`NavigationRail`) activada automáticamente en pantallas
 * medianas/grandes, plegables desplegados, orientación horizontal o ventanas libres de Android 16 (≥ 600 dp).
 */
@Composable
fun NextToolsNavigationRail(
  pagerState: PagerState,
  onSelectTab: (Int, NextToolsTab) -> Unit,
  modifier: Modifier = Modifier,
) {
  val view = LocalView.current
  val animatorsOn = LocalSystemAnimatorsEnabled.current
  val surfaces = nextToolsSurfaceColors()
  val railBorder = remember(surfaces.dockBorder) { BorderStroke(1.dp, surfaces.dockBorder) }
  val tabs = NextToolsTab.entries
  val targetPage by remember(pagerState) { derivedStateOf { pagerState.targetPage } }

  Surface(
    modifier = modifier.fillMaxHeight(),
    color = surfaces.dockSurface,
    contentColor = MaterialTheme.colorScheme.onSurface,
    border = railBorder,
    shadowElevation = surfaces.dockShadowElevation,
    tonalElevation = 0.dp,
  ) {
    NavigationRail(
      modifier =
        Modifier
          .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.Start))
          .padding(vertical = 8.dp),
      containerColor = Color.Transparent,
    ) {
      Column(
        modifier = Modifier.fillMaxHeight().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        tabs.forEachIndexed { index, tab ->
          val isSelected = targetPage == index
          val interactionSource = remember { MutableInteractionSource() }
          val isPressed by interactionSource.collectIsPressedAsState()
          val targetScale =
            when {
              isPressed -> NextToolsMotion.TACTILE_PRESSED_SCALE_ICON
              isSelected -> 1.10f
              else -> 1.0f
            }
          val iconScaleState =
            animateFloatAsState(
              targetValue = targetScale,
              animationSpec = NextToolsMotion.tactilePressScaleSpec(animatorsOn),
              label = "EscalaIconoRail",
            )
          val icon =
            when (tab) {
              NextToolsTab.HARDWARE -> NextToolsIcons.HardwareChip
              NextToolsTab.SENSORES -> NextToolsIcons.CompassSensors
              NextToolsTab.RED -> NextToolsIcons.NetworkRadar
              NextToolsTab.ARCHIVOS -> NextToolsIcons.StorageVault
            }
          val labelText =
            when (tab) {
              NextToolsTab.HARDWARE -> stringResource(R.string.nav_hardware)
              NextToolsTab.SENSORES -> stringResource(R.string.nav_tools)
              NextToolsTab.RED -> stringResource(R.string.nav_network)
              NextToolsTab.ARCHIVOS -> stringResource(R.string.nav_records)
            }
          NavigationRailItem(
            selected = isSelected,
            onClick = {
              view.performTactileFeedback(TactileFeedbackType.SEGMENT)
              onSelectTab(index, tab)
            },
            interactionSource = interactionSource,
            icon = {
              Icon(
                imageVector = icon,
                contentDescription = labelText,
                modifier =
                  Modifier.graphicsLayer {
                    val scale = iconScaleState.value
                    scaleX = scale
                    scaleY = scale
                  },
              )
            },
            label = {
              Text(
                text = labelText,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
              )
            },
          )
        }
        Spacer(modifier = Modifier.height(4.dp))
      }
    }
  }
}
