package com.nexttools.app.data.security

import androidx.compose.runtime.Immutable
import java.io.ByteArrayInputStream
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.Locale

/**
 * Estado criptográfico del certificado X.509 del paquete frente a la aplicación instalada en el teléfono.
 */
enum class SignatureTrustStatus(val label: String) {
  FIRMA_COINCIDE("Firma auténtica verificada (mismo autor)"),
  FIRMA_DIFERENTE_PELIGRO("Alerta crítica: firma distinta a la app instalada"),
  CERTIFICADO_DEBUG("Firmado con certificado de prueba (Debug)"),
  NUEVA_SIN_REFERENCIA("Aplicación nueva (huella X.509 registrada)"),
  SIN_CERTIFICADO("Sin certificado X.509 legible"),
}

/**
 * Relación de versión entre el paquete analizado y la versión actualmente instalada en el dispositivo.
 */
enum class VersionTransitionStatus(val label: String) {
  INSTALACION_LIMPIA("Instalación nueva"),
  ACTUALIZACION("Actualización"),
  REINSTALACION_IGUAL("Reinstalación (misma versión)"),
  DOWNGRADE_RIESGOSO("Versión anterior (Downgrade)"),
}

/**
 * Resultado de compatibilidad física y de sistema operativo antes de abrir `PackageInstaller.Session`.
 */
@Immutable
data class ApkHardwareCompatibility(
  val isCompatibleWithDevice: Boolean = true,
  val abiSummary: String = "Universal (Kotlin/Java)",
  val sdkSummary: String = "Compatible",
  val blockingReason: String? = null,
)

/**
 * Verificador pre-instalación 100 % puro y determinista (verificable en JVM sin emulador):
 * evalúa autenticidad de certificados X.509, intentos de downgrade, arquitecturas nativas JNI (`lib/<abi>`),
 * requisitos `minSdkVersion`, permisos sensibles añadidos en actualizaciones y códigos de `PackageInstaller`.
 */
object ApkPreInstallVerifier {

  // Constantes espejo de android.content.pm.PackageInstaller.STATUS_* para pruebas puras en JVM
  const val STATUS_PENDING_USER_ACTION = -1
  const val STATUS_SUCCESS = 0
  const val STATUS_FAILURE = 1
  const val STATUS_FAILURE_BLOCKED = 2
  const val STATUS_FAILURE_ABORTED = 3
  const val STATUS_FAILURE_INVALID = 4
  const val STATUS_FAILURE_CONFLICT = 5
  const val STATUS_FAILURE_STORAGE = 6
  const val STATUS_FAILURE_INCOMPATIBLE = 7

  private val KNOWN_ANDROID_ABIS =
    setOf("arm64-v8a", "armeabi-v7a", "armeabi", "x86_64", "x86", "riscv64")

  /** Calcula la huella `SHA-256` legible (`AA:BB:...`) de un certificado X.509 en bytes DER. */
  fun computeCertSha256Fingerprint(rawCertBytes: ByteArray): String {
    if (rawCertBytes.isEmpty()) return ""
    val digest = MessageDigest.getInstance("SHA-256").digest(rawCertBytes)
    return digest.joinToString(":") { "%02X".format(it) }
  }

  /** Extrae el titular (`Subject DN`) legible de un certificado X.509 sin fallar ante entradas corruptas. */
  fun extractCertificateSubject(rawCertBytes: ByteArray): String =
    runCatching {
      val factory = CertificateFactory.getInstance("X.509")
      val cert = factory.generateCertificate(ByteArrayInputStream(rawCertBytes)) as? X509Certificate
      cert?.subjectX500Principal?.name?.takeIf { it.isNotBlank() } ?: "Desconocido"
    }.getOrDefault("Desconocido")

  /**
   * Compara las huellas `SHA-256` del paquete candidato contra la app instalada para detectar
   * APKs re-firmados o modificados por terceros antes de intentar actualizar.
   */
  fun evaluateSignatureTrust(
    candidateCertFingerprints: Set<String>,
    installedCertFingerprints: Set<String>,
    isDebugSigned: Boolean,
    isAlreadyInstalled: Boolean,
  ): SignatureTrustStatus {
    val cleanCandidate = candidateCertFingerprints.filter { it.isNotBlank() }.toSet()
    val cleanInstalled = installedCertFingerprints.filter { it.isNotBlank() }.toSet()
    if (cleanCandidate.isEmpty()) return SignatureTrustStatus.SIN_CERTIFICADO
    if (isAlreadyInstalled && cleanInstalled.isNotEmpty()) {
      return if (cleanCandidate.intersect(cleanInstalled).isNotEmpty()) {
        SignatureTrustStatus.FIRMA_COINCIDE
      } else {
        SignatureTrustStatus.FIRMA_DIFERENTE_PELIGRO
      }
    }
    return if (isDebugSigned) {
      SignatureTrustStatus.CERTIFICADO_DEBUG
    } else {
      SignatureTrustStatus.NUEVA_SIN_REFERENCIA
    }
  }

  /** Clasifica si el paquete es nuevo, una actualización legítima, la misma versión o un downgrade. */
  fun evaluateVersionTransition(
    candidateVersionCode: Long,
    installedVersionCode: Long?,
  ): VersionTransitionStatus =
    when {
      installedVersionCode == null -> VersionTransitionStatus.INSTALACION_LIMPIA
      candidateVersionCode > installedVersionCode -> VersionTransitionStatus.ACTUALIZACION
      candidateVersionCode == installedVersionCode -> VersionTransitionStatus.REINSTALACION_IGUAL
      else -> VersionTransitionStatus.DOWNGRADE_RIESGOSO
    }

  /** Extrae las arquitecturas de procesador presentes en entradas ZIP nativas (`lib/<abi>`). */
  fun extractNativeAbisFromZipEntries(entryNames: Sequence<String>): Set<String> {
    val detected = linkedSetOf<String>()
    for (raw in entryNames) {
      val clean = raw.replace('\\', '/').trimStart('/')
      if (!clean.startsWith("lib/") || !clean.endsWith(".so", ignoreCase = true)) continue
      val segments = clean.split('/')
      if (segments.size >= 3) {
        val abi = segments[1].lowercase(Locale.ROOT)
        if (abi in KNOWN_ANDROID_ABIS) {
          detected += abi
        }
      }
    }
    return detected
  }

  /**
   * Verifica si el teléfono cumple el nivel mínimo de Android (`minSdk`) y posee una arquitectura
   * de procesador compatible (`Build.SUPPORTED_ABIS`) con las librerías nativas del paquete.
   */
  fun evaluateHardwareCompatibility(
    minSdk: Int,
    targetSdk: Int,
    deviceSdk: Int,
    apkNativeAbis: Set<String>,
    deviceSupportedAbis: List<String>,
    hasUnsupportedObbFiles: Boolean = false,
  ): ApkHardwareCompatibility {
    val normalizedDeviceAbis = deviceSupportedAbis.map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotEmpty() }
    val sdkText =
      when {
        minSdk > 0 && targetSdk > 0 -> "Mínimo API $minSdk • Destino API $targetSdk"
        targetSdk > 0 -> "Destino API $targetSdk"
        minSdk > 0 -> "Mínimo API $minSdk"
        else -> "Estándar Android"
      }

    if (minSdk > 0 && minSdk > deviceSdk) {
      return ApkHardwareCompatibility(
        isCompatibleWithDevice = false,
        abiSummary = if (apkNativeAbis.isEmpty()) "Universal" else apkNativeAbis.joinToString(", "),
        sdkSummary = sdkText,
        blockingReason = "Requiere Android API $minSdk o superior (tu equipo ejecuta API $deviceSdk).",
      )
    }

    val matchedAbis = apkNativeAbis.filter { it.lowercase(Locale.ROOT) in normalizedDeviceAbis }
    if (apkNativeAbis.isNotEmpty() && normalizedDeviceAbis.isNotEmpty() && matchedAbis.isEmpty()) {
      return ApkHardwareCompatibility(
        isCompatibleWithDevice = false,
        abiSummary = "Solo ${apkNativeAbis.joinToString(", ")}",
        sdkSummary = sdkText,
        blockingReason =
          "Incompatible con tu procesador (${normalizedDeviceAbis.first()}): el APK solo incluye ${apkNativeAbis.joinToString(", ")}.",
      )
    }

    if (hasUnsupportedObbFiles) {
      return ApkHardwareCompatibility(
        isCompatibleWithDevice = false,
        abiSummary = if (apkNativeAbis.isEmpty()) "Universal" else matchedAbis.joinToString(", "),
        sdkSummary = sdkText,
        blockingReason = "Este contenedor XAPK requiere archivos de expansión .obb antiguos no soportados por PackageInstaller.",
      )
    }

    val abiText =
      if (apkNativeAbis.isEmpty()) {
        "Universal (sin librerías C++ específicas)"
      } else {
        "Compatible (${matchedAbis.ifEmpty { apkNativeAbis }.joinToString(", ")})"
      }

    return ApkHardwareCompatibility(
      isCompatibleWithDevice = true,
      abiSummary = abiText,
      sdkSummary = sdkText,
      blockingReason = null,
    )
  }

  /** Detecta qué permisos sensibles solicita el APK nuevo que la versión actualmente instalada NO tenía. */
  fun computeNewlyAddedPermissions(
    candidateSensitivePermissions: List<String>,
    installedSensitivePermissions: List<String>,
  ): List<String> {
    if (installedSensitivePermissions.isEmpty()) return candidateSensitivePermissions.distinct()
    val installedSet = installedSensitivePermissions.toSet()
    return candidateSensitivePermissions.filter { it !in installedSet }.distinct()
  }

  /** Traduce cualquier código oficial de `PackageInstaller` a una explicación clara en español cotidiano. */
  fun translateInstallerStatusToSpanish(statusCode: Int, rawSystemMessage: String? = null): String =
    when (statusCode) {
      STATUS_SUCCESS -> "Instalación completada y verificada correctamente por Android."
      STATUS_PENDING_USER_ACTION -> "Esperando tu confirmación en la ventana de seguridad de Android."
      STATUS_FAILURE_ABORTED -> "Instalación cancelada por el usuario."
      STATUS_FAILURE_BLOCKED ->
        "Android o una política de seguridad del equipo bloqueó la instalación de este paquete."
      STATUS_FAILURE_CONFLICT ->
        "Conflicto de firma o proveedor: ya existe una versión firmada por otro autor. Desinstálala primero si confías en el archivo."
      STATUS_FAILURE_INCOMPATIBLE ->
        "Paquete incompatible con la versión de Android o el procesador de este teléfono."
      STATUS_FAILURE_INVALID ->
        "El archivo APK o uno de sus módulos Split está dañado o incompleto."
      STATUS_FAILURE_STORAGE ->
        "No hay suficiente espacio libre en el almacenamiento interno para completar la instalación."
      else -> {
        val hint = rawSystemMessage?.take(90)?.takeIf { it.isNotBlank() }
        if (hint != null && hint.contains("DOWNGRADE", ignoreCase = true)) {
          "Android impidió instalar una versión más antigua que la actual (protección anti-downgrade)."
        } else {
          "No se pudo completar la instalación del paquete en el sistema."
        }
      }
    }
}
