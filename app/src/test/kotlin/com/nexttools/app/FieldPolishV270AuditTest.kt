package com.nexttools.app

import com.nexttools.app.core.resilience.SensorInventoryCatalog
import com.nexttools.app.data.network.BleDeviceItem
import com.nexttools.app.data.network.BleRadarEngine
import com.nexttools.app.data.scanner.QrCodeGeneratorEngine
import com.nexttools.app.data.storage.PhotoExifPrivacyEngine
import com.nexttools.app.data.storage.PhotoExifSelectiveSanitizer
import com.nexttools.app.data.storage.PhotoExifTiffParser
import com.nexttools.app.data.storage.PhotoMetadataCleanOptions
import com.nexttools.app.ui.components.UsageAccessVisualGuideCatalog
import com.nexttools.app.ui.screens.NetworkProbePresets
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
 * Auditoría integral de las mejoras de campo v2.7.0 (compilación 22):
 * inventario explicado de sensores, QR HD 1024px, extracción precisa EXIF/XMP y borrado
 * selectivo local de GPS/cámara/fecha, guía visual paso a paso de Acceso de Uso Android/MIUI,
 * filtros BLE, 5 servidores de red, Snackbar flotante con cierre manual y Material You.
 */
class FieldPolishV270AuditTest {

  @Test
  fun inventarioSensores_agrupaYExplicaTodosLosChipsDetectados() {
    val chips =
      buildList {
        add("SAR ADUX1050 (analog_devices_inc)")
        add("icm4x6xx Accelerometer-Uncalibrated (TDK-Invensense)")
        add("ak0991x Magnetometer (akm)")
        add("rohm_bu27030 Light (Rohm)")
        add("pedometer (qualcomm)")
        add("NonUi (XiaoMi)")
        repeat(56) { idx -> add("vendor_virtual_helper_$idx (qualcomm)") }
      }
    val groups = SensorInventoryCatalog.groupChips(chips)
    assertTrue("Debe generar múltiples grupos explicados", groups.size >= 4)
    assertEquals("No debe perder ningún chip detectado", 62, groups.sumOf { it.chips.size })
    assertTrue("Cada grupo debe tener explicación en español", groups.all { it.title.isNotBlank() && it.explanation.length > 20 })
  }

  @Test
  fun generadorQrHd_usaResolucion1024ConMargenEstandar() {
    val matrix = QrCodeGeneratorEngine.encodeToBitMatrix("https://nexttools.app")
    assertEquals(1024, matrix.width)
    assertEquals(1024, matrix.height)
  }

  @Test
  fun privacidadFotos_extraeXmpYBorraSelectivamenteGpsCamaraYFechaSinPerdida() {
    val sampleJpeg = buildRichTestJpegWithExifGpsAndXmp()
    val before = PhotoExifPrivacyEngine.inspectBytes(sampleJpeg)

    assertTrue("Debe detectar GPS", before.hasGpsLocation)
    assertNotNull("Debe detectar altitud negativa (BYTE GPSAltitudeRef=1)", before.gpsAltitudeMeters)
    assertTrue("Altitud bajo el nivel del mar debe ser negativa", before.gpsAltitudeMeters!! < 0.0)
    assertEquals("Xiaomi POCO F3", before.cameraMakeModel)
    assertEquals("2026:12:19 10:30:00", before.dateTimeOriginal)
    assertEquals("Picasa", before.software)
    assertEquals("Adobe Lightroom Mobile", before.xmpCreatorTool)
    assertTrue(
      "Etiqueta Picasa debe aclararse para el usuario",
      PhotoExifTiffParser.formatSoftwareLabel("Picasa").contains("Google Fotos"),
    )

    // 1) Borrado selectivo: borrar solo GPS y Fecha conservando Cámara
    val gpsAndDateOnly =
      PhotoExifSelectiveSanitizer.cleanAndVerifyBytes(
        rawBytes = sampleJpeg,
        options = PhotoMetadataCleanOptions(removeGps = true, removeCamera = false, removeDate = true, removeSoftwareAndOther = false),
      )
    assertNotNull(gpsAndDateOnly)
    assertFalse("GPS debe quedar borrado", gpsAndDateOnly!!.afterReport.hasGpsLocation)
    assertNull("Fecha debe quedar borrada", gpsAndDateOnly.afterReport.dateTimeOriginal)
    assertEquals("Cámara debe conservarse si el usuario no la marcó", "Xiaomi POCO F3", gpsAndDateOnly.afterReport.cameraMakeModel)

    // 2) Borrado total seguro (GPS + Cámara + Fecha + Software/XMP/COM)
    val fullClean = PhotoExifSelectiveSanitizer.cleanAndVerifyBytes(sampleJpeg, PhotoMetadataCleanOptions())
    assertNotNull(fullClean)
    assertFalse("No deben quedar metadatos sensibles", fullClean!!.afterReport.hasSensitiveMetadata)
    assertFalse(fullClean.afterReport.hasGpsLocation)
    assertNull(fullClean.afterReport.cameraMakeModel)
    assertNull(fullClean.afterReport.dateTimeOriginal)
    assertNull(fullClean.afterReport.software)
    assertTrue("Debe confirmar eliminación en el resumen local", fullClean.verificationSummary.contains("GPS borrado"))
  }

  @Test
  fun guiaVisualPermisosRed_adaptaPasosParaXiaomiYAndroidEstandar() {
    assertTrue(UsageAccessVisualGuideCatalog.isXiaomiFamily("Xiaomi"))
    assertTrue(UsageAccessVisualGuideCatalog.isXiaomiFamily("POCO"))
    assertTrue(UsageAccessVisualGuideCatalog.isXiaomiFamily("Redmi"))
    assertFalse(UsageAccessVisualGuideCatalog.isXiaomiFamily("Samsung"))

    val miuiSteps = UsageAccessVisualGuideCatalog.buildSteps(xiaomiMode = true)
    val stdSteps = UsageAccessVisualGuideCatalog.buildSteps(xiaomiMode = false)
    assertEquals(4, miuiSteps.size)
    assertEquals(4, stdSteps.size)
    assertEquals(listOf(1, 2, 3, 4), miuiSteps.map { it.number })
    assertTrue("Paso 2 MIUI debe indicar final de la ficha", miuiSteps[1].description.contains("final"))
    assertTrue("Paso 2 estándar debe indicar 3 puntos (⋮)", stdSteps[1].description.contains("3 puntos"))
    assertTrue(miuiSteps.all { it.title.isNotBlank() && it.routeHint.isNotBlank() })
  }

  @Test
  fun radarBle_clasificaTvTelefonosYFiltraProximidadYNombre() {
    assertEquals(
      "Smart TV / Multimedia",
      BleRadarEngine.classifyDeviceKind("Samsung QLED TV", "Samsung", emptySet(), null),
    )
    assertEquals(
      "Teléfono / Tablet / PC",
      BleRadarEngine.classifyDeviceKind("Redmi Note 10", "Xiaomi", emptySet(), null),
    )

    val devices =
      listOf(
        BleDeviceItem("AA:11", "Galaxy Buds", -56, 1.1f, "Muy cerca", "Samsung", "Audio / Audífonos"),
        BleDeviceItem("BB:22", "Dispositivo BLE", -60, 1.8f, "Muy cerca", "", "Dispositivo BLE"),
        BleDeviceItem("CC:33", "Smart TV Sala", -82, 9.5f, "Media distancia", "LG", "Smart TV / Multimedia"),
        BleDeviceItem("DD:44", "Equipo Apple", -64, 2.4f, "Cerca", "Apple", "Posible rastreador / baliza", "Posible AirTag"),
      )

    val closeOnly = BleRadarEngine.filterDevices(devices, onlyVeryClose = true, hideUnnamed = false)
    assertEquals(3, closeOnly.size)
    assertTrue(closeOnly.none { it.address == "CC:33" })

    val closeAndNamed = BleRadarEngine.filterDevices(devices, onlyVeryClose = true, hideUnnamed = true)
    assertEquals(2, closeAndNamed.size)
    assertTrue("Siempre conserva posibles rastreadores aunque no tengan nombre", closeAndNamed.any { it.address == "DD:44" })
    assertTrue(closeAndNamed.any { it.address == "AA:11" })
  }

  @Test
  fun pruebasRedSnackbarGuiaPermisosMaterialYouYVersion270_cumplenAuditoria() {
    assertTrue("Debe ofrecer al menos 5 servidores rápidos de red", NetworkProbePresets.items.size >= 5)

    val root = locateProjectRoot()
    val gradle = File(root, "app/build.gradle.kts").readText()
    val versionCodeMatch = Regex("""versionCode\s*=\s*(\d+)""").find(gradle)
    val parsedCode = versionCodeMatch?.groupValues?.get(1)?.toIntOrNull() ?: 0
    assertTrue(
      "versionName debe ser 2.7.x o superior",
      Regex("""versionName\s*=\s*"(2\.(7|[89]|\d{2,})|([3-9]|\d{2,})\.\d+)\.\d+"""").containsMatchIn(gradle),
    )
    assertTrue("versionCode debe ser >= 22", parsedCode >= 22)

    val nav = File(root, "app/src/main/kotlin/com/nexttools/app/Navigation.kt").readText()
    assertTrue("Navigation debe usar SnackbarDuration.Long", nav.contains("SnackbarDuration.Long"))
    assertTrue("Navigation debe usar NextToolsFloatingSnackbarHost", nav.contains("NextToolsFloatingSnackbarHost("))

    val snackbar = File(root, "app/src/main/kotlin/com/nexttools/app/ui/components/FloatingStatusSnackbar.kt").readText()
    assertTrue("Snackbar flotante debe usar TactileIconButton para cerrar", snackbar.contains("TactileIconButton("))
    assertTrue("Snackbar flotante debe exponer icono Close", snackbar.contains("NextToolsIcons.Close"))

    val theme = File(root, "app/src/main/kotlin/com/nexttools/app/ui/theme/Theme.kt").readText()
    assertTrue("Theme debe aplicar tinte dinámico a superficies", theme.contains("fun resolveEffectiveSurfaces("))

    val usageCard = File(root, "app/src/main/kotlin/com/nexttools/app/ui/screens/NetworkDataUsageCard.kt").readText()
    val cleanCard = File(root, "app/src/main/kotlin/com/nexttools/app/ui/screens/HardwareMaintenanceCards.kt").readText()
    assertTrue("Consumo de red debe incluir guía visual expandida", usageCard.contains("UsageAccessRestrictedGuideCard("))
    assertTrue("Consumo de red debe abrir la guía visual inicialmente", usageCard.contains("initialExpanded = true"))
    assertTrue("Espacio por app debe incluir guía visual", cleanCard.contains("UsageAccessRestrictedGuideCard("))

    val exifCard = File(root, "app/src/main/kotlin/com/nexttools/app/ui/components/PhotoExifPrivacyCard.kt").readText()
    assertTrue("Privacidad fotos debe ofrecer chips selectivos", exifCard.contains("TactileFilterChip("))
    assertTrue("Privacidad fotos debe mostrar verificación local", exifCard.contains("Verificado localmente:"))

    val repo = File(root, "app/src/main/kotlin/com/nexttools/app/data/sensors/SensorsRepository.kt").readText()
    assertFalse("SensorsRepository no debe truncar sensores físicos a 16", repo.contains(".take(16)"))
  }

  private fun buildRichTestJpegWithExifGpsAndXmp(): ByteArray {
    // Construye un bloque TIFF Little Endian válido con Make, Model, Software, DateTime y GPS IFD (lat/lon/alt negativa)
    val tiff = ByteArray(512)
    tiff[0] = 'I'.code.toByte(); tiff[1] = 'I'.code.toByte()
    writeU16Le(tiff, 2, 42)
    writeU32Le(tiff, 4, 8)
    // IFD0 en offset 8: 5 entradas (Make, Model, Software, DateTime, GPSPtr)
    writeU16Le(tiff, 8, 5)
    var dataCursor = 240
    fun putAscii(entryIdx: Int, tag: Int, value: String) {
      val b = (value + "\u0000").toByteArray(StandardCharsets.US_ASCII)
      val off = 10 + entryIdx * 12
      writeU16Le(tiff, off, tag); writeU16Le(tiff, off + 2, 2); writeU32Le(tiff, off + 4, b.size)
      if (b.size <= 4) System.arraycopy(b, 0, tiff, off + 8, b.size)
      else { writeU32Le(tiff, off + 8, dataCursor); System.arraycopy(b, 0, tiff, dataCursor, b.size); dataCursor += b.size }
    }
    putAscii(0, 0x010F, "Xiaomi")
    putAscii(1, 0x0110, "POCO F3")
    putAscii(2, 0x0131, "Picasa")
    putAscii(3, 0x0132, "2026:12:19 10:30:00")
    val gpsIfdOffset = 100
    val gpsPtrOff = 10 + 4 * 12
    writeU16Le(tiff, gpsPtrOff, 0x8825); writeU16Le(tiff, gpsPtrOff + 2, 4)
    writeU32Le(tiff, gpsPtrOff + 4, 1); writeU32Le(tiff, gpsPtrOff + 8, gpsIfdOffset)

    // GPS IFD en offset 100: 6 entradas (LatRef, Lat, LonRef, Lon, AltRef=1 BYTE, Alt=25m)
    writeU16Le(tiff, gpsIfdOffset, 6)
    fun putGpsEntry(idx: Int, tag: Int, type: Int, count: Int, valOrPtr: Int) {
      val off = gpsIfdOffset + 2 + idx * 12
      writeU16Le(tiff, off, tag); writeU16Le(tiff, off + 2, type); writeU32Le(tiff, off + 4, count); writeU32Le(tiff, off + 8, valOrPtr)
    }
    putGpsEntry(0, 0x0001, 2, 2, 'N'.code)
    val latPtr = dataCursor
    writeU32Le(tiff, dataCursor, 4); writeU32Le(tiff, dataCursor + 4, 1)
    writeU32Le(tiff, dataCursor + 8, 36); writeU32Le(tiff, dataCursor + 12, 1)
    writeU32Le(tiff, dataCursor + 16, 0); writeU32Le(tiff, dataCursor + 20, 1)
    dataCursor += 24
    putGpsEntry(1, 0x0002, 5, 3, latPtr)
    putGpsEntry(2, 0x0003, 2, 2, 'W'.code)
    val lonPtr = dataCursor
    writeU32Le(tiff, dataCursor, 74); writeU32Le(tiff, dataCursor + 4, 1)
    writeU32Le(tiff, dataCursor + 8, 5); writeU32Le(tiff, dataCursor + 12, 1)
    writeU32Le(tiff, dataCursor + 16, 0); writeU32Le(tiff, dataCursor + 20, 1)
    dataCursor += 24
    putGpsEntry(3, 0x0004, 5, 3, lonPtr)
    putGpsEntry(4, 0x0005, 1, 1, 1) // BYTE 1 = bajo el nivel del mar
    val altPtr = dataCursor
    writeU32Le(tiff, dataCursor, 25); writeU32Le(tiff, dataCursor + 4, 1)
    putGpsEntry(5, 0x0006, 5, 1, altPtr)

    val exifPayload = "Exif\u0000\u0000".toByteArray(StandardCharsets.US_ASCII) + tiff
    val xmpPayload =
      ("http://ns.adobe.com/xap/1.0/\u0000<x:xmpmeta xmp:CreatorTool=\"Adobe Lightroom Mobile\"/>")
        .toByteArray(StandardCharsets.UTF_8)

    return ByteArrayOutputStream().apply {
      write(byteArrayOf(0xFF.toByte(), 0xD8.toByte()))
      write(byteArrayOf(0xFF.toByte(), 0xE1.toByte()))
      val exLen = exifPayload.size + 2
      write((exLen shr 8) and 0xFF); write(exLen and 0xFF); write(exifPayload)
      write(byteArrayOf(0xFF.toByte(), 0xE1.toByte()))
      val xLen = xmpPayload.size + 2
      write((xLen shr 8) and 0xFF); write(xLen and 0xFF); write(xmpPayload)
      write(byteArrayOf(0xFF.toByte(), 0xD9.toByte()))
    }.toByteArray()
  }

  private fun writeU16Le(buf: ByteArray, off: Int, value: Int) {
    buf[off] = (value and 0xFF).toByte()
    buf[off + 1] = ((value ushr 8) and 0xFF).toByte()
  }

  private fun writeU32Le(buf: ByteArray, off: Int, value: Int) {
    buf[off] = (value and 0xFF).toByte()
    buf[off + 1] = ((value ushr 8) and 0xFF).toByte()
    buf[off + 2] = ((value ushr 16) and 0xFF).toByte()
    buf[off + 3] = ((value ushr 24) and 0xFF).toByte()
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
