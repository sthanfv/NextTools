package com.nexttools.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import androidx.core.app.NotificationCompat
import com.nexttools.app.MainActivity
import com.nexttools.app.R
import com.nexttools.app.core.notification.NotificationActionReceiver
import com.nexttools.app.data.network.LocalFirewallRepository
import java.io.FileInputStream
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Servicio local de cortafuegos por aplicación basado en [VpnService] (Capa 4 — Nivel 1 sin Root).
 *
 * Blindaje forense y estabilidad Android:
 * - Solo las aplicaciones bloqueadas se añaden con `addAllowedApplication(pkg)`; el resto no pasa por el túnel.
 * - Ante reinicio por gestor de batería OEM (`START_STICKY` con `intent == null`), carga las reglas
 *   persistidas fuera del hilo principal sin provocar ANR.
 * - Evita doble cierre de descriptor TUN: solo `tunnelInterface?.close()` cierra el FD nativo.
 * - El botón "Detener" de la notificación utiliza un BroadcastReceiver interno para evitar fallos
 *   de inicio de servicio en segundo plano en Android 12–16.
 */
class LocalFirewallVpnService : VpnService() {

  @Volatile private var tunnelInterface: ParcelFileDescriptor? = null
  @Volatile private var drainThread: Thread? = null
  private val tunnelRunning = AtomicBoolean(false)
  private val serviceDestroyed = AtomicBoolean(false)
  private val mainHandler = Handler(Looper.getMainLooper())
  private val persistenceExecutor =
    Executors.newSingleThreadExecutor { runnable ->
      Thread(runnable, "NextTools-FirewallConfig").apply { isDaemon = true }
    }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    serviceDestroyed.set(false)
    if (intent?.action == ACTION_STOP) {
      LocalFirewallRepository.persistDesiredActive(applicationContext, false)
      tearDownTunnel("Bloqueo de Internet detenido.")
      stopSelf()
      return START_NOT_STICKY
    }

    val explicitPackages = intent?.getStringArrayListExtra(EXTRA_BLOCKED_PACKAGES)?.toSet()
    val inMemoryPackages = LocalFirewallRepository.currentBlockedPackages()
    val immediatePackages = explicitPackages ?: inMemoryPackages.takeIf { it.isNotEmpty() }

    if (immediatePackages != null) {
      return applyPackagesAndStartTunnel(immediatePackages)
    }

    // Rehidratación tras reinicio START_STICKY del sistema: promueve FGS inmediato y lee disco fuera de Main
    if (!startForegroundSafely(0)) {
      tearDownTunnel("Android pidió abrir NextTools para activar el bloqueo de Internet. Inténtalo de nuevo.")
      stopSelf()
      return START_NOT_STICKY
    }
    persistenceExecutor.execute {
      val persisted = LocalFirewallRepository.loadPersistedBlockedPackages(applicationContext)
      mainHandler.post {
        if (!serviceDestroyed.get()) {
          applyPackagesAndStartTunnel(persisted)
        }
      }
    }
    return START_STICKY
  }

  private fun applyPackagesAndStartTunnel(requestedPackages: Set<String>): Int {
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
      tearDownTunnel("Android pidió abrir NextTools para activar el bloqueo de Internet. Inténtalo de nuevo.")
      stopSelf()
      return START_NOT_STICKY
    }
    val established = establishSinkholeTunnel(safePackages)
    return if (established) START_STICKY else START_NOT_STICKY
  }

  override fun onRevoke() {
    tearDownTunnel("El bloqueo de Internet se detuvo porque otra app de conexión privada tomó el control.")
    stopSelf()
    super.onRevoke()
  }

  override fun onDestroy() {
    serviceDestroyed.set(true)
    tearDownTunnel(null)
    runCatching { persistenceExecutor.shutdownNow() }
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
    if (appliedCount != blockedPackages.size) {
      startForegroundSafely(appliedCount)
    }
    LocalFirewallRepository.updateRuntimeStatus(
      active = true,
      message = formatFirewallActiveMessage(appliedCount = appliedCount, requestedCount = blockedPackages.size),
    )
    return true
  }

  private fun startSinkholeDrainLoop(pfd: ParcelFileDescriptor) {
    tunnelRunning.set(true)
    val blockedPackets = AtomicLong(0L)
    var lastReportedAtMs = 0L
    val worker =
      Thread(
        {
          val buffer = ByteArray(TUN_DRAIN_BUFFER_BYTES)
          // No usar .use{} sobre FileInputStream(pfd.fileDescriptor): el propietario único del FD es tunnelInterface
          val input = FileInputStream(pfd.fileDescriptor)
          try {
            while (tunnelRunning.get() && !Thread.currentThread().isInterrupted) {
              val read = input.read(buffer)
              if (read < 0) break
              if (read > 0) {
                val total = blockedPackets.incrementAndGet()
                val now = System.currentTimeMillis()
                if (total == 1L || total % 10L == 0L || now - lastReportedAtMs >= 2000L) {
                  lastReportedAtMs = now
                  LocalFirewallRepository.updateBlockedPacketsCount(total)
                }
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
        REQUEST_CODE_OPEN_APP,
        openAppIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    val stopIntent =
      Intent(this, NotificationActionReceiver::class.java).apply {
        action = NotificationActionReceiver.ACTION_STOP_FIREWALL
      }
    val stopPendingIntent =
      PendingIntent.getBroadcast(
        this,
        REQUEST_CODE_STOP_FIREWALL,
        stopIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    val bodyText =
      if (blockedCount > 0) "$blockedCount app(s) sin acceso a Internet • 100 % privado en tu teléfono"
      else "Restaurando reglas locales del cortafuegos..."

    return NotificationCompat.Builder(this, CHANNEL_ID)
      .setSmallIcon(R.drawable.ic_stat_nexttools)
      .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
      .setContentTitle("Bloqueo de Internet activo")
      .setContentText(bodyText)
      .setOngoing(true)
      .setSilent(true)
      .setContentIntent(openPendingIntent)
      .addAction(0, "Detener", stopPendingIntent)
      .build()
  }

  private fun tearDownTunnel(statusMessage: String?) {
    closeTunnelAndDrainOnly()
    runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
    LocalFirewallRepository.updateRuntimeStatus(
      active = false,
      message = statusMessage ?: "Bloqueo de Internet detenido por el sistema.",
    )
  }

  private fun closeTunnelAndDrainOnly() {
    tunnelRunning.set(false)
    val activeInterface = tunnelInterface
    tunnelInterface = null
    runCatching { activeInterface?.close() }
    val worker = drainThread
    drainThread = null
    runCatching { worker?.interrupt() }
    runCatching { worker?.join(DRAIN_JOIN_TIMEOUT_MS) }
  }

  companion object {
    const val ACTION_START = "com.nexttools.app.firewall.ACTION_START"
    const val ACTION_STOP = "com.nexttools.app.firewall.ACTION_STOP"
    const val EXTRA_BLOCKED_PACKAGES = "extra_blocked_packages"

    private const val CHANNEL_ID = "nexttools_firewall_channel"
    private const val NOTIFICATION_ID = 4041
    private const val REQUEST_CODE_OPEN_APP = 201
    private const val REQUEST_CODE_STOP_FIREWALL = 202
    private const val DRAIN_JOIN_TIMEOUT_MS = 250L
    private const val TUN_DRAIN_BUFFER_BYTES = 4096
    private const val LOCAL_IPV4_SINKHOLE = "10.215.173.1"
    private const val LOCAL_IPV6_SINKHOLE = "fd00:1:fd00:1:fd00:1:fd00:1"

    /**
     * Construye el mensaje exacto del cortafuegos activo diferenciando si todas las apps seleccionadas
     * siguen instaladas o si alguna fue desinstalada/omitida al aplicar el túnel.
     */
    fun formatFirewallActiveMessage(appliedCount: Int, requestedCount: Int): String {
      val safeApplied = appliedCount.coerceAtLeast(0)
      val safeRequested = requestedCount.coerceAtLeast(safeApplied)
      val skipped = safeRequested - safeApplied
      return if (skipped == 0) {
        "Bloqueo activo: $safeApplied app(s) sin acceso a Internet (todo ocurre en tu teléfono)."
      } else {
        "Bloqueo activo: $safeApplied de $safeRequested app(s) sin acceso a Internet ($skipped desinstaladas u omitidas)."
      }
    }
  }
}
