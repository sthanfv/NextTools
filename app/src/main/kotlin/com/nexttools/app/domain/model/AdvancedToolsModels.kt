package com.nexttools.app.domain.model

import androidx.compose.runtime.Immutable

/**
 * Desglose real de almacenamiento por aplicación obtenido vía StorageStatsManager (Nivel 1).
 *
 * @property packageName Identificador de paquete instalado.
 * @property apkBytes Tamaño en bytes del código APK y recursos instalados.
 * @property dataBytes Tamaño en bytes de datos propios de usuario (excluyendo caché).
 * @property cacheBytes Tamaño en bytes de caché temporal recuperable.
 */
@Immutable
data class AppStorageBreakdown(
  val packageName: String,
  val apkBytes: Long,
  val dataBytes: Long,
  val cacheBytes: Long,
) {
  val totalBytes: Long
    get() = apkBytes + dataBytes + cacheBytes
}

/**
 * Resumen consolidado de caché y almacenamiento real por aplicaciones (Capa 1).
 *
 * @property hasUsageAccessPermission Indica si el usuario otorgó Acceso de Uso (PACKAGE_USAGE_STATS).
 * @property analyzedAppsCount Cantidad de aplicaciones consultadas con estadísticas reales.
 * @property totalCacheBytes Suma total de caché recuperable de las apps analizadas.
 * @property totalDataBytes Suma total de datos de usuario de las apps analizadas.
 * @property totalApkBytes Suma total de paquetes APK instalados.
 * @property topCacheApps Aplicaciones ordenadas por mayor consumo de caché temporal.
 */
@Immutable
data class AppStorageSummary(
  val hasUsageAccessPermission: Boolean = false,
  val analyzedAppsCount: Int = 0,
  val totalCacheBytes: Long = 0L,
  val totalDataBytes: Long = 0L,
  val totalApkBytes: Long = 0L,
  val topCacheApps: List<ManagedAppItem> = emptyList(),
)

/**
 * Punto de acceso Wi-Fi detectado por el escáner real de espectro 2.4 / 5 / 6 GHz (Capa 2).
 */
@Immutable
data class WifiAccessPointInfo(
  val ssid: String,
  val bssidMasked: String,
  val frequencyMhz: Int,
  val channel: Int,
  val bandLabel: String,
  val channelWidthMhz: Int,
  val rssiDbm: Int,
  val securityLabel: String,
)

/**
 * Recomendación de canal más limpio para configurar el enrutador doméstico (Capa 2).
 */
@Immutable
data class WifiChannelRecommendation(
  val bandLabel: String,
  val bestChannel: Int,
  val overlappingNetworks: Int,
  val congestionScore: Int,
  val summary: String,
)

/**
 * Reporte consolidado del analizador de espectro Wi-Fi (Capa 2).
 */
@Immutable
data class WifiSpectrumReport(
  val hasLocationPermission: Boolean = false,
  val isWifiEnabled: Boolean = false,
  val accessPoints: List<WifiAccessPointInfo> = emptyList(),
  val recommendations: List<WifiChannelRecommendation> = emptyList(),
  val statusMessage: String = "Escanea para ver qué tan saturado está tu Wi-Fi y qué canal te conviene.",
  val lastUpdatedEpochMs: Long = 0L,
)

/**
 * Celda celular real 4G LTE / 5G NR / 3G reportada por TelephonyManager.allCellInfo (Capa 3).
 */
@Immutable
data class CellularCellSnapshot(
  val generation: String,
  val bandLabel: String,
  val rsrpDbm: Int?,
  val rsrqDb: Int?,
  val sinrDb: Int?,
  val pci: Int?,
  val arfcn: Int?,
  val isRegistered: Boolean,
  val qualityLabel: String,
)

/**
 * Reporte consolidado del inspector celular 4G LTE / 5G NR (Capa 3).
 */
@Immutable
data class CellularInspectorReport(
  val hasLocationPermission: Boolean = false,
  val isAirplaneModeEnabled: Boolean = false,
  val operatorName: String = "Sin chip SIM o sin señal",
  val networkGeneration: String = "Sin datos",
  val servingCell: CellularCellSnapshot? = null,
  val neighborCells: List<CellularCellSnapshot> = emptyList(),
  val statusMessage: String = "Activa el permiso de ubicación para medir la calidad de tu señal 4G / 5G.",
)

/**
 * Estado reactivo del cortafuegos local por aplicación basado en VpnService (Capa 4).
 */
@Immutable
data class LocalFirewallState(
  val isActive: Boolean = false,
  val blockedPackages: Set<String> = emptySet(),
  val lastStatusMessage: String = "Apagado. Todas tus apps tienen acceso normal a Internet.",
  val blockedPacketsCount: Long = 0L,
)

/**
 * Nivel de privilegio activo verificado en tiempo de ejecución (Capas 5 y 8).
 */
enum class ActivePrivilegeTier(val label: String) {
  LEVEL_1_PUBLIC_SDK("Modo normal"),
  LEVEL_2_SHIZUKU("Modo avanzado"),
  LEVEL_3_ROOT("Control total"),
}

/**
 * Estado del puente de privilegios opcionales Shizuku (Nivel 2) y Root compilado (Nivel 3).
 */
@Immutable
data class PrivilegeBridgeState(
  val shizukuInstalled: Boolean = false,
  val shizukuBinderAlive: Boolean = false,
  val shizukuPermissionGranted: Boolean = false,
  val shizukuServiceBound: Boolean = false,
  val rootBuildEnabled: Boolean = false,
  val rootGranted: Boolean = false,
  val activeTier: ActivePrivilegeTier = ActivePrivilegeTier.LEVEL_1_PUBLIC_SDK,
  val statusSummary: String = "Todo listo en modo normal sin configuraciones extra.",
  val appProcessUid: Int = -1,
  val shizukuUid: Int? = null,
  val rootProbeUid: Int? = null,
  val lastUidCheckedAtMs: Long = 0L,
) {
  /** Describe de forma legible los UID verificados en tiempo de ejecución (App / Shizuku / Root). */
  fun runtimeUidSummary(): String {
    val appLabel = if (appProcessUid >= 0) "App: uid $appProcessUid" else "App: sin comprobar"
    val shizukuLabel =
      when (shizukuUid) {
        0 -> "Shizuku: uid 0 (Root)"
        2000 -> "Shizuku: uid 2000 (ADB)"
        null -> "Shizuku: inactivo"
        else -> "Shizuku: uid $shizukuUid"
      }
    val rootLabel =
      when {
        !rootBuildEnabled -> "Root: excluido (Estándar)"
        rootProbeUid == 0 -> "Root: uid 0"
        else -> "Root: no concedido"
      }
    return "$appLabel • $shizukuLabel • $rootLabel"
  }
}

/**
 * Proceso o paquete detectado como consumidor relevante de activaciones en reposo (Capa 7).
 */
@Immutable
data class BatteryDrainerItem(
  val packageName: String,
  val wakeupsCount: Int,
  val detailLabel: String,
)

/**
 * Reporte de diagnóstico profundo de batería, ciclos y drenaje en reposo vía Shizuku (Capa 7).
 */
@Immutable
data class DeepBatteryReport(
  val availableViaShizuku: Boolean = false,
  val cycleCount: Int? = null,
  val designCapacityMah: Int? = null,
  val fullChargeCapacityMah: Int? = null,
  val estimatedHealthPercent: Int? = null,
  val chargeCounterMah: Int? = null,
  val sourceLabel: String = "Todavía sin revisar",
  val topWakeupDrainers: List<BatteryDrainerItem> = emptyList(),
  val statusMessage: String = "Conecta Shizuku para ver el desgaste real de tu batería y qué apps la gastan en reposo.",
)

/**
 * Candidato seguro de archivo residual detectado por el motor Root aislado (Capa 8).
 */
@Immutable
data class RootOrphanCandidate(
  val path: String,
  val categoryLabel: String,
  val sizeBytes: Long,
)

/**
 * Estado del motor Root aislado de Nivel 3 (solo compilado con -PenablePowerRoot=true).
 */
@Immutable
data class PowerRootStatus(
  val isPowerBuild: Boolean = false,
  val rootGranted: Boolean = false,
  val detectedRootManagerLabel: String = "Sin comprobar",
  val detectedRootManagerPackage: String? = null,
  val passiveSuBinaryDetected: Boolean = false,
  val passiveDetectionChecked: Boolean = false,
  val advancedSystemWritesUnlocked: Boolean = false,
  val chargeLimitSupported: Boolean = false,
  val activeChargeLimitPercent: Int = 100,
  val detectedChargeNode: String? = null,
  val availableGovernors: List<String> = emptyList(),
  val currentGovernor: String? = null,
  val orphanCandidates: List<RootOrphanCandidate> = emptyList(),
  val lastActionReport: String = "Versión normal: las opciones avanzadas de Root no están activas en esta edición.",
)
