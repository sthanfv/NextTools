package com.nexttools.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Contenedor flotante Material Design 3 para avisos breves (`Snackbar`) con icono semántico,
 * borde de contraste nítido en tema oscuro, lectura cómoda y botón táctil `X` para cerrar al instante.
 */
@Composable
fun NextToolsFloatingSnackbarHost(
  hostState: SnackbarHostState,
  modifier: Modifier = Modifier,
) {
  SnackbarHost(
    hostState = hostState,
    modifier = modifier.padding(horizontal = 16.dp),
  ) { data ->
    val toneIcon = resolveSnackbarIcon(data.visuals.message)
    Surface(
      modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth(),
      shape = MaterialTheme.shapes.medium,
      color = MaterialTheme.colorScheme.inverseSurface,
      contentColor = MaterialTheme.colorScheme.inverseOnSurface,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = 0.14f)),
      shadowElevation = 8.dp,
    ) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(
          imageVector = toneIcon,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.inversePrimary,
          modifier = Modifier.size(18.dp),
        )
        Text(
          text = data.visuals.message,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.inverseOnSurface,
          maxLines = 4,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f),
        )
        TactileIconButton(
          onClick = { data.dismiss() },
          colors = IconButtonDefaults.iconButtonColors(contentColor = MaterialTheme.colorScheme.inverseOnSurface),
          modifier = Modifier.size(36.dp),
        ) {
          Icon(
            imageVector = NextToolsIcons.Close,
            contentDescription = "Cerrar aviso",
            modifier = Modifier.size(18.dp),
          )
        }
      }
    }
  }
}

private val SNACKBAR_WARNING_TOKENS =
  listOf("error", "fall", "no se pudo", "sin conexión", "offline", "alerta")

private val SNACKBAR_SUCCESS_TOKENS =
  listOf("listo", "guardad", "limpi", "copiad", "instalad", "activ", "completad", "optimiz")

private fun resolveSnackbarIcon(message: String): ImageVector {
  val lower = message.lowercase()
  return when {
    SNACKBAR_WARNING_TOKENS.any { lower.contains(it) } -> NextToolsIcons.Warning
    SNACKBAR_SUCCESS_TOKENS.any { lower.contains(it) } -> NextToolsIcons.Verified
    else -> NextToolsIcons.Shield
  }
}
