package com.nexttools.app.core.privilege

import com.nexttools.app.domain.model.IntegrityBypassCheckItem
import java.util.Locale

/**
 * Evidencia ampliada de la sonda criptográfica TEE/StrongBox: combina la raíz de confianza
 * (`RootOfTrust`) con metadatos de la cadena X.509 para detectar keyboxes falsificados o cadenas truncadas.
 */
data class HardwareAttestationEvidence(
  val rootOfTrust: HardwareRootOfTrust? = null,
  val certificateChainLength: Int = 0,
  val rootSubjectDn: String = "",
  val isSelfSignedLeaf: Boolean = false,
)

/**
 * Resultado consolidado de la prueba diagnóstica avanzada anti-bypass (`suhide`, Magisk, Zygisk,
 * TrickyStore, PlayIntegrityFix y camuflaje de ROMs personalizadas) sobre Bootloader y System Integrity.
 */
data class SystemIntegrityBypassReport(
  val summary: String,
  val checks: List<IntegrityBypassCheckItem>,
) {
  val suspiciousCount: Int
    get() = checks.count { it.suspicious }
}

/**
 * Motor diagnóstico puro (100 % JVM-testable, sin `su` ni dependencias externas) que valida
 * 7 vectores de bypass comunes usados por `suhide`, Magisk/Zygisk, TrickyStore, KernelSU/SUSFS
 * y ROMs personalizadas para ocultar el desbloqueo del Bootloader o alterar System Integrity.
 */
object SystemIntegrityBypassAuditor {

  private val MOUNT_BYPASS_TOKENS =
    listOf("suhide", "magisk", "zygisk", "debug_ramdisk", "/sbin/.magisk", "ksu", "apatch", "susfs", "worker")
  private val MAPS_BYPASS_TOKENS =
    listOf("suhide", "zygisk", "riru", "lsposed", "edxposed", "xposed", "magisk", "frida", "libinject")
  private val MODULE_BYPASS_TOKENS =
    listOf(
      "suhide",
      "shamiko",
      "zygisk",
      "playintegrity",
      "pif",
      "trickystore",
      "tricky_store",
      "susfs",
      "lsposed",
      "disableflagsecure",
      "flagsecure",
      "hide",
    )
  private val VALID_SHA256_HEX_REGEX = Regex("^[0-9a-f]{64}$")
  private val TEST_WORD_REGEX = Regex("\\btest\\b")

  /**
   * Ejecuta las 7 comprobaciones cruzadas anti-bypass sobre telemetría del kernel, propiedades,
   * trazas de espacios de montaje/memoria y evidencia hardware TEE/StrongBox.
   */
  fun evaluate(
    map: Map<String, String>,
    attestation: HardwareAttestationEvidence?,
    rootActive: Boolean,
    propVerifiedBoot: String?,
    propLocked: Boolean?,
    cmdlineVerifiedBoot: String?,
    cmdlineLocked: Boolean?,
  ): SystemIntegrityBypassReport {
    val checks =
      listOf(
        checkGetpropVsKernel(propVerifiedBoot, propLocked, cmdlineVerifiedBoot, cmdlineLocked),
        checkTeeAndCertificateChain(attestation, propVerifiedBoot, propLocked, rootActive),
        checkMountNamespaceBypass(map["mount_hits"].orEmpty()),
        checkProcessMapsInjection(map["maps_hits"].orEmpty()),
        checkBuildAndVbmetaConsistency(map, propVerifiedBoot),
        checkStealthModulesAndTraces(map["adb_modules"].orEmpty(), map["adb_traces"].orEmpty()),
        checkRootIntegrityParadox(
          rootActive = rootActive,
          selinux = map["selinux"].orEmpty(),
          propVerifiedBoot = propVerifiedBoot,
          propLocked = propLocked,
          tee = attestation?.rootOfTrust,
        ),
      )

    val suspicious = checks.count { it.suspicious }
    val summary =
      when {
        suspicious == 0 -> "Sin señales de bypass en ${checks.size} pruebas cruzadas"
        suspicious == 1 -> "1 vector de bypass/camuflaje detectado (de ${checks.size} pruebas)"
        else -> "$suspicious vectores de bypass/camuflaje detectados (de ${checks.size} pruebas)"
      }
    return SystemIntegrityBypassReport(summary = summary, checks = checks)
  }

  private fun checkGetpropVsKernel(
    propVb: String?,
    propLocked: Boolean?,
    cmdlineVb: String?,
    cmdlineLocked: Boolean?,
  ): IntegrityBypassCheckItem {
    val vbSpoof = cmdlineVb != null && cmdlineVb != "green" && propVb == "green"
    val lockSpoof = (cmdlineLocked == false || cmdlineVb == "orange") && propLocked == true
    val orangeInternalConflict = propVb == "orange" && propLocked == true
    return when {
      vbSpoof || lockSpoof || orangeInternalConflict ->
        IntegrityBypassCheckItem(
          id = "prop_vs_cmdline",
          title = "Cruce getprop vs núcleo (/proc/cmdline)",
          statusLabel = "Bypass detectado",
          detail = "resetprop o la ROM falsifican propiedades frente al estado real del arranque del núcleo.",
          suspicious = true,
        )
      cmdlineVb != null || cmdlineLocked != null ->
        IntegrityBypassCheckItem(
          id = "prop_vs_cmdline",
          title = "Cruce getprop vs núcleo (/proc/cmdline)",
          statusLabel = "Consistente",
          detail = "Las propiedades coinciden con los parámetros reales de arranque leídos del núcleo.",
          suspicious = false,
        )
      else ->
        IntegrityBypassCheckItem(
          id = "prop_vs_cmdline",
          title = "Cruce getprop vs núcleo (/proc/cmdline)",
          statusLabel = "Sin cmdline visible",
          detail = "El kernel no expuso androidboot.* en /proc/cmdline ni /proc/bootconfig.",
          suspicious = false,
        )
    }
  }

  private fun checkTeeAndCertificateChain(
    attestation: HardwareAttestationEvidence?,
    propVb: String?,
    propLocked: Boolean?,
    rootActive: Boolean,
  ): IntegrityBypassCheckItem {
    val rot = attestation?.rootOfTrust
    val rootDnLower = attestation?.rootSubjectDn.orEmpty().lowercase(Locale.ROOT)
    val suspiciousChain =
      attestation != null &&
        rot != null &&
        (
          attestation.isSelfSignedLeaf ||
            (attestation.certificateChainLength in 1..2 && !rootDnLower.contains("google") && !rootDnLower.contains("android")) ||
            rootDnLower.contains("software") ||
            rootDnLower.contains("fake") ||
            rootDnLower.contains("test-keys") ||
            TEST_WORD_REGEX.containsMatchIn(rootDnLower)
        )
    val teeContradicts =
      rot != null &&
        ((!rot.deviceLocked && propLocked == true) || (rot.verifiedBootRawKey != "green" && propVb == "green"))
    return when {
      teeContradicts ->
        IntegrityBypassCheckItem(
          id = "tee_attestation",
          title = "Atestación hardware TEE y cadena X.509",
          statusLabel = "Camuflaje detectado",
          detail = "El chip seguro (${rot.securityLevelLabel}) confirma desbloqueo real que getprop oculta.",
          suspicious = true,
        )
      suspiciousChain ->
        IntegrityBypassCheckItem(
          id = "tee_attestation",
          title = "Atestación hardware TEE y cadena X.509",
          statusLabel = "Cadena sospechosa",
          detail = "Cadena X.509 anómala (longitud ${attestation.certificateChainLength}); posible keybox o inyección.",
          suspicious = true,
        )
      rot == null && rootActive ->
        IntegrityBypassCheckItem(
          id = "tee_attestation",
          title = "Atestación hardware TEE y cadena X.509",
          statusLabel = "TEE no disponible",
          detail = "No se obtuvo RootOfTrust TEE verificable; en entornos Root suele indicar Keymaster bloqueado o alterado.",
          suspicious = true,
        )
      rot != null ->
        IntegrityBypassCheckItem(
          id = "tee_attestation",
          title = "Atestación hardware TEE y cadena X.509",
          statusLabel = "${rot.securityLevelLabel} válido",
          detail = "Desafío anti-replay verificado y raíz hardware coherente (cadena de ${attestation.certificateChainLength} certs).",
          suspicious = false,
        )
      else ->
        IntegrityBypassCheckItem(
          id = "tee_attestation",
          title = "Atestación hardware TEE y cadena X.509",
          statusLabel = "No disponible",
          detail = "El entorno no devolvió extensión Key Attestation hardware.",
          suspicious = false,
        )
    }
  }

  private fun checkMountNamespaceBypass(mountHitsRaw: String): IntegrityBypassCheckItem {
    val clean = mountHitsRaw.trim()
    val lower = clean.lowercase(Locale.ROOT)
    val matched = MOUNT_BYPASS_TOKENS.filter { lower.contains(it) }
    val hasSystemOverlay =
      (lower.contains("overlay") || lower.contains("tmpfs")) &&
        (lower.contains("/system/bin") || lower.contains("/vendor") || lower.contains("/product"))
    return if (matched.isNotEmpty() || hasSystemOverlay) {
      val summaryTokens = (matched + if (hasSystemOverlay) listOf("overlay/tmpfs sistema") else emptyList()).distinct()
      IntegrityBypassCheckItem(
        id = "mount_namespace",
        title = "Montajes ocultos (suhide / Magisk / OverlayFS)",
        statusLabel = "Rastro detectado",
        detail = "Se detectaron montajes de ocultación o superposición: ${summaryTokens.joinToString(", ")}.",
        suspicious = true,
      )
    } else {
      IntegrityBypassCheckItem(
        id = "mount_namespace",
        title = "Montajes ocultos (suhide / Magisk / OverlayFS)",
        statusLabel = "Sin rastros",
        detail = "No se hallaron montajes de suhide, Magisk, KernelSU ni tmpfs sobre binarios del sistema.",
        suspicious = false,
      )
    }
  }

  private fun checkProcessMapsInjection(mapsHitsRaw: String): IntegrityBypassCheckItem {
    val lower = mapsHitsRaw.trim().lowercase(Locale.ROOT)
    val matched = MAPS_BYPASS_TOKENS.filter { lower.contains(it) }
    return if (matched.isNotEmpty()) {
      IntegrityBypassCheckItem(
        id = "proc_maps",
        title = "Inyección en memoria (Zygisk / Riru / LSPosed)",
        statusLabel = "Hooks detectados",
        detail = "Librerías o mapas de inyección detectados en memoria: ${matched.joinToString(", ")}.",
        suspicious = true,
      )
    } else {
      IntegrityBypassCheckItem(
        id = "proc_maps",
        title = "Inyección en memoria (Zygisk / Riru / LSPosed)",
        statusLabel = "Sin hooks visibles",
        detail = "No se detectaron librerías de Zygisk, Riru, LSPosed ni suhide mapeadas en el proceso.",
        suspicious = false,
      )
    }
  }

  private fun checkBuildAndVbmetaConsistency(
    map: Map<String, String>,
    propVb: String?,
  ): IntegrityBypassCheckItem {
    val tags = map["build_tags"].orEmpty().lowercase(Locale.ROOT)
    val buildType = map["build_type"].orEmpty().lowercase(Locale.ROOT)
    val debuggable = map["debuggable"]?.trim() == "1"
    val insecure = map["ro_secure"]?.trim() == "0"
    val vbmetaDigest = map["vbmeta_digest"].orEmpty().trim().lowercase(Locale.ROOT)
    val missingOrZeroDigest =
      propVb == "green" &&
        map.containsKey("vbmeta_digest") &&
        (
          vbmetaDigest.isEmpty() ||
            vbmetaDigest == "missing" ||
            vbmetaDigest.all { it == '0' } ||
            !VALID_SHA256_HEX_REGEX.matches(vbmetaDigest)
        )

    val findings =
      buildList {
        if (tags.contains("test-keys")) add("firma test-keys")
        if (debuggable) add("ro.debuggable=1")
        if (insecure) add("ro.secure=0")
        if (buildType == "userdebug" || buildType == "eng") add("compilación $buildType")
        if (missingOrZeroDigest) add("digest vbmeta ausente o inválido con estado Verde")
      }
    return if (findings.isNotEmpty()) {
      IntegrityBypassCheckItem(
        id = "build_vbmeta",
        title = "Firma de sistema y digest AVB (vbmeta)",
        statusLabel = "Anomalía ROM",
        detail = "Inconsistencias de compilación oficial: ${findings.joinToString(", ")}.",
        suspicious = true,
      )
    } else {
      IntegrityBypassCheckItem(
        id = "build_vbmeta",
        title = "Firma de sistema y digest AVB (vbmeta)",
        statusLabel = "Coherente",
        detail = "Etiquetas de compilación, modo seguro y huella vbmeta coherentes con sistema estándar.",
        suspicious = false,
      )
    }
  }

  private fun checkStealthModulesAndTraces(
    adbModulesRaw: String,
    adbTracesRaw: String,
  ): IntegrityBypassCheckItem {
    val modules =
      adbModulesRaw.split(',', ';', '\n').map { it.trim() }.filter { it.isNotEmpty() }
    val stealthModules =
      modules.filter { mod ->
        val lower = mod.lowercase(Locale.ROOT)
        MODULE_BYPASS_TOKENS.any { lower.contains(it) }
      }
    val traces = adbTracesRaw.split(',', ';', '\n').map { it.trim() }.filter { it.isNotEmpty() }
    return if (stealthModules.isNotEmpty() || traces.isNotEmpty()) {
      val parts =
        buildList {
          if (stealthModules.isNotEmpty()) add("módulos: ${stealthModules.take(5).joinToString(", ")}")
          if (traces.isNotEmpty()) add("rutas: ${traces.take(4).joinToString(", ")}")
        }
      IntegrityBypassCheckItem(
        id = "stealth_modules",
        title = "Módulos de ocultación (/data/adb/modules)",
        statusLabel = "Ocultación activa",
        detail = "Artefactos de ocultación/bypass detectados (${parts.joinToString(" • ")}).",
        suspicious = true,
      )
    } else {
      IntegrityBypassCheckItem(
        id = "stealth_modules",
        title = "Módulos de ocultación (/data/adb/modules)",
        statusLabel = "Sin módulos",
        detail = "No se detectaron módulos de ocultación (Shamiko, suhide, TrickyStore, PIF ni DisableFlagSecure).",
        suspicious = false,
      )
    }
  }

  private fun checkRootIntegrityParadox(
    rootActive: Boolean,
    selinux: String,
    propVerifiedBoot: String?,
    propLocked: Boolean?,
    tee: HardwareRootOfTrust?,
  ): IntegrityBypassCheckItem {
    val reportsFactoryClean =
      (propVerifiedBoot == "green" || tee?.verifiedBootRawKey == "green") &&
        (propLocked == true || tee?.deviceLocked == true)
    val selinuxEnforcing = selinux.equals("enforcing", ignoreCase = true)
    return if (rootActive && reportsFactoryClean) {
      val extra = if (selinuxEnforcing) " + SELinux Enforcing" else ""
      IntegrityBypassCheckItem(
        id = "root_paradox",
        title = "Paradoja de integridad bajo superusuario",
        statusLabel = "Bypass implícito",
        detail = "El teléfono concedió Root real mientras reporta arranque oficial bloqueado$extra: existe ocultación activa.",
        suspicious = true,
      )
    } else if (rootActive) {
      IntegrityBypassCheckItem(
        id = "root_paradox",
        title = "Paradoja de integridad bajo superusuario",
        statusLabel = "Root expuesto",
        detail = "Root activo coherente con un entorno modificado/desbloqueado.",
        suspicious = false,
      )
    } else {
      IntegrityBypassCheckItem(
        id = "root_paradox",
        title = "Paradoja de integridad bajo superusuario",
        statusLabel = "Sin privilegio Root",
        detail = "No hay sesión de superusuario activa contradiciendo el estado del sistema.",
        suspicious = false,
      )
    }
  }
}
