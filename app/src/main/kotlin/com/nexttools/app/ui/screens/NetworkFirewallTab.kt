package com.nexttools.app.ui.screens

import android.app.Activity
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexttools.app.domain.model.LocalFirewallState
import com.nexttools.app.domain.model.ManagedAppItem
import com.nexttools.app.ui.components.GlassCard
import com.nexttools.app.ui.components.TactileButton
import com.nexttools.app.ui.components.TactileFilledTonalButton
import com.nexttools.app.ui.components.TactileOutlinedButton
import com.nexttools.app.ui.components.TactileSwitch
import com.nexttools.app.ui.theme.NextToolsSpacing

/**
 * Elementos LazyColumn para la sub-pestaña de Capa 4: Cortafuegos local por aplicación (VpnService).
 */
internal fun LazyListScope.networkFirewallTabItems(
  firewallState: LocalFirewallState,
  installedApps: List<ManagedAppItem>,
  onLoadApps: () -> Unit,
  onTogglePackage: (String) -> Unit,
  onPrepareVpnIntent: () -> Intent?,
  onStartFirewall: () -> Unit,
  onStopFirewall: () -> Unit,
  onClearAllRules: () -> Unit,
) {
  item(key = "firewall_controls") {
    NetworkFirewallControlCard(
      firewallState = firewallState,
      onPrepareVpnIntent = onPrepareVpnIntent,
      onStartFirewall = onStartFirewall,
      onStopFirewall = onStopFirewall,
      onClearAllRules = onClearAllRules,
    )
  }

  item(key = "firewall_apps_list") {
    NetworkFirewallAppsCard(
      firewallState = firewallState,
      installedApps = installedApps,
      onLoadApps = onLoadApps,
      onTogglePackage = onTogglePackage,
    )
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
  val vpnConsentLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
      if (result.resultCode == Activity.RESULT_OK) {
        onStartFirewall()
      }
    }

  GlassCard(
    title = if (firewallState.isActive) "Bloqueo de Internet · ACTIVO" else "Bloquear Internet por app",
    subtitle = firewallState.lastStatusMessage,
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(NextToolsSpacing.inlineGap),
    ) {
      if (firewallState.isActive) {
        TactileFilledTonalButton(
          onClick = onStopFirewall,
          modifier = Modifier.weight(1f),
        ) {
          Text("Apagar bloqueo", style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
      } else {
        TactileButton(
          onClick = {
            val consent = onPrepareVpnIntent()
            if (consent != null) {
              vpnConsentLauncher.launch(consent)
            } else {
              onStartFirewall()
            }
          },
          enabled = firewallState.blockedPackages.isNotEmpty(),
          modifier = Modifier.weight(1f),
        ) {
          Text(
            "Activar (${firewallState.blockedPackages.size})",
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
          )
        }
      }
      if (firewallState.blockedPackages.isNotEmpty()) {
        TactileOutlinedButton(
          onClick = onClearAllRules,
          contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
        ) {
          Text("Quitar todo", style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
      }
    }
  }
}

@Composable
private fun NetworkFirewallAppsCard(
  firewallState: LocalFirewallState,
  installedApps: List<ManagedAppItem>,
  onLoadApps: () -> Unit,
  onTogglePackage: (String) -> Unit,
) {
  var searchQuery by rememberSaveable { mutableStateOf("") }

  LaunchedEffect(installedApps.isEmpty()) {
    if (installedApps.isEmpty()) onLoadApps()
  }

  val filteredApps =
    remember(installedApps, searchQuery, firewallState.blockedPackages) {
      val query = searchQuery.trim()
      installedApps
        .filter { app ->
          query.isBlank() ||
            app.appName.contains(query, ignoreCase = true) ||
            app.packageName.contains(query, ignoreCase = true)
        }
        .sortedWith(
          compareByDescending<ManagedAppItem> { firewallState.blockedPackages.contains(it.packageName) }
            .thenBy { it.appName.lowercase() },
        )
    }

  GlassCard(
    title = "Elegir apps sin Internet (${firewallState.blockedPackages.size} bloqueadas)",
    subtitle = "Las apps que marques quedarán sin Wi-Fi ni datos. Las demás seguirán funcionando con normalidad.",
  ) {
    OutlinedTextField(
      value = searchQuery,
      onValueChange = { searchQuery = it },
      modifier = Modifier.fillMaxWidth(),
      singleLine = true,
      shape = MaterialTheme.shapes.small,
      label = { Text("Buscar una app") },
    )
    Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))

    if (filteredApps.isEmpty()) {
      Text(
        text = "No encontramos aplicaciones con ese nombre.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    } else {
      filteredApps.take(40).forEach { app ->
        val blocked = firewallState.blockedPackages.contains(app.packageName)
        Row(
          modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(
              text = app.appName,
              style = MaterialTheme.typography.titleSmall,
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
            onCheckedChange = { onTogglePackage(app.packageName) },
          )
        }
      }
    }
  }
}
