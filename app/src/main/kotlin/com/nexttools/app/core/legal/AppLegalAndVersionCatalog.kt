package com.nexttools.app.core.legal

import androidx.compose.runtime.Immutable

/**
 * Pestañas del visor legal integrado 100 % offline dentro de la aplicación.
 */
enum class LegalDocumentTab(val label: String) {
  PRIVACIDAD("Privacidad"),
  TERMINOS("Términos"),
  PERMISOS("Permisos"),
  LICENCIAS("Licencias"),
}

/**
 * Sección estructurada de un documento legal o informativo en español cotidiano.
 */
@Immutable
data class LegalSectionEntry(
  val title: String,
  val body: String,
)

/**
 * Entrada de atribución de librería de código abierto exigida por Apache 2.0 / MIT.
 */
@Immutable
data class OpenSourceLicenseEntry(
  val libraryName: String,
  val licenseName: String,
  val purpose: String,
)

/**
 * Metadatos normalizados de versión y edición visibles al usuario y para soporte técnico.
 */
@Immutable
data class AppVersionMetadata(
  val appName: String,
  val versionName: String,
  val versionCode: Int,
  val applicationId: String,
  val editionLabel: String,
  val buildType: String,
  val legalRevision: String,
) {
  /** Etiqueta compacta estándar para pies de página y tarjetas ("v2.5.0 (20)"). */
  fun formatCompact(): String = "v$versionName ($versionCode)"

  /** Etiqueta completa para soporte técnico y reportes ("NextTools v2.5.0 · Compilación 20 · ..."). */
  fun formatSupportSummary(): String =
    "$appName v$versionName (Compilación $versionCode) • $editionLabel • $applicationId • Legal $legalRevision"
}

/**
 * Fuente única de verdad en código para el versionado SemVer, Política de Privacidad,
 * Términos y Condiciones, Divulgación Prominente de VpnService y Licencias Open Source.
 * 100 % puro y verificable en pruebas unitarias JVM.
 */
object AppLegalAndVersionCatalog {

  const val LEGAL_REVISION = "2026.2"
  const val LEGAL_UPDATED_DATE = "Diciembre 2026"
  private val SEMVER_REGEX = Regex("^\\d+\\.\\d+\\.\\d+(?:-[0-9A-Za-z.-]+)?$")

  /** Valida que `versionName` cumpla Versionado Semántico estricto (`MAYOR.MENOR.PARCHE`). */
  fun isValidSemVer(versionName: String): Boolean = SEMVER_REGEX.matches(versionName.trim())

  /** Construye el objeto de versión validando siempre que el código de compilación sea positivo. */
  fun buildMetadata(
    versionName: String,
    versionCode: Int,
    applicationId: String,
    editionLabel: String,
    buildType: String,
  ): AppVersionMetadata =
    AppVersionMetadata(
      appName = "NextTools",
      versionName = versionName.trim().ifBlank { "1.0.0" },
      versionCode = versionCode.coerceAtLeast(1),
      applicationId = applicationId.trim().ifBlank { "com.nexttools.app" },
      editionLabel = editionLabel.trim().ifBlank { "Estándar" },
      buildType = buildType.trim().ifBlank { "release" },
      legalRevision = LEGAL_REVISION,
    )

  /** Divulgación prominente obligatoria de Google Play antes de invocar `VpnService.prepare()`. */
  const val vpnProminentDisclosureTitle = "Aviso importante antes de activar el bloqueo"
  const val vpnProminentDisclosureBody =
    "Para bloquear Internet únicamente a las aplicaciones que elijas, NextTools utiliza el servicio VPN local de Android (VpnService).\n\n" +
      "• Funciona 100 % dentro de tu teléfono: NO envía tu tráfico a ningún servidor externo.\n" +
      "• NO registra, lee ni comparte las páginas o datos de tus aplicaciones.\n" +
      "• Solo aísla las apps que marques; el resto sigue navegando normal sin demora.\n\n" +
      "En el siguiente paso Android te pedirá permiso para crear esta conexión local."

  val privacyPolicySections: List<LegalSectionEntry> =
    listOf(
      LegalSectionEntry(
        title = "1. Privacidad 100 % local (sin cuentas ni rastreadores)",
        body =
          "NextTools no contiene anuncios, no usa analíticas ni sube tus datos a servidores propios. " +
            "Tu historial, registros de batería y ajustes se guardan solo en memoria privada de tu teléfono.",
      ),
      LegalSectionEntry(
        title = "2. Cómo se usan los permisos opcionales",
        body =
          "Cada permiso es opcional y solo se enciende mientras estás en su herramienta: Cámara (QR offline), " +
            "Selector de Fotos nativo (PickVisualMedia, sin pedir permiso de galería ni almacenamiento), " +
            "Micrófono (medición dB en RAM sin grabar audio), Ubicación (GPS/Wi-Fi local), Red local " +
            "(ACCESS_LOCAL_NETWORK en Android 17+, dentro de Dispositivos cercanos, para escáner LAN, ping al router " +
            "y pruebas a IPs locales dentro de tu Wi-Fi), Bluetooth BLE (sin ubicación), consultas acotadas de apps " +
            "(<queries>, sin QUERY_ALL_PACKAGES), Carpetas SAF y VPN local.",
      ),
      LegalSectionEntry(
        title = "3. Salidas a Internet únicamente bajo tu clic",
        body =
          "Solo si desactivas el Modo Offline y tocas manualmente el botón correspondiente: Clima (coordenadas " +
            "redondeadas a ~1.1 km en Open-Meteo), VirusTotal (solo huella SHA-256 sin subir archivos), " +
            "Ver destino real (petición HEAD sin HTML) y pruebas de red manuales.",
      ),
      LegalSectionEntry(
        title = "4. Exportación protegida y borrado total",
        body =
          "Por defecto al exportar o compartir reportes ocultamos GPS, Wi-Fi, IP y MAC. Las claves Wi-Fi " +
            "copiadas se borran del portapapeles a los 45 s. Puedes borrar todo tu historial en 1 toque " +
            "desde la pestaña Historial o desinstalando la app.",
      ),
    )

  val termsOfServiceSections: List<LegalSectionEntry> =
    listOf(
      LegalSectionEntry(
        title = "1. Uso informativo y de diagnóstico",
        body =
          "NextTools muestra datos obtenidos de las APIs de Android y los sensores físicos de tu equipo. " +
            "Las lecturas (batería, decibelios, metales, BLE y auditoría APK) son orientativas y no sustituyen " +
            "equipos certificados de laboratorio ni antivirus comerciales.",
      ),
      LegalSectionEntry(
        title = "2. Responsabilidad en mantenimiento y limpieza",
        body =
          "Aunque NextTools incluye confirmaciones y escudo anti-bootloop, tú decides qué archivos borrar en SAF, " +
            "qué apps desinstalar o bloquear en el cortafuegos y si habilitas funciones avanzadas opcionales " +
            "(Shizuku o edición Power Root bajo tu exclusiva responsabilidad).",
      ),
      LegalSectionEntry(
        title = "3. Uso legítimo y software \"tal cual\"",
        body =
          "Usa las utilidades de red y Bluetooth únicamente en equipos y redes propios o autorizados. " +
            "La aplicación se ofrece \"tal cual\" (AS-IS), sin garantía de compatibilidad absoluta en todos " +
            "los modelos o hardware con fallas previas.",
      ),
      LegalSectionEntry(
        title = "4. Código abierto (GPL-3.0) y marca oficial",
        body =
          "El código propio de NextTools es libre bajo GNU GPL v3.0 (archivo LICENSE). Puedes auditarlo o " +
            "mejorarlo manteniendo la misma licencia. El nombre «NextTools» y su ícono identifican únicamente " +
            "a las compilaciones oficiales.",
      ),
    )

  val permissionsTransparencySections: List<LegalSectionEntry> =
    listOf(
      LegalSectionEntry(
        title = "Cámara y Selector de Fotos (sin permiso de galería)",
        body =
          "La cámara lee códigos QR y de barras sin internet. Para fotos QR o limpiar metadatos EXIF usamos el " +
            "Selector de Fotos nativo de Android (PickVisualMedia): solo entrega la imagen elegida, sin permiso de galería.",
      ),
      LegalSectionEntry(
        title = "Micrófono",
        body = "Calcula el ruido ambiental (dB) en memoria RAM al vuelo. Jamás graba ni guarda archivos de voz.",
      ),
      LegalSectionEntry(
        title = "Ubicación y Bluetooth Cercano",
        body = "Muestra satélites GPS, canales Wi-Fi y dispositivos BLE cercanos. Todos los radios se apagan al salir de la pestaña.",
      ),
      LegalSectionEntry(
        title = "Red Local (Android 17+)",
        body =
          "En Android 17 (API 37+), el permiso ACCESS_LOCAL_NETWORK (grupo Dispositivos cercanos, compartido con BLE) " +
            "autoriza el escáner de subred LAN, el ping al router y las pruebas a IPs locales (192.168.x.x / .local). " +
            "El tráfico nunca sale de tu Wi-Fi y el resto de NextTools funciona aunque no lo concedas.",
      ),
      LegalSectionEntry(
        title = "Acceso de Uso, Consultas acotadas y VPN Local",
        body =
          "Calculan peso/caché real, auditan firmas y permisos APK offline mediante consultas acotadas (<queries>, " +
            "sin QUERY_ALL_PACKAGES) y bloquean Internet por app localmente sin servidores externos. " +
            "El instalador directo de APKs (REQUEST_INSTALL_PACKAGES) es opcional y se excluye en " +
            "compilaciones estrictas de Play Store (-PplayStoreStrict=true).",
      ),
    )

  val openSourceLicenses: List<OpenSourceLicenseEntry> =
    listOf(
      OpenSourceLicenseEntry("NextTools (código propio)", "GNU GPL v3.0", "Licencia principal del proyecto; nombre e ícono oficiales reservados"),
      OpenSourceLicenseEntry("Kotlin & Kotlinx Coroutines", "Apache 2.0", "Lenguaje y concurrencia estructurada"),
      OpenSourceLicenseEntry("AndroidX Core, Lifecycle & SplashScreen", "Apache 2.0", "Ciclo de vida y arranque rápido"),
      OpenSourceLicenseEntry("Jetpack Compose & Material Design 3", "Apache 2.0", "Interfaz adaptativa y animaciones"),
      OpenSourceLicenseEntry("AndroidX CameraX", "Apache 2.0", "Captura de cámara para escáner QR"),
      OpenSourceLicenseEntry("Android Games Frame Pacing (Swappy)", "Apache 2.0", "Cadenciamiento nativo 120 FPS"),
      OpenSourceLicenseEntry("ZXing Core", "Apache 2.0", "Lectura y creación de QR/barras 100 % offline"),
      OpenSourceLicenseEntry("Shizuku API", "Apache 2.0 / MIT", "Puente IPC opcional Nivel 2 sin Root"),
      OpenSourceLicenseEntry("Referencias iniciales (ZeroDroid / CoreV)", "MIT / Apache 2.0", "Estudio conceptual inicial (ver NOTICE.md)"),
    )
}
