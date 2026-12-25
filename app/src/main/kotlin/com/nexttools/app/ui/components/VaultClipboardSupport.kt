package com.nexttools.app.ui.components

import android.app.Activity
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.Build
import android.os.PersistableBundle
import android.view.Window
import android.view.WindowManager
import com.nexttools.app.NextToolsApplication
import java.util.WeakHashMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

internal const val VAULT_CLIPBOARD_CLEAR_DELAY_MS = 45_000L

/**
 * Estado visual verificable del flag de privacidad de pantalla (`FLAG_SECURE`) en la ventana activa.
 */
enum class ScreenPrivacyFlagState {
  /** La app solicitó `FLAG_SECURE` y el bit real está presente en `WindowManager.LayoutParams`. */
  PROTECTED,

  /** La sección actual no muestra secretos todavía; la protección se activará al escribir o desbloquear. */
  STANDBY,

  /** La app solicitó `FLAG_SECURE`, pero la ventana no refleja el bit activo (anulación externa o sin ventana). */
  OVERRIDDEN_OR_UNAVAILABLE,
}

/** Resuelve la Activity anfitriona desenvolviendo ContextWrappers. */
internal fun Context.findHostActivity(): Activity? {
  var cursor: Context? = this
  while (cursor is ContextWrapper) {
    if (cursor is Activity) return cursor
    cursor = cursor.baseContext
  }
  return cursor as? Activity
}

/**
 * Coordinador centralizado por contador de referencias para `FLAG_SECURE` y miniaturas de Recientes.
 * Evita condiciones de carrera donde el `onDispose` de un componente saliente borra `FLAG_SECURE`
 * mientras otro componente visible (p. ej. Bóveda o QR Wi-Fi) sigue mostrando secretos en pantalla.
 */
internal object WindowSecureFlagCoordinator {
  private val lock = Any()
  private val activeTokensByKey = WeakHashMap<Any, MutableSet<String>>()
  private val _stateRevision = MutableStateFlow(0L)

  /** Revisión reactiva incrementada cada vez que cambia el conjunto de tokens protegidos. */
  val stateRevision: StateFlow<Long> = _stateRevision.asStateFlow()

  internal fun acquireToken(scopeKey: Any, token: String): Boolean =
    synchronized(lock) {
      val tokens = activeTokensByKey.getOrPut(scopeKey) { mutableSetOf() }
      tokens.add(token)
      tokens.isNotEmpty()
    }.also { _stateRevision.value += 1L }

  internal fun releaseToken(scopeKey: Any, token: String): Boolean =
    synchronized(lock) {
      val tokens = activeTokensByKey[scopeKey] ?: return@synchronized false
      tokens.remove(token)
      if (tokens.isEmpty()) {
        activeTokensByKey.remove(scopeKey)
        true
      } else {
        false
      }
    }.also { _stateRevision.value += 1L }

  internal fun isTokenScopeProtected(scopeKey: Any): Boolean =
    synchronized(lock) { activeTokensByKey[scopeKey]?.isNotEmpty() == true }

  /**
   * Evalúa de forma pura y testeable el estado visual real del flag de privacidad de pantalla.
   */
  internal fun resolveVisualState(
    coordinatorExpectsSecure: Boolean,
    windowHasSecureFlag: Boolean,
  ): ScreenPrivacyFlagState =
    when {
      coordinatorExpectsSecure && windowHasSecureFlag -> ScreenPrivacyFlagState.PROTECTED
      coordinatorExpectsSecure && !windowHasSecureFlag -> ScreenPrivacyFlagState.OVERRIDDEN_OR_UNAVAILABLE
      windowHasSecureFlag -> ScreenPrivacyFlagState.PROTECTED
      else -> ScreenPrivacyFlagState.STANDBY
    }

  /**
   * Inspecciona el estado real del bit `FLAG_SECURE` en [window] cruzándolo con los tokens activos.
   */
  fun inspectWindowState(window: Window?, expectProtectedNow: Boolean = false): ScreenPrivacyFlagState {
    val coordinatorProtected = window != null && isTokenScopeProtected(window)
    val expectsSecure = expectProtectedNow || coordinatorProtected
    val windowFlagPresent =
      window?.attributes?.flags?.let { (it and WindowManager.LayoutParams.FLAG_SECURE) != 0 } == true
    return resolveVisualState(
      coordinatorExpectsSecure = expectsSecure,
      windowHasSecureFlag = windowFlagPresent,
    )
  }

  fun acquire(window: Window?, token: String, activity: Activity? = null) {
    if (window == null) return
    if (acquireToken(window, token)) {
      window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        activity?.setRecentsScreenshotEnabled(false)
      }
    }
  }

  fun release(window: Window?, token: String, activity: Activity? = null) {
    if (window == null) return
    if (releaseToken(window, token)) {
      window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        activity?.setRecentsScreenshotEnabled(true)
      }
    }
  }
}

/** Abre el selector nativo de Android para compartir un texto previamente cifrado. */
internal fun shareProtectedVaultText(context: Context, text: String, onNotify: (String) -> Unit) {
  val sendIntent = Intent(Intent.ACTION_SEND).apply {
    type = "text/plain"
    putExtra(Intent.EXTRA_TEXT, text)
  }
  val chooser = Intent.createChooser(sendIntent, "Enviar mensaje protegido").apply {
    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
  }
  runCatching { context.startActivity(chooser) }
    .onFailure { onNotify("No hay apps disponibles para compartir el mensaje.") }
}

/**
 * Copia una clave o mensaje sensible al portapapeles marcándolo como confidencial en Android 13+
 * (`EXTRA_IS_SENSITIVE`) y delegando la limpieza automática a 45 s en [AppContainer] (compatible con 2º plano en Android 10+).
 */
internal fun copyVaultSecretWithAutoClear(context: Context, secret: String, label: String) {
  val appCtx = context.applicationContext
  val clipboard = appCtx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
  val clip = ClipData.newPlainText(label, secret)
  if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
    clip.description.extras = PersistableBundle().apply {
      putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
    }
  }
  runCatching { clipboard.setPrimaryClip(clip) }
  (appCtx as? NextToolsApplication)?.container?.scheduleSensitiveClipboardClear(secret, VAULT_CLIPBOARD_CLEAR_DELAY_MS)
}
