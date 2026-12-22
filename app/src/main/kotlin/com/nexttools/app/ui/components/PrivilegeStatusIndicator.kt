package com.nexttools.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nexttools.app.domain.model.ActivePrivilegeTier
import com.nexttools.app.domain.model.GovernanceTier
import com.nexttools.app.domain.model.PrivilegeBridgeState
import com.nexttools.app.ui.theme.LightSemanticColors
import com.nexttools.app.ui.theme.LocalSystemAnimatorsEnabled
import com.nexttools.app.ui.theme.NextToolsMotion
import com.nexttools.app.ui.theme.NextToolsPrivilegeMotion
import com.nexttools.app.ui.theme.NextToolsSemanticColors
import com.nexttools.app.ui.theme.nextToolsSemanticColors

/**
 * Estado visual semántico para los privilegios avanzados (Shizuku Nivel 2 y Root Nivel 3).
 */
enum class PrivilegeVisualStatus {
  ROOT_ACTIVE,
  SHIZUKU_ACTIVE,
  SHIZUKU_READY_TO_AUTHORIZE,
  SHIZUKU_INSTALLED_STOPPED,
  STANDARD_NORMAL,
}

/**
 * Especificación pura e inmutable (100 % verificable en JVM) para representar la barra superior
 * y la tarjeta de privilegios con colores, textos y etiquetas coherentes en español.
 */
data class PrivilegeVisualSpec(
  val status: PrivilegeVisualStatus,
  val showInTopBar: Boolean,
  val topBarShortLabel: String,
  val topBarDetail: String,
  val bannerTitle: String,
  val bannerDetail: String,
  val badgeTag: String,
  val actionLabel: String? = null,
)

/**
 * Política pura que traduce [PrivilegeBridgeState] a mensajes y estados visuales claros.
 */
object PrivilegeVisualPolicy {

  val COLOR_ROOT_VIOLET = LightSemanticColors.accentViolet
  val COLOR_SHIZUKU_EMERALD = LightSemanticColors.success
  val COLOR_SHIZUKU_READY_BLUE = LightSemanticColors.info
  val COLOR_SHIZUKU_STOPPED_AMBER = LightSemanticColors.warning

  fun resolve(state: PrivilegeBridgeState): PrivilegeVisualSpec =
    when {
      state.activeTier == ActivePrivilegeTier.LEVEL_3_ROOT ->
        PrivilegeVisualSpec(
          status = PrivilegeVisualStatus.ROOT_ACTIVE,
          showInTopBar = true,
          topBarShortLabel = "Acceso Root activo",
          topBarDetail = "Diagnóstico profundo, control de apps y ajustes de energía listos",
          bannerTitle = "Acceso Root activo",
          bannerDetail = "Límite de carga, ritmo del procesador, limpieza profunda y diagnóstico completo listos.",
          badgeTag = "Root",
        )
      state.activeTier == ActivePrivilegeTier.LEVEL_2_SHIZUKU ->
        PrivilegeVisualSpec(
          status = PrivilegeVisualStatus.SHIZUKU_ACTIVE,
          showInTopBar = true,
          topBarShortLabel = "Shizuku activo",
          topBarDetail = "Limpieza profunda, pausa de apps y desgaste real listos",
          bannerTitle = "Acceso avanzado activo (Shizuku)",
          bannerDetail = "Limpieza de temporales, pausa de apps y desgaste real de batería listos sin Root.",
          badgeTag = if (state.shizukuUid == 0) "Shizuku + Root" else "Shizuku",
        )
      state.shizukuBinderAlive && !state.shizukuPermissionGranted ->
        PrivilegeVisualSpec(
          status = PrivilegeVisualStatus.SHIZUKU_READY_TO_AUTHORIZE,
          showInTopBar = true,
          topBarShortLabel = "Shizuku listo • Autorizar",
          topBarDetail = "Toca para activar las funciones avanzadas sin Root",
          bannerTitle = "Shizuku encendido y listo para conectar",
          bannerDetail = "El servicio está activo. Concede el permiso a NextTools para desbloquear funciones extra.",
          badgeTag = "Listo",
          actionLabel = "Autorizar",
        )
      state.shizukuInstalled ->
        PrivilegeVisualSpec(
          status = PrivilegeVisualStatus.SHIZUKU_INSTALLED_STOPPED,
          showInTopBar = true,
          topBarShortLabel = "Shizuku apagado",
          topBarDetail = "Ábrelo e inicia el servicio para activar funciones extra",
          bannerTitle = "Shizuku instalado pero apagado",
          bannerDetail = "NextTools detectó Shizuku en tu teléfono. Enciende el servicio para activar funciones extra.",
          badgeTag = "Apagado",
          actionLabel = "Ver guía",
        )
      else -> {
        val detail =
          if (state.rootBuildEnabled) "Herramientas básicas listas. Si tienes Magisk o Root puedes pedir acceso aquí, o usar Shizuku."
          else "Herramientas básicas listas. Instala Shizuku si quieres funciones adicionales."
        PrivilegeVisualSpec(
          status = PrivilegeVisualStatus.STANDARD_NORMAL,
          showInTopBar = false,
          topBarShortLabel = "Modo básico",
          topBarDetail = "Herramientas estándar sin permisos adicionales",
          bannerTitle = "Modo básico activo",
          bannerDetail = detail,
          badgeTag = "Básico",
        )
      }
    }

  /** Mensaje breve para Snackbar cuando el usuario pulsa la franja superior de privilegios. */
  fun resolveTopStripFeedback(state: PrivilegeBridgeState): String =
    when (resolve(state).status) {
      PrivilegeVisualStatus.ROOT_ACTIVE ->
        "Acceso Root activo: diagnóstico profundo y ajustes avanzados de energía están disponibles."
      PrivilegeVisualStatus.SHIZUKU_ACTIVE ->
        "Shizuku activo: limpieza profunda de caché, gestión de apps y desgaste real listos."
      PrivilegeVisualStatus.SHIZUKU_READY_TO_AUTHORIZE ->
        "Solicitando permiso a Shizuku para activar las funciones avanzadas..."
      PrivilegeVisualStatus.SHIZUKU_INSTALLED_STOPPED ->
        "Shizuku está instalado pero apagado. Ábrelo e inicia el servicio para activar funciones extra."
      PrivilegeVisualStatus.STANDARD_NORMAL ->
        "Modo básico activo. Puedes activar Root o Shizuku desde el Centro de permisos."
    }

  /** Devuelve el color de acento semántico según el nivel visual actual y el tema activo. */
  fun accentColorFor(
    status: PrivilegeVisualStatus,
    fallbackPrimary: Color,
    semantic: NextToolsSemanticColors = LightSemanticColors,
  ): Color =
    when (status) {
      PrivilegeVisualStatus.ROOT_ACTIVE -> semantic.accentViolet
      PrivilegeVisualStatus.SHIZUKU_ACTIVE -> semantic.success
      PrivilegeVisualStatus.SHIZUKU_READY_TO_AUTHORIZE -> semantic.info
      PrivilegeVisualStatus.SHIZUKU_INSTALLED_STOPPED -> semantic.warning
      PrivilegeVisualStatus.STANDARD_NORMAL -> fallbackPrimary
    }

  /** Devuelve el color de acento para la insignia del nivel de gobernanza en la tarjeta principal. */
  fun accentColorForGovernanceTier(
    tier: GovernanceTier,
    fallbackPrimary: Color,
    semantic: NextToolsSemanticColors = LightSemanticColors,
  ): Color =
    when (tier) {
      GovernanceTier.NIVEL_3_ROOT -> semantic.accentViolet
      GovernanceTier.NIVEL_2_SHIZUKU -> semantic.success
      GovernanceTier.NIVEL_1_ESTANDAR -> fallbackPrimary
    }
}

/**
 * Franja superior dinámica bajo la barra principal con transiciones fluidas Material 3 Expressive
 * (color, contenido, icono, insignia y pulso táctil GPU) al conectar o desconectar Shizuku o Root.
 */
@Composable
fun PrivilegeTopStatusStrip(
  privilegeState: PrivilegeBridgeState,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val spec = PrivilegeVisualPolicy.resolve(privilegeState)
  val animatorsOn = LocalSystemAnimatorsEnabled.current
  val view = LocalView.current
  val targetAccent =
    PrivilegeVisualPolicy.accentColorFor(spec.status, MaterialTheme.colorScheme.primary, nextToolsSemanticColors())
  val accentColor by
    animateColorAsState(
      targetValue = targetAccent,
      animationSpec = NextToolsPrivilegeMotion.privilegeColorSpec(animatorsOn),
      label = "ColorFranjaPrivilegio",
    )
  val borderColor by
    animateColorAsState(
      targetValue = targetAccent.copy(alpha = 0.44f),
      animationSpec = NextToolsPrivilegeMotion.privilegeColorSpec(animatorsOn),
      label = "BordeFranjaPrivilegio",
    )

  // Pulso sutil de confirmación solo cuando cambia de estado real (no en el primer render)
  val pulseScale = remember { Animatable(1f) }
  var previousStatus by remember { mutableStateOf(spec.status) }
  LaunchedEffect(spec.status, animatorsOn) {
    if (spec.status != previousStatus) {
      val wasDisconnected =
        previousStatus == PrivilegeVisualStatus.STANDARD_NORMAL ||
          previousStatus == PrivilegeVisualStatus.SHIZUKU_INSTALLED_STOPPED
      val isNowElevated =
        spec.status == PrivilegeVisualStatus.SHIZUKU_ACTIVE || spec.status == PrivilegeVisualStatus.ROOT_ACTIVE
      previousStatus = spec.status
      if (animatorsOn && spec.showInTopBar) {
        val peak = if (wasDisconnected && isNowElevated) 1.032f else 0.978f
        pulseScale.animateTo(peak, animationSpec = NextToolsPrivilegeMotion.privilegePulseScaleSpec(true))
        pulseScale.animateTo(1f, animationSpec = NextToolsPrivilegeMotion.privilegePulseScaleSpec(true))
      } else {
        pulseScale.snapTo(1f)
      }
    }
  }

  AnimatedVisibility(
    visible = spec.showInTopBar,
    enter = NextToolsPrivilegeMotion.privilegeStripEnter(animatorsOn),
    exit = NextToolsPrivilegeMotion.privilegeStripExit(animatorsOn),
    modifier = modifier,
  ) {
    Surface(
      shape = MaterialTheme.shapes.small,
      color = accentColor.copy(alpha = 0.14f),
      border = BorderStroke(1.dp, borderColor),
      modifier =
        Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp, vertical = 4.dp)
          .graphicsLayer {
            scaleX = pulseScale.value
            scaleY = pulseScale.value
          }
          .animateContentSize(animationSpec = NextToolsMotion.containerSizeSpec(animatorsOn))
          .clip(MaterialTheme.shapes.small)
          .semantics { contentDescription = "${spec.topBarShortLabel}. ${spec.topBarDetail}" }
          .clickable(role = Role.Button) {
            view.performTactileFeedback(TactileFeedbackType.CONFIRM)
            onClick()
          },
    ) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          modifier = Modifier.weight(1f),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          AnimatedContent(
            targetState = spec.status,
            transitionSpec = { NextToolsPrivilegeMotion.privilegeIconSwapSpec(animatorsOn) },
            contentAlignment = Alignment.Center,
            label = "IconoFranjaPrivilegio",
          ) { animatedStatus ->
            Icon(
              imageVector = resolvePrivilegeIcon(animatedStatus),
              contentDescription = null,
              tint = accentColor,
              modifier = Modifier.size(18.dp),
            )
          }
          Spacer(modifier = Modifier.width(8.dp))
          AnimatedContent(
            targetState = spec,
            transitionSpec = { NextToolsPrivilegeMotion.privilegeContentSwapSpec(animatorsOn) },
            contentKey = { it.status },
            modifier = Modifier.weight(1f),
            label = "TextoFranjaPrivilegio",
          ) { animatedSpec ->
            Column(modifier = Modifier.fillMaxWidth()) {
              Text(
                text = animatedSpec.topBarShortLabel,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = accentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Text(
                text = animatedSpec.topBarDetail,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }
        Spacer(modifier = Modifier.width(8.dp))
        Surface(
          shape = MaterialTheme.shapes.extraSmall,
          color = accentColor.copy(alpha = 0.20f),
        ) {
          AnimatedContent(
            targetState = spec.actionLabel ?: spec.badgeTag,
            transitionSpec = { NextToolsPrivilegeMotion.privilegeIconSwapSpec(animatorsOn) },
            contentAlignment = Alignment.Center,
            label = "InsigniaFranjaPrivilegio",
          ) { badgeText ->
            Text(
              text = badgeText,
              style = MaterialTheme.typography.labelSmall,
              fontWeight = FontWeight.Bold,
              color = accentColor,
              maxLines = 1,
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            )
          }
        }
      }
    }
  }
}

/**
 * Bloque visual destacado dentro de *Funciones avanzadas* que resume con color y transiciones fluidas
 * el estado actual de Shizuku (Nivel 2) o Root (Nivel 3) y sus privilegios activos.
 */
@Composable
fun PrivilegeStatusBanner(
  privilegeState: PrivilegeBridgeState,
  modifier: Modifier = Modifier,
) {
  val spec = PrivilegeVisualPolicy.resolve(privilegeState)
  val animatorsOn = LocalSystemAnimatorsEnabled.current
  val targetAccent =
    PrivilegeVisualPolicy.accentColorFor(spec.status, MaterialTheme.colorScheme.primary, nextToolsSemanticColors())
  val accentColor by
    animateColorAsState(
      targetValue = targetAccent,
      animationSpec = NextToolsPrivilegeMotion.privilegeColorSpec(animatorsOn),
      label = "ColorBannerPrivilegio",
    )

  Surface(
    shape = MaterialTheme.shapes.medium,
    color = accentColor.copy(alpha = 0.12f),
    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.36f)),
    modifier =
      modifier
        .fillMaxWidth()
        .animateContentSize(animationSpec = NextToolsMotion.containerSizeSpec(animatorsOn)),
  ) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
          AnimatedContent(
            targetState = spec.status,
            transitionSpec = { NextToolsPrivilegeMotion.privilegeIconSwapSpec(animatorsOn) },
            contentAlignment = Alignment.Center,
            label = "IconoBannerPrivilegio",
          ) { animatedStatus ->
            Icon(
              imageVector = resolvePrivilegeIcon(animatedStatus),
              contentDescription = null,
              tint = accentColor,
              modifier = Modifier.size(20.dp),
            )
          }
          Spacer(modifier = Modifier.width(8.dp))
          AnimatedContent(
            targetState = spec.bannerTitle,
            transitionSpec = { NextToolsPrivilegeMotion.privilegeContentSwapSpec(animatorsOn) },
            modifier = Modifier.weight(1f),
            label = "TituloBannerPrivilegio",
          ) { animatedTitle ->
            Text(
              text = animatedTitle,
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.Bold,
              color = accentColor,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
        Spacer(modifier = Modifier.width(8.dp))
        Surface(
          shape = MaterialTheme.shapes.extraSmall,
          color = accentColor.copy(alpha = 0.20f),
        ) {
          AnimatedContent(
            targetState = spec.badgeTag,
            transitionSpec = { NextToolsPrivilegeMotion.privilegeIconSwapSpec(animatorsOn) },
            contentAlignment = Alignment.Center,
            label = "InsigniaBannerPrivilegio",
          ) { badgeText ->
            Text(
              text = badgeText,
              style = MaterialTheme.typography.labelSmall,
              fontWeight = FontWeight.Bold,
              color = accentColor,
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            )
          }
        }
      }
      Spacer(modifier = Modifier.height(6.dp))
      AnimatedContent(
        targetState = spec.bannerDetail,
        transitionSpec = { NextToolsPrivilegeMotion.privilegeContentSwapSpec(animatorsOn) },
        label = "DetalleBannerPrivilegio",
      ) { animatedDetail ->
        Text(
          text = animatedDetail,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}

private fun resolvePrivilegeIcon(status: PrivilegeVisualStatus) =
  when (status) {
    PrivilegeVisualStatus.ROOT_ACTIVE,
    PrivilegeVisualStatus.SHIZUKU_ACTIVE -> NextToolsIcons.Verified
    PrivilegeVisualStatus.SHIZUKU_READY_TO_AUTHORIZE -> NextToolsIcons.Shield
    PrivilegeVisualStatus.SHIZUKU_INSTALLED_STOPPED -> NextToolsIcons.Warning
    PrivilegeVisualStatus.STANDARD_NORMAL -> NextToolsIcons.Shield
  }
