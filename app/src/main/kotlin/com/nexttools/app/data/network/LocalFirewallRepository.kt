package com.nexttools.app.data.network

import android.content.Context
import android.content.Intent
import android.net.VpnService
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import com.nexttools.app.data.governance.UadSafetyCatalog
import com.nexttools.app.domain.model.LocalFirewallState
import com.nexttools.app.service.LocalFirewallVpnService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Repositorio del cortafuegos local por aplicación (Capa 4 — 100 % SDK público VpnService).
 * Persiste la lista de paquetes bloqueados y sincroniza el túnel local sin servidores externos.
 */
class LocalFirewallRepository(private val context: Context) {

  private val prefs by lazy {
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
  }

  val state: StateFlow<LocalFirewallState> = sharedState.asStateFlow()

  private val ioMutex = Mutex()
  @Volatile private var loadedFromDisk = false
  @Volatile private var mutatedBeforeLoad = false

  /**
   * Carga las reglas persistidas en [Dispatchers.IO] sin bloquear el hilo principal durante el
   * arranque frío (cumple `StrictMode.detectDiskReads()`). Preserva ediciones locales previas.
   */
  suspend fun ensureLoaded() {
    if (loadedFromDisk) return
    withContext(Dispatchers.IO) {
      ioMutex.withLock {
        if (loadedFromDisk) return@withLock
        val saved =
          runCatching {
            prefs.getStringSet(KEY_BLOCKED_PACKAGES, emptySet())
              .orEmpty()
              .filter { isPackageEligibleForFirewall(it, context.packageName) }
              .toSet()
          }.getOrDefault(emptySet())
        val shouldAutoRestore =
          runCatching { prefs.getBoolean(KEY_SHOULD_KEEP_ACTIVE, false) }.getOrDefault(false)
        if (!mutatedBeforeLoad) {
          sharedState.update { current ->
            if (current.blockedPackages.isEmpty()) current.copy(blockedPackages = saved) else current
          }
        }
        loadedFromDisk = true
        val activePackages = sharedState.value.blockedPackages
        val needsAutoRestore = shouldAutoRestore && !sharedState.value.isActive && activePackages.isNotEmpty()
        if (needsAutoRestore && createVpnConsentIntent() == null) {
          refreshActiveFirewallService(activePackages)
        }
      }
    }
  }

  /**
   * Comprueba si Android requiere consentimiento explícito del usuario para crear la interfaz VPN local.
   * Devuelve `null` si el permiso VPN ya fue otorgado.
   */
  fun createVpnConsentIntent(): Intent? = runCatching { VpnService.prepare(context) }.getOrNull()

  /**
   * Alterna el bloqueo de red para un paquete específico protegiendo paquetes críticos del sistema.
   */
  suspend fun togglePackageBlocked(packageName: String): Boolean =
    withContext(Dispatchers.IO) {
      ensureLoaded()
      if (!isPackageEligibleForFirewall(packageName, context.packageName)) {
        sharedState.update {
          it.copy(
            lastStatusMessage =
              "Por seguridad, no se puede bloquear esta app porque es esencial para tu teléfono.",
          )
        }
        return@withContext false
      }

      val updated =
        ioMutex.withLock {
          mutatedBeforeLoad = true
          val mutable = sharedState.value.blockedPackages.toMutableSet()
          val added =
            if (mutable.contains(packageName)) {
              mutable.remove(packageName)
              false
            } else {
              mutable.add(packageName)
              true
            }
          prefs.edit { putStringSet(KEY_BLOCKED_PACKAGES, mutable) }
          val message =
            if (added) {
              "App agregada: quedará sin Internet cuando actives el bloqueo."
            } else {
              "App liberada: ya puede usar Internet normalmente."
            }
          sharedState.update {
            it.copy(
              blockedPackages = mutable.toSet(),
              lastStatusMessage = message,
            )
          }
          mutable.toSet()
        }

      if (sharedState.value.isActive) {
        if (updated.isEmpty()) {
          stopFirewall()
        } else {
          refreshActiveFirewallService(updated)
        }
      }
      true
    }

  /**
   * Limpia todas las reglas bloqueadas y detiene el túnel local si estaba activo.
   */
  suspend fun clearAllBlockedPackages() =
    withContext(Dispatchers.IO) {
      ioMutex.withLock {
        mutatedBeforeLoad = true
        loadedFromDisk = true
        prefs.edit { remove(KEY_BLOCKED_PACKAGES).putBoolean(KEY_SHOULD_KEEP_ACTIVE, false) }
        sharedState.update {
          it.copy(
            blockedPackages = emptySet(),
            lastStatusMessage = "Se quitaron todos los bloqueos de Internet.",
          )
        }
      }
      if (sharedState.value.isActive) {
        stopFirewall()
      }
    }

  /**
   * Activa el bloqueo de Internet por app usando el servicio local [LocalFirewallVpnService].
   */
  fun startFirewall(): Boolean {
    val blocked = sharedState.value.blockedPackages
    if (blocked.isEmpty()) {
      sharedState.update {
        it.copy(
          isActive = false,
          lastStatusMessage = "Elige al menos una app antes de activar el bloqueo de Internet.",
        )
      }
      return false
    }
    if (createVpnConsentIntent() != null) {
      sharedState.update {
        it.copy(
          isActive = false,
          lastStatusMessage = "Acepta el permiso de Android para bloquear Internet en las apps elegidas.",
        )
      }
      return false
    }

    persistDesiredActive(context, true)
    val launched = refreshActiveFirewallService(blocked)
    if (!launched) {
      persistDesiredActive(context, false)
    }
    return launched
  }

  /**
   * Detiene el servicio del bloqueo de Internet de forma inmediata y limpia.
   */
  fun stopFirewall() {
    persistDesiredActive(context, false)
    val serviceIntent = Intent(context, LocalFirewallVpnService::class.java)
    runCatching { context.stopService(serviceIntent) }
    updateRuntimeStatus(
      active = false,
      message = "Bloqueo detenido. Todas tus apps tienen acceso normal a Internet.",
    )
  }

  private fun refreshActiveFirewallService(blockedPackages: Set<String>): Boolean {
    val intent =
      Intent(context, LocalFirewallVpnService::class.java).apply {
        action = LocalFirewallVpnService.ACTION_START
        putStringArrayListExtra(
          LocalFirewallVpnService.EXTRA_BLOCKED_PACKAGES,
          ArrayList(blockedPackages),
        )
      }
    return runCatching {
      ContextCompat.startForegroundService(context, intent)
      true
    }.getOrElse {
      updateRuntimeStatus(
        active = false,
        message = "No se pudo iniciar el bloqueo de Internet en este teléfono.",
      )
      false
    }
  }

  companion object {
    private const val PREFS_NAME = "nexttools_firewall_prefs"
    private const val KEY_BLOCKED_PACKAGES = "blocked_packages"
    private const val KEY_SHOULD_KEEP_ACTIVE = "firewall_should_keep_active"

    private val sharedState = MutableStateFlow(LocalFirewallState())

    /**
     * Valida que un paquete sea elegible para bloqueo sin comprometer NextTools ni servicios críticos de Android.
     */
    fun isPackageEligibleForFirewall(targetPackage: String, ownPackage: String): Boolean {
      if (targetPackage.isBlank() || targetPackage == ownPackage) return false
      return UadSafetyCatalog.isPackageSafeToTrim(targetPackage, ownPackage)
    }

    internal fun updateRuntimeStatus(active: Boolean, message: String) {
      sharedState.update { current ->
        current.copy(
          isActive = active,
          lastStatusMessage = message,
          blockedPacketsCount = if (active) current.blockedPacketsCount else 0L,
        )
      }
    }

    /** Actualiza el contador atómico en RAM de paquetes bloqueados por el sumidero local. */
    internal fun updateBlockedPacketsCount(count: Long) {
      val safeCount = count.coerceAtLeast(0L)
      sharedState.update { current ->
        if (current.isActive && current.blockedPacketsCount != safeCount) {
          current.copy(blockedPacketsCount = safeCount)
        } else {
          current
        }
      }
    }

    internal fun currentBlockedPackages(): Set<String> = sharedState.value.blockedPackages

    /**
     * Guarda si el usuario dejó el cortafuegos encendido para restaurarlo tras actualizaciones
     * del APK o reinicios del teléfono sin requerir reconfiguración manual.
     */
    internal fun persistDesiredActive(context: Context, desiredActive: Boolean) {
      runCatching {
        context
          .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
          .edit { putBoolean(KEY_SHOULD_KEEP_ACTIVE, desiredActive) }
      }
    }

    /** Indica si el cortafuegos debe restaurarse automáticamente tras reinicio o actualización. */
    internal fun shouldRestoreFirewallOnRestart(context: Context): Boolean =
      runCatching {
        context
          .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
          .getBoolean(KEY_SHOULD_KEEP_ACTIVE, false)
      }.getOrDefault(false)

    /**
     * Recupera desde disco las reglas persistidas si el proceso de NextTools fue reiniciado por
     * el gestor de energía del fabricante (`START_STICKY` con `intent == null`), evitando que
     * el cortafuegos se apague silenciosamente tras una muerte en segundo plano.
     */
    internal fun loadPersistedBlockedPackages(context: Context): Set<String> {
      val cached = sharedState.value.blockedPackages
      if (cached.isNotEmpty()) return cached
      val restored =
        runCatching {
          context
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getStringSet(KEY_BLOCKED_PACKAGES, emptySet())
            .orEmpty()
            .filter { isPackageEligibleForFirewall(it, context.packageName) }
            .toSet()
        }.getOrDefault(emptySet())
      if (restored.isNotEmpty()) {
        sharedState.update { it.copy(blockedPackages = restored) }
      }
      return restored
    }
  }
}
