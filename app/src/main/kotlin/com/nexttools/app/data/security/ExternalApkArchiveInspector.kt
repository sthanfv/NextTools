package com.nexttools.app.data.security

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import com.nexttools.app.core.execution.ResourceBudget
import com.nexttools.app.core.share.IncomingShareIntentResolver
import com.nexttools.app.domain.model.AppSecurityAuditItem
import com.nexttools.app.domain.model.ExternalApkAuditSummary
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Inspector y preparador transaccional 100 % offline para archivos `.apk` individuales y contenedores
 * Split APK (`.apks`, `.apkm`, `.xapk`) antes de abrir una sesión oficial `PackageInstaller.Session`:
 * - Verifica cabecera mágica ZIP (`PK\x03\x04`), límites anti-ZipBomb (`350 MB` / máx. `32` splits) y rutas canónicas.
 * - Calcula huella `SHA-256` del contenedor en una sola lectura streaming de 64 KB.
 * - Audita firma X.509 contra la app instalada, protección anti-downgrade, `minSdk`, ABI nativo (`lib/<abi>`),
 *   permisos nuevos agregados por una actualización y SDKs rastreadores DEX/ZIP.
 */
object ExternalApkArchiveInspector {

  const val MAX_EXTERNAL_APK_BYTES = 350L * 1024L * 1024L
  const val MAX_SPLIT_ENTRIES = 32
  private const val STAGE_DIR_NAME = "apk_stage"
  private const val MAX_FILE_NAME_LEN = 80
  private val SAFE_FILE_NAME_REGEX = Regex("[^A-Za-z0-9._ -]")
  private val ALLOWED_EXTENSIONS = listOf(".apk", ".apks", ".apkm", ".xapk")

  /** Verifica si los primeros bytes corresponden a un contenedor ZIP/APK válido (`PK\x03\x04`). */
  fun hasValidApkZipMagic(headerBytes: ByteArray, length: Int = headerBytes.size): Boolean =
    length >= 4 &&
      headerBytes[0] == 0x50.toByte() &&
      headerBytes[1] == 0x4B.toByte() &&
      headerBytes[2] == 0x03.toByte() &&
      headerBytes[3] == 0x04.toByte()

  /** Sanitiza el nombre visible del paquete conservando extensiones `.apk`, `.apks`, `.apkm` o `.xapk`. */
  fun sanitizeApkDisplayName(rawName: String?): String {
    if (rawName.isNullOrBlank()) return "instalador.apk"
    val base = rawName.substringAfterLast('/').substringAfterLast('\\')
    val clean = base.replace("..", "").replace(SAFE_FILE_NAME_REGEX, "_").trim().trim('.').take(MAX_FILE_NAME_LEN)
    if (clean.isBlank()) return "instalador.apk"
    val hasValidExt = ALLOWED_EXTENSIONS.any { clean.endsWith(it, ignoreCase = true) }
    return if (hasValidExt) clean else "$clean.apk"
  }

  /** Elimina cualquier archivo temporal preparado para instalación en `cacheDir/apk_stage/`. */
  fun purgeStagedApks(context: Context) {
    runCatching {
      val dir = File(context.applicationContext.cacheDir, STAGE_DIR_NAME)
      if (dir.exists()) {
        dir.listFiles()?.forEach { f -> runCatching { f.deleteRecursively() } }
      }
    }
  }

  /**
   * Analiza y prepara un archivo `.apk` o paquete Split desde un [Uri] `content://` devolviendo
   * la radiografía completa de seguridad, firma X.509 y compatibilidad lista para `PackageInstaller`.
   */
  suspend fun inspectApkUri(
    context: Context,
    uri: Uri,
    budgetProvider: () -> ResourceBudget = { ResourceBudget.normal() },
  ): Result<ExternalApkAuditSummary> =
    withContext(Dispatchers.IO) {
      if (ApkSessionInstallerEngine.isInstallInFlight) {
        return@withContext Result.failure(
          IllegalStateException("Espera a que termine la instalación en curso antes de analizar otro paquete."),
        )
      }
      val appCtx = context.applicationContext
      purgeStagedApks(appCtx)

      val fileName = sanitizeApkDisplayName(ApkBundleStageHelper.resolveDisplayName(appCtx, uri))
      val rootStageDir = File(appCtx.cacheDir, STAGE_DIR_NAME).apply { mkdirs() }
      val stageDir = File(rootStageDir, "job_${System.nanoTime()}").apply { mkdirs() }
      val rawSourceFile = File(stageDir, "source_${System.nanoTime()}.pkg")
      var keepStagedForInstall = false

      try {
        val canonicalDir = stageDir.canonicalPath
        if (!rawSourceFile.canonicalPath.startsWith("$canonicalDir${File.separator}")) {
          return@withContext Result.failure(SecurityException("Ruta temporal inválida"))
        }

        val (_, containerSha256) = ApkBundleStageHelper.copyAndHashBoundedStream(appCtx, uri, rawSourceFile, MAX_EXTERNAL_APK_BYTES)
          ?: return@withContext Result.failure(
            IllegalArgumentException("El archivo no es un paquete APK/Split válido o supera 350 MB."),
          )

        val unpacked = unpackOrAdoptStagedApks(rawSourceFile, stageDir, canonicalDir)
          ?: return@withContext Result.failure(
            IllegalArgumentException("El contenedor no incluye módulos APK válidos o excede los límites de seguridad."),
          )

        val pm = appCtx.packageManager
        val parsedSplits = unpacked.apkFiles.mapNotNull { file ->
          ApkBundleStageHelper.readArchivePackageInfo(pm, file.absolutePath)?.let { file to it }
        }
        if (parsedSplits.isEmpty()) {
          return@withContext Result.failure(
            IllegalArgumentException("Android no pudo leer el manifiesto de este paquete APK."),
          )
        }

        // El APK base es el que contiene applicationInfo válido (o el de mayor tamaño si varios lo exponen)
        val (baseFile, basePkgInfo) =
          parsedSplits.sortedByDescending { (f, _) -> f.length() }
            .firstOrNull { (_, info) -> info.applicationInfo != null }
            ?: parsedSplits.first()

        val summary =
          buildPreInstallSummary(
            pm = pm,
            fileName = fileName,
            containerSha256 = containerSha256,
            baseFile = baseFile,
            basePkgInfo = basePkgInfo,
            allApkFiles = unpacked.apkFiles,
            isSplitBundle = unpacked.isSplitBundle,
            nativeAbis = unpacked.detectedAbis,
            hasObbFiles = unpacked.hasObbEntries,
            budgetProvider = budgetProvider,
          ).copy(
            sourceUriString = uri.toString().takeIf { IncomingShareIntentResolver.isSafeShareUri(it) },
          )
        keepStagedForInstall = true
        Result.success(summary)
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (err: Exception) {
        Result.failure(err)
      } finally {
        if (rawSourceFile.exists() && rawSourceFile.name.endsWith(".pkg")) {
          runCatching { rawSourceFile.delete() }
        }
        if (!keepStagedForInstall) {
          runCatching { stageDir.deleteRecursively() }
        }
      }
    }

  /**
   * Audita un archivo `.apk` ya descargado dentro de `cacheDir/apk_stage/` reutilizando
   * la verificación completa de manifiesto, firma X.509, anti-downgrade y compatibilidad ABI/SDK.
   */
  internal suspend fun inspectStagedApkFile(
    context: Context,
    stagedApkFile: File,
    containerSha256: String,
    displayName: String = "NextTools-actualizacion.apk",
    budgetProvider: () -> ResourceBudget = { ResourceBudget.normal() },
  ): Result<ExternalApkAuditSummary> =
    withContext(Dispatchers.IO) {
      val appCtx = context.applicationContext
      val canonicalRoot = File(appCtx.cacheDir, STAGE_DIR_NAME).canonicalPath
      if (!stagedApkFile.exists() || !stagedApkFile.canonicalPath.startsWith("$canonicalRoot${File.separator}")) {
        return@withContext Result.failure(SecurityException("Archivo de actualización fuera del área segura."))
      }
      val abis =
        runCatching {
          ZipFile(stagedApkFile).use { zip ->
            ApkPreInstallVerifier.extractNativeAbisFromZipEntries(zip.entries().asSequence().map { it.name })
          }
        }.getOrElse {
          return@withContext Result.failure(IllegalArgumentException("El archivo descargado no es un APK válido."))
        }
      val pm = appCtx.packageManager
      val pkgInfo =
        ApkBundleStageHelper.readArchivePackageInfo(pm, stagedApkFile.absolutePath)
          ?: return@withContext Result.failure(
            IllegalArgumentException("Android no pudo leer el manifiesto del APK descargado."),
          )
      val summary =
        buildPreInstallSummary(
          pm = pm,
          fileName = sanitizeApkDisplayName(displayName),
          containerSha256 = containerSha256,
          baseFile = stagedApkFile,
          basePkgInfo = pkgInfo,
          allApkFiles = listOf(stagedApkFile),
          isSplitBundle = false,
          nativeAbis = abis,
          hasObbFiles = false,
          budgetProvider = budgetProvider,
        )
      Result.success(summary)
    }

  private data class UnpackedStageResult(
    val apkFiles: List<File>,
    val isSplitBundle: Boolean,
    val detectedAbis: Set<String>,
    val hasObbEntries: Boolean,
  )

  private suspend fun unpackOrAdoptStagedApks(
    rawSource: File,
    stageDir: File,
    canonicalStageDir: String,
  ): UnpackedStageResult? {
    var standaloneAbis: Set<String>? = null
    val splitResult: UnpackedStageResult? =
      ZipFile(rawSource).use { zip ->
        val entries = zip.entries().asSequence().toList()
        val hasRootManifest = entries.any { it.name == "AndroidManifest.xml" }
        val innerApkEntries =
          entries.filter { !it.isDirectory && it.name.endsWith(".apk", ignoreCase = true) }

        if (hasRootManifest || innerApkEntries.isEmpty()) {
          if (!hasRootManifest) return null
          standaloneAbis = ApkPreInstallVerifier.extractNativeAbisFromZipEntries(entries.asSequence().map { it.name })
          null
        } else {
          if (innerApkEntries.size > MAX_SPLIT_ENTRIES) return null
          val hasObb = entries.any { !it.isDirectory && it.name.endsWith(".obb", ignoreCase = true) }
          val extracted = mutableListOf<File>()
          val allAbis = linkedSetOf<String>()
          var cumulativeBytes = 0L
          val buf = ByteArray(64 * 1024)

          innerApkEntries.forEachIndexed { idx, entry ->
            currentCoroutineContext().ensureActive()
            val out = File(stageDir, "split_${idx}.apk")
            if (!out.canonicalPath.startsWith("$canonicalStageDir${File.separator}")) return null
            zip.getInputStream(entry).use { input ->
              FileOutputStream(out).use { output ->
                var checkedHeader = false
                while (true) {
                  currentCoroutineContext().ensureActive()
                  val read = input.read(buf)
                  if (read <= 0) break
                  if (!checkedHeader) {
                    if (!hasValidApkZipMagic(buf, read)) return null
                    checkedHeader = true
                  }
                  cumulativeBytes += read
                  if (cumulativeBytes > MAX_EXTERNAL_APK_BYTES) return null
                  output.write(buf, 0, read)
                }
                if (!checkedHeader) return null
                output.flush()
              }
            }
            ZipFile(out).use { splitZip ->
              val splitNames = splitZip.entries().asSequence().map { it.name }
              allAbis += ApkPreInstallVerifier.extractNativeAbisFromZipEntries(splitNames)
            }
            extracted += out
          }
          UnpackedStageResult(
            apkFiles = extracted,
            isSplitBundle = extracted.size > 1,
            detectedAbis = allAbis,
            hasObbEntries = hasObb,
          )
        }
      }

    val singleAbis = standaloneAbis
    if (singleAbis != null) {
      val adopted = File(stageDir, "base.apk")
      if (!rawSource.renameTo(adopted)) {
        rawSource.copyTo(adopted, overwrite = true)
        runCatching { rawSource.delete() }
      }
      return UnpackedStageResult(listOf(adopted), isSplitBundle = false, detectedAbis = singleAbis, hasObbEntries = false)
    }
    return splitResult
  }

  private suspend fun buildPreInstallSummary(
    pm: PackageManager,
    fileName: String,
    containerSha256: String,
    baseFile: File,
    basePkgInfo: PackageInfo,
    allApkFiles: List<File>,
    isSplitBundle: Boolean,
    nativeAbis: Set<String>,
    hasObbFiles: Boolean,
    budgetProvider: () -> ResourceBudget,
  ): ExternalApkAuditSummary {
    val appInfo = basePkgInfo.applicationInfo
    appInfo?.apply {
      sourceDir = baseFile.absolutePath
      publicSourceDir = baseFile.absolutePath
    }
    val label =
      appInfo?.let { runCatching { pm.getApplicationLabel(it).toString() }.getOrNull() }
        ?.takeIf { it.isNotBlank() }
        ?: basePkgInfo.packageName
    val versionName = basePkgInfo.versionName?.takeIf { it.isNotBlank() } ?: "Sin versión"
    val versionCode = ApkBundleStageHelper.extractLongVersionCode(basePkgInfo)
    val minSdk = appInfo?.minSdkVersion ?: 0
    val targetSdk = appInfo?.targetSdkVersion ?: 0
    val isDebugFlag = appInfo != null && (appInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0

    val candidateRawCerts = ApkBundleStageHelper.extractRawCertificates(basePkgInfo)
    val candidateFingerprints = candidateRawCerts.map(ApkPreInstallVerifier::computeCertSha256Fingerprint).filter { it.isNotBlank() }.toSet()
    val primaryCertFp = candidateFingerprints.firstOrNull().orEmpty()
    val certSubject = candidateRawCerts.firstOrNull()?.let(ApkPreInstallVerifier::extractCertificateSubject).orEmpty()
    val isDebugCert = certSubject.contains("CN=Android Debug", ignoreCase = true)

    val installedPkgInfo = ApkBundleStageHelper.readInstalledPackageInfo(pm, basePkgInfo.packageName)
    val isAlreadyInstalled = installedPkgInfo != null
    val installedVerCode = installedPkgInfo?.let(ApkBundleStageHelper::extractLongVersionCode)
    val installedVerName = installedPkgInfo?.versionName
    val installedFingerprints =
      installedPkgInfo?.let(ApkBundleStageHelper::extractRawCertificates).orEmpty()
        .map(ApkPreInstallVerifier::computeCertSha256Fingerprint)
        .filter { it.isNotBlank() }
        .toSet()

    val requestedPerms = basePkgInfo.requestedPermissions?.toList().orEmpty()
    val dangerousPerms = AppSecurityScannerRepository.extractSensitivePermissions(requestedPerms)
    val installedDangerousPerms =
      installedPkgInfo?.requestedPermissions?.toList().orEmpty()
        .let(AppSecurityScannerRepository::extractSensitivePermissions)
    val newlyAddedPerms =
      if (isAlreadyInstalled) ApkPreInstallVerifier.computeNewlyAddedPermissions(dangerousPerms, installedDangerousPerms)
      else emptyList()

    val apkPaths = allApkFiles.map { it.absolutePath }
    val totalBytes = allApkFiles.sumOf { it.length() }
    val trackers =
      try {
        ApkTrackerSignatureScanner.scanApkFilesForTrackers(apkPaths, budgetProvider)
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (_: Exception) {
        emptyList()
      }

    val sigTrust =
      ApkPreInstallVerifier.evaluateSignatureTrust(
        candidateCertFingerprints = candidateFingerprints,
        installedCertFingerprints = installedFingerprints,
        isDebugSigned = isDebugCert || isDebugFlag,
        isAlreadyInstalled = isAlreadyInstalled,
      )
    val verTransition = ApkPreInstallVerifier.evaluateVersionTransition(versionCode, installedVerCode)
    val hwCompat =
      ApkPreInstallVerifier.evaluateHardwareCompatibility(
        minSdk = minSdk,
        targetSdk = targetSdk,
        deviceSdk = Build.VERSION.SDK_INT,
        apkNativeAbis = nativeAbis,
        deviceSupportedAbis = Build.SUPPORTED_ABIS?.toList().orEmpty(),
        hasUnsupportedObbFiles = hasObbFiles,
      )

    val baseEvaluation =
      AppSecurityScannerRepository.evaluateRiskProfile(
        isSystemApp = false,
        isSideloaded = true,
        isDebugSigned = isDebugCert || isDebugFlag,
        dangerousPerms = dangerousPerms,
        trackers = trackers,
        sha256 = containerSha256,
        targetSdk = targetSdk,
      )
    val extraReasons = buildList {
      if (sigTrust == SignatureTrustStatus.FIRMA_DIFERENTE_PELIGRO) {
        add("PELIGRO: el certificado X.509 NO coincide con la app instalada (posible modificación maliciosa).")
      }
      if (verTransition == VersionTransitionStatus.DOWNGRADE_RIESGOSO) {
        add("Intento de degradación de versión ($installedVerName → $versionName): Android bloqueará bajar de versión.")
      }
      if (newlyAddedPerms.isNotEmpty()) {
        add("Esta actualización agrega ${newlyAddedPerms.size} permiso(s) sensible(s) nuevo(s): ${newlyAddedPerms.joinToString(", ")}.")
      }
    }
    val finalScore =
      (baseEvaluation.score +
          (if (sigTrust == SignatureTrustStatus.FIRMA_DIFERENTE_PELIGRO) 65 else 0) +
          (if (newlyAddedPerms.isNotEmpty()) 20 else 0))
        .coerceAtMost(100)
    val finalLevel =
      when {
        finalScore >= 55 -> com.nexttools.app.domain.model.SecurityRiskLevel.ALTO
        finalScore >= 25 -> com.nexttools.app.domain.model.SecurityRiskLevel.REVISION
        else -> baseEvaluation.level
      }

    val formatKind = if (isSplitBundle) "Paquete Split (${allApkFiles.size} módulos)" else "APK individual"
    val auditItem =
      AppSecurityAuditItem(
        appName = label,
        packageName = basePkgInfo.packageName,
        isSystemApp = false,
        installerLabel = "$formatKind • v$versionName ($versionCode)",
        isSideloaded = true,
        isDebugSigned = isDebugCert || isDebugFlag,
        apkSha256 = containerSha256,
        targetSdk = targetSdk,
        totalApkSizeMb = totalBytes.toFloat() / (1024f * 1024f),
        dangerousPermissions = dangerousPerms,
        detectedTrackers = trackers,
        riskReasons = extraReasons + baseEvaluation.reasons,
        riskLevel = finalLevel,
        riskScore = finalScore,
      )

    return ExternalApkAuditSummary(
      fileName = fileName,
      versionName = versionName,
      versionCode = versionCode,
      installedVersionName = installedVerName,
      installedVersionCode = installedVerCode,
      alreadyInstalledOnDevice = isAlreadyInstalled,
      isSplitBundle = isSplitBundle,
      splitCount = allApkFiles.size,
      stagedApkPaths = apkPaths,
      totalStagedBytes = totalBytes,
      minSdk = minSdk,
      certificateSha256 = primaryCertFp,
      certificateSubject = certSubject,
      signatureTrust = sigTrust,
      versionTransition = verTransition,
      compatibility = hwCompat,
      newlyAddedPermissions = newlyAddedPerms,
      auditItem = auditItem,
    )
  }
}
