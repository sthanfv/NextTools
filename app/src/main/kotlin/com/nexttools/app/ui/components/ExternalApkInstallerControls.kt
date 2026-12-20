package com.nexttools.app.ui.components

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nexttools.app.data.security.ApkSessionInstallerEngine
import com.nexttools.app.data.security.SignatureTrustStatus
import com.nexttools.app.data.security.VersionTransitionStatus
import com.nexttools.app.domain.model.ExternalApkAuditSummary

/**
 * Controles transaccionales del Instalador de Paquetes con Esteroides (`PackageInstaller.Session`):
 * - Verifica permiso `canRequestPackageInstalls()` y se actualiza automáticamente en `ON_RESUME`.
 * - Bloquea preventivamente paquetes incompatibles con el procesador/Android, downgrades o choques de firma X.509.
 * - Muestra en tiempo real el progreso y el veredicto final devuelto por el instalador del sistema Android.
 */
@Composable
internal fun ExternalApkInstallerActionBlock(
  context: Context,
  summary: ExternalApkAuditSummary,
  onStartInstallSession: () -> Unit,
  onUninstallExistingClick: (String) -> Unit,
  onNotify: (String) -> Unit,
) {
  val lifecycleOwner = LocalLifecycleOwner.current
  val sessionState by ApkSessionInstallerEngine.sessionState.collectAsStateWithLifecycle()
  val installerCompiled = remember { ApkSessionInstallerEngine.isDirectInstallerEnabledInBuild() }
  var hasInstallPermission by remember(context) {
    mutableStateOf(ApkSessionInstallerEngine.canRequestPackageInstalls(context))
  }

  DisposableEffect(lifecycleOwner, context) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME) {
        hasInstallPermission = ApkSessionInstallerEngine.canRequestPackageInstalls(context)
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  val matchesCurrentPkg = sessionState.targetPackageName == summary.auditItem.packageName
  // Emite un mensaje flotante claro (Snackbar) cuando finaliza la instalación o se produce un error
  LaunchedEffect(matchesCurrentPkg, sessionState.sessionId, sessionState.isSuccess, sessionState.isError) {
    val msg = sessionState.statusMessage
    if (matchesCurrentPkg && (sessionState.isSuccess || sessionState.isError) && !msg.isNullOrBlank()) {
      onNotify(msg)
    }
  }
  if (matchesCurrentPkg && !sessionState.statusMessage.isNullOrBlank()) {
    val bannerColor =
      when {
        sessionState.isSuccess -> Color(0xFF059669)
        sessionState.isError -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.primary
      }
    Surface(
      shape = MaterialTheme.shapes.small,
      color = bannerColor.copy(alpha = 0.14f),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
        Text(
          text = sessionState.statusMessage.orEmpty(),
          style = MaterialTheme.typography.bodySmall,
          fontWeight = FontWeight.SemiBold,
          color = bannerColor,
        )
        if (sessionState.isInstalling) {
          Spacer(modifier = Modifier.height(6.dp))
          LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
      }
    }
    Spacer(modifier = Modifier.height(8.dp))
  }

  if (!installerCompiled) {
    Text(
      text = "Modo Auditor activo (edición estricta de tienda sin permiso directo de instalación).",
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    return
  }

  if (!summary.compatibility.isCompatibleWithDevice) {
    Surface(
      shape = MaterialTheme.shapes.small,
      color = MaterialTheme.colorScheme.error.copy(alpha = 0.12f),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Text(
        text = summary.compatibility.blockingReason ?: "Este paquete no es compatible con tu teléfono.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
      )
    }
    return
  }

  val signatureConflict = summary.signatureTrust == SignatureTrustStatus.FIRMA_DIFERENTE_PELIGRO
  val isDowngrade = summary.versionTransition == VersionTransitionStatus.DOWNGRADE_RIESGOSO

  if (signatureConflict || isDowngrade) {
    val warningText =
      if (signatureConflict) {
        "Protección activa: este archivo fue firmado con una llave distinta a la app instalada. " +
          "Android rechazará actualizar encima; solo desinstala la actual si confías plenamente en el origen."
      } else {
        "Protección anti-downgrade: este archivo (código ${summary.versionCode}) es más antiguo que la versión " +
          "instalada (código ${summary.installedVersionCode ?: 0}). Para bajar de versión hay que desinstalar primero."
      }
    Surface(
      shape = MaterialTheme.shapes.small,
      color = MaterialTheme.colorScheme.error.copy(alpha = 0.12f),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Text(text = warningText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        if (summary.alreadyInstalledOnDevice) {
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            TactileOutlinedButton(
              onClick = { onUninstallExistingClick(summary.auditItem.packageName) },
              contentPadding = CompactButtonPadding,
            ) {
              Text("Desinstalar versión actual", style = MaterialTheme.typography.labelMedium, maxLines = 1)
            }
          }
        }
      }
    }
    return
  }

  if (!hasInstallPermission) {
    TactileFilledTonalButton(
      onClick = {
        runCatching {
          context.startActivity(ApkSessionInstallerEngine.createManageUnknownSourcesIntent(context))
        }.onFailure {
          onNotify("No se pudo abrir la pantalla de autorización de instalación.")
        }
      },
      modifier = Modifier.fillMaxWidth(),
      contentPadding = CompactButtonPadding,
    ) {
      Text(
        text = "Autorizar a NextTools para instalar paquetes",
        style = MaterialTheme.typography.labelLarge,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
    return
  }

  val actionLabel =
    when {
      matchesCurrentPkg && sessionState.isInstalling -> "Instalando en sesión segura..."
      summary.versionTransition == VersionTransitionStatus.ACTUALIZACION ->
        if (summary.isSplitBundle) "Actualizar paquete Split (${summary.splitCount} módulos)"
        else "Actualizar aplicación verificada"
      summary.versionTransition == VersionTransitionStatus.REINSTALACION_IGUAL -> "Reinstalar paquete verificado"
      summary.isSplitBundle -> "Instalar paquete Split (${summary.splitCount} módulos)"
      else -> "Instalar paquete verificado"
    }

  TactileButton(
    onClick = onStartInstallSession,
    enabled = !(matchesCurrentPkg && sessionState.isInstalling),
    modifier = Modifier.fillMaxWidth(),
    contentPadding = CompactButtonPadding,
  ) {
    Text(text = actionLabel, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
  }
}
