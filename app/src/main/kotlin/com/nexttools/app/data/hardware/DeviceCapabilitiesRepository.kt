package com.nexttools.app.data.hardware

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.display.DisplayManager
import android.media.MediaCodecList
import android.media.MediaDrm
import android.os.Build
import android.os.PowerManager
import android.view.Display
import com.nexttools.app.domain.model.CameraLensInfo
import com.nexttools.app.domain.model.DeviceCapabilitiesSnapshot
import com.nexttools.app.domain.model.ThermalStatusInfo
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Inspector nativo de capacidades profundas del dispositivo (100 % APIs Android, cero permisos invasivos):
 * - Estado térmico oficial del kernel (PowerManager.currentThermalStatus y thermalHeadroom).
 * - Pantalla: resolución física, DPI, Hz actuales y soportados, HDR10/Dolby Vision y Wide Color Gamut.
 * - Códecs de video acelerados por hardware (AV1, HEVC/H.265, VP9, H.264).
 * - Nivel de seguridad Widevine DRM (L1 HD/4K vs L3 SD) con cierre determinístico.
 * - Cámaras físicas vía Camera2 CameraCharacteristics sin abrir la cámara ni pedir permiso CAMERA.
 */
class DeviceCapabilitiesRepository(private val context: Context) {

  private val powerManager by lazy {
    context.getSystemService(Context.POWER_SERVICE) as? PowerManager
  }

  private val displayManager by lazy {
    context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
  }

  private val cameraManager by lazy {
    context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
  }

  @Volatile private var cachedStaticSnapshot: DeviceCapabilitiesSnapshot? = null

  /**
   * Carga las capacidades estáticas una sola vez en Dispatchers.IO y actualiza el estado térmico en vivo.
   */
  suspend fun loadCapabilities(): DeviceCapabilitiesSnapshot =
    withContext(Dispatchers.IO) {
      val base =
        cachedStaticSnapshot
          ?: buildStaticCapabilities().also { cachedStaticSnapshot = it }
      base.copy(thermalStatus = readThermalStatus())
    }

  /**
   * Lee el estado térmico oficial del sistema operativo sin lecturas de disco ni carga extra.
   */
  fun readThermalStatus(): ThermalStatusInfo {
    val pm = powerManager ?: return ThermalStatusInfo()
    val statusCode =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        runCatching { pm.currentThermalStatus }.getOrDefault(PowerManager.THERMAL_STATUS_NONE)
      } else {
        0
      }

    val headroomPct =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        runCatching {
            val h = pm.getThermalHeadroom(10)
            if (h.isFinite() && h >= 0f) (h * 100f).roundToInt().coerceIn(0, 150) else null
          }
          .getOrNull()
      } else {
        null
      }

    return ThermalStatusInfo(
      statusCode = statusCode,
      label = describeThermalStatusCode(statusCode),
      headroomPercent = headroomPct,
    )
  }

  private fun buildStaticCapabilities(): DeviceCapabilitiesSnapshot {
    val metrics = context.resources.displayMetrics
    val defaultDisplay = runCatching { displayManager?.getDisplay(Display.DEFAULT_DISPLAY) }.getOrNull()

    val currentMode = runCatching { defaultDisplay?.mode }.getOrNull()
    val physWidth = currentMode?.physicalWidth ?: metrics.widthPixels
    val physHeight = currentMode?.physicalHeight ?: metrics.heightPixels
    val currentHz = runCatching { defaultDisplay?.refreshRate ?: 60f }.getOrDefault(60f)

    val supportedHz =
      runCatching {
          defaultDisplay
            ?.supportedModes
            ?.map { it.refreshRate.roundToInt() }
            ?.filter { it > 0 }
            ?.distinct()
            ?.sorted()
            .orEmpty()
        }
        .getOrDefault(emptyList())

    val hdrLabel = readHdrCapabilities(defaultDisplay)
    val wideColor =
      runCatching { defaultDisplay?.isWideColorGamut == true }.getOrDefault(false)

    val (drmLevel, drmVendor) = readWidevineDrmInfo()

    return DeviceCapabilitiesSnapshot(
      resolutionLabel = "${physWidth} × ${physHeight} px",
      densityDpi = metrics.densityDpi,
      currentRefreshRateHz = currentHz,
      supportedRefreshRatesHz = supportedHz,
      hdrCapabilities = hdrLabel,
      wideColorGamutSupported = wideColor,
      hardwareVideoCodecs = detectHardwareVideoCodecs(),
      widevineSecurityLevel = drmLevel,
      widevineVendor = drmVendor,
      thermalStatus = readThermalStatus(),
      cameraLenses = inspectCameraLensesSafely(),
    )
  }

  private fun readHdrCapabilities(display: Display?): String {
    if (display == null) return "Estándar (SDR)"
    val types =
      runCatching {
          @Suppress("DEPRECATION")
          display.hdrCapabilities?.supportedHdrTypes?.toList().orEmpty()
        }
        .getOrDefault(emptyList())
    if (types.isEmpty()) return "Estándar (SDR)"

    val labels =
      types
        .mapNotNull { type ->
          when (type) {
            Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION -> "Dolby Vision"
            Display.HdrCapabilities.HDR_TYPE_HDR10 -> "HDR10"
            Display.HdrCapabilities.HDR_TYPE_HLG -> "HLG"
            Display.HdrCapabilities.HDR_TYPE_HDR10_PLUS -> "HDR10+"
            else -> null
          }
        }
        .distinct()
    return if (labels.isEmpty()) "HDR compatible" else labels.joinToString(" • ")
  }

  private fun detectHardwareVideoCodecs(): List<String> =
    runCatching {
        val codecList = MediaCodecList(MediaCodecList.REGULAR_CODECS)
        val targets =
          linkedMapOf(
            "video/av01" to "AV1",
            "video/hevc" to "HEVC (H.265)",
            "video/x-vnd.on2.vp9" to "VP9",
            "video/avc" to "H.264",
          )
        val detected = mutableListOf<String>()
        for ((mime, label) in targets) {
          val hasHwDecoder =
            codecList.codecInfos.any { info ->
              if (info.isEncoder) return@any false
              val supportsMime = info.supportedTypes.any { it.equals(mime, ignoreCase = true) }
              if (!supportsMime) return@any false
              if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                info.isHardwareAccelerated
              } else {
                val n = info.name.lowercase(Locale.ROOT)
                !n.startsWith("omx.google.") && !n.startsWith("c2.android.")
              }
            }
          if (hasHwDecoder) detected.add(label)
        }
        detected
      }
      .getOrDefault(emptyList())

  private fun readWidevineDrmInfo(): Pair<String, String> {
    var drm: MediaDrm? = null
    return try {
      drm = MediaDrm(WIDEVINE_UUID)
      val level = runCatching { drm.getPropertyString("securityLevel") }.getOrDefault("").trim()
      val vendor = runCatching { drm.getPropertyString(MediaDrm.PROPERTY_VENDOR) }.getOrDefault("").trim()
      val humanLevel =
        when (level.uppercase(Locale.ROOT)) {
          "L1" -> "L1 (Apto HD / 4K HDR)"
          "L2" -> "L2 (Intermedio)"
          "L3" -> "L3 (Solo calidad SD)"
          else -> level.ifBlank { "No reportado" }
        }
      humanLevel to vendor
    } catch (_: Exception) {
      "No disponible" to ""
    } finally {
      runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
          drm?.close()
        } else {
          @Suppress("DEPRECATION")
          drm?.release()
        }
      }
    }
  }

  private fun inspectCameraLensesSafely(): List<CameraLensInfo> {
    val cm = cameraManager ?: return emptyList()
    return runCatching {
        cm.cameraIdList.take(8).mapNotNull { id ->
          val chars = runCatching { cm.getCameraCharacteristics(id) }.getOrNull() ?: return@mapNotNull null
          val facing =
            when (chars.get(CameraCharacteristics.LENS_FACING)) {
              CameraCharacteristics.LENS_FACING_BACK -> "Trasera"
              CameraCharacteristics.LENS_FACING_FRONT -> "Frontal"
              CameraCharacteristics.LENS_FACING_EXTERNAL -> "Externa"
              else -> "Cámara"
            }

          val pixelSize = chars.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE)
          val mp =
            if (pixelSize != null && pixelSize.width > 0 && pixelSize.height > 0) {
              (pixelSize.width.toLong() * pixelSize.height.toLong()).toFloat() / 1_000_000f
            } else {
              0f
            }

          val minAperture =
            chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_APERTURES)?.minOrNull()
          val apertureLabel =
            if (minAperture != null && minAperture > 0f) {
              String.format(Locale.US, "f/%.1f", minAperture)
            } else {
              "—"
            }

          val oisModes =
            chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION)
          val hasOis =
            oisModes?.any { it == CameraCharacteristics.LENS_OPTICAL_STABILIZATION_MODE_ON } == true

          val hwLevel =
            when (chars.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL)) {
              CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_3 -> "Nivel 3 (Pro/RAW)"
              CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_FULL -> "Full Camera2"
              CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED -> "Limitado"
              CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY -> "Legacy"
              else -> "Estándar"
            }

          CameraLensInfo(
            cameraId = id,
            facingLabel = facing,
            megapixels = mp,
            apertureLabel = apertureLabel,
            hasOpticalStabilization = hasOis,
            hardwareLevelLabel = hwLevel,
          )
        }
      }
      .getOrDefault(emptyList())
  }

  companion object {
    private val WIDEVINE_UUID = UUID(-0x121074568629b532L, -0x5c37d8232ae2de13L)

    /**
     * Traduce el código oficial de estado térmico de PowerManager a lenguaje claro en español.
     */
    fun describeThermalStatusCode(code: Int): String =
      when (code) {
        0 -> "Normal (sin freno térmico)"
        1 -> "Ligero (calentamiento leve)"
        2 -> "Moderado (CPU comenzando a limitar)"
        3 -> "Severo (throttling térmico activo)"
        4 -> "Crítico (enfriar dispositivo)"
        5, 6 -> "Emergencia térmica"
        else -> "Normal"
      }
  }
}
