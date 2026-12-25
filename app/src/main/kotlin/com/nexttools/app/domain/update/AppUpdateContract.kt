package com.nexttools.app.domain.update

import androidx.compose.runtime.Immutable
import java.net.URI
import org.json.JSONArray
import org.json.JSONObject

/** Variante descargable específica de un lanzamiento (Edición Completa o Edición Estándar). */
@Immutable
data class RemoteUpdateVariant(
  val apkUrl: String,
  val sha256: String = "",
  val sizeBytes: Long = 0L,
  val certSha256: String = "",
)

/** Metadatos normalizados de la última versión publicada de NextTools. */
@Immutable
data class RemoteReleaseManifest(
  val versionCode: Int,
  val versionName: String,
  val releaseTag: String,
  val publishedAt: String = "",
  val releasePageUrl: String = "",
  val changelogEs: List<String> = emptyList(),
  val powerVariant: RemoteUpdateVariant? = null,
  val standardVariant: RemoteUpdateVariant? = null,
)

/** Origen de instalación detectado en el teléfono para evitar conflictos con tiendas externas. */
enum class ExternalStoreOrigin(val label: String) {
  DIRECT_OR_GITHUB("Instalación directa (GitHub)"),
  GOOGLE_PLAY("Google Play Store"),
  FDROID("F-Droid / IzzyOnDroid"),
  OBTAINIUM("Obtainium"),
}

/** Fase visible del verificador de actualizaciones bajo demanda. */
enum class AppUpdatePhase {
  IDLE,
  CHECKING,
  UP_TO_DATE,
  UPDATE_AVAILABLE,
  DOWNLOADING,
  VERIFYING,
  READY_TO_INSTALL,
  ERROR,
}

/** Estado inmutable expuesto a la pantalla Acerca de NextTools. */
@Immutable
data class AppUpdateState(
  val isSupportedInBuild: Boolean = false,
  val phase: AppUpdatePhase = AppUpdatePhase.IDLE,
  val storeOrigin: ExternalStoreOrigin = ExternalStoreOrigin.DIRECT_OR_GITHUB,
  val manifest: RemoteReleaseManifest? = null,
  val selectedVariant: RemoteUpdateVariant? = null,
  val downloadProgressPercent: Int = 0,
  val statusMessage: String? = null,
  val canInstallDirectly: Boolean = false,
  val lastCheckedAtMs: Long = 0L,
)

/** Resultado de la consulta ligera al último lanzamiento. */
sealed interface AppUpdateCheckOutcome {
  data class UpdateAvailable(
    val manifest: RemoteReleaseManifest,
    val variant: RemoteUpdateVariant?,
    val etag: String?,
  ) : AppUpdateCheckOutcome

  data class AlreadyUpToDate(
    val latestTag: String,
    val etag: String?,
  ) : AppUpdateCheckOutcome

  data class Failed(val spanishMessage: String) : AppUpdateCheckOutcome
}

/** Veredicto determinista de seguridad antes de abrir el instalador nativo de Android. */
@Immutable
data class UpdateIntegrityVerdict(
  val isTrusted: Boolean,
  val blockingReasonEs: String? = null,
)

/**
 * Política pura (100 % verificable en JVM) para búsqueda, comparación y verificación de seguridad
 * de actualizaciones de NextTools sin comprometer la promesa 100 % offline por defecto.
 */
object AppUpdatePolicy {

  const val OFFICIAL_MANIFEST_URL =
    "https://github.com/sthanfv/NextTools/releases/latest/download/version.json"
  const val OFFICIAL_GITHUB_API_LATEST_URL =
    "https://api.github.com/repos/sthanfv/NextTools/releases/latest"
  const val OFFICIAL_RELEASES_PAGE_URL =
    "https://github.com/sthanfv/NextTools/releases/latest"

  const val MAX_MANIFEST_BYTES = 64 * 1024
  const val MAX_APK_DOWNLOAD_BYTES = 20L * 1024L * 1024L
  const val AUTO_CHECK_COOLDOWN_MS = 24L * 60L * 60L * 1000L

  val ALLOWED_UPDATE_HOSTS: Set<String> =
    setOf(
      "github.com",
      "api.github.com",
      "objects.githubusercontent.com",
      "release-assets.githubusercontent.com",
      "raw.githubusercontent.com",
    )

  private val SHA256_HEX_REGEX = Regex("^[0-9a-fA-F]{64}$")
  private val SEMVER_REGEX = Regex("(\\d+)\\.(\\d+)\\.(\\d+)")
  private val BODY_SHA256_REGEX = Regex("\\b([0-9a-fA-F]{64})\\b")

  /** Comprueba que una URL de descarga o consulta sea estrictamente HTTPS hacia un host oficial de GitHub. */
  fun isAllowedHttpsUpdateUrl(rawUrl: String): Boolean {
    val trimmed = rawUrl.trim()
    if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() || it.code < 0x20 }) return false
    val uri = runCatching { URI(trimmed) }.getOrNull() ?: return false
    if (!uri.scheme.equals("https", ignoreCase = true)) return false
    if (!uri.userInfo.isNullOrEmpty()) return false
    val host = uri.host?.lowercase() ?: return false
    return host in ALLOWED_UPDATE_HOSTS
  }

  /** Valida que una huella SHA-256 tenga exactamente 64 caracteres hexadecimales. */
  fun isSha256FormatValid(rawHex: String?): Boolean =
    !rawHex.isNullOrBlank() && SHA256_HEX_REGEX.matches(rawHex.trim())

  /**
   * Determina si un lanzamiento remoto es más nuevo que la versión instalada.
   * Prioriza `versionCode` entero (fuente real de Android) y solo recurre a SemVer si el remoto es 0.
   */
  fun isNewerRelease(
    installedVersionCode: Int,
    installedVersionName: String,
    remoteVersionCode: Int,
    remoteVersionName: String,
  ): Boolean {
    if (remoteVersionCode > 0) {
      return remoteVersionCode > installedVersionCode
    }
    return compareSemVer(remoteVersionName, installedVersionName) > 0
  }

  /** Compara dos versiones `mayor.menor.parche` extrayendo sus 3 componentes numéricos. */
  fun compareSemVer(candidate: String, current: String): Int {
    val left = parseSemVerTriple(candidate) ?: return 0
    val right = parseSemVerTriple(current) ?: return 0
    if (left.first != right.first) return left.first.compareTo(right.first)
    if (left.second != right.second) return left.second.compareTo(right.second)
    return left.third.compareTo(right.third)
  }

  private fun parseSemVerTriple(raw: String): Triple<Int, Int, Int>? {
    val match = SEMVER_REGEX.find(raw) ?: return null
    val major = match.groupValues[1].toIntOrNull() ?: return null
    val minor = match.groupValues[2].toIntOrNull() ?: return null
    val patch = match.groupValues[3].toIntOrNull() ?: return null
    return Triple(major, minor, patch)
  }

  /** Elige la variante correcta para conservar la edición instalada (Completa vs Estándar). */
  fun selectVariantForEdition(
    manifest: RemoteReleaseManifest,
    isPowerRootBuild: Boolean,
  ): RemoteUpdateVariant? =
    if (isPowerRootBuild) {
      manifest.powerVariant ?: manifest.standardVariant
    } else {
      manifest.standardVariant ?: manifest.powerVariant
    }

  /** Identifica si la app fue instalada desde una tienda externa que ya gestiona sus propias actualizaciones. */
  fun classifyInstallerOrigin(installingPackageName: String?): ExternalStoreOrigin {
    val pkg = installingPackageName?.trim()?.lowercase().orEmpty()
    return when {
      pkg == "com.android.vending" -> ExternalStoreOrigin.GOOGLE_PLAY
      pkg.startsWith("dev.imranr.obtainium") -> ExternalStoreOrigin.OBTAINIUM
      pkg.startsWith("org.fdroid.") ||
        pkg == "com.looker.droidify" ||
        pkg == "com.machiav3lli.fdroid" ||
        pkg == "in.sunfloor.fdroid" -> ExternalStoreOrigin.FDROID
      else -> ExternalStoreOrigin.DIRECT_OR_GITHUB
    }
  }

  /**
   * Decide si corresponde realizar una consulta silenciosa al abrir la app:
   * exige activación explícita del usuario, Modo Offline apagado, sin tienda gestionada y 24 h de espera.
   */
  fun shouldRunAutoCheckOnLaunch(
    selfUpdaterEnabled: Boolean,
    autoCheckEnabled: Boolean,
    offlineModeEnabled: Boolean,
    storeOrigin: ExternalStoreOrigin,
    lastCheckMs: Long,
    nowMs: Long,
  ): Boolean {
    if (!selfUpdaterEnabled || !autoCheckEnabled || offlineModeEnabled) return false
    if (storeOrigin == ExternalStoreOrigin.GOOGLE_PLAY || storeOrigin == ExternalStoreOrigin.FDROID) return false
    if (lastCheckMs > 0L && nowMs - lastCheckMs < AUTO_CHECK_COOLDOWN_MS) return false
    return true
  }

  /**
   * Verifica de forma fail-closed que el APK descargado corresponda exactamente a NextTools,
   * tenga `SHA-256` íntegro (si fue declarado), sea una versión superior y comparta certificado X.509.
   */
  fun verifyDownloadedIntegrity(
    expectedSha256: String,
    actualSha256: String,
    expectedPackage: String,
    actualPackage: String,
    installedVersionCode: Long,
    candidateVersionCode: Long,
    installedCertFingerprints: Set<String>,
    candidateCertFingerprints: Set<String>,
  ): UpdateIntegrityVerdict {
    if (expectedSha256.isNotBlank() && !expectedSha256.trim().equals(actualSha256.trim(), ignoreCase = true)) {
      return UpdateIntegrityVerdict(
        isTrusted = false,
        blockingReasonEs = "Descarga bloqueada por seguridad: la huella SHA-256 no coincide con la publicada.",
      )
    }
    if (actualPackage != expectedPackage) {
      return UpdateIntegrityVerdict(
        isTrusted = false,
        blockingReasonEs = "Actualización bloqueada: el archivo descargado pertenece a otro paquete ($actualPackage).",
      )
    }
    if (candidateVersionCode <= installedVersionCode) {
      return UpdateIntegrityVerdict(
        isTrusted = false,
        blockingReasonEs = "El archivo descargado no es más nuevo que tu versión instalada.",
      )
    }
    val hasMatchingCert =
      installedCertFingerprints.isNotEmpty() &&
        candidateCertFingerprints.any { cand -> installedCertFingerprints.any { it.equals(cand, ignoreCase = true) } }
    if (!hasMatchingCert) {
      return UpdateIntegrityVerdict(
        isTrusted = false,
        blockingReasonEs = "Bloqueado por seguridad: la firma oficial del APK no coincide con el NextTools instalado.",
      )
    }
    return UpdateIntegrityVerdict(isTrusted = true)
  }

  /** Analiza el archivo oficial `version.json` publicado junto al Release en GitHub. */
  fun parseVersionManifestJson(rawJson: String): RemoteReleaseManifest? =
    runCatching {
      val root = JSONObject(rawJson)
      val versionCode = root.optInt("versionCode", 0)
      val versionName = root.optString("versionName", "").trim()
      val releaseTag = root.optString("releaseTag", "").trim().ifEmpty {
        if (versionName.isNotEmpty()) "v$versionName" else ""
      }
      if (versionCode <= 0 && versionName.isEmpty()) return null
      val pageUrl = root.optString("releasePageUrl", OFFICIAL_RELEASES_PAGE_URL).trim()
      val safePageUrl = if (isAllowedHttpsUpdateUrl(pageUrl)) pageUrl else OFFICIAL_RELEASES_PAGE_URL
      val variantsObj = root.optJSONObject("variants")
      val power = parseVariantObject(variantsObj?.optJSONObject("power") ?: root.optJSONObject("power"))
      val standard = parseVariantObject(variantsObj?.optJSONObject("standard") ?: root.optJSONObject("standard"))
      val notes = parseStringList(root.optJSONArray("changelogEs"))
      RemoteReleaseManifest(
        versionCode = versionCode,
        versionName = versionName.ifEmpty { releaseTag.removePrefix("v") },
        releaseTag = releaseTag.ifEmpty { "v$versionName" },
        publishedAt = root.optString("publishedAt", "").trim(),
        releasePageUrl = safePageUrl,
        changelogEs = notes,
        powerVariant = power,
        standardVariant = standard,
      )
    }.getOrNull()

  /**
   * Respaldo compatible con Releases de GitHub ya publicados que aún no adjuntan `version.json`.
   */
  fun parseGitHubLatestReleaseJson(rawJson: String): RemoteReleaseManifest? =
    runCatching {
      val root = JSONObject(rawJson)
      val tag = root.optString("tag_name", "").trim()
      if (tag.isEmpty()) return null
      val versionName = SEMVER_REGEX.find(tag)?.value ?: tag.removePrefix("v")
      val htmlUrl = root.optString("html_url", OFFICIAL_RELEASES_PAGE_URL).trim()
      val safePageUrl = if (isAllowedHttpsUpdateUrl(htmlUrl)) htmlUrl else OFFICIAL_RELEASES_PAGE_URL
      val body = root.optString("body", "")
      val bodySha = BODY_SHA256_REGEX.find(body)?.groupValues?.getOrNull(1).orEmpty()
      val assets = root.optJSONArray("assets")
      var powerVariant: RemoteUpdateVariant? = null
      var standardVariant: RemoteUpdateVariant? = null
      if (assets != null) {
        for (i in 0 until assets.length()) {
          val asset = assets.optJSONObject(i) ?: continue
          val name = asset.optString("name", "").trim()
          val url = asset.optString("browser_download_url", "").trim()
          if (!name.endsWith(".apk", ignoreCase = true) || !isAllowedHttpsUpdateUrl(url)) continue
          val digest = asset.optString("digest", "").removePrefix("sha256:").trim()
          val resolvedSha = digest.takeIf { isSha256FormatValid(it) } ?: bodySha
          val variant =
            RemoteUpdateVariant(
              apkUrl = url,
              sha256 = resolvedSha,
              sizeBytes = asset.optLong("size", 0L).coerceAtLeast(0L),
            )
          val lower = name.lowercase()
          when {
            lower.contains("standard") || lower.contains("play") || lower.contains("sin-root") -> standardVariant = variant
            lower.contains("power") || lower.contains("root") || powerVariant == null -> powerVariant = variant
          }
        }
      }
      val notes =
        body.lineSequence()
          .map { it.trim().removePrefix("-").removePrefix("*").trim() }
          .filter { it.length in 8..160 && !it.startsWith("#") && !it.contains("http") }
          .take(5)
          .toList()
      RemoteReleaseManifest(
        versionCode = 0,
        versionName = versionName,
        releaseTag = tag,
        publishedAt = root.optString("published_at", "").trim(),
        releasePageUrl = safePageUrl,
        changelogEs = notes,
        powerVariant = powerVariant,
        standardVariant = standardVariant,
      )
    }.getOrNull()

  private fun parseVariantObject(obj: JSONObject?): RemoteUpdateVariant? {
    if (obj == null) return null
    val url = obj.optString("apkUrl", "").trim()
    if (!isAllowedHttpsUpdateUrl(url)) return null
    val sha = obj.optString("sha256", "").trim()
    val cert = obj.optString("certSha256", "").trim()
    return RemoteUpdateVariant(
      apkUrl = url,
      sha256 = sha.takeIf { isSha256FormatValid(it) }.orEmpty(),
      sizeBytes = obj.optLong("sizeBytes", 0L).coerceAtLeast(0L),
      certSha256 = cert,
    )
  }

  private fun parseStringList(array: JSONArray?): List<String> {
    if (array == null) return emptyList()
    return buildList {
      for (i in 0 until array.length().coerceAtMost(8)) {
        val text = array.optString(i, "").trim()
        if (text.isNotEmpty()) add(text.take(180))
      }
    }
  }
}
