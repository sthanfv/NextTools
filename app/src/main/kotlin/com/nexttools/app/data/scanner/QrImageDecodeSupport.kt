package com.nexttools.app.data.scanner

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import androidx.core.graphics.scale

/**
 * Utilidades seguras de decodificación de imágenes y planos YUV para el escáner QR/Barras:
 * - Submuestreo previo en galería para impedir OutOfMemoryError en fotos de 12–108 MP.
 * - Compactación y rotación eficiente del plano Y (YUV_420_888) de CameraX.
 */
object QrImageDecodeSupport {

  const val DEFAULT_MAX_GALLERY_SIDE = 1400

  /**
   * Calcula un factor potencia de 2 (inSampleSize) para decodificar imágenes grandes sin desbordar RAM.
   */
  fun calculateSampleSize(rawWidth: Int, rawHeight: Int, maxSide: Int = DEFAULT_MAX_GALLERY_SIDE): Int {
    if (rawWidth <= 0 || rawHeight <= 0 || maxSide <= 0) return 1
    var sampleSize = 1
    var halfW = rawWidth
    var halfH = rawHeight
    while (maxOf(halfW, halfH) > maxSide) {
      sampleSize *= 2
      halfW /= 2
      halfH /= 2
    }
    return sampleSize.coerceAtLeast(1)
  }

  /**
   * Decodifica una imagen seleccionada de galería aplicando reducción de tamaño antes de asignar píxeles.
   */
  fun decodeGalleryBitmapSafely(
    contentResolver: ContentResolver,
    uri: Uri,
    maxSide: Int = DEFAULT_MAX_GALLERY_SIDE,
  ): Bitmap? {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      val decoded =
        runCatching {
          val source = ImageDecoder.createSource(contentResolver, uri)
          ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.isMutableRequired = false
            val w = info.size.width
            val h = info.size.height
            val maxCurrent = maxOf(w, h)
            if (maxCurrent > maxSide && maxCurrent > 0) {
              val ratio = maxSide.toFloat() / maxCurrent.toFloat()
              decoder.setTargetSize(
                (w * ratio).toInt().coerceAtLeast(1),
                (h * ratio).toInt().coerceAtLeast(1),
              )
            }
          }
        }.getOrNull()
      if (decoded != null) return decoded
    }
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    val decodeOpts =
      BitmapFactory.Options().apply {
        inSampleSize = calculateSampleSize(bounds.outWidth, bounds.outHeight, maxSide)
        inPreferredConfig = Bitmap.Config.ARGB_8888
      }
    return contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, decodeOpts) }
  }

  fun compactYPlane(yBytes: ByteArray, width: Int, height: Int, rowStride: Int): ByteArray {
    val expected = width * height
    if (rowStride == width && yBytes.size >= expected) {
      return if (yBytes.size == expected) yBytes else yBytes.copyOf(expected)
    }
    val out = ByteArray(expected)
    for (row in 0 until height) {
      val srcOffset = row * rowStride
      val copyLen = minOf(width, yBytes.size - srcOffset)
      if (copyLen > 0) System.arraycopy(yBytes, srcOffset, out, row * width, copyLen)
    }
    return out
  }

  fun rotateYPlane(data: ByteArray, width: Int, height: Int, degrees: Int): Triple<ByteArray, Int, Int> =
    when ((degrees % 360 + 360) % 360) {
      90 -> {
        val out = ByteArray(width * height)
        var i = 0
        for (x in 0 until width) {
          for (y in height - 1 downTo 0) {
            out[i++] = data[y * width + x]
          }
        }
        Triple(out, height, width)
      }
      180 -> {
        val total = minOf(data.size, width * height)
        val out = ByteArray(width * height)
        for (idx in 0 until total) out[total - 1 - idx] = data[idx]
        Triple(out, width, height)
      }
      270 -> {
        val out = ByteArray(width * height)
        var i = 0
        for (x in width - 1 downTo 0) {
          for (y in 0 until height) {
            out[i++] = data[y * width + x]
          }
        }
        Triple(out, height, width)
      }
      else -> Triple(data, width, height)
    }

  fun scaleDownIfNeeded(bitmap: Bitmap, maxSide: Int): Bitmap {
    val maxCurrent = maxOf(bitmap.width, bitmap.height)
    if (maxCurrent <= maxSide) return bitmap
    val ratio = maxSide.toFloat() / maxCurrent.toFloat()
    val newW = (bitmap.width * ratio).toInt().coerceAtLeast(1)
    val newH = (bitmap.height * ratio).toInt().coerceAtLeast(1)
    return bitmap.scale(newW, newH)
  }
}
