package com.nexttools.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.VpnService
import androidx.core.content.ContextCompat
import com.nexttools.app.data.network.LocalFirewallRepository
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Receptor interno no exportado que restaura el cortafuegos local cuando el usuario actualiza
 * el APK (`MY_PACKAGE_REPLACED`) o tras desbloquear el dispositivo (`BOOT_COMPLETED`), siempre que
 * el usuario hubiera dejado el bloqueo activo y el consentimiento VPN ya estuviera concedido.
 *
 * Respeta las restricciones de Android 12–16 capturando fallos de inicio en segundo plano sin crashear;
 * si el fabricante bloquea el reinicio automático, NextTools lo reanuda al abrir la app.
 */
class FirewallPersistenceReceiver : BroadcastReceiver() {

  override fun onReceive(context: Context, intent: Intent?) {
    val action = intent?.action ?: return
    val isRestoreTrigger =
      action == Intent.ACTION_MY_PACKAGE_REPLACED || action == Intent.ACTION_BOOT_COMPLETED
    if (!isRestoreTrigger || !restoreInFlight.compareAndSet(false, true)) return

    val appContext = context.applicationContext
    val pendingResult = goAsync()
    Thread(
      {
        try {
          val shouldRestore = LocalFirewallRepository.shouldRestoreFirewallOnRestart(appContext)
          if (!shouldRestore) return@Thread
          val blocked = LocalFirewallRepository.loadPersistedBlockedPackages(appContext)
          if (blocked.isEmpty()) return@Thread
          if (runCatching { VpnService.prepare(appContext) }.getOrNull() != null) return@Thread

          val startIntent =
            Intent(appContext, LocalFirewallVpnService::class.java).apply {
              this.action = LocalFirewallVpnService.ACTION_START
              putStringArrayListExtra(
                LocalFirewallVpnService.EXTRA_BLOCKED_PACKAGES,
                ArrayList(blocked),
              )
            }
          runCatching { ContextCompat.startForegroundService(appContext, startIntent) }
        } finally {
          restoreInFlight.set(false)
          pendingResult.finish()
        }
      },
      "NextTools-FirewallRestore",
    ).apply { isDaemon = true }.start()
  }

  private companion object {
    val restoreInFlight = AtomicBoolean(false)
  }
}
