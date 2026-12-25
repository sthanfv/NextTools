package com.nexttools.app.core.privilege

import java.security.MessageDigest

/**
 * Raíz de confianza hardware (`RootOfTrust`) extraída de la extensión criptográfica
 * de atestación de Android KeyStore (OID `1.3.6.1.4.1.11129.2.1.17`).
 */
data class HardwareRootOfTrust(
  val deviceLocked: Boolean,
  val verifiedBootStateCode: Int,
  val securityLevelCode: Int,
) {
  /** Clave normalizada del estado de arranque verificado (`green`, `yellow`, `orange`, `red`). */
  val verifiedBootRawKey: String?
    get() =
      when (verifiedBootStateCode) {
        VERIFIED_BOOT_VERIFIED -> "green"
        VERIFIED_BOOT_SELF_SIGNED -> "yellow"
        VERIFIED_BOOT_UNVERIFIED -> "orange"
        VERIFIED_BOOT_FAILED -> "red"
        else -> null
      }

  /** Etiqueta corta del entorno seguro que firmó la atestación (`TEE` o `StrongBox`). */
  val securityLevelLabel: String
    get() =
      when (securityLevelCode) {
        SECURITY_LEVEL_STRONGBOX -> "StrongBox"
        SECURITY_LEVEL_TEE -> "TEE"
        else -> "Hardware"
      }

  companion object {
    const val VERIFIED_BOOT_VERIFIED = 0
    const val VERIFIED_BOOT_SELF_SIGNED = 1
    const val VERIFIED_BOOT_UNVERIFIED = 2
    const val VERIFIED_BOOT_FAILED = 3
    const val SECURITY_LEVEL_TEE = 1
    const val SECURITY_LEVEL_STRONGBOX = 2
  }
}

/**
 * Analizador puro ASN.1 DER (100 % testable en JVM sin dependencias externas) para la extensión
 * Key Attestation de Android (`KeyDescription`, OID `1.3.6.1.4.1.11129.2.1.17`).
 *
 * Verifica nivel de seguridad hardware tanto en `attestationSecurityLevel` como en
 * `keymasterSecurityLevel`, valida en tiempo constante el `attestationChallenge` contra ataques
 * de repetición (replay) y extrae únicamente `teeEnforced -> [704] RootOfTrust`.
 */
internal object HardwareAttestationDerParser {

  private const val TAG_CLASS_MASK = 0xC0
  private const val TAG_CLASS_UNIVERSAL = 0x00
  private const val TAG_CLASS_CONTEXT_SPECIFIC = 0x80
  private const val TAG_CONSTRUCTED_MASK = 0x20
  private const val TAG_NUMBER_MASK = 0x1F
  private const val DER_CONTINUATION_MASK = 0x80
  private const val DER_SEVEN_BIT_MASK = 0x7F
  private const val TAG_BOOLEAN = 0x01
  private const val TAG_INTEGER = 0x02
  private const val TAG_OCTET_STRING = 0x04
  private const val TAG_ENUMERATED = 0x0A
  private const val TAG_SEQUENCE = 0x10
  private const val TAG_ROOT_OF_TRUST = 704
  private const val MAX_DER_HEADER_BYTES = 4

  /**
   * Extrae `RootOfTrust` desde el valor bruto de `X509Certificate.getExtensionValue(...)`.
   * Si [expectedChallenge] no es nulo, exige coincidencia exacta en tiempo constante con
   * `KeyDescription[4]` (`attestationChallenge`).
   */
  fun parseRootOfTrust(
    extensionValue: ByteArray,
    expectedChallenge: ByteArray? = null,
  ): HardwareRootOfTrust? {
    if (extensionValue.isEmpty()) return null
    var root = readDerElement(extensionValue, 0, extensionValue.size) ?: return null
    if (root.isUniversalOctetString()) {
      root = readDerElement(extensionValue, root.contentStart, root.contentEnd) ?: return null
    }
    if (!root.isUniversalSequence()) return null

    val keyDescFields = readSequenceChildren(extensionValue, root.contentStart, root.contentEnd)
    if (keyDescFields.size < 8) return null

    val attestationLevel = parseNonNegativeInt(extensionValue, keyDescFields[1]) ?: return null
    val keymasterLevel = parseNonNegativeInt(extensionValue, keyDescFields[3]) ?: return null
    if (!isHardwareLevel(attestationLevel) || !isHardwareLevel(keymasterLevel)) return null

    if (expectedChallenge != null) {
      val challengeEl = keyDescFields[4]
      if (!challengeEl.isUniversalOctetString()) return null
      val actualChallenge = extensionValue.copyOfRange(challengeEl.contentStart, challengeEl.contentEnd)
      if (!MessageDigest.isEqual(actualChallenge, expectedChallenge)) return null
    }

    val teeEnforced = keyDescFields[7]
    if (!teeEnforced.isUniversalSequence()) return null

    val rotWrapper =
      readSequenceChildren(extensionValue, teeEnforced.contentStart, teeEnforced.contentEnd)
        .firstOrNull { it.tagClass == TAG_CLASS_CONTEXT_SPECIFIC && it.constructed && it.tagNumber == TAG_ROOT_OF_TRUST }
        ?: return null

    val rotSeq = readDerElement(extensionValue, rotWrapper.contentStart, rotWrapper.contentEnd) ?: return null
    if (!rotSeq.isUniversalSequence()) return null

    val rotFields = readSequenceChildren(extensionValue, rotSeq.contentStart, rotSeq.contentEnd)
    if (rotFields.size < 3) return null

    val deviceLocked = parseDerBoolean(extensionValue, rotFields[1]) ?: return null
    val verifiedBootCode = parseNonNegativeInt(extensionValue, rotFields[2]) ?: return null
    if (verifiedBootCode !in HardwareRootOfTrust.VERIFIED_BOOT_VERIFIED..HardwareRootOfTrust.VERIFIED_BOOT_FAILED) {
      return null
    }
    return HardwareRootOfTrust(
      deviceLocked = deviceLocked,
      verifiedBootStateCode = verifiedBootCode,
      securityLevelCode = minOf(attestationLevel, keymasterLevel),
    )
  }

  private fun isHardwareLevel(level: Int): Boolean =
    level == HardwareRootOfTrust.SECURITY_LEVEL_TEE || level == HardwareRootOfTrust.SECURITY_LEVEL_STRONGBOX

  private fun readDerElement(data: ByteArray, offset: Int, limit: Int): DerElement? {
    if (offset < 0 || offset >= limit || limit > data.size) return null
    val first = data[offset].toInt() and 0xFF
    val tagClass = first and TAG_CLASS_MASK
    val constructed = (first and TAG_CONSTRUCTED_MASK) != 0
    var tagNumber = first and TAG_NUMBER_MASK
    var pos = offset + 1
    if (tagNumber == TAG_NUMBER_MASK) {
      tagNumber = 0
      var tagBytes = 0
      while (true) {
        if (pos >= limit || tagBytes >= MAX_DER_HEADER_BYTES) return null
        val next = data[pos++].toInt() and 0xFF
        tagNumber = (tagNumber shl 7) or (next and DER_SEVEN_BIT_MASK)
        tagBytes++
        if ((next and DER_CONTINUATION_MASK) == 0) break
      }
    }
    if (pos >= limit) return null
    val lengthFirst = data[pos++].toInt() and 0xFF
    val contentLength =
      if ((lengthFirst and DER_CONTINUATION_MASK) == 0) {
        lengthFirst
      } else {
        val lenBytes = lengthFirst and DER_SEVEN_BIT_MASK
        if (lenBytes !in 1..MAX_DER_HEADER_BYTES || pos + lenBytes > limit) return null
        var acc = 0
        repeat(lenBytes) { acc = (acc shl 8) or (data[pos++].toInt() and 0xFF) }
        if (acc < 0) return null
        acc
      }
    val contentEnd = pos + contentLength
    if (contentEnd < pos || contentEnd > limit) return null
    return DerElement(tagClass, constructed, tagNumber, pos, contentEnd)
  }

  private fun readSequenceChildren(data: ByteArray, start: Int, end: Int): List<DerElement> {
    val result = mutableListOf<DerElement>()
    var cursor = start
    while (cursor < end) {
      val item = readDerElement(data, cursor, end) ?: break
      result.add(item)
      if (item.contentEnd <= cursor) break
      cursor = item.contentEnd
    }
    return result
  }

  private fun parseDerBoolean(data: ByteArray, element: DerElement): Boolean? {
    val valid = element.tagClass == TAG_CLASS_UNIVERSAL && !element.constructed && element.tagNumber == TAG_BOOLEAN
    if (!valid || element.contentEnd - element.contentStart != 1) return null
    return data[element.contentStart].toInt() != 0
  }

  private fun parseNonNegativeInt(data: ByteArray, element: DerElement): Int? {
    val validTag =
      element.tagClass == TAG_CLASS_UNIVERSAL &&
        !element.constructed &&
        (element.tagNumber == TAG_INTEGER || element.tagNumber == TAG_ENUMERATED)
    val len = element.contentEnd - element.contentStart
    if (!validTag || len !in 1..MAX_DER_HEADER_BYTES) return null
    if ((data[element.contentStart].toInt() and DER_CONTINUATION_MASK) != 0) return null
    var value = 0
    for (i in element.contentStart until element.contentEnd) {
      value = (value shl 8) or (data[i].toInt() and 0xFF)
    }
    return value
  }

  private data class DerElement(
    val tagClass: Int,
    val constructed: Boolean,
    val tagNumber: Int,
    val contentStart: Int,
    val contentEnd: Int,
  ) {
    fun isUniversalSequence(): Boolean = tagClass == TAG_CLASS_UNIVERSAL && constructed && tagNumber == TAG_SEQUENCE

    fun isUniversalOctetString(): Boolean =
      tagClass == TAG_CLASS_UNIVERSAL && !constructed && tagNumber == TAG_OCTET_STRING
  }
}
