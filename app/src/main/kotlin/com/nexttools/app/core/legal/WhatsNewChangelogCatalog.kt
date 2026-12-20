package com.nexttools.app.core.legal

import androidx.compose.runtime.Immutable

/**
 * Elemento destacado dentro del modal de novedades «¿Qué hay de nuevo?» por versión.
 */
@Immutable
data class WhatsNewHighlight(
  val badge: String,
  val title: String,
  val detail: String,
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
        versionCode = 37,
        versionName = "2.9.8",
        headline = "Auditoría Wi-Fi en la app, redes confiables y mejoras de privilegios",
        highlights =
          listOf(
            WhatsNewHighlight(
              badge = "Wi-Fi",
              title = "Diálogo de auditoría Wi-Fi en tiempo real",
              detail =
                "Al conectarte a una red nueva, abierta o débil dentro de NextTools, aparece un " +
                  "aviso interactivo para analizarla o marcarla como confiable.",
            ),
            WhatsNewHighlight(
              badge = "Privacidad",
              title = "Gestión de redes confiables por huella",
              detail =
                "Consulta y olvida redes guardadas mediante huella SHA-256 local sin almacenar " +
                  "nombres ni direcciones IP en claro.",
            ),
            WhatsNewHighlight(
              badge = "Sistema",
              title = "Indicador de privilegios y delegación de APK",
              detail =
                "Nuevo indicador visual de estado Shizuku/Root y opción directa para abrir APKs " +
                  "externos con el instalador del sistema.",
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
            ),
            WhatsNewHighlight(
              badge = "Energía",
              title = "Indicador visual «Detenida / Limitada»",
              detail =
                "En Monitor de Batería → Segundo plano, cada app optimizada se atenúa con " +
                  "insignia verde y botón deshabilitado hasta volver a auditar.",
            ),
            WhatsNewHighlight(
              badge = "Instalador",
              title = "Aviso flotante del resultado",
              detail =
                "Muestra un mensaje flotante inmediato confirmando si el paquete se instaló o por qué se detuvo.",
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
            ),
            WhatsNewHighlight(
              badge = "Seguridad",
              title = "Verificación X.509, ABI y anti-downgrade",
              detail =
                "Compara la firma del autor contra la app instalada, revisa permisos nuevos en " +
                  "actualizaciones y bloquea paquetes incompatibles con tu procesador o versión de Android.",
            ),
            WhatsNewHighlight(
              badge = "Edición",
              title = "Aislamiento limpio para Play Store",
              detail =
                "El permiso REQUEST_INSTALL_PACKAGES se aísla en src/installer/ y se excluye por " +
                  "completo al compilar con -PplayStoreStrict=true.",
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
            ),
            WhatsNewHighlight(
              badge = "Wi-Fi",
              title = "Detección de redes nuevas con lista de confianza",
              detail =
                "Ofrece analizar cada red Wi-Fi nueva a la que te conectes y permite marcar tus " +
                  "redes habituales como confiables en un toque sin drenar batería.",
            ),
            WhatsNewHighlight(
              badge = "Búsqueda",
              title = "Buscador interno ampliado por formato",
              detail =
                "Encuentra al instante herramientas buscando por tipo de archivo (.apk, .pdf, foto, .txt o NX2).",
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
            ),
            WhatsNewHighlight(
              badge = "Proactiva",
              title = "Cuidado ligero con JobScheduler",
              detail =
                "Activa avisos opcionales al conectarte a una Wi-Fi nueva (abierta o débil) y un " +
                  "chequeo periódico silencioso cada ~12 h sin drenar batería.",
            ),
            WhatsNewHighlight(
              badge = "Privacidad",
              title = "Cero datos sensibles guardados",
              detail = "Las redes Wi-Fi se comparan con huellas SHA-256 locales y las URIs de compartir aceptan únicamente content://.",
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
            ),
            WhatsNewHighlight(
              badge = "Diseño",
              title = "Cierre flotante y limpio",
              detail = "Botón de cerrar flotante fuera de la tarjeta y sin fondo para una lectura despejada.",
            ),
            WhatsNewHighlight(
              badge = "Permisos",
              title = "UID en vivo (Shizuku y Root)",
              detail = "Consulta el UID real de NextTools, Shizuku y Root desde Equipo → Salud → Funciones avanzadas.",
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
            ),
            WhatsNewHighlight(
              badge = "Privacidad",
              title = "Aislamiento intacto para tiendas",
              detail = "La edición Estándar (Play / F-Droid) excluye por completo cualquier comando Root.",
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
            ),
            WhatsNewHighlight(
              badge = "Seguridad",
              title = "Detección anti-rastreadores",
              detail = "El Escudo APK alerta sobre combinaciones sospechosas de permisos sin falsos positivos.",
            ),
            WhatsNewHighlight(
              badge = "Red",
              title = "Contador en cortafuegos local",
              detail = "Visualiza cuántos paquetes fueron bloqueados en la sesión activa sin drenar batería.",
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
            ),
            WhatsNewHighlight(
              badge = "Medición",
              title = "Antes y después en Limpieza Rápida",
              detail = "Compara en vivo cuántos puntos de salud y MB de RAM recuperaste.",
            ),
            WhatsNewHighlight(
              badge = "Diseño",
              title = "Mosaicos Bento accionables",
              detail = "Toca Batería, Temperatura, RAM o Espacio para saltar justo a su herramienta.",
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
}
