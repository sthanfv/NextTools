package com.nexttools.app.data.network

import android.app.AppOpsManager
import android.app.usage.NetworkStats
import android.app.usage.NetworkStatsManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.os.Build
import android.os.Process
import com.nexttools.app.domain.model.AppDataUsageItem
import com.nexttools.app.domain.model.NetworkDataUsageReport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Repositorio Nivel 1 (100 % API pública Android `NetworkStatsManager`, sin Root ni Shizuku):
 * calcula el consumo real de Wi-Fi y datos móviles por aplicación usando el permiso de Acceso de Uso.
 */
class AppNetworkUsageRepository(private val context: Context) {

  fun hasUsageAccessPermission(): Boolean {
    val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
    val mode =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        @Suppress("DEPRECATION")
        appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
      } else {
        @Suppress("DEPRECATION")
        appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
      }
    return mode == AppOpsManager.MODE_ALLOWED
  }

  suspend fun queryRecentDataUsage(days: Int = DEFAULT_PERIOD_DAYS): NetworkDataUsageReport =
    withContext(Dispatchers.IO) {
      val safeDays = days.coerceIn(1, 30)
      if (!hasUsageAccessPermission()) {
        return@withContext NetworkDataUsageReport(
          hasUsageAccessPermission = false,
          periodDays = safeDays,
          statusMessage = "Activa 'Acceso de uso' en Android para ver qué apps gastaron más Wi-Fi y datos móviles.",
        )
      }

      val nsm = context.getSystemService(Context.NETWORK_STATS_SERVICE) as? NetworkStatsManager
        ?: return@withContext NetworkDataUsageReport(
          hasUsageAccessPermission = true,
          periodDays = safeDays,
          statusMessage = "Este dispositivo no expone el contador de datos por aplicación.",
        )

      val endMs = System.currentTimeMillis()
      val startMs = endMs - safeDays.toLong() * MILLIS_PER_DAY

      @Suppress("DEPRECATION")
      val wifiPerUid = queryBytesByUid(nsm, ConnectivityManager.TYPE_WIFI, startMs, endMs)
      @Suppress("DEPRECATION")
      val mobilePerUid = queryBytesByUid(nsm, ConnectivityManager.TYPE_MOBILE, startMs, endMs)

      val allUids = (wifiPerUid.keys + mobilePerUid.keys).toSet()
      val uidToMeta = resolveUidLabels(allUids)
      val items = buildSortedItems(wifiPerUid, mobilePerUid, uidToMeta)
      val totalWifi = wifiPerUid.values.sum()
      val totalMobile = mobilePerUid.values.sum()

      val msg =
        if (items.isEmpty()) {
          "Sin consumo registrado en los últimos $safeDays días."
        } else {
          "Últimos $safeDays días: ${items.size} apps medidas (Wi-Fi y datos móviles)."
        }

      NetworkDataUsageReport(
        hasUsageAccessPermission = true,
        periodDays = safeDays,
        totalWifiBytes = totalWifi,
        totalMobileBytes = totalMobile,
        topApps = items.take(MAX_REPORTED_APPS),
        statusMessage = msg,
      )
    }

  private fun queryBytesByUid(
    nsm: NetworkStatsManager,
    transportType: Int,
    startMs: Long,
    endMs: Long,
  ): Map<Int, Long> {
    val totals = LinkedHashMap<Int, Long>()
    val stats =
      runCatching {
        nsm.querySummary(transportType, null, startMs, endMs)
      }.getOrNull() ?: return totals

    try {
      val bucket = NetworkStats.Bucket()
      while (stats.hasNextBucket()) {
        if (!stats.getNextBucket(bucket)) break
        val uid = bucket.uid
        val bytes = (bucket.rxBytes + bucket.txBytes).coerceAtLeast(0L)
        if (bytes > 0L) {
          totals[uid] = (totals[uid] ?: 0L) + bytes
        }
      }
    } catch (_: Exception) {
      // Devuelve lo acumulado sin interrumpir la UI
    } finally {
      runCatching { stats.close() }
    }
    return totals
  }

  private fun resolveUidLabels(uids: Collection<Int>): Map<Int, Pair<String, String>> {
    val pm = context.packageManager
    val result = HashMap<Int, Pair<String, String>>(uids.size)
    uids.forEach { uid ->
      result[uid] = resolveSpecialUidLabel(uid) ?: resolvePackageForUid(pm, uid)
    }
    return result
  }

  private fun resolvePackageForUid(pm: PackageManager, uid: Int): Pair<String, String> {
    if (uid < 0) return ("Servicio del sistema ($uid)" to "uid:$uid")
    val packages = runCatching { pm.getPackagesForUid(uid) }.getOrNull().orEmpty()
    val firstPkg = packages.firstOrNull() ?: return ("Servicio del sistema ($uid)" to "uid:$uid")
    val appLabel =
      runCatching {
        val info =
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getApplicationInfo(firstPkg, PackageManager.ApplicationInfoFlags.of(0L))
          } else {
            @Suppress("DEPRECATION")
            pm.getApplicationInfo(firstPkg, 0)
          }
        pm.getApplicationLabel(info).toString()
      }.getOrNull().orEmpty().ifBlank { firstPkg }
    val suffix = if (packages.size > 1) " (+${packages.size - 1})" else ""
    return (appLabel + suffix) to firstPkg
  }

  companion object {
    const val DEFAULT_PERIOD_DAYS = 7
    private const val MAX_REPORTED_APPS = 15
    private const val MILLIS_PER_DAY = 24L * 60L * 60L * 1000L

    /**
     * Traduce UIDs especiales del sistema (incluidos valores negativos como UID_REMOVED y UID_TETHERING).
     */
    internal fun resolveSpecialUidLabel(uid: Int): Pair<String, String>? =
      when (uid) {
        UID_REMOVED_CODE -> "Apps desinstaladas" to "removed"
        UID_TETHERING_CODE -> "Zona Wi-Fi compartida" to "tethering"
        UID_SYSTEM_CODE -> "Sistema Android" to "android"
        else -> null
      }

    private const val UID_REMOVED_CODE = -4
    private const val UID_TETHERING_CODE = -5
    private const val UID_SYSTEM_CODE = 1000

    /**
     * Combina consumos Wi-Fi y móviles por UID y los ordena de mayor a menor consumo total.
     */
    fun buildSortedItems(
      wifiPerUid: Map<Int, Long>,
      mobilePerUid: Map<Int, Long>,
      uidLabels: Map<Int, Pair<String, String>>,
    ): List<AppDataUsageItem> {
      val allUids = (wifiPerUid.keys + mobilePerUid.keys).toSet()
      return allUids
        .map { uid ->
          val wifi = (wifiPerUid[uid] ?: 0L).coerceAtLeast(0L)
          val mobile = (mobilePerUid[uid] ?: 0L).coerceAtLeast(0L)
          val (label, pkg) = uidLabels[uid] ?: ("App #$uid" to "uid:$uid")
          AppDataUsageItem(
            uid = uid,
            appName = label,
            packageName = pkg,
            wifiBytes = wifi,
            mobileBytes = mobile,
          )
        }
        .filter { it.totalBytes > 0L }
        .sortedByDescending { it.totalBytes }
    }
  }
}
