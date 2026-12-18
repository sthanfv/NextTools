package com.nexttools.app.service

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.nexttools.app.MainActivity
import com.nexttools.app.ui.NextToolsViewModel

/**
 * Acceso rápido nativo (Quick Settings Tile) en la barra de Android para abrir directamente
 * el Escáner QR / Barras anti-phishing de NextTools en un solo toque.
 *
 * Protegido en AndroidManifest.xml con android.permission.BIND_QUICK_SETTINGS_TILE y compatible
 * con Android 14–16 (API 34+) mediante PendingIntent inmutable en startActivityAndCollapse.
 */
class NextToolsQrTileService : TileService() {

  override fun onStartListening() {
    super.onStartListening()
    val tile = qsTile ?: return
    tile.state = Tile.STATE_INACTIVE
    tile.label = "Escáner QR"
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      tile.subtitle = "NextTools"
    }
    runCatching { tile.updateTile() }
  }

  @SuppressLint("StartActivityAndCollapseDeprecated")
  override fun onClick() {
    super.onClick()
    val launchIntent =
      Intent(this, MainActivity::class.java).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        putExtra(NextToolsViewModel.EXTRA_SHORTCUT_ACTION, NextToolsViewModel.SHORTCUT_QR_SCANNER)
      }
    runCatching {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        val pendingIntent =
          PendingIntent.getActivity(
            this,
            QR_TILE_REQUEST_CODE,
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
    const val QR_TILE_REQUEST_CODE = 4201
  }
}
