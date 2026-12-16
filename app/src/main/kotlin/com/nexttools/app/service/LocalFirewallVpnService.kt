package com.nexttools.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.app.NotificationCompat
import com.nexttools.app.MainActivity
import com.nexttools.app.R
import com.nexttools.app.data.network.LocalFirewallRepository
import java.io.FileInputStream
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Servicio local de cortafuegos por aplicación basado en [VpnService] (Capa 4 — Nivel 1 sin Root).
 *
 * Blindaje forense y auto-recuperación:
 * - Solo las aplicaciones bloqueadas se añaden con `addAllowedApplication(pkg)`; el resto no pasa por el túnel.
 * - Ante reinicio por gestor de batería OEM (`START_STICKY` con `intent == null`), rehidrata
 *   automáticamente las reglas persistidas en disco mediante [LocalFirewallRepository.loadPersistedBlockedPackages].
 * - Protege `startForeground` frente a restricciones OEM / `ForegroundServiceStartNotAllowedException`.
 * - Drena paquetes descartados del descriptor TUN en un hilo daemon bloqueante (0 % CPU en reposo)
 *   para evitar saturación del buffer del kernel y detectar cierres abruptos del túnel.
 */
class LocalFirewallVpnService : VpnService() {

  @Volatile private var tunnelInterface: ParcelFileDescriptor? = null
  @Volatile private var drainThread: Thread? = null
  private val tunnelRunning = AtomicBoolean(false)

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    when (intent?.action) {
      ACTION_STOP -> {
        tearDownTunnel("Bloqueo de Internet detenido.")
        stopSelf()
        return START_NOT_STICKY
      }
      else -> {
        val requestedPackages =
          intent?.getStringArrayListExtra(EXTRA_BLOCKED_PACKAGES)?.toSet()
            ?: LocalFirewallRepository.loadPersistedBlockedPackages(applicationContext)
        val safePackages =
          requestedPackages.filter {
            LocalFirewallRepository.isPackageEligibleForFirewall(it, packageName)
          }
        if (safePackages.isEmpty()) {
          tearDownTunnel("No hay apps seleccionadas; el bloqueo está en reposo.")
          stopSelf()
          return START_NOT_STICKY
        }
        if (!startForegroundSafely(safePackages.size)) {
          tearDownTunnel(
            "Android pidió abrir NextTools para activar el bloqueo de Internet. Inténtalo de nuevo.",
          )
          stopSelf()
          return START_NOT_STICKY
        }
        val established = establishSinkholeTunnel(safePackages)
        return if (established) START_STICKY else START_NOT_STICKY
      }
    }
  }

  override fun onRevoke() {
    tearDownTunnel("El bloqueo de Internet se detuvo porque otra app de conexión privada tomó el control.")
    stopSelf()
    super.onRevoke()
  }

  override fun onDestroy() {
    tearDownTunnel(null)
    super.onDestroy()
  }

  private fun establishSinkholeTunnel(blockedPackages: List<String>): Boolean {
    closeTunnelAndDrainOnly()

    val builder =
      Builder()
        .setSession("Bloqueo de Internet NextTools")
        .setMtu(1500)
        .addAddress(LOCAL_IPV4_SINKHOLE, 32)
        .addRoute("0.0.0.0", 0)
        .addAddress(LOCAL_IPV6_SINKHOLE, 128)
        .addRoute("::", 0)
        .setBlocking(true)

    var appliedCount = 0
    for (pkg in blockedPackages) {
      val added = runCatching { builder.addAllowedApplication(pkg) }.isSuccess
      if (added) appliedCount += 1
    }

    if (appliedCount == 0) {
      tearDownTunnel("Ninguna app seleccionada sigue instalada para bloquear.")
      stopSelf()
      return false
    }

    val established =
      try {
        builder.establish()
      } catch (_: SecurityException) {
        tearDownTunnel("Android necesita que aceptes el permiso para activar el bloqueo de Internet.")
        stopSelf()
        return false
      } catch (_: IllegalStateException) {
        tearDownTunnel("El sistema está ocupado en este momento. Intenta activar el bloqueo de nuevo.")
        stopSelf()
        return false
      } catch (_: Throwable) {
        null
      }

    if (established == null) {
      tearDownTunnel("No se concedió el permiso de Android para bloquear Internet.")
      stopSelf()
      return false
    }

    tunnelInterface = established
    startSinkholeDrainLoop(established)
    LocalFirewallRepository.updateRuntimeStatus(
      active = true,
      message = "Bloqueo activo: $appliedCount app(s) sin acceso a Internet (todo ocurre en tu teléfono).",
    )
    return true
  }

  private fun startSinkholeDrainLoop(pfd: ParcelFileDescriptor) {
    tunnelRunning.set(true)
    val worker =
      Thread(
        {
          val buffer = ByteArray(TUN_DRAIN_BUFFER_BYTES)
          try {
            FileInputStream(pfd.fileDescriptor).use { input ->
              while (tunnelRunning.get() && !Thread.currentThread().isInterrupted) {
                val read = input.read(buffer)
                if (read < 0) break
              }
            }
          } catch (_: IOException) {
            // Descriptor cerrado de forma esperada al detener o revocar el túnel
          } catch (_: Throwable) {
            // Cierre defensivo sin propagar fallos fuera del hilo daemon
          }
        },
        "NextTools-FirewallSinkhole",
      ).apply {
        isDaemon = true
        priority = Thread.MIN_PRIORITY
      }
    drainThread = worker
    worker.start()
  }

  private fun startForegroundSafely(blockedCount: Int): Boolean =
    try {
      ensureNotificationChannel()
      val notification = buildForegroundNotification(blockedCount)
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        startForeground(
          NOTIFICATION_ID,
          notification,
          ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
        )
      } else {
        startForeground(NOTIFICATION_ID, notification)
      }
      true
    } catch (_: Throwable) {
      false
    }

  private fun ensureNotificationChannel() {
    val manager = getSystemService(NotificationManager::class.java) ?: return
    val channel =
      NotificationChannel(
        CHANNEL_ID,
        "Bloqueo de Internet",
        NotificationManager.IMPORTANCE_LOW,
      ).apply {
        description = "Mantiene sin Internet las apps elegidas sin enviar datos a servidores externos."
        setShowBadge(false)
      }
    manager.createNotificationChannel(channel)
  }

  private fun buildForegroundNotification(blockedCount: Int): Notification {
    val openAppIntent =
      Intent(this, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
      }
    val openPendingIntent =
      PendingIntent.getActivity(
        this,
        101,
        openAppIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    val stopIntent =
      Intent(this, LocalFirewallVpnService::class.java).apply {
        action = ACTION_STOP
      }
    val stopPendingIntent =
      PendingIntent.getService(
        this,
        102,
        stopIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    return NotificationCompat.Builder(this, CHANNEL_ID)
      .setSmallIcon(R.drawable.ic_stat_nexttools)
      .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
      .setContentTitle("Bloqueo de Internet activo")
      .setContentText("$blockedCount app(s) sin acceso a Internet • 100 % privado en tu teléfono")
      .setOngoing(true)
      .setSilent(true)
      .setContentIntent(openPendingIntent)
      .addAction(0, "Detener", stopPendingIntent)
      .build()
  }

  private fun tearDownTunnel(statusMessage: String?) {
    closeTunnelAndDrainOnly()
    runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
    if (statusMessage != null) {
      LocalFirewallRepository.updateRuntimeStatus(active = false, message = statusMessage)
    }
  }

  private fun closeTunnelAndDrainOnly() {
    tunnelRunning.set(false)
    runCatching { tunnelInterface?.close() }
    tunnelInterface = null
    runCatching { drainThread?.interrupt() }
    drainThread = null
  }

  companion object {
    const val ACTION_START = "com.nexttools.app.firewall.ACTION_START"
    const val ACTION_STOP = "com.nexttools.app.firewall.ACTION_STOP"
    const val EXTRA_BLOCKED_PACKAGES = "extra_blocked_packages"

    private const val CHANNEL_ID = "nexttools_firewall_channel"
    private const val NOTIFICATION_ID = 4041
    private const val TUN_DRAIN_BUFFER_BYTES = 4096
    private const val LOCAL_IPV4_SINKHOLE = "10.215.173.1"
    private const val LOCAL_IPV6_SINKHOLE = "fd00:1:fd00:1:fd00:1:fd00:1"
  }
}
