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
        versionCode = 39,
        versionName = "2.9.8",
        headline = "Estándar Android 16 completo, modo AMOLED, ping real al router y 60 FPS",
        highlights =
          listOf(
            WhatsNewHighlight(
              badge = "AMOLED",
              title = "Modo Negro Puro AMOLED (#000000) y Material 3 Expressive",
              detail =
                "Activa fondos negro real en Apariencia y alertas para ahorrar batería en pantallas OLED " +
                  "conservando acentos vibrantes Material You y respuestas táctiles fluidas.",
              category = WhatsNewCategory.NUEVO,
            ),
            WhatsNewHighlight(
              badge = "Android 16",
              title = "Píldoras en vivo, agrupación de notificaciones y Modo Escritorio",
              detail =
                "Escaneos activos con píldora en vivo (Live Updates API 36), alertas y resultados agrupados " +
                  "en InboxStyle sin resúmenes huérfanos, y ventanas redimensionables sin reinicios.",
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
      WhatsNewEntry(
        versionCode = 36,
        versionName = "2.9.7",
        headline = "Cero falsos positivos en Escudo APK y estado Optimizada",
        highlights =
          listOf(
            WhatsNewHighlight(
              badge = "Escudo",
              title = "Sin falsos rastreadores al auto-auditarse",
              detail =
                "Las firmas de rastreadores se decodifican en ejecución para que NextTools no " +
                  "reporte sus propias definiciones como SDKs de publicidad.",
              category = WhatsNewCategory.CORRECCION,
            ),
            WhatsNewHighlight(
              badge = "Energía",
              title = "Indicador visual «Detenida / Limitada»",
              detail =
                "En Monitor de Batería → Segundo plano, cada app optimizada se atenúa con " +
                  "insignia verde y botón deshabilitado hasta volver a auditar.",
              category = WhatsNewCategory.MEJORA,
            ),
            WhatsNewHighlight(
              badge = "Instalador",
              title = "Aviso flotante del resultado",
              detail =
                "Muestra un mensaje flotante inmediato confirmando si el paquete se instaló o por qué se detuvo.",
              category = WhatsNewCategory.MEJORA,
            ),
          ),
      ),
      WhatsNewEntry(
        versionCode = 35,
        versionName = "2.9.6",
        headline = "Instalador de paquetes verificado con PackageInstaller",
        highlights =
          listOf(
            WhatsNewHighlight(
              badge = "Instalador",
              title = "Sesiones transaccionales APK y Split APK",
              detail =
                "Instala o actualiza paquetes .apk, .apks, .apkm y .xapk desde NextTools usando " +
                  "PackageInstaller.Session con verificación fsync y confirmación oficial de Android.",
              category = WhatsNewCategory.NUEVO,
            ),
            WhatsNewHighlight(
              badge = "Seguridad",
              title = "Verificación X.509, ABI y anti-downgrade",
              detail =
                "Compara la firma del autor contra la app instalada, revisa permisos nuevos en " +
                  "actualizaciones y bloquea paquetes incompatibles con tu procesador o versión de Android.",
              category = WhatsNewCategory.SEGURIDAD,
            ),
            WhatsNewHighlight(
              badge = "Edición",
              title = "Aislamiento limpio para Play Store",
              detail =
                "El permiso REQUEST_INSTALL_PACKAGES se aísla en src/installer/ y se excluye por " +
                  "completo al compilar con -PplayStoreStrict=true.",
              category = WhatsNewCategory.SEGURIDAD,
            ),
          ),
      ),
      WhatsNewEntry(
        versionCode = 34,
        versionName = "2.9.5",
        headline = "Apertura universal de archivos y asistente Wi-Fi inteligente",
        highlights =
          listOf(
            WhatsNewHighlight(
              badge = "Archivos",
              title = "«Abrir con NextTools» en fotos, PDF, APK y .txt",
              detail =
                "Abre imágenes, PDFs, textos cifrados y archivos .apk directamente desde tu gestor " +
                  "de archivos para revisarlos 100 % sin conexión antes de instalarlos.",
              category = WhatsNewCategory.NUEVO,
            ),
            WhatsNewHighlight(
              badge = "Wi-Fi",
              title = "Detección de redes nuevas con lista de confianza",
              detail =
                "Ofrece analizar cada red Wi-Fi nueva a la que te conectes y permite marcar tus " +
                  "redes habituales como confiables en un toque sin drenar batería.",
              category = WhatsNewCategory.SEGURIDAD,
            ),
            WhatsNewHighlight(
              badge = "Búsqueda",
              title = "Buscador interno ampliado por formato",
              detail =
                "Encuentra al instante herramientas buscando por tipo de archivo (.apk, .pdf, foto, .txt o NX2).",
              category = WhatsNewCategory.MEJORA,
            ),
          ),
      ),
      WhatsNewEntry(
        versionCode = 33,
        versionName = "2.9.4",
        headline = "NextTools proactiva y Share Sheet completo",
        highlights =
          listOf(
            WhatsNewHighlight(
              badge = "Sistema",
              title = "Share Sheet con precarga automática",
              detail =
                "Al compartir un PDF se abre en el visor local (y detecta archivos con contraseña), " +
                  "las fotos se analizan en EXIF, NX2/NT1 van a Claves y los enlaces a QR.",
              category = WhatsNewCategory.NUEVO,
            ),
            WhatsNewHighlight(
              badge = "Proactiva",
              title = "Cuidado ligero con JobScheduler",
              detail =
                "Activa avisos opcionales al conectarte a una Wi-Fi nueva (abierta o débil) y un " +
                  "chequeo periódico silencioso cada ~12 h sin drenar batería.",
              category = WhatsNewCategory.NUEVO,
            ),
            WhatsNewHighlight(
              badge = "Privacidad",
              title = "Cero datos sensibles guardados",
              detail = "Las redes Wi-Fi se comparan con huellas SHA-256 locales y las URIs de compartir aceptan únicamente content://.",
              category = WhatsNewCategory.SEGURIDAD,
            ),
          ),
      ),
      WhatsNewEntry(
        versionCode = 32,
        versionName = "2.9.3",
        headline = "Novedades integradas en la app",
        highlights =
          listOf(
            WhatsNewHighlight(
              badge = "Nuevo",
              title = "Ventana «¿Qué hay de nuevo?»",
              detail = "Cada vez que actualices NextTools verás un resumen visual con las mejoras de la versión.",
              category = WhatsNewCategory.NUEVO,
            ),
            WhatsNewHighlight(
              badge = "Diseño",
              title = "Cierre flotante y limpio",
              detail = "Botón de cerrar flotante fuera de la tarjeta y sin fondo para una lectura despejada.",
              category = WhatsNewCategory.MEJORA,
            ),
            WhatsNewHighlight(
              badge = "Permisos",
              title = "UID en vivo (Shizuku y Root)",
              detail = "Consulta el UID real de NextTools, Shizuku y Root desde Equipo → Salud → Funciones avanzadas.",
              category = WhatsNewCategory.SEGURIDAD,
            ),
          ),
      ),
      WhatsNewEntry(
        versionCode = 31,
        versionName = "2.9.2",
        headline = "Control avanzado de permisos y UID en vivo",
        highlights =
          listOf(
            WhatsNewHighlight(
              badge = "Permisos",
              title = "Verificación de UID en tiempo de ejecución",
              detail = "Comprueba en un toque si Shizuku corre en ADB (uid 2000), Root (uid 0) o modo normal.",
              category = WhatsNewCategory.NUEVO,
            ),
            WhatsNewHighlight(
              badge = "Privacidad",
              title = "Aislamiento intacto para tiendas",
              detail = "La edición Estándar (Play / F-Droid) excluye por completo cualquier comando Root.",
              category = WhatsNewCategory.SEGURIDAD,
            ),
          ),
      ),
      WhatsNewEntry(
        versionCode = 30,
        versionName = "2.9.1",
        headline = "Integración nativa y escudo reforzado",
        highlights =
          listOf(
            WhatsNewHighlight(
              badge = "Sistema",
              title = "Hoja de compartir nativa",
              detail = "Comparte fotos, PDF, enlaces o textos cifrados directamente hacia NextTools.",
              category = WhatsNewCategory.NUEVO,
            ),
            WhatsNewHighlight(
              badge = "Seguridad",
              title = "Detección anti-rastreadores",
              detail = "El Escudo APK alerta sobre combinaciones sospechosas de permisos sin falsos positivos.",
              category = WhatsNewCategory.SEGURIDAD,
            ),
            WhatsNewHighlight(
              badge = "Red",
              title = "Contador en cortafuegos local",
              detail = "Visualiza cuántos paquetes fueron bloqueados en la sesión activa sin drenar batería.",
              category = WhatsNewCategory.MEJORA,
            ),
          ),
      ),
      WhatsNewEntry(
        versionCode = 29,
        versionName = "2.9.0",
        headline = "Diagnóstico con plan de cura guiado",
        highlights =
          listOf(
            WhatsNewHighlight(
              badge = "Salud",
              title = "¿Cómo llegar al 100 %?",
              detail = "Desglose claro de qué resta puntos y accesos directos para recuperarlos al instante.",
              category = WhatsNewCategory.NUEVO,
            ),
            WhatsNewHighlight(
              badge = "Medición",
              title = "Antes y después en Limpieza Rápida",
              detail = "Compara en vivo cuántos puntos de salud y MB de RAM recuperaste.",
              category = WhatsNewCategory.MEJORA,
            ),
            WhatsNewHighlight(
              badge = "Diseño",
              title = "Mosaicos Bento accionables",
              detail = "Toca Batería, Temperatura, RAM o Espacio para saltar justo a su herramienta.",
              category = WhatsNewCategory.MEJORA,
            ),
          ),
      ),
    )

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
