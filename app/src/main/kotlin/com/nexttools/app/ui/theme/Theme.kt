package com.nexttools.app.ui.theme

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.nexttools.app.domain.model.ThemePreference

private val DarkColorScheme =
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

private val LightColorScheme =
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
 * Fuente única de verdad del modo oscuro efectivo dentro del árbol Compose de NextTools.
 * Garantiza que todas las tarjetas, fondos y controles respeten el selector manual Claro/Oscuro/Sistema.
 */
val LocalNextToolsDarkTheme = staticCompositionLocalOf { false }

/** Devuelve si la interfaz actual de NextTools está operando en tema oscuro. */
@Composable
fun isNextToolsDarkTheme(): Boolean = LocalNextToolsDarkTheme.current

/**
 * Resuelve si corresponde modo oscuro a partir de la preferencia del usuario y el tema del sistema.
 */
fun resolveDarkTheme(preference: ThemePreference, systemInDarkTheme: Boolean): Boolean =
  when (preference) {
    ThemePreference.SISTEMA -> systemInDarkTheme
    ThemePreference.CLARO -> false
    ThemePreference.OSCURO -> true
  }

@Composable
private fun animatedSchemeColor(target: Color, label: String): Color {
  val animated by animateColorAsState(
    targetValue = target,
    animationSpec = tween(durationMillis = 260),
    label = label,
  )
  return animated
}

@Composable
private fun animateColorScheme(target: ColorScheme): ColorScheme =
  target.copy(
    primary = animatedSchemeColor(target.primary, "TemaPrimary"),
    onPrimary = animatedSchemeColor(target.onPrimary, "TemaOnPrimary"),
    primaryContainer = animatedSchemeColor(target.primaryContainer, "TemaPrimaryContainer"),
    onPrimaryContainer = animatedSchemeColor(target.onPrimaryContainer, "TemaOnPrimaryContainer"),
    secondary = animatedSchemeColor(target.secondary, "TemaSecondary"),
    secondaryContainer = animatedSchemeColor(target.secondaryContainer, "TemaSecondaryContainer"),
    tertiary = animatedSchemeColor(target.tertiary, "TemaTertiary"),
    background = animatedSchemeColor(target.background, "TemaBackground"),
    surface = animatedSchemeColor(target.surface, "TemaSurface"),
    surfaceVariant = animatedSchemeColor(target.surfaceVariant, "TemaSurfaceVariant"),
    surfaceContainerHighest = animatedSchemeColor(target.surfaceContainerHighest, "TemaSurfaceContainerHighest"),
    onBackground = animatedSchemeColor(target.onBackground, "TemaOnBackground"),
    onSurface = animatedSchemeColor(target.onSurface, "TemaOnSurface"),
    onSurfaceVariant = animatedSchemeColor(target.onSurfaceVariant, "TemaOnSurfaceVariant"),
    outline = animatedSchemeColor(target.outline, "TemaOutline"),
  )

/**
 * Tema oficial Material Design 3 de NextTools con cambio dinámico Claro / Oscuro / Sistema,
 * transición suave de colores (260 ms) y soporte Material You (Android 12+).
 */
@Composable
fun NextToolsTheme(
  themePreference: ThemePreference = ThemePreference.SISTEMA,
  darkTheme: Boolean = resolveDarkTheme(themePreference, isSystemInDarkTheme()),
  dynamicColor: Boolean = true,
  content: @Composable () -> Unit,
) {
  val targetScheme =
    when {
      dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
        val context = LocalContext.current
        if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
      }
      darkTheme -> DarkColorScheme
      else -> LightColorScheme
    }

  val animatedScheme = animateColorScheme(targetScheme)

  CompositionLocalProvider(LocalNextToolsDarkTheme provides darkTheme) {
    MaterialTheme(
      colorScheme = animatedScheme,
      typography = NextToolsTypography,
      content = content,
    )
  }
}
