package com.nexttools.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nexttools.app.NextToolsApplication
import com.nexttools.app.core.resilience.LivenessWatchdogPolicy
import com.nexttools.app.core.resilience.QrWatchdogPhase
import com.nexttools.app.data.scanner.BarcodeSecurityAnalyzer
import com.nexttools.app.data.scanner.QrBarcodeAuditResult
import com.nexttools.app.data.scanner.QrImageDecodeSupport
import com.nexttools.app.data.scanner.QrScanHistoryRepository
import com.nexttools.app.domain.model.SecurityRiskLevel
import com.nexttools.app.ui.components.AdaptiveActionRow
import com.nexttools.app.ui.components.AdaptiveTwoColumnCardPair
import com.nexttools.app.ui.components.BentoGlassTile
import com.nexttools.app.ui.components.CameraLivePreviewBox
import com.nexttools.app.ui.components.CompactButtonPadding
import com.nexttools.app.ui.components.EqualHeightBentoRow
import com.nexttools.app.ui.components.GlassCard
import com.nexttools.app.ui.components.GlassSegmentedControl
import com.nexttools.app.ui.components.NextToolsIcons
import com.nexttools.app.ui.components.QrAuditResultCard
import com.nexttools.app.ui.components.QrCameraPermissionPlaceholder
import com.nexttools.app.ui.components.QrCodeGeneratorCard
import com.nexttools.app.ui.components.QrHistoryBindings
import com.nexttools.app.ui.components.QrPausedOutOfViewPlaceholder
import com.nexttools.app.ui.components.QrPersistentHistoryCard
import com.nexttools.app.ui.components.QrResilientGuidanceBanner
import com.nexttools.app.ui.components.TactileButton
import com.nexttools.app.ui.components.TactileFilledTonalButton
import com.nexttools.app.ui.theme.LocalSystemAnimatorsEnabled
import com.nexttools.app.ui.theme.NextToolsMotion
import com.nexttools.app.ui.theme.NextToolsSpacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Sub-pestaña dedicada del Escáner Mejorado de QR y Códigos de Barras (CameraX + ZXing 100 % offline):
 * - Cámara en vivo con linterna y escaneo desde imagen de galería con miniatura persistente.
 * - Auditoría instantánea anti-phishing, reputación bajo clic en VirusTotal y destapador anti-SSRF.
 */
fun LazyListScope.sensorsQrScannerTabItems(
  offlineModeEnabled: Boolean,
  isTablet: Boolean = false,
  isTabVisible: Boolean = true,
  onSaveScanToHistory: (title: String, summary: String, payloadJson: String) -> Unit,
  onHaptic: () -> Unit,
  onNotify: (String) -> Unit,
  qrHistoryBindings: QrHistoryBindings = QrHistoryBindings(),
) {
  item(key = "qr_scanner_workspace", contentType = "qr_workspace") {
    QrBarcodeScannerWorkspace(
      offlineModeEnabled = offlineModeEnabled,
      isTablet = isTablet,
      isTabVisible = isTabVisible,
      onSaveScanToHistory = onSaveScanToHistory,
      onHaptic = onHaptic,
      onNotify = onNotify,
      qrHistoryBindings = qrHistoryBindings,
    )
  }
}

@Composable
private fun QrBarcodeScannerWorkspace(
  offlineModeEnabled: Boolean,
  isTablet: Boolean,
  isTabVisible: Boolean,
  onSaveScanToHistory: (title: String, summary: String, payloadJson: String) -> Unit,
  onHaptic: () -> Unit,
  onNotify: (String) -> Unit,
  qrHistoryBindings: QrHistoryBindings,
) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  val animatorsOn = LocalSystemAnimatorsEnabled.current
  val coroutineScope = rememberCoroutineScope()

  var qrWorkspaceMode by rememberSaveable { mutableIntStateOf(0) }
  var hasCameraPermission by remember {
    mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
  }
  var scannerPaused by remember { mutableStateOf(false) }
  var torchEnabled by remember { mutableStateOf(false) }
  var boundCamera by remember { mutableStateOf<Camera?>(null) }
  var cameraError by remember { mutableStateOf<String?>(null) }
  var cameraRetryNonce by remember { mutableIntStateOf(0) }
  var isLowLight by remember { mutableStateOf(false) }
  var watchdogPhase by remember { mutableStateOf(QrWatchdogPhase.ESCANEANDO) }
  var activeResult by remember { mutableStateOf<QrBarcodeAuditResult?>(null) }
  var activeThumbnailPath by remember { mutableStateOf<String?>(null) }
  var activeSourceLabel by remember { mutableStateOf(QrScanHistoryRepository.SOURCE_CAMERA) }

  LaunchedEffect(isTabVisible) {
    if (!isTabVisible && torchEnabled) {
      torchEnabled = false
      runCatching { boundCamera?.cameraControl?.enableTorch(false) }
    }
  }

  // Reloj guardián del escáner: consejos a los 8 s y auto-pausa a los 45 s si el código no se logra leer
  LaunchedEffect(isTabVisible, hasCameraPermission, scannerPaused, qrWorkspaceMode, cameraError, cameraRetryNonce) {
    val cameraActive = isTabVisible && hasCameraPermission && !scannerPaused
    val liveScanReady = qrWorkspaceMode == 0 && cameraError == null
    if (!cameraActive || !liveScanReady) {
      if (watchdogPhase == QrWatchdogPhase.MOSTRAR_CONSEJOS) watchdogPhase = QrWatchdogPhase.ESCANEANDO
      return@LaunchedEffect
    }
    watchdogPhase = QrWatchdogPhase.ESCANEANDO
    delay(LivenessWatchdogPolicy.QR_HELP_HINT_MS)
    watchdogPhase = QrWatchdogPhase.MOSTRAR_CONSEJOS
    delay(LivenessWatchdogPolicy.QR_IDLE_PAUSE_MS - LivenessWatchdogPolicy.QR_HELP_HINT_MS)
    watchdogPhase = QrWatchdogPhase.PAUSADO_POR_INACTIVIDAD
    scannerPaused = true
    torchEnabled = false
    runCatching { boundCamera?.cameraControl?.enableTorch(false) }
  }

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

  val recordDetection: (QrBarcodeAuditResult, String, String?, String?) -> Unit =
    { detected, sourceLabel, thumbFileName, thumbAbsPath ->
      if (activeResult?.rawValue != detected.rawValue || activeResult?.formatLabel != detected.formatLabel) onHaptic()
      activeResult = detected
      activeSourceLabel = sourceLabel
      activeThumbnailPath = thumbAbsPath
      scannerPaused = true
      watchdogPhase = QrWatchdogPhase.ESCANEANDO
      isLowLight = false
      torchEnabled = false
      runCatching { boundCamera?.cameraControl?.enableTorch(false) }
      qrHistoryBindings.onAutoRecordScan(detected, sourceLabel, thumbFileName)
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
        val outcome =
          withContext(Dispatchers.IO) {
            runCatching {
              val bmp = QrImageDecodeSupport.decodeGalleryBitmapSafely(context.contentResolver, uri) ?: return@runCatching null
              try {
                val decoded = BarcodeSecurityAnalyzer.decodeBitmap(bmp) ?: return@runCatching null
                val hasWifiSecret = !decoded.wifiPassword.isNullOrBlank()
                val repo = (context.applicationContext as? NextToolsApplication)?.container?.qrScanHistoryRepository
                val thumbName = repo?.saveSafeThumbnail(bmp, hasWifiSecret)
                val thumbPath = repo?.resolveThumbnailPath(thumbName)
                Triple(decoded, thumbName, thumbPath)
              } finally {
                if (!bmp.isRecycled) bmp.recycle()
              }
            }.getOrNull()
          }
        if (outcome != null) {
          val (decoded, thumbName, thumbPath) = outcome
          recordDetection(decoded, QrScanHistoryRepository.SOURCE_GALLERY, thumbName, thumbPath)
        } else {
          onNotify("No se detectó ningún código QR ni de barras legible en la imagen.")
        }
      }
    }

  Column(verticalArrangement = Arrangement.spacedBy(NextToolsSpacing.sectionGap)) {
    GlassSegmentedControl(
      options = QrWorkspaceModes,
      selectedIndex = qrWorkspaceMode,
      onSelect = { nextMode ->
        qrWorkspaceMode = nextMode
        if (nextMode == 1) {
          torchEnabled = false
          runCatching { boundCamera?.cameraControl?.enableTorch(false) }
        }
      },
    )

    AnimatedVisibility(
      visible = qrWorkspaceMode == 1,
      enter = NextToolsMotion.qrDetailRevealEnter(animatorsOn),
      exit = NextToolsMotion.qrDetailRevealExit(animatorsOn),
    ) {
      Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Box(modifier = if (isTablet) Modifier.widthIn(max = 720.dp).fillMaxWidth() else Modifier.fillMaxWidth()) {
          QrCodeGeneratorCard(onHaptic = onHaptic, onNotify = onNotify)
        }
      }
    }
    if (qrWorkspaceMode == 1) return@Column

    val current = activeResult
    val activeDisplayState =
      current?.let { audit ->
        QrActiveDisplayState(
          audit = audit,
          thumbnailPath = activeThumbnailPath,
          sourceLabel = activeSourceLabel,
        )
      }

    AdaptiveTwoColumnCardPair(
      isTablet = isTablet,
      first = {
        Column(verticalArrangement = Arrangement.spacedBy(NextToolsSpacing.sectionGap)) {
          GlassCard(title = "Escáner QR y Barras") {
            val pickFromGallery = {
              galleryPickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }
            val resumeOrRetryCamera = {
              cameraError = null
              isLowLight = false
              watchdogPhase = QrWatchdogPhase.ESCANEANDO
              scannerPaused = false
              cameraRetryNonce += 1
            }
            val toggleTorchSafely: () -> Unit = {
              val next = !torchEnabled
              torchEnabled = next
              runCatching { boundCamera?.cameraControl?.enableTorch(next) }
                .onFailure {
                  torchEnabled = false
                  onNotify("Este lente no permite encender la linterna mientras escanea.")
                }
            }

            if (isTabVisible && hasCameraPermission && !scannerPaused && cameraError == null) {
              CameraLivePreviewBox(
                lifecycleOwner = lifecycleOwner,
                torchEnabled = torchEnabled,
                retryNonce = cameraRetryNonce,
                onCameraBound = { boundCamera = it },
                onToggleTorch = toggleTorchSafely,
                onCodeDetected = { detected ->
                  recordDetection(detected, QrScanHistoryRepository.SOURCE_CAMERA, null, null)
                },
                onLowLightChanged = { isLowLight = it },
                onCameraError = { err -> cameraError = err },
              )
              Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))
            } else if (!hasCameraPermission) {
              QrCameraPermissionPlaceholder { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) }
              Spacer(modifier = Modifier.height(10.dp))
            } else if (!scannerPaused && cameraError == null) {
              QrPausedOutOfViewPlaceholder()
              Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))
            }

            QrResilientGuidanceBanner(
              cameraError = cameraError,
              watchdogPhase = watchdogPhase,
              isLowLight = isLowLight,
              torchEnabled = torchEnabled,
              onToggleTorch = toggleTorchSafely,
              onRetryCamera = resumeOrRetryCamera,
              onPickGalleryImage = pickFromGallery,
            )
            if (cameraError != null || watchdogPhase != QrWatchdogPhase.ESCANEANDO || (isLowLight && !torchEnabled)) {
              Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))
            }

            if (hasCameraPermission && scannerPaused && cameraError == null && watchdogPhase != QrWatchdogPhase.PAUSADO_POR_INACTIVIDAD) {
              AdaptiveActionRow(
                primary = { mod ->
                  TactileButton(onClick = resumeOrRetryCamera, modifier = mod, contentPadding = CompactButtonPadding) {
                    Icon(NextToolsIcons.QrScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Escanear", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                  }
                },
                secondary = { mod ->
                  TactileFilledTonalButton(onClick = pickFromGallery, modifier = mod, contentPadding = CompactButtonPadding) {
                    Icon(NextToolsIcons.PhotoGallery, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Imagen", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                  }
                },
              )
            } else if (cameraError == null && watchdogPhase != QrWatchdogPhase.PAUSADO_POR_INACTIVIDAD) {
              TactileFilledTonalButton(
                onClick = pickFromGallery,
                modifier = Modifier.fillMaxWidth(),
                contentPadding = CompactButtonPadding,
              ) {
                Icon(NextToolsIcons.PhotoGallery, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Desde imagen", maxLines = 1)
              }
            }
          }

          EqualHeightBentoRow {
            BentoGlassTile(
              label = "Formato",
              mainValue = current?.formatLabel ?: "Listo",
              humanNote = current?.semanticCategory ?: "QR y barras de productos",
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
                if (current == null) "Enlaces falsos y VirusTotal"
                else "${current.securityWarnings.size} advertencias",
              modifier = Modifier.weight(1f),
            )
          }
        }
      },
      second = {
        Column(verticalArrangement = Arrangement.spacedBy(NextToolsSpacing.sectionGap)) {
          AnimatedContent(
            targetState = activeDisplayState,
            contentKey = { state ->
              NextToolsMotion.resolveQrResultTransitionKey(
                rawValue = state?.audit?.rawValue,
                formatLabel = state?.audit?.formatLabel,
                timestampMs = state?.audit?.timestampMs,
              )
            },
            transitionSpec = {
              NextToolsMotion.qrResultCardTransitionSpec(
                animatorsEnabled = animatorsOn,
                hasTargetResult = targetState != null,
              )
            },
            label = "TransicionTarjetaResultadoQr",
          ) { display ->
            if (display != null) {
              QrAuditResultCard(
                context = context,
                current = display.audit,
                offlineModeEnabled = offlineModeEnabled,
                onSaveScanToHistory = onSaveScanToHistory,
                onNotify = onNotify,
                thumbnailPath = display.thumbnailPath,
                sourceLabel = display.sourceLabel,
              )
            }
          }

          QrPersistentHistoryCard(
            entries = qrHistoryBindings.entries,
            onSelectEntry = { entry ->
              activeResult = entry.audit
              activeThumbnailPath = entry.thumbnailPath
              activeSourceLabel = entry.sourceLabel
              scannerPaused = true
            },
            onDeleteEntry = { entry ->
              if (activeResult?.rawValue == entry.audit.rawValue && activeResult?.timestampMs == entry.audit.timestampMs) {
                activeThumbnailPath = null
              }
              qrHistoryBindings.onDeleteEntry(entry)
            },
            onClearHistory = {
              activeThumbnailPath = null
              qrHistoryBindings.onClearHistory()
            },
          )
        }
      },
    )
  }
}

@Immutable
private data class QrActiveDisplayState(
  val audit: QrBarcodeAuditResult,
  val thumbnailPath: String?,
  val sourceLabel: String,
)

private val QrWorkspaceModes = listOf("Escanear", "Crear QR")
