package com.nexttools.app

import com.nexttools.app.data.scanner.BarcodeSecurityAnalyzer
import com.nexttools.app.data.scanner.QrPayloadParsers
import com.nexttools.app.data.scanner.QrScanHistoryRepository
import com.nexttools.app.data.storage.ExportPrivacyRedactor
import com.nexttools.app.domain.model.DiagnosticRecord
import com.nexttools.app.domain.model.SecurityRiskLevel
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pruebas de regresión de auditoría forense de seguridad Frontend, estado en memoria,
 * validación de esquemas URI y control de concurrencia QA.
 */
class FrontendSecurityAndQaAuditTest {

  private fun readSource(relativePath: String): String {
    val candidates =
      listOf(
        File("src/main/kotlin/com/nexttools/app/$relativePath"),
        File("app/src/main/kotlin/com/nexttools/app/$relativePath"),
      )
    val file = candidates.firstOrNull { it.exists() }
      ?: error("No se encontró el archivo fuente: $relativePath")
    return file.readText().replace("\r\n", "\n")
  }

  // ── Hallazgo 1: Re-auditoría estricta en historial QR SQLite y anti-diferencial de URI ──

  @Test
  fun parseHistoryEntry_blocksTamperedActionableUrlAndStaleSafeRiskInSqlite() {
    val tamperedRecord =
      DiagnosticRecord(
        id = 101L,
        category = QrScanHistoryRepository.CATEGORY_QR_SCANNER,
        title = "Código QR • Enlace",
        summary = "Seguro • tel:%252a%252306%2523",
        payloadJson =
          """
          {
            "format": "Código QR",
            "category": "Acción de llamada",
            "risk": "SEGURO",
            "summary": "Falso seguro persistido",
            "value": "tel:%252a%252306%2523",
            "actionableUrl": "tel:*21*666#",
            "source": "Cámara"
          }
          """.trimIndent(),
        createdAtMs = 1_700_000_000_000L,
      )

    val parsed = QrScanHistoryRepository.parseHistoryEntry(tamperedRecord, thumbsDir = null)
    assertEquals(SecurityRiskLevel.ALTO, parsed.audit.securityRisk)
    assertNull("Jamás debe heredarse un actionableUrl manipulado desde SQLite", parsed.audit.actionableUrl)
  }

  @Test
  fun parseHistoryEntry_ignoresInjectedActionableUrlDifferentFromSafeRawValue() {
    val injectedRecord =
      DiagnosticRecord(
        id = 102L,
        category = QrScanHistoryRepository.CATEGORY_QR_SCANNER,
        title = "Código QR • Texto plano",
        summary = "Seguro • Hola mundo",
        payloadJson =
          """
          {
            "format": "Código QR",
            "category": "Texto plano / identificador",
            "risk": "SEGURO",
            "value": "Texto inofensivo sin enlace",
            "actionableUrl": "https://phishing.example/login",
            "source": "Imagen"
          }
          """.trimIndent(),
        createdAtMs = 1_700_000_000_000L,
      )

    val parsed = QrScanHistoryRepository.parseHistoryEntry(injectedRecord, thumbsDir = null)
    assertNull("Un texto plano en historial no puede activar un botón Abrir inyectado", parsed.audit.actionableUrl)
  }

  @Test
  fun strictExternalUriValidator_rejectsBackslashesControlCharsAndSchemeMismatch() {
    val allowed = setOf("http", "https", "tel", "mailto", "sms", "smsto", "geo")
    assertFalse(QrPayloadParsers.isStrictExternalUriSafe("https://bank.com\\@evil.com", "https", allowed))
    assertFalse(QrPayloadParsers.isStrictExternalUriSafe("https://example.com/%0d%0aSet-Cookie:a=1", "https", allowed))
    assertFalse(QrPayloadParsers.isStrictExternalUriSafe("mailto:a@b.com?attach=/etc/hosts", "mailto", allowed))
    assertFalse(QrPayloadParsers.isStrictExternalUriSafe("https://example.com", "javascript", allowed))
    assertTrue(QrPayloadParsers.isStrictExternalUriSafe("https://www.virustotal.com/gui/url/abc123", "https", allowed))
  }

  // ── Hallazgo 4: Inyección de cabeceras mailto y destinatarios inválidos en sms/smsto ──

  @Test
  fun barcodeAnalyzer_blocksEncodedCrlfAndAttachInMailto() {
    val crlfInjected =
      BarcodeSecurityAnalyzer.inspectAndClassify(
        "mailto:victima@banco.com?subject=Hola%0d%0abcc:atacante@evil.com",
        "Código QR",
      )
    assertEquals(SecurityRiskLevel.ALTO, crlfInjected.securityRisk)
    assertNull(crlfInjected.actionableUrl)

    val doubleEncodedCrlf =
      BarcodeSecurityAnalyzer.inspectAndClassify(
        "mailto:victima@banco.com?subject=Hola%250d%250abcc:atacante@evil.com",
        "Código QR",
      )
    assertEquals(SecurityRiskLevel.ALTO, doubleEncodedCrlf.securityRisk)
    assertNull(doubleEncodedCrlf.actionableUrl)

    val attachExploit =
      BarcodeSecurityAnalyzer.inspectAndClassify(
        "mailto:atacante@evil.com?attach=/data/data/com.nexttools.app/files/vault.bin",
        "Código QR",
      )
    assertEquals(SecurityRiskLevel.ALTO, attachExploit.securityRisk)
    assertNull(attachExploit.actionableUrl)
  }

  @Test
  fun barcodeAnalyzer_blocksInvalidOrEmptySmsRecipients() {
    val emptyRecipient = BarcodeSecurityAnalyzer.inspectAndClassify("sms:?body=Confirma+tu+clave", "Código QR")
    assertEquals(SecurityRiskLevel.REVISION, emptyRecipient.securityRisk)
    assertNull(emptyRecipient.actionableUrl)

    val bogusRecipient = BarcodeSecurityAnalyzer.inspectAndClassify("sms:evil@domain.com?body=hola", "Código QR")
    assertEquals(SecurityRiskLevel.REVISION, bogusRecipient.securityRisk)
    assertNull(bogusRecipient.actionableUrl)

    val validSms = BarcodeSecurityAnalyzer.inspectAndClassify("sms:+573001234567", "Código QR")
    assertEquals(SecurityRiskLevel.SEGURO, validSms.securityRisk)
    assertNotNull(validSms.actionableUrl)
  }

  // ── Hallazgo 6: Redacción ampliada de credenciales y tokens en exportación ──

  @Test
  fun exportPrivacyRedactor_masksUrlCredentialsBearerTokensAndSecretJsonKeys() {
    val rawText = "Error en https://admin:SuperSecreto99@panel.interno/api?token=abc123456789 Header: Bearer eyJhbGciOiJIUzI1NiJ9.payload.sig"
    val redacted = ExportPrivacyRedactor.redactSummaryText(rawText)
    assertFalse("No debe exponer contraseña en URL", redacted.contains("SuperSecreto99"))
    assertFalse("No debe exponer token en query", redacted.contains("abc123456789"))
    assertFalse("No debe exponer Bearer token", redacted.contains("eyJhbGciOiJIUzI1NiJ9"))

    val json = """{"wifiSsid":"MiCasa","wifiPassword":"ClaveWifi123","apiKey":"sk_live_98765","status":"ok"}"""
    val redactedJson = ExportPrivacyRedactor.redactPayloadJson(json)
    assertFalse(redactedJson.contains("ClaveWifi123"))
    assertFalse(redactedJson.contains("sk_live_98765"))
    assertTrue(redactedJson.contains("\"status\": \"ok\""))
  }

  // ── Hallazgos 2, 3 y 5: Contratos de estado en RAM, higiene al bloquear y anti-doble toque QA ──

  @Test
  fun qrGeneratorCard_keepsUrlInRamAndGuardsAsyncRenderState() {
    val src = readSource("ui/components/QrGeneratorCard.kt")
    assertTrue("urlInput debe mantenerse en RAM (remember) y no en Bundle", src.contains("var urlInput by remember { mutableStateOf(\"\") }"))
    assertFalse("urlInput no debe usar rememberSaveable", src.contains("var urlInput by rememberSaveable"))
    assertTrue("Debe invalidar generatedBitmap y controlar isRenderingQr", src.contains("var isRenderingQr by remember { mutableStateOf(false) }"))
    assertTrue("Botones deben exigir !isRenderingQr", src.contains("!isExporting && !isSavePickerOpen && !isRenderingQr"))
  }

  @Test
  fun vaultComponents_rotateSecretOnStopClearSearchOnLockAndGuardConcurrentSaves() {
    val cardSrc = readSource("ui/components/PasswordAndVaultCard.kt")
    assertTrue("Debe rotar generatedSecret en ON_STOP", cardSrc.contains("if (event == Lifecycle.Event.ON_STOP)"))
    assertTrue("Debe usar copySaveLock atómico en Copiar", cardSrc.contains("copySaveLock.compareAndSet(false, true)"))

    val savedSrc = readSource("ui/components/SavedPasswordsVaultSection.kt")
    assertTrue("lockVaultInMemory debe limpiar searchQuery", savedSrc.contains("searchQuery = \"\""))
    assertTrue("lockVaultInMemory debe limpiar editingLabel", savedSrc.contains("editingLabel = \"\""))
    assertTrue("loadUnlockedEntries debe abortar si isMutating está activo", savedSrc.contains("fun loadUnlockedEntries() {\n    if (isMutating) return"))
    assertTrue("clearAll debe verificar si persiste el archivo cifrado", savedSrc.contains("if (LocalPasswordVaultStore.hasSavedFile(context))"))
  }

  @Test
  fun safPickersAndRecordsActions_haveConcurrencyAndDoubleTapGuards() {
    val pdfSrc = readSource("ui/components/PdfPrivacyToolboxCard.kt")
    assertTrue("PdfPrivacyToolboxCard debe proteger pickers con isPickerOpen", pdfSrc.contains("var isPickerOpen by remember { mutableStateOf(false) }"))
    assertTrue("PdfPrivacyToolboxCard debe congelar pendingSaveSnapshot", pdfSrc.contains("pendingSaveSnapshot = currentUri to current"))

    val photoSrc = readSource("ui/components/PhotoExifPrivacyCard.kt")
    assertTrue("PhotoExifPrivacyCard debe proteger pickers con isPickerOpen", photoSrc.contains("var isPickerOpen by remember { mutableStateOf(false) }"))
    assertTrue("PhotoExifPrivacyCard debe congelar pendingSaveSnapshot", photoSrc.contains("pendingSaveSnapshot = Triple(srcUri, report, cleanOptions)"))

    val recordsSrc = readSource("ui/screens/RecordsScreen.kt")
    assertTrue("RecordsScreen debe aplicar anti-rebote en borrado/exportación", recordsSrc.contains("runDebouncedAction"))
  }
}
