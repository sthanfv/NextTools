package com.nexttools.app.ui.screens

import android.app.Activity
import android.content.Intent
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexttools.app.domain.model.LocalFirewallState
import com.nexttools.app.domain.model.ManagedAppItem
import com.nexttools.app.ui.components.AdaptiveActionRow
import com.nexttools.app.ui.components.CompactButtonPadding
import com.nexttools.app.ui.components.GlassCard
import com.nexttools.app.ui.components.TactileButton
import com.nexttools.app.ui.components.TactileFilledTonalButton
import com.nexttools.app.ui.components.TactileOutlinedButton
import com.nexttools.app.ui.components.TactileSwitch
import com.nexttools.app.ui.components.TactileTextButton
import com.nexttools.app.ui.components.VpnProminentDisclosureDialog

/**
 * Filtra y ordena las aplicaciones instaladas priorizando primero las bloqueadas en el cortafuegos local.
 */
internal fun filterFirewallApps(
  apps: List<ManagedAppItem>,
  searchQuery: String,
  blockedPackages: Set<String>,
): List<ManagedAppItem> {
  val query = searchQuery.trim()
  return apps
    .filter { app ->
      query.isBlank() ||
        app.appName.contains(query, ignoreCase = true) ||
        app.packageName.contains(query, ignoreCase = true)
    }
    .sortedWith(
      compareByDescending<ManagedAppItem> { blockedPackages.contains(it.packageName) }
        .thenBy { it.appName.lowercase() },
    )
}

/**
 * Elementos LazyColumn virtualizados para la sub-pestaña de Capa 4: Cortafuegos local por aplicación (VpnService).
 * Cada aplicación se compone bajo demanda (`items` + `key` + `contentType`) evitando picos de composición en un solo frame.
 */
internal fun LazyListScope.networkFirewallTabItems(
  firewallState: LocalFirewallState,
  installedApps: List<ManagedAppItem>,
  filteredApps: List<ManagedAppItem>,
  searchQuery: String,
  onSearchQueryChange: (String) -> Unit,
  onLoadApps: () -> Unit,
  onTogglePackage: (String) -> Unit,
  onPrepareVpnIntent: () -> Intent?,
  onStartFirewall: () -> Unit,
  onStopFirewall: () -> Unit,
  onClearAllRules: () -> Unit,
) {
  item(key = "firewall_controls", contentType = "firewall_controls") {
    NetworkFirewallControlCard(
      firewallState = firewallState,
      onPrepareVpnIntent = onPrepareVpnIntent,
      onStartFirewall = onStartFirewall,
      onStopFirewall = onStopFirewall,
      onClearAllRules = onClearAllRules,
    )
  }

  item(key = "firewall_search_header", contentType = "firewall_search") {
    LaunchedEffect(installedApps.isEmpty()) {
      if (installedApps.isEmpty()) onLoadApps()
    }
    GlassCard(
      title = "Elegir apps sin Internet (${firewallState.blockedPackages.size} bloqueadas)",
      subtitle = "Las apps que marques quedarán sin Wi-Fi ni datos. Las demás seguirán funcionando con normalidad.",
    ) {
      OutlinedTextField(
        value = searchQuery,
        onValueChange = onSearchQueryChange,
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        shape = MaterialTheme.shapes.small,
        label = { Text("Buscar una app") },
      )
    }
  }

  if (filteredApps.isEmpty()) {
    item(key = "firewall_empty_state", contentType = "firewall_empty") {
      GlassCard {
        Text(
          text =
            if (installedApps.isEmpty()) "Cargando aplicaciones instaladas..."
            else "No encontramos aplicaciones con ese nombre.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  } else {
    items(
      items = filteredApps,
      key = { "fw_app_${it.packageName}" },
      contentType = { "firewall_app_row" },
    ) { app ->
      val blocked = firewallState.blockedPackages.contains(app.packageName)
      FirewallAppToggleRowCard(
        app = app,
        blocked = blocked,
        onToggle = { onTogglePackage(app.packageName) },
      )
    }
  }
}

@Composable
private fun NetworkFirewallControlCard(
  firewallState: LocalFirewallState,
  onPrepareVpnIntent: () -> Intent?,
  onStartFirewall: () -> Unit,
  onStopFirewall: () -> Unit,
  onClearAllRules: () -> Unit,
) {
  var pendingVpnConsent by remember { mutableStateOf<Intent?>(null) }
  var lastControlActionMs by remember { mutableLongStateOf(0L) }
  fun guardedControlAction(block: () -> Unit) {
    val now = SystemClock.elapsedRealtime()
    if (now - lastControlActionMs < FIREWALL_ACTION_DEBOUNCE_MS) return
    lastControlActionMs = now
    block()
  }

  val vpnConsentLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
      if (result.resultCode == Activity.RESULT_OK) {
        onStartFirewall()
      }
    }

  pendingVpnConsent?.let { consentIntent ->
    VpnProminentDisclosureDialog(
      onAcceptAndContinue = {
        pendingVpnConsent = null
        vpnConsentLauncher.launch(consentIntent)
      },
      onDismiss = { pendingVpnConsent = null },
    )
  }

  val requestActivateFirewall: () -> Unit = {
    guardedControlAction {
      val consent = onPrepareVpnIntent()
      if (consent != null) pendingVpnConsent = consent else onStartFirewall()
    }
  }
  val safeStopFirewall: () -> Unit = { guardedControlAction(onStopFirewall) }
  val safeClearAllRules: () -> Unit = { guardedControlAction(onClearAllRules) }

  GlassCard(
    title = if (firewallState.isActive) "Bloqueo de Internet · ACTIVO" else "Bloquear Internet por app",
    subtitle = firewallState.lastStatusMessage,
  ) {
    if (firewallState.isActive) {
      val packetsLabel =
        if (firewallState.blockedPacketsCount > 0L) {
          "Paquetes bloqueados en esta sesión: ${firewallState.blockedPacketsCount}"
        } else {
          "En espera: aún no hubo intentos de conexión bloqueados."
        }
      Text(
        text = packetsLabel,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
      )
      Spacer(modifier = Modifier.height(8.dp))
    }
    if (firewallState.blockedPackages.isNotEmpty()) {
      AdaptiveActionRow(
        primary = { mod ->
          FirewallPrimaryActionButton(
            firewallState = firewallState,
            modifier = mod,
            onStopFirewall = safeStopFirewall,
            onActivate = requestActivateFirewall,
          )
        },
        secondary = { mod ->
          TactileOutlinedButton(
            onClick = safeClearAllRules,
            modifier = mod,
            contentPadding = CompactButtonPadding,
          ) {
            Text(
              "Quitar todo",
              style = MaterialTheme.typography.labelLarge,
              maxLines = 1,
              softWrap = false,
              overflow = TextOverflow.Ellipsis,
            )
          }
        },
      )
    } else {
      FirewallPrimaryActionButton(
        firewallState = firewallState,
        modifier = Modifier.fillMaxWidth(),
        onStopFirewall = safeStopFirewall,
        onActivate = requestActivateFirewall,
      )
    }
    Spacer(modifier = Modifier.height(8.dp))
    val ctx = LocalContext.current
    Text(
      text =
        "El filtro VPN es 100 % local (no envía tráfico fuera ni sustituye el permiso Red local de Android 17+). " +
          "Tus reglas se guardan y se restauran tras actualizar o reiniciar; para bloqueo permanente activa «VPN siempre activa» en Ajustes.",
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    TactileTextButton(
      onClick = {
        runCatching {
          ctx.startActivity(Intent(Settings.ACTION_VPN_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
      },
    ) {
      Text("Abrir ajustes de VPN siempre activa", style = MaterialTheme.typography.labelLarge)
    }
  }
}

@Composable
private fun FirewallPrimaryActionButton(
  firewallState: LocalFirewallState,
  modifier: Modifier,
  onStopFirewall: () -> Unit,
  onActivate: () -> Unit,
) {
  if (firewallState.isActive) {
    TactileFilledTonalButton(
      onClick = onStopFirewall,
      modifier = modifier,
      contentPadding = CompactButtonPadding,
    ) {
      Text(
        "Apagar bloqueo",
        style = MaterialTheme.typography.labelLarge,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
      )
    }
  } else {
    TactileButton(
      onClick = onActivate,
      enabled = firewallState.blockedPackages.isNotEmpty(),
      modifier = modifier,
      contentPadding = CompactButtonPadding,
    ) {
      Text(
        "Activar (${firewallState.blockedPackages.size})",
        style = MaterialTheme.typography.labelLarge,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun FirewallAppToggleRowCard(
  app: ManagedAppItem,
  blocked: Boolean,
  onToggle: () -> Unit,
) {
  GlassCard {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
        Text(
          text = app.appName,
          style = MaterialTheme.typography.titleSmall,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = if (blocked) "Sin acceso a Internet" else "Con acceso normal",
          style = MaterialTheme.typography.bodySmall,
          color = if (blocked) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      TactileSwitch(
        checked = blocked,
        onCheckedChange = { onToggle() },
      )
    }
  }
}

private const val FIREWALL_ACTION_DEBOUNCE_MS = 600L
