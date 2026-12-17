package com.nexttools.app.ui.viewmodel

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import com.nexttools.app.core.notification.SystemNotificationHelper
import com.nexttools.app.domain.model.AdbDebloatCommands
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

  fun buildChecklistSummary(report: HardwareChecklistReport, hw: HardwareSnapshot): String {
    val approved = report.items.values.count { it == HardwareCheckState.APROBADO }
    val review = report.items.values.count { it == HardwareCheckState.REVISAR }
    val modelLabel = hw.commercialName.ifBlank { hw.deviceModel }
    return "Aprobadas: $approved/${report.items.size} • Revisar: $review • $modelLabel"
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
