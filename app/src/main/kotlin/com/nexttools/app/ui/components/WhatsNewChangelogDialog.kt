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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nexttools.app.core.legal.WhatsNewChangelogCatalog
import com.nexttools.app.core.legal.WhatsNewDialogTab
import com.nexttools.app.core.legal.WhatsNewEntry

/**
 * Diálogo visual ampliado de novedades, índice completo de funciones e historial de versiones.
 *
 * Incluye 3 pestañas compactas (*Actual*, *Funciones*, *Historial*) alimentadas por
 * [WhatsNewChangelogCatalog] y [QuickToolSearchCatalog], manteniendo el botón de cerrar (`✕`)
 * **flotante, completamente fuera de la tarjeta y sin fondo** (`48.dp` táctil).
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
  val scrollState = rememberScrollState()
  val totalToolsCount = remember { QuickToolSearchCatalog.items.size }
  val screenHeightDp = LocalConfiguration.current.screenHeightDp
  val maxBodyHeight = (screenHeightDp * 0.48f).dp.coerceIn(220.dp, 440.dp)
  val currentTab = WhatsNewDialogTab.entries[activeTab]

  LaunchedEffect(activeTab) { scrollState.scrollTo(0) }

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
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 8.dp,
        shadowElevation = 16.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
      ) {
        Column(modifier = Modifier.fillMaxWidth()) {
          WhatsNewHeaderBanner(
            entry = entry,
            currentTab = currentTab,
            totalToolsCount = totalToolsCount,
            historyCount = allEntries.size,
          )

          Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
            GlassSegmentedControl(
              options = WhatsNewTabLabels,
              selectedIndex = activeTab,
              onSelect = { activeTab = it },
            )
          }

          Column(
            modifier =
              Modifier
                .fillMaxWidth()
                .heightIn(min = 180.dp, max = maxBodyHeight)
                .verticalScroll(scrollState)
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            when (currentTab) {
              WhatsNewDialogTab.ESTA_VERSION ->
                WhatsNewHighlightsTabContent(
                  pendingEntries = pendingEntries.ifEmpty { listOf(entry) },
                  totalToolsCount = totalToolsCount,
                  onExploreFeatures = { activeTab = WhatsNewDialogTab.FUNCIONES.ordinal },
                )

              WhatsNewDialogTab.FUNCIONES ->
                WhatsNewFeaturesIndexTabContent(
                  onSelectTool =
                    onSelectTool?.let { navigate ->
                      { tool ->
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
            .semantics { contentDescription = "Cerrar novedades" }
            .clickable(
              role = Role.Button,
              interactionSource = remember { MutableInteractionSource() },
              indication = null,
              onClick = onDismiss,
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
  val gradient =
    Brush.linearGradient(
      colors =
        listOf(
          MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
          MaterialTheme.colorScheme.tertiary.copy(alpha = 0.14f),
        ),
    )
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
