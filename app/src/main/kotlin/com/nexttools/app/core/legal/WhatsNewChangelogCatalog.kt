package com.nexttools.app.core.legal

import androidx.compose.runtime.Immutable

/**
 * Categoría semántica según la convención Keep a Changelog para etiquetas visuales claras.
 */
enum class WhatsNewCategory(val label: String) {
  NUEVO("Nuevo"),
  MEJORA("Mejora"),
  CORRECCION("Corrección"),
  SEGURIDAD("Seguridad"),
}

/**
 * Elemento destacado dentro del modal de novedades «¿Qué hay de nuevo?» por versión.
 */
@Immutable
data class WhatsNewHighlight(
  val badge: String,
  val title: String,
  val detail: String,
  val category: WhatsNewCategory = WhatsNewCategory.MEJORA,
)

/**
 * Entrada de novedades correspondiente a una versión específica (`versionCode` + `versionName`).
 */
@Immutable
data class WhatsNewEntry(
  val versionCode: Int,
  val versionName: String,
  val headline: String,
  val highlights: List<WhatsNewHighlight>,
)

/**
 * Catálogo puro en memoria de novedades por versión para mostrar automáticamente
 * apenas el usuario abre NextTools después de una actualización (100 % offline y testable en JVM).
 */
object WhatsNewChangelogCatalog {

  val ENTRIES: List<WhatsNewEntry> =
    listOf(
      WhatsNewEntry(
        versionCode = 41,
        versionName = "3.1.0",
        headline = "Diseño Calmo Material 3, Radar de Archivos/2º Plano y Perfiles Rápidos",
        highlights =
          listOf(
            WhatsNewHighlight(
              badge = "Diseño",
              title = "Interfaz calma Material 3 agrupada",
              detail =
                "Secciones más limpias y descansadas en Salud, Limpieza, Red y Utilidades, " +
                  "con detección pasiva de Root y mosaicos rápidos del sistema.",
              category = WhatsNewCategory.MEJORA,
            ),
            WhatsNewHighlight(
              badge = "Energía",
              title = "Perfiles rápidos y carga inteligente 80 %",
              detail =
                "Cambia en un toque entre Ahorro, Equilibrado y Juego, y recibe aviso " +
                  "silencioso con píldora en vivo al alcanzar tu meta de carga.",
              category = WhatsNewCategory.NUEVO,
            ),
            WhatsNewHighlight(
              badge = "Privacidad",
              title = "Radar de inicio automático y archivos pesados",
              detail =
                "Detecta apps con inicio automático o permisos en 2º plano (con lote seguro), " +
                  "y clasifica archivos SAF grandes (≥ 20 MB) por categoría.",
              category = WhatsNewCategory.SEGURIDAD,
            ),
            WhatsNewHighlight(
              badge = "PDF/Fotos",
              title = "Zoom HD, modos de lectura y compresión local",
              detail =
                "El visor PDF suma zoom hasta 3.5×, modos Nocturno/Sepia e Ir a página, " +
                  "junto a unión de PDF, compresión de fotos y comparador DNS DoH.",
              category = WhatsNewCategory.NUEVO,
            ),
          ),
      ),
      WhatsNewEntry(
        versionCode = 40,
        versionName = "3.0.0",
        headline = "NextTools 3.0: Android 17 (API 37), blindaje forense y fluidez R8 verificada",
        highlights =
          listOf(
            WhatsNewHighlight(
              badge = "Android 17",
              title = "Generación Android 17 (API 37) y Red local transparente",
              detail =
                "Compatibilidad completa Android 8–17 con permiso Red local (Dispositivos cercanos) en " +
                  "escáner LAN, ping al router y pruebas a IPs locales, más Live Updates y Modo Escritorio.",
              category = WhatsNewCategory.NUEVO,
            ),
            WhatsNewHighlight(
              badge = "Seguridad",
              title = "Blindaje forense de archivos compartidos y privacidad real",
              detail =
                "Validación estricta de URIs compartidas contra reflexión interna y traversal, Selector de " +
                  "Fotos sin permiso de galería (PickVisualMedia) y consultas acotadas sin QUERY_ALL_PACKAGES.",
              category = WhatsNewCategory.SEGURIDAD,
            ),
            WhatsNewHighlight(
              badge = "Estabilidad",
              title = "Auditoría estática con 0 errores y ventanas redimensionables",
              detail =
                "Corrección integral de formato regional en Compose, medidas reales de ventana con " +
                  "LocalWindowInfo, guardado fuera del hilo principal y trazas Swappy cerradas en finally.",
              category = WhatsNewCategory.CORRECCION,
            ),
            WhatsNewHighlight(
              badge = "Textos",
              title = "Guías actualizadas en toda la aplicación",
              detail =
                "Descripciones claras en Accesos Rápidos (10 pruebas), Buscador, Acerca de (Android 8–17), " +
                  "Asistente Proactivo, Cortafuegos VPN local y Política de Privacidad.",
              category = WhatsNewCategory.MEJORA,
            ),
          ),
      ),
      WhatsNewEntry(
        versionCode = 39,
        versionName = "2.9.8",
        headline = "Estándar Android 17 (API 37), modo AMOLED, Red local protegida y 60 FPS",
        highlights =
          listOf(
            WhatsNewHighlight(
              badge = "Android 17",
              title = "Soporte oficial Android 17 (API 37) y permiso Red local",
              detail =
                "Flujo guiado para el permiso Red local (Dispositivos cercanos) en escáner LAN, ping al router " +
                  "y pruebas a IPs locales, audio blindado en primer plano y permisos explícitos al compartir archivos.",
              category = WhatsNewCategory.SEGURIDAD,
            ),
            WhatsNewHighlight(
              badge = "AMOLED",
              title = "Modo Negro Puro AMOLED (#000000) y Material 3 Expressive",
              detail =
                "Activa fondos negro real en Apariencia y alertas para ahorrar batería en pantallas OLED " +
                  "conservando acentos vibrantes Material You y respuestas táctiles fluidas.",
              category = WhatsNewCategory.NUEVO,
            ),
            WhatsNewHighlight(
              badge = "Sistema",
              title = "Píldoras en vivo, notificaciones agrupadas y Modo Escritorio",
              detail =
                "Escaneos activos con píldora en vivo (Live Updates API 36–37), alertas agrupadas en InboxStyle " +
                  "sin resúmenes huérfanos, y ventanas redimensionables sin bloqueos ni reinicios.",
              category = WhatsNewCategory.NUEVO,
            ),
            WhatsNewHighlight(
              badge = "Red real",
              title = "Latencia real al router y velocidad en MB/s en Chequeo Rápido",
              detail =
                "Reemplaza el enlace teórico Wi-Fi por ping local real al router (ms) y, al medir velocidad, " +
                  "muestra el resultado en MB/s reales y Mbps (1 MB/s = 8 Mbps) con etiqueta «Enlace al router».",
              category = WhatsNewCategory.MEJORA,
            ),
            WhatsNewHighlight(
              badge = "Fluidez",
              title = "Changelog y revelado circular bloqueados a 60 FPS exactos",
              detail =
                "Sincronización por fotograma a 60 FPS (16.67 ms) con caché geométrica, favoritas/recientes " +
                  "y guías claras antes de cada escaneo sin trabajo extra en pantallas de 90/120 Hz.",
              category = WhatsNewCategory.MEJORA,
            ),
          ),
      ),
      WhatsNewEntry(
        versionCode = 38,
        versionName = "2.9.8",
        headline = "Chequeo Rápido, favoritas en buscador, revelado a 60 FPS y auditoría Wi-Fi",
        highlights =
          listOf(
            WhatsNewHighlight(
              badge = "Novedades",
              title = "Cartelera con pestañas, índice y revelado a 60 FPS",
              detail =
                "Explora «Actual», el catálogo completo «Funciones» con acceso directo " +
                  "y el «Historial» con transiciones circulares fijadas a 60 FPS estables.",
              category = WhatsNewCategory.NUEVO,
            ),
            WhatsNewHighlight(
              badge = "Experiencia",
              title = "Chequeo Rápido en 1 toque, favoritas y guías iniciales",
              detail =
                "Resumen inmediato de batería, espacio y red en Inicio, herramientas favoritas " +
                  "y recientes en el buscador rápido, y estados iniciales claros en cada escáner.",
              category = WhatsNewCategory.NUEVO,
            ),
            WhatsNewHighlight(
              badge = "Wi-Fi",
              title = "Diálogo de auditoría de seguridad en redes nuevas",
              detail =
                "Al conectarte a una red nueva muestra nivel de riesgo, recomendación práctica, " +
                  "señal en dBm y botón directo para analizar la red local.",
              category = WhatsNewCategory.SEGURIDAD,
            ),
            WhatsNewHighlight(
              badge = "Privacidad",
              title = "Gestión de redes Wi-Fi de confianza (SHA-256)",
              detail =
                "Lista desplegable para olvidar una red o todas al instante usando solo huellas " +
                  "truncadas, sin almacenar nombres ni contraseñas en claro.",
              category = WhatsNewCategory.SEGURIDAD,
            ),
            WhatsNewHighlight(
              badge = "Privilegios",
              title = "Indicador dinámico de Shizuku y Root en vivo",
              detail =
                "Barra de estado con transiciones fluidas que refleja con claridad si estás en " +
                  "modo Estándar, Shizuku o Power Root.",
              category = WhatsNewCategory.MEJORA,
            ),
            WhatsNewHighlight(
              badge = "Instalador",
              title = "Pulido y limpieza del instalador de APK",
              detail =
                "Mejor manejo de sesiones de instalación, prevención de duplicados y borrado " +
                  "garantizado de archivos temporales al salir.",
              category = WhatsNewCategory.MEJORA,
            ),
            WhatsNewHighlight(
              badge = "Estabilidad",
              title = "Cancelación cooperativa y código más modular",
              detail =
                "Paradas limpias en pruebas de almacenamiento, blindaje de contexto de aplicación " +
                  "y mayor margen en los archivos clave de la app.",
              category = WhatsNewCategory.CORRECCION,
            ),
          ),
      ),
    ) + WhatsNewHistoricalEntries.LEGACY_ENTRIES

  /**
   * Indica si se debe mostrar automáticamente la ventana de novedades para el `currentVersionCode`.
   */
  fun shouldShowWhatsNew(lastSeenVersionCode: Int, currentVersionCode: Int): Boolean =
    currentVersionCode > 0 && currentVersionCode > lastSeenVersionCode

  /**
   * Obtiene la entrada exacta para [versionCode], o la más reciente disponible como respaldo seguro.
   */
  fun resolveForVersion(versionCode: Int): WhatsNewEntry =
    ENTRIES.firstOrNull { it.versionCode == versionCode } ?: ENTRIES.first()

  /**
   * Devuelve las novedades acumuladas desde la última versión vista por el usuario hasta [currentVersionCode].
   * Si es instalación nueva (`<= 0`) o reapertura manual (`>= currentVersionCode`), devuelve solo la versión actual.
   */
  fun entriesSince(lastSeenVersionCode: Int, currentVersionCode: Int): List<WhatsNewEntry> {
    if (lastSeenVersionCode <= 0 || lastSeenVersionCode >= currentVersionCode) {
      return listOf(resolveForVersion(currentVersionCode))
    }
    val missed =
      ENTRIES
        .filter { it.versionCode in (lastSeenVersionCode + 1)..currentVersionCode }
        .sortedByDescending { it.versionCode }
    return missed.ifEmpty { listOf(resolveForVersion(currentVersionCode)) }
  }
}
