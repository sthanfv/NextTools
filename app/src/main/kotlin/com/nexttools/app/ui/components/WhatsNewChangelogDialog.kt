package com.nexttools.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nexttools.app.core.legal.WhatsNewChangelogCatalog
import com.nexttools.app.core.legal.WhatsNewEntry
import com.nexttools.app.ui.theme.NextToolsMotion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Diálogo visual ampliado de novedades, índice completo de funciones e historial de versiones.
 *
 * Incluye 3 pestañas compactas (*Actual*, *Funciones*, *Historial*) con **revelado circular (Circular Reveal)**
 * fijado a 60 FPS sobre el área visible real, degradado inferior indicador de desplazamiento y botón de cerrar
 * (`✕`) **flotante, fuera de la tarjeta y sin fondo** (`48.dp` táctil con háptico nativo).
 */
@Composable
fun WhatsNewChangelogDialog(
  entry: WhatsNewEntry,
  pendingEntries: List<WhatsNewEntry> = listOf(entry),
  allEntries: List<WhatsNewEntry> = WhatsNewChangelogCatalog.ENTRIES,
  initialTab: Int = 0,
  onSelectTool: ((QuickToolCatalogItem) -> Unit)? = null,
  onDismiss: () -> Unit,
) {
  var activeTab by rememberSaveable(initialTab) {
    mutableIntStateOf(initialTab.coerceIn(0, WhatsNewTabLabels.lastIndex))
  }
  var revealOrigin by remember {
    mutableStateOf(CircularRevealPolicy.resolveTabOrigin(activeTab, WhatsNewTabLabels.size))
  }
  val context = LocalContext.current
  val view = LocalView.current
  val totalToolsCount = remember { QuickToolSearchCatalog.items.size }
  val validToolIds = remember { QuickToolSearchCatalog.items.map { it.id }.toSet() }
  val density = LocalDensity.current
  val screenHeightDp = with(density) { LocalWindowInfo.current.containerSize.height.toDp().value.toInt() }
  val maxBodyHeight = (screenHeightDp * 0.48f).dp.coerceIn(220.dp, 440.dp)
  val currentTab = WhatsNewDialogTab.entries[activeTab]
  val cardSurfaceColor = MaterialTheme.colorScheme.surfaceContainerHigh
  val scrollFadeBrush =
    remember(cardSurfaceColor) {
      Brush.verticalGradient(colors = listOf(Color.Transparent, cardSurfaceColor.copy(alpha = 0.92f)))
    }
  val closeInteraction = remember { MutableInteractionSource() }

  // Precarga en IO para que registrar una herramienta abierta desde «Funciones» no toque disco en Main
  LaunchedEffect(Unit) {
    withContext(Dispatchers.IO) {
      QuickToolUsageStore.load(context, validToolIds)
    }
  }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Surface(
        modifier = Modifier.fillMaxWidth().widthIn(max = 520.dp),
        shape = MaterialTheme.shapes.extraLarge,
        color = cardSurfaceColor,
        tonalElevation = 8.dp,
        shadowElevation = 16.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
      ) {
        Column(modifier = Modifier.fillMaxWidth()) {
          CircularRevealContainer(
            targetState = currentTab,
            origin = CircularRevealOrigin(xFraction = revealOrigin.xFraction, yFraction = 1f),
            durationMs = CircularRevealPolicy.SECTION_DURATION_MS,
            backdropColor = cardSurfaceColor,
            modifier = Modifier.fillMaxWidth(),
          ) { targetHeaderTab ->
            WhatsNewHeaderBanner(
              entry = entry,
              currentTab = targetHeaderTab,
              totalToolsCount = totalToolsCount,
              historyCount = allEntries.size,
            )
          }

          Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
            GlassSegmentedControl(
              options = WhatsNewTabLabels,
              selectedIndex = activeTab,
              onSelect = { nextIndex ->
                revealOrigin = CircularRevealPolicy.resolveTabOrigin(nextIndex, WhatsNewTabLabels.size)
                activeTab = nextIndex
              },
            )
          }

          Box(
            modifier =
              Modifier
                .fillMaxWidth()
                .heightIn(min = 180.dp, max = maxBodyHeight),
          ) {
            CircularRevealContainer(
              targetState = currentTab,
              origin = revealOrigin,
              durationMs = CircularRevealPolicy.DEFAULT_DURATION_MS,
              backdropColor = cardSurfaceColor,
              modifier = Modifier.fillMaxWidth(),
            ) { targetTab ->
              key(targetTab) {
                val tabScrollState = rememberScrollState()
                Box(modifier = Modifier.fillMaxWidth()) {
                  Column(
                    modifier =
                      Modifier
                        .fillMaxWidth()
                        .verticalScroll(tabScrollState)
                        .padding(horizontal = 18.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                  ) {
                    when (targetTab) {
                      WhatsNewDialogTab.ESTA_VERSION ->
                        WhatsNewHighlightsTabContent(
                          pendingEntries = pendingEntries.ifEmpty { listOf(entry) },
                          totalToolsCount = totalToolsCount,
                          onExploreFeatures = {
                            revealOrigin = CircularRevealOrigin(xFraction = 0.5f, yFraction = 1f)
                            activeTab = WhatsNewDialogTab.FUNCIONES.ordinal
                          },
                        )

                      WhatsNewDialogTab.FUNCIONES ->
                        WhatsNewFeaturesIndexTabContent(
                          onSelectTool =
                            onSelectTool?.let { navigate ->
                              { tool ->
                                QuickToolUsageStore.recordRecentAccess(context, tool.id, validToolIds)
                                onDismiss()
                                navigate(tool)
                              }
                            },
                        )

                      WhatsNewDialogTab.HISTORIAL ->
                        WhatsNewHistoryTabContent(
                          entries = allEntries.ifEmpty { listOf(entry) },
                          currentVersionCode = entry.versionCode,
                        )
                    }
                  }

                  if (tabScrollState.canScrollForward) {
                    Box(
                      modifier =
                        Modifier
                          .align(Alignment.BottomCenter)
                          .fillMaxWidth()
                          .height(24.dp)
                          .background(scrollFadeBrush),
                    )
                  }
                }
              }
            }
          }

          Box(
            modifier = Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 18.dp),
          ) {
            TactileButton(
              onClick = onDismiss,
              modifier = Modifier.fillMaxWidth(),
            ) {
              Text("¡Entendido!", style = MaterialTheme.typography.labelLarge)
            }
          }
        }
      }

      Spacer(modifier = Modifier.height(14.dp))

      // Botón X flotante fuera del contenedor principal y completamente sin fondo ni borde
      Box(
        modifier =
          Modifier
            .size(48.dp)
            .tactilePressScale(closeInteraction, NextToolsMotion.TACTILE_PRESSED_SCALE_ICON)
            .semantics { contentDescription = "Cerrar novedades" }
            .clickable(
              role = Role.Button,
              interactionSource = closeInteraction,
              indication = null,
              onClick = {
                view.performTactileFeedback(TactileFeedbackType.CLICK)
                onDismiss()
              },
            ),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          imageVector = NextToolsIcons.Close,
          contentDescription = null,
          tint = Color.White.copy(alpha = 0.94f),
          modifier = Modifier.size(30.dp),
        )
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WhatsNewHeaderBanner(
  entry: WhatsNewEntry,
  currentTab: WhatsNewDialogTab,
  totalToolsCount: Int,
  historyCount: Int,
) {
  val primaryColor = MaterialTheme.colorScheme.primary
  val tertiaryColor = MaterialTheme.colorScheme.tertiary
  val gradient =
    remember(primaryColor, tertiaryColor) {
      Brush.linearGradient(
        colors = listOf(primaryColor.copy(alpha = 0.22f), tertiaryColor.copy(alpha = 0.14f)),
      )
    }
  val title =
    when (currentTab) {
      WhatsNewDialogTab.ESTA_VERSION -> "¿Qué hay de nuevo?"
      WhatsNewDialogTab.FUNCIONES -> "Índice de funciones"
      WhatsNewDialogTab.HISTORIAL -> "Historial de versiones"
    }
  val subtitle =
    when (currentTab) {
      WhatsNewDialogTab.ESTA_VERSION -> entry.headline
      WhatsNewDialogTab.FUNCIONES -> "$totalToolsCount herramientas organizadas en 4 secciones • 100 % local"
      WhatsNewDialogTab.HISTORIAL -> "$historyCount versiones documentadas en este paquete"
    }

  Column(
    modifier = Modifier.fillMaxWidth().background(gradient).padding(horizontal = 18.dp, vertical = 16.dp),
    verticalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    FlowRow(
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
      ) {
        Text(
          text = "Versión ${entry.versionName} • Comp. ${entry.versionCode}",
          style = MaterialTheme.typography.labelMedium,
          fontWeight = FontWeight.SemiBold,
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
      }
      Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
        contentColor = MaterialTheme.colorScheme.onSurface,
      ) {
        Text(
          text = "$totalToolsCount herramientas",
          style = MaterialTheme.typography.labelSmall,
          fontWeight = FontWeight.Medium,
          modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
      }
    }
    Text(
      text = title,
      style = MaterialTheme.typography.headlineSmall,
      color = MaterialTheme.colorScheme.onSurface,
      fontWeight = FontWeight.Bold,
    )
    Text(
      text = subtitle,
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}
