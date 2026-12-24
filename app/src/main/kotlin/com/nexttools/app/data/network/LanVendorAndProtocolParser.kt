package com.nexttools.app.data.network

import java.util.Locale

/**
 * Catálogo local OUI de fabricantes IEEE MAC, decodificador binario NetBIOS NBSTAT (RFC 1002)
 * y clasificador heurístico de tipos de dispositivo en red local.
 */
internal object LanVendorAndProtocolParser {

  val PORT_SERVICE_NAMES =
    mapOf(
      22 to "SSH",
      53 to "DNS",
      80 to "HTTP",
      135 to "WinRPC",
      139 to "NetBIOS",
      443 to "HTTPS",
      445 to "SMB",
      548 to "AFP Mac",
      554 to "RTSP Cam",
      631 to "IPP Print",
      3389 to "RDP",
      8008 to "Cast",
      8009 to "Cast TLS",
      8080 to "WebAlt",
      8443 to "HTTPS-Alt",
      62078 to "iOS Sync",
    )

  private val OUI_VENDOR_PREFIXES =
    mapOf(
      "00:1A:11" to "Google",
      "3C:5A:B4" to "Google",
      "F4:F5:D8" to "Google",
      "28:6C:07" to "Xiaomi",
      "64:09:80" to "Xiaomi",
      "78:11:DC" to "Xiaomi",
      "AC:C1:EE" to "Xiaomi",
      "BC:6A:D1" to "Xiaomi",
      "00:17:F2" to "Apple",
      "28:CF:E9" to "Apple",
      "3C:22:FB" to "Apple",
      "A4:83:E7" to "Apple",
      "F0:18:98" to "Apple",
      "00:16:32" to "Samsung",
      "24:F5:AA" to "Samsung",
      "50:01:BB" to "Samsung",
      "8C:77:12" to "Samsung",
      "14:75:90" to "TP-Link",
      "50:C7:BF" to "TP-Link",
      "B0:BE:76" to "TP-Link",
      "C0:25:E9" to "TP-Link",
      "04:D9:F5" to "ASUS",
      "2C:FD:A1" to "ASUS",
      "24:5A:4C" to "Ubiquiti",
      "78:8A:20" to "Ubiquiti",
      "F0:9F:C2" to "Ubiquiti",
      "00:E0:4C" to "Realtek",
      "54:E1:AD" to "Lenovo",
      "3C:97:0E" to "Intel",
      "8C:8D:28" to "Intel",
      "A4:34:D9" to "Intel",
      "B8:27:EB" to "Raspberry Pi",
      "DC:A6:32" to "Raspberry Pi",
      "E4:5F:01" to "Raspberry Pi",
      "24:0A:C4" to "Espressif IoT",
      "30:AE:A4" to "Espressif IoT",
      "00:E0:FC" to "Huawei",
      "48:46:FB" to "Huawei",
      "88:28:B3" to "Huawei",
      "4C:D7:C8" to "Router Fibra / ONT",
      "74:DA:38" to "Edimax",
      "C8:3A:35" to "Tenda",
      "38:94:ED" to "Netgear",
    )

  fun parseNetBiosResponse(buf: ByteArray, length: Int): Pair<String, String> {
    if (length < 57) return "" to ""
    val numNames = buf[56].toInt() and 0xFF
    var offset = 57
    var workstationName = ""
    repeat(numNames) {
      if (offset + 18 > length) return@repeat
      val rawName = String(buf, offset, 15, Charsets.US_ASCII).trim()
      val suffixType = buf[offset + 15].toInt() and 0xFF
      val flags = ((buf[offset + 16].toInt() and 0xFF) shl 8) or (buf[offset + 17].toInt() and 0xFF)
      val isGroup = (flags and 0x8000) != 0
      if (!isGroup && (suffixType == 0x00 || suffixType == 0x20) && workstationName.isEmpty()) {
        workstationName = rawName.filter { ch -> ch.code in 32..126 }.trim()
      }
      offset += 18
    }
    val mac =
      if (offset + 6 <= length) {
        val macBytes = buf.sliceArray(offset until (offset + 6))
        if (macBytes.any { it.toInt() != 0 }) {
          macBytes.joinToString(":") { "%02X".format(it.toInt() and 0xFF) }
        } else ""
      } else ""
    return workstationName to mac
  }

  /**
   * Decodifica el primer nombre `.local` válido desde una respuesta mDNS PTR (RFC 1035 / RFC 6762),
   * respetando etiquetas con prefijo de longitud y punteros de compresión (0xC0).
   */
  fun parseMdnsPtrResponse(buf: ByteArray, length: Int): String {
    if (length < 12) return ""
    val qdCount = ((buf[4].toInt() and 0xFF) shl 8) or (buf[5].toInt() and 0xFF)
    val anCount = ((buf[6].toInt() and 0xFF) shl 8) or (buf[7].toInt() and 0xFF)
    if (anCount <= 0) return ""
    var offset = 12
    repeat(qdCount) {
      offset = skipDnsName(buf, length, offset)
      if (offset < 0 || offset + 4 > length) return ""
      offset += 4
    }
    repeat(anCount) {
      offset = skipDnsName(buf, length, offset)
      if (offset < 0 || offset + 10 > length) return ""
      val type = ((buf[offset].toInt() and 0xFF) shl 8) or (buf[offset + 1].toInt() and 0xFF)
      val rdLength = ((buf[offset + 8].toInt() and 0xFF) shl 8) or (buf[offset + 9].toInt() and 0xFF)
      offset += 10
      if (offset + rdLength > length) return ""
      if (type == 12) {
        val domain = decodeDnsName(buf, length, offset)
        val clean = domain.removeSuffix(".local").trim()
        if (clean.length in 2..48 && !clean.equals("in-addr", true) && !clean.equals("arpa", true)) {
          return clean
        }
      }
      offset += rdLength
    }
    return ""
  }

  private fun skipDnsName(buf: ByteArray, length: Int, start: Int): Int {
    var pos = start
    var guard = 0
    while (pos < length && guard++ < 64) {
      val len = buf[pos].toInt() and 0xFF
      if (len == 0) return pos + 1
      if ((len and 0xC0) == 0xC0) return if (pos + 2 <= length) pos + 2 else -1
      pos += 1 + len
    }
    return -1
  }

  private fun decodeDnsName(buf: ByteArray, length: Int, start: Int): String {
    val labels = mutableListOf<String>()
    var pos = start
    var jumps = 0
    while (pos in 0 until length && jumps < 16) {
      val len = buf[pos].toInt() and 0xFF
      if (len == 0) break
      if ((len and 0xC0) == 0xC0) {
        if (pos + 1 >= length) break
        pos = ((len and 0x3F) shl 8) or (buf[pos + 1].toInt() and 0xFF)
        jumps++
        continue
      }
      if (pos + 1 + len > length) break
      labels.add(String(buf, pos + 1, len, Charsets.UTF_8))
      pos += 1 + len
    }
    return labels.joinToString(".")
  }

  fun normalizeMac(raw: String): String {
    val clean = raw.trim().uppercase(Locale.ROOT).replace("-", ":")
    return if (Regex("^([0-9A-F]{2}:){5}[0-9A-F]{2}$").matches(clean)) clean else ""
  }

  fun resolveVendorFromMac(mac: String): String {
    val norm = normalizeMac(mac)
    if (norm.isBlank()) return ""
    val prefix = norm.take(8)
    OUI_VENDOR_PREFIXES[prefix]?.let { return it }
    val firstOctet = norm.take(2).toIntOrNull(16) ?: 0
    return if ((firstOctet and 0x02) != 0) "MAC Privada Aleatoria (Móvil/PC)" else "Fabricante IEEE ($prefix)"
  }

  fun inferVendorFromHints(vararg hints: String): String {
    val joined = hints.joinToString(" ").lowercase(Locale.ROOT)
    return when {
      "xiaomi" in joined || "redmi" in joined || "poco" in joined -> "Xiaomi"
      "apple" in joined || "iphone" in joined || "ipad" in joined || "macbook" in joined -> "Apple"
      "samsung" in joined || "tizen" in joined -> "Samsung"
      "lg" in joined || "webos" in joined -> "LG Electronics"
      "huawei" in joined || "hg8" in joined -> "Huawei"
      "zte" in joined || "f6" in joined -> "ZTE"
      "tp-link" in joined || "archer" in joined -> "TP-Link"
      "microsoft" in joined || "windows" in joined || "desktop-" in joined -> "Microsoft / Windows"
      "google" in joined || "chromecast" in joined -> "Google"
      else -> ""
    }
  }

  private val WINDOWS_PORTS = setOf(135, 139, 445, 3389)
  private val WINDOWS_HINTS = listOf("desktop-", "windows")
  private val SMART_TV_PORTS = setOf(8008, 8009)
  private val SMART_TV_HINTS = listOf("tv", "webos", "tizen", "roku", "cast")
  private val PRINTER_PORTS = setOf(631, 9100)
  private val PRINTER_HINTS = listOf("printer", "epson", "hp ")
  private val CAMERA_HINTS = listOf("ipcam", "hikvision", "dahua")
  private val WEB_IOT_PORTS = setOf(80, 443, 8080, 8443)
  private val MOBILE_HINTS = listOf("mac privada", "xiaomi", "samsung")

  private fun matchesHostSignature(
    openPorts: List<Int>,
    hint: String,
    ports: Set<Int>,
    hints: List<String>,
  ): Boolean = openPorts.any { it in ports } || hints.any { it in hint }

  fun classifyDeviceType(
    ip: String,
    gatewayIp: String,
    openPorts: List<Int>,
    name: String,
    vendor: String,
    serverBanner: String = "",
  ): String {
    if (ip == gatewayIp) return "Router / Puerta de enlace"
    val hint = "$name $vendor $serverBanner".lowercase(Locale.ROOT)
    return when {
      62078 in openPorts || "iphone" in hint || "ipad" in hint -> "Apple iPhone / iPad"
      548 in openPorts || "macbook" in hint || "imac" in hint -> "Apple Mac"
      matchesHostSignature(openPorts, hint, WINDOWS_PORTS, WINDOWS_HINTS) -> "PC / Equipo Windows"
      matchesHostSignature(openPorts, hint, SMART_TV_PORTS, SMART_TV_HINTS) -> "Smart TV / Multimedia"
      matchesHostSignature(openPorts, hint, PRINTER_PORTS, PRINTER_HINTS) -> "Impresora de Red"
      554 in openPorts || CAMERA_HINTS.any { it in hint } -> "Cámara IP"
      22 in openPorts -> "Servidor Linux / NAS"
      openPorts.any { it in WEB_IOT_PORTS } -> "Panel Web / Equipo IoT"
      MOBILE_HINTS.any { it in hint } -> "Teléfono / Dispositivo Wi-Fi"
      else -> "Dispositivo Wi-Fi Activo"
    }
  }
}
