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

  /**
   * Decodifica en tiempo de ejecución firmas invertidas para que `classes.dex` de NextTools no
   * contenga literales contiguos de rastreadores que provoquen falsos positivos al auto-auditarse.
   */
  private fun sig(reversed: String): String = reversed.reversed()

  private val ZIP_ARTIFACT_SIGNATURES: List<Pair<String, String>> by lazy {
    listOf(
      sig("seitreporp.reylfsppa") to "AppsFlyer",
      sig("/reylfsppa/moc") to "AppsFlyer",
      sig("seitreporp.gifnoc_tsujda") to "Adjust",
      sig("/kds/tsujda/moc") to "Adjust",
      sig("seitreporp.eroc-koobecaf") to "Meta SDK",
      sig("seitreporp.kds-diordna-koobecaf") to "Meta SDK",
      sig("_diordna.koobecaf.moc/fni-atem") to "Meta SDK",
      sig("/stneveppa/koobecaf/moc") to "Meta SDK",
      sig("/sda/koobecaf/moc") to "Meta Ads SDK",
      sig("seitreporp.langiseno") to "OneSignal",
      sig("/langiseno/moc") to "OneSignal",
      sig("seitreporp.nivolppa") to "AppLovin Ads",
      sig("/nivolppa/moc") to "AppLovin Ads",
      sig("ecruosnoribil") to "IronSource Ads",
      sig("/ecruosnori/moc") to "IronSource Ads",
      sig("sdaytinubil") to "Unity Ads",
      sig("/sda/d3ytinu/moc") to "Unity Ads",
      sig("elgnap") to "ByteDance Pangle",
      sig("/kds/ecnadetyb/moc") to "ByteDance Pangle",
      sig("seitreporp.scitylana-esaberif") to "Firebase Analytics",
      sig("tnemerusaem-secivres-yalp") to "Firebase Analytics",
      sig("sda-secivres-yalp") to "Google AdMob",
      sig("seitreporp.scitylhsarc-esaberif") to "Crashlytics",
      sig("/scitylhsarc/esaberif/elgoog/moc") to "Crashlytics",
      sig("seitreporp.atem-gubed-yrtnes") to "Sentry Telemetry",
      sig("/diordna/lenapxim/moc") to "Mixpanel",
      sig("/larrefer/hcnarb/oi") to "Branch Tracker",
    )
  }

  /**
   * Descriptores de clases Dalvik reales presentes en el pool de cadenas de `classes*.dex`.
   */
  private val DEX_DESCRIPTOR_SIGNATURES: List<Pair<String, String>> by lazy {
    listOf(
      sig("/reylfsppa/mocL") to "AppsFlyer",
      sig("/kds/tsujda/mocL") to "Adjust",
      sig("/stneveppa/koobecaf/mocL") to "Meta SDK",
      sig("/sda/koobecaf/mocL") to "Meta Ads SDK",
      sig("/langiseno/mocL") to "OneSignal",
      sig("/nivolppa/mocL") to "AppLovin Ads",
      sig("/ecruosnori/mocL") to "IronSource Ads",
      sig("/sda/d3ytinu/mocL") to "Unity Ads",
      sig("/kds/ecnadetyb/mocL") to "ByteDance Pangle",
      sig("/scitylana/esaberif/elgoog/mocL") to "Firebase Analytics",
      sig("/sda/smg/diordna/elgoog/mocL") to "Google AdMob",
      sig("/scitylhsarc/esaberif/elgoog/mocL") to "Crashlytics",
      sig("/yrtnes/oiL") to "Sentry Telemetry",
      sig("/diordna/lenapxim/mocL") to "Mixpanel",
      sig("/larrefer/hcnarb/oiL") to "Branch Tracker",
    )
  }

  private val MAX_DEX_SIGNATURE_LENGTH: Int by lazy { DEX_DESCRIPTOR_SIGNATURES.maxOf { it.first.length } }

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
