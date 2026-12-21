package com.nexttools.app.ui.theme

import android.view.Choreographer
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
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
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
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

/**
 * Superficies negro puro AMOLED (`#000000`) para pantallas OLED/AMOLED en modo oscuro:
 * apaga píxeles en el lienzo base y conserva contraste nítido y acentos Material 3 Expressive.
 */
val AmoledSurfaceColors =
  NextToolsSurfaceColors(
    canvasBase = Color.Black,
    cardSurface = Color(0xFF0A0A0D),
    cardSurfaceExpanded = Color(0xFF111116),
    cardBorder = Color(0x30FFFFFF),
    cardDivider = Color(0x22FFFFFF),
    dockSurface = Color(0xFF050507),
    dockBorder = Color(0x33FFFFFF),
    primaryOrbAlpha = 0.08f,
    secondaryOrbAlpha = 0.05f,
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
 * Aplica fondos negro puro AMOLED (`#000000`) al [ColorScheme] oscuro activo sin alterar los
 * acentos dinámicos vibrantes de Material You (`primary`, `secondary`, `tertiary` y contenedores).
 */
fun resolveDarkColorSchemeForAmoled(
  baseScheme: ColorScheme,
  isDarkTheme: Boolean,
  amoledBlackEnabled: Boolean,
): ColorScheme {
  if (!isDarkTheme || !amoledBlackEnabled) return baseScheme
  return baseScheme.copy(
    background = Color.Black,
    surface = Color(0xFF0A0A0D),
    surfaceVariant = Color(0xFF13131A),
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF07070A),
    surfaceContainer = Color(0xFF0D0D12),
    surfaceContainerHigh = Color(0xFF13131A),
    surfaceContainerHighest = Color(0xFF1A1A22),
  )
}

/**
 * Mezcla un tinte suave del esquema Material You (Android 12+) sobre las superficies Liquid Glass
 * cuando los colores dinámicos están activos, preservando siempre el relieve, contraste y lectura.
 * En modo negro puro AMOLED mantiene `canvasBase` estrictamente en `#000000` para ahorro OLED real.
 */
fun resolveEffectiveSurfaces(
  base: NextToolsSurfaceColors,
  colorScheme: ColorScheme,
  dynamicColorEnabled: Boolean,
  isDarkTheme: Boolean,
  amoledBlackEnabled: Boolean = false,
): NextToolsSurfaceColors {
  if (!dynamicColorEnabled) return base
  if (isDarkTheme && amoledBlackEnabled) {
    return base.copy(
      canvasBase = Color.Black,
      cardBorder = lerp(base.cardBorder, colorScheme.primary.copy(alpha = 0.38f), 0.36f),
      cardDivider = lerp(base.cardDivider, colorScheme.outline.copy(alpha = 0.30f), 0.30f),
      dockBorder = lerp(base.dockBorder, colorScheme.primary.copy(alpha = 0.36f), 0.36f),
    )
  }
  return if (isDarkTheme) {
    base.copy(
      canvasBase = lerp(base.canvasBase, colorScheme.background, 0.34f),
      cardSurface = lerp(base.cardSurface, colorScheme.surface, 0.28f),
      cardSurfaceExpanded = lerp(base.cardSurfaceExpanded, colorScheme.surfaceVariant, 0.24f),
      cardBorder = lerp(base.cardBorder, colorScheme.primary.copy(alpha = 0.30f), 0.35f),
      cardDivider = lerp(base.cardDivider, colorScheme.outline.copy(alpha = 0.26f), 0.30f),
      dockSurface = lerp(base.dockSurface, colorScheme.surface, 0.32f),
      dockBorder = lerp(base.dockBorder, colorScheme.primary.copy(alpha = 0.28f), 0.35f),
    )
  } else {
    base.copy(
      canvasBase = lerp(base.canvasBase, colorScheme.background, 0.28f),
      cardSurface = lerp(base.cardSurface, colorScheme.surface, 0.20f),
      cardSurfaceExpanded = lerp(base.cardSurfaceExpanded, colorScheme.surfaceVariant, 0.14f),
      cardBorder = lerp(base.cardBorder, colorScheme.primary.copy(alpha = 0.24f), 0.30f),
      cardDivider = lerp(base.cardDivider, colorScheme.outline.copy(alpha = 0.22f), 0.25f),
      dockSurface = lerp(base.dockSurface, colorScheme.surface, 0.22f),
      dockBorder = lerp(base.dockBorder, colorScheme.primary.copy(alpha = 0.22f), 0.28f),
    )
  }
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

  val animatorsEnabled = remember { NextToolsMotion.areSystemAnimatorsEnabled() }
  val effectiveSurfaces =
    remember(themeState, colorScheme) {
      resolveEffectiveSurfaces(
        base = themeState.surfaces,
        colorScheme = colorScheme,
        dynamicColorEnabled = themeState.dynamicColorEnabled,
        isDarkTheme = themeState.isDarkTheme,
        amoledBlackEnabled = themeState.amoledBlackEnabled,
      )
    }

  CompositionLocalProvider(
    LocalThemeStateHolder provides stateHolder,
    LocalNextToolsDarkTheme provides themeState.isDarkTheme,
    LocalNextToolsSurfaces provides effectiveSurfaces,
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
