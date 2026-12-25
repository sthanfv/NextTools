package com.nexttools.app.data.update

import android.content.Context
import android.content.Intent
import com.nexttools.app.domain.model.ExternalApkAuditSummary
import com.nexttools.app.domain.update.AppUpdateCheckOutcome
import com.nexttools.app.domain.update.ExternalStoreOrigin
import com.nexttools.app.domain.update.RemoteReleaseManifest
import com.nexttools.app.domain.update.RemoteUpdateVariant

/**
 * Stub limpio compilado exclusivamente en ediciones estrictas de Google Play (`-PplayStoreStrict=true`)
 * o F-Droid (`-PenableSelfUpdater=false`): cero código de red, descarga o instalación de APKs externos.
 */
class AppUpdateBackend(@Suppress("UNUSED_PARAMETER") context: Context) {

  val isSupportedInBuild: Boolean = false

  fun detectInstallerOrigin(): ExternalStoreOrigin = ExternalStoreOrigin.GOOGLE_PLAY

  @Suppress("FunctionOnlyReturningConstant")
  fun canInstallDirectly(): Boolean = false

  fun createUnknownSourcesIntent(): Intent = Intent()

  @Suppress("FunctionOnlyReturningConstant")
  fun createOpenInBrowserIntent(@Suppress("UNUSED_PARAMETER") rawUrl: String): Intent? = null

  suspend fun checkForUpdates(
    @Suppress("UNUSED_PARAMETER") offlineModeEnabled: Boolean,
    @Suppress("UNUSED_PARAMETER") cachedEtag: String? = null,
  ): AppUpdateCheckOutcome =
    AppUpdateCheckOutcome.Failed(
      "Esta edición gestiona sus actualizaciones exclusivamente desde su tienda oficial.",
    )

  suspend fun downloadAndVerifyUpdateApk(
    @Suppress("UNUSED_PARAMETER") manifest: RemoteReleaseManifest,
    @Suppress("UNUSED_PARAMETER") variant: RemoteUpdateVariant,
    @Suppress("UNUSED_PARAMETER") offlineModeEnabled: Boolean,
    @Suppress("UNUSED_PARAMETER") onProgress: (Int) -> Unit,
  ): Result<ExternalApkAuditSummary> =
    Result.failure(
      UnsupportedOperationException("Actualización directa desactivada en esta edición."),
    )

  suspend fun launchVerifiedInstall(
    @Suppress("UNUSED_PARAMETER") summary: ExternalApkAuditSummary,
  ): Result<Int> =
    Result.failure(
      UnsupportedOperationException("Actualización directa desactivada en esta edición."),
    )

  fun purgePendingUpdateCache() = Unit
}
