package com.nexttools.app

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nexttools.app.domain.insights.HealthMood
import com.nexttools.app.domain.insights.HumanInsightsEngine
import com.nexttools.app.ui.NextToolsTab
import com.nexttools.app.ui.NextToolsViewModel
import com.nexttools.app.ui.components.LiquidGlassBackground
import com.nexttools.app.ui.components.QuickToolSearchSheet
import com.nexttools.app.ui.navigation.BatteryPowerMonitorPage
import com.nexttools.app.ui.navigation.HardwareTabPage
import com.nexttools.app.ui.navigation.NetworkTabPage
import com.nexttools.app.ui.navigation.NextToolsBottomDock
import com.nexttools.app.ui.navigation.NextToolsTopBar
import com.nexttools.app.ui.navigation.RecordsTabPage
import com.nexttools.app.ui.navigation.SensorsTabPage
import com.nexttools.app.ui.viewmodel.HardwareMaintenanceViewModel
import com.nexttools.app.ui.viewmodel.NetworkDiagnosticsViewModel
import com.nexttools.app.ui.viewmodel.PrivilegeAndPowerViewModel
import com.nexttools.app.ui.viewmodel.RecordsHistoryViewModel
import com.nexttools.app.ui.viewmodel.StorageAndSecurityViewModel
import com.nexttools.app.ui.viewmodel.ToolsSensorsViewModel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Contenedor principal Liquid Glass Material 3 con encabezado limpio, selector rápido de tema,
 * barras auto-ocultables al hacer scroll vertical y aislamiento a 120 FPS.
 */
@OptIn(ExperimentalMaterial3Api::class)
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
  privilegeVm: PrivilegeAndPowerViewModel = viewModel(),
) {
  val tabs = NextToolsTab.entries
  val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
  val subTabRequest by viewModel.subTabRequest.collectAsStateWithLifecycle()
  val hardwareCheckModalOpen by viewModel.hardwareCheckModalOpen.collectAsStateWithLifecycle()
  val powerMonitorOpen by viewModel.powerMonitorOpen.collectAsStateWithLifecycle()
  val banner by viewModel.statusBanner.collectAsStateWithLifecycle()
  var quickSearchOpen by remember { mutableStateOf(false) }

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
  val topBarScrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
  var bottomDockVisible by remember { mutableStateOf(true) }

  val bottomDockScrollConnection = remember {
    object : NestedScrollConnection {
      private var accumulatedDy = 0f

      override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if ((available.y < 0f && accumulatedDy > 0f) || (available.y > 0f && accumulatedDy < 0f)) {
          accumulatedDy = 0f
        }
        accumulatedDy += available.y
        if (accumulatedDy < -32f) {
          bottomDockVisible = false
          accumulatedDy = 0f
        } else if (accumulatedDy > 28f) {
          bottomDockVisible = true
          accumulatedDy = 0f
        }
        return Offset.Zero
      }
    }
  }

  val notify = viewModel::showBannerMessage
  val haptic = viewModel::triggerSoftHaptic

  BackHandler(enabled = powerMonitorOpen) {
    viewModel.setPowerMonitorOpen(false)
  }

  LaunchedEffect(selectedTab, hardwareCheckModalOpen, powerMonitorOpen) {
    bottomDockVisible = true
    hardwareVm.setTabActive(selectedTab == NextToolsTab.HARDWARE || powerMonitorOpen)
    toolsVm.setActiveContext(
      toolsTabOpen = selectedTab == NextToolsTab.SENSORES && !powerMonitorOpen,
      checkModalOpen = hardwareCheckModalOpen,
    )
    networkVm.setTabActive(selectedTab == NextToolsTab.RED && !powerMonitorOpen)
  }

  val lifecycleOwner = LocalLifecycleOwner.current
  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_STOP) {
        hardwareVm.onAppBackgrounded()
        privilegeVm.onAppBackgrounded()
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
      viewModel.applyLaunchShortcut(launchShortcutAction)
      onShortcutConsumed()
    }
  }

  LaunchedEffect(selectedTab) {
    if (pagerState.currentPage != selectedTab.ordinal) {
      pagerState.animateScrollToPage(selectedTab.ordinal)
    }
  }

  LaunchedEffect(pagerState.settledPage) {
    bottomDockVisible = true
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
    Box(
      modifier =
        Modifier
          .fillMaxSize()
          .semantics { testTagsAsResourceId = true }
          .nestedScroll(topBarScrollBehavior.nestedScrollConnection)
          .nestedScroll(bottomDockScrollConnection),
    ) {
      if (powerMonitorOpen) {
        BatteryPowerMonitorPage(
          hardwareVm = hardwareVm,
          privilegeVm = privilegeVm,
          onNavigateBack = { viewModel.setPowerMonitorOpen(false) },
          notify = notify,
        )
        SnackbarHost(
          hostState = snackbarHostState,
          modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 16.dp),
        )
      } else {
        Scaffold(
          containerColor = Color.Transparent,
          snackbarHost = {
            SnackbarHost(
              hostState = snackbarHostState,
              modifier = Modifier.navigationBarsPadding().padding(bottom = if (bottomDockVisible) 88.dp else 12.dp),
            )
          },
          topBar = {
            NextToolsTopBar(
              offline = offline,
              scrollBehavior = topBarScrollBehavior,
              onThemeSwitched = viewModel::notifyThemeSwitched,
              onOpenQuickSearch = { quickSearchOpen = true },
              onToggleOffline = { viewModel.toggleOfflineMode(!offline) },
            )
          },
        ) { innerPadding ->
          HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize().padding(top = innerPadding.calculateTopPadding()),
            beyondViewportPageCount = 0,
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
                  subTabRequest = subTabRequest,
                  onToggleAudioMeterOrRequestPermission = onToggleAudioMeterOrRequestPermission,
                  haptic = haptic,
                  notify = notify,
                  privilegeVm = privilegeVm,
                )

              NextToolsTab.SENSORES ->
                SensorsTabPage(
                  hardwareVm = hardwareVm,
                  toolsVm = toolsVm,
                  recordsVm = recordsVm,
                  offline = offline,
                  subTabRequest = subTabRequest,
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
                  subTabRequest = subTabRequest,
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

        NextToolsBottomDock(
          pagerState = pagerState,
          visible = bottomDockVisible,
          modifier = Modifier.align(Alignment.BottomCenter),
          onSelectTab = { index, tab ->
            bottomDockVisible = true
            viewModel.selectTab(tab)
            coroutineScope.launch {
              pagerState.animateScrollToPage(
                page = index,
                animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
              )
            }
          },
        )
      }

      if (quickSearchOpen) {
        QuickToolSearchSheet(
          onDismiss = { quickSearchOpen = false },
          onSelectTool = { tool ->
            bottomDockVisible = true
            viewModel.navigateToTool(
              tab = tool.targetTab,
              subTab = tool.targetSubTab,
              opensHardwareCheck = tool.opensHardwareCheck,
              opensPowerMonitor = tool.opensPowerMonitor,
            )
          },
        )
      }
    }
  }
}
