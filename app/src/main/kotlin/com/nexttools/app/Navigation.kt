package com.nexttools.app

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nexttools.app.ui.NextToolsTab
import com.nexttools.app.ui.NextToolsViewModel
import com.nexttools.app.ui.components.NextToolsIcons
import com.nexttools.app.ui.screens.HardwareScreen
import com.nexttools.app.ui.screens.NetworkScreen
import com.nexttools.app.ui.screens.RecordsScreen
import com.nexttools.app.ui.screens.SensorsScreen

/**
 * Contenedor principal Material 3 de NextTools con barra inferior de 4 módulos e integración nativa
 * con permisos en tiempo de ejecución y Storage Access Framework (SAF) para guardar archivos reales.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainNavigation(viewModel: NextToolsViewModel = viewModel()) {
  val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
  val hardware by viewModel.hardwareState.collectAsStateWithLifecycle()
  val sensors by viewModel.sensorsState.collectAsStateWithLifecycle()
  val gps by viewModel.gpsWeatherState.collectAsStateWithLifecycle()
  val network by viewModel.networkState.collectAsStateWithLifecycle()
  val diagnosticRunning by viewModel.diagnosticRunning.collectAsStateWithLifecycle()
  val lastDiagnostic by viewModel.lastNetworkDiagnostic.collectAsStateWithLifecycle()
  val records by viewModel.savedRecords.collectAsStateWithLifecycle()
  val banner by viewModel.statusBanner.collectAsStateWithLifecycle()

  val snackbarHostState = remember { SnackbarHostState() }

  LaunchedEffect(banner) {
    banner?.let { msg ->
      snackbarHostState.showSnackbar(msg)
      viewModel.clearBanner()
    }
  }

  // Lanzador oficial de permisos de ubicación de Android
  val locationPermissionLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
      viewModel.onLocationPermissionResult()
    }

  // Lanzadores del Storage Access Framework para guardar reportes reales .json y .csv en el teléfono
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

  Scaffold(
    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    topBar = {
      CenterAlignedTopAppBar(
        title = {
          Text(
            text = "${stringResource(R.string.app_name)} • ${selectedTab.label}",
            fontWeight = FontWeight.SemiBold,
          )
        },
        colors =
          TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
          ),
      )
    },
    bottomBar = {
      NavigationBar {
        NextToolsTab.entries.forEach { tab ->
          val icon =
            when (tab) {
              NextToolsTab.HARDWARE -> NextToolsIcons.HardwareChip
              NextToolsTab.SENSORES -> NextToolsIcons.CompassSensors
              NextToolsTab.RED -> NextToolsIcons.NetworkRadar
              NextToolsTab.ARCHIVOS -> NextToolsIcons.StorageVault
            }
          NavigationBarItem(
            selected = selectedTab == tab,
            onClick = { viewModel.selectTab(tab) },
            icon = { Icon(imageVector = icon, contentDescription = tab.label) },
            label = { Text(tab.label) },
          )
        }
      }
    },
  ) { innerPadding ->
    val contentModifier = Modifier.padding(innerPadding)
    when (selectedTab) {
      NextToolsTab.HARDWARE ->
        HardwareScreen(
          snapshot = hardware,
          onSaveSnapshotClick = viewModel::saveFullSystemSnapshotToDb,
          modifier = contentModifier,
        )

      NextToolsTab.SENSORES ->
        SensorsScreen(
          sensors = sensors,
          gps = gps,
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
          modifier = contentModifier,
        )

      NextToolsTab.RED ->
        NetworkScreen(
          network = network,
          isRunningDiagnostic = diagnosticRunning,
          lastDiagnostic = lastDiagnostic,
          onQueryPublicIp = viewModel::queryPublicIp,
          onRunLatency = viewModel::runLatencyTest,
          onRunDns = viewModel::runDnsTest,
          onRunHttps = viewModel::runHttpsTest,
          modifier = contentModifier,
        )

      NextToolsTab.ARCHIVOS ->
        RecordsScreen(
          records = records,
          onCaptureNewSnapshot = viewModel::saveFullSystemSnapshotToDb,
          onExportJsonFile = {
            exportJsonLauncher.launch("nexttools_reporte_${System.currentTimeMillis()}.json")
          },
          onExportCsvFile = {
            exportCsvLauncher.launch("nexttools_historial_${System.currentTimeMillis()}.csv")
          },
          onDeleteRecord = viewModel::deleteRecord,
          onClearAllRecords = viewModel::clearAllRecords,
          modifier = contentModifier,
        )
    }
  }
}
