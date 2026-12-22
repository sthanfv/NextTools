package com.nexttools.app.domain.governance

import androidx.compose.runtime.Immutable
import com.nexttools.app.data.governance.UadSafetyCatalog

/**
 * Perfiles rápidos de optimización conformes a las políticas oficiales de Android y Google Play.
 */
enum class QuickOptimizationProfile(
  val label: String,
  val shortDescription: String,
) {
  AHORRO("Ahorro", "Cuida batería y libera bloqueos"),
  EQUILIBRADO("Equilibrado", "Balance normal de uso diario"),
  JUEGO("Juego", "Baja latencia Wi-Fi y enfoque"),
}

/**
 * Accesos directos oficiales de Android sugeridos en Nivel 1 para completar el perfil elegido.
 */
enum class AndroidProfileShortcut(
  val buttonLabel: String,
  val primaryAction: String,
  val fallbackAction: String,
) {
  BATTERY_SAVER(
    buttonLabel = "Abrir Ahorro de batería",
    primaryAction = "android.settings.BATTERY_SAVER_SETTINGS",
    fallbackAction = "android.settings.SETTINGS",
  ),
  DO_NOT_DISTURB(
    buttonLabel = "Abrir No Molestar",
    primaryAction = "android.settings.ZEN_MODE_PRIORITY_SETTINGS",
    fallbackAction = "android.settings.SETTINGS",
  ),
}

/**
 * Plan determinista y auditable de acciones reales que ejecutará un perfil rápido según nivel de privilegio,
 * modo sin conexión y presupuesto de memoria RAM.
 */
@Immutable
data class OptimizationProfilePlan(
  val profile: QuickOptimizationProfile,
  val enableWifiLowLatency: Boolean,
  val enableSmartCharge80: Boolean,
  val trimGlobalCachesIfPrivileged: Boolean,
  val targetCpuGovernor: String?,
  val recommendedShortcut: AndroidProfileShortcut?,
  val omittedReasons: List<String>,
)

/**
 * Estado observable compartido por Salud y Limpieza y Juegos para mantener sincronizado el perfil activo.
 */
@Immutable
data class QuickProfileUiState(
  val activeProfile: QuickOptimizationProfile = QuickOptimizationProfile.EQUILIBRADO,
  val isApplying: Boolean = false,
  val appliedSteps: List<String> = emptyList(),
  val omittedNotes: List<String> = emptyList(),
  val recommendedShortcut: AndroidProfileShortcut? = null,
  val statusSummary: String? = null,
)

/**
 * Enlace inmutable para compartir estado y acciones de Perfiles Rápidos entre Salud y Limpieza y Juegos.
 */
@Immutable
data class QuickProfileBindings(
  val state: QuickProfileUiState = QuickProfileUiState(),
  val onSelectProfile: (QuickOptimizationProfile) -> Unit = {},
  val onOpenAndroidShortcut: (AndroidProfileShortcut) -> Unit = {},
)

/**
 * Motor de política pura (100 % JVM-testeable) para construir planes de perfiles rápidos sin falsos
 * «limpiadores de RAM», respetando aislamiento Play Store, candado Root, Modo Offline y RAM crítica.
 */
object QuickOptimizationProfilePolicy {

  fun buildPlan(
    profile: QuickOptimizationProfile,
    shizukuReady: Boolean,
    isPowerBuild: Boolean,
    rootGranted: Boolean,
    advancedSystemWritesUnlocked: Boolean,
    offlineModeEnabled: Boolean,
    isEmergencyMemory: Boolean,
  ): OptimizationProfilePlan {
    val omitted = mutableListOf<String>()
    val effectiveRoot = isPowerBuild && rootGranted
    val hasPrivilege = shizukuReady || effectiveRoot

    val wantsWifiLock = profile == QuickOptimizationProfile.JUEGO
    val enableWifiLock =
      when {
        !wantsWifiLock -> false
        offlineModeEnabled -> {
          omitted.add("Modo 100 % Offline activo: se omitió el bloqueo Wi-Fi de baja latencia.")
          false
        }
        isEmergencyMemory -> {
          omitted.add("Memoria en modo protección: se omitió el bloqueo Wi-Fi de baja latencia.")
          false
        }
        else -> true
      }

    val enableSmartCharge80 = profile == QuickOptimizationProfile.AHORRO

    val wantsTrimCaches = profile == QuickOptimizationProfile.AHORRO || profile == QuickOptimizationProfile.JUEGO
    val trimCaches =
      when {
        !wantsTrimCaches -> false
        isEmergencyMemory -> {
          omitted.add("Memoria en modo protección: se omitió la limpieza global de cachés.")
          false
        }
        !hasPrivilege -> false
        else -> true
      }

    val desiredGovernor =
      when (profile) {
        QuickOptimizationProfile.AHORRO -> "powersave"
        QuickOptimizationProfile.EQUILIBRADO -> "schedutil"
        QuickOptimizationProfile.JUEGO -> "performance"
      }

    val resolvedGovernor =
      when {
        !effectiveRoot -> null
        !advancedSystemWritesUnlocked -> {
          omitted.add("Ajuste de procesador protegido: desbloquea el candado de escrituras si deseas aplicarlo.")
          null
        }
        isEmergencyMemory -> {
          omitted.add("Memoria en modo protección: se conservó el perfil actual del procesador.")
          null
        }
        desiredGovernor !in UadSafetyCatalog.SAFE_GOVERNOR_ALLOWLIST -> null
        else -> desiredGovernor
      }

    val shortcut =
      when (profile) {
        QuickOptimizationProfile.AHORRO -> AndroidProfileShortcut.BATTERY_SAVER
        QuickOptimizationProfile.JUEGO -> AndroidProfileShortcut.DO_NOT_DISTURB
        QuickOptimizationProfile.EQUILIBRADO -> null
      }

    return OptimizationProfilePlan(
      profile = profile,
      enableWifiLowLatency = enableWifiLock,
      enableSmartCharge80 = enableSmartCharge80,
      trimGlobalCachesIfPrivileged = trimCaches,
      targetCpuGovernor = resolvedGovernor,
      recommendedShortcut = shortcut,
      omittedReasons = omitted,
    )
  }
}
