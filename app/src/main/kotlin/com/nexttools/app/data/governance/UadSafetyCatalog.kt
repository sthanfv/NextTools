package com.nexttools.app.data.governance

import com.nexttools.app.domain.model.AdbDebloatCommands
import com.nexttools.app.domain.model.UadSafetyTier

/**
 * Catálogo de seguridad estilo Universal Android Debloater Next Generation (UAD-NG)
 * y escudo estricto anti-bootloop compartido por Root, Shizuku y generador de comandos ADB.
 */
object UadSafetyCatalog {

  private val PACKAGE_NAME_ALLOWLIST_REGEX =
    Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+$")

  val SAFE_GOVERNOR_ALLOWLIST =
    setOf("powersave", "schedutil", "interactive", "ondemand", "conservative", "performance")

  private val CRITICAL_SYSTEM_PREFIXES =
    listOf(
      "android",
      "com.android.systemui",
      "com.android.phone",
      "com.android.deskclock",
      "com.android.settings",
      "com.android.launcher",
      "com.android.providers",
      "com.android.webview",
      "com.android.inputmethod",
      "com.android.bluetooth",
      "com.android.nfc",
      "com.android.networkstack",
      "com.android.permissioncontroller",
      "com.android.packageinstaller",
      "com.android.shell",
      "com.google.android.gms",
      "com.google.android.gsf",
      "com.google.android.webview",
      "com.google.android.inputmethod",
      "com.google.android.packageinstaller",
      "com.google.android.permissioncontroller",
      "com.google.android.deskclock",
      "com.android.vending",
      "com.miui.home",
      "com.miui.securitycore",
      "com.sec.android.app.launcher",
      "com.samsung.android.honeyboard",
      "moe.shizuku",
    )

  private val RECOMMENDED_BLOAT_NOTES =
    mapOf(
      "com.facebook." to "Servicios preinstalados de Meta/Facebook (telemetría y actualizaciones ocultas).",
      "com.miui.analytics" to "Telemetría interna de Xiaomi/MIUI (seguro de desactivar).",
      "com.miui.msa" to "Servicio de anuncios nativos del sistema MIUI (MSA).",
      "com.xiaomi.mipicks" to "Tienda alternativa GetApps de Xiaomi.",
      "com.xiaomi.glgm" to "Centro de juegos promocional preinstalado de Xiaomi.",
      "com.xiaomi.joyose" to "Servicio de analítica y anuncios promocionales de Xiaomi.",
      "com.samsung.android.bixby" to "Asistente Bixby de Samsung (seguro si no lo usas).",
      "com.samsung.android.app.spage" to "Panel de noticias Samsung Free / Upday.",
      "com.microsoft.appmanager" to "Gestor preinstalado de apps promocionales.",
      "com.netflix.partner" to "Servicio socio preinstalado de Netflix.",
      "com.ironsource." to "Instalador promocional AppCloud / IronSource.",
      "com.aura.oobe" to "Instalador de apps sugeridas de operadora.",
      "com.dti." to "Instalador promocional de operadora.",
      "com.amazon.appmanager" to "Gestor promocional preinstalado de Amazon.",
    )

  /**
   * Valida estrictamente que el paquete sea seguro de manipular sin riesgo de bootloop ni inyección shell.
   */
  fun isPackageSafeToTrim(targetPkg: String, ownPkg: String): Boolean {
    if (targetPkg.isBlank() || targetPkg == ownPkg) return false
    if (!PACKAGE_NAME_ALLOWLIST_REGEX.matches(targetPkg) || targetPkg.contains("..")) return false
    return CRITICAL_SYSTEM_PREFIXES.none { prefix -> targetPkg.startsWith(prefix) }
  }

  /**
   * Evalúa el nivel de seguridad estilo UAD-NG para un paquete concreto.
   */
  fun classifySafetyTier(targetPkg: String, isSystemApp: Boolean, ownPkg: String = ""): UadSafetyTier {
    if (!isPackageSafeToTrim(targetPkg, ownPkg)) return UadSafetyTier.CRITICO
    if (RECOMMENDED_BLOAT_NOTES.keys.any { targetPkg.startsWith(it) }) {
      return UadSafetyTier.RECOMENDADO
    }
    if (!isSystemApp) return UadSafetyTier.RECOMENDADO
    return if (
      targetPkg.contains("promo", ignoreCase = true) ||
        targetPkg.contains("analytics", ignoreCase = true) ||
        targetPkg.contains("partner", ignoreCase = true)
    ) {
      UadSafetyTier.RECOMENDADO
    } else {
      UadSafetyTier.PRECAUCION
    }
  }

  /**
   * Explica en español claro qué es el paquete según el catálogo UAD-NG.
   */
  fun describePackageNote(targetPkg: String, isSystemApp: Boolean): String {
    RECOMMENDED_BLOAT_NOTES.entries.firstOrNull { targetPkg.startsWith(it.key) }?.let {
      return it.value
    }
    return when (classifySafetyTier(targetPkg, isSystemApp)) {
      UadSafetyTier.CRITICO -> "Componente crítico de Android protegido contra bootloop."
      UadSafetyTier.PRECAUCION -> "App preinstalada del fabricante: verifica que no la necesites."
      UadSafetyTier.RECOMENDADO ->
        if (isSystemApp) "Candidata de bloatware no crítico (desactivación reversible)."
        else "Aplicación de usuario gestionable libremente."
    }
  }

  fun isLikelyBloatwareCandidate(targetPkg: String, isSystemApp: Boolean): Boolean {
    if (!isPackageSafeToTrim(targetPkg, "")) return false
    if (RECOMMENDED_BLOAT_NOTES.keys.any { targetPkg.startsWith(it) }) return true
    return isSystemApp &&
      (targetPkg.contains("game", ignoreCase = true) ||
        targetPkg.contains("partner", ignoreCase = true) ||
        targetPkg.contains("promo", ignoreCase = true) ||
        targetPkg.contains("analytics", ignoreCase = true))
  }

  /**
   * Genera el par de comandos ADB seguros y reversibles para desactivar/restaurar bloatware sin Root.
   */
  fun buildSafeAdbDebloatCommands(targetPkg: String, ownPkg: String): AdbDebloatCommands? {
    if (!isPackageSafeToTrim(targetPkg, ownPkg)) return null
    return AdbDebloatCommands(
      packageName = targetPkg,
      disableCommand = "adb shell pm uninstall --user 0 $targetPkg",
      restoreCommand = "adb shell cmd package install-existing $targetPkg",
    )
  }
}
