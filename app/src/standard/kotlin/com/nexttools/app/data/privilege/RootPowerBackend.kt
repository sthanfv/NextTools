package com.nexttools.app.data.privilege

import android.content.Context
import android.content.Intent
import com.nexttools.app.domain.model.PowerRootStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Implementación estándar (Google Play Store) del backend Nivel 3.
 *
 * Esta variante se compila por defecto (`enablePowerRoot = false`) y garantiza que el binario
 * final de Play Store no contenga ninguna invocación de privilegios elevados ni escritura sysfs.
 */
class RootPowerBackend(@Suppress("UNUSED_PARAMETER") private val context: Context) {

  private val _status = MutableStateFlow(PowerRootStatus(isPowerBuild = false))
  val status: StateFlow<PowerRootStatus> = _status.asStateFlow()

  fun detectRootEnvironmentPassively(): PowerRootStatus = _status.value

  @Suppress("FunctionOnlyReturningConstant")
  fun createOpenRootManagerIntent(): Intent? = null

  suspend fun refreshRootStatus(): PowerRootStatus = _status.value

  suspend fun applyChargeLimit(@Suppress("UNUSED_PARAMETER") targetPercent: Int): Pair<Boolean, String> =
    false to STANDARD_BUILD_MESSAGE

  suspend fun scanSafeOrphans(): PowerRootStatus = _status.value

  suspend fun deleteSafeOrphan(@Suppress("UNUSED_PARAMETER") path: String): Pair<Boolean, String> =
    false to STANDARD_BUILD_MESSAGE

  suspend fun applyCpuGovernor(@Suppress("UNUSED_PARAMETER") governor: String): Pair<Boolean, String> =
    false to STANDARD_BUILD_MESSAGE

  fun setAdvancedSystemWritesUnlocked(@Suppress("UNUSED_PARAMETER") unlocked: Boolean): PowerRootStatus =
    _status.value

  suspend fun readPrivilegedDumpsys(@Suppress("UNUSED_PARAMETER") args: Array<String>): Pair<Boolean, String> =
    false to STANDARD_BUILD_MESSAGE

  suspend fun executeGovernanceCommand(@Suppress("UNUSED_PARAMETER") args: Array<String>): Pair<Boolean, String> =
    false to STANDARD_BUILD_MESSAGE

  companion object {
    private const val STANDARD_BUILD_MESSAGE =
      "Compilación estándar Google Play: el motor Root Nivel 3 solo se incluye al compilar con -PenablePowerRoot=true."
  }
}
