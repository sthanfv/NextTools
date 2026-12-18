package com.nexttools.app.data.privilege

import com.nexttools.app.domain.model.RootDeepTelemetryReport
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Implementación segura para la compilación estándar de Google Play (Nivel 1 + Nivel 2 Shizuku):
 * mantiene paridad exacta de API con la edición Power sin contener ninguna referencia a binarios
 * privilegiados ni lecturas directas de kernel.
 */
class RootDeepTelemetryReader {

  private val _report =
    MutableStateFlow(
      RootDeepTelemetryReport(
        isPowerBuild = false,
        rootGranted = false,
        statusMessage = "Edición estándar Google Play: telemetría física de kernel deshabilitada.",
      ),
    )
  val report: StateFlow<RootDeepTelemetryReport> = _report.asStateFlow()

  suspend fun readDeepTelemetry(): RootDeepTelemetryReport = _report.value
}
