package com.nexttools.app.ui.viewmodel

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import com.nexttools.app.core.notification.SmartChargeNotificationPolicy
import com.nexttools.app.core.notification.SystemNotificationHelper
import com.nexttools.app.data.governance.SystemGovernanceRepository
import com.nexttools.app.domain.model.AdbDebloatCommands
import com.nexttools.app.domain.model.GameBoosterState
import com.nexttools.app.domain.model.GovernanceStatus
import com.nexttools.app.domain.model.GovernanceTier
import com.nexttools.app.domain.model.HardwareCheckState
import com.nexttools.app.domain.model.HardwareChecklistReport
import com.nexttools.app.domain.model.HardwareSnapshot
import com.nexttools.app.domain.model.LocalAlertConfig
import com.nexttools.app.domain.model.PowerRootStatus
import com.nexttools.app.domain.model.PrivilegeBridgeState
import java.util.Locale

/**
 * Funciones auxiliares puras de soporte para [HardwareMaintenanceViewModel].
 * Mantienen el ViewModel por debajo del umbral de complejidad y líneas de Detekt (`<= 450`).
 */
internal object HardwareMaintenanceHelpers {

  fun appendBoundedMetric(current: List<Float>, nextValue: Float, maxSize: Int = 24): List<Float> =
    (current + nextValue).let { if (it.size > maxSize) it.takeLast(maxSize) else it }

  fun resolveGovernanceTier(rootGranted: Boolean, shizukuReady: Boolean): GovernanceTier =
    when {
      rootGranted -> GovernanceTier.NIVEL_3_ROOT
      shizukuReady -> GovernanceTier.NIVEL_2_SHIZUKU
      else -> GovernanceTier.NIVEL_1_ESTANDAR
    }

  fun mergePrivilegeState(
    current: GovernanceStatus,
    root: PowerRootStatus,
    shizuku: PrivilegeBridgeState,
  ): GovernanceStatus {
    val shizukuReady = shizuku.shizukuBinderAlive && shizuku.shizukuPermissionGranted
    val rootActive = root.isPowerBuild && root.rootGranted
    return current.copy(
      activeTier = resolveGovernanceTier(rootActive, shizukuReady),
      hasRootAccess = rootActive,
      isShizukuInstalled = shizuku.shizukuInstalled || current.isShizukuInstalled,
      availableCpuGovernors = root.availableGovernors.ifEmpty { current.availableCpuGovernors },
      activeCpuGovernor = root.currentGovernor ?: current.activeCpuGovernor,
    )
  }

  fun mergeDetectedGovernance(
    detected: GovernanceStatus,
    current: GovernanceStatus,
  ): GovernanceStatus =
    detected.copy(
      isTorchOn = current.isTorchOn,
      flashlightMode = current.flashlightMode,
      isSpeakerCleaning = current.isSpeakerCleaning,
      isStereoTesting = current.isStereoTesting,
      lastActionReport = current.lastActionReport,
    )

  fun updateChecklistMap(
    current: HardwareChecklistReport,
    itemName: String,
    nextState: HardwareCheckState,
  ): HardwareChecklistReport {
    val updated = LinkedHashMap(current.items)
    if (updated.containsKey(itemName)) updated[itemName] = nextState
    return HardwareChecklistReport(updated)
  }

  fun resolveGameBoostOutcome(
    context: Context,
    current: GameBoosterState,
    packageName: String,
    applied: Boolean,
    reportOrScript: String,
  ): Pair<GameBoosterState, String> {
    if (applied) {
      return current.copy(
        isOptimizingGame = false,
        lastBoostSummary = reportOrScript,
        lastBoostedPackage = packageName,
      ) to reportOrScript
    }
    if (reportOrScript.contains("adb shell")) {
      copyTextToClipboard(context, "Comandos Modo Juegos NextTools", reportOrScript)
      val msg = "Pasos avanzados copiados para acelerar $packageName con permiso extendido."
      return current.copy(
        isOptimizingGame = false,
        lastBoostSummary = msg,
        lastBoostedPackage = packageName,
      ) to msg
    }
    return current.copy(isOptimizingGame = false, lastBoostSummary = reportOrScript) to reportOrScript
  }

  fun copyDebloatCommandsOrProtect(app: Application, packageName: String): String {
    val cmds = SystemGovernanceRepository.buildSafeAdbDebloatCommands(packageName, app.packageName)
      ?: return "Escudo anti-bootloop: paquete crítico protegido."
    copyTextToClipboard(app, "Comando ADB Seguro NextTools", formatDebloatClipboardScript(cmds))
    return "Comandos ADB seguros (desactivar + restaurar) copiados para $packageName."
  }

  fun launchExternalIntentOrNotify(
    app: Application,
    intent: Intent?,
    nullMessage: String,
    failMessage: String,
    onNotify: (String) -> Unit,
  ): Boolean {
    if (intent == null) {
      onNotify(nullMessage)
      return false
    }
    val launched = runCatching { app.startActivity(intent); true }.getOrDefault(false)
    if (!launched) onNotify(failMessage)
    return launched
  }

  fun launchUsageSettingsWithFallback(app: Application, primary: Intent, fallback: Intent) {
    runCatching { app.startActivity(primary) }.onFailure {
      runCatching { app.startActivity(fallback) }
    }
  }

  fun buildChecklistSummary(report: HardwareChecklistReport, hw: HardwareSnapshot): String {
    val approved = report.items.values.count { it == HardwareCheckState.APROBADO }
    val review = report.items.values.count { it == HardwareCheckState.REVISAR }
    val notIncluded = report.items.values.count { it == HardwareCheckState.NO_COMPATIBLE }
    val modelLabel = hw.commercialName.ifBlank { hw.deviceModel }
    val extra = if (notIncluded > 0) " • No incluidos: $notIncluded" else ""
    return "Aprobadas: $approved/${report.items.size} • Revisar: $review$extra • $modelLabel"
  }

  fun formatDebloatClipboardScript(cmds: AdbDebloatCommands): String =
    "# Desactivar sin Root (reversible):\n${cmds.disableCommand}\n\n# Restaurar:\n${cmds.restoreCommand}"

  fun copyTextToClipboard(context: Context, label: String, text: String) {
    runCatching {
      val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
      cb.setPrimaryClip(ClipData.newPlainText(label, text))
    }
  }

  fun dispatchHardwarePreventiveAlerts(
    hw: HardwareSnapshot,
    cfg: LocalAlertConfig,
    notificationHelper: SystemNotificationHelper,
  ) {
    SmartChargeNotificationPolicy.syncSmartChargeNotification(hw, cfg, notificationHelper)
    if (!cfg.alertsEnabled) return
    if (hw.batteryTempCelsius >= cfg.thermalThresholdCelsius) {
      val tempLabel = String.format(Locale.getDefault(), "%.1f °C", hw.batteryTempCelsius)
      notificationHelper.notifyPreventiveAlert(
        alertKey = "thermal_high",
        title = "Batería sobrecalentada ($tempLabel)",
        body =
          "Supera tu límite de ${cfg.thermalThresholdCelsius.toInt()} °C en " +
            "${hw.commercialName.ifBlank { "tu equipo" }}. Evita carga rápida o juegos intensivos.",
        isCritical = true,
      )
    }
    if (hw.batteryCharging && hw.batteryPowerWatts in 0.4f..cfg.minChargerWattsThreshold) {
      val wattsText = String.format(Locale.getDefault(), "%.1f W", hw.batteryPowerWatts)
      notificationHelper.notifyPreventiveAlert(
        alertKey = "slow_charger",
        title = "Cargador lento detectado ($wattsText)",
        body = "Por debajo de tu mínimo configurado de ${cfg.minChargerWattsThreshold.toInt()} W. Revisa el cable o adaptador.",
        isCritical = false,
      )
    }
  }
}
