package com.nexttools.app.data.governance

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.nexttools.app.domain.model.AdbDebloatCommands
import com.nexttools.app.domain.model.FlashlightMode
import com.nexttools.app.domain.model.GovernanceStatus
import com.nexttools.app.domain.model.GovernanceTier
import com.nexttools.app.domain.model.ManagedAppItem
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Coordinador de Gobernanza Adaptativa de 3 Niveles (Estándar / Shizuku / Root):
 * - Gestión de aplicaciones con escudo anti-bootloop [UadSafetyCatalog].
 * - Ejecución privilegiada con watchdog estricto y [Process.destroyForcibly] para cero procesos colgados.
 * - Actuadores físicos delegados a [HardwareActuatorController].
 */
class SystemGovernanceRepository(
  private val context: Context,
  private val actuators: HardwareActuatorController = HardwareActuatorController(context),
) {

  private val activityManager by lazy {
    context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
  }

  suspend fun detectGovernanceCapabilities(): GovernanceStatus =
    withContext(Dispatchers.IO) {
      ensureActive()
      val flashId = actuators.detectBackFlashCameraId()
      val shizukuInstalled = isPackageInstalled(SHIZUKU_PACKAGE)
      val rootGranted = probeSafeRootAccess()

      val tier =
        when {
          rootGranted -> GovernanceTier.NIVEL_3_ROOT
          shizukuInstalled -> GovernanceTier.NIVEL_2_SHIZUKU
          else -> GovernanceTier.NIVEL_1_ESTANDAR
        }

      GovernanceStatus(
        activeTier = tier,
        hasRootAccess = rootGranted,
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
          )
        )
      }

      items.sortedWith(
        compareBy<ManagedAppItem> { it.isSystemApp }
          .thenByDescending { it.isBloatwareCandidate }
          .thenByDescending { it.sizeMb }
      )
    }

  suspend fun stopAppAction(packageName: String, hasRoot: Boolean): Pair<Boolean, Intent?> =
    withContext(Dispatchers.IO) {
      if (!isPackageSafeToTrim(packageName, context.packageName)) return@withContext false to null
      if (hasRoot && executeWhitelistedRootCommand("am force-stop $packageName")) {
        return@withContext true to null
      }
      runCatching { activityManager.killBackgroundProcesses(packageName) }
      val intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
          data = Uri.parse("package:$packageName")
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
      false to intent
    }

  suspend fun freezeAppWithRoot(packageName: String, hasRoot: Boolean): Pair<Boolean, String> =
    withContext(Dispatchers.IO) {
      if (!isPackageSafeToTrim(packageName, context.packageName)) {
        return@withContext false to "Escudo anti-bootloop: paquete crítico del sistema protegido."
      }
      if (!hasRoot) {
        return@withContext false to "Sin Root activo: usa el comando ADB reversible o Ajustes."
      }
      val ok = executeWhitelistedRootCommand("pm disable-user --user 0 $packageName")
      if (ok) true to "Aplicación congelada de forma reversible ($packageName)."
      else false to "Android rechazó congelar este paquete."
    }

  suspend fun restoreAppWithRoot(packageName: String, hasRoot: Boolean): Pair<Boolean, String> =
    withContext(Dispatchers.IO) {
      if (!isPackageSafeToTrim(packageName, context.packageName)) {
        return@withContext false to "Paquete fuera de gestión segura."
      }
      if (!hasRoot) return@withContext false to "Requiere Root activo o comando ADB de restauración."
      val ok = executeWhitelistedRootCommand("pm enable $packageName")
      if (ok) true to "Aplicación restaurada correctamente ($packageName)."
      else false to "No fue posible reactivar el paquete."
    }

  fun createUninstallIntent(packageName: String): Intent? {
    if (!isPackageSafeToTrim(packageName, context.packageName)) return null
    return Intent(Intent.ACTION_DELETE).apply {
      data = Uri.parse("package:$packageName")
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
  }

  suspend fun runSafeSystemOptimization(hasRoot: Boolean): String =
    withContext(Dispatchers.IO) {
      val beforeMem = ActivityManager.MemoryInfo().also { activityManager.getMemoryInfo(it) }
      val beforeAvailMb = beforeMem.availMem / (1024L * 1024L)
      val cacheCleanedBytes = clearDirContentsSafely(context.cacheDir)

      val pm = context.packageManager
      val resolveList = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
      var notifiedApps = 0
      for (info in resolveList) {
        ensureActive()
        val pkg = info.activityInfo?.packageName ?: continue
        if (isPackageSafeToTrim(pkg, context.packageName)) {
          runCatching {
            activityManager.killBackgroundProcesses(pkg)
            notifiedApps++
          }
        }
      }

      if (hasRoot) {
        executeWhitelistedRootCommand("am kill-all && pm trim-caches 512M && sync && sm fstrim")
      }

      delay(150L)
      val afterMem = ActivityManager.MemoryInfo().also { activityManager.getMemoryInfo(it) }
      val deltaMb = (afterMem.availMem / (1024L * 1024L)) - beforeAvailMb
      val cacheKb = (cacheCleanedBytes / 1024L).coerceAtLeast(0L)
      val androidRelease = Build.VERSION.RELEASE ?: "actual"

      when {
        deltaMb >= 15L ->
          "Liberados +$deltaMb MB reales de RAM ($notifiedApps apps secundarias cerradas)."
        hasRoot ->
          "Cachés del sistema, trim-caches y fstrim ejecutados ($cacheKb KB temporales borrados)."
        else ->
          "Android $androidRelease gestiona apps en ZRAM sin Root ($cacheKb KB temporales limpiados). Usa el Limpiador SAF o el Gestor de Apps."
      }
    }

  suspend fun applySafeCpuGovernor(targetGovernor: String): Pair<Boolean, String> =
    withContext(Dispatchers.IO) {
      val allowed = readAvailableCpuGovernors()
      if (!SAFE_GOVERNOR_ALLOWLIST.contains(targetGovernor)) {
        return@withContext false to "Perfil '$targetGovernor' bloqueado por seguridad."
      }
      if (allowed.isNotEmpty() && !allowed.contains(targetGovernor)) {
        return@withContext false to "Tu kernel no soporta el perfil '$targetGovernor'."
      }
      val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
      val commands =
        (0 until cores).joinToString(" && ") { core ->
          "echo $targetGovernor > /sys/devices/system/cpu/cpu$core/cpufreq/scaling_governor"
        }
      if (executeWhitelistedRootCommand(commands)) {
        true to "Perfil del procesador cambiado a '$targetGovernor'."
      } else {
        false to "Requiere Root / KernelSU activo."
      }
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

  private fun probeSafeRootAccess(): Boolean {
    val hasBinary =
      listOf("/system/bin/su", "/system/xbin/su", "/sbin/su", "/debug_ramdisk/su").any {
        File(it).exists()
      }
    if (!hasBinary) return false
    var process: Process? = null
    return try {
      process = ProcessBuilder("su", "-c", "id").redirectErrorStream(true).start()
      if (!process.waitFor(1500, TimeUnit.MILLISECONDS)) {
        process.destroyForcibly()
        false
      } else {
        process.inputStream.bufferedReader().use { it.readText() }.contains("uid=0")
      }
    } catch (_: Exception) {
      process?.destroyForcibly()
      false
    }
  }

  private fun executeWhitelistedRootCommand(command: String): Boolean {
    var proc: Process? = null
    return try {
      proc = ProcessBuilder("su", "-c", command).redirectErrorStream(true).start()
      if (!proc.waitFor(4000, TimeUnit.MILLISECONDS)) {
        proc.destroyForcibly()
        false
      } else {
        proc.exitValue() == 0
      }
    } catch (_: Exception) {
      proc?.destroyForcibly()
      false
    }
  }

  private fun readAvailableCpuGovernors(): List<String> =
    try {
      File("/sys/devices/system/cpu/cpu0/cpufreq/scaling_available_governors")
        .readText()
        .trim()
        .split(WHITESPACE_REGEX)
        .filter { it.isNotBlank() }
    } catch (_: Exception) {
      emptyList()
    }

  private fun readCurrentCpuGovernor(): String =
    try {
      File("/sys/devices/system/cpu/cpu0/cpufreq/scaling_governor").readText().trim()
    } catch (_: Exception) {
      ""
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
