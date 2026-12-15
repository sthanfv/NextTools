package com.nexttools.app.ui.navigation

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexttools.app.R
import com.nexttools.app.domain.model.ThemePreference
import com.nexttools.app.ui.NextToolsTab
import com.nexttools.app.ui.components.NextToolsIcons
import com.nexttools.app.ui.theme.isNextToolsDarkTheme

/**
 * Barra superior Material Design 3 con selector rápido de tema (Sistema / Claro / Oscuro),
 * buscador global de herramientas y conmutador de Modo Offline.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NextToolsTopBar(
  offline: Boolean,
  themePreference: ThemePreference,
  scrollBehavior: TopAppBarScrollBehavior,
  onCycleTheme: () -> Unit,
  onOpenQuickSearch: () -> Unit,
  onToggleOffline: () -> Unit,
) {
  val switchThemeLabel = stringResource(R.string.action_switch_theme)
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
      IconButton(onClick = onCycleTheme) {
        AnimatedContent(
          targetState = themePreference,
          transitionSpec = {
            (fadeIn(tween(180)) + scaleIn(initialScale = 0.82f, animationSpec = tween(180))) togetherWith
              (fadeOut(tween(140)) + scaleOut(targetScale = 0.82f, animationSpec = tween(140)))
          },
          label = "AnimacionIconoTema",
        ) { mode ->
          val icon =
            when (mode) {
              ThemePreference.SISTEMA -> NextToolsIcons.BrightnessAuto
              ThemePreference.CLARO -> NextToolsIcons.LightMode
              ThemePreference.OSCURO -> NextToolsIcons.DarkMode
            }
          val tint =
            if (mode == ThemePreference.SISTEMA) {
              MaterialTheme.colorScheme.onSurfaceVariant
            } else {
              MaterialTheme.colorScheme.primary
            }
          Icon(
            imageVector = icon,
            contentDescription = "$switchThemeLabel: ${mode.label}",
            tint = tint,
          )
        }
      }
      IconButton(onClick = onOpenQuickSearch) {
        Icon(NextToolsIcons.Search, contentDescription = stringResource(R.string.action_search_tools))
      }
      FilterChip(
        selected = offline,
        onClick = onToggleOffline,
        label = {
          Text(
            text = if (offline) stringResource(R.string.mode_offline_chip) else stringResource(R.string.mode_online_chip),
            style = MaterialTheme.typography.labelMedium,
          )
        },
        modifier = Modifier.padding(end = 12.dp),
      )
    },
    colors =
      TopAppBarDefaults.topAppBarColors(
        containerColor = Color.Transparent,
        scrolledContainerColor = Color.Transparent,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
      ),
  )
}

/**
 * Barra inferior flotante Material Design 3 con auto-ocultamiento suave en scroll
 * y colores animados sincronizados con el tema activo.
 */
@Composable
fun NextToolsBottomDock(
  pagerState: PagerState,
  visible: Boolean,
  onSelectTab: (Int, NextToolsTab) -> Unit,
  modifier: Modifier = Modifier,
) {
  val isDark = isNextToolsDarkTheme()
  val tabs = NextToolsTab.entries
  val targetPage by remember(pagerState) { derivedStateOf { pagerState.targetPage } }
  val smoothDockEasing = remember { CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f) }
  val hideProgress by animateFloatAsState(
    targetValue = if (visible) 0f else 1f,
    animationSpec = tween(durationMillis = 420, easing = smoothDockEasing),
    label = "DeslizamientoDockInferior",
  )

  val dockColor by animateColorAsState(
    targetValue = if (isDark) Color(0xFF0E1625) else Color(0xFFFFFFFF),
    animationSpec = tween(durationMillis = 260),
    label = "ColorDockInferior",
  )
  val dockBorderColor by animateColorAsState(
    targetValue = if (isDark) Color(0x26FFFFFF) else Color(0xFFE2E8F0),
    animationSpec = tween(durationMillis = 260),
    label = "BordeDockInferior",
  )

  if (hideProgress >= 0.98f && !visible) return

  Surface(
    modifier =
      modifier
        .fillMaxWidth()
        .graphicsLayer {
          translationY = hideProgress * (size.height + 24f)
        },
    shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    color = dockColor,
    border = BorderStroke(1.dp, dockBorderColor),
    shadowElevation = if (isDark) 0.dp else 8.dp,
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
          val iconScale by animateFloatAsState(
            targetValue = if (isSelected) 1.12f else 1.0f,
            animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
            label = "EscalaIconoPestana",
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
            onClick = { onSelectTab(index, tab) },
            icon = { Icon(imageVector = icon, contentDescription = labelText, modifier = Modifier.scale(iconScale)) },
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
      }
    }
  }
}
