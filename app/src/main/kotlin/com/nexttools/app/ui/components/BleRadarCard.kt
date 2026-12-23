package com.nexttools.app.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nexttools.app.data.network.BleDeviceItem
import com.nexttools.app.data.network.BleRadarEngine
import com.nexttools.app.ui.theme.NextToolsSpacing
import com.nexttools.app.ui.theme.nextToolsSemanticColors
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.delay

/**
 * Tarjeta interactiva de Radar Bluetooth BLE Cercano (100 % offline, escaneo acotado a 8 s):
 * descubre accesorios, relojes, audífonos y posibles balizas/rastreadores cercanos con estimación
 * de proximidad en metros y liberación automática del escáner en `ON_STOP` / `onDispose`.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BleRadarCard(
  onNotify: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val locale = LocalLocale.current.platformLocale
  val view = LocalView.current
  val lifecycleOwner = LocalLifecycleOwner.current

  var isScanning by remember { mutableStateOf(false) }
  var bleDevices by remember { mutableStateOf<List<BleDeviceItem>>(emptyList()) }
  var onlyVeryClose by remember { mutableStateOf(false) }
  var hideUnnamed by remember { mutableStateOf(false) }
  var statusNote by remember { mutableStateOf("Escanea accesorios y balizas Bluetooth cercanas (8 s, sin gastar batería en fondo).") }
  var stopHandle by remember { mutableStateOf<(() -> Unit)?>(null) }
  var btEnabled by remember { mutableStateOf(BleRadarEngine.isBluetoothAdapterEnabled(context)) }
  val bleSupported = remember(context) { BleRadarEngine.isBluetoothLeSupported(context) }
  val visibleDevices =
    remember(bleDevices, onlyVeryClose, hideUnnamed) {
      BleRadarEngine.filterDevices(bleDevices, onlyVeryClose = onlyVeryClose, hideUnnamed = hideUnnamed)
    }

  val stopActiveScan: () -> Unit = remember {
    {
      stopHandle?.invoke()
      stopHandle = null
      isScanning = false
    }
  }

  val beginScan: () -> Unit = remember(context) {
    {
      btEnabled = BleRadarEngine.isBluetoothAdapterEnabled(context)
      if (!btEnabled) {
        statusNote = "Activa el Bluetooth del teléfono para escanear dispositivos cercanos."
        onNotify(statusNote)
      } else {
        stopActiveScan()
        val mainExecutor = ContextCompat.getMainExecutor(context)
        val sessionAlive = AtomicBoolean(true)
        val errorHandled = AtomicBoolean(false)
        val seenMap = LinkedHashMap<String, BleDeviceItem>()
        bleDevices = emptyList()
        val handle =
          BleRadarEngine.startBoundedScan(
            context = context,
            onDeviceFound = { item ->
              if (!sessionAlive.get()) return@startBoundedScan
              mainExecutor.execute {
                if (!sessionAlive.get()) return@execute
                val updated = BleRadarEngine.mergeAndSortDevices(seenMap, item)
                seenMap.clear()
                updated.forEach { seenMap[it.address] = it }
                bleDevices = updated
              }
            },
            onError = { err ->
              if (errorHandled.compareAndSet(false, true)) {
                sessionAlive.set(false)
                mainExecutor.execute {
                  statusNote = err
                  stopActiveScan()
                  onNotify(err)
                }
              }
            },
          )
        if (handle != null) {
          stopHandle = {
            sessionAlive.set(false)
            errorHandled.set(true)
            handle()
          }
          isScanning = true
          statusNote = "Buscando dispositivos Bluetooth BLE cercanos..."
        } else {
          sessionAlive.set(false)
          if (errorHandled.compareAndSet(false, true)) {
            statusNote = "No se pudo iniciar el radar Bluetooth BLE."
            onNotify(statusNote)
          }
        }
      }
    }
  }

  val blePermissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
      if (results.values.any { it } || BleRadarEngine.hasBleScanPermission(context)) {
        beginScan()
      } else {
        statusNote = "Permiso de Bluetooth cercano denegado: no se puede iniciar el radar BLE."
        onNotify(statusNote)
      }
    }

  LaunchedEffect(isScanning) {
    if (isScanning) {
      delay(BleRadarEngine.MAX_SCAN_DURATION_MS)
      stopActiveScan()
      statusNote =
        if (bleDevices.isEmpty()) "No se detectaron anuncios Bluetooth BLE cerca en 8 segundos."
        else {
          val trackers = bleDevices.count { it.possibleTrackerHint != null }
          if (trackers > 0) "${bleDevices.size} equipos cercanos ($trackers posible(s) baliza/rastreador)."
          else "${bleDevices.size} dispositivos Bluetooth cercanos ordenados por proximidad."
        }
    }
  }

  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      when (event) {
        Lifecycle.Event.ON_RESUME -> btEnabled = BleRadarEngine.isBluetoothAdapterEnabled(context)
        Lifecycle.Event.ON_STOP -> if (isScanning) stopActiveScan()
        else -> Unit
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      stopActiveScan()
    }
  }

  GlassCard(
    title = "Radar Bluetooth Cercano (BLE)",
    subtitle = "Detecta audífonos, relojes y posibles rastreadores cerca de ti (100 % local)",
    modifier = modifier,
  ) {
    Text(
      text = statusNote,
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    if (isScanning) {
      Spacer(modifier = Modifier.height(10.dp))
      LinearProgressIndicator(
        modifier = Modifier.fillMaxWidth().height(8.dp),
        strokeCap = StrokeCap.Round,
      )
      Spacer(modifier = Modifier.height(10.dp))
      TactileOutlinedButton(
        onClick = {
          stopActiveScan()
          statusNote = "Escaneo BLE detenido (${bleDevices.size} detectados)."
        },
        modifier = Modifier.fillMaxWidth(),
        contentPadding = CompactButtonPadding,
      ) {
        Text("Detener radar BLE", style = MaterialTheme.typography.labelLarge, maxLines = 1)
      }
    } else {
      Spacer(modifier = Modifier.height(10.dp))
      if (!btEnabled && bleSupported) {
        AdaptiveActionRow(
          primary = { mod ->
            TactileFilledTonalButton(
              onClick = {
                runCatching {
                  context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }.onFailure {
                  onNotify("No se pudieron abrir los ajustes de Bluetooth en este dispositivo.")
                }
              },
              modifier = mod,
              contentPadding = CompactButtonPadding,
            ) {
              Text("Abrir Bluetooth", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            }
          },
          secondary = { mod ->
            TactileOutlinedButton(
              onClick = {
                if (BleRadarEngine.hasBleScanPermission(context)) beginScan()
                else blePermissionLauncher.launch(BleRadarEngine.requiredScanPermissions())
              },
              modifier = mod,
              contentPadding = CompactButtonPadding,
            ) {
              Text("Reintentar", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            }
          },
        )
      } else {
        TactileFilledTonalButton(
          onClick = {
            if (BleRadarEngine.hasBleScanPermission(context)) beginScan()
            else blePermissionLauncher.launch(BleRadarEngine.requiredScanPermissions())
          },
          enabled = bleSupported,
          modifier = Modifier.fillMaxWidth(),
          contentPadding = CompactButtonPadding,
        ) {
          Text(
            text = if (bleDevices.isEmpty()) "Escanear Bluetooth cercano (8 s)" else "Volver a escanear BLE",
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }

    if (bleDevices.isNotEmpty()) {
      Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))
      FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(NextToolsSpacing.chipHorizontalGap),
        verticalArrangement = Arrangement.spacedBy(NextToolsSpacing.chipVerticalGap),
      ) {
        TactileFilterChip(
          selected = onlyVeryClose,
          onClick = { onlyVeryClose = !onlyVeryClose },
          label = { Text("Solo cerca (< 3 m)", maxLines = 1, softWrap = false) },
        )
        TactileFilterChip(
          selected = hideUnnamed,
          onClick = { hideUnnamed = !hideUnnamed },
          label = { Text("Con nombre", maxLines = 1, softWrap = false) },
        )
      }
      Spacer(modifier = Modifier.height(6.dp))
      Text(
        text = "Muchos celulares y TVs rotan su código Bluetooth por privacidad y aparecen como «Dispositivo BLE».",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Spacer(modifier = Modifier.height(8.dp))
      if (visibleDevices.isEmpty()) {
        Text(
          text = "Ningún equipo cumple el filtro actual. Desactiva un filtro para ver los ${bleDevices.size} detectados.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      visibleDevices.take(15).forEachIndexed { idx, device ->
        if (idx > 0) {
          HorizontalDivider(
            modifier = Modifier.padding(vertical = 8.dp),
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
          )
        }
        BleDeviceRow(
          device = device,
          onCopy = {
            view.performTactileFeedback(TactileFeedbackType.CLICK)
            val summary =
              "${device.displayName} (${device.deviceCategory}) | MAC: ${device.address} | " +
                "${device.rssiDbm} dBm (~${String.format(locale, "%.1f m", device.estimatedDistanceMeters)})"
            runCatching {
              val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
              cb.setPrimaryClip(ClipData.newPlainText("Dispositivo BLE", summary))
              onNotify("Ficha BLE copiada: ${device.displayName}")
            }.onFailure {
              onNotify("No se pudo copiar la ficha BLE al portapapeles.")
            }
          },
        )
      }
    }
  }
}

@Composable
private fun BleDeviceRow(
  device: BleDeviceItem,
  onCopy: () -> Unit,
) {
  val semantic = nextToolsSemanticColors()
  val isTracker = device.possibleTrackerHint != null
  val badgeColor = if (isTracker) semantic.warning else MaterialTheme.colorScheme.primary
  Column(
    modifier =
      Modifier
        .fillMaxWidth()
        .clip(MaterialTheme.shapes.small)
        .clickable(onClick = onCopy)
        .padding(horizontal = 8.dp, vertical = 6.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = device.displayName,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurface,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f).padding(end = 8.dp),
      )
      Surface(
        shape = CircleShape,
        color = badgeColor.copy(alpha = 0.14f),
        contentColor = badgeColor,
      ) {
        val locale = LocalLocale.current.platformLocale
        Text(
          text = String.format(locale, "~%.1f m", device.estimatedDistanceMeters),
          style = MaterialTheme.typography.labelMedium,
          color = badgeColor,
          fontWeight = FontWeight.SemiBold,
          modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
      }
    }
    Spacer(modifier = Modifier.height(2.dp))
    Text(
      text = "${device.deviceCategory} • ${device.proximityLabel} (${device.rssiDbm} dBm)",
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      maxLines = 2,
      overflow = TextOverflow.Ellipsis,
    )
    Text(
      text =
        buildString {
          append(device.address)
          if (device.vendorName.isNotBlank()) append(" • ${device.vendorName}")
        },
      style = MaterialTheme.typography.labelSmall,
      fontFamily = FontFamily.Monospace,
      color = semantic.success,
      maxLines = 2,
      overflow = TextOverflow.Ellipsis,
    )
    device.possibleTrackerHint?.let { hint ->
      Spacer(modifier = Modifier.height(3.dp))
      Text(
        text = "Aviso: $hint (verifica si te pertenece)",
        style = MaterialTheme.typography.labelSmall,
        color = semantic.warning,
        fontWeight = FontWeight.SemiBold,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}
