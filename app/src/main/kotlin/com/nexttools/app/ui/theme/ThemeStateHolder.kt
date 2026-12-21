package com.nexttools.app.ui.theme

import android.content.Context
import android.os.Build
import android.os.Trace
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.nexttools.app.domain.model.ThemePreference
import java.util.concurrent.atomic.AtomicInteger

/**
 * Instantánea inmutable del estado visual activo de NextTools.
 * Concentra preferencia, colores dinámicos, modo oscuro efectivo y tokens de superficie
 * en un único valor atómico para evitar actualizaciones parciales o desfasadas entre composables.
 */
@Immutable
data class ThemeUiState(
  val preference: ThemePreference = ThemePreference.SISTEMA,
  val dynamicColorEnabled: Boolean = true,
  val systemInDarkTheme: Boolean = false,
  val amoledBlackEnabled: Boolean = false,
) {
  val isDarkTheme: Boolean = resolveDarkTheme(preference, systemInDarkTheme)

  val surfaces: NextToolsSurfaceColors =
    when {
      !isDarkTheme -> LightSurfaceColors
      amoledBlackEnabled -> AmoledSurfaceColors
      else -> DarkSurfaceColors
    }
}

/**
 * Contenedor de estado centralizado (`State Holder`) para el cambio de tema Material Design 3.
 *
 * Garantiza actualizaciones instantáneas y libres de *jank* en toda la aplicación:
 * - Mutación síncrona en un único Snapshot de Compose (`mutableStateOf`) sin esperar saltos de corrutina.
 * - Caché local de [ColorScheme] por polaridad para evitar consultas repetidas a recursos del sistema
 *   (`dynamicDarkColorScheme` / `dynamicLightColorScheme`) en cada pulsación sobre el hilo principal.
 * - Fuente única de verdad compartida vía [LocalThemeStateHolder] (`compositionLocalOf`) para recomponer
 *   únicamente los composables lectores en el mismo fotograma exacto.
 */
@Stable
class ThemeStateHolder(
  initialPreference: ThemePreference = ThemePreference.SISTEMA,
  initialDynamicColorEnabled: Boolean = true,
  initialSystemInDarkTheme: Boolean = false,
  initialAmoledBlackEnabled: Boolean = false,
  private val lightFallbackScheme: ColorScheme = LightColorScheme,
  private val darkFallbackScheme: ColorScheme = DarkColorScheme,
  private val dynamicColorSchemeProvider: ((Boolean) -> ColorScheme)? = null,
  private val onPersistThemeChange: (ThemePreference, Boolean) -> Unit = { _, _ -> },
  private val onPersistAmoledChange: (Boolean) -> Unit = {},
) {

  private var cachedDynamicLight: ColorScheme? = null
  private var cachedDynamicDark: ColorScheme? = null
  private var cachedAmoledDynamicDark: ColorScheme? = null
  private var cachedAmoledFallbackDark: ColorScheme? = null
  private var userMutatedLocally: Boolean = false
  private val asyncTraceCookieCounter = AtomicInteger(1)
  private val pendingFrameTraceCookie = AtomicInteger(NO_PENDING_TRACE_COOKIE)

  var uiState: ThemeUiState by
    mutableStateOf(
      ThemeUiState(
        preference = initialPreference,
        dynamicColorEnabled = initialDynamicColorEnabled,
        systemInDarkTheme = initialSystemInDarkTheme,
        amoledBlackEnabled = initialAmoledBlackEnabled,
      )
    )
    private set

  /**
   * Pre-calienta los esquemas dinámicos claro/oscuro fuera de la pulsación del usuario
   * para que el primer cambio de modo sea una sustitución de referencia sin asignaciones.
   */
  fun prewarmColorSchemes() {
    val provider = dynamicColorSchemeProvider ?: return
    if (cachedDynamicLight == null) {
      cachedDynamicLight = runCatching { provider(false) }.getOrNull()
    }
    if (cachedDynamicDark == null) {
      cachedDynamicDark = runCatching { provider(true) }.getOrNull()
    }
    if (cachedAmoledDynamicDark == null) {
      cachedDynamicDark?.let {
        cachedAmoledDynamicDark = resolveDarkColorSchemeForAmoled(it, isDarkTheme = true, amoledBlackEnabled = true)
      }
    }
  }

  /**
   * Invalida los esquemas Material You en caché cuando cambia la configuración del sistema o el fondo.
   */
  fun invalidateDynamicSchemeCache() {
    cachedDynamicLight = null
    cachedDynamicDark = null
    cachedAmoledDynamicDark = null
  }

  /**
   * Devuelve el [ColorScheme] efectivo desde caché en O(1) sin reconstruir paletas en el frame activo.
   */
  fun resolveColorScheme(state: ThemeUiState = uiState): ColorScheme {
    val provider = dynamicColorSchemeProvider
    val useDynamic = state.dynamicColorEnabled && provider != null
    if (!state.isDarkTheme) {
      return if (useDynamic) {
        cachedDynamicLight ?: runCatching { provider(false) }.getOrNull()?.also { cachedDynamicLight = it }
          ?: lightFallbackScheme
      } else {
        lightFallbackScheme
      }
    }
    val darkBase =
      if (useDynamic) {
        cachedDynamicDark ?: runCatching { provider(true) }.getOrNull()?.also { cachedDynamicDark = it }
      } else {
        null
      }
    if (!state.amoledBlackEnabled) return darkBase ?: darkFallbackScheme
    return if (darkBase != null) {
      cachedAmoledDynamicDark
        ?: resolveDarkColorSchemeForAmoled(darkBase, isDarkTheme = true, amoledBlackEnabled = true).also {
          cachedAmoledDynamicDark = it
        }
    } else {
      cachedAmoledFallbackDark
        ?: resolveDarkColorSchemeForAmoled(darkFallbackScheme, isDarkTheme = true, amoledBlackEnabled = true).also {
          cachedAmoledFallbackDark = it
        }
    }
  }

  /**
   * Cambia de forma síncrona e instantánea la preferencia de tema y persiste en segundo plano.
   * Emite secciones de traza Perfetto para auditar latencia a 120 FPS y descarta llamadas redundantes.
   */
  fun selectThemePreference(preference: ThemePreference): Boolean {
    val current = uiState
    if (current.preference == preference) return false
    traceThemeSection(TRACE_THEME_STATE_MUTATION) {
      beginPendingFrameTrace()
      userMutatedLocally = true
      val updated = current.copy(preference = preference)
      uiState = updated
      onPersistThemeChange(updated.preference, updated.dynamicColorEnabled)
    }
    return true
  }

  /**
   * Alterna secuencialmente `Sistema -> Claro -> Oscuro -> Sistema` en un único fotograma
   * y devuelve la nueva preferencia aplicada.
   */
  fun cycleThemePreference(): ThemePreference {
    val next = uiState.preference.next()
    selectThemePreference(next)
    return next
  }

  /**
   * Activa o desactiva Material You (colores dinámicos) de forma instantánea y sincronizada.
   */
  fun setDynamicColorEnabled(enabled: Boolean): Boolean {
    val current = uiState
    if (current.dynamicColorEnabled == enabled) return false
    traceThemeSection(TRACE_THEME_STATE_MUTATION) {
      beginPendingFrameTrace()
      userMutatedLocally = true
      val updated = current.copy(dynamicColorEnabled = enabled)
      uiState = updated
      onPersistThemeChange(updated.preference, updated.dynamicColorEnabled)
    }
    return true
  }

  /**
   * Activa o desactiva el modo negro puro AMOLED (`#000000`) en un único fotograma sin tirones.
   */
  fun setAmoledBlackEnabled(enabled: Boolean): Boolean {
    val current = uiState
    if (current.amoledBlackEnabled == enabled) return false
    traceThemeSection(TRACE_THEME_STATE_MUTATION) {
      beginPendingFrameTrace()
      userMutatedLocally = true
      val updated = current.copy(amoledBlackEnabled = enabled)
      uiState = updated
      onPersistAmoledChange(enabled)
    }
    return true
  }

  /** Indica si existe una traza asíncrona de fotograma de cambio de tema pendiente de confirmación. */
  fun hasPendingFrameTrace(): Boolean = pendingFrameTraceCookie.get() != NO_PENDING_TRACE_COOKIE

  /**
   * Cierra la sección asíncrona [TRACE_THEME_TRANSITION_FRAME] al confirmarse el frame en Choreographer,
   * midiendo el tiempo exacto extremo a extremo desde el toque hasta el renderizado a 120 FPS.
   */
  fun completePendingFrameTrace() {
    val cookie = pendingFrameTraceCookie.getAndSet(NO_PENDING_TRACE_COOKIE)
    if (cookie != NO_PENDING_TRACE_COOKIE && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      runCatching { Trace.endAsyncSection(TRACE_THEME_TRANSITION_FRAME, cookie) }
    }
  }

  private fun beginPendingFrameTrace() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
    val cookie = asyncTraceCookieCounter.getAndIncrement()
    val previousCookie = pendingFrameTraceCookie.getAndSet(cookie)
    if (previousCookie != NO_PENDING_TRACE_COOKIE) {
      runCatching { Trace.endAsyncSection(TRACE_THEME_TRANSITION_FRAME, previousCookie) }
    }
    runCatching { Trace.beginAsyncSection(TRACE_THEME_TRANSITION_FRAME, cookie) }
  }

  /**
   * Sincroniza la polaridad del sistema operativo cuando Android cambia entre modo claro y oscuro.
   */
  fun updateSystemInDarkTheme(systemInDarkTheme: Boolean) {
    val current = uiState
    if (current.systemInDarkTheme != systemInDarkTheme) {
      uiState = current.copy(systemInDarkTheme = systemInDarkTheme)
    }
  }

  /**
   * Hidrata el estado desde almacenamiento persistente sin sobrescribir una interacción más reciente
   * realizada por el usuario antes de concluir la lectura inicial en disco.
   */
  fun syncFromPersistedConfig(
    preference: ThemePreference,
    dynamicColorEnabled: Boolean,
    amoledBlackEnabled: Boolean? = null,
    forceOverride: Boolean = false,
  ) {
    if (userMutatedLocally && !forceOverride) return
    val current = uiState
    val nextAmoled = amoledBlackEnabled ?: current.amoledBlackEnabled
    val changed =
      current.preference != preference ||
        current.dynamicColorEnabled != dynamicColorEnabled ||
        current.amoledBlackEnabled != nextAmoled
    if (changed) {
      uiState =
        current.copy(
          preference = preference,
          dynamicColorEnabled = dynamicColorEnabled,
          amoledBlackEnabled = nextAmoled,
        )
    }
  }

  companion object {
    /** Sección Perfetto de la mutación síncrona en [ThemeStateHolder]. */
    const val TRACE_THEME_STATE_MUTATION = "NextToolsThemeStateMutation"

    /** Sección Perfetto de resolución de [ColorScheme] y aplicación en [NextToolsTheme]. */
    const val TRACE_THEME_APPLY = "NextToolsThemeApply"

    /** Sección asíncrona Perfetto desde el toque hasta la confirmación del fotograma en Choreographer. */
    const val TRACE_THEME_TRANSITION_FRAME = "NextToolsThemeTransitionFrame"

    /** Identificador estable para UI Automator / Macrobenchmark del botón de cambio de tema. */
    const val THEME_TOGGLE_TEST_TAG = "nexttools_theme_toggle"

    private const val NO_PENDING_TRACE_COOKIE = -1
  }
}

/**
 * Envuelve un bloque crítico en una sección de traza de sistema Android (`android.os.Trace`),
 * tolerando la ejecución en pruebas unitarias JVM puras sin Robolectric.
 */
internal inline fun <T> traceThemeSection(label: String, block: () -> T): T {
  val started = runCatching {
    Trace.beginSection(label)
    true
  }.getOrDefault(false)
  return try {
    block()
  } finally {
    if (started) {
      runCatching { Trace.endSection() }
    }
  }
}

/**
 * Proveedor reactivo (`compositionLocalOf`) del controlador centralizado de tema.
 * Usar `compositionLocalOf` en lugar de `staticCompositionLocalOf` evita invalidar subárboles
 * que no leen el tema, manteniendo transiciones en 1 solo fotograma sin tirones.
 */
val LocalThemeStateHolder =
  compositionLocalOf<ThemeStateHolder> {
    ThemeStateHolder()
  }

/**
 * Crea y recuerda un [ThemeStateHolder] vinculado al [Context] actual con caché de esquemas
 * Material You en Android 12+ (API 31+).
 */
@Composable
fun rememberThemeStateHolder(
  initialPreference: ThemePreference = ThemePreference.SISTEMA,
  initialDynamicColorEnabled: Boolean = true,
  initialAmoledBlackEnabled: Boolean = false,
  systemInDarkTheme: Boolean,
  onPersistThemeChange: (ThemePreference, Boolean) -> Unit = { _, _ -> },
  onPersistAmoledChange: (Boolean) -> Unit = {},
): ThemeStateHolder {
  val context = LocalContext.current
  val configuration = LocalConfiguration.current
  val appContext = context.applicationContext ?: context
  val currentPersistCallback by rememberUpdatedState(onPersistThemeChange)
  val currentAmoledCallback by rememberUpdatedState(onPersistAmoledChange)
  val holder =
    remember(appContext) {
      val dynamicProvider: ((Boolean) -> ColorScheme)? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
          { isDark -> resolveSystemDynamicScheme(appContext, isDark) }
        } else {
          null
        }
      ThemeStateHolder(
        initialPreference = initialPreference,
        initialDynamicColorEnabled = initialDynamicColorEnabled,
        initialSystemInDarkTheme = systemInDarkTheme,
        initialAmoledBlackEnabled = initialAmoledBlackEnabled,
        dynamicColorSchemeProvider = dynamicProvider,
        onPersistThemeChange = { pref, dynamic -> currentPersistCallback(pref, dynamic) },
        onPersistAmoledChange = { amoled -> currentAmoledCallback(amoled) },
      ).also { it.prewarmColorSchemes() }
    }
  SideEffect { holder.updateSystemInDarkTheme(systemInDarkTheme) }
  LaunchedEffect(configuration) {
    holder.invalidateDynamicSchemeCache()
    holder.prewarmColorSchemes()
  }
  return holder
}

private fun resolveSystemDynamicScheme(context: Context, isDark: Boolean): ColorScheme =
  if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
    if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
  } else {
    if (isDark) DarkColorScheme else LightColorScheme
  }
