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
        versionCode = 42,
        versionName = "3.1.2",
        headline = "Parche 3.1.2: blindaje forense de bóveda, APK, anti-SSRF IPv6 y concurrencia",
        highlights =
          listOf(
            WhatsNewHighlight(
              badge = "Privacidad",
              title = "Bóveda con FLAG_SECURE, limpieza en segundo plano y QR Wi-Fi solo en RAM",
              detail =
                "Bloquea capturas y miniaturas de recientes mientras haya secretos en pantalla, borra claves " +
                  "al pasar a segundo plano (ON_PAUSE), mejora el borrado automático del portapapeles en Android 10+ " +
                  "y evita compartir texto descifrado accidentalmente.",
              category = WhatsNewCategory.SEGURIDAD,
            ),
            WhatsNewHighlight(
              badge = "APK y Red",
              title = "Staging APK aislado, anti-traversal codificado y anti-SSRF IPv6 ampliado",
              detail =
                "Protege el instalador contra toques simultáneos con exclusión mutua y carpetas por tarea, " +
                  "bloquea rutas %2f/%5c/%00 en URIs compartidas y cubre túneles NAT64, 6to4, Teredo y DNS acotado.",
              category = WhatsNewCategory.SEGURIDAD,
            ),
            WhatsNewHighlight(
              badge = "Exportación",
              title = "Verificación SAF real en QR e historial y exclusión de respaldos locales",
              detail =
                "Comprueba el guardado real y limpia archivos vacíos al exportar QR PNG o reportes CSV/JSON/PDF, " +
                  "excluye archivos internos de respaldos en la nube y migraciones D2D.",
              category = WhatsNewCategory.CORRECCION,
            ),
            WhatsNewHighlight(
              badge = "Estabilidad",
              title = "Visor PDF sin páginas obsoletas, logs solo en debug y antirebote",
              detail =
                "Muestra error limpio si falla una página PDF, evita condiciones de carrera al acercar y cambiar " +
                  "de página, silencia trazas en compilación comercial y frena toques repetidos en VPN y Radar.",
              category = WhatsNewCategory.CORRECCION,
            ),
          ),
      ),
      WhatsNewEntry(
        versionCode = 41,
        versionName = "3.1.1",
        headline = "Parche 3.1.1: verificación real post-acción, timeouts seguros y cero falsos éxitos",
        highlights =
          listOf(
            WhatsNewHighlight(
              badge = "Almacenamiento",
              title = "Borrado SAF verificado y orden seguro de carpetas vacías",
              detail =
                "Cada eliminación comprueba si el archivo desapareció realmente en el dispositivo, " +
                  "borra carpetas anidadas de adentro hacia afuera, acota el tiempo de espera y explica cualquier bloqueo de Android.",
              category = WhatsNewCategory.CORRECCION,
            ),
            WhatsNewHighlight(
              badge = "Fotos y PDF",
              title = "Formato WebP/JPEG exacto y rollback automático de archivos de 0 B",
              detail =
                "Corrige el tipo MIME al alternar entre WebP y JPEG en el compresor, limpia archivos huérfanos " +
                  "vacíos si un guardado falla o tarda demasiado y agrega cancelación cooperativa en unión de PDFs.",
              category = WhatsNewCategory.CORRECCION,
            ),
            WhatsNewHighlight(
              badge = "Gobernanza",
              title = "Verificación real en segundo plano, limpieza rápida y perfiles",
              detail =
                "Confirma RUN_ANY_IN_BACKGROUND en Android 9+, mide el ahorro real en almacenamiento (StatFs) " +
                  "al recortar cachés y protege los perfiles rápidos contra bloqueos de Shizuku o Root.",
              category = WhatsNewCategory.MEJORA,
            ),
            WhatsNewHighlight(
              badge = "Red y VPN",
              title = "Comparativa DNS sin cuelgues y cortafuegos transparente",
              detail =
                "Acota la consulta DNS del sistema para evitar esperas largas con routers sin respuesta y " +
                  "muestra el conteo exacto de apps bloqueadas activas frente a desinstaladas en el cortafuegos local.",
              category = WhatsNewCategory.CORRECCION,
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
