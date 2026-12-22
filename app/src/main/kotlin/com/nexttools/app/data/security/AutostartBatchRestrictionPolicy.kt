package com.nexttools.app.data.security

import androidx.compose.runtime.Immutable
import com.nexttools.app.core.privilege.PrivilegeCommandPolicy
import com.nexttools.app.data.governance.UadSafetyCatalog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Plan inmutable y auditado de restricción de segundo plano por lote seguro.
 */
@Immutable
data class SafeBatchRestrictionPlan(
  val approvedTargets: List<AutostartAppFinding> = emptyList(),
  val excludedProtectedCount: Int = 0,
  val truncatedByCapCount: Int = 0,
) {
  val hasTargets: Boolean get() = approvedTargets.isNotEmpty()
}

/**
 * Resultado detallado y honesto tras ejecutar una restricción de segundo plano por lote.
 */
@Immutable
data class BatchRestrictionOutcome(
  val requestedCount: Int,
  val succeededPackages: List<String>,
  val failedPackages: Map<String, String>,
  val abortedReason: String? = null,
) {
  val succeededCount: Int get() = succeededPackages.size
  val failedCount: Int get() = failedPackages.size

  /** Resume en español cotidiano qué ocurrió exactamente en el lote sin ocultar fallos parciales. */
  fun formatUserSummary(): String =
    when {
      requestedCount == 0 ->
        "No había aplicaciones de usuario elegibles para limitar de forma segura."
      abortedReason != null && succeededCount == 0 ->
        "Lote detenido: $abortedReason"
      abortedReason != null ->
        "Se limitaron $succeededCount de $requestedCount apps antes de detenerse: $abortedReason"
      failedCount == 0 ->
        if (succeededCount == 1) "1 app limitada en segundo plano de forma segura."
        else "$succeededCount apps limitadas en segundo plano de forma segura."
      succeededCount == 0 ->
        "No se pudo limitar ninguna de las $requestedCount apps (${failedPackages.values.firstOrNull() ?: "error de privilegios"})."
      else ->
        "Se limitaron $succeededCount de $requestedCount apps ($failedCount no pudieron aplicarse)."
    }
}

/**
 * Planificador y ejecutor defensivo de restricción por lote en el Radar de 2º plano:
 * - Exige sintaxis válida anti-inyección ([PrivilegeCommandPolicy.isValidPackageSyntax]).
 * - Bloquea el propio paquete, Shizuku y cualquier componente crítico ([UadSafetyCatalog]).
 * - Deduplica candidatos y aplica un tope duro de [MAX_SAFE_BATCH_SIZE] (8) apps por lote.
 * - Revalida cada paquete justo antes de ejecutar y soporta cancelación cooperativa e interrupción
 *   limpia si se pierde Shizuku/Root a mitad del proceso.
 */
object AutostartBatchRestrictionPolicy {

  const val MAX_SAFE_BATCH_SIZE = 8
  private const val MAX_CONSECUTIVE_PRIVILEGE_FAILURES = 2

  /**
   * Construye un plan acotado, deduplicado y seguro para mostrar la lista exacta en el diálogo de confirmación.
   */
  fun buildSafeBatchPlan(
    candidates: List<AutostartAppFinding>,
    ownPackage: String,
    maxBatchSize: Int = MAX_SAFE_BATCH_SIZE,
  ): SafeBatchRestrictionPlan {
    if (candidates.isEmpty()) return SafeBatchRestrictionPlan()
    val effectiveCap = maxBatchSize.coerceIn(1, MAX_SAFE_BATCH_SIZE)
    val seen = LinkedHashSet<String>()
    val eligible = mutableListOf<AutostartAppFinding>()
    var excludedProtected = 0

    for (item in candidates) {
      val cleanPkg = item.packageName.trim()
      if (cleanPkg.isEmpty()) {
        excludedProtected++
        continue
      }
      if (!seen.add(cleanPkg)) continue
      val safeSyntax = PrivilegeCommandPolicy.isValidPackageSyntax(cleanPkg)
      val safeCatalog = UadSafetyCatalog.isPackageSafeToTrim(cleanPkg, ownPackage)
      if (!item.isSafeToControl || !safeSyntax || !safeCatalog) {
        excludedProtected++
        continue
      }
      eligible.add(item.copy(packageName = cleanPkg))
    }

    val sorted = eligible.sortedWith(compareByDescending<AutostartAppFinding> { it.riskScore }.thenBy { it.appLabel })
    val approved = sorted.take(effectiveCap)
    val truncated = (sorted.size - approved.size).coerceAtLeast(0)
    return SafeBatchRestrictionPlan(
      approvedTargets = approved,
      excludedProtectedCount = excludedProtected,
      truncatedByCapCount = truncated,
    )
  }

  /**
   * Ejecuta el plan de forma secuencial, revalidando cada paquete en frontera Zero-Trust y deteniendo
   * limpiamente el lote si se pierde el acceso privilegiado o el usuario cancela.
   */
  suspend fun executeSafeBatch(
    plan: SafeBatchRestrictionPlan,
    ownPackage: String,
    restrictAction: suspend (String) -> Pair<Boolean, String>,
  ): BatchRestrictionOutcome {
    val sanitizedTargets =
      plan.approvedTargets
        .distinctBy { it.packageName.trim() }
        .take(MAX_SAFE_BATCH_SIZE)
    if (sanitizedTargets.isEmpty()) {
      return BatchRestrictionOutcome(0, emptyList(), emptyMap())
    }

    val succeeded = mutableListOf<String>()
    val failed = LinkedHashMap<String, String>()
    var consecutivePrivilegeErrors = 0
    var abortedReason: String? = null

    for (target in sanitizedTargets) {
      currentCoroutineContext().ensureActive()
      val pkg = target.packageName.trim()
      if (!PrivilegeCommandPolicy.isValidPackageSyntax(pkg) || !UadSafetyCatalog.isPackageSafeToTrim(pkg, ownPackage)) {
        failed[pkg] = "Paquete protegido bloqueado por seguridad."
        continue
      }
      val (ok, detail) =
        try {
          restrictAction(pkg)
        } catch (ce: CancellationException) {
          throw ce
        } catch (err: Exception) {
          false to (err.message?.take(80) ?: "Error inesperado durante la restricción.")
        }

      if (ok) {
        succeeded.add(pkg)
        consecutivePrivilegeErrors = 0
      } else {
        val cleanDetail = detail.ifBlank { "No se pudo aplicar la restricción." }
        failed[pkg] = cleanDetail
        if (isPrivilegeLossSignal(cleanDetail)) {
          consecutivePrivilegeErrors++
          if (consecutivePrivilegeErrors >= MAX_CONSECUTIVE_PRIVILEGE_FAILURES || isImmediateAbortSignal(cleanDetail)) {
            abortedReason = cleanDetail
            break
          }
        }
      }
    }

    return BatchRestrictionOutcome(
      requestedCount = sanitizedTargets.size,
      succeededPackages = succeeded,
      failedPackages = failed,
      abortedReason = abortedReason,
    )
  }

  private fun isPrivilegeLossSignal(detail: String): Boolean {
    val lower = detail.lowercase()
    return lower.contains("no está disponible") ||
      lower.contains("shizuku") ||
      lower.contains("permiso") ||
      lower.contains("revocado") ||
      lower.contains("binder") ||
      lower.contains("modo avanzado")
  }

  private fun isImmediateAbortSignal(detail: String): Boolean {
    val lower = detail.lowercase()
    return lower.contains("revocado") ||
      lower.contains("binder") ||
      lower.contains("activa el modo avanzado")
  }
}
