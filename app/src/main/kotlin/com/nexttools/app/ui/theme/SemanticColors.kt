package com.nexttools.app.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Tokens semánticos inmutables calibrados para cumplir contraste WCAG AA (≥ 4.5:1)
 * en Tema Claro, Tema Oscuro y Negro Puro AMOLED sin literales `Color(0x...)` dispersos.
 */
@Immutable
data class NextToolsSemanticColors(
  val success: Color,
  val warning: Color,
  val danger: Color,
  val info: Color,
  val accentCyan: Color,
  val accentIndigo: Color,
  val accentViolet: Color,
  val moodWarningGlow: Color,
  val moodAlertGlow: Color,
  val healthOptimalGradient: List<Color>,
  val healthAttentionGradient: List<Color>,
  val healthAlertGradient: List<Color>,
  val scrimStrong: Color,
  val scrimOverlay: Color,
  val cameraBadgeScrim: Color,
  val diagnosticCanvasDark: Color,
  val diagnosticCanvasDeep: Color,
  val diagnosticGridMuted: Color,
  val diagnosticOnDarkText: Color,
  val diagnosticOnDarkMuted: Color,
  val multiTouchPalette: List<Color>,
)

val LightSemanticColors =
  NextToolsSemanticColors(
    success = Color(0xFF046C4E),
    warning = Color(0xFF92400E),
    danger = Color(0xFFB91C1C),
    info = Color(0xFF075985),
    accentCyan = Color(0xFF0E647C),
    accentIndigo = Color(0xFF3730A3),
    accentViolet = Color(0xFF6D28D9),
    moodWarningGlow = Color(0x1AF59E0B),
    moodAlertGlow = Color(0x1AEF4444),
    healthOptimalGradient = listOf(Color(0xFF0284C7), Color(0xFF047857)),
    healthAttentionGradient = listOf(Color(0xFFD97706), Color(0xFFEA580C)),
    healthAlertGradient = listOf(Color(0xFFEF4444), Color(0xFFB91C1C)),
    scrimStrong = Color(0xB8000000),
    scrimOverlay = Color(0xCC080D16),
    cameraBadgeScrim = Color(0x99080D16),
    diagnosticCanvasDark = Color(0xFF0B1220),
    diagnosticCanvasDeep = Color(0xFF090F1D),
    diagnosticGridMuted = Color(0x4494A3B8),
    diagnosticOnDarkText = Color(0xFFCBD5E1),
    diagnosticOnDarkMuted = Color(0xFF94A3B8),
    multiTouchPalette =
      listOf(
        Color(0xFF22D3EE),
        Color(0xFF34D399),
        Color(0xFFFBBF24),
        Color(0xFFF472B6),
        Color(0xFFA78BFA),
      ),
  )

val DarkSemanticColors =
  NextToolsSemanticColors(
    success = Color(0xFF34D399),
    warning = Color(0xFFFBBF24),
    danger = Color(0xFFF87171),
    info = Color(0xFF38BDF8),
    accentCyan = Color(0xFF22D3EE),
    accentIndigo = Color(0xFF818CF8),
    accentViolet = Color(0xFFA78BFA),
    moodWarningGlow = Color(0x34F59E0B),
    moodAlertGlow = Color(0x34EF4444),
    healthOptimalGradient = listOf(Color(0xFF00D2FF), Color(0xFF34D399)),
    healthAttentionGradient = listOf(Color(0xFFFBBF24), Color(0xFFF97316)),
    healthAlertGradient = listOf(Color(0xFFF87171), Color(0xFFEF4444)),
    scrimStrong = Color(0xB8000000),
    scrimOverlay = Color(0xCC080D16),
    cameraBadgeScrim = Color(0x99080D16),
    diagnosticCanvasDark = Color(0xFF0B1220),
    diagnosticCanvasDeep = Color(0xFF090F1D),
    diagnosticGridMuted = Color(0x4494A3B8),
    diagnosticOnDarkText = Color(0xFFCBD5E1),
    diagnosticOnDarkMuted = Color(0xFF94A3B8),
    multiTouchPalette =
      listOf(
        Color(0xFF22D3EE),
        Color(0xFF34D399),
        Color(0xFFFBBF24),
        Color(0xFFF472B6),
        Color(0xFFA78BFA),
      ),
  )

val AmoledSemanticColors =
  DarkSemanticColors.copy(
    diagnosticCanvasDark = Color.Black,
    diagnosticCanvasDeep = Color.Black,
    scrimOverlay = Color(0xD9000000),
  )

/**
 * Colores puros de calibración física de pantalla (prueba de píxeles muertos RGB/Blanco/Negro).
 * Centralizados en el paquete de tema para cumplir la política de cero `Color(0x...)` en UI.
 */
object ScreenTestCalibrationColors {
  val PureRed = Color(0xFFFF0000)
  val PureGreen = Color(0xFF00FF00)
  val PureBlue = Color(0xFF0000FF)
  val PureWhite = Color(0xFFFFFFFF)
  val PureBlack = Color(0xFF000000)
}

/** Fuente reactiva de colores semánticos sincronizada con el tema Claro / Oscuro / AMOLED activo. */
val LocalNextToolsSemanticColors = compositionLocalOf { LightSemanticColors }

/** Resuelve el conjunto de colores semánticos acorde al modo visual activo. */
fun resolveSemanticColors(isDarkTheme: Boolean, amoledBlackEnabled: Boolean): NextToolsSemanticColors =
  when {
    isDarkTheme && amoledBlackEnabled -> AmoledSemanticColors
    isDarkTheme -> DarkSemanticColors
    else -> LightSemanticColors
  }

/** Devuelve los tokens semánticos WCAG calibrados para el tema activo. */
@Composable
fun nextToolsSemanticColors(): NextToolsSemanticColors = LocalNextToolsSemanticColors.current
