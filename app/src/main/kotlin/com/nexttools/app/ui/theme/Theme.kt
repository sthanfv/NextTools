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
    secondary = NextMintDark,
    tertiary = NextIndigoDark,
    background = NextBackgroundDark,
    surface = NextSurfaceDark,
  )

private val LightColorScheme =
  lightColorScheme(
    primary = NextCyanLight,
    onPrimary = NextOnCyanLight,
    primaryContainer = NextCyanContainerLight,
    secondary = NextMintLight,
    tertiary = NextIndigoLight,
    background = NextBackgroundLight,
    surface = NextSurfaceLight,
  )

/**
 * Tema Material 3 de NextTools con soporte nativo para Material You (Dynamic Color en Android 12+).
 */
@Composable
fun NextToolsTheme(
  darkTheme: Boolean = isSystemInDarkTheme(),
  dynamicColor: Boolean = true,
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
