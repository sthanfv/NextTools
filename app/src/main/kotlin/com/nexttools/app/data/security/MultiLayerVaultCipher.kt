package com.nexttools.app.data.security

import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Arrays
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Motor criptográfico multicapa 100 % offline («Doble Candado» NX2) inspirado en el principio
 * de múltiples rotores y tablero de conexiones independiente, implementado exclusivamente con
 * primitivas auditadas de la plataforma Android/Linux:
 *
 * 1. Derivación endurecida `PBKDF2-HMAC-SHA256` (`250 000` iteraciones) con sal CSPRNG de 24 bytes
 *    y mezcla opcional de una segunda llave secreta independiente vía `HMAC-SHA256`.
 * 2. Separación criptográfica en 3 subclaves de 256 bits (`K_interna`, `K_externa`, `K_sello`).
 * 3. Relleno aleatorio en bloques de 64 bytes que oculta la longitud real del mensaje original.
 * 4. Cifrado en cascada de doble capa (`AES-256-CBC` interno + `AES-256-GCM` externo con AAD)
 *    más sello `HMAC-SHA256` de compromiso de clave verificado en tiempo constante antes de descifrar.
 * 5. Compatibilidad de lectura hacia atrás con mensajes antiguos `NT1:...`.
 */
internal object MultiLayerVaultCipher {

  const val PREFIX_V2 = "NX2:"
  const val PREFIX_V1 = "NT1:"

  private const val VERSION_V2: Byte = 2
  private const val FLAG_HAS_EXTRA_KEY: Byte = 1
  private const val PBKDF2_V2_ITERATIONS = 250_000
  private const val PBKDF2_V1_ITERATIONS = 150_000
  private const val MIN_ALLOWED_ITERATIONS = 100_000
  private const val MAX_ALLOWED_ITERATIONS = 600_000

  private const val SALT_V2_BYTES = 24
  private const val IV_CBC_BYTES = 16
  private const val IV_GCM_BYTES = 12
  private const val HEADER_V2_BYTES = 1 + 1 + 4 + SALT_V2_BYTES + IV_CBC_BYTES + IV_GCM_BYTES
  private const val COMMIT_TAG_BYTES = 16
  private const val GCM_TAG_BITS = 128
  private const val KEY_BITS = 256
  private const val PAD_BLOCK_BYTES = 64

  private const val SALT_V1_BYTES = 16
  private const val MAX_PLAINTEXT_CHARS = 32_768
  private const val MAX_ENCODED_PAYLOAD_CHARS = 120_000
  private const val MIN_PASSPHRASE_CHARS = 6

  private val secureRandom = SecureRandom()

  fun isProtectedMessage(rawText: String): Boolean {
    val t = rawText.trim()
    return t.startsWith(PREFIX_V2) || t.startsWith(PREFIX_V1)
  }

  /**
   * Protege [plainText] con el motor multicapa `NX2` usando [masterPassword] y una llave extra
   * opcional [extraSecret] (segundo código compartido).
   */
  fun encryptV2(
    plainText: String,
    masterPassword: String,
    extraSecret: String = "",
  ): LocalCryptoResult {
    if (plainText.isEmpty()) return LocalCryptoResult(false, message = "Escribe primero el mensaje que quieres proteger.")
    if (plainText.length > MAX_PLAINTEXT_CHARS) {
      return LocalCryptoResult(false, message = "El mensaje es demasiado largo (límite seguro: 32 000 caracteres).")
    }
    if (masterPassword.length < MIN_PASSPHRASE_CHARS) {
      return LocalCryptoResult(false, message = "Usa una palabra o clave secreta de al menos $MIN_PASSPHRASE_CHARS caracteres.")
    }

    val cleanExtra = extraSecret.trim()
    val flags: Byte = if (cleanExtra.isNotEmpty()) FLAG_HAS_EXTRA_KEY else 0
    val salt = ByteArray(SALT_V2_BYTES).also(secureRandom::nextBytes)
    val ivCbc = ByteArray(IV_CBC_BYTES).also(secureRandom::nextBytes)
    val ivGcm = ByteArray(IV_GCM_BYTES).also(secureRandom::nextBytes)
    val header = buildHeaderV2(flags, PBKDF2_V2_ITERATIONS, salt, ivCbc, ivGcm)

    val passChars = masterPassword.toCharArray()
    val extraBytes = cleanExtra.toByteArray(StandardCharsets.UTF_8)
    var effectiveSalt: ByteArray? = null
    var masterKey: ByteArray? = null
    var kInner: ByteArray? = null
    var kOuter: ByteArray? = null
    var kCommit: ByteArray? = null
    var paddedPlain: ByteArray? = null
    var innerCipher: ByteArray? = null

    return try {
      effectiveSalt = mixExtraSecretIntoSalt(salt, extraBytes)
      masterKey = derivePbkdf2Key(passChars, effectiveSalt, PBKDF2_V2_ITERATIONS)
      kInner = expandSubKey(masterKey, "NX2-INNER-AES256-CBC", 1)
      kOuter = expandSubKey(masterKey, "NX2-OUTER-AES256-GCM", 2)
      kCommit = expandSubKey(masterKey, "NX2-KEY-COMMIT-MAC", 3)

      paddedPlain = packWithLengthHidingPadding(plainText.toByteArray(StandardCharsets.UTF_8))
      val cbc = Cipher.getInstance("AES/CBC/PKCS5Padding")
      cbc.init(Cipher.ENCRYPT_MODE, SecretKeySpec(kInner, "AES"), IvParameterSpec(ivCbc))
      innerCipher = cbc.doFinal(paddedPlain)

      val gcm = Cipher.getInstance("AES/GCM/NoPadding")
      gcm.init(Cipher.ENCRYPT_MODE, SecretKeySpec(kOuter, "AES"), GCMParameterSpec(GCM_TAG_BITS, ivGcm))
      gcm.updateAAD(header)
      val outerCipher = gcm.doFinal(innerCipher)

      val commitTag = computeCommitTag(kCommit, header, outerCipher)
      val packed = ByteArray(header.size + outerCipher.size + commitTag.size)
      System.arraycopy(header, 0, packed, 0, header.size)
      System.arraycopy(outerCipher, 0, packed, header.size, outerCipher.size)
      System.arraycopy(commitTag, 0, packed, header.size + outerCipher.size, commitTag.size)

      val encoded = Base64.getUrlEncoder().withoutPadding().encodeToString(packed)
      val extraNote = if (cleanExtra.isNotEmpty()) " con doble llave" else ""
      LocalCryptoResult(
        success = true,
        outputText = "$PREFIX_V2$encoded",
        message = "Mensaje protegido$extraNote. Nadie podrá leerlo sin tu clave.",
      )
    } catch (_: Throwable) {
      LocalCryptoResult(false, message = "No se pudo proteger el mensaje en este dispositivo.")
    } finally {
      Arrays.fill(passChars, '\u0000')
      Arrays.fill(extraBytes, 0.toByte())
      zeroize(effectiveSalt, masterKey, kInner, kOuter, kCommit, paddedPlain, innerCipher)
    }
  }

  /**
   * Abre un mensaje protegido `NX2:...` (o el formato anterior `NT1:...`) verificando primero
   * que no haya sido alterado y que las claves coincidan exactamente.
   */
  fun decryptAny(
    encodedPayload: String,
    masterPassword: String,
    extraSecret: String = "",
  ): LocalCryptoResult {
    val trimmed = encodedPayload.trim()
    if (masterPassword.isEmpty()) {
      return LocalCryptoResult(false, message = "Escribe la clave secreta para abrir el mensaje.")
    }
    return when {
      trimmed.startsWith(PREFIX_V2) -> decryptV2(trimmed.removePrefix(PREFIX_V2), masterPassword, extraSecret)
      trimmed.startsWith(PREFIX_V1) -> decryptV1Legacy(trimmed.removePrefix(PREFIX_V1), masterPassword)
      else -> LocalCryptoResult(false, message = "Pega un mensaje protegido completo para poder abrirlo.")
    }
  }

  private fun decryptV2(
    base64Body: String,
    masterPassword: String,
    extraSecret: String,
  ): LocalCryptoResult {
    val passChars = masterPassword.toCharArray()
    val extraBytes = extraSecret.trim().toByteArray(StandardCharsets.UTF_8)
    var effectiveSalt: ByteArray? = null
    var masterKey: ByteArray? = null
    var kInner: ByteArray? = null
    var kOuter: ByteArray? = null
    var kCommit: ByteArray? = null
    var innerCipher: ByteArray? = null
    var paddedPlain: ByteArray? = null

    return try {
      if (base64Body.length > MAX_ENCODED_PAYLOAD_CHARS) {
        return LocalCryptoResult(false, message = "El mensaje protegido excede el tamaño máximo permitido.")
      }
      val packed = Base64.getUrlDecoder().decode(base64Body)
      val minSize = HEADER_V2_BYTES + (GCM_TAG_BITS / 8) + COMMIT_TAG_BYTES + 16
      if (packed.size < minSize) {
        return LocalCryptoResult(false, message = "El mensaje protegido está incompleto.")
      }
      val header = packed.copyOfRange(0, HEADER_V2_BYTES)
      if (header[0] != VERSION_V2) {
        return LocalCryptoResult(false, message = "Este mensaje pertenece a una versión no compatible.")
      }
      val flags = header[1]
      val iterations = ByteBuffer.wrap(header, 2, 4).int
      if (iterations !in MIN_ALLOWED_ITERATIONS..MAX_ALLOWED_ITERATIONS) {
        return LocalCryptoResult(false, message = "El mensaje protegido no es válido.")
      }
      val requiresExtra = (flags.toInt() and FLAG_HAS_EXTRA_KEY.toInt()) != 0
      if (requiresExtra && extraBytes.isEmpty()) {
        return LocalCryptoResult(false, message = "Este mensaje requiere también la llave extra para abrirse.")
      }
      if (!requiresExtra && extraBytes.isNotEmpty()) {
        return LocalCryptoResult(
          false,
          message = "Este mensaje no usa llave extra. Deja vacío el campo de llave extra e inténtalo de nuevo.",
        )
      }

      val salt = header.copyOfRange(6, 6 + SALT_V2_BYTES)
      val ivCbc = header.copyOfRange(6 + SALT_V2_BYTES, 6 + SALT_V2_BYTES + IV_CBC_BYTES)
      val ivGcm = header.copyOfRange(6 + SALT_V2_BYTES + IV_CBC_BYTES, HEADER_V2_BYTES)
      val outerCipher = packed.copyOfRange(HEADER_V2_BYTES, packed.size - COMMIT_TAG_BYTES)
      val receivedTag = packed.copyOfRange(packed.size - COMMIT_TAG_BYTES, packed.size)

      effectiveSalt = mixExtraSecretIntoSalt(salt, extraBytes)
      masterKey = derivePbkdf2Key(passChars, effectiveSalt, iterations)
      kInner = expandSubKey(masterKey, "NX2-INNER-AES256-CBC", 1)
      kOuter = expandSubKey(masterKey, "NX2-OUTER-AES256-GCM", 2)
      kCommit = expandSubKey(masterKey, "NX2-KEY-COMMIT-MAC", 3)

      val expectedTag = computeCommitTag(kCommit, header, outerCipher)
      if (!MessageDigest.isEqual(expectedTag, receivedTag)) {
        return LocalCryptoResult(false, message = "Clave incorrecta o mensaje modificado.")
      }

      val gcm = Cipher.getInstance("AES/GCM/NoPadding")
      gcm.init(Cipher.DECRYPT_MODE, SecretKeySpec(kOuter, "AES"), GCMParameterSpec(GCM_TAG_BITS, ivGcm))
      gcm.updateAAD(header)
      innerCipher = gcm.doFinal(outerCipher)

      val cbc = Cipher.getInstance("AES/CBC/PKCS5Padding")
      cbc.init(Cipher.DECRYPT_MODE, SecretKeySpec(kInner, "AES"), IvParameterSpec(ivCbc))
      paddedPlain = cbc.doFinal(innerCipher)

      val plainBytes = unpackLengthHidingPadding(paddedPlain)
        ?: return LocalCryptoResult(false, message = "No se pudo verificar el contenido del mensaje.")
      val plainText = String(plainBytes, StandardCharsets.UTF_8)
      Arrays.fill(plainBytes, 0.toByte())
      LocalCryptoResult(success = true, outputText = plainText, message = "Mensaje abierto correctamente.")
    } catch (_: Throwable) {
      LocalCryptoResult(false, message = "Clave incorrecta o mensaje modificado.")
    } finally {
      Arrays.fill(passChars, '\u0000')
      Arrays.fill(extraBytes, 0.toByte())
      zeroize(effectiveSalt, masterKey, kInner, kOuter, kCommit, innerCipher, paddedPlain)
    }
  }

  private fun decryptV1Legacy(base64Body: String, masterPassword: String): LocalCryptoResult {
    val passChars = masterPassword.toCharArray()
    var keyBytes: ByteArray? = null
    return try {
      if (base64Body.length > MAX_ENCODED_PAYLOAD_CHARS) {
        return LocalCryptoResult(false, message = "El mensaje protegido excede el tamaño máximo permitido.")
      }
      val packed = Base64.getUrlDecoder().decode(base64Body)
      if (packed.size < SALT_V1_BYTES + IV_GCM_BYTES + (GCM_TAG_BITS / 8)) {
        return LocalCryptoResult(false, message = "El mensaje protegido está incompleto.")
      }
      val salt = packed.copyOfRange(0, SALT_V1_BYTES)
      val iv = packed.copyOfRange(SALT_V1_BYTES, SALT_V1_BYTES + IV_GCM_BYTES)
      val cipherBytes = packed.copyOfRange(SALT_V1_BYTES + IV_GCM_BYTES, packed.size)
      keyBytes = derivePbkdf2Key(passChars, salt, PBKDF2_V1_ITERATIONS)
      val cipher = Cipher.getInstance("AES/GCM/NoPadding")
      cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
      val plainBytes = cipher.doFinal(cipherBytes)
      val plain = String(plainBytes, StandardCharsets.UTF_8)
      Arrays.fill(plainBytes, 0.toByte())
      LocalCryptoResult(success = true, outputText = plain, message = "Mensaje abierto correctamente.")
    } catch (_: Throwable) {
      LocalCryptoResult(false, message = "Clave incorrecta o mensaje modificado.")
    } finally {
      Arrays.fill(passChars, '\u0000')
      zeroize(keyBytes)
    }
  }

  private fun buildHeaderV2(flags: Byte, iterations: Int, salt: ByteArray, ivCbc: ByteArray, ivGcm: ByteArray): ByteArray =
    ByteBuffer.allocate(HEADER_V2_BYTES)
      .put(VERSION_V2)
      .put(flags)
      .putInt(iterations)
      .put(salt)
      .put(ivCbc)
      .put(ivGcm)
      .array()

  private fun mixExtraSecretIntoSalt(salt: ByteArray, extraBytes: ByteArray): ByteArray {
    if (extraBytes.isEmpty()) return salt.copyOf()
    val mac = Mac.getInstance("HmacSHA256")
    mac.init(SecretKeySpec(extraBytes, "HmacSHA256"))
    mac.update("NX2-ROTOR-EXTRA".toByteArray(StandardCharsets.US_ASCII))
    mac.update(salt)
    return mac.doFinal()
  }

  private fun derivePbkdf2Key(passwordChars: CharArray, salt: ByteArray, iterations: Int): ByteArray {
    val spec = PBEKeySpec(passwordChars, salt, iterations, KEY_BITS)
    return try {
      SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    } finally {
      spec.clearPassword()
    }
  }

  private fun expandSubKey(masterKey: ByteArray, label: String, counter: Byte): ByteArray {
    val mac = Mac.getInstance("HmacSHA256")
    mac.init(SecretKeySpec(masterKey, "HmacSHA256"))
    mac.update(label.toByteArray(StandardCharsets.US_ASCII))
    mac.update(counter)
    return mac.doFinal()
  }

  private fun computeCommitTag(kCommit: ByteArray, header: ByteArray, outerCipher: ByteArray): ByteArray {
    val mac = Mac.getInstance("HmacSHA256")
    mac.init(SecretKeySpec(kCommit, "HmacSHA256"))
    mac.update(header)
    mac.update(outerCipher)
    return mac.doFinal().copyOfRange(0, COMMIT_TAG_BYTES)
  }

  private fun packWithLengthHidingPadding(plainBytes: ByteArray): ByteArray {
    val rawLen = 4 + plainBytes.size
    val paddedLen = ((rawLen + PAD_BLOCK_BYTES - 1) / PAD_BLOCK_BYTES).coerceAtLeast(1) * PAD_BLOCK_BYTES
    val out = ByteArray(paddedLen)
    secureRandom.nextBytes(out)
    ByteBuffer.wrap(out, 0, 4).putInt(plainBytes.size)
    System.arraycopy(plainBytes, 0, out, 4, plainBytes.size)
    return out
  }

  private fun unpackLengthHidingPadding(padded: ByteArray): ByteArray? {
    if (padded.size < 4) return null
    val realLen = ByteBuffer.wrap(padded, 0, 4).int
    if (realLen < 0 || realLen > padded.size - 4) return null
    return padded.copyOfRange(4, 4 + realLen)
  }

  private fun zeroize(vararg arrays: ByteArray?) {
    arrays.forEach { arr -> if (arr != null) Arrays.fill(arr, 0.toByte()) }
  }
}
