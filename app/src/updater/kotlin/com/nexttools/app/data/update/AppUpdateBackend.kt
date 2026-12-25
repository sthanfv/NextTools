package com.nexttools.app.data.update

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.net.toUri
import com.nexttools.app.BuildConfig
import com.nexttools.app.data.security.ApkBundleStageHelper
import com.nexttools.app.data.security.ApkPreInstallVerifier
import com.nexttools.app.data.security.ApkSessionInstallerEngine
import com.nexttools.app.data.security.ExternalApkArchiveInspector
import com.nexttools.app.domain.model.ExternalApkAuditSummary
import com.nexttools.app.domain.update.AppUpdateCheckOutcome
import com.nexttools.app.domain.update.AppUpdatePolicy
import com.nexttools.app.domain.update.ExternalStoreOrigin
import com.nexttools.app.domain.update.RemoteReleaseManifest
import com.nexttools.app.domain.update.RemoteUpdateVariant
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Motor seguro de actualizaciones desde GitHub (compilado únicamente en ediciones GitHub/directas;
 * excluido en tiempo de compilación con `-PplayStoreStrict=true` o `-PenableSelfUpdater=false`).
 */
class AppUpdateBackend(context: Context) {

  private val appContext = context.applicationContext

  val isSupportedInBuild: Boolean = true

  /** Detecta si NextTools fue instalada desde una tienda externa (Google Play, F-Droid u Obtainium). */
  fun detectInstallerOrigin(): ExternalStoreOrigin {
    val installerPkg =
      runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
          appContext.packageManager.getInstallSourceInfo(appContext.packageName).installingPackageName
        } else {
          @Suppress("DEPRECATION")
          appContext.packageManager.getInstallerPackageName(appContext.packageName)
        }
      }.getOrNull()
    return AppUpdatePolicy.classifyInstallerOrigin(installerPkg)
  }

  /** Indica si NextTools tiene permiso activo del sistema para abrir la ventana de actualización directa. */
  fun canInstallDirectly(): Boolean = ApkSessionInstallerEngine.canRequestPackageInstalls(appContext)

  /** Abre el interruptor oficial de Android «Instalar aplicaciones desconocidas» para NextTools. */
  fun createUnknownSourcesIntent(): Intent = ApkSessionInstallerEngine.createManageUnknownSourcesIntent(appContext)

  /** Construye un Intent seguro hacia el navegador únicamente si la URL apunta a GitHub HTTPS. */
  fun createOpenInBrowserIntent(rawUrl: String): Intent? {
    val safeUrl =
      if (AppUpdatePolicy.isAllowedHttpsUpdateUrl(rawUrl)) rawUrl.trim()
      else AppUpdatePolicy.OFFICIAL_RELEASES_PAGE_URL
    return Intent(Intent.ACTION_VIEW, safeUrl.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
  }

  /**
   * Consulta de solo lectura al archivo `version.json` del último Release en GitHub (sin cuota API),
   * con respaldo automático al endpoint oficial `/releases/latest` si el lanzamiento aún no incluye JSON.
   */
  suspend fun checkForUpdates(
    offlineModeEnabled: Boolean,
    cachedEtag: String? = null,
  ): AppUpdateCheckOutcome =
    withContext(Dispatchers.IO) {
      if (offlineModeEnabled) {
        return@withContext AppUpdateCheckOutcome.Failed(
          "Modo 100 % Offline activo: desactívalo un momento para buscar actualizaciones.",
        )
      }
      val manifestFetch = fetchTextBounded(AppUpdatePolicy.OFFICIAL_MANIFEST_URL, cachedEtag)
      val resolved: Pair<RemoteReleaseManifest, String?>? =
        when (manifestFetch) {
          is HttpFetchResult.NotModified -> {
            return@withContext AppUpdateCheckOutcome.AlreadyUpToDate(
              latestTag = "v${BuildConfig.VERSION_NAME}",
              etag = cachedEtag,
            )
          }
          is HttpFetchResult.Success -> {
            AppUpdatePolicy.parseVersionManifestJson(manifestFetch.body)?.let { it to manifestFetch.etag }
          }
          is HttpFetchResult.HttpError -> {
            if (manifestFetch.code == 404) {
              fetchFallbackGitHubRelease(cachedEtag)
            } else {
              return@withContext AppUpdateCheckOutcome.Failed(translateHttpFailure(manifestFetch.code))
            }
          }
          is HttpFetchResult.NetworkError -> {
            return@withContext AppUpdateCheckOutcome.Failed(manifestFetch.spanishMessage)
          }
        }

      val (manifest, etag) =
        resolved
          ?: return@withContext AppUpdateCheckOutcome.Failed(
            "No se pudo leer la información de la última versión publicada.",
          )

      val isNewer =
        AppUpdatePolicy.isNewerRelease(
          installedVersionCode = BuildConfig.VERSION_CODE,
          installedVersionName = BuildConfig.VERSION_NAME,
          remoteVersionCode = manifest.versionCode,
          remoteVersionName = manifest.versionName,
        )
      if (!isNewer) {
        return@withContext AppUpdateCheckOutcome.AlreadyUpToDate(
          latestTag = manifest.releaseTag,
          etag = etag,
        )
      }
      val variant = AppUpdatePolicy.selectVariantForEdition(manifest, BuildConfig.POWER_ROOT_ENABLED)
      AppUpdateCheckOutcome.UpdateAvailable(manifest = manifest, variant = variant, etag = etag)
    }

  private fun fetchFallbackGitHubRelease(cachedEtag: String?): Pair<RemoteReleaseManifest, String?>? {
    val apiResult = fetchTextBounded(AppUpdatePolicy.OFFICIAL_GITHUB_API_LATEST_URL, cachedEtag)
    if (apiResult !is HttpFetchResult.Success) return null
    val parsed = AppUpdatePolicy.parseGitHubLatestReleaseJson(apiResult.body) ?: return null
    return parsed to apiResult.etag
  }

  /**
   * Descarga el APK en caché privada confinada, verifica huella SHA-256 + firma oficial X.509
   * y prepara el resumen verificado listo para `PackageInstaller.Session`.
   */
  suspend fun downloadAndVerifyUpdateApk(
    manifest: RemoteReleaseManifest,
    variant: RemoteUpdateVariant,
    offlineModeEnabled: Boolean,
    onProgress: (Int) -> Unit,
  ): Result<ExternalApkAuditSummary> =
    withContext(Dispatchers.IO) {
      if (offlineModeEnabled) {
        return@withContext Result.failure(
          IllegalStateException("Modo 100 % Offline activo: descarga cancelada."),
        )
      }
      if (!AppUpdatePolicy.isAllowedHttpsUpdateUrl(variant.apkUrl)) {
        return@withContext Result.failure(
          SecurityException("Enlace de descarga bloqueado: no pertenece a GitHub oficial."),
        )
      }
      if (ApkSessionInstallerEngine.isInstallInFlight) {
        return@withContext Result.failure(
          IllegalStateException("Ya hay una instalación en curso. Espera a que finalice."),
        )
      }

      purgePendingUpdateCache()
      val stageRoot = File(appContext.cacheDir, STAGE_DIR_NAME).apply { mkdirs() }
      val targetFile = File(stageRoot, "${UPDATE_FILE_PREFIX}${System.nanoTime()}.apk")
      var keepFile = false

      try {
        val canonicalRoot = stageRoot.canonicalPath + File.separator
        if (!targetFile.canonicalPath.startsWith(canonicalRoot)) {
          return@withContext Result.failure(SecurityException("Ruta temporal fuera del área segura."))
        }

        val actualSha256 =
          downloadApkToFile(
            url = variant.apkUrl,
            destFile = targetFile,
            expectedSizeBytes = variant.sizeBytes,
            onProgress = onProgress,
          )
        onProgress(100)

        val auditSummary =
          ExternalApkArchiveInspector.inspectStagedApkFile(
            context = appContext,
            stagedApkFile = targetFile,
            containerSha256 = actualSha256,
            displayName = "NextTools-${manifest.releaseTag}.apk",
          ).getOrElse { err ->
            return@withContext Result.failure(err)
          }

        val installedPkg = ApkBundleStageHelper.readInstalledPackageInfo(appContext.packageManager, appContext.packageName)
        val installedCerts =
          installedPkg?.let(ApkBundleStageHelper::extractRawCertificates).orEmpty()
            .map(ApkPreInstallVerifier::computeCertSha256Fingerprint)
            .filter { it.isNotBlank() }
            .toSet()
        val candidateCerts = setOf(auditSummary.certificateSha256).filter { it.isNotBlank() }.toSet()

        val verdict =
          AppUpdatePolicy.verifyDownloadedIntegrity(
            expectedSha256 = variant.sha256,
            actualSha256 = actualSha256,
            expectedPackage = BuildConfig.APPLICATION_ID,
            actualPackage = auditSummary.auditItem.packageName,
            installedVersionCode = BuildConfig.VERSION_CODE.toLong(),
            candidateVersionCode = auditSummary.versionCode,
            installedCertFingerprints = installedCerts,
            candidateCertFingerprints = candidateCerts,
          )
        if (!verdict.isTrusted) {
          return@withContext Result.failure(
            SecurityException(verdict.blockingReasonEs ?: "La actualización no pasó la verificación de seguridad."),
          )
        }
        keepFile = true
        Result.success(auditSummary)
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (err: Exception) {
        Result.failure(err)
      } finally {
        if (!keepFile && targetFile.exists()) {
          runCatching { targetFile.delete() }
        }
      }
    }

  /** Lanza la ventana nativa de confirmación de Android conservando datos y bóveda. */
  suspend fun launchVerifiedInstall(summary: ExternalApkAuditSummary): Result<Int> =
    ApkSessionInstallerEngine.startVerifiedInstallSession(
      context = appContext,
      summary = summary,
      allowRiskySignatureOrDowngrade = false,
    )

  /** Elimina cualquier instalador de actualización temporal sobrante en `cacheDir/apk_stage/`. */
  fun purgePendingUpdateCache() {
    if (ApkSessionInstallerEngine.isInstallInFlight) return
    runCatching {
      val stageDir = File(appContext.cacheDir, STAGE_DIR_NAME)
      if (!stageDir.exists() || !stageDir.isDirectory) return@runCatching
      stageDir.listFiles()?.forEach { file ->
        if (file.isFile && file.name.startsWith(UPDATE_FILE_PREFIX)) {
          runCatching { file.delete() }
        }
      }
    }
  }

  private sealed interface HttpFetchResult {
    data class Success(val body: String, val etag: String?) : HttpFetchResult
    data object NotModified : HttpFetchResult
    data class HttpError(val code: Int) : HttpFetchResult
    data class NetworkError(val spanishMessage: String) : HttpFetchResult
  }

  private fun fetchTextBounded(startUrl: String, cachedEtag: String?): HttpFetchResult {
    var currentUrl = startUrl
    repeat(MAX_REDIRECTS + 1) {
      if (!AppUpdatePolicy.isAllowedHttpsUpdateUrl(currentUrl)) {
        return HttpFetchResult.NetworkError("Redirección bloqueada: dirección fuera de GitHub oficial.")
      }
      val conn = openSecureConnection(currentUrl, cachedEtag, acceptJson = true)
      try {
        val code = conn.responseCode
        if (code == HttpURLConnection.HTTP_NOT_MODIFIED) return HttpFetchResult.NotModified
        if (code in 301..308) {
          val location = conn.getHeaderField("Location")?.trim().orEmpty()
          if (location.isEmpty()) return HttpFetchResult.HttpError(code)
          currentUrl = resolveRedirectUrl(currentUrl, location)
          return@repeat
        }
        if (code !in 200..299) return HttpFetchResult.HttpError(code)
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8 * 1024)
        var total = 0
        conn.inputStream.use { input ->
          while (true) {
            val read = input.read(buf)
            if (read <= 0) break
            total += read
            if (total > AppUpdatePolicy.MAX_MANIFEST_BYTES) {
              return HttpFetchResult.NetworkError("Respuesta demasiado grande: descarga cancelada por seguridad.")
            }
            out.write(buf, 0, read)
          }
        }
        return HttpFetchResult.Success(
          body = out.toString(Charsets.UTF_8.name()),
          etag = conn.getHeaderField("ETag"),
        )
      } catch (_: Exception) {
        return HttpFetchResult.NetworkError("Sin conexión o tiempo de espera agotado al consultar GitHub.")
      } finally {
        conn.disconnect()
      }
    }
    return HttpFetchResult.NetworkError("Demasiadas redirecciones al consultar la actualización.")
  }

  private suspend fun downloadApkToFile(
    url: String,
    destFile: File,
    expectedSizeBytes: Long,
    onProgress: (Int) -> Unit,
  ): String {
    var currentUrl = url
    repeat(MAX_REDIRECTS + 1) {
      currentCoroutineContext().ensureActive()
      if (!AppUpdatePolicy.isAllowedHttpsUpdateUrl(currentUrl)) {
        throw SecurityException("Descarga bloqueada: el enlace redirigió fuera de GitHub oficial.")
      }
      val conn = openSecureConnection(currentUrl, cachedEtag = null, acceptJson = false)
      try {
        val code = conn.responseCode
        if (code in 301..308) {
          val location = conn.getHeaderField("Location")?.trim().orEmpty()
          check(location.isNotEmpty()) { "Redirección de descarga vacía." }
          currentUrl = resolveRedirectUrl(currentUrl, location)
          return@repeat
        }
        check(code in 200..299) { translateHttpFailure(code) }
        val contentLength = conn.contentLengthLong.takeIf { len -> len > 0L } ?: expectedSizeBytes
        if (contentLength > AppUpdatePolicy.MAX_APK_DOWNLOAD_BYTES) {
          throw SecurityException("El instalador supera el límite seguro de 20 MB.")
        }
        return streamAndHashApkResponse(conn, destFile, contentLength, onProgress)
      } finally {
        conn.disconnect()
      }
    }
    error("Demasiadas redirecciones al descargar el archivo APK.")
  }

  private suspend fun streamAndHashApkResponse(
    conn: HttpURLConnection,
    destFile: File,
    contentLength: Long,
    onProgress: (Int) -> Unit,
  ): String {
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(64 * 1024)
    var downloaded = 0L
    var checkedMagic = false
    var lastPct = -1
    conn.inputStream.use { input ->
      FileOutputStream(destFile).use { output ->
        while (true) {
          currentCoroutineContext().ensureActive()
          val read = input.read(buffer)
          if (read <= 0) break
          if (!checkedMagic) {
            if (!ExternalApkArchiveInspector.hasValidApkZipMagic(buffer, read)) {
              throw SecurityException("El archivo recibido no es un paquete APK válido.")
            }
            checkedMagic = true
          }
          downloaded += read
          if (downloaded > AppUpdatePolicy.MAX_APK_DOWNLOAD_BYTES) {
            throw SecurityException("La descarga superó el límite seguro de 20 MB.")
          }
          output.write(buffer, 0, read)
          digest.update(buffer, 0, read)
          lastPct = emitProgressIfChanged(downloaded, contentLength, lastPct, onProgress)
        }
        check(checkedMagic && downloaded >= 1024L) {
          "La descarga quedó incompleta. Intenta nuevamente."
        }
        output.flush()
      }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
  }

  private fun emitProgressIfChanged(
    downloaded: Long,
    contentLength: Long,
    lastPct: Int,
    onProgress: (Int) -> Unit,
  ): Int {
    if (contentLength <= 0L) return lastPct
    val pct = ((downloaded * 99L) / contentLength).toInt().coerceIn(0, 99)
    if (pct != lastPct) onProgress(pct)
    return pct
  }

  private fun openSecureConnection(url: String, cachedEtag: String?, acceptJson: Boolean): HttpURLConnection =
    (URL(url).openConnection() as HttpURLConnection).apply {
      instanceFollowRedirects = false
      connectTimeout = CONNECT_TIMEOUT_MS
      readTimeout = if (acceptJson) MANIFEST_READ_TIMEOUT_MS else APK_READ_TIMEOUT_MS
      requestMethod = "GET"
      setRequestProperty("User-Agent", "NextTools/${BuildConfig.VERSION_NAME}")
      if (acceptJson) {
        setRequestProperty("Accept", "application/json, application/vnd.github+json")
      }
      if (!cachedEtag.isNullOrBlank()) {
        setRequestProperty("If-None-Match", cachedEtag)
      }
    }

  private fun resolveRedirectUrl(baseUrl: String, location: String): String =
    runCatching { URI(baseUrl).resolve(location).toString() }.getOrDefault(location)

  private fun translateHttpFailure(code: Int): String =
    when (code) {
      403, 429 -> "GitHub limitó temporalmente las consultas desde esta red. Intenta más tarde."
      404 -> "Aún no hay un paquete publicado disponible para actualizar."
      in 500..599 -> "GitHub presenta un problema temporal (código $code). Intenta en unos minutos."
      else -> "No se pudo completar la consulta de actualización (código $code)."
    }

  companion object {
    private const val STAGE_DIR_NAME = "apk_stage"
    private const val UPDATE_FILE_PREFIX = "self_update_"
    private const val MAX_REDIRECTS = 4
    private const val CONNECT_TIMEOUT_MS = 8_000
    private const val MANIFEST_READ_TIMEOUT_MS = 10_000
    private const val APK_READ_TIMEOUT_MS = 30_000
  }
}
