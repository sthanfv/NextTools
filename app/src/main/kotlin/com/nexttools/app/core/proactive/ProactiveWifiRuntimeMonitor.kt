package com.nexttools.app.core.proactive

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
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
 * Se registra únicamente si el usuario activó el interruptor `proactiveWifiCheckEnabled` y
 * sincroniza el estado interno con [stateLock] fuera de las llamadas IPC a [ConnectivityManager].
 */
object ProactiveWifiRuntimeMonitor {

  private const val SETTLE_DEBOUNCE_MS = 2_500L

  private val stateLock = Any()
  private val monitorScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private var isRegistered = false
  private var debounceJob: Job? = null
  private var activeCallback: ConnectivityManager.NetworkCallback? = null

  fun syncRegistration(context: Context, enabled: Boolean) {
    val appCtx = context.applicationContext
    val cm = appCtx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return

    if (enabled) {
      val callbackToRegister =
        synchronized(stateLock) {
          if (isRegistered) return
          isRegistered = true
          object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
              scheduleDebouncedWifiEvaluation(appCtx)
            }

            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
              if (networkCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                scheduleDebouncedWifiEvaluation(appCtx)
              }
            }

            override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
              scheduleDebouncedWifiEvaluation(appCtx)
            }

            override fun onLost(network: Network) {
              synchronized(stateLock) {
                debounceJob?.cancel()
                debounceJob = null
              }
              ProactiveCheckRunner.markWifiDisconnected(appCtx)
            }
          }.also { activeCallback = it }
        }
      val request =
        NetworkRequest.Builder()
          .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
          .build()
      val ok = runCatching { cm.registerNetworkCallback(request, callbackToRegister) }.isSuccess
      if (!ok) {
        synchronized(stateLock) {
          if (activeCallback === callbackToRegister) {
            activeCallback = null
            isRegistered = false
          }
        }
      }
    } else {
      val callbackToUnregister =
        synchronized(stateLock) {
          if (!isRegistered && activeCallback == null && debounceJob == null) return
          isRegistered = false
          debounceJob?.cancel()
          debounceJob = null
          activeCallback.also { activeCallback = null }
        }
      if (callbackToUnregister != null) {
        runCatching { cm.unregisterNetworkCallback(callbackToUnregister) }
      }
    }
  }

  private fun scheduleDebouncedWifiEvaluation(appCtx: Context) {
    synchronized(stateLock) {
      if (!isRegistered) return
      debounceJob?.cancel()
      debounceJob =
        monitorScope.launch {
          delay(SETTLE_DEBOUNCE_MS)
          val stillActive = synchronized(stateLock) { isRegistered }
          if (stillActive) {
            runCatching { ProactiveCheckRunner.runWifiCheck(appCtx) }
          }
        }
    }
  }
}
