package com.nexttools.app.core.resilience

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.runtime.Immutable
import androidx.core.net.toUri
import java.util.Locale

/**
 * Estado explícito de salud y disponibilidad de cualquier sensor, radio o herramienta física.
 * Nunca asume que el dispositivo es nuevo ni que todo el hardware está presente o sano.
 */
enum class HardwareAvailabilityStatus(val label: String) {
  ACTIVO("Funcionando"),
  BUSCANDO("Buscando señal"),
  NO_INCLUIDO("No incluido en este equipo"),
  DESACTIVADO("Apagado o sin permiso"),
  SIN_RESPUESTA("Sin respuesta"),
  FALLO_AISLADO("Detenido por protección"),
}

/**
 * Fase progresiva del reloj guardián (watchdog) del GPS para evitar bucles infinitos.
 */
enum class GpsWatchdogPhase {
  BUSCANDO_NORMAL,
  TARDANDO_INTERIORES,
  DETENIDO_SIN_SENAL,
}

/**
 * Fase progresiva del reloj guardián del Escáner QR para guiar al usuario y evitar calentamiento.
 */
enum class QrWatchdogPhase {
  ESCANEANDO,
  MOSTRAR_CONSEJOS,
  PAUSADO_POR_INACTIVIDAD,
}

/**
 * Resultado de la cadena de respaldo al abrir coordenadas en equipos con o sin Google Maps.
 */
enum class MapOpenOutcome(val userMessage: String) {
  OPENED_MAP_APP("Abriendo coordenadas en tu app de mapas."),
  OPENED_WEB_MAP("Sin app de mapas: abriendo mapa web en el navegador."),
  OPENED_SHARE_SHEET("Sin app de mapas ni navegador: comparte o guarda tus coordenadas (ya copiadas)."),
  COPIED_ONLY("No hay app de mapas instalada. Coordenadas copiadas al portapapeles."),
  BLOCKED_OFFLINE("Modo 100 % Offline activo: coordenadas copiadas al portapapeles sin usar internet."),
  INVALID_COORDS("Las coordenadas aún no están listas."),
}

/**
 * Ficha educativa en lenguaje sencillo para explicar qué es y para qué sirve cada sensor.
 */
@Immutable
data class SensorGuideEntry(
  val title: String,
  val plainDescription: String,
  val whatIfMissing: String,
)

/**
 * Políticas deterministas de relojes guardianes (watchdogs) y disyuntores para entornos difíciles.
 * 100 % puras y verificables en pruebas unitarias JVM.
 */
object LivenessWatchdogPolicy {
  const val SENSOR_SILENCE_TIMEOUT_MS = 4_000L
  const val GPS_SLOW_HINT_MS = 12_000L
  const val GPS_STALL_TIMEOUT_MS = 30_000L
  const val QR_HELP_HINT_MS = 8_000L
  const val QR_IDLE_PAUSE_MS = 45_000L
  const val QR_LOW_LIGHT_LUMA_THRESHOLD = 42
  const val MIC_SILENCE_STALL_MS = 5_000L
  const val FLASH_MAX_CONSECUTIVE_FAILURES = 3
  const val FLASH_MAX_PATTERN_MS = 10L * 60_000L

  /** Evalúa la fase actual de búsqueda de señal GPS según el tiempo transcurrido sin coordenadas. */
  fun evaluateGpsPhase(elapsedWithoutFixMs: Long, hasCoordinates: Boolean): GpsWatchdogPhase =
    when {
      hasCoordinates -> GpsWatchdogPhase.BUSCANDO_NORMAL
      elapsedWithoutFixMs >= GPS_STALL_TIMEOUT_MS -> GpsWatchdogPhase.DETENIDO_SIN_SENAL
      elapsedWithoutFixMs >= GPS_SLOW_HINT_MS -> GpsWatchdogPhase.TARDANDO_INTERIORES
      else -> GpsWatchdogPhase.BUSCANDO_NORMAL
    }

  /** Evalúa la fase del escáner QR según el tiempo transcurrido sin leer ningún código. */
  fun evaluateQrPhase(elapsedWithoutScanMs: Long): QrWatchdogPhase =
    when {
      elapsedWithoutScanMs >= QR_IDLE_PAUSE_MS -> QrWatchdogPhase.PAUSADO_POR_INACTIVIDAD
      elapsedWithoutScanMs >= QR_HELP_HINT_MS -> QrWatchdogPhase.MOSTRAR_CONSEJOS
      else -> QrWatchdogPhase.ESCANEANDO
    }

  /** Indica si un sensor presente en la placa lleva demasiado tiempo mudo (posible fallo o bloqueo). */
  fun isSensorUnresponsive(
    isHardwarePresent: Boolean,
    hasReceivedEvent: Boolean,
    elapsedMs: Long,
  ): Boolean = isHardwarePresent && !hasReceivedEvent && elapsedMs >= SENSOR_SILENCE_TIMEOUT_MS

  /** Indica si el micrófono entrega señal completamente plana (ceros continuos) durante demasiado tiempo. */
  fun isMicrophoneFlatStalled(continuousFlatMs: Long): Boolean = continuousFlatMs >= MIC_SILENCE_STALL_MS

  /** Indica si el disyuntor de la linterna debe cortar el bucle ante fallos repetidos del LED. */
  fun shouldTripFlashlightBreaker(consecutiveFailures: Int): Boolean =
    consecutiveFailures >= FLASH_MAX_CONSECUTIVE_FAILURES
}

/**
 * Catálogo educativo en español cotidiano: explica cada herramienta sin jerga técnica.
 */
object SensorEducationalCatalog {
  val guides: List<SensorGuideEntry> =
    listOf(
      SensorGuideEntry(
        title = "Detector de metales y Brújula (Magnetómetro)",
        plainDescription = "Mide el campo magnético natural de la Tierra para señalar el Norte y detectar imanes o metales cercanos.",
        whatIfMissing = "Algunos equipos económicos no traen este chip. No es una falla: simplemente no incluye brújula magnética.",
      ),
      SensorGuideEntry(
        title = "Nivel de burbuja y Vibración (Acelerómetro)",
        plainDescription = "Detecta hacia dónde inclinas el teléfono y cuánto se mueve o vibra sobre una superficie.",
        whatIfMissing = "Si no responde al mover el equipo, puede estar bloqueado por ahorro extremo o presentar daño físico.",
      ),
      SensorGuideEntry(
        title = "Sensor de luz (Luxómetro)",
        plainDescription = "Mide cuánta luz hay a tu alrededor para ayudar al brillo automático de la pantalla.",
        whatIfMissing = "Algunos modelos calculan la luz usando la cámara frontal y no tienen sensor de luz independiente.",
      ),
      SensorGuideEntry(
        title = "Barómetro (Presión atmosférica)",
        plainDescription = "Mide la presión del aire para estimar cambios de clima y tu altura aproximada sobre el nivel del mar.",
        whatIfMissing = "Es común que solo equipos de gama media-alta o alta incluyan barómetro físico.",
      ),
      SensorGuideEntry(
        title = "Sensor de proximidad",
        plainDescription = "Detecta cuando acercas el teléfono a tu oído para apagar la pantalla durante una llamada y evitar toques accidentales.",
        whatIfMissing = "Algunos teléfonos modernos usan proximidad virtual por pantalla o ultrasonido y no reportan distancia en centímetros.",
      ),
    )
}

/**
 * Cadenas de respaldo seguras para acciones externas (Mapas sin Google, Ajustes de Ubicación y Compartir).
 */
object ResilientFallbackIntents {

  /** Abre los ajustes de ubicación de Android con respaldo a ajustes generales si el fabricante los cambió. */
  fun openLocationSourceSettings(context: Context): Boolean {
    val primary = Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (runCatching { context.startActivity(primary) }.isSuccess) return true
    val fallback = Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    return runCatching { context.startActivity(fallback) }.isSuccess
  }

  /** Copia coordenadas limpias al portapapeles del sistema. */
  fun copyCoordinatesToClipboard(context: Context, lat: Double, lon: Double): Boolean =
    runCatching {
      val coords = formatCoordinates(lat, lon)
      val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
      cb.setPrimaryClip(ClipData.newPlainText("Coordenadas GPS", coords))
      true
    }.getOrDefault(false)

  /** Abre el selector nativo de Android para compartir ubicación por mensajería, notas o correo. */
  fun shareCoordinatesAsText(context: Context, lat: Double, lon: Double): Boolean {
    val coords = formatCoordinates(lat, lon)
    val osmLink = String.format(Locale.US, "https://www.openstreetmap.org/?mlat=%.6f&mlon=%.6f#map=16/%.6f/%.6f", lat, lon, lat, lon)
    val body = "Mi ubicación actual: $coords\nMapa abierto: $osmLink"
    val shareIntent =
      Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, "Ubicación GPS")
        putExtra(Intent.EXTRA_TEXT, body)
      }
    val chooser = Intent.createChooser(shareIntent, "Compartir ubicación").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    return runCatching { context.startActivity(chooser) }.isSuccess
  }

  /**
   * Cadena de respaldo de 4 pasos para abrir coordenadas incluso en teléfonos sin Google Maps ni navegador:
   * 1) App de mapas (`geo:`) → 2) OpenStreetMap en navegador → 3) Compartir como texto → 4) Copiar al portapapeles.
   */
  fun openCoordinatesWithFallback(
    context: Context,
    lat: Double,
    lon: Double,
    offlineModeEnabled: Boolean,
  ): MapOpenOutcome {
    if (!lat.isFinite() || !lon.isFinite()) return MapOpenOutcome.INVALID_COORDS
    if (offlineModeEnabled) {
      copyCoordinatesToClipboard(context, lat, lon)
      return MapOpenOutcome.BLOCKED_OFFLINE
    }

    val geoUri = String.format(Locale.US, "geo:%.6f,%.6f?q=%.6f,%.6f(Mi%%20Ubicacion)", lat, lon, lat, lon).toUri()
    val geoIntent = Intent(Intent.ACTION_VIEW, geoUri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (geoIntent.resolveActivity(context.packageManager) != null && runCatching { context.startActivity(geoIntent) }.isSuccess) {
      return MapOpenOutcome.OPENED_MAP_APP
    }

    val webUri = String.format(Locale.US, "https://www.openstreetmap.org/?mlat=%.6f&mlon=%.6f#map=16/%.6f/%.6f", lat, lon, lat, lon).toUri()
    val webIntent = Intent(Intent.ACTION_VIEW, webUri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (webIntent.resolveActivity(context.packageManager) != null && runCatching { context.startActivity(webIntent) }.isSuccess) {
      return MapOpenOutcome.OPENED_WEB_MAP
    }

    copyCoordinatesToClipboard(context, lat, lon)
    return if (shareCoordinatesAsText(context, lat, lon)) {
      MapOpenOutcome.OPENED_SHARE_SHEET
    } else {
      MapOpenOutcome.COPIED_ONLY
    }
  }

  fun formatCoordinates(lat: Double, lon: Double): String = String.format(Locale.US, "%.6f, %.6f", lat, lon)
}
