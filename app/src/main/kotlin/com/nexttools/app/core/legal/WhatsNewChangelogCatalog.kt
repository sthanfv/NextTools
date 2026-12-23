package com.nexttools.app.core.legal

import androidx.compose.runtime.Immutable

/**
 * Categoría semántica para etiquetar cada mejora de forma clara para el usuario final.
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
 * Catálogo puro en memoria de novedades por versión redactado en español cotidiano sin tecnicismos,
 * mostrado automáticamente apenas el usuario abre NextTools después de una actualización.
 */
object WhatsNewChangelogCatalog {

  val ENTRIES: List<WhatsNewEntry> =
    listOf(
      WhatsNewEntry(
        versionCode = 47,
        versionName = "3.1.7",
        headline = "Corrección al desbloquear claves guardadas con huella o PIN",
        highlights =
          listOf(
            WhatsNewHighlight(
              badge = "Bóveda",
              title = "Desbloqueo corregido y blindado",
              detail =
                "Se añadió el permiso oficial del sistema para huella/rostro y respaldo " +
                  "automático al PIN o patrón del teléfono, eliminando el cierre inesperado " +
                  "al abrir «Guardadas».",
              category = WhatsNewCategory.CORRECCION,
            ),
          ),
      ),
      WhatsNewEntry(
        versionCode = 46,
        versionName = "3.1.6",
        headline = "Claves poscuánticas, bóveda cifrada local y barra inferior limpia",
        highlights =
          listOf(
            WhatsNewHighlight(
              badge = "Claves",
              title = "Estándares reales y opción Poscuántica (44 caracteres)",
              detail =
                "Nuevos perfiles rápidos desde 16 hasta 44 caracteres siempre con mayúscula, " +
                  "número y símbolo, y aviso claro de que un PIN es solo para pantalla o cajero.",
              category = WhatsNewCategory.SEGURIDAD,
            ),
            WhatsNewHighlight(
              badge = "Bóveda",
              title = "Guardado automático cifrado con el desbloqueo de tu teléfono",
              detail =
                "Cada vez que copias una clave generada se guarda cifrada solo en tu equipo. " +
                  "En «Guardadas» la abres con tu misma huella, rostro, PIN o patrón, sin crear " +
                  "otra contraseña nueva y con bloqueo contra capturas de pantalla.",
              category = WhatsNewCategory.NUEVO,
            ),
            WhatsNewHighlight(
              badge = "Diseño",
              title = "Barra inferior flotante sin línea de contorno",
              detail =
                "Se quitó el borde de la barra de 4 pestañas principales y se le dio una " +
                  "transparencia sutil más limpia sobre modo oscuro y claro.",
              category = WhatsNewCategory.MEJORA,
            ),
          ),
      ),
      WhatsNewEntry(
        versionCode = 45,
        versionName = "3.1.5",
        headline = "Pulido visual, Modo Avión claro y ajustes rápidos en Claves",
        highlights =
          listOf(
            WhatsNewHighlight(
              badge = "Señal",
              title = "Detecta el Modo Avión en señal móvil",
              detail =
                "Cuando el teléfono está en Modo Avión, la sección de señal móvil lo indica " +
                  "claramente en lugar de mostrar datos anteriores o sin chip.",
              category = WhatsNewCategory.CORRECCION,
            ),
            WhatsNewHighlight(
              badge = "Lectura",
              title = "Menos textos cortados y mejor contraste",
              detail =
                "Los títulos y descripciones de las tarjetas y la barra de acceso avanzado ahora " +
                  "se leen completos, y el Chequeo rápido resalta mejor en modo oscuro.",
              category = WhatsNewCategory.MEJORA,
            ),
            WhatsNewHighlight(
              badge = "Internet",
              title = "Progreso en velocidad y permiso al día",
              detail =
                "La prueba de velocidad ahora muestra barra de progreso y un veredicto claro, y " +
                  "la guía de Acceso de uso se oculta sola en cuanto ya diste el permiso.",
              category = WhatsNewCategory.MEJORA,
            ),
            WhatsNewHighlight(
              badge = "Claves",
              title = "Ajustes rápidos en un toque",
              detail =
                "Crea al instante claves Rápida, Fuerte, Máxima, Frase o PIN 6, y consulta la " +
                  "fortaleza estimada con controles renovados.",
              category = WhatsNewCategory.NUEVO,
            ),
          ),
      ),
      WhatsNewEntry(
        versionCode = 44,
        versionName = "3.1.4",
        headline = "Mayor fiabilidad en fotos, visor PDF y verificación real",
        highlights =
          listOf(
            WhatsNewHighlight(
              badge = "Fotos",
              title = "Respaldo automático al abrir imágenes",
              detail =
                "Si el lector principal de tu teléfono falla con una foto de galería o carpeta, " +
                  "NextTools cambia al lector clásico automáticamente para evitar bloqueos.",
              category = WhatsNewCategory.CORRECCION,
            ),
            WhatsNewHighlight(
              badge = "Visor PDF",
              title = "Protección ante archivos PDF dañados",
              detail =
                "Al intentar abrir un documento corrupto o incompatible, el visor muestra un " +
                  "aviso claro sin cerrar la aplicación.",
              category = WhatsNewCategory.CORRECCION,
            ),
            WhatsNewHighlight(
              badge = "Calidad",
              title = "Pruebas reales de funcionamiento",
              detail =
                "Verificación automática real sobre limpieza de carpetas, borrado de ubicación en " +
                  "fotos, códigos QR, mensajes protegidos y botones en pantalla.",
              category = WhatsNewCategory.MEJORA,
            ),
          ),
      ),
      WhatsNewEntry(
        versionCode = 43,
        versionName = "3.1.3",
        headline = "Parche 3.1.3: acceso directo con Magisk y textos claros para todos",
        highlights =
          listOf(
            WhatsNewHighlight(
              badge = "Root",
              title = "Detecta Magisk, KernelSU y APatch directamente",
              detail =
                "Si tu teléfono tiene Root, ya puedes pedir acceso directo desde el Centro de permisos sin " +
                  "pasos extra, manteniendo bloqueados los cambios delicados hasta que tú los actives.",
              category = WhatsNewCategory.MEJORA,
            ),
            WhatsNewHighlight(
              badge = "Claridad",
              title = "Novedades y permisos en lenguaje cotidiano",
              detail =
                "Reescribimos el historial de actualizaciones y el Centro de permisos sin palabras técnicas " +
                  "para que entiendas de un vistazo qué hace la app y qué mejoró en cada versión.",
              category = WhatsNewCategory.MEJORA,
            ),
            WhatsNewHighlight(
              badge = "Detección",
              title = "Mejor reconocimiento de Magisk en Android recientes",
              detail =
                "Mejora la detección silenciosa en Android 12 a 17 y añade acceso rápido para abrir tu " +
                  "gestor o volver a comprobar los permisos en un toque.",
              category = WhatsNewCategory.CORRECCION,
            ),
            WhatsNewHighlight(
              badge = "Tienda",
              title = "Versión limpia reservada para Google Play",
              detail =
                "Cuando se prepara la edición para tienda oficial, el acceso Root queda fuera por completo " +
                  "mientras conservas todas las funciones normales y Shizuku.",
              category = WhatsNewCategory.SEGURIDAD,
            ),
          ),
      ),
      WhatsNewEntry(
        versionCode = 42,
        versionName = "3.1.2",
        headline = "Parche 3.1.2: mayor privacidad para claves, fotos, archivos y enlaces",
        highlights =
          listOf(
            WhatsNewHighlight(
              badge = "Privacidad",
              title = "Contraseñas y mensajes privados más protegidos",
              detail =
                "Bloquea capturas de pantalla mientras ves una contraseña, oculta tus secretos al cambiar " +
                  "de app, borra el portapapeles a tiempo y no deja guardada la clave Wi-Fi de tus códigos QR.",
              category = WhatsNewCategory.SEGURIDAD,
            ),
            WhatsNewHighlight(
              badge = "Instalador",
              title = "Instalación de apps y enlaces más seguros",
              detail =
                "Evita fallos si tocas dos veces al instalar un paquete, revisa mejor los archivos que " +
                  "compartes desde otras apps y bloquea enlaces engañosos que intenten entrar a tu red local.",
              category = WhatsNewCategory.SEGURIDAD,
            ),
            WhatsNewHighlight(
              badge = "Guardado",
              title = "Confirmación real al exportar códigos QR e historial",
              detail =
                "Verifica que cada imagen QR o reporte guardado se haya escrito completo, borra archivos " +
                  "vacíos si algo falla y evita que tus datos privados entren en copias automáticas en la nube.",
              category = WhatsNewCategory.CORRECCION,
            ),
            WhatsNewHighlight(
              badge = "Lectura",
              title = "Visor PDF más estable y botones sin dobles pulsaciones",
              detail =
                "Muestra un aviso claro si una página PDF no carga en lugar de dejar la anterior, mejora la " +
                  "nitidez al hacer zoom y evita activar dos veces seguidas el bloqueo de Internet o el radar.",
              category = WhatsNewCategory.CORRECCION,
            ),
          ),
      ),
      WhatsNewEntry(
        versionCode = 41,
        versionName = "3.1.1",
        headline = "Parche 3.1.1: acciones verificadas de verdad y cero falsos avisos",
        highlights =
          listOf(
            WhatsNewHighlight(
              badge = "Limpieza",
              title = "Borrado real de archivos y carpetas vacías",
              detail =
                "Comprueba en tu teléfono que cada archivo o carpeta realmente se eliminó y te explica con " +
                  "claridad si Android bloqueó el borrado, sin dejarte esperando demasiado.",
              category = WhatsNewCategory.CORRECCION,
            ),
            WhatsNewHighlight(
              badge = "Fotos y PDF",
              title = "Formato exacto al comprimir y guardados sin archivos vacíos",
              detail =
                "Guarda tus fotos exactamente en WebP o JPEG según elijas, limpia archivos vacíos si falla " +
                  "el guardado y permite detener la unión de documentos PDF al instante.",
              category = WhatsNewCategory.CORRECCION,
            ),
            WhatsNewHighlight(
              badge = "Energía",
              title = "Control real de apps en 2º plano y espacio recuperado",
              detail =
                "Confirma si tu teléfono aceptó limitar cada app en segundo plano, mide el espacio real " +
                  "liberado al limpiar temporales y evita que los perfiles rápidos se queden detenidos.",
              category = WhatsNewCategory.MEJORA,
            ),
            WhatsNewHighlight(
              badge = "Internet",
              title = "Prueba de DNS sin esperas largas y bloqueo más claro",
              detail =
                "Evita bloqueos largos si tu router tarda en responder al comparar servidores DNS y te " +
                  "muestra cuántas apps siguen bloqueadas activamente sin Internet.",
              category = WhatsNewCategory.CORRECCION,
            ),
          ),
      ),
      WhatsNewEntry(
        versionCode = 40,
        versionName = "3.0.0",
        headline = "NextTools 3.0: listo para Android 17, mayor privacidad y fluidez",
        highlights =
          listOf(
            WhatsNewHighlight(
              badge = "Android 17",
              title = "Compatibilidad completa de Android 8 a Android 17",
              detail =
                "Incluye permiso guiado de Red local para revisar tu Wi-Fi y dispositivos cercanos, " +
                  "avisos de progreso en vivo y soporte para ventanas redimensionables.",
              category = WhatsNewCategory.NUEVO,
            ),
            WhatsNewHighlight(
              badge = "Privacidad",
              title = "Archivos compartidos seguros y sin permiso de galería",
              detail =
                "Protege los archivos que abres desde otras apps, elige fotos con el selector oficial de " +
                  "Android sin pedir permiso a toda tu galería y mantiene los permisos al mínimo.",
              category = WhatsNewCategory.SEGURIDAD,
            ),
            WhatsNewHighlight(
              badge = "Fluidez",
              title = "Mayor estabilidad y mejor respuesta en toda la app",
              detail =
                "Ajusta la vista al cambiar de orientación o tamaño de pantalla, guarda tus accesos " +
                  "favoritos sin trabas y pule la estabilidad general en teléfonos de cualquier gama.",
              category = WhatsNewCategory.CORRECCION,
            ),
            WhatsNewHighlight(
              badge = "Guías",
              title = "Explicaciones claras en cada herramienta",
              detail =
                "Actualiza textos en el buscador rápido, chequeo técnico de 10 pruebas, bloqueo local de " +
                  "Internet y sección de privacidad.",
              category = WhatsNewCategory.MEJORA,
            ),
          ),
      ),
      WhatsNewEntry(
        versionCode = 39,
        versionName = "2.9.8",
        headline = "Modo Negro Puro AMOLED, notificaciones ordenadas y velocidad real",
        highlights =
          listOf(
            WhatsNewHighlight(
              badge = "AMOLED",
              title = "Modo Negro Puro para ahorrar batería en pantallas OLED",
              detail =
                "Activa fondos en negro absoluto en Apariencia conservando colores vivos y texto nítido " +
                  "sin cambiar el modo claro.",
              category = WhatsNewCategory.NUEVO,
            ),
            WhatsNewHighlight(
              badge = "Sistema",
              title = "Avisos agrupados, progreso en vivo y pantallas grandes",
              detail =
                "Ordena las notificaciones para no llenar tu barra superior, muestra escaneos en curso " +
                  "y adapta el diseño a tablets, plegables y ventanas libres.",
              category = WhatsNewCategory.NUEVO,
            ),
            WhatsNewHighlight(
              badge = "Internet",
              title = "Respuesta real al router y velocidad en MB/s",
              detail =
                "Mide el tiempo real de respuesta hacia tu router y muestra la velocidad de descarga en " +
                  "MB/s y Mbps para entender mejor tu conexión.",
              category = WhatsNewCategory.MEJORA,
            ),
            WhatsNewHighlight(
              badge = "Diseño",
              title = "Transiciones suaves y guías antes de cada escaneo",
              detail =
                "Mejora la fluidez de la ventana de novedades, añade herramientas favoritas y muestra " +
                  "explicaciones claras antes de iniciar análisis.",
              category = WhatsNewCategory.MEJORA,
            ),
          ),
      ),
      WhatsNewEntry(
        versionCode = 38,
        versionName = "2.9.8",
        headline = "Chequeo Rápido en 1 toque, favoritas y revisión de redes Wi-Fi",
        highlights =
          listOf(
            WhatsNewHighlight(
              badge = "Novedades",
              title = "Ventana con pestañas e índice de todas las herramientas",
              detail =
                "Explora lo nuevo de esta versión, abre cualquier herramienta desde el índice «Funciones» " +
                  "y consulta el historial de actualizaciones.",
              category = WhatsNewCategory.NUEVO,
            ),
            WhatsNewHighlight(
              badge = "Inicio",
              title = "Chequeo Rápido, favoritas y recientes",
              detail =
                "Resume batería, espacio y red en un toque desde Inicio y guarda tus herramientas más " +
                  "usadas en el buscador rápido.",
              category = WhatsNewCategory.NUEVO,
            ),
            WhatsNewHighlight(
              badge = "Wi-Fi",
              title = "Aviso de seguridad al conectarte a redes nuevas",
              detail =
                "Al entrar a una red Wi-Fi desconocida te indica su nivel de riesgo, fuerza de señal " +
                  "y te permite marcar tus redes habituales como confiables.",
              category = WhatsNewCategory.SEGURIDAD,
            ),
            WhatsNewHighlight(
              badge = "Permisos",
              title = "Indicador claro de modo básico, Shizuku o Root",
              detail =
                "Muestra de forma visual qué nivel de acceso está activo y mejora la limpieza de archivos " +
                  "temporales al instalar aplicaciones.",
              category = WhatsNewCategory.MEJORA,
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
