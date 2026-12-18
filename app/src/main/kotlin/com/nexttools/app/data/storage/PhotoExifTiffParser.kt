package com.nexttools.app.data.storage

import java.nio.charset.StandardCharsets
import java.util.Locale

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
)

/**
 * Analizador binario TIFF/EXIF/GPS puro en Kotlin (Little Endian `II` y Big Endian `MM`)
 * con límites estrictos anti-desbordamiento y anti-bucle para archivos malformados.
 */
internal object PhotoExifTiffParser {

  private const val MAX_IFD_ENTRIES = 128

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
    val orientation = ifd0[0x0112]?.asInt?.takeIf { it in 1..8 } ?: 1
    var dateTime = ifd0[0x0132]?.asAscii

    val exifPtr = ifd0[0x8769]?.asInt
    if (exifPtr != null && exifPtr > 0) {
      val exifIfd = readIfdEntries(bytes, start, length, exifPtr.toLong(), littleEndian)
      dateTime = exifIfd[0x9003]?.asAscii ?: exifIfd[0x9004]?.asAscii ?: dateTime
    }

    var lat: Double? = null
    var lon: Double? = null
    val gpsPtr = ifd0[0x8825]?.asInt
    if (gpsPtr != null && gpsPtr > 0) {
      val gpsIfd = readIfdEntries(bytes, start, length, gpsPtr.toLong(), littleEndian)
      val latRef = gpsIfd[0x0001]?.asAscii?.uppercase(Locale.ROOT)
      val latVals = gpsIfd[0x0002]?.asRationals
      val lonRef = gpsIfd[0x0003]?.asAscii?.uppercase(Locale.ROOT)
      val lonVals = gpsIfd[0x0004]?.asRationals
      lat = decodeGpsCoordinate(latVals, latRef == "S", maxAbs = 90.0)
      lon = decodeGpsCoordinate(lonVals, lonRef == "W", maxAbs = 180.0)
    }

    return ParsedTiffMetadata(make, model, software, dateTime, orientation, lat, lon)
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
      2 -> {
        val text = String(bytes, valueOffset, totalBytes, StandardCharsets.UTF_8).trim('\u0000', ' ')
        if (text.isNotEmpty()) TiffTagValue(asAscii = text) else null
      }
      3 -> TiffTagValue(asInt = readU16(bytes, valueOffset, littleEndian))
      4 -> TiffTagValue(asInt = readU32(bytes, valueOffset, littleEndian).toInt())
      5 -> {
        val list = ArrayList<Double>(valueCount.coerceAtMost(6))
        for (r in 0 until valueCount.coerceAtMost(6)) {
          val num = readU32(bytes, valueOffset + r * 8, littleEndian).toDouble()
          val den = readU32(bytes, valueOffset + r * 8 + 4, littleEndian).toDouble()
          if (den != 0.0) list.add(num / den)
        }
        if (list.isNotEmpty()) TiffTagValue(asRationals = list) else null
      }
      else -> null
    }

  private fun decodeGpsCoordinate(dms: List<Double>?, negative: Boolean, maxAbs: Double): Double? {
    if (dms == null || dms.size < 3) return null
    val coord = dms[0] + dms[1] / 60.0 + dms[2] / 3600.0
    if (!coord.isFinite() || coord < 0.0 || coord > maxAbs) return null
    return if (negative) -coord else coord
  }

  private fun tiffTypeByteSize(type: Int): Int =
    when (type) {
      1, 2 -> 1
      3 -> 2
      4 -> 4
      5 -> 8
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
