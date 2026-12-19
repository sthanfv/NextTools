package com.nexttools.app.data.network

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.runtime.Immutable
import androidx.core.content.ContextCompat
import java.util.Locale
import kotlin.math.pow

/**
 * Dispositivo Bluetooth de bajo consumo (BLE) detectado localmente con estimación de proximidad,
 * fabricante por Company ID oficial de Bluetooth SIG y aviso heurístico de baliza/rastreador.
 */
@Immutable
data class BleDeviceItem(
  val address: String,
  val displayName: String,
  val rssiDbm: Int,
  val estimatedDistanceMeters: Float,
  val proximityLabel: String,
  val vendorName: String,
  val deviceCategory: String,
  val possibleTrackerHint: String? = null,
  val isConnectable: Boolean = false,
  val lastSeenMs: Long = 0L,
)

/**
 * Motor local 100 % offline de Radar Bluetooth BLE (Nivel 1, APIs públicas Android 8–16):
 * - En Android 12+ (API 31+) opera con `BLUETOOTH_SCAN (neverForLocation)` sin pedir GPS.
 * - Escaneo estrictamente acotado (detención garantizada) sin consumo persistente en segundo plano.
 * - Toda la clasificación de distancia, fabricante SIG y detección de rastreadores es pura y testeable en JVM.
 */
object BleRadarEngine {

  const val MAX_SCAN_DURATION_MS = 8_000L
  const val MAX_TRACKED_DEVICES = 40
  private const val DEFAULT_TX_POWER_DBM = -59
  private const val PATH_LOSS_EXPONENT = 2.4

  private const val COMPANY_APPLE = 0x004C
  private const val COMPANY_MICROSOFT = 0x0006
  private const val COMPANY_QUALCOMM = 0x000A
  private const val COMPANY_MEDIATEK = 0x0046
  private const val COMPANY_HARMAN_JBL = 0x0057
  private const val COMPANY_NORDIC = 0x0059
  private const val COMPANY_REALTEK = 0x005D
  private const val COMPANY_SAMSUNG = 0x0075
  private const val COMPANY_GARMIN = 0x0087
  private const val COMPANY_BOSE = 0x009E
  private const val COMPANY_GOOGLE = 0x00E0
  private const val COMPANY_SONY = 0x012D
  private const val COMPANY_HUAMI_AMAZFIT = 0x0157
  private const val COMPANY_HUAWEI = 0x027D
  private const val COMPANY_ESPRESSIF = 0x02E5
  private const val COMPANY_XIAOMI = 0x038F
  private const val COMPANY_TILE = 0x067C

  private const val UUID_AUDIO_HEART_RATE = 0x180D
  private const val UUID_BATTERY_SERVICE = 0x180F
  private const val UUID_HID_PERIPHERAL = 0x1812
  private const val UUID_LE_AUDIO = 0x184E
  private const val UUID_SAMSUNG_SMARTTAG = 0xFD5A
  private const val UUID_GOOGLE_FMD = 0xFE2C
  private const val UUID_EDDYSTONE = 0xFEAA
  private const val UUID_TILE_TRACKER = 0xFEED
  private const val APPLE_FIND_MY_SUBTYPE: Byte = 0x12

  private val companyRegistry: Map<Int, String> =
    mapOf(
      COMPANY_APPLE to "Apple",
      COMPANY_MICROSOFT to "Microsoft",
      COMPANY_QUALCOMM to "Qualcomm",
      COMPANY_MEDIATEK to "MediaTek",
      COMPANY_HARMAN_JBL to "Harman / JBL",
      COMPANY_NORDIC to "Nordic Semiconductor",
      COMPANY_REALTEK to "Realtek",
      COMPANY_SAMSUNG to "Samsung",
      COMPANY_GARMIN to "Garmin",
      COMPANY_BOSE to "Bose",
      COMPANY_GOOGLE to "Google",
      COMPANY_SONY to "Sony",
      COMPANY_HUAMI_AMAZFIT to "Amazfit / Zepp",
      COMPANY_HUAWEI to "Huawei",
      COMPANY_ESPRESSIF to "Espressif IoT",
      COMPANY_XIAOMI to "Xiaomi",
      COMPANY_TILE to "Tile",
    )

  private val audioKeywords = listOf("buds", "pods", "head", "audio", "speaker", "jbl", "sony wh", "soundbar")
  private val wearableKeywords = listOf("watch", "band", "fit", "mi smart", "garmin", "amazfit")
  private val hidKeywords = listOf("mouse", "key", "gamepad", "controller")
  private val tvKeywords = listOf("tv", "bravia", "qled", "oled", "webos", "roku", "chromecast", "mi box")
  private val phoneTabletKeywords = listOf("iphone", "ipad", "galaxy", "pixel", "redmi", "poco", "xiaomi", "macbook", "laptop")

  /** Devuelve los permisos en tiempo de ejecución necesarios según la versión de Android. */
  fun requiredScanPermissions(sdkInt: Int = Build.VERSION.SDK_INT): Array<String> =
    if (sdkInt >= Build.VERSION_CODES.S) {
      arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
    } else {
      arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
    }

  /** Verifica si la app cuenta con el permiso necesario para escanear anuncios BLE. */
  fun hasBleScanPermission(context: Context): Boolean =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) ==
        PackageManager.PERMISSION_GRANTED
    } else {
      ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED
    }

  /** Indica si el equipo cuenta con radio Bluetooth Low Energy (BLE). */
  fun isBluetoothLeSupported(context: Context): Boolean =
    context.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)

  /** Indica si el adaptador Bluetooth del sistema está encendido actualmente. */
  fun isBluetoothAdapterEnabled(context: Context): Boolean =
    runCatching {
      val mgr = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
      mgr?.adapter?.isEnabled == true
    }.getOrDefault(false)

  /**
   * Inicia un escaneo BLE acotado y devuelve una función `stop()` garantizada para detenerlo.
   * Si falta permiso, hardware o el Bluetooth está apagado, invoca [onError] y devuelve `null`.
   */
  @SuppressLint("MissingPermission")
  fun startBoundedScan(
    context: Context,
    onDeviceFound: (BleDeviceItem) -> Unit,
    onError: (String) -> Unit,
  ): (() -> Unit)? {
    if (!isBluetoothLeSupported(context)) {
      onError("Este dispositivo no cuenta con hardware Bluetooth de bajo consumo (BLE).")
      return null
    }
    if (!hasBleScanPermission(context)) {
      onError("Concede el permiso de Bluetooth cercano para escanear dispositivos BLE.")
      return null
    }
    val mgr = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    val adapter = mgr?.adapter
    if (adapter == null || !adapter.isEnabled) {
      onError("Activa el Bluetooth del teléfono para usar el Radar BLE cercano.")
      return null
    }
    val scanner = adapter.bluetoothLeScanner
    if (scanner == null) {
      onError("El escáner BLE no está disponible en este momento.")
      return null
    }

    val canReadName =
      Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
        PackageManager.PERMISSION_GRANTED

    val callback =
      object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
          mapScanResult(result, canReadName)?.let(onDeviceFound)
        }

        override fun onBatchScanResults(results: MutableList<ScanResult>) {
          results.forEach { mapScanResult(it, canReadName)?.let(onDeviceFound) }
        }

        override fun onScanFailed(errorCode: Int) {
          onError("Android detuvo el escaneo BLE (código $errorCode). Intenta de nuevo en unos segundos.")
        }
      }

    val settings =
      ScanSettings.Builder()
        .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
        .build()

    val started = runCatching { scanner.startScan(null, settings, callback) }.isSuccess
    if (!started) {
      onError("No se pudo iniciar el escaneo BLE en este momento.")
      return null
    }

    return {
      runCatching { scanner.stopScan(callback) }
    }
  }

  @SuppressLint("MissingPermission")
  private fun mapScanResult(result: ScanResult, canReadDeviceName: Boolean): BleDeviceItem? {
    val device = result.device ?: return null
    val address = device.address?.takeIf { it.isNotBlank() } ?: return null
    val record = result.scanRecord
    val advertisedName = record?.deviceName?.trim().orEmpty()
    val systemName =
      if (canReadDeviceName) runCatching { device.name?.trim().orEmpty() }.getOrDefault("")
      else ""
    val rawName = advertisedName.ifBlank { systemName }

    val manufSparse = record?.manufacturerSpecificData
    var companyId: Int? = null
    var manufPayload: ByteArray? = null
    if (manufSparse != null && manufSparse.size() > 0) {
      companyId = manufSparse.keyAt(0)
      manufPayload = manufSparse.valueAt(0)
    }

    val uuid16s =
      record?.serviceUuids
        ?.mapNotNull { extractServiceUuid16(it.uuid.toString()) }
        ?.toSet()
        .orEmpty()

    val vendorName = companyId?.let { resolveCompanyName(it) }.orEmpty()
    val trackerHint = detectPossibleTrackerHint(companyId, manufPayload, uuid16s)
    val category = classifyDeviceKind(rawName, vendorName, uuid16s, trackerHint)
    val txPower =
      record?.txPowerLevel?.takeIf { it in -100..-20 }
        ?: if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
          result.txPower.takeIf { it != ScanResult.TX_POWER_NOT_PRESENT && it in -100..-20 }
        } else {
          null
        }
    val rssi = result.rssi.coerceIn(-120, 0)
    val distance = estimateDistanceMeters(rssi, txPower)
    val connectable =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) result.isConnectable else true

    return BleDeviceItem(
      address = address,
      displayName = rawName.ifBlank { if (vendorName.isNotBlank()) "Equipo $vendorName" else "Dispositivo BLE" },
      rssiDbm = rssi,
      estimatedDistanceMeters = distance,
      proximityLabel = classifyProximityLabel(rssi),
      vendorName = vendorName,
      deviceCategory = category,
      possibleTrackerHint = trackerHint,
      isConnectable = connectable,
      lastSeenMs = System.currentTimeMillis(),
    )
  }

  /** Estima la distancia aproximada en metros usando el modelo log-distancia de pérdida de señal. */
  fun estimateDistanceMeters(rssiDbm: Int, txPowerDbm: Int? = null): Float {
    val tx = txPowerDbm?.takeIf { it in -100..-20 } ?: DEFAULT_TX_POWER_DBM
    val clampedRssi = rssiDbm.coerceIn(-120, -10)
    val exponent = (tx - clampedRssi).toDouble() / (10.0 * PATH_LOSS_EXPONENT)
    val rawMeters = 10.0.pow(exponent).toFloat()
    return rawMeters.coerceIn(0.2f, 50f)
  }

  /** Traduce la potencia de señal BLE (dBm) a proximidad comprensible en español cotidiano. */
  fun classifyProximityLabel(rssiDbm: Int): String =
    when {
      rssiDbm >= -58 -> "Muy cerca (< 1.5 m)"
      rssiDbm >= -72 -> "Cerca (1.5–5 m)"
      rssiDbm >= -85 -> "Media distancia (5–12 m)"
      else -> "Lejos (> 12 m)"
    }

  /** Resuelve el nombre comercial del fabricante a partir del Company ID oficial de Bluetooth SIG. */
  fun resolveCompanyName(companyId: Int): String = companyRegistry[companyId and 0xFFFF].orEmpty()

  /** Extrae el identificador corto de 16 bits desde un UUID Bluetooth estándar (`0000XXXX-0000-1000-8000-00805F9B34FB`). */
  fun extractServiceUuid16(uuidString: String): Int? {
    val upper = uuidString.trim().uppercase(Locale.US)
    if (!upper.endsWith("-0000-1000-8000-00805F9B34FB") || upper.length < 8) return null
    val hex = upper.substring(4, 8)
    return hex.toIntOrNull(16)
  }

  /**
   * Heurística local 100 % offline para señalar balizas o posibles localizadores BLE cercanos
   * (AirTag / Find My, Samsung SmartTag, Tile o Google Find My Device).
   */
  fun detectPossibleTrackerHint(
    companyId: Int?,
    manufacturerPayload: ByteArray?,
    serviceUuid16s: Set<Int>,
  ): String? {
    val normalizedCompanyId = companyId?.and(0xFFFF)
    if (normalizedCompanyId == COMPANY_APPLE && manufacturerPayload != null && manufacturerPayload.isNotEmpty() &&
      manufacturerPayload[0] == APPLE_FIND_MY_SUBTYPE
    ) {
      return "Posible localizador Apple Find My / AirTag"
    }
    if (UUID_SAMSUNG_SMARTTAG in serviceUuid16s) {
      return "Posible localizador Samsung SmartTag"
    }
    if (normalizedCompanyId == COMPANY_TILE || UUID_TILE_TRACKER in serviceUuid16s) {
      return "Posible rastreador Tile"
    }
    if (UUID_GOOGLE_FMD in serviceUuid16s || UUID_EDDYSTONE in serviceUuid16s) {
      return "Baliza / red Encontrar mi dispositivo"
    }
    return null
  }

  /** Clasifica el tipo de dispositivo BLE en español cotidiano para lectura rápida. */
  fun classifyDeviceKind(
    name: String,
    vendorName: String,
    serviceUuid16s: Set<Int>,
    trackerHint: String?,
  ): String {
    if (trackerHint != null) return "Posible rastreador / baliza"
    val lower = name.lowercase(Locale.ROOT)
    return when {
      UUID_LE_AUDIO in serviceUuid16s || audioKeywords.any { lower.contains(it) } -> "Audio / Audífonos"
      UUID_AUDIO_HEART_RATE in serviceUuid16s || wearableKeywords.any { lower.contains(it) } -> "Reloj / Pulsera"
      UUID_HID_PERIPHERAL in serviceUuid16s || hidKeywords.any { lower.contains(it) } -> "Teclado / Mouse"
      tvKeywords.any { lower.contains(it) } -> "Smart TV / Multimedia"
      phoneTabletKeywords.any { lower.contains(it) } -> "Teléfono / Tablet / PC"
      UUID_BATTERY_SERVICE in serviceUuid16s -> "Accesorio con batería"
      vendorName.isNotBlank() -> "Equipo $vendorName"
      else -> "Dispositivo BLE"
    }
  }

  /**
   * Filtra los dispositivos BLE descubiertos por proximidad inmediata (< 3 m) y visibilidad de nombre.
   */
  fun filterDevices(
    devices: List<BleDeviceItem>,
    onlyVeryClose: Boolean,
    hideUnnamed: Boolean,
  ): List<BleDeviceItem> =
    devices.filter { item ->
      val passesDistance = !onlyVeryClose || item.estimatedDistanceMeters <= 3.2f || item.rssiDbm >= -68
      val passesName =
        !hideUnnamed ||
          item.possibleTrackerHint != null ||
          (!item.displayName.equals("Dispositivo BLE", ignoreCase = true) && !item.displayName.startsWith("Equipo "))
      passesDistance && passesName
    }

  /**
   * Fusiona anuncios repetidos por dirección MAC suavizando el RSSI y devuelve la lista
   * ordenada por proximidad (señal más fuerte primero) acotada a [maxDevices].
   */
  fun mergeAndSortDevices(
    existing: Map<String, BleDeviceItem>,
    incoming: BleDeviceItem,
    maxDevices: Int = MAX_TRACKED_DEVICES,
  ): List<BleDeviceItem> {
    val map = LinkedHashMap(existing)
    val prev = map[incoming.address]
    val merged =
      if (prev == null) {
        incoming
      } else {
        val smoothedRssi = ((prev.rssiDbm * 2) + incoming.rssiDbm) / 3
        val bestName =
          if (incoming.displayName.startsWith("Dispositivo BLE") && !prev.displayName.startsWith("Dispositivo BLE")) {
            prev.displayName
          } else {
            incoming.displayName
          }
        incoming.copy(
          displayName = bestName,
          rssiDbm = smoothedRssi,
          estimatedDistanceMeters = estimateDistanceMeters(smoothedRssi),
          proximityLabel = classifyProximityLabel(smoothedRssi),
          vendorName = incoming.vendorName.ifBlank { prev.vendorName },
          possibleTrackerHint = incoming.possibleTrackerHint ?: prev.possibleTrackerHint,
        )
      }
    map[incoming.address] = merged
    return map.values
      .sortedWith(compareByDescending<BleDeviceItem> { it.possibleTrackerHint != null }.thenByDescending { it.rssiDbm })
      .take(maxDevices.coerceAtLeast(1))
  }
}
