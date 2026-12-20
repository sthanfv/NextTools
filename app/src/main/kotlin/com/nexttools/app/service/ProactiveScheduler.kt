package com.nexttools.app.service

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import com.nexttools.app.core.proactive.ProactiveMonitorPolicy
import com.nexttools.app.domain.model.LocalAlertConfig

/**
 * Coordinador ligero de tareas proactivas mediante [JobScheduler] nativo de Android.
 *
 * No mantiene servicios en primer plano ni alarmas exactas: solo programa trabajos acotados cuando
 * el usuario activa explícitamente (opt-in) cada interruptor en Ajustes de Salud.
 */
object ProactiveScheduler {

  const val JOB_ID_PERIODIC_HEALTH = 4101
  const val JOB_ID_WIFI_CHECK = 4102

  /**
   * Sincroniza la programación de `JobScheduler` con las preferencias actuales del usuario.
   * Si ambos interruptores están apagados, cancela todo trabajo pendiente.
   */
  fun syncSchedules(context: Context, config: LocalAlertConfig) {
    val appCtx = context.applicationContext
    val scheduler = appCtx.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
    val component = ComponentName(appCtx, NextToolsProactiveJobService::class.java)

    if (config.proactiveHealthCheckEnabled) {
      val alreadyScheduled = scheduler.allPendingJobs.any { it.id == JOB_ID_PERIODIC_HEALTH }
      if (!alreadyScheduled) {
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
      scheduleNextWifiCheck(scheduler, component)
    } else {
      runCatching { scheduler.cancel(JOB_ID_WIFI_CHECK) }
    }
  }

  /** Programa un único chequeo liviano para la próxima conexión Wi-Fi (sin drenaje continuo). */
  fun scheduleNextWifiCheck(scheduler: JobScheduler, component: ComponentName) {
    val builder = JobInfo.Builder(JOB_ID_WIFI_CHECK, component).setRequiresBatteryNotLow(true)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      val wifiRequest =
        NetworkRequest.Builder()
          .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
          .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
          .build()
      builder.setRequiredNetwork(wifiRequest)
    } else {
      builder.setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED)
    }
    runCatching { scheduler.schedule(builder.build()) }
  }
}
