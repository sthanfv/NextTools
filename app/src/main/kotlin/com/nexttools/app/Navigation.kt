package com.nexttools.app

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nexttools.app.domain.insights.HealthMood
import com.nexttools.app.domain.insights.HumanInsightsEngine
import com.nexttools.app.domain.model.FlashlightMode
import com.nexttools.app.ui.NextToolsTab
import com.nexttools.app.ui.NextToolsViewModel
import com.nexttools.app.ui.components.LiquidGlassBackground
import com.nexttools.app.ui.components.NextToolsIcons
import com.nexttools.app.ui.navigation.HardwareTabPage
import com.nexttools.app.ui.navigation.NetworkTabPage
import com.nexttools.app.ui.navigation.RecordsTabPage
import com.nexttools.app.ui.navigation.SensorsTabPage
import com.nexttools.app.ui.viewmodel.HardwareMaintenanceViewModel
import com.nexttools.app.ui.viewmodel.NetworkDiagnosticsViewModel
import com.nexttools.app.ui.viewmodel.RecordsHistoryViewModel
import com.nexttools.app.ui.viewmodel.StorageAndSecurityViewModel
import com.nexttools.app.ui.viewmodel.ToolsSensorsViewModel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Contenedor principal Liquid Glass (v2.0.0) con aislamiento estricto de recolección de StateFlow
 * por página para garantizar desplazamientos HorizontalPager a 120 FPS sin recomponer la raíz.
 */
@Composable
fun MainNavigation(
  launchShortcutAction: String? = null,
  onShortcutConsumed: () -> Unit = {},
  viewModel: NextToolsViewModel = viewModel(),
  hardwareVm: HardwareMaintenanceViewModel = viewModel(),
  storageSecVm: StorageAndSecurityViewModel = viewModel(),
  toolsVm: ToolsSensorsViewModel = viewModel(),
  networkVm: NetworkDiagnosticsViewModel = viewModel(),
  recordsVm: RecordsHistoryViewModel = viewModel(),
) {
  val tabs = NextToolsTab.entries
  val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
  val hardwareCheckModalOpen by viewModel.hardwareCheckModalOpen.collectAsStateWithLifecycle()
  val banner by viewModel.statusBanner.collectAsStateWithLifecycle()

  val offlineFlow = remember(viewModel) { viewModel.alertConfig.map { it.offlineModeEnabled }.distinctUntilChanged() }
  val offline by offlineFlow.collectAsStateWithLifecycle(initialValue = false)

  val moodFlow =
    remember(hardwareVm) {
      hardwareVm.hardwareState.map { HumanInsightsEngine.evaluateDevice(it).mood }.distinctUntilChanged()
    }
  val deviceMood by moodFlow.collectAsStateWithLifecycle(initialValue = HealthMood.OPTIMO)

  val snackbarHostState = remember { SnackbarHostState() }
  val coroutineScope = rememberCoroutineScope()
  val pagerState = rememberPagerState(initialPage = selectedTab.ordinal) { tabs.size }
  val notify = viewModel::showBannerMessage
  val haptic = viewModel::triggerSoftHaptic

  LaunchedEffect(selectedTab, hardwareCheckModalOpen) {
    hardwareVm.setTabActive(selectedTab == NextToolsTab.HARDWARE)
    toolsVm.setActiveContext(
      toolsTabOpen = selectedTab == NextToolsTab.SENSORES,
      checkModalOpen = hardwareCheckModalOpen,
    )
    networkVm.setTabActive(selectedTab == NextToolsTab.RED)
  }

  val lifecycleOwner = LocalLifecycleOwner.current
  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_STOP) {
        hardwareVm.onAppBackgrounded()
        storageSecVm.onAppBackgrounded()
        toolsVm.onAppBackgrounded()
        networkVm.onAppBackgrounded()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  LaunchedEffect(launchShortcutAction) {
    if (!launchShortcutAction.isNullOrBlank()) {
      viewModel.applyLaunchShortcut(launchShortcutAction) {
        toolsVm.setFlashlightMode(FlashlightMode.SOS, haptic, notify)
      }
      onShortcutConsumed()
    }
  }

  LaunchedEffect(selectedTab) {
    if (pagerState.currentPage != selectedTab.ordinal) {
      pagerState.animateScrollToPage(selectedTab.ordinal)
    }
  }

  LaunchedEffect(pagerState.settledPage) {
    val settledTab = tabs[pagerState.settledPage]
    if (settledTab != selectedTab) viewModel.selectTab(settledTab)
  }

  LaunchedEffect(banner) {
    banner?.let { msg ->
      snackbarHostState.showSnackbar(msg)
      viewModel.clearBanner()
    }
  }

  val audioPermissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
      toolsVm.onAudioPermissionResult(granted, notify)
    }

  val onToggleAudioMeterOrRequestPermission =
    remember(toolsVm, audioPermissionLauncher) {
      {
        if (toolsVm.soundMeterState.value.hasAudioPermission) toolsVm.toggleSoundMeter()
        else audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
      }
    }

  LiquidGlassBackground(mood = deviceMood) {
    Scaffold(
      containerColor = Color.Transparent,
      snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
      topBar = {
        NextToolsTopBar(
          pagerState = pagerState,
          offline = offline,
          onToggleOffline = { viewModel.toggleOfflineMode(!offline) },
        )
      },
      bottomBar = {
        NextToolsBottomDock(
          pagerState = pagerState,
          onSelectTab = { index, tab ->
            viewModel.selectTab(tab)
            coroutineScope.launch {
              pagerState.animateScrollToPage(
                page = index,
                animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
              )
            }
          },
        )
      },
    ) { innerPadding ->
      HorizontalPager(
        state = pagerState,
        modifier = Modifier.fillMaxSize().padding(innerPadding),
        beyondViewportPageCount = 1,
        key = { tabs[it].name },
      ) { pageIndex ->
        when (tabs[pageIndex]) {
          NextToolsTab.HARDWARE ->
            HardwareTabPage(
              viewModel = viewModel,
              hardwareVm = hardwareVm,
              storageSecVm = storageSecVm,
              toolsVm = toolsVm,
              recordsVm = recordsVm,
              hardwareCheckModalOpen = hardwareCheckModalOpen,
              onToggleAudioMeterOrRequestPermission = onToggleAudioMeterOrRequestPermission,
              haptic = haptic,
              notify = notify,
            )

          NextToolsTab.SENSORES ->
            SensorsTabPage(
              hardwareVm = hardwareVm,
              toolsVm = toolsVm,
              recordsVm = recordsVm,
              offline = offline,
              onToggleAudioMeterOrRequestPermission = onToggleAudioMeterOrRequestPermission,
              haptic = haptic,
              notify = notify,
            )

          NextToolsTab.RED ->
            NetworkTabPage(
              viewModel = viewModel,
              networkVm = networkVm,
              recordsVm = recordsVm,
              offline = offline,
              notify = notify,
            )

          NextToolsTab.ARCHIVOS ->
            RecordsTabPage(
              toolsVm = toolsVm,
              networkVm = networkVm,
              recordsVm = recordsVm,
              notify = notify,
            )
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NextToolsTopBar(
  pagerState: PagerState,
  offline: Boolean,
  onToggleOffline: () -> Unit,
) {
  val currentHeaderTab by remember(pagerState) { derivedStateOf { NextToolsTab.entries[pagerState.currentPage] } }
  CenterAlignedTopAppBar(
    title = {
      Text(
        text = "${stringResource(R.string.app_name)} • ${currentHeaderTab.label}",
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    },
    actions = {
      FilterChip(
        selected = offline,
        onClick = onToggleOffline,
        label = {
          Text(
            text = if (offline) "Offline" else "Red OK",
            style = MaterialTheme.typography.labelMedium,
          )
        },
        modifier = Modifier.padding(end = 10.dp),
      )
    },
    colors =
      TopAppBarDefaults.topAppBarColors(
        containerColor = Color.Transparent,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
      ),
  )
}

@Composable
private fun NextToolsBottomDock(
  pagerState: PagerState,
  onSelectTab: (Int, NextToolsTab) -> Unit,
) {
  val isDark = isSystemInDarkTheme()
  val tabs = NextToolsTab.entries
  val targetPage by remember(pagerState) { derivedStateOf { pagerState.targetPage } }

  Box(
    modifier =
      Modifier
        .fillMaxWidth()
        .navigationBarsPadding()
        .padding(horizontal = 14.dp, vertical = 8.dp),
    contentAlignment = Alignment.Center,
  ) {
    Surface(
      modifier = Modifier.widthIn(max = 600.dp).fillMaxWidth(),
      shape = RoundedCornerShape(28.dp),
      color = if (isDark) Color(0xD9131C2E) else Color(0xEBFFFFFF),
      border = BorderStroke(1.dp, if (isDark) Color(0x40FFFFFF) else Color(0x66CBD5E1)),
      tonalElevation = 0.dp,
    ) {
      NavigationBar(containerColor = Color.Transparent, tonalElevation = 0.dp) {
        tabs.forEachIndexed { index, tab ->
          val isSelected = targetPage == index
          val iconScale by animateFloatAsState(
            targetValue = if (isSelected) 1.15f else 1.0f,
            animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
            label = "EscalaIconoPestana",
          )
          val icon =
            when (tab) {
              NextToolsTab.HARDWARE -> NextToolsIcons.HardwareChip
              NextToolsTab.SENSORES -> NextToolsIcons.CompassSensors
              NextToolsTab.RED -> NextToolsIcons.NetworkRadar
              NextToolsTab.ARCHIVOS -> NextToolsIcons.StorageVault
            }
          NavigationBarItem(
            selected = isSelected,
            onClick = { onSelectTab(index, tab) },
            icon = { Icon(imageVector = icon, contentDescription = tab.label, modifier = Modifier.scale(iconScale)) },
            label = { Text(tab.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
          )
        }
      }
    }
  }
}
