package com.nexttools.app.ui.navigation

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexttools.app.R
import com.nexttools.app.domain.model.PrivilegeBridgeState
import com.nexttools.app.domain.model.ThemePreference
import com.nexttools.app.ui.NextToolsTab
import com.nexttools.app.ui.components.NextToolsIcons
import com.nexttools.app.ui.components.PrivilegeTopStatusStrip
import com.nexttools.app.ui.components.TactileFeedbackType
import com.nexttools.app.ui.components.TactileFilterChip
import com.nexttools.app.ui.components.TactileIconButton
import com.nexttools.app.ui.components.performTactileFeedback
import androidx.compose.foundation.layout.size
import com.nexttools.app.ui.theme.LocalSystemAnimatorsEnabled
import com.nexttools.app.ui.theme.LocalThemeStateHolder
import com.nexttools.app.ui.theme.NavBarMotion
import com.nexttools.app.ui.theme.NextToolsDockShape
import com.nexttools.app.ui.theme.NextToolsMotion
import com.nexttools.app.ui.theme.ThemeStateHolder
import com.nexttools.app.ui.theme.nextToolsSurfaceColors

private val SmoothDockEasing = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)

/**
 * Barra superior Material Design 3 con selector atómico de tema (Sistema / Claro / Oscuro)
 * que rota en múltiplos exactos de 360° (siempre recto al reposar), buscador global y chip Offline.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NextToolsTopBar(
  offline: Boolean,
  scrollBehavior: TopAppBarScrollBehavior,
  onThemeSwitched: (ThemePreference) -> Unit,
  onOpenQuickSearch: () -> Unit,
  onToggleOffline: () -> Unit,
  privilegeState: PrivilegeBridgeState = PrivilegeBridgeState(),
  onPrivilegeStripClick: () -> Unit = {},
) {
  val themeStateHolder = LocalThemeStateHolder.current
  val themePreference = themeStateHolder.uiState.preference
  val animatorsOn = LocalSystemAnimatorsEnabled.current
  val switchThemeLabel = stringResource(R.string.action_switch_theme)
  var themeToggleCount by remember { mutableIntStateOf(0) }
  val themeRotationState =
    animateFloatAsState(
      targetValue = NextToolsMotion.resolveThemeToggleTargetRotation(themeToggleCount, animatorsOn),
      animationSpec = NextToolsMotion.themeToggleRotationSpec(animatorsOn),
      label = "RotacionToggleTema",
    )
  val themeTint =
    if (themePreference == ThemePreference.SISTEMA) {
      MaterialTheme.colorScheme.onSurfaceVariant
    } else {
      MaterialTheme.colorScheme.primary
    }

  Column(modifier = Modifier.fillMaxWidth()) {
    TopAppBar(
      scrollBehavior = scrollBehavior,
      title = {
        Text(
          text = stringResource(R.string.app_name),
          style = MaterialTheme.typography.headlineSmall,
          fontWeight = FontWeight.ExtraBold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      },
      actions = {
        TactileIconButton(
          onClick = {
            themeToggleCount++
            val nextPreference = themeStateHolder.cycleThemePreference()
            onThemeSwitched(nextPreference)
          },
          hapticType = TactileFeedbackType.CONFIRM,
          modifier = Modifier.testTag(ThemeStateHolder.THEME_TOGGLE_TEST_TAG),
        ) {
          AnimatedContent(
            targetState = themePreference,
            transitionSpec = { NextToolsMotion.themeIconTransitionSpec(animatorsOn) },
            contentAlignment = Alignment.Center,
            label = "IconoToggleTema",
          ) { pref ->
            val icon =
              when (pref) {
                ThemePreference.SISTEMA -> NextToolsIcons.BrightnessAuto
                ThemePreference.CLARO -> NextToolsIcons.LightMode
                ThemePreference.OSCURO -> NextToolsIcons.DarkMode
              }
            Icon(
              imageVector = icon,
              contentDescription = "$switchThemeLabel: ${pref.label}",
              tint = themeTint,
              modifier =
                Modifier
                  .size(24.dp)
                  .graphicsLayer { rotationZ = themeRotationState.value },
            )
          }
        }
        TactileIconButton(
          onClick = onOpenQuickSearch,
          modifier = Modifier.testTag("top_bar_search_button"),
        ) {
          Icon(NextToolsIcons.Search, contentDescription = stringResource(R.string.action_search_tools))
        }
        TactileFilterChip(
          selected = offline,
          onClick = onToggleOffline,
          shape = MaterialTheme.shapes.small,
          label = {
            Text(
              text = if (offline) stringResource(R.string.mode_offline_chip) else stringResource(R.string.mode_online_chip),
              style = MaterialTheme.typography.labelMedium,
            )
          },
          modifier = Modifier.padding(end = 12.dp).testTag("top_bar_offline_chip"),
        )
      },
      colors =
        TopAppBarDefaults.topAppBarColors(
          containerColor = Color.Transparent,
          scrolledContainerColor = Color.Transparent,
          titleContentColor = MaterialTheme.colorScheme.onSurface,
        ),
    )
    PrivilegeTopStatusStrip(
      privilegeState = privilegeState,
      onClick = onPrivilegeStripClick,
    )
  }
}

/**
 * Barra inferior flotante Material Design 3 con auto-ocultamiento 100 % en fase Draw (`graphicsLayer`)
 * sin destruir ni recrear los ítems de navegación al hacer scroll vertical.
 */
@Composable
fun NextToolsBottomDock(
  pagerState: PagerState,
  visibleProvider: () -> Boolean,
  onSelectTab: (Int, NextToolsTab) -> Unit,
  modifier: Modifier = Modifier,
) {
  val view = LocalView.current
  val animatorsOn = LocalSystemAnimatorsEnabled.current
  val surfaces = nextToolsSurfaceColors()
  val tabs = NextToolsTab.entries
  val targetPage by remember(pagerState) { derivedStateOf { pagerState.targetPage } }
  val visible = visibleProvider()
  val dockDurationMs =
    when {
      animatorsOn && visible -> 300
      animatorsOn -> 320
      else -> 180
    }
  val dockEasing = if (animatorsOn) SmoothDockEasing else FastOutSlowInEasing
  val hideProgressState =
    animateFloatAsState(
      targetValue = if (visible) 0f else 1f,
      animationSpec = tween(durationMillis = dockDurationMs, easing = dockEasing),
      label = "DeslizamientoDockInferior",
    )

  Surface(
    modifier =
      modifier
        .fillMaxWidth()
        .graphicsLayer {
          val progress = hideProgressState.value
          translationY = resolveDockHiddenTranslationY(progress, size.height, animatorsOn)
          alpha = (1f - progress * if (animatorsOn) 0.8f else 1f).coerceIn(0f, 1f)
        },
    shape = NextToolsDockShape,
    // Sin línea de contorno y con sutil transparencia estilo glassmorphism
    color = surfaces.dockSurface.copy(alpha = 0.90f),
    contentColor = MaterialTheme.colorScheme.onSurface,
    border = null,
    shadowElevation = if (surfaces.dockShadowElevation > 0.dp) surfaces.dockShadowElevation else 6.dp,
    tonalElevation = 0.dp,
  ) {
    Box(
      modifier = Modifier.fillMaxWidth().navigationBarsPadding(),
      contentAlignment = Alignment.Center,
    ) {
      NavigationBar(
        modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth(),
        containerColor = Color.Transparent,
        tonalElevation = 0.dp,
      ) {
        tabs.forEachIndexed { index, tab ->
          val isSelected = targetPage == index
          val interactionSource = remember { MutableInteractionSource() }
          val isPressed by interactionSource.collectIsPressedAsState()
          val targetScale =
            NextToolsMotion.resolveNavIconTargetScale(isPressed = isPressed, isSelected = isSelected)
          val iconScaleState =
            animateFloatAsState(
              targetValue = targetScale,
              animationSpec = NextToolsMotion.tactileScaleSpec(isPressed = isPressed, animatorsEnabled = animatorsOn),
              label = "EscalaIconoPestana",
            )
          val iconAlphaState =
            animateFloatAsState(
              targetValue = NavBarMotion.resolveIconAlpha(isPressed = isPressed, isSelected = isSelected),
              animationSpec = NavBarMotion.alphaSpec(animatorsOn),
              label = "OpacidadIconoPestana",
            )
          val iconLiftState =
            animateFloatAsState(
              targetValue = if (isSelected && !isPressed) -1.5f else 0f,
              animationSpec = NextToolsMotion.expressiveFastSpatialSpec(animatorsOn),
              label = "ElevacionIconoPestana",
            )
          val labelScaleState =
            animateFloatAsState(
              targetValue = NavBarMotion.resolveLabelScale(isPressed = isPressed, isSelected = isSelected),
              animationSpec = NavBarMotion.labelScaleSpec(animatorsOn),
              label = "EscalaEtiquetaPestana",
            )
          val labelAlphaState =
            animateFloatAsState(
              targetValue = NavBarMotion.resolveLabelAlpha(isPressed = isPressed, isSelected = isSelected),
              animationSpec = NavBarMotion.alphaSpec(animatorsOn),
              label = "OpacidadEtiquetaPestana",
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
          NavigationBarItem(
            selected = isSelected,
            onClick = {
              view.performTactileFeedback(TactileFeedbackType.SEGMENT)
              onSelectTab(index, tab)
            },
            modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}"),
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
                    alpha = iconAlphaState.value
                    translationY = iconLiftState.value * density
                  },
              )
            },
            label = {
              Text(
                text = labelText,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier =
                  Modifier.graphicsLayer {
                    val scale = labelScaleState.value
                    scaleX = scale
                    scaleY = scale
                    alpha = labelAlphaState.value
                  },
              )
            },
          )
        }
      }
    }
  }
}

/**
 * Calcula el desplazamiento vertical de la barra inferior al ocultarse: con animaciones activas se
 * desliza fuera de pantalla gradualmente; sin animaciones realiza un desvanecimiento breve y al
 * completarse (>= 0.99) sale por completo del área táctil para no interceptar toques invisibles.
 */
internal fun resolveDockHiddenTranslationY(
  hideProgress: Float,
  dockHeightPx: Float,
  animatorsEnabled: Boolean,
): Float {
  val clamped = hideProgress.coerceIn(0f, 1f)
  val offscreenOffset = dockHeightPx.coerceAtLeast(0f) + 24f
  return when {
    animatorsEnabled -> clamped * offscreenOffset
    clamped >= 0.99f -> offscreenOffset
    else -> clamped * 12f
  }
}
