package com.nexttools.app.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import kotlin.math.max
import kotlin.math.min

// Design Tokens oficiales e inmutables de identidad visual NextTools (Liquid Glass)
val NextCyanDark = Color(0xFF22D3EE)
val NextOnCyanDark = Color(0xFF022634)
val NextCyanContainerDark = Color(0xFF0A364D)
val NextOnCyanContainerDark = Color(0xFFCFFAFE)

val NextMintDark = Color(0xFF34D399)
val NextOnMintDark = Color(0xFF022C22)
val NextSecondaryContainerDark = Color(0xFF13334C)
val NextOnSecondaryContainerDark = Color(0xFFD8ECF8)

val NextIndigoDark = Color(0xFF818CF8)
val NextBackgroundDark = Color(0xFF080D16)
val NextSurfaceDark = Color(0xFF0F1726)
val NextSurfaceVariantDark = Color(0xFF182338)
val NextOnSurfaceDark = Color(0xFFF1F5F9)
val NextOnSurfaceVariantDark = Color(0xFF94A3B8)
val NextOutlineDark = Color(0xFF334155)

val NextCyanLight = Color(0xFF0284C7)
val NextOnCyanLight = Color(0xFFFFFFFF)
val NextCyanContainerLight = Color(0xFFD6F0FF)
val NextOnCyanContainerLight = Color(0xFF062C43)

val NextMintLight = Color(0xFF059669)
val NextOnMintLight = Color(0xFFFFFFFF)
val NextSecondaryContainerLight = Color(0xFFE0F2FE)
val NextOnSecondaryContainerLight = Color(0xFF0C4A6E)

val NextIndigoLight = Color(0xFF4F46E5)
val NextBackgroundLight = Color(0xFFEEF4FA)
val NextSurfaceLight = Color(0xFFFFFFFF)
val NextSurfaceVariantLight = Color(0xFFE2E8F0)
val NextOnSurfaceLight = Color(0xFF0F172A)
val NextOnSurfaceVariantLight = Color(0xFF475569)
val NextOutlineLight = Color(0xFFCBD5E1)

private val AmoledCardSurfaceBase = Color(0xFF0A0A0D)

/**
 * Calcula la relación de contraste WCAG 2.1 (`1.0` a `21.0`) entre [foreground] y [background],
 * componiendo automáticamente [foreground] sobre [background] cuando tiene transparencia alfa.
 */
fun calculateContrastRatio(foreground: Color, background: Color): Float {
  val resolvedFg = if (foreground.alpha < 1f) foreground.compositeOver(background) else foreground
  val fgLum = resolvedFg.luminance()
  val bgLum = background.luminance()
  return (max(fgLum, bgLum) + 0.05f) / (min(fgLum, bgLum) + 0.05f)
}

private fun ensureMinContrastOnDark(
  color: Color,
  darkBg: Color,
  minRatio: Float,
  liftTarget: Color = Color.White,
): Color {
  if (calculateContrastRatio(color, darkBg) >= minRatio) return color
  var low = 0f
  var high = 1f
  repeat(10) {
    val mid = (low + high) * 0.5f
    if (calculateContrastRatio(lerp(color, liftTarget, mid), darkBg) >= minRatio) high = mid else low = mid
  }
  return lerp(color, liftTarget, high)
}

private fun ensureReadableOnColor(
  onColor: Color,
  containerBg: Color,
  minRatio: Float = 4.5f,
): Color {
  if (calculateContrastRatio(onColor, containerBg) >= minRatio) return onColor
  val target =
    if (calculateContrastRatio(Color.White, containerBg) >= calculateContrastRatio(Color.Black, containerBg)) {
      Color.White
    } else {
      Color.Black
    }
  var low = 0f
  var high = 1f
  repeat(10) {
    val mid = (low + high) * 0.5f
    if (calculateContrastRatio(lerp(onColor, target, mid), containerBg) >= minRatio) high = mid else low = mid
  }
  return lerp(onColor, target, high)
}

private fun normalizeAmoledContainerPair(
  container: Color,
  onContainer: Color,
  accent: Color,
  amoledSurface: Color,
): Pair<Color, Color> {
  val containerLum = container.luminance()
  val resolvedContainer =
    when {
      // Evita contenedores demasiado claros de capas OEM Material You sobre negro puro OLED
      containerLum > 0.16f -> lerp(amoledSurface, accent, 0.24f)
      // Evita contenedores casi negros indistinguibles de la tarjeta AMOLED (#0A0A0D)
      containerLum < 0.015f -> lerp(amoledSurface, accent, 0.18f)
      else -> container
    }
  val lightAnchor = lerp(accent, Color.White, 0.82f)
  val resolvedOnContainer =
    if (calculateContrastRatio(onContainer, resolvedContainer) >= 7.0f) {
      onContainer
    } else {
      ensureMinContrastOnDark(lightAnchor, resolvedContainer, minRatio = 7.0f, liftTarget = Color.White)
    }
  return resolvedContainer to resolvedOnContainer
}

/**
 * Aplica fondos negro puro AMOLED (`#000000`) al [ColorScheme] oscuro activo y audita
 * automáticamente todos los pares de texto, bordes, acentos y contenedores para garantizar
 * contraste WCAG AA/AAA incluso cuando la capa del fabricante entregue paletas dinámicas
 * Material You con tonos oscuros sobre oscuros o contenedores excesivamente claros.
 */
fun resolveDarkColorSchemeForAmoled(
  baseScheme: ColorScheme,
  isDarkTheme: Boolean,
  amoledBlackEnabled: Boolean,
): ColorScheme {
  if (!isDarkTheme || !amoledBlackEnabled) return baseScheme
  val primary = ensureMinContrastOnDark(baseScheme.primary, AmoledCardSurfaceBase, minRatio = 5.5f)
  val secondary = ensureMinContrastOnDark(baseScheme.secondary, AmoledCardSurfaceBase, minRatio = 5.5f)
  val tertiary = ensureMinContrastOnDark(baseScheme.tertiary, AmoledCardSurfaceBase, minRatio = 5.5f)
  val error = ensureMinContrastOnDark(baseScheme.error, AmoledCardSurfaceBase, minRatio = 5.5f)

  val (primaryCont, onPrimaryCont) =
    normalizeAmoledContainerPair(baseScheme.primaryContainer, baseScheme.onPrimaryContainer, primary, AmoledCardSurfaceBase)
  val (secondaryCont, onSecondaryCont) =
    normalizeAmoledContainerPair(
      baseScheme.secondaryContainer,
      baseScheme.onSecondaryContainer,
      secondary,
      AmoledCardSurfaceBase,
    )
  val (tertiaryCont, onTertiaryCont) =
    normalizeAmoledContainerPair(baseScheme.tertiaryContainer, baseScheme.onTertiaryContainer, tertiary, AmoledCardSurfaceBase)
  val (errorCont, onErrorCont) =
    normalizeAmoledContainerPair(baseScheme.errorContainer, baseScheme.onErrorContainer, error, AmoledCardSurfaceBase)

  return baseScheme.copy(
    primary = primary,
    onPrimary = ensureReadableOnColor(baseScheme.onPrimary, primary, minRatio = 4.5f),
    primaryContainer = primaryCont,
    onPrimaryContainer = onPrimaryCont,
    secondary = secondary,
    onSecondary = ensureReadableOnColor(baseScheme.onSecondary, secondary, minRatio = 4.5f),
    secondaryContainer = secondaryCont,
    onSecondaryContainer = onSecondaryCont,
    tertiary = tertiary,
    onTertiary = ensureReadableOnColor(baseScheme.onTertiary, tertiary, minRatio = 4.5f),
    tertiaryContainer = tertiaryCont,
    onTertiaryContainer = onTertiaryCont,
    error = error,
    onError = ensureReadableOnColor(baseScheme.onError, error, minRatio = 4.5f),
    errorContainer = errorCont,
    onErrorContainer = onErrorCont,
    background = Color.Black,
    onBackground = ensureMinContrastOnDark(baseScheme.onBackground, Color.Black, minRatio = 12.0f),
    surface = AmoledCardSurfaceBase,
    onSurface = ensureMinContrastOnDark(baseScheme.onSurface, AmoledCardSurfaceBase, minRatio = 12.0f),
    surfaceVariant = Color(0xFF14141C),
    onSurfaceVariant =
      ensureMinContrastOnDark(baseScheme.onSurfaceVariant, AmoledCardSurfaceBase, minRatio = 7.0f, liftTarget = Color(0xFFD0DAE8)),
    outline = ensureMinContrastOnDark(baseScheme.outline, AmoledCardSurfaceBase, minRatio = 3.2f, liftTarget = Color(0xFF7B8AA0)),
    outlineVariant =
      ensureMinContrastOnDark(baseScheme.outlineVariant, AmoledCardSurfaceBase, minRatio = 1.9f, liftTarget = Color(0xFF3E4759)),
    inverseOnSurface = ensureReadableOnColor(baseScheme.inverseOnSurface, baseScheme.inverseSurface, minRatio = 7.0f),
    inversePrimary = ensureReadableOnColor(baseScheme.inversePrimary, baseScheme.inverseSurface, minRatio = 4.5f),
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF08080C),
    surfaceContainer = Color(0xFF0E0E14),
    surfaceContainerHigh = Color(0xFF15151E),
    surfaceContainerHighest = Color(0xFF1D1D28),
  )
}
