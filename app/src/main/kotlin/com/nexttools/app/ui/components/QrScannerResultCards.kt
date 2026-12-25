package com.nexttools.app.ui.components

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PersistableBundle
import androidx.core.net.toUri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nexttools.app.NextToolsApplication
import com.nexttools.app.data.scanner.BarcodeSecurityAnalyzer
import com.nexttools.app.data.scanner.QrBarcodeAuditResult
import com.nexttools.app.data.scanner.QrPayloadParsers
import com.nexttools.app.data.scanner.QrRedirectInspectionResult
import com.nexttools.app.data.scanner.QrScanHistoryRepository
import com.nexttools.app.data.scanner.QrUrlReputationSupport
import com.nexttools.app.domain.model.SecurityRiskLevel
import com.nexttools.app.ui.theme.LocalSystemAnimatorsEnabled
import com.nexttools.app.ui.theme.NextToolsMotion
import com.nexttools.app.ui.theme.NextToolsSpacing
import com.nexttools.app.ui.theme.isNextToolsDarkTheme
import com.nexttools.app.ui.theme.nextToolsSemanticColors
import com.nexttools.app.ui.theme.nextToolsSurfaceColors

/**
 * Tarjeta enriquecida con el resultado del escáner QR/Barras, su veredicto anti-phishing,
 * miniatura de imagen escaneada, aviso preventivo, verificación en VirusTotal y destapador de acortadores.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun QrAuditResultCard(
  context: Context,
  current: QrBarcodeAuditResult,
  offlineModeEnabled: Boolean,
  onSaveScanToHistory: (title: String, summary: String, payloadJson: String) -> Unit,
  onNotify: (String) -> Unit,
  thumbnailPath: String? = null,
  sourceLabel: String? = null,
) {
  var revealWifiPassword by remember(current.rawValue, current.timestampMs) { mutableStateOf(false) }
  var savedCurrentPayload by remember(current.rawValue, current.timestampMs) { mutableStateOf(false) }
  var isInspectingRedirect by remember(current.rawValue, current.timestampMs) { mutableStateOf(false) }
  var redirectResult by remember(current.rawValue, current.timestampMs) {
    mutableStateOf<QrRedirectInspectionResult?>(null)
  }

  val hostActivity = context.findHostActivity()
  val hostWindow = hostActivity?.window
  val lifecycleOwner = LocalLifecycleOwner.current
  // Bloquea capturas (FLAG_SECURE) únicamente mientras la contraseña Wi-Fi del QR esté visible
  DisposableEffect(hostWindow, hostActivity, revealWifiPassword) {
    if (revealWifiPassword) WindowSecureFlagCoordinator.acquire(hostWindow, "qr_scanner_wifi", hostActivity)
    onDispose {
      if (revealWifiPassword) WindowSecureFlagCoordinator.release(hostWindow, "qr_scanner_wifi", hostActivity)
    }
  }
  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
        revealWifiPassword = false
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  LaunchedEffect(isInspectingRedirect, current.rawValue) {
    if (!isInspectingRedirect) return@LaunchedEffect
    try {
      val res = QrUrlReputationSupport.resolveShortenedUrlSafely(current.rawValue)
      redirectResult = res
      onNotify(res.statusMessage)
    } finally {
      isInspectingRedirect = false
    }
  }

  val animatorsEnabled = LocalSystemAnimatorsEnabled.current
  val semantic = nextToolsSemanticColors()
  val targetRiskColor =
    when (current.securityRisk) {
      SecurityRiskLevel.ALTO -> MaterialTheme.colorScheme.error
      SecurityRiskLevel.REVISION -> semantic.warning
      SecurityRiskLevel.SEGURO -> semantic.success
    }
  val riskColor by animateColorAsState(
    targetValue = targetRiskColor,
    animationSpec = NextToolsMotion.qrRiskColorSpec(animatorsEnabled),
    label = "qrRiskColor",
  )

  val openActionableUrl: (String) -> Unit = { targetUrl ->
    val androidUri = runCatching { targetUrl.toUri() }.getOrNull()
    val strictSafe = QrPayloadParsers.isStrictExternalUriSafe(targetUrl, androidUri?.scheme, ALLOWED_EXTERNAL_SCHEMES)
    val liveAudit = BarcodeSecurityAnalyzer.inspectAndClassify(targetUrl, "Enlace")
    if (androidUri == null || !strictSafe || liveAudit.securityRisk == SecurityRiskLevel.ALTO || liveAudit.actionableUrl == null) {
      onNotify("Esquema o URI inválido bloqueado por la política de seguridad de NextTools.")
    } else {
      runCatching {
        val intent = Intent(Intent.ACTION_VIEW, androidUri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
      }.onFailure { onNotify("No se encontró aplicación para abrir este enlace.") }
    }
  }

  val openVirusTotalForUrl: (String) -> Unit = { targetUrl ->
    if (offlineModeEnabled) {
      onNotify("Modo 100 % Offline activo: desactívalo para consultar reputación en VirusTotal.")
    } else {
      val vtUrl = QrUrlReputationSupport.buildVirusTotalUrlLookup(targetUrl)
      if (vtUrl == null) {
        onNotify("No se pudo generar el identificador seguro de este enlace para VirusTotal.")
      } else {
        openActionableUrl(vtUrl)
      }
    }
  }

  val hasWifiSecret = !current.wifiPassword.isNullOrBlank()
  val isWebLink = BarcodeSecurityAnalyzer.isWebUrl(current.rawValue)
  val isShortener = remember(current.rawValue) { QrUrlReputationSupport.isShortenerUrl(current.rawValue) }
  val displayRawText =
    if (hasWifiSecret && !revealWifiPassword) {
      "WIFI:S:${current.wifiSsid.orEmpty()};T:${current.wifiSecurityType.orEmpty()};P:••••••••;;"
    } else {
      current.rawValue
    }

  GlassCard(title = "${current.semanticCategory} • ${current.formatLabel}") {
    if (!thumbnailPath.isNullOrBlank()) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = NextToolsSpacing.controlGap),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        QrThumbnailPreview(
          thumbnailPath = thumbnailPath,
          sourceLabel = sourceLabel ?: QrScanHistoryRepository.SOURCE_GALLERY,
          sizeDp = 64,
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "Imagen analizada",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text = "Guardada como miniatura segura en tu historial local de QR.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }

    Text(
      text = current.securitySummary,
      style = MaterialTheme.typography.bodyMedium,
      fontWeight = FontWeight.SemiBold,
      color = riskColor,
    )
    current.securityWarnings.forEach { warn ->
      Spacer(modifier = Modifier.height(3.dp))
      Text(text = "• $warn", style = MaterialTheme.typography.bodySmall, color = riskColor)
    }

    AnimatedVisibility(
      visible = isWebLink || current.actionableUrl != null || current.securityRisk != SecurityRiskLevel.SEGURO,
      enter = NextToolsMotion.qrDetailRevealEnter(animatorsEnabled),
      exit = NextToolsMotion.qrDetailRevealExit(animatorsEnabled),
    ) {
      Column {
        Spacer(modifier = Modifier.height(NextToolsSpacing.inlineGap))
        val isDark = isNextToolsDarkTheme()
        val warnAccent = MaterialTheme.colorScheme.secondary
        val warnBg = lerp(nextToolsSurfaceColors().cardSurfaceExpanded, warnAccent, if (isDark) 0.12f else 0.08f)
        Surface(
          shape = MaterialTheme.shapes.small,
          color = warnBg,
          contentColor = MaterialTheme.colorScheme.onSurface,
          border = BorderStroke(1.dp, warnAccent.copy(alpha = if (isDark) 0.36f else 0.24f)),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              imageVector = NextToolsIcons.Warning,
              contentDescription = null,
              tint = warnAccent,
              modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text = "Ten cuidado con lo que escaneas: revisa el dominio real y no ingreses contraseñas ni datos bancarios desde un QR desconocido.",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurface,
            )
          }
        }
      }
    }

    Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))
    Surface(
      shape = MaterialTheme.shapes.small,
      color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
      contentColor = MaterialTheme.colorScheme.onSurface,
      modifier = Modifier.fillMaxWidth(),
    ) {
      Text(
        text = displayRawText,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(NextToolsSpacing.consolePadding),
      )
    }

    if (!current.wifiSsid.isNullOrBlank()) {
      Spacer(modifier = Modifier.height(8.dp))
      MetricKeyValueRow("Red Wi-Fi (SSID)", current.wifiSsid)
      current.wifiSecurityType?.let { MetricKeyValueRow("Seguridad", it) }
      if (hasWifiSecret) {
        AnimatedContent(
          targetState = revealWifiPassword,
          transitionSpec = { NextToolsMotion.qrInlineSwapTransitionSpec(animatorsEnabled) },
          label = "qrWifiPasswordSwap",
        ) { revealed ->
          MetricKeyValueRow("Contraseña", if (revealed) current.wifiPassword else "••••••••")
        }
        TactileTextButton(
          onClick = { revealWifiPassword = !revealWifiPassword },
          contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
        ) {
          Text(if (revealWifiPassword) "Ocultar contraseña" else "Mostrar contraseña")
        }
      }
    }

    val resolved = redirectResult
    if (resolved != null) {
      Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))
      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
      Spacer(modifier = Modifier.height(NextToolsSpacing.inlineGap))
      val destAudit = resolved.resolvedAudit
      val destColor =
        when (destAudit?.securityRisk) {
          SecurityRiskLevel.ALTO -> MaterialTheme.colorScheme.error
          SecurityRiskLevel.REVISION -> semantic.warning
          SecurityRiskLevel.SEGURO -> semantic.success
          null -> MaterialTheme.colorScheme.onSurfaceVariant
        }
      Text(
        text = resolved.statusMessage,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = destColor,
      )
      if (!resolved.resolvedUrl.isNullOrBlank()) {
        Spacer(modifier = Modifier.height(4.dp))
        Text(
          text = "Destino real: ${resolved.resolvedUrl}",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurface,
        )
      }
      if (destAudit != null) {
        Spacer(modifier = Modifier.height(2.dp))
        Text(
          text = destAudit.securitySummary,
          style = MaterialTheme.typography.bodySmall,
          color = destColor,
        )
        destAudit.securityWarnings.forEach { warn ->
          Text(text = "• $warn", style = MaterialTheme.typography.labelSmall, color = destColor)
        }
        val finalUrl = resolved.resolvedUrl
        if (!finalUrl.isNullOrBlank() && BarcodeSecurityAnalyzer.isWebUrl(finalUrl)) {
          Spacer(modifier = Modifier.height(6.dp))
          TactileOutlinedButton(
            onClick = { openVirusTotalForUrl(finalUrl) },
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
          ) {
            Icon(NextToolsIcons.SecurityAudit, contentDescription = null, modifier = Modifier.size(15.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Verificar destino en VirusTotal", style = MaterialTheme.typography.labelSmall, maxLines = 1)
          }
        }
      }
    }

    Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))
    FlowRow(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(NextToolsSpacing.inlineGap),
      verticalArrangement = Arrangement.spacedBy(NextToolsSpacing.inlineGap),
    ) {
      TactileFilledTonalButton(
        onClick = {
          val toCopy = current.wifiPassword?.ifBlank { null } ?: current.rawValue
          copyQrToClipboard(context, toCopy, isSensitive = hasWifiSecret)
          if (hasWifiSecret) {
            (context.applicationContext as? NextToolsApplication)
              ?.container
              ?.scheduleSensitiveClipboardClear(toCopy, CLIPBOARD_SENSITIVE_TTL_MS)
          }
          onNotify(
            if (hasWifiSecret) "Clave Wi-Fi copiada (se limpiará automáticamente en 45 s)."
            else "Contenido del código copiado."
          )
        },
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
      ) {
        Icon(NextToolsIcons.Copy, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(4.dp))
        Text(if (hasWifiSecret) "Copiar Clave" else "Copiar", maxLines = 1)
      }

      if (current.actionableUrl != null && current.securityRisk != SecurityRiskLevel.ALTO) {
        TactileOutlinedButton(
          onClick = {
            if (offlineModeEnabled) {
              onNotify("Modo 100 % Offline activo: apertura de enlaces y acciones externas bloqueada.")
            } else {
              openActionableUrl(current.actionableUrl)
            }
          },
          contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
        ) {
          Icon(NextToolsIcons.OpenExternal, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(4.dp))
          Text("Abrir", maxLines = 1)
        }
      }

      if (isWebLink) {
        TactileOutlinedButton(
          onClick = { openVirusTotalForUrl(current.rawValue) },
          contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
        ) {
          Icon(NextToolsIcons.SecurityAudit, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(4.dp))
          Text("VirusTotal", maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
      }

      if (isShortener) {
        TactileOutlinedButton(
          enabled = !isInspectingRedirect,
          onClick = {
            if (offlineModeEnabled) {
              onNotify("Modo 100 % Offline activo: desactívalo para consultar el destino real.")
            } else {
              isInspectingRedirect = true
            }
          },
          contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
        ) {
          Icon(NextToolsIcons.Search, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(4.dp))
          Text(if (isInspectingRedirect) "Revisando..." else "Ver destino real", maxLines = 1)
        }
      }

      TactileOutlinedButton(
        enabled = !savedCurrentPayload,
        onClick = {
          if (savedCurrentPayload) return@TactileOutlinedButton
          savedCurrentPayload = true
          val (safeSummary, safeJson) = BarcodeSecurityAnalyzer.sanitizeQrForHistoryPersistence(current)
          onSaveScanToHistory(
            "${current.formatLabel} • ${current.semanticCategory}",
            safeSummary,
            safeJson,
          )
        },
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
      ) {
        Icon(NextToolsIcons.SaveRecord, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(4.dp))
        Text(if (savedCurrentPayload) "Guardado" else "Guardar copia", maxLines = 1)
      }
    }
  }
}

private val ALLOWED_EXTERNAL_SCHEMES = setOf("http", "https", "tel", "mailto", "sms", "smsto", "geo")
private const val CLIPBOARD_SENSITIVE_TTL_MS = 45_000L

private fun copyQrToClipboard(context: Context, text: String, isSensitive: Boolean) {
  runCatching {
    val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    val clip = ClipData.newPlainText("Código NextTools", text)
    if (isSensitive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      clip.description.extras =
        PersistableBundle().apply {
          putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
        }
    }
    cb.setPrimaryClip(clip)
  }
}
