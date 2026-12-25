package com.nexttools.app.ui.components

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.maxLengthTrim
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nexttools.app.data.scanner.QrCodeGeneratorEngine
import com.nexttools.app.data.scanner.QrGeneratorType
import com.nexttools.app.data.scanner.QrWifiSecurity
import com.nexttools.app.data.storage.SafVerifiedDocumentWriter
import com.nexttools.app.data.storage.SafWriteResult
import com.nexttools.app.ui.theme.NextToolsSpacing
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private val GeneratorTypeOptions = QrGeneratorType.entries.map { it.label }
private val WifiSecurityOptions = listOf(QrWifiSecurity.WPA, QrWifiSecurity.OPEN)

/**
 * Tarjeta interactiva para crear códigos QR 100 % offline (Enlace, Wi-Fi, Texto y Contacto),
 * con vista previa de alto contraste, guardado PNG vía SAF y compartido seguro vía FileProvider.
 */
@Composable
fun QrCodeGeneratorCard(
  onHaptic: () -> Unit,
  onNotify: (String) -> Unit,
) {
  val context = LocalContext.current
  val coroutineScope = rememberCoroutineScope()

  var selectedTypeIndex by rememberSaveable { mutableIntStateOf(0) }
  // Enlaces (pueden incluir tokens), PII y credenciales Wi-Fi se mantienen exclusivamente en RAM (sin Bundle)
  var urlInput by remember { mutableStateOf("") }
  var textInput by remember { mutableStateOf("") }
  var wifiSsid by remember { mutableStateOf("") }
  val wifiPasswordState = remember { TextFieldState() }
  var wifiSecurityIndex by rememberSaveable { mutableIntStateOf(0) }
  var showWifiPassword by remember { mutableStateOf(false) }
  var contactName by remember { mutableStateOf("") }
  var contactPhone by remember { mutableStateOf("") }
  var contactEmail by remember { mutableStateOf("") }

  var generatedPayload by remember { mutableStateOf<String?>(null) }
  var generatedBitmap by remember { mutableStateOf<Bitmap?>(null) }
  var isRenderingQr by remember { mutableStateOf(false) }
  var pendingSaveBitmap by remember { mutableStateOf<Bitmap?>(null) }
  var isSavePickerOpen by remember { mutableStateOf(false) }
  var validationError by remember { mutableStateOf<String?>(null) }
  var isExporting by remember { mutableStateOf(false) }
  val exportLock = remember { AtomicBoolean(false) }

  val currentType = QrGeneratorType.entries[selectedTypeIndex.coerceIn(0, QrGeneratorType.entries.lastIndex)]
  val currentWifiSecurity = WifiSecurityOptions[wifiSecurityIndex.coerceIn(0, WifiSecurityOptions.lastIndex)]
  val hasWifiSecretVisible =
    (currentType == QrGeneratorType.WIFI && (wifiPasswordState.text.isNotEmpty() || showWifiPassword)) ||
      (generatedPayload?.startsWith("WIFI:", ignoreCase = true) == true && generatedPayload?.contains(";P:") == true)

  val hostActivity = context.findHostActivity()
  val hostWindow = hostActivity?.window
  val lifecycleOwner = LocalLifecycleOwner.current
  // Bloqueo FLAG_SECURE coordinado por token para secretos Wi-Fi en el generador QR
  DisposableEffect(hostWindow, hostActivity, hasWifiSecretVisible) {
    if (hasWifiSecretVisible) {
      WindowSecureFlagCoordinator.acquire(hostWindow, "qr_generator_wifi", hostActivity)
    }
    onDispose {
      if (hasWifiSecretVisible) {
        WindowSecureFlagCoordinator.release(hostWindow, "qr_generator_wifi", hostActivity)
      }
    }
  }
  DisposableEffect(lifecycleOwner, hasWifiSecretVisible) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_STOP && hasWifiSecretVisible && !isSavePickerOpen) {
        wifiPasswordState.clearText()
        showWifiPassword = false
        generatedPayload = null
        generatedBitmap = null
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  LaunchedEffect(generatedPayload) {
    val payload = generatedPayload
    // Invalida el bitmap previo de inmediato para evitar exportar o compartir un QR anterior (p. ej. Wi-Fi)
    generatedBitmap = null
    if (payload.isNullOrBlank()) {
      isRenderingQr = false
      return@LaunchedEffect
    }
    isRenderingQr = true
    try {
      val rendered =
        withContext(Dispatchers.Default) { QrCodeGeneratorEngine.renderQrBitmap(payload, sizePx = 1024) }
      if (generatedPayload == payload) {
        generatedBitmap = rendered
        if (rendered == null) validationError = "No se pudo generar la imagen QR para este contenido."
      }
    } finally {
      if (generatedPayload == payload) isRenderingQr = false
    }
  }

  val savePngLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri ->
      isSavePickerOpen = false
      val bmp = pendingSaveBitmap ?: generatedBitmap
      pendingSaveBitmap = null
      if (uri == null || bmp == null || bmp.isRecycled || !exportLock.compareAndSet(false, true)) {
        return@rememberLauncherForActivityResult
      }
      isExporting = true
      coroutineScope.launch {
        try {
          val writeResult =
            SafVerifiedDocumentWriter.writeAndVerifyWithTimeoutFlag(
              context = context,
              destUri = uri,
              operationName = "guardar la imagen QR",
              timeoutMs = 20_000L,
            ) { out ->
              if (QrCodeGeneratorEngine.writePngToStream(bmp, out)) true else null
            }
          val feedback =
            when (writeResult) {
              is SafWriteResult.Verified -> "Imagen QR guardada y verificada en PNG."
              is SafWriteResult.TimedOut -> writeResult.userMessage
              is SafWriteResult.Failed -> writeResult.userMessage
            }
          onNotify(feedback)
        } finally {
          exportLock.set(false)
          isExporting = false
        }
      }
    }

  GlassCard(
    title = "Crear Código QR (100 % Offline)",
    subtitle = "Genera códigos QR sin enviar tus datos ni contraseñas a Internet",
  ) {
    GlassSegmentedControl(
      options = GeneratorTypeOptions,
      selectedIndex = selectedTypeIndex,
      onSelect = {
        selectedTypeIndex = it
        validationError = null
      },
    )

    Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))

    when (currentType) {
      QrGeneratorType.URL -> {
        OutlinedTextField(
          value = urlInput,
          onValueChange = { urlInput = it; validationError = null },
          label = { Text("Enlace web (https://...)") },
          placeholder = { Text("ejemplo.com") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
      }
      QrGeneratorType.WIFI -> {
        OutlinedTextField(
          value = wifiSsid,
          onValueChange = { wifiSsid = it; validationError = null },
          label = { Text("Nombre de la red Wi-Fi (SSID)") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          WifiSecurityOptions.forEachIndexed { idx, sec ->
            val selected = idx == wifiSecurityIndex
            if (selected) {
              TactileButton(
                onClick = { wifiSecurityIndex = idx },
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
              ) {
                Text(sec.label, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
              }
            } else {
              TactileOutlinedButton(
                onClick = { wifiSecurityIndex = idx },
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
              ) {
                Text(sec.label, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
              }
            }
          }
        }
        if (currentWifiSecurity != QrWifiSecurity.OPEN) {
          Spacer(modifier = Modifier.height(8.dp))
          OutlinedSecureTextField(
            state = wifiPasswordState,
            label = { Text("Contraseña Wi-Fi") },
            inputTransformation = InputTransformation.maxLengthTrim(128),
            textObfuscationMode =
              if (showWifiPassword) TextObfuscationMode.Visible else TextObfuscationMode.RevealLastTyped,
            modifier = Modifier.fillMaxWidth(),
          )
          TactileTextButton(
            onClick = { showWifiPassword = !showWifiPassword },
            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
          ) {
            Text(if (showWifiPassword) "Ocultar contraseña" else "Mostrar contraseña")
          }
        }
      }
      QrGeneratorType.TEXT -> {
        OutlinedTextField(
          value = textInput,
          onValueChange = { textInput = it; validationError = null },
          label = { Text("Texto libre") },
          minLines = 2,
          maxLines = 4,
          modifier = Modifier.fillMaxWidth(),
        )
      }
      QrGeneratorType.CONTACT -> {
        OutlinedTextField(
          value = contactName,
          onValueChange = { contactName = it; validationError = null },
          label = { Text("Nombre completo") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(
          value = contactPhone,
          onValueChange = { contactPhone = it; validationError = null },
          label = { Text("Teléfono (opcional)") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(
          value = contactEmail,
          onValueChange = { contactEmail = it; validationError = null },
          label = { Text("Correo electrónico (opcional)") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
      }
    }

    if (!validationError.isNullOrBlank()) {
      Spacer(modifier = Modifier.height(6.dp))
      Text(
        text = validationError.orEmpty(),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
      )
    }

    Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))
    TactileButton(
      onClick = {
        val buildResult =
          when (currentType) {
            QrGeneratorType.URL -> QrCodeGeneratorEngine.buildUrlPayload(urlInput)
            QrGeneratorType.WIFI ->
              QrCodeGeneratorEngine.buildWifiPayload(
                wifiSsid,
                wifiPasswordState.text.toString(),
                currentWifiSecurity,
              )
            QrGeneratorType.TEXT -> QrCodeGeneratorEngine.buildTextPayload(textInput)
            QrGeneratorType.CONTACT -> QrCodeGeneratorEngine.buildContactPayload(contactName, contactPhone, contactEmail)
          }
        if (buildResult.payload != null) {
          validationError = null
          generatedPayload = buildResult.payload
          onHaptic()
        } else {
          validationError = buildResult.errorMessage
        }
      },
      modifier = Modifier.fillMaxWidth(),
    ) {
      Icon(NextToolsIcons.QrScanner, contentDescription = null, modifier = Modifier.size(18.dp))
      Spacer(modifier = Modifier.width(6.dp))
      Text("Generar código QR", maxLines = 1)
    }

    val previewBmp = generatedBitmap
    if (previewBmp != null && !previewBmp.isRecycled && !isRenderingQr) {
      Spacer(modifier = Modifier.height(NextToolsSpacing.sectionGap))
      Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Surface(
          shape = MaterialTheme.shapes.medium,
          color = Color.White,
          contentColor = Color.Black,
          tonalElevation = 0.dp,
        ) {
          Image(
            bitmap = previewBmp.asImageBitmap(),
            contentDescription = "Código QR generado listo para escanear",
            modifier = Modifier.padding(14.dp).size(220.dp),
          )
        }
      }
      Spacer(modifier = Modifier.height(8.dp))
      Text(
        text = "Alta definición (1024×1024 PNG sin pérdida) lista para compartir o imprimir.",
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Medium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))
      AdaptiveActionRow(
        primary = { mod ->
          TactileFilledTonalButton(
            enabled = !isExporting && !isSavePickerOpen && !isRenderingQr,
            onClick = {
              if (isExporting || isSavePickerOpen || isRenderingQr) return@TactileFilledTonalButton
              val snap = generatedBitmap?.takeUnless { it.isRecycled } ?: return@TactileFilledTonalButton
              pendingSaveBitmap = snap
              isSavePickerOpen = true
              savePngLauncher.launch("nexttools_qr_${System.currentTimeMillis()}.png")
            },
            modifier = mod,
            contentPadding = CompactButtonPadding,
          ) {
            Icon(NextToolsIcons.SaveRecord, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Guardar PNG", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
          }
        },
        secondary = { mod ->
          TactileOutlinedButton(
            enabled = !isExporting && !isRenderingQr,
            onClick = {
              if (isRenderingQr || !exportLock.compareAndSet(false, true)) return@TactileOutlinedButton
              val snap = generatedBitmap?.takeUnless { it.isRecycled }
              if (snap == null) {
                exportLock.set(false)
                return@TactileOutlinedButton
              }
              isExporting = true
              coroutineScope.launch {
                try {
                  val shared = withTimeoutOrNull(15_000L) { shareGeneratedQrPng(context, snap) } ?: false
                  if (!shared) onNotify("No fue posible compartir la imagen QR en este momento.")
                } finally {
                  exportLock.set(false)
                  isExporting = false
                }
              }
            },
            modifier = mod,
            contentPadding = CompactButtonPadding,
          ) {
            Icon(NextToolsIcons.OpenExternal, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Compartir", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
          }
        },
      )
    }
  }
}

private suspend fun shareGeneratedQrPng(context: Context, bitmap: Bitmap): Boolean =
  withContext(Dispatchers.IO) {
    val file = QrCodeGeneratorEngine.writeShareablePngFile(context, bitmap) ?: return@withContext false
    runCatching {
      val authority = "${context.packageName}.fileprovider"
      val uri = FileProvider.getUriForFile(context, authority, file)
      val shareIntent =
        Intent(Intent.ACTION_SEND).apply {
          type = "image/png"
          putExtra(Intent.EXTRA_STREAM, uri)
          clipData = ClipData.newRawUri("Código QR NextTools", uri)
          addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
      val chooser =
        Intent.createChooser(shareIntent, "Compartir código QR").apply {
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
      context.startActivity(chooser)
      true
    }.getOrDefault(false)
  }
