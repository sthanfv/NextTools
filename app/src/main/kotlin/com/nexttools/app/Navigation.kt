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
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.runtime.LaunchedEffect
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nexttools.app.domain.insights.HumanInsightsEngine
import com.nexttools.app.ui.NextToolsTab
import com.nexttools.app.ui.NextToolsViewModel
import com.nexttools.app.ui.components.LiquidGlassBackground
import com.nexttools.app.ui.components.NextToolsIcons
import com.nexttools.app.ui.screens.HardwareScreen
import com.nexttools.app.ui.screens.NetworkScreen
import com.nexttools.app.ui.screens.RecordsScreen
import com.nexttools.app.ui.screens.SensorsScreen
import kotlinx.coroutines.launch

/**
 * Contenedor principal Liquid Glass con transición deslizable HorizontalPager a 60/120 Hz,
 * iconos inferiores con animación elástica y adaptación ergonómica para Celular y Tablet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainNavigation(viewModel: NextToolsViewModel = viewModel()) {
  val tabs = NextToolsTab.entries
  val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
  val hardware by viewModel.hardwareState.collectAsStateWithLifecycle()
  val governance by viewModel.governanceState.collectAsStateWithLifecycle()
  val sensors by viewModel.sensorsState.collectAsStateWithLifecycle()
  val gps by viewModel.gpsWeatherState.collectAsStateWithLifecycle()
  val network by viewModel.networkState.collectAsStateWithLifecycle()
  val diagnosticRunning by viewModel.diagnosticRunning.collectAsStateWithLifecycle()
  val lastDiagnostic by viewModel.lastNetworkDiagnostic.collectAsStateWithLifecycle()
  val records by viewModel.savedRecords.collectAsStateWithLifecycle()
  val installedApps by viewModel.installedApps.collectAsStateWithLifecycle()
  val banner by viewModel.statusBanner.collectAsStateWithLifecycle()

  val snackbarHostState = remember { SnackbarHostState() }
  val coroutineScope = rememberCoroutineScope()
  val pagerState = rememberPagerState(initialPage = selectedTab.ordinal) { tabs.size }
  val deviceMood = remember(hardware) { HumanInsightsEngine.evaluateDevice(hardware).mood }
  val isDark = isSystemInDarkTheme()

  // Sincroniza el deslizamiento táctil del usuario con el estado del ViewModel (para activar/apagar sensores)
  LaunchedEffect(pagerState.settledPage) {
    val settledTab = tabs[pagerState.settledPage]
    if (settledTab != selectedTab) {
      viewModel.selectTab(settledTab)
    }
  }

  LaunchedEffect(banner) {
    banner?.let { msg ->
      snackbarHostState.showSnackbar(msg)
      viewModel.clearBanner()
    }
  }

  val locationPermissionLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
      viewModel.onLocationPermissionResult()
    }

  val exportJsonLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
      if (uri != null) viewModel.exportRecordsToStorageUri(uri, asCsv = false)
    }

  val exportCsvLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
      if (uri != null) viewModel.exportRecordsToStorageUri(uri, asCsv = true)
    }

  val currentHeaderTab = tabs[pagerState.currentPage]

  LiquidGlassBackground(mood = deviceMood) {
    Scaffold(
      containerColor = Color.Transparent,
      snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
      topBar = {
        CenterAlignedTopAppBar(
          title = {
            Text(
              text = "${stringResource(R.string.app_name)} • ${currentHeaderTab.label}",
              fontWeight = FontWeight.Bold,
            )
          },
          colors =
            TopAppBarDefaults.topAppBarColors(
              containerColor = Color.Transparent,
              titleContentColor = MaterialTheme.colorScheme.onSurface,
            ),
        )
      },
      bottomBar = {
        Box(
          modifier =
            Modifier
              .fillMaxWidth()
              .navigationBarsPadding()
              .padding(horizontal = 14.dp, vertical = 8.dp),
          contentAlignment = Alignment.Center,
        ) {
          // En Tablet limita el ancho de la cápsula flotante para verse elegante como dock de iPadOS/HyperOS Pad
          Surface(
            modifier = Modifier.widthIn(max = 600.dp).fillMaxWidth(),
            shape = RoundedCornerShape(28.dp),
            color = if (isDark) Color(0xD9131C2E) else Color(0xEBFFFFFF),
            border =
              BorderStroke(
                1.dp,
                if (isDark) Color(0x40FFFFFF) else Color(0x66CBD5E1),
              ),
            tonalElevation = 0.dp,
          ) {
            NavigationBar(
              containerColor = Color.Transparent,
              tonalElevation = 0.dp,
            ) {
              tabs.forEachIndexed { index, tab ->
                val isSelected = pagerState.targetPage == index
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
                  onClick = {
                    viewModel.selectTab(tab)
                    coroutineScope.launch {
                      pagerState.animateScrollToPage(
                        page = index,
                        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
                      )
                    }
                  },
                  icon = {
                    Icon(
                      imageVector = icon,
                      contentDescription = tab.label,
                      modifier = Modifier.scale(iconScale),
                    )
                  },
                  label = {
                    Text(
                      text = tab.label,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                  },
                )
              }
            }
          }
        }
      },
    ) { innerPadding ->
      HorizontalPager(
        state = pagerState,
        modifier = Modifier.fillMaxSize().padding(innerPadding),
        beyondViewportPageCount = 1,
      ) { pageIndex ->
        when (tabs[pageIndex]) {
          NextToolsTab.HARDWARE ->
            HardwareScreen(
              snapshot = hardware,
              governance = governance,
              installedApps = installedApps,
              onOptimizeMemoryClick = viewModel::runSafeMemoryOptimization,
              onSelectCpuProfile = viewModel::applyCpuGovernorProfile,
              onStopAppClick = viewModel::requestStopApp,
              onUninstallAppClick = viewModel::requestUninstallApp,
              onRefreshAppsClick = viewModel::refreshInstalledApps,
              onSaveSnapshotClick = viewModel::saveFullSystemSnapshotToDb,
            )

          NextToolsTab.SENSORES ->
            SensorsScreen(
              sensors = sensors,
              gps = gps,
              governance = governance,
              onToggleFlashlight = viewModel::toggleFlashlight,
              onToggleSpeakerCleaner = viewModel::toggleSpeakerWaterCleaner,
              onRequestLocationPermission = {
                locationPermissionLauncher.launch(
                  arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION,
                  )
                )
              },
              onFetchWeatherClick = viewModel::fetchWeatherForCurrentGps,
              onSaveWaypointClick = viewModel::saveCurrentWaypointToDb,
            )

          NextToolsTab.RED ->
            NetworkScreen(
              network = network,
              isRunningDiagnostic = diagnosticRunning,
              lastDiagnostic = lastDiagnostic,
              onRunQuickCheck = viewModel::runQuickInternetCheck,
              onQueryPublicIp = viewModel::queryPublicIp,
              onRunLatency = viewModel::runLatencyTest,
              onRunDns = viewModel::runDnsTest,
              onRunHttps = viewModel::runHttpsTest,
            )

          NextToolsTab.ARCHIVOS ->
            RecordsScreen(
              records = records,
              onCaptureNewSnapshot = viewModel::saveFullSystemSnapshotToDb,
              onExportJsonFile = {
                exportJsonLauncher.launch("nexttools_respaldo_${System.currentTimeMillis()}.json")
              },
              onExportCsvFile = {
                exportCsvLauncher.launch("nexttools_historial_${System.currentTimeMillis()}.csv")
              },
              onDeleteRecord = viewModel::deleteRecord,
              onClearAllRecords = viewModel::clearAllRecords,
            )
        }
      }
    }
  }
}
