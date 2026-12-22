package com.nexttools.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInstaller
import android.os.Build
import com.nexttools.app.NextToolsApplication
import com.nexttools.app.core.notification.NotificationDestination
import com.nexttools.app.core.notification.ProactiveNotificationPublisher
import com.nexttools.app.data.security.ApkPreInstallVerifier
import com.nexttools.app.data.security.ApkSessionInstallerEngine
import com.nexttools.app.data.security.ExternalApkArchiveInspector
import java.util.concurrent.Executors

/**
 * Receptor explícito no exportado (`android:exported="false"`) que procesa el resultado asíncrono
 * de `PackageInstaller.Session.commit` cumpliendo las restricciones de `PendingIntent.FLAG_MUTABLE`
 * de Android 14–17 (`targetSdk = 37`):
 * - Valida que `Intent.EXTRA_INTENT` en `STATUS_PENDING_USER_ACTION` pertenezca exclusivamente a una
 *   actividad del sistema Android antes de abrir el diálogo oficial de confirmación.
 * - Actualiza el estado reactivo de la pantalla, purga temporales en hilo IO (`goAsync`) y notifica
 *   si la operación concluyó en segundo plano.
 */
class ApkInstallStatusReceiver : BroadcastReceiver() {

  override fun onReceive(context: Context, intent: Intent?) {
    if (intent == null || intent.action != ACTION_INSTALL_STATUS) return

    val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
    val sessionId = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1)
    val rawMessage = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
    val targetPkg =
      intent.getStringExtra(EXTRA_TARGET_PACKAGE)
        ?: intent.getStringExtra(PackageInstaller.EXTRA_PACKAGE_NAME)
    val targetLabel = intent.getStringExtra(EXTRA_TARGET_LABEL)?.takeIf { it.isNotBlank() } ?: targetPkg ?: "Paquete APK"

    if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
      val confirmIntent = extractConfirmationIntent(intent)
      if (confirmIntent != null && isTrustedSystemConfirmationIntent(context, confirmIntent)) {
        ApkSessionInstallerEngine.onPendingUserConfirmation(sessionId, targetPkg)
        confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(confirmIntent) }.onFailure {
          ProactiveNotificationPublisher.notifyInstallPromptFallback(
            context = context,
            title = "Confirmación requerida para instalar $targetLabel",
            body = "Abre NextTools para confirmar la instalación en la ventana oficial de Android.",
          )
        }
      } else {
        ApkSessionInstallerEngine.onInstallCompleted(
          context = context,
          sessionId = sessionId,
          packageName = targetPkg,
          succeeded = false,
          spanishMessage = "Se bloqueó una solicitud de confirmación no reconocida por seguridad.",
          purgeSynchronously = false,
        )
      }
      return
    }

    val succeeded = status == PackageInstaller.STATUS_SUCCESS
    val spanishMessage = ApkPreInstallVerifier.translateInstallerStatusToSpanish(status, rawMessage)
    ApkSessionInstallerEngine.onInstallCompleted(
      context = context,
      sessionId = sessionId,
      packageName = targetPkg,
      succeeded = succeeded,
      spanishMessage = spanishMessage,
      purgeSynchronously = false,
    )

    if (succeeded) {
      val appCtx = context.applicationContext
      val pendingResult = goAsync()
      runCatching {
        cleanupExecutor.execute {
          try {
            ExternalApkArchiveInspector.purgeStagedApks(appCtx)
          } finally {
            pendingResult.finish()
          }
        }
      }.onFailure { pendingResult.finish() }
    }

    val container = (context.applicationContext as? NextToolsApplication)?.container
    if (container != null) {
      container.notificationHelper.notifyLongTaskResult(
        notificationId = (sessionId and 0x0FFFFFFF).coerceAtLeast(4800),
        title = if (succeeded) "$targetLabel instalada correctamente" else "No se instaló $targetLabel",
        body = spanishMessage,
        destination = NotificationDestination.ESCUDO,
        hasWarnings = !succeeded,
        isError = !succeeded && status != PackageInstaller.STATUS_FAILURE_ABORTED,
        durationMs = 5_000L,
      )
    }
  }

  private fun extractConfirmationIntent(source: Intent): Intent? =
    runCatching {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        source.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
      } else {
        @Suppress("DEPRECATION")
        source.getParcelableExtra(Intent.EXTRA_INTENT)
      }
    }.getOrNull()

  /**
   * Defensa OWASP contra redirección de Intent: garantiza que la Activity de confirmación provenga
   * exclusivamente de un paquete del sistema Android (`FLAG_SYSTEM` o `FLAG_UPDATED_SYSTEM_APP`).
   */
  private fun isTrustedSystemConfirmationIntent(context: Context, candidate: Intent): Boolean =
    runCatching {
      @Suppress("DEPRECATION")
      val resolved = context.packageManager.resolveActivity(candidate, 0) ?: return false
      val flags = resolved.activityInfo?.applicationInfo?.flags ?: return false
      val isSystem =
        (flags and ApplicationInfo.FLAG_SYSTEM) != 0 ||
          (flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
      isSystem
    }.getOrDefault(false)

  companion object {
    const val ACTION_INSTALL_STATUS = "com.nexttools.app.action.PACKAGE_INSTALL_STATUS"
    const val EXTRA_TARGET_PACKAGE = "extra_target_package"
    const val EXTRA_TARGET_LABEL = "extra_target_label"
    private val cleanupExecutor =
      Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "NextTools-ApkStageCleanup").apply { isDaemon = true }
      }
  }
}
