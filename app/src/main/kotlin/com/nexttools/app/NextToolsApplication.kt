package com.nexttools.app

import android.app.Application
import android.content.ComponentCallbacks2
import android.os.StrictMode
import com.nexttools.app.core.di.AppContainer

/**
 * Clase Application de NextTools v2.0.0:
 * - Inicializa el contenedor único de dependencias ([AppContainer]).
 * - Activa [StrictMode] en compilaciones debug para detectar bloqueos de disco/red en el hilo principal.
 * - Responde a presión de memoria ([onTrimMemory] / [onLowMemory]) purgando cachés acotadas en RAM.
 */
class NextToolsApplication : Application() {

  lateinit var container: AppContainer
    private set

  override fun onCreate() {
    super.onCreate()
    container = AppContainer(this)

    if (BuildConfig.DEBUG) {
      StrictMode.setThreadPolicy(
        StrictMode.ThreadPolicy.Builder()
          .detectDiskReads()
          .detectDiskWrites()
          .detectNetwork()
          .penaltyLog()
          .build()
      )
      StrictMode.setVmPolicy(
        StrictMode.VmPolicy.Builder()
          .detectLeakedClosableObjects()
          .detectActivityLeaks()
          .penaltyLog()
          .build()
      )
    }
  }

  @Suppress("DEPRECATION")
  override fun onTrimMemory(level: Int) {
    super.onTrimMemory(level)
    if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
      container.onTrimMemory()
    }
  }

  override fun onLowMemory() {
    super.onLowMemory()
    container.onTrimMemory()
  }
}
