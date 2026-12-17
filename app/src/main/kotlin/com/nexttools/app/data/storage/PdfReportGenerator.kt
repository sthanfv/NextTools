package com.nexttools.app.data.storage

import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.nexttools.app.BuildConfig
import com.nexttools.app.domain.insights.HumanInsightsEngine
import com.nexttools.app.domain.model.DiagnosticRecord
import com.nexttools.app.domain.model.HardwareSnapshot
import com.nexttools.app.domain.model.NetworkDiagnosticResult
import com.nexttools.app.domain.model.NetworkSnapshot
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Generador nativo de reportes técnicos en formato PDF (A4) basado en `android.graphics.pdf.PdfDocument`.
 *
 * Incluye ajuste automático de líneas por ancho útil y paginación multipágina sin dependencias
 * externas, escribiendo directamente en el `OutputStream` autorizado por Storage Access Framework.
 */
object PdfReportGenerator {

  private const val PAGE_WIDTH = 595 // A4 en puntos (72 dpi)
  private const val PAGE_HEIGHT = 842
  private const val MARGIN_X = 40f
  private const val CONTENT_WIDTH = PAGE_WIDTH - (MARGIN_X * 2f)
  private const val FOOTER_LIMIT_Y = PAGE_HEIGHT - 60f
  private const val MAX_PDF_RECORDS = 25

  private class PdfCursor(
    private val pdf: PdfDocument,
    private val mutedPaint: Paint,
    private val dividerPaint: Paint,
  ) {
    private var pageNumber = 0
    private var currentPage: PdfDocument.Page? = null
    var y: Float = 48f
      private set

    init {
      startNextPage()
    }

    fun startNextPage() {
      finishCurrentPageIfOpen()
      pageNumber += 1
      val info = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
      currentPage = pdf.startPage(info)
      y = 48f
    }

    fun drawHeader(title: String, subtitle: String, titlePaint: Paint) {
      drawWrappedText(title, titlePaint, lineHeight = 22f)
      drawWrappedText(subtitle, mutedPaint, lineHeight = 15f)
      val canvas = currentPage?.canvas ?: return
      canvas.drawLine(MARGIN_X, y, PAGE_WIDTH - MARGIN_X, y, dividerPaint)
      y += 20f
    }

    fun drawSection(title: String, sectionPaint: Paint) {
      ensureSpace(34f)
      drawWrappedText(title, sectionPaint, lineHeight = 18f)
    }

    fun drawWrappedText(text: String, paint: Paint, lineHeight: Float = 15f) {
      val clean = text.replace('\n', ' ').trim()
      if (clean.isEmpty()) return
      var cursorIdx = 0
      while (cursorIdx < clean.length) {
        ensureSpace(lineHeight)
        val count = paint.breakText(clean, cursorIdx, clean.length, true, CONTENT_WIDTH, null).coerceAtLeast(1)
        var endIdx = cursorIdx + count
        if (endIdx < clean.length) {
          val lastSpace = clean.lastIndexOf(' ', endIdx - 1)
          if (lastSpace > cursorIdx + 8) endIdx = lastSpace + 1
        }
        val slice = clean.substring(cursorIdx, endIdx).trimEnd()
        currentPage?.canvas?.drawText(slice, MARGIN_X, y, paint)
        y += lineHeight
        cursorIdx = endIdx
      }
    }

    fun addGap(delta: Float) {
      y += delta
    }

    fun finishAll() {
      finishCurrentPageIfOpen()
    }

    private fun ensureSpace(requiredHeight: Float) {
      if (y + requiredHeight > FOOTER_LIMIT_Y) {
        startNextPage()
      }
    }

    private fun finishCurrentPageIfOpen() {
      val page = currentPage ?: return
      val canvas = page.canvas
      canvas.drawLine(MARGIN_X, PAGE_HEIGHT - 42f, PAGE_WIDTH - MARGIN_X, PAGE_HEIGHT - 42f, dividerPaint)
      canvas.drawText(
        "NextTools • Generado 100 % offline en tu dispositivo • Página $pageNumber",
        MARGIN_X,
        PAGE_HEIGHT - 26f,
        mutedPaint,
      )
      pdf.finishPage(page)
      currentPage = null
    }
  }

  fun writeTechnicalReportPdf(
    outputStream: OutputStream,
    hardware: HardwareSnapshot,
    network: NetworkSnapshot,
    lastNetworkDiagnostic: NetworkDiagnosticResult?,
    recentRecords: List<DiagnosticRecord>,
    redactSensitiveData: Boolean = false,
  ) {
    val pdf = PdfDocument()
    try {
      val titlePaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
          color = Color.parseColor("#0F172A")
          textSize = 18f
          typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
      val sectionPaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
          color = Color.parseColor("#0284C7")
          textSize = 13f
          typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
      val bodyPaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
          color = Color.parseColor("#1E293B")
          textSize = 10.5f
          typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
      val mutedPaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
          color = Color.parseColor("#64748B")
          textSize = 9.5f
          typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
      val dividerPaint =
        Paint().apply {
          color = Color.parseColor("#CBD5E1")
          strokeWidth = 1f
        }

      val cursor = PdfCursor(pdf, mutedPaint, dividerPaint)
      val dateStr = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date())
      val summary = HumanInsightsEngine.evaluateDevice(hardware)

      val privacyNote = if (redactSensitiveData) " • Datos privados ocultados" else ""
      cursor.drawHeader(
        title = "NextTools v${BuildConfig.VERSION_NAME} • Reporte Técnico",
        subtitle = "Generado localmente el $dateStr • Puntaje de salud: ${summary.score}/100$privacyNote",
        titlePaint = titlePaint,
      )

      cursor.drawSection("1. Identidad del Equipo y Hardware", sectionPaint)
      val deviceName =
        hardware.commercialName.ifBlank { "${hardware.deviceManufacturer} ${hardware.deviceModel}".trim() }
      cursor.drawWrappedText("Equipo: $deviceName (Modelo: ${hardware.deviceModel})", bodyPaint)
      cursor.drawWrappedText(
        "Sistema: Android ${hardware.androidVersion} (API ${hardware.sdkInt}) • Parche: ${hardware.securityPatch}",
        bodyPaint,
      )
      cursor.drawWrappedText(
        "Procesador: ${hardware.socHardware} • ${hardware.totalCores} núcleos (${hardware.governor})",
        bodyPaint,
      )
      cursor.drawWrappedText(
        String.format(
          Locale.getDefault(),
          "Memoria RAM: %d MB usados / %d MB totales (%.0f%%) • Espacio libre: %.1f GB",
          hardware.usedRamMb,
          hardware.totalRamMb,
          hardware.ramUsagePercent,
          hardware.internalFreeBytes.toDouble() / (1024.0 * 1024.0 * 1024.0),
        ),
        bodyPaint,
      )
      cursor.addGap(10f)

      cursor.drawSection("2. Salud Profunda de Batería y Energía", sectionPaint)
      cursor.drawWrappedText(
        String.format(
          Locale.getDefault(),
          "Nivel: %d%% (%s) • Temperatura: %.1f °C • Salud: %s",
          hardware.batteryPercent,
          hardware.batteryChargeSource,
          hardware.batteryTempCelsius,
          hardware.batteryHealth,
        ),
        bodyPaint,
      )
      cursor.drawWrappedText(
        String.format(
          Locale.getDefault(),
          "Eléctrico: %d mV • %d mA • Potencia real: %.1f W",
          hardware.batteryVoltageMv,
          hardware.batteryCurrentMa,
          hardware.batteryPowerWatts,
        ),
        bodyPaint,
      )
      val capacityLine =
        buildString {
          if (hardware.batteryEstimatedFullMah > 0) {
            append("Capacidad estimada: ~${hardware.batteryEstimatedFullMah} mAh")
          } else {
            append("Capacidad estimada: No reportada por el controlador")
          }
          if (hardware.batteryCycleCount != null) append(" • Ciclos: ${hardware.batteryCycleCount}")
          if (hardware.batteryEtaLabel.isNotBlank()) append(" • ${hardware.batteryEtaLabel}")
        }
      cursor.drawWrappedText(capacityLine, bodyPaint)
      cursor.addGap(10f)

      cursor.drawSection("3. Conectividad y Diagnóstico de Red", sectionPaint)
      val netDetail =
        if (network.wifiFrequencyMhz > 0) {
          "Wi-Fi ${network.wifiStandard} • ${network.wifiRssiDbm} dBm • " +
            "${network.wifiLinkSpeedMbps} Mbps • Canal ${network.wifiChannel}"
        } else {
          "${network.transportType} • ${network.mobileGeneration.ifBlank { "Inactivo" }}"
        }
      cursor.drawWrappedText(
        "Estado: ${if (network.isConnected) "Conectado" else "Sin conexión"} ($netDetail)",
        bodyPaint,
      )
      val localIpLabel =
        if (redactSensitiveData) ExportPrivacyRedactor.REDACTED_PLACEHOLDER else network.localIpv4
      val gatewayLabel =
        if (redactSensitiveData) ExportPrivacyRedactor.REDACTED_PLACEHOLDER else network.gatewayIp.ifBlank { "N/A" }
      val dnsLabel =
        if (redactSensitiveData) ExportPrivacyRedactor.REDACTED_PLACEHOLDER else network.dnsServers.ifBlank { "N/A" }
      cursor.drawWrappedText(
        "IP Local: $localIpLabel • Gateway: $gatewayLabel • DNS: $dnsLabel",
        bodyPaint,
      )
      if (lastNetworkDiagnostic != null) {
        val targetHostLabel =
          if (redactSensitiveData) {
            ExportPrivacyRedactor.redactSummaryText(lastNetworkDiagnostic.targetHost)
          } else {
            lastNetworkDiagnostic.targetHost
          }
        val diagSummary =
          buildString {
            append("Última prueba (${lastNetworkDiagnostic.toolName} → $targetHostLabel): ")
            if (lastNetworkDiagnostic.downloadSpeedMbps != null) {
              append(String.format(Locale.getDefault(), "%.1f Mbps", lastNetworkDiagnostic.downloadSpeedMbps))
            } else {
              append("${lastNetworkDiagnostic.averageLatencyMs} ms")
              if (lastNetworkDiagnostic.jitterMs > 0L) append(" • Jitter ${lastNetworkDiagnostic.jitterMs} ms")
              if (lastNetworkDiagnostic.tlsCertDaysRemaining != null) {
                append(" • TLS ${lastNetworkDiagnostic.tlsCertDaysRemaining} días")
              }
            }
          }
        cursor.drawWrappedText(diagSummary, bodyPaint)
      }
      cursor.addGap(10f)

      cursor.drawSection("4. Bitácora Reciente del Dispositivo (${recentRecords.size} registros)", sectionPaint)
      val recDateFmt = SimpleDateFormat("dd/MM HH:mm", Locale.getDefault())
      if (recentRecords.isEmpty()) {
        cursor.drawWrappedText("Sin registros previos guardados en la bitácora local.", mutedPaint)
      } else {
        recentRecords.take(MAX_PDF_RECORDS).forEach { rec ->
          val cleanSummary =
            if (redactSensitiveData) ExportPrivacyRedactor.redactSummaryText(rec.summary) else rec.summary
          val line = "[${rec.category}] ${recDateFmt.format(Date(rec.createdAtMs))} — $cleanSummary"
          cursor.drawWrappedText(line, bodyPaint)
        }
      }

      cursor.finishAll()
      pdf.writeTo(outputStream)
      outputStream.flush()
    } finally {
      pdf.close()
    }
  }
}
