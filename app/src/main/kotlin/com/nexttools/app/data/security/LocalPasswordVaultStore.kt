package com.nexttools.app.data.security

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.compose.runtime.Immutable
import java.io.File
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import org.json.JSONArray
import org.json.JSONObject

/** Registro individual guardado en la bóveda local cifrada de claves. */
@Immutable
data class SavedPasswordEntry(
  val id: String,
  val label: String,
  val secret: String,
  val modeLabel: String,
  val entropyBits: Int,
  val createdAtMs: Long,
)

/**
 * Bóveda 100 % local cifrada con `AES-256-GCM` usando una llave maestra hardware en `AndroidKeyStore`
 * (con `StrongBox` cuando el equipo lo soporta y respaldo automático a TEE estándar).
 *
 * Jamás persiste claves en texto plano ni las envía fuera del teléfono.
 */
object LocalPasswordVaultStore {

  private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
  private const val KEY_ALIAS = "nexttools_local_password_vault_v1"
  private const val TRANSFORMATION = "AES/GCM/NoPadding"
  private const val GCM_TAG_BITS = 128
  private const val IV_LENGTH_BYTES = 12
  private const val VAULT_FILE_NAME = "local_password_vault.enc"
  private const val MAX_ENTRIES = 80
  private const val MAX_LABEL_CHARS = 48

  private val vaultLock = Any()

  /** Devuelve `true` si ya existen registros guardados en el archivo cifrado. */
  fun hasSavedFile(context: Context): Boolean = vaultFile(context).exists()

  /** Guarda una clave recién copiada cifrándola al instante; evita duplicados consecutivos. */
  fun saveEntry(
    context: Context,
    secret: String,
    modeLabel: String,
    entropyBits: Int,
    label: String = "",
  ): SavedPasswordEntry? {
    val cleanSecret = secret.trim()
    if (cleanSecret.isEmpty()) return null
    synchronized(vaultLock) {
      val current = readEntriesLocked(context).toMutableList()
      val existing = current.firstOrNull { it.secret == cleanSecret }
      if (existing != null) return existing
      val entry =
        SavedPasswordEntry(
          id = UUID.randomUUID().toString(),
          label = label.trim().take(MAX_LABEL_CHARS).ifEmpty { "Clave $modeLabel" },
          secret = cleanSecret,
          modeLabel = modeLabel,
          entropyBits = entropyBits,
          createdAtMs = System.currentTimeMillis(),
        )
      current.add(0, entry)
      if (!writeEntriesLocked(context, current.take(MAX_ENTRIES))) return null
      return entry
    }
  }

  /** Desencripta y devuelve todas las claves guardadas (llamar solo tras desbloqueo del usuario). */
  fun loadEntries(context: Context): List<SavedPasswordEntry> =
    synchronized(vaultLock) { readEntriesLocked(context) }

  /** Actualiza la etiqueta descriptiva de una clave guardada (ej. "Correo", "Banco"). */
  fun renameEntry(context: Context, id: String, newLabel: String): List<SavedPasswordEntry> =
    synchronized(vaultLock) {
      val cleanLabel = newLabel.trim().take(MAX_LABEL_CHARS).ifEmpty { "Clave guardada" }
      val current = readEntriesLocked(context)
      val updated = current.map { if (it.id == id) it.copy(label = cleanLabel) else it }
      if (writeEntriesLocked(context, updated)) updated else current
    }

  /** Elimina una clave individual de la bóveda cifrada. */
  fun deleteEntry(context: Context, id: String): List<SavedPasswordEntry> =
    synchronized(vaultLock) {
      val current = readEntriesLocked(context)
      val updated = current.filterNot { it.id == id }
      if (updated.isEmpty()) {
        runCatching { vaultFile(context).delete() }
        updated
      } else {
        if (writeEntriesLocked(context, updated)) updated else current
      }
    }

  /** Borra por completo la bóveda cifrada del dispositivo. */
  fun clearAll(context: Context) {
    synchronized(vaultLock) {
      vaultFile(context).delete()
      runCatching {
        val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        if (ks.containsAlias(KEY_ALIAS)) ks.deleteEntry(KEY_ALIAS)
      }
    }
  }

  private fun vaultFile(context: Context): File = File(context.applicationContext.filesDir, VAULT_FILE_NAME)

  private fun getOrCreateKey(): SecretKey {
    val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
    val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
    if (existing != null) return existing
    return tryGenerateKey(useStrongBox = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
      ?: tryGenerateKey(useStrongBox = false)
      ?: error("No se pudo crear la llave de seguridad en Android Keystore")
  }

  private fun tryGenerateKey(useStrongBox: Boolean): SecretKey? =
    runCatching {
      val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
      val specBuilder =
        KeyGenParameterSpec.Builder(
          KEY_ALIAS,
          KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
          .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
          .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
          .setKeySize(256)
      if (useStrongBox && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        specBuilder.setIsStrongBoxBacked(true)
      }
      generator.init(specBuilder.build())
      generator.generateKey()
    }.getOrNull()

  private fun readEntriesLocked(context: Context): List<SavedPasswordEntry> {
    val file = vaultFile(context)
    if (!file.exists()) return emptyList()
    return runCatching {
      val blob = file.readBytes()
      if (blob.size <= IV_LENGTH_BYTES + 16) return emptyList()
      val iv = blob.copyOfRange(0, IV_LENGTH_BYTES)
      val cipherBytes = blob.copyOfRange(IV_LENGTH_BYTES, blob.size)
      val cipher = Cipher.getInstance(TRANSFORMATION)
      cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
      val jsonText = String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
      val array = JSONArray(jsonText)
      buildList {
        for (i in 0 until array.length()) {
          val obj = array.optJSONObject(i) ?: continue
          add(
            SavedPasswordEntry(
              id = obj.optString("id"),
              label = obj.optString("label", "Clave guardada"),
              secret = obj.optString("secret"),
              modeLabel = obj.optString("modeLabel", "Clave"),
              entropyBits = obj.optInt("entropyBits", 0),
              createdAtMs = obj.optLong("createdAtMs", 0L),
            ),
          )
        }
      }.filter { it.id.isNotEmpty() && it.secret.isNotEmpty() }
    }.getOrDefault(emptyList())
  }

  private fun writeEntriesLocked(context: Context, entries: List<SavedPasswordEntry>): Boolean {
    val target = vaultFile(context)
    val tmp = File(target.parentFile, "$VAULT_FILE_NAME.tmp")
    return runCatching {
      val array = JSONArray()
      entries.forEach { entry ->
        array.put(
          JSONObject()
            .put("id", entry.id)
            .put("label", entry.label)
            .put("secret", entry.secret)
            .put("modeLabel", entry.modeLabel)
            .put("entropyBits", entry.entropyBits)
            .put("createdAtMs", entry.createdAtMs),
        )
      }
      val plainBytes = array.toString().toByteArray(Charsets.UTF_8)
      val cipher = Cipher.getInstance(TRANSFORMATION)
      cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
      val iv = cipher.iv
      val encrypted = cipher.doFinal(plainBytes)
      val payload = ByteArray(iv.size + encrypted.size)
      System.arraycopy(iv, 0, payload, 0, iv.size)
      System.arraycopy(encrypted, 0, payload, iv.size, encrypted.size)

      tmp.writeBytes(payload)
      if (!tmp.renameTo(target)) {
        target.writeBytes(payload)
        tmp.delete()
      }
      true
    }.getOrElse {
      runCatching { tmp.delete() }
      false
    }
  }
}
