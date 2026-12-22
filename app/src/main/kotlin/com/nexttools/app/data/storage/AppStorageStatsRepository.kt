package com.nexttools.app.data.storage

import android.app.AppOpsManager
import android.app.usage.StorageStatsManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Process
import android.os.storage.StorageManager
import android.provider.Settings
import androidx.core.net.toUri
import com.nexttools.app.domain.model.AppStorageBreakdown
import com.nexttools.app.domain.model.AppStorageSummary
import com.nexttools.app.domain.model.ManagedAppItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Repositorio de Capa 1 (100 % SDK público Android 8–16) para leer el desglose real
 * de APK, datos y caché temporal por aplicación mediante [StorageStatsManager].
 */
class AppStorageStatsRepository(private val context: Context) {

  /**
   * Comprueba si el usuario ha concedido el permiso especial de Acceso de Uso
   * (`PACKAGE_USAGE_STATS`) requerido por Android para leer tamaños reales por paquete.
   */
  @Suppress("DEPRECATION")
  fun hasUsageStatsPermission(): Boolean {
    val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
    val mode =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        appOps.unsafeCheckOpNoThrow(
          AppOpsManager.OPSTR_GET_USAGE_STATS,
          Process.myUid(),
          context.packageName,
        )
      } else {
        appOps.checkOpNoThrow(
          AppOpsManager.OPSTR_GET_USAGE_STATS,
          Process.myUid(),
          context.packageName,
        )
      }
    return mode == AppOpsManager.MODE_ALLOWED
  }

  /**
   * Construye el Intent seguro para abrir la pantalla nativa de Acceso de Uso del sistema.
   */
  fun createUsageAccessSettingsIntent(): Intent =
    Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        data = "package:${context.packageName}".toUri()
      }
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

  /** Intent genérico sin URI de paquete para OEMs que rechazan el filtro `package:` en Acceso de Uso. */
  fun createFallbackUsageAccessSettingsIntent(): Intent =
    Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

  /**
   * Enriquece una lista de aplicaciones gestionables con sus métricas reales de APK, datos y caché.
   * Si falta el permiso de Acceso de Uso, conserva los pesos APK estimados sin lanzar excepciones.
   */
  suspend fun enrichAppsWithStorageStats(
    apps: List<ManagedAppItem>,
  ): Pair<List<ManagedAppItem>, AppStorageSummary> =
    withContext(Dispatchers.IO) {
      val granted = hasUsageStatsPermission()
      if (!granted || apps.isEmpty()) {
        return@withContext apps to
          AppStorageSummary(
            hasUsageAccessPermission = granted,
            analyzedAppsCount = 0,
          )
      }

      val storageStatsManager =
        context.getSystemService(Context.STORAGE_STATS_SERVICE) as? StorageStatsManager
          ?: return@withContext apps to AppStorageSummary(hasUsageAccessPermission = false)

      val userHandle = Process.myUserHandle()
      val breakdowns = HashMap<String, AppStorageBreakdown>(apps.size)

      for (item in apps) {
        ensureActive()
        val storageUuid =
          runCatching { context.packageManager.getApplicationInfo(item.packageName, 0).storageUuid }
            .getOrDefault(StorageManager.UUID_DEFAULT)
        val stats =
          try {
            storageStatsManager.queryStatsForPackage(
              storageUuid,
              item.packageName,
              userHandle,
            )
          } catch (cancelled: CancellationException) {
            throw cancelled
          } catch (_: Throwable) {
            null
          } ?: continue

        val cacheBytes = stats.cacheBytes.coerceAtLeast(0L)
        val rawDataBytes = stats.dataBytes.coerceAtLeast(0L)
        // Android reporta dataBytes incluyendo cacheBytes; restamos caché para mostrar datos netos reales
        val netDataBytes = (rawDataBytes - cacheBytes).coerceAtLeast(0L)
        val apkBytes = stats.appBytes.coerceAtLeast(0L)

        breakdowns[item.packageName] =
          AppStorageBreakdown(
            packageName = item.packageName,
            apkBytes = apkBytes,
            dataBytes = netDataBytes,
            cacheBytes = cacheBytes,
          )
      }

      mergeBreakdowns(apps = apps, breakdowns = breakdowns, hasUsagePermission = true)
    }

  companion object {
    private const val BYTES_PER_MB = 1024f * 1024f

    /**
     * Función pura y determinista para fusionar desgloses reales y calcular el resumen de caché.
     */
    fun mergeBreakdowns(
      apps: List<ManagedAppItem>,
      breakdowns: Map<String, AppStorageBreakdown>,
      hasUsagePermission: Boolean,
    ): Pair<List<ManagedAppItem>, AppStorageSummary> {
      var totalCache = 0L
      var totalData = 0L
      var totalApk = 0L
      var analyzed = 0

      val enriched =
        apps.map { app ->
          val detail = breakdowns[app.packageName]
          if (detail == null) {
            app
          } else {
            analyzed += 1
            totalCache += detail.cacheBytes
            totalData += detail.dataBytes
            totalApk += detail.apkBytes
            val totalMb = detail.totalBytes.toFloat() / BYTES_PER_MB
            app.copy(
              sizeMb = if (totalMb > 0f) totalMb else app.sizeMb,
              apkBytes = detail.apkBytes,
              dataBytes = detail.dataBytes,
              cacheBytes = detail.cacheBytes,
              hasRealStorageStats = true,
            )
          }
        }

      val topCache =
        enriched
          .filter { it.hasRealStorageStats && it.cacheBytes > 0L }
          .sortedByDescending { it.cacheBytes }
          .take(8)

      val summary =
        AppStorageSummary(
          hasUsageAccessPermission = hasUsagePermission,
          analyzedAppsCount = analyzed,
          totalCacheBytes = totalCache,
          totalDataBytes = totalData,
          totalApkBytes = totalApk,
          topCacheApps = topCache,
        )

      return enriched to summary
    }
  }
}
