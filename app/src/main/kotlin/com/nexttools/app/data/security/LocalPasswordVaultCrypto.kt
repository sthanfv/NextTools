package com.nexttools.app.data.security

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.util.Arrays
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.OAEPParameterSpec
import javax.crypto.spec.PSource
import javax.crypto.spec.SecretKeySpec
import java.security.spec.MGF1ParameterSpec

/**
 * Motor criptográfico híbrido (sobre v2) respaldado por hardware en `AndroidKeyStore` para
 * [LocalPasswordVaultStore].
 *
 * - **Escritura sin fricción:** cifra cada paquete con una clave efímera `AES-256-GCM` y envuelve
 *   dicha clave con la llave pública `RSA-2048 OAEP` de `AndroidKeyStore` (no requiere pedir
 *   huella cada vez que el usuario copia una clave nueva).
 * - **Lectura protegida por hardware (TEE/StrongBox):** la llave privada `RSA-2048` exige
 *   autenticación reciente del usuario (`setUserAuthenticationRequired(true)`), impidiendo
 *   descifrar la bóveda si solo se manipula el estado de la interfaz.
 * - **Compatibilidad:** mantiene soporte de solo lectura/migración transparente para archivos v1.
 */
internal object LocalPasswordVaultCrypto {

  private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
  private const val LEGACY_V1_KEY_ALIAS = "nexttools_local_password_vault_v1"
  private const val WRAPPING_V2_KEY_ALIAS = "nexttools_local_password_vault_wrap_v2"
  private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
  private const val RSA_OAEP_TRANSFORMATION = "RSA/ECB/OAEPWithSHA-256AndMGF1Padding"
  private const val GCM_TAG_BITS = 128
  private const val IV_LENGTH_BYTES = 12
  private const val DEK_LENGTH_BYTES = 32
  private const val AUTH_VALIDITY_SECONDS = 30
  private const val MAX_WRAPPED_DEK_BYTES = 1024

  // Cabecera binaria fija de 6 bytes para identificar sobres híbridos v2
  internal val V2_MAGIC = byteArrayOf('N'.code.toByte(), 'T'.code.toByte(), 'K'.code.toByte(), 'V'.code.toByte(), '2'.code.toByte(), 0)

  private val secureRandom = SecureRandom()

  private fun oaepSpec(): OAEPParameterSpec =
    OAEPParameterSpec("SHA-256", "MGF1", MGF1ParameterSpec.SHA1, PSource.PSpecified.DEFAULT)

  /** Indica si un bloque binario corresponde al formato de sobre híbrido v2. */
  fun isV2Envelope(blob: ByteArray): Boolean {
    if (blob.size <= V2_MAGIC.size + 2 + IV_LENGTH_BYTES + 16) return false
    for (i in V2_MAGIC.indices) {
      if (blob[i] != V2_MAGIC[i]) return false
    }
    return true
  }

  /**
   * Empaqueta un sobre híbrido v2 (`[MAGIC | len(2B) | wrappedDek | iv(12B) | ciphertext]`).
   * Función pura verificable directamente en pruebas unitarias JVM.
   */
  fun packV2Envelope(wrappedDek: ByteArray, iv: ByteArray, cipherBytes: ByteArray): ByteArray {
    require(wrappedDek.isNotEmpty() && wrappedDek.size <= MAX_WRAPPED_DEK_BYTES) {
      "Longitud de clave envuelta fuera de rango"
    }
    require(iv.size == IV_LENGTH_BYTES) { "IV AES-GCM inválido" }
    val out = ByteArray(V2_MAGIC.size + 2 + wrappedDek.size + iv.size + cipherBytes.size)
    var pos = 0
    System.arraycopy(V2_MAGIC, 0, out, pos, V2_MAGIC.size)
    pos += V2_MAGIC.size
    out[pos++] = ((wrappedDek.size ushr 8) and 0xFF).toByte()
    out[pos++] = (wrappedDek.size and 0xFF).toByte()
    System.arraycopy(wrappedDek, 0, out, pos, wrappedDek.size)
    pos += wrappedDek.size
    System.arraycopy(iv, 0, out, pos, iv.size)
    pos += iv.size
    System.arraycopy(cipherBytes, 0, out, pos, cipherBytes.size)
    return out
  }

  /** Desempaqueta un sobre híbrido v2 validando cabecera, límites y longitud mínima de etiqueta GCM. */
  fun unpackV2Envelope(blob: ByteArray): Triple<ByteArray, ByteArray, ByteArray>? {
    if (!isV2Envelope(blob)) return null
    val lenOffset = V2_MAGIC.size
    val wrappedLen = ((blob[lenOffset].toInt() and 0xFF) shl 8) or (blob[lenOffset + 1].toInt() and 0xFF)
    if (wrappedLen <= 0 || wrappedLen > MAX_WRAPPED_DEK_BYTES) return null
    val dekStart = lenOffset + 2
    val ivStart = dekStart + wrappedLen
    val cipherStart = ivStart + IV_LENGTH_BYTES
    if (cipherStart + 16 >= blob.size) return null
    return Triple(
      blob.copyOfRange(dekStart, ivStart),
      blob.copyOfRange(ivStart, cipherStart),
      blob.copyOfRange(cipherStart, blob.size),
    )
  }

  /** Cifra datos con un par RSA + AES-256-GCM efímero (útil tanto en dispositivo como en pruebas JVM). */
  fun encryptHybridBytes(plainBytes: ByteArray, publicKey: PublicKey): ByteArray {
    val dekBytes = ByteArray(DEK_LENGTH_BYTES)
    val iv = ByteArray(IV_LENGTH_BYTES)
    try {
      secureRandom.nextBytes(dekBytes)
      secureRandom.nextBytes(iv)
      val aesCipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
      aesCipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(dekBytes, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
      val cipherBytes = aesCipher.doFinal(plainBytes)

      val rsaCipher = Cipher.getInstance(RSA_OAEP_TRANSFORMATION)
      rsaCipher.init(Cipher.ENCRYPT_MODE, publicKey, oaepSpec())
      val wrappedDek = rsaCipher.doFinal(dekBytes)
      return packV2Envelope(wrappedDek, iv, cipherBytes)
    } finally {
      Arrays.fill(dekBytes, 0.toByte())
    }
  }

  /** Descifra un sobre híbrido v2 usando la clave privada RSA protegida por hardware. */
  fun decryptHybridBytes(envelope: ByteArray, privateKey: PrivateKey): ByteArray {
    val (wrappedDek, iv, cipherBytes) = unpackV2Envelope(envelope) ?: error("Sobre v2 inválido o dañado")
    var dekBytes: ByteArray? = null
    return try {
      val rsaCipher = Cipher.getInstance(RSA_OAEP_TRANSFORMATION)
      rsaCipher.init(Cipher.DECRYPT_MODE, privateKey, oaepSpec())
      dekBytes = rsaCipher.doFinal(wrappedDek)
      require(dekBytes.size == DEK_LENGTH_BYTES) { "Tamaño de DEK inesperado" }
      val aesCipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
      aesCipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(dekBytes, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
      aesCipher.doFinal(cipherBytes)
    } finally {
      dekBytes?.let { Arrays.fill(it, 0.toByte()) }
    }
  }

  /** Cifra un payload en formato sobre v2 usando la llave pública de `AndroidKeyStore`. */
  fun encryptV2WithKeystore(plainBytes: ByteArray): ByteArray =
    encryptHybridBytes(plainBytes, getOrCreateWrappingPublicKey())

  /** Descifra un sobre v2 usando la llave privada de `AndroidKeyStore` (requiere autenticación reciente). */
  fun decryptV2WithKeystore(envelope: ByteArray): ByteArray =
    decryptHybridBytes(envelope, getExistingWrappingPrivateKey())

  /** Descifra un archivo heredado v1 (`AES-256-GCM` directo) para migrarlo sin pérdida al formato v2. */
  fun decryptLegacyV1WithKeystore(blob: ByteArray): ByteArray {
    require(blob.size > IV_LENGTH_BYTES + 16) { "Archivo heredado incompleto" }
    val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
    val legacyKey = ks.getKey(LEGACY_V1_KEY_ALIAS, null) as? SecretKey
      ?: error("Llave heredada v1 no encontrada")
    val iv = blob.copyOfRange(0, IV_LENGTH_BYTES)
    val cipherBytes = blob.copyOfRange(IV_LENGTH_BYTES, blob.size)
    val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
    cipher.init(Cipher.DECRYPT_MODE, legacyKey, GCMParameterSpec(GCM_TAG_BITS, iv))
    return cipher.doFinal(cipherBytes)
  }

  /** Elimina la llave heredada v1 tras completar la migración a sobre v2. */
  fun deleteLegacyV1Key() {
    runCatching {
      val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
      if (ks.containsAlias(LEGACY_V1_KEY_ALIAS)) ks.deleteEntry(LEGACY_V1_KEY_ALIAS)
    }
  }

  /** Elimina todas las llaves (v1 y v2) de la bóveda en `AndroidKeyStore`. */
  fun deleteAllKeys() {
    runCatching {
      val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
      if (ks.containsAlias(LEGACY_V1_KEY_ALIAS)) ks.deleteEntry(LEGACY_V1_KEY_ALIAS)
      if (ks.containsAlias(WRAPPING_V2_KEY_ALIAS)) ks.deleteEntry(WRAPPING_V2_KEY_ALIAS)
    }
  }

  private fun getOrCreateWrappingPublicKey(): PublicKey {
    val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
    val existingCert = ks.getCertificate(WRAPPING_V2_KEY_ALIAS)
    if (existingCert != null) return existingCert.publicKey
    val generated =
      tryGenerateWrappingKeyPair(useStrongBox = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
        ?: tryGenerateWrappingKeyPair(useStrongBox = false)
        ?: error("No se pudo crear el par RSA hardware en Android Keystore")
    return generated
  }

  private fun getExistingWrappingPrivateKey(): PrivateKey {
    val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
    return ks.getKey(WRAPPING_V2_KEY_ALIAS, null) as? PrivateKey
      ?: error("Llave privada v2 no disponible en Android Keystore")
  }

  private fun tryGenerateWrappingKeyPair(useStrongBox: Boolean): PublicKey? =
    runCatching {
      val generator = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA, KEYSTORE_PROVIDER)
      val specBuilder =
        KeyGenParameterSpec.Builder(
          WRAPPING_V2_KEY_ALIAS,
          KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
          .setKeySize(2048)
          .setDigests(KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_SHA1)
          .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_RSA_OAEP)
          .setUserAuthenticationRequired(true)

      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        specBuilder.setUserAuthenticationParameters(
          AUTH_VALIDITY_SECONDS,
          KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL,
        )
      } else {
        @Suppress("DEPRECATION")
        specBuilder.setUserAuthenticationValidityDurationSeconds(AUTH_VALIDITY_SECONDS)
      }
      if (useStrongBox && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        specBuilder.setIsStrongBoxBacked(true)
      }
      generator.initialize(specBuilder.build())
      generator.generateKeyPair().public
    }.getOrNull()
}
