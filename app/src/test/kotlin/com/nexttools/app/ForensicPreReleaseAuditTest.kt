package com.nexttools.app

import com.nexttools.app.core.execution.ResourceBudgetGovernor
import com.nexttools.app.core.execution.ResourceTier
import com.nexttools.app.core.execution.TaskLane
import com.nexttools.app.core.execution.TaskOrchestrator
import com.nexttools.app.core.privilege.PowerRootGuard
import com.nexttools.app.core.privilege.ShizukuShellUserService
import com.nexttools.app.data.hardware.DeepBatteryDiagnosticsEngine
import com.nexttools.app.data.hardware.PowerConsumptionMonitorEngine
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pruebas forenses de regresión previas al despliegue en GitHub:
 * demuestran que cada fallo crítico/alto detectado durante la auditoría permanece cerrado.
 */
class ForensicPreReleaseAuditTest {

  @Test
  fun powerRootGuardRejectsDotTraversalHiddenAndLeadingDashPayloads() {
    val maliciousPaths =
      listOf(
        "/data/local/tmp/.",
        "/data/anr/.",
        "/data/local/tmp/..",
        "/data/local/tmp/-rf",
        "/data/local/tmp/--no-preserve-root",
        "/data/local/tmp/.hidden_link",
        "/data/anr/.nomedia",
        "/data/local/tmp/ok\\nrm",
        "/data/local/tmp/null\u0000byte",
        "/data/media/0/Android/data/..",
        "/system/bin/sh",
      )
    maliciousPaths.forEach { payload ->
      assertFalse("Payload peligroso debía ser bloqueado: $payload", PowerRootGuard.isSafeOrphanPath(payload))
    }

    assertTrue(PowerRootGuard.isSafeOrphanPath("/data/anr/anr_2026-01-01-12-00-00.txt"))
    assertTrue(PowerRootGuard.isSafeOrphanPath("/data/local/tmp/temp_trace_01.log"))
    assertTrue(PowerRootGuard.isSafeOrphanPath("/data/media/0/Android/data/com.example.unused"))
  }

  @Test
  fun resourceBudgetGovernorTriggersEmergencyThrottleAtZeroAvailableRam() {
    val budget =
      ResourceBudgetGovernor.evaluateBudget(
        availRamMb = 0L,
        totalRamMb = 4096L,
        isSystemLowMemory = false,
        isLowRamDevice = false,
        heapUsageRatio = 0.25f,
        thermalStatus = 0,
        isPowerSaveMode = false,
        recentTrimLevel = 0,
      )
    assertEquals(ResourceTier.EMERGENCY_THROTTLE, budget.tier)
    assertFalse(budget.allowHeavyTasks)
    assertEquals(0, budget.maxGlobalConcurrentTasks)
  }

  @Test
  fun shizukuOutputAccumulatorPreservesAlarmStatsAfterLargePrefix() {
    val mode = ShizukuShellUserService.resolveCaptureMode(arrayOf("dumpsys", "alarm"))
    assertEquals(ShizukuShellUserService.OutputCaptureMode.DUMPSYS_ALARM_TAIL_STATS, mode)

    val accumulator = ShizukuShellUserService.BoundedOutputAccumulator(mode)
    // Simulamos > 120 KB de historial previo que antes truncaba silenciosamente a los 64 KB
    val filler = "  RTC_WAKEUP #1: Alarm{12345678 type 0 origWhen 99999999999 com.android.systemui}"
    repeat(1800) {
      accumulator.appendLine(filler)
    }
    accumulator.appendLine("Alarm Stats:")
    accumulator.appendLine("  u0a214:com.heavy.tracker +4m12s running, 78 wakeups:")
    accumulator.appendLine("  u0a301:com.chat.sync +52s running, 29 wakeups:")

    val captured = accumulator.build()
    assertTrue("Debe conservar la sección Alarm Stats", captured.contains("Alarm Stats:"))
    val drainers = DeepBatteryDiagnosticsEngine.parseTopAlarmWakeupDrainers(captured)
    assertEquals(2, drainers.size)
    assertEquals("com.heavy.tracker", drainers.first().packageName)
    assertEquals(78, drainers.first().wakeupsCount)

    val wakeups = PowerConsumptionMonitorEngine.convertAlarmDrainersToWakeupItems(drainers)
    assertEquals(2, wakeups.size)
  }

  @Test
  fun cancelHeavyBackgroundLanesAlsoCancelsPrivilegeLaneAndDeduplicatesOomCleanup() = runBlocking {
    val cleanupCalls = AtomicInteger(0)
    val orchestrator =
      TaskOrchestrator(
        onEmergencyMemoryCleanup = { cleanupCalls.incrementAndGet() },
      )

    val started = CompletableDeferred<Unit>()
    val cancelled = CompletableDeferred<Boolean>()
    val privilegeJob =
      orchestrator.launchTracked(
        scope = this,
        lane = TaskLane.PRIVILEGE,
        timeoutMs = 10_000L,
        operationLabel = "Prueba PRIVILEGE pesada",
      ) {
        started.complete(Unit)
        try {
          delay(10_000L)
          cancelled.complete(false)
        } catch (ce: CancellationException) {
          cancelled.complete(true)
          throw ce
        }
      }

    started.await()
    orchestrator.cancelHeavyBackgroundLanes()
    privilegeJob.join()
    assertTrue("El carril PRIVILEGE debe cancelarse en limpieza de emergencia", cancelled.await())

    val oomJob =
      orchestrator.launchTracked(
        scope = this,
        lane = TaskLane.STORAGE,
        timeoutMs = 5_000L,
        maxRetries = 0,
        operationLabel = "Simulación OOM",
      ) {
        throw OutOfMemoryError("Simulación controlada de falta de memoria")
      }
    oomJob.join()
    assertEquals("La limpieza de emergencia solo debe dispararse una vez por OOM", 1, cleanupCalls.get())
  }
}
