package com.nexttools.app.data.security

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.provider.Settings
import androidx.core.net.toUri
import com.nexttools.app.BuildConfig
import com.nexttools.app.domain.model.ApkInstallSessionState
import com.nexttools.app.domain.model.ExternalApkAuditSummary
import com.nexttools.app.service.ApkInstallStatusReceiver
import java.io.File
import java.io.FileInputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext

/**
 * Motor oficial de instalación transaccional basado en [PackageInstaller.Session] (Android 8.0 – Android 16):
 * - Soporta tanto un `.apk` individual como paquetes divididos Split APK (`.apks`, `.apkm`, `.xapk`) en una sola sesión atómica.
 * - Verifica espacio, integridad de flujo (`fsync`), rutas canónicas confinadas a `cacheDir/apk_stage/`,
 *   confirmación obligatoria del usuario (`USER_ACTION_REQUIRED`) y limpieza de sesiones huérfanas (`abandonSession`).
 */
object ApkSessionInstallerEngine {

  private const val STAGE_DIR_NAME = "apk_stage"
  private const val MAX_OWN_ACTIVE_SESSIONS = 3

  private val installSessionMutex = Mutex()
  private val _sessionState = MutableStateFlow(ApkInstallSessionState())
  val sessionState: StateFlow<ApkInstallSessionState> = _sessionState.asStateFlow()

  /** Indica si existe una transferencia de sesión `PackageInstaller` en curso para bloquear purgas concurrentes. */
  val isInstallInFlight: Boolean
    get() = installSessionMutex.isLocked

  /** Indica si esta compilación incluye soporte directo `PackageInstaller` (excluido solo en `-PplayStoreStrict=true`). */
  fun isDirectInstallerEnabledInBuild(): Boolean = BuildConfig.DIRECT_INSTALLER_ENABLED

  /** Comprueba si el usuario autorizó a NextTools para solicitar instalaciones de paquetes en Android 8+. */
  fun canRequestPackageInstalls(context: Context): Boolean {
    if (!BuildConfig.DIRECT_INSTALLER_ENABLED) return false
    return runCatching { context.applicationContext.packageManager.canRequestPackageInstalls() }
      .getOrDefault(false)
  }

  /** Construye el `Intent` oficial hacia el interruptor de sistema «Instalar apps desconocidas» de NextTools. */
  fun createManageUnknownSourcesIntent(context: Context): Intent =
    Intent(
      Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
      "package:${context.packageName}".toUri(),
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

  fun resetSessionState() {
    _sessionState.value = ApkInstallSessionState()
  }

  /**
   * Abre, transfiere con verificación `fsync` y confirma una sesión `PackageInstaller.Session`
   * para los módulos previamente auditados en [summary].
   */
  suspend fun startVerifiedInstallSession(
    context: Context,
    summary: ExternalApkAuditSummary,
    allowRiskySignatureOrDowngrade: Boolean = false,
  ): Result<Int> {
    if (!installSessionMutex.tryLock()) {
      return Result.failure(IllegalStateException("Ya hay una instalación en curso. Espera a que termine."))
    }
    return try {
      executeVerifiedInstallSessionLocked(context, summary, allowRiskySignatureOrDowngrade)
    } finally {
      installSessionMutex.unlock()
    }
  }

  private suspend fun executeVerifiedInstallSessionLocked(
    context: Context,
    summary: ExternalApkAuditSummary,
    allowRiskySignatureOrDowngrade: Boolean,
  ): Result<Int> =
    withContext(Dispatchers.IO) {
      val appCtx = context.applicationContext
      if (!BuildConfig.DIRECT_INSTALLER_ENABLED) {
        return@withContext Result.failure(
          UnsupportedOperationException("El instalador directo está desactivado en la edición estricta de Play Store."),
        )
      }
      if (!canRequestPackageInstalls(appCtx)) {
        return@withContext Result.failure(
          SecurityException("Autoriza primero a NextTools en «Instalar aplicaciones desconocidas»."),
        )
      }
      if (!summary.compatibility.isCompatibleWithDevice) {
        val reason = summary.compatibility.blockingReason ?: "Este paquete no es compatible con tu teléfono."
        return@withContext Result.failure(IllegalStateException(reason))
      }
      if (!allowRiskySignatureOrDowngrade) {
        if (summary.signatureTrust == SignatureTrustStatus.FIRMA_DIFERENTE_PELIGRO) {
          return@withContext Result.failure(
            SecurityException("Instalación detenida por protección: la firma X.509 no coincide con la app instalada."),
          )
        }
        if (summary.versionTransition == VersionTransitionStatus.DOWNGRADE_RIESGOSO) {
          return@withContext Result.failure(
            IllegalStateException("El archivo es una versión anterior a la instalada (downgrade bloqueado por Android)."),
          )
        }
      }

      val canonicalStageDir = File(appCtx.cacheDir, STAGE_DIR_NAME).canonicalPath
      val verifiedFiles =
        summary.stagedApkPaths.map { rawPath ->
          val f = File(rawPath)
          if (!f.exists() || !f.isFile || f.length() <= 0L) {
            return@withContext Result.failure(
              IllegalStateException("Los archivos temporales expiraron. Vuelve a elegir el archivo APK."),
            )
          }
          if (!f.canonicalPath.startsWith("$canonicalStageDir${File.separator}")) {
            return@withContext Result.failure(SecurityException("Ruta de módulo APK fuera del área segura."))
          }
          f
        }
      if (verifiedFiles.isEmpty()) {
        return@withContext Result.failure(IllegalStateException("No hay módulos APK listos para instalar."))
      }

      val totalBytes = verifiedFiles.sumOf { it.length() }
      val installer = appCtx.packageManager.packageInstaller
      pruneExcessOwnSessions(installer)

      val params =
        PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
          setAppPackageName(summary.auditItem.packageName)
          setSize(totalBytes)
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
          }
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            setPackageSource(PackageInstaller.PACKAGE_SOURCE_LOCAL_FILE)
          }
        }

      var sessionId = -1
      try {
        sessionId = installer.createSession(params)
        _sessionState.value =
          ApkInstallSessionState(
            isInstalling = true,
            sessionId = sessionId,
            targetPackageName = summary.auditItem.packageName,
            statusMessage = "Preparando sesión segura de instalación (${verifiedFiles.size} módulo(s))...",
          )

        installer.openSession(sessionId).use { session ->
          val buffer = ByteArray(64 * 1024)
          verifiedFiles.forEachIndexed { idx, apkFile ->
            currentCoroutineContext().ensureActive()
            val expectedLen = apkFile.length()
            session.openWrite("nexttools_module_$idx.apk", 0, expectedLen).use { out ->
              FileInputStream(apkFile).use { input ->
                var written = 0L
                while (true) {
                  currentCoroutineContext().ensureActive()
                  val read = input.read(buffer)
                  if (read <= 0) break
                  out.write(buffer, 0, read)
                  written += read
                }
                if (written != expectedLen) {
                  throw IllegalStateException("Escritura incompleta en el módulo $idx ($written de $expectedLen bytes).")
                }
              }
              session.fsync(out)
            }
          }

          val explicitCallback =
            Intent(appCtx, ApkInstallStatusReceiver::class.java).apply {
              action = ApkInstallStatusReceiver.ACTION_INSTALL_STATUS
              setPackage(appCtx.packageName)
              putExtra(ApkInstallStatusReceiver.EXTRA_TARGET_PACKAGE, summary.auditItem.packageName)
              putExtra(ApkInstallStatusReceiver.EXTRA_TARGET_LABEL, summary.auditItem.appName)
            }
          val mutableFlag =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
          val pendingIntent =
            PendingIntent.getBroadcast(
              appCtx,
              sessionId and 0x0FFFFFFF,
              explicitCallback,
              PendingIntent.FLAG_UPDATE_CURRENT or mutableFlag,
            )

          session.commit(pendingIntent.intentSender)
        }
        Result.success(sessionId)
      } catch (cancelled: CancellationException) {
        if (sessionId >= 0) {
          runCatching { installer.abandonSession(sessionId) }
        }
        resetSessionState()
        throw cancelled
      } catch (err: Exception) {
        if (sessionId >= 0) {
          runCatching { installer.abandonSession(sessionId) }
        }
        val msg = err.message?.takeIf { it.isNotBlank() } ?: "No se pudo iniciar la sesión de instalación."
        _sessionState.value =
          ApkInstallSessionState(
            isInstalling = false,
            sessionId = sessionId,
            targetPackageName = summary.auditItem.packageName,
            statusMessage = msg,
            isError = true,
          )
        Result.failure(err)
      }
    }

  internal fun onPendingUserConfirmation(sessionId: Int, packageName: String?) {
    _sessionState.value =
      ApkInstallSessionState(
        isInstalling = true,
        sessionId = sessionId,
        targetPackageName = packageName,
        statusMessage = ApkPreInstallVerifier.translateInstallerStatusToSpanish(ApkPreInstallVerifier.STATUS_PENDING_USER_ACTION),
      )
  }

  internal fun onInstallCompleted(
    context: Context,
    sessionId: Int,
    packageName: String?,
    succeeded: Boolean,
    spanishMessage: String,
    purgeSynchronously: Boolean = false,
  ) {
    if (succeeded && purgeSynchronously) {
      ExternalApkArchiveInspector.purgeStagedApks(context)
    }
    _sessionState.value =
      ApkInstallSessionState(
        isInstalling = false,
        sessionId = sessionId,
        targetPackageName = packageName,
        statusMessage = spanishMessage,
        isSuccess = succeeded,
        isError = !succeeded,
      )
  }

  private fun pruneExcessOwnSessions(installer: PackageInstaller) {
    runCatching {
      val own = installer.mySessions.sortedBy { it.sessionId }
      if (own.size >= MAX_OWN_ACTIVE_SESSIONS) {
        own.dropLast(1).forEach { info ->
          runCatching { installer.abandonSession(info.sessionId) }
        }
      }
    }
  }
}
