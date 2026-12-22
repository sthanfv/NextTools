package com.nexttools.app.data.governance

import com.nexttools.app.domain.model.AdbDebloatCommands
import com.nexttools.app.domain.model.UadSafetyTier

/**
 * Catálogo de seguridad estilo Universal Android Debloater Next Generation (UAD-NG)
 * y escudo estricto anti-bootloop con validación por límite exacto de segmento de paquete.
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

  // Nota: distingue demonios ocultos de Meta respecto a las apps de usuario Facebook/Messenger
  private val RECOMMENDED_BLOAT_NOTES =
    mapOf(
      "com.facebook.services" to "Demonio preinstalado de Meta en segundo plano.",
      "com.facebook.system" to "Instalador silencioso preinstalado de Meta.",
      "com.facebook.appmanager" to "Gestor preinstalado de actualizaciones de Meta.",
      "com.miui.analytics" to "Telemetría interna de Xiaomi/MIUI.",
      "com.miui.msa" to "Servicio de anuncios del sistema MIUI (MSA).",
      "com.xiaomi.mipicks" to "Tienda promocional GetApps de Xiaomi.",
      "com.xiaomi.glgm" to "Centro de juegos promocional de Xiaomi.",
      "com.xiaomi.joyose" to "Servicio de analítica y publicidad de Xiaomi.",
      "com.samsung.android.bixby" to "Asistente Bixby preinstalado.",
      "com.samsung.android.app.spage" to "Panel de noticias Samsung Free.",
      "com.microsoft.appmanager" to "Servicio socio preinstalado.",
      "com.netflix.partner" to "Servicio socio preinstalado de Netflix.",
      "com.ironsource." to "Instalador promocional AppCloud / IronSource.",
      "com.aura.oobe" to "Instalador de apps sugeridas de operadora.",
      "com.dti." to "Instalador promocional de operadora.",
      "com.amazon.appmanager" to "Gestor promocional preinstalado de Amazon.",
    )

  private fun matchesSegmentPrefix(targetPkg: String, prefix: String): Boolean {
    return if (prefix.endsWith(".")) {
      targetPkg.startsWith(prefix)
    } else {
      targetPkg == prefix || targetPkg.startsWith("$prefix.")
    }
  }

  /**
   * Valida estrictamente que el paquete sea seguro de manipular sin riesgo de bootloop ni inyección shell.
   */
  fun isPackageSafeToTrim(targetPkg: String, ownPkg: String): Boolean {
    if (targetPkg.isBlank() || targetPkg == ownPkg) return false
    if (!PACKAGE_NAME_ALLOWLIST_REGEX.matches(targetPkg) || targetPkg.contains("..")) return false
    return CRITICAL_SYSTEM_PREFIXES.none { prefix -> matchesSegmentPrefix(targetPkg, prefix) }
  }

  /**
   * Evalúa el nivel de seguridad estilo UAD-NG para un paquete concreto.
   */
  fun classifySafetyTier(targetPkg: String, isSystemApp: Boolean, ownPkg: String = ""): UadSafetyTier {
    if (!isPackageSafeToTrim(targetPkg, ownPkg)) return UadSafetyTier.CRITICO
    if (RECOMMENDED_BLOAT_NOTES.keys.any { matchesSegmentPrefix(targetPkg, it) }) {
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
   * Devuelve una nota específica solo si el paquete coincide con bloatware conocido (evita texto redundante en apps de usuario).
   */
  fun describeSpecificBloatNote(targetPkg: String, isSystemApp: Boolean): String? {
    RECOMMENDED_BLOAT_NOTES.entries.firstOrNull { matchesSegmentPrefix(targetPkg, it.key) }?.let {
      return it.value
    }
    if (isSystemApp && isLikelyBloatwareCandidate(targetPkg, isSystemApp = true)) {
      return "Servicio promocional o analítico no esencial."
    }
    return null
  }

  /**
   * Explica en español claro qué es el paquete según el catálogo UAD-NG.
   */
  fun describePackageNote(targetPkg: String, isSystemApp: Boolean): String {
    describeSpecificBloatNote(targetPkg, isSystemApp)?.let { return it }
    return when (classifySafetyTier(targetPkg, isSystemApp)) {
      UadSafetyTier.CRITICO -> "Componente crítico de Android protegido contra bootloop."
      UadSafetyTier.PRECAUCION -> "App preinstalada del fabricante: verifica antes de desactivar."
      UadSafetyTier.RECOMENDADO ->
        if (isSystemApp) "Candidata de bloatware no crítico (desactivación reversible)."
        else "Aplicación de usuario."
    }
  }

  fun isLikelyBloatwareCandidate(targetPkg: String, isSystemApp: Boolean): Boolean {
    if (!isPackageSafeToTrim(targetPkg, "")) return false
    if (RECOMMENDED_BLOAT_NOTES.keys.any { matchesSegmentPrefix(targetPkg, it) }) return true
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

  /**
   * Evalúa de forma estricta las operaciones `appops` según la versión de Android:
   * en Android 9+ (API 28+) `RUN_ANY_IN_BACKGROUND` debe confirmarse; nunca oculta su fallo.
   */
  @Suppress("LongParameterList")
  fun resolveBackgroundRestrictionResult(
    sdkInt: Int,
    packageName: String,
    restrict: Boolean,
    runInBgOk: Boolean,
    runInBgDetail: String,
    runAnyInBgOk: Boolean,
    runAnyInBgDetail: String,
  ): Pair<Boolean, String> {
    val verb = if (restrict) "limitada" else "restaurada"
    if (sdkInt >= 28) {
      return when {
        runAnyInBgOk -> true to "Actividad en segundo plano $verb para $packageName (verificado)."
        runInBgOk -> {
          val detail = runAnyInBgDetail.ifBlank { "permiso restringido por el fabricante" }
          false to "Android rechazó RUN_ANY_IN_BACKGROUND para $packageName ($detail). Usa Ajustes de la app."
        }
        else -> {
          val detail = runAnyInBgDetail.ifBlank { runInBgDetail.ifBlank { "acción rechazada por Android" } }
          false to "No se pudo cambiar el segundo plano de $packageName: $detail"
        }
      }
    }
    return if (runInBgOk) {
      true to "Actividad en segundo plano $verb para $packageName."
    } else {
      false to runInBgDetail.ifBlank { "No se pudo cambiar el segundo plano de $packageName." }
    }
  }

  /**
   * Formatea el resumen verificable de limpieza rápida distinguiendo temporales propios,
   * bytes reales liberados en almacenamiento (`StatFs`) y RAM libre observada.
   */
  @Suppress("LongParameterList")
  fun formatSystemOptimizationSummary(
    ownCacheBytes: Long,
    storageDeltaBytes: Long,
    globalTrimAttempted: Boolean,
    globalTrimSucceeded: Boolean,
    availRamMb: Long,
    androidRelease: String,
  ): String {
    val cacheKb = (ownCacheBytes / 1024L).coerceAtLeast(0L)
    val deltaText =
      when {
        storageDeltaBytes >= 1024L * 1024L -> "${storageDeltaBytes / (1024L * 1024L)} MB"
        storageDeltaBytes > 0L -> "${(storageDeltaBytes / 1024L).coerceAtLeast(1L)} KB"
        else -> ""
      }
    return when {
      globalTrimAttempted && globalTrimSucceeded && deltaText.isNotEmpty() ->
        "Limpieza global verificada: +$deltaText liberados en almacenamiento " +
          "($cacheKb KB propios • RAM libre: $availRamMb MB en Android $androidRelease)."
      globalTrimAttempted && globalTrimSucceeded ->
        "Trim-caches ejecutado ($cacheKb KB propios; Android conservó las cachés activas • " +
          "RAM libre: $availRamMb MB en Android $androidRelease)."
      globalTrimAttempted ->
        "Temporales propios limpiados ($cacheKb KB), pero Android no permitió recortar cachés globales " +
          "(RAM libre: $availRamMb MB)."
      else ->
        "Limpieza local completada ($cacheKb KB temporales de NextTools • " +
          "RAM libre: $availRamMb MB en Android $androidRelease). Activa Shizuku o Root para cachés globales."
    }
  }
}
