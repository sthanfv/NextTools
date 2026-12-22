package com.nexttools.app.data.governance

import android.content.Context
import android.content.Intent
import com.nexttools.app.core.execution.ResourceBudget
import com.nexttools.app.core.execution.ResourceTier
import com.nexttools.app.core.privilege.ShizukuPrivilegeBridge
import com.nexttools.app.data.privilege.RootPowerBackend
import com.nexttools.app.data.storage.AlertPreferencesRepository
import com.nexttools.app.domain.governance.AndroidProfileShortcut
import com.nexttools.app.domain.governance.QuickOptimizationProfile
import com.nexttools.app.domain.governance.QuickOptimizationProfilePolicy
import com.nexttools.app.domain.governance.QuickProfileUiState
import com.nexttools.app.domain.model.LocalAlertConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Ejecutor sincronizado de Perfiles Rápidos de Optimización (Ahorro / Equilibrado / Juego).
 * Mantiene una única fuente de verdad compartida entre Salud y Limpieza y Juegos, serializando
 * transiciones con [Mutex] para evitar carreras al tocar rápido entre perfiles.
 */
class QuickOptimizationProfileRepository(
  private val context: Context,
  private val governanceRepository: SystemGovernanceRepository,
  private val gameBoosterRepository: GameBoosterRepository,
  private val alertPreferencesRepository: AlertPreferencesRepository,
  private val shizukuBridge: ShizukuPrivilegeBridge,
  private val rootPowerBackend: RootPowerBackend,
  private val budgetProvider: () -> ResourceBudget,
) {

  private val applyMutex = Mutex()
  private val _state = MutableStateFlow(QuickProfileUiState())
  val state: StateFlow<QuickProfileUiState> = _state.asStateFlow()

  /**
   * Aplica el perfil solicitado combinando ajustes locales reales de Android con acciones
   * privilegiadas seguras (solo si Shizuku o Power Root están activos y autorizados).
   */
  suspend fun applyProfile(
    profile: QuickOptimizationProfile,
    offlineModeEnabled: Boolean,
    onAlertConfigChanged: (LocalAlertConfig) -> Unit = {},
  ): QuickProfileUiState =
    applyMutex.withLock {
      _state.update { it.copy(isApplying = true) }
      try {
        val result =
          withContext(Dispatchers.IO) {
            ensureActive()
            val rootStatus = rootPowerBackend.status.value
            val budget = budgetProvider()
            val shizukuReady = shizukuBridge.isShizukuReady()
            val plan =
              QuickOptimizationProfilePolicy.buildPlan(
                profile = profile,
                shizukuReady = shizukuReady,
                isPowerBuild = rootStatus.isPowerBuild,
                rootGranted = rootStatus.rootGranted,
                advancedSystemWritesUnlocked = rootStatus.advancedSystemWritesUnlocked,
                offlineModeEnabled = offlineModeEnabled,
                isEmergencyMemory = budget.tier == ResourceTier.EMERGENCY_THROTTLE,
              )

            val appliedSteps = mutableListOf<String>()
            val omittedNotes = plan.omittedReasons.toMutableList()

            // 1. Ajuste local Wi-Fi de baja latencia (activar en Juego o liberar en Ahorro/Equilibrado)
            if (plan.enableWifiLowLatency) {
              val acquired = gameBoosterRepository.setWifiLowLatencyEnabled(true)
              if (acquired) {
                appliedSteps.add("Wi-Fi de baja latencia activado (se libera al minimizar).")
              } else {
                omittedNotes.add("No hay Wi-Fi disponible para activar baja latencia en este momento.")
              }
            } else {
              val wasHeld = gameBoosterRepository.isWifiLowLatencyHeld()
              gameBoosterRepository.setWifiLowLatencyEnabled(false)
              if (wasHeld) {
                appliedSteps.add("Bloqueo Wi-Fi de baja latencia liberado para ahorrar energía.")
              } else if (profile == QuickOptimizationProfile.EQUILIBRADO) {
                appliedSteps.add("Estado local equilibrado sin bloqueos activos.")
              }
            }

            // 2. Cuidado inteligente de carga al 80 % en perfil Ahorro (100 % local, sin Root)
            if (plan.enableSmartCharge80) {
              val currentCfg = alertPreferencesRepository.currentConfig
              if (!currentCfg.smartChargeAlertEnabled) {
                val updatedCfg =
                  currentCfg.copy(
                    smartChargeAlertEnabled = true,
                    smartChargeTargetPercent = 80,
                  )
                alertPreferencesRepository.saveConfig(updatedCfg)
                onAlertConfigChanged(updatedCfg)
                appliedSteps.add("Alerta inteligente de carga activada al 80 % para cuidar tu batería.")
              } else {
                appliedSteps.add("Alerta de carga (${currentCfg.smartChargeTargetPercent} %) ya activa.")
              }
            }

            // 3. Limpieza global de cachés en Nivel 2/3 si el presupuesto de memoria lo permite
            if (plan.trimGlobalCachesIfPrivileged) {
              ensureActive()
              val trimOutcome =
                withTimeoutOrNull(PRIVILEGED_STEP_TIMEOUT_MS) {
                  runCatching {
                    when {
                      shizukuReady -> shizukuBridge.trimAllAppCaches().first
                      rootStatus.isPowerBuild && rootStatus.rootGranted ->
                        rootPowerBackend.executeGovernanceCommand(arrayOf("pm", "trim-caches", "4096G")).first
                      else -> false
                    }
                  }.getOrDefault(false)
                }
              when (trimOutcome) {
                true -> appliedSteps.add("Cachés temporales de aplicaciones recortadas con modo avanzado.")
                null -> omittedNotes.add("El recorte global de cachés tardó demasiado y se omitió para no bloquear el perfil.")
                false -> omittedNotes.add("No se pudo recortar cachés globales en este momento.")
              }
            }

            // 4. Perfil de procesador (solo en Power Root con candado de escrituras desbloqueado)
            plan.targetCpuGovernor?.let { governor ->
              ensureActive()
              val govOutcome =
                withTimeoutOrNull(PRIVILEGED_STEP_TIMEOUT_MS) {
                  try {
                    governanceRepository.applySafeCpuGovernor(governor)
                  } catch (ce: CancellationException) {
                    throw ce
                  } catch (_: Exception) {
                    false to "No se pudo ajustar el perfil del procesador."
                  }
                }
              when {
                govOutcome == null ->
                  omittedNotes.add("El ajuste del procesador excedió el tiempo seguro y se omitió.")
                govOutcome.first ->
                  appliedSteps.add("Modo de energía del procesador ajustado para ${profile.label}.")
                else ->
                  omittedNotes.add(govOutcome.second)
              }
            }

            val summary = buildSummary(profile, appliedSteps, omittedNotes, plan.recommendedShortcut)
            QuickProfileUiState(
              activeProfile = profile,
              isApplying = false,
              appliedSteps = appliedSteps,
              omittedNotes = omittedNotes,
              recommendedShortcut = plan.recommendedShortcut,
              statusSummary = summary,
            )
          }
        _state.value = result
        result
      } catch (ce: CancellationException) {
        _state.update { it.copy(isApplying = false) }
        throw ce
      } catch (_: Exception) {
        val fallback =
          _state.value.copy(
            isApplying = false,
            statusSummary = "No se pudo completar el cambio al perfil ${profile.label}.",
          )
        _state.value = fallback
        fallback
      }
    }

  /**
   * Abre la pantalla oficial de ajustes de Android asociada al perfil, con respaldo seguro a Ajustes generales
   * si el fabricante omitió esa actividad específica (cero ActivityNotFoundException).
   */
  fun openAndroidShortcut(shortcut: AndroidProfileShortcut): Pair<Boolean, String> {
    val primary = Intent(shortcut.primaryAction).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (runCatching { context.startActivity(primary) }.isSuccess) {
      return true to "Abriendo ${shortcut.buttonLabel.removePrefix("Abrir ")} de Android."
    }
    val fallback = Intent(shortcut.fallbackAction).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    return if (runCatching { context.startActivity(fallback) }.isSuccess) {
      true to "Tu equipo no expone acceso directo; abriendo Ajustes generales de Android."
    } else {
      false to "Android no permitió abrir esta pantalla de ajustes en este dispositivo."
    }
  }

  /** Restaura cualquier estado transitorio de bloqueo Wi-Fi al minimizar la app. */
  fun onAppBackgrounded() {
    _state.update { cur -> cur.copy(isApplying = false) }
  }

  private fun buildSummary(
    profile: QuickOptimizationProfile,
    applied: List<String>,
    omitted: List<String>,
    shortcut: AndroidProfileShortcut?,
  ): String =
    when {
      applied.isNotEmpty() ->
        "Perfil ${profile.label} aplicado: ${applied.first()}"
      shortcut != null ->
        "Perfil ${profile.label} listo. Usa «${shortcut.buttonLabel}» para completar el ajuste en Android."
      omitted.isNotEmpty() ->
        "Perfil ${profile.label}: ${omitted.first()}"
      else ->
        "Perfil ${profile.label} activo."
    }

  companion object {
    const val PRIVILEGED_STEP_TIMEOUT_MS = 8_000L
  }
}
