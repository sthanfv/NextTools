package com.nexttools.app.data.security

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import androidx.compose.runtime.Immutable
import com.nexttools.app.data.governance.UadSafetyCatalog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Señal real de comportamiento en segundo plano o arranque automático declarada por una app instalada.
 */
enum class HiddenBgRiskFlag(
  val shortLabel: String,
  val weight: Int,
) {
  BATTERY_UNRESTRICTED("Sin ahorro", 30),
  OVERLAY_WINDOWS("Sobre apps", 25),
  BACKGROUND_LOCATION("Ubicación 2º plano", 25),
  AUTOSTART_BOOT("Inicio auto", 20),
  EXACT_ALARMS("Alarmas exactas", 15),
  FOREGROUND_SERVICES("Servicio activo", 10),
}

/**
 * Resultado de auditoría de segundo plano para una app de usuario instalada.
 */
@Immutable
data class AutostartAppFinding(
  val packageName: String,
  val appLabel: String,
  val flags: List<HiddenBgRiskFlag>,
  val riskScore: Int,
  val isSafeToControl: Boolean,
)

/**
 * Informe completo del Radar de Inicio Automático y Permisos Ocultos en 2º plano.
 */
@Immutable
data class AutostartRadarReport(
  val scannedUserApps: Int = 0,
  val findings: List<AutostartAppFinding> = emptyList(),
  val statusMessage: String? = null,
)

/**
 * Auditor 100 % local y sin permisos adicionales que inspecciona apps de usuario instaladas para detectar
 * inicio automático al encender (`RECEIVE_BOOT_COMPLETED`), exención de ahorro de batería (`PowerManager`),
 * ventanas flotantes (`SYSTEM_ALERT_WINDOW`), ubicación en 2º plano y alarmas exactas.
 */
object AutostartAndHiddenPermsAuditor {

  private const val PERM_BOOT_COMPLETED = "android.permission.RECEIVE_BOOT_COMPLETED"
  private const val PERM_SYSTEM_ALERT_WINDOW = "android.permission.SYSTEM_ALERT_WINDOW"
  private const val PERM_BACKGROUND_LOCATION = "android.permission.ACCESS_BACKGROUND_LOCATION"
  private const val PERM_SCHEDULE_EXACT_ALARM = "android.permission.SCHEDULE_EXACT_ALARM"
  private const val PERM_USE_EXACT_ALARM = "android.permission.USE_EXACT_ALARM"
  private const val PERM_FOREGROUND_SERVICE = "android.permission.FOREGROUND_SERVICE"

  /**
   * Evalúa los permisos declarados y la exención de ahorro de batería (lógica pura 100 % JVM-testeable).
   */
  fun evaluateAppFlags(
    requestedPermissions: Set<String>,
    isIgnoringBatteryOptimizations: Boolean,
  ): List<HiddenBgRiskFlag> {
    val flags = mutableListOf<HiddenBgRiskFlag>()
    if (isIgnoringBatteryOptimizations) {
      flags.add(HiddenBgRiskFlag.BATTERY_UNRESTRICTED)
    }
    if (PERM_SYSTEM_ALERT_WINDOW in requestedPermissions) {
      flags.add(HiddenBgRiskFlag.OVERLAY_WINDOWS)
    }
    if (PERM_BACKGROUND_LOCATION in requestedPermissions) {
      flags.add(HiddenBgRiskFlag.BACKGROUND_LOCATION)
    }
    if (PERM_BOOT_COMPLETED in requestedPermissions) {
      flags.add(HiddenBgRiskFlag.AUTOSTART_BOOT)
    }
    if (PERM_SCHEDULE_EXACT_ALARM in requestedPermissions || PERM_USE_EXACT_ALARM in requestedPermissions) {
      flags.add(HiddenBgRiskFlag.EXACT_ALARMS)
    }
    if (PERM_FOREGROUND_SERVICE in requestedPermissions) {
      flags.add(HiddenBgRiskFlag.FOREGROUND_SERVICES)
    }
    return flags
  }

  /**
   * Calcula la puntuación combinada de impacto en segundo plano (0..100).
   */
  fun computeRiskScore(flags: List<HiddenBgRiskFlag>): Int =
    flags.sumOf { it.weight }.coerceIn(0, 100)

  /**
   * Escanea las aplicaciones instaladas por el usuario usando únicamente APIs públicas de Android.
   */
  @android.annotation.SuppressLint("QueryPermissionsNeeded")
  suspend fun scanInstalledUserApps(context: Context): AutostartRadarReport =
    withContext(Dispatchers.IO) {
      val pm = context.packageManager
      val powerManager = context.getSystemService(PowerManager::class.java)
      val ownPackage = context.packageName
      val packages =
        runCatching {
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()))
          } else {
            @Suppress("DEPRECATION")
            pm.getInstalledPackages(PackageManager.GET_PERMISSIONS)
          }
        }.getOrDefault(emptyList())

      var scannedUserApps = 0
      val findings = mutableListOf<AutostartAppFinding>()

      for (pkgInfo in packages) {
        coroutineContext.ensureActive()
        val appInfo = pkgInfo.applicationInfo ?: continue
        val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
        if (isSystem || pkgInfo.packageName == ownPackage) continue

        scannedUserApps++
        val requested = pkgInfo.requestedPermissions?.toSet().orEmpty()
        val ignoringBattery =
          runCatching { powerManager?.isIgnoringBatteryOptimizations(pkgInfo.packageName) == true }
            .getOrDefault(false)
        val flags = evaluateAppFlags(requested, ignoringBattery)
        if (flags.isEmpty()) continue

        val label =
          runCatching { pm.getApplicationLabel(appInfo).toString().trim() }
            .getOrDefault(pkgInfo.packageName)
            .ifBlank { pkgInfo.packageName }

        findings.add(
          AutostartAppFinding(
            packageName = pkgInfo.packageName,
            appLabel = label,
            flags = flags,
            riskScore = computeRiskScore(flags),
            isSafeToControl = UadSafetyCatalog.isPackageSafeToTrim(pkgInfo.packageName, ownPackage),
          ),
        )
      }

      val sorted = findings.sortedWith(compareByDescending<AutostartAppFinding> { it.riskScore }.thenBy { it.appLabel })
      val summary =
        if (sorted.isEmpty()) {
          "Se analizaron $scannedUserApps apps tuyas: ninguna muestra permisos agresivos en 2º plano."
        } else {
          "${sorted.size} de $scannedUserApps apps tienen inicio automático o permisos persistentes."
        }
      AutostartRadarReport(
        scannedUserApps = scannedUserApps,
        findings = sorted,
        statusMessage = summary,
      )
    }
}
