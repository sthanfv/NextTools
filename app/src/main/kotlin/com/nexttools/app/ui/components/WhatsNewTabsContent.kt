package com.nexttools.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexttools.app.core.legal.WhatsNewCategory
import com.nexttools.app.core.legal.WhatsNewEntry
import com.nexttools.app.core.legal.WhatsNewHighlight
import com.nexttools.app.ui.NextToolsTab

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
    verticalArrangement = Arrangement.spacedBy(10.dp),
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
 * [QuickToolSearchCatalog] (fuente única de verdad) con filtro por sección animado mediante
 * revelado circular (Circular Reveal) que irradia desde la opción elegida.
 */
@OptIn(ExperimentalLayoutApi::class)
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
  val filterOptionsCount = grouped.size + 1
  // 0 = Todas; 1..N = índice dentro de `grouped`
  var selectedSectionIndex by rememberSaveable { mutableIntStateOf(0) }
  var sectionRevealOrigin by remember {
    mutableStateOf(CircularRevealPolicy.resolveTabOrigin(0, filterOptionsCount))
  }

  Column(
    modifier = Modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(12.dp),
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

    FlowRow(
      horizontalArrangement = Arrangement.spacedBy(6.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
      modifier = Modifier.fillMaxWidth(),
    ) {
      TactileFilterChip(
        selected = selectedSectionIndex == 0,
        onClick = {
          sectionRevealOrigin = CircularRevealPolicy.resolveTabOrigin(0, filterOptionsCount)
          selectedSectionIndex = 0
        },
        shape = MaterialTheme.shapes.small,
        label = { Text("Todas (${QuickToolSearchCatalog.items.size})", style = MaterialTheme.typography.labelSmall) },
      )
      grouped.forEachIndexed { idx, (tab, tools) ->
        val optionIndex = idx + 1
        TactileFilterChip(
          selected = selectedSectionIndex == optionIndex,
          onClick = {
            sectionRevealOrigin = CircularRevealPolicy.resolveTabOrigin(optionIndex, filterOptionsCount)
            selectedSectionIndex = optionIndex
          },
          shape = MaterialTheme.shapes.small,
          label = { Text("${tab.label} (${tools.size})", style = MaterialTheme.typography.labelSmall) },
        )
      }
    }

    CircularRevealContainer(
      targetState = selectedSectionIndex,
      origin = sectionRevealOrigin,
      durationMs = CircularRevealPolicy.SECTION_DURATION_MS,
      backdropColor = MaterialTheme.colorScheme.surfaceContainerHigh,
      modifier = Modifier.fillMaxWidth(),
    ) { targetIndex ->
      val visibleGroups =
        if (targetIndex == 0) grouped
        else listOfNotNull(grouped.getOrNull(targetIndex - 1))

      Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        visibleGroups.forEach { (tab, tools) ->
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
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WhatsNewHighlightRow(item: WhatsNewHighlight) {
  val (containerColor, contentColor) = resolveCategoryColors(item.category)
  Surface(
    shape = MaterialTheme.shapes.medium,
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.42f)),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
      verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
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
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
          )
        }
        Surface(
          shape = MaterialTheme.shapes.small,
          color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.72f),
          contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ) {
          Text(
            text = item.badge,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
          )
        }
      }
      Text(
        text = item.title,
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
  val view = LocalView.current
  val rowShape = MaterialTheme.shapes.small
  val interactionSource = remember(tool.id) { MutableInteractionSource() }
  val clickableModifier =
    if (onSelectTool != null) {
      Modifier
        .tactilePressScale(interactionSource, pressedScale = 0.985f)
        .clip(rowShape)
        .clickable(
          interactionSource = interactionSource,
          indication = null,
          role = Role.Button,
        ) {
          view.performTactileFeedback(TactileFeedbackType.CLICK)
          onSelectTool(tool)
        }
    } else {
      Modifier
    }
  Surface(
    shape = rowShape,
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
    modifier = Modifier.fillMaxWidth().then(clickableModifier),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 9.dp),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Surface(
        shape = rowShape,
        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.13f),
        contentColor = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(36.dp),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Icon(
            imageVector = QuickToolSearchCatalog.iconFor(tool),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(19.dp),
          )
        }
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
        Icon(
          imageVector = NextToolsIcons.ExpandMore,
          contentDescription = "Abrir ${tool.title}",
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(18.dp).graphicsLayer { rotationZ = -90f },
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
