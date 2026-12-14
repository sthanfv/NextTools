package com.nexttools.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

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
 * Tema oficial Material 3 de NextTools.
 * Mantiene fija la paleta Liquid Glass propia por defecto (dynamicColor = false) para preservar
 * la identidad cromática de la marca sin verse alterada por el fondo de pantalla del sistema.
 */
@Composable
fun NextToolsTheme(
  darkTheme: Boolean = isSystemInDarkTheme(),
  dynamicColor: Boolean = false,
  content: @Composable () -> Unit,
) {
  val colorScheme =
    when {
      dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
        val context = LocalContext.current
        if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
      }
      darkTheme -> DarkColorScheme
      else -> LightColorScheme
    }

  MaterialTheme(
    colorScheme = colorScheme,
    typography = NextToolsTypography,
    content = content,
  )
}
