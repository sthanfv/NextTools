package com.nexttools.app.data.security

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import com.nexttools.app.core.cache.TtlLruCache
import com.nexttools.app.core.execution.ResourceBudget
import com.nexttools.app.core.execution.ResourceBudgetGovernor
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
 * Auditor de Privacidad, Permisos y Firmas APK 100 % Offline para aplicaciones Android (v2.3.0):
 * - Caché acotada [TtlLruCache] indexada por paquete + lastUpdateTime.
 * - Calcula huella SHA-256 en streaming (buffer 64 KB, soporta APKs grandes hasta 1.5 GB sin llenar RAM).
 * - Inspecciona base.apk y Split APKs con firmas precisas de rutas SDK (sin falsos positivos por iconos).
 * - Audita combinaciones tóxicas de permisos, origen Sideload, targetSdk obsoleto y FLAG_DEBUGGABLE.
 */
class AppSecurityScannerRepository(
  private val context: Context,
  private val auditCache: TtlLruCache<String, AppSecurityAuditItem> =
    TtlLruCache(maxEntries = 240, defaultTtlMs = 30L * 60L * 1000L),
  private val budgetProvider: () -> ResourceBudget = { ResourceBudget.normal() },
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
        ResourceBudgetGovernor.cooperativeThrottleCheck(index, budgetProvider)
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

  private suspend fun auditSinglePackage(pm: PackageInfoProvider, pkgInfo: PackageInfo): AppSecurityAuditItem {
    val appInfo = pkgInfo.applicationInfo
    val pkg = pkgInfo.packageName
    val label = appInfo?.let { pm.labelOf(it, pkg) } ?: pkg
    val isSystem = appInfo != null && (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
    val isDebuggableFlag = appInfo != null && (appInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
    val targetSdk = appInfo?.targetSdkVersion ?: 0

    val installerPkg = pm.installerOf(pkg)
    val (installerLabel, isSideloaded) = classifyInstallerSource(installerPkg, isSystem)
    val isDebugSigned = isSignedWithDebugCert(pkgInfo)

    val requestedPerms = pkgInfo.requestedPermissions?.toList().orEmpty()
    val dangerousPerms = extractSensitivePermissions(requestedPerms)

    val baseApkPath = appInfo?.sourceDir.orEmpty()
    val allApkPaths = buildList {
      if (baseApkPath.isNotBlank()) add(baseApkPath)
      appInfo?.splitSourceDirs?.filter { it.isNotBlank() }?.let { addAll(it) }
    }
    val totalBytes = allApkPaths.sumOf { p -> runCatching { File(p).length() }.getOrDefault(0L) }
    val totalSizeMb = totalBytes.toFloat() / (1024f * 1024f)

    val sha256 = computeApkSha256Streaming(baseApkPath)
    val trackers = scanApkFilesForTrackersSafe(allApkPaths)

    val evaluation =
      evaluateRiskProfile(
        isSystemApp = isSystem,
        isSideloaded = isSideloaded,
        isDebugSigned = isDebugSigned || isDebuggableFlag,
        targetSdk = targetSdk,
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
      isDebugSigned = isDebugSigned || isDebuggableFlag,
      apkSha256 = sha256,
      targetSdk = targetSdk,
      totalApkSizeMb = totalSizeMb,
      dangerousPermissions = dangerousPerms,
      detectedTrackers = trackers,
      riskReasons = evaluation.reasons,
      riskLevel = evaluation.level,
      riskScore = evaluation.score,
    )
  }

  private suspend fun auditSinglePackage(pm: PackageManager, pkgInfo: PackageInfo): AppSecurityAuditItem =
    auditSinglePackage(
      object : PackageInfoProvider {
        override fun labelOf(appInfo: ApplicationInfo, fallback: String): String =
          runCatching { pm.getApplicationLabel(appInfo).toString() }.getOrDefault(fallback)

        override fun installerOf(pkg: String): String? = readInstallerPackageSafe(pm, pkg)
      },
      pkgInfo,
    )

  private interface PackageInfoProvider {
    fun labelOf(appInfo: ApplicationInfo, fallback: String): String
    fun installerOf(pkg: String): String?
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
        certBytesList.any { rawCertBytes ->
          val cert =
            factory.generateCertificate(ByteArrayInputStream(rawCertBytes)) as? X509Certificate
          val subject = cert?.subjectX500Principal?.name.orEmpty()
          subject.contains("CN=Android Debug", ignoreCase = true)
        }
      }
      .getOrDefault(false)

  private suspend fun computeApkSha256Streaming(apkPath: String): String {
    if (apkPath.isBlank()) return ""
    val file = File(apkPath)
    if (!file.exists() || !file.canRead() || file.length() > MAX_APK_HASH_BYTES) return ""
    return runCatching {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        FileInputStream(file).use { input ->
          var blocksRead = 0
          while (true) {
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            val read = input.read(buffer)
            if (read <= 0) break
            digest.update(buffer, 0, read)
            blocksRead++
            if (blocksRead % 64 == 0) {
              ResourceBudgetGovernor.cooperativeThrottleCheck(blocksRead / 64, budgetProvider)
            }
          }
        }
        digest.digest().joinToString("") { "%02x".format(it) }
      }
      .getOrDefault("")
  }

  private suspend fun scanApkFilesForTrackersSafe(apkPaths: List<String>): List<String> {
    if (apkPaths.isEmpty()) return emptyList()
    return runCatching {
        val found = LinkedHashSet<String>()
        var totalInspected = 0
        for (path in apkPaths) {
          if (totalInspected >= MAX_ZIP_ENTRIES_SCAN) break
          val file = File(path)
          if (!file.exists() || !file.canRead()) continue
          ZipFile(file).use { zip ->
            val entries = zip.entries()
            while (entries.hasMoreElements() && totalInspected < MAX_ZIP_ENTRIES_SCAN) {
              kotlinx.coroutines.currentCoroutineContext().ensureActive()
              val name = entries.nextElement().name
              totalInspected++
              matchTrackerInApkEntry(name)?.let { found.add(it) }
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
    // Streaming de 64 KB constante en RAM: permite hashear APKs grandes hasta 1.5 GB sin truncar Facebook/Brave/juegos
    private const val MAX_APK_HASH_BYTES = 1536L * 1024L * 1024L
    private const val MAX_ZIP_ENTRIES_SCAN = 2200

    private val TRUSTED_INSTALLERS =
      mapOf(
        "com.android.vending" to "Google Play",
        "org.fdroid.fdroid" to "F-Droid",
        "com.machiav3lli.fdroid" to "Neo Store",
        "com.looker.droidify" to "Droid-ify",
        "com.sec.android.app.samsungapps" to "Galaxy Store",
        "com.xiaomi.mipicks" to "Xiaomi GetApps",
        "com.amazon.venezia" to "Amazon Appstore",
      )

    private val MANUAL_PACKAGE_INSTALLERS =
      setOf(
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
        "com.miui.packageinstaller",
        "com.samsung.android.packageinstaller",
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
        "com/appsflyer/" to "AppsFlyer",
        "appsflyer.properties" to "AppsFlyer",
        "adjust_config.properties" to "Adjust",
        "com/adjust/sdk/" to "Adjust",
        "com/facebook/appevents/" to "Meta SDK",
        "com/facebook/ads/" to "Meta Ads SDK",
        "facebook-core.properties" to "Meta SDK",
        "facebook-android-sdk.properties" to "Meta SDK",
        "meta-inf/com.facebook.android_" to "Meta SDK",
        "com/onesignal/" to "OneSignal",
        "onesignal.properties" to "OneSignal",
        "com/applovin/" to "AppLovin Ads",
        "applovin.properties" to "AppLovin Ads",
        "com/ironsource/" to "IronSource Ads",
        "com/unity3d/ads/" to "Unity Ads",
        "com/bytedance/sdk/" to "ByteDance Pangle",
        "firebase-analytics.properties" to "Firebase Analytics",
        "firebase-crashlytics.properties" to "Crashlytics",
        "com/google/firebase/crashlytics/" to "Crashlytics",
        "com/mixpanel/android/" to "Mixpanel",
        "io/branch/referral/" to "Branch Tracker",
      )

    /**
     * Evalúa una ruta interna de entrada ZIP de un APK y devuelve el SDK rastreador solo cuando
     * coincide con artefactos reales del SDK (descarta recursos visuales como ic_facebook.png).
     */
    fun matchTrackerInApkEntry(entryPath: String): String? {
      val normalized = entryPath.trim().lowercase(Locale.ROOT)
      if (normalized.isBlank() || normalized.startsWith("res/")) return null
      return TRACKER_APK_SIGNATURES.firstOrNull { (marker, _) -> normalized.contains(marker) }?.second
    }

    private val KNOWN_MALWARE_SHA256 =
      setOf(
        "275a021bbfb6489e54d471899f7db9d1663fc695ec2fe2a2c4538aabf651fd0f",
      )

    fun classifyInstallerSource(installerPkg: String?, isSystemApp: Boolean): Pair<String, Boolean> {
      if (isSystemApp) return "Sistema" to false
      if (installerPkg.isNullOrBlank()) return "APK externo (Sideload)" to true
      TRUSTED_INSTALLERS[installerPkg]?.let { return it to false }
      if (installerPkg in MANUAL_PACKAGE_INSTALLERS) return "Instalación APK manual" to true
      return "Origen: $installerPkg" to true
    }

    fun extractSensitivePermissions(requestedPermissions: List<String>): List<String> =
      requestedPermissions.mapNotNull { SENSITIVE_PERMISSION_LABELS[it] }.distinct()

    /**
     * Evalúa el puntaje de riesgo real combinando firmas, origen externo, targetSdk y permisos peligrosos.
     */
    fun evaluateRiskProfile(
      isSystemApp: Boolean,
      isSideloaded: Boolean,
      isDebugSigned: Boolean,
      dangerousPerms: List<String>,
      trackers: List<String>,
      sha256: String,
      targetSdk: Int = 0,
    ): RiskEvaluation {
      var score = 0
      val reasons = mutableListOf<String>()

      if (sha256.isNotBlank() && sha256.lowercase(Locale.ROOT) in KNOWN_MALWARE_SHA256) {
        score += 100
        reasons.add("Coincidencia exacta con firma local de amenaza conocida (SHA-256).")
      }
      if (!isSystemApp && isSideloaded) {
        score += 20
        reasons.add("Instalada fuera de tienda oficial (Sideload).")
      }
      if (!isSystemApp && isDebugSigned) {
        score += 25
        reasons.add("Certificado o bandera de depuración activa (no producción).")
      }
      if (!isSystemApp && targetSdk in 1..28) {
        score += 15
        reasons.add("Apunta a API antigua (SDK $targetSdk): evade restricciones modernas de Android.")
      }

      val hasOverlay = dangerousPerms.any { it.contains("Dibujar") }
      val hasInstall = dangerousPerms.any { it.contains("Instalar APKs") }
      val hasSms = dangerousPerms.any { it.contains("SMS") }
      val hasAccessibility = dangerousPerms.any { it.contains("Accesibilidad") }

      if (hasAccessibility && (hasSms || hasOverlay || hasInstall)) {
        score += 45
        reasons.add("Combinación crítica: Accesibilidad + SMS/Overlay/Instalación.")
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
        reasons.add("Integra ${trackers.size} SDKs publicitarios o de rastreo.")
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
