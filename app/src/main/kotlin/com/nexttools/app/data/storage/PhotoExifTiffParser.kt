package com.nexttools.app.data.storage

import java.nio.charset.StandardCharsets
import java.util.Locale
import kotlin.math.round

/**
 * Metadatos TIFF/EXIF/GPS extraídos de forma binaria segura sin dependencias externas.
 */
internal data class ParsedTiffMetadata(
  val make: String? = null,
  val model: String? = null,
  val software: String? = null,
  val dateTime: String? = null,
  val orientation: Int = 1,
  val latitude: Double? = null,
  val longitude: Double? = null,
  val altitudeMeters: Double? = null,
  val gpsDateTimeUtc: String? = null,
  val artist: String? = null,
  val copyright: String? = null,
  val lensModel: String? = null,
  val cameraSerialOrOwner: String? = null,
  val captureSummary: String? = null,
  val pixelDimensions: String? = null,
  val userComment: String? = null,
)

/**
 * Metadatos extraídos localmente desde un paquete XMP (APP1 `http://ns.adobe.com/xap/`).
 */
internal data class ParsedXmpMetadata(
  val creatorTool: String? = null,
  val cameraMakeModel: String? = null,
  val createDate: String? = null,
  val creator: String? = null,
)

/**
 * Analizador binario TIFF/EXIF/GPS/XMP puro en Kotlin (Little Endian `II` y Big Endian `MM`)
 * con límites estrictos anti-desbordamiento y anti-bucle para archivos malformados.
 */
internal object PhotoExifTiffParser {

  private const val MAX_IFD_ENTRIES = 128
  private const val MAX_XMP_SCAN_BYTES = 32 * 1024

  fun parseTiffBlock(bytes: ByteArray, start: Int, length: Int): ParsedTiffMetadata? {
    if (length < 8 || start < 0 || start + length > bytes.size) return null
    val littleEndian =
      when {
        bytes[start] == 0x49.toByte() && bytes[start + 1] == 0x49.toByte() -> true
        bytes[start] == 0x4D.toByte() && bytes[start + 1] == 0x4D.toByte() -> false
        else -> return null
      }
    if (readU16(bytes, start + 2, littleEndian) != 42) return null
    val ifd0Rel = readU32(bytes, start + 4, littleEndian)
    val ifd0 = readIfdEntries(bytes, start, length, ifd0Rel, littleEndian)

    val make = ifd0[0x010F]?.asAscii
    val model = ifd0[0x0110]?.asAscii
    val software = ifd0[0x0131]?.asAscii
    val artist = ifd0[0x013B]?.asAscii
    val copyright = ifd0[0x8298]?.asAscii
    val description = ifd0[0x010E]?.asAscii
    val orientation = ifd0[0x0112]?.asInt?.takeIf { it in 1..8 } ?: 1
    var dateTime = ifd0[0x0132]?.asAscii
    var lensModel: String? = null
    var captureSummary: String? = null
    var cameraSerialOrOwner: String? = null
    var pixelDimensions: String? = null
    var userComment: String? = description

    val exifPtr = ifd0[0x8769]?.asInt
    if (exifPtr != null && exifPtr > 0) {
      val exifIfd = readIfdEntries(bytes, start, length, exifPtr.toLong(), littleEndian)
      val rawDate = exifIfd[0x9003]?.asAscii ?: exifIfd[0x9004]?.asAscii ?: dateTime
      val tzOffset = exifIfd[0x9011]?.asAscii ?: exifIfd[0x9010]?.asAscii
      dateTime =
        if (rawDate != null && !tzOffset.isNullOrBlank() && !rawDate.contains(tzOffset)) {
          "$rawDate ($tzOffset)"
        } else {
          rawDate
        }
      lensModel = listOfNotNull(exifIfd[0xA433]?.asAscii, exifIfd[0xA434]?.asAscii).distinct().joinToString(" ").ifBlank { null }
      cameraSerialOrOwner =
        listOfNotNull(
          exifIfd[0xA430]?.asAscii?.let { "Propietario: $it" },
          exifIfd[0xA431]?.asAscii?.let { "Serie cuerpo: $it" },
          exifIfd[0xA435]?.asAscii?.let { "Serie lente: $it" },
        ).joinToString(" • ").ifBlank { null }
      captureSummary = formatCaptureSummary(exifIfd)
      val pxW = exifIfd[0xA002]?.asInt?.takeIf { it in 16..100_000 }
      val pxH = exifIfd[0xA003]?.asInt?.takeIf { it in 16..100_000 }
      if (pxW != null && pxH != null) pixelDimensions = "$pxW × $pxH px"
      val exifComment = exifIfd[0x9286]?.asAscii
      if (!exifComment.isNullOrBlank()) userComment = exifComment
    }

    var lat: Double? = null
    var lon: Double? = null
    var altMeters: Double? = null
    var gpsDateTimeUtc: String? = null
    val gpsPtr = ifd0[0x8825]?.asInt
    if (gpsPtr != null && gpsPtr > 0) {
      val gpsIfd = readIfdEntries(bytes, start, length, gpsPtr.toLong(), littleEndian)
      val latRef = gpsIfd[0x0001]?.asAscii?.uppercase(Locale.ROOT)
      val latVals = gpsIfd[0x0002]?.asRationals
      val lonRef = gpsIfd[0x0003]?.asAscii?.uppercase(Locale.ROOT)
      val lonVals = gpsIfd[0x0004]?.asRationals
      val altRef = gpsIfd[0x0005]?.asInt ?: 0
      val altVal = gpsIfd[0x0006]?.asRationals?.firstOrNull()
      lat = decodeGpsCoordinate(latVals, latRef == "S", maxAbs = 90.0)
      lon = decodeGpsCoordinate(lonVals, lonRef == "W", maxAbs = 180.0)
      if (altVal != null && altVal.isFinite() && altVal in 0.0..20_000.0) {
        altMeters = if (altRef == 1) -altVal else altVal
      }
      gpsDateTimeUtc = formatGpsTimestamp(gpsIfd[0x001D]?.asAscii, gpsIfd[0x0007]?.asRationals)
    }

    return ParsedTiffMetadata(
      make = make,
      model = model,
      software = software,
      dateTime = dateTime,
      orientation = orientation,
      latitude = lat,
      longitude = lon,
      altitudeMeters = altMeters,
      gpsDateTimeUtc = gpsDateTimeUtc,
      artist = artist,
      copyright = copyright,
      lensModel = lensModel,
      cameraSerialOrOwner = cameraSerialOrOwner,
      captureSummary = captureSummary,
      pixelDimensions = pixelDimensions,
      userComment = userComment,
    )
  }

  /**
   * Extrae campos clave de paquetes XMP sin librerías XML externas, distinguiendo software/edición de cámara.
   */
  fun parseXmpSnippet(bytes: ByteArray, offset: Int, length: Int): ParsedXmpMetadata? {
    if (offset < 0 || length <= 0 || offset + length > bytes.size) return null
    val text = String(bytes, offset, length.coerceAtMost(MAX_XMP_SCAN_BYTES), StandardCharsets.UTF_8)
    val tool = extractXmpValue(text, "xmp:CreatorTool")
    val make = extractXmpValue(text, "tiff:Make")
    val model = extractXmpValue(text, "tiff:Model")
    val createDate = extractXmpValue(text, "xmp:CreateDate") ?: extractXmpValue(text, "photoshop:DateCreated")
    val creator = extractXmpValue(text, "dc:creator")
    val cam = listOfNotNull(make, model).distinct().joinToString(" ").ifBlank { null }
    if (listOfNotNull(tool, cam, createDate, creator).isEmpty()) return null
    return ParsedXmpMetadata(creatorTool = tool, cameraMakeModel = cam, createDate = createDate, creator = creator)
  }

  /**
   * Clarifica etiquetas de software frecuentes en Android/Google Fotos (ej. "Picasa") para no confundir al usuario.
   */
  fun formatSoftwareLabel(raw: String): String {
    val clean = raw.trim()
    return when {
      clean.equals("Picasa", ignoreCase = true) -> "Picasa (etiqueta heredada de Google Fotos / galería)"
      clean.startsWith("HDR+", ignoreCase = true) -> "$clean (procesado de cámara)"
      else -> "$clean (etiqueta en archivo)"
    }
  }

  private fun extractXmpValue(xml: String, tagName: String): String? {
    val attrRegex = Regex("$tagName\\s*=\\s*\"([^\"]{1,100})\"")
    attrRegex.find(xml)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
    val elemRegex = Regex("""<$tagName[^>]*>([^<]{1,100})</$tagName>""")
    return elemRegex.find(xml)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
  }

  private fun formatGpsTimestamp(dateStamp: String?, timeVals: List<Double>?): String? {
    val timeStr =
      timeVals?.takeIf { it.size >= 3 }?.let { vals ->
        val h = vals[0].toInt().coerceIn(0, 23)
        val m = vals[1].toInt().coerceIn(0, 59)
        val s = vals[2].toInt().coerceIn(0, 59)
        String.format(Locale.US, "%02d:%02d:%02d UTC", h, m, s)
      }
    return listOfNotNull(dateStamp?.trim()?.ifBlank { null }, timeStr).joinToString(" ").ifBlank { null }
  }

  private fun formatCaptureSummary(exifIfd: Map<Int, TiffTagValue>): String? {
    val parts = mutableListOf<String>()
    exifIfd[0x829D]?.asRationals?.firstOrNull()?.takeIf { it in 0.7..64.0 }?.let { f ->
      parts.add(String.format(Locale.US, "f/%.1f", f))
    }
    exifIfd[0x829A]?.asRationals?.firstOrNull()?.takeIf { it > 0.0 && it <= 60.0 }?.let { exp ->
      val label =
        if (exp < 1.0) "1/${round(1.0 / exp).toInt().coerceAtLeast(1)} s"
        else String.format(Locale.US, "%.1f s", exp)
      parts.add(label)
    }
    exifIfd[0x8827]?.asInt?.takeIf { it in 25..204_800 }?.let { iso -> parts.add("ISO $iso") }
    exifIfd[0x920A]?.asRationals?.firstOrNull()?.takeIf { it in 1.0..2_000.0 }?.let { fl ->
      parts.add(String.format(Locale.US, "%.0f mm", fl))
    }
    exifIfd[0x9204]?.asRationals?.firstOrNull()?.takeIf { it in -5.0..5.0 && it != 0.0 }?.let { ev ->
      parts.add(String.format(Locale.US, "%+.1f EV", ev))
    }
    return parts.joinToString(" • ").ifBlank { null }
  }

  private data class TiffTagValue(
    val asAscii: String? = null,
    val asInt: Int? = null,
    val asRationals: List<Double>? = null,
  )

  private fun readIfdEntries(
    bytes: ByteArray,
    tiffStart: Int,
    tiffLen: Int,
    relOffset: Long,
    littleEndian: Boolean,
  ): Map<Int, TiffTagValue> {
    if (relOffset < 0 || relOffset + 2 > tiffLen) return emptyMap()
    val base = tiffStart + relOffset.toInt()
    val count = readU16(bytes, base, littleEndian).coerceAtMost(MAX_IFD_ENTRIES)
    val result = HashMap<Int, TiffTagValue>(count)
    for (i in 0 until count) {
      val entryPos = base + 2 + i * 12
      if (entryPos + 12 > tiffStart + tiffLen) break
      val tag = readU16(bytes, entryPos, littleEndian)
      val type = readU16(bytes, entryPos + 2, littleEndian)
      val valueCount = readU32(bytes, entryPos + 4, littleEndian).toInt()
      if (valueCount <= 0 || valueCount > 1024) continue
      val unitSize = tiffTypeByteSize(type)
      if (unitSize == 0) continue
      val totalBytes = valueCount * unitSize
      val valueOffset = resolveValueOffset(bytes, tiffStart, tiffLen, entryPos, totalBytes, littleEndian) ?: continue
      parseTagValue(bytes, type, valueCount, totalBytes, valueOffset, littleEndian)?.let { result[tag] = it }
    }
    return result
  }

  private fun resolveValueOffset(
    bytes: ByteArray,
    tiffStart: Int,
    tiffLen: Int,
    entryPos: Int,
    totalBytes: Int,
    littleEndian: Boolean,
  ): Int? {
    if (totalBytes <= 4) return entryPos + 8
    val ptr = readU32(bytes, entryPos + 8, littleEndian)
    return if (ptr < 0 || ptr + totalBytes > tiffLen) null else tiffStart + ptr.toInt()
  }

  private fun parseTagValue(
    bytes: ByteArray,
    type: Int,
    valueCount: Int,
    totalBytes: Int,
    valueOffset: Int,
    littleEndian: Boolean,
  ): TiffTagValue? =
    when (type) {
      1 -> TiffTagValue(asInt = bytes[valueOffset].toInt() and 0xFF)
      2 -> {
        val text = String(bytes, valueOffset, totalBytes, StandardCharsets.UTF_8).trim('\u0000', ' ')
        if (text.isNotEmpty()) TiffTagValue(asAscii = text) else null
      }
      3 -> TiffTagValue(asInt = readU16(bytes, valueOffset, littleEndian))
      4 -> TiffTagValue(asInt = readU32(bytes, valueOffset, littleEndian).toInt())
      5 -> parseRationals(bytes, valueCount, valueOffset, littleEndian, signed = false)
      7 -> parseExifUserComment(bytes, valueOffset, totalBytes)
      10 -> parseRationals(bytes, valueCount, valueOffset, littleEndian, signed = true)
      else -> null
    }

  private fun parseRationals(
    bytes: ByteArray,
    valueCount: Int,
    valueOffset: Int,
    littleEndian: Boolean,
    signed: Boolean,
  ): TiffTagValue? {
    val list = ArrayList<Double>(valueCount.coerceAtMost(6))
    for (r in 0 until valueCount.coerceAtMost(6)) {
      val num =
        if (signed) readU32(bytes, valueOffset + r * 8, littleEndian).toInt().toDouble()
        else readU32(bytes, valueOffset + r * 8, littleEndian).toDouble()
      val den =
        if (signed) readU32(bytes, valueOffset + r * 8 + 4, littleEndian).toInt().toDouble()
        else readU32(bytes, valueOffset + r * 8 + 4, littleEndian).toDouble()
      if (den != 0.0) list.add(num / den)
    }
    return if (list.isNotEmpty()) TiffTagValue(asRationals = list) else null
  }

  private fun parseExifUserComment(bytes: ByteArray, offset: Int, totalBytes: Int): TiffTagValue? {
    if (totalBytes <= 8) return null
    val prefix = String(bytes, offset, 8, StandardCharsets.US_ASCII)
    val payloadLen = (totalBytes - 8).coerceAtMost(120)
    val decoded =
      when {
        prefix.startsWith("ASCII") -> String(bytes, offset + 8, payloadLen, StandardCharsets.UTF_8)
        prefix.startsWith("UNICODE") -> String(bytes, offset + 8, payloadLen, StandardCharsets.UTF_16)
        else -> return null
      }
    val clean = decoded.filter { it >= ' ' }.trim().take(90)
    return if (clean.isNotEmpty()) TiffTagValue(asAscii = clean) else null
  }

  private fun decodeGpsCoordinate(dms: List<Double>?, negative: Boolean, maxAbs: Double): Double? {
    if (dms == null || dms.size < 3) return null
    val coord = dms[0] + dms[1] / 60.0 + dms[2] / 3600.0
    if (!coord.isFinite() || coord < 0.0 || coord > maxAbs) return null
    return if (negative) -coord else coord
  }

  fun tiffTypeByteSize(type: Int): Int =
    when (type) {
      1, 2, 7 -> 1
      3 -> 2
      4 -> 4
      5, 10 -> 8
      else -> 0
    }

  fun readU16Be(bytes: ByteArray, pos: Int): Int =
    ((bytes[pos].toInt() and 0xFF) shl 8) or (bytes[pos + 1].toInt() and 0xFF)

  fun readU16(bytes: ByteArray, pos: Int, littleEndian: Boolean): Int =
    if (littleEndian) {
      (bytes[pos].toInt() and 0xFF) or ((bytes[pos + 1].toInt() and 0xFF) shl 8)
    } else {
      readU16Be(bytes, pos)
    }

  fun readU32(bytes: ByteArray, pos: Int, littleEndian: Boolean): Long {
    val b0 = (bytes[pos].toInt() and 0xFF).toLong()
    val b1 = (bytes[pos + 1].toInt() and 0xFF).toLong()
    val b2 = (bytes[pos + 2].toInt() and 0xFF).toLong()
    val b3 = (bytes[pos + 3].toInt() and 0xFF).toLong()
    return if (littleEndian) {
      b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)
    } else {
      (b0 shl 24) or (b1 shl 16) or (b2 shl 8) or b3
    }
  }

  fun readI32Be(bytes: ByteArray, pos: Int): Int = readU32(bytes, pos, littleEndian = false).toInt()
  fun readI32Le(bytes: ByteArray, pos: Int): Int = readU32(bytes, pos, littleEndian = true).toInt()
}
