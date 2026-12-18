package com.nexttools.app.service

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/**
 * Acceso rápido nativo (Quick Settings Tile) en la barra de Android para activar o apagar
 * de forma instantánea y segura la linterna trasera LED sin abrir la aplicación.
 *
 * Protegido en AndroidManifest.xml con android.permission.BIND_QUICK_SETTINGS_TILE y sincronizado
 * mediante CameraManager.TorchCallback para evitar estados desfasados o bloqueos de hardware.
 */
class NextToolsSosTileService : TileService() {

  private var cameraManager: CameraManager? = null
  private var backFlashCameraId: String? = null
  private var isTorchEnabled: Boolean = false

  private val torchCallback =
    object : CameraManager.TorchCallback() {
      override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
        if (cameraId == backFlashCameraId) {
          isTorchEnabled = enabled
          updateTileUi()
        }
      }

      override fun onTorchModeUnavailable(cameraId: String) {
        if (cameraId == backFlashCameraId) {
          isTorchEnabled = false
          updateTileUi(unavailable = true)
        }
      }
    }

  override fun onStartListening() {
    super.onStartListening()
    val mgr =
      cameraManager
        ?: (getSystemService(Context.CAMERA_SERVICE) as? CameraManager)?.also { cameraManager = it }
    backFlashCameraId = findBackFlashCameraId(mgr)
    runCatching { mgr?.registerTorchCallback(torchCallback, null) }
    updateTileUi(unavailable = backFlashCameraId == null)
  }

  override fun onStopListening() {
    runCatching { cameraManager?.unregisterTorchCallback(torchCallback) }
    super.onStopListening()
  }

  override fun onClick() {
    super.onClick()
    val mgr =
      cameraManager
        ?: (getSystemService(Context.CAMERA_SERVICE) as? CameraManager)?.also { cameraManager = it }
        ?: return
    val id = backFlashCameraId ?: findBackFlashCameraId(mgr)?.also { backFlashCameraId = it }
    if (id == null) {
      updateTileUi(unavailable = true)
      return
    }
    val targetState = !isTorchEnabled
    val ok =
      runCatching {
          mgr.setTorchMode(id, targetState)
          true
        }
        .getOrDefault(false)
    if (ok) {
      isTorchEnabled = targetState
      updateTileUi()
    } else {
      updateTileUi(unavailable = true)
    }
  }

  private fun updateTileUi(unavailable: Boolean = false) {
    val tile = qsTile ?: return
    tile.state =
      when {
        unavailable -> Tile.STATE_UNAVAILABLE
        isTorchEnabled -> Tile.STATE_ACTIVE
        else -> Tile.STATE_INACTIVE
      }
    tile.label = "NextTools Flash"
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      tile.subtitle =
        when {
          unavailable -> "Sin LED"
          isTorchEnabled -> "Encendida"
          else -> "Apagada"
        }
    }
    runCatching { tile.updateTile() }
  }

  private fun findBackFlashCameraId(mgr: CameraManager?): String? =
    runCatching {
        mgr?.cameraIdList?.firstOrNull { id ->
          val chars = mgr.getCameraCharacteristics(id)
          val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
          val facing = chars.get(CameraCharacteristics.LENS_FACING)
          hasFlash && facing == CameraCharacteristics.LENS_FACING_BACK
        }
      }
      .getOrNull()
}
