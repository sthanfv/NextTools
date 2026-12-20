package com.nexttools.app.ui.components

import com.nexttools.app.core.share.IncomingShareIntentResolver

/**
 * Política pura (100 % verificable en JVM) para delegar un paquete externo al instalador del sistema,
 * guiar la eliminación de valores predeterminados y explicar la privacidad de consultas en VirusTotal.
 */
object ExternalApkSystemHandoffPolicy {

  const val SYSTEM_INSTALLER_BUTTON_LABEL = "Abrir con instalador del sistema"
  const val SYSTEM_INSTALLER_CHOOSER_TITLE = "Elegir instalador"
  const val OPEN_APP_DEFAULTS_BUTTON_LABEL = "Abrir ajustes de NextTools"
  const val DEFAULT_APP_HINT_TEXT =
    "¿Se abre siempre aquí? Ajustes → Aplicaciones → NextTools → Abrir de forma predeterminada → Borrar valores predeterminados"
  const val VIRUSTOTAL_PRIVACY_NOTE =
    "VirusTotal solo muestra archivos ya subidos. Si aparece «Item not found», es normal: NextTools no sube tu archivo por privacidad."

  /** Verifica que exista un `Uri` seguro (`content://`) apto para delegarse al selector de instaladores. */
  fun canLaunchSystemInstaller(sourceUriString: String?): Boolean =
    IncomingShareIntentResolver.isSafeShareUri(sourceUriString)

  /** Determina el tipo MIME más adecuado para delegar el archivo original al instalador del sistema. */
  fun resolveSystemInstallerMimeType(fileName: String, isSplitBundle: Boolean): String {
    val cleanName = fileName.trim()
    return when {
      !isSplitBundle && cleanName.endsWith(".apk", ignoreCase = true) ->
        IncomingShareIntentResolver.MIME_ANDROID_APK
      cleanName.endsWith(".apkm", ignoreCase = true) ->
        IncomingShareIntentResolver.MIME_APKM_BUNDLE
      cleanName.endsWith(".xapk", ignoreCase = true) ->
        IncomingShareIntentResolver.MIME_XAPK_BUNDLE
      else -> IncomingShareIntentResolver.MIME_ANDROID_APK
    }
  }

  /** Construye el `Uri` `package:<paquete>` para abrir los detalles de la app en Ajustes de Android. */
  fun buildAppDetailsPackageUri(packageName: String): String = "package:${packageName.trim()}"
}
