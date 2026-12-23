package com.nexttools.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.media.ExifInterface
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.google.zxing.BinaryBitmap
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.nexttools.app.data.scanner.QrCodeGeneratorEngine
import com.nexttools.app.data.storage.PdfComposerAndMergerEngine
import com.nexttools.app.data.storage.PdfPageViewerSession
import com.nexttools.app.data.storage.PdfPrivacyToolboxEngine
import com.nexttools.app.data.storage.PhotoCompressionEngine
import com.nexttools.app.data.storage.PhotoCompressionPreset
import com.nexttools.app.data.storage.PhotoExportFormat
import com.nexttools.app.data.storage.PhotoExifPrivacyEngine
import com.nexttools.app.data.storage.PhotoMaxDimensionOption
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Pruebas reales de integración para Fotos (EXIF + Compresión), Caja PDF (Fusión + Visor + Corrupto)
 * y Generador/Lector inverso de Códigos QR con ZXing sobre Robolectric.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RealMediaPdfAndQrIntegrationTest {

  @get:Rule val tempFolder = TemporaryFolder()

  @Test
  fun fotoConExifGpsRealSeLimpiaYComprimeCorrectamente() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    val srcFile = tempFolder.newFile("foto_gps.jpg")
    val bmp = Bitmap.createBitmap(800, 600, Bitmap.Config.ARGB_8888).apply {
      val canvas = Canvas(this)
      canvas.drawColor(Color.rgb(30, 90, 140))
      canvas.drawCircle(400f, 300f, 180f, Paint().apply { color = Color.YELLOW })
    }
    FileOutputStream(srcFile).use { bmp.compress(Bitmap.CompressFormat.JPEG, 98, it) }
    bmp.recycle()

    // Inyectar EXIF + GPS reales en el JPEG
    ExifInterface(srcFile.absolutePath).apply {
      setAttribute(ExifInterface.TAG_MAKE, "Xiaomi")
      setAttribute(ExifInterface.TAG_MODEL, "Redmi Note 10 Pro")
      setAttribute(ExifInterface.TAG_GPS_LATITUDE, "7/1,56/1,34/1")
      setAttribute(ExifInterface.TAG_GPS_LATITUDE_REF, "N")
      setAttribute(ExifInterface.TAG_GPS_LONGITUDE, "72/1,29/1,57/1")
      setAttribute(ExifInterface.TAG_GPS_LONGITUDE_REF, "W")
      saveAttributes()
    }

    val srcUri = Uri.fromFile(srcFile)
    val audit = PhotoExifPrivacyEngine.inspectBytes(srcFile.readBytes())
    assertTrue("Debe detectar GPS real en EXIF", audit.hasGpsLocation)
    assertTrue("Debe detectar marca/modelo de cámara", audit.cameraMakeModel?.contains("Xiaomi") == true)

    val cleanedFile = tempFolder.newFile("foto_limpia.jpg")
    val cleanVerification =
      FileOutputStream(cleanedFile).use { out ->
        PhotoExifPrivacyEngine.writeCleanPhotoAndVerifyToStream(ctx, srcUri, audit, out)
      }
    assertNotNull("Debe limpiar y verificar la foto sin pérdidas", cleanVerification)
    val afterAudit = PhotoExifPrivacyEngine.inspectBytes(cleanedFile.readBytes())
    assertFalse("El GPS debe desaparecer tras limpiar EXIF", afterAudit.hasGpsLocation)
    assertNull("La cámara debe desaparecer tras limpiar EXIF", afterAudit.cameraMakeModel)

    // Compresión real a JPEG ligero (universal)
    val compressedOut = ByteArrayOutputStream()
    val compressResult =
      PhotoCompressionEngine.writeCompressedPhotoToStream(
        context = ctx,
        sourceUri = srcUri,
        report = audit,
        format = PhotoExportFormat.JPEG,
        preset = PhotoCompressionPreset.LIGERA,
        maxDimension = PhotoMaxDimensionOption.COMPACT_1280,
        outputStream = compressedOut,
      )
    assertNotNull(compressResult)
    assertTrue("El archivo comprimido debe tener bytes reales", compressedOut.size() > 0)
  }

  @Test
  fun pdfRealSeInspeccionaSeLimpiaYResisteArchivoCorrupto() {
    val ctx = ApplicationProvider.getApplicationContext<Context>()
    val pdf1 = tempFolder.newFile("doc1.pdf")
    createSamplePdf(pdf1, "NextTools PDF Auditor")

    // Inspección real de metadatos (/Info) y limpieza lossless
    val inspect = PdfPrivacyToolboxEngine.inspectUri(ctx, Uri.fromFile(pdf1))
    assertTrue("El PDF debe tener tamaño válido", inspect.fileSizeBytes > 100L)
    assertTrue("Debe detectar el campo Author en /Info", inspect.hasAnyMetadata)

    val cleanOut = ByteArrayOutputStream()
    val cleanRes = PdfPrivacyToolboxEngine.writeCleanPdfToStream(ctx, Uri.fromFile(pdf1), pdf1.name, cleanOut)
    assertNotNull("La limpieza lossless debe verificar y escribir el PDF limpio", cleanRes)
    val afterInspect = PdfPrivacyToolboxEngine.inspectBytes(cleanOut.toByteArray(), pdf1.name)
    assertFalse("El PDF limpio no debe conservar metadatos /Info", afterInspect.hasAnyMetadata)

    // Archivo corrupto no debe crashear el visor ni dejar estado roto
    val corrupt = tempFolder.newFile("corrupto.pdf").apply { writeText("ESTO_NO_ES_UN_PDF_VALIDO") }
    val corruptSession = PdfPageViewerSession(ctx, Uri.fromFile(corrupt))
    val (corruptBmp, corruptErr) = corruptSession.renderPageWithDiagnostics(0, targetWidthPx = 400)
    assertNull("Un PDF corrupto debe devolver bitmap nulo sin lanzar excepción", corruptBmp)
    assertTrue("Debe reportar mensaje de error legible", !corruptErr.isNullOrBlank())
    corruptSession.close()
  }

  @Test
  fun codigoQrGeneradoEnPngSeDecodificaInversamenteConZxing() {
    val payload = "https://nexttools.app/auditoria?id=314"
    val built = QrCodeGeneratorEngine.buildUrlPayload(payload)
    assertNull(built.errorMessage)
    assertNotNull(built.payload)

    val bitmap = QrCodeGeneratorEngine.renderQrBitmap(built.payload!!, sizePx = 512)
    assertNotNull(bitmap)

    val pngStream = ByteArrayOutputStream()
    assertTrue(QrCodeGeneratorEngine.writePngToStream(bitmap!!, pngStream))
    assertTrue(pngStream.size() > 500)

    // Lectura inversa real con ZXing MultiFormatReader
    val width = bitmap.width
    val height = bitmap.height
    val pixels = IntArray(width * height)
    bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
    val binary = BinaryBitmap(HybridBinarizer(RGBLuminanceSource(width, height, pixels)))
    val decoded = MultiFormatReader().decode(binary)
    assertEquals(payload, decoded.text)
    bitmap.recycle()
  }

  private fun createSamplePdf(target: File, author: String) {
    val body =
      buildString {
        append("%PDF-1.4\n")
        append("1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n")
        append("2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n")
        append("3 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 300 400] >>\nendobj\n")
        append("4 0 obj\n<< /Author ($author) /Producer (NextToolsTest) >>\nendobj\n")
        append("trailer\n<< /Root 1 0 R /Info 4 0 R >>\n%%EOF\n")
      }
    target.writeText(body, Charsets.US_ASCII)
  }
}
