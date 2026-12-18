package com.nexttools.app.data.scanner

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.os.Build
import android.os.Trace
import android.util.Range
import android.view.Choreographer
import android.view.Display
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import android.view.Window
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Preview
import androidx.camera.view.PreviewView
import com.nexttools.app.data.hardware.Android16PerformanceTelemetry
import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * Candidato inmutable de modo de pantalla para selección pura de alta tasa de refresco (hasta 120 Hz).
 */
data class DisplayModeCandidate(
  val modeId: Int,
  val width: Int,
  val height: Int,
  val refreshRateHz: Float,
)

/**
 * Puente opcional JNI hacia `androidx.games:games-frame-pacing` (Swappy) compilado vía Prefab/CMake.
 * Si el binario no incluye `libnexttools_swappy.so`, degrada de forma transparente al motor Android nativo.
 */
internal object SwappyNativeBridge {
  @Volatile private var nativeLoaded: Boolean = false
  @Volatile private var attemptedLoad: Boolean = false

  fun ensureLoaded(): Boolean {
    if (attemptedLoad) return nativeLoaded
    attemptedLoad = true
    nativeLoaded =
      runCatching {
        System.loadLibrary("nexttools_swappy")
        true
      }.getOrDefault(false)
    return nativeLoaded
  }

  fun configureSwapInterval(swapIntervalNs: Long): Boolean {
    if (!ensureLoaded()) return false
    return runCatching { nativeConfigureSwapInterval(swapIntervalNs) }.getOrDefault(false)
  }

  private external fun nativeConfigureSwapInterval(swapIntervalNs: Long): Boolean
}

/**
 * Controlador de Frame Pacing estilo Android Swappy a 120 FPS para el visor CameraX y escaneo de códigos:
 * - Configura `PreviewView.ImplementationMode.PERFORMANCE` (ruta directa `SurfaceView` sin copias GPU extra).
 * - Preserva el modo de pantalla original sin sobrescribirlo en reentradas y lo restaura al salir.
 * - Observa la inserción diferida del `SurfaceView` de CameraX para aplicar `Surface.setFrameRate` (API 30+).
 * - Precarga rangos AE de FPS de Camera2 fuera del hilo principal para evitar bloqueos IPC en la UI.
 * - Mide VSYNC con `Choreographer` y regula dinámicamente el cadenciamiento del decodificador ZXing.
 */
class SwappyFramePacingController(private val context: Context) {
  private var hasSavedDisplayMode: Boolean = false
  private var originalPreferredDisplayModeId: Int = 0
  private var attachedPreviewView: PreviewView? = null
  private var votedPreviewView: PreviewView? = null
  private var hierarchyListener: ViewGroup.OnHierarchyChangeListener? = null
  private var attachedSurfaceHolder: SurfaceHolder? = null
  private var attachedSurfaceCallback: SurfaceHolder.Callback? = null
  private var choreographerCallback: Choreographer.FrameCallback? = null
  private var activeTargetRefreshHz: Float = TARGET_FPS_60
  private var targetSwapIntervalNs: Long = SWAP_INTERVAL_60_FPS_NS
  private var lastFrameTimeNanos: Long = 0L
  private var consecutiveJankFrames: Int = 0

  @Volatile private var cachedCameraFpsRanges: List<IntRange>? = null
  @Volatile private var adaptiveAnalysisIntervalMs: Long = ANALYSIS_INTERVAL_FAST_MS

  /**
   * Precarga en segundo plano los rangos FPS de Camera2 para evitar IPC síncrono en el hilo principal.
   */
  fun preloadCamera2FpsRanges() {
    if (cachedCameraFpsRanges != null) return
    cachedCameraFpsRanges = queryBackCameraFpsRanges()
  }

  /**
   * Activa la sincronización de fotogramas de 120 FPS para el visor de cámara en vivo.
   */
  fun acquireForViewfinder(window: Window?, previewView: PreviewView) {
    runCatching { Trace.beginSection(TRACE_SWAPPY_CAMERA_PACING) }
    try {
      previewView.implementationMode = PreviewView.ImplementationMode.PERFORMANCE

      val activeDisplay = resolveActiveDisplay(window)
      val arrSuggestedHz = Android16PerformanceTelemetry.resolveArrPreferredHighHz(activeDisplay)
      if (arrSuggestedHz != null) {
        // En paneles Android 16 con ARR evitamos forzar preferredDisplayModeId para no provocar saltos LTPO
        activeTargetRefreshHz = arrSuggestedHz.coerceAtMost(TARGET_FPS_120)
        targetSwapIntervalNs = computeSwapIntervalNs(activeTargetRefreshHz)
      } else if (activeDisplay != null && window != null) {
        val currentMode = activeDisplay.mode
        val candidates =
          activeDisplay.supportedModes.map { mode ->
            DisplayModeCandidate(
              modeId = mode.modeId,
              width = mode.physicalWidth,
              height = mode.physicalHeight,
              refreshRateHz = mode.refreshRate,
            )
          }
        val optimalMode =
          selectOptimalHighRefreshMode(
            modes = candidates,
            activeWidth = currentMode.physicalWidth,
            activeHeight = currentMode.physicalHeight,
            targetMaxHz = TARGET_FPS_120,
          )
        if (optimalMode != null) {
          if (!hasSavedDisplayMode) {
            originalPreferredDisplayModeId = window.attributes.preferredDisplayModeId
            hasSavedDisplayMode = true
          }
          activeTargetRefreshHz = optimalMode.refreshRateHz
          targetSwapIntervalNs = computeSwapIntervalNs(optimalMode.refreshRateHz)
          if (window.attributes.preferredDisplayModeId != optimalMode.modeId) {
            val attrs = window.attributes
            attrs.preferredDisplayModeId = optimalMode.modeId
            window.attributes = attrs
          }
        }
      }

      votedPreviewView = previewView
      Android16PerformanceTelemetry.applyViewFrameRateVote(previewView, highRefreshRequested = true)
      SwappyNativeBridge.configureSwapInterval(targetSwapIntervalNs)
      attachSurfaceFrameRatePacing(previewView, activeTargetRefreshHz)
      startChoreographerPacing()
    } finally {
      runCatching { Trace.endSection() }
    }
  }

  /**
   * Configura el rango AE de FPS óptimo de Camera2 en el caso de uso `Preview` utilizando rangos
   * previamente cargados para no bloquear el compositor UI.
   */
  @OptIn(ExperimentalCamera2Interop::class)
  fun applyCamera2HighFpsConfig(previewBuilder: Preview.Builder) {
    runCatching {
      val ranges = cachedCameraFpsRanges ?: queryBackCameraFpsRanges().also { cachedCameraFpsRanges = it }
      val selected = selectOptimalCameraFpsRange(ranges, activeTargetRefreshHz) ?: return
      Camera2Interop.Extender(previewBuilder)
        .setCaptureRequestOption(
          CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE,
          Range(selected.first, selected.last),
        )
    }
  }

  /**
   * Indica de forma libre de bloqueos si ha transcurrido el intervalo adaptado por VSYNC para analizar el siguiente cuadro YUV.
   */
  fun shouldAnalyzeFrame(nowMs: Long, lastAnalyzedMs: Long): Boolean =
    nowMs - lastAnalyzedMs >= adaptiveAnalysisIntervalMs

  /**
   * Libera el observador VSYNC, listeners de superficie y restaura exactamente el modo de refresco previo.
   */
  fun release(window: Window?) {
    stopChoreographerPacing()
    Android16PerformanceTelemetry.applyViewFrameRateVote(votedPreviewView, highRefreshRequested = false)
    votedPreviewView = null
    detachSurfaceAndHierarchyListeners()

    if (window != null && hasSavedDisplayMode) {
      runCatching {
        val attrs = window.attributes
        if (attrs.preferredDisplayModeId != originalPreferredDisplayModeId) {
          attrs.preferredDisplayModeId = originalPreferredDisplayModeId
          window.attributes = attrs
        }
      }
    }
    hasSavedDisplayMode = false
    originalPreferredDisplayModeId = 0
    adaptiveAnalysisIntervalMs = ANALYSIS_INTERVAL_FAST_MS
    consecutiveJankFrames = 0
    lastFrameTimeNanos = 0L
  }

  private fun queryBackCameraFpsRanges(): List<IntRange> =
    runCatching {
      val manager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return emptyList()
      val backCameraId =
        manager.cameraIdList.firstOrNull { id ->
          manager.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING) ==
            CameraCharacteristics.LENS_FACING_BACK
        } ?: return emptyList()
      manager
        .getCameraCharacteristics(backCameraId)
        .get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
        ?.map { it.lower..it.upper }
        .orEmpty()
    }.getOrDefault(emptyList())

  private fun resolveActiveDisplay(window: Window?): Display? =
    runCatching {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        window?.context?.display ?: context.display
      } else {
        @Suppress("DEPRECATION")
        window?.windowManager?.defaultDisplay
      }
    }.getOrNull()

  private fun attachSurfaceFrameRatePacing(previewView: PreviewView, targetHz: Float) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
    detachSurfaceAndHierarchyListeners()
    val existingSurface = findSurfaceView(previewView)
    if (existingSurface != null) {
      bindSurfaceHolder(existingSurface, targetHz)
      return
    }
    attachedPreviewView = previewView
    val listener =
      object : ViewGroup.OnHierarchyChangeListener {
        override fun onChildViewAdded(parent: View?, child: View?) {
          val candidate =
            when (child) {
              is SurfaceView -> child
              is ViewGroup -> findSurfaceView(child)
              else -> null
            } ?: findSurfaceView(previewView)
          if (candidate != null) {
            previewView.setOnHierarchyChangeListener(null)
            hierarchyListener = null
            bindSurfaceHolder(candidate, targetHz)
          }
        }

        override fun onChildViewRemoved(parent: View?, child: View?) {
          // Sin acción requerida al retirar vistas auxiliares
        }
      }
    hierarchyListener = listener
    previewView.setOnHierarchyChangeListener(listener)
    previewView.post {
      if (attachedSurfaceHolder == null && attachedPreviewView === previewView) {
        findSurfaceView(previewView)?.let { surfaceView ->
          previewView.setOnHierarchyChangeListener(null)
          hierarchyListener = null
          bindSurfaceHolder(surfaceView, targetHz)
        }
      }
    }
  }

  private fun bindSurfaceHolder(surfaceView: SurfaceView, targetHz: Float) {
    val holder = surfaceView.holder
    if (holder.surface?.isValid == true) {
      applySurfaceFrameRate(holder.surface, targetHz)
    }
    val callback =
      object : SurfaceHolder.Callback {
        override fun surfaceCreated(surfaceHolder: SurfaceHolder) {
          applySurfaceFrameRate(surfaceHolder.surface, targetHz)
        }

        override fun surfaceChanged(
          surfaceHolder: SurfaceHolder,
          format: Int,
          width: Int,
          height: Int,
        ) {
          applySurfaceFrameRate(surfaceHolder.surface, targetHz)
        }

        override fun surfaceDestroyed(surfaceHolder: SurfaceHolder) {
          applySurfaceFrameRate(surfaceHolder.surface, 0f)
        }
      }
    holder.addCallback(callback)
    attachedSurfaceHolder = holder
    attachedSurfaceCallback = callback
  }

  private fun detachSurfaceAndHierarchyListeners() {
    if (hierarchyListener != null) {
      runCatching { attachedPreviewView?.setOnHierarchyChangeListener(null) }
    }
    hierarchyListener = null
    attachedPreviewView = null
    attachedSurfaceCallback?.let { callback ->
      runCatching { attachedSurfaceHolder?.removeCallback(callback) }
    }
    attachedSurfaceHolder?.surface?.let { surface ->
      applySurfaceFrameRate(surface, 0f)
    }
    attachedSurfaceHolder = null
    attachedSurfaceCallback = null
  }

  private fun findSurfaceView(viewGroup: ViewGroup): SurfaceView? {
    for (index in 0 until viewGroup.childCount) {
      val child = viewGroup.getChildAt(index)
      if (child is SurfaceView) return child
      if (child is ViewGroup) {
        val nested = findSurfaceView(child)
        if (nested != null) return nested
      }
    }
    return null
  }

  private fun applySurfaceFrameRate(surface: Surface, frameRateHz: Float) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || !surface.isValid) return
    runCatching {
      val compatibility =
        if (frameRateHz > 0f) Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE
        else Surface.FRAME_RATE_COMPATIBILITY_DEFAULT
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        surface.setFrameRate(frameRateHz, compatibility, Surface.CHANGE_FRAME_RATE_ALWAYS)
      } else {
        surface.setFrameRate(frameRateHz, compatibility)
      }
    }
  }

  private fun startChoreographerPacing() {
    stopChoreographerPacing()
    lastFrameTimeNanos = 0L
    consecutiveJankFrames = 0
    val callback =
      object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
          if (lastFrameTimeNanos > 0L) {
            val deltaNs = frameTimeNanos - lastFrameTimeNanos
            val jankThreshold = (targetSwapIntervalNs * JANK_TOLERANCE_FACTOR).roundToLong()
            if (deltaNs > jankThreshold) {
              consecutiveJankFrames = (consecutiveJankFrames + 1).coerceAtMost(MAX_JANK_STREAK)
            } else if (consecutiveJankFrames > 0) {
              consecutiveJankFrames--
            }
            adaptiveAnalysisIntervalMs =
              computeAdaptiveAnalysisIntervalMs(
                recentFrameDeltaNs = deltaNs,
                targetSwapIntervalNs = targetSwapIntervalNs,
                consecutiveJankFrames = consecutiveJankFrames,
              )
          }
          lastFrameTimeNanos = frameTimeNanos
          if (choreographerCallback === this) {
            runCatching { Choreographer.getInstance().postFrameCallback(this) }
          }
        }
      }
    choreographerCallback = callback
    runCatching { Choreographer.getInstance().postFrameCallback(callback) }
  }

  private fun stopChoreographerPacing() {
    val active = choreographerCallback ?: return
    choreographerCallback = null
    runCatching { Choreographer.getInstance().removeFrameCallback(active) }
  }

  companion object {
    const val TARGET_FPS_120 = 120f
    const val TARGET_FPS_60 = 60f
    const val SWAP_INTERVAL_120_FPS_NS = 8_333_333L
    const val SWAP_INTERVAL_90_FPS_NS = 11_111_111L
    const val SWAP_INTERVAL_60_FPS_NS = 16_666_667L
    const val ANALYSIS_INTERVAL_FAST_MS = 110L
    const val ANALYSIS_INTERVAL_BALANCED_MS = 175L
    const val ANALYSIS_INTERVAL_PROTECTIVE_MS = 240L
    const val TRACE_SWAPPY_CAMERA_PACING = "NextToolsSwappyCameraPacing"
    const val TRACE_QR_YUV_DECODE = "NextToolsQrYuvDecode"

    private const val JANK_TOLERANCE_FACTOR = 1.35
    private const val MAX_JANK_STREAK = 6
    private const val ONE_SECOND_NS = 1_000_000_000.0

    fun selectOptimalHighRefreshMode(
      modes: List<DisplayModeCandidate>,
      activeWidth: Int,
      activeHeight: Int,
      targetMaxHz: Float = TARGET_FPS_120,
    ): DisplayModeCandidate? {
      val matchingResolution = modes.filter { it.width == activeWidth && it.height == activeHeight }
      val pool = matchingResolution.ifEmpty { modes }
      val withinBudget = pool.filter { it.refreshRateHz in 50f..(targetMaxHz + 0.5f) }
      return (withinBudget.ifEmpty { pool }).maxByOrNull { it.refreshRateHz }
    }

    fun computeSwapIntervalNs(refreshRateHz: Float): Long =
      when {
        refreshRateHz <= 0f -> SWAP_INTERVAL_60_FPS_NS
        abs(refreshRateHz - 120f) <= 1.5f -> SWAP_INTERVAL_120_FPS_NS
        abs(refreshRateHz - 90f) <= 1.5f -> SWAP_INTERVAL_90_FPS_NS
        abs(refreshRateHz - 60f) <= 1.5f -> SWAP_INTERVAL_60_FPS_NS
        else -> (ONE_SECOND_NS / refreshRateHz.toDouble()).roundToLong()
      }

    fun selectOptimalCameraFpsRange(
      availableRanges: List<IntRange>,
      displayHz: Float,
    ): IntRange? {
      if (availableRanges.isEmpty()) return null
      val preferredMax = if (displayHz >= 59f) 60 else 30
      val smoothCandidates = availableRanges.filter { it.last in 30..preferredMax && it.first >= 15 }
      val pool = smoothCandidates.ifEmpty { availableRanges }
      return pool.maxWithOrNull(
        compareBy<IntRange> { it.last }
          .thenBy { it.first }
          .thenBy { -(it.last - it.first) },
      )
    }

    fun computeAdaptiveAnalysisIntervalMs(
      recentFrameDeltaNs: Long,
      targetSwapIntervalNs: Long,
      consecutiveJankFrames: Int,
    ): Long {
      val safeTarget = targetSwapIntervalNs.coerceAtLeast(1_000_000L)
      val jankThreshold = (safeTarget * JANK_TOLERANCE_FACTOR).roundToLong()
      return when {
        consecutiveJankFrames >= 3 || recentFrameDeltaNs > safeTarget * 2L -> ANALYSIS_INTERVAL_PROTECTIVE_MS
        consecutiveJankFrames >= 1 || recentFrameDeltaNs > jankThreshold -> ANALYSIS_INTERVAL_BALANCED_MS
        else -> ANALYSIS_INTERVAL_FAST_MS
      }
    }
  }
}
