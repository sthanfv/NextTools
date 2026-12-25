package com.nexttools.app.core.share

import androidx.compose.runtime.Immutable

/**
 * Destinos seguros soportados por la hoja de compartir y el selector *"Abrir con..."* de Android
 * (`ACTION_SEND` / `ACTION_VIEW`).
 */
enum class IncomingShareTarget {
  /** Abre Herramientas → Utilidades para limpiar metadatos EXIF de una fotografía compartida o abierta. */
  PHOTO_EXIF,

  /** Abre Herramientas → Utilidades para visualizar o limpiar un documento PDF sin anuncios. */
  PDF_TOOLBOX,

  /** Abre Mi Equipo → Escudo para auditar un archivo instalador `.apk` externo antes de instalarlo. */
  APK_ARCHIVE,

  /** Abre Herramientas → Utilidades → Claves y Mensajes para desbloquear un texto cifrado NX2/NT1. */
  VAULT_OPEN_MESSAGE,

  /** Abre Herramientas → QR / Barras para revisar un enlace o texto recibido. */
  QR_TEXT_REVIEW,
}

/**
 * Carga útil inmutable y segura proveniente de `ACTION_SEND` o `ACTION_VIEW`
 * para precargar directamente la herramienta destino sin depender de almacenamiento externo.
 */
@Immutable
data class PendingSharePayload(
  val target: IncomingShareTarget,
  val uriString: String? = null,
  val text: String? = null,
  val nonce: Long = System.nanoTime(),
)

/**
 * Resultado inmutable de resolver un `Intent` externo de compartición o apertura de archivo.
 */
data class IncomingShareRequest(
  val target: IncomingShareTarget,
  val userMessage: String,
)

/**
 * Resolutor puro (100 % testable en JVM) para integrar NextTools con *Compartir* y *"Abrir con..."* de Android
 * siguiendo OWASP MASVS-PLATFORM (validación estricta de acción, esquema `content://` y tipo MIME).
 */
object IncomingShareIntentResolver {

  const val ACTION_SEND = "android.intent.action.SEND"
  const val ACTION_VIEW = "android.intent.action.VIEW"
  const val MIME_ANDROID_APK = "application/vnd.android.package-archive"
  const val MIME_APKM_BUNDLE = "application/vnd.apkm"
  const val MIME_XAPK_BUNDLE = "application/xapk-package-archive"
  const val MAX_SHARED_TEXT_CHARS = 32_768

  private val APK_BUNDLE_MIMES = setOf(MIME_ANDROID_APK, MIME_APKM_BUNDLE, MIME_XAPK_BUNDLE)

  /**
   * Clasifica una acción, tipo MIME y vista previa opcional de texto en un destino interno seguro.
   * Devuelve `null` si el `Intent` no corresponde a un formato soportado por NextTools.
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
          userMessage = "Imagen recibida: analizando metadatos en «Privacidad de Fotos».",
        )

      normalizedMime == "application/pdf" ->
        IncomingShareRequest(
          target = IncomingShareTarget.PDF_TOOLBOX,
          userMessage = "PDF recibido: abriendo visor local y auditoría de metadatos.",
        )

      normalizedMime in APK_BUNDLE_MIMES ->
        IncomingShareRequest(
          target = IncomingShareTarget.APK_ARCHIVE,
          userMessage = "Paquete APK recibido: auditando firma X.509, compatibilidad, permisos y rastreadores.",
        )

      normalizedMime.startsWith("text/") -> resolveTextShare(sharedText)

      else -> null
    }
  }

  const val DEFAULT_OWN_PACKAGE_NAME = "com.nexttools.app"
  private const val CONTENT_SCHEME_PREFIX = "content://"
  private const val MAX_SHARE_URI_LENGTH = 2_048

  /**
   * Construye una carga útil segura lista para precargar la herramienta destino, exigiendo esquema
   * `content://` en archivos externos y acotando la longitud de texto compartido.
   */
  fun resolvePayload(
    action: String?,
    mimeType: String?,
    sharedText: String? = null,
    sharedUriString: String? = null,
    nonce: Long = System.nanoTime(),
    ownPackageName: String = DEFAULT_OWN_PACKAGE_NAME,
  ): PendingSharePayload? {
    val request = resolve(action = action, mimeType = mimeType, sharedText = sharedText) ?: return null
    val safeUri = sharedUriString?.takeIf { isSafeShareUri(it, ownPackageName) }
    val safeText = extractSafeSharedText(sharedText)
    val usesUriTarget =
      request.target == IncomingShareTarget.PHOTO_EXIF ||
        request.target == IncomingShareTarget.PDF_TOOLBOX ||
        request.target == IncomingShareTarget.APK_ARCHIVE

    return PendingSharePayload(
      target = request.target,
      uriString = if (usesUriTarget) safeUri else null,
      text = if (!usesUriTarget) safeText else null,
      nonce = nonce,
    )
  }

  /**
   * Permite únicamente URIs de proveedor externo (`content://`) bloqueando `file://`,
   * caracteres de control, saltos de directorio (`..`) y reflexión hacia proveedores internos de NextTools.
   */
  fun isSafeShareUri(uriString: String?): Boolean = isSafeShareUri(uriString, DEFAULT_OWN_PACKAGE_NAME)

  /**
   * Sobrecarga verificable que valida que la autoridad del proveedor no pertenezca a [ownPackageName]
   * ni incluya segmentos de traversal o caracteres de control (OWASP MASVS-PLATFORM).
   */
  fun isSafeShareUri(uriString: String?, ownPackageName: String): Boolean {
    val trimmed = uriString?.trim().orEmpty()
    if (trimmed.length > MAX_SHARE_URI_LENGTH || !trimmed.startsWith(CONTENT_SCHEME_PREFIX, ignoreCase = true)) {
      return false
    }
    if (trimmed.any { it.code < 0x20 || it.code == 0x7F }) return false
    val remainder = trimmed.substring(CONTENT_SCHEME_PREFIX.length)
    val authority = remainder.substringBefore('/').substringBefore('?').substringBefore('#').lowercase()
    if (authority.isBlank() || authority.contains('@') || authority.contains('\\') || authority.contains('%')) {
      return false
    }
    val ownPkg = ownPackageName.trim().lowercase()
    if (ownPkg.isNotEmpty() && (authority == ownPkg || authority.startsWith("$ownPkg."))) return false
    val rawPath = remainder.substringAfter('/', missingDelimiterValue = "").substringBefore('?').substringBefore('#')
    val normalizedPath = rawPath.lowercase()
    val decodedPath = decodePercentIteratively(normalizedPath)
    val hasForbiddenEncoding =
      normalizedPath.contains('\\') ||
        normalizedPath.contains("%5c") ||
        normalizedPath.contains("%255c") ||
        normalizedPath.contains("%00") ||
        normalizedPath.contains("%252e") ||
        normalizedPath.contains("%252f") ||
        decodedPath.contains('\\') ||
        decodedPath.any { it.code < 0x20 || it.code == 0x7F }
    if (hasForbiddenEncoding) return false
    val hasTraversal =
      decodedPath.split('/').any { segment ->
        segment == ".." || segment == "%2e%2e" || segment == ".%2e" || segment == "%2e."
      }
    return !hasTraversal
  }

  /** Decodifica secuencias `%XX` de forma iterativa (máximo 3 pasadas) para neutralizar doble o triple evasión. */
  internal fun decodePercentIteratively(raw: String, maxPasses: Int = 3): String {
    var current = raw
    repeat(maxPasses) {
      val next = decodePercentOnce(current)
      if (next == current) return current
      current = next
    }
    return current
  }

  private fun decodePercentOnce(input: String): String {
    if (!input.contains('%')) return input
    val out = StringBuilder(input.length)
    var i = 0
    while (i < input.length) {
      val ch = input[i]
      if (ch == '%' && i + 2 < input.length) {
        val hi = Character.digit(input[i + 1], 16)
        val lo = Character.digit(input[i + 2], 16)
        if (hi >= 0 && lo >= 0) {
          out.append(((hi shl 4) or lo).toChar())
          i += 3
          continue
        }
      }
      out.append(ch)
      i++
    }
    return out.toString()
  }

  /** Limpia y limita la longitud del texto recibido desde otras aplicaciones o archivos `.txt`. */
  fun extractSafeSharedText(rawText: String?): String? {
    val clean = rawText?.trim()?.take(MAX_SHARED_TEXT_CHARS).orEmpty()
    return clean.ifBlank { null }
  }

  private fun resolveTextShare(sharedText: String?): IncomingShareRequest {
    val trimmed = sharedText?.trim().orEmpty()
    return if (trimmed.startsWith("NX2:") || trimmed.startsWith("NT1:")) {
      IncomingShareRequest(
        target = IncomingShareTarget.VAULT_OPEN_MESSAGE,
        userMessage = "Mensaje cifrado detectado: precargado en «Claves y Mensajes».",
      )
    } else {
      IncomingShareRequest(
        target = IncomingShareTarget.QR_TEXT_REVIEW,
        userMessage = "Texto o enlace recibido: revisando su seguridad en el escáner QR.",
      )
    }
  }
}
