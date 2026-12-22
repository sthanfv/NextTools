package com.nexttools.app.service

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.nexttools.app.MainActivity
import com.nexttools.app.data.network.LocalFirewallRepository
import com.nexttools.app.ui.NextToolsViewModel

/**
 * Acceso rápido nativo (Quick Settings Tile) en la barra de Android para alternar o abrir
 * el Cortafuegos Local por aplicación sin salir de la pantalla actual.
 *
 * - Si el bloqueo está activo, lo detiene en 1 toque sin abrir la app.
 * - Si el permiso VPN ya fue aprobado y existen apps en memoria, lo activa directamente.
 * - Si falta consentimiento VPN o aún no hay reglas cargadas, abre NextTools en Red → Bloqueo.
 */
class NextToolsFirewallTileService : TileService() {

  override fun onStartListening() {
    super.onStartListening()
    syncTileVisualState()
  }

  @SuppressLint("StartActivityAndCollapseDeprecated")
  override fun onClick() {
    super.onClick()
    val repo = LocalFirewallRepository(applicationContext)
    val state = repo.state.value
    if (state.isActive) {
      repo.stopFirewall()
      syncTileVisualState()
      return
    }

    val hasMemoryRules = state.blockedPackages.isNotEmpty()
    val hasVpnConsent = runCatching { VpnService.prepare(this) == null }.getOrDefault(false)
    if (hasMemoryRules && hasVpnConsent && repo.startFirewall()) {
      syncTileVisualState()
      return
    }

    openFirewallScreen()
  }

  private fun syncTileVisualState() {
    val tile = qsTile ?: return
    val state = LocalFirewallRepository(applicationContext).state.value
    val count = state.blockedPackages.size
    tile.state = if (state.isActive) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
    tile.label = "Bloqueo Red"
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      tile.subtitle =
        when {
          state.isActive -> "Activo ($count apps)"
          count > 0 -> "En pausa ($count)"
          else -> "NextTools"
        }
    }
    runCatching { tile.updateTile() }
  }

  @SuppressLint("StartActivityAndCollapseDeprecated")
  private fun openFirewallScreen() {
    val launchIntent =
      Intent(this, MainActivity::class.java).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        putExtra(NextToolsViewModel.EXTRA_SHORTCUT_ACTION, NextToolsViewModel.SHORTCUT_FIREWALL)
      }
    runCatching {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        val pendingIntent =
          PendingIntent.getActivity(
            this,
            FIREWALL_TILE_REQUEST_CODE,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
          )
        startActivityAndCollapse(pendingIntent)
      } else {
        @Suppress("DEPRECATION")
        startActivityAndCollapse(launchIntent)
      }
    }
  }

  private companion object {
    const val FIREWALL_TILE_REQUEST_CODE = 4202
  }
}
