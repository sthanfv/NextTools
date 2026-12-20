package com.nexttools.app.service

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import com.nexttools.app.core.proactive.ProactiveMonitorPolicy
import com.nexttools.app.core.proactive.ProactiveWifiRuntimeMonitor
import com.nexttools.app.domain.model.LocalAlertConfig

/**
 * Coordinador ligero de tareas proactivas mediante [JobScheduler] nativo + monitor en caliente en RAM.
 *
 * No mantiene servicios en primer plano ni alarmas exactas, y aplica siempre una latencia mínima
 * (`setMinimumLatency`) al reprogramar trabajos de red para impedir bucles de ejecución continua.
 */
object ProactiveScheduler {

  const val JOB_ID_PERIODIC_HEALTH = 4101
  const val JOB_ID_WIFI_CHECK = 4102
  private const val INITIAL_WIFI_CHECK_DELAY_MS = 4_000L

  /**
   * Sincroniza la programación de `JobScheduler` y el `NetworkCallback` en memoria con las preferencias del usuario.
   */
  fun syncSchedules(context: Context, config: LocalAlertConfig) {
    val appCtx = context.applicationContext
    ProactiveWifiRuntimeMonitor.syncRegistration(appCtx, config.proactiveWifiCheckEnabled)

    val scheduler = appCtx.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
    val component = ComponentName(appCtx, NextToolsProactiveJobService::class.java)
    val pendingIds = runCatching { scheduler.allPendingJobs.map { it.id }.toSet() }.getOrDefault(emptySet())

    if (config.proactiveHealthCheckEnabled) {
      if (JOB_ID_PERIODIC_HEALTH !in pendingIds) {
        val healthJob =
          JobInfo.Builder(JOB_ID_PERIODIC_HEALTH, component)
            .setPeriodic(
              ProactiveMonitorPolicy.PERIODIC_HEALTH_INTERVAL_MS,
              ProactiveMonitorPolicy.PERIODIC_HEALTH_FLEX_MS,
            )
            .setRequiresBatteryNotLow(true)
            .setPersisted(true)
            .build()
        runCatching { scheduler.schedule(healthJob) }
      }
    } else {
      runCatching { scheduler.cancel(JOB_ID_PERIODIC_HEALTH) }
    }

    if (config.proactiveWifiCheckEnabled) {
      if (JOB_ID_WIFI_CHECK !in pendingIds) {
        scheduleNextWifiCheck(
          scheduler = scheduler,
          component = component,
          minLatencyMs = INITIAL_WIFI_CHECK_DELAY_MS,
        )
      }
    } else {
      runCatching { scheduler.cancel(JOB_ID_WIFI_CHECK) }
    }
  }

  /**
   * Programa el siguiente chequeo Wi-Fi con latencia mínima garantizada (`setMinimumLatency`) para que Android
   * jamás dispare el trabajo en bucle cerrado mientras la misma red Wi-Fi permanece conectada.
   */
  fun scheduleNextWifiCheck(
    scheduler: JobScheduler,
    component: ComponentName,
    minLatencyMs: Long = ProactiveMonitorPolicy.WIFI_JOB_MIN_LATENCY_MS,
  ) {
    val safeLatency = minLatencyMs.coerceAtLeast(INITIAL_WIFI_CHECK_DELAY_MS)
    val builder =
      JobInfo.Builder(JOB_ID_WIFI_CHECK, component)
        .setMinimumLatency(safeLatency)
        .setRequiresBatteryNotLow(true)
        .setPersisted(true)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      val wifiRequest =
        NetworkRequest.Builder()
          .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
          .build()
      builder.setRequiredNetwork(wifiRequest)
    } else {
      builder.setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED)
    }
    runCatching { scheduler.schedule(builder.build()) }
  }
}
