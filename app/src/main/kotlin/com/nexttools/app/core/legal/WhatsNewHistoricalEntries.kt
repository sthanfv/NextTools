package com.nexttools.app.core.legal

/**
 * Entradas históricas del catálogo «¿Qué hay de nuevo?» (compilaciones 29–40) redactadas
 * en español cotidiano comprensible para cualquier usuario y separadas por modularidad.
 */
internal object WhatsNewHistoricalEntries {

  val LEGACY_ENTRIES: List<WhatsNewEntry> =
    listOf(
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
      WhatsNewEntry(
        versionCode = 36,
        versionName = "2.9.7",
        headline = "Escudo de apps sin falsas alertas y estado de apps optimizadas",
        highlights =
          listOf(
            WhatsNewHighlight(
              badge = "Escudo",
              title = "Sin falsas alarmas al analizar NextTools",
              detail =
                "Corrige el análisis propio para que NextTools nunca se marque por error como si " +
                  "tuviera rastreadores de publicidad.",
              category = WhatsNewCategory.CORRECCION,
            ),
            WhatsNewHighlight(
              badge = "Energía",
              title = "Aviso claro cuando una app ya fue limitada",
              detail =
                "En el monitor de batería, cada app que detienes o limitas queda marcada en verde " +
                  "para saber al instante cuáles ya revisaste.",
              category = WhatsNewCategory.MEJORA,
            ),
            WhatsNewHighlight(
              badge = "Instalador",
              title = "Confirmación inmediata al instalar apps",
              detail =
                "Muestra un aviso claro indicando si la aplicación se instaló bien o por qué se detuvo.",
              category = WhatsNewCategory.MEJORA,
            ),
          ),
      ),
      WhatsNewEntry(
        versionCode = 35,
        versionName = "2.9.6",
        headline = "Instalador verificado de archivos APK y paquetes divididos",
        highlights =
          listOf(
            WhatsNewHighlight(
              badge = "Instalador",
              title = "Instala archivos APK y paquetes completos desde la app",
              detail =
                "Permite instalar o actualizar archivos .apk, .apks, .apkm y .xapk con la ventana " +
                  "oficial de confirmación de Android.",
              category = WhatsNewCategory.NUEVO,
            ),
            WhatsNewHighlight(
              badge = "Seguridad",
              title = "Revisa firma, compatibilidad y permisos antes de instalar",
              detail =
                "Comprueba que el autor coincida con la app ya instalada, avisa si pide permisos nuevos " +
                  "y bloquea instaladores incompatibles con tu teléfono.",
              category = WhatsNewCategory.SEGURIDAD,
            ),
            WhatsNewHighlight(
              badge = "Tienda",
              title = "Edición limpia para Google Play",
              detail =
                "Permite generar una versión dedicada para tienda sin el permiso de instalación directa.",
              category = WhatsNewCategory.SEGURIDAD,
            ),
          ),
      ),
      WhatsNewEntry(
        versionCode = 34,
        versionName = "2.9.5",
        headline = "Abre archivos directo con NextTools y cuida tus redes Wi-Fi",
        highlights =
          listOf(
            WhatsNewHighlight(
              badge = "Archivos",
              title = "«Abrir con NextTools» en fotos, PDF, apps y textos",
              detail =
                "Abre imágenes, documentos PDF, mensajes protegidos y archivos APK directamente desde " +
                  "tu gestor de archivos sin usar Internet.",
              category = WhatsNewCategory.NUEVO,
            ),
            WhatsNewHighlight(
              badge = "Wi-Fi",
              title = "Lista de redes Wi-Fi de confianza",
              detail =
                "Te ofrece revisar cada red Wi-Fi nueva y te deja marcar tus redes habituales como " +
                  "seguras en un toque sin gastar batería.",
              category = WhatsNewCategory.SEGURIDAD,
            ),
            WhatsNewHighlight(
              badge = "Búsqueda",
              title = "Buscador rápido por tipo de archivo",
              detail =
                "Encuentra al instante la herramienta adecuada buscando por foto, PDF, app o texto.",
              category = WhatsNewCategory.MEJORA,
            ),
          ),
      ),
      WhatsNewEntry(
        versionCode = 33,
        versionName = "2.9.4",
        headline = "Compartir archivos hacia NextTools y avisos preventivos ligeros",
        highlights =
          listOf(
            WhatsNewHighlight(
              badge = "Sistema",
              title = "Comparte y analiza sin pasos intermedios",
              detail =
                "Al compartir un PDF se abre listo para leer, las fotos muestran sus datos ocultos, " +
                  "los mensajes protegidos van a tu bóveda y los enlaces al escáner QR.",
              category = WhatsNewCategory.NUEVO,
            ),
            WhatsNewHighlight(
              badge = "Cuidado",
              title = "Avisos opcionales de Wi-Fi y chequeo periódico ligero",
              detail =
                "Avisa si entras a una red Wi-Fi abierta o débil y ofrece una revisión silenciosa " +
                  "dos veces al día sin consumir batería.",
              category = WhatsNewCategory.NUEVO,
            ),
            WhatsNewHighlight(
              badge = "Privacidad",
              title = "Sin guardar datos personales ni nombres de redes",
              detail =
                "Tus redes confiables se recuerdan de forma anónima en tu propio teléfono sin guardar " +
                  "nombres ni contraseñas.",
              category = WhatsNewCategory.SEGURIDAD,
            ),
          ),
      ),
      WhatsNewEntry(
        versionCode = 32,
        versionName = "2.9.3",
        headline = "Resumen de novedades integrado en la aplicación",
        highlights =
          listOf(
            WhatsNewHighlight(
              badge = "Nuevo",
              title = "Ventana «¿Qué hay de nuevo?»",
              detail = "Cada vez que actualices NextTools verás un resumen claro con las mejoras de la versión.",
              category = WhatsNewCategory.NUEVO,
            ),
            WhatsNewHighlight(
              badge = "Diseño",
              title = "Cierre flotante y lectura despejada",
              detail = "Botón de cerrar cómodo fuera de la tarjeta para leer sin distracciones.",
              category = WhatsNewCategory.MEJORA,
            ),
            WhatsNewHighlight(
              badge = "Permisos",
              title = "Estado en vivo de permisos avanzados",
              detail = "Consulta si estás usando modo básico, Shizuku o Root desde el Centro de permisos.",
              category = WhatsNewCategory.SEGURIDAD,
            ),
          ),
      ),
      WhatsNewEntry(
        versionCode = 31,
        versionName = "2.9.2",
        headline = "Control más claro de permisos avanzados",
        highlights =
          listOf(
            WhatsNewHighlight(
              badge = "Permisos",
              title = "Comprobación rápida de permisos activos",
              detail = "Verifica en un toque si estás usando funciones básicas, Shizuku o acceso Root.",
              category = WhatsNewCategory.NUEVO,
            ),
            WhatsNewHighlight(
              badge = "Tienda",
              title = "Separación limpia para tiendas oficiales",
              detail = "Permite ofrecer una compilación pensada para Google Play sin acceso Root directo.",
              category = WhatsNewCategory.SEGURIDAD,
            ),
          ),
      ),
      WhatsNewEntry(
        versionCode = 30,
        versionName = "2.9.1",
        headline = "Compartir desde otras apps y escudo reforzado",
        highlights =
          listOf(
            WhatsNewHighlight(
              badge = "Sistema",
              title = "Envía archivos directo desde cualquier app",
              detail = "Comparte fotos, PDF, enlaces o mensajes protegidos directamente hacia NextTools.",
              category = WhatsNewCategory.NUEVO,
            ),
            WhatsNewHighlight(
              badge = "Seguridad",
              title = "Mejor detección de apps con permisos riesgosos",
              detail = "El Escudo avisa ante combinaciones sospechosas de permisos con menos falsas alertas.",
              category = WhatsNewCategory.SEGURIDAD,
            ),
            WhatsNewHighlight(
              badge = "Internet",
              title = "Contador en el bloqueo local de Internet",
              detail = "Muestra cuántos intentos de conexión fueron bloqueados en tu sesión actual.",
              category = WhatsNewCategory.MEJORA,
            ),
          ),
      ),
      WhatsNewEntry(
        versionCode = 29,
        versionName = "2.9.0",
        headline = "Diagnóstico con guía paso a paso para mejorar tu equipo",
        highlights =
          listOf(
            WhatsNewHighlight(
              badge = "Salud",
              title = "¿Cómo llegar al 100 %?",
              detail = "Explica qué está restando puntos a tu teléfono y ofrece botones directos para solucionarlo.",
              category = WhatsNewCategory.NUEVO,
            ),
            WhatsNewHighlight(
              badge = "Medición",
              title = "Antes y después en Limpieza Rápida",
              detail = "Muestra al momento cuántos puntos de salud y cuánta memoria recuperaste.",
              category = WhatsNewCategory.MEJORA,
            ),
            WhatsNewHighlight(
              badge = "Diseño",
              title = "Accesos rápidos en las tarjetas principales",
              detail = "Toca Batería, Temperatura, Memoria o Espacio para ir directo a su herramienta.",
              category = WhatsNewCategory.MEJORA,
            ),
          ),
      ),
    )
}
