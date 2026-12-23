package com.nexttools.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexttools.app.domain.insights.HumanFriendlyLabels
import com.nexttools.app.domain.model.HardwareSnapshot
import com.nexttools.app.domain.model.NetworkSnapshot
import com.nexttools.app.ui.theme.isNextToolsDarkTheme
import com.nexttools.app.ui.theme.nextToolsSemanticColors
import com.nexttools.app.ui.theme.nextToolsSurfaceColors
import java.util.Locale

/** Nivel semántico del chequeo rápido en 1 vistazo. */
enum class QuickCheckStatus {
  OPTIMO,
  REVISAR,
  ALERTA,
}

/** Pilar individual evaluado dentro del chequeo rápido (Batería, Espacio o Conexión). */
@Immutable
data class QuickCheckPillar(
  val id: String,
  val label: String,
  val value: String,
  val hint: String,
  val status: QuickCheckStatus,
)

/** Resumen consolidado del chequeo rápido de 3 pilares en 1 toque. */
@Immutable
data class QuickCheckSummary(
  val headline: String,
  val subtitle: String,
  val overallStatus: QuickCheckStatus,
  val pillars: List<QuickCheckPillar>,
  val primaryActionId: String,
  val primaryActionLabel: String,
)

/**
 * Política pura JVM para evaluar de golpe Batería, Espacio y Conexión Wi-Fi/Móvil
 * y recomendar la acción más útil en 1 toque en español cotidiano.
 */
object QuickHealthCheckPolicy {
  const val PILLAR_BATTERY = "battery"
  const val PILLAR_STORAGE = "storage"
  const val PILLAR_NETWORK = "network"
  const val ACTION_SECURITY = "security"
  const val ACTION_SAVE = "save"

  private const val BYTES_PER_GB = 1024L * 1024L * 1024L

  /** Calcula el estado conjunto de batería, espacio y red sin efectos secundarios. */
  fun evaluate(
    hardware: HardwareSnapshot,
    network: NetworkSnapshot,
    securityFindingsCount: Int = 0,
  ): QuickCheckSummary {
    val batteryPillar = evaluateBattery(hardware)
    val storagePillar = evaluateStorage(hardware)
    val networkPillar = evaluateNetwork(network)
    val pillars = listOf(batteryPillar, storagePillar, networkPillar)

    val worstPillarStatus =
      when {
        pillars.any { it.status == QuickCheckStatus.ALERTA } -> QuickCheckStatus.ALERTA
        pillars.any { it.status == QuickCheckStatus.REVISAR } || securityFindingsCount > 0 -> QuickCheckStatus.REVISAR
        else -> QuickCheckStatus.OPTIMO
      }

    val issuesCount = pillars.count { it.status != QuickCheckStatus.OPTIMO } + if (securityFindingsCount > 0) 1 else 0
    val urgentPillar =
      pillars.firstOrNull { it.status == QuickCheckStatus.ALERTA }
        ?: pillars.firstOrNull { it.status == QuickCheckStatus.REVISAR }

    val (actionId, actionLabel) =
      when {
        urgentPillar?.id == PILLAR_STORAGE -> PILLAR_STORAGE to "Liberar espacio ahora"
        urgentPillar?.id == PILLAR_BATTERY -> PILLAR_BATTERY to "Revisar batería y consumo"
        urgentPillar?.id == PILLAR_NETWORK -> PILLAR_NETWORK to "Revisar conexión y Wi-Fi"
        securityFindingsCount > 0 -> ACTION_SECURITY to "Revisar alertas de seguridad"
        else -> ACTION_SAVE to "Guardar chequeo rápido"
      }

    val headline =
      when (worstPillarStatus) {
        QuickCheckStatus.OPTIMO -> "Chequeo rápido: todo en orden"
        QuickCheckStatus.REVISAR ->
          if (issuesCount == 1) "Chequeo rápido: 1 punto por revisar"
          else "Chequeo rápido: $issuesCount puntos por revisar"
        QuickCheckStatus.ALERTA ->
          "Chequeo rápido: atención en ${urgentPillar?.label?.lowercase(Locale.ROOT) ?: "tu equipo"}"
      }
    val subtitle =
      when (worstPillarStatus) {
        QuickCheckStatus.OPTIMO -> "Batería, espacio y conexión funcionan con normalidad."
        QuickCheckStatus.REVISAR -> "Toca cualquier bloque para ir directo a la solución."
        QuickCheckStatus.ALERTA -> "Conviene atender el bloque resaltado para evitar lentitud o cortes."
      }

    return QuickCheckSummary(
      headline = headline,
      subtitle = subtitle,
      overallStatus = worstPillarStatus,
      pillars = pillars,
      primaryActionId = actionId,
      primaryActionLabel = actionLabel,
    )
  }

  private fun evaluateBattery(hw: HardwareSnapshot): QuickCheckPillar {
    val pct = hw.batteryPercent.coerceIn(0, 100)
    val temp = hw.batteryTempCelsius
    val status =
      when {
        temp >= 41f || (pct in 1..15 && !hw.batteryCharging) -> QuickCheckStatus.ALERTA
        temp >= 38f || (pct in 1..25 && !hw.batteryCharging) -> QuickCheckStatus.REVISAR
        else -> QuickCheckStatus.OPTIMO
      }
    val hint =
      when {
        temp >= 38f -> String.format(Locale.getDefault(), "%.1f °C alta", temp)
        hw.batteryCharging -> "Cargando"
        pct in 1..20 -> "Carga baja"
        else -> "Estable"
      }
    return QuickCheckPillar(
      id = PILLAR_BATTERY,
      label = "Batería",
      value = if (pct > 0) "$pct%" else "—",
      hint = hint,
      status = status,
    )
  }

  private fun evaluateStorage(hw: HardwareSnapshot): QuickCheckPillar {
    val hasTotals = hw.internalTotalBytes > 0L
    val freeGb = hw.internalFreeBytes.toFloat() / BYTES_PER_GB.toFloat()
    val usedPct = hw.internalUsagePercent
    val status =
      when {
        usedPct >= 90f || (hasTotals && hw.internalFreeBytes < 2L * BYTES_PER_GB) -> QuickCheckStatus.ALERTA
        usedPct >= 80f || (hasTotals && hw.internalFreeBytes < 5L * BYTES_PER_GB) -> QuickCheckStatus.REVISAR
        else -> QuickCheckStatus.OPTIMO
      }
    val valueText = if (hasTotals) formatBytesReadable(hw.internalFreeBytes) else "—"
    val hint =
      when (status) {
        QuickCheckStatus.ALERTA -> "Muy lleno"
        QuickCheckStatus.REVISAR -> "Conviene limpiar"
        QuickCheckStatus.OPTIMO -> if (hasTotals && freeGb >= 1f) "Espacio libre" else "Normal"
      }
    return QuickCheckPillar(
      id = PILLAR_STORAGE,
      label = "Espacio",
      value = valueText,
      hint = hint,
      status = status,
    )
  }

  private fun evaluateNetwork(net: NetworkSnapshot): QuickCheckPillar {
    if (!net.isConnected) {
      return QuickCheckPillar(PILLAR_NETWORK, "Red", "Sin red", "Revisa tu señal", QuickCheckStatus.REVISAR)
    }
    if (net.wifiFrequencyMhz > 0) {
      val signalLabel = HumanFriendlyLabels.describeWifiSignal(net.wifiRssiDbm)
      val rtt = net.routerLatencyMs
      val mbps = net.measuredDownloadMbps?.takeIf { it > 0f }
      val band =
        when {
          net.wifiFrequencyMhz >= 5925 -> "6 GHz"
          net.wifiFrequencyMhz >= 4900 -> "5 GHz"
          else -> "2.4 GHz"
        }
      val status =
        when {
          (net.wifiRssiDbm != 0 && net.wifiRssiDbm <= -80) || (rtt != null && rtt >= 80L) -> QuickCheckStatus.ALERTA
          (net.wifiRssiDbm != 0 && net.wifiRssiDbm <= -72) || (rtt != null && rtt >= 35L) -> QuickCheckStatus.REVISAR
          else -> QuickCheckStatus.OPTIMO
        }
      val valueText =
        when {
          mbps != null -> String.format(Locale.getDefault(), "%.1f MB/s", mbps / 8f)
          rtt != null -> "$rtt ms"
          else -> signalLabel
        }
      val hintText =
        when {
          mbps != null && rtt != null -> String.format(Locale.getDefault(), "%.0f Mbps • %d ms", mbps, rtt)
          mbps != null -> String.format(Locale.getDefault(), "%.0f Mbps reales", mbps)
          rtt != null -> "Router • $signalLabel"
          else -> "Wi-Fi $band"
        }
      return QuickCheckPillar(PILLAR_NETWORK, "Wi-Fi $band", valueText, hintText, status)
    }
    val gen = HumanFriendlyLabels.describeCellularGeneration(net.mobileGeneration.ifBlank { net.transportType })
    val mobileMb = net.measuredDownloadMbps?.takeIf { it > 0f }
    val mobileValue = mobileMb?.let { String.format(Locale.getDefault(), "%.1f MB/s", it / 8f) } ?: gen
    val mobileHint = mobileMb?.let { String.format(Locale.getDefault(), "%.0f Mbps reales", it) } ?: net.mobileCarrier.ifBlank { "Activa" }
    return QuickCheckPillar(PILLAR_NETWORK, "Red móvil", mobileValue, mobileHint, QuickCheckStatus.OPTIMO)
  }
}

/**
 * Tarjeta de «Chequeo Rápido en 1 toque» en Mi Equipo → Salud: resume Batería, Espacio y Wi-Fi
 * con pilares tocables que llevan directo a su solución.
 */
@Composable
fun QuickDeviceCheckCard(
  hardware: HardwareSnapshot,
  network: NetworkSnapshot,
  securityFindingsCount: Int,
  onOpenBattery: () -> Unit,
  onOpenStorage: () -> Unit,
  onOpenNetwork: () -> Unit,
  onOpenSecurity: () -> Unit,
  onSaveQuickCheck: () -> Unit,
  modifier: Modifier = Modifier,
  embeddedInGroup: Boolean = false,
) {
  val summary = remember(hardware, network, securityFindingsCount) {
    QuickHealthCheckPolicy.evaluate(hardware, network, securityFindingsCount)
  }
  val body: @Composable () -> Unit = {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      summary.pillars.forEach { pillar ->
        val pillarClick =
          when (pillar.id) {
            QuickHealthCheckPolicy.PILLAR_BATTERY -> onOpenBattery
            QuickHealthCheckPolicy.PILLAR_STORAGE -> onOpenStorage
            else -> onOpenNetwork
          }
        QuickCheckPillarTile(pillar = pillar, onClick = pillarClick, modifier = Modifier.weight(1f))
      }
    }
    Spacer(modifier = Modifier.height(10.dp))
    val primaryClick =
      when (summary.primaryActionId) {
        QuickHealthCheckPolicy.PILLAR_BATTERY -> onOpenBattery
        QuickHealthCheckPolicy.PILLAR_STORAGE -> onOpenStorage
        QuickHealthCheckPolicy.PILLAR_NETWORK -> onOpenNetwork
        QuickHealthCheckPolicy.ACTION_SECURITY -> onOpenSecurity
        else -> onSaveQuickCheck
      }
    TactileFilledTonalButton(onClick = primaryClick, modifier = Modifier.fillMaxWidth(), contentPadding = CompactButtonPadding) {
      Icon(
        imageVector = if (summary.overallStatus == QuickCheckStatus.OPTIMO) NextToolsIcons.Verified else NextToolsIcons.Warning,
        contentDescription = null,
        modifier = Modifier.size(18.dp),
      )
      Spacer(modifier = Modifier.size(8.dp))
      Text(summary.primaryActionLabel, style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
    }
  }
  if (embeddedInGroup) {
    Column(modifier = modifier.fillMaxWidth()) { body() }
  } else {
    GlassCard(title = summary.headline, subtitle = summary.subtitle, modifier = modifier) { body() }
  }
}

@Composable
private fun QuickCheckPillarTile(
  pillar: QuickCheckPillar,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val view = LocalView.current
  val isDark = isNextToolsDarkTheme()
  val interaction = remember { MutableInteractionSource() }
  val (containerColor, headerColor) = resolveQuickCheckColors(pillar.status)
  val icon: ImageVector =
    when (pillar.id) {
      QuickHealthCheckPolicy.PILLAR_BATTERY -> NextToolsIcons.Battery
      QuickHealthCheckPolicy.PILLAR_STORAGE -> NextToolsIcons.Cleaner
      else -> NextToolsIcons.NetworkRadar
    }

  val statusLabel =
    when (pillar.status) {
      QuickCheckStatus.OPTIMO -> "Óptimo"
      QuickCheckStatus.REVISAR -> "Por revisar"
      QuickCheckStatus.ALERTA -> "Atención"
    }

  Surface(
    shape = MaterialTheme.shapes.medium,
    color = containerColor,
    contentColor = MaterialTheme.colorScheme.onSurface,
    border = BorderStroke(1.25.dp, headerColor.copy(alpha = if (isDark) 0.58f else 0.36f)),
    modifier =
      modifier
        .tactilePressScale(interaction, pressedScale = 0.97f)
        .clip(MaterialTheme.shapes.medium)
        .semantics(mergeDescendants = true) { stateDescription = statusLabel }
        .clickable(interactionSource = interaction, indication = ripple(color = headerColor), role = Role.Button) {
          view.performTactileFeedback(TactileFeedbackType.CLICK)
          onClick()
        },
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 10.dp),
      verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        Icon(imageVector = icon, contentDescription = null, tint = headerColor, modifier = Modifier.size(14.dp))
        Text(
          text = pillar.label,
          style = MaterialTheme.typography.labelSmall,
          fontWeight = FontWeight.SemiBold,
          color = headerColor,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      Text(
        text = pillar.value,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        text = pillar.hint,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun resolveQuickCheckColors(status: QuickCheckStatus): Pair<Color, Color> {
  val isDark = isNextToolsDarkTheme()
  val semantic = nextToolsSemanticColors()
  val accent =
    when (status) {
      QuickCheckStatus.OPTIMO -> semantic.success
      QuickCheckStatus.REVISAR -> semantic.warning
      QuickCheckStatus.ALERTA -> MaterialTheme.colorScheme.error
    }
  val container = lerp(nextToolsSurfaceColors().cardSurfaceExpanded, accent, if (isDark) 0.22f else 0.11f)
  val headerColor = if (isDark) lerp(accent, Color.White, 0.18f) else lerp(accent, MaterialTheme.colorScheme.onSurface, 0.18f)
  return container to headerColor
}

/**
 * Tarjeta resumida de Salud de Batería con acceso directo al Monitor Dedicado de Energía y CPU.
 */
@Composable
fun BatteryHealthSummaryCard(
  snapshot: HardwareSnapshot,
  onOpenPowerMonitor: () -> Unit = {},
  embeddedInGroup: Boolean = false,
) {
  val body: @Composable () -> Unit = {
    val capacityValue =
      when {
        snapshot.batteryEstimatedFullMah > 0 &&
          snapshot.batteryDesignCapacityMah > 0 &&
          snapshot.batteryEstimatedFullMah != snapshot.batteryDesignCapacityMah -> {
          val healthPct =
            ((snapshot.batteryEstimatedFullMah.toFloat() / snapshot.batteryDesignCapacityMah.toFloat()) * 100f)
              .toInt()
              .coerceIn(50, 105)
          val healthLabel = HumanFriendlyLabels.describeBatteryHealthVerdict(healthPct)
          "~${snapshot.batteryEstimatedFullMah} / ${snapshot.batteryDesignCapacityMah} mAh • $healthLabel"
        }
        snapshot.batteryDesignCapacityMah > 0 -> "${snapshot.batteryDesignCapacityMah} mAh (capacidad de fábrica)"
        snapshot.batteryEstimatedFullMah > 0 -> "~${snapshot.batteryEstimatedFullMah} mAh estimados"
        else -> "No disponible en este modelo"
      }
    MetricKeyValueRow("Capacidad", capacityValue)
    val healthAndCycles = snapshot.batteryCycleCount?.let { "${snapshot.batteryHealth} • $it ciclos" } ?: snapshot.batteryHealth
    MetricKeyValueRow("Estado físico", healthAndCycles)
    val locale = LocalLocale.current.platformLocale
    val electricalInfo = buildString {
      snapshot.batteryRatePercentPerHour?.let { append(String.format(locale, "%+.1f %%/h • ", it)) }
      append(String.format(locale, "%.2f V", snapshot.batteryVoltageMv / 1000f))
    }
    MetricKeyValueRow("Ritmo de carga", electricalInfo)
    if (!embeddedInGroup) {
      Spacer(modifier = Modifier.height(12.dp))
      TactileFilledTonalButton(onClick = onOpenPowerMonitor, modifier = Modifier.fillMaxWidth(), contentPadding = CompactButtonPadding) {
        Text("Monitor de Energía y Procesador", style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
    }
  }
  if (embeddedInGroup) {
    Column(modifier = Modifier.fillMaxWidth()) { body() }
  } else {
    GlassCard(title = "Salud de Batería") { body() }
  }
}
