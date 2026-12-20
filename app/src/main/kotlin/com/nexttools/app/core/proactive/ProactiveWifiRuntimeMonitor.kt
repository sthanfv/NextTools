package com.nexttools.app.core.proactive

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Monitor reactivo en memoria (0 % servicios en segundo plano) que detecta cambios de red Wi-Fi
 * de forma instantánea mientras el proceso de NextTools ya se encuentra vivo, complementando a
 * `JobScheduler` cuando el proceso no está en RAM.
 *
 * Se registra únicamente si el usuario activó el interruptor `proactiveWifiCheckEnabled` y se
 * desregistra de inmediato al desactivarlo.
 */
object ProactiveWifiRuntimeMonitor {

  private const val SETTLE_DEBOUNCE_MS = 2_500L

  private val registered = AtomicBoolean(false)
  private val monitorScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private var debounceJob: Job? = null
  private var activeCallback: ConnectivityManager.NetworkCallback? = null

  fun syncRegistration(context: Context, enabled: Boolean) {
    val appCtx = context.applicationContext
    val cm = appCtx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return

    if (enabled) {
      if (!registered.compareAndSet(false, true)) return
      val request =
        NetworkRequest.Builder()
          .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
          .build()
      val callback =
        object : ConnectivityManager.NetworkCallback() {
          override fun onAvailable(network: Network) {
            scheduleDebouncedWifiEvaluation(appCtx)
          }

          override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
            scheduleDebouncedWifiEvaluation(appCtx)
          }
        }
      val ok = runCatching { cm.registerNetworkCallback(request, callback) }.isSuccess
      if (ok) {
        activeCallback = callback
      } else {
        registered.set(false)
      }
    } else {
      if (!registered.compareAndSet(true, false)) return
      debounceJob?.cancel()
      debounceJob = null
      val cb = activeCallback
      activeCallback = null
      if (cb != null) {
        runCatching { cm.unregisterNetworkCallback(cb) }
      }
    }
  }

  private fun scheduleDebouncedWifiEvaluation(appCtx: Context) {
    debounceJob?.cancel()
    debounceJob =
      monitorScope.launch {
        delay(SETTLE_DEBOUNCE_MS)
        runCatching { ProactiveCheckRunner.runWifiCheck(appCtx) }
      }
  }
}
