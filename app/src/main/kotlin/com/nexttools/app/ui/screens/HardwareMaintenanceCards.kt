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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexttools.app.data.governance.UadSafetyCatalog
import com.nexttools.app.domain.model.AppStorageSummary
import com.nexttools.app.domain.model.ManagedAppItem
import com.nexttools.app.domain.model.UadSafetyTier
import com.nexttools.app.ui.components.GlassCard
import com.nexttools.app.ui.components.MetricKeyValueRow
import com.nexttools.app.ui.components.TactileFilledTonalButton
import com.nexttools.app.ui.components.TactileOutlinedButton
import com.nexttools.app.ui.components.UsageAccessRestrictedGuideCard
import com.nexttools.app.ui.components.formatBytesReadable
import androidx.compose.ui.platform.LocalLocale
import com.nexttools.app.ui.theme.NextToolsSpacing
import com.nexttools.app.ui.theme.nextToolsSemanticColors

/**
 * Tarjeta de Capa 1: desglose real de caché y almacenamiento total por aplicaciones (StorageStatsManager).
 */
@Composable
internal fun AppStorageSummaryBannerCard(
  summary: AppStorageSummary,
  onOpenUsageAccessSettings: () -> Unit,
) {
  GlassCard(
    title = "Espacio que ocupa cada app",
    subtitle =
      if (summary.hasUsageAccessPermission) {
        "${summary.analyzedAppsCount} apps revisadas con espacio exacto."
      } else {
        "Activa el permiso de acceso de uso para ver cuánto ocupan tus apps y sus archivos temporales."
      },
  ) {
    if (!summary.hasUsageAccessPermission) {
      TactileFilledTonalButton(
        onClick = onOpenUsageAccessSettings,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Text("Activar permiso de espacio", style = MaterialTheme.typography.labelLarge, maxLines = 1)
      }
      Spacer(modifier = Modifier.height(NextToolsSpacing.inlineGap))
      UsageAccessRestrictedGuideCard(onOpenUsageAccessSettings = onOpenUsageAccessSettings)
    } else {
      MetricKeyValueRow("Archivos temporales recuperables", formatBytesReadable(summary.totalCacheBytes))
      MetricKeyValueRow("Tus datos guardados", formatBytesReadable(summary.totalDataBytes))
      MetricKeyValueRow("Tamaño de las apps", formatBytesReadable(summary.totalApkBytes))
      if (summary.topCacheApps.isNotEmpty()) {
        Spacer(modifier = Modifier.height(NextToolsSpacing.inlineGap))
        val topLeader = summary.topCacheApps.first()
        Text(
          text = "Más temporales: ${topLeader.appName} (${formatBytesReadable(topLeader.cacheBytes)})",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.primary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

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
        color = MaterialTheme.colorScheme.onSurface,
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
    TactileOutlinedButton(
      onClick = onDelete,
      enabled = enabled,
      contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
    ) {
      Text("Borrar", style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
  }
}

/**
 * Tarjeta individual de aplicación gestionada con desglose real APK/Datos/Caché,
 * nivel de seguridad UAD-NG y acciones adaptadas a Nivel 1 (SDK) o Niveles 2/3 (Shizuku/Root).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ManagedAppItemCard(
  app: ManagedAppItem,
  isOptimizingGame: Boolean,
  privilegedReady: Boolean = false,
  onStopAppClick: (String) -> Unit,
  onOpenAppDetailsClick: (String) -> Unit = onStopAppClick,
  onOptimizeGamePackage: (String) -> Unit,
  onFreezeOrAdbAppClick: (String) -> Unit,
  onRestrictBackgroundClick: (String) -> Unit = {},
  onRestoreAppClick: (String) -> Unit = {},
  onUninstallAppClick: (String) -> Unit,
) {
  val uadTier = remember(app.packageName, app.isSystemApp) {
    UadSafetyCatalog.classifySafetyTier(app.packageName, app.isSystemApp)
  }
  val specificNote = remember(app.packageName, app.isSystemApp) {
    UadSafetyCatalog.describeSpecificBloatNote(app.packageName, app.isSystemApp)
  }
  val semantic = nextToolsSemanticColors()
  val tierColor =
    when (uadTier) {
      UadSafetyTier.RECOMENDADO -> semantic.success
      UadSafetyTier.PRECAUCION -> semantic.warning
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
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f).padding(end = 10.dp),
      )
      val locale = LocalLocale.current.platformLocale
      Text(
        text = String.format(locale, "%.1f MB", app.sizeMb),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        maxLines = 1,
        softWrap = false,
      )
    }

    if (app.hasRealStorageStats) {
      Spacer(modifier = Modifier.height(3.dp))
      Text(
        text =
          "App ${formatBytesReadable(app.apkBytes)} • " +
            "Datos ${formatBytesReadable(app.dataBytes)} • " +
            "Temporales ${formatBytesReadable(app.cacheBytes)}",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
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
        text = "${uadTier.label} • App preinstalada",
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
      TactileFilledTonalButton(
        onClick = {
          if (privilegedReady) onStopAppClick(app.packageName)
          else onOpenAppDetailsClick(app.packageName)
        },
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
      ) {
        Text(
          if (privilegedReady) "Cerrar app" else "Ajustes",
          style = MaterialTheme.typography.labelMedium,
          maxLines = 1,
        )
      }
      TactileOutlinedButton(
        onClick = { onOptimizeGamePackage(app.packageName) },
        enabled = !isOptimizingGame,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
      ) {
        Text(
          if (privilegedReady) "Acelerar juego" else "Pasos rápidos",
          style = MaterialTheme.typography.labelMedium,
          maxLines = 1,
        )
      }
      if (privilegedReady) {
        TactileOutlinedButton(
          onClick = { onRestrictBackgroundClick(app.packageName) },
          contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        ) {
          Text("Limitar fondo", style = MaterialTheme.typography.labelMedium, maxLines = 1)
        }
      }
      if (app.isSystemApp) {
        TactileOutlinedButton(
          onClick = {
            if (privilegedReady && app.isDisabled) onRestoreAppClick(app.packageName)
            else onFreezeOrAdbAppClick(app.packageName)
          },
          contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        ) {
          val label =
            when {
              privilegedReady && app.isDisabled -> "Reactivar"
              privilegedReady -> "Pausar app"
              else -> "Cómo pausar"
            }
          Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
        }
      } else {
        TactileOutlinedButton(
          onClick = { onUninstallAppClick(app.packageName) },
          contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        ) {
          Text("Desinstalar", style = MaterialTheme.typography.labelMedium, maxLines = 1)
        }
      }
    }
  }
}
