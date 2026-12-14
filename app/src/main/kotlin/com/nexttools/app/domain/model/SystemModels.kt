package com.nexttools.app.domain.model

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
 * Estado actual de las capacidades de acción y gobernanza sobre la máquina.
 */
data class GovernanceStatus(
  val activeTier: GovernanceTier = GovernanceTier.NIVEL_1_ESTANDAR,
  val hasRootAccess: Boolean = false,
  val isShizukuInstalled: Boolean = false,
  val availableCpuGovernors: List<String> = emptyList(),
  val activeCpuGovernor: String = "",
  val hasFlashlightHardware: Boolean = false,
  val isTorchOn: Boolean = false,
  val isSpeakerCleaning: Boolean = false,
  val isExecutingAction: Boolean = false,
  val lastActionReport: String? = null,
)

/**
 * Instantánea completa de hardware, nombre comercial, procesador, memoria, almacenamiento y batería.
 */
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
  val batteryHealth: String = "Desconocida",
  val batteryTechnology: String = "",
)

/**
 * Lecturas físicas del laboratorio de sensores con brújula 3D compensada y nivel de calibración.
 */
data class SensorsSnapshot(
  val hasCompass: Boolean = false,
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
data class GpsWeatherSnapshot(
  val hasLocationPermission: Boolean = false,
  val isGpsProviderEnabled: Boolean = false,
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
 * Estado de interfaces de red locales, Wi-Fi y telefonía móvil.
 */
data class NetworkSnapshot(
  val transportType: String = "Sin conexión",
  val isConnected: Boolean = false,
  val localIpv4: String = "No asignada",
  val localIpv6: String = "No asignada",
  val wifiSsid: String = "",
  val wifiStandard: String = "",
  val wifiRssiDbm: Int = 0,
  val wifiLinkSpeedMbps: Int = 0,
  val wifiFrequencyMhz: Int = 0,
  val wifiChannel: Int = 0,
  val gatewayIp: String = "",
  val dnsServers: String = "",
  val mobileCarrier: String = "",
  val mobileGeneration: String = "",
  val publicIp: String? = null,
  val isFetchingPublicIp: Boolean = false,
)

/**
 * Resultado de una prueba activa de diagnóstico de red.
 */
data class NetworkDiagnosticResult(
  val toolName: String = "",
  val targetHost: String = "",
  val success: Boolean = false,
  val averageLatencyMs: Long = 0L,
  val reportLog: String = "",
  val timestampMs: Long = System.currentTimeMillis(),
)

/**
 * Aplicación instalada detectada en el equipo para gestión directa (Detener / Ajustes / Desinstalar).
 */
data class ManagedAppItem(
  val appName: String,
  val packageName: String,
  val sizeMb: Float,
  val isSystemApp: Boolean,
)

/**
 * Registro persistente almacenado en la base de datos SQLite local.
 */
data class DiagnosticRecord(
  val id: Long = 0L,
  val createdAtMs: Long,
  val category: String,
  val title: String,
  val summary: String,
  val payloadJson: String,
)
