package com.nexttools.app.service

import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import com.nexttools.app.core.proactive.ProactiveCheckRunner
import com.nexttools.app.core.proactive.ProactiveMonitorPolicy
import com.nexttools.app.data.storage.AlertPreferencesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Servicio ultra-ligero basado en [JobService] nativo que implementa el principio:
 * "despertar, revisar en milisegundos, avisar solo si aporta valor y apagarse de inmediato".
 *
 * Reprograma el chequeo de red Wi-Fi con latencia mínima estricta ([ProactiveMonitorPolicy.WIFI_JOB_MIN_LATENCY_MS])
 * para garantizar cero bucles de ejecución y consumo despreciable de batería.
 */
class NextToolsProactiveJobService : JobService() {

  private var serviceScope: CoroutineScope? = null

  override fun onStartJob(params: JobParameters): Boolean {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    serviceScope = scope
    scope.launch {
      try {
        withTimeoutOrNull(JOB_TIMEOUT_MS) {
          when (params.jobId) {
            ProactiveScheduler.JOB_ID_WIFI_CHECK -> {
              ProactiveCheckRunner.runWifiCheck(applicationContext)
              rescheduleWifiCheckIfEnabled()
            }
            ProactiveScheduler.JOB_ID_PERIODIC_HEALTH -> {
              ProactiveCheckRunner.runPeriodicHealthCheck(applicationContext)
              rescheduleWifiCheckIfEnabled()
            }
          }
        }
      } finally {
        jobFinished(params, false)
      }
    }
    return true
  }

  override fun onStopJob(params: JobParameters): Boolean {
    serviceScope?.cancel()
    serviceScope = null
    return false
  }

  private fun rescheduleWifiCheckIfEnabled() {
    val config = AlertPreferencesRepository(applicationContext).loadConfig()
    if (!config.proactiveWifiCheckEnabled) return
    val scheduler = getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
    ProactiveScheduler.scheduleNextWifiCheck(
      scheduler = scheduler,
      component = ComponentName(applicationContext, NextToolsProactiveJobService::class.java),
      minLatencyMs = ProactiveMonitorPolicy.WIFI_JOB_MIN_LATENCY_MS,
    )
  }

  private companion object {
    const val JOB_TIMEOUT_MS = 8_000L
  }
}
