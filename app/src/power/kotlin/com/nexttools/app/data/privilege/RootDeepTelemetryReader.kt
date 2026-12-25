package com.nexttools.app.data.privilege

import com.nexttools.app.core.execution.ProcessWatchdogExecutor
import com.nexttools.app.core.privilege.HardwareBootAttestationReader
import com.nexttools.app.core.privilege.PowerRootGuard
import com.nexttools.app.domain.model.RootDeepTelemetryReport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/**
 * Lector profundo Nivel 3 (solo lectura, compilado ÚNICAMENTE con `-PenablePowerRoot=true`):
 * extrae zonas térmicas reales, desgaste de memoria flash UFS/eMMC, datos eléctricos BMS,
 * frecuencia/carga real de GPU y estado del núcleo/SELinux bajo watchdog anti-deadlock.
 */
class RootDeepTelemetryReader {

  private val _report =
    MutableStateFlow(
      RootDeepTelemetryReport(
        isPowerBuild = true,
        statusMessage = "Edición Power lista: pulsa para leer sensores profundos con permiso Root.",
      ),
    )
  val report: StateFlow<RootDeepTelemetryReport> = _report.asStateFlow()

  suspend fun readDeepTelemetry(): RootDeepTelemetryReport =
    withContext(Dispatchers.IO) {
      val idResult = runSuReadOnly("id", timeoutMs = 4_000L)
      val granted = idResult.first && idResult.second.contains("uid=0")
      if (!granted) {
        val denied =
          RootDeepTelemetryReport(
            isPowerBuild = true,
            rootGranted = false,
            statusMessage = "Concede permiso Root para leer sensores internos, desgaste flash y GPU real.",
          )
        _report.value = denied
        return@withContext denied
      }

      val thermalOut = runSuReadOnly(THERMAL_SCRIPT).second
      val wearOut = runSuReadOnly(UFS_WEAR_SCRIPT).second
      val bmsOut = runSuReadOnly(BMS_SCRIPT).second
      val gpuOut = runSuReadOnly(GPU_SCRIPT).second
      val kernelOut = runSuReadOnly(KERNEL_SCRIPT).second

      val thermalZones = PowerRootGuard.parseRootThermalZones(thermalOut)
      val storageWear = PowerRootGuard.parseRootStorageWear(wearOut)
      val bms = PowerRootGuard.parseRootBmsElectrical(bmsOut)
      val gpu = PowerRootGuard.parseRootGpuLive(gpuOut)
      val attestationEvidence = HardwareBootAttestationReader.readHardwareAttestationEvidence()
      val kernel =
        PowerRootGuard.parseRootKernelIntegrity(
          rawOutput = kernelOut,
          hardwareRootOfTrust = attestationEvidence?.rootOfTrust,
          rootActive = true,
          attestationEvidence = attestationEvidence,
        )

      val foundParts = buildList {
        if (thermalZones.isNotEmpty()) add("${thermalZones.size} sensores térmicos")
        if (storageWear.available) add("desgaste flash")
        if (bms.available) add("datos BMS")
        if (gpu.available) add("GPU en vivo")
        if (kernel.available) add("integridad del sistema")
      }
      val summary =
        if (foundParts.isEmpty()) {
          "Permiso Root activo, pero el kernel restringió los nodos de telemetría."
        } else {
          "Lectura profunda Root completada: ${foundParts.joinToString(" • ")}."
        }

      val updated =
        RootDeepTelemetryReport(
          isPowerBuild = true,
          rootGranted = true,
          thermalZones = thermalZones,
          storageWear = storageWear,
          bmsElectrical = bms,
          gpuLive = gpu,
          kernelIntegrity = kernel,
          statusMessage = summary,
        )
      _report.value = updated
      updated
    }

  private suspend fun runSuReadOnly(script: String, timeoutMs: Long = 5_000L): Pair<Boolean, String> {
    val result =
      ProcessWatchdogExecutor.execute(
        command = listOf("su", "-c", script),
        timeoutMs = timeoutMs,
        maxOutputChars = 24_576,
      )
    return result.succeeded to result.output
  }

  private companion object {
    const val THERMAL_SCRIPT =
      "for z in /sys/class/thermal/thermal_zone*; do " +
        "t=\$(cat \"\$z/type\" 2>/dev/null); v=\$(cat \"\$z/temp\" 2>/dev/null); " +
        "[ -n \"\$t\" ] && [ -n \"\$v\" ] && echo \"\$t|\$v\"; done"

    const val UFS_WEAR_SCRIPT =
      "for d in /sys/block/sda/device/health_descriptor /sys/devices/platform/soc/*.ufshc/health_descriptor; do " +
        "if [ -d \"\$d\" ]; then " +
        "echo \"life_a=\$(cat \$d/life_time_estimation_a 2>/dev/null)\"; " +
        "echo \"life_b=\$(cat \$d/life_time_estimation_b 2>/dev/null)\"; " +
        "echo \"pre_eol=\$(cat \$d/eol_info 2>/dev/null)\"; break; fi; done; " +
        "if [ -f /sys/block/mmcblk0/device/life_time ]; then " +
        "lt=\$(cat /sys/block/mmcblk0/device/life_time 2>/dev/null); " +
        "echo \"life_a=\$(echo \$lt | awk '{print \$1}')\"; " +
        "echo \"life_b=\$(echo \$lt | awk '{print \$2}')\"; " +
        "echo \"pre_eol=\$(cat /sys/block/mmcblk0/device/pre_eol_info 2>/dev/null)\"; fi"

    const val BMS_SCRIPT =
      "b=/sys/class/power_supply/battery; u=/sys/class/power_supply/usb; " +
        "echo \"cycle_count=\$(cat \$b/cycle_count 2>/dev/null)\"; " +
        "echo \"charge_full=\$(cat \$b/charge_full 2>/dev/null)\"; " +
        "echo \"charge_full_design=\$(cat \$b/charge_full_design 2>/dev/null)\"; " +
        "echo \"charge_type=\$(cat \$b/charge_type 2>/dev/null)\"; " +
        "echo \"usb_current_max=\$(cat \$u/current_max 2>/dev/null)\"; " +
        "echo \"usb_voltage_max=\$(cat \$u/voltage_max 2>/dev/null)\""

    const val GPU_SCRIPT =
      "if [ -d /sys/class/kgsl/kgsl-3d0 ]; then " +
        "echo \"gpu_cur=\$(cat /sys/class/kgsl/kgsl-3d0/devfreq/cur_freq 2>/dev/null)\"; " +
        "echo \"gpu_max=\$(cat /sys/class/kgsl/kgsl-3d0/devfreq/max_freq 2>/dev/null)\"; " +
        "echo \"gpu_busy=\$(cat /sys/class/kgsl/kgsl-3d0/gpu_busy_percentage 2>/dev/null)\"; " +
        "else " +
        "for g in /sys/class/devfreq/*gpu* /sys/class/devfreq/*mali*; do " +
        "if [ -d \"\$g\" ]; then " +
        "echo \"gpu_cur=\$(cat \$g/cur_freq 2>/dev/null)\"; " +
        "echo \"gpu_max=\$(cat \$g/max_freq 2>/dev/null)\"; break; fi; done; fi"

    const val KERNEL_SCRIPT =
      "echo \"kernel=\$(uname -r 2>/dev/null)\"; " +
        "echo \"selinux=\$(getenforce 2>/dev/null)\"; " +
        "echo \"verified_boot=\$(getprop ro.boot.verifiedbootstate 2>/dev/null)\"; " +
        "echo \"flash_locked=\$(getprop ro.boot.flash.locked 2>/dev/null)\"; " +
        "echo \"vbmeta_state=\$(getprop ro.boot.vbmeta.device_state 2>/dev/null)\"; " +
        "echo \"build_tags=\$(getprop ro.build.tags 2>/dev/null)\"; " +
        "echo \"build_type=\$(getprop ro.build.type 2>/dev/null)\"; " +
        "echo \"debuggable=\$(getprop ro.debuggable 2>/dev/null)\"; " +
        "echo \"ro_secure=\$(getprop ro.secure 2>/dev/null)\"; " +
        "vb=\$(getprop ro.boot.vbmeta.digest 2>/dev/null); echo \"vbmeta_digest=\${vb:-MISSING}\"; " +
        "echo \"cmdline_raw=\$(cat /proc/cmdline 2>/dev/null | tr '\\n' ' ')\"; " +
        "echo \"bootconfig_raw=\$(cat /proc/bootconfig 2>/dev/null | tr '\\n' ' ')\"; " +
        "echo \"mount_hits=\$(grep -iE 'magisk|suhide|ksu|apatch|debug_ramdisk|susfs|overlay.*/system|tmpfs.*/system/bin' " +
        "/proc/1/mountinfo /proc/self/mountinfo 2>/dev/null | head -n 8 | tr '\\n' ';')\"; " +
        "echo \"maps_hits=\$(grep -iE 'zygisk|riru|lsposed|xposed|magisk|suhide|frida' /proc/self/maps 2>/dev/null | head -n 6 | tr '\\n' ';')\"; " +
        "echo \"adb_modules=\$(ls /data/adb/modules 2>/dev/null | tr '\\n' ',')\"; " +
        "traces=''; for p in /data/adb/magisk /data/adb/ksu /data/adb/apatch /sbin/.magisk /data/adb/suhide; do " +
        "[ -e \"\$p\" ] && traces=\"\$traces\$p,\"; done; echo \"adb_traces=\$traces\""
  }
}
