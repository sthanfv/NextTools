package com.nexttools.app.ui.components

import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.core.net.toUri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexttools.app.ui.theme.NextToolsSpacing
import com.nexttools.app.ui.theme.isNextToolsDarkTheme
import com.nexttools.app.ui.theme.nextToolsSurfaceColors
import java.util.Locale

/**
 * Paso visual individual de la guía para habilitar Acceso a datos de uso en configuración especial de Android.
 */
@Immutable
data class UsageAccessGuideStep(
  val number: Int,
  val title: String,
  val description: String,
  val routeHint: String,
)

/**
 * Generador puro (100 % JVM testeable) de pasos visuales según la capa del fabricante
 * (Xiaomi MIUI/HyperOS frente a Android estándar / Samsung / Pixel).
 */
object UsageAccessVisualGuideCatalog {

  fun isXiaomiFamily(manufacturer: String = Build.MANUFACTURER.orEmpty()): Boolean {
    val lower = manufacturer.lowercase(Locale.ROOT)
    return lower.contains("xiaomi") || lower.contains("redmi") || lower.contains("poco")
  }

  fun buildSteps(xiaomiMode: Boolean): List<UsageAccessGuideStep> =
    listOf(
      UsageAccessGuideStep(
        number = 1,
        title = "Abre la información de NextTools",
        description = "Si Android muestra el aviso de seguridad «Ajustes restringidos», abre primero la ficha de la app.",
        routeHint = "Ajustes → Aplicaciones → NextTools",
      ),
      UsageAccessGuideStep(
        number = 2,
        title = "Permite «Ajustes restringidos»",
        description =
          if (xiaomiMode) {
            "Baja hasta el final de la ficha de NextTools y enciende «Permitir ajustes restringidos» (confirma con tu PIN o huella)."
          } else {
            "Toca los 3 puntos (⋮) arriba a la derecha y selecciona «Permitir ajustes restringidos» (confirma con tu PIN o huella)."
          },
        routeHint =
          if (xiaomiMode) "Info de la app → Final de la pantalla → Permitir ajustes restringidos"
          else "Info de la app → ⋮ (arriba derecha) → Permitir ajustes restringidos",
      ),
      UsageAccessGuideStep(
        number = 3,
        title = "Activa «Acceso a datos de uso»",
        description = "Entra al acceso especial del sistema, busca NextTools en la lista y activa el interruptor.",
        routeHint = "Acceso especial a apps → Acceso a datos de uso → NextTools → Activar",
      ),
      UsageAccessGuideStep(
        number = 4,
        title = "Regresa y consulta tus datos",
        description = "Al volver aquí, toca el botón de consultar para ver el consumo real por aplicación (100 % local).",
        routeHint = "NextTools → Ver consumo / Actualizar",
      ),
    )
}

/**
 * Guía visual paso a paso para desbloquear «Ajustes restringidos» y habilitar «Acceso a datos de uso»
 * en la configuración especial de Android 13–17 (incl. Xiaomi MIUI/HyperOS, Poco, Redmi y Samsung).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UsageAccessRestrictedGuideCard(
  modifier: Modifier = Modifier,
  initialExpanded: Boolean = false,
  onOpenUsageAccessSettings: (() -> Unit)? = null,
) {
  val context = LocalContext.current
  var expanded by rememberSaveable { mutableStateOf(initialExpanded) }
  var xiaomiMode by rememberSaveable { mutableStateOf(UsageAccessVisualGuideCatalog.isXiaomiFamily()) }
  val steps = UsageAccessVisualGuideCatalog.buildSteps(xiaomiMode)

  val isDark = isNextToolsDarkTheme()
  val accent = MaterialTheme.colorScheme.secondary
  val cardTint = lerp(nextToolsSurfaceColors().cardSurfaceExpanded, accent, if (isDark) 0.12f else 0.08f)

  Surface(
    modifier = modifier.fillMaxWidth(),
    shape = MaterialTheme.shapes.small,
    color = cardTint,
    contentColor = MaterialTheme.colorScheme.onSurface,
    border = BorderStroke(1.dp, accent.copy(alpha = if (isDark) 0.36f else 0.24f)),
  ) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Icon(
          imageVector = NextToolsIcons.SecurityAudit,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(20.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "Guía visual: activar Acceso de Uso",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text = "Android 13–17 bloquea permisos especiales en apps fuera de Play Store hasta desbloquearlos 1 vez.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      if (expanded) {
        Spacer(modifier = Modifier.height(NextToolsSpacing.inlineGap))
        FlowRow(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(NextToolsSpacing.chipHorizontalGap),
          verticalArrangement = Arrangement.spacedBy(NextToolsSpacing.chipVerticalGap),
        ) {
          TactileFilterChip(
            selected = !xiaomiMode,
            onClick = { xiaomiMode = false },
            label = { Text("Android estándar / Samsung", maxLines = 1) },
          )
          TactileFilterChip(
            selected = xiaomiMode,
            onClick = { xiaomiMode = true },
            label = { Text("Xiaomi / Poco / Redmi", maxLines = 1) },
          )
        }

        Spacer(modifier = Modifier.height(NextToolsSpacing.inlineGap))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          steps.forEach { step -> VisualPermissionStepRow(step = step) }
        }

        Spacer(modifier = Modifier.height(NextToolsSpacing.controlGap))
        AdaptiveActionRow(
          primary = { mod ->
            TactileOutlinedButton(
              onClick = { openNextToolsAppInfo(context) },
              modifier = mod,
              contentPadding = CompactButtonPadding,
            ) {
              Icon(NextToolsIcons.PhoneDevice, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("1. Info de NextTools", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            }
          },
          secondary = { mod ->
            TactileButton(
              onClick = {
                if (onOpenUsageAccessSettings != null) onOpenUsageAccessSettings()
                else openUsageAccessFallback(context)
              },
              modifier = mod,
              contentPadding = CompactButtonPadding,
            ) {
              Icon(NextToolsIcons.OpenExternal, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("2. Acceso de Uso", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            }
          },
        )
      }

      Spacer(modifier = Modifier.height(4.dp))
      TactileTextButton(
        onClick = { expanded = !expanded },
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
      ) {
        Text(
          text = if (expanded) "Ocultar guía paso a paso" else "Ver guía visual en 4 pasos",
          style = MaterialTheme.typography.labelMedium,
        )
      }
    }
  }
}

@Composable
private fun VisualPermissionStepRow(step: UsageAccessGuideStep) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(10.dp),
    verticalAlignment = Alignment.Top,
  ) {
    Surface(
      modifier = Modifier.size(26.dp),
      shape = CircleShape,
      color = MaterialTheme.colorScheme.primary,
      contentColor = MaterialTheme.colorScheme.onPrimary,
    ) {
      Box(contentAlignment = Alignment.Center) {
        Text(
          text = step.number.toString(),
          style = MaterialTheme.typography.labelMedium,
          fontWeight = FontWeight.Bold,
        )
      }
    }
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = step.title,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface,
      )
      Text(
        text = step.description,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Spacer(modifier = Modifier.height(3.dp))
      Surface(
        shape = MaterialTheme.shapes.extraSmall,
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f),
        contentColor = MaterialTheme.colorScheme.onSurface,
      ) {
        Text(
          text = step.routeHint,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.primary,
          modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
      }
    }
  }
}

private fun openNextToolsAppInfo(context: Context) {
  runCatching {
    val intent =
      Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
        data = "package:${context.packageName}".toUri()
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
    context.startActivity(intent)
  }
}

private fun openUsageAccessFallback(context: Context) {
  runCatching {
    val intent =
      Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
    context.startActivity(intent)
  }
}
