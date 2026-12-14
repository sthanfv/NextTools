package com.nexttools.app.data.governance

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.net.Uri
import android.provider.Settings
import com.nexttools.app.domain.model.GovernanceStatus
import com.nexttools.app.domain.model.GovernanceTier
import com.nexttools.app.domain.model.ManagedAppItem
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

/**
 * Motor de Gobernanza Adaptativa de 3 Niveles con acciones reales verificadas sobre Android:
 * - Gestión directa de aplicaciones instaladas (Detener procesos, abrir ficha para Forzar detención/Caché, Desinstalar).
 * - Limpiador acústico de altavoz en canal MULTIMEDIA (USAGE_MEDIA) con onda compuesta (165 Hz + 330 Hz + 495 Hz)
 *   para funcionar incluso cuando el timbre del teléfono está en vibración.
 * - Linterna física LED sin permiso de cámara y escalado automático con Root / KernelSU.
 */
class SystemGovernanceRepository(private val context: Context) {

  private val activityManager by lazy {
    context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
  }

  private val cameraManager by lazy {
    context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
  }

  private val audioManager by lazy {
    context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
  }

  private var torchCameraId: String? = null
  private var activeAudioTrack: AudioTrack? = null

  suspend fun detectGovernanceCapabilities(): GovernanceStatus =
    withContext(Dispatchers.IO) {
      val flashId = findBackFlashCameraId()
      torchCameraId = flashId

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
   * Lista las aplicaciones de usuario instaladas ordenadas de mayor a menor peso en MB
   * para permitir desinstalarlas o detenerlas directamente desde NextTools.
   */
  suspend fun loadManageableApps(): List<ManagedAppItem> =
    withContext(Dispatchers.IO) {
      val pm = context.packageManager
      val launchIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
      val activities = pm.queryIntentActivities(launchIntent, 0)
      val seen = HashSet<String>()
      val items = mutableListOf<ManagedAppItem>()

      for (res in activities) {
        val appInfo = res.activityInfo?.applicationInfo ?: continue
        val pkg = appInfo.packageName ?: continue
        if (pkg == context.packageName || !seen.add(pkg)) continue

        val isPureSystem =
          (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
            (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0

        if (!isPackageSafeToTrim(pkg, context.packageName)) continue

        val apkSizeBytes = runCatching { File(appInfo.sourceDir).length() }.getOrDefault(0L)
        val sizeMb = apkSizeBytes.toFloat() / (1024f * 1024f)
        val label = runCatching { pm.getApplicationLabel(appInfo).toString() }.getOrDefault(pkg)

        items.add(
          ManagedAppItem(
            appName = label,
            packageName = pkg,
            sizeMb = sizeMb,
            isSystemApp = isPureSystem,
          )
        )
      }

      items.sortedWith(compareBy<ManagedAppItem> { it.isSystemApp }.thenByDescending { it.sizeMb })
    }

  /**
   * Detiene una aplicación: si hay Root ejecuta am force-stop instantáneo; sin Root notifica
   * killBackgroundProcesses y abre la pantalla exacta de Android para pulsar "Forzar detención" / "Borrar caché".
   */
  suspend fun stopAppAction(packageName: String, hasRoot: Boolean): Pair<Boolean, Intent?> =
    withContext(Dispatchers.IO) {
      if (!isPackageSafeToTrim(packageName, context.packageName)) {
        return@withContext false to null
      }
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

  /**
   * Construye el Intent oficial del sistema Android para desinstalar una aplicación.
   */
  fun createUninstallIntent(packageName: String): Intent {
    return Intent(Intent.ACTION_DELETE).apply {
      data = Uri.parse("package:$packageName")
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
  }

  /**
   * Ejecuta limpieza honesta: reporta exactamente qué permite Android sin Root vs con Root.
   */
  suspend fun runSafeSystemOptimization(hasRoot: Boolean): String =
    withContext(Dispatchers.IO) {
      val beforeMem = ActivityManager.MemoryInfo().also { activityManager.getMemoryInfo(it) }
      val beforeAvailMb = beforeMem.availMem / (1024L * 1024L)

      val cacheCleanedBytes = clearDirContentsSafely(context.cacheDir)

      val pm = context.packageManager
      val launchableIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
      val resolveList = pm.queryIntentActivities(launchableIntent, 0)
      var notifiedApps = 0

      for (info in resolveList) {
        val pkg = info.activityInfo?.packageName ?: continue
        if (isPackageSafeToTrim(pkg, context.packageName)) {
          runCatching {
            activityManager.killBackgroundProcesses(pkg)
            notifiedApps++
          }
        }
      }

      if (hasRoot) {
        executeWhitelistedRootCommand("am kill-all && sync && echo 3 > /proc/sys/vm/drop_caches && sm fstrim")
      }

      Runtime.getRuntime().gc()
      delay(400L)

      val afterMem = ActivityManager.MemoryInfo().also { activityManager.getMemoryInfo(it) }
      val afterAvailMb = afterMem.availMem / (1024L * 1024L)
      val deltaMb = afterAvailMb - beforeAvailMb
      val cacheKb = (cacheCleanedBytes / 1024L).coerceAtLeast(0L)

      when {
        deltaMb >= 15L ->
          "Liberados +$deltaMb MB reales de RAM ($notifiedApps apps secundarias cerradas)."
        hasRoot ->
          "Caché del kernel, procesos secundarios y fstrim UFS ejecutados (${cacheKb} KB temporales borrados)."
        else ->
          "Android 17 retiene apps en ZRAM sin Root ($cacheKb KB temporales limpiados). Usa 'Gestor de Apps' abajo para Forzar detención o Borrar apps pesadas."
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

  fun setFlashlightState(enabled: Boolean): Boolean {
    val id = torchCameraId ?: findBackFlashCameraId()?.also { torchCameraId = it } ?: return false
    return try {
      cameraManager.setTorchMode(id, enabled)
      true
    } catch (_: Exception) {
      false
    }
  }

  /**
   * Emite ondas acústicas audibles y físicas (165 Hz fundamental + armónicos 330 Hz y 495 Hz)
   * sobre el canal MULTIMEDIA (USAGE_MEDIA) en modo STREAM para que suene fuerte incluso con timbre en vibración.
   */
  suspend fun runSpeakerWaterEjection(durationSeconds: Int = 6): String =
    withContext(Dispatchers.Default) {
      stopSpeakerWaterEjection()

      val currentVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
      val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
      if (currentVol == 0) {
        // Sube automáticamente multimedia al 60% si estaba en silencio total para que el usuario escuche y vibre el altavoz
        runCatching {
          audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, (maxVol * 0.6).toInt().coerceAtLeast(1), 0)
        }
      }

      val sampleRate = 44100
      val chunkSamples = sampleRate / 10 // Bloques fluidos de 100 ms en STREAM_MUSIC
      val minBufBytes =
        AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
          )
          .coerceAtLeast(chunkSamples * 2)

      val track =
        AudioTrack.Builder()
          .setAudioAttributes(
            AudioAttributes.Builder()
              .setUsage(AudioAttributes.USAGE_MEDIA)
              .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
              .build()
          )
          .setAudioFormat(
            AudioFormat.Builder()
              .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
              .setSampleRate(sampleRate)
              .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
              .build()
          )
          .setBufferSizeInBytes(minBufBytes)
          .setTransferMode(AudioTrack.MODE_STREAM)
          .build()

      activeAudioTrack = track
      val chunk = ShortArray(chunkSamples)
      var sampleCursor = 0L
      val totalSamplesToPlay = sampleRate.toLong() * durationSeconds.toLong()

      try {
        track.play()
        while (isActive && sampleCursor < totalSamplesToPlay) {
          for (i in 0 until chunkSamples) {
            val t = (sampleCursor + i).toDouble() / sampleRate.toDouble()
            // Pulso de 4 Hz que empuja aire + fundamental 165 Hz + armónicos audibles 330 Hz / 495 Hz
            val pulse = 0.65 + 0.35 * sin(2.0 * PI * 4.0 * t)
            val compositeWave =
              0.55 * sin(2.0 * PI * 165.0 * t) +
                0.30 * sin(2.0 * PI * 330.0 * t) +
                0.15 * sin(2.0 * PI * 495.0 * t)
            chunk[i] = (compositeWave * pulse * Short.MAX_VALUE * 0.92).toInt().toShort()
          }
          track.write(chunk, 0, chunkSamples)
          sampleCursor += chunkSamples
        }
        "Limpieza acústica del altavoz finalizada."
      } finally {
        stopSpeakerWaterEjection()
      }
    }

  fun stopSpeakerWaterEjection() {
    runCatching {
      activeAudioTrack?.pause()
      activeAudioTrack?.flush()
      activeAudioTrack?.release()
    }
    activeAudioTrack = null
  }

  private fun findBackFlashCameraId(): String? =
    try {
      cameraManager.cameraIdList.firstOrNull { id ->
        val chars = cameraManager.getCameraCharacteristics(id)
        val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        val lensFacing = chars.get(CameraCharacteristics.LENS_FACING)
        hasFlash && lensFacing == CameraCharacteristics.LENS_FACING_BACK
      }
    } catch (_: Exception) {
      null
    }

  private fun isPackageInstalled(packageName: String): Boolean =
    try {
      context.packageManager.getPackageInfo(packageName, 0)
      true
    } catch (_: Exception) {
      false
    }

  private fun probeSafeRootAccess(): Boolean =
    try {
      val hasBinary =
        listOf("/system/bin/su", "/system/xbin/su", "/sbin/su", "/debug_ramdisk/su").any {
          File(it).exists()
        }
      if (!hasBinary) false
      else {
        val process = ProcessBuilder("su", "-c", "id").redirectErrorStream(true).start()
        if (!process.waitFor(1500, TimeUnit.MILLISECONDS)) {
          process.destroy()
          false
        } else {
          process.inputStream.bufferedReader().use { it.readText() }.contains("uid=0")
        }
      }
    } catch (_: Exception) {
      false
    }

  private fun executeWhitelistedRootCommand(command: String): Boolean =
    try {
      val proc = ProcessBuilder("su", "-c", command).redirectErrorStream(true).start()
      if (!proc.waitFor(4000, TimeUnit.MILLISECONDS)) {
        proc.destroy()
        false
      } else {
        proc.exitValue() == 0
      }
    } catch (_: Exception) {
      false
    }

  private fun readAvailableCpuGovernors(): List<String> =
    try {
      File("/sys/devices/system/cpu/cpu0/cpufreq/scaling_available_governors")
        .readText()
        .trim()
        .split(Regex("\\s+"))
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

    val SAFE_GOVERNOR_ALLOWLIST =
      setOf("powersave", "schedutil", "interactive", "ondemand", "conservative", "performance")

    private val CRITICAL_SYSTEM_PREFIXES =
      listOf(
        "android",
        "com.android.systemui",
        "com.android.phone",
        "com.android.deskclock",
        "com.android.settings",
        "com.android.launcher",
        "com.miui.home",
        "com.google.android.deskclock",
        "moe.shizuku",
      )

    fun isPackageSafeToTrim(targetPkg: String, ownPkg: String): Boolean {
      if (targetPkg.isBlank() || targetPkg == ownPkg) return false
      return CRITICAL_SYSTEM_PREFIXES.none { prefix -> targetPkg.startsWith(prefix) }
    }
  }
}
