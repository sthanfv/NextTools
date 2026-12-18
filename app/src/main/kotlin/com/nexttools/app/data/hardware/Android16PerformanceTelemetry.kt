package com.nexttools.app.data.hardware

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.health.SystemHealthManager
import android.view.Display
import android.view.View
import androidx.annotation.RequiresApi
import com.nexttools.app.domain.model.AdaptivePerformanceInfo
import kotlin.math.roundToInt

/**
 * Sonda 100 % pública de estándares de rendimiento de Android 15–16 (API 35–36):
 * - ADPF CPU/GPU Headroom (`SystemHealthManager.getCpuHeadroom` / `getGpuHeadroom`, ejecutado siempre en IO).
 * - Tasa de Refresco Adaptativa (`Display.hasArrSupport` y `Display.getSuggestedFrameRate`).
 * - Votación de categoría de refresco en vistas (`View.REQUESTED_FRAME_RATE_CATEGORY_HIGH`).
 *
 * En Android 8–15 degrada de forma segura sin excepciones ni overhead.
 */
object Android16PerformanceTelemetry {

  /**
   * Consulta telemetría ADPF y capacidades ARR fuera del hilo principal.
   */
  fun probe(context: Context): AdaptivePerformanceInfo {
    val display = resolveDefaultDisplay(context)
    val (cpuPct, gpuPct) =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
        readAdpfHeadroomApi36(context)
      } else {
        null to null
      }
    val (arrSupported, normalHz, highHz) =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA && display != null) {
        readArrDisplayInfoApi36(display)
      } else {
        Triple(false, null, null)
      }
    return AdaptivePerformanceInfo(
      cpuHeadroomPct = cpuPct,
      gpuHeadroomPct = gpuPct,
      arrSupported = arrSupported,
      suggestedNormalHz = normalHz,
      suggestedHighHz = highHz,
      verdictLabel = classifyAdpfVerdict(cpuPct, gpuPct, arrSupported),
    )
  }

  /**
   * Devuelve la frecuencia alta recomendada por ARR en Android 16 cuando el panel la soporta,
   * permitiendo fluidez sin saltos bruscos de modo de pantalla.
   */
  fun resolveArrPreferredHighHz(display: Display?): Float? {
    if (display == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.BAKLAVA) return null
    return readArrHighHzApi36(display)
  }

  /**
   * Vota categoría de refresco alta en una vista activa (como el visor CameraX) en Android 15–16
   * y libera el voto al salir para cuidar la batería.
   */
  fun applyViewFrameRateVote(view: View?, highRefreshRequested: Boolean) {
    if (view == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return
    applyViewFrameRateVoteApi35(view, highRefreshRequested)
  }

  /**
   * Normaliza un valor flotante de margen ADPF (`[0f..100f]` o `NaN`) a porcentaje entero seguro.
   */
  fun normalizeHeadroomPercent(raw: Float?): Int? {
    if (raw == null || !raw.isFinite() || raw < 0f) return null
    return raw.roundToInt().coerceIn(0, 100)
  }

  /**
   * Normaliza una frecuencia sugerida por ARR a Hz válidos (`[24f..240f]`).
   */
  fun normalizeSuggestedHz(rawHz: Float?): Float? {
    if (rawHz == null || !rawHz.isFinite() || rawHz < 24f || rawHz > 240f) return null
    return rawHz
  }

  /**
   * Traduce los márgenes ADPF CPU/GPU y el soporte ARR a un veredicto claro en español cotidiano.
   */
  fun classifyAdpfVerdict(
    cpuHeadroomPct: Int?,
    gpuHeadroomPct: Int?,
    arrSupported: Boolean,
  ): String {
    val lowest = listOfNotNull(cpuHeadroomPct, gpuHeadroomPct).minOrNull()
    val base =
      when {
        lowest == null -> if (arrSupported) "Panel con refresco adaptativo (ARR)" else "Estándar del sistema"
        lowest >= 65 -> "Holgado para 120 FPS y tareas exigentes"
        lowest >= 35 -> "Capacidad equilibrada con carga moderada"
        else -> "Carga elevada: conviene reducir apps en segundo plano"
      }
    return if (lowest != null && arrSupported) "$base • ARR activo" else base
  }

  private fun resolveDefaultDisplay(context: Context): Display? =
    runCatching {
      val dm = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
      dm?.getDisplay(Display.DEFAULT_DISPLAY)
    }.getOrNull()

  @RequiresApi(Build.VERSION_CODES.BAKLAVA)
  private fun readAdpfHeadroomApi36(context: Context): Pair<Int?, Int?> {
    val shm = context.getSystemService(Context.SYSTEM_HEALTH_SERVICE) as? SystemHealthManager
      ?: return null to null
    val cpu = normalizeHeadroomPercent(runCatching { shm.getCpuHeadroom(null) }.getOrNull())
    val gpu = normalizeHeadroomPercent(runCatching { shm.getGpuHeadroom(null) }.getOrNull())
    return cpu to gpu
  }

  @RequiresApi(Build.VERSION_CODES.BAKLAVA)
  private fun readArrDisplayInfoApi36(display: Display): Triple<Boolean, Float?, Float?> {
    val supported = runCatching { display.hasArrSupport() }.getOrDefault(false)
    if (!supported) return Triple(false, null, null)
    val normalHz =
      normalizeSuggestedHz(
        runCatching { display.getSuggestedFrameRate(Display.FRAME_RATE_CATEGORY_NORMAL) }.getOrNull(),
      )
    val highHz =
      normalizeSuggestedHz(
        runCatching { display.getSuggestedFrameRate(Display.FRAME_RATE_CATEGORY_HIGH) }.getOrNull(),
      )
    return Triple(true, normalHz, highHz)
  }

  @RequiresApi(Build.VERSION_CODES.BAKLAVA)
  private fun readArrHighHzApi36(display: Display): Float? {
    val supported = runCatching { display.hasArrSupport() }.getOrDefault(false)
    if (!supported) return null
    return normalizeSuggestedHz(
      runCatching { display.getSuggestedFrameRate(Display.FRAME_RATE_CATEGORY_HIGH) }.getOrNull(),
    )
  }

  @RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
  private fun applyViewFrameRateVoteApi35(view: View, highRefreshRequested: Boolean) {
    runCatching {
      view.requestedFrameRate =
        if (highRefreshRequested) View.REQUESTED_FRAME_RATE_CATEGORY_HIGH
        else View.REQUESTED_FRAME_RATE_CATEGORY_NO_PREFERENCE
    }
  }
}
