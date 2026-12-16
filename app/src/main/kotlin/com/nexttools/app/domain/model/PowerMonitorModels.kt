package com.nexttools.app.domain.model

import androidx.compose.runtime.Immutable

/**
 * Severidad del consumo eléctrico o actividad en segundo plano traducida a español cotidiano.
 */
enum class PowerDrainSeverity(val label: String) {
  NORMAL("Consumo normal"),
  MODERADO("Consumo moderado"),
  ALTO("Consumo elevado"),
}

/**
 * Origen del hallazgo detectado durante la auditoría de batería y segundo plano.
 */
enum class WakeupSourceKind(val badgeLabel: String) {
  ACTIVE_WAKELOCK("Impide reposo"),
  ALARM_WAKEUP("Activa en reposo"),
  BACKGROUND_ACTIVITY("Actividad reciente"),
}

/**
 * Aplicación o proceso detectado con actividad relevante en segundo plano o bloqueos de reposo.
 *
 * @property appName Nombre amigable visible para el usuario.
 * @property packageName Nombre de paquete Android para acciones seguras de detención o límite.
 * @property sourceKind Tipo de señal detectada (bloqueo activo, activación en reposo o uso reciente).
 * @property countOrDurationLabel Resumen breve de frecuencia o duración en español cotidiano.
 * @property severity Nivel de impacto energético estimado.
 * @property impactSummary Explicación sencilla de cómo afecta la autonomía del teléfono.
 * @property canRestrictOrStop Indica si es seguro ofrecer botones de detención o restricción.
 */
@Immutable
data class BackgroundWakeupItem(
  val appName: String,
  val packageName: String,
  val sourceKind: WakeupSourceKind,
  val countOrDurationLabel: String,
  val severity: PowerDrainSeverity,
  val impactSummary: String,
  val canRestrictOrStop: Boolean = true,
)

/**
 * Lectura individual de un núcleo del procesador para visualizar carga y reparto por clúster.
 *
 * @property coreIndex Índice base cero del núcleo físico.
 * @property currentMhz Frecuencia actual en MHz (0 si el fabricante oculta el nodo).
 * @property maxMhz Frecuencia máxima reportada en MHz.
 * @property usagePercent Porcentaje estimado de esfuerzo del núcleo (0..100).
 * @property clusterLabel Tipo de núcleo en lenguaje natural (Eficiencia, Rendimiento o Principal).
 */
@Immutable
data class CpuCoreSnapshot(
  val coreIndex: Int,
  val currentMhz: Long,
  val maxMhz: Long,
  val usagePercent: Float,
  val clusterLabel: String,
)

/**
 * Resumen consolidado de reposo profundo frente a tiempo despierto desde el último encendido.
 */
@Immutable
data class DeepSleepStats(
  val totalMinutes: Long = 0L,
  val deepSleepMinutes: Long = 0L,
  val awakeMinutes: Long = 0L,
  val deepSleepPercent: Int = 0,
)

/**
 * Reporte completo del Monitor Dedicado de Batería, Consumo y Procesador.
 */
@Immutable
data class PowerConsumptionReport(
  val isAuditing: Boolean = false,
  val batteryDrainVerdict: String = "Estable",
  val drainSeverity: PowerDrainSeverity = PowerDrainSeverity.NORMAL,
  val deepSleepStats: DeepSleepStats = DeepSleepStats(),
  val isPowerSaveMode: Boolean = false,
  val cpuOverallLoadPercent: Float = 0f,
  val cpuProfileLabel: String = "Equilibrado",
  val cpuCores: List<CpuCoreSnapshot> = emptyList(),
  val wakeupItems: List<BackgroundWakeupItem> = emptyList(),
  val activeWakelocksCount: Int = 0,
  val hasUsageAccessPermission: Boolean = false,
  val usedShizukuDeepAudit: Boolean = false,
  val recommendations: List<String> = emptyList(),
  val auditStatusNote: String =
    "Toca Auditar ahora para revisar qué apps mantienen despierto tu teléfono y cómo trabaja el procesador.",
  val lastAuditedEpochMs: Long = 0L,
)
