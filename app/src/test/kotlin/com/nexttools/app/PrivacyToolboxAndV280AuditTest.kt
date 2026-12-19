package com.nexttools.app

import com.nexttools.app.data.security.PasswordAndVaultCryptoEngine
import com.nexttools.app.data.security.PasswordGeneratorConfig
import com.nexttools.app.data.security.PasswordGeneratorMode
import com.nexttools.app.data.sensors.SensorsRepository
import com.nexttools.app.data.storage.PdfPrivacyToolboxEngine
import com.nexttools.app.ui.NextToolsViewModel
import com.nexttools.app.ui.screens.estimateStorageStandardLabel
import com.nexttools.app.ui.screens.formatBluetoothCapabilitiesLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.charset.StandardCharsets

/**
 * Suite JVM determinista para validar las funciones y blindajes de NextTools v2.8.0:
 * - Caja PDF local (auditoría de /Info + XMP y limpieza lossless preservando offsets xref).
 * - Generador criptográfico estilo Proton Pass (contraseña, frase memorable, PIN) y AES-256-GCM.
 * - Persistencia del cortafuegos tras actualización/reinicio y pulidos de sensores/UFS/Bluetooth.
 */
class PrivacyToolboxAndV280AuditTest {

  @Test
  fun pdfPrivacyEngineExtraeYLimpiaMetadatosPreservandoLongitudXref() {
    val samplePdf =
      """
      %PDF-1.7
      1 0 obj << /Type /Catalog /Pages 2 0 R >> endobj
      3 0 obj << /Title (Contrato Privado) /Author (Juan Perez) /Creator (LibreOffice 7.6) /Producer (Skia PDF) /CreationDate (D:20261219101500Z) >> endobj
      4 0 obj << /Type /Metadata /Subtype /XML >> stream
      <x:xmpmeta xmlns:x="adobe:ns:meta/"><rdf:RDF><dc:creator>Juan Perez</dc:creator></rdf:RDF></x:xmpmeta>
      endstream endobj
      %%EOF
      """.trimIndent().toByteArray(StandardCharsets.ISO_8859_1)

    val before = PdfPrivacyToolboxEngine.inspectBytes(samplePdf, "contrato.pdf")
    assertTrue("Debe reconocer el encabezado PDF", before.isValidPdf)
    assertEquals("PDF 1.7", before.pdfVersion)
    assertEquals("Contrato Privado", before.title)
    assertEquals("Juan Perez", before.author)
    assertEquals("LibreOffice 7.6", before.creator)
    assertEquals("Skia PDF", before.producer)
    assertEquals("2026-12-19 10:15", before.creationDate)
    assertTrue("Debe detectar bloque XMP", before.hasXmpMetadata)

    val result = PdfPrivacyToolboxEngine.cleanAndVerifyBytes(samplePdf, "contrato.pdf")
    assertTrue("Debe devolver resultado verificado", result != null)
    result!!
    assertEquals("Debe conservar exactamente la longitud en bytes para no romper xref", samplePdf.size, result.cleanedBytes.size)
    assertFalse("Tras limpiar no deben quedar metadatos detectables", result.afterReport.hasAnyMetadata)
    assertTrue("Debe limpiar también el bloque XMP", result.xmpWiped)
    val cleanedText = String(result.cleanedBytes, StandardCharsets.ISO_8859_1)
    assertFalse("El autor no debe quedar recuperable en texto plano/hex", cleanedText.contains("Juan Perez"))
    assertFalse("El software creador no debe quedar recuperable", cleanedText.contains("LibreOffice"))
  }

  @Test
  fun generadorContrasenasEstiloProtonPassCumpleEntropiaYReglas() {
    assertEquals(256, PasswordAndVaultCryptoEngine.PASSPHRASE_WORDLIST.size)
    assertEquals(256, PasswordAndVaultCryptoEngine.PASSPHRASE_WORDLIST.distinct().size)

    val randomCfg = PasswordGeneratorConfig(mode = PasswordGeneratorMode.ALEATORIA, length = 24, avoidAmbiguous = true)
    val pwd = PasswordAndVaultCryptoEngine.generate(randomCfg)
    assertEquals(24, pwd.length)
    assertFalse("No debe contener ambiguos 0/O/l/1/I", pwd.any { it in "0Ol1I" })
    val strength = PasswordAndVaultCryptoEngine.evaluateStrength(pwd, randomCfg)
    assertTrue("24 caracteres complejos deben superar 100 bits", strength.entropyBits >= 100)

    val phraseCfg =
      PasswordGeneratorConfig(
        mode = PasswordGeneratorMode.FRASE_MEMORABLE,
        wordCount = 5,
        passphraseSeparator = "-",
        capitalizeWords = true,
        appendNumberToPassphrase = true,
      )
    val phrase = PasswordAndVaultCryptoEngine.generate(phraseCfg)
    assertEquals(5, phrase.split("-").size)
    assertTrue("La frase debe incluir número", phrase.any { it.isDigit() })

    val pinCfg = PasswordGeneratorConfig(mode = PasswordGeneratorMode.PIN, length = 6)
    val pin = PasswordAndVaultCryptoEngine.generate(pinCfg)
    assertEquals(6, pin.length)
    assertTrue(pin.all { it.isDigit() })
  }

  @Test
  fun cifradoLocalAes256GcmProtegeConfidencialidadEIntegridad() {
    val secretMessage = "Clave Wi-Fi oficina: Norte-2026 • Nota técnica con acentos áéíóú"
    val masterKey = "MiClaveFuerte#2026"

    val enc1 = PasswordAndVaultCryptoEngine.encryptLocalText(secretMessage, masterKey)
    val enc2 = PasswordAndVaultCryptoEngine.encryptLocalText(secretMessage, masterKey)
    assertTrue(enc1.success)
    assertTrue(enc1.outputText.startsWith("NT1:"))
    assertNotEquals("Cada cifrado debe usar salt e IV aleatorios distintos", enc1.outputText, enc2.outputText)

    val decOk = PasswordAndVaultCryptoEngine.decryptLocalText(enc1.outputText, masterKey)
    assertTrue(decOk.success)
    assertEquals(secretMessage, decOk.outputText)

    val decWrongKey = PasswordAndVaultCryptoEngine.decryptLocalText(enc1.outputText, "OtraClaveIncorrecta")
    assertFalse("Clave incorrecta debe fallar la autenticación GCM", decWrongKey.success)

    val lastChar = enc1.outputText.last()
    val tampered = enc1.outputText.dropLast(1) + if (lastChar == 'A') 'B' else 'A'
    val decTampered = PasswordAndVaultCryptoEngine.decryptLocalText(tampered, masterKey)
    assertFalse("Un bloque alterado debe ser rechazado por GCM", decTampered.success)
  }

  @Test
  fun estimadoresUfsBluetoothProximidadYPersistenciaCortafuegosSonCoherentes() {
    assertTrue(estimateStorageStandardLabel(readMbPerSec = 2560f, writeMbPerSec = 500f).contains("UFS 3.1"))
    assertTrue(estimateStorageStandardLabel(readMbPerSec = 3400f, writeMbPerSec = 1100f).contains("UFS 4.0"))
    assertTrue(estimateStorageStandardLabel(readMbPerSec = 260f, writeMbPerSec = 120f).contains("eMMC"))

    assertTrue(formatBluetoothCapabilitiesLabel(true, true, true, true, true).contains("5.2+"))
    assertTrue(formatBluetoothCapabilitiesLabel(true, false, true, true, false).contains("5.0+"))
    assertTrue(formatBluetoothCapabilitiesLabel(true, false, false, false, false).contains("4.x+"))

    assertTrue(SensorsRepository.isLikelyVirtualProximitySensor("Elliptic Labs Virtual Proximity", "Xiaomi"))
    assertFalse(SensorsRepository.isLikelyVirtualProximitySensor("TMD2725 Proximity", "AMS"))

    val manifestFile =
      listOf(File("src/main/AndroidManifest.xml"), File("app/src/main/AndroidManifest.xml")).first { it.exists() }
    val manifest = manifestFile.readText()
    assertTrue("Debe declarar RECEIVE_BOOT_COMPLETED", manifest.contains("RECEIVE_BOOT_COMPLETED"))
    assertTrue("Debe registrar FirewallPersistenceReceiver", manifest.contains("FirewallPersistenceReceiver"))
    assertTrue("Debe escuchar MY_PACKAGE_REPLACED", manifest.contains("ACTION_MY_PACKAGE_REPLACED") || manifest.contains("MY_PACKAGE_REPLACED"))
    assertFalse("No debe registrar LOCKED_BOOT_COMPLETED sin soporte Direct Boot", manifest.contains("LOCKED_BOOT_COMPLETED"))
  }

  @Test
  fun auditoriaForenseSanitizaNombresPdfYValidaIntentsEntrantesYBlindajes() {
    val traversed = PdfPrivacyToolboxEngine.sanitizeDisplayFileName("../../etc/passwd\r\n\u0000.pdf")
    assertFalse("No debe contener separadores de ruta ni traversal", traversed.contains("/") || traversed.contains(".."))
    assertFalse("No debe contener saltos de línea ni byte nulo", traversed.contains("\n") || traversed.contains("\u0000"))
    assertTrue("Debe conservar extensión .pdf", traversed.endsWith(".pdf"))

    val cleanSuggested = PdfPrivacyToolboxEngine.suggestCleanFileName("..\\..\\secreto<script>.pdf")
    assertFalse(cleanSuggested.contains("..") || cleanSuggested.contains("\\") || cleanSuggested.contains("<"))
    assertTrue(cleanSuggested.endsWith("_sin_metadatos.pdf"))
    assertEquals("documento.pdf", PdfPrivacyToolboxEngine.sanitizeDisplayFileName("   "))

    assertEquals(
      NextToolsViewModel.SHORTCUT_QR_SCANNER,
      NextToolsViewModel.sanitizeLaunchShortcut("  ${NextToolsViewModel.SHORTCUT_QR_SCANNER} "),
    )
    assertNull("Debe rechazar acciones arbitrarias", NextToolsViewModel.sanitizeLaunchShortcut("javascript:alert(1)"))
    assertNull("Debe rechazar rutas fuera de lista blanca", NextToolsViewModel.sanitizeLaunchShortcut("../admin"))
    assertNull(NextToolsViewModel.sanitizeLaunchShortcut(null))

    val proguardFile = listOf(File("proguard-rules.pro"), File("app/proguard-rules.pro")).first { it.exists() }
    val proguard = proguardFile.readText()
    assertTrue("R8 debe preservar FirewallPersistenceReceiver", proguard.contains("FirewallPersistenceReceiver"))

    val vaultCard =
      listOf(
        File("src/main/kotlin/com/nexttools/app/ui/components/PasswordAndVaultCard.kt"),
        File("app/src/main/kotlin/com/nexttools/app/ui/components/PasswordAndVaultCard.kt"),
      ).first { it.exists() }.readText()
    assertTrue("La bóveda debe limpiar secretos en ON_STOP", vaultCard.contains("Lifecycle.Event.ON_STOP"))
    assertTrue("La bóveda debe proteger PBKDF2 con AtomicBoolean", vaultCard.contains("AtomicBoolean"))

    val pdfCard =
      listOf(
        File("src/main/kotlin/com/nexttools/app/ui/components/PdfPrivacyToolboxCard.kt"),
        File("app/src/main/kotlin/com/nexttools/app/ui/components/PdfPrivacyToolboxCard.kt"),
      ).first { it.exists() }.readText()
    assertFalse("PdfPrivacyToolboxCard no debe usar operador inseguro !!", pdfCard.contains("!!"))
    assertTrue("PdfPrivacyToolboxCard debe proteger concurrencia con AtomicBoolean", pdfCard.contains("AtomicBoolean"))

    val containerCode =
      listOf(
        File("src/main/kotlin/com/nexttools/app/core/di/AppContainer.kt"),
        File("app/src/main/kotlin/com/nexttools/app/core/di/AppContainer.kt"),
      ).first { it.exists() }.readText()
    assertTrue("AppContainer debe purgar cacheDir/shared_media con verificación canónica", containerCode.contains("purgeSharedMediaCache"))
  }
}
