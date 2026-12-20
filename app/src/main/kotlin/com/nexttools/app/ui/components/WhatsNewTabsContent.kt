package com.nexttools.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexttools.app.core.legal.WhatsNewCategory
import com.nexttools.app.core.legal.WhatsNewEntry
import com.nexttools.app.core.legal.WhatsNewHighlight
import com.nexttools.app.ui.NextToolsTab
import com.nexttools.app.ui.theme.LocalSystemAnimatorsEnabled
import com.nexttools.app.ui.theme.NextToolsMotion

/**
 * Pestañas disponibles dentro del diálogo de novedades e índice de funciones.
 */
internal enum class WhatsNewDialogTab(val label: String) {
  ESTA_VERSION("Actual"),
  FUNCIONES("Funciones"),
  HISTORIAL("Historial"),
}

internal val WhatsNewTabLabels: List<String> = WhatsNewDialogTab.entries.map { it.label }

/**
 * Contenido de la pestaña «Actual»: muestra los cambios de la versión instalada
 * (o todas las versiones saltadas desde la última apertura) y enlaza al índice completo.
 */
@Composable
internal fun WhatsNewHighlightsTabContent(
  pendingEntries: List<WhatsNewEntry>,
  totalToolsCount: Int,
  onExploreFeatures: () -> Unit,
) {
  val hasMultipleVersions = pendingEntries.size > 1
  Column(
    modifier = Modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    if (hasMultipleVersions) {
      Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Text(
          text = "Te pusimos al día con ${pendingEntries.size} versiones desde tu última visita.",
          style = MaterialTheme.typography.bodySmall,
          fontWeight = FontWeight.Medium,
          modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        )
      }
    }

    pendingEntries.forEachIndexed { idx, versionEntry ->
      if (hasMultipleVersions) {
        if (idx > 0) HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
        Text(
          text = "Versión ${versionEntry.versionName} • Comp. ${versionEntry.versionCode}",
          style = MaterialTheme.typography.labelLarge,
          color = MaterialTheme.colorScheme.primary,
          fontWeight = FontWeight.Bold,
        )
      }
      versionEntry.highlights.forEach { item ->
        WhatsNewHighlightRow(item = item)
      }
    }

    HorizontalDivider(modifier = Modifier.padding(top = 4.dp))
    TactileFilledTonalButton(
      onClick = onExploreFeatures,
      modifier = Modifier.fillMaxWidth(),
      contentPadding = CompactButtonPadding,
    ) {
      Text(
        text = "Explorar las $totalToolsCount funciones de NextTools",
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

/**
 * Contenido de la pestaña «Funciones»: índice tipo libro alimentado directamente desde
 * [QuickToolSearchCatalog] (fuente única de verdad) y agrupado por las 4 secciones de la app.
 */
@Composable
internal fun WhatsNewFeaturesIndexTabContent(
  onSelectTool: ((QuickToolCatalogItem) -> Unit)?,
) {
  val grouped = remember {
    NextToolsTab.entries.mapNotNull { tab ->
      val tabTools = QuickToolSearchCatalog.items.filter { it.targetTab == tab }
      if (tabTools.isEmpty()) null else tab to tabTools
    }
  }

  Column(
    modifier = Modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    Text(
      text =
        if (onSelectTool != null) {
          "Toca cualquier herramienta para ir directo a ella. Todo corre 100 % en tu teléfono."
        } else {
          "Mapa completo de herramientas disponibles 100 % en tu teléfono."
        },
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    grouped.forEach { (tab, tools) ->
      Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = tab.label,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
          )
          Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
          ) {
            Text(
              text = "${tools.size}",
              style = MaterialTheme.typography.labelSmall,
              fontWeight = FontWeight.SemiBold,
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            )
          }
        }

        tools.forEach { tool ->
          WhatsNewToolIndexRow(tool = tool, onSelectTool = onSelectTool)
        }
      }
    }
  }
}

/**
 * Contenido de la pestaña «Historial»: todas las versiones registradas en acordeón desplegable
 * (la más reciente abierta por defecto para mantener la lectura ordenada).
 */
@Composable
internal fun WhatsNewHistoryTabContent(
  entries: List<WhatsNewEntry>,
  currentVersionCode: Int,
) {
  val animatorsEnabled = LocalSystemAnimatorsEnabled.current
  var expandedVersionCode by rememberSaveable(entries.firstOrNull()?.versionCode) {
    mutableIntStateOf(entries.firstOrNull()?.versionCode ?: -1)
  }

  Column(
    modifier = Modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    entries.forEach { versionEntry ->
      val isExpanded = expandedVersionCode == versionEntry.versionCode
      val isCurrent = versionEntry.versionCode == currentVersionCode
      Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.fillMaxWidth()) {
          Row(
            modifier =
              Modifier
                .fillMaxWidth()
                .clickable {
                  expandedVersionCode = if (isExpanded) -1 else versionEntry.versionCode
                }
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
              Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = "v${versionEntry.versionName} (Comp. ${versionEntry.versionCode})",
                  style = MaterialTheme.typography.titleSmall,
                  fontWeight = FontWeight.Bold,
                  color = MaterialTheme.colorScheme.onSurface,
                )
                if (isCurrent) {
                  Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                  ) {
                    Text(
                      text = "Instalada",
                      style = MaterialTheme.typography.labelSmall,
                      modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                    )
                  }
                }
              }
              Text(
                text = versionEntry.headline,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = if (isExpanded) 3 else 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
            Icon(
              imageVector = NextToolsIcons.ExpandMore,
              contentDescription = if (isExpanded) "Contraer versión" else "Expandir versión",
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier =
                Modifier
                  .size(20.dp)
                  .graphicsLayer { rotationZ = if (isExpanded) 180f else 0f },
            )
          }

          AnimatedVisibility(
            visible = isExpanded,
            enter = NextToolsMotion.accordionExpandTransition(animatorsEnabled),
            exit = NextToolsMotion.accordionCollapseTransition(animatorsEnabled),
          ) {
            Column(
              modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
              verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              HorizontalDivider()
              versionEntry.highlights.forEach { item ->
                WhatsNewHighlightRow(item = item)
              }
            }
          }
        }
      }
    }
  }
}

@Composable
internal fun WhatsNewHighlightRow(item: WhatsNewHighlight) {
  val (containerColor, contentColor) = resolveCategoryColors(item.category)
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(10.dp),
    verticalAlignment = Alignment.Top,
  ) {
    Surface(
      shape = MaterialTheme.shapes.small,
      color = containerColor,
      contentColor = contentColor,
    ) {
      Text(
        text = item.category.label,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
      )
    }
    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(
        text = "${item.title} · ${item.badge}",
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurface,
        fontWeight = FontWeight.SemiBold,
      )
      Text(
        text = item.detail,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

@Composable
private fun WhatsNewToolIndexRow(
  tool: QuickToolCatalogItem,
  onSelectTool: ((QuickToolCatalogItem) -> Unit)?,
) {
  val rowShape = MaterialTheme.shapes.small
  val clickableModifier =
    if (onSelectTool != null) {
      Modifier.clip(rowShape).clickable { onSelectTool(tool) }
    } else {
      Modifier
    }
  Surface(
    shape = rowShape,
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    modifier = Modifier.fillMaxWidth().then(clickableModifier),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Box(
        modifier = Modifier.size(32.dp),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          imageVector = QuickToolSearchCatalog.iconFor(tool),
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(20.dp),
        )
      }
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(
          text = tool.title,
          style = MaterialTheme.typography.bodyMedium,
          fontWeight = FontWeight.SemiBold,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = tool.subtitle,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      }
      if (onSelectTool != null) {
        Text(
          text = "Abrir",
          style = MaterialTheme.typography.labelSmall,
          fontWeight = FontWeight.SemiBold,
          color = MaterialTheme.colorScheme.primary,
        )
      }
    }
  }
}

@Composable
private fun resolveCategoryColors(category: WhatsNewCategory): Pair<Color, Color> =
  when (category) {
    WhatsNewCategory.NUEVO -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
    WhatsNewCategory.SEGURIDAD -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
    WhatsNewCategory.CORRECCION ->
      MaterialTheme.colorScheme.surfaceContainerHighest to MaterialTheme.colorScheme.onSurfaceVariant
    WhatsNewCategory.MEJORA -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
  }
