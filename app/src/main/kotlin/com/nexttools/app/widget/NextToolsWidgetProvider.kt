package com.nexttools.app.widget

import android.app.ActivityManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.SystemClock
import android.widget.RemoteViews
import com.nexttools.app.MainActivity
import com.nexttools.app.R
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

/**
 * Widget nativo ultra-ligero para la pantalla de inicio de Android (v1.6.0).
 *
 * No ejecuta servicios en segundo plano ni temporizadores propios:
 * solo consulta batería (%, °C) y RAM libre cuando el sistema o un toque del usuario lo solicitan,
 * con protección anti-spam de frecuencia mínima entre refrescos manuales.
 */
class NextToolsWidgetProvider : AppWidgetProvider() {

  override fun onUpdate(
    context: Context,
    appWidgetManager: AppWidgetManager,
    appWidgetIds: IntArray,
  ) {
    for (widgetId in appWidgetIds) {
      updateSingleWidget(context, appWidgetManager, widgetId)
    }
  }

  override fun onReceive(context: Context, intent: Intent) {
    super.onReceive(context, intent)
    if (intent.action == ACTION_REFRESH_WIDGET) {
      if (!shouldAllowManualRefresh(SystemClock.elapsedRealtime())) return
      val manager = AppWidgetManager.getInstance(context)
      val ids = manager.getAppWidgetIds(ComponentName(context, NextToolsWidgetProvider::class.java))
      onUpdate(context, manager, ids)
    }
  }

  companion object {
    private const val ACTION_REFRESH_WIDGET = "com.nexttools.app.widget.ACTION_REFRESH"
    private const val MIN_MANUAL_REFRESH_INTERVAL_MS = 2_000L
    private val lastManualRefreshElapsedMs = AtomicLong(0L)

    internal fun shouldAllowManualRefresh(nowElapsedMs: Long): Boolean {
      val prev = lastManualRefreshElapsedMs.get()
      if (prev > 0L && nowElapsedMs - prev < MIN_MANUAL_REFRESH_INTERVAL_MS) return false
      return lastManualRefreshElapsedMs.compareAndSet(prev, nowElapsedMs)
    }

    internal fun resetRateLimitForTest() {
      lastManualRefreshElapsedMs.set(0L)
    }

    private fun updateSingleWidget(
      context: Context,
      appWidgetManager: AppWidgetManager,
      appWidgetId: Int,
    ) {
      val views = RemoteViews(context.packageName, R.layout.widget_nexttools)

      val batteryIntent =
        runCatching { context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) }
          .getOrNull()
      val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
      val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
      val pct = if (level >= 0 && scale > 0) (level * 100) / scale else 0
      val tempC = (batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f

      val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
      val memInfo = ActivityManager.MemoryInfo()
      runCatching { am?.getMemoryInfo(memInfo) }
      val freeRamMb = (memInfo.availMem / (1024L * 1024L)).coerceAtLeast(0L)

      views.setTextViewText(
        R.id.widget_metrics,
        String.format(Locale.getDefault(), "Batería %d%% • %.1f °C • RAM libre %d MB", pct, tempC, freeRamMb),
      )

      val openAppIntent =
        Intent(context, MainActivity::class.java).apply {
          flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
      val openPending =
        PendingIntent.getActivity(
          context,
          101,
          openAppIntent,
          PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
      views.setOnClickPendingIntent(R.id.widget_title, openPending)

      val refreshIntent =
        Intent(context, NextToolsWidgetProvider::class.java).apply {
          action = ACTION_REFRESH_WIDGET
        }
      val refreshPending =
        PendingIntent.getBroadcast(
          context,
          102,
          refreshIntent,
          PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
      views.setOnClickPendingIntent(R.id.widget_refresh_btn, refreshPending)

      runCatching { appWidgetManager.updateAppWidget(appWidgetId, views) }
    }
  }
}
