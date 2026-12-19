package com.nexttools.app.data.storage

import androidx.compose.runtime.Immutable
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.CRC32

/**
 * Opciones granulares para decidir qué metadatos borrar localmente antes de guardar o compartir una foto.
 * Por defecto borra todo (GPS, cámara, fecha y software/comentarios) para máxima privacidad.
 */
@Immutable
data class PhotoMetadataCleanOptions(
  val removeGps: Boolean = true,
  val removeCamera: Boolean = true,
  val removeDate: Boolean = true,
  val removeSoftwareAndOther: Boolean = true,
) {
  val removeAll: Boolean
    get() = listOf(removeGps, removeCamera, removeDate, removeSoftwareAndOther).all { it }

  val hasAnySelection: Boolean
    get() = listOf(removeGps, removeCamera, removeDate, removeSoftwareAndOther).any { it }

  /** Resumen legible en español cotidiano de los elementos que serán borrados. */
  fun describeActiveTargets(): String {
    if (removeAll) return "GPS, cámara, fecha y metadatos ocultos"
    val targets =
      buildList {
        if (removeGps) add("GPS")
        if (removeCamera) add("cámara y lente")
        if (removeDate) add("fecha y hora")
        if (removeSoftwareAndOther) add("software, autor y comentarios")
      }
    return targets.joinToString(", ").ifBlank { "ningún metadato seleccionado" }
  }
}

/**
 * Resultado verificado localmente (antes y después) tras limpiar una fotografía en el dispositivo.
 */
@Immutable
class PhotoCleanVerificationResult(
  val cleanedBytes: ByteArray,
  val beforeReport: PhotoExifAuditReport,
  val afterReport: PhotoExifAuditReport,
  val bytesRemoved: Long,
  val verificationSummary: String,
)

/**
 * Sanitizador binario 100 % local y sin pérdida visual para borrado selectivo o total de metadatos
 * JPEG (EXIF/GPS/XMP/IPTC/COM) y PNG (`eXIf`/`tEXt`/`iTXt`/`zTXt`/`tIME` con recálculo CRC-32).
 *
 * En modo selectivo sobrescribe en el lugar con ceros (`0x00`) los valores binarios de cada etiqueta
 * seleccionada (GPS, cámara, fecha o software/autor) para que ni un editor hexadecimal pueda recuperarlos.
 */
object PhotoExifSelectiveSanitizer {

  private const val MAX_IFD_ENTRIES = 128
  private val PNG_SIGNATURE = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)

  private val CAMERA_IFD0_TAGS = setOf(0x010F, 0x0110)
  private val CAMERA_EXIF_TAGS = setOf(0xA430, 0xA431, 0xA433, 0xA434, 0xA435)
  private val DATE_IFD0_TAGS = setOf(0x0132)
  private val DATE_EXIF_TAGS = setOf(0x9003, 0x9004, 0x9010, 0x9011, 0x9012, 0x9290, 0x9291, 0x9292)
  private val DATE_GPS_TAGS = setOf(0x0007, 0x001D)
  private val SOFTWARE_IFD0_TAGS = setOf(0x010E, 0x0131, 0x013B, 0x8298)
  private val SOFTWARE_EXIF_TAGS = setOf(0x9286)
  private val EXTRA_JPEG_META_MARKERS = setOf(0xEC, 0xED, 0xFE)

  /**
   * Limpia los bytes de una foto JPEG o PNG según [options] y re-audita automáticamente el resultado
   * en memoria para garantizar la eliminación efectiva antes de guardar o compartir.
   */
  fun cleanAndVerifyBytes(
    rawBytes: ByteArray,
    options: PhotoMetadataCleanOptions = PhotoMetadataCleanOptions(),
  ): PhotoCleanVerificationResult? {
    if (!options.hasAnySelection) return null
    val before = PhotoExifPrivacyEngine.inspectBytes(rawBytes)
    val cleaned =
      when {
        isJpeg(rawBytes) -> sanitizeJpegSelectively(rawBytes, options)
        isPng(rawBytes) -> sanitizePngSelectively(rawBytes, options)
        else -> null
      } ?: return null
    val after = PhotoExifPrivacyEngine.inspectBytes(cleaned)
    val removedBytes = (rawBytes.size.toLong() - cleaned.size.toLong()).coerceAtLeast(0L)
    val summary = buildVerificationSummary(options, after, removedBytes)
    return PhotoCleanVerificationResult(
      cleanedBytes = cleaned,
      beforeReport = before,
      afterReport = after,
      bytesRemoved = removedBytes,
      verificationSummary = summary,
    )
  }

  /**
   * Sanitiza un archivo JPEG de forma binaria sin pérdida visual respetando la selección [options].
   */
  fun sanitizeJpegSelectively(
    bytes: ByteArray,
    options: PhotoMetadataCleanOptions,
  ): ByteArray? {
    if (!isJpeg(bytes)) return null
    if (options.removeAll) return PhotoExifPrivacyEngine.stripJpegMetadataLossless(bytes)
    if (!options.hasAnySelection) return bytes.copyOf()

    val out = ByteArrayOutputStream(bytes.size)
    out.write(0xFF)
    out.write(0xD8)
    var pos = 2
    while (pos + 1 < bytes.size) {
      if ((bytes[pos].toInt() and 0xFF) != 0xFF) return null
      while (pos < bytes.size && (bytes[pos].toInt() and 0xFF) == 0xFF) pos++
      if (pos >= bytes.size) break
      val marker = bytes[pos].toInt() and 0xFF
      pos++
      if (marker == 0xD9) {
        out.write(0xFF)
        out.write(0xD9)
        return out.toByteArray()
      }
      if (marker == 0xDA) {
        out.write(0xFF)
        out.write(0xDA)
        out.write(bytes, pos, bytes.size - pos)
        return out.toByteArray()
      }
      if (marker == 0x01 || marker in 0xD0..0xD7) {
        out.write(0xFF)
        out.write(marker)
        continue
      }
      if (pos + 1 >= bytes.size) return null
      val segLen = PhotoExifTiffParser.readU16Be(bytes, pos)
      if (segLen < 2 || pos + segLen > bytes.size) return null
      val dataStart = pos + 2
      val dataLen = segLen - 2
      writeSanitizedJpegSegment(out, bytes, marker, pos, segLen, dataStart, dataLen, options)
      pos += segLen
    }
    return out.toByteArray()
  }

  private fun writeSanitizedJpegSegment(
    out: ByteArrayOutputStream,
    bytes: ByteArray,
    marker: Int,
    pos: Int,
    segLen: Int,
    dataStart: Int,
    dataLen: Int,
    options: PhotoMetadataCleanOptions,
  ) {
    if (marker == 0xE1 && dataLen >= 6 && matchesAscii(bytes, dataStart, "Exif\u0000\u0000")) {
      val payloadCopy = bytes.copyOfRange(pos, pos + segLen)
      wipeSelectedTiffFields(payloadCopy, tiffStart = 8, tiffLen = payloadCopy.size - 8, options = options)
      out.write(0xFF)
      out.write(marker)
      out.write(payloadCopy)
      return
    }
    val isXmp = marker == 0xE1 && dataLen >= 28 && matchesAscii(bytes, dataStart, "http://ns.adobe.com/xap/")
    val dropBySoftware = options.removeSoftwareAndOther && (marker in EXTRA_JPEG_META_MARKERS || isXmp)
    val removeCoreFields = options.removeCamera || options.removeDate || options.removeGps
    val dropXmpByFields = isXmp && removeCoreFields
    if (!dropBySoftware && !dropXmpByFields) {
      out.write(0xFF)
      out.write(marker)
      out.write(bytes, pos, segLen)
    }
  }

  /**
   * Sanitiza un archivo PNG de forma binaria sin pérdida visual recalculando CRC-32 en `eXIf` si se edita.
   */
  fun sanitizePngSelectively(
    bytes: ByteArray,
    options: PhotoMetadataCleanOptions,
  ): ByteArray? {
    if (!isPng(bytes)) return null
    if (options.removeAll) return PhotoExifPrivacyEngine.stripPngMetadataLossless(bytes)
    if (!options.hasAnySelection) return bytes.copyOf()

    val out = ByteArrayOutputStream(bytes.size)
    out.write(PNG_SIGNATURE)
    var pos = 8
    while (pos + 12 <= bytes.size) {
      val len = PhotoExifTiffParser.readI32Be(bytes, pos)
      if (len < 0 || pos.toLong() + 12L + len.toLong() > bytes.size.toLong()) return null
      val type = String(bytes, pos + 4, 4, StandardCharsets.US_ASCII)
      val totalChunk = 12 + len
      when {
        type == "tIME" && options.removeDate -> Unit
        type in setOf("tEXt", "iTXt", "zTXt") && options.removeSoftwareAndOther -> Unit
        type == "eXIf" -> {
          val exifPayload = bytes.copyOfRange(pos + 8, pos + 8 + len)
          wipeSelectedTiffFields(exifPayload, tiffStart = 0, tiffLen = exifPayload.size, options = options)
          writePngChunkWithCrc(out, "eXIf", exifPayload)
        }
        else -> out.write(bytes, pos, totalChunk)
      }
      pos += totalChunk
      if (type == "IEND") break
    }
    return out.toByteArray()
  }

  /**
   * Sobrescribe en el lugar con ceros (`0x00`) las etiquetas TIFF/EXIF/GPS elegidas por el usuario,
   * manteniendo intactos los desplazamientos y la orientación física de la imagen.
   */
  internal fun wipeSelectedTiffFields(
    buf: ByteArray,
    tiffStart: Int,
    tiffLen: Int,
    options: PhotoMetadataCleanOptions,
  ) {
    if (tiffLen < 8 || tiffStart < 0 || tiffStart + tiffLen > buf.size) return
    val littleEndian =
      when {
        buf[tiffStart] == 0x49.toByte() && buf[tiffStart + 1] == 0x49.toByte() -> true
        buf[tiffStart] == 0x4D.toByte() && buf[tiffStart + 1] == 0x4D.toByte() -> false
        else -> return
      }
    if (PhotoExifTiffParser.readU16(buf, tiffStart + 2, littleEndian) != 42) return
    val ifd0Rel = PhotoExifTiffParser.readU32(buf, tiffStart + 4, littleEndian)

    val ifd0TagsToWipe =
      buildSet {
        if (options.removeCamera) addAll(CAMERA_IFD0_TAGS)
        if (options.removeDate) addAll(DATE_IFD0_TAGS)
        if (options.removeSoftwareAndOther) addAll(SOFTWARE_IFD0_TAGS)
      }
    val exifTagsToWipe =
      buildSet {
        if (options.removeCamera) addAll(CAMERA_EXIF_TAGS)
        if (options.removeDate) addAll(DATE_EXIF_TAGS)
        if (options.removeSoftwareAndOther) addAll(SOFTWARE_EXIF_TAGS)
      }

    var exifPtr: Long? = null
    var gpsPtr: Long? = null
    var gpsPointerEntryPos: Int? = null

    forEachIfdEntry(buf, tiffStart, tiffLen, ifd0Rel, littleEndian) { entryPos, tag, _, _, valueOffset, totalBytes ->
      when (tag) {
        0x8769 -> exifPtr = PhotoExifTiffParser.readU32(buf, entryPos + 8, littleEndian)
        0x8825 -> {
          gpsPtr = PhotoExifTiffParser.readU32(buf, entryPos + 8, littleEndian)
          gpsPointerEntryPos = entryPos
        }
        in ifd0TagsToWipe -> wipeEntryPayloadAndZeroCount(buf, entryPos, valueOffset, totalBytes)
      }
    }

    exifPtr?.takeIf { it > 0L }?.let { ptr ->
      forEachIfdEntry(buf, tiffStart, tiffLen, ptr, littleEndian) { entryPos, tag, _, _, valueOffset, totalBytes ->
        if (tag in exifTagsToWipe) {
          wipeEntryPayloadAndZeroCount(buf, entryPos, valueOffset, totalBytes)
        }
      }
    }

    gpsPtr?.takeIf { it > 0L }?.let { ptr ->
      forEachIfdEntry(buf, tiffStart, tiffLen, ptr, littleEndian) { entryPos, tag, _, _, valueOffset, totalBytes ->
        if (options.removeGps || (options.removeDate && tag in DATE_GPS_TAGS)) {
          wipeEntryPayloadAndZeroCount(buf, entryPos, valueOffset, totalBytes)
        }
      }
      if (options.removeGps) {
        gpsPointerEntryPos?.let { entryPos ->
          for (i in 4 until 12) buf[entryPos + i] = 0
        }
      }
    }
  }

  private inline fun forEachIfdEntry(
    buf: ByteArray,
    tiffStart: Int,
    tiffLen: Int,
    relOffset: Long,
    littleEndian: Boolean,
    action: (entryPos: Int, tag: Int, type: Int, count: Int, valueOffset: Int?, totalBytes: Int) -> Unit,
  ) {
    if (relOffset < 0 || relOffset + 2 > tiffLen) return
    val base = tiffStart + relOffset.toInt()
    val count = PhotoExifTiffParser.readU16(buf, base, littleEndian).coerceAtMost(MAX_IFD_ENTRIES)
    for (i in 0 until count) {
      val entryPos = base + 2 + i * 12
      if (entryPos + 12 > tiffStart + tiffLen) break
      val tag = PhotoExifTiffParser.readU16(buf, entryPos, littleEndian)
      val type = PhotoExifTiffParser.readU16(buf, entryPos + 2, littleEndian)
      val valueCount = PhotoExifTiffParser.readU32(buf, entryPos + 4, littleEndian).toInt()
      val unitSize = PhotoExifTiffParser.tiffTypeByteSize(type)
      val totalBytes = if (valueCount in 1..4096 && unitSize > 0) valueCount * unitSize else 0
      val valueOffset =
        if (totalBytes in 1..4) {
          entryPos + 8
        } else if (totalBytes > 4) {
          val ptr = PhotoExifTiffParser.readU32(buf, entryPos + 8, littleEndian)
          if (ptr >= 0 && ptr + totalBytes <= tiffLen) tiffStart + ptr.toInt() else null
        } else {
          null
        }
      action(entryPos, tag, type, valueCount, valueOffset, totalBytes)
    }
  }

  private fun wipeEntryPayloadAndZeroCount(
    buf: ByteArray,
    entryPos: Int,
    valueOffset: Int?,
    totalBytes: Int,
  ) {
    if (valueOffset != null && totalBytes > 0 && valueOffset + totalBytes <= buf.size) {
      for (i in 0 until totalBytes) buf[valueOffset + i] = 0
    }
    // Anula el conteo y valor inline para que ningún lector reconstruya la etiqueta borrada
    for (i in 4 until 12) buf[entryPos + i] = 0
  }

  private fun writePngChunkWithCrc(out: ByteArrayOutputStream, type: String, payload: ByteArray) {
    val typeBytes = type.toByteArray(StandardCharsets.US_ASCII)
    writeI32Be(out, payload.size)
    out.write(typeBytes)
    out.write(payload)
    val crc = CRC32().apply {
      update(typeBytes)
      update(payload)
    }.value.toInt()
    writeI32Be(out, crc)
  }

  private fun writeI32Be(out: ByteArrayOutputStream, value: Int) {
    out.write((value ushr 24) and 0xFF)
    out.write((value ushr 16) and 0xFF)
    out.write((value ushr 8) and 0xFF)
    out.write(value and 0xFF)
  }

  private fun buildVerificationSummary(
    options: PhotoMetadataCleanOptions,
    after: PhotoExifAuditReport,
    bytesRemoved: Long,
  ): String {
    val checks =
      buildList {
        if (options.removeGps && !after.hasGpsLocation) add("GPS borrado")
        if (options.removeCamera && after.cameraMakeModel == null) add("Cámara borrada")
        if (options.removeDate && after.dateTimeOriginal == null && after.gpsDateTimeUtc == null) add("Fecha borrada")
        if (options.removeSoftwareAndOther && after.software == null && after.embeddedCommentPreview == null) {
          add("Software y comentarios borrados")
        }
      }
    val base = if (checks.isNotEmpty()) checks.joinToString(" • ") else "Limpieza local completada"
    return if (bytesRemoved > 0L) "$base ($bytesRemoved B eliminados)" else base
  }

  internal fun isJpeg(bytes: ByteArray): Boolean =
    bytes.size >= 4 && (bytes[0].toInt() and 0xFF) == 0xFF && (bytes[1].toInt() and 0xFF) == 0xD8

  internal fun isPng(bytes: ByteArray): Boolean =
    bytes.size >= 8 && (0 until 8).all { bytes[it] == PNG_SIGNATURE[it] }

  internal fun matchesAscii(bytes: ByteArray, offset: Int, target: String): Boolean {
    if (offset < 0 || offset + target.length > bytes.size) return false
    for (i in target.indices) {
      if ((bytes[offset + i].toInt() and 0xFF) != target[i].code) return false
    }
    return true
  }
}
