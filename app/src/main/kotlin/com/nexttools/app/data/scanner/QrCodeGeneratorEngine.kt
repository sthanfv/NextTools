package com.nexttools.app.data.scanner

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.runtime.Immutable
import androidx.core.graphics.createBitmap
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.util.Locale

/**
 * Tipos de códigos QR generables 100 % offline desde NextTools.
 */
enum class QrGeneratorType(val label: String) {
  URL("Enlace"),
  WIFI("Wi-Fi"),
  TEXT("Texto"),
  CONTACT("Contacto"),
}

/**
 * Modos de cifrado soportados en el generador de códigos QR Wi-Fi (estándar ZXing/Android).
 */
enum class QrWifiSecurity(val label: String, val specCode: String) {
  WPA("WPA/WPA2", "WPA"),
  WEP("WEP", "WEP"),
  OPEN("Abierta", "nopass"),
}

/**
 * Resultado inmutable al validar y construir el contenido estructurado de un código QR.
 */
@Immutable
data class QrPayloadBuildResult(
  val payload: String? = null,
  val errorMessage: String? = null,
)

/**
 * Motor generador de códigos QR 100 % offline basado en ZXing Core (sin dependencias extra ni red).
 *
 * Incluye sanitización contra inyección de esquemas peligrosos, escape RFC para redes Wi-Fi,
 * protección contra inyección de saltos de línea en vCard y exportación segura en PNG.
 */
object QrCodeGeneratorEngine {

  private const val MAX_URL_LENGTH = 1_500
  private const val MAX_TEXT_LENGTH = 1_200
  private const val MAX_SSID_LENGTH = 64
  private const val MAX_SHARE_FILES = 8
  internal const val MAX_SHARE_FILE_AGE_MS = 10 * 60 * 1000L
  private const val SHARED_MEDIA_DIR = "shared_media"
  private const val DEFAULT_QR_SIZE_PX = 1024

  private val FORBIDDEN_URL_SCHEMES =
    listOf("javascript:", "file:", "data:", "intent:", "content:", "vbscript:")
  private val WIFI_ESCAPE_CHARS = setOf('\\', ';', ',', ':', '"')

  /**
   * Valida y normaliza una URL web para incrustarla en un código QR.
   */
  fun buildUrlPayload(rawUrl: String): QrPayloadBuildResult {
    val trimmed = rawUrl.trim()
    if (trimmed.isEmpty()) return QrPayloadBuildResult(errorMessage = "Escribe un enlace web para generar el QR.")
    if (trimmed.length > MAX_URL_LENGTH) {
      return QrPayloadBuildResult(errorMessage = "El enlace supera el límite de $MAX_URL_LENGTH caracteres.")
    }
    if (trimmed.any { it.isWhitespace() || it.code < 0x20 || it.code == 0x7F || it == '\\' }) {
      return QrPayloadBuildResult(errorMessage = "El enlace no puede contener espacios ni caracteres de control.")
    }
    val lower = trimmed.lowercase(Locale.ROOT)
    if (FORBIDDEN_URL_SCHEMES.any { lower.startsWith(it) }) {
      return QrPayloadBuildResult(errorMessage = "Esquema bloqueado por seguridad: solo se permiten enlaces http/https.")
    }
    val normalized =
      if (lower.startsWith("http://") || lower.startsWith("https://")) {
        trimmed
      } else if (!lower.contains("://") && lower.contains('.')) {
        "https://$trimmed"
      } else {
        return QrPayloadBuildResult(errorMessage = "Ingresa un enlace válido (ejemplo: https://misitio.com).")
      }
    return QrPayloadBuildResult(payload = normalized)
  }

  /**
   * Valida texto libre para convertirlo en un código QR.
   */
  fun buildTextPayload(rawText: String): QrPayloadBuildResult {
    val trimmed = rawText.trim()
    if (trimmed.isEmpty()) return QrPayloadBuildResult(errorMessage = "Escribe el texto que deseas convertir en QR.")
    if (trimmed.length > MAX_TEXT_LENGTH) {
      return QrPayloadBuildResult(errorMessage = "El texto supera el máximo de $MAX_TEXT_LENGTH caracteres.")
    }
    return QrPayloadBuildResult(payload = trimmed)
  }

  /**
   * Construye un payload estándar `WIFI:T:...;S:...;P:...;;` escapando caracteres especiales RFC.
   */
  fun buildWifiPayload(
    ssid: String,
    password: String,
    security: QrWifiSecurity,
    hidden: Boolean = false,
  ): QrPayloadBuildResult {
    val cleanSsid = ssid.trim()
    if (cleanSsid.isEmpty()) return QrPayloadBuildResult(errorMessage = "Escribe el nombre de la red Wi-Fi (SSID).")
    if (cleanSsid.length > MAX_SSID_LENGTH) {
      return QrPayloadBuildResult(errorMessage = "El nombre de la red no debe superar $MAX_SSID_LENGTH caracteres.")
    }
    if (cleanSsid.any { it.code < 0x20 || it.code == 0x7F } || password.any { it.code < 0x20 || it.code == 0x7F }) {
      return QrPayloadBuildResult(errorMessage = "Los datos Wi-Fi contienen caracteres de control no válidos.")
    }
    if (security != QrWifiSecurity.OPEN && password.isEmpty()) {
      return QrPayloadBuildResult(errorMessage = "Ingresa la contraseña de la red o cambia seguridad a Abierta.")
    }
    val escapedSsid = escapeWifiField(cleanSsid)
    val escapedPass = escapeWifiField(password)
    val hiddenPart = if (hidden) "H:true;" else ""
    val payload =
      if (security == QrWifiSecurity.OPEN) {
        "WIFI:T:${security.specCode};S:$escapedSsid;${hiddenPart};"
      } else {
        "WIFI:T:${security.specCode};S:$escapedSsid;P:$escapedPass;${hiddenPart};"
      }
    return QrPayloadBuildResult(payload = payload)
  }

  /**
   * Construye una tarjeta de contacto vCard 3.0 saneando saltos de línea contra inyección de campos.
   */
  fun buildContactPayload(
    fullName: String,
    phone: String,
    email: String,
  ): QrPayloadBuildResult {
    val cleanName = sanitizeVCardField(fullName)
    val cleanPhone = sanitizeVCardField(phone)
    val cleanEmail = sanitizeVCardField(email)
    if (cleanName.isEmpty()) return QrPayloadBuildResult(errorMessage = "Escribe al menos el nombre del contacto.")
    val vcard =
      buildString {
        append("BEGIN:VCARD\n")
        append("VERSION:3.0\n")
        append("FN:").append(cleanName).append('\n')
        if (cleanPhone.isNotEmpty()) append("TEL;TYPE=CELL:").append(cleanPhone).append('\n')
        if (cleanEmail.isNotEmpty()) append("EMAIL:").append(cleanEmail).append('\n')
        append("END:VCARD")
      }
    return QrPayloadBuildResult(payload = vcard)
  }

  /**
   * Escapa caracteres reservados (`\`, `;`, `,`, `:`, `"`) según la especificación ZXing Wi-Fi QR.
   */
  internal fun escapeWifiField(raw: String): String =
    buildString(raw.length + 4) {
      for (ch in raw) {
        if (ch in WIFI_ESCAPE_CHARS) append('\\')
        append(ch)
      }
    }

  internal fun sanitizeVCardField(raw: String): String =
    raw.replace('\r', ' ').replace('\n', ' ').trim().take(120)

  /**
   * Codifica un payload en matriz binaria QR (100 % JVM testeable con ZXing Core).
   */
  fun encodeToBitMatrix(payload: String, sizePx: Int = DEFAULT_QR_SIZE_PX): BitMatrix {
    val safeSize = sizePx.coerceIn(128, 1024)
    val hints =
      mapOf(
        EncodeHintType.CHARACTER_SET to "UTF-8",
        EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
        EncodeHintType.MARGIN to 4,
      )
    return QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, safeSize, safeSize, hints)
  }

  /**
   * Genera un [Bitmap] blanco/negro nítido de alto contraste listo para mostrar, guardar o compartir.
   */
  fun renderQrBitmap(payload: String, sizePx: Int = DEFAULT_QR_SIZE_PX): Bitmap? =
    runCatching {
      val matrix = encodeToBitMatrix(payload, sizePx)
      val width = matrix.width
      val height = matrix.height
      val pixels = IntArray(width * height)
      for (y in 0 until height) {
        val offset = y * width
        for (x in 0 until width) {
          pixels[offset + x] = if (matrix.get(x, y)) AndroidColor.BLACK else AndroidColor.WHITE
        }
      }
      createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
        setPixels(pixels, 0, width, 0, 0, width, height)
      }
    }.getOrNull()

  /**
   * Escribe el código QR como PNG sin pérdida en un flujo de salida (por ejemplo SAF).
   */
  fun writePngToStream(bitmap: Bitmap, outputStream: OutputStream): Boolean =
    runCatching {
      bitmap.compress(Bitmap.CompressFormat.PNG, 100, outputStream)
    }.getOrDefault(false)

  /**
   * Crea un archivo PNG temporal dentro de `cacheDir/shared_media` para compartir vía `FileProvider`.
   */
  fun writeShareablePngFile(context: Context, bitmap: Bitmap): File? =
    runCatching {
      val dir = File(context.cacheDir, SHARED_MEDIA_DIR).apply { if (!exists()) mkdirs() }
      pruneOldShareFiles(dir)
      val outFile = File(dir, "nexttools_qr_${System.currentTimeMillis()}.png")
      FileOutputStream(outFile).use { fos ->
        if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)) return@runCatching null
        fos.flush()
      }
      outFile
    }.getOrNull()

  /**
   * Purga PNG temporales vencidos (más de 10 minutos) y limita el total en caché para evitar
   * residuos persistentes de códigos QR sensibles (por ejemplo, claves Wi-Fi compartidas).
   */
  internal fun pruneOldShareFiles(dir: File, nowMs: Long = System.currentTimeMillis()) {
    val files = dir.listFiles()?.filter { it.isFile } ?: return
    val remaining = mutableListOf<File>()
    for (file in files) {
      val ageMs = nowMs - file.lastModified()
      if (ageMs >= MAX_SHARE_FILE_AGE_MS) {
        runCatching { file.delete() }
      } else {
        remaining.add(file)
      }
    }
    if (remaining.size < MAX_SHARE_FILES) return
    remaining.sortedBy { it.lastModified() }.take(remaining.size - MAX_SHARE_FILES + 1).forEach {
      runCatching { it.delete() }
    }
  }
}
