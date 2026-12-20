package com.nexttools.app.ui.components

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle

internal const val VAULT_CLIPBOARD_CLEAR_DELAY_MS = 45_000L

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
 * (`EXTRA_IS_SENSITIVE`) y programando su limpieza automática tras 45 segundos.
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
  Handler(Looper.getMainLooper()).postDelayed(
    {
      runCatching {
        val current = clipboard.primaryClip?.getItemAt(0)?.coerceToText(appCtx)?.toString()
        if (current == secret) {
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) clipboard.clearPrimaryClip()
          else clipboard.setPrimaryClip(ClipData.newPlainText("", ""))
        }
      }
    },
    VAULT_CLIPBOARD_CLEAR_DELAY_MS,
  )
}
