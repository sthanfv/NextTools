package com.nexttools.app

import android.app.Activity
import android.app.Application
import android.content.ComponentCallbacks2
import android.os.Build
import android.os.Bundle
import android.os.StrictMode
import com.nexttools.app.core.di.AppContainer
import java.util.concurrent.atomic.AtomicInteger

/**
 * Clase Application de NextTools:
 * - Inicializa el contenedor único de dependencias ([AppContainer]).
 * - Rastrea de forma ligera el estado primer plano / segundo plano para aplicar la regla de Google
 *   de no emitir notificaciones ruidosas cuando el usuario ya está mirando la pantalla.
 * - Activa [StrictMode] en compilaciones debug (incl. APIs no-SDK y permisos implícitos de URI
 *   recomendados por la guía oficial de migración Android 17).
 * - Responde a presión de memoria ([onTrimMemory] / [onLowMemory]) purgando cachés acotadas en RAM.
 */
class NextToolsApplication : Application() {

  lateinit var container: AppContainer
    private set

  private val startedActivities = AtomicInteger(0)

  override fun onCreate() {
    super.onCreate()
    container = AppContainer(this)
    registerForegroundTracker()
    installSafeCrashCleanupGuard()

    if (BuildConfig.DEBUG) {
      StrictMode.setThreadPolicy(
        StrictMode.ThreadPolicy.Builder()
          .detectDiskReads()
          .detectDiskWrites()
          .detectNetwork()
          .penaltyLog()
          .build()
      )
      val vmPolicyBuilder =
        StrictMode.VmPolicy.Builder()
          .detectLeakedClosableObjects()
          .detectActivityLeaks()
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        vmPolicyBuilder.detectNonSdkApiUsage()
      }
      if (Build.VERSION.SDK_INT >= 37) {
        runCatching { vmPolicyBuilder.detectImplicitUriPermissionGrant() }
      }
      StrictMode.setVmPolicy(vmPolicyBuilder.penaltyLog().build())
    }
  }

  private fun installSafeCrashCleanupGuard() {
    val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
    Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
      runCatching {
        if (::container.isInitialized) {
          container.releaseActiveHardwareResources()
          container.onTrimMemory()
        }
      }
      previousHandler?.uncaughtException(thread, throwable)
    }
  }

  private fun registerForegroundTracker() {
    registerActivityLifecycleCallbacks(
      object : ActivityLifecycleCallbacks {
        override fun onActivityStarted(activity: Activity) {
          if (startedActivities.incrementAndGet() > 0) {
            container.notificationHelper.setAppInForeground(true)
          }
        }

        override fun onActivityStopped(activity: Activity) {
          val remaining = startedActivities.decrementAndGet().coerceAtLeast(0)
          if (remaining == 0) {
            startedActivities.set(0)
            container.notificationHelper.setAppInForeground(false)
          }
        }

        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit

        override fun onActivityResumed(activity: Activity) = Unit

        override fun onActivityPaused(activity: Activity) = Unit

        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit

        override fun onActivityDestroyed(activity: Activity) = Unit
      }
    )
  }

  @Suppress("DEPRECATION")
  override fun onTrimMemory(level: Int) {
    super.onTrimMemory(level)
    if (!::container.isInitialized) return
    when {
      level == ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> container.onTrimMemory()
      level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE -> container.onMemoryPressure(level)
      else -> container.onTrimMemory()
    }
  }

  @Suppress("DEPRECATION")
  override fun onLowMemory() {
    super.onLowMemory()
    if (::container.isInitialized) {
      container.onMemoryPressure(ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL)
    }
  }
}
