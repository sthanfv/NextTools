package com.nexttools.app.ui.components

import android.app.Activity
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.Build
import android.os.PersistableBundle
import android.view.Window
import com.nexttools.app.NextToolsApplication

internal const val VAULT_CLIPBOARD_CLEAR_DELAY_MS = 45_000L

/** Resuelve la ventana de la Activity anfitriona (desenvolviendo ContextWrappers) para aplicar `FLAG_SECURE`. */
internal fun Context.findActivityWindow(): Window? {
  var cursor: Context? = this
  while (cursor is ContextWrapper) {
    if (cursor is Activity) return cursor.window
    cursor = cursor.baseContext
  }
  return (cursor as? Activity)?.window
}

/** Abre el selector nativo de Android para compartir un texto previamente cifrado. */
internal fun shareProtectedVaultText(context: Context, text: String, onNotify: (String) -> Unit) {
  val sendIntent = Intent(Intent.ACTION_SEND).apply {
    type = "text/plain"
    putExtra(Intent.EXTRA_TEXT, text)
  }
  val chooser = Intent.createChooser(sendIntent, "Enviar mensaje protegido").apply {
    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
  }
  runCatching { context.startActivity(chooser) }
    .onFailure { onNotify("No hay apps disponibles para compartir el mensaje.") }
}

/**
 * Copia una clave o mensaje sensible al portapapeles marcándolo como confidencial en Android 13+
 * (`EXTRA_IS_SENSITIVE`) y delegando la limpieza automática a 45 s en [AppContainer] (compatible con 2º plano en Android 10+).
 */
internal fun copyVaultSecretWithAutoClear(context: Context, secret: String, label: String) {
  val appCtx = context.applicationContext
  val clipboard = appCtx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
  val clip = ClipData.newPlainText(label, secret)
  if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
    clip.description.extras = PersistableBundle().apply {
      putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
    }
  }
  runCatching { clipboard.setPrimaryClip(clip) }
  (appCtx as? NextToolsApplication)?.container?.scheduleSensitiveClipboardClear(secret, VAULT_CLIPBOARD_CLEAR_DELAY_MS)
}
