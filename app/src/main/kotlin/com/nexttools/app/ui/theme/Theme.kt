package com.nexttools.app.ui.theme

import android.view.Choreographer
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nexttools.app.domain.model.ThemePreference

internal val DarkColorScheme =
  darkColorScheme(
    primary = NextCyanDark,
    onPrimary = NextOnCyanDark,
    primaryContainer = NextCyanContainerDark,
    onPrimaryContainer = NextOnCyanContainerDark,
    secondary = NextMintDark,
    onSecondary = NextOnMintDark,
    secondaryContainer = NextSecondaryContainerDark,
    onSecondaryContainer = NextOnSecondaryContainerDark,
    tertiary = NextIndigoDark,
    background = NextBackgroundDark,
    surface = NextSurfaceDark,
    surfaceVariant = NextSurfaceVariantDark,
    onSurface = NextOnSurfaceDark,
    onSurfaceVariant = NextOnSurfaceVariantDark,
    outline = NextOutlineDark,
  )

internal val LightColorScheme =
  lightColorScheme(
    primary = NextCyanLight,
    onPrimary = NextOnCyanLight,
    primaryContainer = NextCyanContainerLight,
    onPrimaryContainer = NextOnCyanContainerLight,
    secondary = NextMintLight,
    onSecondary = NextOnMintLight,
    secondaryContainer = NextSecondaryContainerLight,
    onSecondaryContainer = NextOnSecondaryContainerLight,
    tertiary = NextIndigoLight,
    background = NextBackgroundLight,
    surface = NextSurfaceLight,
    surfaceVariant = NextSurfaceVariantLight,
    onSurface = NextOnSurfaceLight,
    onSurfaceVariant = NextOnSurfaceVariantLight,
    outline = NextOutlineLight,
  )

/**
 * Tokens inmutables de superficies Liquid Glass sincronizados con el tema activo.
 * Distribuidos mediante [compositionLocalOf] desde [NextToolsTheme], garantizando que solo se
 * recompongan los composables lectores en un único fotograma sin bloquear subárboles no visuales.
 */
@Immutable
data class NextToolsSurfaceColors(
  val canvasBase: Color,
  val cardSurface: Color,
  val cardSurfaceExpanded: Color,
  val cardBorder: Color,
  val cardDivider: Color,
  val dockSurface: Color,
  val dockBorder: Color,
  val primaryOrbAlpha: Float,
  val secondaryOrbAlpha: Float,
  val cardShadowElevation: Dp,
  val dockShadowElevation: Dp,
)

val DarkSurfaceColors =
  NextToolsSurfaceColors(
    canvasBase = Color(0xFF080D16),
    cardSurface = Color(0xFF111A2B),
    cardSurfaceExpanded = Color(0xFF152035),
    cardBorder = Color(0x26FFFFFF),
    cardDivider = Color(0x1FFFFFFF),
    dockSurface = Color(0xFF0E1625),
    dockBorder = Color(0x26FFFFFF),
    primaryOrbAlpha = 0.16f,
    secondaryOrbAlpha = 0.10f,
    cardShadowElevation = 0.dp,
    dockShadowElevation = 0.dp,
  )

val LightSurfaceColors =
  NextToolsSurfaceColors(
    canvasBase = Color(0xFFF4F6FA),
    cardSurface = Color(0xFFFFFFFF),
    cardSurfaceExpanded = Color(0xFFFFFFFF),
    cardBorder = Color(0xFFE4E9F2),
    cardDivider = Color(0xFFE8EDF5),
    dockSurface = Color(0xFFFFFFFF),
    dockBorder = Color(0xFFE2E8F0),
    primaryOrbAlpha = 0.06f,
    secondaryOrbAlpha = 0.05f,
    cardShadowElevation = 1.dp,
    dockShadowElevation = 8.dp,
  )

/**
 * Sistema unificado de formas redondeadas Material Design 3 para NextTools.
 * Elimina esquinas rectas en campos de texto, chips, consolas, tarjetas y hojas modales,
 * reutilizando instancias estáticas sin asignaciones repetidas en recomposición.
 */
val NextToolsShapes =
  Shapes(
    extraSmall = RoundedCornerShape(14.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
  )

/** Forma oficial superior redondeada de la barra de navegación inferior (`NextToolsBottomDock`). */
val NextToolsDockShape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)

/** Forma oficial superior redondeada de las hojas modales (`ModalBottomSheet`). */
val NextToolsSheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)

/**
 * Fuente reactiva de verdad del modo oscuro efectivo dentro del árbol Compose de NextTools.
 * Usa [compositionLocalOf] (y no `staticCompositionLocalOf`) para evitar recomponer subárboles
 * que no dependen del tema al alternar Claro / Oscuro / Sistema.
 */
val LocalNextToolsDarkTheme = compositionLocalOf { false }

/**
 * Fuente reactiva de verdad de superficies Liquid Glass sincronizada con el tema activo.
 */
val LocalNextToolsSurfaces = compositionLocalOf { LightSurfaceColors }

/**
 * Indica si el sistema operativo tiene las animaciones habilitadas (leído una sola vez en la raíz
 * del tema para evitar consultas repetidas por cada botón, chip o acordeón en pantalla).
 */
val LocalSystemAnimatorsEnabled = compositionLocalOf { true }

/** Devuelve si la interfaz actual de NextTools está operando en tema oscuro. */
@Composable
fun isNextToolsDarkTheme(): Boolean = LocalNextToolsDarkTheme.current

/** Devuelve los tokens de superficie correspondientes al tema activo sin costo de animación extra. */
@Composable
fun nextToolsSurfaceColors(): NextToolsSurfaceColors = LocalNextToolsSurfaces.current

/**
 * Resuelve si corresponde modo oscuro a partir de la preferencia del usuario y el tema del sistema.
 */
fun resolveDarkTheme(preference: ThemePreference, systemInDarkTheme: Boolean): Boolean =
  when (preference) {
    ThemePreference.SISTEMA -> systemInDarkTheme
    ThemePreference.CLARO -> false
    ThemePreference.OSCURO -> true
  }

/**
 * Tema oficial Material Design 3 de NextTools gobernado por el [ThemeStateHolder] centralizado.
 *
 * Lee una única instantánea inmutable [ThemeUiState], obtiene el [ColorScheme] en O(1) desde caché
 * y actualiza simultáneamente [MaterialTheme], [LocalNextToolsDarkTheme], [LocalNextToolsSurfaces]
 * y [LocalThemeStateHolder] en el mismo fotograma exacto sin tirones (*jank*).
 */
@Composable
fun NextToolsTheme(
  stateHolder: ThemeStateHolder,
  content: @Composable () -> Unit,
) {
  val (themeState, colorScheme) =
    traceThemeSection(ThemeStateHolder.TRACE_THEME_APPLY) {
      val currentState = stateHolder.uiState
      currentState to stateHolder.resolveColorScheme(currentState)
    }

  SideEffect {
    if (stateHolder.hasPendingFrameTrace()) {
      val scheduled =
        runCatching {
          Choreographer.getInstance().postFrameCallback { stateHolder.completePendingFrameTrace() }
          true
        }.getOrDefault(false)
      if (!scheduled) {
        stateHolder.completePendingFrameTrace()
      }
    }
  }

  val animatorsEnabled = androidx.compose.runtime.remember { NextToolsMotion.areSystemAnimatorsEnabled() }

  CompositionLocalProvider(
    LocalThemeStateHolder provides stateHolder,
    LocalNextToolsDarkTheme provides themeState.isDarkTheme,
    LocalNextToolsSurfaces provides themeState.surfaces,
    LocalSystemAnimatorsEnabled provides animatorsEnabled,
  ) {
    MaterialTheme(
      colorScheme = colorScheme,
      shapes = NextToolsShapes,
      typography = NextToolsTypography,
    ) {
      CompositionLocalProvider(LocalContentColor provides colorScheme.onSurface) {
        content()
      }
    }
  }
}

/**
 * Sobrecarga de conveniencia para pruebas instrumentadas, vistas previas y composables aislados.
 * Crea y sincroniza automáticamente un [ThemeStateHolder] interno para mantener la misma semántica.
 */
@Composable
fun NextToolsTheme(
  themePreference: ThemePreference = ThemePreference.SISTEMA,
  darkTheme: Boolean = resolveDarkTheme(themePreference, isSystemInDarkTheme()),
  dynamicColor: Boolean = true,
  content: @Composable () -> Unit,
) {
  val stateHolder =
    rememberThemeStateHolder(
      initialPreference = themePreference,
      initialDynamicColorEnabled = dynamicColor,
      systemInDarkTheme = darkTheme,
    )
  stateHolder.syncFromPersistedConfig(
    preference = themePreference,
    dynamicColorEnabled = dynamicColor,
    forceOverride = false,
  )
  NextToolsTheme(stateHolder = stateHolder, content = content)
}
