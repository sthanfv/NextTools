package com.nexttools.app.service

import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import com.nexttools.app.core.proactive.ProactiveCheckRunner
import com.nexttools.app.core.proactive.ProactiveMonitorPolicy
import com.nexttools.app.data.storage.AlertPreferencesRepository
import java.util.concurrent.ConcurrentHashMap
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
 * Aísla un [CoroutineScope] por `jobId` para impedir colisiones si coinciden varios trabajos,
 * reprograma Wi-Fi con latencia mínima estricta ([ProactiveMonitorPolicy.WIFI_JOB_MIN_LATENCY_MS])
 * y cancela todo limpiamente en `finally`, `onStopJob` y `onDestroy`.
 */
class NextToolsProactiveJobService : JobService() {

  private val activeScopes = ConcurrentHashMap<Int, CoroutineScope>()

  override fun onStartJob(params: JobParameters): Boolean {
    val jobId = params.jobId
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    activeScopes.put(jobId, scope)?.cancel()
    scope.launch {
      try {
        withTimeoutOrNull(JOB_TIMEOUT_MS) {
          when (jobId) {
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
        activeScopes.remove(jobId, scope)
        scope.cancel()
        jobFinished(params, false)
      }
    }
    return true
  }

  override fun onStopJob(params: JobParameters): Boolean {
    activeScopes.remove(params.jobId)?.cancel()
    return false
  }

  override fun onDestroy() {
    val snapshot = activeScopes.values.toList()
    activeScopes.clear()
    snapshot.forEach { it.cancel() }
    super.onDestroy()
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
