package com.nexttools.app.ui.components

import androidx.compose.runtime.Composable
import com.nexttools.app.core.share.PendingSharePayload

/**
 * Pareja adaptativa de tarjetas de privacidad local (Caja PDF y Claves y Mensajes)
 * con soporte de precarga desde la hoja de compartir nativa (`PendingSharePayload`).
 */
@Composable
internal fun UtilitiesPdfAndVaultCardPair(
  isTablet: Boolean,
  onNotifyMessage: (String) -> Unit,
  pendingSharePayload: PendingSharePayload?,
  onConsumeSharePayload: (Long) -> Unit,
) {
  AdaptiveTwoColumnCardPair(
    isTablet = isTablet,
    first = {
      PdfPrivacyToolboxCard(
        onNotify = onNotifyMessage,
        initialExpanded = isTablet,
        pendingSharePayload = pendingSharePayload,
        onConsumeSharePayload = onConsumeSharePayload,
      )
    },
    second = {
      PasswordAndVaultCard(
        onNotify = onNotifyMessage,
        initialExpanded = isTablet,
        pendingSharePayload = pendingSharePayload,
        onConsumeSharePayload = onConsumeSharePayload,
      )
    },
  )
}
