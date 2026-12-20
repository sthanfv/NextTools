package com.nexttools.app.core.notification

import android.app.PendingIntent
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.nexttools.app.MainActivity
import com.nexttools.app.ui.NextToolsViewModel

/**
 * Fábrica centralizada de [PendingIntent] inmutables para las notificaciones nativas de NextTools.
 * Extraída de [SystemNotificationHelper] para mantener la clase principal por debajo del límite arquitectónico.
 */
internal object NotificationPendingIntentFactory {

  private const val PENDING_FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

  fun buildDeepLinkPendingIntent(
    context: Context,
    requestCode: Int,
    destination: NotificationDestination,
  ): PendingIntent {
    val intent =
      Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        putExtra(NextToolsViewModel.EXTRA_SHORTCUT_ACTION, destination.routeExtra)
      }
    return PendingIntent.getActivity(context, requestCode, intent, PENDING_FLAGS)
  }

  fun buildChooserPendingIntent(
    context: Context,
    requestCode: Int,
    target: Intent,
    chooserTitle: String,
    fileUri: Uri? = null,
  ): PendingIntent {
    val chooser =
      Intent.createChooser(target, chooserTitle).apply {
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (fileUri != null) clipData = ClipData.newRawUri("", fileUri)
      }
    return PendingIntent.getActivity(context, requestCode, chooser, PENDING_FLAGS)
  }

  fun buildReceiverPendingIntent(
    context: Context,
    requestCode: Int,
    action: String,
    notificationId: Int,
    extraKey: String,
    extraValue: String,
  ): PendingIntent {
    val intent =
      Intent(context, NotificationActionReceiver::class.java).apply {
        this.action = action
        putExtra(extraKey, extraValue)
        putExtra(NotificationActionReceiver.EXTRA_NOTIFICATION_ID, notificationId)
      }
    return PendingIntent.getBroadcast(context, requestCode, intent, PENDING_FLAGS)
  }
}
