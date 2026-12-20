package com.nexttools.app.domain.model

import androidx.compose.runtime.Immutable
import com.nexttools.app.data.security.ApkHardwareCompatibility
import com.nexttools.app.data.security.SignatureTrustStatus
import com.nexttools.app.data.security.VersionTransitionStatus

/**
 * Nivel de riesgo determinado por el auditor de seguridad local (Antivirus / Escudo de APKs).
 */
enum class SecurityRiskLevel(val label: String) {
  SEGURO("Seguro"),
  REVISION("Revisar"),
  ALTO("Riesgo alto"),
}

/**
 * Clasificación de seguridad estilo UAD-NG para gestión de bloatware sin provocar bootloops.
 */
enum class UadSafetyTier(val label: String) {
  RECOMENDADO("Seguro de desactivar"),
  PRECAUCION("Precaución avanzada"),
  CRITICO("Sistema protegido"),
}

/**
 * Resultado del análisis real offline de una aplicación instalada (permisos tóxicos, origen,
 * firma de depuración, SDKs rastreadores y hash SHA-256 del APK).
 */
@Immutable
data class AppSecurityAuditItem(
  val appName: String,
  val packageName: String,
  val isSystemApp: Boolean,
  val installerLabel: String,
  val isSideloaded: Boolean,
  val isDebugSigned: Boolean,
  val apkSha256: String,
  val targetSdk: Int = 0,
  val totalApkSizeMb: Float = 0f,
  val dangerousPermissions: List<String> = emptyList(),
  val detectedTrackers: List<String> = emptyList(),
  val riskReasons: List<String> = emptyList(),
  val riskLevel: SecurityRiskLevel = SecurityRiskLevel.SEGURO,
  val riskScore: Int = 0,
)

/**
 * Estado en vivo de una sesión transaccional `PackageInstaller.Session`.
 */
@Immutable
data class ApkInstallSessionState(
  val isInstalling: Boolean = false,
  val sessionId: Int = -1,
  val targetPackageName: String? = null,
  val statusMessage: String? = null,
  val isSuccess: Boolean = false,
  val isError: Boolean = false,
)

/**
 * Radiografía completa previa a la instalación de un `.apk` o paquete Split (`.apks` / `.apkm` / `.xapk`).
 */
@Immutable
data class ExternalApkAuditSummary(
  val fileName: String,
  val versionName: String,
  val versionCode: Long = 0L,
  val installedVersionName: String? = null,
  val installedVersionCode: Long? = null,
  val alreadyInstalledOnDevice: Boolean,
  val isSplitBundle: Boolean = false,
  val splitCount: Int = 1,
  val stagedApkPaths: List<String> = emptyList(),
  val totalStagedBytes: Long = 0L,
  val minSdk: Int = 0,
  val certificateSha256: String = "",
  val certificateSubject: String = "",
  val signatureTrust: SignatureTrustStatus = SignatureTrustStatus.NUEVA_SIN_REFERENCIA,
  val versionTransition: VersionTransitionStatus = VersionTransitionStatus.INSTALACION_LIMPIA,
  val compatibility: ApkHardwareCompatibility = ApkHardwareCompatibility(),
  val newlyAddedPermissions: List<String> = emptyList(),
  val auditItem: AppSecurityAuditItem,
  val sourceUriString: String? = null,
)

/**
 * Estado agregado del escaneo de seguridad de aplicaciones (con progreso, cancelación real e inspección de `.apk` externos).
 */
@Immutable
data class SecurityAuditReport(
  val isScanning: Boolean = false,
  val scannedCount: Int = 0,
  val totalToScan: Int = 0,
  val highRiskCount: Int = 0,
  val reviewCount: Int = 0,
  val totalTrackersDetected: Int = 0,
  val items: List<AppSecurityAuditItem> = emptyList(),
  val lastScanSummary: String? = null,
  val isInspectingExternalApk: Boolean = false,
  val externalApkAudit: ExternalApkAuditSummary? = null,
)

/**
 * Grupo de archivos idénticos byte a byte detectados mediante pre-filtro por tamaño + SHA-256.
 */
@Immutable
data class DuplicateFileGroup(
  val sha256Short: String,
  val fileSizeBytes: Long,
  val files: List<StorageCleanCandidate>,
) {
  val wastedBytes: Long
    get() = if (files.size > 1) fileSizeBytes * (files.size - 1) else 0L
}

/**
 * Resumen de carpeta pesada para el mapa visual de espacio ("¿Qué se come mi memoria?").
 */
@Immutable
data class FolderUsageSummary(
  val folderName: String,
  val fileCount: Int,
  val totalBytes: Long,
)

/**
 * Estado de la limpieza inteligente nivel SD Maid SE (basura SAF + duplicados exactos + mapa).
 */
@Immutable
data class DuplicateScanReport(
  val isScanning: Boolean = false,
  val duplicateGroups: List<DuplicateFileGroup> = emptyList(),
  val topFolders: List<FolderUsageSummary> = emptyList(),
  val totalWastedBytes: Long = 0L,
)

/**
 * Estado del Modo Juegos Real (WifiLock de baja latencia, compilación AOT / GameMode).
 */
@Immutable
data class GameBoosterState(
  val isWifiLowLatencyActive: Boolean = false,
  val isOptimizingGame: Boolean = false,
  val lastBoostSummary: String? = null,
  val lastBoostedPackage: String? = null,
)
