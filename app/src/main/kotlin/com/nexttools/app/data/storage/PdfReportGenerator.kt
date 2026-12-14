package com.nexttools.app.data.storage

import android.graphics.Canvas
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
 * Generador nativo de reportes técnicos en formato PDF (A4) basado en android.graphics.pdf.PdfDocument.
 *
 * Cero dependencias externas y máxima seguridad: escribe directamente en el OutputStream otorgado
 * por el usuario mediante Storage Access Framework (SAF) sin permisos amplios de almacenamiento.
 */
object PdfReportGenerator {

  private const val PAGE_WIDTH = 595 // A4 en puntos (72 dpi)
  private const val PAGE_HEIGHT = 842
  private const val MARGIN_X = 40f

  fun writeTechnicalReportPdf(
    outputStream: OutputStream,
    hardware: HardwareSnapshot,
    network: NetworkSnapshot,
    lastNetworkDiagnostic: NetworkDiagnosticResult?,
    recentRecords: List<DiagnosticRecord>,
  ) {
    val pdf = PdfDocument()
    try {
      val pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, 1).create()
      val page = pdf.startPage(pageInfo)
      val canvas = page.canvas

      val titlePaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
          color = Color.parseColor("#0F172A")
          textSize = 20f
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

      var y = 48f
      val dateStr = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date())
      val summary = HumanInsightsEngine.evaluateDevice(hardware)

      // Cabecera
      canvas.drawText("NextTools v${BuildConfig.VERSION_NAME} • Reporte Técnico", MARGIN_X, y, titlePaint)
      y += 18f
      canvas.drawText(
        "Generado localmente el $dateStr • Puntaje de salud: ${summary.score}/100",
        MARGIN_X,
        y,
        mutedPaint,
      )
      y += 14f
      canvas.drawLine(MARGIN_X, y, PAGE_WIDTH - MARGIN_X, y, dividerPaint)
      y += 22f

      // Sección 1: Equipo y Hardware
      y = drawSectionHeader(canvas, "1. Identidad del Equipo y Hardware", y, sectionPaint)
      val deviceName =
        hardware.commercialName.ifBlank { "${hardware.deviceManufacturer} ${hardware.deviceModel}".trim() }
      y = drawLineText(canvas, "Equipo: $deviceName (Modelo: ${hardware.deviceModel})", y, bodyPaint)
      y =
        drawLineText(
          canvas,
          "Sistema: Android ${hardware.androidVersion} (API ${hardware.sdkInt}) • Parche: ${hardware.securityPatch}",
          y,
          bodyPaint,
        )
      y =
        drawLineText(
          canvas,
          "Procesador: ${hardware.socHardware} • ${hardware.totalCores} núcleos (${hardware.governor})",
          y,
          bodyPaint,
        )
      y =
        drawLineText(
          canvas,
          String.format(
            Locale.getDefault(),
            "Memoria RAM: %d MB usados / %d MB totales (%.0f%%) • Espacio libre: %.1f GB",
            hardware.usedRamMb,
            hardware.totalRamMb,
            hardware.ramUsagePercent,
            hardware.internalFreeBytes.toDouble() / (1024.0 * 1024.0 * 1024.0),
          ),
          y,
          bodyPaint,
        )
      y += 12f

      // Sección 2: Salud de Batería
      y = drawSectionHeader(canvas, "2. Salud Profunda de Batería y Energía", y, sectionPaint)
      y =
        drawLineText(
          canvas,
          String.format(
            Locale.getDefault(),
            "Nivel: %d%% (%s) • Temperatura: %.1f °C • Salud: %s",
            hardware.batteryPercent,
            hardware.batteryChargeSource,
            hardware.batteryTempCelsius,
            hardware.batteryHealth,
          ),
          y,
          bodyPaint,
        )
      y =
        drawLineText(
          canvas,
          String.format(
            Locale.getDefault(),
            "Eléctrico: %d mV • %d mA • Potencia real: %.1f W",
            hardware.batteryVoltageMv,
            hardware.batteryCurrentMa,
            hardware.batteryPowerWatts,
          ),
          y,
          bodyPaint,
        )
      val capacityLine =
        buildString {
          if (hardware.batteryEstimatedFullMah > 0) {
            append("Capacidad estimada: ~${hardware.batteryEstimatedFullMah} mAh")
          } else {
            append("Capacidad estimada: No reportada por el controlador")
          }
          if (hardware.batteryCycleCount != null) {
            append(" • Ciclos: ${hardware.batteryCycleCount}")
          }
          if (hardware.batteryEtaLabel.isNotBlank()) {
            append(" • ${hardware.batteryEtaLabel}")
          }
        }
      y = drawLineText(canvas, capacityLine, y, bodyPaint)
      y += 12f

      // Sección 3: Conectividad y Red
      y = drawSectionHeader(canvas, "3. Conectividad y Diagnóstico de Red", y, sectionPaint)
      val netDetail =
        if (network.wifiFrequencyMhz > 0) {
          "Wi-Fi ${network.wifiStandard} • ${network.wifiRssiDbm} dBm • ${network.wifiLinkSpeedMbps} Mbps • Canal ${network.wifiChannel}"
        } else {
          "${network.transportType} • ${network.mobileGeneration.ifBlank { "Inactivo" }}"
        }
      y = drawLineText(canvas, "Estado: ${if (network.isConnected) "Conectado" else "Sin conexión"} ($netDetail)", y, bodyPaint)
      y =
        drawLineText(
          canvas,
          "IP Local: ${network.localIpv4} • Gateway: ${network.gatewayIp.ifBlank { "N/A" }} • DNS: ${network.dnsServers.ifBlank { "N/A" }}",
          y,
          bodyPaint,
        )
      if (lastNetworkDiagnostic != null) {
        val diagSummary =
          buildString {
            append("Última prueba (${lastNetworkDiagnostic.toolName} → ${lastNetworkDiagnostic.targetHost}): ")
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
        y = drawLineText(canvas, diagSummary, y, bodyPaint)
      }
      y += 12f

      // Sección 4: Últimos Registros y Chequeos del Historial
      y = drawSectionHeader(canvas, "4. Bitácora Reciente del Dispositivo (${recentRecords.size} registros)", y, sectionPaint)
      val recDateFmt = SimpleDateFormat("dd/MM HH:mm", Locale.getDefault())
      if (recentRecords.isEmpty()) {
        y = drawLineText(canvas, "Sin registros previos guardados en la bitácora local.", y, mutedPaint)
      } else {
        recentRecords.take(8).forEach { rec ->
          if (y < PAGE_HEIGHT - 60f) {
            val line =
              "[${rec.category}] ${recDateFmt.format(Date(rec.createdAtMs))} — ${rec.summary}"
            y = drawLineText(canvas, line.take(96), y, bodyPaint)
          }
        }
      }

      // Pie de página
      canvas.drawLine(MARGIN_X, PAGE_HEIGHT - 42f, PAGE_WIDTH - MARGIN_X, PAGE_HEIGHT - 42f, dividerPaint)
      canvas.drawText(
        "Privacidad por Diseño: este documento fue generado 100% offline en tu dispositivo con NextTools.",
        MARGIN_X,
        PAGE_HEIGHT - 26f,
        mutedPaint,
      )

      pdf.finishPage(page)
      pdf.writeTo(outputStream)
      outputStream.flush()
    } finally {
      pdf.close()
    }
  }

  private fun drawSectionHeader(canvas: Canvas, title: String, startY: Float, paint: Paint): Float {
    canvas.drawText(title, MARGIN_X, startY, paint)
    return startY + 18f
  }

  private fun drawLineText(canvas: Canvas, text: String, startY: Float, paint: Paint): Float {
    canvas.drawText(text, MARGIN_X, startY, paint)
    return startY + 15f
  }
}
