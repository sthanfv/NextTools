package com.nexttools.app

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.CubicBezierEasing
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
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
import com.nexttools.app.ui.NextToolsTab
import com.nexttools.app.ui.NextToolsViewModel
import com.nexttools.app.ui.components.LiquidGlassBackground
import com.nexttools.app.ui.components.NextToolsIcons
import com.nexttools.app.ui.components.QuickToolSearchSheet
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
 * Contenedor principal Liquid Glass (v2.1.0) con encabezado limpio solo de marca,
 * barras auto-ocultables al hacer scroll vertical (estilo YouTube) y aislamiento a 120 FPS.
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
) {
  val tabs = NextToolsTab.entries
  val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
  val subTabRequest by viewModel.subTabRequest.collectAsStateWithLifecycle()
  val hardwareCheckModalOpen by viewModel.hardwareCheckModalOpen.collectAsStateWithLifecycle()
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

  LaunchedEffect(selectedTab, hardwareCheckModalOpen) {
    bottomDockVisible = true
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
          .nestedScroll(topBarScrollBehavior.nestedScrollConnection)
          .nestedScroll(bottomDockScrollConnection),
    ) {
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
            onOpenQuickSearch = { quickSearchOpen = true },
            onToggleOffline = { viewModel.toggleOfflineMode(!offline) },
          )
        },
      ) { innerPadding ->
        HorizontalPager(
          state = pagerState,
          modifier = Modifier.fillMaxSize().padding(top = innerPadding.calculateTopPadding()),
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
                subTabRequest = subTabRequest,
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

      if (quickSearchOpen) {
        QuickToolSearchSheet(
          onDismiss = { quickSearchOpen = false },
          onSelectTool = { tool ->
            bottomDockVisible = true
            viewModel.navigateToTool(
              tab = tool.targetTab,
              subTab = tool.targetSubTab,
              opensHardwareCheck = tool.opensHardwareCheck,
            )
          },
        )
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NextToolsTopBar(
  offline: Boolean,
  scrollBehavior: TopAppBarScrollBehavior,
  onOpenQuickSearch: () -> Unit,
  onToggleOffline: () -> Unit,
) {
  TopAppBar(
    scrollBehavior = scrollBehavior,
    title = {
      Text(
        text = stringResource(R.string.app_name),
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.ExtraBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    },
    actions = {
      IconButton(onClick = onOpenQuickSearch) {
        Icon(
          imageVector = NextToolsIcons.Search,
          contentDescription = stringResource(R.string.action_search_tools),
        )
      }
      FilterChip(
        selected = offline,
        onClick = onToggleOffline,
        label = {
          Text(
            text =
              if (offline) stringResource(R.string.mode_offline_chip)
              else stringResource(R.string.mode_online_chip),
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

@Composable
private fun NextToolsBottomDock(
  pagerState: PagerState,
  visible: Boolean,
  onSelectTab: (Int, NextToolsTab) -> Unit,
  modifier: Modifier = Modifier,
) {
  val isDark = isSystemInDarkTheme()
  val tabs = NextToolsTab.entries
  val targetPage by remember(pagerState) { derivedStateOf { pagerState.targetPage } }
  val smoothDockEasing = remember { CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f) }
  val hideProgress by animateFloatAsState(
    targetValue = if (visible) 0f else 1f,
    animationSpec = tween(durationMillis = 460, easing = smoothDockEasing),
    label = "DeslizamientoDockInferior",
  )

  if (hideProgress >= 0.98f && !visible) return

  Box(
    modifier =
      modifier
        .fillMaxWidth()
        .graphicsLayer {
          translationY = hideProgress * (size.height + 42f)
          alpha = 1f - (hideProgress * 0.4f)
        }
        .navigationBarsPadding()
        .padding(horizontal = 14.dp, vertical = 8.dp),
    contentAlignment = Alignment.Center,
  ) {
    Surface(
      modifier = Modifier.widthIn(max = 600.dp).fillMaxWidth(),
      shape = RoundedCornerShape(28.dp),
      color = if (isDark) Color(0xE6101827) else Color(0xF2FFFFFF),
      border = BorderStroke(1.dp, if (isDark) Color(0x38FFFFFF) else Color(0x66CBD5E1)),
      tonalElevation = 0.dp,
    ) {
      NavigationBar(containerColor = Color.Transparent, tonalElevation = 0.dp) {
        tabs.forEachIndexed { index, tab ->
          val isSelected = targetPage == index
          val iconScale by animateFloatAsState(
            targetValue = if (isSelected) 1.14f else 1.0f,
            animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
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
            label = { Text(labelText, maxLines = 1, overflow = TextOverflow.Ellipsis) },
          )
        }
      }
    }
  }
}
