package com.nexttools.app.data.hardware

import android.app.KeyguardManager
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorManager
import android.hardware.usb.UsbManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES20
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.os.StatFs
import android.os.storage.StorageManager
import com.nexttools.app.core.execution.ResourceBudget
import com.nexttools.app.domain.model.AudioUsbPeripheralSummary
import com.nexttools.app.domain.model.ExtendedDeviceTelemetrySnapshot
import com.nexttools.app.domain.model.GpuCapabilitiesInfo
import com.nexttools.app.domain.model.StorageSpeedResult
import com.nexttools.app.domain.model.StorageVolumeInfo
import com.nexttools.app.domain.model.SystemSecurityHardwareInfo
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Repositorio Nivel 1 (100 % APIs públicas del SDK Android, sin Root ni Shizuku):
 * consulta capacidades reales de GPU (OpenGL ES / EGL + Vulkan), volúmenes de almacenamiento,
 * periféricos de audio/USB/Bluetooth, matriz de seguridad física y pronóstico térmico.
 */
class ExtendedDeviceTelemetryRepository(
  private val context: Context,
  private val budgetProvider: () -> ResourceBudget = { ResourceBudget.normal() },
) {

  suspend fun loadSnapshot(): ExtendedDeviceTelemetrySnapshot =
    withContext(Dispatchers.IO) {
      val gpu = probeGpuCapabilities()
      val volumes = inspectStorageVolumes()
      val peripherals = inspectPeripherals()
      val security = inspectSecurityAndHardware()
      val (h10, h30, h60) = readThermalHeadroomHorizons()
      val adaptivePerf = Android16PerformanceTelemetry.probe(context)
      ExtendedDeviceTelemetrySnapshot(
        loaded = true,
        gpu = gpu,
        storageVolumes = volumes,
        peripherals = peripherals,
        securityHardware = security,
        thermalHeadroom10sPct = h10,
        thermalHeadroom30sPct = h30,
        thermalHeadroom60sPct = h60,
        adaptivePerformance = adaptivePerf,
      )
    }

  /**
   * Mide velocidad secuencial de escritura y lectura con un archivo temporal seguro de 8 MB
   * dentro del directorio de caché propio (`cacheDir`), eliminándolo siempre en `finally`.
   */
  suspend fun runSafeStorageSpeedCheck(): StorageSpeedResult =
    withContext(Dispatchers.IO) {
      if (!budgetProvider().allowHeavyTasks) {
        return@withContext StorageSpeedResult(
          tested = false,
          verdictLabel = "En pausa",
          statusMessage = "Pausado para proteger tu equipo por memoria ajustada o temperatura alta.",
        )
      }
      val cacheDir = context.cacheDir ?: return@withContext StorageSpeedResult(
        tested = false,
        verdictLabel = "No disponible",
        statusMessage = "No se encontró el directorio temporal seguro de la aplicación.",
      )
      val freeBytes = runCatching { StatFs(cacheDir.absolutePath).availableBytes }.getOrDefault(0L)
      if (freeBytes < MIN_REQUIRED_FREE_BYTES) {
        return@withContext StorageSpeedResult(
          tested = false,
          verdictLabel = "Sin espacio",
          statusMessage = "Se necesitan al menos 64 MB libres para medir la velocidad con seguridad.",
        )
      }

      val probeFile = File(cacheDir, "nexttools_speed_probe_${System.currentTimeMillis()}.tmp")
      try {
        val block = ByteArray(BLOCK_SIZE_BYTES) { idx -> ((idx * 31) and 0xFF).toByte() }
        val writeStartNs = System.nanoTime()
        FileOutputStream(probeFile).use { fos ->
          repeat(BENCHMARK_BLOCKS) { fos.write(block) }
          fos.flush()
          runCatching { fos.fd.sync() }
        }
        val writeElapsedNs = (System.nanoTime() - writeStartNs).coerceAtLeast(1L)

        val readBuffer = ByteArray(BLOCK_SIZE_BYTES)
        var totalRead = 0L
        val readStartNs = System.nanoTime()
        FileInputStream(probeFile).use { fis ->
          while (true) {
            val count = fis.read(readBuffer)
            if (count <= 0) break
            totalRead += count
          }
        }
        val readElapsedNs = (System.nanoTime() - readStartNs).coerceAtLeast(1L)

        val totalBytes = BENCHMARK_BLOCKS.toLong() * BLOCK_SIZE_BYTES.toLong()
        val writeMbps = computeThroughputMbPerSec(totalBytes, writeElapsedNs)
        val readMbps = computeThroughputMbPerSec(totalRead.coerceAtLeast(totalBytes), readElapsedNs)
        val verdict = classifyStorageSpeedVerdict(writeMbps, readMbps)
        StorageSpeedResult(
          tested = true,
          writeSpeedMbPerSec = writeMbps,
          readSpeedMbPerSec = readMbps,
          verdictLabel = verdict,
          statusMessage =
            String.format(
              Locale.getDefault(),
              "Escritura %.0f MB/s • Lectura %.0f MB/s • %s (archivo temporal borrado).",
              writeMbps,
              readMbps,
              verdict,
            ),
        )
      } catch (_: Exception) {
        StorageSpeedResult(
          tested = false,
          verdictLabel = "Interrumpida",
          statusMessage = "No se pudo completar la prueba rápida de velocidad de almacenamiento.",
        )
      } finally {
        runCatching { if (probeFile.exists()) probeFile.delete() }
      }
    }

  private fun probeGpuCapabilities(): GpuCapabilitiesInfo {
    val pm = context.packageManager
    val vulkanInfo = readVulkanFeatures(pm)
    val glInfo = probeOpenGlOffscreen()
    return GpuCapabilitiesInfo(
      renderer = glInfo.first,
      vendor = glInfo.second,
      openGlEsVersion = glInfo.third,
      maxTextureSizePx = glInfo.fourth,
      vulkanSupported = vulkanInfo.first,
      vulkanVersionLabel = vulkanInfo.second,
      vulkanLevelLabel = vulkanInfo.third,
    )
  }

  private fun readVulkanFeatures(pm: PackageManager): Triple<Boolean, String, String> {
    val features = runCatching { pm.systemAvailableFeatures }.getOrNull().orEmpty()
    val versionFeature = features.firstOrNull { it.name == PackageManager.FEATURE_VULKAN_HARDWARE_VERSION }
    val levelFeature = features.firstOrNull { it.name == PackageManager.FEATURE_VULKAN_HARDWARE_LEVEL }
    if (versionFeature == null) {
      return Triple(false, "No soportado", "Sin aceleración Vulkan")
    }
    val versionLabel = formatVulkanVersion(versionFeature.version)
    val levelLabel =
      when (levelFeature?.version ?: 0) {
        0 -> "Nivel 0 (estándar)"
        1 -> "Nivel 1 (juegos y 3D avanzados)"
        else -> "Nivel ${levelFeature?.version} (alto rendimiento)"
      }
    return Triple(true, versionLabel, levelLabel)
  }

  private data class GlProbeQuad(
    val first: String,
    val second: String,
    val third: String,
    val fourth: Int,
  )

  private fun probeOpenGlOffscreen(): GlProbeQuad {
    val fallback = GlProbeQuad("No detectado", "Desconocido", "OpenGL ES 3.x", 0)
    val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
    if (display == null || display == EGL14.EGL_NO_DISPLAY) return fallback

    val version = IntArray(2)
    if (!EGL14.eglInitialize(display, version, 0, version, 1)) return fallback

    var eglContext = EGL14.EGL_NO_CONTEXT
    var eglSurface = EGL14.EGL_NO_SURFACE
    return try {
      val configAttribs =
        intArrayOf(
          EGL14.EGL_RENDERABLE_TYPE,
          EGL14.EGL_OPENGL_ES2_BIT,
          EGL14.EGL_SURFACE_TYPE,
          EGL14.EGL_PBUFFER_BIT,
          EGL14.EGL_RED_SIZE,
          8,
          EGL14.EGL_GREEN_SIZE,
          8,
          EGL14.EGL_BLUE_SIZE,
          8,
          EGL14.EGL_NONE,
        )
      val configs = arrayOfNulls<EGLConfig>(1)
      val numConfigs = IntArray(1)
      if (!EGL14.eglChooseConfig(display, configAttribs, 0, configs, 0, 1, numConfigs, 0) ||
        numConfigs[0] <= 0 ||
        configs[0] == null
      ) {
        return fallback
      }
      val ctxAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
      eglContext = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT, ctxAttribs, 0)
      if (eglContext == null || eglContext == EGL14.EGL_NO_CONTEXT) return fallback

      val surfaceAttribs = intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE)
      eglSurface = EGL14.eglCreatePbufferSurface(display, configs[0], surfaceAttribs, 0)
      if (eglSurface == null || eglSurface == EGL14.EGL_NO_SURFACE) return fallback

      if (!EGL14.eglMakeCurrent(display, eglSurface, eglSurface, eglContext)) return fallback

      val renderer = GLES20.glGetString(GLES20.GL_RENDERER).orEmpty().ifBlank { "GPU integrada" }
      val vendor = GLES20.glGetString(GLES20.GL_VENDOR).orEmpty().ifBlank { "Fabricante estándar" }
      val glVersion = GLES20.glGetString(GLES20.GL_VERSION).orEmpty().ifBlank { "OpenGL ES" }
      val maxTex = IntArray(1)
      GLES20.glGetIntegerv(GLES20.GL_MAX_TEXTURE_SIZE, maxTex, 0)
      GlProbeQuad(renderer, vendor, glVersion, maxTex[0].coerceAtLeast(0))
    } catch (_: Throwable) {
      fallback
    } finally {
      runCatching { EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT) }
      if (eglSurface != EGL14.EGL_NO_SURFACE) runCatching { EGL14.eglDestroySurface(display, eglSurface) }
      if (eglContext != EGL14.EGL_NO_CONTEXT) runCatching { EGL14.eglDestroyContext(display, eglContext) }
      // Nunca invocar eglTerminate sobre EGL_DEFAULT_DISPLAY compartido con HWUI/Compose del proceso
      runCatching { EGL14.eglReleaseThread() }
    }
  }

  private fun inspectStorageVolumes(): List<StorageVolumeInfo> {
    val storageManager = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
    val volumes = runCatching { storageManager?.storageVolumes.orEmpty() }.getOrDefault(emptyList())
    val result = mutableListOf<StorageVolumeInfo>()
    volumes.forEach { vol ->
      val desc = runCatching { vol.getDescription(context) }.getOrNull().orEmpty().ifBlank { "Memoria del teléfono" }
      val dir =
        when {
          Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> runCatching { vol.directory }.getOrNull()
          vol.isPrimary -> Environment.getDataDirectory()
          else -> null
        }
      val (total, free) =
        if (dir != null && dir.exists()) {
          runCatching {
            val stat = StatFs(dir.absolutePath)
            stat.totalBytes to stat.availableBytes
          }.getOrDefault(0L to 0L)
        } else {
          0L to 0L
        }
      result.add(
        StorageVolumeInfo(
          description = desc,
          isPrimary = vol.isPrimary,
          isRemovable = vol.isRemovable,
          stateLabel = translateStorageState(vol.state),
          totalBytes = total,
          freeBytes = free,
        ),
      )
    }
    return result
  }

  private fun inspectPeripherals(): AudioUsbPeripheralSummary {
    val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    val outputs =
      runCatching { audio?.getDevices(AudioManager.GET_DEVICES_OUTPUTS).orEmpty() }
        .getOrDefault(emptyArray())
        .map { describeAudioDevice(it) }
        .distinct()
        .take(6)
    val inputs =
      runCatching { audio?.getDevices(AudioManager.GET_DEVICES_INPUTS).orEmpty() }
        .getOrDefault(emptyArray())
        .map { describeAudioDevice(it) }
        .distinct()
        .take(4)

    val usbManager = context.getSystemService(Context.USB_SERVICE) as? UsbManager
    val usbList =
      runCatching { usbManager?.deviceList?.values.orEmpty() }
        .getOrDefault(emptyList())
        .map { dev ->
          val name = dev.productName?.takeIf { it.isNotBlank() } ?: dev.manufacturerName?.takeIf { it.isNotBlank() }
          name ?: "Dispositivo USB (${dev.vendorId}:${dev.productId})"
        }
        .distinct()
        .take(6)

    val pm = context.packageManager
    val btSupported = pm.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH)
    val btLeSupported = pm.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)
    val leAudio =
      Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        outputs.any { it.contains("Bluetooth LE", ignoreCase = true) }

    return AudioUsbPeripheralSummary(
      activeOutputDevices = outputs,
      activeInputDevices = inputs,
      connectedUsbDevices = usbList,
      bluetoothSupported = btSupported,
      bluetoothLeSupported = btLeSupported,
      bluetoothLeAudioSupported = leAudio,
    )
  }

  private fun inspectSecurityAndHardware(): SystemSecurityHardwareInfo {
    val pm = context.packageManager
    val keyguard = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
    val sensors = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    val hasStrongBox =
      Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
        pm.hasSystemFeature(PackageManager.FEATURE_STRONGBOX_KEYSTORE)
    val hasFace =
      Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
        pm.hasSystemFeature(PackageManager.FEATURE_FACE)
    val hasEsim =
      Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
        pm.hasSystemFeature(PackageManager.FEATURE_TELEPHONY_EUICC)
    val hasUwb =
      Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        pm.hasSystemFeature(PackageManager.FEATURE_UWB)
    val has5g =
      Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
        pm.hasSystemFeature(FEATURE_TELEPHONY_5G)

    return SystemSecurityHardwareInfo(
      screenLockSecured = runCatching { keyguard?.isDeviceSecure == true }.getOrDefault(false),
      strongBoxKeystore = hasStrongBox,
      biometricFingerprint = pm.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT),
      biometricFace = hasFace,
      nfcSupported = pm.hasSystemFeature(PackageManager.FEATURE_NFC),
      nfcPaymentsHce = pm.hasSystemFeature(PackageManager.FEATURE_NFC_HOST_CARD_EMULATION),
      esimSupported = hasEsim,
      uwbSupported = hasUwb,
      wifiDirectSupported = pm.hasSystemFeature(PackageManager.FEATURE_WIFI_DIRECT),
      cellular5gSupported = has5g,
      ambientTempSensorPresent = sensors?.getDefaultSensor(Sensor.TYPE_AMBIENT_TEMPERATURE) != null,
      humiditySensorPresent = sensors?.getDefaultSensor(Sensor.TYPE_RELATIVE_HUMIDITY) != null,
    )
  }

  private fun readThermalHeadroomHorizons(): Triple<Int?, Int?, Int?> {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return Triple(null, null, null)
    val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return Triple(null, null, null)
    val h10 = readSingleHeadroomPercent(pm, 10)
    val h30 = readSingleHeadroomPercent(pm, 30)
    val h60 = readSingleHeadroomPercent(pm, 60)
    return Triple(h10, h30, h60)
  }

  private fun readSingleHeadroomPercent(pm: PowerManager, forecastSeconds: Int): Int? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
    val raw = runCatching { pm.getThermalHeadroom(forecastSeconds) }.getOrNull() ?: return null
    if (raw.isNaN() || raw < 0f) return null
    return (raw * 100f).roundToInt().coerceIn(0, 150)
  }

  private fun describeAudioDevice(device: AudioDeviceInfo): String {
    val isBleAudio =
      Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        (device.type == AudioDeviceInfo.TYPE_BLE_HEADSET || device.type == AudioDeviceInfo.TYPE_BLE_SPEAKER)
    val base =
      if (isBleAudio) {
        "Audio Bluetooth LE"
      } else {
        when (device.type) {
          AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Altavoz integrado"
          AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "Auricular de llamadas"
          AudioDeviceInfo.TYPE_BUILTIN_MIC -> "Micrófono integrado"
          AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "Audífonos por cable"
          AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Audio Bluetooth"
          AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET -> "Audio USB-C"
          AudioDeviceInfo.TYPE_HDMI, AudioDeviceInfo.TYPE_HDMI_ARC -> "Salida HDMI"
          else -> "Dispositivo de audio"
        }
      }
    val product = device.productName?.toString().orEmpty().trim()
    return if (product.isNotBlank() && !product.equals(Build.MODEL, ignoreCase = true) && base.contains("Bluetooth")) {
      "$base ($product)"
    } else {
      base
    }
  }

  companion object {
    private const val BLOCK_SIZE_BYTES = 256 * 1024
    private const val BENCHMARK_BLOCKS = 32 // 8 MB seguros en caché temporal
    private const val MIN_REQUIRED_FREE_BYTES = 64L * 1024L * 1024L
    private const val FEATURE_TELEPHONY_5G = "android.hardware.telephony.5g"

    /**
     * Convierte el entero codificado de versión Vulkan (`major << 22 | minor << 12 | patch`) a texto legible.
     */
    fun formatVulkanVersion(rawVersion: Int): String {
      if (rawVersion <= 0) return "No soportado"
      val major = (rawVersion ushr 22) and 0x3FF
      val minor = (rawVersion ushr 12) and 0x3FF
      val patch = rawVersion and 0xFFF
      return "Vulkan $major.$minor.$patch"
    }

    /**
     * Calcula el rendimiento secuencial en MB/s evitando divisiones por cero.
     */
    fun computeThroughputMbPerSec(bytes: Long, elapsedNanos: Long): Float {
      if (bytes <= 0L || elapsedNanos <= 0L) return 0f
      val megabytes = bytes.toDouble() / (1024.0 * 1024.0)
      val seconds = elapsedNanos.toDouble() / 1_000_000_000.0
      return (megabytes / seconds).toFloat().coerceIn(0f, 10_000f)
    }

    /**
     * Traduce la velocidad de almacenamiento medida a un veredicto comprensible en español cotidiano.
     */
    fun classifyStorageSpeedVerdict(writeMbps: Float, readMbps: Float): String =
      when {
        writeMbps >= 250f && readMbps >= 500f -> "Muy rápido (tipo UFS moderno)"
        writeMbps >= 100f && readMbps >= 200f -> "Buena velocidad (ideal para uso diario)"
        writeMbps >= 40f -> "Velocidad moderada (normal en equipos básicos)"
        else -> "Lento (puede tardar al abrir apps pesadas)"
      }

    fun translateStorageState(state: String?): String =
      when (state) {
        Environment.MEDIA_MOUNTED -> "Disponible"
        Environment.MEDIA_MOUNTED_READ_ONLY -> "Solo lectura"
        Environment.MEDIA_UNMOUNTED, Environment.MEDIA_REMOVED -> "Desconectado"
        else -> "En verificación"
      }
  }
}
