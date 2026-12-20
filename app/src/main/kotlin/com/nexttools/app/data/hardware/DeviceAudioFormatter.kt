package com.nexttools.app.data.hardware

import android.media.AudioDeviceInfo
import android.os.Build

/**
 * Formateador puro de periféricos de audio conectados para [ExtendedDeviceTelemetryRepository].
 */
internal object DeviceAudioFormatter {

  fun describeAudioDevice(device: AudioDeviceInfo): String {
    val isBleAudio =
      Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        (device.type == AudioDeviceInfo.TYPE_BLE_HEADSET || device.type == AudioDeviceInfo.TYPE_BLE_SPEAKER)
    val base =
      if (isBleAudio) {
        "Audio Bluetooth LE"
      } else {
        when (device.type) {
          AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Altavoz integrado"
          AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "Auricular de llamadas"
          AudioDeviceInfo.TYPE_BUILTIN_MIC -> "Micrófono integrado"
          AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "Audífonos por cable"
          AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Audio Bluetooth"
          AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET -> "Audio USB-C"
          AudioDeviceInfo.TYPE_HDMI, AudioDeviceInfo.TYPE_HDMI_ARC -> "Salida HDMI"
          else -> "Dispositivo de audio"
        }
      }
    val product = device.productName?.toString().orEmpty().trim()
    return if (product.isNotBlank() && !product.equals(Build.MODEL, ignoreCase = true) && base.contains("Bluetooth")) {
      "$base ($product)"
    } else {
      base
    }
  }
}
