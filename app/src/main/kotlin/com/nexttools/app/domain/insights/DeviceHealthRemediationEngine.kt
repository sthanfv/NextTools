package com.nexttools.app.domain.insights

import androidx.compose.runtime.Immutable
import com.nexttools.app.domain.model.GovernanceTier
import com.nexttools.app.domain.model.HardwareSnapshot
import com.nexttools.app.domain.model.LocalAlertConfig
import java.util.Locale

/** Acciones curativas reales hacia las herramientas integradas de NextTools o ajustes Android. */
enum class HealthCureAction {
  OPTIMIZE_MEMORY,
  OPEN_POWER_MONITOR,
  OPEN_CLEANER_APPS,
  OPEN_CLEANER_STORAGE,
  OPEN_SECURITY_SHIELD,
  OPEN_BATTERY_SAVER,
}

/** Nivel de prioridad visual para cada elemento del Plan de Cura. */
enum class HealthCureSeverity {
  CRITICA,
  MEDIA,
  PREVENTIVA,
}

/**
 * Causa concreta detectada en el diagnóstico junto con su impacto exacto en puntos y la acción
 * directa que permite resolverla o mitigarla.
 */
@Immutable
data class HealthCureItem(
  val id: String,
  val title: String,
  val explanation: String,
  val pointsLost: Int,
  val severity: HealthCureSeverity,
  val primaryAction: HealthCureAction,
  val primaryActionLabel: String,
  val secondaryAction: HealthCureAction? = null,
  val secondaryActionLabel: String? = null,
  val isPhysicalFactor: Boolean = false,
)

/**
 * Plan accionable sincronizado punto por punto con [HumanInsightsEngine.evaluateDevice],
 * diferenciando puntos recuperables por software de factores físicos (calor o batería baja).
 */
@Immutable
data class HealthCurePlan(
  val score: Int = 100,
  val pointsMissing: Int = 0,
  val softwareRecoverablePoints: Int = 0,
  val physicalRecoveryPoints: Int = 0,
  val summaryNote: String = "¡Tu equipo está al 100 %! Temperatura, RAM, espacio y batería en rango óptimo.",
  val scoreReducers: List<HealthCureItem> = emptyList(),
  val advisoryItems: List<HealthCureItem> = emptyList(),
) {
  val hasAnyAction: Boolean
    get() = scoreReducers.isNotEmpty() || advisoryItems.isNotEmpty()
}

/**
 * Motor determinista "Diagnóstico + Cura Guiada" (v2.9.0): traduce exactamente por qué la salud
 * no está al 100 % y conecta cada penalización con su solución real dentro de NextTools.
 */
object DeviceHealthRemediationEngine {

  private const val MIN_RECOVERABLE_CACHE_MB = 256L

  fun buildPlan(
    hw: HardwareSnapshot,
    alertConfig: LocalAlertConfig = LocalAlertConfig(),
    securityFindingsCount: Int = 0,
    recoverableCacheBytes: Long = 0L,
    activeTier: GovernanceTier = GovernanceTier.NIVEL_1_ESTANDAR,
  ): HealthCurePlan {
    val reducers = mutableListOf<HealthCureItem>()

    // 1. Temperatura (mismos umbrales exactos de HumanInsightsEngine.evaluateDevice)
    when {
      hw.batteryTempCelsius >= 43f ->
        reducers.add(
          HealthCureItem(
            id = "temp_high",
            title = String.format(Locale.getDefault(), "Equipo caliente (%.1f °C)", hw.batteryTempCelsius),
            explanation = "Cierra apps pesadas o pausa la carga. Al bajar de 39.5 °C recuperas los +25 pts.",
            pointsLost = 25,
            severity = HealthCureSeverity.CRITICA,
            primaryAction = HealthCureAction.OPEN_POWER_MONITOR,
            primaryActionLabel = "Ver qué calienta",
            secondaryAction = HealthCureAction.OPEN_CLEANER_APPS,
            secondaryActionLabel = "Ver apps",
            isPhysicalFactor = true,
          )
        )
      hw.batteryTempCelsius >= 39.5f ->
        reducers.add(
          HealthCureItem(
            id = "temp_warm",
            title = String.format(Locale.getDefault(), "Temperatura tibia (%.1f °C)", hw.batteryTempCelsius),
            explanation = "Revisa qué apps trabajan en segundo plano. Al bajar de 39.5 °C recuperas +10 pts.",
            pointsLost = 10,
            severity = HealthCureSeverity.MEDIA,
            primaryAction = HealthCureAction.OPEN_POWER_MONITOR,
            primaryActionLabel = "Ver segundo plano",
            isPhysicalFactor = true,
          )
        )
    }

    // 2. Memoria RAM (mismos umbrales exactos de HumanInsightsEngine.evaluateDevice)
    val ramActionTip =
      if (activeTier == GovernanceTier.NIVEL_1_ESTANDAR) {
        "Ejecuta Limpieza Rápida o detén apps pesadas desde Limpieza → Apps."
      } else {
        "Ejecuta Limpieza Rápida o limita apps en 2º plano en 1 toque."
      }
    when {
      hw.ramUsagePercent >= 90f ->
        reducers.add(
          HealthCureItem(
            id = "ram_critical",
            title = String.format(Locale.getDefault(), "RAM saturada (%.0f%%)", hw.ramUsagePercent),
            explanation = ramActionTip,
            pointsLost = 18,
            severity = HealthCureSeverity.CRITICA,
            primaryAction = HealthCureAction.OPTIMIZE_MEMORY,
            primaryActionLabel = "Liberar ahora",
            secondaryAction = HealthCureAction.OPEN_CLEANER_APPS,
            secondaryActionLabel = "Ir a Apps",
          )
        )
      hw.ramUsagePercent >= 80f ->
        reducers.add(
          HealthCureItem(
            id = "ram_high",
            title = String.format(Locale.getDefault(), "RAM exigida (%.0f%%)", hw.ramUsagePercent),
            explanation = ramActionTip,
            pointsLost = 8,
            severity = HealthCureSeverity.MEDIA,
            primaryAction = HealthCureAction.OPTIMIZE_MEMORY,
            primaryActionLabel = "Liberar RAM",
            secondaryAction = HealthCureAction.OPEN_CLEANER_APPS,
            secondaryActionLabel = "Ver apps",
          )
        )
    }

    // 3. Almacenamiento interno (mismos umbrales exactos de HumanInsightsEngine.evaluateDevice)
    when {
      hw.internalUsagePercent >= 92f ->
        reducers.add(
          HealthCureItem(
            id = "storage_critical",
            title = String.format(Locale.getDefault(), "Espacio casi lleno (%.0f%%)", hw.internalUsagePercent),
            explanation = "Borra caché pesada de apps y archivos duplicados para recuperar fluidez.",
            pointsLost = 20,
            severity = HealthCureSeverity.CRITICA,
            primaryAction = HealthCureAction.OPEN_CLEANER_STORAGE,
            primaryActionLabel = "Limpiar espacio",
          )
        )
      hw.internalUsagePercent >= 85f ->
        reducers.add(
          HealthCureItem(
            id = "storage_high",
            title = String.format(Locale.getDefault(), "Espacio ajustado (%.0f%%)", hw.internalUsagePercent),
            explanation = "Revisa las apps con mayor caché o escanea duplicados en Limpieza.",
            pointsLost = 8,
            severity = HealthCureSeverity.MEDIA,
            primaryAction = HealthCureAction.OPEN_CLEANER_STORAGE,
            primaryActionLabel = "Abrir Limpieza",
          )
        )
    }

    // 4. Batería baja descargando
    if (hw.batteryPercent in 1..15 && !hw.batteryCharging) {
      reducers.add(
        HealthCureItem(
          id = "battery_low",
          title = "Batería baja (${hw.batteryPercent}%)",
          explanation = "Conecta el cargador o activa el Ahorro de batería para evitar apagados.",
          pointsLost = 10,
          severity = HealthCureSeverity.CRITICA,
          primaryAction = HealthCureAction.OPEN_BATTERY_SAVER,
          primaryActionLabel = "Ahorro de batería",
          secondaryAction = HealthCureAction.OPEN_POWER_MONITOR,
          secondaryActionLabel = "Ver consumo",
          isPhysicalFactor = true,
        )
      )
    }

    val advisories =
      buildAdvisoryItems(
        hw = hw,
        alertConfig = alertConfig,
        securityFindingsCount = securityFindingsCount,
        recoverableCacheBytes = recoverableCacheBytes,
        hasStoragePenalty = reducers.any { it.id.startsWith("storage_") },
      )

    val rawPenalty = reducers.sumOf { it.pointsLost }
    val score = (100 - rawPenalty).coerceIn(35, 100)
    val missing = (100 - score).coerceAtLeast(0)
    val softwarePts = reducers.filter { !it.isPhysicalFactor }.sumOf { it.pointsLost }.coerceAtMost(missing)
    val physicalPts = (missing - softwarePts).coerceAtLeast(0)

    val summaryNote =
      when {
        missing == 0 && advisories.isEmpty() ->
          "¡Tu equipo está al 100 %! Temperatura, RAM, espacio y batería en rango óptimo."
        missing == 0 ->
          if (advisories.size == 1) {
            "Salud física al 100 %, con 1 recomendación preventiva para revisar."
          } else {
            "Salud física al 100 %, con ${advisories.size} recomendaciones preventivas para revisar."
          }
        softwarePts > 0 && physicalPts > 0 ->
          "Faltan $missing pts: +$softwarePts recuperables ahora y +$physicalPts al enfriar o cargar."
        softwarePts > 0 ->
          "Faltan $missing pts recuperables ahora con las acciones de abajo."
        else ->
          "Software en orden: faltan $missing pts físicos (enfriar por debajo de 39.5 °C o cargar)."
      }

    return HealthCurePlan(
      score = score,
      pointsMissing = missing,
      softwareRecoverablePoints = softwarePts,
      physicalRecoveryPoints = physicalPts,
      summaryNote = summaryNote,
      scoreReducers = reducers,
      advisoryItems = advisories,
    )
  }

  /**
   * Compara el estado antes y después de ejecutar Limpieza Rápida para devolver un resumen
   * medible en puntos de salud, RAM liberada y factores físicos restantes.
   */
  fun formatQuickOptimizationOutcome(
    before: HardwareSnapshot,
    after: HardwareSnapshot,
    baseReport: String,
  ): String {
    val beforePlan = buildPlan(before)
    val afterPlan = buildPlan(after)
    val scoreDelta = afterPlan.score - beforePlan.score
    val ramDeltaMb = (after.availableRamMb - before.availableRamMb).coerceAtLeast(0L)
    val metricsPrefix =
      when {
        scoreDelta > 0 && ramDeltaMb >= 16L ->
          "Salud: ${beforePlan.score} → ${afterPlan.score} (+$scoreDelta pts) • +$ramDeltaMb MB RAM libres."
        scoreDelta > 0 ->
          "Salud: ${beforePlan.score} → ${afterPlan.score} (+$scoreDelta pts)."
        ramDeltaMb >= 16L ->
          "+$ramDeltaMb MB RAM liberados • Salud actual: ${afterPlan.score} %."
        else ->
          "Salud actual: ${afterPlan.score} %."
      }
    val physicalSuffix =
      if (afterPlan.physicalRecoveryPoints > 0) {
        " Restan +${afterPlan.physicalRecoveryPoints} pts físicos (enfriar < 39.5 °C o cargar)."
      } else ""
    return "$metricsPrefix $baseReport$physicalSuffix".trim()
  }

  private fun buildAdvisoryItems(
    hw: HardwareSnapshot,
    alertConfig: LocalAlertConfig,
    securityFindingsCount: Int,
    recoverableCacheBytes: Long,
    hasStoragePenalty: Boolean,
  ): List<HealthCureItem> {
    val advisories = mutableListOf<HealthCureItem>()
    if (
      alertConfig.alertsEnabled &&
        hw.batteryCharging &&
        hw.batteryPercent < 90 &&
        hw.batteryPowerWatts in 0.4f..alertConfig.minChargerWattsThreshold
    ) {
      advisories.add(
        HealthCureItem(
          id = "slow_charger",
          title = String.format(Locale.getDefault(), "Carga lenta detectada (%.1f W)", hw.batteryPowerWatts),
          explanation = "Revisa el cable o adaptador y comprueba la curva eléctrica en el Monitor.",
          pointsLost = 0,
          severity = HealthCureSeverity.PREVENTIVA,
          primaryAction = HealthCureAction.OPEN_POWER_MONITOR,
          primaryActionLabel = "Revisar carga",
        )
      )
    }

    if (securityFindingsCount > 0) {
      val label = if (securityFindingsCount == 1) "1 app requiere revisión" else "$securityFindingsCount apps requieren revisión"
      advisories.add(
        HealthCureItem(
          id = "security_findings",
          title = "Escudo APK: $label",
          explanation = "Se detectaron permisos sensibles o rastreadores en el último escaneo.",
          pointsLost = 0,
          severity = HealthCureSeverity.PREVENTIVA,
          primaryAction = HealthCureAction.OPEN_SECURITY_SHIELD,
          primaryActionLabel = "Abrir Escudo",
        )
      )
    }

    val cacheMb = recoverableCacheBytes / (1024L * 1024L)
    if (cacheMb >= MIN_RECOVERABLE_CACHE_MB && !hasStoragePenalty) {
      advisories.add(
        HealthCureItem(
          id = "recoverable_cache",
          title = "Caché acumulada (~$cacheMb MB)",
          explanation = "Puedes liberar espacio temporal desde la lista de apps con mayor caché.",
          pointsLost = 0,
          severity = HealthCureSeverity.PREVENTIVA,
          primaryAction = HealthCureAction.OPEN_CLEANER_STORAGE,
          primaryActionLabel = "Ver mayor caché",
        )
      )
    }
    return advisories
  }
}
