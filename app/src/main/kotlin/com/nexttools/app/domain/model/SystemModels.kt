package com.nexttools.app.domain.model

import androidx.compose.runtime.Immutable

/**
 * Niveles reales de gobernanza detectados automáticamente sobre el sistema Android.
 */
enum class GovernanceTier(val title: String, val badge: String) {
  NIVEL_1_ESTANDAR(
    title = "Nivel 1 • Modo Seguro Universal",
    badge = "Compatible sin Root",
  ),
  NIVEL_2_SHIZUKU(
    title = "Nivel 2 • Puente Depuración (Shizuku)",
    badge = "Privilegios ADB detectados",
  ),
  NIVEL_3_ROOT(
    title = "Nivel 3 • Superusuario Root / KernelSU",
    badge = "Control total del kernel",
  ),
}

/**
 * Modos operativos físicos de la linterna trasera LED.
 */
enum class FlashlightMode(val label: String) {
  APAGADA("Apagada"),
  FIJA("Fija"),
  SOS("SOS"),
  ESTROBO("Estrobo"),
}

/**
 * Estado de cada prueba en la lista de verificación de hardware (modo compra/venta o servicio técnico).
 */
enum class HardwareCheckState(val label: String) {
  PENDIENTE("Pendiente"),
  APROBADO("Aprobado"),
  REVISAR("Revisar"),
  NO_COMPATIBLE("No incluido"),
}

/**
 * Categoría de archivo detectado por el limpiador profundo de almacenamiento (SAF).
 */
enum class StorageCleanCategory(val label: String) {
  APK_OBSOLETO("APK sobrante"),
  TEMPORAL("Temporal / Log"),
  ARCHIVO_GRANDE("Archivo grande"),
  CARPETA_VACIA("Carpeta vacía"),
  DUPLICADO("Duplicado exacto"),
}

/**
 * Preferencia de apariencia global Material Design 3 (Sistema, Claro u Oscuro).
 */
enum class ThemePreference(val label: String) {
  SISTEMA("Sistema"),
  CLARO("Claro"),
  OSCURO("Oscuro");

  /** Alterna cíclicamente entre Sistema → Claro → Oscuro → Sistema. */
  fun next(): ThemePreference =
    when (this) {
      SISTEMA -> CLARO
      CLARO -> OSCURO
      OSCURO -> SISTEMA
    }

  companion object {
    /** Resuelve de forma segura un nombre persistido devolviendo [SISTEMA] ante valores inválidos. */
    fun fromStoredName(raw: String?): ThemePreference =
      entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: SISTEMA
  }
}

/**
 * Preferencias locales y seguras de alertas térmicas, cargador lento, cortafuegos 100 % Offline,
 * Material You, modo negro puro AMOLED y tema Claro / Oscuro / Sistema.
 */
@Immutable
data class LocalAlertConfig(
  val alertsEnabled: Boolean = true,
  val thermalThresholdCelsius: Float = 42.0f,
  val minChargerWattsThreshold: Float = 8.0f,
  val offlineModeEnabled: Boolean = false,
  val dynamicColorEnabled: Boolean = true,
  val themePreference: ThemePreference = ThemePreference.SISTEMA,
  val proactiveWifiCheckEnabled: Boolean = false,
  val proactiveWifiPromptKnownNetworks: Boolean = false,
  val proactiveHealthCheckEnabled: Boolean = false,
  val amoledBlackEnabled: Boolean = false,
  val smartChargeAlertEnabled: Boolean = false,
  val smartChargeTargetPercent: Int = 80,
  val autoCheckUpdatesOnLaunch: Boolean = false,
  val lastUpdateCheckMs: Long = 0L,
  val lastUpdateEtag: String = "",
)

/**
 * Lectura en tiempo real del sonómetro (decibelímetro) procesado 100% en memoria RAM.
 */
@Immutable
data class SoundMeterSnapshot(
  val hasAudioPermission: Boolean = false,
  val hasMicrophoneHardware: Boolean = true,
  val isRunning: Boolean = false,
  val currentDb: Float = 0f,
  val peakDb: Float = 0f,
  val environmentLabel: String = "En pausa",
  val isSilentWarning: Boolean = false,
  val statusAdvice: String? = null,
)

/**
 * Estado actual de las capacidades de acción y gobernanza sobre la máquina.
 */
@Immutable
data class GovernanceStatus(
  val activeTier: GovernanceTier = GovernanceTier.NIVEL_1_ESTANDAR,
  val hasRootAccess: Boolean = false,
  val isShizukuInstalled: Boolean = false,
  val availableCpuGovernors: List<String> = emptyList(),
  val activeCpuGovernor: String = "",
  val hasFlashlightHardware: Boolean = false,
  val isTorchOn: Boolean = false,
  val flashlightMode: FlashlightMode = FlashlightMode.APAGADA,
  val isSpeakerCleaning: Boolean = false,
  val isStereoTesting: Boolean = false,
  val isExecutingAction: Boolean = false,
  val lastActionReport: String? = null,
)

/**
 * Estado oficial de estrangulamiento térmico (Thermal Throttling) reportado por el kernel Android.
 */
@Immutable
data class ThermalStatusInfo(
  val statusCode: Int = 0,
  val label: String = "Normal (sin freno térmico)",
  val headroomPercent: Int? = null,
)

/**
 * Especificación física de un lente de cámara leída mediante Camera2 sin abrir la cámara ni pedir permiso.
 */
@Immutable
data class CameraLensInfo(
  val cameraId: String,
  val facingLabel: String,
  val megapixels: Float,
  val apertureLabel: String,
  val hasOpticalStabilization: Boolean,
  val hardwareLevelLabel: String,
)

/**
 * Capacidades reales del hardware nativo: pantalla, Hz, HDR, códecs acelerados, Widevine DRM y cámaras.
 */
@Immutable
data class DeviceCapabilitiesSnapshot(
  val resolutionLabel: String = "",
  val densityDpi: Int = 0,
  val currentRefreshRateHz: Float = 60f,
  val supportedRefreshRatesHz: List<Int> = emptyList(),
  val hdrCapabilities: String = "Estándar (SDR)",
  val wideColorGamutSupported: Boolean = false,
  val hardwareVideoCodecs: List<String> = emptyList(),
  val widevineSecurityLevel: String = "No reportado",
  val widevineVendor: String = "",
  val thermalStatus: ThermalStatusInfo = ThermalStatusInfo(),
  val cameraLenses: List<CameraLensInfo> = emptyList(),
)

/**
 * Candidato real encontrado durante el escaneo de almacenamiento autorizado por el usuario (SAF).
 */
@Immutable
data class StorageCleanCandidate(
  val uriString: String,
  val displayName: String,
  val relativePath: String,
  val sizeBytes: Long,
  val category: StorageCleanCategory,
)

/**
 * Resumen de escaneo y limpieza profunda de almacenamiento real.
 */
@Immutable
data class StorageCleanReport(
  val folderLabel: String = "",
  val scannedFilesCount: Int = 0,
  val candidates: List<StorageCleanCandidate> = emptyList(),
  val isScanning: Boolean = false,
  val isDeleting: Boolean = false,
  val lastDeletedSummary: String? = null,
) {
  val totalReclaimableBytes: Long
    get() = candidates.sumOf { it.sizeBytes }
}

/**
 * Par de comandos ADB seguros (desactivar sin Root + restaurar reversible) validados contra bootloop.
 */
@Immutable
data class AdbDebloatCommands(
  val packageName: String,
  val disableCommand: String,
  val restoreCommand: String,
)

/**
 * Instantánea completa de hardware, nombre comercial, procesador, memoria, almacenamiento y salud profunda de batería.
 */
@Immutable
data class HardwareSnapshot(
  val deviceManufacturer: String = "",
  val commercialName: String = "",
  val deviceModel: String = "",
  val androidVersion: String = "",
  val sdkInt: Int = 0,
  val securityPatch: String = "",
  val socHardware: String = "",
  val supportedAbis: String = "",
  val totalCores: Int = 0,
  val governor: String = "",
  val coreFrequenciesMhz: List<Long> = emptyList(),
  val coreMaxFrequenciesMhz: List<Long> = emptyList(),
  val estimatedCpuLoadPercent: Float = 0f,
  val totalRamMb: Long = 0L,
  val usedRamMb: Long = 0L,
  val availableRamMb: Long = 0L,
  val swapTotalMb: Long = 0L,
  val swapFreeMb: Long = 0L,
  val ramUsagePercent: Float = 0f,
  val internalTotalBytes: Long = 0L,
  val internalUsedBytes: Long = 0L,
  val internalFreeBytes: Long = 0L,
  val internalUsagePercent: Float = 0f,
  val batteryPercent: Int = 0,
  val batteryCharging: Boolean = false,
  val batteryChargeSource: String = "En batería",
  val batteryTempCelsius: Float = 0f,
  val batteryVoltageMv: Int = 0,
  val batteryCurrentMa: Int = 0,
  val batteryPowerWatts: Float = 0f,
  val batteryChargeCounterMah: Int = 0,
  val batteryEstimatedFullMah: Int = 0,
  val batteryDesignCapacityMah: Int = 0,
  val batteryCycleCount: Int? = null,
  val batteryRatePercentPerHour: Float? = null,
  val batteryEtaLabel: String = "",
  val batteryHealth: String = "Desconocida",
  val batteryTechnology: String = "",
)

/**
 * Lecturas físicas del laboratorio de sensores con brújula 3D compensada y nivel de calibración.
 */
@Immutable
data class SensorsSnapshot(
  val hasCompass: Boolean = false,
  val hasAccelerometer: Boolean = true,
  val hasMagnetometer: Boolean = false,
  val hasLightSensor: Boolean = false,
  val hasPressureSensor: Boolean = false,
  val hasProximitySensor: Boolean = false,
  val isVirtualProximitySensor: Boolean = false,
  val unresponsiveSensors: List<String> = emptyList(),
  val azimuthDegrees: Float = 0f,
  val cardinalDirection: String = "N",
  val compassAccuracyLevel: Int = 3,
  val pitchDegrees: Float = 0f,
  val rollDegrees: Float = 0f,
  val isSurfaceLevel: Boolean = false,
  val magneticFieldMicroTesla: Float = 0f,
  val netVibrationMs2: Float = 0f,
  val peakVibrationMs2: Float = 0f,
  val pressureHpa: Float? = null,
  val estimatedBarometricAltitudeM: Float? = null,
  val lightLux: Float? = null,
  val proximityCm: Float? = null,
  val detectedSensorsCount: Int = 0,
  val sensorNamesSummary: List<String> = emptyList(),
)

/**
 * Estado del radar GPS GNSS y consulta meteorológica hiperlocal por red.
 */
@Immutable
data class GpsWeatherSnapshot(
  val hasLocationPermission: Boolean = false,
  val hasGpsHardware: Boolean = true,
  val isGpsProviderEnabled: Boolean = false,
  val isTakingLong: Boolean = false,
  val isSearchTimedOut: Boolean = false,
  val statusMessage: String? = null,
  val latitude: Double? = null,
  val longitude: Double? = null,
  val altitudeMeters: Double? = null,
  val speedKmh: Float = 0f,
  val accuracyMeters: Float? = null,
  val visibleSatellites: Int = 0,
  val fixedSatellites: Int = 0,
  val lastUpdateTimestamp: Long = 0L,
  val weatherSummary: String? = null,
  val weatherTempCelsius: Double? = null,
  val weatherWindKmh: Double? = null,
  val isFetchingWeather: Boolean = false,
)

/**
 * Estado de interfaces de red locales, Wi-Fi y telefonía móvil detallada.
 */
@Immutable
data class NetworkSnapshot(
  val transportType: String = "Sin conexión",
  val isConnected: Boolean = false,
  val localIpv4: String = "No asignada",
  val localIpv6: String = "No asignada",
  val wifiSsid: String = "",
  val wifiBssid: String = "",
  val wifiStandard: String = "",
  val wifiRssiDbm: Int = 0,
  val wifiLinkSpeedMbps: Int = 0,
  val wifiFrequencyMhz: Int = 0,
  val wifiChannel: Int = 0,
  val gatewayIp: String = "",
  val dnsServers: String = "",
  val mobileCarrier: String = "",
  val mobileGeneration: String = "",
  val mobileSignalDbm: Int? = null,
  val mobileDownstreamMbps: Int = 0,
  val publicIp: String? = null,
  val isFetchingPublicIp: Boolean = false,
  val routerLatencyMs: Long? = null,
  val measuredDownloadMbps: Float? = null,
)

/**
 * Resultado de una prueba activa de diagnóstico de red (latencia, jitter, pérdida, velocidad y auditoría TLS).
 */
@Immutable
data class NetworkDiagnosticResult(
  val toolName: String = "",
  val targetHost: String = "",
  val success: Boolean = false,
  val averageLatencyMs: Long = 0L,
  val jitterMs: Long = 0L,
  val packetLossPercent: Int = 0,
  val downloadSpeedMbps: Float? = null,
  val tlsCertDaysRemaining: Long? = null,
  val tlsCertIssuer: String? = null,
  val reportLog: String = "",
  val timestampMs: Long = System.currentTimeMillis(),
)

/**
 * Dispositivo activo detectado en la red local (LAN) con resolución opcional de nombre y puertos comunes.
 */
@Immutable
data class LanHostItem(
  val ipAddress: String,
  val latencyMs: Long,
  val roleLabel: String,
  val hostName: String = "",
  val openPorts: List<Int> = emptyList(),
  val macAddress: String = "",
  val vendorName: String = "",
  val deviceType: String = "Dispositivo Wi-Fi",
  val servicesSummary: String = "",
)

/**
 * Aplicación instalada detectada en el equipo para gestión directa (Detener / Congelar / ADB / Desinstalar).
 */
@Immutable
data class ManagedAppItem(
  val appName: String,
  val packageName: String,
  val sizeMb: Float,
  val isSystemApp: Boolean,
  val isBloatwareCandidate: Boolean = false,
  val isDisabled: Boolean = false,
  val apkBytes: Long = 0L,
  val dataBytes: Long = 0L,
  val cacheBytes: Long = 0L,
  val hasRealStorageStats: Boolean = false,
)

/**
 * Registro persistente almacenado en la base de datos SQLite local.
 */
@Immutable
data class DiagnosticRecord(
  val id: Long = 0L,
  val createdAtMs: Long,
  val category: String,
  val title: String,
  val summary: String,
  val payloadJson: String,
)

/**
 * Métricas extraídas de una revisión guardada para comparar Antes vs. Después en el Historial.
 */
@Immutable
data class ComparableSnapshotMetrics(
  val recordId: Long,
  val createdAtMs: Long,
  val batteryPercent: Int,
  val batteryTempCelsius: Float,
  val ramUsagePercent: Float,
  val freeStorageGb: Float,
)

/**
 * Resultado del chequeo técnico de compra/venta o servicio técnico (10 pruebas físicas).
 */
@Immutable
data class HardwareChecklistReport(
  val items: Map<String, HardwareCheckState> =
    linkedMapOf(
      "Pantalla (Píxeles)" to HardwareCheckState.PENDIENTE,
      "Panel Multitáctil" to HardwareCheckState.PENDIENTE,
      "Rejilla Táctil (Zonas)" to HardwareCheckState.PENDIENTE,
      "Motor de Vibración" to HardwareCheckState.PENDIENTE,
      "Altavoces Estéreo" to HardwareCheckState.PENDIENTE,
      "Micrófono" to HardwareCheckState.PENDIENTE,
      "Sensor Proximidad" to HardwareCheckState.PENDIENTE,
      "Botones Volumen" to HardwareCheckState.PENDIENTE,
      "Linterna Flash LED" to HardwareCheckState.PENDIENTE,
      "Sensores (Luz / Acelerómetro)" to HardwareCheckState.PENDIENTE,
    ),
)
