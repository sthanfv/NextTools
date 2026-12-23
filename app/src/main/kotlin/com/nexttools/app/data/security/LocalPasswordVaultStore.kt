package com.nexttools.app.data.security

import android.content.Context
import android.security.keystore.UserNotAuthenticatedException
import android.util.Base64
import androidx.compose.runtime.Immutable
import java.io.File
import java.text.Normalizer
import java.util.Arrays
import java.util.Locale
import java.util.UUID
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
 * Resultado estructurado al leer o mutar la bóveda local cifrada: distingue bóveda vacía,
 * sesión expirada que exige nueva autenticación hardware y archivo dañado sin sobrescribir datos.
 */
sealed class VaultReadResult {
  data class Success(val entries: List<SavedPasswordEntry>) : VaultReadResult()

  data class AuthRequired(val reason: String) : VaultReadResult()

  data class ReadError(val reason: String) : VaultReadResult()
}

/**
 * Bóveda 100 % local cifrada con sobres híbridos `AES-256-GCM + RSA-2048 OAEP` en `AndroidKeyStore`.
 *
 * - Al copiar una clave nueva (`saveEntry`), cifra un sobre independiente con la clave pública
 *   en una bandeja de entrada cifrada (`local_password_vault_inbox.enc`) sin requerir descifrar.
 * - Al desbloquear «Guardadas» (`loadEntriesResult`), la clave privada ligada al bloqueo del
 *   teléfono (`setUserAuthenticationRequired(true)`) descifra, fusiona y migra v1 → v2 de forma atómica.
 */
object LocalPasswordVaultStore {

  private const val VAULT_FILE_NAME = "local_password_vault.enc"
  private const val INBOX_FILE_NAME = "local_password_vault_inbox.enc"
  private const val MAX_ENTRIES = 80
  private const val MAX_LABEL_CHARS = 48
  private val DIACRITICS_REGEX = Regex("\\p{InCombiningDiacriticalMarks}+")

  private val vaultLock = Any()

  /** Normaliza texto de búsqueda eliminando tildes y mayúsculas para coincidencias naturales en español. */
  fun normalizeSearchText(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return ""
    val decomposed = Normalizer.normalize(trimmed, Normalizer.Form.NFD)
    return DIACRITICS_REGEX.replace(decomposed, "").lowercase(Locale.ROOT)
  }

  /** Devuelve `true` si existen registros cifrados en la bóveda principal o en la bandeja pendiente. */
  fun hasSavedFile(context: Context): Boolean = vaultFile(context).exists() || inboxFile(context).exists()

  /**
   * Cifra y guarda una clave recién copiada usando únicamente la llave pública hardware (sin pedir
   * huella al copiar y sin tocar ni sobrescribir el archivo principal si está bloqueado).
   */
  fun saveEntry(
    context: Context,
    secret: String,
    modeLabel: String,
    entropyBits: Int,
    label: String = "",
  ): SavedPasswordEntry? {
    val cleanSecret = secret.trim()
    if (cleanSecret.isEmpty()) return null
    val entry =
      SavedPasswordEntry(
        id = UUID.randomUUID().toString(),
        label = label.trim().take(MAX_LABEL_CHARS).ifEmpty { "Clave $modeLabel" },
        secret = cleanSecret,
        modeLabel = modeLabel,
        entropyBits = entropyBits,
        createdAtMs = System.currentTimeMillis(),
      )
    synchronized(vaultLock) {
      var plainBytes: ByteArray? = null
      return try {
        plainBytes = entryToJson(entry).toString().toByteArray(Charsets.UTF_8)
        val envelope = LocalPasswordVaultCrypto.encryptV2WithKeystore(plainBytes)
        val encodedLine = Base64.encodeToString(envelope, Base64.NO_WRAP)
        appendInboxLineLocked(context, encodedLine)
        entry
      } catch (_: Exception) {
        null
      } finally {
        plainBytes?.let { Arrays.fill(it, 0.toByte()) }
      }
    }
  }

  /** Desencripta y devuelve todas las claves guardadas (llamar solo tras autenticación hardware). */
  fun loadEntries(context: Context): List<SavedPasswordEntry> =
    when (val res = loadEntriesResult(context)) {
      is VaultReadResult.Success -> res.entries
      is VaultReadResult.AuthRequired, is VaultReadResult.ReadError -> emptyList()
    }

  /**
   * Desencripta la bóveda principal, fusiona la bandeja cifrada pendiente y migra archivos v1 → v2
   * devolviendo un resultado explícito (`Success`, `AuthRequired` o `ReadError`).
   */
  fun loadEntriesResult(context: Context): VaultReadResult =
    synchronized(vaultLock) { readAndConsolidateLocked(context) }

  /** Actualiza la etiqueta descriptiva de una clave guardada devolviendo estado explícito. */
  fun renameEntryResult(context: Context, id: String, newLabel: String): VaultReadResult =
    synchronized(vaultLock) {
      val cleanLabel = newLabel.trim().take(MAX_LABEL_CHARS).ifEmpty { "Clave guardada" }
      when (val read = readAndConsolidateLocked(context)) {
        is VaultReadResult.Success -> {
          val updated = read.entries.map { if (it.id == id) it.copy(label = cleanLabel) else it }
          if (writeEntriesV2Locked(context, updated)) VaultReadResult.Success(updated)
          else VaultReadResult.Success(read.entries)
        }
        else -> read
      }
    }

  /** Envoltorio compatible para renombrar una entrada cuando la bóveda está desbloqueada. */
  fun renameEntry(context: Context, id: String, newLabel: String): List<SavedPasswordEntry> =
    when (val res = renameEntryResult(context, id, newLabel)) {
      is VaultReadResult.Success -> res.entries
      is VaultReadResult.AuthRequired, is VaultReadResult.ReadError -> emptyList()
    }

  /** Elimina una clave individual de la bóveda cifrada devolviendo estado explícito. */
  fun deleteEntryResult(context: Context, id: String): VaultReadResult =
    synchronized(vaultLock) {
      when (val read = readAndConsolidateLocked(context)) {
        is VaultReadResult.Success -> {
          val updated = read.entries.filterNot { it.id == id }
          if (updated.isEmpty()) {
            runCatching { vaultFile(context).delete() }
            runCatching { inboxFile(context).delete() }
            VaultReadResult.Success(updated)
          } else {
            if (writeEntriesV2Locked(context, updated)) VaultReadResult.Success(updated)
            else VaultReadResult.Success(read.entries)
          }
        }
        else -> read
      }
    }

  /** Envoltorio compatible para eliminar una entrada cuando la bóveda está desbloqueada. */
  fun deleteEntry(context: Context, id: String): List<SavedPasswordEntry> =
    when (val res = deleteEntryResult(context, id)) {
      is VaultReadResult.Success -> res.entries
      is VaultReadResult.AuthRequired, is VaultReadResult.ReadError -> emptyList()
    }

  /** Borra por completo la bóveda cifrada, la bandeja pendiente y las llaves hardware del dispositivo. */
  fun clearAll(context: Context) {
    synchronized(vaultLock) {
      runCatching { vaultFile(context).delete() }
      runCatching { inboxFile(context).delete() }
      LocalPasswordVaultCrypto.deleteAllKeys()
    }
  }

  private fun vaultFile(context: Context): File = File(context.applicationContext.filesDir, VAULT_FILE_NAME)

  private fun inboxFile(context: Context): File = File(context.applicationContext.filesDir, INBOX_FILE_NAME)

  private fun appendInboxLineLocked(context: Context, encodedLine: String) {
    val file = inboxFile(context)
    val existing =
      if (file.exists()) {
        runCatching { file.readLines(Charsets.UTF_8).filter { it.isNotBlank() } }.getOrDefault(emptyList())
      } else {
        emptyList()
      }
    val bounded = (existing + encodedLine).takeLast(MAX_ENTRIES)
    val tmp = File(file.parentFile, "$INBOX_FILE_NAME.tmp")
    tmp.writeText(bounded.joinToString("\n"), Charsets.UTF_8)
    if (!tmp.renameTo(file)) {
      file.writeText(bounded.joinToString("\n"), Charsets.UTF_8)
      runCatching { tmp.delete() }
    }
  }

  private fun readAndConsolidateLocked(context: Context): VaultReadResult {
    val mainFile = vaultFile(context)
    val pendingFile = inboxFile(context)
    if (!mainFile.exists() && !pendingFile.exists()) return VaultReadResult.Success(emptyList())

    var migratedFromV1 = false
    val mainEntries =
      if (mainFile.exists()) {
        val mainRead = readMainFileLocked(mainFile)
        when (mainRead) {
          is MainReadOutcome.Ok -> {
            migratedFromV1 = mainRead.wasLegacyV1
            mainRead.entries
          }
          is MainReadOutcome.AuthExpired -> return VaultReadResult.AuthRequired(mainRead.reason)
          is MainReadOutcome.Corrupt -> return VaultReadResult.ReadError(mainRead.reason)
        }
      } else {
        emptyList()
      }

    val pendingEntries =
      if (pendingFile.exists()) {
        when (val pendingRead = readInboxLocked(pendingFile)) {
          is InboxReadOutcome.Ok -> pendingRead.entries
          is InboxReadOutcome.AuthExpired -> return VaultReadResult.AuthRequired(pendingRead.reason)
        }
      } else {
        emptyList()
      }

    val merged = mergeDeduplicatedEntries(newest = pendingEntries, existing = mainEntries)
    val needsPersist = pendingFile.exists() || migratedFromV1
    if (needsPersist && merged.isNotEmpty() && writeEntriesV2Locked(context, merged)) {
      runCatching { pendingFile.delete() }
      if (migratedFromV1) LocalPasswordVaultCrypto.deleteLegacyV1Key()
    } else if (pendingFile.exists() && merged.isEmpty()) {
      runCatching { pendingFile.delete() }
    }
    return VaultReadResult.Success(merged)
  }

  private fun readMainFileLocked(file: File): MainReadOutcome {
    var decryptedBytes: ByteArray? = null
    return try {
      val blob = file.readBytes()
      val isV2 = LocalPasswordVaultCrypto.isV2Envelope(blob)
      decryptedBytes =
        if (isV2) {
          LocalPasswordVaultCrypto.decryptV2WithKeystore(blob)
        } else {
          LocalPasswordVaultCrypto.decryptLegacyV1WithKeystore(blob)
        }
      val parsed = parseEntriesArray(String(decryptedBytes, Charsets.UTF_8))
      MainReadOutcome.Ok(entries = parsed, wasLegacyV1 = !isV2)
    } catch (authEx: Exception) {
      if (isUserNotAuthenticated(authEx)) {
        MainReadOutcome.AuthExpired(
          "Tu verificación segura expiró. Vuelve a desbloquear con tu huella, PIN o patrón.",
        )
      } else {
        MainReadOutcome.Corrupt(
          "No se pudo descifrar la bóveda anterior (puede ocurrir si cambiaste el bloqueo del teléfono). " +
            "Tus datos anteriores no se sobrescribirán automáticamente.",
        )
      }
    } finally {
      decryptedBytes?.let { Arrays.fill(it, 0.toByte()) }
    }
  }

  private fun readInboxLocked(file: File): InboxReadOutcome {
    val lines = runCatching { file.readLines(Charsets.UTF_8) }.getOrDefault(emptyList())
    val entries = mutableListOf<SavedPasswordEntry>()
    // Procesa desde la más reciente hacia atrás para mantener orden cronológico inverso
    for (line in lines.asReversed()) {
      val clean = line.trim()
      if (clean.isEmpty()) continue
      var plainBytes: ByteArray? = null
      try {
        val rawEnvelope = Base64.decode(clean, Base64.DEFAULT)
        plainBytes = LocalPasswordVaultCrypto.decryptV2WithKeystore(rawEnvelope)
        val obj = JSONObject(String(plainBytes, Charsets.UTF_8))
        parseEntryObject(obj)?.let { entries.add(it) }
      } catch (ex: Exception) {
        if (isUserNotAuthenticated(ex)) {
          return InboxReadOutcome.AuthExpired(
            "Tu verificación segura expiró. Vuelve a desbloquear con tu huella, PIN o patrón.",
          )
        }
      } finally {
        plainBytes?.let { Arrays.fill(it, 0.toByte()) }
      }
    }
    return InboxReadOutcome.Ok(entries)
  }

  private fun writeEntriesV2Locked(context: Context, entries: List<SavedPasswordEntry>): Boolean {
    val target = vaultFile(context)
    val tmp = File(target.parentFile, "$VAULT_FILE_NAME.tmp")
    var plainBytes: ByteArray? = null
    return try {
      val array = JSONArray()
      entries.forEach { array.put(entryToJson(it)) }
      plainBytes = array.toString().toByteArray(Charsets.UTF_8)
      val payload = LocalPasswordVaultCrypto.encryptV2WithKeystore(plainBytes)
      tmp.writeBytes(payload)
      if (!tmp.renameTo(target)) {
        target.writeBytes(payload)
        runCatching { tmp.delete() }
      }
      true
    } catch (_: Exception) {
      runCatching { tmp.delete() }
      false
    } finally {
      plainBytes?.let { Arrays.fill(it, 0.toByte()) }
    }
  }

  private fun mergeDeduplicatedEntries(
    newest: List<SavedPasswordEntry>,
    existing: List<SavedPasswordEntry>,
  ): List<SavedPasswordEntry> {
    val seenSecrets = HashSet<String>()
    val result = ArrayList<SavedPasswordEntry>(MAX_ENTRIES)
    for (item in newest + existing) {
      if (item.secret.isNotBlank() && seenSecrets.add(item.secret)) {
        result.add(item)
        if (result.size >= MAX_ENTRIES) break
      }
    }
    return result
  }

  private fun entryToJson(entry: SavedPasswordEntry): JSONObject =
    JSONObject()
      .put("id", entry.id)
      .put("label", entry.label)
      .put("secret", entry.secret)
      .put("modeLabel", entry.modeLabel)
      .put("entropyBits", entry.entropyBits)
      .put("createdAtMs", entry.createdAtMs)

  private fun parseEntriesArray(jsonText: String): List<SavedPasswordEntry> {
    val array = JSONArray(jsonText)
    return buildList {
      for (i in 0 until array.length()) {
        val obj = array.optJSONObject(i) ?: continue
        parseEntryObject(obj)?.let { add(it) }
      }
    }
  }

  private fun parseEntryObject(obj: JSONObject): SavedPasswordEntry? {
    val id = obj.optString("id")
    val secret = obj.optString("secret")
    if (id.isEmpty() || secret.isEmpty()) return null
    return SavedPasswordEntry(
      id = id,
      label = obj.optString("label", "Clave guardada"),
      secret = secret,
      modeLabel = obj.optString("modeLabel", "Clave"),
      entropyBits = obj.optInt("entropyBits", 0),
      createdAtMs = obj.optLong("createdAtMs", 0L),
    )
  }

  private fun isUserNotAuthenticated(ex: Throwable): Boolean {
    var cursor: Throwable? = ex
    repeat(4) {
      if (cursor is UserNotAuthenticatedException) return true
      cursor = cursor?.cause
    }
    return false
  }

  private sealed class MainReadOutcome {
    data class Ok(val entries: List<SavedPasswordEntry>, val wasLegacyV1: Boolean) : MainReadOutcome()
    data class AuthExpired(val reason: String) : MainReadOutcome()
    data class Corrupt(val reason: String) : MainReadOutcome()
  }

  private sealed class InboxReadOutcome {
    data class Ok(val entries: List<SavedPasswordEntry>) : InboxReadOutcome()
    data class AuthExpired(val reason: String) : InboxReadOutcome()
  }
}
