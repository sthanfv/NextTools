package com.nexttools.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexttools.app.data.governance.UadSafetyCatalog
import com.nexttools.app.domain.model.ManagedAppItem
import com.nexttools.app.domain.model.UadSafetyTier
import com.nexttools.app.ui.components.GlassCard
import java.util.Locale

/**
 * Fila limpia para archivos candidatos a limpieza o copias duplicadas en SAF.
 */
@Composable
internal fun CleanableFileRow(
  name: String,
  meta: String,
  enabled: Boolean,
  onDelete: () -> Unit,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
      Text(
        text = name,
        style = MaterialTheme.typography.titleSmall,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Spacer(modifier = Modifier.height(2.dp))
      Text(
        text = meta,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    OutlinedButton(
      onClick = onDelete,
      enabled = enabled,
      contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
    ) {
      Text("Borrar", style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
  }
}

/**
 * Tarjeta individual de aplicación gestionada con nivel de seguridad UAD-NG y acciones en FlowRow.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ManagedAppItemCard(
  app: ManagedAppItem,
  isOptimizingGame: Boolean,
  onStopAppClick: (String) -> Unit,
  onOptimizeGamePackage: (String) -> Unit,
  onFreezeOrAdbAppClick: (String) -> Unit,
  onUninstallAppClick: (String) -> Unit,
) {
  val uadTier = UadSafetyCatalog.classifySafetyTier(app.packageName, app.isSystemApp)
  val specificNote = UadSafetyCatalog.describeSpecificBloatNote(app.packageName, app.isSystemApp)
  val tierColor =
    when (uadTier) {
      UadSafetyTier.RECOMENDADO -> Color(0xFF059669)
      UadSafetyTier.PRECAUCION -> Color(0xFFD97706)
      UadSafetyTier.CRITICO -> MaterialTheme.colorScheme.error
    }

  GlassCard {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text(
        text = app.appName,
        style = MaterialTheme.typography.titleSmall,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f).padding(end = 10.dp),
      )
      Text(
        text = String.format(Locale.getDefault(), "%.1f MB", app.sizeMb),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        maxLines = 1,
        softWrap = false,
      )
    }

    if (specificNote != null) {
      Spacer(modifier = Modifier.height(3.dp))
      Text(
        text = "${uadTier.label} • $specificNote",
        style = MaterialTheme.typography.bodySmall,
        color = tierColor,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
    } else if (app.isSystemApp) {
      Spacer(modifier = Modifier.height(3.dp))
      Text(
        text = "${uadTier.label} • ${app.packageName}",
        style = MaterialTheme.typography.bodySmall,
        color = tierColor,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }

    Spacer(modifier = Modifier.height(10.dp))
    FlowRow(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      FilledTonalButton(
        onClick = { onStopAppClick(app.packageName) },
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
      ) {
        Text("Ajustes", style = MaterialTheme.typography.labelMedium, maxLines = 1)
      }
      OutlinedButton(
        onClick = { onOptimizeGamePackage(app.packageName) },
        enabled = !isOptimizingGame,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
      ) {
        Text("Guía AOT", style = MaterialTheme.typography.labelMedium, maxLines = 1)
      }
      if (app.isSystemApp) {
        OutlinedButton(
          onClick = { onFreezeOrAdbAppClick(app.packageName) },
          contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        ) {
          Text("Guía ADB", style = MaterialTheme.typography.labelMedium, maxLines = 1)
        }
      } else {
        OutlinedButton(
          onClick = { onUninstallAppClick(app.packageName) },
          contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        ) {
          Text("Desinstalar", style = MaterialTheme.typography.labelMedium, maxLines = 1)
        }
      }
    }
  }
}
