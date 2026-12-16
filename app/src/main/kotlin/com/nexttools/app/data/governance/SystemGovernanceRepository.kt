package com.nexttools.app.data.governance

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.nexttools.app.core.privilege.ShizukuPrivilegeBridge
import com.nexttools.app.data.privilege.RootPowerBackend
import com.nexttools.app.domain.model.AdbDebloatCommands
import com.nexttools.app.domain.model.FlashlightMode
import com.nexttools.app.domain.model.GovernanceStatus
import com.nexttools.app.domain.model.GovernanceTier
import com.nexttools.app.domain.model.ManagedAppItem
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Coordinador de Gobernanza escalonado en 3 niveles:
 * - Nivel 1 (100 % SDK público Google Play): escudo anti-bootloop [UadSafetyCatalog], guías ADB y limpieza propia.
 * - Nivel 2 (Shizuku opcional uid 2000): `pm trim-caches`, `am force-stop`, `pm disable-user`, `appops` y restauración.
 * - Nivel 3 (Root aislado solo con -PenablePowerRoot=true): delegación segura a [RootPowerBackend].
 */
class SystemGovernanceRepository(
  private val context: Context,
  private val actuators: HardwareActuatorController = HardwareActuatorController(context),
  private val shizukuBridge: ShizukuPrivilegeBridge? = null,
  private val rootPowerBackend: RootPowerBackend? = null,
) {

  private val activityManager by lazy {
    context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
  }

  suspend fun detectGovernanceCapabilities(): GovernanceStatus =
    withContext(Dispatchers.IO) {
      ensureActive()
      val flashId = actuators.detectBackFlashCameraId()
      val privilege = shizukuBridge?.refreshState()
      val shizukuInstalled = privilege?.shizukuInstalled ?: isPackageInstalled(SHIZUKU_PACKAGE)
      val rootActive = rootPowerBackend?.status?.value?.rootGranted == true

      val tier =
        when {
          rootActive -> GovernanceTier.NIVEL_3_ROOT
          privilege?.shizukuBinderAlive == true && privilege.shizukuPermissionGranted ->
            GovernanceTier.NIVEL_2_SHIZUKU
          else -> GovernanceTier.NIVEL_1_ESTANDAR
        }

      GovernanceStatus(
        activeTier = tier,
        hasRootAccess = rootActive,
        isShizukuInstalled = shizukuInstalled,
        availableCpuGovernors = readAvailableCpuGovernors(),
        activeCpuGovernor = readCurrentCpuGovernor(),
        hasFlashlightHardware = flashId != null,
      )
    }

  /**
   * Lista aplicaciones instaladas y preinstaladas gestionables ordenadas por categoría y peso.
   */
  suspend fun loadManageableApps(): List<ManagedAppItem> =
    withContext(Dispatchers.IO) {
      val pm = context.packageManager
      val launchIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
      val activities = pm.queryIntentActivities(launchIntent, 0)
      val seen = HashSet<String>()
      val items = mutableListOf<ManagedAppItem>()

      for (res in activities) {
        ensureActive()
        val appInfo = res.activityInfo?.applicationInfo ?: continue
        val pkg = appInfo.packageName ?: continue
        if (pkg == context.packageName || !seen.add(pkg)) continue

        val isPureSystem =
          (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
            (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0

        if (!isPackageSafeToTrim(pkg, context.packageName)) continue

        val baseBytes = runCatching { File(appInfo.sourceDir).length() }.getOrDefault(0L)
        val splitBytes =
          appInfo.splitSourceDirs?.sumOf { path -> runCatching { File(path).length() }.getOrDefault(0L) } ?: 0L
        val apkSizeBytes = baseBytes + splitBytes
        val sizeMb = apkSizeBytes.toFloat() / (1024f * 1024f)
        val label = runCatching { pm.getApplicationLabel(appInfo).toString() }.getOrDefault(pkg)

        items.add(
          ManagedAppItem(
            appName = label,
            packageName = pkg,
            sizeMb = sizeMb,
            isSystemApp = isPureSystem,
            isBloatwareCandidate = isLikelyBloatwareCandidate(pkg, isPureSystem),
            isDisabled = !appInfo.enabled,
            apkBytes = apkSizeBytes,
          ),
        )
      }

      items.sortedWith(
        compareBy<ManagedAppItem> { it.isSystemApp }
          .thenByDescending { it.isBloatwareCandidate }
          .thenByDescending { it.sizeMb },
      )
    }

  suspend fun stopAppAction(packageName: String, @Suppress("UNUSED_PARAMETER") hasRoot: Boolean): Pair<Boolean, Intent?> =
    withContext(Dispatchers.IO) {
      if (!isPackageSafeToTrim(packageName, context.packageName)) return@withContext false to null
      if (shizukuBridge?.isShizukuReady() == true) {
        val (stopped, _) = shizukuBridge.forceStopPackage(packageName)
        if (stopped) return@withContext true to null
      }
      val intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
          data = Uri.parse("package:$packageName")
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
      false to intent
    }

  suspend fun freezeAppWithRoot(packageName: String, @Suppress("UNUSED_PARAMETER") hasRoot: Boolean): Pair<Boolean, String> =
    withContext(Dispatchers.IO) {
      if (!isPackageSafeToTrim(packageName, context.packageName)) {
        return@withContext false to "Escudo anti-bootloop: paquete crítico del sistema protegido."
      }
      if (shizukuBridge?.isShizukuReady() == true) {
        val (ok, detail) = shizukuBridge.freezeOrUninstallForUser0(packageName, uninstallForUser0 = false)
        return@withContext if (ok) {
          true to "App $packageName pausada con el modo avanzado (reversible en 1 toque)."
        } else {
          false to "No se pudo pausar $packageName: $detail"
        }
      }
      false to "En modo estándar puedes copiar la guía segura de desactivación reversible."
    }

  suspend fun restorePackageWithShizuku(packageName: String): Pair<Boolean, String> =
    withContext(Dispatchers.IO) {
      if (!isPackageSafeToTrim(packageName, context.packageName)) {
        return@withContext false to "Paquete protegido del sistema."
      }
      val bridge = shizukuBridge ?: return@withContext false to "El modo avanzado no está disponible."
      bridge.restorePackage(packageName)
    }

  suspend fun setAppBackgroundRestriction(packageName: String, restrict: Boolean): Pair<Boolean, String> =
    withContext(Dispatchers.IO) {
      if (!isPackageSafeToTrim(packageName, context.packageName)) {
        return@withContext false to "Escudo de protección: app esencial del sistema bloqueada."
      }
      val bridge = shizukuBridge ?: return@withContext false to "Activa el modo avanzado para limitar apps en segundo plano."
      val (ok, detail) = bridge.setBackgroundRestricted(packageName, restrict)
      if (ok) {
        val verb = if (restrict) "limitada" else "restaurada"
        true to "Actividad en segundo plano $verb para $packageName."
      } else {
        false to detail
      }
    }

  fun createAppDetailsIntent(packageName: String): Intent? {
    if (!isPackageSafeToTrim(packageName, context.packageName)) return null
    return Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
      data = Uri.parse("package:$packageName")
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
  }

  fun createUninstallIntent(packageName: String): Intent? {
    if (!isPackageSafeToTrim(packageName, context.packageName)) return null
    return Intent(Intent.ACTION_DELETE).apply {
      data = Uri.parse("package:$packageName")
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
  }

  /**
   * Ejecuta limpieza rápida: depura temporales propios y, si Shizuku Nivel 2 está autorizado,
   * ejecuta `pm trim-caches 4096G` para liberar cachés globales de aplicaciones en Android.
   */
  suspend fun runSafeSystemOptimization(@Suppress("UNUSED_PARAMETER") hasRoot: Boolean): String =
    withContext(Dispatchers.IO) {
      ensureActive()
      val cacheCleanedBytes =
        clearDirContentsSafely(context.cacheDir) + clearDirContentsSafely(context.externalCacheDir)
      val shizukuTrimmed =
        if (shizukuBridge?.isShizukuReady() == true) {
          shizukuBridge.trimAllAppCaches().first
        } else {
          false
        }
      val memInfo = ActivityManager.MemoryInfo().also { activityManager.getMemoryInfo(it) }
      val availMb = memInfo.availMem / (1024L * 1024L)
      val cacheKb = (cacheCleanedBytes / 1024L).coerceAtLeast(0L)
      val androidRelease = Build.VERSION.RELEASE ?: "actual"

      if (shizukuTrimmed) {
        "Limpieza global completada ($cacheKb KB temporales propios liberados • $availMb MB de memoria libre en Android $androidRelease)."
      } else {
        "Limpieza rápida completada ($cacheKb KB temporales propios • $availMb MB de memoria libre en Android $androidRelease). Activa el modo avanzado para limpiar cachés de todas tus apps."
      }
    }

  suspend fun applySafeCpuGovernor(targetGovernor: String): Pair<Boolean, String> =
    withContext(Dispatchers.IO) {
      if (!SAFE_GOVERNOR_ALLOWLIST.contains(targetGovernor)) {
        return@withContext false to "Perfil '$targetGovernor' bloqueado por validación de seguridad."
      }
      val rootBackend = rootPowerBackend
      if (rootBackend != null && rootBackend.status.value.isPowerBuild && rootBackend.status.value.rootGranted) {
        return@withContext rootBackend.applyCpuGovernor(targetGovernor)
      }
      false to "Modo estándar seguro: Android administra automáticamente la energía del procesador."
    }

  fun setFlashlightState(enabled: Boolean): Boolean = actuators.setFlashlightState(enabled)

  suspend fun runFlashlightPattern(mode: FlashlightMode) = actuators.runFlashlightPattern(mode)

  suspend fun runSpeakerWaterEjection(durationSeconds: Int = 6): String =
    actuators.runSpeakerWaterEjection(durationSeconds)

  suspend fun runStereoSpeakerTest(): String = actuators.runStereoSpeakerTest()

  fun stopSpeakerWaterEjection() = actuators.stopSpeakerAudio()

  private fun isPackageInstalled(packageName: String): Boolean =
    try {
      context.packageManager.getPackageInfo(packageName, 0)
      true
    } catch (_: Exception) {
      false
    }

  private fun readAvailableCpuGovernors(): List<String> {
    val file = File("/sys/devices/system/cpu/cpu0/cpufreq/scaling_available_governors")
    if (!runCatching { file.canRead() }.getOrDefault(false)) return emptyList()
    return runCatching {
        file.readText().trim().split(WHITESPACE_REGEX).filter { it.isNotBlank() }
      }
      .getOrDefault(emptyList())
  }

  private fun readCurrentCpuGovernor(): String {
    val file = File("/sys/devices/system/cpu/cpu0/cpufreq/scaling_governor")
    if (!runCatching { file.canRead() }.getOrDefault(false)) return ""
    return runCatching { file.readText().trim() }.getOrDefault("")
  }

  private fun clearDirContentsSafely(dir: File?): Long {
    if (dir == null || !dir.exists()) return 0L
    var freed = 0L
    dir.listFiles()?.forEach { child ->
      freed +=
        if (child.isDirectory) {
          val sub = clearDirContentsSafely(child)
          runCatching { child.delete() }
          sub
        } else {
          val len = child.length()
          if (runCatching { child.delete() }.getOrDefault(false)) len else 0L
        }
    }
    return freed
  }

  companion object {
    const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
    private val WHITESPACE_REGEX = Regex("\\s+")
    val SAFE_GOVERNOR_ALLOWLIST = UadSafetyCatalog.SAFE_GOVERNOR_ALLOWLIST

    fun isPackageSafeToTrim(targetPkg: String, ownPkg: String): Boolean =
      UadSafetyCatalog.isPackageSafeToTrim(targetPkg, ownPkg)

    fun isLikelyBloatwareCandidate(targetPkg: String, isSystemApp: Boolean): Boolean =
      UadSafetyCatalog.isLikelyBloatwareCandidate(targetPkg, isSystemApp)

    fun buildSafeAdbDebloatCommands(targetPkg: String, ownPkg: String): AdbDebloatCommands? =
      UadSafetyCatalog.buildSafeAdbDebloatCommands(targetPkg, ownPkg)
  }
}
