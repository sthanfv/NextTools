package com.nexttools.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.VpnService
import androidx.core.content.ContextCompat
import com.nexttools.app.data.network.LocalFirewallRepository
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Receptor interno no exportado que restaura el cortafuegos local cuando el usuario actualiza
 * el APK (`MY_PACKAGE_REPLACED`) o tras desbloquear el dispositivo (`BOOT_COMPLETED`), siempre que
 * el usuario hubiera dejado el bloqueo activo y el consentimiento VPN ya estuviera concedido.
 *
 * Respeta las restricciones de Android 12–16 usando un ejecutor daemon acotado con timeout;
 * si el sistema impide el inicio automático en segundo plano, informa el estado para reanudar
 * inmediatamente al abrir NextTools.
 */
class FirewallPersistenceReceiver : BroadcastReceiver() {

  override fun onReceive(context: Context, intent: Intent?) {
    val action = intent?.action ?: return
    val isRestoreTrigger =
      action == Intent.ACTION_MY_PACKAGE_REPLACED || action == Intent.ACTION_BOOT_COMPLETED
    if (!isRestoreTrigger || !restoreInFlight.compareAndSet(false, true)) return

    val appContext = context.applicationContext
    val pendingResult = goAsync()
    try {
      val future =
        restoreExecutor.submit {
          if (action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            runCatching {
              val stageDir = java.io.File(appContext.cacheDir, "apk_stage")
              stageDir.listFiles()?.forEach { file ->
                if (file.isFile && file.name.startsWith("self_update_")) {
                  runCatching { file.delete() }
                }
              }
            }
          }
          val shouldRestore = LocalFirewallRepository.shouldRestoreFirewallOnRestart(appContext)
          if (!shouldRestore) return@submit
          val blocked = LocalFirewallRepository.loadPersistedBlockedPackages(appContext)
          if (blocked.isEmpty()) return@submit
          if (runCatching { VpnService.prepare(appContext) }.getOrNull() != null) return@submit

          val startIntent =
            Intent(appContext, LocalFirewallVpnService::class.java).apply {
              this.action = LocalFirewallVpnService.ACTION_START
              putStringArrayListExtra(
                LocalFirewallVpnService.EXTRA_BLOCKED_PACKAGES,
                ArrayList(blocked),
              )
            }
          val started = runCatching { ContextCompat.startForegroundService(appContext, startIntent) }.isSuccess
          if (!started) {
            LocalFirewallRepository.updateRuntimeStatus(
              active = false,
              message = "Android pausó la reactivación automática tras reiniciar. Abre NextTools para reanudar el bloqueo.",
            )
          }
        }

      watchdogExecutor.execute {
        try {
          runCatching { future.get(RESTORE_TIMEOUT_MS, TimeUnit.MILLISECONDS) }
            .onFailure { future.cancel(true) }
        } finally {
          restoreInFlight.set(false)
          pendingResult.finish()
        }
      }
    } catch (_: Throwable) {
      restoreInFlight.set(false)
      pendingResult.finish()
    }
  }

  private companion object {
    const val RESTORE_TIMEOUT_MS = 4_000L
    val restoreInFlight = AtomicBoolean(false)
    val restoreExecutor: ExecutorService =
      Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "NextTools-FirewallRestore").apply { isDaemon = true }
      }
    val watchdogExecutor: ExecutorService =
      Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "NextTools-FirewallWatchdog").apply { isDaemon = true }
      }
  }
}
