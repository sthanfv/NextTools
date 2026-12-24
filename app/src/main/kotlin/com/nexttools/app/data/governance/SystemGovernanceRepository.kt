package com.nexttools.app.data.governance

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.StatFs
import android.provider.Settings
import androidx.core.net.toUri
import com.nexttools.app.core.privilege.PrivilegeCommandPolicy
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
      val rootStatus = rootPowerBackend?.status?.value
      val rootActive = rootStatus?.isPowerBuild == true && rootStatus.rootGranted
      val privilege = shizukuBridge?.refreshState(rootGranted = rootActive)
      val shizukuInstalled = privilege?.shizukuInstalled ?: isPackageInstalled(SHIZUKU_PACKAGE)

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
   * Lista aplicaciones instaladas, preinstaladas y desactivadas (para poder reactivarlas en 1 toque),
   * ordenadas por categoría y peso.
   */
  suspend fun loadManageableApps(): List<ManagedAppItem> =
    withContext(Dispatchers.IO) {
      val pm = context.packageManager
      val launchIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
      val activities = pm.queryIntentActivities(launchIntent, PackageManager.MATCH_DISABLED_COMPONENTS)
      val seen = HashSet<String>()
      val items = mutableListOf<ManagedAppItem>()

      fun appendAppInfo(appInfo: ApplicationInfo) {
        val pkg = appInfo.packageName ?: return
        if (pkg == context.packageName || !seen.add(pkg)) return
        if (!isPackageSafeToTrim(pkg, context.packageName)) return
        val isPureSystem =
          (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
            (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0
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

      for (res in activities) {
        ensureActive()
        res.activityInfo?.applicationInfo?.let(::appendAppInfo)
      }

      // Incluye apps pausadas/desactivadas visibles por <queries> (sin QUERY_ALL_PACKAGES)
      @android.annotation.SuppressLint("QueryPermissionsNeeded") val extraApps =
        runCatching { pm.getInstalledApplications(PackageManager.MATCH_DISABLED_COMPONENTS) }
          .getOrDefault(emptyList())
          .filter { appInfo ->
            val isPureSystem =
              (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
                (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0
            !appInfo.enabled || isLikelyBloatwareCandidate(appInfo.packageName, isPureSystem)
          }
      for (appInfo in extraApps) {
        ensureActive()
        appendAppInfo(appInfo)
      }

      items.sortedWith(
        compareBy<ManagedAppItem> { it.isSystemApp }
          .thenByDescending { it.isDisabled }
          .thenByDescending { it.isBloatwareCandidate }
          .thenByDescending { it.sizeMb },
      )
    }

  suspend fun stopAppAction(packageName: String): Pair<Boolean, Intent?> =
    withContext(Dispatchers.IO) {
      if (!isPackageSafeToTrim(packageName, context.packageName)) return@withContext false to null
      if (shizukuBridge?.isShizukuReady() == true) {
        val (stopped, _) = shizukuBridge.forceStopPackage(packageName)
        if (stopped) return@withContext true to null
      }
      val rootBackend = activeRootBackend()
      if (rootBackend != null) {
        val (stopped, _) =
          rootBackend.executeGovernanceCommand(arrayOf("am", "force-stop", packageName))
        if (stopped) return@withContext true to null
      }
      val intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
          data = "package:$packageName".toUri()
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
      false to intent
    }

  suspend fun freezeAppWithRoot(packageName: String): Pair<Boolean, String> =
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
      val rootBackend = activeRootBackend()
      if (rootBackend != null) {
        val (ok, detail) =
          rootBackend.executeGovernanceCommand(
            arrayOf("pm", "disable-user", "--user", "0", packageName),
          )
        return@withContext if (ok) {
          true to "App $packageName pausada con acceso Root (reversible en 1 toque)."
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
      if (shizukuBridge?.isShizukuReady() == true) {
        return@withContext shizukuBridge.restorePackage(packageName)
      }
      val rootBackend = activeRootBackend()
      if (rootBackend != null) {
        val installRes =
          rootBackend.executeGovernanceCommand(
            arrayOf("cmd", "package", "install-existing", packageName),
          )
        val enableRes = rootBackend.executeGovernanceCommand(arrayOf("pm", "enable", packageName))
        return@withContext if (installRes.first || enableRes.first) {
          true to "Aplicación restaurada y activada correctamente."
        } else {
          false to enableRes.second
        }
      }
      false to "El modo avanzado no está disponible."
    }

  suspend fun setAppBackgroundRestriction(packageName: String, restrict: Boolean): Pair<Boolean, String> =
    withContext(Dispatchers.IO) {
      if (!isPackageSafeToTrim(packageName, context.packageName)) {
        return@withContext false to "Escudo de protección: app esencial del sistema bloqueada."
      }
      if (shizukuBridge?.isShizukuReady() == true) {
        val (bgOk, bgDetail) = shizukuBridge.setBackgroundRestricted(packageName, restrict)
        val (anyOk, anyDetail) =
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val anyMode = if (restrict) "deny" else "allow"
            shizukuBridge.executeSafe(arrayOf("cmd", "appops", "set", packageName, "RUN_ANY_IN_BACKGROUND", anyMode))
          } else {
            false to ""
          }
        return@withContext resolveBackgroundRestrictionResult(
          sdkInt = Build.VERSION.SDK_INT,
          packageName = packageName,
          restrict = restrict,
          runInBgOk = bgOk,
          runInBgDetail = bgDetail,
          runAnyInBgOk = anyOk,
          runAnyInBgDetail = anyDetail,
        )
      }
      val rootBackend = activeRootBackend()
      if (rootBackend != null) {
        val mode = if (restrict) "ignore" else "allow"
        val (bgOk, bgDetail) =
          rootBackend.executeGovernanceCommand(
            arrayOf("cmd", "appops", "set", packageName, "RUN_IN_BACKGROUND", mode),
          )
        val (anyOk, anyDetail) =
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val anyMode = if (restrict) "deny" else "allow"
            rootBackend.executeGovernanceCommand(
              arrayOf("cmd", "appops", "set", packageName, "RUN_ANY_IN_BACKGROUND", anyMode),
            )
          } else {
            false to ""
          }
        return@withContext resolveBackgroundRestrictionResult(
          sdkInt = Build.VERSION.SDK_INT,
          packageName = packageName,
          restrict = restrict,
          runInBgOk = bgOk,
          runInBgDetail = bgDetail,
          runAnyInBgOk = anyOk,
          runAnyInBgDetail = anyDetail,
        )
      }
      false to "Activa el modo avanzado para limitar apps en segundo plano."
    }

  /**
   * Restringe en lote un conjunto ya confirmado de apps de usuario (tope duro 8, revalidado en frontera).
   */
  suspend fun restrictBackgroundBatch(
    plan: com.nexttools.app.data.security.SafeBatchRestrictionPlan,
  ): com.nexttools.app.data.security.BatchRestrictionOutcome =
    withContext(Dispatchers.IO) {
      com.nexttools.app.data.security.AutostartBatchRestrictionPolicy.executeSafeBatch(
        plan = plan,
        ownPackage = context.packageName,
        restrictAction = { pkg -> setAppBackgroundRestriction(pkg, restrict = true) },
      )
    }

  /**
   * Abre la ficha de solo lectura "Información de la aplicación" de Android (segura incluso para apps de sistema).
   */
  fun createAppDetailsIntent(packageName: String): Intent? {
    if (!PrivilegeCommandPolicy.isValidPackageSyntax(packageName)) return null
    return Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
      data = "package:$packageName".toUri()
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
  }

  fun createUninstallIntent(packageName: String): Intent? {
    if (!isPackageSafeToTrim(packageName, context.packageName)) return null
    return Intent(Intent.ACTION_DELETE).apply {
      data = "package:$packageName".toUri()
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
  }

  /**
   * Ejecuta limpieza rápida: depura temporales propios y, si Shizuku o Root están autorizados,
   * ejecuta `pm trim-caches 4096G` para liberar cachés globales de aplicaciones en Android.
   */
  suspend fun runSafeSystemOptimization(): String =
    withContext(Dispatchers.IO) {
      ensureActive()
      val cacheCleanedBytes =
        clearDirContentsSafely(context.cacheDir) + clearDirContentsSafely(context.externalCacheDir)
      val rootBackend = activeRootBackend()
      val shizukuReady = shizukuBridge?.isShizukuReady() == true
      val globalTrimAttempted = shizukuReady || rootBackend != null
      val storageBefore = readAvailableDataBytes()
      val globalTrimmed =
        when {
          shizukuReady -> shizukuBridge.trimAllAppCaches().first
          rootBackend != null ->
            rootBackend.executeGovernanceCommand(arrayOf("pm", "trim-caches", "4096G")).first
          else -> false
        }
      val storageAfter = readAvailableDataBytes()
      val storageDeltaBytes = (storageAfter - storageBefore).coerceAtLeast(0L)
      val memInfo = ActivityManager.MemoryInfo().also { activityManager.getMemoryInfo(it) }
      val availMb = memInfo.availMem / (1024L * 1024L)
      val androidRelease = Build.VERSION.RELEASE ?: "actual"

      formatSystemOptimizationSummary(
        ownCacheBytes = cacheCleanedBytes,
        storageDeltaBytes = storageDeltaBytes,
        globalTrimAttempted = globalTrimAttempted,
        globalTrimSucceeded = globalTrimmed,
        availRamMb = availMb,
        androidRelease = androidRelease,
      )
    }

  suspend fun applySafeCpuGovernor(targetGovernor: String): Pair<Boolean, String> =
    withContext(Dispatchers.IO) {
      if (!SAFE_GOVERNOR_ALLOWLIST.contains(targetGovernor)) {
        return@withContext false to "Perfil '$targetGovernor' bloqueado por validación de seguridad."
      }
      val rootBackend = activeRootBackend()
      if (rootBackend != null) {
        return@withContext rootBackend.applyCpuGovernor(targetGovernor)
      }
      false to "Modo estándar seguro: Android administra automáticamente la energía del procesador."
    }

  fun setFlashlightState(enabled: Boolean): Boolean = actuators.setFlashlightState(enabled)

  suspend fun runFlashlightPattern(mode: FlashlightMode): String? = actuators.runFlashlightPattern(mode)

  suspend fun runSpeakerWaterEjection(durationSeconds: Int = 6): String =
    actuators.runSpeakerWaterEjection(durationSeconds)

  suspend fun runStereoSpeakerTest(): String = actuators.runStereoSpeakerTest()

  suspend fun runEarpieceCallTest(): String = actuators.runEarpieceCallTest()

  fun runVibrationTest(): Pair<Boolean?, String> = actuators.runVibrationTest()

  fun stopSpeakerWaterEjection() = actuators.stopSpeakerAudio()

  private fun activeRootBackend(): RootPowerBackend? {
    val backend = rootPowerBackend ?: return null
    val status = backend.status.value
    return if (status.isPowerBuild && status.rootGranted) backend else null
  }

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

  private fun readAvailableDataBytes(): Long =
    runCatching { StatFs(context.dataDir.absolutePath).availableBytes }.getOrDefault(0L)

  companion object {
    const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
    private val WHITESPACE_REGEX = Regex("\\s+")
    val SAFE_GOVERNOR_ALLOWLIST = UadSafetyCatalog.SAFE_GOVERNOR_ALLOWLIST

    @Suppress("LongParameterList")
    fun resolveBackgroundRestrictionResult(
      sdkInt: Int,
      packageName: String,
      restrict: Boolean,
      runInBgOk: Boolean,
      runInBgDetail: String,
      runAnyInBgOk: Boolean,
      runAnyInBgDetail: String,
    ): Pair<Boolean, String> =
      UadSafetyCatalog.resolveBackgroundRestrictionResult(
        sdkInt, packageName, restrict, runInBgOk, runInBgDetail, runAnyInBgOk, runAnyInBgDetail,
      )

    @Suppress("LongParameterList")
    fun formatSystemOptimizationSummary(
      ownCacheBytes: Long,
      storageDeltaBytes: Long,
      globalTrimAttempted: Boolean,
      globalTrimSucceeded: Boolean,
      availRamMb: Long,
      androidRelease: String,
    ): String =
      UadSafetyCatalog.formatSystemOptimizationSummary(
        ownCacheBytes, storageDeltaBytes, globalTrimAttempted, globalTrimSucceeded, availRamMb, androidRelease,
      )

    fun isPackageSafeToTrim(targetPkg: String, ownPkg: String): Boolean =
      UadSafetyCatalog.isPackageSafeToTrim(targetPkg, ownPkg)

    fun isLikelyBloatwareCandidate(targetPkg: String, isSystemApp: Boolean): Boolean =
      UadSafetyCatalog.isLikelyBloatwareCandidate(targetPkg, isSystemApp)

    fun buildSafeAdbDebloatCommands(targetPkg: String, ownPkg: String): AdbDebloatCommands? =
      UadSafetyCatalog.buildSafeAdbDebloatCommands(targetPkg, ownPkg)
  }
}
