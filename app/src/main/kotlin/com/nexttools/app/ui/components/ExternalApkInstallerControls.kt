package com.nexttools.app.ui.components

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Parcelable
import android.provider.Settings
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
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
import com.nexttools.app.MainActivity
import com.nexttools.app.core.share.IncomingShareIntentResolver
import com.nexttools.app.data.security.ApkSessionInstallerEngine
import com.nexttools.app.data.security.SignatureTrustStatus
import com.nexttools.app.data.security.VersionTransitionStatus
import com.nexttools.app.domain.model.ExternalApkAuditSummary

/**
 * Política pura (100 % verificable en JVM) para delegar un paquete externo al instalador del sistema,
 * guiar la eliminación de valores predeterminados y explicar la privacidad de consultas en VirusTotal.
 */
object ExternalApkSystemHandoffPolicy {

  const val SYSTEM_INSTALLER_BUTTON_LABEL = "Abrir con instalador del sistema"
  const val SYSTEM_INSTALLER_CHOOSER_TITLE = "Elegir instalador"
  const val OPEN_APP_DEFAULTS_BUTTON_LABEL = "Abrir ajustes de NextTools"
  const val DEFAULT_APP_HINT_TEXT =
    "¿Se abre siempre aquí? Ajustes → Aplicaciones → NextTools → Abrir de forma predeterminada → Borrar valores predeterminados"
  const val VIRUSTOTAL_PRIVACY_NOTE =
    "VirusTotal solo muestra archivos ya subidos. Si aparece «Item not found», es normal: NextTools no sube tu archivo por privacidad."

  /** Verifica que exista un `Uri` seguro (`content://`) apto para delegarse al selector de instaladores. */
  fun canLaunchSystemInstaller(sourceUriString: String?): Boolean =
    IncomingShareIntentResolver.isSafeShareUri(sourceUriString)

  /** Determina el tipo MIME más adecuado para delegar el archivo original al instalador del sistema. */
  fun resolveSystemInstallerMimeType(fileName: String, isSplitBundle: Boolean): String {
    val cleanName = fileName.trim()
    return when {
      !isSplitBundle && cleanName.endsWith(".apk", ignoreCase = true) ->
        IncomingShareIntentResolver.MIME_ANDROID_APK
      cleanName.endsWith(".apkm", ignoreCase = true) ->
        IncomingShareIntentResolver.MIME_APKM_BUNDLE
      cleanName.endsWith(".xapk", ignoreCase = true) ->
        IncomingShareIntentResolver.MIME_XAPK_BUNDLE
      else -> IncomingShareIntentResolver.MIME_ANDROID_APK
    }
  }

  /** Construye el `Uri` `package:<paquete>` para abrir los detalles de la app en Ajustes de Android. */
  fun buildAppDetailsPackageUri(packageName: String): String = "package:${packageName.trim()}"
}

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
  val appCtx = remember(context) { context.applicationContext }
  val currentOnNotify by rememberUpdatedState(onNotify)
  val sessionState by ApkSessionInstallerEngine.sessionState.collectAsStateWithLifecycle()
  val installerCompiled = remember { ApkSessionInstallerEngine.isDirectInstallerEnabledInBuild() }
  var hasInstallPermission by remember(appCtx) {
    mutableStateOf(ApkSessionInstallerEngine.canRequestPackageInstalls(appCtx))
  }
  var lastNotifiedSessionKey by rememberSaveable(summary.auditItem.packageName) { mutableStateOf("") }

  DisposableEffect(lifecycleOwner, appCtx) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME) {
        hasInstallPermission = ApkSessionInstallerEngine.canRequestPackageInstalls(appCtx)
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  val matchesCurrentPkg = sessionState.targetPackageName == summary.auditItem.packageName
  // Emite un único mensaje flotante (Snackbar) por resultado terminal evitando duplicados al minimizar o cambiar de pestaña
  LaunchedEffect(matchesCurrentPkg, sessionState.sessionId, sessionState.isSuccess, sessionState.isError, sessionState.statusMessage) {
    val msg = sessionState.statusMessage
    val isTerminal = sessionState.isSuccess || sessionState.isError
    val sessionKey = "${sessionState.sessionId}:${sessionState.isSuccess}:${sessionState.isError}:$msg"
    val hasNewTerminalMsg = isTerminal && !msg.isNullOrBlank() && sessionKey != lastNotifiedSessionKey
    if (matchesCurrentPkg && hasNewTerminalMsg) {
      lastNotifiedSessionKey = sessionKey
      currentOnNotify(msg.orEmpty())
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

/**
 * Bloque de escape permanente para usuarios que dejaron NextTools como app predeterminada ("Siempre")
 * para archivos `.apk`: ofrece delegar al instalador del sistema mediante selector (`createChooser`)
 * y un acceso directo a los detalles de la app en Ajustes para borrar valores predeterminados.
 */
@Composable
internal fun ExternalApkSystemInstallerEscapeSection(
  context: Context,
  summary: ExternalApkAuditSummary,
  onNotify: (String) -> Unit,
) {
  val hasOriginalUri = ExternalApkSystemHandoffPolicy.canLaunchSystemInstaller(summary.sourceUriString)
  if (hasOriginalUri) {
    TactileOutlinedButton(
      onClick = { launchSystemApkInstaller(context = context, summary = summary, onNotify = onNotify) },
      modifier = Modifier.fillMaxWidth(),
      contentPadding = CompactButtonPadding,
    ) {
      Text(
        text = ExternalApkSystemHandoffPolicy.SYSTEM_INSTALLER_BUTTON_LABEL,
        style = MaterialTheme.typography.labelLarge,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
    Spacer(modifier = Modifier.height(8.dp))
  }

  Text(
    text = ExternalApkSystemHandoffPolicy.DEFAULT_APP_HINT_TEXT,
    style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
  )
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.Start,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    TactileTextButton(
      onClick = { openNextToolsAppDetails(context = context, onNotify = onNotify) },
    ) {
      Text(
        text = ExternalApkSystemHandoffPolicy.OPEN_APP_DEFAULTS_BUTTON_LABEL,
        style = MaterialTheme.typography.labelMedium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

/**
 * Lanza `Intent.createChooser` con el `Uri` original para delegar la instalación al instalador del sistema
 * u otra app compatible, excluyendo a `MainActivity` de NextTools para evitar abrir nuevamente esta tarjeta.
 */
internal fun launchSystemApkInstaller(
  context: Context,
  summary: ExternalApkAuditSummary,
  onNotify: (String) -> Unit,
) {
  val rawUri =
    summary.sourceUriString?.takeIf { ExternalApkSystemHandoffPolicy.canLaunchSystemInstaller(it) }
  if (rawUri == null) {
    onNotify("No se encontró el archivo original para enviarlo al instalador del sistema.")
    return
  }
  val mimeType =
    ExternalApkSystemHandoffPolicy.resolveSystemInstallerMimeType(
      fileName = summary.fileName,
      isSplitBundle = summary.isSplitBundle,
    )
  val uri = Uri.parse(rawUri)
  val viewIntent =
    Intent(Intent.ACTION_VIEW).apply {
      setDataAndType(uri, mimeType)
      clipData = ClipData.newRawUri(summary.fileName, uri)
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
  val chooser =
    Intent.createChooser(viewIntent, ExternalApkSystemHandoffPolicy.SYSTEM_INSTALLER_CHOOSER_TITLE).apply {
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      val excludedComponents: Array<Parcelable> =
        arrayOf(ComponentName(context.packageName, MainActivity::class.java.name))
      putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, excludedComponents)
    }
  try {
    context.startActivity(chooser)
  } catch (_: ActivityNotFoundException) {
    onNotify("No se encontró otro instalador compatible en este dispositivo.")
  } catch (_: SecurityException) {
    onNotify("El origen del archivo bloqueó reenviar el acceso. Ábrelo desde tu gestor o borra los valores predeterminados.")
  } catch (_: Exception) {
    onNotify("No se pudo abrir el instalador del sistema para este archivo.")
  }
}

/** Abre la pantalla de detalles de NextTools en Ajustes de Android para borrar valores predeterminados. */
internal fun openNextToolsAppDetails(
  context: Context,
  onNotify: (String) -> Unit,
) {
  val detailsIntent =
    Intent(
      Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
      Uri.parse(ExternalApkSystemHandoffPolicy.buildAppDetailsPackageUri(context.packageName)),
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
  runCatching { context.startActivity(detailsIntent) }.onFailure {
    onNotify("No se pudo abrir la pantalla de ajustes de la aplicación.")
  }
}
