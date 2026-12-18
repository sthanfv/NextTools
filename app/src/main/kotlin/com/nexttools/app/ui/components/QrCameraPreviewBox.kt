package com.nexttools.app.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Trace
import android.util.Size
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.nexttools.app.data.scanner.BarcodeSecurityAnalyzer
import com.nexttools.app.data.scanner.QrBarcodeAuditResult
import com.nexttools.app.data.scanner.SwappyFramePacingController
import com.nexttools.app.ui.theme.NextToolsSpacing
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Visor CameraX en vivo con control de fotogramas Swappy (120 FPS) y marco guía para códigos QR/barras.
 */
@Composable
internal fun CameraLivePreviewBox(
  lifecycleOwner: LifecycleOwner,
  torchEnabled: Boolean,
  onCameraBound: (Camera?) -> Unit,
  onToggleTorch: () -> Unit,
  onCodeDetected: (QrBarcodeAuditResult) -> Unit,
) {
  val context = LocalContext.current
  val previewView = remember { PreviewView(context).apply { implementationMode = PreviewView.ImplementationMode.PERFORMANCE } }
  val pacingController = remember(context) { SwappyFramePacingController(context) }

  DisposableEffect(lifecycleOwner) {
    val activityWindow = context.findHostActivity()?.window
    pacingController.acquireForViewfinder(activityWindow, previewView)

    val analysisExecutor = Executors.newSingleThreadExecutor()
    analysisExecutor.execute { pacingController.preloadCamera2FpsRanges() }
    val providerFuture = ProcessCameraProvider.getInstance(context)
    val mainExecutor = ContextCompat.getMainExecutor(context)
    var resolvedProvider: ProcessCameraProvider? = null
    val disposed = AtomicBoolean(false)

    val runnable = Runnable {
      runCatching {
        val provider = providerFuture.get()
        if (disposed.get()) {
          provider.unbindAll()
          return@Runnable
        }
        resolvedProvider = provider
        val previewBuilder = Preview.Builder()
        pacingController.applyCamera2HighFpsConfig(previewBuilder)
        val preview = previewBuilder.build().also { it.surfaceProvider = previewView.surfaceProvider }
        val resolutionSelector =
          ResolutionSelector.Builder()
            .setResolutionStrategy(
              ResolutionStrategy(Size(1280, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER),
            )
            .build()
        val analysis =
          ImageAnalysis.Builder()
            .setResolutionSelector(resolutionSelector)
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build()
        var lastAnalyzedMs = 0L
        var reusableYBuffer = ByteArray(0)
        analysis.setAnalyzer(analysisExecutor) { imageProxy ->
          try {
            val now = System.currentTimeMillis()
            if (pacingController.shouldAnalyzeFrame(now, lastAnalyzedMs)) {
              lastAnalyzedMs = now
              val plane = imageProxy.planes.firstOrNull()
              if (plane != null) {
                runCatching { Trace.beginSection(SwappyFramePacingController.TRACE_QR_YUV_DECODE) }
                try {
                  val buf = plane.buffer
                  val requiredBytes = buf.remaining()
                  if (reusableYBuffer.size < requiredBytes) {
                    reusableYBuffer = ByteArray(requiredBytes)
                  }
                  buf.get(reusableYBuffer, 0, requiredBytes)
                  val result =
                    BarcodeSecurityAnalyzer.decodeYuvFrame(
                      yBytes = reusableYBuffer,
                      width = imageProxy.width,
                      height = imageProxy.height,
                      rowStride = plane.rowStride,
                      rotationDegrees = imageProxy.imageInfo.rotationDegrees,
                    )
                  if (result != null && !disposed.get()) {
                    mainExecutor.execute { if (!disposed.get()) onCodeDetected(result) }
                  }
                } finally {
                  runCatching { Trace.endSection() }
                }
              }
            }
          } finally {
            imageProxy.close()
          }
        }
        provider.unbindAll()
        onCameraBound(provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis))
      }
    }
    providerFuture.addListener(runnable, mainExecutor)

    onDispose {
      disposed.set(true)
      onCameraBound(null)
      pacingController.release(activityWindow)
      runCatching { resolvedProvider?.unbindAll() }
      analysisExecutor.shutdownNow()
    }
  }

  val frameColor = MaterialTheme.colorScheme.primary
  Box(modifier = Modifier.fillMaxWidth().height(250.dp).clip(MaterialTheme.shapes.medium)) {
    AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
    Box(
      modifier =
        Modifier.fillMaxSize().drawWithCache {
          val boxSize = minOf(size.width, size.height) * 0.62f
          val left = (size.width - boxSize) / 2f
          val top = (size.height - boxSize) / 2f
          val right = left + boxSize
          val bottom = top + boxSize
          val corner = 24.dp.toPx()
          val stroke = 3.5.dp.toPx()
          onDrawBehind {
            drawLine(frameColor, Offset(left, top), Offset(left + corner, top), stroke, StrokeCap.Round)
            drawLine(frameColor, Offset(left, top), Offset(left, top + corner), stroke, StrokeCap.Round)
            drawLine(frameColor, Offset(right, top), Offset(right - corner, top), stroke, StrokeCap.Round)
            drawLine(frameColor, Offset(right, top), Offset(right, top + corner), stroke, StrokeCap.Round)
            drawLine(frameColor, Offset(left, bottom), Offset(left + corner, bottom), stroke, StrokeCap.Round)
            drawLine(frameColor, Offset(left, bottom), Offset(left, bottom - corner), stroke, StrokeCap.Round)
            drawLine(frameColor, Offset(right, bottom), Offset(right - corner, bottom), stroke, StrokeCap.Round)
            drawLine(frameColor, Offset(right, bottom), Offset(right, bottom - corner), stroke, StrokeCap.Round)
          }
        },
    )

    Surface(
      shape = MaterialTheme.shapes.small,
      color = Color(0x99080D16),
      contentColor = Color.White,
      modifier = Modifier.align(Alignment.TopEnd).padding(NextToolsSpacing.controlGap),
    ) {
      TactileIconButton(
        onClick = onToggleTorch,
        hapticType = if (!torchEnabled) TactileFeedbackType.TOGGLE_ON else TactileFeedbackType.TOGGLE_OFF,
        modifier = Modifier.size(40.dp),
      ) {
        Icon(
          imageVector = if (torchEnabled) NextToolsIcons.FlashlightOn else NextToolsIcons.FlashlightOff,
          contentDescription = "Linterna del escáner",
          tint = if (torchEnabled) MaterialTheme.colorScheme.primary else Color.White,
        )
      }
    }
  }
}

private tailrec fun Context.findHostActivity(): Activity? =
  when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findHostActivity()
    else -> null
  }
