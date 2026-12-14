package com.nexttools.app.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.FlashlightOff
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.FolderSpecial
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.SatelliteAlt
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Catálogo centralizado de iconografía Material 3 Extended Icons (estilo Rounded).
 * Al compilar en Release con R8 (isMinifyEnabled = true), solo los vectores referenciados
 * se empaquetan en el APK final manteniendo el peso ultraligero (~2 MB).
 */
object NextToolsIcons {
  // Navegación principal
  val HardwareChip: ImageVector get() = Icons.Rounded.Memory
  val CompassSensors: ImageVector get() = Icons.Rounded.Explore
  val NetworkRadar: ImageVector get() = Icons.Rounded.Wifi
  val StorageVault: ImageVector get() = Icons.Rounded.FolderSpecial

  // Acciones superiores y búsqueda global
  val Search: ImageVector get() = Icons.Rounded.Search
  val Close: ImageVector get() = Icons.Rounded.Close
  val Palette: ImageVector get() = Icons.Rounded.Palette

  // Escáner QR / Códigos de barras y acciones rápidas
  val QrScanner: ImageVector get() = Icons.Rounded.QrCodeScanner
  val PhotoGallery: ImageVector get() = Icons.Rounded.PhotoLibrary
  val FlashlightOn: ImageVector get() = Icons.Rounded.FlashlightOn
  val FlashlightOff: ImageVector get() = Icons.Rounded.FlashlightOff
  val Copy: ImageVector get() = Icons.Rounded.ContentCopy
  val OpenExternal: ImageVector get() = Icons.AutoMirrored.Rounded.OpenInNew
  val SaveRecord: ImageVector get() = Icons.Rounded.Save

  // Seguridad, hardware y mantenimiento
  val Shield: ImageVector get() = Icons.Rounded.Shield
  val Verified: ImageVector get() = Icons.Rounded.VerifiedUser
  val SecurityAudit: ImageVector get() = Icons.Rounded.Security
  val Warning: ImageVector get() = Icons.Rounded.WarningAmber
  val Cleaner: ImageVector get() = Icons.Rounded.CleaningServices
  val GameMode: ImageVector get() = Icons.Rounded.SportsEsports
  val Battery: ImageVector get() = Icons.Rounded.BatteryChargingFull
  val Thermal: ImageVector get() = Icons.Rounded.Thermostat

  // Sensores, audio, red LAN e historial
  val SoundWave: ImageVector get() = Icons.Rounded.GraphicEq
  val SensorsLab: ImageVector get() = Icons.Rounded.Sensors
  val GpsSatellite: ImageVector get() = Icons.Rounded.SatelliteAlt
  val SpeedTest: ImageVector get() = Icons.Rounded.Speed
  val DnsTls: ImageVector get() = Icons.Rounded.Dns
  val RouterDevice: ImageVector get() = Icons.Rounded.Router
  val ComputerDevice: ImageVector get() = Icons.Rounded.Computer
  val PhoneDevice: ImageVector get() = Icons.Rounded.Smartphone
  val TvDevice: ImageVector get() = Icons.Rounded.Tv
  val GenericDevice: ImageVector get() = Icons.Rounded.Devices
  val HistoryRecords: ImageVector get() = Icons.Rounded.History
  val PdfExport: ImageVector get() = Icons.Rounded.PictureAsPdf
}
