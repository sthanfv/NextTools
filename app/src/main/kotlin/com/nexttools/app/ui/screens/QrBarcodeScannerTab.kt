package com.nexttools.app.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.os.Trace
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nexttools.app.data.scanner.BarcodeSecurityAnalyzer
import com.nexttools.app.data.scanner.QrBarcodeAuditResult
import com.nexttools.app.data.scanner.QrImageDecodeSupport
import com.nexttools.app.data.scanner.SwappyFramePacingController
import com.nexttools.app.domain.model.SecurityRiskLevel
import com.nexttools.app.ui.components.AdaptiveActionRow
import com.nexttools.app.ui.components.BentoGlassTile
import com.nexttools.app.ui.components.CompactButtonPadding
import com.nexttools.app.ui.components.EqualHeightBentoRow
import com.nexttools.app.ui.components.GlassCard
import com.nexttools.app.ui.components.NextToolsIcons
import com.nexttools.app.ui.components.QrAuditResultCard
import com.nexttools.app.ui.components.QrRecentSessionCard
import com.nexttools.app.ui.components.TactileButton
import com.nexttools.app.ui.components.TactileFeedbackType
import com.nexttools.app.ui.components.TactileFilledTonalButton
import com.nexttools.app.ui.components.TactileIconButton
import com.nexttools.app.ui.theme.NextToolsSpacing
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Sub-pestaña dedicada del Escáner Mejorado de QR y Códigos de Barras (CameraX + ZXing 100 % offline):
 * - Cámara en vivo con linterna y escaneo desde imagen de galería.
 * - Auditoría instantánea anti-phishing de URLs, redes Wi-Fi y productos EAN/UPC/Code128.
 */
fun LazyListScope.sensorsQrScannerTabItems(
  offlineModeEnabled: Boolean,
  onSaveScanToHistory: (title: String, summary: String, payloadJson: String) -> Unit,
  onHaptic: () -> Unit,
  onNotify: (String) -> Unit,
) {
  item(key = "qr_scanner_workspace", contentType = "qr_workspace") {
    QrBarcodeScannerWorkspace(offlineModeEnabled, onSaveScanToHistory, onHaptic, onNotify)
  }
}

@Composable
private fun QrBarcodeScannerWorkspace(
  offlineModeEnabled: Boolean,
  onSaveScanToHistory: (title: String, summary: String, payloadJson: String) -> Unit,
  onHaptic: () -> Unit,
  onNotify: (String) -> Unit,
) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  val coroutineScope = rememberCoroutineScope()

  var hasCameraPermission by remember {
    mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
  }
  var scannerPaused by remember { mutableStateOf(false) }
  var torchEnabled by remember { mutableStateOf(false) }
  var boundCamera by remember { mutableStateOf<Camera?>(null) }
  var activeResult by remember { mutableStateOf<QrBarcodeAuditResult?>(null) }
  val recentResults = remember { mutableStateListOf<QrBarcodeAuditResult>() }

  DisposableEffect(lifecycleOwner, context) {
    val resetTorch = {
      torchEnabled = false
      runCatching { boundCamera?.cameraControl?.enableTorch(false) }
    }
    val observer = LifecycleEventObserver { _, event ->
      when (event) {
        Lifecycle.Event.ON_RESUME ->
          hasCameraPermission = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        Lifecycle.Event.ON_STOP -> resetTorch()
        else -> Unit
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      resetTorch()
      lifecycleOwner.lifecycle.removeObserver(observer)
    }
  }

  val recordDetection: (QrBarcodeAuditResult) -> Unit = { detected ->
    if (activeResult?.rawValue != detected.rawValue || activeResult?.formatLabel != detected.formatLabel) onHaptic()
    activeResult = detected
    scannerPaused = true
    torchEnabled = false
    runCatching { boundCamera?.cameraControl?.enableTorch(false) }
    val redactedForSession =
      if (!detected.wifiPassword.isNullOrBlank()) {
        detected.copy(
          rawValue = "WIFI:S:${detected.wifiSsid.orEmpty()};T:${detected.wifiSecurityType.orEmpty()};P:[OCULTA];;",
          wifiPassword = null,
        )
      } else detected
    recentResults.removeAll { it.rawValue == redactedForSession.rawValue }
    recentResults.add(0, redactedForSession)
    if (recentResults.size > 6) recentResults.removeAt(recentResults.lastIndex)
  }

  val cameraPermissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
      hasCameraPermission = granted
      if (!granted) onNotify("Permiso de cámara requerido para escanear en vivo.")
    }

  val galleryPickerLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
      if (uri == null) return@rememberLauncherForActivityResult
      coroutineScope.launch {
        val decoded =
          withContext(Dispatchers.IO) {
            runCatching {
              val bmp = QrImageDecodeSupport.decodeGalleryBitmapSafely(context.contentResolver, uri) ?: return@runCatching null
              try { BarcodeSecurityAnalyzer.decodeBitmap(bmp) } finally { if (!bmp.isRecycled) bmp.recycle() }
            }.getOrNull()
          }
        if (decoded != null) recordDetection(decoded)
        else onNotify("No se detectó ningún código QR ni de barras legible en la imagen.")
      }
    }

  Column(verticalArrangement = Arrangement.spacedBy(NextToolsSpacing.sectionGap)) {
    GlassCard(title = "Escáner QR y Barras") {
      if (hasCameraPermission && !scannerPaused) {
        CameraLivePreviewBox(
          lifecycleOwner = lifecycleOwner,
          torchEnabled = torchEnabled,
          onCameraBound = { boundCamera = it },
          onToggleTorch = {
            val next = !torchEnabled
            torchEnabled = next
            runCatching { boundCamera?.cameraControl?.enableTorch(next) }
          },
          onCodeDetected = recordDetection,
        )
        Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))
      } else if (!hasCameraPermission) {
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
            Text("Activa la cámara para escanear en vivo.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(modifier = Modifier.height(10.dp))
            TactileButton(onClick = { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) }, modifier = Modifier.fillMaxWidth()) {
              Text("Activar cámara", maxLines = 1)
            }
          }
        }
        Spacer(modifier = Modifier.height(10.dp))
      }

      if (hasCameraPermission && scannerPaused) {
        AdaptiveActionRow(
          primary = { mod ->
            TactileButton(
              onClick = { scannerPaused = false },
              modifier = mod,
              contentPadding = CompactButtonPadding,
            ) {
              Icon(NextToolsIcons.QrScanner, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("Escanear", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            }
          },
          secondary = { mod ->
            TactileFilledTonalButton(
              onClick = { galleryPickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
              modifier = mod,
              contentPadding = CompactButtonPadding,
            ) {
              Icon(NextToolsIcons.PhotoGallery, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("Imagen", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            }
          },
        )
      } else {
        TactileFilledTonalButton(
          onClick = { galleryPickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
          modifier = Modifier.fillMaxWidth(),
          contentPadding = CompactButtonPadding,
        ) {
          Icon(NextToolsIcons.PhotoGallery, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text("Desde imagen", maxLines = 1)
        }
      }
    }

    val current = activeResult
    EqualHeightBentoRow {
      BentoGlassTile(
        label = "Formato",
        mainValue = current?.formatLabel ?: "Listo",
        humanNote = current?.semanticCategory ?: "QR, EAN-13, Code-128",
        modifier = Modifier.weight(1f),
      )
      BentoGlassTile(
        label = "Auditoría Local",
        mainValue =
          when (current?.securityRisk) {
            SecurityRiskLevel.SEGURO -> "Seguro"
            SecurityRiskLevel.REVISION -> "Precaución"
            SecurityRiskLevel.ALTO -> "Riesgo Alto"
            null -> "Anti-Phishing"
          },
        humanNote =
          if (current == null) "Detecta enlaces falsos o sin candado"
          else "${current.securityWarnings.size} advertencias",
        modifier = Modifier.weight(1f),
      )
    }

    if (current != null) {
      QrAuditResultCard(
        context = context,
        current = current,
        offlineModeEnabled = offlineModeEnabled,
        onSaveScanToHistory = onSaveScanToHistory,
        onNotify = onNotify,
      )
    }

    QrRecentSessionCard(
      recentResults = recentResults,
      onSelectPastResult = { past ->
        activeResult = past
        scannerPaused = true
      },
    )
  }
}

@Composable
private fun CameraLivePreviewBox(
  lifecycleOwner: androidx.lifecycle.LifecycleOwner,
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
              ResolutionStrategy(Size(1280, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)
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
