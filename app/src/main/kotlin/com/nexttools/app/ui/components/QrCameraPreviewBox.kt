package com.nexttools.app.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import com.nexttools.app.core.resilience.HardwareAvailabilityStatus
import com.nexttools.app.core.resilience.LivenessWatchdogPolicy
import com.nexttools.app.core.resilience.QrWatchdogPhase
import com.nexttools.app.data.scanner.BarcodeSecurityAnalyzer
import com.nexttools.app.data.scanner.QrBarcodeAuditResult
import com.nexttools.app.data.scanner.SwappyFramePacingController
import com.nexttools.app.ui.theme.NextToolsSpacing
import com.nexttools.app.ui.theme.nextToolsSemanticColors
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Visor CameraX en vivo con control de fotogramas Swappy (120 FPS), respaldo automático a cámara
 * frontal si la trasera no está disponible, detección de baja luz y reporte limpio de fallos.
 */
@Composable
internal fun CameraLivePreviewBox(
  lifecycleOwner: LifecycleOwner,
  torchEnabled: Boolean,
  retryNonce: Int = 0,
  onCameraBound: (Camera?) -> Unit,
  onToggleTorch: () -> Unit,
  onCodeDetected: (QrBarcodeAuditResult) -> Unit,
  onLowLightChanged: (Boolean) -> Unit = {},
  onCameraError: (String) -> Unit = {},
) {
  val context = LocalContext.current
  val previewView = remember(retryNonce) {
    PreviewView(context).apply { implementationMode = PreviewView.ImplementationMode.PERFORMANCE }
  }
  val pacingController = remember(context) { SwappyFramePacingController(context) }

  DisposableEffect(lifecycleOwner, retryNonce) {
    val hasAnyCamera = runCatching { context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) }.getOrDefault(true)
    if (!hasAnyCamera) {
      onCameraError("Este equipo no tiene cámara disponible. Puedes escanear códigos directamente desde una imagen.")
      return@DisposableEffect onDispose {}
    }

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
        val selector =
          when {
            runCatching { provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) }.getOrDefault(false) ->
              CameraSelector.DEFAULT_BACK_CAMERA
            runCatching { provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA) }.getOrDefault(false) ->
              CameraSelector.DEFAULT_FRONT_CAMERA
            else -> {
              onCameraError("No se encontró ninguna cámara activa en el dispositivo. Usa la opción Desde imagen.")
              return@Runnable
            }
          }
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
        var lastLowLightState: Boolean? = null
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
                  val isDark = estimateAverageLuma(reusableYBuffer, requiredBytes) < LivenessWatchdogPolicy.QR_LOW_LIGHT_LUMA_THRESHOLD
                  if (isDark != lastLowLightState && !disposed.get()) {
                    lastLowLightState = isDark
                    mainExecutor.execute { if (!disposed.get()) onLowLightChanged(isDark) }
                  }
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
        onCameraBound(provider.bindToLifecycle(lifecycleOwner, selector, preview, analysis))
      }.onFailure {
        if (!disposed.get()) {
          onCameraError(
            "No se pudo iniciar la cámara (puede estar ocupada por otra app o presentar un fallo físico). " +
              "Puedes reintentar o escanear desde una imagen.",
          )
        }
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

    val semantic = nextToolsSemanticColors()
    Surface(
      shape = MaterialTheme.shapes.small,
      color = semantic.cameraBadgeScrim,
      contentColor = Color.White,
      modifier = Modifier.align(Alignment.TopEnd).padding(NextToolsSpacing.controlGap),
    ) {
      TactileIconButton(
        onClick = onToggleTorch,
        hapticType = if (!torchEnabled) TactileFeedbackType.TOGGLE_ON else TactileFeedbackType.TOGGLE_OFF,
      ) {
        Icon(
          imageVector = if (torchEnabled) NextToolsIcons.FlashlightOn else NextToolsIcons.FlashlightOff,
          contentDescription = "Linterna del escáner",
          tint = if (torchEnabled) MaterialTheme.colorScheme.primary else Color.White,
          modifier = Modifier.size(22.dp),
        )
      }
    }
  }
}

/**
 * Banda inteligente de ayuda/protección para el escáner QR ante cámara rota, poca luz o lectura difícil.
 */
@Composable
internal fun QrResilientGuidanceBanner(
  cameraError: String?,
  watchdogPhase: QrWatchdogPhase,
  isLowLight: Boolean,
  torchEnabled: Boolean,
  onToggleTorch: () -> Unit,
  onRetryCamera: () -> Unit,
  onPickGalleryImage: () -> Unit,
) {
  when {
    cameraError != null -> {
      ResilientStatusBanner(
        status = HardwareAvailabilityStatus.FALLO_AISLADO,
        title = "Cámara no disponible",
        explanation = cameraError,
        primaryActionLabel = "Reintentar cámara",
        onPrimaryAction = onRetryCamera,
        secondaryActionLabel = "Desde imagen",
        onSecondaryAction = onPickGalleryImage,
      )
    }
    watchdogPhase == QrWatchdogPhase.PAUSADO_POR_INACTIVIDAD -> {
      ResilientStatusBanner(
        status = HardwareAvailabilityStatus.BUSCANDO,
        title = "Escáner pausado para cuidar tu batería",
        explanation =
          "Pasaron 45 segundos sin detectar ningún código. Apagamos la cámara para evitar calentamiento; " +
            "si el código está borroso o dañado, prueba con una foto nítida desde tu galería.",
        primaryActionLabel = "Reanudar cámara",
        onPrimaryAction = onRetryCamera,
        secondaryActionLabel = "Desde imagen",
        onSecondaryAction = onPickGalleryImage,
      )
    }
    watchdogPhase == QrWatchdogPhase.MOSTRAR_CONSEJOS || (isLowLight && !torchEnabled) -> {
      val hintText =
        if (isLowLight && !torchEnabled) {
          "Detectamos poca luz en el ambiente. Enciende la linterna o acerca el código para leerlo más rápido."
        } else {
          "¿Cuesta leer el código? Acércalo o aléjalo unos centímetros, evita reflejos, prueba la linterna o ábrelo desde galería."
        }
      ResilientStatusBanner(
        status = HardwareAvailabilityStatus.BUSCANDO,
        title = if (isLowLight && !torchEnabled) "Poca luz detectada" else "Consejo para leer mejor el código",
        explanation = hintText,
        primaryActionLabel = if (!torchEnabled) "Encender linterna" else "Desde imagen",
        onPrimaryAction = if (!torchEnabled) onToggleTorch else onPickGalleryImage,
        secondaryActionLabel = if (!torchEnabled) "Desde imagen" else null,
        onSecondaryAction = if (!torchEnabled) onPickGalleryImage else null,
      )
    }
  }
}

/**
 * Marcador estable de 250 dp cuando la cámara está pausada fuera de vista (evita saltos de altura).
 */
@Composable
internal fun QrPausedOutOfViewPlaceholder() {
  Surface(
    shape = MaterialTheme.shapes.medium,
    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.28f),
    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = Modifier.fillMaxWidth().height(250.dp),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.Center,
    ) {
      Icon(NextToolsIcons.QrScanner, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
      Spacer(modifier = Modifier.height(8.dp))
      Text("Cámara en pausa fuera de vista", style = MaterialTheme.typography.bodySmall)
    }
  }
}

/**
 * Tarjeta amigable cuando aún no se concedió el permiso de cámara, recordando la alternativa de galería.
 */
@Composable
internal fun QrCameraPermissionPlaceholder(onRequestPermission: () -> Unit) {
  val outlineColor = MaterialTheme.colorScheme.outline
  val placeholderBorder = remember(outlineColor) { BorderStroke(1.dp, outlineColor.copy(alpha = 0.4f)) }
  Surface(
    shape = MaterialTheme.shapes.medium,
    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
    contentColor = MaterialTheme.colorScheme.onSurface,
    border = placeholderBorder,
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
      Icon(NextToolsIcons.QrScanner, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(36.dp))
      Spacer(modifier = Modifier.height(8.dp))
      Text(
        text = "Activa la cámara para escanear en vivo, o elige una foto de tu galería sin dar permiso de cámara.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Spacer(modifier = Modifier.height(10.dp))
      TactileButton(onClick = onRequestPermission, modifier = Modifier.fillMaxWidth()) {
        Text("Activar cámara", maxLines = 1)
      }
    }
  }
}

private fun estimateAverageLuma(yBytes: ByteArray, length: Int): Int {
  if (length <= 0) return 128
  var sum = 0L
  var samples = 0
  var idx = 0
  while (idx < length) {
    sum += (yBytes[idx].toInt() and 0xFF)
    samples++
    idx += 64
  }
  return if (samples > 0) (sum / samples).toInt() else 128
}

private tailrec fun Context.findHostActivity(): Activity? =
  when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findHostActivity()
    else -> null
  }
