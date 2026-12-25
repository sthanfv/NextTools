package com.nexttools.app.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nexttools.app.BuildConfig
import com.nexttools.app.domain.model.LocalAlertConfig
import com.nexttools.app.domain.update.AppUpdatePhase
import com.nexttools.app.domain.update.ExternalStoreOrigin
import com.nexttools.app.ui.NextToolsViewModel
import com.nexttools.app.ui.theme.LocalSystemAnimatorsEnabled
import com.nexttools.app.ui.theme.NextToolsMotion
import com.nexttools.app.ui.theme.NextToolsSpacing
import com.nexttools.app.ui.theme.nextToolsSemanticColors
import com.nexttools.app.ui.viewmodel.AppUpdateBindings

/** Construye y memoiza los enlaces de actualización de [NextToolsViewModel] sin inflar la página contenedora. */
@Composable
fun rememberAppUpdateBindings(
  viewModel: NextToolsViewModel,
  alertConfig: LocalAlertConfig,
): AppUpdateBindings {
  val updateState by viewModel.appUpdateState.collectAsStateWithLifecycle()
  return remember(updateState, alertConfig.autoCheckUpdatesOnLaunch, alertConfig.offlineModeEnabled) {
    AppUpdateBindings(
      state = updateState,
      autoCheckEnabled = alertConfig.autoCheckUpdatesOnLaunch,
      offlineModeEnabled = alertConfig.offlineModeEnabled,
      onCheckForUpdates = { viewModel.checkForUpdates(manual = true) },
      onDownloadAndInstall = viewModel::downloadAndInstallUpdate,
      onOpenUnknownSources = viewModel::openUnknownSourcesForUpdate,
      onOpenInBrowser = viewModel::openUpdateDownloadInBrowser,
      onToggleAutoCheck = viewModel::toggleAutoCheckUpdates,
      onRefreshPermission = viewModel::refreshUpdateInstallPermission,
    )
  }
}

/**
 * Bloque de actualizaciones bajo demanda dentro de «Acerca de NextTools».
 * Solo se muestra en compilaciones de GitHub (`BuildConfig.SELF_UPDATER_ENABLED == true`);
 * desaparece automáticamente en Google Play Strict y F-Droid.
 */
@Composable
fun AppUpdateSection(
  bindings: AppUpdateBindings,
  onNotify: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val state = bindings.state
  if (!BuildConfig.SELF_UPDATER_ENABLED || !state.isSupportedInBuild) return

  val context = LocalContext.current
  val animatorsEnabled = LocalSystemAnimatorsEnabled.current
  val lifecycleOwner = LocalLifecycleOwner.current

  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME) {
        bindings.onRefreshPermission()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  Column(modifier = modifier.fillMaxWidth()) {
    HorizontalDivider(modifier = Modifier.padding(vertical = NextToolsSpacing.controlGap))

    Text(
      text = "Actualizaciones de NextTools",
      style = MaterialTheme.typography.titleSmall,
      fontWeight = FontWeight.SemiBold,
      color = MaterialTheme.colorScheme.onSurface,
    )
    Text(
      text = "Solo se conecta a GitHub oficial cuando tú tocas el botón o activas el aviso.",
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    if (state.storeOrigin != ExternalStoreOrigin.DIRECT_OR_GITHUB) {
      Spacer(modifier = Modifier.height(NextToolsSpacing.inlineGap))
      Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Text(
          text = "Instalada desde ${state.storeOrigin.label}. Si prefieres, puedes seguir actualizándola desde esa app.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSecondaryContainer,
          modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
        )
      }
    }

    Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))
    val isBusy =
      state.phase == AppUpdatePhase.CHECKING ||
        state.phase == AppUpdatePhase.DOWNLOADING ||
        state.phase == AppUpdatePhase.VERIFYING
    TactileButton(
      onClick = bindings.onCheckForUpdates,
      enabled = !isBusy,
      modifier = Modifier.fillMaxWidth().testTag("check_updates_button"),
      contentPadding = CompactButtonPadding,
    ) {
      Icon(
        imageVector = NextToolsIcons.Refresh,
        contentDescription = null,
        modifier = Modifier.size(18.dp),
      )
      Spacer(modifier = Modifier.size(8.dp))
      Text(
        text = if (state.phase == AppUpdatePhase.CHECKING) "Buscando actualizaciones…" else "Buscar actualizaciones",
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
      )
    }

    Spacer(modifier = Modifier.height(NextToolsSpacing.inlineGap))
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = "Avisar al abrir si hay versión nueva",
          style = MaterialTheme.typography.bodyMedium,
          fontWeight = FontWeight.Medium,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
          text =
            if (bindings.offlineModeEnabled) "En pausa porque el Modo 100 % Offline está activo."
            else "Desactivado por defecto. Revisa máximo 1 vez al día y nunca descarga sola.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      TactileSwitch(
        checked = bindings.autoCheckEnabled,
        onCheckedChange = bindings.onToggleAutoCheck,
        modifier = Modifier.testTag("auto_check_updates_switch"),
      )
    }

    AnimatedVisibility(
      visible = state.phase != AppUpdatePhase.IDLE,
      enter = NextToolsMotion.nestedAccordionExpandTransition(animatorsEnabled),
      exit = NextToolsMotion.nestedAccordionCollapseTransition(animatorsEnabled),
    ) {
      AppUpdateStatusCard(
        bindings = bindings,
        context = context,
        onNotify = onNotify,
      )
    }
  }
}

@Composable
private fun AppUpdateStatusCard(
  bindings: AppUpdateBindings,
  context: Context,
  onNotify: (String) -> Unit,
) {
  val state = bindings.state
  val semantic = nextToolsSemanticColors()
  val containerColor =
    when (state.phase) {
      AppUpdatePhase.UP_TO_DATE -> semantic.success.copy(alpha = 0.14f)
      AppUpdatePhase.ERROR -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f)
      AppUpdatePhase.UPDATE_AVAILABLE,
      AppUpdatePhase.DOWNLOADING,
      AppUpdatePhase.VERIFYING,
      AppUpdatePhase.READY_TO_INSTALL,
      -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
      AppUpdatePhase.CHECKING,
      AppUpdatePhase.IDLE,
      -> MaterialTheme.colorScheme.surfaceContainerHigh
    }

  Surface(
    shape = MaterialTheme.shapes.medium,
    color = containerColor,
    modifier = Modifier.fillMaxWidth().padding(top = NextToolsSpacing.controlGap),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      state.statusMessage?.let { msg ->
        Text(
          text = msg,
          style = MaterialTheme.typography.bodySmall,
          fontWeight = FontWeight.SemiBold,
          color = MaterialTheme.colorScheme.onSurface,
        )
      }

      if (state.phase == AppUpdatePhase.CHECKING || state.phase == AppUpdatePhase.VERIFYING) {
        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
      } else if (state.phase == AppUpdatePhase.DOWNLOADING) {
        LinearProgressIndicator(
          progress = { (state.downloadProgressPercent / 100f).coerceIn(0f, 1f) },
          modifier = Modifier.fillMaxWidth(),
        )
      }

      val manifest = state.manifest
      if (manifest != null && state.phase != AppUpdatePhase.UP_TO_DATE) {
        if (manifest.changelogEs.isNotEmpty()) {
          Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
              text = "Qué trae ${manifest.releaseTag}:",
              style = MaterialTheme.typography.labelMedium,
              fontWeight = FontWeight.SemiBold,
              color = MaterialTheme.colorScheme.primary,
            )
            manifest.changelogEs.forEach { bullet ->
              Text(
                text = "• $bullet",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }

        val sha = state.selectedVariant?.sha256.orEmpty()
        if (sha.isNotBlank()) {
          TactileTextButton(
            onClick = {
              runCatching {
                val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cb.setPrimaryClip(ClipData.newPlainText("SHA-256 NextTools", sha))
              }
              onNotify("Huella de seguridad SHA-256 copiada.")
            },
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text(
              text = "Copiar huella SHA-256 (${sha.take(12)}…)",
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }

        val actionsEnabled =
          state.phase == AppUpdatePhase.UPDATE_AVAILABLE ||
            state.phase == AppUpdatePhase.READY_TO_INSTALL ||
            state.phase == AppUpdatePhase.ERROR
        if (state.canInstallDirectly && state.selectedVariant != null) {
          Text(
            text = "Se verifica la firma oficial antes de instalar. Conserva tus datos y bóveda (la app se reiniciará unos segundos).",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          AdaptiveActionRow(
            primary = { mod ->
              TactileButton(
                onClick = bindings.onDownloadAndInstall,
                enabled = actionsEnabled,
                modifier = mod.testTag("download_install_update_button"),
                contentPadding = CompactButtonPadding,
              ) {
                Text("Descargar y actualizar", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
              }
            },
            secondary = { mod ->
              TactileOutlinedButton(
                onClick = bindings.onOpenInBrowser,
                enabled = actionsEnabled,
                modifier = mod.testTag("open_update_browser_button"),
                contentPadding = CompactButtonPadding,
              ) {
                Text("Abrir en navegador", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
              }
            },
          )
        } else {
          AdaptiveActionRow(
            primary = { mod ->
              TactileButton(
                onClick = bindings.onOpenInBrowser,
                enabled = actionsEnabled,
                modifier = mod.testTag("open_update_browser_button"),
                contentPadding = CompactButtonPadding,
              ) {
                Text("Descargar en navegador", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
              }
            },
            secondary = { mod ->
              TactileFilledTonalButton(
                onClick = bindings.onOpenUnknownSources,
                enabled = actionsEnabled,
                modifier = mod.testTag("enable_direct_update_button"),
                contentPadding = CompactButtonPadding,
              ) {
                Text("Permitir 1 toque", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
              }
            },
          )
        }
      }
    }
  }
}
