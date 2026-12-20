package com.nexttools.app.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.nexttools.app.data.scanner.QrBarcodeAuditResult
import com.nexttools.app.domain.model.SecurityRiskLevel

/**
 * Fila Bento compacta con el formato detectado y el veredicto anti-phishing local del escáner QR.
 */
@Composable
internal fun QrScannerBentoSummaryRow(current: QrBarcodeAuditResult?) {
  EqualHeightBentoRow {
    BentoGlassTile(
      label = "Formato",
      mainValue = current?.formatLabel ?: "Listo",
      humanNote = current?.semanticCategory ?: "QR y barras de productos",
      modifier = Modifier.weight(1f),
    )
    BentoGlassTile(
      label = "Auditoría Local",
      mainValue =
        when (current?.securityRisk) {
          SecurityRiskLevel.SEGURO -> "Seguro"
          SecurityRiskLevel.REVISION -> "Precaución"
          SecurityRiskLevel.ALTO -> "Riesgo Alto"
          null -> "Anti-Phishing"
        },
      humanNote =
        if (current == null) "Enlaces falsos y VirusTotal"
        else "${current.securityWarnings.size} advertencias",
      modifier = Modifier.weight(1f),
    )
  }
}
