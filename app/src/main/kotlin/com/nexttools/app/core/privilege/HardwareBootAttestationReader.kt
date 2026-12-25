package com.nexttools.app.core.privilege

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.nexttools.app.domain.model.RootKernelIntegrityInfo
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec
import java.util.Locale

/**
 * Lector forense de atestación hardware TEE/StrongBox y motor de verificación cruzada
 * para detectar camuflaje de propiedades (`getprop`) en ROMs personalizadas o entornos Root.
 * Usa exclusivamente APIs públicas del SDK Android (`AndroidKeyStore`, API 26+) sin dependencias externas.
 */
object HardwareBootAttestationReader {

  /** OID oficial de la extensión Key Attestation de Android (`KeyDescription`). */
  const val KEY_ATTESTATION_OID = "1.3.6.1.4.1.11129.2.1.17"

  private const val ANDROID_KEYSTORE = "AndroidKeyStore"
  private const val EPHEMERAL_ALIAS = "nexttools_boot_attest_probe"
  private const val CHALLENGE_SIZE_BYTES = 16
  private const val EC_CURVE_NAME = "secp256r1"

  private val attestLock = Any()

  private val BOOT_PARAM_REGEX =
    Regex(
      """androidboot\.(verifiedbootstate|flash\.locked|vbmeta\.device_state)\s*=\s*"?([A-Za-z0-9_-]+)"?""",
      RegexOption.IGNORE_CASE,
    )

  /**
   * Genera una clave efímera EC P-256 en `AndroidKeyStore` con desafío aleatorio anti-replay,
   * valida el certificado atestado por hardware TEE/StrongBox y elimina la clave en `finally`.
   */
  fun readHardwareRootOfTrust(): HardwareRootOfTrust? = readHardwareAttestationEvidence()?.rootOfTrust

  /**
   * Lee tanto `RootOfTrust` hardware como metadatos de la cadena X.509 (longitud, raíz y autofirma)
   * para detectar keyboxes falsificados o cadenas alteradas por módulos de bypass.
   */
  fun readHardwareAttestationEvidence(): HardwareAttestationEvidence? =
    synchronized(attestLock) {
      val keyStore = runCatching { KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) } }.getOrNull()
        ?: return@synchronized null
      val challenge = ByteArray(CHALLENGE_SIZE_BYTES).also { SecureRandom().nextBytes(it) }
      try {
        deleteAliasSafely(keyStore)
        val keyPairGenerator = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, ANDROID_KEYSTORE)
        val spec =
          KeyGenParameterSpec.Builder(EPHEMERAL_ALIAS, KeyProperties.PURPOSE_SIGN)
            .setAlgorithmParameterSpec(ECGenParameterSpec(EC_CURVE_NAME))
            .setDigests(KeyProperties.DIGEST_SHA256)
            .setAttestationChallenge(challenge)
            .build()
        keyPairGenerator.initialize(spec)
        keyPairGenerator.generateKeyPair()
        val chain = keyStore.getCertificateChain(EPHEMERAL_ALIAS)?.filterIsInstance<X509Certificate>().orEmpty()
        val leafCert = chain.firstOrNull() ?: return@synchronized null
        val extensionBytes = leafCert.getExtensionValue(KEY_ATTESTATION_OID) ?: return@synchronized null
        val rootOfTrust = parseRootOfTrustFromAttestationExtension(extensionBytes, expectedChallenge = challenge)
        val rootCert = chain.lastOrNull()
        val selfSignedLeaf = chain.size == 1 && leafCert.subjectX500Principal == leafCert.issuerX500Principal
        HardwareAttestationEvidence(
          rootOfTrust = rootOfTrust,
          certificateChainLength = chain.size,
          rootSubjectDn = rootCert?.subjectX500Principal?.name.orEmpty(),
          isSelfSignedLeaf = selfSignedLeaf,
        )
      } catch (_: Throwable) {
        null
      } finally {
        deleteAliasSafely(keyStore)
      }
    }

  /**
   * Analiza los bytes ASN.1 DER de `X509Certificate.getExtensionValue(KEY_ATTESTATION_OID)`
   * y extrae `teeEnforced -> [704] RootOfTrust`. Solo acepta atestación hardware (`TEE` / `StrongBox`)
   * y, si se provee [expectedChallenge], exige coincidencia exacta en tiempo constante.
   */
  fun parseRootOfTrustFromAttestationExtension(
    extensionValue: ByteArray,
    expectedChallenge: ByteArray? = null,
  ): HardwareRootOfTrust? = HardwareAttestationDerParser.parseRootOfTrust(extensionValue, expectedChallenge)

  /**
   * Cruza propiedades (`getprop`), parámetros del núcleo (`/proc/cmdline` y `/proc/bootconfig`),
   * atestación hardware TEE/StrongBox y la auditoría anti-bypass (`suhide`/Magisk/Zygisk).
   */
  fun resolveBootIntegrityVerdict(
    map: Map<String, String>,
    hardwareRootOfTrust: HardwareRootOfTrust? = null,
    rootActive: Boolean = false,
    attestationEvidence: HardwareAttestationEvidence? = null,
  ): RootKernelIntegrityInfo {
    val effectiveAttestation =
      attestationEvidence
        ?: hardwareRootOfTrust?.let {
          HardwareAttestationEvidence(
            rootOfTrust = it,
            certificateChainLength = 3,
            rootSubjectDn = "CN=Android Keystore",
          )
        }
    val effectiveRootOfTrust = effectiveAttestation?.rootOfTrust ?: hardwareRootOfTrust
    val kernel = map["kernel"].orEmpty().ifBlank { "No disponible" }
    val selinux = formatSelinuxMode(map["selinux"].orEmpty())
    val propVb = normalizeVerifiedBootKey(map["verified_boot"])
    val propLocked = parseLockBoolean(map["flash_locked"], map["vbmeta_state"])
    val buildTags = map["build_tags"].orEmpty().lowercase(Locale.ROOT)
    val isDebuggable = map["debuggable"]?.trim() == "1"
    val bootParams = extractKernelBootParams(map)

    val teeVb = effectiveRootOfTrust?.verifiedBootRawKey
    val teeLocked = effectiveRootOfTrust?.deviceLocked
    val teeSpoofsVb = teeVb != null && teeVb != "green" && propVb == "green"
    val cmdlineSpoofsVb = bootParams.verifiedBoot != null && bootParams.verifiedBoot != "green" && propVb == "green"
    val effectiveVb = resolveEffectiveVerifiedBoot(teeVb, bootParams.verifiedBoot, propVb, teeSpoofsVb, cmdlineSpoofsVb)
    // En la especificación Android AVB, el estado Naranja (UNVERIFIED) implica bootloader desbloqueado
    val orangeImpliesUnlocked = effectiveVb == "orange"
    val teeSpoofsLock = (teeLocked == false || teeVb == "orange") && propLocked == true
    val cmdlineSpoofsLock = (bootParams.locked == false || bootParams.verifiedBoot == "orange") && propLocked == true

    val verifiedBootLabel =
      formatVerifiedBootLabel(effectiveVb, map["verified_boot"].orEmpty(), teeSpoofsVb || cmdlineSpoofsVb, rootActive)
    val bootloaderLabel =
      formatBootloaderLabel(effectiveRootOfTrust, bootParams.locked, propLocked, orangeImpliesUnlocked, rootActive)

    val anyUnlocked = teeLocked == false || bootParams.locked == false || propLocked == false || orangeImpliesUnlocked
    val anyLocked = teeLocked == true || bootParams.locked == true || propLocked == true
    val verificationNote =
      buildVerificationNote(
        hardwareRootOfTrust = effectiveRootOfTrust,
        teeContradictsProp = teeSpoofsVb || teeSpoofsLock,
        cmdlineContradictsProp = cmdlineSpoofsVb || cmdlineSpoofsLock,
        hasCmdlineData = bootParams.verifiedBoot != null || bootParams.locked != null,
        reportsCleanOrLocked = effectiveVb == "green" || (!anyUnlocked && anyLocked),
        rootActive = rootActive,
        isTestKeys = buildTags.contains("test-keys"),
        isDebuggable = isDebuggable,
      )
    val bypassReport =
      SystemIntegrityBypassAuditor.evaluate(
        map = map,
        attestation = effectiveAttestation,
        rootActive = rootActive,
        propVerifiedBoot = propVb,
        propLocked = propLocked,
        cmdlineVerifiedBoot = bootParams.verifiedBoot,
        cmdlineLocked = bootParams.locked,
      )

    val available = kernel != "No disponible" || selinux != "No disponible" || effectiveRootOfTrust != null
    return RootKernelIntegrityInfo(
      available = available,
      kernelRelease = kernel,
      selinuxMode = selinux,
      verifiedBootState = verifiedBootLabel,
      bootloaderLockedLabel = bootloaderLabel,
      integrityVerificationNote = verificationNote,
      bypassAuditSummary = bypassReport.summary,
      bypassChecks = bypassReport.checks,
    )
  }

  private fun formatSelinuxMode(raw: String): String =
    when (raw.lowercase(Locale.ROOT)) {
      "enforcing" -> "Activo y protegiendo (Enforcing)"
      "permissive" -> "Relajado (Permissive)"
      "disabled" -> "Desactivado"
      else -> raw.ifBlank { "No disponible" }
    }

  private fun resolveEffectiveVerifiedBoot(
    teeVb: String?,
    cmdlineVb: String?,
    propVb: String?,
    teeSpoofsVb: Boolean,
    cmdlineSpoofsVb: Boolean,
  ): String? =
    when {
      teeSpoofsVb -> teeVb
      cmdlineSpoofsVb -> cmdlineVb
      teeVb != null -> teeVb
      cmdlineVb != null -> cmdlineVb
      else -> propVb
    }

  private fun formatVerifiedBootLabel(
    effectiveVb: String?,
    rawPropVb: String,
    spoofedInGetprop: Boolean,
    rootActive: Boolean,
  ): String {
    val base =
      when (effectiveVb) {
        "green" -> "Verificado oficial (Verde)"
        "yellow" -> "Firma personalizada (Amarillo)"
        "orange" -> "Arranque desbloqueado (Naranja)"
        "red" -> "Alterado o sin verificar (Rojo)"
        else -> rawPropVb.ifBlank { "No reportado" }
      }
    return when {
      spoofedInGetprop && base.endsWith(")") -> base.removeSuffix(")") + " · camuflado en getprop)"
      spoofedInGetprop -> "$base · camuflado en getprop"
      effectiveVb == "green" && rootActive -> "Verificado oficial (Verde · posible ocultación Root/ROM)"
      else -> base
    }
  }

  private fun formatBootloaderLabel(
    teeTrust: HardwareRootOfTrust?,
    cmdlineLocked: Boolean?,
    propLocked: Boolean?,
    orangeImpliesUnlocked: Boolean,
    rootActive: Boolean,
  ): String =
    when {
      teeTrust != null && !teeTrust.deviceLocked ->
        if (propLocked == true) {
          "Desbloqueado (camuflado en propiedades del sistema)"
        } else {
          "Desbloqueado (confirmado por ${teeTrust.securityLevelLabel})"
        }
      cmdlineLocked == false ->
        if (propLocked == true) {
          "Desbloqueado (camuflado en propiedades del sistema)"
        } else {
          "Desbloqueado (confirmado en arranque del núcleo)"
        }
      orangeImpliesUnlocked ->
        if (propLocked == true) {
          "Desbloqueado (contradice AVB Naranja en propiedades del sistema)"
        } else {
          "Desbloqueado (confirmado por AVB Naranja)"
        }
      propLocked == false -> "Desbloqueado"
      teeTrust?.deviceLocked == true || cmdlineLocked == true || propLocked == true ->
        if (rootActive) "Bloqueado (reportado por sistema · posible ocultación Root/ROM)" else "Bloqueado (protegido)"
      else -> "No reportado"
    }

  private fun buildVerificationNote(
    hardwareRootOfTrust: HardwareRootOfTrust?,
    teeContradictsProp: Boolean,
    cmdlineContradictsProp: Boolean,
    hasCmdlineData: Boolean,
    reportsCleanOrLocked: Boolean,
    rootActive: Boolean,
    isTestKeys: Boolean,
    isDebuggable: Boolean,
  ): String {
    val teeLabel = hardwareRootOfTrust?.securityLevelLabel ?: "TEE"
    return when {
      teeContradictsProp && cmdlineContradictsProp ->
        "Camuflaje detectado: $teeLabel y /proc/cmdline contradicen a getprop (ROM/Root ocultando arranque)"
      teeContradictsProp ->
        "Camuflaje detectado: atestación hardware ($teeLabel) contradice a getprop (ROM/Root ocultando estado)"
      cmdlineContradictsProp ->
        "Camuflaje detectado: /proc/cmdline del núcleo contradice a getprop (propiedades alteradas)"
      rootActive && reportsCleanOrLocked -> {
        val sources =
          buildList {
            add("getprop")
            if (hasCmdlineData) add("/proc/cmdline")
            if (hardwareRootOfTrust != null) add(teeLabel)
          }.joinToString(", ")
        val extraFlags =
          buildList {
            if (isTestKeys) add("firma test-keys")
            if (isDebuggable) add("compilación depurable")
            if (hardwareRootOfTrust == null) add("atestación TEE no disponible")
          }
        val detail = if (extraFlags.isNotEmpty()) " (${extraFlags.joinToString(", ")})" else ""
        "Entorno Root activo$detail: la ROM o módulos (Magisk/Zygisk) pueden enmascarar $sources"
      }
      hardwareRootOfTrust != null -> "Cruce consistente entre propiedades del sistema y atestación hardware ($teeLabel)"
      hasCmdlineData -> "Cruce consistente entre getprop y /proc/cmdline"
      else -> ""
    }
  }

  private fun extractKernelBootParams(map: Map<String, String>): KernelBootParams {
    var verifiedBoot = normalizeVerifiedBootKey(map["cmdline_verified_boot"])
    var flashLocked = map["cmdline_flash_locked"]?.trim()
    var vbmetaState = map["cmdline_vbmeta_state"]?.trim()
    val combinedRaw = listOfNotNull(map["cmdline_raw"], map["bootconfig_raw"]).joinToString(" ")
    if (combinedRaw.isNotBlank()) {
      BOOT_PARAM_REGEX.findAll(combinedRaw).forEach { match ->
        val paramKey = match.groupValues[1].lowercase(Locale.ROOT)
        val paramValue = match.groupValues[2].trim().lowercase(Locale.ROOT)
        when (paramKey) {
          "verifiedbootstate" -> {
            val parsed = normalizeVerifiedBootKey(paramValue)
            if (parsed != null && (verifiedBoot == null || parsed != "green")) verifiedBoot = parsed
          }
          "flash.locked" -> if (flashLocked == null || paramValue == "0") flashLocked = paramValue
          "vbmeta.device_state" -> if (vbmetaState == null || paramValue == "unlocked") vbmetaState = paramValue
        }
      }
    }
    return KernelBootParams(verifiedBoot, parseLockBoolean(flashLocked, vbmetaState))
  }

  private fun normalizeVerifiedBootKey(raw: String?): String? =
    when (raw?.trim()?.lowercase(Locale.ROOT)) {
      "green", "verified" -> "green"
      "yellow", "selfsigned" -> "yellow"
      "orange", "unverified" -> "orange"
      "red", "failed" -> "red"
      else -> null
    }

  private fun parseLockBoolean(flashLockedRaw: String?, vbmetaStateRaw: String?): Boolean? {
    val flash = flashLockedRaw?.trim()?.lowercase(Locale.ROOT)
    val vbmeta = vbmetaStateRaw?.trim()?.lowercase(Locale.ROOT)
    return when {
      flash == "0" || vbmeta == "unlocked" -> false
      flash == "1" || vbmeta == "locked" -> true
      else -> null
    }
  }

  private fun deleteAliasSafely(keyStore: KeyStore) {
    runCatching { if (keyStore.containsAlias(EPHEMERAL_ALIAS)) keyStore.deleteEntry(EPHEMERAL_ALIAS) }
  }

  private data class KernelBootParams(val verifiedBoot: String?, val locked: Boolean?)
}
