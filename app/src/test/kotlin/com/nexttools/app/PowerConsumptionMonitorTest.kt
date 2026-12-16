package com.nexttools.app

import com.nexttools.app.core.privilege.PrivilegeCommandPolicy
import com.nexttools.app.data.hardware.PowerConsumptionMonitorEngine
import com.nexttools.app.domain.model.BackgroundWakeupItem
import com.nexttools.app.domain.model.BatteryDrainerItem
import com.nexttools.app.domain.model.DeepSleepStats
import com.nexttools.app.domain.model.HardwareSnapshot
import com.nexttools.app.domain.model.PowerDrainSeverity
import com.nexttools.app.domain.model.WakeupSourceKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pruebas unitarias JVM deterministas para el motor dedicado del Monitor de Batería,
 * Consumo Eléctrico, Bloqueos de Reposo en Segundo Plano y Procesador.
 */
class PowerConsumptionMonitorTest {

  @Test
  fun calculateDeepSleepStats_calculaPorcentajeYMinutosConPrecision() {
    val totalMs = 200L * 60_000L
    val awakeMs = 50L * 60_000L

    val stats = PowerConsumptionMonitorEngine.calculateDeepSleepStats(totalMs, awakeMs)

    assertEquals(200L, stats.totalMinutes)
    assertEquals(150L, stats.deepSleepMinutes)
    assertEquals(50L, stats.awakeMinutes)
    assertEquals(75, stats.deepSleepPercent)
  }

  @Test
  fun calculateDeepSleepStats_limitaValoresExtremosYSinDivisionPorCero() {
    val zeroStats = PowerConsumptionMonitorEngine.calculateDeepSleepStats(0L, 0L)
    assertEquals(0, zeroStats.deepSleepPercent)
    assertEquals(0L, zeroStats.deepSleepMinutes)

    val clamped = PowerConsumptionMonitorEngine.calculateDeepSleepStats(60_000L, 120_000L)
    assertEquals(0L, clamped.deepSleepMinutes)
    assertEquals(1L, clamped.awakeMinutes)
    assertEquals(0, clamped.deepSleepPercent)
  }

  @Test
  fun buildCpuCoreSnapshots_clasificaClustersEficienciaRendimientoYPrincipal() {
    val current = listOf(900L, 900L, 1800L, 2400L)
    val max = listOf(1800L, 1800L, 2400L, 3000L)

    val cores = PowerConsumptionMonitorEngine.buildCpuCoreSnapshots(current, max)

    assertEquals(4, cores.size)
    assertEquals("Eficiencia", cores[0].clusterLabel)
    assertEquals(50f, cores[0].usagePercent, 0.1f)
    assertEquals("Rendimiento", cores[2].clusterLabel)
    assertEquals(75f, cores[2].usagePercent, 0.1f)
    assertEquals("Principal", cores[3].clusterLabel)
    assertEquals(80f, cores[3].usagePercent, 0.1f)
  }

  @Test
  fun buildCpuCoreSnapshots_manejaNucleosUniformesYListaVacia() {
    assertTrue(PowerConsumptionMonitorEngine.buildCpuCoreSnapshots(emptyList(), emptyList()).isEmpty())

    val uniform = PowerConsumptionMonitorEngine.buildCpuCoreSnapshots(listOf(1000L, 2000L), listOf(2000L, 2000L))
    assertEquals("Núcleo general", uniform[0].clusterLabel)
    assertEquals("Núcleo general", uniform[1].clusterLabel)
  }

  @Test
  fun parseDumpsysPowerWakelocks_detectaBloqueosRealesEIgnoraPropioPaqueteYAndroid() {
    val dump =
      """
      Wake Locks: size=4
        PARTIAL_WAKE_LOCK              'SyncService' ACQ=-1m (uid=10240 pid=1234 pkg=com.example.social)
        PARTIAL_WAKE_LOCK              'PushKeepAlive' ACQ=-2m (uid=10240 pid=1234 pkg=com.example.social)
        FULL_WAKE_LOCK                 'VideoPlayer' ACQ=-10s (uid=10250 pid=1450 pkg=com.example.video)
        PARTIAL_WAKE_LOCK              'SelfLock' ACQ=-5s (uid=10299 pid=2000 pkg=com.nexttools.app)
        PARTIAL_WAKE_LOCK              'SystemLock' ACQ=-5s (uid=1000 pid=800 pkg=android)
      """.trimIndent()

    val parsed =
      PowerConsumptionMonitorEngine.parseDumpsysPowerWakelocks(
        powerDump = dump,
        ownPackageName = "com.nexttools.app",
        appLabelResolver = { pkg -> pkg.substringAfterLast('.') },
      )

    assertEquals(2, parsed.size)
    val social = parsed.first { it.packageName == "com.example.social" }
    assertEquals(WakeupSourceKind.ACTIVE_WAKELOCK, social.sourceKind)
    assertEquals(PowerDrainSeverity.ALTO, social.severity)
    assertTrue(social.countOrDurationLabel.contains("2 bloqueos"))

    val video = parsed.first { it.packageName == "com.example.video" }
    assertEquals(PowerDrainSeverity.ALTO, video.severity)
    assertTrue(video.impactSummary.contains("pantalla", ignoreCase = true))
  }

  @Test
  fun convertAlarmDrainersYMergeBackgroundActivity_priorizanSinDuplicados() {
    val wakelockItem =
      BackgroundWakeupItem(
        appName = "Mensajería",
        packageName = "com.example.chat",
        sourceKind = WakeupSourceKind.ACTIVE_WAKELOCK,
        countOrDurationLabel = "1 bloqueo activo ahora",
        severity = PowerDrainSeverity.MODERADO,
        impactSummary = "Mantiene el procesador despierto.",
      )
    val alarmItems =
      PowerConsumptionMonitorEngine.convertAlarmDrainersToWakeupItems(
        drainers =
          listOf(
            BatteryDrainerItem("com.example.chat", wakeupsCount = 80, detailLabel = "Alto"),
            BatteryDrainerItem("com.example.clima", wakeupsCount = 22, detailLabel = "Medio"),
            BatteryDrainerItem("com.nexttools.app", wakeupsCount = 99, detailLabel = "Propio"),
          ),
        ownPackageName = "com.nexttools.app",
      )
    val usageItems =
      listOf(
        BackgroundWakeupItem(
          appName = "Clima",
          packageName = "com.example.clima",
          sourceKind = WakeupSourceKind.BACKGROUND_ACTIVITY,
          countOrDurationLabel = "15 min hoy",
          severity = PowerDrainSeverity.NORMAL,
          impactSummary = "Actividad moderada.",
        ),
      )

    val merged = PowerConsumptionMonitorEngine.mergeBackgroundActivity(listOf(wakelockItem), alarmItems, usageItems)

    assertEquals(2, merged.size)
    assertFalse(merged.any { it.packageName == "com.nexttools.app" })
    assertEquals("com.example.chat", merged.first().packageName)
    assertEquals(PowerDrainSeverity.ALTO, merged.first().severity)
  }

  @Test
  fun evaluateDrainVerdict_emiteVeredictoYConsejosEnEspanolCotidiano() {
    val highSnapshot =
      HardwareSnapshot(
        batteryPercent = 20,
        batteryCharging = false,
        batteryPowerWatts = 5.4f,
        batteryTempCelsius = 41.2f,
        estimatedCpuLoadPercent = 82f,
      )
    val poorSleep = DeepSleepStats(totalMinutes = 120, deepSleepMinutes = 20, awakeMinutes = 100, deepSleepPercent = 16)

    val (verdictHigh, severityHigh, recsHigh) =
      PowerConsumptionMonitorEngine.evaluateDrainVerdict(
        snapshot = highSnapshot,
        deepSleep = poorSleep,
        activeWakelocksCount = 2,
        highDrainAppsCount = 1,
        isPowerSaveMode = false,
      )
    assertEquals(PowerDrainSeverity.ALTO, severityHigh)
    assertTrue(verdictHigh.contains("elevado", ignoreCase = true))
    assertTrue(recsHigh.size >= 4)

    val normalSnapshot =
      HardwareSnapshot(
        batteryPercent = 84,
        batteryCharging = false,
        batteryPowerWatts = 1.4f,
        batteryTempCelsius = 30.5f,
        estimatedCpuLoadPercent = 18f,
      )
    val goodSleep = DeepSleepStats(totalMinutes = 120, deepSleepMinutes = 90, awakeMinutes = 30, deepSleepPercent = 75)
    val (_, severityNormal, recsNormal) =
      PowerConsumptionMonitorEngine.evaluateDrainVerdict(
        snapshot = normalSnapshot,
        deepSleep = goodSleep,
        activeWakelocksCount = 0,
        highDrainAppsCount = 0,
        isPowerSaveMode = false,
      )
    assertEquals(PowerDrainSeverity.NORMAL, severityNormal)
    assertEquals(1, recsNormal.size)
  }

  @Test
  fun privilegeCommandPolicy_permiteDumpsysPowerSoloLecturaYRechazaInyeccion() {
    assertTrue(PrivilegeCommandPolicy.isAllowedCommand(arrayOf("dumpsys", "power"), "com.nexttools.app"))
    assertFalse(PrivilegeCommandPolicy.isAllowedCommand(arrayOf("dumpsys", "power; id"), "com.nexttools.app"))
    assertFalse(PrivilegeCommandPolicy.isAllowedCommand(arrayOf("dumpsys", "power", "--reset"), "com.nexttools.app"))
  }
}
