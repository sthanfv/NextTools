package com.nexttools.app

import android.Manifest
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nexttools.app.core.execution.SubTabResourcePolicy
import com.nexttools.app.core.proactive.ProactiveCheckRunner
import com.nexttools.app.domain.insights.HealthMood
import com.nexttools.app.domain.insights.HumanInsightsEngine
import com.nexttools.app.ui.NextToolsTab
import com.nexttools.app.ui.NextToolsViewModel
import com.nexttools.app.ui.components.LiquidGlassBackground
import com.nexttools.app.ui.components.NextToolsFloatingSnackbarHost
import com.nexttools.app.ui.components.PrivilegeVisualPolicy
import com.nexttools.app.ui.components.QuickToolSearchSheet
import com.nexttools.app.ui.components.WifiSecurityAuditDialog
import com.nexttools.app.ui.navigation.AdaptiveLayoutPolicy
import com.nexttools.app.ui.navigation.BatteryPowerMonitorOverlay
import com.nexttools.app.ui.navigation.HardwareTabPage
import com.nexttools.app.ui.navigation.NetworkTabPage
import com.nexttools.app.ui.navigation.NextToolsBottomDock
import com.nexttools.app.ui.navigation.NextToolsNavigationRail
import com.nexttools.app.ui.navigation.NextToolsTopBar
import com.nexttools.app.ui.navigation.PredictiveBackTransform
import com.nexttools.app.ui.navigation.RecordsTabPage
import com.nexttools.app.ui.navigation.SensorsTabPage
import com.nexttools.app.ui.theme.LocalSystemAnimatorsEnabled
import com.nexttools.app.ui.viewmodel.HardwareMaintenanceViewModel
import com.nexttools.app.ui.viewmodel.NetworkDiagnosticsViewModel
import com.nexttools.app.ui.viewmodel.PrivilegeAndPowerViewModel
import com.nexttools.app.ui.viewmodel.RecordsHistoryViewModel
import com.nexttools.app.ui.viewmodel.StorageAndSecurityViewModel
import com.nexttools.app.ui.viewmodel.ToolsSensorsViewModel
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map

private const val TAB_TRANSITION_DURATION_MS = 220

/**
 * Contenedor principal Liquid Glass Material 3 con encabezado limpio, selector rápido de tema,
 * barras auto-ocultables aisladas y transiciones de pestaña a 60/120 FPS sin re-inflación.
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
  val privilegeState by privilegeVm.privilegeState.collectAsStateWithLifecycle()
  val pendingWifiAuditPrompt by ProactiveCheckRunner.pendingInAppPrompt.collectAsStateWithLifecycle()
  val appContext = LocalContext.current.applicationContext
  var quickSearchOpen by remember { mutableStateOf(false) }

  val offlineFlow = remember(viewModel) { viewModel.alertConfig.map { it.offlineModeEnabled }.distinctUntilChanged() }
  val offline by offlineFlow.collectAsStateWithLifecycle(initialValue = false)

  val moodFlow =
    remember(hardwareVm) {
      hardwareVm.hardwareState.map { HumanInsightsEngine.evaluateDevice(it).mood }.distinctUntilChanged()
    }
  val deviceMood by moodFlow.collectAsStateWithLifecycle(initialValue = HealthMood.OPTIMO)

  val snackbarHostState = remember { SnackbarHostState() }
  val pagerState = rememberPagerState(initialPage = selectedTab.ordinal) { tabs.size }
  val topBarScrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
  // Estado encapsulado sin delegado `by` para que ocultar el dock no recomponga HorizontalPager ni Scaffold
  val bottomDockVisibleState = remember { mutableStateOf(true) }

  val bottomDockScrollConnection = remember {
    object : NestedScrollConnection {
      private var accumulatedDy = 0f

      override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        val reversedToUp = available.y < 0f && accumulatedDy > 0f
        val reversedToDown = available.y > 0f && accumulatedDy < 0f
        if (reversedToUp || reversedToDown) {
          accumulatedDy = 0f
        }
        accumulatedDy += available.y
        if (accumulatedDy < -56f) {
          if (bottomDockVisibleState.value) bottomDockVisibleState.value = false
          accumulatedDy = 0f
        } else if (accumulatedDy > 40f) {
          if (!bottomDockVisibleState.value) bottomDockVisibleState.value = true
          accumulatedDy = 0f
        }
        return Offset.Zero
      }
    }
  }

  val notify = viewModel::showBannerMessage
  val haptic = viewModel::triggerSoftHaptic
  val density = LocalDensity.current
  val windowPx = LocalWindowInfo.current.containerSize
  val adaptiveSpec =
    AdaptiveLayoutPolicy.resolve(
      with(density) { windowPx.width.toDp().value.toInt() },
      with(density) { windowPx.height.toDp().value.toInt() },
    )
  val animatorsEnabled = LocalSystemAnimatorsEnabled.current
  val predictiveBackProgressState = remember { mutableFloatStateOf(0f) }
  val predictiveBackEdgeState = remember { mutableIntStateOf(PredictiveBackTransform.EDGE_LEFT) }

  LaunchedEffect(adaptiveSpec.useNavigationRail) {
    bottomDockVisibleState.value = true
  }

  LaunchedEffect(powerMonitorOpen) {
    if (!powerMonitorOpen) predictiveBackProgressState.floatValue = 0f
  }

  // Gesto Atrás Predictivo Android 14–16 en el Monitor de Energía (nunca intercepta raíz para preservar Back-to-Home)
  PredictiveBackHandler(enabled = powerMonitorOpen) { progressFlow ->
    try {
      progressFlow.collect { backEvent ->
        predictiveBackProgressState.floatValue = backEvent.progress
        predictiveBackEdgeState.intValue = backEvent.swipeEdge
      }
      viewModel.setPowerMonitorOpen(false)
    } catch (_: CancellationException) {
      // Cancelación normal cuando el usuario aborta el gesto de retroceso
    } finally {
      predictiveBackProgressState.floatValue = 0f
    }
  }

  var activeHardwareSubTab by rememberSaveable { mutableIntStateOf(SubTabResourcePolicy.HARDWARE_SUBTAB_HEALTH) }
  var activeSensorsSubTab by rememberSaveable { mutableIntStateOf(SubTabResourcePolicy.SENSORS_SUBTAB_UTILITIES) }
  var activeNetworkSubTab by rememberSaveable { mutableIntStateOf(SubTabResourcePolicy.NETWORK_SUBTAB_STATUS) }
  var qrCameraAllowed by remember { mutableStateOf(false) }

  // Sincroniza inmediatamente la sub-pestaña destino cuando se navega desde Buscador, Notificación o Acceso Directo
  LaunchedEffect(subTabRequest?.nonce) {
    val req = subTabRequest ?: return@LaunchedEffect
    when (req.tab) {
      NextToolsTab.HARDWARE -> activeHardwareSubTab = req.subTab.coerceIn(0, 3)
      NextToolsTab.SENSORES -> activeSensorsSubTab = req.subTab.coerceIn(0, 3)
      NextToolsTab.RED -> activeNetworkSubTab = req.subTab.coerceIn(0, 3)
      NextToolsTab.ARCHIVOS -> Unit
    }
  }

  // Activa flujos de hardware/sensores/GPS/cámara/red estrictamente por sub-pestaña asentada (0 consumo fuera de vista)
  LaunchedEffect(
    pagerState, hardwareCheckModalOpen, powerMonitorOpen,
    activeHardwareSubTab, activeSensorsSubTab, activeNetworkSubTab,
  ) {
    snapshotFlow { pagerState.settledPage to pagerState.isScrollInProgress }
      .distinctUntilChanged()
      .filter { (_, isScrolling) -> !isScrolling }
      .collect { (settledIndex, _) ->
        val activeTab = tabs[settledIndex]
        bottomDockVisibleState.value = true
        if (activeTab != viewModel.selectedTab.value) viewModel.selectTab(activeTab)
        val gates =
          SubTabResourcePolicy.resolve(
            activeTab = activeTab, powerMonitorOpen = powerMonitorOpen,
            hardwareCheckModalOpen = hardwareCheckModalOpen, hardwareSubTab = activeHardwareSubTab,
            sensorsSubTab = activeSensorsSubTab, networkSubTab = activeNetworkSubTab,
          )
        qrCameraAllowed = gates.qrCameraActive
        hardwareVm.setTabActive(gates.hardwareTelemetryActive)
        if (activeTab == NextToolsTab.HARDWARE && !gates.hardwareTelemetryActive) {
          hardwareVm.ensureInitialHardwareSnapshot()
          if (activeHardwareSubTab == SubTabResourcePolicy.HARDWARE_SUBTAB_CLEAN) {
            hardwareVm.ensureInstalledAppsLoaded()
          }
        }
        toolsVm.setActiveSubTabResources(
          sensorsActive = gates.physicalSensorsActive, gpsActive = gates.gpsRadioActive,
          checkModalOpen = hardwareCheckModalOpen, soundMeterAllowed = gates.soundMeterAllowed,
        )
        if (activeTab == NextToolsTab.SENSORES && activeSensorsSubTab == SubTabResourcePolicy.SENSORS_SUBTAB_GPS) {
          toolsVm.ensureSensorInventoryLoaded()
        }
        networkVm.setTabActive(gates.networkMonitorActive)
        if (activeTab == NextToolsTab.RED && !gates.networkMonitorActive) {
          if (activeNetworkSubTab == SubTabResourcePolicy.NETWORK_SUBTAB_FIREWALL) networkVm.ensureFirewallLoaded()
          else networkVm.refreshNetworkSnapshotOnce()
        }
      }
  }

  val lifecycleOwner = LocalLifecycleOwner.current
  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME) {
        privilegeVm.refreshPrivilegeState()
      } else if (event == Lifecycle.Event.ON_STOP) {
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

  // Única fuente de verdad para cambiar de página: transición suave en vecinas e instantánea en saltos largos
  LaunchedEffect(selectedTab) {
    val targetPage = selectedTab.ordinal
    if (pagerState.currentPage != targetPage) {
      val pageDelta = abs(targetPage - pagerState.currentPage)
      if (pageDelta == 1) {
        pagerState.animateScrollToPage(
          page = targetPage,
          animationSpec = tween(durationMillis = TAB_TRANSITION_DURATION_MS, easing = FastOutSlowInEasing),
        )
      } else {
        pagerState.scrollToPage(targetPage)
      }
    }
  }

  LaunchedEffect(banner) {
    banner?.let { msg ->
      snackbarHostState.showSnackbar(message = msg, duration = SnackbarDuration.Long, withDismissAction = true)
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
        BatteryPowerMonitorOverlay(
          hardwareVm = hardwareVm,
          privilegeVm = privilegeVm,
          snackbarHostState = snackbarHostState,
          predictiveBackProgressState = predictiveBackProgressState,
          predictiveBackEdgeState = predictiveBackEdgeState,
          animatorsEnabled = animatorsEnabled,
          onNavigateBack = { viewModel.setPowerMonitorOpen(false) },
          notify = notify,
        )
      } else {
        Row(modifier = Modifier.fillMaxSize()) {
          if (adaptiveSpec.useNavigationRail) {
            NextToolsNavigationRail(
              pagerState = pagerState,
              isCompactHeight = adaptiveSpec.isCompactHeight,
              onSelectTab = { _, tab ->
                bottomDockVisibleState.value = true
                viewModel.selectTab(tab)
              },
            )
          }
          Box(modifier = Modifier.weight(1f).fillMaxSize()) {
            Scaffold(
              containerColor = Color.Transparent,
              snackbarHost = {
                val snackbarBottomPadding =
                  if (!adaptiveSpec.useNavigationRail && bottomDockVisibleState.value) 88.dp else 12.dp
                NextToolsFloatingSnackbarHost(
                  hostState = snackbarHostState,
                  modifier = Modifier.navigationBarsPadding().padding(bottom = snackbarBottomPadding),
                )
              },
              topBar = {
                NextToolsTopBar(
                  offline = offline, scrollBehavior = topBarScrollBehavior,
                  onThemeSwitched = viewModel::notifyThemeSwitched, onOpenQuickSearch = { quickSearchOpen = true },
                  onToggleOffline = { viewModel.toggleOfflineMode(!offline) }, privilegeState = privilegeState,
                  onPrivilegeStripClick = {
                    if (privilegeState.shizukuBinderAlive && !privilegeState.shizukuPermissionGranted) {
                      privilegeVm.requestShizukuPermission(notify)
                    } else {
                      viewModel.navigateToTool(NextToolsTab.HARDWARE, SubTabResourcePolicy.HARDWARE_SUBTAB_HEALTH)
                      notify(PrivilegeVisualPolicy.resolveTopStripFeedback(privilegeState))
                    }
                  },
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
                      viewModel = viewModel, hardwareVm = hardwareVm, storageSecVm = storageSecVm,
                      toolsVm = toolsVm, networkVm = networkVm, recordsVm = recordsVm,
                      hardwareCheckModalOpen = hardwareCheckModalOpen, subTabRequest = subTabRequest,
                      onToggleAudioMeterOrRequestPermission = onToggleAudioMeterOrRequestPermission,
                      haptic = haptic, notify = notify, privilegeVm = privilegeVm,
                      onSubTabChanged = { activeHardwareSubTab = it },
                    )
                  NextToolsTab.SENSORES ->
                    SensorsTabPage(
                      viewModel = viewModel, hardwareVm = hardwareVm, toolsVm = toolsVm, recordsVm = recordsVm,
                      offline = offline, subTabRequest = subTabRequest, qrCameraAllowed = qrCameraAllowed,
                      onSubTabChanged = { activeSensorsSubTab = it },
                      onToggleAudioMeterOrRequestPermission = onToggleAudioMeterOrRequestPermission,
                      haptic = haptic, notify = notify,
                    )
                  NextToolsTab.RED ->
                    NetworkTabPage(
                      viewModel = viewModel, networkVm = networkVm, recordsVm = recordsVm, offline = offline,
                      subTabRequest = subTabRequest, onSubTabChanged = { activeNetworkSubTab = it }, notify = notify,
                    )
                  NextToolsTab.ARCHIVOS ->
                    RecordsTabPage(toolsVm = toolsVm, networkVm = networkVm, recordsVm = recordsVm, notify = notify)
                }
              }
            }

            if (!adaptiveSpec.useNavigationRail) {
              NextToolsBottomDock(
                pagerState = pagerState, visibleProvider = { bottomDockVisibleState.value },
                modifier = Modifier.align(Alignment.BottomCenter),
                onSelectTab = { _, tab ->
                  bottomDockVisibleState.value = true
                  viewModel.selectTab(tab)
                },
              )
            }
          }
        }
      }

      if (quickSearchOpen) {
        QuickToolSearchSheet(
          onDismiss = { quickSearchOpen = false },
          onSelectTool = { tool ->
            bottomDockVisibleState.value = true
            viewModel.navigateToTool(tool.targetTab, tool.targetSubTab, tool.opensHardwareCheck, tool.opensPowerMonitor)
          },
        )
      }

      pendingWifiAuditPrompt?.let { prompt ->
        WifiSecurityAuditDialog(
          prompt = prompt,
          offlineMode = offline,
          onAnalyzeNetwork = {
            ProactiveCheckRunner.dismissInAppPrompt(prompt.alertKey)
            bottomDockVisibleState.value = true
            viewModel.navigateToTool(NextToolsTab.RED, subTab = 2)
            networkVm.runLanScanAfterRefresh(offline, notify)
          },
          onTrustNetwork = { fp ->
            ProactiveCheckRunner.trustWifiFingerprint(appContext, fp)
            notify("Red marcada como confiable. No volverá a sugerirse salvo si es abierta.")
          },
          onDismiss = { ProactiveCheckRunner.dismissInAppPrompt(prompt.alertKey) },
        )
      }
    }
  }
}
