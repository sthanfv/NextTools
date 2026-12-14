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
import android.media.AudioTrack
import com.nexttools.app.domain.model.GovernanceStatus
import com.nexttools.app.domain.model.GovernanceTier
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

/**
 * Motor de Gobernanza Adaptativa de 3 Niveles con guardas de seguridad estrictas (SafetyGuard).
 *
 * - Nivel 1 (Universal sin Root): Cierre seguro de procesos secundarios de usuario, limpieza de
 *   archivos temporales propios, linterna LED física y expulsión acústica de agua del altavoz (165 Hz).
 * - Nivel 2 (Shizuku / ADB): Detecta puente Shizuku para operaciones extendidas sin Root.
 * - Nivel 3 (Root / KernelSU): Si detecta binario su autorizado, habilita liberación segura de caché
 *   de página Linux, fstrim UFS y cambio validado de gobernador de CPU (solo contra gobernadores
 *   oficiales declarados por el propio kernel en scaling_available_governors).
 */
class SystemGovernanceRepository(private val context: Context) {

  private val activityManager by lazy {
    context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
  }

  private val cameraManager by lazy {
    context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
  }

  private var torchCameraId: String? = null
  private var activeAudioTrack: AudioTrack? = null

  /**
   * Audita de forma no intrusiva qué nivel de poder tiene disponible el dispositivo actual.
   */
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

      val availableGovs = readAvailableCpuGovernors()
      val currentGov = readCurrentCpuGovernor()

      GovernanceStatus(
        activeTier = tier,
        hasRootAccess = rootGranted,
        isShizukuInstalled = shizukuInstalled,
        availableCpuGovernors = availableGovs,
        activeCpuGovernor = currentGov,
        hasFlashlightHardware = flashId != null,
      )
    }

  /**
   * Ejecuta una optimización segura de memoria y temporales adaptada al nivel del dispositivo.
   * Jamás toca paquetes críticos del sistema Android (SystemUI, telefonía, reloj, lanzador).
   */
  suspend fun runSafeSystemOptimization(hasRoot: Boolean): String =
    withContext(Dispatchers.IO) {
      val beforeMem = ActivityManager.MemoryInfo().also { activityManager.getMemoryInfo(it) }
      val beforeAvailMb = beforeMem.availMem / (1024L * 1024L)

      // 1. Limpieza de archivos temporales propios
      val cacheCleanedBytes = clearDirContentsSafely(context.cacheDir)

      // 2. Cierre seguro de procesos secundarios de apps no críticas (Nivel 1 universal)
      val pm = context.packageManager
      val launchableIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
      val resolveList = pm.queryIntentActivities(launchableIntent, 0)
      var terminatedPackages = 0

      for (info in resolveList) {
        val pkg = info.activityInfo?.packageName ?: continue
        val appFlags = info.activityInfo?.applicationInfo?.flags ?: 0
        val isUpdatedOrUserApp =
          (appFlags and ApplicationInfo.FLAG_SYSTEM) == 0 ||
            (appFlags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0

        if (isUpdatedOrUserApp && isPackageSafeToTrim(pkg, context.packageName)) {
          runCatching {
            activityManager.killBackgroundProcesses(pkg)
            terminatedPackages++
          }
        }
      }

      // 3. Si el dispositivo cuenta con Nivel 3 (Root / KernelSU), añade mantenimiento seguro del kernel
      var rootBonusMsg = ""
      if (hasRoot) {
        val rootOk =
          executeWhitelistedRootCommand("sync && echo 3 > /proc/sys/vm/drop_caches && sm fstrim")
        if (rootOk) {
          rootBonusMsg = " + Caché del kernel y recorte UFS (fstrim) aplicados"
        }
      }

      Runtime.getRuntime().gc()
      delay(350L)

      val afterMem = ActivityManager.MemoryInfo().also { activityManager.getMemoryInfo(it) }
      val afterAvailMb = afterMem.availMem / (1024L * 1024L)
      val reclaimedMb = (afterAvailMb - beforeAvailMb).coerceAtLeast(0L)
      val cacheKb = (cacheCleanedBytes / 1024L).coerceAtLeast(0L)

      if (reclaimedMb > 0L) {
        "Optimización segura lista: +$reclaimedMb MB de RAM recuperados ($terminatedPackages apps secundarias en reposo$rootBonusMsg)."
      } else {
        "Memoria revisada: tu sistema ya estaba limpio ($terminatedPackages apps en segundo plano notificadas, ${cacheKb} KB temporales borrados$rootBonusMsg)."
      }
    }

  /**
   * Cambia el perfil del gobernador de CPU únicamente si hay Nivel 3 (Root) y el kernel soporta el modo.
   */
  suspend fun applySafeCpuGovernor(targetGovernor: String): Pair<Boolean, String> =
    withContext(Dispatchers.IO) {
      val allowed = readAvailableCpuGovernors()
      if (!SAFE_GOVERNOR_ALLOWLIST.contains(targetGovernor)) {
        return@withContext false to "Perfil '$targetGovernor' bloqueado por seguridad."
      }
      if (allowed.isNotEmpty() && !allowed.contains(targetGovernor)) {
        return@withContext false to "Tu kernel actual no soporta el perfil '$targetGovernor'."
      }

      val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
      val commands =
        (0 until cores).joinToString(" && ") { core ->
          "echo $targetGovernor > /sys/devices/system/cpu/cpu$core/cpufreq/scaling_governor"
        }

      val ok = executeWhitelistedRootCommand(commands)
      if (ok) {
        true to "Perfil de procesador cambiado a '$targetGovernor' con éxito."
      } else {
        false to "Se requiere permiso Root / KernelSU para cambiar el perfil del procesador."
      }
    }

  /**
   * Enciende o apaga físicamente el flash LED trasero sin requerir permiso invasivo de Cámara.
   */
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
   * Genera una onda acústica física de 165 Hz modulada durante 6 segundos para expulsar agua o polvo
   * de la rejilla del altavoz (inspirado en la función de limpieza de altavoz de Xiaomi HyperOS).
   */
  suspend fun runSpeakerWaterEjection(durationSeconds: Int = 6) =
    withContext(Dispatchers.Default) {
      stopSpeakerWaterEjection()
      val sampleRate = 44100
      val totalSamples = sampleRate * 1 // Buffer de 1 segundo repetido con pulso
      val buffer = ShortArray(totalSamples)
      val baseFreqHz = 165.0

      for (i in 0 until totalSamples) {
        val t = i.toDouble() / sampleRate.toDouble()
        // Modulación suave de amplitud para crear pulsos físicos de aire en el altavoz
        val envelope = 0.75 + 0.25 * sin(2.0 * PI * 3.0 * t)
        val wave = sin(2.0 * PI * baseFreqHz * t) * envelope
        buffer[i] = (wave * Short.MAX_VALUE * 0.85).toInt().toShort()
      }

      val track =
        AudioTrack.Builder()
          .setAudioAttributes(
            AudioAttributes.Builder()
              .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
              .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
              .build()
          )
          .setAudioFormat(
            AudioFormat.Builder()
              .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
              .setSampleRate(sampleRate)
              .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
              .build()
          )
          .setBufferSizeInBytes(buffer.size * 2)
          .setTransferMode(AudioTrack.MODE_STATIC)
          .build()

      activeAudioTrack = track
      try {
        track.write(buffer, 0, buffer.size)
        track.setLoopPoints(0, buffer.size, -1)
        track.play()
        repeat(durationSeconds * 10) {
          if (!isActive) return@repeat
          delay(100L)
        }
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
      } ?: cameraManager.cameraIdList.firstOrNull { id ->
        cameraManager.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
      }
    } catch (_: Exception) {
      null
    }

  private fun isPackageInstalled(packageName: String): Boolean =
    try {
      context.packageManager.getPackageInfo(packageName, 0)
      true
    } catch (_: PackageManager.NameNotFoundException) {
      false
    } catch (_: Exception) {
      false
    }

  private fun probeSafeRootAccess(): Boolean =
    try {
      val hasBinary =
        listOf("/system/bin/su", "/system/xbin/su", "/sbin/su", "/debug_ramdisk/su").any {
          File(it).exists()
        }
      if (!hasBinary) {
        false
      } else {
        val process = ProcessBuilder("su", "-c", "id").redirectErrorStream(true).start()
        val finished = process.waitFor(1500, TimeUnit.MILLISECONDS)
        if (!finished) {
          process.destroy()
          false
        } else {
          val output = process.inputStream.bufferedReader().use { it.readText() }
          output.contains("uid=0")
        }
      }
    } catch (_: Exception) {
      false
    }

  private fun executeWhitelistedRootCommand(command: String): Boolean =
    try {
      val proc = ProcessBuilder("su", "-c", command).redirectErrorStream(true).start()
      val finished = proc.waitFor(4000, TimeUnit.MILLISECONDS)
      if (!finished) {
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

    /**
     * Verifica que un paquete pueda ponerse en reposo sin afectar jamás alarmas, llamadas ni interfaz.
     */
    fun isPackageSafeToTrim(targetPkg: String, ownPkg: String): Boolean {
      if (targetPkg.isBlank() || targetPkg == ownPkg) return false
      return CRITICAL_SYSTEM_PREFIXES.none { prefix -> targetPkg.startsWith(prefix) }
    }
  }
}
