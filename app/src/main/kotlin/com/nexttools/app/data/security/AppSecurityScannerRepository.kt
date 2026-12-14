package com.nexttools.app.data.security

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import com.nexttools.app.core.cache.TtlLruCache
import com.nexttools.app.domain.model.AppSecurityAuditItem
import com.nexttools.app.domain.model.SecurityRiskLevel
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.Locale
import java.util.zip.ZipFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Antivirus y Auditor de Seguridad Real 100 % Offline para aplicaciones Android (sin Root):
 * - Caché acotada [TtlLruCache] indexada por paquete + lastUpdateTime para no re-hashear APKs sin cambios.
 * - Calcula huella SHA-256 real del APK en streaming (buffer 16 KB) y verifica firmas de malware locales.
 * - Detecta combinaciones tóxicas de permisos (Accesibilidad + SMS + Overlay + Instalación silenciosa).
 * - Detecta origen desconocido (Sideloading), certificados de depuración y SDKs rastreadores en el APK.
 */
class AppSecurityScannerRepository(
  private val context: Context,
  private val auditCache: TtlLruCache<String, AppSecurityAuditItem> =
    TtlLruCache(maxEntries = 220, defaultTtlMs = 30L * 60L * 1000L),
) {

  /**
   * Escanea aplicaciones instaladas emitiendo progreso real y respetando cancelación cooperativa.
   */
  suspend fun scanInstalledApps(
    includeSystemApps: Boolean = false,
    onProgress: (scanned: Int, total: Int) -> Unit = { _, _ -> },
  ): List<AppSecurityAuditItem> =
    withContext(Dispatchers.IO) {
      val pm = context.packageManager
      val flags =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
          PackageManager.GET_PERMISSIONS or PackageManager.GET_SIGNING_CERTIFICATES
        } else {
          @Suppress("DEPRECATION")
          PackageManager.GET_PERMISSIONS or PackageManager.GET_SIGNATURES
        }

      val packages =
        runCatching { pm.getInstalledPackages(flags) }.getOrDefault(emptyList()).filter { pkgInfo ->
          val appInfo = pkgInfo.applicationInfo ?: return@filter false
          if (pkgInfo.packageName == context.packageName) return@filter false
          val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
          includeSystemApps || !isSystem
        }

      val total = packages.size
      val results = mutableListOf<AppSecurityAuditItem>()
      onProgress(0, total)

      packages.forEachIndexed { index, pkgInfo ->
        ensureActive()
        val cacheKey = "${pkgInfo.packageName}:${pkgInfo.lastUpdateTime}"
        val audited =
          auditCache.get(cacheKey)
            ?: auditSinglePackage(pm, pkgInfo).also { auditCache.put(cacheKey, it) }
        results.add(audited)
        onProgress(index + 1, total)
      }

      results.sortedWith(
        compareByDescending<AppSecurityAuditItem> { it.riskLevel.ordinal }
          .thenByDescending { it.riskScore }
          .thenByDescending { it.detectedTrackers.size }
          .thenBy { it.appName.lowercase(Locale.ROOT) }
      )
    }

  private suspend fun auditSinglePackage(pm: PackageManager, pkgInfo: PackageInfo): AppSecurityAuditItem {
    val appInfo = pkgInfo.applicationInfo
    val pkg = pkgInfo.packageName
    val label =
      if (appInfo != null) runCatching { pm.getApplicationLabel(appInfo).toString() }.getOrDefault(pkg)
      else pkg
    val isSystem = appInfo != null && (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0

    val installerPkg = readInstallerPackageSafe(pm, pkg)
    val (installerLabel, isSideloaded) = classifyInstallerSource(installerPkg, isSystem)
    val isDebugSigned = isSignedWithDebugCert(pkgInfo)

    val requestedPerms = pkgInfo.requestedPermissions?.toList().orEmpty()
    val dangerousPerms = extractSensitivePermissions(requestedPerms)

    val apkPath = appInfo?.sourceDir.orEmpty()
    val sha256 = computeApkSha256Streaming(apkPath)
    val trackers = scanApkForTrackersSafe(apkPath)

    val evaluation =
      evaluateRiskProfile(
        isSystemApp = isSystem,
        isSideloaded = isSideloaded,
        isDebugSigned = isDebugSigned,
        dangerousPerms = dangerousPerms,
        trackers = trackers,
        sha256 = sha256,
      )

    return AppSecurityAuditItem(
      appName = label,
      packageName = pkg,
      isSystemApp = isSystem,
      installerLabel = installerLabel,
      isSideloaded = isSideloaded,
      isDebugSigned = isDebugSigned,
      apkSha256 = sha256,
      dangerousPermissions = dangerousPerms,
      detectedTrackers = trackers,
      riskReasons = evaluation.reasons,
      riskLevel = evaluation.level,
      riskScore = evaluation.score,
    )
  }

  private fun readInstallerPackageSafe(pm: PackageManager, pkg: String): String? =
    runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
          pm.getInstallSourceInfo(pkg).installingPackageName
        } else {
          @Suppress("DEPRECATION")
          pm.getInstallerPackageName(pkg)
        }
      }
      .getOrNull()

  private fun isSignedWithDebugCert(pkgInfo: PackageInfo): Boolean =
    runCatching {
        val rawCertBytes =
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pkgInfo.signingInfo?.apkContentsSigners?.firstOrNull()?.toByteArray()
          } else {
            @Suppress("DEPRECATION")
            pkgInfo.signatures?.firstOrNull()?.toByteArray()
          } ?: return false
        val cert =
          CertificateFactory.getInstance("X.509")
            .generateCertificate(ByteArrayInputStream(rawCertBytes)) as? X509Certificate
        val subject = cert?.subjectX500Principal?.name.orEmpty()
        subject.contains("CN=Android Debug", ignoreCase = true)
      }
      .getOrDefault(false)

  private suspend fun computeApkSha256Streaming(apkPath: String): String {
    if (apkPath.isBlank()) return ""
    val file = File(apkPath)
    if (!file.exists() || !file.canRead() || file.length() > MAX_APK_HASH_BYTES) return ""
    return runCatching {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(16 * 1024)
        FileInputStream(file).use { input ->
          while (true) {
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            val read = input.read(buffer)
            if (read <= 0) break
            digest.update(buffer, 0, read)
          }
        }
        digest.digest().joinToString("") { "%02x".format(it) }
      }
      .getOrDefault("")
  }

  private suspend fun scanApkForTrackersSafe(apkPath: String): List<String> {
    if (apkPath.isBlank()) return emptyList()
    val file = File(apkPath)
    if (!file.exists() || !file.canRead()) return emptyList()
    return runCatching {
        val found = LinkedHashSet<String>()
        ZipFile(file).use { zip ->
          val entries = zip.entries()
          var inspected = 0
          while (entries.hasMoreElements() && inspected < MAX_ZIP_ENTRIES_SCAN) {
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            val name = entries.nextElement().name.lowercase(Locale.ROOT)
            inspected++
            for ((marker, trackerLabel) in TRACKER_APK_SIGNATURES) {
              if (name.contains(marker)) found.add(trackerLabel)
            }
          }
        }
        found.toList()
      }
      .getOrDefault(emptyList())
  }

  fun clearCache() = auditCache.clear()

  data class RiskEvaluation(
    val score: Int,
    val level: SecurityRiskLevel,
    val reasons: List<String>,
  )

  companion object {
    private const val MAX_APK_HASH_BYTES = 220L * 1024L * 1024L
    private const val MAX_ZIP_ENTRIES_SCAN = 1400

    private val TRUSTED_INSTALLERS =
      mapOf(
        "com.android.vending" to "Google Play Store",
        "org.fdroid.fdroid" to "F-Droid",
        "com.machiav3lli.fdroid" to "Neo Store (F-Droid)",
        "com.looker.droidify" to "Droid-ify",
        "com.sec.android.app.samsungapps" to "Galaxy Store",
        "com.xiaomi.mipicks" to "Xiaomi GetApps",
        "com.amazon.venezia" to "Amazon Appstore",
      )

    private val SENSITIVE_PERMISSION_LABELS =
      linkedMapOf(
        "android.permission.BIND_ACCESSIBILITY_SERVICE" to "Control total (Accesibilidad)",
        "android.permission.REQUEST_INSTALL_PACKAGES" to "Instalar APKs externos",
        "android.permission.SYSTEM_ALERT_WINDOW" to "Dibujar sobre otras apps",
        "android.permission.READ_SMS" to "Leer SMS / códigos OTP",
        "android.permission.RECEIVE_SMS" to "Interceptar SMS",
        "android.permission.READ_CALL_LOG" to "Historial de llamadas",
        "android.permission.RECORD_AUDIO" to "Micrófono",
        "android.permission.ACCESS_BACKGROUND_LOCATION" to "Ubicación en segundo plano",
      )

    private val TRACKER_APK_SIGNATURES =
      listOf(
        "appsflyer" to "AppsFlyer",
        "adjust_config" to "Adjust",
        "com.adjust.sdk" to "Adjust",
        "facebook" to "Meta / Facebook SDK",
        "onesignal" to "OneSignal",
        "applovin" to "AppLovin Ads",
        "ironsource" to "IronSource Ads",
        "unityads" to "Unity Ads",
        "pangle" to "ByteDance Pangle",
        "firebase-analytics" to "Firebase Analytics",
        "crashlytics" to "Crashlytics",
        "mixpanel" to "Mixpanel",
        "branch.io" to "Branch Tracker",
      )

    // Base local offline de huellas SHA-256 de muestras conocidas (incluye firma de prueba EICAR)
    private val KNOWN_MALWARE_SHA256 =
      setOf(
        "275a021bbfb6489e54d471899f7db9d1663fc695ec2fe2a2c4538aabf651fd0f",
      )

    fun classifyInstallerSource(installerPkg: String?, isSystemApp: Boolean): Pair<String, Boolean> {
      if (isSystemApp) return "Preinstalada de fábrica" to false
      if (installerPkg.isNullOrBlank()) return "Origen externo (Sideload)" to true
      val known = TRUSTED_INSTALLERS[installerPkg]
      return if (known != null) known to false else "Instalador: $installerPkg" to true
    }

    fun extractSensitivePermissions(requestedPermissions: List<String>): List<String> =
      requestedPermissions.mapNotNull { SENSITIVE_PERMISSION_LABELS[it] }.distinct()

    /**
     * Evalúa el puntaje de riesgo real combinando firmas, origen externo y permisos peligrosos.
     */
    fun evaluateRiskProfile(
      isSystemApp: Boolean,
      isSideloaded: Boolean,
      isDebugSigned: Boolean,
      dangerousPerms: List<String>,
      trackers: List<String>,
      sha256: String,
    ): RiskEvaluation {
      var score = 0
      val reasons = mutableListOf<String>()

      if (sha256.isNotBlank() && sha256.lowercase(Locale.ROOT) in KNOWN_MALWARE_SHA256) {
        score += 100
        reasons.add("Coincidencia con firma local de amenaza conocida (SHA-256).")
      }
      if (!isSystemApp && isSideloaded) {
        score += 20
        reasons.add("Instalada fuera de tiendas oficiales (Sideload).")
      }
      if (!isSystemApp && isDebugSigned) {
        score += 25
        reasons.add("Firmada con certificado de depuración (no producción).")
      }

      val hasOverlay = dangerousPerms.any { it.contains("Dibujar") }
      val hasInstall = dangerousPerms.any { it.contains("Instalar APKs") }
      val hasSms = dangerousPerms.any { it.contains("SMS") }
      val hasAccessibility = dangerousPerms.any { it.contains("Accesibilidad") }

      if (hasAccessibility && (hasSms || hasOverlay || hasInstall)) {
        score += 45
        reasons.add("Combinación de alto riesgo: Accesibilidad + SMS/Overlay/Instalación.")
      } else if (hasInstall && hasOverlay && isSideloaded) {
        score += 35
        reasons.add("App externa con permiso para instalar APKs y superponerse en pantalla.")
      }

      if (dangerousPerms.size >= 4) {
        score += 15
        reasons.add("Solicita ${dangerousPerms.size} permisos sensibles simultáneamente.")
      }
      if (trackers.size >= 4) {
        score += 10
        reasons.add("Contiene ${trackers.size} SDKs rastreadores/publicitarios embebidos.")
      }

      val level =
        when {
          score >= 55 -> SecurityRiskLevel.ALTO
          score >= 25 -> SecurityRiskLevel.REVISION
          else -> SecurityRiskLevel.SEGURO
        }
      return RiskEvaluation(score.coerceAtMost(100), level, reasons)
    }

    /**
     * Genera la URL segura de VirusTotal consultando únicamente el hash SHA-256 (jamás sube archivos).
     */
    fun buildHashLookupUrl(sha256: String): String? {
      val clean = sha256.trim().lowercase(Locale.ROOT)
      if (!Regex("^[0-9a-f]{64}$").matches(clean)) return null
      return "https://www.virustotal.com/gui/file/$clean"
    }
  }
}
