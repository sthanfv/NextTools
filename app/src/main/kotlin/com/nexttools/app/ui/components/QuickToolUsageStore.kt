package com.nexttools.app.ui.components

import android.annotation.SuppressLint
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Política pura (100 % verificable en JVM) para administrar herramientas recientes y favoritas
 * del Buscador Rápido con límites acotados, orden determinista y sanitización de identificadores.
 */
object QuickToolUsagePolicy {
  const val MAX_RECENT_TOOLS = 4
  const val MAX_FAVORITE_TOOLS = 8
  private const val SEPARATOR = ","

  /** Inserta una herramienta al inicio del historial reciente evitando duplicados y acotando a [maxItems]. */
  fun recordRecent(
    current: List<String>,
    toolId: String,
    maxItems: Int = MAX_RECENT_TOOLS,
  ): List<String> {
    val cleanId = toolId.trim()
    if (cleanId.isEmpty() || maxItems <= 0) return current
    val next = ArrayList<String>(maxItems)
    next.add(cleanId)
    for (existing in current) {
      if (next.size >= maxItems) break
      if (existing != cleanId && existing.isNotBlank()) {
        next.add(existing)
      }
    }
    return next
  }

  /** Alterna una herramienta dentro de favoritas respetando el tope [maxItems] sin lanzar excepciones. */
  fun toggleFavorite(
    current: List<String>,
    toolId: String,
    maxItems: Int = MAX_FAVORITE_TOOLS,
  ): List<String> {
    val cleanId = toolId.trim()
    if (cleanId.isEmpty() || maxItems <= 0) return current
    if (cleanId in current) {
      return current.filter { it != cleanId }
    }
    val next = ArrayList<String>(minOf(current.size + 1, maxItems))
    next.add(cleanId)
    for (existing in current) {
      if (next.size >= maxItems) break
      if (existing.isNotBlank()) next.add(existing)
    }
    return next
  }

  /** Serializa la lista de identificadores de forma compacta para almacenamiento local privado. */
  fun serializeIds(ids: List<String>): String =
    ids.map { it.trim() }.filter { it.isNotEmpty() }.distinct().joinToString(SEPARATOR)

  /** Deserializa identificadores descartando valores corruptos, duplicados o inexistentes en [validIds]. */
  fun deserializeIds(
    raw: String?,
    validIds: Set<String>,
    maxItems: Int,
  ): List<String> {
    if (raw.isNullOrBlank() || maxItems <= 0) return emptyList()
    return raw
      .split(SEPARATOR)
      .asSequence()
      .map { it.trim() }
      .filter { it.isNotEmpty() && it in validIds }
      .distinct()
      .take(maxItems)
      .toList()
  }

  /** Resuelve los elementos de catálogo en el mismo orden exacto guardado por el usuario. */
  fun resolveItemsByIds(
    ids: List<String>,
    catalogById: Map<String, QuickToolCatalogItem>,
  ): List<QuickToolCatalogItem> = ids.mapNotNull { catalogById[it] }
}

/**
 * Almacenamiento local privado (100 % en el dispositivo, sin red y despachado en `Dispatchers.IO` con `apply()`)
 * para recordar herramientas favoritas y recientes del Buscador Rápido sin bloquear el hilo principal.
 */
object QuickToolUsageStore {
  private const val PREFS_NAME = "nexttools_quick_tools_prefs"
  private const val KEY_RECENTS = "recent_tool_ids"
  private const val KEY_FAVORITES = "favorite_tool_ids"
  private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  /** Carga listas sanitizadas de favoritas y recientes contra el catálogo vigente. */
  fun load(
    context: Context,
    validIds: Set<String>,
  ): Pair<List<String>, List<String>> =
    runCatching {
      val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      val favorites =
        QuickToolUsagePolicy.deserializeIds(
          raw = prefs.getString(KEY_FAVORITES, null),
          validIds = validIds,
          maxItems = QuickToolUsagePolicy.MAX_FAVORITE_TOOLS,
        )
      val recents =
        QuickToolUsagePolicy.deserializeIds(
          raw = prefs.getString(KEY_RECENTS, null),
          validIds = validIds,
          maxItems = QuickToolUsagePolicy.MAX_RECENT_TOOLS,
        )
      favorites to recents
    }.getOrDefault(emptyList<String>() to emptyList())

  /** Persiste la lista actualizada de recientes fuera del hilo principal (`Dispatchers.IO`). */
  @SuppressLint("UseKtx")
  fun saveRecents(context: Context, recentIds: List<String>) {
    val appContext = context.applicationContext
    val serialized = QuickToolUsagePolicy.serializeIds(recentIds)
    ioScope.launch {
      runCatching {
        appContext
          .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
          .edit()
          .putString(KEY_RECENTS, serialized)
          .apply()
      }
    }
  }

  /** Persiste la lista actualizada de favoritas fuera del hilo principal (`Dispatchers.IO`). */
  @SuppressLint("UseKtx")
  fun saveFavorites(context: Context, favoriteIds: List<String>) {
    val appContext = context.applicationContext
    val serialized = QuickToolUsagePolicy.serializeIds(favoriteIds)
    ioScope.launch {
      runCatching {
        appContext
          .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
          .edit()
          .putString(KEY_FAVORITES, serialized)
          .apply()
      }
    }
  }

  /**
   * Registra un acceso reciente (p. ej. desde el índice «Funciones» del changelog)
   * leyendo y escribiendo el historial en `Dispatchers.IO` sin bloquear la UI.
   */
  @SuppressLint("UseKtx")
  fun recordRecentAccess(
    context: Context,
    toolId: String,
    validIds: Set<String>,
  ) {
    if (toolId.isBlank() || toolId !in validIds) return
    val appContext = context.applicationContext
    ioScope.launch {
      runCatching {
        val (_, currentRecents) = load(appContext, validIds)
        val updated = QuickToolUsagePolicy.recordRecent(currentRecents, toolId)
        appContext
          .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
          .edit()
          .putString(KEY_RECENTS, QuickToolUsagePolicy.serializeIds(updated))
          .apply()
      }
    }
  }
}

/**
 * Accesos rápidos horizontales (Favoritas y Usadas recientemente) mostrados al abrir el Buscador
 * cuando el campo está vacío, para abrir funciones cotidianas en 1 toque.
 */
@Composable
internal fun QuickToolShortcutsSection(
  favoriteTools: List<QuickToolCatalogItem>,
  recentTools: List<QuickToolCatalogItem>,
  onOpenTool: (QuickToolCatalogItem) -> Unit,
) {
  if (favoriteTools.isEmpty() && recentTools.isEmpty()) return
  Column(
    modifier = Modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    if (favoriteTools.isNotEmpty()) {
      QuickToolShortcutStrip(
        title = "Favoritas",
        icon = NextToolsIcons.StarFilled,
        tools = favoriteTools,
        highlighted = true,
        onOpenTool = onOpenTool,
      )
    }
    if (recentTools.isNotEmpty()) {
      QuickToolShortcutStrip(
        title = "Usadas recientemente",
        icon = NextToolsIcons.HistoryRecords,
        tools = recentTools,
        highlighted = false,
        onOpenTool = onOpenTool,
      )
    }
    Spacer(modifier = Modifier.height(2.dp))
  }
}

@Composable
private fun QuickToolShortcutStrip(
  title: String,
  icon: ImageVector,
  tools: List<QuickToolCatalogItem>,
  highlighted: Boolean,
  onOpenTool: (QuickToolCatalogItem) -> Unit,
) {
  Column(
    modifier = Modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(14.dp),
      )
      Text(
        text = title,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        color = if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    LazyRow(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      contentPadding = PaddingValues(end = 4.dp),
    ) {
      items(items = tools, key = { "${title}_${it.id}" }, contentType = { "quick_shortcut_chip" }) { tool ->
        val compactName = tool.title.substringBefore("(").substringBefore(",").trim()
        TactileFilterChip(
          selected = highlighted,
          onClick = { onOpenTool(tool) },
          shape = MaterialTheme.shapes.small,
          label = {
            Text(
              text = compactName,
              style = MaterialTheme.typography.labelSmall,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          },
        )
      }
    }
  }
}

/**
 * Fila interactiva de herramienta en el buscador rápido con estrella táctil (48 dp accesible)
 * para fijar o quitar de favoritas sin abrir la pantalla destino.
 */
@Composable
internal fun QuickToolSearchRow(
  tool: QuickToolCatalogItem,
  isFavorite: Boolean,
  itemShape: Shape,
  onOpenTool: () -> Unit,
  onToggleFavorite: () -> Unit,
) {
  val view = LocalView.current
  val rowInteraction = remember { MutableInteractionSource() }
  Row(
    modifier =
      Modifier
        .fillMaxWidth()
        .tactilePressScale(rowInteraction, pressedScale = 0.985f)
        .clip(itemShape)
        .clickable(interactionSource = rowInteraction, indication = null) {
          view.performTactileFeedback(TactileFeedbackType.CLICK)
          onOpenTool()
        }
        .padding(start = 8.dp, top = 8.dp, bottom = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Surface(
      shape = itemShape,
      color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
      contentColor = MaterialTheme.colorScheme.primary,
      modifier = Modifier.size(38.dp),
    ) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        Icon(QuickToolSearchCatalog.iconFor(tool), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
      }
    }
    Spacer(modifier = Modifier.width(12.dp))
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = tool.title,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        text = tool.subtitle,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
    TactileIconButton(
      onClick = onToggleFavorite,
      hapticType = if (isFavorite) TactileFeedbackType.TOGGLE_OFF else TactileFeedbackType.TOGGLE_ON,
    ) {
      Icon(
        imageVector = if (isFavorite) NextToolsIcons.StarFilled else NextToolsIcons.StarOutline,
        contentDescription = if (isFavorite) "Quitar ${tool.title} de favoritas" else "Fijar ${tool.title} en favoritas",
        tint = if (isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(20.dp),
      )
    }
  }
  HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
}
