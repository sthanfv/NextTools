package com.nexttools.app.data.security

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import com.nexttools.app.core.execution.ResourceBudget
import com.nexttools.app.domain.model.AppSecurityAuditItem
import com.nexttools.app.domain.model.ExternalApkAuditSummary
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Inspector 100 % local y sin conexión para analizar archivos instaladores `.apk` recibidos por
 * *"Abrir con..."*, *Hoja de compartir* o selector SAF **antes** de que el usuario los instale.
 *
 * Seguridad y privacidad:
 * - Valida cabecera mágica ZIP (`PK\x03\x04`) y limita la copia temporal a `250 MB` anti-DoS.
 * - Calcula el hash `SHA-256` en streaming durante la misma lectura y borra siempre el archivo temporal en `finally`.
 */
object ExternalApkArchiveInspector {

  const val MAX_EXTERNAL_APK_BYTES = 250L * 1024L * 1024L
  private const val MAX_FILE_NAME_LEN = 80
  private val SAFE_FILE_NAME_REGEX = Regex("[^A-Za-z0-9._ -]")

  /** Verifica si los primeros bytes corresponden a un contenedor ZIP/APK válido (`PK\x03\x04`). */
  fun hasValidApkZipMagic(headerBytes: ByteArray, length: Int = headerBytes.size): Boolean =
    length >= 4 &&
      headerBytes[0] == 0x50.toByte() &&
      headerBytes[1] == 0x4B.toByte() &&
      headerBytes[2] == 0x03.toByte() &&
      headerBytes[3] == 0x04.toByte()

  /** Sanitiza el nombre visible del archivo `.apk` contra saltos de ruta y caracteres de control. */
  fun sanitizeApkDisplayName(rawName: String?): String {
    if (rawName.isNullOrBlank()) return "instalador.apk"
    val base = rawName.substringAfterLast('/').substringAfterLast('\\')
    val clean = base.replace("..", "").replace(SAFE_FILE_NAME_REGEX, "_").trim().trim('.').take(MAX_FILE_NAME_LEN)
    if (clean.isBlank()) return "instalador.apk"
    return if (clean.endsWith(".apk", ignoreCase = true)) clean else "$clean.apk"
  }

  /**
   * Analiza un archivo `.apk` externo desde un [Uri] `content://` devolviendo permisos delicados,
   * certificado de depuración, SDKs rastreadores, nivel de riesgo y hash SHA-256 sin instalarlo.
   */
  suspend fun inspectApkUri(
    context: Context,
    uri: Uri,
    budgetProvider: () -> ResourceBudget = { ResourceBudget.normal() },
  ): Result<ExternalApkAuditSummary> =
    withContext(Dispatchers.IO) {
      val appCtx = context.applicationContext
      val fileName = sanitizeApkDisplayName(resolveDisplayName(appCtx, uri))
      val workDir = File(appCtx.cacheDir, "apk_inspect").apply { mkdirs() }
      val tempFile = File(workDir, "inspect_${System.nanoTime()}.apk")

      try {
        val canonicalDir = workDir.canonicalPath
        val canonicalTemp = tempFile.canonicalPath
        if (!canonicalTemp.startsWith("$canonicalDir${File.separator}")) {
          return@withContext Result.failure(SecurityException("Ruta temporal inválida"))
        }

        val (totalBytes, sha256) = copyAndHashBoundedApk(appCtx, uri, tempFile)
          ?: return@withContext Result.failure(
            IllegalArgumentException("El archivo no es un APK válido o supera el límite de 250 MB."),
          )

        val pm = appCtx.packageManager
        val pkgInfo = readArchivePackageInfo(pm, tempFile.absolutePath)
          ?: return@withContext Result.failure(
            IllegalArgumentException("Android no pudo leer la estructura interna de este archivo APK."),
          )

        val appInfo = pkgInfo.applicationInfo
        appInfo?.apply {
          sourceDir = tempFile.absolutePath
          publicSourceDir = tempFile.absolutePath
        }
        val label =
          appInfo?.let { runCatching { pm.getApplicationLabel(it).toString() }.getOrNull() }
            ?.takeIf { it.isNotBlank() }
            ?: pkgInfo.packageName
        val versionName = pkgInfo.versionName?.takeIf { it.isNotBlank() } ?: "Sin versión"
        val targetSdk = appInfo?.targetSdkVersion ?: 0
        val isDebugFlag = appInfo != null && (appInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        val isDebugCert = isSignedWithDebugCert(pkgInfo)
        val requestedPerms = pkgInfo.requestedPermissions?.toList().orEmpty()
        val dangerousPerms = AppSecurityScannerRepository.extractSensitivePermissions(requestedPerms)
        val trackers =
          runCatching {
            ApkTrackerSignatureScanner.scanApkFilesForTrackers(listOf(tempFile.absolutePath), budgetProvider)
          }.getOrDefault(emptyList())

        val evaluation =
          AppSecurityScannerRepository.evaluateRiskProfile(
            isSystemApp = false,
            isSideloaded = true,
            isDebugSigned = isDebugCert || isDebugFlag,
            dangerousPerms = dangerousPerms,
            trackers = trackers,
            sha256 = sha256,
            targetSdk = targetSdk,
          )
        val isAlreadyInstalled =
          runCatching {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(pkgInfo.packageName, 0) != null
          }.getOrDefault(false)

        val auditItem =
          AppSecurityAuditItem(
            appName = label,
            packageName = pkgInfo.packageName,
            isSystemApp = false,
            installerLabel = "Archivo APK sin instalar ($versionName)",
            isSideloaded = true,
            isDebugSigned = isDebugCert || isDebugFlag,
            apkSha256 = sha256,
            targetSdk = targetSdk,
            totalApkSizeMb = totalBytes.toFloat() / (1024f * 1024f),
            dangerousPermissions = dangerousPerms,
            detectedTrackers = trackers,
            riskReasons = evaluation.reasons,
            riskLevel = evaluation.level,
            riskScore = evaluation.score,
          )

        Result.success(
          ExternalApkAuditSummary(
            fileName = fileName,
            versionName = versionName,
            alreadyInstalledOnDevice = isAlreadyInstalled,
            auditItem = auditItem,
          ),
        )
      } catch (err: Exception) {
        Result.failure(err)
      } finally {
        runCatching { if (tempFile.exists()) tempFile.delete() }
      }
    }

  private suspend fun copyAndHashBoundedApk(
    context: Context,
    uri: Uri,
    destFile: File,
  ): Pair<Long, String>? {
    val input = context.contentResolver.openInputStream(uri) ?: return null
    input.use { stream ->
      FileOutputStream(destFile).use { out ->
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        var checkedMagic = false
        while (true) {
          currentCoroutineContext().ensureActive()
          val read = stream.read(buffer)
          if (read <= 0) break
          if (!checkedMagic) {
            if (!hasValidApkZipMagic(buffer, read)) return null
            checkedMagic = true
          }
          total += read
          if (total > MAX_EXTERNAL_APK_BYTES) return null
          out.write(buffer, 0, read)
          digest.update(buffer, 0, read)
        }
        if (!checkedMagic || total < 32L) return null
        out.flush()
        val sha256 = digest.digest().joinToString("") { "%02x".format(it) }
        return total to sha256
      }
    }
  }

  private fun readArchivePackageInfo(pm: PackageManager, archivePath: String): PackageInfo? =
    runCatching {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val flags =
          (PackageManager.GET_PERMISSIONS or PackageManager.GET_SIGNING_CERTIFICATES).toLong()
        pm.getPackageArchiveInfo(archivePath, PackageManager.PackageInfoFlags.of(flags))
      } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        @Suppress("DEPRECATION")
        pm.getPackageArchiveInfo(
          archivePath,
          PackageManager.GET_PERMISSIONS or PackageManager.GET_SIGNING_CERTIFICATES,
        )
      } else {
        @Suppress("DEPRECATION")
        pm.getPackageArchiveInfo(
          archivePath,
          PackageManager.GET_PERMISSIONS or PackageManager.GET_SIGNATURES,
        )
      }
    }.getOrNull()

  private fun isSignedWithDebugCert(pkgInfo: PackageInfo): Boolean =
    runCatching {
      val certBytesList =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
          val info = pkgInfo.signingInfo ?: return false
          buildList {
            info.apkContentsSigners?.forEach { add(it.toByteArray()) }
            info.signingCertificateHistory?.forEach { add(it.toByteArray()) }
          }
        } else {
          @Suppress("DEPRECATION")
          pkgInfo.signatures?.map { it.toByteArray() }.orEmpty()
        }
      if (certBytesList.isEmpty()) return false
      val factory = CertificateFactory.getInstance("X.509")
      certBytesList.any { raw ->
        val cert = factory.generateCertificate(ByteArrayInputStream(raw)) as? X509Certificate
        cert?.subjectX500Principal?.name.orEmpty().contains("CN=Android Debug", ignoreCase = true)
      }
    }.getOrDefault(false)

  private fun resolveDisplayName(context: Context, uri: Uri): String? =
    runCatching {
      context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0) else null
      }
    }.getOrNull()
}
