package com.nexttools.app.domain.model

import androidx.compose.runtime.Immutable

/**
 * Capacidades reales del chip gráfico (GPU) obtenidas mediante sonda OpenGL ES / EGL
 * y declaración oficial de características Vulkan del sistema Android (Nivel 1 — SDK público).
 */
@Immutable
data class GpuCapabilitiesInfo(
  val renderer: String = "No detectado",
  val vendor: String = "Desconocido",
  val openGlEsVersion: String = "No disponible",
  val maxTextureSizePx: Int = 0,
  val vulkanSupported: Boolean = false,
  val vulkanVersionLabel: String = "No soportado",
  val vulkanLevelLabel: String = "Básico",
)

/**
 * Volumen físico o montado de almacenamiento detectado vía `StorageManager` y `StatFs`.
 */
@Immutable
data class StorageVolumeInfo(
  val description: String,
  val isPrimary: Boolean,
  val isRemovable: Boolean,
  val stateLabel: String,
  val totalBytes: Long = 0L,
  val freeBytes: Long = 0L,
)

/**
 * Resultado de una prueba rápida y segura de lectura/escritura secuencial en memoria temporal (`cacheDir`).
 */
@Immutable
data class StorageSpeedResult(
  val tested: Boolean = false,
  val writeSpeedMbPerSec: Float = 0f,
  val readSpeedMbPerSec: Float = 0f,
  val verdictLabel: String = "Sin probar",
  val statusMessage: String = "Pulsa el botón para medir la rapidez de tu almacenamiento sin tocar tus archivos.",
)

/**
 * Inventario de periféricos de audio, USB y capacidades inalámbricas (Nivel 1 sin permisos intrusivos).
 */
@Immutable
data class AudioUsbPeripheralSummary(
  val activeOutputDevices: List<String> = emptyList(),
  val activeInputDevices: List<String> = emptyList(),
  val connectedUsbDevices: List<String> = emptyList(),
  val bluetoothSupported: Boolean = false,
  val bluetoothLeSupported: Boolean = false,
  val bluetoothLeAudioSupported: Boolean = false,
)

/**
 * Matriz de seguridad física y conectividad de hardware declarada por Android (`PackageManager` y `KeyguardManager`).
 */
@Immutable
data class SystemSecurityHardwareInfo(
  val screenLockSecured: Boolean = false,
  val strongBoxKeystore: Boolean = false,
  val biometricFingerprint: Boolean = false,
  val biometricFace: Boolean = false,
  val nfcSupported: Boolean = false,
  val nfcPaymentsHce: Boolean = false,
  val esimSupported: Boolean = false,
  val uwbSupported: Boolean = false,
  val wifiDirectSupported: Boolean = false,
  val cellular5gSupported: Boolean = false,
  val ambientTempSensorPresent: Boolean = false,
  val humiditySensorPresent: Boolean = false,
)

/**
 * Capacidades de rendimiento dinámico Android 16 (API 36): margen ADPF de CPU/GPU y
 * Tasa de Refresco Adaptativa (ARR) con degradación transparente en Android 8–15.
 */
@Immutable
data class AdaptivePerformanceInfo(
  val cpuHeadroomPct: Int? = null,
  val gpuHeadroomPct: Int? = null,
  val arrSupported: Boolean = false,
  val suggestedNormalHz: Float? = null,
  val suggestedHighHz: Float? = null,
  val verdictLabel: String = "Estándar del sistema",
)

/**
 * Instantánea consolidada de telemetría extendida Nivel 1 (100 % APIs públicas, sin Root ni Shizuku).
 */
@Immutable
data class ExtendedDeviceTelemetrySnapshot(
  val loaded: Boolean = false,
  val gpu: GpuCapabilitiesInfo = GpuCapabilitiesInfo(),
  val storageVolumes: List<StorageVolumeInfo> = emptyList(),
  val storageSpeed: StorageSpeedResult = StorageSpeedResult(),
  val peripherals: AudioUsbPeripheralSummary = AudioUsbPeripheralSummary(),
  val securityHardware: SystemSecurityHardwareInfo = SystemSecurityHardwareInfo(),
  val thermalHeadroom10sPct: Int? = null,
  val thermalHeadroom30sPct: Int? = null,
  val thermalHeadroom60sPct: Int? = null,
  val adaptivePerformance: AdaptivePerformanceInfo = AdaptivePerformanceInfo(),
)

/**
 * Consumo de datos de red (Wi-Fi y datos móviles) de una aplicación en el periodo consultado.
 */
@Immutable
data class AppDataUsageItem(
  val uid: Int,
  val appName: String,
  val packageName: String,
  val wifiBytes: Long,
  val mobileBytes: Long,
) {
  val totalBytes: Long
    get() = wifiBytes + mobileBytes
}

/**
 * Reporte Nivel 1 de consumo real de datos por aplicación (`NetworkStatsManager` con Acceso de Uso).
 */
@Immutable
data class NetworkDataUsageReport(
  val hasUsageAccessPermission: Boolean = false,
  val periodDays: Int = 7,
  val totalWifiBytes: Long = 0L,
  val totalMobileBytes: Long = 0L,
  val topApps: List<AppDataUsageItem> = emptyList(),
  val statusMessage: String = "Pulsa para ver qué aplicaciones consumieron más Wi-Fi y datos móviles.",
)

/**
 * Consumo real de memoria RAM (PSS en MB) de un proceso leído mediante Shizuku (`dumpsys meminfo`).
 */
@Immutable
data class ShizukuProcessRamItem(
  val processName: String,
  val pssMb: Float,
)

/**
 * Consumo de procesador (%) de un proceso leído mediante Shizuku (`dumpsys cpuinfo`).
 */
@Immutable
data class ShizukuCpuConsumerItem(
  val processName: String,
  val cpuPercent: Float,
)

/**
 * Aplicación con mayor gasto estimado de batería (mAh) leído en `dumpsys batterystats --checkin`.
 */
@Immutable
data class ShizukuBatteryDrainApp(
  val uidLabel: String,
  val appLabel: String,
  val estimatedMah: Float,
)

/**
 * Auditoría profunda Nivel 2 (Shizuku `uid 2000`, solo lectura):
 * tiempo de pantalla encendida, principales consumidores de memoria RAM, CPU y batería histórica.
 */
@Immutable
data class ShizukuDeepSystemReport(
  val availableViaShizuku: Boolean = false,
  val screenOnTimeMinutes: Long? = null,
  val totalRamMb: Long? = null,
  val freeRamMb: Long? = null,
  val cpuLoadTotalPercent: Float? = null,
  val topRamProcesses: List<ShizukuProcessRamItem> = emptyList(),
  val topCpuProcesses: List<ShizukuCpuConsumerItem> = emptyList(),
  val topBatteryApps: List<ShizukuBatteryDrainApp> = emptyList(),
  val statusMessage: String = "Activa Shizuku para ver qué apps usan más memoria real, procesador y batería.",
)

/**
 * Sensor térmico interno leído desde `/sys/class/thermal/thermal_zone*` en modo Root Nivel 3.
 */
@Immutable
data class RootThermalZoneReading(
  val rawType: String,
  val friendlyLabel: String,
  val tempCelsius: Float,
  val verdictLabel: String,
)

/**
 * Desgaste físico de la memoria flash interna (UFS / eMMC) leído desde `sysfs` en modo Root Nivel 3.
 */
@Immutable
data class RootStorageWearInfo(
  val available: Boolean = false,
  val lifeTimeEstALabel: String = "No reportado",
  val lifeTimeEstBLabel: String = "No reportado",
  val preEolVerdict: String = "Sin lectura",
  val estimatedWearPercent: Int? = null,
)

/**
 * Telemetría eléctrica directa del controlador de batería (BMS) leída desde `/sys/class/power_supply/<fuente>`.
 */
@Immutable
data class RootBmsElectricalInfo(
  val available: Boolean = false,
  val cycleCount: Int? = null,
  val chargeFullMah: Int? = null,
  val chargeFullDesignMah: Int? = null,
  val healthPercent: Int? = null,
  val usbChargeType: String = "No reportado",
  val maxCurrentMa: Int? = null,
  val maxVoltageMv: Int? = null,
)

/**
 * Frecuencia y carga real en vivo del chip gráfico (GPU) vía `kgsl-3d0` o `devfreq`.
 */
@Immutable
data class RootGpuLiveInfo(
  val available: Boolean = false,
  val currentFreqMhz: Int? = null,
  val maxFreqMhz: Int? = null,
  val busyPercent: Int? = null,
)

/**
 * Resultado individual de una prueba diagnóstica anti-bypass (suhide, Magisk, Zygisk,
 * TrickyStore o camuflaje de propiedades del sistema) sobre la integridad del arranque.
 */
@Immutable
data class IntegrityBypassCheckItem(
  val id: String,
  val title: String,
  val statusLabel: String,
  val detail: String,
  val suspicious: Boolean,
)

/**
 * Integridad del núcleo, SELinux, arranque verificado y estado del gestor de arranque / Bootloader
 * mediante cruce de propiedades del sistema, parámetros del núcleo, atestación hardware TEE
 * y pruebas diagnósticas anti-bypass (suhide/Magisk/Zygisk).
 */
@Immutable
data class RootKernelIntegrityInfo(
  val available: Boolean = false,
  val kernelRelease: String = "No disponible",
  val selinuxMode: String = "No disponible",
  val verifiedBootState: String = "No disponible",
  val bootloaderLockedLabel: String = "No disponible",
  val integrityVerificationNote: String = "",
  val bypassAuditSummary: String = "",
  val bypassChecks: List<IntegrityBypassCheckItem> = emptyList(),
)

/**
 * Reporte maestro de telemetría profunda Nivel 3 (Root aislado, solo en edición Power `-PenablePowerRoot=true`).
 */
@Immutable
data class RootDeepTelemetryReport(
  val isPowerBuild: Boolean = false,
  val rootGranted: Boolean = false,
  val thermalZones: List<RootThermalZoneReading> = emptyList(),
  val storageWear: RootStorageWearInfo = RootStorageWearInfo(),
  val bmsElectrical: RootBmsElectricalInfo = RootBmsElectricalInfo(),
  val gpuLive: RootGpuLiveInfo = RootGpuLiveInfo(),
  val kernelIntegrity: RootKernelIntegrityInfo = RootKernelIntegrityInfo(),
  val statusMessage: String = "Disponible en la edición Power con permiso Root autorizado.",
)
