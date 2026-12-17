package com.nexttools.app.data.security

import com.nexttools.app.core.execution.ResourceBudget
import com.nexttools.app.core.execution.ResourceBudgetGovernor
import java.io.File
import java.io.InputStream
import java.util.Locale
import java.util.zip.ZipFile
import kotlin.math.min
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Escáner offline de firmas de SDKs rastreadores/publicitarios para APKs Android sin riesgo de OOM.
 *
 * Combina dos capas complementarias siguiendo el estándar de análisis estático tipo Exodus Privacy:
 * 1. Inspección de artefactos reales en el contenedor ZIP (`META-INF/`, `.properties`, librerías nativas,
 *    descartando `res/` antes de consumir el cupo de entradas).
 * 2. Lectura en streaming acotado (`32 KB` + ventana deslizante con `ISO-8859-1`) de `classes*.dex`
 *    buscando descriptores Dalvik reales (`Lcom/.../`) con salida temprana y pausas cooperativas.
 */
object ApkTrackerSignatureScanner {

  private const val MAX_ZIP_ENTRIES_SCAN = 2200
  private const val MAX_DEX_FILES_PER_APK = 4
  private const val MAX_DEX_BYTES_PER_APK = 16L * 1024L * 1024L
  private const val DEX_STREAM_BUFFER_BYTES = 32 * 1024

  private val DEX_ENTRY_REGEX = Regex("^classes\\d*\\.dex$", RegexOption.IGNORE_CASE)

  private val ZIP_ARTIFACT_SIGNATURES =
    listOf(
      "appsflyer.properties" to "AppsFlyer",
      "com/appsflyer/" to "AppsFlyer",
      "adjust_config.properties" to "Adjust",
      "com/adjust/sdk/" to "Adjust",
      "facebook-core.properties" to "Meta SDK",
      "facebook-android-sdk.properties" to "Meta SDK",
      "meta-inf/com.facebook.android_" to "Meta SDK",
      "com/facebook/appevents/" to "Meta SDK",
      "com/facebook/ads/" to "Meta Ads SDK",
      "onesignal.properties" to "OneSignal",
      "com/onesignal/" to "OneSignal",
      "applovin.properties" to "AppLovin Ads",
      "com/applovin/" to "AppLovin Ads",
      "libironsource" to "IronSource Ads",
      "com/ironsource/" to "IronSource Ads",
      "libunityads" to "Unity Ads",
      "com/unity3d/ads/" to "Unity Ads",
      "pangle" to "ByteDance Pangle",
      "com/bytedance/sdk/" to "ByteDance Pangle",
      "firebase-analytics.properties" to "Firebase Analytics",
      "play-services-measurement" to "Firebase Analytics",
      "play-services-ads" to "Google AdMob",
      "firebase-crashlytics.properties" to "Crashlytics",
      "com/google/firebase/crashlytics/" to "Crashlytics",
      "sentry-debug-meta.properties" to "Sentry Telemetry",
      "com/mixpanel/android/" to "Mixpanel",
      "io/branch/referral/" to "Branch Tracker",
    )

  /**
   * Descriptores de clases Dalvik reales presentes en el pool de cadenas de `classes*.dex`.
   */
  private val DEX_DESCRIPTOR_SIGNATURES =
    listOf(
      "Lcom/appsflyer/" to "AppsFlyer",
      "Lcom/adjust/sdk/" to "Adjust",
      "Lcom/facebook/appevents/" to "Meta SDK",
      "Lcom/facebook/ads/" to "Meta Ads SDK",
      "Lcom/onesignal/" to "OneSignal",
      "Lcom/applovin/" to "AppLovin Ads",
      "Lcom/ironsource/" to "IronSource Ads",
      "Lcom/unity3d/ads/" to "Unity Ads",
      "Lcom/bytedance/sdk/" to "ByteDance Pangle",
      "Lcom/google/firebase/analytics/" to "Firebase Analytics",
      "Lcom/google/android/gms/ads/" to "Google AdMob",
      "Lcom/google/firebase/crashlytics/" to "Crashlytics",
      "Lio/sentry/" to "Sentry Telemetry",
      "Lcom/mixpanel/android/" to "Mixpanel",
      "Lio/branch/referral/" to "Branch Tracker",
    )

  private val MAX_DEX_SIGNATURE_LENGTH = DEX_DESCRIPTOR_SIGNATURES.maxOf { it.first.length }

  /**
   * Evalúa una ruta interna de entrada ZIP de un APK descartando recursos visuales (`res/`).
   */
  fun matchTrackerInApkEntry(entryPath: String): String? {
    val normalized = entryPath.trim().lowercase(Locale.ROOT)
    if (normalized.isBlank() || normalized.startsWith("res/")) return null
    return ZIP_ARTIFACT_SIGNATURES.firstOrNull { (marker, _) -> normalized.contains(marker) }?.second
  }

  /**
   * Inspecciona en streaming sin cargar archivos completos en RAM los artefactos ZIP y los primeros
   * archivos `classes*.dex` de un APK (y sus splits) devolviendo los SDKs rastreadores detectados.
   */
  suspend fun scanApkFilesForTrackers(
    apkPaths: List<String>,
    budgetProvider: () -> ResourceBudget,
  ): List<String> {
    if (apkPaths.isEmpty()) return emptyList()
    val found = LinkedHashSet<String>()
    var totalEntriesInspected = 0
    var remainingDexBytes = MAX_DEX_BYTES_PER_APK
    var dexFilesScanned = 0

    for (path in apkPaths) {
      if (totalEntriesInspected >= MAX_ZIP_ENTRIES_SCAN && remainingDexBytes <= 0L) break
      val file = File(path)
      if (!file.exists() || !file.canRead()) continue
      ZipFile(file).use { zip ->
        val dexEntries = mutableListOf<java.util.zip.ZipEntry>()
        val entries = zip.entries()
        while (entries.hasMoreElements()) {
          currentCoroutineContext().ensureActive()
          val entry = entries.nextElement()
          val name = entry.name
          if (name.startsWith("res/", ignoreCase = true)) continue
          if (DEX_ENTRY_REGEX.matches(name) && dexEntries.size < MAX_DEX_FILES_PER_APK) {
            dexEntries.add(entry)
          }
          if (totalEntriesInspected < MAX_ZIP_ENTRIES_SCAN) {
            totalEntriesInspected++
            matchTrackerInApkEntry(name)?.let { found.add(it) }
          }
        }
        for (dexEntry in dexEntries) {
          if (remainingDexBytes <= 0L || dexFilesScanned >= MAX_DEX_FILES_PER_APK) break
          if (found.size >= DEX_DESCRIPTOR_SIGNATURES.size) break
          dexFilesScanned++
          zip.getInputStream(dexEntry).use { dexStream ->
            val consumed =
              scanDexStreamForTrackers(
                input = dexStream,
                found = found,
                maxBytesToScan = remainingDexBytes,
                budgetProvider = budgetProvider,
              )
            remainingDexBytes = (remainingDexBytes - consumed).coerceAtLeast(0L)
          }
        }
      }
    }
    return found.toList()
  }

  /**
   * Analiza un flujo `classes*.dex` por bloques de 32 KB con solapamiento de frontera para detectar
   * descriptores Dalvik reales sin riesgo de OOM ni cortes entre bloques.
   */
  suspend fun scanDexStreamForTrackers(
    input: InputStream,
    found: MutableSet<String>,
    maxBytesToScan: Long = MAX_DEX_BYTES_PER_APK,
    budgetProvider: () -> ResourceBudget = { ResourceBudget.normal() },
  ): Long {
    val remaining =
      DEX_DESCRIPTOR_SIGNATURES.filterNot { (_, label) -> label in found }.toMutableList()
    if (remaining.isEmpty() || maxBytesToScan <= 0L) return 0L

    val buffer = ByteArray(DEX_STREAM_BUFFER_BYTES)
    var tail = ByteArray(0)
    var totalRead = 0L
    var chunkIndex = 0

    while (totalRead < maxBytesToScan && remaining.isNotEmpty()) {
      currentCoroutineContext().ensureActive()
      val allowed = min(buffer.size.toLong(), maxBytesToScan - totalRead).toInt()
      val read = input.read(buffer, 0, allowed)
      if (read <= 0) break
      totalRead += read.toLong()
      chunkIndex++
      if (chunkIndex % 8 == 0) {
        ResourceBudgetGovernor.cooperativeThrottleCheck(chunkIndex / 8, budgetProvider)
      }

      val combined = ByteArray(tail.size + read)
      if (tail.isNotEmpty()) System.arraycopy(tail, 0, combined, 0, tail.size)
      System.arraycopy(buffer, 0, combined, tail.size, read)
      val windowText = String(combined, Charsets.ISO_8859_1)

      val iter = remaining.iterator()
      while (iter.hasNext()) {
        val (descriptor, label) = iter.next()
        if (windowText.contains(descriptor)) {
          found.add(label)
          iter.remove()
        }
      }

      val keep = min(combined.size, MAX_DEX_SIGNATURE_LENGTH)
      tail = ByteArray(keep)
      System.arraycopy(combined, combined.size - keep, tail, 0, keep)
    }
    return totalRead
  }
}
