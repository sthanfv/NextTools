package com.nexttools.app.data.security

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Utilidades de E/S segura, metadatos `PackageManager` y extracción de certificados X.509
 * para el inspector transaccional [ExternalApkArchiveInspector].
 */
internal object ApkBundleStageHelper {

  suspend fun copyAndHashBoundedStream(
    context: Context,
    uri: Uri,
    destFile: File,
    maxBytes: Long,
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
            if (!ExternalApkArchiveInspector.hasValidApkZipMagic(buffer, read)) return null
            checkedMagic = true
          }
          total += read
          if (total > maxBytes) return null
          out.write(buffer, 0, read)
          digest.update(buffer, 0, read)
        }
        if (!checkedMagic || total < 32L) return null
        out.flush()
        return total to digest.digest().joinToString("") { "%02x".format(it) }
      }
    }
  }

  fun extractLongVersionCode(pkgInfo: PackageInfo): Long =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) pkgInfo.longVersionCode
    else {
      @Suppress("DEPRECATION")
      pkgInfo.versionCode.toLong()
    }

  fun readArchivePackageInfo(pm: PackageManager, archivePath: String): PackageInfo? =
    runCatching {
      val flags =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
          PackageManager.GET_PERMISSIONS or PackageManager.GET_SIGNING_CERTIFICATES
        } else {
          @Suppress("DEPRECATION")
          PackageManager.GET_PERMISSIONS or PackageManager.GET_SIGNATURES
        }
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        pm.getPackageArchiveInfo(archivePath, PackageManager.PackageInfoFlags.of(flags.toLong()))
      } else {
        @Suppress("DEPRECATION")
        pm.getPackageArchiveInfo(archivePath, flags)
      }
    }.getOrNull()

  fun readInstalledPackageInfo(pm: PackageManager, packageName: String): PackageInfo? =
    runCatching {
      val flags =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
          PackageManager.GET_PERMISSIONS or PackageManager.GET_SIGNING_CERTIFICATES
        } else {
          @Suppress("DEPRECATION")
          PackageManager.GET_PERMISSIONS or PackageManager.GET_SIGNATURES
        }
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(flags.toLong()))
      } else {
        @Suppress("DEPRECATION")
        pm.getPackageInfo(packageName, flags)
      }
    }.getOrNull()

  fun extractRawCertificates(pkgInfo: PackageInfo): List<ByteArray> =
    runCatching {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        val info = pkgInfo.signingInfo ?: return emptyList()
        buildList {
          info.apkContentsSigners?.forEach { add(it.toByteArray()) }
          info.signingCertificateHistory?.forEach { add(it.toByteArray()) }
        }
      } else {
        @Suppress("DEPRECATION")
        pkgInfo.signatures?.map { it.toByteArray() }.orEmpty()
      }
    }.getOrDefault(emptyList())

  fun resolveDisplayName(context: Context, uri: Uri): String? =
    runCatching {
      context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0) else null
      }
    }.getOrNull()
}
