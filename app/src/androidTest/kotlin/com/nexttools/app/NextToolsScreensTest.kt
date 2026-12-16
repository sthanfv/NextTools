package com.nexttools.app

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.nexttools.app.domain.model.AppSecurityAuditItem
import com.nexttools.app.domain.model.DeviceCapabilitiesSnapshot
import com.nexttools.app.domain.model.DiagnosticRecord
import com.nexttools.app.domain.model.FlashlightMode
import com.nexttools.app.domain.model.GovernanceStatus
import com.nexttools.app.domain.model.GpsWeatherSnapshot
import com.nexttools.app.domain.model.HardwareSnapshot
import com.nexttools.app.domain.model.LocalAlertConfig
import com.nexttools.app.domain.model.ManagedAppItem
import com.nexttools.app.domain.model.BackgroundWakeupItem
import com.nexttools.app.domain.model.CpuCoreSnapshot
import com.nexttools.app.domain.model.DeepSleepStats
import com.nexttools.app.domain.model.NetworkSnapshot
import com.nexttools.app.domain.model.PowerConsumptionReport
import com.nexttools.app.domain.model.PowerDrainSeverity
import com.nexttools.app.domain.model.SecurityAuditReport
import com.nexttools.app.domain.model.SecurityRiskLevel
import com.nexttools.app.domain.model.SensorsSnapshot
import com.nexttools.app.domain.model.ThemePreference
import com.nexttools.app.domain.model.WakeupSourceKind
import com.nexttools.app.ui.NextToolsTab
import com.nexttools.app.ui.components.QuickToolCatalogItem
import com.nexttools.app.ui.components.QuickToolSearchSheet
import com.nexttools.app.ui.screens.BatteryPowerMonitorScreen
import com.nexttools.app.ui.screens.HardwareScreen
import com.nexttools.app.ui.screens.NetworkScreen
import com.nexttools.app.ui.screens.RecordsScreen
import com.nexttools.app.ui.screens.SensorsScreen
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.Column
import com.nexttools.app.ui.theme.LocalThemeStateHolder
import com.nexttools.app.ui.theme.NextToolsTheme
import com.nexttools.app.ui.theme.ThemeStateHolder
import com.nexttools.app.ui.theme.isNextToolsDarkTheme
import com.nexttools.app.ui.theme.nextToolsSurfaceColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Pruebas instrumentadas con JUnit4 y Compose Test Rule para validar las interacciones principales
 * de cada pantalla (Mi Equipo, Herramientas, Internet, Historial y Buscador Rápido).
 */
@RunWith(AndroidJUnit4::class)
class NextToolsScreensTest {

  @get:Rule val composeTestRule = createAndroidComposeRule<ComponentActivity>()

  @Test
  fun pantallaHardware_ejecutaAccionesPrincipalesYAbreChequeoTecnico() {
    var quickCleanClicked = false
    var saveClicked = false
    var modalOpened = false

    composeTestRule.setContent {
      NextToolsTheme(dynamicColor = false) {
        HardwareScreen(
          snapshot =
            HardwareSnapshot(
              deviceManufacturer = "Xiaomi",
              commercialName = "Xiaomi Redmi Note 10 Pro",
              deviceModel = "M2101K6R",
              totalCores = 8,
              batteryPercent = 85,
              batteryTempCelsius = 34f,
            ),
          governance = GovernanceStatus(),
          installedApps = emptyList(),
          onOptimizeMemoryClick = { quickCleanClicked = true },
          onSelectCpuProfile = {},
          onStopAppClick = {},
          onUninstallAppClick = {},
          onRefreshAppsClick = {},
          onSaveSnapshotClick = { saveClicked = true },
          onHardwareCheckModalChange = { if (it) modalOpened = true },
        )
      }
    }

    composeTestRule.onNodeWithText("Xiaomi Redmi Note 10 Pro").assertIsDisplayed()
    composeTestRule.onNodeWithText("Salud de Batería").performScrollTo().assertIsDisplayed()

    composeTestRule.onNodeWithText("Limpieza Rápida").performScrollTo().performClick()
    composeTestRule.onNodeWithText("Guardar").performClick()
    assertTrue("El botón Limpieza Rápida debe disparar onOptimizeMemoryClick", quickCleanClicked)
    assertTrue("El botón Guardar debe disparar onSaveSnapshotClick", saveClicked)

    composeTestRule.onNodeWithText("Chequeo (7)").performClick()
    assertTrue("Debe notificarse la apertura del diálogo de Chequeo Técnico", modalOpened)
    composeTestRule.onNodeWithText("Chequeo Técnico (0/7 aprobadas)").assertIsDisplayed()
    composeTestRule.onNodeWithText("Cerrar").performScrollTo().performClick()
  }

  @Test
  fun pantallaHardware_navegaPorSubPestanasYFiltraAplicacionesYEscudo() {
    var auditStartedForUserApps = false
    var wifiGamingEnabled = false

    val sampleApps =
      listOf(
        ManagedAppItem(
          packageName = "com.example.musica",
          appName = "Reproductor HD",
          isSystemApp = false,
          sizeMb = 42.5f,
        ),
        ManagedAppItem(
          packageName = "com.example.notas",
          appName = "Notas Privadas",
          isSystemApp = false,
          sizeMb = 12.0f,
        ),
      )

    val sampleSecurityReport =
      SecurityAuditReport(
        items =
          listOf(
            AppSecurityAuditItem(
              appName = "App Externa",
              packageName = "com.example.riesgo",
              isSystemApp = false,
              installerLabel = "Instalación APK manual",
              isSideloaded = true,
              isDebugSigned = false,
              apkSha256 = "a".repeat(64),
              riskLevel = SecurityRiskLevel.ALTO,
              riskScore = 78,
              riskReasons = listOf("Origen manual + permiso sensible"),
            ),
            AppSecurityAuditItem(
              appName = "Calculadora Segura",
              packageName = "com.example.segura",
              isSystemApp = false,
              installerLabel = "Google Play",
              isSideloaded = false,
              isDebugSigned = false,
              apkSha256 = "b".repeat(64),
              riskLevel = SecurityRiskLevel.SEGURO,
              riskScore = 0,
            ),
          ),
        highRiskCount = 1,
      )

    composeTestRule.setContent {
      NextToolsTheme(dynamicColor = false) {
        HardwareScreen(
          snapshot = HardwareSnapshot(deviceManufacturer = "Xiaomi", deviceModel = "M2101K6R", totalCores = 8),
          governance = GovernanceStatus(),
          installedApps = sampleApps,
          deviceCapabilities =
            DeviceCapabilitiesSnapshot(
              resolutionLabel = "1080×2400 px",
              currentRefreshRateHz = 120f,
              widevineSecurityLevel = "L1",
            ),
          securityAuditReport = sampleSecurityReport,
          onOptimizeMemoryClick = {},
          onSelectCpuProfile = {},
          onStopAppClick = {},
          onUninstallAppClick = {},
          onRefreshAppsClick = {},
          onStartSecurityAudit = { includeSystem -> if (!includeSystem) auditStartedForUserApps = true },
          onToggleWifiLowLatency = { wifiGamingEnabled = it },
          onSaveSnapshotClick = {},
        )
      }
    }

    // 1. Sub-pestaña Escudo: acción de auditoría y filtro "Con avisos"
    composeTestRule.onNodeWithText("Escudo").performClick()
    composeTestRule.onNodeWithText("Revisar Mis Apps").performClick()
    assertTrue("Revisar Mis Apps debe iniciar escaneo de apps de usuario", auditStartedForUserApps)

    composeTestRule.onNodeWithText("Con avisos (1)").performClick()
    composeTestRule.onNodeWithText("App Externa").assertIsDisplayed()
    composeTestRule.onNodeWithText("Calculadora Segura").assertDoesNotExist()

    // 2. Sub-pestaña Limpieza: Acelerar Wi-Fi y búsqueda en el Gestor de Apps
    composeTestRule.onNodeWithText("Limpieza").performClick()
    composeTestRule.onNodeWithText("Acelerar Wi-Fi").performClick()
    assertTrue("Acelerar Wi-Fi debe disparar onToggleWifiLowLatency(true)", wifiGamingEnabled)

    composeTestRule.onNodeWithText("Buscar una app").performScrollTo().performTextInput("Notas")
    composeTestRule.onNodeWithText("Notas Privadas").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithText("Reproductor HD").assertDoesNotExist()

    // 3. Sub-pestaña Ficha: acordeón colapsable de pantalla, códecs y DRM
    composeTestRule.onNodeWithText("Ficha").performClick()
    composeTestRule.onNodeWithText("Pantalla, Códecs y DRM").performScrollTo().assertIsDisplayed().performClick()
    composeTestRule.onNodeWithText("Resolución física").performScrollTo().assertIsDisplayed()
  }

  @Test
  fun pantallaHerramientas_controlaLinternaAltavozYSubPestanas() {
    var selectedFlashlight: FlashlightMode? = null
    var speakerCleanerToggled = false
    var metalCalibrated = false

    composeTestRule.setContent {
      NextToolsTheme(dynamicColor = false) {
        SensorsScreen(
          sensors =
            SensorsSnapshot(
              hasCompass = true,
              azimuthDegrees = 45f,
              cardinalDirection = "NE",
              magneticFieldMicroTesla = 52f,
            ),
          gps = GpsWeatherSnapshot(hasLocationPermission = false),
          governance = GovernanceStatus(hasFlashlightHardware = true),
          onSetFlashlightMode = { selectedFlashlight = it },
          onToggleSpeakerCleaner = { speakerCleanerToggled = true },
          onResetVibrationPeak = {},
          onCalibrateMetalDetector = { metalCalibrated = true },
          onRequestLocationPermission = {},
          onFetchWeatherClick = {},
          onSaveWaypointClick = {},
        )
      }
    }

    composeTestRule.onNodeWithText("SOS").performClick()
    assertEquals(FlashlightMode.SOS, selectedFlashlight)

    composeTestRule.onNodeWithText("Expulsar agua / polvo (165 Hz)").performClick()
    assertTrue("Debe disparar onToggleSpeakerCleaner", speakerCleanerToggled)

    composeTestRule.onNodeWithText("Sensores").performClick()
    composeTestRule.onNodeWithText("Detector de Metales").assertIsDisplayed()
    composeTestRule.onNodeWithText("Calibrar 0 µT").performClick()
    assertTrue("Debe disparar calibración a 0 µT", metalCalibrated)
  }

  @Test
  fun pantallaInternet_validaModoOfflineYSondasDeRed() {
    var offlineDisabledClicked = false
    var pingHost = ""
    var dnsHost = ""

    composeTestRule.setContent {
      NextToolsTheme(dynamicColor = false) {
        NetworkScreen(
          network =
            NetworkSnapshot(
              transportType = "Wi-Fi",
              isConnected = true,
              wifiSsid = "RedPrueba5G",
              localIpv4 = "192.168.1.35",
              gatewayIp = "192.168.1.1",
            ),
          isRunningDiagnostic = false,
          lastDiagnostic = null,
          offlineModeEnabled = true,
          onToggleOfflineMode = { enabled -> if (!enabled) offlineDisabledClicked = true },
          onRunQuickCheck = {},
          onQueryPublicIp = {},
          onRunLatency = { pingHost = it },
          onRunDns = { dnsHost = it },
          onRunHttps = {},
        )
      }
    }

    // Con Modo Offline activo, las salidas externas deben bloquearse y ofrecer desactivación
    composeTestRule.onNodeWithText("Modo 100 % Offline Activado").assertIsDisplayed()
    composeTestRule.onNodeWithText("Detalles avanzados de red").performScrollTo().performClick()
    composeTestRule.onNodeWithText("Consultar Mi IP Pública").performScrollTo().assertIsNotEnabled()
    composeTestRule.onNodeWithText("Desactivar Modo Offline").performScrollTo().performClick()
    assertTrue("Debe permitir desactivar el Modo Offline desde la tarjeta", offlineDisabledClicked)

    // Verificación en línea de pruebas de red (Ping y DNS) sobre dominio ingresado por el usuario
    composeTestRule.setContent {
      NextToolsTheme(dynamicColor = false) {
        NetworkScreen(
          network = NetworkSnapshot(transportType = "Wi-Fi", isConnected = true, localIpv4 = "192.168.1.35"),
          isRunningDiagnostic = false,
          lastDiagnostic = null,
          offlineModeEnabled = false,
          onRunQuickCheck = {},
          onQueryPublicIp = {},
          onRunLatency = { pingHost = it },
          onRunDns = { dnsHost = it },
          onRunHttps = {},
        )
      }
    }

    composeTestRule.onNodeWithText("Pruebas").performClick()
    composeTestRule.onNodeWithText("Dominio o IP (ej. cloudflare.com)").performTextClearance()
    composeTestRule.onNodeWithText("Dominio o IP (ej. cloudflare.com)").performTextInput("1.1.1.1")
    composeTestRule.onNodeWithText("Ping").assertIsEnabled().performClick()
    composeTestRule.onNodeWithText("DNS").assertIsEnabled().performClick()

    assertEquals("1.1.1.1", pingHost)
    assertEquals("1.1.1.1", dnsHost)

    composeTestRule.onNodeWithText("Red Local").performClick()
    composeTestRule.onNodeWithText("Radar de Red Local (LAN)").assertIsDisplayed()
  }

  @Test
  fun pantallaHistorial_filtraCategoriasYConfirmaVaciadoSeguro() {
    var clearAllConfirmed = false
    var deletedRecordId: Long? = null

    val sampleRecords =
      listOf(
        DiagnosticRecord(
          id = 10L,
          createdAtMs = 1_700_000_000_000L,
          category = "REVISIÓN",
          title = "Revisión Xiaomi",
          summary = "Batería 85 % • RAM 52 %",
          payloadJson = """{"battery":85}""",
        ),
        DiagnosticRecord(
          id = 20L,
          createdAtMs = 1_700_000_060_000L,
          category = "RED",
          title = "Prueba DNS Cloudflare",
          summary = "Latencia 18 ms • 0 % pérdida",
          payloadJson = """{"host":"1.1.1.1","latencyMs":18}""",
        ),
      )

    composeTestRule.setContent {
      NextToolsTheme(dynamicColor = false) {
        RecordsScreen(
          records = sampleRecords,
          onCaptureNewSnapshot = {},
          onExportJsonFile = {},
          onExportCsvFile = {},
          onDeleteRecord = { deletedRecordId = it },
          onClearAllRecords = { clearAllConfirmed = true },
        )
      }
    }

    composeTestRule.onNodeWithText("Red").performClick()
    composeTestRule.onNodeWithText("Prueba DNS Cloudflare").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithText("Revisión Xiaomi").assertDoesNotExist()

    composeTestRule.onNodeWithText("Eliminar").performScrollTo().performClick()
    assertEquals(20L, deletedRecordId)

    composeTestRule.onNodeWithText("Exportar o vaciar historial").performScrollTo().performClick()
    composeTestRule.onNodeWithText("Vaciar todo el historial").performScrollTo().performClick()
    composeTestRule.onNodeWithText("¿Vaciar todo el Historial?").assertIsDisplayed()
    composeTestRule.onNodeWithText("Sí, vaciar").performClick()
    assertTrue("Debe confirmar el vaciado permanente del historial", clearAllConfirmed)
  }

  @Test
  fun buscadorRapido_filtraHerramientasYNotificaDestinoExacto() {
    var selectedItem: QuickToolCatalogItem? = null
    var dismissed = false

    composeTestRule.setContent {
      NextToolsTheme(dynamicColor = false) {
        QuickToolSearchSheet(
          onDismiss = { dismissed = true },
          onSelectTool = { selectedItem = it },
        )
      }
    }

    composeTestRule.onNodeWithText("Buscar herramienta o utilidad").assertIsDisplayed()
    composeTestRule.onNodeWithText("Ej: QR, batería, Wi-Fi, duplicados, LAN, PDF...").performTextInput("LAN")
    composeTestRule.onNodeWithText("Radar de Red Local (LAN)").performClick()

    assertNotNull("Debe devolver la herramienta seleccionada", selectedItem)
    assertEquals(NextToolsTab.RED, selectedItem?.targetTab)
    assertEquals(2, selectedItem?.targetSubTab)
    assertTrue("El modal debe cerrarse al seleccionar una herramienta", dismissed)
  }

  @Test
  fun pantallaHardware_permiteCambiarTemaDinamicoClaroOscuroSistema() {
    var updatedConfig: LocalAlertConfig? = null

    composeTestRule.setContent {
      NextToolsTheme(dynamicColor = false) {
        HardwareScreen(
          snapshot = HardwareSnapshot(deviceManufacturer = "Xiaomi", deviceModel = "M2101K6R", totalCores = 8),
          governance = GovernanceStatus(),
          installedApps = emptyList(),
          alertConfig = LocalAlertConfig(themePreference = ThemePreference.SISTEMA),
          onUpdateAlertConfig = { updatedConfig = it },
          onOptimizeMemoryClick = {},
          onSelectCpuProfile = {},
          onStopAppClick = {},
          onUninstallAppClick = {},
          onRefreshAppsClick = {},
          onSaveSnapshotClick = {},
        )
      }
    }

    composeTestRule.onNodeWithText("Tema de la aplicación").assertDoesNotExist()
    composeTestRule.onNodeWithText("Apariencia y alertas").performScrollTo().performClick()
    composeTestRule.onNodeWithText("Tema de la aplicación").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithText("Oscuro").performScrollTo().performClick()
    assertEquals(ThemePreference.OSCURO, updatedConfig?.themePreference)

    composeTestRule.onNodeWithText("Claro").performScrollTo().performClick()
    assertEquals(ThemePreference.CLARO, updatedConfig?.themePreference)

    composeTestRule.onNodeWithText("Apariencia y alertas").performScrollTo().performClick()
    composeTestRule.onNodeWithText("Tema de la aplicación").assertDoesNotExist()
  }

  @Test
  fun themeStateHolder_sincronizaMultiplesComposablesSimultaneamente() {
    val holder =
      ThemeStateHolder(
        initialPreference = ThemePreference.CLARO,
        initialDynamicColorEnabled = false,
        initialSystemInDarkTheme = false,
      )

    composeTestRule.setContent {
      NextToolsTheme(stateHolder = holder) {
        val currentHolder = LocalThemeStateHolder.current
        val dark = isNextToolsDarkTheme()
        val surfaces = nextToolsSurfaceColors()
        Column {
          Text(text = "Pref:${currentHolder.uiState.preference.label}")
          Text(text = "Dark:$dark")
          Text(text = "Canvas:${surfaces.canvasBase.value}")
          Button(onClick = { currentHolder.cycleThemePreference() }) {
            Text(text = "Alternar Tema")
          }
        }
      }
    }

    composeTestRule.onNodeWithText("Pref:Claro").assertIsDisplayed()
    composeTestRule.onNodeWithText("Dark:false").assertIsDisplayed()

    composeTestRule.onNodeWithText("Alternar Tema").performClick()

    composeTestRule.onNodeWithText("Pref:Oscuro").assertIsDisplayed()
    composeTestRule.onNodeWithText("Dark:true").assertIsDisplayed()
  }

  @Test
  fun pantallaMonitorEnergia_muestraReposoFiltraSegundoPlanoYDetallaProcesador() {
    var auditClicked = false
    var stoppedPkg = ""

    val sampleReport =
      PowerConsumptionReport(
        batteryDrainVerdict = "Actividad moderada en segundo plano",
        drainSeverity = PowerDrainSeverity.MODERADO,
        deepSleepStats = DeepSleepStats(totalMinutes = 120, deepSleepMinutes = 84, awakeMinutes = 36, deepSleepPercent = 70),
        cpuOverallLoadPercent = 42f,
        cpuProfileLabel = "Equilibrado",
        cpuCores =
          listOf(
            CpuCoreSnapshot(coreIndex = 0, currentMhz = 1200, maxMhz = 1800, usagePercent = 66f, clusterLabel = "Eficiencia"),
            CpuCoreSnapshot(coreIndex = 1, currentMhz = 2100, maxMhz = 2400, usagePercent = 87f, clusterLabel = "Principal"),
          ),
        wakeupItems =
          listOf(
            BackgroundWakeupItem(
              appName = "Chat Vivo",
              packageName = "com.example.chatvivo",
              sourceKind = WakeupSourceKind.ACTIVE_WAKELOCK,
              countOrDurationLabel = "2 bloqueos activos ahora",
              severity = PowerDrainSeverity.ALTO,
              impactSummary = "Mantiene el procesador despierto aunque apagues la pantalla.",
            ),
            BackgroundWakeupItem(
              appName = "Notas Hoy",
              packageName = "com.example.notas",
              sourceKind = WakeupSourceKind.BACKGROUND_ACTIVITY,
              countOrDurationLabel = "18 min de actividad hoy",
              severity = PowerDrainSeverity.NORMAL,
              impactSummary = "Actividad moderada dentro de lo esperado.",
            ),
          ),
        activeWakelocksCount = 1,
        hasUsageAccessPermission = true,
        usedShizukuDeepAudit = true,
        recommendations = listOf("Limita apps que impiden el reposo."),
        lastAuditedEpochMs = 1_700_000_000_000L,
      )

    composeTestRule.setContent {
      NextToolsTheme(dynamicColor = false) {
        BatteryPowerMonitorScreen(
          snapshot =
            HardwareSnapshot(
              batteryPercent = 74,
              batteryPowerWatts = 2.6f,
              batteryTempCelsius = 33.5f,
              estimatedCpuLoadPercent = 42f,
              totalCores = 2,
            ),
          report = sampleReport,
          onNavigateBack = {},
          onRunAudit = { auditClicked = true },
          onStopAppClick = { stoppedPkg = it },
        )
      }
    }

    composeTestRule.onNodeWithText("Monitor de Batería y Energía").assertIsDisplayed()
    composeTestRule.onNodeWithText("Auditar ahora").performClick()
    assertTrue("El botón Auditar ahora debe disparar onRunAudit", auditClicked)

    composeTestRule.onNodeWithText("Segundo plano").performClick()
    composeTestRule.onNodeWithText("Chat Vivo").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithText("Impiden reposo").performClick()
    composeTestRule.onNodeWithText("Notas Hoy").assertDoesNotExist()
    composeTestRule.onNodeWithText("Detener").performScrollTo().performClick()
    assertEquals("com.example.chatvivo", stoppedPkg)

    composeTestRule.onNodeWithText("Procesador").performClick()
    composeTestRule.onNodeWithText("Núcleos del procesador").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithText("Núcleo 1 • Eficiencia").performScrollTo().assertIsDisplayed()
  }
}
