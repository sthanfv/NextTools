package com.nexttools.app.core.share

/**
 * Destinos seguros soportados por la hoja de compartir nativa de Android (`ACTION_SEND` / `ACTION_VIEW`).
 */
enum class IncomingShareTarget {
  /** Abre Herramientas → Utilidades para limpiar metadatos EXIF de una fotografía compartida. */
  PHOTO_EXIF,

  /** Abre Herramientas → Utilidades para visualizar o limpiar un documento PDF sin anuncios. */
  PDF_TOOLBOX,

  /** Abre Herramientas → Utilidades → Claves y Mensajes para abrir un texto cifrado NX2/NT1. */
  VAULT_OPEN_MESSAGE,

  /** Abre Herramientas → QR / Barras para revisar un enlace o texto compartido. */
  QR_TEXT_REVIEW,
}

/**
 * Resultado inmutable de resolver un `Intent` externo de compartición o visualización.
 *
 * Mantiene únicamente metadatos seguros de enrutamiento para no retener rutas ni datos sensibles en logs.
 */
data class IncomingShareRequest(
  val target: IncomingShareTarget,
  val userMessage: String,
)

/**
 * Resolutor puro (100 % testable en JVM) para integrar NextTools con la hoja de compartir de Android
 * siguiendo las guías de seguridad OWASP MASVS-PLATFORM (validación estricta de acción y tipo MIME).
 */
object IncomingShareIntentResolver {

  const val ACTION_SEND = "android.intent.action.SEND"
  const val ACTION_VIEW = "android.intent.action.VIEW"

  /**
   * Clasifica una acción, tipo MIME y vista previa opcional de texto en un destino interno seguro.
   * Devuelve `null` si el `Intent` no corresponde a un tipo soportado por NextTools.
   */
  fun resolve(
    action: String?,
    mimeType: String?,
    sharedText: String? = null,
  ): IncomingShareRequest? {
    val cleanAction = action?.trim().orEmpty()
    if (cleanAction != ACTION_SEND && cleanAction != ACTION_VIEW) return null

    val normalizedMime = mimeType?.trim()?.lowercase().orEmpty()
    return when {
      normalizedMime.startsWith("image/") ->
        IncomingShareRequest(
          target = IncomingShareTarget.PHOTO_EXIF,
          userMessage = "Imagen recibida: abre «Privacidad de Fotos» para limpiar su ubicación y metadatos.",
        )

      normalizedMime == "application/pdf" ->
        IncomingShareRequest(
          target = IncomingShareTarget.PDF_TOOLBOX,
          userMessage = "PDF recibido: abre «Caja PDF local» para verlo sin anuncios o limpiar sus metadatos.",
        )

      cleanAction == ACTION_SEND && normalizedMime.startsWith("text/") -> resolveTextShare(sharedText)

      else -> null
    }
  }

  private fun resolveTextShare(sharedText: String?): IncomingShareRequest {
    val trimmed = sharedText?.trim().orEmpty()
    return if (trimmed.startsWith("NX2:") || trimmed.startsWith("NT1:")) {
      IncomingShareRequest(
        target = IncomingShareTarget.VAULT_OPEN_MESSAGE,
        userMessage = "Mensaje cifrado detectado: abre «Claves y Mensajes» para desbloquearlo de forma local.",
      )
    } else {
      IncomingShareRequest(
        target = IncomingShareTarget.QR_TEXT_REVIEW,
        userMessage = "Texto o enlace recibido: revisa su seguridad o genera un código QR sin conexión.",
      )
    }
  }
}
