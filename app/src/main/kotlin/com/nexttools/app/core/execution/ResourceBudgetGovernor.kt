package com.nexttools.app.core.execution

import android.app.ActivityManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.os.Build
import android.os.PowerManager
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Nivel operativo calculado en tiempo real según la memoria disponible, calor y ahorro de batería.
 */
enum class ResourceTier(val labelEs: String) {
  NORMAL("Funcionamiento óptimo"),
  CONSERVATIVE("Cuidando memoria y batería"),
  EMERGENCY_THROTTLE("Protección activa del teléfono"),
}

/**
 * Presupuesto dinámico de concurrencia y pausas cooperativas para impedir sobrecarga de RAM,
 * congelamientos (ANR), cierres forzados por falta de memoria o caídas en cascada.
 */
data class ResourceBudget(
  val tier: ResourceTier,
  val maxGlobalConcurrentTasks: Int,
  val lanBatchSize: Int,
  val maxSafFiles: Int,
  val yieldEveryItems: Int,
  val yieldPauseMs: Long,
  val allowHeavyTasks: Boolean,
  val humanReason: String,
) {
  companion object {
    fun normal(): ResourceBudget =
      ResourceBudget(
        tier = ResourceTier.NORMAL,
        maxGlobalConcurrentTasks = NORMAL_MAX_CONCURRENT,
        lanBatchSize = NORMAL_LAN_BATCH,
        maxSafFiles = NORMAL_MAX_SAF_FILES,
        yieldEveryItems = NORMAL_YIELD_EVERY,
        yieldPauseMs = 0L,
        allowHeavyTasks = true,
        humanReason = "El teléfono tiene recursos libres para trabajar con fluidez.",
      )

    fun conservative(reason: String): ResourceBudget =
      ResourceBudget(
        tier = ResourceTier.CONSERVATIVE,
        maxGlobalConcurrentTasks = CONSERVATIVE_MAX_CONCURRENT,
        lanBatchSize = CONSERVATIVE_LAN_BATCH,
        maxSafFiles = CONSERVATIVE_MAX_SAF_FILES,
        yieldEveryItems = CONSERVATIVE_YIELD_EVERY,
        yieldPauseMs = CONSERVATIVE_PAUSE_MS,
        allowHeavyTasks = true,
        humanReason = reason,
      )

    fun emergency(reason: String): ResourceBudget =
      ResourceBudget(
        tier = ResourceTier.EMERGENCY_THROTTLE,
        maxGlobalConcurrentTasks = 0,
        lanBatchSize = EMERGENCY_LAN_BATCH,
        maxSafFiles = EMERGENCY_MAX_SAF_FILES,
        yieldEveryItems = EMERGENCY_YIELD_EVERY,
        yieldPauseMs = EMERGENCY_PAUSE_MS,
        allowHeavyTasks = false,
        humanReason = reason,
      )

    private const val NORMAL_MAX_CONCURRENT = 2
    private const val CONSERVATIVE_MAX_CONCURRENT = 1
    private const val NORMAL_LAN_BATCH = 16
    private const val CONSERVATIVE_LAN_BATCH = 6
    private const val EMERGENCY_LAN_BATCH = 4
    private const val NORMAL_MAX_SAF_FILES = 1200
    private const val CONSERVATIVE_MAX_SAF_FILES = 550
    private const val EMERGENCY_MAX_SAF_FILES = 250
    private const val NORMAL_YIELD_EVERY = 12
    private const val CONSERVATIVE_YIELD_EVERY = 4
    private const val EMERGENCY_YIELD_EVERY = 2
    private const val CONSERVATIVE_PAUSE_MS = 28L
    private const val EMERGENCY_PAUSE_MS = 65L
  }
}

/**
 * Excepción controlada lanzada cuando el gobernador frena una tarea pesada de forma preventiva
 * para proteger la memoria, temperatura y estabilidad general del teléfono.
 */
class ResourceProtectionException(
  message: String,
  val tier: ResourceTier = ResourceTier.EMERGENCY_THROTTLE,
) : IllegalStateException(message)

/**
 * Gobernador adaptativo de recursos nativo de Android:
 * - Consulta en tiempo real RAM libre (`ActivityManager.MemoryInfo`), indicador de equipo con poca
 *   RAM (`isLowRamDevice`), ocupación de memoria interna de la app, temperatura (`PowerManager`)
 *   y modo de ahorro de energía.
 * - Ajusta el ritmo de los análisis pesados y detiene nuevas tareas pesadas antes de provocar un
 *   cierre de la aplicación, congelamiento del teléfono o expulsión de otras apps abiertas.
 */
class ResourceBudgetGovernor(
  context: Context? = null,
  private val nowMsProvider: () -> Long = System::currentTimeMillis,
) {

  private val appContext: Context? = context?.applicationContext

  private val activityManager by lazy {
    appContext?.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
  }
  private val powerManager by lazy {
    appContext?.getSystemService(Context.POWER_SERVICE) as? PowerManager
  }

  @Volatile private var lastTrimLevel: Int = 0
  @Volatile private var lastTrimTimestampMs: Long = 0L

  private val _currentBudget = MutableStateFlow(ResourceBudget.normal())
  val currentBudgetFlow: StateFlow<ResourceBudget> = _currentBudget.asStateFlow()

  /**
   * Registra una señal real de presión de memoria del sistema (`onTrimMemory` / `onLowMemory`),
   * ignorando `TRIM_MEMORY_UI_HIDDEN` (minimización normal) para no sobrescribir alertas activas.
   */
  fun notifyMemoryPressure(trimLevel: Int) {
    if (!isMemoryPressureSignal(trimLevel)) return
    lastTrimLevel = trimLevel
    lastTrimTimestampMs = nowMsProvider()
    currentBudget()
  }

  /**
   * Activa enfriamiento inmediato tras recuperarse de un aviso de memoria crítica (`OutOfMemoryError`).
   */
  @Suppress("DEPRECATION")
  fun notifyOutOfMemoryRecovered() {
    lastTrimLevel = ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL
    lastTrimTimestampMs = nowMsProvider()
    _currentBudget.value =
      ResourceBudget.emergency(
        "El teléfono tiene muy poca memoria libre en este momento; pausamos las tareas pesadas para evitar cierres.",
      )
  }

  /**
   * Calcula y actualiza el presupuesto de recursos vigente para el dispositivo actual.
   */
  fun currentBudget(): ResourceBudget {
    val am = activityManager
    val memInfo = ActivityManager.MemoryInfo()
    var availRamMb = DEFAULT_SAFE_RAM_MB
    var totalRamMb = DEFAULT_TOTAL_RAM_MB
    var isSystemLowMemory = false
    var isLowRamDevice = false

    if (am != null) {
      runCatching {
        am.getMemoryInfo(memInfo)
        availRamMb = (memInfo.availMem / BYTES_PER_MB).coerceAtLeast(0L)
        totalRamMb = (memInfo.totalMem / BYTES_PER_MB).coerceAtLeast(0L)
        isSystemLowMemory = memInfo.lowMemory
        isLowRamDevice = am.isLowRamDevice
      }
    }

    val runtime = Runtime.getRuntime()
    val maxHeap = runtime.maxMemory().coerceAtLeast(1L)
    val usedHeap = (runtime.totalMemory() - runtime.freeMemory()).coerceAtLeast(0L)
    val heapRatio = (usedHeap.toFloat() / maxHeap.toFloat()).coerceIn(0f, 1f)

    val thermalStatus =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        runCatching { powerManager?.currentThermalStatus ?: THERMAL_NONE }.getOrDefault(THERMAL_NONE)
      } else {
        THERMAL_NONE
      }
    val isPowerSave = runCatching { powerManager?.isPowerSaveMode ?: false }.getOrDefault(false)

    val effectiveTrim =
      if (nowMsProvider() - lastTrimTimestampMs <= TRIM_PRESSURE_WINDOW_MS) lastTrimLevel else 0

    val resolved =
      evaluateBudget(
        availRamMb = availRamMb,
        totalRamMb = totalRamMb,
        isSystemLowMemory = isSystemLowMemory,
        isLowRamDevice = isLowRamDevice,
        heapUsageRatio = heapRatio,
        thermalStatus = thermalStatus,
        isPowerSaveMode = isPowerSave,
        recentTrimLevel = effectiveTrim,
      )
    _currentBudget.value = resolved
    return resolved
  }

  companion object {
    const val THERMAL_NONE = 0
    const val THERMAL_LIGHT = 1
    const val THERMAL_MODERATE = 2
    const val THERMAL_SEVERE = 3
    const val THERMAL_CRITICAL = 4

    private const val BYTES_PER_MB = 1024L * 1024L
    private const val DEFAULT_SAFE_RAM_MB = 1536L
    private const val DEFAULT_TOTAL_RAM_MB = 4096L
    private const val EMERGENCY_AVAIL_RAM_MB = 220L
    private const val CONSERVATIVE_AVAIL_RAM_MB = 650L
    private const val LOW_RAM_DEVICE_TOTAL_MB = 3200L
    private const val EMERGENCY_HEAP_RATIO = 0.86f
    private const val CONSERVATIVE_HEAP_RATIO = 0.68f
    private const val TRIM_PRESSURE_WINDOW_MS = 20_000L

    /**
     * Evalúa de forma pura y determinista (100 % verificable en JVM) el presupuesto de ejecución
     * para evitar congelamientos, caídas de otras apps o sobrecalentamiento.
     */
    @Suppress("LongParameterList")
    fun evaluateBudget(
      availRamMb: Long,
      totalRamMb: Long,
      isSystemLowMemory: Boolean,
      isLowRamDevice: Boolean,
      heapUsageRatio: Float,
      thermalStatus: Int,
      isPowerSaveMode: Boolean,
      recentTrimLevel: Int = 0,
    ): ResourceBudget {
      val emergencyReason =
        resolveEmergencyReason(
          availRamMb = availRamMb,
          isSystemLowMemory = isSystemLowMemory,
          heapUsageRatio = heapUsageRatio,
          thermalStatus = thermalStatus,
          recentTrimLevel = recentTrimLevel,
        )
      if (emergencyReason != null) {
        return ResourceBudget.emergency(emergencyReason)
      }

      val conservativeReason =
        resolveConservativeReason(
          availRamMb = availRamMb,
          totalRamMb = totalRamMb,
          isLowRamDevice = isLowRamDevice,
          heapUsageRatio = heapUsageRatio,
          thermalStatus = thermalStatus,
          isPowerSaveMode = isPowerSaveMode,
          recentTrimLevel = recentTrimLevel,
        )
      if (conservativeReason != null) {
        return ResourceBudget.conservative(conservativeReason)
      }

      return ResourceBudget.normal()
    }

    /**
     * Indica si una señal `onTrimMemory(level)` representa presión real de memoria y no una simple
     * ocultación de la interfaz (`TRIM_MEMORY_UI_HIDDEN = 20`) al cambiar de aplicación.
     */
    @Suppress("DEPRECATION")
    fun isMemoryPressureSignal(trimLevel: Int): Boolean =
      trimLevel >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE &&
        trimLevel != ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN

    /**
     * Indica si una señal `onTrimMemory(level)` amerita cancelar de inmediato escaneos pesados
     * en segundo plano para dejar memoria libre al teléfono y al resto de aplicaciones.
     */
    @Suppress("DEPRECATION")
    fun shouldCancelHeavyBackgroundTasks(trimLevel: Int): Boolean =
      trimLevel == ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
        trimLevel == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
        trimLevel >= ComponentCallbacks2.TRIM_MEMORY_COMPLETE

    /**
     * Punto de control cooperativo para bucles largos (escaneo de apps, archivos o red local):
     * - Verifica cancelación activa.
     * - Pausa brevemente cuando el teléfono está justo de memoria o tibio.
     * - Detiene la tarea de forma limpia antes de agotar la RAM o recalentar el equipo.
     */
    suspend fun cooperativeThrottleCheck(
      processedItems: Int,
      budgetProvider: () -> ResourceBudget,
    ) {
      currentCoroutineContext().ensureActive()
      val budget = budgetProvider()
      if (!budget.allowHeavyTasks) {
        throw ResourceProtectionException(budget.humanReason, budget.tier)
      }
      if (budget.yieldPauseMs > 0L && processedItems > 0 && processedItems % budget.yieldEveryItems == 0) {
        delay(budget.yieldPauseMs)
      }
    }

    @Suppress("DEPRECATION")
    private fun resolveEmergencyReason(
      availRamMb: Long,
      isSystemLowMemory: Boolean,
      heapUsageRatio: Float,
      thermalStatus: Int,
      recentTrimLevel: Int,
    ): String? =
      when {
        thermalStatus >= THERMAL_CRITICAL ->
          "El teléfono está demasiado caliente; pausamos los análisis pesados para enfriarlo y protegerlo."
        isSystemLowMemory || availRamMb in 0L..EMERGENCY_AVAIL_RAM_MB ->
          "El teléfono tiene muy poca memoria libre ahora mismo; pausamos la tarea para evitar que se trabe o cierre otras apps."
        heapUsageRatio >= EMERGENCY_HEAP_RATIO ->
          "Protegimos la memoria de la app a tiempo para evitar un cierre inesperado; intenta de nuevo en unos segundos."
        recentTrimLevel == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
          recentTrimLevel >= ComponentCallbacks2.TRIM_MEMORY_COMPLETE ->
          "Android pidió liberar memoria de inmediato; detuvimos el análisis para mantener el teléfono estable."
        else -> null
      }

    @Suppress("LongParameterList", "DEPRECATION")
    private fun resolveConservativeReason(
      availRamMb: Long,
      totalRamMb: Long,
      isLowRamDevice: Boolean,
      heapUsageRatio: Float,
      thermalStatus: Int,
      isPowerSaveMode: Boolean,
      recentTrimLevel: Int,
    ): String? =
      when {
        thermalStatus >= THERMAL_MODERATE ->
          "El equipo está tibio; trabajamos más despacio para cuidar la batería y el procesador."
        isPowerSaveMode ->
          "Ahorro de batería activo: reducimos el esfuerzo de los análisis para no gastar energía de más."
        isLowRamDevice || (totalRamMb in 1L..LOW_RAM_DEVICE_TOTAL_MB) ->
          "Modo ligero activado automáticamente para teléfonos con memoria ajustada."
        availRamMb in 0L..CONSERVATIVE_AVAIL_RAM_MB || heapUsageRatio >= CONSERVATIVE_HEAP_RATIO ->
          "Memoria ajustada en este momento: ejecutamos una sola tarea pesada a la vez."
        recentTrimLevel == ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
          recentTrimLevel == ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE ||
          recentTrimLevel >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND ->
          "El sistema pidió moderar el uso de memoria; reducimos el ritmo temporalmente."
        else -> null
      }
  }
}
