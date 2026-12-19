package com.nexttools.app.core.execution

import androidx.compose.runtime.Immutable
import com.nexttools.app.ui.NextToolsTab

/**
 * Puertas de activación estricta por sub-pestaña para evitar consumo innecesario de batería,
 * CPU, radio GPS, cámara CameraX o sensores físicos cuando el usuario está en otra sección.
 */
@Immutable
data class ActiveResourceGates(
  val hardwareTelemetryActive: Boolean = false,
  val physicalSensorsActive: Boolean = false,
  val gpsRadioActive: Boolean = false,
  val qrCameraActive: Boolean = false,
  val networkMonitorActive: Boolean = false,
  val soundMeterAllowed: Boolean = false,
)

/**
 * Política determinista de eficiencia energética por sub-pestaña (100 % verificable en JVM):
 * - Telemetría hardware cada 2 s: solo en Mi Equipo → Salud (0) o Monitor de Batería.
 * - Sensores físicos: solo en Herramientas → Sensores (2) o Chequeo Técnico.
 * - Radio GPS/GNSS: solo en Herramientas → GPS (3).
 * - Cámara CameraX QR: solo en Herramientas → QR (1) con pestaña activa (apagada off-screen).
 * - Monitor de red en vivo: solo en Internet → Estado (0).
 * - Sonómetro en RAM: solo en Herramientas → Utilidades (0) o Chequeo Técnico.
 */
object SubTabResourcePolicy {

  const val HARDWARE_SUBTAB_HEALTH = 0
  const val HARDWARE_SUBTAB_CLEAN = 2
  const val HARDWARE_SUBTAB_SPECS = 3

  const val SENSORS_SUBTAB_UTILITIES = 0
  const val SENSORS_SUBTAB_QR = 1
  const val SENSORS_SUBTAB_PHYSICAL = 2
  const val SENSORS_SUBTAB_GPS = 3

  const val NETWORK_SUBTAB_STATUS = 0
  const val NETWORK_SUBTAB_FIREWALL = 3

  fun resolve(
    activeTab: NextToolsTab,
    powerMonitorOpen: Boolean,
    hardwareCheckModalOpen: Boolean,
    hardwareSubTab: Int,
    sensorsSubTab: Int,
    networkSubTab: Int,
  ): ActiveResourceGates {
    val inMainShell = !powerMonitorOpen
    val hardwareActive =
      powerMonitorOpen || (activeTab == NextToolsTab.HARDWARE && hardwareSubTab == HARDWARE_SUBTAB_HEALTH)
    val sensorsActive =
      hardwareCheckModalOpen ||
        (inMainShell && activeTab == NextToolsTab.SENSORES && sensorsSubTab == SENSORS_SUBTAB_PHYSICAL)
    val gpsActive =
      inMainShell && activeTab == NextToolsTab.SENSORES && sensorsSubTab == SENSORS_SUBTAB_GPS
    val qrActive =
      inMainShell && !hardwareCheckModalOpen &&
        activeTab == NextToolsTab.SENSORES && sensorsSubTab == SENSORS_SUBTAB_QR
    val networkActive =
      inMainShell && activeTab == NextToolsTab.RED && networkSubTab == NETWORK_SUBTAB_STATUS
    val soundAllowed =
      hardwareCheckModalOpen ||
        (inMainShell && activeTab == NextToolsTab.SENSORES && sensorsSubTab == SENSORS_SUBTAB_UTILITIES)

    return ActiveResourceGates(
      hardwareTelemetryActive = hardwareActive,
      physicalSensorsActive = sensorsActive,
      gpsRadioActive = gpsActive,
      qrCameraActive = qrActive,
      networkMonitorActive = networkActive,
      soundMeterAllowed = soundAllowed,
    )
  }
}
