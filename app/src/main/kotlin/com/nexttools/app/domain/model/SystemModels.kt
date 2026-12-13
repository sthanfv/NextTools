package com.nexttools.app.domain.model

/**
 * Instantánea completa de hardware, procesador, memoria, almacenamiento y batería.
 */
data class HardwareSnapshot(
  val deviceManufacturer: String = "",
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
  val batteryChargeSource: String = "Descargando",
  val batteryTempCelsius: Float = 0f,
  val batteryVoltageMv: Int = 0,
  val batteryCurrentMa: Int = 0,
  val batteryHealth: String = "Desconocida",
  val batteryTechnology: String = "",
)

/**
 * Lecturas físicas en tiempo real del laboratorio de sensores con brújula 3D compensada.
 */
data class SensorsSnapshot(
  val hasCompass: Boolean = false,
  val azimuthDegrees: Float = 0f,
  val cardinalDirection: String = "N",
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
 * Resultado de una prueba activa de diagnóstico de red (Latencia TCP, DNS o Auditoría HTTPS).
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
 * Registro persistente almacenado en la base de datos SQLite local para auditoría y exportación.
 */
data class DiagnosticRecord(
  val id: Long = 0L,
  val createdAtMs: Long,
  val category: String,
  val title: String,
  val summary: String,
  val payloadJson: String,
)
