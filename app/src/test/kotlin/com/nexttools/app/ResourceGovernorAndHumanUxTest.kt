package com.nexttools.app

import android.content.ComponentCallbacks2
import com.nexttools.app.core.execution.ExecutionFailureKind
import com.nexttools.app.core.execution.FailureClassifier
import com.nexttools.app.core.execution.ResourceBudget
import com.nexttools.app.core.execution.ResourceBudgetGovernor
import com.nexttools.app.core.execution.ResourceProtectionException
import com.nexttools.app.core.execution.ResourceTier
import com.nexttools.app.core.execution.TaskLane
import com.nexttools.app.core.execution.TaskOrchestrator
import com.nexttools.app.core.notification.SystemNotificationHelper
import com.nexttools.app.domain.insights.HumanFriendlyLabels
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pruebas unitarias JVM para el gobernador adaptativo de RAM/calor ([ResourceBudgetGovernor]),
 * blindaje anti-OOM / anti-cascada en [TaskOrchestrator] y traducción a lenguaje cotidiano
 * ([HumanFriendlyLabels]).
 */
class ResourceGovernorAndHumanUxTest {

  @Test
  fun evaluateBudget_calculaCorrectamenteNivelesNormalConservadorYEmergencia() {
    val normal =
      ResourceBudgetGovernor.evaluateBudget(
        availRamMb = 2200L,
        totalRamMb = 6144L,
        isSystemLowMemory = false,
        isLowRamDevice = false,
        heapUsageRatio = 0.35f,
        thermalStatus = ResourceBudgetGovernor.THERMAL_NONE,
        isPowerSaveMode = false,
      )
    assertEquals(ResourceTier.NORMAL, normal.tier)
    assertTrue(normal.allowHeavyTasks)
    assertEquals(2, normal.maxGlobalConcurrentTasks)

    val conservativeLowRam =
      ResourceBudgetGovernor.evaluateBudget(
        availRamMb = 900L,
        totalRamMb = 3072L,
        isSystemLowMemory = false,
        isLowRamDevice = true,
        heapUsageRatio = 0.40f,
        thermalStatus = ResourceBudgetGovernor.THERMAL_NONE,
        isPowerSaveMode = false,
      )
    assertEquals(ResourceTier.CONSERVATIVE, conservativeLowRam.tier)
    assertTrue(conservativeLowRam.allowHeavyTasks)
    assertEquals(1, conservativeLowRam.maxGlobalConcurrentTasks)
    assertTrue(conservativeLowRam.yieldPauseMs > 0L)

    val conservativePowerSave =
      ResourceBudgetGovernor.evaluateBudget(
        availRamMb = 1800L,
        totalRamMb = 6144L,
        isSystemLowMemory = false,
        isLowRamDevice = false,
        heapUsageRatio = 0.30f,
        thermalStatus = ResourceBudgetGovernor.THERMAL_NONE,
        isPowerSaveMode = true,
      )
    assertEquals(ResourceTier.CONSERVATIVE, conservativePowerSave.tier)
    assertEquals(1, conservativePowerSave.maxGlobalConcurrentTasks)

    val emergencyLowMem =
      ResourceBudgetGovernor.evaluateBudget(
        availRamMb = 180L,
        totalRamMb = 4096L,
        isSystemLowMemory = true,
        isLowRamDevice = false,
        heapUsageRatio = 0.50f,
        thermalStatus = ResourceBudgetGovernor.THERMAL_NONE,
        isPowerSaveMode = false,
      )
    assertEquals(ResourceTier.EMERGENCY_THROTTLE, emergencyLowMem.tier)
    assertFalse(emergencyLowMem.allowHeavyTasks)
    assertEquals(0, emergencyLowMem.maxGlobalConcurrentTasks)

    val emergencyThermal =
      ResourceBudgetGovernor.evaluateBudget(
        availRamMb = 2000L,
        totalRamMb = 8192L,
        isSystemLowMemory = false,
        isLowRamDevice = false,
        heapUsageRatio = 0.25f,
        thermalStatus = ResourceBudgetGovernor.THERMAL_CRITICAL,
        isPowerSaveMode = false,
      )
    assertEquals(ResourceTier.EMERGENCY_THROTTLE, emergencyThermal.tier)
    assertFalse(emergencyThermal.allowHeavyTasks)

    val emergencyHeap =
      ResourceBudgetGovernor.evaluateBudget(
        availRamMb = 2000L,
        totalRamMb = 8192L,
        isSystemLowMemory = false,
        isLowRamDevice = false,
        heapUsageRatio = 0.90f,
        thermalStatus = ResourceBudgetGovernor.THERMAL_NONE,
        isPowerSaveMode = false,
      )
    assertEquals(ResourceTier.EMERGENCY_THROTTLE, emergencyHeap.tier)
    assertFalse(emergencyHeap.allowHeavyTasks)
  }

  @Test
  @Suppress("DEPRECATION")
  fun shouldCancelHeavyBackgroundTasks_reaccionaSoloAntePresionRealDeMemoria() {
    assertTrue(
      ResourceBudgetGovernor.shouldCancelHeavyBackgroundTasks(
        ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW,
      ),
    )
    assertTrue(
      ResourceBudgetGovernor.shouldCancelHeavyBackgroundTasks(
        ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL,
      ),
    )
    assertTrue(
      ResourceBudgetGovernor.shouldCancelHeavyBackgroundTasks(
        ComponentCallbacks2.TRIM_MEMORY_COMPLETE,
      ),
    )
    assertFalse(
      ResourceBudgetGovernor.shouldCancelHeavyBackgroundTasks(
        ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN,
      ),
    )
  }

  @Test
  fun taskOrchestrator_serializaCarrilesPesadosEnModoConservadorYRechazaEnEmergencia() = runBlocking {
    val conservativeOrchestrator =
      TaskOrchestrator(
        budgetProvider = { ResourceBudget.conservative("Memoria ajustada") },
      )
    val runningNow = AtomicInteger(0)
    val peakConcurrent = AtomicInteger(0)

    val jobA =
      async {
        conservativeOrchestrator.execute(lane = TaskLane.STORAGE, timeoutMs = 4_000L) {
          val active = runningNow.incrementAndGet()
          peakConcurrent.updateAndGet { maxOf(it, active) }
          delay(120L)
          runningNow.decrementAndGet()
          "storage-ok"
        }
      }
    val jobB =
      async {
        conservativeOrchestrator.execute(lane = TaskLane.SECURITY, timeoutMs = 4_000L) {
          val active = runningNow.incrementAndGet()
          peakConcurrent.updateAndGet { maxOf(it, active) }
          delay(120L)
          runningNow.decrementAndGet()
          "security-ok"
        }
      }

    val results = awaitAll(jobA, jobB)
    assertEquals(listOf("storage-ok", "security-ok"), results)
    assertEquals(
      "En modo conservador no deben correr más de 1 tarea pesada simultánea",
      1,
      peakConcurrent.get(),
    )
    assertEquals(0, conservativeOrchestrator.activeHeavyTaskCount())

    val emergencyOrchestrator =
      TaskOrchestrator(
        budgetProvider = { ResourceBudget.emergency("El teléfono está caliente") },
      )
    var attempts = 0
    var thrown: Throwable? = null
    try {
      emergencyOrchestrator.execute(lane = TaskLane.NETWORK, timeoutMs = 2_000L, maxRetries = 2) {
        attempts++
        "no-debe-correr"
      }
    } catch (e: Throwable) {
      thrown = e
    }
    assertTrue(thrown is ResourceProtectionException)
    assertEquals("No debe reintentar ni ejecutar el bloque cuando hay protección activa", 0, attempts)
    assertEquals(ExecutionFailureKind.RESOURCE_PROTECTED, FailureClassifier.classify(thrown!!).kind)
  }

  @Test
  fun taskOrchestrator_contieneOutOfMemoryErrorDisparaLimpiezaYNoCierraLaApp() = runBlocking {
    val cleanupTriggered = AtomicBoolean(false)
    val receivedError = AtomicBoolean(false)
    val orchestrator =
      TaskOrchestrator(
        onEmergencyMemoryCleanup = { cleanupTriggered.set(true) },
      )

    val job =
      orchestrator.launchTracked(
        scope = this,
        lane = TaskLane.STORAGE,
        timeoutMs = 3_000L,
        maxRetries = 1,
        operationLabel = "Prueba de contención OOM",
        onTimeoutOrError = { err ->
          if (err is OutOfMemoryError) receivedError.set(true)
        },
      ) {
        throw OutOfMemoryError("Memoria de prueba agotada")
      }
    job.join()

    assertTrue("Debe invocar la limpieza de emergencia ante OutOfMemoryError", cleanupTriggered.get())
    assertTrue("Debe entregar el aviso controlado a onTimeoutOrError sin crashear", receivedError.get())
    assertEquals(0, orchestrator.activeHeavyTaskCount())
  }

  @Test
  fun traductorErroresYEtiquetasHumanas_ocultanJergaTecnicaAlUsuarioComun() {
    val resourceMsg =
      SystemNotificationHelper.translateThrowableToSpanish(
        ResourceProtectionException("El teléfono tiene poca memoria libre"),
      )
    assertTrue(resourceMsg.contains("memoria", ignoreCase = true))

    val oomMsg = SystemNotificationHelper.translateThrowableToSpanish(OutOfMemoryError("Java heap space"))
    assertNotNull(oomMsg)
    assertTrue(oomMsg.contains("memoria", ignoreCase = true))
    assertFalse("No debe exponer texto técnico en inglés", oomMsg.contains("heap", ignoreCase = true))

    val wifiSignal = HumanFriendlyLabels.describeWifiSignal(-62)
    assertEquals("Muy buena", wifiSignal)
    assertFalse(wifiSignal.contains("dBm", ignoreCase = true))

    val wifiBand = HumanFriendlyLabels.describeWifiBandFriendly("5 GHz")
    assertTrue(wifiBand.contains("rápida", ignoreCase = true))

    val wifiSec = HumanFriendlyLabels.describeWifiSecurityFriendly("WPA3-SAE")
    assertEquals("Muy segura", wifiSec)

    val cellGen = HumanFriendlyLabels.describeCellularGeneration("5G NR")
    assertEquals("5G", cellGen)
    assertFalse(cellGen.contains("NR"))

    val cellGen4g = HumanFriendlyLabels.describeCellularGeneration("4G LTE")
    assertEquals("4G", cellGen4g)
    assertFalse(cellGen4g.contains("LTE"))

    val stability = HumanFriendlyLabels.describeCellularStability(-12)
    assertEquals("Estable", stability)

    val clarity = HumanFriendlyLabels.describeCellularClarity(18)
    assertEquals("Buena", clarity)

    val govEquilibrado = HumanFriendlyLabels.describeCpuGovernor("schedutil")
    assertEquals("Equilibrado", govEquilibrado)
    assertFalse(govEquilibrado.contains("schedutil"))

    assertEquals("Ahorro de batería", HumanFriendlyLabels.describeCpuGovernor("powersave"))
    assertEquals("Máxima potencia", HumanFriendlyLabels.describeCpuGovernor("performance"))
    assertEquals("Respuesta rápida", HumanFriendlyLabels.describeCpuGovernor("interactive"))
  }
}
