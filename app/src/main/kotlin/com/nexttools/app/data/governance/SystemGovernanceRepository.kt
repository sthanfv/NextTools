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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Coordinador de Gobernanza 100 % compatible con Google Play Store (solo APIs públicas del SDK):
 * - Gestión segura de aplicaciones con escudo anti-bootloop [UadSafetyCatalog].
 * - Generación educativa de comandos ADB reversibles bajo solicitud explícita del usuario (sin invocar binarios su).
 * - Limpieza honesta de caché temporal propia sin promesas falsas ni task-killers obsoletos.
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

      val tier =
        if (shizukuInstalled) GovernanceTier.NIVEL_2_SHIZUKU else GovernanceTier.NIVEL_1_ESTANDAR

      GovernanceStatus(
        activeTier = tier,
        hasRootAccess = false,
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

  suspend fun stopAppAction(packageName: String, @Suppress("UNUSED_PARAMETER") hasRoot: Boolean): Pair<Boolean, Intent?> =
    withContext(Dispatchers.IO) {
      if (!isPackageSafeToTrim(packageName, context.packageName)) return@withContext false to null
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
      false to "Modo seguro Play Store: usa el botón ADB para copiar el comando reversible de desactivación."
    }

  fun createUninstallIntent(packageName: String): Intent? {
    if (!isPackageSafeToTrim(packageName, context.packageName)) return null
    return Intent(Intent.ACTION_DELETE).apply {
      data = Uri.parse("package:$packageName")
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
  }

  /**
   * Ejecuta limpieza rápida y transparente de archivos temporales internos sin usar task-killers engañosos.
   */
  suspend fun runSafeSystemOptimization(@Suppress("UNUSED_PARAMETER") hasRoot: Boolean): String =
    withContext(Dispatchers.IO) {
      ensureActive()
      val cacheCleanedBytes =
        clearDirContentsSafely(context.cacheDir) + clearDirContentsSafely(context.externalCacheDir)
      val memInfo = ActivityManager.MemoryInfo().also { activityManager.getMemoryInfo(it) }
      val availMb = memInfo.availMem / (1024L * 1024L)
      val cacheKb = (cacheCleanedBytes / 1024L).coerceAtLeast(0L)
      val androidRelease = Build.VERSION.RELEASE ?: "actual"

      "Limpieza rápida completada ($cacheKb KB temporales propios depurados • $availMb MB RAM libre en Android $androidRelease). Usa el Limpiador SAF para liberar archivos pesados y duplicados."
    }

  suspend fun applySafeCpuGovernor(targetGovernor: String): Pair<Boolean, String> =
    withContext(Dispatchers.IO) {
      if (!SAFE_GOVERNOR_ALLOWLIST.contains(targetGovernor)) {
        return@withContext false to "Perfil '$targetGovernor' bloqueado por validación de seguridad."
      }
      val active = readCurrentCpuGovernor().ifBlank { "automático del kernel" }
      false to "Modo estándar seguro: Android administra el gobernador ($active) sin escritura directa en kernel."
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
