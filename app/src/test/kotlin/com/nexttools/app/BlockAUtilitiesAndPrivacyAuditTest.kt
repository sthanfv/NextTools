package com.nexttools.app

import com.nexttools.app.data.scanner.BarcodeSecurityAnalyzer
import com.nexttools.app.data.scanner.QrCodeGeneratorEngine
import com.nexttools.app.data.scanner.QrWifiSecurity
import com.nexttools.app.data.storage.PhotoExifPrivacyEngine
import com.nexttools.app.domain.model.SecurityRiskLevel
import com.nexttools.app.ui.components.QuickToolSearchCatalog
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.StandardCharsets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pruebas unitarias JVM rigurosas para el Bloque A:
 * Generador QR 100 % offline, Inspector/Limpiador EXIF sin pérdida, Quick Settings Tile QR y FileProvider.
 */
class BlockAUtilitiesAndPrivacyAuditTest {

  @Test
  fun qrCodeGeneratorBuildsValidatesAndEncodesUrlWifiTextAndVCard() {
    val autoHttps = QrCodeGeneratorEngine.buildUrlPayload("ejemplo.org/descarga")
    assertEquals("https://ejemplo.org/descarga", autoHttps.payload)
    assertNull(autoHttps.errorMessage)

    assertNull(QrCodeGeneratorEngine.buildUrlPayload("javascript:alert(1)").payload)
    assertNull(QrCodeGeneratorEngine.buildUrlPayload("file:///etc/passwd").payload)
    assertNull(QrCodeGeneratorEngine.buildUrlPayload("https://malo.com/con espacio").payload)
    assertNull(QrCodeGeneratorEngine.buildUrlPayload("https://malo.com\\truco").payload)

    val wifi = QrCodeGeneratorEngine.buildWifiPayload("Casa;5G:Pro", "Cla\\ve:123,4", QrWifiSecurity.WPA)
    assertNotNull(wifi.payload)
    val reParsedWifi = BarcodeSecurityAnalyzer.inspectAndClassify(wifi.payload!!, "Código QR")
    assertEquals("Casa;5G:Pro", reParsedWifi.wifiSsid)
    assertEquals("Cla\\ve:123,4", reParsedWifi.wifiPassword)
    assertEquals("WPA", reParsedWifi.wifiSecurityType)

    assertNull(QrCodeGeneratorEngine.buildWifiPayload("MiRed", "", QrWifiSecurity.WPA).payload)
    val openWifi = QrCodeGeneratorEngine.buildWifiPayload("Invitados", "", QrWifiSecurity.OPEN)
    assertNotNull(openWifi.payload)
    assertTrue(openWifi.payload!!.contains("T:nopass;"))

    val vcard = QrCodeGeneratorEngine.buildContactPayload("Ana\r\nEMAIL:evil@x.com", "+52551234", "ana@ejemplo.com")
    assertNotNull(vcard.payload)
    val vcardPayload = vcard.payload!!
    assertFalse("No debe permitir inyección de nueva línea en FN", vcardPayload.contains("FN:Ana\nEMAIL:evil@x.com"))
    val auditedVcard = BarcodeSecurityAnalyzer.inspectAndClassify(vcardPayload, "Código QR")
    assertEquals(SecurityRiskLevel.SEGURO, auditedVcard.securityRisk)

    val matrix = QrCodeGeneratorEngine.encodeToBitMatrix("https://ejemplo.org", sizePx = 256)
    assertEquals(256, matrix.width)
    assertEquals(256, matrix.height)
    var hasDark = false
    var hasLight = false
    for (y in 0 until 256) {
      for (x in 0 until 256) {
        if (matrix.get(x, y)) hasDark = true else hasLight = true
      }
    }
    assertTrue("La matriz QR debe contener módulos oscuros y claros", hasDark && hasLight)
  }

  @Test
  fun photoExifEngineParsesJpegCameraGpsOrientationAndStripsLosslessly() {
    val sampleJpeg = buildSyntheticJpegWithExifGpsAndComment()
    val report = PhotoExifPrivacyEngine.inspectBytes(sampleJpeg)

    assertEquals("JPEG", report.formatLabel)
    assertTrue(report.hasGpsLocation)
    assertTrue(report.hasSensitiveMetadata)
    assertEquals(19.4326, report.gpsLatitude ?: 0.0, 0.001)
    assertEquals(-99.1332, report.gpsLongitude ?: 0.0, 0.001)
    assertEquals("NextCam NT-Pro", report.cameraMakeModel)
    assertEquals("2026:12:18 10:30:00", report.dateTimeOriginal)
    assertEquals(6, report.orientation)
    assertTrue(report.metadataSegmentsFound.any { it.contains("EXIF") })
    assertTrue(report.metadataSegmentsFound.any { it.contains("Comentarios") })

    val stripped = PhotoExifPrivacyEngine.stripJpegMetadataLossless(sampleJpeg)
    assertNotNull(stripped)
    val strippedBytes = stripped!!
    assertEquals(0xFF, strippedBytes[0].toInt() and 0xFF)
    assertEquals(0xD8, strippedBytes[1].toInt() and 0xFF)
    assertEquals(0xFF, strippedBytes[strippedBytes.size - 2].toInt() and 0xFF)
    assertEquals(0xD9, strippedBytes[strippedBytes.size - 1].toInt() and 0xFF)

    val strippedAscii = String(strippedBytes, StandardCharsets.ISO_8859_1)
    assertTrue("Debe conservar segmento JFIF APP0", strippedAscii.contains("JFIF"))
    assertFalse("No debe quedar rastro del fabricante", strippedAscii.contains("NextCam"))
    assertFalse("No debe quedar rastro de comentarios", strippedAscii.contains("ComentarioSecreto"))

    val cleanReport = PhotoExifPrivacyEngine.inspectBytes(strippedBytes)
    assertFalse(cleanReport.hasGpsLocation)
    assertFalse(cleanReport.hasSensitiveMetadata)
    assertNull(cleanReport.cameraMakeModel)
    assertNull(cleanReport.dateTimeOriginal)
    assertTrue(cleanReport.metadataSegmentsFound.isEmpty())
  }

  @Test
  fun photoExifEngineInspectsAndStripsPngPrivacyChunksLosslessly() {
    val png = buildSyntheticPngWithMetadataChunks()
    val report = PhotoExifPrivacyEngine.inspectBytes(png)
    assertEquals("PNG", report.formatLabel)
    assertTrue(report.hasSensitiveMetadata)
    assertTrue(report.metadataSegmentsFound.any { it.contains("tEXt") })
    assertTrue(report.metadataSegmentsFound.any { it.contains("temporal") })

    val stripped = PhotoExifPrivacyEngine.stripPngMetadataLossless(png)
    assertNotNull(stripped)
    val strippedAscii = String(stripped!!, StandardCharsets.ISO_8859_1)
    assertTrue(strippedAscii.contains("IHDR"))
    assertTrue(strippedAscii.contains("IDAT"))
    assertTrue(strippedAscii.contains("IEND"))
    assertFalse(strippedAscii.contains("AutorSecreto"))

    val cleanReport = PhotoExifPrivacyEngine.inspectBytes(stripped)
    assertFalse(cleanReport.hasSensitiveMetadata)
    assertTrue(cleanReport.metadataSegmentsFound.isEmpty())
  }

  @Test
  fun photoExifEngineHandlesMalformedAndTruncatedInputsSafely() {
    val malformedSamples =
      listOf(
        ByteArray(0),
        byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE1.toByte(), 0x00, 0x04),
        byteArrayOf(
          0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE1.toByte(), 0x00, 0x16,
          'E'.code.toByte(), 'x'.code.toByte(), 'i'.code.toByte(), 'f'.code.toByte(), 0, 0,
          'I'.code.toByte(), 'I'.code.toByte(), 42, 0, 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0x7F,
          0xFF.toByte(), 0xD9.toByte(),
        ),
      )
    malformedSamples.forEach { bad ->
      val report = PhotoExifPrivacyEngine.inspectBytes(bad)
      assertNotNull(report.privacyVerdict)
    }
  }

  @Test
  fun manifestKeepXmlTileServiceAndQuickSearchWireBlockASecurely() {
    val root = locateProjectRoot()
    val manifest = File(root, "app/src/main/AndroidManifest.xml").readText()
    assertTrue(manifest.contains(".service.NextToolsQrTileService"))
    assertTrue(manifest.contains("androidx.core.content.FileProvider"))
    assertTrue(manifest.contains("android:resource=\"@xml/file_paths\""))

    val filePaths = File(root, "app/src/main/res/xml/file_paths.xml").readText()
    assertTrue(filePaths.contains("path=\"shared_media/\""))
    assertFalse("FileProvider nunca debe exponer almacenamiento externo o raíz", filePaths.contains("external-path"))

    val keepXml = File(root, "app/src/main/res/raw/keep.xml").readText()
    assertTrue(keepXml.contains("@drawable/ic_tile_qr"))
    assertTrue(keepXml.contains("@xml/file_paths"))

    val proguard = File(root, "app/proguard-rules.pro").readText()
    assertTrue(proguard.contains("NextToolsQrTileService"))

    val tileCode = File(root, "app/src/main/kotlin/com/nexttools/app/service/NextToolsQrTileService.kt").readText()
    assertTrue(tileCode.contains("FLAG_IMMUTABLE"))
    assertTrue(tileCode.contains("SHORTCUT_QR_SCANNER"))

    assertTrue(QuickToolSearchCatalog.filter("exif").any { it.id == "photo_exif" })
    assertTrue(QuickToolSearchCatalog.filter("generar").any { it.id == "qr_scanner" })
  }

  @Test
  fun photoExifEngineParsesBigEndianTiffHeaderSafely() {
    val tiffBe = ByteArray(96)
    tiffBe[0] = 'M'.code.toByte(); tiffBe[1] = 'M'.code.toByte()
    tiffBe[2] = 0; tiffBe[3] = 42
    tiffBe[7] = 8 // IFD0 offset = 8
    tiffBe[8] = 0; tiffBe[9] = 1 // 1 entrada: Orientation (0x0112) = 8
    tiffBe[10] = 0x01; tiffBe[11] = 0x12
    tiffBe[12] = 0x00; tiffBe[13] = 0x03
    tiffBe[14] = 0x00; tiffBe[15] = 0x00; tiffBe[16] = 0x00; tiffBe[17] = 0x01
    tiffBe[18] = 0x00; tiffBe[19] = 0x08

    val out = ByteArrayOutputStream()
    out.write(byteArrayOf(0xFF.toByte(), 0xD8.toByte()))
    val app1 = ByteArrayOutputStream().apply {
      write("Exif\u0000\u0000".toByteArray(StandardCharsets.US_ASCII))
      write(tiffBe)
    }.toByteArray()
    writeJpegSegment(out, 0xE1, app1)
    out.write(byteArrayOf(0xFF.toByte(), 0xD9.toByte()))

    val report = PhotoExifPrivacyEngine.inspectBytes(out.toByteArray())
    assertEquals("JPEG", report.formatLabel)
    assertEquals(8, report.orientation)
    assertTrue(report.hasSensitiveMetadata)
  }

  private fun buildSyntheticJpegWithExifGpsAndComment(): ByteArray {
    val tiff = buildLittleEndianTiffWithCameraDateAndGps()
    val out = ByteArrayOutputStream()
    out.write(byteArrayOf(0xFF.toByte(), 0xD8.toByte()))
    // APP0 JFIF
    val jfif = byteArrayOf('J'.code.toByte(), 'F'.code.toByte(), 'I'.code.toByte(), 'F'.code.toByte(), 0, 1, 1, 0, 0, 1, 0, 1, 0, 0)
    writeJpegSegment(out, 0xE0, jfif)
    // APP1 Exif
    val app1 = ByteArrayOutputStream().apply {
      write("Exif\u0000\u0000".toByteArray(StandardCharsets.US_ASCII))
      write(tiff)
    }.toByteArray()
    writeJpegSegment(out, 0xE1, app1)
    // COM
    writeJpegSegment(out, 0xFE, "ComentarioSecreto".toByteArray(StandardCharsets.US_ASCII))
    // SOS + datos mínimos + EOI
    out.write(byteArrayOf(0xFF.toByte(), 0xDA.toByte(), 0x00, 0x04, 0x00, 0x00, 0x11, 0x22, 0x33, 0xFF.toByte(), 0xD9.toByte()))
    return out.toByteArray()
  }

  private fun buildLittleEndianTiffWithCameraDateAndGps(): ByteArray {
    val buf = ByteArray(512)
    // Cabecera TIFF Little Endian "II", 42, IFD0 en offset 8
    buf[0] = 'I'.code.toByte(); buf[1] = 'I'.code.toByte()
    putU16Le(buf, 2, 42)
    putU32Le(buf, 4, 8)

    // IFD0 en offset 8: 5 entradas -> 8 + 2 + 60 + 4 = 74
    putU16Le(buf, 8, 5)
    val makeOff = 80
    val modelOff = 96
    val exifIfdOff = 120
    val dateOff = 160
    val gpsIfdOff = 200
    val latRatOff = 280
    val lonRatOff = 312

    putIfdEntry(buf, 10, 0x010F, 2, 8, makeOff)
    putIfdEntry(buf, 22, 0x0110, 2, 7, modelOff)
    putIfdEntry(buf, 34, 0x0112, 3, 1, 6) // Orientation = 6
    putIfdEntry(buf, 46, 0x8769, 4, 1, exifIfdOff)
    putIfdEntry(buf, 58, 0x8825, 4, 1, gpsIfdOff)

    putAscii(buf, makeOff, "NextCam\u0000")
    putAscii(buf, modelOff, "NT-Pro\u0000")

    // ExifIFD en 120: 1 entrada DateTimeOriginal (0x9003)
    putU16Le(buf, exifIfdOff, 1)
    putIfdEntry(buf, exifIfdOff + 2, 0x9003, 2, 20, dateOff)
    putAscii(buf, dateOff, "2026:12:18 10:30:00\u0000")

    // GPS IFD en 200: 4 entradas (N 19°25'57.36", W 99°07'59.52")
    putU16Le(buf, gpsIfdOff, 4)
    putIfdInlineAscii(buf, gpsIfdOff + 2, 0x0001, "N\u0000")
    putIfdEntry(buf, gpsIfdOff + 14, 0x0002, 5, 3, latRatOff)
    putIfdInlineAscii(buf, gpsIfdOff + 26, 0x0003, "W\u0000")
    putIfdEntry(buf, gpsIfdOff + 38, 0x0004, 5, 3, lonRatOff)

    putRationalLe(buf, latRatOff, 19, 1)
    putRationalLe(buf, latRatOff + 8, 25, 1)
    putRationalLe(buf, latRatOff + 16, 5736, 100)

    putRationalLe(buf, lonRatOff, 99, 1)
    putRationalLe(buf, lonRatOff + 8, 7, 1)
    putRationalLe(buf, lonRatOff + 16, 5952, 100)
    return buf
  }

  private fun buildSyntheticPngWithMetadataChunks(): ByteArray {
    val out = ByteArrayOutputStream()
    out.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
    writePngChunk(out, "IHDR", ByteArray(13))
    writePngChunk(out, "tEXt", "Author\u0000AutorSecreto".toByteArray(StandardCharsets.US_ASCII))
    writePngChunk(out, "tIME", byteArrayOf(0x07, 0xEA.toByte(), 12, 18, 10, 30, 0))
    writePngChunk(out, "IDAT", byteArrayOf(1, 2, 3, 4))
    writePngChunk(out, "IEND", ByteArray(0))
    return out.toByteArray()
  }

  private fun writeJpegSegment(out: ByteArrayOutputStream, marker: Int, payload: ByteArray) {
    val len = payload.size + 2
    out.write(0xFF); out.write(marker)
    out.write((len shr 8) and 0xFF); out.write(len and 0xFF)
    out.write(payload)
  }

  private fun writePngChunk(out: ByteArrayOutputStream, type: String, payload: ByteArray) {
    val len = payload.size
    out.write((len shr 24) and 0xFF); out.write((len shr 16) and 0xFF)
    out.write((len shr 8) and 0xFF); out.write(len and 0xFF)
    out.write(type.toByteArray(StandardCharsets.US_ASCII))
    out.write(payload)
    out.write(ByteArray(4))
  }

  private fun putU16Le(buf: ByteArray, pos: Int, value: Int) {
    buf[pos] = (value and 0xFF).toByte()
    buf[pos + 1] = ((value shr 8) and 0xFF).toByte()
  }

  private fun putU32Le(buf: ByteArray, pos: Int, value: Int) {
    buf[pos] = (value and 0xFF).toByte()
    buf[pos + 1] = ((value shr 8) and 0xFF).toByte()
    buf[pos + 2] = ((value shr 16) and 0xFF).toByte()
    buf[pos + 3] = ((value shr 24) and 0xFF).toByte()
  }

  private fun putIfdEntry(buf: ByteArray, pos: Int, tag: Int, type: Int, count: Int, valueOrOff: Int) {
    putU16Le(buf, pos, tag)
    putU16Le(buf, pos + 2, type)
    putU32Le(buf, pos + 4, count)
    putU32Le(buf, pos + 8, valueOrOff)
  }

  private fun putIfdInlineAscii(buf: ByteArray, pos: Int, tag: Int, text: String) {
    putU16Le(buf, pos, tag)
    putU16Le(buf, pos + 2, 2)
    putU32Le(buf, pos + 4, text.length)
    putAscii(buf, pos + 8, text)
  }

  private fun putRationalLe(buf: ByteArray, pos: Int, num: Int, den: Int) {
    putU32Le(buf, pos, num)
    putU32Le(buf, pos + 4, den)
  }

  private fun putAscii(buf: ByteArray, pos: Int, text: String) {
    val b = text.toByteArray(StandardCharsets.US_ASCII)
    System.arraycopy(b, 0, buf, pos, b.size)
  }

  private fun locateProjectRoot(): File {
    var dir = File(System.getProperty("user.dir") ?: ".").absoluteFile
    repeat(4) {
      if (File(dir, "app/src/main/kotlin").exists()) return dir
      dir = dir.parentFile ?: return dir
    }
    return File(".").absoluteFile
  }
}
