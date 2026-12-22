package com.nexttools.app.core.legal

/**
 * Entradas históricas del catálogo «¿Qué hay de nuevo?» (compilaciones 29–36) separadas
 * en archivo hermano interno para preservar la regla estricta de modularidad (≤ 450 líneas).
 */
internal object WhatsNewHistoricalEntries {

  val LEGACY_ENTRIES: List<WhatsNewEntry> =
    listOf(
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
              detail =
                "Las redes Wi-Fi se comparan con huellas SHA-256 locales y las URIs de compartir " +
                  "aceptan únicamente content://.",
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
}
