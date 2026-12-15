package com.nexttools.app.ui.theme

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Tokens oficiales de espaciado y márgenes de NextTools (Material Design 3 + Adaptive Layouts).
 *
 * Centraliza todas las medidas estructurales de pantalla, tarjetas, mosaicos Bento, consolas,
 * chips y diálogos para garantizar ritmo visual homogéneo en teléfonos curvos, pantallas de 360 dp
 * y tablets sin valores mágicos divergentes entre módulos.
 */
object NextToolsSpacing {
  /** Margen horizontal seguro para pantallas curvas (*waterfall*) y diálogos centrados. */
  val screenHorizontal: Dp = 20.dp

  /** Margen superior inicial de listas desplazables bajo la `TopAppBar`. */
  val screenTop: Dp = 10.dp

  /** Separación vertical estándar entre tarjetas y secciones principales en `LazyColumn`. */
  val sectionGap: Dp = 14.dp

  /** Separación horizontal entre mosaicos Bento de igual altura (`EqualHeightBentoRow`). */
  val bentoGap: Dp = 12.dp

  /** Padding horizontal interno de tarjetas `GlassCard` y encabezados de `CollapsibleGlassCard`. */
  val cardHorizontal: Dp = 18.dp

  /** Padding vertical interno de tarjetas `GlassCard` y encabezados de `CollapsibleGlassCard`. */
  val cardVertical: Dp = 16.dp

  /** Padding vertical del cuerpo desplegable dentro de `CollapsibleGlassCard`. */
  val cardExpandedBodyVertical: Dp = 14.dp

  /** Padding interno uniforme para consolas técnicas, registros JSON y bloques monoespaciados. */
  val consolePadding: Dp = 14.dp

  /** Separación estándar entre grupos de controles o botones primarios dentro de una tarjeta. */
  val controlGap: Dp = 10.dp

  /** Separación horizontal entre chips de filtro o botones secundarios en fila (`FlowRow` / `Row`). */
  val chipHorizontalGap: Dp = 8.dp

  /** Separación vertical entre líneas de chips o acciones envueltas en `FlowRow`. */
  val chipVerticalGap: Dp = 6.dp

  /** Separación compacta en línea entre elementos relacionados (ícono + texto o pares compactos). */
  val inlineGap: Dp = 8.dp

  /** Separación mínima entre título y subtítulo o líneas secundarias. */
  val microGap: Dp = 4.dp

  /** Despeje inferior adicional sobre `WindowInsets.navigationBars` para el dock flotante. */
  val bottomDockClearance: Dp = 104.dp
}
